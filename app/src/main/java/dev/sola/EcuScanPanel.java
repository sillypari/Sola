package dev.sola;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.Button;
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
        card.addView(Ui.cardHeader(activity, R.drawable.ic_control_units, "Control units"));
        summary = Ui.text(activity, "VCU, BMS and MCU", 13, Ui.MUTED);
        card.addView(summary);
        scan = Ui.button(activity, "Scan ECUs", v -> start());
        scan.setMinimumHeight(Ui.dp(activity, 48));
        card.addView(Ui.space(activity, 8));
        card.addView(scan);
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
        scan.setEnabled(ready && !scanning);
        scan.setAlpha(scan.isEnabled() ? 1f : 0.55f);
        if (scannedSession == null) {
            summary.setText(ready ? "VCU, BMS and MCU" : "Waiting for CAN data");
        }
    }

    private void start() {
        if (scanning || !bus.canScan()) return;
        Rpc target = conn.rpc();
        scannedSession = target;
        scanning = true;
        replies = 0;
        malformedReplies = 0;
        scan.setEnabled(false);
        scan.setAlpha(0.55f);
        summary.setText("Reading trouble codes…");
        results.removeAllViews();
        rows.clear();
        for (DtcReport.Ecu ecu : DtcReport.Ecu.values()) {
            LinearLayout row = Ui.column(activity);
            row.setPadding(0, Ui.dp(activity, 10), 0, 0);
            rows.put(ecu, row);
            results.addView(row);
            row.addView(Ui.text(activity, ecu.name() + " · Waiting", 13, Ui.MUTED));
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
                                    ? " malformed response" : " malformed responses");
                    summary.setText(replies + " of " + total + " ECUs replied" + warning + " · "
                            + DateFormat.getTimeFormat(activity).format(new Date()));
                }
            }
            refresh();
        });
    }

    private void showResult(Rpc target, DtcReport.Ecu ecu, DtcReport report, Exception error) {
        if (target != scannedSession || target != conn.rpc()) return;
        LinearLayout row = rows.get(ecu);
        row.removeAllViews();
        if (error != null) {
            row.addView(Ui.text(activity, ecu.name() + " · " + errorLabel(error), 13, Ui.WARNING));
            String detail = errorDetail(error);
            if (!detail.isEmpty()) {
                TextView reason = Ui.text(activity, detail, 11, Ui.MUTED);
                reason.setPadding(0, Ui.dp(activity, 3), 0, 0);
                row.addView(reason);
            }
            return;
        }
        replies++;
        if (report.hasMalformedTrailer()) malformedReplies++;
        int mask = report.availableStatusMask;
        int count = report.records.size();
        String outcome = String.format(Locale.ROOT, "%d %s", count, count == 1 ? "code" : "codes");
        if (report.hasMalformedTrailer()) {
            outcome = "Replied with warning";
        } else if (count == 0) {
            outcome = (mask & DtcReport.STATUS_FILTER) == 0 ? "Requested status unavailable" : "No matching codes";
        }
        TextView state = Ui.text(activity, ecu.name() + " · " + outcome, 14,
                report.hasMalformedTrailer() ? Ui.WARNING : Ui.TEXT);
        state.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(state);
        row.addView(Ui.text(activity, String.format(Locale.ROOT, "Filter %02X · Available %02X",
                DtcReport.STATUS_FILTER, mask), 11, Ui.MUTED));
        if (report.hasMalformedTrailer()) {
            int trailingCount = report.trailingBytes().length;
            String detail = count == 0
                    ? "No complete DTC records. "
                    : count + (count == 1 ? " complete DTC record. " : " complete DTC records. ");
            detail += trailingCount + (trailingCount == 1 ? " trailing byte" : " trailing bytes")
                    + " (" + report.trailingHex() + ") were preserved; no DTC was guessed from them.";
            TextView warning = Ui.text(activity, detail, 11, Ui.WARNING);
            warning.setPadding(0, Ui.dp(activity, 3), 0, Ui.dp(activity, 4));
            row.addView(warning);
        }
        if (count > 0) {
            LinearLayout codes = Ui.column(activity);
            codes.setVisibility(View.GONE);
            Button details = Ui.button(activity, "Show " + ecu.name() + " codes", null);
            details.setMinimumHeight(Ui.dp(activity, 48));
            details.setOnClickListener(v -> {
                boolean show = codes.getVisibility() != View.VISIBLE;
                if (show && codes.getChildCount() == 0) addCodes(codes, report);
                codes.setVisibility(show ? View.VISIBLE : View.GONE);
                details.setText((show ? "Hide " : "Show ") + ecu.name() + " codes");
            });
            row.addView(details);
            row.addView(codes);
        }
    }

    private void addCodes(LinearLayout codes, DtcReport report) {
        for (DtcReport.Record record : report.records) {
            String name = DtcCatalog.description(activity, report.ecu.name(), record.code);
            TextView title = Ui.text(activity, record.code + " · " + name, 13, Ui.TEXT);
            title.setPadding(0, Ui.dp(activity, 8), 0, 0);
            codes.addView(title);
            codes.addView(Ui.text(activity, statusLabel(record), 11, Ui.MUTED));
        }
    }

    private static String statusLabel(DtcReport.Record record) {
        List<String> labels = new java.util.ArrayList<>();
        if (!record.isCurrent() && record.isConfirmed()) labels.add("Stored");
        labels.addAll(DtcReport.statusLabels(record.status));
        if (labels.isEmpty()) labels.add("No status flags");
        labels.add(String.format(Locale.ROOT, "Status %02X", record.status));
        return String.join(" · ", labels);
    }

    private static String errorLabel(Exception error) {
        if (error instanceof UdsClient.UdsException) {
            UdsClient.UdsException failure = (UdsClient.UdsException) error;
            switch (failure.reason) {
                case NO_RESPONSE: return "No reply";
                case INCOMPLETE: return "Incomplete reply";
                case ECU_REJECTED:
                    return String.format(Locale.ROOT, "Request rejected (%02X)", failure.nrc);
                default: return "Invalid reply";
            }
        }
        if (error instanceof IllegalArgumentException) return "Invalid reply";
        if (error instanceof InterruptedException) return "Scan interrupted";
        return "Scan unavailable";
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
