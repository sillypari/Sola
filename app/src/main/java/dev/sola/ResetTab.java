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
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import dev.sola.core.Rpc;
import dev.sola.core.Live;
import dev.sola.core.SeedKey;
import dev.sola.core.UdsClient;
import dev.sola.core.VehicleInfo;
import dev.sola.core.VehicleReset;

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

    private TextView tvCloudStatus;
    private TextView tvVcuVin;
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
    private String lastKnownVin = "";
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
        tvCloudPin = Ui.pin(activity, "Guarded", Ui.POSITIVE);
        statusCard.addView(Ui.cardHeader(activity, R.drawable.ic_service_chip, "Service state", tvCloudPin));

        LinearLayout strip = Ui.row(activity);
        LinearLayout cardCloud = Ui.subCard(activity, "Cloud status", "Guarded", Ui.POSITIVE);
        tvCloudStatus = (TextView) cardCloud.getChildAt(1);

        LinearLayout cardBackup = Ui.subCard(activity, "Backup", "Ready", Ui.MUTED);
        tvBackupStatus = (TextView) cardBackup.getChildAt(1);

        strip.addView(cardCloud);
        strip.addView(hGap(8));
        strip.addView(cardBackup);
        statusCard.addView(strip);

        statusCard.addView(Ui.space(activity, 8));

        LinearLayout vinBox = Ui.column(activity);
        vinBox.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        vinBox.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        TextView vinLbl = Ui.text(activity, "VCU VIN", 11.5f, Ui.MUTED);
        vinLbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvVcuVin = Ui.text(activity, Ui.DASH, 14f, Ui.TEXT);
        tvVcuVin.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvVcuVin.setSingleLine(true);
        tvVcuVin.setPadding(0, Ui.dp(activity, 3), 0, 0);
        vinBox.addView(vinLbl);
        vinBox.addView(tvVcuVin);
        statusCard.addView(vinBox);

        busyBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        busyBar.setIndeterminate(true);
        busyBar.setIndeterminateTintList(ColorStateList.valueOf(Ui.PRIMARY));
        busyBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 3));
        bp.topMargin = Ui.dp(activity, 10);
        statusCard.addView(busyBar, bp);

        statusCard.addView(Ui.space(activity, 10));
        Button btnAudit = Ui.button(activity, "Audit scooter state", v -> runAudit());
        statusCard.addView(btnAudit, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        content.addView(statusCard);

        content.addView(Ui.space(activity, 12));

        // 2. Segmented Mode Bar (Matches Faults & Developer style)
        LinearLayout segmentRow = Ui.row(activity);
        String[] segLabels = {"Profile reset", "VIN & backup", "Blank VCU"};
        for (int i = 0; i < segLabels.length; i++) {
            final int idx = i;
            Button seg = Ui.button(activity, segLabels[i], v -> selectSegment(idx));
            segmentBtns[i] = seg;
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 40), 1f);
            if (i > 0) sp.setMarginStart(Ui.dp(activity, 6));
            segmentRow.addView(seg, sp);
        }
        content.addView(segmentRow);
        content.addView(Ui.space(activity, 12));

        // Panel 0: Cloud-Safe Profile Reset
        LinearLayout profilePanel = Ui.column(activity);
        LinearLayout profileCard = Ui.card(activity);
        profileCard.addView(Ui.cardHeader(activity, R.drawable.ic_restore_data, "Cloud-safe profile reset",
                Ui.pin(activity, "Protected", Ui.POSITIVE)));

        TextView guardNote = Ui.note(activity,
                "Removes rider data while preserving HCCM, HSSS, security certs, vehicle manifest, Wi-Fi, LTE, and odometer.");
        guardNote.setLineSpacing(0, 1.25f);
        guardNote.setPadding(0, 0, 0, Ui.dp(activity, 12));
        profileCard.addView(guardNote);

        LinearLayout scopeBox = Ui.column(activity);
        scopeBox.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 2), Ui.dp(activity, 12), Ui.dp(activity, 2));
        scopeBox.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));

        cbProfileDb = makeSwitch(scopeBox, "Rider profile & passcode", true);
        addHairline(scopeBox);
        cbUserDocs = makeSwitch(scopeBox, "Personal documents", true);
        addHairline(scopeBox);
        cbNavNotifs = makeSwitch(scopeBox, "Navigation & notifications", true);
        addHairline(scopeBox);
        cbTempCaches = makeSwitch(scopeBox, "OTA, BLE & diagnostic caches", true);
        addHairline(scopeBox);
        cbBtPairs = makeSwitch(scopeBox, "Paired Bluetooth phones", true);
        profileCard.addView(scopeBox);

        profileCard.addView(Ui.space(activity, 12));
        Button btnWipe = Ui.accent(activity, "Wipe rider profile", v -> confirmProfileWipe());
        profileCard.addView(btnWipe, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        profilePanel.addView(profileCard);
        sectionPanels[0] = profilePanel;
        content.addView(profilePanel);

        // Panel 1: VCU VIN & Cloud Backups
        LinearLayout vinPanel = Ui.column(activity);
        LinearLayout vinCard = Ui.card(activity);
        vinCard.addView(Ui.cardHeader(activity, R.drawable.ic_vcu_vin, "VCU VIN"));

        TextView vinWarn = Ui.note(activity,
                "Reads or writes the VCU EEPROM VIN over UDS. Automatic backup runs before writing.");
        vinWarn.setLineSpacing(0, 1.25f);
        vinWarn.setPadding(0, 0, 0, Ui.dp(activity, 10));
        vinCard.addView(vinWarn);

        LinearLayout restoreRow = Ui.row(activity);
        etRestoreVin = new EditText(activity);
        etRestoreVin.setHint("Enter 17-char VIN");
        etRestoreVin.setHintTextColor(Ui.MUTED);
        etRestoreVin.setTextColor(Ui.TEXT);
        etRestoreVin.setTextSize(13);
        etRestoreVin.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        etRestoreVin.setSingleLine(true);
        etRestoreVin.setGravity(Gravity.CENTER_VERTICAL);
        etRestoreVin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        etRestoreVin.setFilters(new InputFilter[]{
                new InputFilter.AllCaps(),
                new InputFilter.LengthFilter(17)
        });
        etRestoreVin.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        etRestoreVin.setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0);

        Button btnWriteVin = Ui.accent(activity, "Write VIN", v -> confirmCustomVinWrite());
        restoreRow.addView(etRestoreVin, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1.8f));
        restoreRow.addView(hGap(8));
        restoreRow.addView(btnWriteVin, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        vinCard.addView(restoreRow);

        vinCard.addView(Ui.space(activity, 10));

        LinearLayout manifestBox = Ui.column(activity);
        manifestBox.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 2), Ui.dp(activity, 12), Ui.dp(activity, 2));
        manifestBox.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        cbDeleteManifest = makeSwitch(manifestBox, "Also delete v-manifest.json on zero-VIN", false);
        vinCard.addView(manifestBox);

        vinCard.addView(Ui.space(activity, 10));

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
        backupCard.addView(Ui.cardHeader(activity, R.drawable.ic_restore_data, "Cloud backups"));
        TextView backupNote = Ui.note(activity,
                "Snapshot or restore v-manifest.json and /data/ola/secure service certificates in "
                        + VehicleReset.BACKUP_ROOT + ".");
        backupNote.setLineSpacing(0, 1.25f);
        backupNote.setPadding(0, 0, 0, Ui.dp(activity, 12));
        backupCard.addView(backupNote);

        LinearLayout backupRow = Ui.row(activity);
        Button btnBackupNow = Ui.button(activity, "Save backup", v -> runBackupOnly());
        Button btnRestoreCloud = Ui.button(activity, "Restore cloud", v -> restoreBackupCloud());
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
        blankCard.addView(Ui.cardHeader(activity, R.drawable.ic_blank_vcu, "Blank vehicle controller",
                Ui.pin(activity, "Destructive", Ui.ERROR)));

        TextView ghostDesc = Ui.note(activity,
                "Backs up vehicle identity, clears cloud auth clients, wipes rider data, deletes v-manifest.json, and zeroes CAN VIN.");
        ghostDesc.setLineSpacing(0, 1.25f);
        ghostDesc.setPadding(0, 0, 0, Ui.dp(activity, 12));
        blankCard.addView(ghostDesc);

        LinearLayout certBox = Ui.column(activity);
        certBox.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 2), Ui.dp(activity, 12), Ui.dp(activity, 2));
        certBox.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        cbGhostRemoveCerts = makeSwitch(certBox, "Also wipe security & service certs", true);
        blankCard.addView(certBox);

        blankCard.addView(Ui.space(activity, 12));
        Button btnGhostWipe = Ui.danger(activity, "Blank VCU completely", v -> confirmGhostReset());
        blankCard.addView(btnGhostWipe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 44)));
        blankPanel.addView(blankCard);
        sectionPanels[2] = blankPanel;
        content.addView(blankPanel);

        selectSegment(0);

        content.addView(Ui.space(activity, 12));

        // 3. Activity Log
        LinearLayout logCard = Ui.card(activity);
        TextView clearLog = Ui.pin(activity, "Clear", Ui.MUTED);
        clearLog.setOnClickListener(v -> {
            console.setText("No activity yet.");
            console.setTextColor(Ui.DIM);
        });
        logCard.addView(Ui.cardHeader(activity, R.drawable.ic_terminal, "Activity log", clearLog));
        console = Ui.text(activity, "No activity yet.", 11.5f, Ui.DIM);
        console.setTypeface(Typeface.MONOSPACE);
        console.setLineSpacing(0, 1.25f);
        console.setTextIsSelectable(true);
        console.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        console.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        console.setMinLines(4);
        logCard.addView(console);
        content.addView(logCard);
    }

    private void selectSegment(int index) {
        selectedSegment = index;
        for (int i = 0; i < segmentBtns.length; i++) {
            boolean active = i == selectedSegment;
            Ui.styleChoice(segmentBtns[i], active);
            sectionPanels[i].setVisibility(active ? View.VISIBLE : View.GONE);
        }
    }

    // --------------------------------------------------------------- Actions

    private void runAudit() {
        if (!requireReady()) return;
        setBusy(true);
        appendLog("Running read-only VCU & cloud audit...");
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
        appendLog("Saving timestamped VCU backup...");
        conn.run(rpc -> rpc.runScript("sola-backup.sh", VehicleReset.backupScript(), 25_000), (val, err) -> {
            setBusy(false);
            if (err != null) {
                appendLog("ERROR: " + err.getMessage());
            } else {
                appendLog(val);
                tvBackupStatus.setText("Saved");
                tvBackupStatus.setTextColor(Ui.POSITIVE);
            }
        });
    }

    private void confirmProfileWipe() {
        if (!requireReady()) return;
        Ui.dialog(activity)
                .setTitle("Wipe rider profile?")
                .setMessage("Back up current files to " + VehicleReset.BACKUP_ROOT
                        + " and clear the selected rider profile, passcode, documents, navigation history, and caches.\n\n"
                        + "Preserved untouched: HCCM, HSSS, security certs, v-manifest.json, Wi-Fi, LTE & odometer.")
                .setPositiveButton("Wipe safely", (d, w) -> executeProfileWipe())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void executeProfileWipe() {
        VehicleReset.Options opts = new VehicleReset.Options();
        opts.clearProfileDb = cbProfileDb.isChecked();
        opts.clearUserDocs = cbUserDocs.isChecked();
        opts.clearNavAndNotifs = cbNavNotifs.isChecked();
        opts.clearTempCaches = cbTempCaches.isChecked();
        opts.clearBluetoothPairs = cbBtPairs.isChecked();

        setBusy(true);
        appendLog("Starting Cloud-Safe Profile & Data Wipe...");
        conn.run(rpc -> rpc.runScript("sola-profile-wipe.sh", VehicleReset.profileWipeScript(opts), 45_000),
                (val, err) -> {
                    setBusy(false);
                    if (err != null) {
                        appendLog("ERROR: " + err.getMessage());
                    } else {
                        appendLog(val);
                        parseAuditMarkers(val);
                        tvBackupStatus.setText("Saved");
                        tvBackupStatus.setTextColor(Ui.POSITIVE);
                    }
                });
    }

    private void confirmGhostReset() {
        if (!requireReady()) return;
        boolean removeCerts = cbGhostRemoveCerts.isChecked();
        Ui.reviewVehicleChange(activity, conn, "Blank VCU",
                "Back up the vehicle identity, reset the VCU VIN and remove the saved profile and manifest. "
                        + (removeCerts ? "Service certificates will also be removed. " : "")
                        + "Cloud features will be unavailable until the scooter is restored.",
                "Blank VCU", target -> executeGhostReset(removeCerts, target));
    }

    private void executeGhostReset(boolean removeCerts, Rpc target) {
        setBusy(true);
        appendLog("Starting FULL Blank VCU (No VIN, No Cloud)...");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            // 1. Pre-backup first so backup contains original VIN/manifest/certs even if CAN step fails
            String backupOut = rpc.runScript("sola-ghost-prebackup.sh", VehicleReset.backupScript(), 20_000);
            activity.runOnUiThread(() -> {
                appendLog(backupOut);
                tvBackupStatus.setText("Saved");
                tvBackupStatus.setTextColor(Ui.POSITIVE);
            });

            // 2. Zero VCU CAN VIN via UDS 2E F1 90
            UdsClient.FrameSource source = bus != null && bus.isStreaming()
                    ? bus.frameSource()
                    : UdsClient.rpcStreamSource(rpc);
            if (bus != null) bus.setUdsPaused(true);
            String verifiedVin;
            try {
                rpc.initCan(new int[]{0x003, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId});
                verifiedVin = UdsClient.writeVcuVin(
                        UdsClient.rpcSender(rpc),
                        source,
                        VehicleReset.ZERO_VIN,
                        msg -> activity.runOnUiThread(() -> appendLog(msg))
                );
            } finally {
                if (bus != null) bus.setUdsPaused(false);
            }

            // 3. Clear all cloud auth clients, profile DB, docs, manifest & certs
            String wipeOut = rpc.runScript("sola-ghost-wipe.sh", VehicleReset.ghostCloudWipeScript(removeCerts), 60_000);
            return new String[]{verifiedVin, wipeOut};
        }, (res, err) -> {
            setBusy(false);
            if (err != null) {
                appendLog("ERROR during Blank VCU reset: " + err.getMessage());
                return;
            }
            updateVinDisplay(res[0]);
            appendLog(res[1]);
            parseAuditMarkers(res[1]);
            setCloudBadge("Offline", Ui.ERROR);
        });
    }

    private void readCanVin() {
        if (!requireReady()) return;
        setBusy(true);
        appendLog("Reading VCU VIN via CAN 0x786 -> 0x7B0 (UDS 22 F1 90)...");
        conn.run(rpc -> {
            UdsClient.FrameSource source = bus != null && bus.isStreaming()
                    ? bus.frameSource()
                    : UdsClient.rpcStreamSource(rpc);
            if (bus != null) bus.setUdsPaused(true);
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
            updateVinDisplay(vin);
            appendLog("VCU CAN VIN (22 F1 90): " + vin);
        });
    }

    private void confirmZeroVin() {
        if (!requireReady()) return;
        boolean dropManifest = cbDeleteManifest.isChecked();
        String scope = dropManifest
                ? "Reset the VCU VIN and remove the vehicle manifest. Cloud features may be unavailable."
                : "Reset the VCU VIN. MoveOS may report a mismatch with its vehicle manifest.";
        Ui.reviewVehicleChange(activity, conn, "Reset VCU VIN",
                scope + " SOLA saves a backup before writing.", "Reset VIN",
                target -> writeVinSequence(VehicleReset.ZERO_VIN, dropManifest, target));
    }

    private void confirmCustomVinWrite() {
        if (!requireReady()) return;
        String candidate = etRestoreVin.getText().toString().trim().toUpperCase(Locale.ROOT);
        if (candidate.length() != 17) {
            appendLog("ABORTED: Enter an exact 17-character ASCII VIN (current length: " + candidate.length() + ").");
            return;
        }
        Ui.reviewVehicleChange(activity, conn, "Write VCU VIN",
                "Save a backup and set the VCU VIN to " + candidate + ". SOLA verifies the value after writing.",
                "Write VIN", target -> writeVinSequence(candidate, false, target));
    }

    private void writeVinSequence(String targetVin, boolean removeManifestAfter, Rpc target) {
        setBusy(true);
        appendLog("Starting UDS VIN write (" + targetVin + ") with automatic pre-backup...");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            String backupOut = rpc.runScript("sola-previn-backup.sh", VehicleReset.backupScript(), 20_000);
            activity.runOnUiThread(() -> {
                appendLog(backupOut);
                tvBackupStatus.setText("Saved");
                tvBackupStatus.setTextColor(Ui.POSITIVE);
            });

            UdsClient.FrameSource source = bus != null && bus.isStreaming()
                    ? bus.frameSource()
                    : UdsClient.rpcStreamSource(rpc);
            if (bus != null) bus.setUdsPaused(true);
            String verified;
            try {
                rpc.initCan(new int[]{0x003, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId});
                verified = UdsClient.writeVcuVin(
                        UdsClient.rpcSender(rpc),
                        source,
                        targetVin,
                        msg -> activity.runOnUiThread(() -> appendLog(msg))
                );
            } finally {
                if (bus != null) bus.setUdsPaused(false);
            }

            if (removeManifestAfter) {
                String rmOut = rpc.runScript("sola-rm-manifest.sh", VehicleReset.deleteManifestScript(), 15_000);
                activity.runOnUiThread(() -> appendLog(rmOut));
            }
            return verified;
        }, (verifiedVin, err) -> {
            setBusy(false);
            if (err != null) {
                appendLog("ERROR during VIN write: " + err.getMessage());
                return;
            }
            updateVinDisplay(verifiedVin);
            if (removeManifestAfter || VehicleReset.ZERO_VIN.equals(verifiedVin)) {
                setCloudBadge(removeManifestAfter ? "Disconnected" : "Mismatch", Ui.WARNING);
            }
            appendLog("SUCCESS: VCU DID F190 verified as " + verifiedVin);
        });
    }

    private void restoreBackupCloud() {
        if (!requireReady()) return;
        setBusy(true);
        appendLog("Restoring v-manifest.json and /data/ola/secure & service certs from latest backup...");
        conn.run(rpc -> {
            String out = rpc.runScript("sola-restore-cloud.sh", VehicleReset.restoreCloudAndManifestScript(), 25_000);
            String vin = VehicleInfo.vinFromManifest(out);
            activity.runOnUiThread(() -> {
                if (!vin.isEmpty() && etRestoreVin != null && etRestoreVin.getText().length() == 0) {
                    etRestoreVin.setText(vin);
                }
            });
            return out;
        }, (val, err) -> {
            setBusy(false);
            if (err != null) {
                appendLog("Restore failed: " + err.getMessage());
            } else {
                appendLog(val);
                setCloudBadge("Restored", Ui.POSITIVE);
            }
        });
    }

    // --------------------------------------------------------------- Helpers

    private boolean requireReady() {
        if (busy) {
            appendLog("Another operation is currently in progress...");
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
        if (tvCloudPin != null) {
            tvCloudPin.setText(text.toUpperCase(Locale.US));
            tvCloudPin.setTextColor(color);
            tvCloudPin.setBackground(Ui.round(activity, Ui.alpha(color, 0x20), 12, 0));
        }
    }

    private void updateVinDisplay(String vin) {
        if (vin == null || vin.isEmpty()) return;
        tvVcuVin.setText(vin);
        boolean isZero = VehicleReset.ZERO_VIN.equals(vin);
        tvVcuVin.setTextColor(isZero ? Ui.WARNING : Ui.TEXT);
        if (!isZero) {
            lastKnownVin = vin;
            if (etRestoreVin.getText().toString().trim().isEmpty()) {
                etRestoreVin.setText(vin);
            }
        }
    }

    private void parseAuditMarkers(String output) {
        if (output == null) return;
        String vin = VehicleInfo.vinFromManifest(output);
        if (!vin.isEmpty()) {
            updateVinDisplay(vin);
        }
        boolean hccmAlive = output.contains("HCCM PID:") && !output.contains("HCCM PID:      STOPPED");
        boolean manifestOk = output.contains("v-manifest:    PRESENT") || output.contains("\"VIN\"");
        boolean noCerts = output.contains("Secure certs:  0 file(s)");
        if (!manifestOk && noCerts) {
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
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(activity, 46));
        row.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 4));

        TextView tv = Ui.text(activity, label, 13f, Ui.TEXT);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

        Switch sw = new Switch(activity);
        sw.setChecked(checked);
        sw.setThumbTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{Ui.PRIMARY, Ui.MUTED}));
        sw.setTrackTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{Ui.alpha(Ui.PRIMARY, 0x55), Ui.alpha(Ui.MUTED, 0x33)}));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.setMarginStart(Ui.dp(activity, 8));
        row.addView(sw, sp);

        row.setOnClickListener(v -> sw.toggle());
        parent.addView(row);
        return sw;
    }

    private void addHairline(ViewGroup parent) {
        View div = new View(activity);
        div.setBackgroundColor(Ui.LINE);
        parent.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));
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
        if (prev.startsWith("No activity yet.")) {
            console.setText(entry);
        } else {
            String combined = prev + "\n" + entry;
            if (combined.length() > 8000) {
                combined = combined.substring(combined.length() - 8000);
            }
            console.setText(combined);
        }
        console.setTextColor(Ui.TEXT);
    }

    @Override
    public View view() {
        return content;
    }

    @Override
    public void onShow() {
        if (bus != null) bus.attach(this);
        if (conn.ready() && (lastKnownVin == null || lastKnownVin.isEmpty())) {
            conn.run(rpc -> rpc.runScript("sola-read-backup.sh",
                    VehicleReset.readLatestBackupManifestScript(), 10_000), (s, e) -> {
                if (e == null && s != null && !s.trim().isEmpty()) {
                    String vin = VehicleInfo.vinFromManifest(s);
                    if (!vin.isEmpty() && etRestoreVin != null && etRestoreVin.getText().length() == 0) {
                        etRestoreVin.setText(vin);
                        lastKnownVin = vin;
                    }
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
