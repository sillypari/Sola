/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:4CDAED51A9 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import dev.sola.core.Live;
import dev.sola.core.Msg;
import dev.sola.core.Rpc;
import dev.sola.core.SeedKey;
import dev.sola.core.UdsClient;
import dev.sola.core.VehicleInfo;
import dev.sola.core.VehicleReset;
import dev.sola.core.VinDecoder;

/**
 * Validated Factory Profile Wipe, Full Cloud Auth Wipe, &amp; VCU VIN Reset controller (Sola v1.0.5-dev).
 *
 * <p>Supports both:
 * <ul>
 *   <li>Cloud-Safe Profile Wipe (keeps HCCM, HSSS, /data/ola/secure, v-manifest.json intact).</li>
 *   <li>Full Ghost Wipe ("No VIN, No Cloud" — backs up &amp; clears cloud auth clients,
 *       v-manifest.json, mTLS certs, and zeroes VCU CAN VIN 2E F1 90 while keeping HOHS happy).</li>
 * </ul>
 * Zero emojis.
 */
public final class ResetTab implements Tab, Bus.Listener {

    private final Activity activity;
    private final Conn conn;
    private final Bus bus;
    private final LinearLayout content;

    // SOLA-PROV:4CDAED51A9 | Sola proprietary code; reuse requires written permission (see LICENSE).
    private TextView tvCloudStatus;
    private TextView tvVcuVin;
    private TextView tvManifestVin;
    private TextView tvBackupStatus;
    private TextView tvCloudPin;
    private ProgressBar busyBar;
    private TextView console;

    private final Button[] segmentBtns = new Button[3];
    private final View[] sectionPanels = new View[3];
    private int selectedSegment = 0;

    private CompoundButton cbProfileDb;
    private CompoundButton cbUserDocs;
    private CompoundButton cbNavNotifs;
    private CompoundButton cbTempCaches;
    private CompoundButton cbBtPairs;
    private CompoundButton cbDeleteManifest;
    private CompoundButton cbGhostRemoveCerts;
    private EditText etRestoreVin;

    private volatile boolean busy = false;
    private String lastVcuVin = "";
    private String lastManifestVin = "";
    private final SimpleDateFormat tsFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

    public ResetTab(Activity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;
        this.content = Ui.column(activity);

        buildUi();
    }

    private void buildUi() {
        // 1. Service State Card
        LinearLayout statusCard = Ui.card(activity);
        statusCard.addView(Ui.cardHeader(activity, R.drawable.ic_service_chip, "Service State"));

        LinearLayout strip = Ui.row(activity);
        LinearLayout cardCloud = Ui.subCard(activity, "Cloud Status", "Guarded", Ui.POSITIVE);
        tvCloudStatus = (TextView) cardCloud.getChildAt(1);

        LinearLayout cardBackup = Ui.subCard(activity, "Backup", "Ready", Ui.MUTED);
        tvBackupStatus = (TextView) cardBackup.getChildAt(1);

        strip.addView(cardCloud);
        strip.addView(hGap(8));
        strip.addView(cardBackup);
        statusCard.addView(strip);

        statusCard.addView(Ui.space(activity, 12));

        LinearLayout vinRow = Ui.row(activity);
        LinearLayout vcuBox = Ui.column(activity);
        vcuBox.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        vcuBox.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        TextView vinLbl = Ui.text(activity, "VCU CAN VIN (22 F1 90)", 11f, Ui.MUTED);
        vinLbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvVcuVin = Ui.text(activity, Ui.DASH, 12.5f, Ui.TEXT);
        tvVcuVin.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvVcuVin.setSingleLine(true);
        tvVcuVin.setPadding(0, Ui.dp(activity, 3), 0, 0);
        vcuBox.addView(vinLbl);
        vcuBox.addView(tvVcuVin);
        vinRow.addView(vcuBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        vinRow.addView(hGap(8));

        LinearLayout manifestCard = Ui.column(activity);
        manifestCard.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        manifestCard.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        TextView manLbl = Ui.text(activity, "Manifest VIN", 11f, Ui.MUTED);
        manLbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvManifestVin = Ui.text(activity, Ui.DASH, 12.5f, Ui.TEXT);
        tvManifestVin.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvManifestVin.setSingleLine(true);
        tvManifestVin.setPadding(0, Ui.dp(activity, 3), 0, 0);
        manifestCard.addView(manLbl);
        manifestCard.addView(tvManifestVin);
        vinRow.addView(manifestCard, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusCard.addView(vinRow);

        busyBar = Ui.progressBar(activity);
        busyBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 6));
        bp.topMargin = Ui.dp(activity, 10);
        statusCard.addView(busyBar, bp);

        statusCard.addView(Ui.space(activity, 12));
        Button btnAudit = Ui.button(activity, "Audit Scooter State", v -> runAudit());
        statusCard.addView(btnAudit, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        content.addView(statusCard);

        content.addView(Ui.space(activity, 12));

        // 2. Segmented Mode Bar (Uniform recessed segmented bar)
        LinearLayout segmentRow = Ui.segmentedContainer(activity);
        String[] segLabels = {"Profile Reset", "VIN & Backup", "Blank VCU"};
        for (int i = 0; i < segLabels.length; i++) {
            final int idx = i;
            Button seg = Ui.segmentButton(activity, segLabels[i], v -> selectSegment(idx));
            segmentBtns[i] = seg;
            segmentRow.addView(seg, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f));
        }
        content.addView(segmentRow);
        content.addView(Ui.space(activity, 12));

        // Panel 0: Cloud-Safe Profile Reset
        LinearLayout profilePanel = Ui.column(activity);
        LinearLayout profileCard = Ui.card(activity);
        profileCard.addView(Ui.cardHeader(activity, R.drawable.ic_restore_data, "Profile Reset"));

        TextView guardNote = Ui.note(activity,
                "Wipes rider data. Keeps certs, manifest, Wi-Fi, LTE, and odo.");
        guardNote.setLineSpacing(0, 1.25f);
        guardNote.setPadding(0, 0, 0, Ui.dp(activity, 8));
        profileCard.addView(guardNote);

        LinearLayout scopeBox = Ui.column(activity);
        cbProfileDb = makeSwitch(scopeBox, "Rider Profile & Passcode", true);
        cbUserDocs = makeSwitch(scopeBox, "Personal Documents", true);
        cbNavNotifs = makeSwitch(scopeBox, "Navigation & Notifications", true);
        cbTempCaches = makeSwitch(scopeBox, "OTA, BLE & Diagnostic Caches", true);
        cbBtPairs = makeSwitch(scopeBox, "Paired Bluetooth Phones", true);
        profileCard.addView(scopeBox);

        profileCard.addView(Ui.space(activity, 12));
        Button btnWipe = Ui.accent(activity, "Wipe Rider Profile", v -> confirmProfileWipe());
        profileCard.addView(btnWipe, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        profilePanel.addView(profileCard);
        sectionPanels[0] = profilePanel;
        content.addView(profilePanel);

        // Panel 1: VCU VIN & Cloud Backups
        LinearLayout vinPanel = Ui.column(activity);
        LinearLayout vinCard = Ui.card(activity);
        vinCard.addView(Ui.cardHeader(activity, R.drawable.ic_vcu_vin, "VCU VIN"));

        TextView vinWarn = Ui.note(activity,
                "Writes DID F190 and v-manifest.json. Backs up before writing.");
        vinWarn.setLineSpacing(0, 1.25f);
        vinWarn.setPadding(0, 0, 0, Ui.dp(activity, 10));
        vinCard.addView(vinWarn);

        LinearLayout restoreRow = Ui.row(activity);
        etRestoreVin = Ui.inputField(activity, "Enter 17-char VIN", true);
        etRestoreVin.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        etRestoreVin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        etRestoreVin.setFilters(new InputFilter[]{
                new InputFilter.AllCaps(),
                new InputFilter.LengthFilter(17)
        });

        Button btnWriteVin = Ui.accent(activity, "Write VIN", v -> confirmCustomVinWrite());
        restoreRow.addView(etRestoreVin, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1.8f));
        restoreRow.addView(hGap(8));
        restoreRow.addView(btnWriteVin, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        vinCard.addView(restoreRow);

        vinCard.addView(Ui.space(activity, 12));

        LinearLayout manifestBox = Ui.column(activity);
        cbDeleteManifest = makeSwitch(manifestBox, "Delete v-manifest.json & Reset BMS on Zero-VIN", true);
        vinCard.addView(manifestBox);

        vinCard.addView(Ui.space(activity, 12));

        LinearLayout vinActionRow = Ui.row(activity);
        Button btnReadVin = Ui.button(activity, "Read CAN VIN", v -> readCanVin());
        Button btnZeroVin = Ui.danger(activity, "Zero VCU VIN", v -> confirmZeroVin());
        vinActionRow.addView(btnReadVin, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        vinActionRow.addView(hGap(8));
        vinActionRow.addView(btnZeroVin, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        vinCard.addView(vinActionRow);
        vinPanel.addView(vinCard);

        vinPanel.addView(Ui.space(activity, 12));

        LinearLayout backupCard = Ui.card(activity);
        backupCard.addView(Ui.cardHeader(activity, R.drawable.ic_restore_data, "Cloud Backups"));
        TextView backupNote = Ui.note(activity,
                "Snapshot or restore v-manifest.json and /data/ola/secure service certificates in "
                        + VehicleReset.BACKUP_ROOT + ".");
        backupNote.setLineSpacing(0, 1.25f);
        backupNote.setPadding(0, 0, 0, Ui.dp(activity, 12));
        backupCard.addView(backupNote);

        LinearLayout backupRow = Ui.row(activity);
        Button btnBackupNow = Ui.button(activity, "Save Backup", v -> runBackupOnly());
        Button btnRestoreCloud = Ui.button(activity, "Restore Cloud", v -> restoreBackupCloud());
        backupRow.addView(btnBackupNow, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        backupRow.addView(hGap(8));
        backupRow.addView(btnRestoreCloud, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        backupCard.addView(backupRow);
        vinPanel.addView(backupCard);

        sectionPanels[1] = vinPanel;
        content.addView(vinPanel);

        // Panel 2: Full Unprovisioned Blank
        LinearLayout blankPanel = Ui.column(activity);
        LinearLayout blankCard = Ui.card(activity);
        blankCard.addView(Ui.cardHeader(activity, R.drawable.ic_blank_vcu, "Blank Vehicle Controller",
                Ui.pin(activity, "Destructive", Ui.ERROR)));

        TextView ghostDesc = Ui.note(activity,
                "Clears cloud auth, rider data, manifest, and CAN VIN after backup.");
        ghostDesc.setLineSpacing(0, 1.25f);
        ghostDesc.setPadding(0, 0, 0, Ui.dp(activity, 8));
        blankCard.addView(ghostDesc);

        LinearLayout certBox = Ui.column(activity);
        cbGhostRemoveCerts = makeSwitch(certBox, "Also Wipe Security & Service Certs", true);
        blankCard.addView(certBox);

        blankCard.addView(Ui.space(activity, 12));
        Button btnGhostWipe = Ui.danger(activity, "Blank VCU", v -> confirmGhostReset());
        blankCard.addView(btnGhostWipe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 44)));
        blankPanel.addView(blankCard);
        sectionPanels[2] = blankPanel;
        content.addView(blankPanel);

        selectSegment(0);

        content.addView(Ui.space(activity, 12));

        // 3. Activity Log
        LinearLayout logCard = Ui.card(activity);
        LinearLayout logActions = Ui.row(activity);
        TextView copyLog = Ui.text(activity, "Copy", 12f, Ui.PRIMARY);
        copyLog.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        copyLog.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 4), Ui.dp(activity, 6), Ui.dp(activity, 4));
        copyLog.setOnClickListener(v -> {
            CharSequence txt = console.getText();
            if (txt == null || txt.length() == 0 || "No output yet.".contentEquals(txt)) {
                Toast.makeText(activity, "No log to copy", Toast.LENGTH_SHORT).show();
                return;
            }
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("SOLA activity log", txt));
                Toast.makeText(activity, "Log copied", Toast.LENGTH_SHORT).show();
            }
        });
        TextView clearLog = Ui.text(activity, "Clear", 12f, Ui.MUTED);
        clearLog.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clearLog.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 4), Ui.dp(activity, 2), Ui.dp(activity, 4));
        clearLog.setOnClickListener(v -> {
            console.setText("No output yet.");
            console.setTextColor(Ui.DIM);
        });
        logActions.addView(copyLog);
        logActions.addView(hGap(6));
        logActions.addView(clearLog);
        logCard.addView(Ui.cardHeader(activity, R.drawable.ic_terminal, "Activity Log", logActions));
        console = Ui.terminalBox(activity, "No output yet.", 4);
        logCard.addView(Ui.terminalViewport(activity, console, 280), new LinearLayout.LayoutParams(-1, -2));
        content.addView(logCard);
    }

    private void selectSegment(int index) {
        selectedSegment = index;
        for (int i = 0; i < segmentBtns.length; i++) {
            boolean active = i == selectedSegment;
            Ui.styleSegment(segmentBtns[i], active);
            sectionPanels[i].setVisibility(active ? View.VISIBLE : View.GONE);
        }
    }

    // --------------------------------------------------------------- Actions

    private void runAudit() {
        if (!requireReady()) return;
        setBusy(true);
        appendLog("Running read-only VCU & cloud audit…");
        conn.run(rpc -> rpc.runScript("sola-audit.sh", VehicleReset.auditScript(), 25_000), (val, err) -> {
            setBusy(false);
            if (err != null) {
                appendLog("ERROR: " + err.getMessage());
                return;
            }
            appendLog(val);
            parseAuditMarkers(val);
        });
    }

    private void runBackupOnly() {
        if (!requireReady()) return;
        setBusy(true);
        appendLog("Saving verified timestamped VCU & manifest backup…");
        conn.run(rpc -> {
            String out = rpc.runScriptChecked("sola-backup.sh", VehicleReset.backupScript(), 25_000);
            if (!out.contains("BACKUP_OK:")) {
                throw new IllegalStateException("Backup did not confirm BACKUP_OK");
            }
            return out;
        }, (val, err) -> {
            setBusy(false);
            if (err != null) {
                tvBackupStatus.setText("Failed");
                tvBackupStatus.setTextColor(Ui.ERROR);
                appendLog("BACKUP ERROR: " + err.getMessage());
            } else {
                appendLog(val);
                tvBackupStatus.setText("Saved");
                tvBackupStatus.setTextColor(Ui.POSITIVE);
            }
        });
    }

    // SOLA-PROV:4CDAED51A9 | Sola proprietary code; reuse requires written permission (see LICENSE).
    private void confirmProfileWipe() {
        if (!requireReady()) return;
        Ui.confirmDialog(activity, "Wipe Rider Profile?",
                "Back up current files to " + VehicleReset.BACKUP_ROOT
                        + " and clear the selected rider profile, passcode, documents, navigation history, and caches.\n\n"
                        + "Preserved untouched: HCCM, HSSS, security certs, v-manifest.json, Wi-Fi, LTE & odometer.",
                "Cancel", "Wipe Safely", true, this::executeProfileWipe);
    }

    private void executeProfileWipe() {
        VehicleReset.Options opts = new VehicleReset.Options();
        opts.clearProfileDb = cbProfileDb.isChecked();
        opts.clearUserDocs = cbUserDocs.isChecked();
        opts.clearNavAndNotifs = cbNavNotifs.isChecked();
        opts.clearTempCaches = cbTempCaches.isChecked();
        opts.clearBluetoothPairs = cbBtPairs.isChecked();

        setBusy(true);
        appendLog("Starting Cloud-Safe Profile & Data Wipe…");
        conn.run(rpc -> rpc.runScript("sola-profile-wipe.sh", VehicleReset.profileWipeScript(opts), 45_000),
                (val, err) -> {
                    setBusy(false);
                    if (err != null) {
                        tvBackupStatus.setText("Failed");
                        tvBackupStatus.setTextColor(Ui.ERROR);
                        showErrorDialog("Profile wipe failed", err.getMessage());
                    } else {
                        appendLog(val);
                        parseAuditMarkers(val);
                        if (val != null && val.contains("BACKUP_OK:")) {
                            tvBackupStatus.setText("Saved");
                            tvBackupStatus.setTextColor(Ui.POSITIVE);
                        } else {
                            tvBackupStatus.setText("Check log");
                            tvBackupStatus.setTextColor(Ui.WARNING);
                        }
                    }
                });
    }

    private void confirmGhostReset() {
        if (!requireReady()) return;
        boolean removeCerts = cbGhostRemoveCerts.isChecked();
        confirmWithBackupPrompt("Blank VCU",
                "Zero the VCU VIN, provision zero, wipe rider/cloud auth data, delete v-manifest.json"
                        + (removeCerts ? ", remove service certificates" : "")
                        + ", and reset BMS.",
                "Blank VCU", (backupFirst, target) -> executeGhostReset(removeCerts, backupFirst, target));
    }

    private void executeGhostReset(boolean removeCerts, boolean backupFirst, Rpc target) {
        setBusy(true);
        appendLog("Starting FULL Blank VCU (Official zero + manifest/cloud wipe)…");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            if (backupFirst) {
                String backupOut = rpc.runScriptChecked("sola-ghost-prebackup.sh", VehicleReset.backupScript(), 20_000);
                if (!backupOut.contains("BACKUP_OK:")) {
                    throw new IllegalStateException("Pre-change backup did not confirm BACKUP_OK; aborting reset.");
                }
                activity.runOnUiThread(() -> {
                    appendLog(backupOut);
                    tvBackupStatus.setText("Saved");
                    tvBackupStatus.setTextColor(Ui.POSITIVE);
                });
            }

            // 2. Zero VCU CAN VIN via UDS 2E F1 90 + 10 01 + DataFlash settle
            UdsClient.FrameSource source = bus != null && bus.isStreaming()
                    ? bus.frameSource()
                    : UdsClient.rpcStreamSource(rpc);
            if (bus != null) bus.pauseDiagnosticAndWait();
            String verifiedVin;
            String bmsResetNote;
            try {
                rpc.initCan(new int[]{0x003, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId,
                        SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId});
                verifiedVin = UdsClient.writeVcuVin(
                        UdsClient.rpcSender(rpc),
                        source,
                        VehicleReset.ZERO_VIN,
                        msg -> activity.runOnUiThread(() -> appendLog(msg))
                );
                final String vcuDone = verifiedVin;
                activity.runOnUiThread(() -> updateVcuVinDisplay(vcuDone));

                // 3. Provision zero VIN over gRPC before deleting manifest, matching official flow
                try {
                    Msg.Response prov = rpc.provisionVin(VehicleReset.ZERO_VIN, 15_000);
                    activity.runOnUiThread(() -> appendLog("ProvisionVin (zero): " + prov));
                } catch (Exception provErr) {
                    activity.runOnUiThread(() -> appendLog(
                            "WARNING: ProvisionVin (zero) unavailable/failed (" + provErr.getMessage()
                                    + "); continuing with manifest removal."));
                }

                // 4. Clear cloud auth clients, profile DB, docs, manifest & certs (without overwriting pre-backup)
                String wipeOut = rpc.runScriptChecked("sola-ghost-wipe.sh",
                        VehicleReset.ghostCloudWipeScript(removeCerts, false), 60_000);

                // 5. Trigger BMS HardReset (10 03 -> 27 01/02 -> 11 01), matching official reset branch
                bmsResetNote = runBestEffortBmsReset(rpc, source);
                return new String[]{verifiedVin, wipeOut, bmsResetNote};
            } finally {
                if (bus != null) bus.setUdsPaused(false);
            }
        }, (res, err) -> {
            setBusy(false);
            if (err != null) {
                showErrorDialog("Blank VCU failed", err.getMessage());
                return;
            }
            updateVcuVinDisplay(res[0]);
            updateManifestVinDisplay("(deleted)");
            appendLog(res[1]);
            appendLog(res[2]);
            parseAuditMarkers(res[1]);
            setCloudBadge("Unprovisioned", Ui.WARNING);
            promptScooterReboot("Blank VCU complete",
                    "VCU VIN zeroed, v-manifest.json deleted, and cloud data cleared. Reboot scooter now?");
        });
    }

    private void readCanVin() {
        if (!requireReady()) return;
        setBusy(true);
        appendLog("Reading VCU VIN via CAN 0x786 → 0x7B0 (UDS 22 F1 90)…");
        conn.run(rpc -> {
            UdsClient.FrameSource source = bus != null && bus.isStreaming()
                    ? bus.frameSource()
                    : UdsClient.rpcStreamSource(rpc);
            if (bus != null) bus.pauseDiagnosticAndWait();
            try {
                rpc.initCan(new int[]{SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId});
                return UdsClient.readVin(UdsClient.rpcSender(rpc), source);
            } finally {
                if (bus != null) bus.setUdsPaused(false);
            }
        }, (vin, err) -> {
            setBusy(false);
            if (err != null) {
                appendLog("CAN VIN read failed: " + err.getMessage());
                return;
            }
            updateVcuVinDisplay(vin);
            appendLog("VCU CAN VIN (22 F1 90): " + vin);
        });
    }

    private void confirmZeroVin() {
        if (!requireReady()) return;
        boolean officialWipe = cbDeleteManifest.isChecked();
        String scope = officialWipe
                ? "Write 00000000000000000 to VCU (2E F1 90), provision zero VIN, delete /data/ola/v-manifest.json, and send BMS HardReset (official flow)."
                : "Write 00000000000000000 to VCU (2E F1 90) and provision zero VIN while leaving v-manifest.json on disk.";
        confirmWithBackupPrompt("Reset VCU VIN", scope, "Reset VIN",
                (backupFirst, target) -> writeVinSequence(
                        VehicleReset.ZERO_VIN, true, officialWipe, officialWipe, backupFirst, target));
    }

    private void confirmCustomVinWrite() {
        if (!requireReady()) return;
        String candidate = VinDecoder.normalizeVin(etRestoreVin.getText().toString());
        etRestoreVin.setText(candidate);
        String error = VinDecoder.validationError(candidate);
        if (error != null) {
            appendLog("ABORTED: " + error);
            Ui.infoDialog(activity, "Invalid VIN", error, "OK");
            return;
        }
        confirmWithBackupPrompt("Write VCU VIN",
                "Write " + candidate + " to VCU (2E F1 90 + 10 01 commit), then call ProvisionVin to update /data/ola/v-manifest.json and reboot.",
                "Write VIN",
                (backupFirst, target) -> writeVinSequence(candidate, false, false, false, backupFirst, target));
    }

    private void writeVinSequence(String targetVin, boolean isZeroReset,
                                  boolean removeManifestAfter, boolean bmsHardResetAfter,
                                  boolean backupFirst, Rpc target) {
        setBusy(true);
        appendLog("Starting official-aligned VIN write (" + targetVin + ")"
                + (backupFirst ? " with pre-change backup…" : " (without backup per choice)…"));
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            if (backupFirst) {
                String backupOut = rpc.runScriptChecked("sola-previn-backup.sh", VehicleReset.backupScript(), 20_000);
                if (!backupOut.contains("BACKUP_OK:")) {
                    throw new IllegalStateException("Pre-change backup did not confirm BACKUP_OK; aborting VIN write.");
                }
                activity.runOnUiThread(() -> {
                    appendLog(backupOut);
                    tvBackupStatus.setText("Saved");
                    tvBackupStatus.setTextColor(Ui.POSITIVE);
                });
            }

            UdsClient.FrameSource source = bus != null && bus.isStreaming()
                    ? bus.frameSource()
                    : UdsClient.rpcStreamSource(rpc);
            if (bus != null) bus.pauseDiagnosticAndWait();
            String verified;
            String manifestAfter = "";
            String bmsNote = "";
            try {
                rpc.initCan(new int[]{0x003, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId,
                        SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId});
                verified = UdsClient.writeVcuVin(
                        UdsClient.rpcSender(rpc),
                        source,
                        targetVin,
                        msg -> activity.runOnUiThread(() -> appendLog(msg))
                );
                final String vcuDone = verified;
                activity.runOnUiThread(() -> updateVcuVinDisplay(vcuDone));

                // Official app step: ProvisionVin(vin) to sync SOM manifest & cloud identity
                if (isZeroReset) {
                    try {
                        Msg.Response prov = rpc.provisionVin(targetVin, 15_000);
                        activity.runOnUiThread(() -> appendLog("ProvisionVin (" + targetVin + "): " + prov));
                    } catch (Exception provErr) {
                        activity.runOnUiThread(() -> appendLog(
                                "WARNING: ProvisionVin (zero) unavailable/failed (" + provErr.getMessage() + ")."));
                    }
                } else {
                    Msg.Response prov;
                    try {
                        prov = rpc.provisionVin(targetVin, 15_000);
                    } catch (Exception provErr) {
                        throw new IllegalStateException("VCU DID F190 was updated to " + verified
                                + ", but ProvisionVin failed: " + provErr.getMessage()
                                + " (VCU and v-manifest.json may be out of sync).", provErr);
                    }
                    activity.runOnUiThread(() -> appendLog("ProvisionVin (" + targetVin + "): " + prov));
                    if (!prov.ok()) {
                        throw new IllegalStateException("VCU DID F190 was updated to " + verified
                                + ", but ProvisionVin returned " + prov
                                + " (VCU and v-manifest.json may be out of sync).");
                    }
                }

                if (removeManifestAfter) {
                    String rmOut = rpc.runScriptChecked("sola-rm-manifest.sh",
                            VehicleReset.deleteManifestScript(), 15_000);
                    activity.runOnUiThread(() -> appendLog(rmOut));
                    manifestAfter = "(deleted)";
                } else {
                    try {
                        String idJson = rpc.vehicleIdentifiers(5_000);
                        String manVin = VehicleInfo.vinFromManifest(idJson);
                        manifestAfter = manVin.isEmpty() ? targetVin : manVin;
                    } catch (Exception ignored) {
                        manifestAfter = targetVin;
                    }
                }

                if (bmsHardResetAfter) {
                    bmsNote = runBestEffortBmsReset(rpc, source);
                }
            } finally {
                if (bus != null) bus.setUdsPaused(false);
            }
            return new String[]{verified, manifestAfter, bmsNote};
        }, (res, err) -> {
            setBusy(false);
            if (err != null) {
                showErrorDialog("VIN operation failed", err.getMessage());
                return;
            }
            String verifiedVin = res[0];
            String manifestVin = res[1];
            String bmsNote = res[2];
            updateVcuVinDisplay(verifiedVin);
            updateManifestVinDisplay(manifestVin);
            if (!bmsNote.isEmpty()) appendLog(bmsNote);
            appendLog("SUCCESS: VCU DID F190 verified as " + verifiedVin + " (Manifest: " + manifestVin + ")");

            if (isZeroReset) {
                setCloudBadge(removeManifestAfter ? "Unprovisioned" : "Zeroed", Ui.WARNING);
                promptScooterReboot("Zero VIN complete",
                        "VCU VIN zeroed" + (removeManifestAfter ? " and v-manifest.json deleted" : "")
                                + ". Reboot scooter now so all controllers reload cleanly?");
            } else {
                refreshIdentityBadge();
                promptScooterReboot("VIN provisioned",
                        "VCU DID F190 verified and v-manifest.json provisioned as " + verifiedVin
                                + ".\n\nReboot scooter now so MoveOS services apply the new VIN?");
            }
        });
    }

    private void restoreBackupCloud() {
        if (!requireReady()) return;
        setBusy(true);
        appendLog("Inspecting latest backup before restoring…");
        conn.run(rpc -> rpc.runScriptChecked("sola-read-backup.sh",
                VehicleReset.readLatestBackupManifestScript(), 10_000), (manifestJson, err) -> {
            setBusy(false);
            if (err != null) {
                appendLog("Could not read latest backup: " + err.getMessage());
                return;
            }
            String backedVin = VehicleInfo.vinFromManifest(manifestJson);
            String vinLine = backedVin.isEmpty()
                    ? "Backup manifest has no VIN (certs only)."
                    : "Backup manifest VIN: " + backedVin + "\nIf VCU CAN VIN differs, SOLA will write and provision " + backedVin + " to keep VCU and manifest in sync.";
            Ui.reviewVehicleChange(activity, conn, "Restore cloud backup",
                    "Restore /data/ola/v-manifest.json, v-op-mode.json, /data/ola/secure, and /data/ola/service from "
                            + VehicleReset.BACKUP_ROOT + ".\n\n" + vinLine,
                    "Restore", target -> executeRestoreCloud(backedVin, target));
        });
    }

    private void executeRestoreCloud(String backedVin, Rpc target) {
        setBusy(true);
        appendLog("Restoring v-manifest.json, v-op-mode.json & certs from latest backup…");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            String out = rpc.runScriptChecked("sola-restore-cloud.sh",
                    VehicleReset.restoreCloudAndManifestScript(), 25_000);
            if (!out.contains("RESTORE_OK")) {
                throw new IllegalStateException("Restore script did not confirm RESTORE_OK");
            }
            String restoredManifestVin = VehicleInfo.vinFromManifest(out);
            if (restoredManifestVin.isEmpty()) restoredManifestVin = backedVin;

            String finalVcuVin = "";
            if (!restoredManifestVin.isEmpty() && !VehicleReset.ZERO_VIN.equals(restoredManifestVin)) {
                UdsClient.FrameSource source = bus != null && bus.isStreaming()
                        ? bus.frameSource()
                        : UdsClient.rpcStreamSource(rpc);
                if (bus != null) bus.pauseDiagnosticAndWait();
                try {
                    rpc.initCan(new int[]{0x003, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId});
                    String liveVin = "";
                    try {
                        liveVin = UdsClient.readVin(UdsClient.rpcSender(rpc), source);
                    } catch (Exception ignored) {
                    }
                    if (!restoredManifestVin.equals(liveVin)) {
                        final String finalMan = restoredManifestVin;
                        final String vcuBefore = liveVin;
                        activity.runOnUiThread(() -> appendLog(
                                "VCU VIN (" + (vcuBefore.isEmpty() ? "unreadable" : vcuBefore)
                                        + ") differs from restored manifest (" + finalMan + "); syncing VCU…"));
                        finalVcuVin = UdsClient.writeVcuVin(
                                UdsClient.rpcSender(rpc),
                                source,
                                restoredManifestVin,
                                msg -> activity.runOnUiThread(() -> appendLog(msg))
                        );
                        final String syncedVcu = finalVcuVin;
                        activity.runOnUiThread(() -> updateVcuVinDisplay(syncedVcu));
                    } else {
                        finalVcuVin = liveVin;
                    }
                } finally {
                    if (bus != null) bus.setUdsPaused(false);
                }
                try {
                    Msg.Response prov = rpc.provisionVin(restoredManifestVin, 15_000);
                    String provVinFinal = restoredManifestVin;
                    activity.runOnUiThread(() -> appendLog("ProvisionVin (" + provVinFinal + "): " + prov));
                    if (!prov.ok()) {
                        throw new IllegalStateException("Files & VCU synced to " + restoredManifestVin
                                + ", but ProvisionVin returned " + prov);
                    }
                } catch (Exception provErr) {
                    if (provErr instanceof IllegalStateException) throw (IllegalStateException) provErr;
                    activity.runOnUiThread(() -> appendLog(
                            "Note: manifest file was restored directly; ProvisionVin returned: " + provErr.getMessage()));
                }
            }
            return new String[]{out, restoredManifestVin, finalVcuVin};
        }, (res, err) -> {
            setBusy(false);
            if (err != null) {
                showErrorDialog("Restore failed", err.getMessage());
                return;
            }
            appendLog(res[0]);
            if (!res[1].isEmpty()) {
                updateManifestVinDisplay(res[1]);
                if (etRestoreVin != null && etRestoreVin.getText().length() == 0) {
                    etRestoreVin.setText(res[1]);
                }
            }
            if (!res[2].isEmpty()) updateVcuVinDisplay(res[2]);
            setCloudBadge("Restored", Ui.POSITIVE);
            promptScooterReboot("Backup restored",
                    "Manifest, certs, and VCU VIN restored cleanly. Reboot scooter now so MoveOS services reload them?");
        });
    }

    // --------------------------------------------------------------- Helpers

    private boolean requireReady() {
        if (busy) {
            appendLog("Another operation is currently in progress…");
            return false;
        }
        if (!conn.ready()) {
            appendLog("ABORTED: Connect to scooter first.");
            return false;
        }
        return true;
    }

    private void setBusy(boolean active) {
        this.busy = active;
        if (busyBar != null) busyBar.setVisibility(active ? View.VISIBLE : View.GONE);
    }

    private void setCloudBadge(String text, int color) {
        tvCloudStatus.setText(text);
        tvCloudStatus.setTextColor(color);
    }

    private interface BackupConfirmedAction {
        void run(boolean backupFirst, Rpc target);
    }

    private void confirmWithBackupPrompt(String title, String impact, String actionLabel,
                                         BackupConfirmedAction action) {
        Rpc target = conn.rpc();
        if (target == null) return;

        LinearLayout box = Ui.column(activity);
        int padH = Ui.dp(activity, 22);
        box.setPadding(padH, Ui.dp(activity, 22), padH, Ui.dp(activity, 20));
        box.setBackground(Ui.round(activity, Ui.SURFACE, 20, Ui.isDarkTheme() ? Ui.LINE : 0));

        TextView tvTitle = Ui.text(activity, title, 18f, Ui.TEXT);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(tvTitle);

        TextView msg = Ui.text(activity, impact + "\n\nScooter · " + conn.target(), 13.5f, Ui.MUTED);
        msg.setLineSpacing(0, 1.3f);
        msg.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        box.addView(msg);

        Switch cbBackup = Ui.toggleRow(box, activity, "Back Up Manifest & Certs First", true);
        box.addView(Ui.space(activity, 12));

        android.app.AlertDialog firstDlg = Ui.dialog(activity).setView(box).create();
        if (firstDlg.getWindow() != null) {
            firstDlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        LinearLayout btnRow = Ui.row(activity);
        Button cancel = Ui.button(activity, "Cancel", v -> firstDlg.dismiss());
        Button cont = Ui.accent(activity, "Continue", v -> {
            firstDlg.dismiss();
            if (conn.rpc() != target) {
                Toast.makeText(activity, "Scooter connection changed", Toast.LENGTH_SHORT).show();
                return;
            }
            boolean backupFirst = cbBackup.isChecked();
            Ui.confirmDialog(activity, "Confirm " + title.toLowerCase(Locale.ROOT),
                    "Apply this change to the connected scooter?"
                            + (backupFirst ? "\n\nA backup of v-manifest.json will be saved first."
                            : "\n\nWarning: Proceeding without a manifest backup."),
                    "Cancel", actionLabel, true, () -> {
                        if (conn.rpc() == target) {
                            action.run(backupFirst, target);
                        } else {
                            Toast.makeText(activity, "Scooter connection changed", Toast.LENGTH_SHORT).show();
                        }
                    });
        });
        btnRow.addView(cancel, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        btnRow.addView(hGap(10));
        btnRow.addView(cont, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        box.addView(btnRow);
        firstDlg.show();
    }

    private void promptScooterReboot(String title, String message) {
        Rpc target = conn.rpc();
        if (target == null) return;
        Ui.confirmDialog(activity, title, message, "Later", "Reboot now", false, () -> {
            if (conn.rpc() != target) return;
            appendLog("Sending scooter reboot command…");
            conn.run(rpc -> rpc.exec("reboot", 5_000), (resp, err) -> {
                if (err != null) {
                    String m = err.getMessage() == null ? "" : err.getMessage();
                    if (m.contains("closed the connection") || m.contains("UNAVAILABLE") || m.contains("did not answer in time")) {
                        appendLog("Reboot triggered (scooter disconnected as expected).");
                    } else {
                        showErrorDialog("Reboot error", m);
                    }
                } else {
                    appendLog("Reboot command sent: " + resp);
                }
            });
        });
    }

    private void showErrorDialog(String title, String message) {
        String shown = message == null || message.trim().isEmpty() ? "Operation failed." : message.trim();
        appendLog("ERROR: " + shown);
        Ui.infoDialog(activity, title, shown, "OK");
    }

    private String runBestEffortBmsReset(Rpc rpc, UdsClient.FrameSource source) {
        try {
            byte[] ack = UdsClient.hardReset(UdsClient.rpcSender(rpc), source,
                    SeedKey.Ecu.BMS, msg -> activity.runOnUiThread(() -> appendLog(msg)));
            return "[UDS] BMS HardReset ACK: " + dev.sola.core.Can.Frame.formatHex(ack, ack.length);
        } catch (Exception e) {
            return "[UDS] BMS HardReset skipped/failed (" + e.getMessage() + ")";
        }
    }

    private void updateVcuVinDisplay(String vin) {
        if (vin == null || vin.isEmpty()) return;
        lastVcuVin = vin;
        tvVcuVin.setText(vin);
        boolean isZero = VehicleReset.ZERO_VIN.equals(vin);
        tvVcuVin.setTextColor(isZero ? Ui.WARNING : Ui.TEXT);
        if (!isZero && etRestoreVin != null && etRestoreVin.getText().toString().trim().isEmpty()) {
            etRestoreVin.setText(vin);
        }
        refreshIdentityBadge();
    }

    private void updateManifestVinDisplay(String vin) {
        if (vin == null || vin.isEmpty()) return;
        lastManifestVin = vin;
        tvManifestVin.setText(vin);
        boolean missingOrZero = "(deleted)".equals(vin) || "(missing)".equals(vin)
                || VehicleReset.ZERO_VIN.equals(vin);
        tvManifestVin.setTextColor(missingOrZero ? Ui.WARNING : Ui.TEXT);
        if (!missingOrZero && etRestoreVin != null && etRestoreVin.getText().toString().trim().isEmpty()) {
            etRestoreVin.setText(vin);
        }
        refreshIdentityBadge();
    }

    private void refreshIdentityBadge() {
        if (!lastVcuVin.isEmpty() && !lastManifestVin.isEmpty()
                && !"(deleted)".equals(lastManifestVin) && !"(missing)".equals(lastManifestVin)
                && !lastVcuVin.equals(lastManifestVin)) {
            setCloudBadge("Mismatch", Ui.WARNING);
        }
    }

    private void parseAuditMarkers(String output) {
        if (output == null) return;
        String vin = VehicleInfo.vinFromManifest(output);
        if (!vin.isEmpty()) {
            updateManifestVinDisplay(vin);
        } else if (output.contains("MISSING /data/ola/v-manifest.json") || output.contains("v-manifest:    MISSING")) {
            updateManifestVinDisplay("(missing)");
        }
        boolean hccmAlive = output.contains("HCCM PID:") && !output.contains("HCCM PID:      STOPPED");
        boolean manifestOk = output.contains("v-manifest:    PRESENT") || output.contains("\"VIN\"");
        boolean noCerts = output.contains("Secure certs:  0 file(s)");
        if (!lastVcuVin.isEmpty() && !lastManifestVin.isEmpty()
                && !"(missing)".equals(lastManifestVin) && !"(deleted)".equals(lastManifestVin)
                && !lastVcuVin.equals(lastManifestVin)) {
            setCloudBadge("Mismatch", Ui.WARNING);
        } else if (!manifestOk && noCerts) {
            setCloudBadge("Offline", Ui.ERROR);
        } else if (hccmAlive && manifestOk) {
            setCloudBadge("Online", Ui.POSITIVE);
        } else if (!manifestOk) {
            setCloudBadge("No manifest", Ui.WARNING);
        } else {
            setCloudBadge("Check", Ui.WARNING);
        }
    }

    private Switch makeSwitch(ViewGroup parent, String label, boolean checked) {
        return Ui.toggleRow(parent, activity, label, checked);
    }

    private View hGap(int dp) {
        View v = new View(activity);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, dp), 1));
        return v;
    }

    private void appendLog(String msg) {
        if (msg == null || msg.trim().isEmpty()) return;
        String entry = "[" + tsFmt.format(new Date()) + "] " + msg.trim();
        String prev = console.getText().toString();
        String combined;
        if (prev.startsWith("No output yet.")) {
            combined = entry;
        } else {
            combined = prev + "\n" + entry;
            if (combined.length() > 8000) {
                combined = combined.substring(combined.length() - 8000);
            }
        }
        console.setText(Ui.formatLogText(combined));
        console.setTextColor(Ui.TEXT);
        if (console.getParent() != null && console.getParent().getParent() instanceof android.widget.ScrollView) {
            android.widget.ScrollView sv = (android.widget.ScrollView) console.getParent().getParent();
            sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        }
    }

    @Override
    public View view() {
        return content;
    }

    @Override
    public void onShow() {
        if (bus != null) bus.attach(this);
        if (conn.ready() && (lastManifestVin == null || lastManifestVin.isEmpty())) {
            conn.run(rpc -> rpc.runScript("sola-read-backup.sh",
                    VehicleReset.readLatestBackupManifestScript(), 10_000), (s, e) -> {
                if (e == null && s != null && !s.trim().isEmpty()) {
                    if (tvBackupStatus != null) {
                        tvBackupStatus.setText("Saved");
                        tvBackupStatus.setTextColor(Ui.POSITIVE);
                    }
                }
            });
        }
    }

    @Override
    public void onHide() {
        if (bus != null) bus.detach(this);
    }

    @Override
    public void onTick(Live.Snapshot snapshot) {
        // Static/on-demand tool panel
    }
}
