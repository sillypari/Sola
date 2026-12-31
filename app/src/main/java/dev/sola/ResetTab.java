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
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Base64;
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

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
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

    static final int SAVE_BACKUP_REQUEST = 43;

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
    private File lastPhoneBackup;
    private final SimpleDateFormat tsFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

    public ResetTab(Activity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;
        this.content = Ui.column(activity);
        this.lastPhoneBackup = findLatestPhoneBackup();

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
        vcuBox.setBackground(Ui.subCardWash(activity));
        vcuBox.setOnClickListener(v -> copyDisplayedVin(lastVcuVin));
        TextView vinLbl = Ui.text(activity, "VCU VIN", 11f, Ui.MUTED);
        vinLbl.setTypeface(Ui.uiMedium(vinLbl.getContext()));
        tvVcuVin = Ui.text(activity, Ui.DASH, 12.5f, Ui.TEXT);
        tvVcuVin.setTypeface(Ui.monoSemiBold(activity));
        tvVcuVin.setSingleLine(true);
        tvVcuVin.setPadding(0, Ui.dp(activity, 3), 0, 0);
        vcuBox.addView(vinLbl);
        vcuBox.addView(tvVcuVin);
        vinRow.addView(vcuBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        vinRow.addView(hGap(8));

        LinearLayout manifestCard = Ui.column(activity);
        manifestCard.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        manifestCard.setBackground(Ui.subCardWash(activity));
        manifestCard.setOnClickListener(v -> copyDisplayedVin(lastManifestVin));
        TextView manLbl = Ui.text(activity, "Manifest VIN", 11f, Ui.MUTED);
        manLbl.setTypeface(Ui.uiMedium(manLbl.getContext()));
        tvManifestVin = Ui.text(activity, Ui.DASH, 12.5f, Ui.TEXT);
        tvManifestVin.setTypeface(Ui.monoSemiBold(activity));
        tvManifestVin.setSingleLine(true);
        tvManifestVin.setPadding(0, Ui.dp(activity, 3), 0, 0);
        manifestCard.addView(manLbl);
        manifestCard.addView(tvManifestVin);
        vinRow.addView(manifestCard, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusCard.addView(vinRow);

        busyBar = Ui.progressBar(activity);
        busyBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 8));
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
                "Keeps certs, manifest, Wi-Fi & odo. Default passcode: 000000.");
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

        // Panel 1: VCU VIN & Cloud Backups (separated Read / Write / Backup / Destructive)
        LinearLayout vinPanel = Ui.column(activity);

        // 1. Read (safe)
        LinearLayout readCard = Ui.card(activity);
        readCard.addView(Ui.cardHeader(activity, R.drawable.ic_vcu_vin, "Read VCU VIN"));
        Button btnReadVin = Ui.button(activity, "Read VIN", v -> readCanVin());
        readCard.addView(btnReadVin, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        vinPanel.addView(readCard);

        vinPanel.addView(Ui.space(activity, 12));

        // 2. Write (updates VIN & manifest)
        LinearLayout writeCard = Ui.card(activity);
        writeCard.addView(Ui.cardHeader(activity, R.drawable.ic_vcu_vin, "Write VCU VIN"));
        TextView writeNote = Ui.note(activity,
                "Auto-backs up before writing.");
        writeNote.setLineSpacing(0, 1.25f);
        writeNote.setPadding(0, 0, 0, Ui.dp(activity, 10));
        writeCard.addView(writeNote);

        LinearLayout restoreRow = Ui.row(activity);
        etRestoreVin = Ui.inputField(activity, "Enter 17-char VIN", true);
        etRestoreVin.setTypeface(Ui.monoSemiBold(activity));
        etRestoreVin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        etRestoreVin.setFilters(new InputFilter[]{
                new InputFilter.AllCaps(),
                new InputFilter.LengthFilter(17)
        });

        Button btnWriteVin = Ui.accent(activity, "Write VIN", v -> confirmCustomVinWrite());
        restoreRow.addView(etRestoreVin, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1.8f));
        restoreRow.addView(hGap(8));
        restoreRow.addView(btnWriteVin, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        writeCard.addView(restoreRow);
        vinPanel.addView(writeCard);

        vinPanel.addView(Ui.space(activity, 12));

        // 3. Cloud Backups
        LinearLayout backupCard = Ui.card(activity);
        backupCard.addView(Ui.cardHeader(activity, R.drawable.ic_restore_data, "Cloud Backups"));
        TextView backupNote = Ui.note(activity,
                "Auto-copies backup to phone.");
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
        backupCard.addView(Ui.space(activity, 8));
        LinearLayout exportRow = Ui.row(activity);
        Button btnExportBackup = Ui.button(activity, "Save File", v -> manualSaveBackup());
        Button btnShareBackup = Ui.button(activity, "Share", v -> shareLatestBackup());
        exportRow.addView(btnExportBackup, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        exportRow.addView(hGap(8));
        exportRow.addView(btnShareBackup, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        backupCard.addView(exportRow);
        backupCard.addView(Ui.space(activity, 8));
        Button btnClearCcm = Ui.button(activity, "Clear CCM", v -> confirmClearCcm());
        backupCard.addView(btnClearCcm, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        vinPanel.addView(backupCard);

        vinPanel.addView(Ui.space(activity, 12));

        // 4. Destructive: Zero VCU VIN
        LinearLayout zeroCard = Ui.card(activity);
        zeroCard.addView(Ui.cardHeader(activity, R.drawable.ic_blank_vcu, "Zero VCU VIN",
                Ui.pin(activity, "Destructive", Ui.ERROR)));
        TextView zeroNote = Ui.note(activity,
                "Sets VCU VIN to all zeros.");
        zeroNote.setLineSpacing(0, 1.25f);
        zeroNote.setPadding(0, 0, 0, Ui.dp(activity, 8));
        zeroCard.addView(zeroNote);

        LinearLayout manifestBox = Ui.column(activity);
        cbDeleteManifest = makeSwitch(manifestBox, "Delete v-manifest.json & reset BMS", true);
        zeroCard.addView(manifestBox);
        zeroCard.addView(Ui.space(activity, 12));

        Button btnZeroVin = Ui.danger(activity, "Zero VCU VIN", v -> confirmZeroVin());
        zeroCard.addView(btnZeroVin, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        vinPanel.addView(zeroCard);

        sectionPanels[1] = vinPanel;
        content.addView(vinPanel);

        // Panel 2: Full Unprovisioned Blank
        LinearLayout blankPanel = Ui.column(activity);
        LinearLayout blankCard = Ui.card(activity);
        blankCard.addView(Ui.cardHeader(activity, R.drawable.ic_blank_vcu, "Blank Vehicle Controller",
                Ui.pin(activity, "Destructive", Ui.ERROR)));

        TextView ghostDesc = Ui.note(activity,
                "Wipes cloud auth, rider data, manifest & VIN. Passcode: 000000 (mfg: 560095).");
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
        copyLog.setTypeface(Ui.uiMedium(copyLog.getContext()));
        copyLog.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 4), Ui.dp(activity, 6), Ui.dp(activity, 4));
        copyLog.setOnClickListener(v -> {
            CharSequence txt = console.getText();
            if (txt == null || txt.length() == 0 || "No output yet.".contentEquals(txt)) {
                Ui.toast(activity, "No log to copy");
                return;
            }
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("SOLA activity log", txt));
                Ui.flashCopyLabel(copyLog, "Copy", Ui.PRIMARY);
                Ui.toast(activity, "Log copied");
            }
        });
        TextView clearLog = Ui.text(activity, "Clear", 12f, Ui.MUTED);
        clearLog.setTypeface(Ui.uiMedium(clearLog.getContext()));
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
        appendLog("Saving backup…");
        conn.run(rpc -> {
            String out = rpc.runScriptChecked("sola-backup.sh", VehicleReset.backupScript(), 25_000);
            String backupDir = extractBackupDir(out);
            if (backupDir == null) {
                throw new IllegalStateException("Backup did not confirm BACKUP_OK");
            }
            String phoneErr = null;
            File saved = null;
            try {
                saved = pullBackupToPhone(rpc, backupDir);
            } catch (Exception e) {
                phoneErr = e.getMessage();
            }
            return new Object[]{out, saved, phoneErr};
        }, (res, err) -> {
            setBusy(false);
            if (err != null) {
                tvBackupStatus.setText("Failed");
                tvBackupStatus.setTextColor(Ui.ERROR);
                appendLog("BACKUP ERROR: " + err.getMessage());
                Ui.toast(activity, "Backup failed", Ui.ToastKind.ERROR);
                return;
            }
            String out = (String) res[0];
            File saved = (File) res[1];
            String phoneErr = (String) res[2];
            appendLog(out);
            tvBackupStatus.setText("Saved");
            tvBackupStatus.setTextColor(Ui.POSITIVE);
            if (saved != null) {
                lastPhoneBackup = saved;
                appendLog("Phone copy: " + saved.getName());
                Ui.toast(activity, "Backup saved to phone", Ui.ToastKind.SUCCESS);
            } else {
                appendLog("Phone copy failed: " + phoneErr);
                Ui.toast(activity, "Saved on scooter; phone copy failed", Ui.ToastKind.WARNING, true);
            }
        });
    }

    private File backupDirOnPhone() {
        File dir = new File(activity.getFilesDir(), "scooter_backups");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private File findLatestPhoneBackup() {
        File dir = new File(activity.getFilesDir(), "scooter_backups");
        File[] files = dir.listFiles((d, name) -> name.endsWith(".tar.gz"));
        if (files == null || files.length == 0) return null;
        File best = files[0];
        for (int i = 1; i < files.length; i++) {
            if (files[i].lastModified() > best.lastModified()) best = files[i];
        }
        return best;
    }

    private static String extractBackupDir(String out) {
        if (out == null) return null;
        for (String line : out.split("\n")) {
            int idx = line.indexOf("BACKUP_OK:");
            if (idx >= 0) {
                String path = line.substring(idx + "BACKUP_OK:".length()).trim();
                if (!path.isEmpty()) return path;
            }
        }
        return null;
    }

    private File pullBackupToPhone(Rpc rpc, String backupDir) throws Exception {
        String b64 = rpc.shell(VehicleReset.backupArchiveScript(backupDir), 45_000);
        String clean = b64 == null ? "" : b64.replaceAll("\\s+", "");
        if (clean.isEmpty()) {
            throw new IllegalStateException("Empty archive from scooter");
        }
        byte[] bytes = Base64.decode(clean, Base64.DEFAULT);
        if (bytes.length < 32 || (bytes[0] & 0xFF) != 0x1F || (bytes[1] & 0xFF) != 0x8B) {
            throw new IllegalStateException("Invalid backup archive");
        }
        String leaf = backupDir.substring(backupDir.lastIndexOf('/') + 1);
        File dir = backupDirOnPhone();
        File tmp = new File(dir, "SOLA_Backup_" + leaf + ".tmp");
        File target = new File(dir, "SOLA_Backup_" + leaf + ".tar.gz");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(bytes);
            fos.getFD().sync();
        }
        if (target.exists() && !target.delete()) {
            tmp.delete();
            throw new IllegalStateException("Could not replace existing backup file");
        }
        if (!tmp.renameTo(target)) {
            tmp.delete();
            throw new IllegalStateException("Could not finalize backup file");
        }
        return target;
    }

    private void manualSaveBackup() {
        File file = lastPhoneBackup != null && lastPhoneBackup.exists()
                ? lastPhoneBackup : findLatestPhoneBackup();
        if (file == null || !file.exists()) {
            Ui.toast(activity, "No phone backup yet.", Ui.ToastKind.WARNING);
            return;
        }
        lastPhoneBackup = file;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/gzip");
        intent.putExtra(Intent.EXTRA_TITLE, file.getName());
        try {
            activity.startActivityForResult(intent, SAVE_BACKUP_REQUEST);
        } catch (Exception e) {
            Ui.toast(activity, "Unable to open file picker", Ui.ToastKind.ERROR);
        }
    }

    void backupSaveResult(boolean confirmed, Uri destination) {
        if (!confirmed || destination == null) return;
        File source = lastPhoneBackup != null && lastPhoneBackup.exists()
                ? lastPhoneBackup : findLatestPhoneBackup();
        if (source == null || !source.exists()) {
            Ui.toast(activity, "Backup file unavailable", Ui.ToastKind.ERROR);
            return;
        }
        try (InputStream in = new FileInputStream(source);
             OutputStream out = activity.getContentResolver().openOutputStream(destination)) {
            if (out == null) throw new IllegalStateException("Output stream unavailable");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            Ui.toast(activity, "Backup saved", Ui.ToastKind.SUCCESS);
        } catch (Exception e) {
            Ui.toast(activity, "Save failed: " + e.getMessage(), Ui.ToastKind.ERROR);
        }
    }

    private void shareLatestBackup() {
        File file = lastPhoneBackup != null && lastPhoneBackup.exists()
                ? lastPhoneBackup : findLatestPhoneBackup();
        if (file == null || !file.exists()) {
            Ui.toast(activity, "No phone backup yet.", Ui.ToastKind.WARNING);
            return;
        }
        lastPhoneBackup = file;
        try {
            Uri uri = GenericFileProvider.getUriForBackup(file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/gzip");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent, "Share backup"));
        } catch (Exception e) {
            Ui.toast(activity, "Share failed: " + e.getMessage(), Ui.ToastKind.ERROR);
        }
    }

    // SOLA-PROV:4CDAED51A9 | Sola proprietary code; reuse requires written permission (see LICENSE).
    private void confirmClearCcm() {
        if (!requireReady()) return;
        Ui.confirmDialog(activity, "Clear CCM",
                "Clear cloud app cache and restart it? Manifest and certs stay intact.",
                "Cancel", "Clear", false, this::executeClearCcm);
    }

    private void executeClearCcm() {
        setBusy(true);
        appendLog("Clearing CCM…");
        conn.run(rpc -> rpc.runScriptChecked("sola-clear-ccm.sh",
                VehicleReset.clearCcmScript(), 20_000), (out, err) -> {
            setBusy(false);
            if (err != null) {
                showErrorDialog("Clear CCM failed", err.getMessage());
                Ui.toast(activity, "Clear CCM failed", Ui.ToastKind.ERROR);
                return;
            }
            appendLog(out);
            Ui.toast(activity, "CCM cleared", Ui.ToastKind.SUCCESS);
        });
    }

    private void confirmProfileWipe() {
        if (!requireReady()) return;
        Rpc target = conn.rpc();
        if (target == null) return;
        Ui.confirmSlider(activity, "Wipe Rider Profile", "Profile Reset",
                "Clears selected rider data. Keeps certs, manifest, Wi-Fi, LTE & odo. Default passcode resets to 000000.",
                "Slide to wipe profile", "Release to wipe profile",
                Ui.ERROR, null, () -> conn.rpc() == target, this::executeProfileWipe);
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
                        + ", and reset BMS. Default passcode: 000000 (560095 in mfg mode).",
                "Blank VCU", (backupFirst, target) -> executeGhostReset(removeCerts, backupFirst, target));
    }

    private void executeGhostReset(boolean removeCerts, boolean backupFirst, Rpc target) {
        setBusy(true);
        appendLog("Starting FULL Blank VCU (Official zero + manifest/cloud wipe)…");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            if (backupFirst) {
                String backupOut = rpc.runScriptChecked("sola-ghost-prebackup.sh", VehicleReset.backupScript(), 20_000);
                String backupDir = extractBackupDir(backupOut);
                if (backupDir == null) {
                    throw new IllegalStateException("Pre-change backup did not confirm BACKUP_OK; aborting reset.");
                }
                File phoneCopy = null;
                try {
                    phoneCopy = pullBackupToPhone(rpc, backupDir);
                } catch (Exception ignored) {
                }
                final File savedCopy = phoneCopy;
                activity.runOnUiThread(() -> {
                    appendLog(backupOut);
                    if (savedCopy != null) {
                        lastPhoneBackup = savedCopy;
                        appendLog("Phone copy: " + savedCopy.getName());
                        Ui.toast(activity, "Backup saved to phone", Ui.ToastKind.SUCCESS);
                    }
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
                    "VCU VIN zeroed, v-manifest.json deleted, and cloud data cleared. Default passcode: 000000 (560095 in mfg mode). Reboot scooter now?");
        });
    }

    private void readCanVin() {
        if (!requireReady()) return;
        Rpc target = conn.rpc();
        setBusy(true);
        appendLog("Reading VCU VIN…");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Vehicle connection changed.");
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
            if (conn.rpc() != target) return;
            if (err != null) {
                appendLog("CAN VIN read failed: " + err.getMessage());
                return;
            }
            updateVcuVinDisplay(vin);
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).useVcuVinWhenIdentityMissing(vin);
            }
            appendLog("VCU VIN: " + Ui.maskVin(vin));
        });
    }

    private void confirmZeroVin() {
        if (!requireReady()) return;
        boolean officialWipe = cbDeleteManifest.isChecked();
        String scope = officialWipe
                ? "Clears the VCU VIN, deletes the scooter manifest, and restarts the BMS."
                : "Clears the VCU VIN while keeping the scooter manifest file.";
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
                "Saves " + candidate + " to the VCU and updates the scooter manifest.",
                "Write VIN",
                (backupFirst, target) -> writeVinSequence(candidate, false, false, false, backupFirst, target));
    }

    private void writeVinSequence(String targetVin, boolean isZeroReset,
                                  boolean removeManifestAfter, boolean bmsHardResetAfter,
                                  boolean backupFirst, Rpc target) {
        setBusy(true);
        appendLog("Starting official-aligned VIN write (" + Ui.maskVin(targetVin) + ")"
                + (backupFirst ? " with pre-change backup…" : " (without backup per choice)…"));
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            if (backupFirst) {
                String backupOut = rpc.runScriptChecked("sola-previn-backup.sh", VehicleReset.backupScript(), 20_000);
                String backupDir = extractBackupDir(backupOut);
                if (backupDir == null) {
                    throw new IllegalStateException("Pre-change backup did not confirm BACKUP_OK; aborting VIN write.");
                }
                File phoneCopy = null;
                try {
                    phoneCopy = pullBackupToPhone(rpc, backupDir);
                } catch (Exception ignored) {
                }
                final File savedCopy = phoneCopy;
                activity.runOnUiThread(() -> {
                    appendLog(backupOut);
                    if (savedCopy != null) {
                        lastPhoneBackup = savedCopy;
                        appendLog("Phone copy: " + savedCopy.getName());
                        Ui.toast(activity, "Backup saved to phone", Ui.ToastKind.SUCCESS);
                    }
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
                        throw new IllegalStateException("VCU VIN was updated to " + verified
                                + ", but updating the scooter manifest failed: " + provErr.getMessage()
                                + " (VCU and v-manifest.json may be out of sync).", provErr);
                    }
                    activity.runOnUiThread(() -> appendLog("ProvisionVin (" + targetVin + "): " + prov));
                    if (!prov.ok()) {
                        throw new IllegalStateException("VCU VIN was updated to " + verified
                                + ", but updating the scooter manifest returned " + prov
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
            appendLog("SUCCESS: VCU VIN verified as " + Ui.maskVin(verifiedVin)
                    + " (Manifest: " + Ui.maskVin(manifestVin) + ")");

            if (isZeroReset) {
                setCloudBadge(removeManifestAfter ? "Unprovisioned" : "Zeroed", Ui.WARNING);
                promptScooterReboot("Zero VIN complete",
                        "VCU VIN zeroed" + (removeManifestAfter ? " and v-manifest.json deleted" : "")
                                + ". Reboot scooter now so all controllers reload cleanly?");
            } else {
                refreshIdentityBadge();
                promptScooterReboot("VIN provisioned",
                        "VCU VIN and scooter manifest updated to " + Ui.maskVin(verifiedVin)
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
                    : "Backup VIN: " + Ui.maskVin(backedVin) + "\nIf the VCU VIN differs, SOLA will update it to stay in sync.";
            Ui.reviewVehicleChange(activity, conn, "Restore cloud backup",
                    "Restores cloud files, vehicle manifest, and certs from the latest scooter backup.\n\n" + vinLine,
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
                                "VCU VIN (" + (vcuBefore.isEmpty() ? "unreadable" : Ui.maskVin(vcuBefore))
                                        + ") differs from restored manifest (" + Ui.maskVin(finalMan) + "); syncing VCU…"));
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

        LinearLayout optPanel = Ui.column(activity);
        optPanel.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 4), Ui.dp(activity, 12), Ui.dp(activity, 4));
        optPanel.setBackground(Ui.subCardWash(activity));
        Switch cbBackup = Ui.toggleRow(optPanel, activity, "Back up manifest & certs first", true);

        int accent = title.toLowerCase(Locale.ROOT).contains("write") ? Ui.PRIMARY : Ui.ERROR;
        Ui.confirmSlider(activity,
                title,
                "Scooter · " + conn.target(),
                impact,
                "Slide to " + actionLabel.toLowerCase(Locale.ROOT),
                "Release to " + actionLabel.toLowerCase(Locale.ROOT),
                accent,
                optPanel,
                () -> conn.rpc() == target,
                () -> action.run(cbBackup.isChecked(), target));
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
            return "BMS restart confirmed: " + dev.sola.core.Can.Frame.formatHex(ack, ack.length);
        } catch (Exception e) {
            return "BMS restart skipped (" + e.getMessage() + ")";
        }
    }

    private void copyDisplayedVin(String vin) {
        if (vin == null || vin.isEmpty() || "(deleted)".equals(vin) || "(missing)".equals(vin)) return;
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(android.content.ClipData.newPlainText("VIN", vin));
            Ui.toast(activity, Ui.isHideVinEnabled() ? "VIN copied" : "VIN copied: " + vin);
        }
    }

    private void updateVcuVinDisplay(String vin) {
        if (vin == null || vin.isEmpty()) return;
        lastVcuVin = vin;
        tvVcuVin.setText(Ui.maskVin(vin));
        boolean isZero = VehicleReset.ZERO_VIN.equals(vin);
        tvVcuVin.setTextColor(isZero ? Ui.WARNING : Ui.TEXT);
        if (!isZero && !Ui.isHideVinEnabled()
                && etRestoreVin != null && etRestoreVin.getText().toString().trim().isEmpty()) {
            etRestoreVin.setText(vin);
        }
        refreshIdentityBadge();
    }

    private void updateManifestVinDisplay(String vin) {
        if (vin == null || vin.isEmpty()) return;
        lastManifestVin = vin;
        tvManifestVin.setText(Ui.maskVin(vin));
        boolean missingOrZero = "(deleted)".equals(vin) || "(missing)".equals(vin)
                || VehicleReset.ZERO_VIN.equals(vin);
        tvManifestVin.setTextColor(missingOrZero ? Ui.WARNING : Ui.TEXT);
        if (!missingOrZero && !Ui.isHideVinEnabled()
                && etRestoreVin != null && etRestoreVin.getText().toString().trim().isEmpty()) {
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
        if (!lastVcuVin.isEmpty() && tvVcuVin != null) {
            tvVcuVin.setText(Ui.maskVin(lastVcuVin));
        }
        if (!lastManifestVin.isEmpty() && tvManifestVin != null) {
            tvManifestVin.setText(Ui.maskVin(lastManifestVin));
        }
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
