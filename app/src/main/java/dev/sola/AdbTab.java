/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:384AEACF96 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;

import dev.sola.core.Rpc;
import dev.sola.core.Provision;

/**
 * A root shell over gRPC, plus reversible wireless ADB.
 *
 * <p>{@code ExecuteADBCommand} does not use a shell: it splits the string on
 * whitespace and execs it. So every command here is wrapped in {@code sh -c}
 * with its spaces replaced by {@code ${IFS}}, which the shell expands back.
 * That is what makes pipes, redirection and flags with values work.
 *
 * <p>The ADB buttons do what Axiom does, but without Shizuku: they write a
 * public key to {@code /data/local/tmp}, bind-mount it over {@code /adb_keys},
 * and set the network mode to {@code mfg}. The private key never leaves this
 * phone. Undo removes the mount and puts the mode back.
 */
public final class AdbTab implements Tab {

    private static final String PREFS = "ola";
    // SOLA-PROV:384AEACF96 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private static final String KEY_PREVIOUS = "adb_previous_mode";

    private final MainActivity activity;
    private final Conn conn;
    private final LinearLayout body;
    private EditText input;
    private TextView output;
    private TextView adbResult;

    public AdbTab(MainActivity activity, Conn conn) {
        this.activity = activity;
        this.conn = conn;
        this.body = Ui.column(activity);

        body.addView(provisioning(), topMargin(0));

        // Terminal Command Input Container (Quick Presets removed for cleaner focus)
        LinearLayout inputCard = Ui.column(activity);
        inputCard.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 14, 0));
        inputCard.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 12), Ui.dp(activity, 12), Ui.dp(activity, 12));

        TextView tvInputPrompt = Ui.text(activity, "Command", 12f, Ui.MUTED);
        tvInputPrompt.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tvInputPrompt.setPadding(Ui.dp(activity, 2), 0, 0, Ui.dp(activity, 8));
        inputCard.addView(tvInputPrompt);

        // Distinct recessed/white input box with subtle border so it clearly looks editable
        input = Ui.inputField(activity, "Type shell command…", true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setBackground(Ui.round(activity, Ui.isDarkTheme() ? Ui.BG : Ui.SURFACE, 10, Ui.LINE));
        input.setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 46));
        inputCard.addView(input, inputLp);

        // Action Buttons Row inside inputCard
        LinearLayout buttons = Ui.row(activity);
        buttons.setPadding(0, Ui.dp(activity, 10), 0, 0);

        Button btnRun = Ui.accent(activity, "Run Command", v -> run());
        btnRun.setMinHeight(Ui.dp(activity, 44));
        btnRun.setMinimumHeight(Ui.dp(activity, 44));

        Button btnClear = Ui.button(activity, "Clear", v -> {
            input.setText("");
            output.setText("No output yet.");
            output.setTextColor(Ui.DIM);
        });
        btnClear.setBackground(Ui.rippleRound(activity, Ui.isDarkTheme() ? Ui.SURFACE_MID : Ui.SURFACE, 10, Ui.alpha(Ui.TEXT, 0x10)));
        btnClear.setMinHeight(Ui.dp(activity, 44));
        btnClear.setMinimumHeight(Ui.dp(activity, 44));

        buttons.addView(btnRun, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        gap.leftMargin = Ui.dp(activity, 8);
        buttons.addView(btnClear, gap);

        inputCard.addView(buttons);
        body.addView(inputCard, topMargin(12));

        // Shell Output Terminal Card
        LinearLayout outHeader = Ui.row(activity);
        outHeader.setPadding(0, Ui.dp(activity, 14), 0, Ui.dp(activity, 6));
        TextView tvOutputLabel = Ui.text(activity, "Output", 12f, Ui.MUTED);
        tvOutputLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        outHeader.addView(tvOutputLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView copyBtn = Ui.text(activity, "Copy", 12f, Ui.PRIMARY);
        copyBtn.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        copyBtn.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 4), Ui.dp(activity, 2), Ui.dp(activity, 4));
        copyBtn.setOnClickListener(v -> {
            CharSequence txt = output.getText();
            if (txt == null || txt.length() == 0 || "No output yet.".contentEquals(txt)) {
                android.widget.Toast.makeText(activity, "No output to copy", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("SOLA shell output", txt));
                android.widget.Toast.makeText(activity, "Output copied", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        outHeader.addView(copyBtn);
        body.addView(outHeader);

        output = Ui.terminalBox(activity, "No output yet.", 5);
        LinearLayout outTray = Ui.column(activity);
        outTray.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 14, 0));
        outTray.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 8), Ui.dp(activity, 8));
        outTray.addView(Ui.terminalViewport(activity, output, 340), new LinearLayout.LayoutParams(-1, -2));
        body.addView(outTray);
    }

    // ---------------------------------------------------------- provisioning

    private View provisioning() {
        LinearLayout card = Ui.column(activity);
        card.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 12), Ui.dp(activity, 14), Ui.dp(activity, 12));
        card.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));

        TextView tvTitle = Ui.text(activity, "Wireless ADB Provisioning", 14f, Ui.TEXT);
        tvTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tvTitle.setPadding(0, 0, 0, Ui.dp(activity, 10));
        card.addView(tvTitle);

        LinearLayout row = Ui.row(activity);

        Button btnUnlock = Ui.accent(activity, "Unlock ADB", v -> confirmProvision());
        btnUnlock.setMinHeight(Ui.dp(activity, 44));
        btnUnlock.setMinimumHeight(Ui.dp(activity, 44));

        Button btnUndo = Ui.button(activity, "Undo", v -> confirmUndo());
        btnUndo.setMinHeight(Ui.dp(activity, 44));
        btnUndo.setMinimumHeight(Ui.dp(activity, 44));

        Button btnStatus = Ui.button(activity, "Status", v -> status());
        btnStatus.setMinHeight(Ui.dp(activity, 44));
        btnStatus.setMinimumHeight(Ui.dp(activity, 44));

        row.addView(btnUnlock, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1.3f));

        LinearLayout.LayoutParams g1 = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        g1.leftMargin = Ui.dp(activity, 6);
        row.addView(btnUndo, g1);

        LinearLayout.LayoutParams g2 = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        g2.leftMargin = Ui.dp(activity, 6);
        row.addView(btnStatus, g2);

        card.addView(row);

        adbResult = Ui.text(activity, "", 11, Ui.DIM);
        adbResult.setTypeface(android.graphics.Typeface.MONOSPACE);
        adbResult.setTextIsSelectable(true);
        adbResult.setPadding(0, Ui.dp(activity, 8), 0, 0);
        card.addView(adbResult);

        return card;
    }

    private void confirmProvision() {
        Ui.reviewVehicleChange(activity, conn, "Change ADB Authorization",
                "Authorize the SOLA key and enable wireless debugging on this scooter.",
                "Authorize Key", this::provision);
    }

    private void confirmUndo() {
        Ui.reviewVehicleChange(activity, conn, "Revoke ADB Authorization",
                "Remove the SOLA key and restore the previous network mode.",
                "Revoke Key", this::undo);
    }

    private void provision(Rpc target) {
        if (!conn.ready()) {
            adbResult.setText("Connect to the scooter first.");
            adbResult.setTextColor(Ui.WARN);
            return;
        }
        adbResult.setText("Writing key…");
        adbResult.setTextColor(Ui.DIM);
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            String previous = rpc.networkMode();
            KeyPair pair = keyPair();
            String line = Provision.publicKeyLine((RSAPublicKey) pair.getPublic(), "olatool");
            prefs().edit().putString(KEY_PREVIOUS, previous == null ? "" : previous).apply();
            return rpc.runScript("olatool-adb.sh",
                    Provision.provisionScript(line, previous), 60_000);
        }, (value, error) -> {
            if (error != null) {
                adbResult.setText("Failed: " + error.getMessage());
                adbResult.setTextColor(Ui.BAD);
            } else {
                adbResult.setText(value + "\n\nNow try: adb connect <address>:5555");
                adbResult.setTextColor(Ui.ACCENT);
            }
        });
    }

    private void undo(Rpc target) {
        if (!conn.ready()) {
            adbResult.setText("Connect to the scooter first.");
            adbResult.setTextColor(Ui.WARN);
            return;
        }
        adbResult.setText("Undoing…");
        adbResult.setTextColor(Ui.DIM);
        String previous = prefs().getString(KEY_PREVIOUS, "");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            return rpc.runScript("olatool-adb-undo.sh", Provision.undoScript(previous), 30_000);
        }, (value, error) -> {
            if (error != null) {
                adbResult.setText("Failed: " + error.getMessage());
                adbResult.setTextColor(Ui.BAD);
            } else {
                adbResult.setText(value);
                adbResult.setTextColor(Ui.ACCENT);
            }
        });
    }

    private void status() {
        if (!conn.ready()) {
            adbResult.setText("Connect to the scooter first.");
            adbResult.setTextColor(Ui.WARN);
            return;
        }
        adbResult.setText("Checking…");
        adbResult.setTextColor(Ui.DIM);
        conn.run(rpc -> rpc.runScript("olatool-status.sh",
                Provision.statusScript(), 30_000), (value, error) -> {
            if (error != null) {
                adbResult.setText("Failed: " + error.getMessage());
                adbResult.setTextColor(Ui.BAD);
            } else {
                adbResult.setText(value);
                adbResult.setTextColor(Ui.TEXT);
            }
        });
    }

    /**
     * Reuses the key in preferences, or makes one and stores it. The private
     * half is never printed, logged, or sent anywhere.
     */
    private KeyPair keyPair() {
        return AdbBridge.getOrCreateKeyPair(activity);
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ----------------------------------------------------------------- shell

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    private LinearLayout.LayoutParams topMargin(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(activity, dp);
        return lp;
    }

    private void run() {
        String command = input.getText().toString().trim();
        if (command.isEmpty()) {
            output.setText("Nothing to run.");
            return;
        }
        if (!conn.ready()) {
            output.setText("Connect to the scooter first.");
            return;
        }
        output.setText("Running…");
        output.setTextColor(Ui.PRIMARY);
        conn.run(rpc -> rpc.shell(command, 60_000), (text, error) -> {
            if (error != null) {
                output.setText(Ui.formatLogText("ERROR: " + error.getMessage()));
            } else if (text == null || text.trim().isEmpty()) {
                output.setText("(no output)");
                output.setTextColor(Ui.DIM);
            } else {
                output.setText(Ui.formatLogText("$ " + command + "\n" + text.trim()));
                output.setTextColor(Ui.TEXT);
            }
        });
    }

    @Override
    public View view() {
        return body;
    }

    @Override
    public void onShow() {
    }

    @Override
    public void onHide() {
    }
}
