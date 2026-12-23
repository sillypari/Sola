/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:09E3CD2612 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import dev.sola.core.Addr;
import dev.sola.core.DriveLteConfig;
import dev.sola.core.Rpc;

/**
 * Simple two-step UI for {@code connectivity_service.Drive_Mode_LTE_Disable}:
 * <ol>
 *   <li>User taps <b>Scan scooter</b> (no automatic scan on open) to check whether the
 *       Drive-mode LTE cutoff is active or unprotected.</li>
 *   <li>If needed, user proceeds to <b>Apply fix</b> ({@code FEATURE_OFF}) or
 *       <b>Restore default</b> ({@code FALSE}), with full guard checks and read-back verification.</li>
 * </ol>
 */
public final class DriveLteTab implements Tab {

    private final Activity activity;
    private final Conn conn;
    private final LinearLayout body;

    private final TextView tvPin;
    private final TextView tvJsonVal;
    private final TextView tvPrefVal;
    private final TextView tvSummary;
    private final ProgressBar busyBar;

    // SOLA-PROV:09E3CD2612 | Sola proprietary code; reuse requires written permission (see LICENSE).
    private final Button btnScanPrimary;
    private final Button btnApplyFix;
    private final LinearLayout secondaryRow;
    private final Button btnRescan;
    private final Button btnRestoreDefault;

    private final LinearLayout logBody;
    private final android.widget.ImageView tvLogToggle;
    private final TextView console;

    private volatile boolean busy;
    private boolean hasScanned;
    private boolean actionsPermitted;
    private boolean alreadyProtected;
    private boolean alreadyDefault;
    private boolean logExpanded;
    private Rpc scannedRpc;
    private final SimpleDateFormat tsFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

    private static final class ApplyOutcome {
        final DriveLteConfig.ApplyResult result;
        final DriveLteConfig.InspectState refreshed;
        final String refreshError;

        ApplyOutcome(
                DriveLteConfig.ApplyResult result,
                DriveLteConfig.InspectState refreshed,
                String refreshError) {
            this.result = result;
            this.refreshed = refreshed;
            this.refreshError = refreshError;
        }
    }

    public DriveLteTab(Activity activity, Conn conn) {
        this.activity = activity;
        this.conn = conn;
        this.body = Ui.column(activity);

        // 1. Status Card
        LinearLayout statusCard = Ui.card(activity);
        tvPin = Ui.pin(activity, "Ready", Ui.MUTED);
        statusCard.addView(Ui.cardHeader(
                activity, R.drawable.ic_lte_fix, "Drive Mode Sim Fix", tvPin));

        TextView desc = Ui.note(activity, "Keeps cellular data on while riding in Drive mode.");
        desc.setPadding(0, 0, 0, Ui.dp(activity, 10));
        statusCard.addView(desc);

        LinearLayout strip = Ui.row(activity);
        LinearLayout cardJson = Ui.subCard(activity, "Config File", Ui.DASH, Ui.TEXT);
        tvJsonVal = (TextView) cardJson.getChildAt(1);
        LinearLayout cardPref = Ui.subCard(activity, "Active Setting", Ui.DASH, Ui.TEXT);
        tvPrefVal = (TextView) cardPref.getChildAt(1);
        strip.addView(cardJson);
        strip.addView(hGap(8));
        strip.addView(cardPref);
        statusCard.addView(strip);

        statusCard.addView(Ui.space(activity, 12));

        tvSummary = Ui.text(activity, "Tap Scan scooter to check status.", 12f, Ui.MUTED);
        tvSummary.setLineSpacing(0, 1.25f);
        tvSummary.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        tvSummary.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        statusCard.addView(tvSummary, new LinearLayout.LayoutParams(-1, -2));

        busyBar = Ui.progressBar(activity);
        busyBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 6));
        bp.topMargin = Ui.dp(activity, 10);
        statusCard.addView(busyBar, bp);

        body.addView(statusCard);
        body.addView(Ui.space(activity, 12));

        // 2. Actions Card (progressive: Scan first, then Apply fix / Restore)
        LinearLayout actionCard = Ui.card(activity);
        actionCard.addView(Ui.cardHeader(activity, R.drawable.ic_lte_actions, "Actions"));

        btnScanPrimary = Ui.accent(activity, "Scan Scooter", v -> scan());
        btnScanPrimary.setMinHeight(Ui.dp(activity, 44));
        btnScanPrimary.setMinimumHeight(Ui.dp(activity, 44));
        actionCard.addView(btnScanPrimary, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        btnApplyFix = Ui.accent(activity, "Apply Fix",
                v -> checkThenConfirm(DriveLteConfig.VALUE_FEATURE_OFF));
        btnApplyFix.setMinHeight(Ui.dp(activity, 44));
        btnApplyFix.setMinimumHeight(Ui.dp(activity, 44));
        btnApplyFix.setVisibility(View.GONE);
        actionCard.addView(btnApplyFix, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        secondaryRow = Ui.row(activity);
        LinearLayout.LayoutParams srp = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        srp.topMargin = Ui.dp(activity, 8);
        btnRescan = Ui.button(activity, "Scan Again", v -> scan());
        btnRescan.setMinHeight(Ui.dp(activity, 44));
        btnRescan.setMinimumHeight(Ui.dp(activity, 44));
        btnRestoreDefault = Ui.button(activity, "Restore Default",
                v -> checkThenConfirm(DriveLteConfig.VALUE_FALSE));
        btnRestoreDefault.setMinHeight(Ui.dp(activity, 44));
        btnRestoreDefault.setMinimumHeight(Ui.dp(activity, 44));
        secondaryRow.addView(btnRescan, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        secondaryRow.addView(hGap(8));
        secondaryRow.addView(btnRestoreDefault, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        secondaryRow.setVisibility(View.GONE);
        actionCard.addView(secondaryRow, srp);

        body.addView(actionCard);
        body.addView(Ui.space(activity, 12));

        // 3. Collapsible Technical Log Card
        LinearLayout logCard = Ui.card(activity);
        tvLogToggle = new android.widget.ImageView(activity);
        tvLogToggle.setImageResource(R.drawable.arrow_drop_down_circle_24);
        tvLogToggle.setColorFilter(Ui.MUTED);
        tvLogToggle.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20)));
        LinearLayout logHeader = Ui.cardHeader(activity, R.drawable.ic_terminal, "Technical Log", tvLogToggle);
        logHeader.setOnClickListener(v -> toggleLog());
        logCard.addView(logHeader);

        logBody = Ui.column(activity);
        logBody.setVisibility(View.GONE);

        console = Ui.terminalBox(activity, "No output yet.", 3);
        android.widget.ScrollView logScroll = Ui.terminalViewport(activity, console, 280);
        logBody.addView(logScroll, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout logBtnRow = Ui.row(activity);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(activity, 8);
        Button copyLog = Ui.button(activity, "Copy Log", v -> {
            CharSequence txt = console.getText();
            if (txt == null || txt.length() == 0 || "No output yet.".contentEquals(txt)) {
                Toast.makeText(activity, "No log to copy", Toast.LENGTH_SHORT).show();
                return;
            }
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("SOLA Drive-mode log", txt));
                Toast.makeText(activity, "Log copied", Toast.LENGTH_SHORT).show();
            }
        });
        copyLog.setMinHeight(Ui.dp(activity, 44));
        copyLog.setMinimumHeight(Ui.dp(activity, 44));
        Button clearLog = Ui.button(activity, "Clear", v -> {
            console.setText("No output yet.");
            console.setTextColor(Ui.DIM);
        });
        clearLog.setMinHeight(Ui.dp(activity, 44));
        clearLog.setMinimumHeight(Ui.dp(activity, 44));
        logBtnRow.addView(copyLog, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        logBtnRow.addView(hGap(8));
        logBtnRow.addView(clearLog, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        logBody.addView(logBtnRow, clp);

        logCard.addView(logBody);
        body.addView(logCard);

        showIdleState();
    }

    @Override
    public View view() {
        return body;
    }

    @Override
    public void onShow() {
        if (busy) {
            return;
        }
        if (!conn.ready()) {
            showOffline();
        } else if (!hasScanned || conn.rpc() != scannedRpc) {
            showIdleState();
        } else {
            updateControls();
        }
    }

    @Override
    public void onHide() {
    }

    private void toggleLog() {
        logExpanded = !logExpanded;
        logBody.setVisibility(logExpanded ? View.VISIBLE : View.GONE);
        tvLogToggle.animate().rotation(logExpanded ? 180f : 0f).setDuration(160L).start();
    }

    private void scan() {
        if (busy) {
            return;
        }
        final Rpc expectedRpc = conn.rpc();
        if (expectedRpc == null) {
            showOffline();
            return;
        }
        setBusy(true);
        setPin("Scanning", Ui.MUTED);
        tvSummary.setText("Checking scooter…");
        tvSummary.setTextColor(Ui.MUTED);
        appendLog("Scanning som_service_config.json and connectivityservice prefs…");
        conn.run(rpc -> {
            if (rpc != expectedRpc) {
                throw new IllegalStateException("Scooter connection changed.");
            }
            String out = rpc.runScript("sola-drive-lte-check.sh", DriveLteConfig.inspectScript(), 15_000);
            return DriveLteConfig.parseInspectOutput(out);
        }, (state, err) -> {
            if (!isUiAlive()) {
                return;
            }
            setBusy(false);
            if (err != null) {
                hasScanned = false;
                actionsPermitted = false;
                scannedRpc = null;
                String msg = err.getMessage() == null ? "Scan failed." : err.getMessage();
                setPin("ERROR", Ui.ERROR);
                tvSummary.setText(msg);
                tvSummary.setTextColor(Ui.ERROR);
                appendLog("ERROR: " + msg);
                updateControls();
                return;
            }
            hasScanned = true;
            scannedRpc = expectedRpc;
            renderState(state);
            appendLog("Read [" + profileLabel(state) + "] " + state.configSource
                    + " → " + state.driveModeLteDisable
                    + " · Pref → " + state.sharedPrefLteFlag
                    + " | Band3=" + state.band3Action
                    + " JioGain=" + state.jioGain
                    + " CFUN0=" + state.activateCfunCloud);
        });
    }

    private void checkThenConfirm(String targetValue) {
        if (busy) {
            return;
        }
        final Rpc expectedRpc = conn.rpc();
        if (expectedRpc == null) {
            showOffline();
            return;
        }
        setBusy(true);
        setPin("Checking", Ui.MUTED);
        tvSummary.setText("Running safety check…");
        tvSummary.setTextColor(Ui.MUTED);
        appendLog("Pre-flight guard check before setting " + targetValue + "…");
        conn.run(rpc -> {
            if (rpc != expectedRpc) {
                throw new IllegalStateException("Scooter connection changed.");
            }
            String out = rpc.runScript("sola-drive-lte-check.sh", DriveLteConfig.inspectScript(), 15_000);
            return DriveLteConfig.parseInspectOutput(out);
        }, (state, err) -> {
            if (!isUiAlive()) {
                return;
            }
            setBusy(false);
            if (err != null) {
                actionsPermitted = false;
                String msg = err.getMessage() == null ? "Safety check failed." : err.getMessage();
                setPin("ERROR", Ui.ERROR);
                tvSummary.setText(msg);
                tvSummary.setTextColor(Ui.ERROR);
                appendLog("ERROR: " + msg);
                updateControls();
                return;
            }
            hasScanned = true;
            scannedRpc = expectedRpc;
            renderState(state);
            if (state.immutable) {
                appendLog("ABORTED: " + state.dataConfigPath + " is immutable (+i).");
                return;
            }
            if (!state.keyEditable) {
                appendLog("ABORTED: Drive_Mode_LTE_Disable is absent or duplicated.");
                return;
            }
            if (state.hasBroadcastWarnings()) {
                showGuardOverrideDialog(state, targetValue, expectedRpc);
            } else {
                showConfirmDialog(state, targetValue, expectedRpc);
            }
        });
    }

    private void showGuardOverrideDialog(
            DriveLteConfig.InspectState state,
            String targetValue,
            Rpc expectedRpc) {
        if (!isUiAlive()) {
            return;
        }
        StringBuilder msg = new StringBuilder();
        msg.append("Applying this change notifies MoveOS to reload config, and one or more related settings are non-default:\n\n");
        for (String warning : state.broadcastWarnings) {
            msg.append("• ").append(warning).append('\n');
        }
        msg.append("\nScooter · ").append(scooterTargetLabel())
                .append("\n\nNothing has been changed yet.");

        if (!isUiAlive()) {
            return;
        }
        Ui.confirmDialog(activity, "Safety Warning", msg.toString(),
                "Cancel", "Override & Apply", true,
                () -> executeApply(targetValue, state.profile, expectedRpc));
    }

    private void showConfirmDialog(
            DriveLteConfig.InspectState state,
            String targetValue,
            Rpc expectedRpc) {
        if (!isUiAlive()) {
            return;
        }
        boolean applyingFix = DriveLteConfig.VALUE_FEATURE_OFF.equals(targetValue);
        boolean preventive = applyingFix && alreadyDefault;
        String actionTitle = !applyingFix
                ? "Restore default setting?"
                : (preventive ? "Force LTE On?" : "Apply Drive-mode LTE fix?");
        String detail = !applyingFix
                ? "Restores the default Off setting (a 12 V dip can turn the cutoff back on)."
                : (preventive
                        ? "No issue is active right now. This locks the cutoff off (FEATURE_OFF) so a 12 V dip cannot turn it back on later."
                        : "Turns off the Drive-mode LTE cutoff so cellular data stays on while riding, even after a 12 V dip.");
        String backupNote = state.backupExists
                ? "Your existing backup is kept."
                : "A backup will be saved first.";
        String msg = detail + "\n\n" + backupNote + "\nScooter · " + scooterTargetLabel();

        Ui.confirmDialog(activity, actionTitle, msg,
                "Cancel", !applyingFix ? "Restore" : (preventive ? "Force on" : "Apply fix"),
                false, () -> executeApply(targetValue, state.profile, expectedRpc));
    }

    private void executeApply(
            String targetValue,
            DriveLteConfig.GenerationProfile profile,
            Rpc expectedRpc) {
        if (!isUiAlive()) {
            return;
        }
        if (conn.rpc() != expectedRpc) {
            showOfflineIfNeeded();
            Toast.makeText(activity, "Scooter connection changed.", Toast.LENGTH_SHORT).show();
            return;
        }
        setBusy(true);
        setPin("Applying", Ui.MUTED);
        tvSummary.setText(DriveLteConfig.VALUE_FEATURE_OFF.equals(targetValue)
                ? "Applying fix and verifying…"
                : "Restoring default and verifying…");
        tvSummary.setTextColor(Ui.MUTED);
        appendLog("Applying " + targetValue + " (" + profile.dataPath + ") and verifying read-back…");
        conn.run(rpc -> {
            if (rpc != expectedRpc) {
                throw new IllegalStateException("Scooter connection changed.");
            }
            String applyOut = rpc.runScript(
                    "sola-drive-lte-apply.sh", DriveLteConfig.applyScript(targetValue, profile), 25_000);
            DriveLteConfig.ApplyResult res =
                    DriveLteConfig.parseApplyOutput(applyOut, targetValue, profile);
            DriveLteConfig.InspectState refreshed = null;
            String refreshError = null;
            if (res.verified) {
                try {
                    String checkOut = rpc.runScript(
                            "sola-drive-lte-check.sh", DriveLteConfig.inspectScript(), 15_000);
                    refreshed = DriveLteConfig.parseInspectOutput(checkOut);
                } catch (Exception refreshEx) {
                    refreshError = refreshEx.getMessage();
                }
            }
            return new ApplyOutcome(res, refreshed, refreshError);
        }, (outcome, err) -> {
            if (!isUiAlive()) {
                return;
            }
            setBusy(false);
            if (err != null) {
                actionsPermitted = false;
                String msg = err.getMessage() == null ? "Apply failed." : err.getMessage();
                setPin("ERROR", Ui.ERROR);
                tvSummary.setText(msg);
                tvSummary.setTextColor(Ui.ERROR);
                appendLog("ERROR: " + msg);
                updateControls();
                return;
            }
            DriveLteConfig.ApplyResult res = outcome.result;
            if (outcome.refreshed != null) {
                hasScanned = true;
                scannedRpc = expectedRpc;
                renderState(outcome.refreshed);
            }
            if (!res.verified) {
                if (!res.jsonValue.isEmpty()) {
                    tvJsonVal.setText(friendlyValue(res.jsonValue));
                    tvJsonVal.setTextColor(colorForValue(res.jsonValue));
                }
                if (!res.sharedPrefValue.isEmpty()) {
                    tvPrefVal.setText(friendlyValue(res.sharedPrefValue));
                    tvPrefVal.setTextColor(colorForValue(res.sharedPrefValue));
                }
                if (outcome.refreshed == null) {
                    if (res.errorMessage.contains("immutable (+i)")
                            || res.errorMessage.contains("absent or duplicated")) {
                        actionsPermitted = false;
                    }
                }
                setPin("FAILED", Ui.ERROR);
                tvSummary.setText(res.errorMessage);
                tvSummary.setTextColor(Ui.ERROR);
                appendLog("ERROR: " + res.errorMessage);
                updateControls();
                return;
            }
            if (outcome.refreshed == null) {
                hasScanned = true;
                scannedRpc = expectedRpc;
                alreadyProtected = DriveLteConfig.VALUE_FEATURE_OFF.equals(res.targetValue);
                alreadyDefault = DriveLteConfig.VALUE_FALSE.equals(res.targetValue);
                actionsPermitted = true;
                tvJsonVal.setText(friendlyValue(res.jsonValue));
                tvJsonVal.setTextColor(colorForValue(res.jsonValue));
                tvPrefVal.setText(friendlyValue(res.sharedPrefValue));
                tvPrefVal.setTextColor(colorForValue(res.sharedPrefValue));
                if (alreadyProtected) {
                    setPin("PROTECTED", Ui.POSITIVE);
                    tvSummary.setText("No issue found — LTE cutoff is locked off, even after a 12 V dip.");
                    tvSummary.setTextColor(Ui.POSITIVE);
                } else {
                    setPin("NO ISSUE", Ui.POSITIVE);
                    tvSummary.setText("No issue found — LTE cutoff is off. Optional: tap Force LTE On so a 12 V dip can't turn it on later.");
                    tvSummary.setTextColor(Ui.MUTED);
                }
                updateControls();
            }
            appendLog("VERIFIED: " + res.dataConfigPath + " → \"" + res.jsonValue
                    + "\" | Broadcast: " + res.broadcastOutput);
            if (outcome.refreshError != null && !outcome.refreshError.trim().isEmpty()) {
                appendLog("NOTE: Post-apply refresh failed (" + outcome.refreshError + ").");
            }
        });
    }

    private void renderState(DriveLteConfig.InspectState state) {
        tvJsonVal.setText(friendlyValue(state.driveModeLteDisable));
        tvJsonVal.setTextColor(colorForValue(state.driveModeLteDisable));

        tvPrefVal.setText(friendlyValue(state.sharedPrefLteFlag));
        tvPrefVal.setTextColor(colorForValue(state.sharedPrefLteFlag));

        alreadyProtected = state.isFeatureOffVerified();
        alreadyDefault = DriveLteConfig.VALUE_FALSE.equals(state.driveModeLteDisable)
                && DriveLteConfig.VALUE_FALSE.equals(state.sharedPrefLteFlag);
        actionsPermitted = !state.immutable && state.keyEditable;

        if (state.immutable) {
            setPin("LOCKED", Ui.WARNING);
            tvSummary.setText("Config file is locked (likely by OpenDash). Manage LTE there instead.");
            tvSummary.setTextColor(Ui.WARNING);
        } else if (!state.keyEditable) {
            setPin("UNSUPPORTED", Ui.WARNING);
            tvSummary.setText("This LTE setting was not found or is duplicated on this scooter.");
            tvSummary.setTextColor(Ui.WARNING);
        } else if (alreadyProtected) {
            setPin("PROTECTED", Ui.POSITIVE);
            tvSummary.setText("No issue found — LTE cutoff is locked off, even after a 12 V dip.");
            tvSummary.setTextColor(Ui.POSITIVE);
        } else if ("TRUE".equals(state.driveModeLteDisable) || "TRUE".equals(state.sharedPrefLteFlag)) {
            setPin("ISSUE FOUND", Ui.WARNING);
            tvSummary.setText("Drive-mode LTE cutoff is ON. Tap Apply fix to turn it off.");
            tvSummary.setTextColor(Ui.WARNING);
        } else if (alreadyDefault) {
            setPin("NO ISSUE", Ui.POSITIVE);
            tvSummary.setText("No issue found — LTE cutoff is off. Optional: tap Force LTE On so a 12 V dip can't turn it on later.");
            tvSummary.setTextColor(Ui.MUTED);
        } else {
            setPin("CHECK", Ui.MUTED);
            tvSummary.setText("Settings don't match. Tap Apply fix to lock the cutoff off.");
            tvSummary.setTextColor(Ui.MUTED);
        }

        if (state.hasBroadcastWarnings()) {
            tvSummary.setText(tvSummary.getText()
                    + "\nNote: non-default system flags detected; you'll see a warning before applying.");
            tvSummary.setTextColor(Ui.WARNING);
        }

        btnApplyFix.setText(alreadyDefault ? "Force LTE On" : "Apply fix");
        updateControls();
    }

    private String friendlyValue(String raw) {
        if (DriveLteConfig.VALUE_FEATURE_OFF.equals(raw)) {
            return "Locked off";
        }
        if (DriveLteConfig.VALUE_FALSE.equals(raw)) {
            return "Off (default)";
        }
        if ("TRUE".equals(raw)) {
            return "Cutoff ON";
        }
        if (raw == null || raw.isEmpty()) {
            return Ui.DASH;
        }
        return raw;
    }

    private String profileLabel(DriveLteConfig.InspectState state) {
        String base = state.profile == DriveLteConfig.GenerationProfile.GEN3 ? "Gen 3" : "Gen 1/2";
        return state.serviceVersion.isEmpty() ? base : base + " (svc " + state.serviceVersion + ")";
    }

    private void showIdleState() {
        hasScanned = false;
        actionsPermitted = false;
        alreadyProtected = false;
        alreadyDefault = false;
        scannedRpc = null;
        if (!conn.ready()) {
            showOffline();
            return;
        }
        setPin("READY", Ui.MUTED);
        tvJsonVal.setText(Ui.DASH);
        tvJsonVal.setTextColor(Ui.MUTED);
        tvPrefVal.setText(Ui.DASH);
        tvPrefVal.setTextColor(Ui.MUTED);
        tvSummary.setText("Tap Scan scooter to check if the Drive-mode LTE cutoff is active.");
        tvSummary.setTextColor(Ui.MUTED);
        updateControls();
    }

    private void showOffline() {
        hasScanned = false;
        actionsPermitted = false;
        alreadyProtected = false;
        alreadyDefault = false;
        scannedRpc = null;
        setPin("OFFLINE", Ui.DIM);
        tvJsonVal.setText(Ui.DASH);
        tvJsonVal.setTextColor(Ui.MUTED);
        tvPrefVal.setText(Ui.DASH);
        tvPrefVal.setTextColor(Ui.MUTED);
        tvSummary.setText("Connect to scooter to scan.");
        tvSummary.setTextColor(Ui.MUTED);
        updateControls();
    }

    private void showOfflineIfNeeded() {
        if (!conn.ready()) {
            showOffline();
        }
    }

    private int colorForValue(String value) {
        if (DriveLteConfig.VALUE_FEATURE_OFF.equals(value)) {
            return Ui.POSITIVE;
        }
        if ("TRUE".equals(value)) {
            return Ui.WARNING;
        }
        return Ui.TEXT;
    }

    private void setPin(String text, int color) {
        tvPin.setText(text == null ? "" : text.toUpperCase(Locale.US));
        tvPin.setTextColor(color);
        tvPin.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
    }

    private void setBusy(boolean active) {
        this.busy = active;
        busyBar.setVisibility(active ? View.VISIBLE : View.GONE);
        updateControls();
    }

    private void updateControls() {
        boolean connected = conn.ready();
        boolean showApply = hasScanned && connected && actionsPermitted && !alreadyProtected;
        boolean showSecondary = hasScanned && connected;

        btnScanPrimary.setVisibility(showSecondary ? View.GONE : View.VISIBLE);
        Ui.setButtonEnabled(btnScanPrimary, !busy && connected);

        btnApplyFix.setVisibility(showApply ? View.VISIBLE : View.GONE);
        Ui.setButtonEnabled(btnApplyFix, !busy && showApply);
        if (alreadyDefault) {
            btnApplyFix.setBackground(Ui.rippleRound(activity, Ui.SURFACE_MID, 10, Ui.alpha(Ui.TEXT, 0x14)));
            btnApplyFix.setTextColor(Ui.TEXT);
        } else {
            btnApplyFix.setBackground(Ui.rippleRound(activity, Ui.PRIMARY, 10, Ui.alpha(Ui.ACCENT_TEXT, 0x26)));
            btnApplyFix.setTextColor(Ui.ACCENT_TEXT);
        }

        LinearLayout.LayoutParams srp = (LinearLayout.LayoutParams) secondaryRow.getLayoutParams();
        if (srp != null) {
            srp.topMargin = showApply ? Ui.dp(activity, 8) : 0;
            secondaryRow.setLayoutParams(srp);
        }
        secondaryRow.setVisibility(showSecondary ? View.VISIBLE : View.GONE);
        Ui.setButtonEnabled(btnRescan, !busy && connected);

        boolean restoreEnabled = !busy && connected && actionsPermitted && !alreadyDefault;
        btnRestoreDefault.setVisibility(actionsPermitted ? View.VISIBLE : View.GONE);
        Ui.setButtonEnabled(btnRestoreDefault, restoreEnabled);
    }

    private String scooterTargetLabel() {
        Addr.Target target = conn.target();
        return target == null ? "connected scooter" : target.toString();
    }

    private boolean isUiAlive() {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    private View hGap(int dp) {
        View v = new View(activity);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                Ui.dp(activity, dp), 1));
        return v;
    }

    private void appendLog(String msg) {
        if (msg == null || msg.trim().isEmpty()) {
            return;
        }
        String entry = "[" + tsFmt.format(new Date()) + "] " + msg.trim();
        String prev = console.getText().toString();
        String combined;
        if (prev.startsWith("No output yet.")) {
            combined = entry;
        } else {
            combined = prev + "\n" + entry;
            if (combined.length() > 6000) {
                combined = combined.substring(combined.length() - 6000);
            }
        }
        console.setText(Ui.formatLogText(combined));
        console.setTextColor(Ui.TEXT);
        if (console.getParent() != null && console.getParent().getParent() instanceof android.widget.ScrollView) {
            android.widget.ScrollView sv = (android.widget.ScrollView) console.getParent().getParent();
            sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        }
    }
}
