/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:16650E800F | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.sola.core.DtcReport;
import dev.sola.core.Rpc;
import dev.sola.core.UdsClient;

/** Read-only ECU results for the currently selected scooter. */
final class EcuScanPanel {
    private final Activity activity;
    private final Conn conn;
    private final Bus bus;
    private final LinearLayout card;
    private final LinearLayout results;
    private final TextView summary;
    // SOLA-PROV:16650E800F | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private final Button scan;
    private final Map<DtcReport.Ecu, LinearLayout> rows = new EnumMap<>(DtcReport.Ecu.class);
    private Rpc scannedSession;
    private boolean scanning;
    private int replies;
    private int malformedReplies;

    EcuScanPanel(Activity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;

        card = Ui.card(activity);
        card.addView(Ui.cardHeader(activity, R.drawable.ic_control_units, "Control Units"));
        summary = Ui.text(activity, "VCU, BMS & MCU", 12.5f, Ui.MUTED);
        summary.setFontFeatureSettings("tnum");
        card.addView(summary);
        scan = Ui.accent(activity, "Scan ECUs", v -> start());
        card.addView(Ui.space(activity, 12));
        card.addView(scan, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        results = Ui.column(activity);
        card.addView(results);
        refresh();
    }

    View view() {
        return card;
    }

    void refresh() {
        if (scannedSession != null && scannedSession != conn.rpc()) {
            scannedSession = null;
            scanning = false;
            results.removeAllViews();
            rows.clear();
        }
        boolean ready = bus.canScan();
        Ui.setButtonEnabled(scan, ready && !scanning);
        if (scannedSession == null) {
            summary.setText(ready ? "VCU, BMS & MCU" : "Waiting for CAN data");
        }
    }

    private void start() {
        if (scanning || !bus.canScan()) return;
        Rpc target = conn.rpc();
        scannedSession = target;
        scanning = true;
        replies = 0;
        malformedReplies = 0;
        Ui.setButtonEnabled(scan, false);
        summary.setText("Reading trouble codes…");
        results.removeAllViews();
        rows.clear();
        for (DtcReport.Ecu ecu : DtcReport.Ecu.values()) {
            LinearLayout row = Ui.column(activity);
            row.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
            row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 11), Ui.dp(activity, 12), Ui.dp(activity, 11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(activity, 8);
            rows.put(ecu, row);
            results.addView(row, lp);

            LinearLayout header = Ui.row(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = Ui.text(activity, ecu.name(), 14.5f, Ui.TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            header.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            header.addView(Ui.text(activity, "Scanning…", 11.5f, Ui.MUTED));
            row.addView(header);
        }
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter changed");
            bus.scanStoredFaults(rpc, (ecu, report, error) ->
                    conn.post(() -> showResult(target, ecu, report, error)));
            return null;
        }, (ignored, error) -> {
            if (target != scannedSession) return;
            scanning = false;
            if (target == conn.rpc()) {
                int total = DtcReport.Ecu.values().length;
                if (error != null) {
                    summary.setText("Scan interrupted");
                } else {
                    String warning = malformedReplies == 0 ? ""
                            : " · " + malformedReplies + (malformedReplies == 1
                                    ? " warning" : " warnings");
                    summary.setText(replies + "/" + total + " ECUs replied" + warning + " · "
                            + DateFormat.getTimeFormat(activity).format(new Date()));
                }
            }
            refresh();
        });
    }

    // SOLA-PROV:16650E800F | Sola proprietary code; reuse requires written permission (see LICENSE).
    private void showResult(Rpc target, DtcReport.Ecu ecu, DtcReport report, Exception error) {
        if (target != scannedSession || target != conn.rpc()) return;
        LinearLayout row = rows.get(ecu);
        if (row == null) return;
        row.removeAllViews();

        if (error != null) {
            LinearLayout header = Ui.row(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = Ui.text(activity, ecu.name(), 14.5f, Ui.TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            header.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            header.addView(Ui.pill(activity, errorLabel(error), Ui.WARNING));
            row.addView(header);
            String detail = errorDetail(error);
            if (!detail.isEmpty()) {
                TextView reason = Ui.text(activity, detail, 11.5f, Ui.MUTED);
                reason.setLineSpacing(0, 1.25f);
                reason.setPadding(0, Ui.dp(activity, 5), 0, 0);
                row.addView(reason);
            }
            return;
        }

        replies++;
        boolean hasWarning = report.hasMalformedTrailer();
        if (hasWarning) malformedReplies++;
        int mask = report.availableStatusMask;
        int count = report.records.size();

        String statusText;
        int statusColor;
        if (hasWarning) {
            statusText = count > 0 ? count + " · Warning" : "Warning";
            statusColor = Ui.WARNING;
        } else if (count > 0) {
            statusText = count + (count == 1 ? " Code" : " Codes");
            statusColor = Ui.WARNING;
        } else if ((mask & DtcReport.STATUS_FILTER) == 0) {
            statusText = "Unavailable";
            statusColor = Ui.MUTED;
        } else {
            statusText = "No Codes";
            statusColor = Ui.POSITIVE;
        }

        LinearLayout header = Ui.row(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(Ui.dp(activity, 28));
        TextView name = Ui.text(activity, ecu.name(), 14.5f, Ui.TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));

        if (statusColor == Ui.MUTED) {
            header.addView(Ui.text(activity, statusText, 11.5f, Ui.MUTED));
        } else {
            header.addView(Ui.pill(activity, statusText, statusColor));
        }

        boolean expandable = count > 0 || hasWarning;
        if (expandable) {
            ImageView chevron = new ImageView(activity);
            chevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
            chevron.setColorFilter(Ui.MUTED);
            LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20));
            chLp.leftMargin = Ui.dp(activity, 8);
            header.addView(chevron, chLp);

            LinearLayout details = Ui.column(activity);
            details.setVisibility(View.GONE);
            details.setPadding(0, Ui.dp(activity, 8), 0, 0);

            if (hasWarning) {
                int trailingCount = report.trailingBytes().length;
                String msg = (count == 0 ? "No complete DTC records. "
                        : count + (count == 1 ? " complete record. " : " complete records. "))
                        + trailingCount + (trailingCount == 1 ? " trailing byte (" : " trailing bytes (")
                        + report.trailingHex() + ") ignored.";
                TextView warn = Ui.text(activity, msg, 11.5f, Ui.WARNING);
                warn.setLineSpacing(0, 1.25f);
                details.addView(warn);
            }
            if (count > 0) {
                addCodes(details, report, hasWarning);
            }

            row.addView(header);
            row.addView(details);
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackground(Ui.rippleRound(activity, Ui.SURFACE_HIGH, 12, Ui.alpha(Ui.TEXT, 0x10)));
            row.setOnClickListener(v -> {
                Ui.haptic(v);
                boolean open = details.getVisibility() != View.VISIBLE;
                details.setVisibility(open ? View.VISIBLE : View.GONE);
                if (open) Ui.reveal(details, 0L);
                chevron.animate().rotation(open ? 180f : 0f).setDuration(160L).start();
            });
        } else {
            row.addView(header);
        }
    }

    private void addCodes(LinearLayout codes, DtcReport report, boolean afterWarning) {
        for (int i = 0; i < report.records.size(); i++) {
            DtcReport.Record record = report.records.get(i);
            LinearLayout item = Ui.column(activity);
            item.setBackground(Ui.round(activity, Ui.SURFACE, 10, 0));
            item.setPadding(Ui.dp(activity, 11), Ui.dp(activity, 9), Ui.dp(activity, 11), Ui.dp(activity, 9));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0 || afterWarning) lp.topMargin = Ui.dp(activity, 6);

            String name = DtcCatalog.description(activity, report.ecu.name(), record.code);
            TextView title = Ui.text(activity, name, 13f, Ui.TEXT);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            item.addView(title);

            TextView codeLine = Ui.text(activity, record.code, 10.5f, Ui.MUTED);
            codeLine.setTypeface(Typeface.MONOSPACE);
            codeLine.setPadding(0, Ui.dp(activity, 2), 0, 0);
            item.addView(codeLine);

            int statusColor = record.isCurrent() ? Ui.ERROR
                    : record.isConfirmed() ? Ui.WARNING : Ui.MUTED;
            TextView status = Ui.text(activity, statusLabel(record), 11f, statusColor);
            status.setPadding(0, Ui.dp(activity, 3), 0, 0);
            item.addView(status);

            codes.addView(item, lp);
        }
    }

    private static String statusLabel(DtcReport.Record record) {
        List<String> labels = new java.util.ArrayList<>();
        labels.add(record.currentStateLabel());
        List<String> statusFlags = DtcReport.statusLabels(record.status);
        for (String flag : statusFlags) {
            if (!"Failed now".equals(flag)) labels.add(flag);
        }
        if (statusFlags.isEmpty()) labels.add("No status flags set");
        return String.join(" · ", labels);
    }

    private static String errorLabel(Exception error) {
        if (error instanceof UdsClient.UdsException) {
            UdsClient.UdsException failure = (UdsClient.UdsException) error;
            switch (failure.reason) {
                case NO_RESPONSE: return "No Reply";
                case INCOMPLETE: return "Incomplete";
                case ECU_REJECTED:
                    return String.format(Locale.ROOT, "Rejected %02X", failure.nrc);
                default: return "Invalid";
            }
        }
        if (error instanceof IllegalArgumentException) return "Invalid";
        if (error instanceof InterruptedException) return "Interrupted";
        return "Unavailable";
    }

    private static String errorDetail(Exception error) {
        if (error == null || error instanceof InterruptedException) return "";
        if (error instanceof UdsClient.UdsException) {
            UdsClient.UdsException failure = (UdsClient.UdsException) error;
            if (failure.reason == UdsClient.UdsException.Reason.ECU_REJECTED) {
                return "ECU negative response: " + UdsClient.describeNrc(failure.nrc) + ".";
            }
        }
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) return "";
        return message.trim() + (message.trim().endsWith(".") ? "" : ".");
    }
}
