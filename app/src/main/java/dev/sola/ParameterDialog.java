/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:2C84788F40 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Interactive inspection dialog displayed when holding any metric or card.
 * Presents plain-English explanation, safe operating bounds, live reading,
 * and low-level CAN / DBC technical specifications.
 * Zero emojis. Material 3 Obsidian theme.
 */
public final class ParameterDialog {

    private ParameterDialog() {}

    public static void show(Context context, String title, String category,
                            String liveValue, String unit, String dbcName,
                            String canId, String safeRange, String description) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);

        LinearLayout root = Ui.column(context);
        root.setPadding(Ui.dp(context, 20), Ui.dp(context, 18), Ui.dp(context, 20), Ui.dp(context, 20));
        root.setBackground(Ui.round(context, Ui.SURFACE, 24, 0));

        // 1. Title (redundant category & CAN ID pills removed; both appear in Technical Details)
        TextView tvTitle = Ui.text(context, title, 18, Ui.TEXT);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setPadding(0, 0, 0, Ui.dp(context, 4));
        root.addView(tvTitle);

        // 3. Live Value Hero Row
        LinearLayout valRow = Ui.row(context);
        valRow.setGravity(Gravity.BOTTOM);
        valRow.setPadding(0, 0, 0, Ui.dp(context, 14));

        String displayVal = (liveValue != null && !liveValue.isEmpty()) ? liveValue : Ui.DASH;
        TextView tvVal = Ui.text(context, displayVal, 28, Ui.PRIMARY);
        tvVal.setTypeface(Typeface.DEFAULT_BOLD);
        valRow.addView(tvVal);

        if (unit != null && !unit.isEmpty() && !displayVal.contains(unit)) {
            TextView tvUnit = Ui.text(context, " " + unit, 14, Ui.MUTED);
            tvUnit.setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 4));
            valRow.addView(tvUnit);
        }
        root.addView(valRow);

        // Divider
        View div = new View(context);
        div.setBackgroundColor(Ui.LINE);
        div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        root.addView(div);

        // 4. "What This Measures" Section
        TextView lblDesc = Ui.text(context, "WHAT THIS MEASURES", 10, Ui.DIM);
        lblDesc.setTypeface(Typeface.DEFAULT_BOLD);
        lblDesc.setLetterSpacing(0f);
        lblDesc.setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 6));
        root.addView(lblDesc);

        String desc = (description != null && !description.isEmpty())
                ? description
                : "Vehicle telemetry signal monitored in real-time from the electronic control unit.";
        TextView tvDesc = Ui.text(context, desc, 13, Ui.TEXT);
        tvDesc.setLineSpacing(Ui.dp(context, 3), 1.0f);
        root.addView(tvDesc);

        // 5. Compact Technical Details Box
        TextView lblTech = Ui.text(context, "TECHNICAL DETAILS", 10, Ui.DIM);
        lblTech.setTypeface(Typeface.DEFAULT_BOLD);
        lblTech.setLetterSpacing(0f);
        lblTech.setPadding(0, Ui.dp(context, 16), 0, Ui.dp(context, 8));
        root.addView(lblTech);

        LinearLayout techBox = Ui.column(context);
        techBox.setPadding(Ui.dp(context, 12), Ui.dp(context, 10), Ui.dp(context, 12), Ui.dp(context, 10));
        techBox.setBackground(Ui.round(context, Ui.SURFACE_HIGH, 12, 0));

        addSpecRow(context, techBox, "Normal Range", (safeRange != null && !safeRange.isEmpty()) ? safeRange : "OEM Calibrated");
        String ctrlText = (category != null && !category.isEmpty()) ? category : "Vehicle Bus";
        String idText = (canId != null && !canId.isEmpty()) ? (canId.startsWith("0x") ? canId : "0x" + canId) : "";
        addSpecRow(context, techBox, "Controller · Frame", idText.isEmpty() ? ctrlText : ctrlText + " · " + idText);
        addSpecRow(context, techBox, "DBC Signal", (dbcName != null && !dbcName.isEmpty()) ? dbcName : title);
        root.addView(techBox);

        // 6. Close Button
        Button btnClose = Ui.button(context, "Close", v -> dialog.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 44));
        clp.topMargin = Ui.dp(context, 18);
        btnClose.setLayoutParams(clp);
        root.addView(btnClose);

        scroll.addView(root);
        dialog.setContentView(scroll);

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(
                    (int) (context.getResources().getDisplayMetrics().widthPixels * 0.90),
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
        }

        dialog.show();
    }

    // SOLA-PROV:2C84788F40 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static void addSpecRow(Context context, LinearLayout parent, String key, String val) {
        LinearLayout row = Ui.row(context);
        row.setPadding(0, Ui.dp(context, 3), 0, Ui.dp(context, 3));

        TextView tvK = Ui.text(context, key, 11, Ui.MUTED);
        tvK.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));

        TextView tvV = Ui.text(context, val, 11, Ui.TEXT);
        tvV.setTypeface(Typeface.MONOSPACE);
        tvV.setGravity(Gravity.END);
        tvV.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.8f));

        row.addView(tvK);
        row.addView(tvV);
        parent.addView(row);
    }
}
