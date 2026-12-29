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
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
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

/**
 * Read-only ECU DTC scan panel styled to match Sola's Reference expanded card format
 * (Option A — Reference Parity).
 */
final class EcuScanPanel {
    private final Activity activity;
    private final Conn conn;
    private final Bus bus;
    private final LinearLayout card;
    private final LinearLayout results;
    private final TextView summary;
    // SOLA-PROV:16650E800F | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private final Button scan;
    private final ImageView copyBtn;
    private final Map<DtcReport.Ecu, LinearLayout> rows = new EnumMap<>(DtcReport.Ecu.class);
    private final Map<DtcReport.Ecu, ScanEntry> lastEntries = new EnumMap<>(DtcReport.Ecu.class);
    private Rpc scannedSession;
    private boolean scanning;
    private int replies;
    private int bugReplies;
    private int warningReplies;

    private static final class ScanEntry {
        final DtcReport report;
        final DtcReport.CountResult countResult;
        final Exception error;

        ScanEntry(DtcReport report, DtcReport.CountResult countResult, Exception error) {
            this.report = report;
            this.countResult = countResult;
            this.error = error;
        }
    }

    EcuScanPanel(Activity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;

        card = Ui.card(activity);

        LinearLayout topHeader = Ui.row(activity);
        topHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = Ui.column(activity);
        titleCol.addView(Ui.cardHeader(activity, R.drawable.ic_control_units, "Control Units"));
        summary = Ui.text(activity, "VCU, BMS & MCU", 12f, Ui.MUTED);
        summary.setFontFeatureSettings("tnum");
        summary.setPadding(0, Ui.dp(activity, 2), 0, 0);
        titleCol.addView(summary);
        topHeader.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

        copyBtn = new ImageView(activity);
        copyBtn.setImageResource(R.drawable.ic_copy);
        copyBtn.setColorFilter(Ui.MUTED);
        copyBtn.setContentDescription("Copy scan report");
        int pad = Ui.dp(activity, 8);
        copyBtn.setPadding(pad, pad, pad, pad);
        copyBtn.setBackground(Ui.rippleRound(activity, Ui.SURFACE_MID, 11, Ui.alpha(Ui.TEXT, 0x14)));
        copyBtn.setClickable(true);
        copyBtn.setFocusable(true);
        copyBtn.setVisibility(View.GONE);
        copyBtn.setOnClickListener(v -> {
            Ui.haptic(v);
            copyScanReport();
        });
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(
                Ui.dp(activity, 34), Ui.dp(activity, 34));
        copyLp.leftMargin = Ui.dp(activity, 8);
        topHeader.addView(copyBtn, copyLp);
        card.addView(topHeader);

        scan = Ui.accent(activity, "Scan ECUs", v -> start());
        card.addView(Ui.space(activity, 12));
        card.addView(scan, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));

        results = Ui.column(activity);
        LinearLayout.LayoutParams resLp = new LinearLayout.LayoutParams(-1, -2);
        resLp.topMargin = Ui.dp(activity, 12);
        card.addView(results, resLp);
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
            lastEntries.clear();
            copyBtn.setVisibility(View.GONE);
        }
        boolean ready = bus.canScan();
        Ui.setButtonEnabled(scan, ready && !scanning);
        if (scannedSession == null) {
            summary.setText(ready ? "VCU, BMS & MCU" : "Waiting for CAN data");
        }
    }

    private void start() {
        start(false);
    }

    /** Re-scans ECUs automatically after a clear command and toasts the verified outcome. */
    void verifyAfterClear() {
        if (!bus.canScan()) {
            Ui.toast(activity, "Codes cleared; unable to verify without CAN data.", Ui.ToastKind.WARNING, true);
            return;
        }
        start(true);
    }

    private void start(boolean toastVerifiedOutcome) {
        if (scanning || !bus.canScan()) return;
        Rpc target = conn.rpc();
        scannedSession = target;
        scanning = true;
        replies = 0;
        bugReplies = 0;
        warningReplies = 0;
        Ui.setButtonEnabled(scan, false);
        summary.setText("Reading codes…");
        results.removeAllViews();
        rows.clear();
        lastEntries.clear();
        copyBtn.setVisibility(View.GONE);

        DtcReport.Ecu[] ecus = DtcReport.Ecu.values();
        for (int i = 0; i < ecus.length; i++) {
            DtcReport.Ecu ecu = ecus[i];
            if (i > 0) results.addView(Ui.space(activity, 8));
            LinearLayout ecuCard = Ui.column(activity);
            ecuCard.setBackground(Ui.subCardWash(activity));
            int h = Ui.dp(activity, 14);
            int v = Ui.dp(activity, 13);
            ecuCard.setPadding(h, v, h, v);
            rows.put(ecu, ecuCard);
            results.addView(ecuCard, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout header = Ui.row(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(ecuTile(ecu.name(), Ui.MUTED), ecuTileParams());
            TextView label = Ui.text(activity, "Scanning…", 13.5f, Ui.MUTED);
            label.setTypeface(Ui.uiSemiBold(label.getContext()));
            header.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
            ecuCard.addView(header);
        }

        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter changed");
            bus.scanStoredFaults(rpc, (ecu, report, countResult, error) ->
                    conn.post(() -> showResult(target, ecu, report, countResult, error)));
            return null;
        }, (ignored, error) -> {
            if (target != scannedSession) return;
            scanning = false;
            if (target == conn.rpc()) {
                int total = DtcReport.Ecu.values().length;
                if (error != null) {
                    summary.setText("Scan interrupted");
                } else {
                    StringBuilder s = new StringBuilder();
                    s.append(replies).append('/').append(total).append(" replied");
                    if (bugReplies > 0) {
                        s.append(" · ").append(bugReplies).append(bugReplies == 1 ? " bug" : " bugs");
                    }
                    if (warningReplies > 0) {
                        s.append(" · ").append(warningReplies)
                                .append(warningReplies == 1 ? " warning" : " warnings");
                    }
                    s.append(" · ").append(DateFormat.getTimeFormat(activity).format(new Date()));
                    summary.setText(s.toString());
                    if (toastVerifiedOutcome) {
                        int remainingCodes = 0;
                        for (ScanEntry entry : lastEntries.values()) {
                            if (entry != null && entry.error == null && entry.report != null) {
                                remainingCodes += entry.report.records.size();
                            }
                        }
                        if (replies == total && remainingCodes == 0) {
                            Ui.toast(activity, "Codes cleared & verified", Ui.ToastKind.SUCCESS, true);
                        } else if (replies == total) {
                            Ui.toast(activity,
                                    remainingCodes + (remainingCodes == 1 ? " code still present" : " codes still present"),
                                    Ui.ToastKind.WARNING, true);
                        } else {
                            Ui.toast(activity,
                                    "Verified " + replies + "/" + total + " ECUs · "
                                            + remainingCodes + (remainingCodes == 1 ? " code" : " codes"),
                                    Ui.ToastKind.WARNING, true);
                        }
                    }
                }
                copyBtn.setVisibility(lastEntries.isEmpty() ? View.GONE : View.VISIBLE);
            }
            refresh();
        });
    }

    // SOLA-PROV:16650E800F | Sola proprietary code; reuse requires written permission (see LICENSE).
    private void showResult(Rpc target, DtcReport.Ecu ecu, DtcReport report,
                            DtcReport.CountResult countResult, Exception error) {
        if (target != scannedSession || target != conn.rpc()) return;
        lastEntries.put(ecu, new ScanEntry(report, countResult, error));
        LinearLayout ecuCard = rows.get(ecu);
        if (ecuCard == null) return;
        ecuCard.removeAllViews();

        if (error != null) {
            LinearLayout header = Ui.row(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(ecuTile(ecu.name(), Ui.WARNING), ecuTileParams());
            TextView title = Ui.text(activity, errorTitle(error), 13.5f, Ui.TEXT);
            title.setTypeface(Ui.uiSemiBold(title.getContext()));
            header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
            header.addView(statusPin(errorLabel(error), Ui.WARNING));
            ecuCard.addView(header);
            String detail = errorDetail(error);
            if (!detail.isEmpty()) {
                addSectionDivider(ecuCard);
                ecuCard.addView(detailPanel("Detail", detail, Ui.MUTED, Ui.TEXT, false));
            }
            return;
        }

        replies++;
        int count = report.records.size();
        boolean isVcuBug = report.isKnownVcuEmptyStub();
        boolean countMismatch = countResult != null && countResult.dtcCount != count;
        boolean hasOtherWarning = (report.hasMalformedTrailer() && !isVcuBug) || countMismatch;
        if (isVcuBug) bugReplies++;
        if (hasOtherWarning) warningReplies++;

        boolean anyCurrent = false;
        for (DtcReport.Record r : report.records) {
            if (r.isCurrent()) {
                anyCurrent = true;
                break;
            }
        }

        int tileColor;
        int pinColor;
        String pinText;
        String headerTitle;

        if (isVcuBug) {
            tileColor = Ui.WARNING;
            pinColor = Ui.WARNING;
            pinText = "BUG";
            headerTitle = "No codes";
        } else if (hasOtherWarning) {
            tileColor = Ui.WARNING;
            pinColor = Ui.WARNING;
            pinText = count > 0 ? count + " · WARN" : "WARNING";
            headerTitle = count == 0 ? "No codes" : count + (count == 1 ? " code" : " codes");
        } else if (count > 0) {
            tileColor = anyCurrent ? Ui.ERROR : Ui.MUTED;
            pinColor = anyCurrent ? Ui.ERROR : Ui.MUTED;
            pinText = count + (anyCurrent ? " ACTIVE" : " STORED");
            headerTitle = count + (count == 1 ? " code" : " codes");
        } else if ((report.availableStatusMask & DtcReport.STATUS_FILTER) == 0) {
            tileColor = Ui.MUTED;
            pinColor = Ui.MUTED;
            pinText = "UNAVAILABLE";
            headerTitle = "Unavailable";
        } else {
            tileColor = Ui.POSITIVE;
            pinColor = Ui.POSITIVE;
            pinText = "CLEAR";
            headerTitle = "No codes";
        }

        LinearLayout header = Ui.row(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(ecuTile(ecu.name(), tileColor), ecuTileParams());

        TextView title = Ui.text(activity, headerTitle, 13.5f, Ui.TEXT);
        title.setTypeface(Ui.uiSemiBold(title.getContext()));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView pin = statusPin(pinText, pinColor);
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(-2, -2);
        pinLp.leftMargin = Ui.dp(activity, 8);
        header.addView(pin, pinLp);

        ImageView chevron = disclosureChevron("Show ECU details");
        header.addView(chevron, chevronParams(22));

        LinearLayout details = Ui.column(activity);
        details.setVisibility(View.GONE);
        details.setPadding(0, Ui.dp(activity, 10), 0, 0);

        String metaLine = String.format(Locale.ROOT, "0x%03X → 0x%03X  ·  %s",
                ecu.requestId, ecu.replyId, report.rawHex());
        if (countResult != null) {
            metaLine += "  ·  19 01: " + countResult.dtcCount;
        }
        TextView meta = Ui.text(activity, metaLine, 11f, Ui.MUTED);
        meta.setTypeface(Ui.monoRegular(activity));
        details.addView(meta);

        if (report.hasMalformedTrailer()) {
            addSectionDivider(details);
            int n = report.trailingBytes().length;
            details.addView(detailPanel("Trailing Bytes",
                    n + (n == 1 ? " byte (" : " bytes (") + report.trailingHex() + ") ignored.",
                    Ui.WARNING, Ui.TEXT, false));
        }

        if (isVcuBug) {
            addSectionDivider(details);
            details.addView(detailPanel("VCU Firmware Bug",
                    "VCU sent 5 bytes instead of 3. Byte 4 is 00; byte 5 is leftover data.",
                    Ui.MUTED, Ui.TEXT, false));
        }

        if (countMismatch) {
            addSectionDivider(details);
            details.addView(detailPanel("Count Mismatch",
                    "19 01 reported " + countResult.dtcCount
                            + "; 19 02 returned " + count + (count == 1 ? " record." : " records."),
                    Ui.WARNING, Ui.TEXT, false));
        }

        if (count > 0) {
            for (DtcReport.Record record : report.records) {
                addSectionDivider(details);
                details.addView(buildDtcSubRow(ecu, record));
            }
        } else if (!report.hasMalformedTrailer() && !countMismatch) {
            addSectionDivider(details);
            details.addView(Ui.text(activity, "No codes returned.", 12.2f, Ui.MUTED));
        }

        ecuCard.addView(header);
        ecuCard.addView(details);
        ecuCard.setClickable(true);
        ecuCard.setFocusable(true);
        ecuCard.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0x10)),
                Ui.subCardWash(activity), Ui.round(activity, 0xFFFFFFFF, 12, 0)));
        ecuCard.setOnClickListener(v -> {
            Ui.haptic(v);
            boolean open = details.getVisibility() != View.VISIBLE;
            Ui.animateExpand(ecuCard, details, chevron, open);
            chevron.setContentDescription(open ? "Hide ECU details" : "Show ECU details");
        });
    }

    private View buildDtcSubRow(DtcReport.Ecu ecu, DtcReport.Record record) {
        DtcCatalog.DtcItem item = DtcCatalog.find(activity, ecu.name(), record.code);
        String titleText = item != null ? item.title : "Unknown code";

        LinearLayout container = Ui.column(activity);

        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout textCol = Ui.column(activity);
        TextView title = Ui.text(activity, titleText, 13f, Ui.TEXT);
        title.setTypeface(Ui.uiSemiBold(title.getContext()));
        textCol.addView(title);

        String sub = record.code + " · " + record.currentStateLabel();
        TextView subLine = Ui.text(activity, sub, 11f,
                record.isCurrent() ? Ui.ERROR : Ui.MUTED);
        subLine.setPadding(0, Ui.dp(activity, 2), 0, 0);
        textCol.addView(subLine);

        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView chevron = disclosureChevron("Show code details");
        row.addView(chevron, chevronParams(20));

        LinearLayout body = Ui.column(activity);
        body.setVisibility(View.GONE);
        body.setPadding(0, Ui.dp(activity, 10), 0, 0);

        StringBuilder metaText = new StringBuilder();
        metaText.append("0x").append(record.code).append("  ·  ").append(ecu.name());
        if (item != null && item.category != null && !item.category.isEmpty()) {
            metaText.append("  ·  ").append(item.category);
        }
        TextView meta = Ui.text(activity, metaText.toString(), 11f, Ui.MUTED);
        meta.setTypeface(Ui.monoRegular(activity));
        body.addView(meta);

        addSectionDivider(body);
        body.addView(detailPanel("Status",
                statusLabel(record) + String.format(Locale.ROOT, " (0x%02X)", record.status & 0xFF),
                record.isCurrent() ? Ui.ERROR : Ui.MUTED, Ui.TEXT, false));

        addSectionDivider(body);
        body.addView(detailPanel("Reported",
                item != null ? item.explanation : "Not in catalog.",
                Ui.MUTED, Ui.TEXT, false));

        if (item != null && item.possibleCause != null && !item.possibleCause.trim().isEmpty()) {
            addSectionDivider(body);
            body.addView(detailPanel("Possible Cause", item.possibleCause, Ui.WARNING, Ui.TEXT, false));
        }
        if (item != null && item.remedy != null && !item.remedy.trim().isEmpty()) {
            addSectionDivider(body);
            body.addView(detailPanel("Check Next", item.remedy, Ui.MUTED, Ui.TEXT, false));
        }

        container.addView(row);
        container.addView(body);
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(Ui.rippleRound(activity, Color.TRANSPARENT, 8, Ui.alpha(Ui.TEXT, 0x0E)));
        row.setOnClickListener(v -> {
            Ui.haptic(v);
            boolean open = body.getVisibility() != View.VISIBLE;
            Ui.animateExpand(container, body, chevron, open);
            chevron.setContentDescription(open ? "Hide code details" : "Show code details");
        });
        return container;
    }

    private TextView ecuTile(String label, int tint) {
        return ecuTile(activity, label, tint);
    }

    private LinearLayout.LayoutParams ecuTileParams() {
        return ecuTileParams(activity);
    }

    static TextView ecuTile(Context c, String label, int tint) {
        return ecuTile(c, label, tint, Ui.SURFACE);
    }

    static TextView ecuTile(Context c, String label, int tint, int neutralBg) {
        TextView tile = new TextView(c);
        tile.setText(label);
        tile.setTypeface(Ui.monoSemiBold(c));
        tile.setTextSize(11.5f);
        tile.setLetterSpacing(0.04f);
        tile.setIncludeFontPadding(false);
        tile.setGravity(Gravity.CENTER);
        tile.setSingleLine(true);
        tile.setTextColor(tint == Ui.MUTED ? Ui.TEXT : tint);
        tile.setBackground(Ui.round(c,
                tint == Ui.MUTED ? neutralBg : Ui.alpha(tint, 0x1A), 10, 0));
        return tile;
    }

    static LinearLayout.LayoutParams ecuTileParams(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(c, 42), Ui.dp(c, 34));
        lp.rightMargin = Ui.dp(c, 10);
        return lp;
    }

    private TextView statusPin(String label, int color) {
        TextView pin = Ui.text(activity, label, 10f, color);
        pin.setTypeface(Ui.uiSemiBold(pin.getContext()));
        pin.setLetterSpacing(0.05f);
        pin.setSingleLine(true);
        return pin;
    }

    private ImageView disclosureChevron(String contentDescription) {
        ImageView chevron = new ImageView(activity);
        chevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
        chevron.setColorFilter(Ui.MUTED);
        chevron.setContentDescription(contentDescription);
        return chevron;
    }

    private LinearLayout.LayoutParams chevronParams(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(activity, dp), Ui.dp(activity, dp));
        lp.leftMargin = Ui.dp(activity, 8);
        return lp;
    }

    private void addSectionDivider(LinearLayout parent) {
        View div = new View(activity);
        div.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(activity, 1)));
        lp.topMargin = Ui.dp(activity, 10);
        lp.bottomMargin = Ui.dp(activity, 10);
        parent.addView(div, lp);
    }

    private LinearLayout detailPanel(String label, String value, int labelColor, int valueColor,
                                     boolean monospace) {
        LinearLayout panel = Ui.column(activity);
        TextView heading = Ui.text(activity, label, 11f, labelColor);
        heading.setTypeface(Ui.uiSemiBold(heading.getContext()));
        heading.setLetterSpacing(0f);
        panel.addView(heading);

        String shown = value == null || value.trim().isEmpty() ? "Not documented" : value.trim();
        TextView body = Ui.text(activity, shown, 12.2f, valueColor);
        body.setPadding(0, Ui.dp(activity, 4), 0, 0);
        body.setLineSpacing(0, 1.24f);
        if (monospace) body.setTypeface(Ui.monoRegular(activity));
        panel.addView(body);
        return panel;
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

    private static String errorTitle(Exception error) {
        if (error instanceof UdsClient.UdsException) {
            UdsClient.UdsException failure = (UdsClient.UdsException) error;
            switch (failure.reason) {
                case NO_RESPONSE: return "No reply";
                case INCOMPLETE: return "Incomplete reply";
                case ECU_REJECTED: return "Request rejected";
                default: return "Invalid reply";
            }
        }
        if (error instanceof InterruptedException) return "Interrupted";
        return "Unavailable";
    }

    private static String errorLabel(Exception error) {
        if (error instanceof UdsClient.UdsException) {
            UdsClient.UdsException failure = (UdsClient.UdsException) error;
            switch (failure.reason) {
                case NO_RESPONSE: return "NO REPLY";
                case INCOMPLETE: return "INCOMPLETE";
                case ECU_REJECTED:
                    return String.format(Locale.ROOT, "NRC %02X", failure.nrc);
                default: return "INVALID";
            }
        }
        if (error instanceof IllegalArgumentException) return "INVALID";
        if (error instanceof InterruptedException) return "STOPPED";
        return "ERROR";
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

    private void copyScanReport() {
        if (lastEntries.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        sb.append("Sola ECU Scan Report\n");
        sb.append("Captured: ").append(new Date().toString()).append("\n\n");
        for (DtcReport.Ecu ecu : DtcReport.Ecu.values()) {
            ScanEntry entry = lastEntries.get(ecu);
            if (entry == null) continue;
            sb.append(String.format(Locale.ROOT, "[%s] 0x%03X -> 0x%03X\n",
                    ecu.name(), ecu.requestId, ecu.replyId));
            if (entry.error != null) {
                sb.append("  Error: ").append(errorLabel(entry.error));
                String detail = errorDetail(entry.error);
                if (!detail.isEmpty()) sb.append(" - ").append(detail);
                sb.append('\n');
                continue;
            }
            DtcReport r = entry.report;
            sb.append("  Request: 19 02 09\n");
            sb.append("  Reply: ").append(r.rawHex()).append('\n');
            if (r.hasMalformedTrailer()) {
                sb.append("  Trailing Bytes: ").append(r.trailingHex());
                if (r.isKnownVcuEmptyStub()) sb.append(" (VCU 5-byte 19 02 bug)");
                sb.append('\n');
            }
            if (entry.countResult != null) {
                sb.append("  19 01 09 Count: ").append(entry.countResult.dtcCount)
                        .append(" (mask 0x")
                        .append(String.format(Locale.ROOT, "%02X", entry.countResult.availableStatusMask))
                        .append(", fmt 0x")
                        .append(String.format(Locale.ROOT, "%02X", entry.countResult.formatIdentifier))
                        .append(")\n");
            }
            sb.append("  Records: ").append(r.records.size()).append('\n');
            for (DtcReport.Record rec : r.records) {
                sb.append("    - ").append(rec.code)
                        .append(" status=0x").append(String.format(Locale.ROOT, "%02X", rec.status))
                        .append(" (").append(statusLabel(rec)).append(")\n");
            }
            sb.append('\n');
        }
        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Sola ECU Scan Report", sb.toString().trim()));
            Ui.toast(activity, "Scan report copied");
        }
    }
}
