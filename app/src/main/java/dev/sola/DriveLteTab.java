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
 * Inspects and updates {@code connectivity_service.Drive_Mode_LTE_Disable} in
 * {@code som_service_config.json} (Gen 1/2 {@code /data/ola/config} and Gen 3
 * {@code /data/vendor/ola/config}) so MoveOS keeps cellular data active in Drive mode,
 * even after a 12 V / DC-DC dip.
 */
public final class DriveLteTab implements Tab {

    private final Activity activity;
    private final Conn conn;
    private final LinearLayout body;

    private final TextView tvPin;
    private final TextView tvJsonVal;
    private final TextView tvPrefVal;
    private final TextView tvGuardsNote;
    private final ProgressBar busyBar;
    private final Button btnRefresh;
    private final Button btnFeatureOff;
    private final Button btnRestoreFalse;
    private final TextView console;

    private volatile boolean busy;
    private boolean actionsPermitted;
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

        // 1. Overview & Live State Card
        LinearLayout statusCard = Ui.card(activity);
        tvPin = Ui.pin(activity, "Checking", Ui.MUTED);
        statusCard.addView(Ui.cardHeader(
                activity, R.drawable.ev_mobiledata_badge_24, "Drive-mode LTE fix", tvPin));

        TextView desc = Ui.note(activity,
                "MoveOS disables the modem (AT+CFUN=0) in Drive mode when Drive_Mode_LTE_Disable "
                        + "is TRUE. A 12 V dip (DCDC_LOW_THRESH_REACHED) automatically flips FALSE back "
                        + "to TRUE, whereas FEATURE_OFF is retained.\n\n"
                        + "Supports Gen 1/2 (/data/ola/config) and Gen 3 (/data/vendor/ola/config). "
                        + "Only applies to software Drive-mode cellular cutoffs (not hardware SIM/eSIM faults).");
        desc.setLineSpacing(0, 1.25f);
        desc.setPadding(0, 0, 0, Ui.dp(activity, 12));
        statusCard.addView(desc);

        LinearLayout strip = Ui.row(activity);
        LinearLayout cardJson = Ui.subCard(activity, "JSON config", Ui.DASH, Ui.TEXT);
        tvJsonVal = (TextView) cardJson.getChildAt(1);
        LinearLayout cardPref = Ui.subCard(activity, "Service pref", Ui.DASH, Ui.TEXT);
        tvPrefVal = (TextView) cardPref.getChildAt(1);
        strip.addView(cardJson);
        strip.addView(hGap(8));
        strip.addView(cardPref);
        statusCard.addView(strip);

        statusCard.addView(Ui.space(activity, 10));

        tvGuardsNote = Ui.text(activity, "Connect to scooter and refresh to inspect guards.", 11.5f, Ui.MUTED);
        tvGuardsNote.setLineSpacing(0, 1.25f);
        tvGuardsNote.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 10, 0));
        tvGuardsNote.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12), Ui.dp(activity, 8));
        statusCard.addView(tvGuardsNote, new LinearLayout.LayoutParams(-1, -2));

        busyBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        busyBar.setIndeterminate(true);
        busyBar.setIndeterminateTintList(ColorStateList.valueOf(Ui.PRIMARY));
        busyBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 3));
        bp.topMargin = Ui.dp(activity, 10);
        statusCard.addView(busyBar, bp);

        body.addView(statusCard);
        body.addView(Ui.space(activity, 12));

        // 2. Actions Card
        LinearLayout actionCard = Ui.card(activity);
        actionCard.addView(Ui.cardHeader(activity, R.drawable.ic_vehicle_wrench, "Actions"));

        btnFeatureOff = Ui.accent(activity, "Keep LTE on in Drive (FEATURE_OFF)",
                v -> checkThenConfirm(DriveLteConfig.VALUE_FEATURE_OFF));
        btnFeatureOff.setMinHeight(Ui.dp(activity, 44));
        btnFeatureOff.setMinimumHeight(Ui.dp(activity, 44));
        actionCard.addView(btnFeatureOff, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        actionCard.addView(Ui.space(activity, 8));

        LinearLayout secondaryRow = Ui.row(activity);
        btnRefresh = Ui.button(activity, "Refresh state", v -> refresh());
        btnRefresh.setMinHeight(Ui.dp(activity, 44));
        btnRefresh.setMinimumHeight(Ui.dp(activity, 44));
        btnRestoreFalse = Ui.button(activity, "Restore stock (FALSE)",
                v -> checkThenConfirm(DriveLteConfig.VALUE_FALSE));
        btnRestoreFalse.setMinHeight(Ui.dp(activity, 44));
        btnRestoreFalse.setMinimumHeight(Ui.dp(activity, 44));
        secondaryRow.addView(btnRefresh, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        secondaryRow.addView(hGap(8));
        secondaryRow.addView(btnRestoreFalse, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actionCard.addView(secondaryRow);

        body.addView(actionCard);
        body.addView(Ui.space(activity, 12));

        // 3. Output Card
        LinearLayout logCard = Ui.card(activity);
        console = Ui.text(activity, "No activity yet.", 11.5f, Ui.DIM);
        Button clearLog = Ui.button(activity, "Clear", v -> {
            console.setText("No activity yet.");
            console.setTextColor(Ui.DIM);
        });
        clearLog.setMinWidth(Ui.dp(activity, 56));
        clearLog.setMinimumWidth(Ui.dp(activity, 56));
        logCard.addView(Ui.cardHeader(activity, R.drawable.ic_terminal, "Verification log", clearLog));
        console.setTypeface(Typeface.MONOSPACE);
        console.setLineSpacing(0, 1.25f);
        console.setTextIsSelectable(true);
        console.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        console.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        console.setMinLines(4);
        logCard.addView(console);
        body.addView(logCard);

        updateButtonStates();
    }

    @Override
    public View view() {
        return body;
    }

    @Override
    public void onShow() {
        refresh();
    }

    @Override
    public void onHide() {
    }

    private void refresh() {
        if (busy) {
            return;
        }
        if (!conn.ready()) {
            showOffline();
            return;
        }
        setBusy(true);
        appendLog("Inspecting som_service_config.json and connectivityservice prefs...");
        conn.run(rpc -> {
            String out = rpc.runScript("sola-drive-lte-check.sh", DriveLteConfig.inspectScript(), 15_000);
            return DriveLteConfig.parseInspectOutput(out);
        }, (state, err) -> {
            if (!isUiAlive()) {
                return;
            }
            setBusy(false);
            if (err != null) {
                actionsPermitted = false;
                updateButtonStates();
                setPin("ERROR", Ui.ERROR);
                appendLog("ERROR: " + err.getMessage());
                return;
            }
            renderState(state);
            appendLog("Read [" + profileLabel(state) + "] " + state.configSource
                    + " -> " + state.driveModeLteDisable
                    + " | SharedPrefs -> " + state.sharedPrefLteFlag);
        });
    }

    private void checkThenConfirm(String targetValue) {
        if (busy) {
            return;
        }
        final Rpc expectedRpc = conn.rpc();
        if (expectedRpc == null) {
            showOffline();
            appendLog("ABORTED: Connect to scooter first.");
            return;
        }
        setBusy(true);
        appendLog("Running pre-flight guard check before setting " + targetValue + "...");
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
                updateButtonStates();
                setPin("ERROR", Ui.ERROR);
                appendLog("ERROR: " + err.getMessage());
                return;
            }
            renderState(state);
            if (state.immutable) {
                appendLog("ABORTED: " + state.dataConfigPath
                        + " is immutable (+i), likely protected by OpenDash. Manage LTE inside OpenDash or clear chattr -i first.");
                return;
            }
            if (!state.keyEditable) {
                appendLog("ABORTED: Drive_Mode_LTE_Disable is absent or duplicated in "
                        + state.configSource + "; leaving config unmodified.");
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
        msg.append("Broadcasting com.olaelectric.configUpdated triggers OTAConfigDataBroadcast, ")
                .append("and one or more sibling settings differ from stock defaults:\n\n");
        for (String warning : state.broadcastWarnings) {
            msg.append("• ").append(warning).append('\n');
        }
        msg.append("\nTarget file: ").append(state.dataConfigPath)
                .append("\nTarget value: ").append(targetValue)
                .append("\nScooter · ").append(scooterTargetLabel())
                .append("\n\nNo files have been modified yet. Override only if you accept those side effects.");

        AlertDialog dialog = Ui.dialog(activity)
                .setTitle("Broadcast safety warning")
                .setMessage(msg.toString())
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Override & Apply",
                        (d, w) -> executeApply(targetValue, state.profile, expectedRpc))
                .create();
        if (!isUiAlive()) {
            return;
        }
        dialog.show();
        Button overrideBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (overrideBtn != null) {
            overrideBtn.setTextColor(Ui.ERROR);
            overrideBtn.setTypeface(Typeface.DEFAULT_BOLD);
        }
    }

    private void showConfirmDialog(
            DriveLteConfig.InspectState state,
            String targetValue,
            Rpc expectedRpc) {
        if (!isUiAlive()) {
            return;
        }
        String actionTitle = DriveLteConfig.VALUE_FEATURE_OFF.equals(targetValue)
                ? "Disable Drive-mode LTE cutoff?"
                : "Restore stock Drive-mode LTE flag?";
        String backupNote = state.backupExists
                ? "Existing .bak backup will be preserved."
                : "A .bak backup will be saved before editing.";
        String msg = "Profile: " + profileLabel(state)
                + "\nTarget: " + state.dataConfigPath
                + "\n\nSets Drive_Mode_LTE_Disable to \"" + targetValue + "\", sends "
                + DriveLteConfig.BROADCAST_ACTION + " to " + DriveLteConfig.CONNECTIVITY_PKG
                + ", and reads back both JSON and SharedPreferences to verify.\n\n"
                + backupNote + "\nScooter · " + scooterTargetLabel();

        AlertDialog dialog = Ui.dialog(activity)
                .setTitle(actionTitle)
                .setMessage(msg)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply " + targetValue,
                        (d, w) -> executeApply(targetValue, state.profile, expectedRpc))
                .create();
        if (!isUiAlive()) {
            return;
        }
        dialog.show();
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
        appendLog("Applying Drive_Mode_LTE_Disable = \"" + targetValue + "\" ("
                + profile.dataPath + ") and verifying read-back...");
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
                updateButtonStates();
                setPin("ERROR", Ui.ERROR);
                appendLog("ERROR: " + err.getMessage());
                return;
            }
            DriveLteConfig.ApplyResult res = outcome.result;
            if (outcome.refreshed != null) {
                renderState(outcome.refreshed);
            }
            if (!res.verified) {
                if (!res.jsonValue.isEmpty()) {
                    tvJsonVal.setText(res.jsonValue);
                    tvJsonVal.setTextColor(colorForValue(res.jsonValue));
                }
                if (!res.sharedPrefValue.isEmpty()) {
                    tvPrefVal.setText(res.sharedPrefValue);
                    tvPrefVal.setTextColor(colorForValue(res.sharedPrefValue));
                }
                if (outcome.refreshed == null) {
                    if (res.errorMessage.contains("immutable (+i)") || res.errorMessage.contains("absent or duplicated")) {
                        actionsPermitted = false;
                    }
                    updateButtonStates();
                }
                setPin("FAILED", Ui.ERROR);
                appendLog("ERROR: " + res.errorMessage);
                return;
            }
            if (outcome.refreshed == null) {
                tvJsonVal.setText(res.jsonValue);
                tvJsonVal.setTextColor(colorForValue(res.jsonValue));
                tvPrefVal.setText(res.sharedPrefValue);
                tvPrefVal.setTextColor(colorForValue(res.sharedPrefValue));
                if (DriveLteConfig.VALUE_FEATURE_OFF.equals(res.targetValue)) {
                    setPin("FEATURE OFF", Ui.POSITIVE);
                } else {
                    setPin("FALSE (UNPROTECTED)", Ui.MUTED);
                }
                actionsPermitted = true;
                updateButtonStates();
            }
            appendLog("VERIFIED: " + res.dataConfigPath + " -> \"" + res.jsonValue
                    + "\" (JSON & SharedPrefs match) | Broadcast: " + res.broadcastOutput);
            if (outcome.refreshError != null && !outcome.refreshError.trim().isEmpty()) {
                appendLog("NOTE: Post-apply state refresh failed (" + outcome.refreshError + "), but verified read-back already succeeded.");
            }
        });
    }

    private void renderState(DriveLteConfig.InspectState state) {
        tvJsonVal.setText(state.driveModeLteDisable);
        tvJsonVal.setTextColor(colorForValue(state.driveModeLteDisable));

        tvPrefVal.setText(state.sharedPrefLteFlag);
        tvPrefVal.setTextColor(colorForValue(state.sharedPrefLteFlag));

        if (state.immutable) {
            setPin("IMMUTABLE", Ui.WARNING);
        } else if (state.isFeatureOffVerified()) {
            setPin("FEATURE OFF", Ui.POSITIVE);
        } else if ("TRUE".equals(state.driveModeLteDisable) || "TRUE".equals(state.sharedPrefLteFlag)) {
            setPin("LTE CUTOFF ON", Ui.WARNING);
        } else if (DriveLteConfig.VALUE_FALSE.equals(state.driveModeLteDisable)) {
            setPin("FALSE (UNPROTECTED)", Ui.MUTED);
        } else {
            setPin("CHECK", Ui.MUTED);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Profile: ").append(profileLabel(state))
                .append("\nSource: ").append(state.configSource)
                .append(state.dataExists ? " (writable copy)" : " (factory fallback)")
                .append(state.backupExists ? " · .bak saved" : " · no .bak yet");
        if (state.immutable) {
            sb.append("\nLocked: immutable (+i) flag set on ").append(state.dataConfigPath).append('.');
        }
        if (!state.keyEditable) {
            sb.append("\nNote: Drive_Mode_LTE_Disable is absent or duplicated; editing disabled.");
        }
        sb.append("\nGuards: Band3=").append(state.band3Action)
                .append(" | JioGain=").append(state.jioGain)
                .append(" | CloudCFUN0=").append(state.activateCfunCloud);
        if (state.hasBroadcastWarnings() || state.immutable || !state.keyEditable) {
            if (state.hasBroadcastWarnings()) {
                sb.append("\nWarning: non-default sibling value(s); confirmation will prompt before broadcasting.");
            }
            tvGuardsNote.setTextColor(Ui.WARNING);
        } else {
            tvGuardsNote.setTextColor(Ui.MUTED);
        }
        tvGuardsNote.setText(sb.toString());
        actionsPermitted = !state.immutable && state.keyEditable;
        updateButtonStates();
    }

    private String profileLabel(DriveLteConfig.InspectState state) {
        String base = state.profile == DriveLteConfig.GenerationProfile.GEN3 ? "Gen 3" : "Gen 1/2";
        return state.serviceVersion.isEmpty() ? base : base + " (svc " + state.serviceVersion + ")";
    }

    private void showOffline() {
        actionsPermitted = false;
        updateButtonStates();
        setPin("OFFLINE", Ui.DIM);
        tvJsonVal.setText(Ui.DASH);
        tvJsonVal.setTextColor(Ui.MUTED);
        tvPrefVal.setText(Ui.DASH);
        tvPrefVal.setTextColor(Ui.MUTED);
        tvGuardsNote.setText("Connect to scooter to inspect som_service_config.json and broadcast guards.");
        tvGuardsNote.setTextColor(Ui.MUTED);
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
        updateButtonStates();
    }

    private void updateButtonStates() {
        boolean refreshEnabled = !busy;
        boolean actionsEnabled = !busy && conn.ready() && actionsPermitted;
        btnRefresh.setEnabled(refreshEnabled);
        btnRefresh.setAlpha(refreshEnabled ? 1f : 0.5f);
        btnFeatureOff.setEnabled(actionsEnabled);
        btnFeatureOff.setAlpha(actionsEnabled ? 1f : 0.4f);
        btnRestoreFalse.setEnabled(actionsEnabled);
        btnRestoreFalse.setAlpha(actionsEnabled ? 1f : 0.4f);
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
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, dp), android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        return v;
    }

    private void appendLog(String msg) {
        if (msg == null || msg.trim().isEmpty()) {
            return;
        }
        String entry = "[" + tsFmt.format(new Date()) + "] " + msg.trim();
        String prev = console.getText().toString();
        if (prev.startsWith("No activity yet.")) {
            console.setText(entry);
        } else {
            String combined = prev + "\n" + entry;
            if (combined.length() > 6000) {
                combined = combined.substring(combined.length() - 6000);
            }
            console.setText(combined);
        }
        console.setTextColor(Ui.TEXT);
    }
}
