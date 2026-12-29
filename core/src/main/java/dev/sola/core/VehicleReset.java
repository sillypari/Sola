/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:4E4361DAE2 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

/**
 * Validated MoveOS SOM cleanup, backup, cloud-safe profile wipe, and full "No VIN, No Cloud"
 * unprovisioned wipe script builders.
 *
 * <p>Verified MoveOS behavior:
 * <ul>
 *   <li>Cloud connectivity relies on {@code com.olaelectric.cloudconnectivitymanager} (HCCM),
 *       {@code com.olaelectric.connectivityservice} (HSSS), {@code /data/ola/secure/},
 *       {@code /data/ola/service/}, and {@code /data/ola/v-manifest.json}.</li>
 *   <li>{@code OlaHealthService} (HOHS) runs a 10-minute watchdog checking that HCCM and HOTA
 *       processes are alive; therefore {@code pm clear} + service re-poke is safe whereas
 *       {@code pm disable} triggers SOM reboots.</li>
 * </ul>
 */
public final class VehicleReset {

    // SOLA-PROV:4E4361DAE2 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    public static final String ZERO_VIN = "00000000000000000";
    public static final String BACKUP_ROOT = "/data/local/tmp/sola_backups";

    private static final String[] USER_AND_NAV_PKGS = {
            "com.olaelectric.olaevnavigation",
            "com.olaelectric.notificationforegroundservice",
            "com.olaelectric.duxwebview"
    };

    private static final String[] CLOUD_CLIENT_PKGS = {
            "com.olaelectric.cloudconnectivitymanager",
            "com.olaelectric.ota",
            "com.olaelectric.dataaggregator",
            "com.olaelectric.canlogger",
            "com.olaelectric.vehiclestatemanager",
            "com.olaelectric.convoyservice"
    };

    public static final class Options {
        public boolean clearProfileDb = true;
        public boolean clearUserDocs = true;
        public boolean clearNavAndNotifs = true;
        public boolean clearTempCaches = true;
        public boolean clearBluetoothPairs = true;
        public boolean restartHmi = true;
    }

    private VehicleReset() {
    }

    /** Read-only audit of current SOM identity, rider artifacts, certs, and cloud services. */
    public static String auditScript() {
        return "#!/system/bin/sh\n"
                + "echo '=== SOLA PRE-FLIGHT AUDIT (READ-ONLY) ==='\n"
                + "echo \"SOM serial: $(getprop ro.serialno 2>/dev/null)\"\n"
                + "echo \"Net mode:   $(getprop persist.ola.security.scootermode 2>/dev/null)\"\n"
                + "echo \"TA100 id:   $(/system/bin/read-ta100-serial-id 2>/dev/null || echo unavailable)\"\n"
                + "echo '--- Manifest (/data/ola/v-manifest.json) ---'\n"
                + "if [ -f /data/ola/v-manifest.json ]; then\n"
                + "  cat /data/ola/v-manifest.json\n"
                + "  echo ''\n"
                + "else\n"
                + "  echo 'MISSING /data/ola/v-manifest.json'\n"
                + "fi\n"
                + "echo '--- HPMS Profiles ---'\n"
                + "HPMS_DB=/data/data/com.olaelectric.profilemanagerservice/databases/profile-manager-database\n"
                + "if [ -f \"$HPMS_DB\" ] && command -v sqlite3 >/dev/null 2>&1; then\n"
                + "  echo \"user_profile rows: $(sqlite3 \"$HPMS_DB\" 'SELECT COUNT(*) FROM user_profile;' 2>/dev/null || echo '?')\"\n"
                + "  echo \"vehicle_details:   $(sqlite3 \"$HPMS_DB\" 'SELECT registration_number, purchased_on FROM vehicle_details;' 2>/dev/null || echo '?')\"\n"
                + "else\n"
                + "  ls -l /data/data/com.olaelectric.profilemanagerservice/databases/ 2>/dev/null || echo 'HPMS DB empty/missing'\n"
                + "fi\n"
                + "echo '--- User Docs (/data/ola/docs) ---'\n"
                + "ls -la /data/ola/docs/ 2>/dev/null || echo 'no /data/ola/docs'\n"
                + "echo '--- Protected Cloud Materials ---'\n"
                + "echo \"/data/ola/secure files:  $(ls -1 /data/ola/secure 2>/dev/null | wc -l)\"\n"
                + "echo \"/data/ola/service files: $(ls -1 /data/ola/service 2>/dev/null | wc -l)\"\n"
                + "echo \"Secure certs:  $(ls -1 /data/ola/secure 2>/dev/null | wc -l) file(s)\"\n"
                + "echo \"Service certs: $(ls -1 /data/ola/service 2>/dev/null | wc -l) file(s)\"\n"
                + "echo \"HCCM pid: $(pidof com.olaelectric.cloudconnectivitymanager 2>/dev/null || echo STOPPED)\"\n"
                + "echo \"HOTA pid: $(pidof com.olaelectric.ota 2>/dev/null || echo STOPPED)\"\n"
                + "echo \"HSSS pid: $(pidof com.olaelectric.connectivityservice 2>/dev/null || echo STOPPED)\"\n"
                + "echo \"HPMS pid: $(pidof com.olaelectric.profilemanagerservice 2>/dev/null || echo STOPPED)\"\n"
                + "if command -v ss >/dev/null 2>&1; then\n"
                + "  echo \"MQTT 8883 sockets:\"; ss -tn 2>/dev/null | grep 8883 || echo '  (no active 8883 tcp socket)'\n"
                + "fi\n"
                + "echo \"Backups in " + BACKUP_ROOT + ": $(ls -1 " + BACKUP_ROOT + " 2>/dev/null | wc -l)\"\n";
    }

    /** Creates a verified, timestamped pre-change backup of manifest, mode, HPMS DB, /data/ola/secure and /data/ola/service. */
    public static String backupScript() {
        return "#!/system/bin/sh\n"
                + "set -e\n"
                + "TS=$(date +%Y%m%d_%H%M%S 2>/dev/null || echo backup)_$$\n"
                + "BDIR=\"" + BACKUP_ROOT + "/$TS\"\n"
                + "mkdir -p \"$BDIR\"\n"
                + "chmod 700 \"" + BACKUP_ROOT + "\" \"$BDIR\" 2>/dev/null || true\n"
                + "(getprop ro.serialno > \"$BDIR/ro_serialno.txt\") 2>/dev/null || true\n"
                + "(/system/bin/read-ta100-serial-id > \"$BDIR/ta100_id.txt\") 2>/dev/null || true\n"
                + "if [ -f /data/ola/v-manifest.json ]; then\n"
                + "  cp -a /data/ola/v-manifest.json \"$BDIR/v-manifest.json\"\n"
                + "  [ -s \"$BDIR/v-manifest.json\" ]\n"
                + "fi\n"
                + "if [ -f /data/ola/v-op-mode.json ]; then cp -a /data/ola/v-op-mode.json \"$BDIR/v-op-mode.json\"; fi\n"
                + "if [ -d /data/ola/secure ]; then mkdir -p \"$BDIR/secure\" && cp -a /data/ola/secure/. \"$BDIR/secure/\"; fi\n"
                + "if [ -d /data/ola/service ]; then mkdir -p \"$BDIR/service\" && cp -a /data/ola/service/. \"$BDIR/service/\"; fi\n"
                + "HPMS_DB=/data/data/com.olaelectric.profilemanagerservice/databases\n"
                + "if [ -d \"$HPMS_DB\" ]; then mkdir -p \"$BDIR/hpms_db\" && cp -a \"$HPMS_DB\"/. \"$BDIR/hpms_db/\"; fi\n"
                + "ln -sfn \"$BDIR\" \"" + BACKUP_ROOT + "/latest\" 2>/dev/null || echo \"$BDIR\" > \"" + BACKUP_ROOT + "/LATEST_DIR\"\n"
                + "echo \"BACKUP_OK:$BDIR\"\n";
    }

    /**
     * Builds the Cloud-Safe Profile &amp; Personal Data wipe script.
     * Strictly preserves HCCM, HSSS, /data/ola/secure, /data/ola/service,
     * /data/ola/v-manifest.json, Wi-Fi settings, cellular/APN config, and odometer.
     */
    public static String profileWipeScript(Options opts) {
        if (opts == null) {
            opts = new Options();
        }
        StringBuilder sb = new StringBuilder();
        sb.append(backupScript());
        sb.append("echo '=== CLOUD-SAFE PROFILE & DATA WIPE START ==='\n");
        sb.append("echo '[GUARD] Preserving HCCM, HSSS, /data/ola/secure, /data/ola/service, v-manifest.json, Wi-Fi & LTE'\n");

        if (opts.clearProfileDb) {
            sb.append(clearHpmsBlock("[1]"));
        }
        if (opts.clearUserDocs) {
            sb.append(clearUserDocsBlock("[2]"));
        }
        if (opts.clearNavAndNotifs) {
            sb.append(clearPackageListBlock("[3] Clearing Navigation (HOM), Notifications (HNFS) & Feature UI (HDUX)...",
                    USER_AND_NAV_PKGS));
        }
        if (opts.clearTempCaches) {
            sb.append(clearTempCachesBlock("[4]"));
        }
        if (opts.clearBluetoothPairs) {
            sb.append("echo '[5] Clearing paired companion Bluetooth devices (Wi-Fi & LTE untouched)...'\n");
            sb.append("pm clear com.android.bluetooth 2>/dev/null || true\n");
        }
        if (opts.restartHmi) {
            sb.append("echo '[6] Refreshing HMI UI cleanly (HCCM untouched)...'\n");
            sb.append("am force-stop com.olaelectric.hmiclient 2>/dev/null\n");
            sb.append("am force-stop com.olaelectric.hmi 2>/dev/null\n");
        }

        sb.append(cloudHealthCheckSnippet());
        sb.append("echo '=== CLOUD-SAFE PROFILE WIPE COMPLETE ==='\n");
        return sb.toString();
    }

    /**
     * Builds the Full Unprovisioned "No VIN, No Cloud" Ghost Reset script.
     * Backs up secure certs &amp; manifest first, wipes all rider/nav/docs/caches, clears
     * HCCM/HOTA/HDA/CANLOGGER/HVSM/HCS auth &amp; telemetry state, deletes v-manifest.json
     * (and optionally /data/ola/secure + /data/ola/service certs), while keeping HCCM/HOTA
     * packages enabled and poked alive so HOHS does not trigger reboot loops.
     */
    public static String ghostCloudWipeScript(boolean removeDeviceCerts) {
        return ghostCloudWipeScript(removeDeviceCerts, true);
    }

    // SOLA-PROV:4E4361DAE2 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    public static String ghostCloudWipeScript(boolean removeDeviceCerts, boolean takeBackup) {
        StringBuilder sb = new StringBuilder();
        if (takeBackup) {
            sb.append(backupScript());
        } else {
            sb.append("#!/system/bin/sh\n");
        }
        sb.append("echo '=== FULL GHOST RESET (NO VIN, NO CLOUD AUTH) ==='\n");
        sb.append("echo '[NOTE] Package enable state kept for HCCM & HOTA so HOHS watchdog does not reboot-loop.'\n");
        sb.append(clearHpmsBlock("[1]"));
        sb.append(clearUserDocsBlock("[2]"));
        sb.append(clearPackageListBlock("[3] Clearing Navigation, Notifications & Web UI...", USER_AND_NAV_PKGS));
        sb.append(clearTempCachesBlock("[4]"));
        sb.append("echo '[5] Clearing paired companion Bluetooth devices...'\n");
        sb.append("pm clear com.android.bluetooth 2>/dev/null || true\n");
        sb.append(clearPackageListBlock(
                "[6] Clearing all cloud authentication, MQTT, telemetry & OTA clients...",
                CLOUD_CLIENT_PKGS));
        sb.append("echo '[7] Removing /data/ola/v-manifest.json & OTA caches...'\n");
        sb.append("rm -f /data/ola/v-manifest.json 2>/dev/null\n");
        sb.append("rm -rf /data/ola/sw_update_cache/* /data/ola/anr/* /data/ola/tombstone/* /data/ola/otam_log/* 2>/dev/null\n");

        if (removeDeviceCerts) {
            sb.append("echo '[8] Removing /data/ola/secure/* & /data/ola/service/* (backed up in ").append(BACKUP_ROOT).append(")...'\n");
            sb.append("rm -rf /data/ola/secure/* /data/ola/service/* 2>/dev/null\n");
        } else {
            sb.append("echo '[8] Keeping /data/ola/secure & /data/ola/service files per option.'\n");
        }

        sb.append("echo '[9] Re-poking HCCM/HOTA services (unauthenticated) & refreshing HMI for HOHS compliance...'\n");
        sb.append("am force-stop com.olaelectric.hmiclient 2>/dev/null\n");
        sb.append("am force-stop com.olaelectric.hmi 2>/dev/null\n");
        sb.append("am startservice -a com.olaelectric.cloudconnectivitymanager.BIND 2>/dev/null || true\n");
        sb.append("am startservice -a com.olaelectric.ota.services.OTAManagerService.BIND 2>/dev/null || true\n");
        sb.append("sleep 1\n");
        sb.append(cloudHealthCheckSnippet());
        sb.append("echo '=== GHOST RESET COMPLETE (NO CLOUD CREDENTIALS ACTIVE) ==='\n");
        return sb.toString();
    }

    /**
     * Archives the given scooter backup directory plus current cloud/config state
     * as base64-encoded tar.gz so the phone can store an off-scooter copy.
     */
    public static String backupArchiveScript(String backupDir) {
        String prefix = BACKUP_ROOT + "/";
        if (backupDir == null || !backupDir.startsWith(prefix)
                || !backupDir.matches("/data/local/tmp/sola_backups/[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException("Invalid backup directory: " + backupDir);
        }
        return "#!/system/bin/sh\n"
                + "set -e\n"
                + "tar -czf - "
                + backupDir + " "
                + "/data/ola/v-manifest.json "
                + "/data/ola/v-op-mode.json "
                + "/data/ola/command_list.json "
                + "/data/ola/custom_mode_command.json "
                + "/data/ola/drivability.json "
                + "/data/ola/regen_command.json "
                + "/data/ola/secure "
                + "/data/ola/config "
                + "/data/data/com.olaelectric.cloudconnectivitymanager/shared_prefs "
                + "/data/data/com.olaelectric.cloudconnectivitymanager/databases "
                + "/data/data/com.olaelectric.cloudconnectivitymanager/files "
                + "/data/data/com.olaelectric.profilemanagerservice/shared_prefs "
                + "/data/data/com.olaelectric.profilemanagerservice/databases "
                + "/data/data/com.olaelectric.profilemanagerservice/files "
                + "/data/data/com.olaelectric.vehiclestatemanager/shared_prefs "
                + "2>/dev/null | base64 -w 0\n";
    }

    /** Clears HCCM/CCM app data and restarts its BIND service for HOHS watchdog safety. */
    public static String clearCcmScript() {
        return "#!/system/bin/sh\n"
                + "set -e\n"
                + "PKG=com.olaelectric.cloudconnectivitymanager\n"
                + "if ! pm list packages \"$PKG\" 2>/dev/null | grep -qx \"package:$PKG\"; then\n"
                + "  echo 'CCM not installed'\n"
                + "  exit 1\n"
                + "fi\n"
                + "am force-stop \"$PKG\" 2>/dev/null || true\n"
                + "pm clear \"$PKG\"\n"
                + "am startservice -a com.olaelectric.cloudconnectivitymanager.BIND 2>/dev/null || true\n"
                + "sleep 1\n"
                + "HCCM_PID=$(pidof \"$PKG\" 2>/dev/null || true)\n"
                + "echo \"CCM cleared (PID: ${HCCM_PID:-STOPPED})\"\n";
    }

    /** Deletes {@code /data/ola/v-manifest.json} without overwriting the pre-change backup. */
    public static String deleteManifestScript() {
        return "#!/system/bin/sh\n"
                + "set -e\n"
                + "if [ -f /data/ola/v-manifest.json ]; then\n"
                + "  rm -f /data/ola/v-manifest.json\n"
                + "  [ ! -f /data/ola/v-manifest.json ]\n"
                + "  echo 'REMOVED /data/ola/v-manifest.json'\n"
                + "else\n"
                + "  echo 'v-manifest.json already absent'\n"
                + "fi\n";
    }

    /** Restores {@code /data/ola/v-manifest.json}, {@code v-op-mode.json}, {@code /data/ola/secure/}, and {@code /data/ola/service/} from latest backup. */
    public static String restoreCloudAndManifestScript() {
        return "#!/system/bin/sh\n"
                + "set -e\n"
                + "LATEST=\"" + BACKUP_ROOT + "/latest\"\n"
                + "if [ ! -d \"$LATEST\" ] && [ -f \"" + BACKUP_ROOT + "/LATEST_DIR\" ]; then\n"
                + "  LATEST=$(cat \"" + BACKUP_ROOT + "/LATEST_DIR\")\n"
                + "fi\n"
                + "RESTORED=0\n"
                + "if [ -f \"$LATEST/v-manifest.json\" ]; then\n"
                + "  cp -a \"$LATEST/v-manifest.json\" /data/ola/v-manifest.json\n"
                + "  chmod 644 /data/ola/v-manifest.json\n"
                + "  echo \"RESTORED /data/ola/v-manifest.json from $LATEST\"\n"
                + "  cat /data/ola/v-manifest.json\n"
                + "  echo ''\n"
                + "  RESTORED=1\n"
                + "fi\n"
                + "if [ -f \"$LATEST/v-op-mode.json\" ]; then\n"
                + "  cp -a \"$LATEST/v-op-mode.json\" /data/ola/v-op-mode.json\n"
                + "  chmod 644 /data/ola/v-op-mode.json\n"
                + "  echo \"RESTORED /data/ola/v-op-mode.json from $LATEST\"\n"
                + "fi\n"
                + "if [ -d \"$LATEST/secure\" ] && [ \"$(ls -A \"$LATEST/secure\" 2>/dev/null)\" ]; then\n"
                + "  mkdir -p /data/ola/secure\n"
                + "  cp -a \"$LATEST/secure/.\" /data/ola/secure/\n"
                + "  echo \"RESTORED /data/ola/secure from $LATEST/secure\"\n"
                + "  RESTORED=1\n"
                + "fi\n"
                + "if [ -d \"$LATEST/service\" ] && [ \"$(ls -A \"$LATEST/service\" 2>/dev/null)\" ]; then\n"
                + "  mkdir -p /data/ola/service\n"
                + "  cp -a \"$LATEST/service/.\" /data/ola/service/\n"
                + "  echo \"RESTORED /data/ola/service from $LATEST/service\"\n"
                + "  RESTORED=1\n"
                + "fi\n"
                + "if [ \"$RESTORED\" -eq 0 ]; then\n"
                + "  echo 'ERROR: No backed-up manifest/certs found in " + BACKUP_ROOT + "'\n"
                + "  exit 1\n"
                + "fi\n"
                + "echo 'RESTORE_OK'\n";
    }

    /** Reads the VIN stored in the latest backup's {@code v-manifest.json}, or empty output if none. */
    public static String readLatestBackupManifestScript() {
        return "#!/system/bin/sh\n"
                + "LATEST=\"" + BACKUP_ROOT + "/latest\"\n"
                + "if [ ! -f \"$LATEST/v-manifest.json\" ] && [ -f \"" + BACKUP_ROOT + "/LATEST_DIR\" ]; then\n"
                + "  LATEST=$(cat \"" + BACKUP_ROOT + "/LATEST_DIR\")\n"
                + "fi\n"
                + "[ -f \"$LATEST/v-manifest.json\" ] && cat \"$LATEST/v-manifest.json\" || true\n";
    }

    // SOLA-PROV:4E4361DAE2 | Sola proprietary code; reuse requires written permission (see LICENSE).
    public static String cloudHealthCheckScript() {
        return "#!/system/bin/sh\n" + cloudHealthCheckSnippet();
    }

    private static String clearHpmsBlock(String tag) {
        return "echo '" + tag + " Clearing HPMS rider profiles, passcodes, registration & map token...'\n"
                + "am force-stop com.olaelectric.profilemanagerservice 2>/dev/null\n"
                + "pm clear com.olaelectric.profilemanagerservice 2>/dev/null || "
                + "rm -rf /data/data/com.olaelectric.profilemanagerservice/databases/* "
                + "/data/data/com.olaelectric.profilemanagerservice/shared_prefs/* "
                + "/data/data/com.olaelectric.profilemanagerservice/cache/*\n"
                + "am force-stop com.olaelectric.vehiclerangeservice 2>/dev/null\n";
    }

    private static String clearUserDocsBlock(String tag) {
        return "echo '" + tag + " Removing personal rider docs under /data/ola/docs (keeping VEHICLE)...'\n"
                + "if [ -d /data/ola/docs ]; then\n"
                + "  for entry in /data/ola/docs/*; do\n"
                + "    [ -e \"$entry\" ] || continue\n"
                + "    case \"$entry\" in\n"
                + "      */VEHICLE) echo \"  keeping $entry\" ;;\n"
                + "      *) rm -rf \"$entry\" && echo \"  removed $entry\" ;;\n"
                + "    esac\n"
                + "  done\n"
                + "fi\n";
    }

    private static String clearTempCachesBlock(String tag) {
        return "echo '" + tag + " Removing temp OTA/diag artifacts (preserving config/ & dgs/)...'\n"
                + "rm -f /data/ola/update.zip /data/ola/ota_command.sh 2>/dev/null\n"
                + "rm -rf /data/ola/E2* /data/ola/BLE* /data/ola/sys_logs/* 2>/dev/null\n";
    }

    private static String clearPackageListBlock(String header, String[] pkgs) {
        StringBuilder sb = new StringBuilder();
        sb.append("echo '").append(header).append("'\n");
        sb.append("for pkg in");
        for (String pkg : pkgs) {
            sb.append(' ').append(pkg);
        }
        sb.append("; do\n");
        sb.append("  if pm list packages \"$pkg\" 2>/dev/null | grep -q \"$pkg\"; then\n");
        sb.append("    am force-stop \"$pkg\" 2>/dev/null\n");
        sb.append("    pm clear \"$pkg\" 2>/dev/null\n");
        sb.append("    echo \"  cleared $pkg\"\n");
        sb.append("  fi\n");
        sb.append("done\n");
        return sb.toString();
    }

    private static String cloudHealthCheckSnippet() {
        return "echo '--- Cloud Connectivity Verification ---'\n"
                + "HCCM_PID=$(pidof com.olaelectric.cloudconnectivitymanager 2>/dev/null)\n"
                + "HOTA_PID=$(pidof com.olaelectric.ota 2>/dev/null)\n"
                + "HSSS_PID=$(pidof com.olaelectric.connectivityservice 2>/dev/null)\n"
                + "SEC_CNT=$(ls -1 /data/ola/secure 2>/dev/null | wc -l)\n"
                + "SVC_CNT=$(ls -1 /data/ola/service 2>/dev/null | wc -l)\n"
                + "MANIFEST_OK=MISSING\n"
                + "[ -f /data/ola/v-manifest.json ] && MANIFEST_OK=PRESENT\n"
                + "echo \"HCCM PID:      ${HCCM_PID:-STOPPED}\"\n"
                + "echo \"HOTA PID:      ${HOTA_PID:-STOPPED}\"\n"
                + "echo \"HSSS PID:      ${HSSS_PID:-STOPPED}\"\n"
                + "echo \"Secure certs:  $SEC_CNT file(s)\"\n"
                + "echo \"Service certs: $SVC_CNT file(s)\"\n"
                + "echo \"v-manifest:    $MANIFEST_OK\"\n"
                + "if command -v ss >/dev/null 2>&1; then\n"
                + "  ss -tn 2>/dev/null | grep 8883 || echo 'MQTT 8883:     no active TCP socket'\n"
                + "fi\n"
                + "echo \"Routes:\"; ip route 2>/dev/null | head -n 5\n";
    }
}
