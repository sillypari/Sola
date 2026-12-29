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
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Supplier;

/**
 * Interactive inspection dialog displayed when tapping or holding any metric or card.
 * Presents plain-English explanation, safe operating bounds, live-updating reading,
 * and verified CAN / DBC technical specifications with smooth entrance/exit motion.
 */
public final class ParameterDialog {

    private static final long LIVE_POLL_MS = 500L;

    private ParameterDialog() {}

    public static void show(Context context, String title, String category,
                            String liveValue, String unit, String dbcName,
                            String canId, String safeRange, String description) {
        show(context, title, category, () -> liveValue, unit, dbcName, canId, safeRange, description, false);
    }

    public static void show(Context context, String title, String category,
                            Supplier<String> liveSupplier, String unit, String dbcName,
                            String canId, String safeRange, String description) {
        show(context, title, category, liveSupplier, unit, dbcName, canId, safeRange, description, true);
    }

    private static void show(Context context, String title, String category,
                             Supplier<String> liveSupplier, String unit, String dbcName,
                             String canId, String safeRange, String description, boolean dynamic) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);

        LinearLayout root = Ui.column(context);
        root.setPadding(Ui.dp(context, 20), Ui.dp(context, 18), Ui.dp(context, 20), Ui.dp(context, 20));
        root.setBackground(Ui.round(context, Ui.SURFACE, 24, 0));

        // 1. Title
        TextView tvTitle = Ui.text(context, title, 18, Ui.TEXT);
        tvTitle.setTypeface(Ui.uiSemiBold(tvTitle.getContext()));
        tvTitle.setPadding(0, 0, 0, Ui.dp(context, 4));
        root.addView(tvTitle);

        // 2. Live Value Hero Row
        LinearLayout valRow = Ui.row(context);
        valRow.setGravity(Gravity.BOTTOM);
        valRow.setPadding(0, 0, 0, Ui.dp(context, 14));

        String initialVal = safeSupply(liveSupplier);
        TextView tvVal = Ui.text(context, initialVal, 28, Ui.PRIMARY);
        tvVal.setTypeface(Ui.uiSemiBold(tvVal.getContext()));
        tvVal.setFontFeatureSettings("tnum");
        valRow.addView(tvVal);

        TextView tvUnit = null;
        if (unit != null && !unit.isEmpty()) {
            tvUnit = Ui.text(context, " " + unit, 14, Ui.MUTED);
            tvUnit.setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 4));
            tvUnit.setVisibility(initialVal.contains(unit) ? View.GONE : View.VISIBLE);
            valRow.addView(tvUnit);
        }
        root.addView(valRow);

        // Divider
        View div = new View(context);
        div.setBackgroundColor(Ui.LINE);
        div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        root.addView(div);

        // 3. Plain-language description (no redundant heading)
        String desc = (description != null && !description.isEmpty())
                ? description
                : "Live reading from the controller.";
        TextView tvDesc = Ui.text(context, desc, 13, Ui.TEXT);
        tvDesc.setLineSpacing(Ui.dp(context, 3), 1.0f);
        tvDesc.setPadding(0, Ui.dp(context, 12), 0, 0);
        root.addView(tvDesc);

        // 4. Collapsible Details Section (collapsed by default to keep card minimal)
        LinearLayout techWrap = Ui.column(context);
        techWrap.setPadding(0, Ui.dp(context, 14), 0, 0);

        LinearLayout techHeader = Ui.row(context);
        techHeader.setGravity(Gravity.CENTER_VERTICAL);
        techHeader.setPadding(Ui.dp(context, 2), Ui.dp(context, 4), Ui.dp(context, 2), Ui.dp(context, 4));
        TextView lblTech = Ui.text(context, "Details", 12, Ui.MUTED);
        lblTech.setTypeface(Ui.uiMedium(lblTech.getContext()));
        lblTech.setLetterSpacing(0f);
        techHeader.addView(lblTech, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        android.widget.ImageView chevron = new android.widget.ImageView(context);
        chevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
        chevron.setColorFilter(Ui.MUTED);
        chevron.setContentDescription("Show details");
        techHeader.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(context, 18), Ui.dp(context, 18)));
        techWrap.addView(techHeader);

        LinearLayout techBox = Ui.column(context);
        techBox.setVisibility(View.GONE);
        techBox.setPadding(Ui.dp(context, 12), Ui.dp(context, 10), Ui.dp(context, 12), Ui.dp(context, 10));
        techBox.setBackground(Ui.subCardWash(context));
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.topMargin = Ui.dp(context, 6);
        techBox.setLayoutParams(tbLp);

        addSpecRow(context, techBox, "Range", (safeRange != null && !safeRange.isEmpty()) ? safeRange : "OEM default");
        String ctrlText = (category != null && !category.isEmpty()) ? category : "Vehicle";
        String idText = (canId != null && !canId.isEmpty()) ? canId : "";
        addSpecRow(context, techBox, "Source", idText.isEmpty() ? ctrlText : ctrlText + " · " + idText);
        addSpecRow(context, techBox, "Signal", (dbcName != null && !dbcName.isEmpty()) ? dbcName : title);
        techWrap.addView(techBox);

        techHeader.setClickable(true);
        techHeader.setFocusable(true);
        techHeader.setOnClickListener(v -> {
            Ui.haptic(v);
            boolean expand = techBox.getVisibility() != View.VISIBLE;
            Ui.animateExpand(techWrap, techBox, chevron, expand);
            chevron.setContentDescription(expand ? "Hide details" : "Show details");
        });
        root.addView(techWrap);

        // 5. Close Button with smooth dismiss
        final boolean[] dismissing = {false};
        Runnable dismissSmooth = () -> {
            if (dismissing[0]) return;
            dismissing[0] = true;
            if (!Ui.motionEnabled()) {
                dialog.dismiss();
                return;
            }
            root.animate().cancel();
            root.animate()
                    .alpha(0f)
                    .scaleX(0.95f)
                    .scaleY(0.95f)
                    .translationY(Ui.dp(context, 10))
                    .setDuration(130L)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        if (dialog.isShowing()) dialog.dismiss();
                    })
                    .start();
        };

        Button btnClose = Ui.button(context, "Close", v -> dismissSmooth.run());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 44));
        clp.topMargin = Ui.dp(context, 18);
        btnClose.setLayoutParams(clp);
        root.addView(btnClose);

        scroll.addView(root);
        dialog.setContentView(scroll);

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.55f);
            dialog.getWindow().setLayout(
                    (int) (context.getResources().getDisplayMetrics().widthPixels * 0.90),
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
        }

        // Smooth entrance animation
        if (Ui.motionEnabled()) {
            root.setAlpha(0f);
            root.setScaleX(0.92f);
            root.setScaleY(0.92f);
            root.setTranslationY(Ui.dp(context, 18));
            root.post(() -> root.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .setDuration(220L)
                    .setInterpolator(new OvershootInterpolator(0.9f))
                    .start());
        }

        // Live-updating ticker while dialog stays open
        Handler handler = new Handler(Looper.getMainLooper());
        final TextView unitView = tvUnit;
        Runnable poller = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing() || dismissing[0]) return;
                String next = safeSupply(liveSupplier);
                if (!next.contentEquals(tvVal.getText())) {
                    Ui.set(tvVal, next);
                    if (unitView != null && unit != null && !unit.isEmpty()) {
                        unitView.setVisibility(next.contains(unit) ? View.GONE : View.VISIBLE);
                    }
                }
                handler.postDelayed(this, LIVE_POLL_MS);
            }
        };
        dialog.setOnShowListener(d -> {
            if (dynamic) handler.postDelayed(poller, LIVE_POLL_MS);
        });
        dialog.setOnDismissListener(d -> handler.removeCallbacksAndMessages(null));

        dialog.show();
    }

    private static String safeSupply(Supplier<String> supplier) {
        if (supplier == null) return Ui.DASH;
        try {
            String v = supplier.get();
            return (v != null && !v.isEmpty()) ? v : Ui.DASH;
        } catch (Throwable ignored) {
            return Ui.DASH;
        }
    }

    // SOLA-PROV:2C84788F40 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static void addSpecRow(Context context, LinearLayout parent, String key, String val) {
        LinearLayout row = Ui.row(context);
        row.setPadding(0, Ui.dp(context, 3), 0, Ui.dp(context, 3));

        TextView tvK = Ui.text(context, key, 11, Ui.MUTED);
        tvK.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f));

        TextView tvV = Ui.text(context, val, 11, Ui.TEXT);
        tvV.setTypeface(Ui.monoRegular(tvV.getContext()));
        tvV.setGravity(Gravity.END);
        tvV.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.85f));

        row.addView(tvK);
        row.addView(tvV);
        parent.addView(row);
    }
}
