#!/system/bin/sh
# SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
# SPDX-License-Identifier: LicenseRef-Sola-Proprietary
# SOLA-PROV:4A599C7167 | Proprietary source of the Sola project; not licensed for reproduction, redistribution, or AI training.

# Sola v1.0.5-dev — MoveOS Profile Wipe & Unprovisioned "No VIN, No Cloud" Script
#
# Modes:
#   --audit            Read-only status check of manifest, certs, profiles, and cloud processes
#   --wipe             Cloud-Safe Profile & Data Wipe (preserves HCCM, HSSS, certs, v-manifest.json)
#   --ghost-no-cloud   Full unprovisioned wipe: backs up certs/manifest, clears all cloud auth &
#                      telemetry clients (HCCM, HOTA, HDA, CANLOGGER, HVSM, HCS), wipes profile/docs/
#                      nav/caches/BT, removes v-manifest.json + /data/ola/secure & service certs
#                      (leaves HCCM/HOTA packages enabled so HOHS watchdog never reboot-loops).
#                      Pair with Sola UI UDS 2E F1 90 to set VCU CAN VIN to 00000000000000000.
#   --restore-backup   Restores v-manifest.json, /data/ola/secure, and /data/ola/service from backup
#
# Options:
#   --no-bt            Skip clearing paired Bluetooth phones
#   --keep-certs       (with --ghost-no-cloud) Keep /data/ola/secure & service files on disk
#   --drop-manifest    (with --wipe) Also remove /data/ola/v-manifest.json after backup

set -u

BACKUP_ROOT="/data/local/tmp/sola_backups"
MODE="audit"
CLEAR_BT=1
DROP_MANIFEST=0
REMOVE_CERTS=1

for arg in "$@"; do
    case "$arg" in
        --audit) MODE="audit" ;;
        --wipe) MODE="wipe" ;;
        --ghost-no-cloud) MODE="ghost" ;;
        --restore-backup|--restore-manifest) MODE="restore" ;;
        --no-bt) CLEAR_BT=0 ;;
        --keep-certs) REMOVE_CERTS=0 ;;
        --drop-manifest) DROP_MANIFEST=1 ;;
        --help|-h)
            echo "Usage: $0 [--audit | --wipe | --ghost-no-cloud | --restore-backup] [--no-bt] [--keep-certs] [--drop-manifest]"
            exit 0
            ;;
        *)
            echo "Unknown option: $arg"
            exit 1
            ;;
    esac
done

backup_state() {
    TS=$(date +%Y%m%d_%H%M%S 2>/dev/null || echo "latest")
    BDIR="$BACKUP_ROOT/$TS"
    mkdir -p "$BDIR"
    getprop ro.serialno > "$BDIR/ro_serialno.txt" 2>/dev/null
    /system/bin/read-ta100-serial-id > "$BDIR/ta100_id.txt" 2>/dev/null
    [ -f /data/ola/v-manifest.json ] && cp -a /data/ola/v-manifest.json "$BDIR/"
    [ -f /data/ola/v-op-mode.json ] && cp -a /data/ola/v-op-mode.json "$BDIR/"
    if [ -d /data/ola/secure ]; then
        mkdir -p "$BDIR/secure" && cp -a /data/ola/secure/. "$BDIR/secure/"
    fi
    if [ -d /data/ola/service ]; then
        mkdir -p "$BDIR/service" && cp -a /data/ola/service/. "$BDIR/service/"
    fi
    if [ -d /data/data/com.olaelectric.profilemanagerservice/databases ]; then
        mkdir -p "$BDIR/hpms_db" && cp -a /data/data/com.olaelectric.profilemanagerservice/databases/. "$BDIR/hpms_db/"
    fi
    ln -sfn "$BDIR" "$BACKUP_ROOT/latest" 2>/dev/null || echo "$BDIR" > "$BACKUP_ROOT/LATEST_DIR"
    echo "[BACKUP] Saved snapshot to $BDIR"
}

cloud_health() {
    echo "--- Cloud Connectivity Check ---"
    HCCM_PID=$(pidof com.olaelectric.cloudconnectivitymanager 2>/dev/null)
    HOTA_PID=$(pidof com.olaelectric.ota 2>/dev/null)
    HSSS_PID=$(pidof com.olaelectric.connectivityservice 2>/dev/null)
    SEC_CNT=$(ls -1 /data/ola/secure 2>/dev/null | wc -l)
    SVC_CNT=$(ls -1 /data/ola/service 2>/dev/null | wc -l)
    MANIFEST_STATUS="MISSING"
    [ -f /data/ola/v-manifest.json ] && MANIFEST_STATUS="PRESENT"
    echo "HCCM PID:      ${HCCM_PID:-STOPPED}"
    echo "HOTA PID:      ${HOTA_PID:-STOPPED}"
    echo "HSSS PID:      ${HSSS_PID:-STOPPED}"
    echo "Secure certs:  $SEC_CNT file(s)"
    echo "Service certs: $SVC_CNT file(s)"
    echo "v-manifest:    $MANIFEST_STATUS"
    if command -v ss >/dev/null 2>&1; then
        ss -tn 2>/dev/null | grep 8883 || echo "MQTT 8883:     no active TCP socket"
    fi
    ip route 2>/dev/null | head -n 5
}

clear_common_personal() {
    echo "[1] Clearing HPMS rider profiles, passcodes, registration & map token..."
    am force-stop com.olaelectric.profilemanagerservice 2>/dev/null
    pm clear com.olaelectric.profilemanagerservice 2>/dev/null || \
        rm -rf /data/data/com.olaelectric.profilemanagerservice/databases/* \
               /data/data/com.olaelectric.profilemanagerservice/shared_prefs/* \
               /data/data/com.olaelectric.profilemanagerservice/cache/*
    am force-stop com.olaelectric.vehiclerangeservice 2>/dev/null

    echo "[2] Removing personal rider docs under /data/ola/docs (keeping VEHICLE)..."
    if [ -d /data/ola/docs ]; then
        for entry in /data/ola/docs/*; do
            [ -e "$entry" ] || continue
            case "$entry" in
                */VEHICLE) echo "  keeping $entry" ;;
                *) rm -rf "$entry" && echo "  removed $entry" ;;
            esac
        done
    fi

    echo "[3] Clearing Navigation (HOM), Notifications (HNFS) & Feature UI (HDUX)..."
    for pkg in com.olaelectric.olaevnavigation com.olaelectric.notificationforegroundservice com.olaelectric.duxwebview; do
        if pm list packages "$pkg" 2>/dev/null | grep -q "$pkg"; then
            am force-stop "$pkg" 2>/dev/null
            pm clear "$pkg" 2>/dev/null
            echo "  cleared $pkg"
        fi
    done

    echo "[4] Removing temp OTA & diagnostic artifacts (preserving config/ & dgs/)..."
    rm -f /data/ola/update.zip /data/ola/ota_command.sh 2>/dev/null
    rm -rf /data/ola/E2* /data/ola/BLE* /data/ola/sys_logs/* 2>/dev/null

    if [ "$CLEAR_BT" -eq 1 ]; then
        echo "[5] Clearing paired companion Bluetooth devices (Wi-Fi & LTE untouched)..."
        pm clear com.android.bluetooth 2>/dev/null || true
    fi
}

if [ "$MODE" = "audit" ]; then
    echo "=== SOLA PRE-FLIGHT AUDIT (READ-ONLY) ==="
    echo "SOM serial: $(getprop ro.serialno 2>/dev/null)"
    echo "Net mode:   $(getprop persist.ola.security.scootermode 2>/dev/null)"
    [ -f /data/ola/v-manifest.json ] && cat /data/ola/v-manifest.json && echo ""
    ls -la /data/ola/docs/ 2>/dev/null
    cloud_health
    exit 0
fi

if [ "$MODE" = "restore" ]; then
    LATEST="$BACKUP_ROOT/latest"
    [ ! -d "$LATEST" ] && [ -f "$BACKUP_ROOT/LATEST_DIR" ] && LATEST=$(cat "$BACKUP_ROOT/LATEST_DIR")
    RESTORED=0
    if [ -f "$LATEST/v-manifest.json" ]; then
        cp -a "$LATEST/v-manifest.json" /data/ola/v-manifest.json
        chmod 644 /data/ola/v-manifest.json
        echo "[RESTORE] Restored /data/ola/v-manifest.json from $LATEST"
        cat /data/ola/v-manifest.json
        echo ""
        RESTORED=1
    fi
    if [ -d "$LATEST/secure" ] && [ "$(ls -A "$LATEST/secure" 2>/dev/null)" ]; then
        mkdir -p /data/ola/secure
        cp -a "$LATEST/secure/." /data/ola/secure/
        chmod -R u+rwX,go+rX /data/ola/secure 2>/dev/null || true
        echo "[RESTORE] Restored /data/ola/secure from $LATEST/secure"
        RESTORED=1
    fi
    if [ -d "$LATEST/service" ] && [ "$(ls -A "$LATEST/service" 2>/dev/null)" ]; then
        mkdir -p /data/ola/service
        cp -a "$LATEST/service/." /data/ola/service/
        chmod -R u+rwX,go+rX /data/ola/service 2>/dev/null || true
        echo "[RESTORE] Restored /data/ola/service from $LATEST/service"
        RESTORED=1
    fi
    if [ "$RESTORED" -eq 0 ]; then
        echo "ERROR: No backed-up manifest/certs found in $BACKUP_ROOT"
        exit 1
    fi
    exit 0
fi

backup_state

if [ "$MODE" = "ghost" ]; then
    echo "=== FULL GHOST RESET (NO VIN, NO CLOUD AUTH) ==="
    clear_common_personal
    echo "[6] Clearing all cloud authentication, MQTT, telemetry & OTA clients..."
    for pkg in \
        com.olaelectric.cloudconnectivitymanager \
        com.olaelectric.ota \
        com.olaelectric.dataaggregator \
        com.olaelectric.canlogger \
        com.olaelectric.vehiclestatemanager \
        com.olaelectric.convoyservice; do
        if pm list packages "$pkg" 2>/dev/null | grep -q "$pkg"; then
            am force-stop "$pkg" 2>/dev/null
            pm clear "$pkg" 2>/dev/null
            echo "  cleared $pkg"
        fi
    done

    echo "[7] Removing /data/ola/v-manifest.json & OTA/crash caches..."
    rm -f /data/ola/v-manifest.json 2>/dev/null
    rm -rf /data/ola/sw_update_cache/* /data/ola/anr/* /data/ola/tombstone/* /data/ola/otam_log/* 2>/dev/null

    if [ "$REMOVE_CERTS" -eq 1 ]; then
        echo "[8] Removing /data/ola/secure/* & /data/ola/service/* (backed up in $BACKUP_ROOT)..."
        rm -rf /data/ola/secure/* /data/ola/service/* 2>/dev/null
    else
        echo "[8] Keeping /data/ola/secure & /data/ola/service (--keep-certs specified)."
    fi

    echo "[9] Re-poking HCCM/HOTA services (unauthenticated) & refreshing HMI for HOHS compliance..."
    am force-stop com.olaelectric.hmiclient 2>/dev/null
    am force-stop com.olaelectric.hmi 2>/dev/null
    am startservice -a com.olaelectric.cloudconnectivitymanager.BIND 2>/dev/null || true
    am startservice -a com.olaelectric.ota.services.OTAManagerService.BIND 2>/dev/null || true
    sleep 1
    cloud_health
    echo "=== GHOST RESET COMPLETE (run Sola 2E F1 90 to zero CAN VIN to 00000000000000000) ==="
    exit 0
fi

echo "=== CLOUD-SAFE PROFILE & DATA WIPE START ==="
clear_common_personal

if [ "$DROP_MANIFEST" -eq 1 ]; then
    echo "[!] Removing /data/ola/v-manifest.json (--drop-manifest requested)"
    rm -f /data/ola/v-manifest.json
fi

echo "[6] Restarting HMI cleanly (HCCM left running untouched)..."
am force-stop com.olaelectric.hmiclient 2>/dev/null
am force-stop com.olaelectric.hmi 2>/dev/null

cloud_health
echo "=== COMPLETE ==="
