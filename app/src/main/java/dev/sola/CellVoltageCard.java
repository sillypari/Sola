/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:DFA5856202 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import dev.sola.core.CellReadings;
import dev.sola.core.Live;

final class CellVoltageCard {
    private static final String PREFS = "sola";
    private static final String PREF_VIEW = "cell_voltage_view";
    private final Activity activity;
    private final Context ctx;
    final LinearLayout view;
    private final LinearLayout cellsBody;
    private final CellFingerprintView fingerprintView;
    private final ImageView headerIcon;
    private final LinearLayout[] cellHeaders = new LinearLayout[CellReadings.GROUPS];
    private final TextView[] tvCellIds = new TextView[CellReadings.GROUPS];
    private final TextView[] tvCellVoltages = new TextView[CellReadings.GROUPS];
    private final TextView[] tvCellTags = new TextView[CellReadings.GROUPS];
    private final FrameLayout[] cellCards = new FrameLayout[CellReadings.GROUPS];
    private final VerticalVoltageRail[] voltageRails = new VerticalVoltageRail[CellReadings.GROUPS];
    private final int[] tagColors = new int[CellReadings.GROUPS];
    private final TextView balCountBadge;
    private boolean fingerprintVisible;

    CellVoltageCard(Activity activity) {
        this.activity = activity;
        ctx = activity;
        view = Ui.card(ctx);
        balCountBadge = Ui.text(ctx, "0 BAL", 10.5f, Ui.MUTED);
        balCountBadge.setTypeface(Ui.uiSemiBold(ctx));
        balCountBadge.setLetterSpacing(0.05f);
        balCountBadge.setSingleLine(true);
        headerIcon = Ui.sectionIcon(ctx, R.drawable.ic_cell_grid, Ui.SURFACE_HIGH);
        headerIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        headerIcon.setClickable(true);
        headerIcon.setFocusable(true);
        headerIcon.setOnClickListener(v -> {
            Ui.haptic(v);
            setFingerprintVisible(!fingerprintVisible, true);
            v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(70L).withEndAction(() ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()).start();
        });
        view.addView(Ui.cardHeader(ctx, headerIcon, "14 Cell Voltages", balCountBadge));

        cellsBody = Ui.column(ctx);

        for (int row = 0; row < 7; row++) {
            LinearLayout rowLayout = Ui.row(ctx);
            if (row < 6) rowLayout.setPadding(0, 0, 0, Ui.dp(ctx, 6));

            int c1Idx = row * 2;
            int c2Idx = row * 2 + 1;

            cellCards[c1Idx] = createCellCard(c1Idx);
            cellCards[c2Idx] = createCellCard(c2Idx);

            rowLayout.addView(cellCards[c1Idx]);
            View space = new View(ctx);
            space.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(ctx, 8), 1));
            rowLayout.addView(space);
            rowLayout.addView(cellCards[c2Idx]);

            cellsBody.addView(rowLayout);
        }
        view.addView(cellsBody);

        fingerprintView = new CellFingerprintView(ctx);
        view.addView(fingerprintView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 340)));
        boolean savedFingerprint = "fingerprint".equals(activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(PREF_VIEW, "cells"));
        setFingerprintVisible(savedFingerprint, false);
    }

    private void setFingerprintVisible(boolean visible, boolean persist) {
        fingerprintVisible = visible;
        cellsBody.setVisibility(visible ? View.GONE : View.VISIBLE);
        fingerprintView.setVisibility(visible ? View.VISIBLE : View.GONE);
        headerIcon.setColorFilter(visible ? Ui.PRIMARY : Ui.TEXT);
        headerIcon.setContentDescription(visible
                ? "Showing cell fingerprint. Tap for cell list"
                : "Showing cell list. Tap for fingerprint");
        headerIcon.setSelected(visible);
        if (persist) {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(PREF_VIEW, visible ? "fingerprint" : "cells").apply();
        }
        if (visible) {
            Ui.reveal(fingerprintView, 0L);
            fingerprintView.playBloom();
        } else if (persist) {
            playWaveSettle();
        }
    }

    /** Gently staggers the 14 cell rows & rails into place like a wave when revealed. */
    void playWaveSettle() {
        if (fingerprintVisible || !Ui.motionEnabled()) return;
        for (int i = 0; i < cellCards.length; i++) {
            FrameLayout card = cellCards[i];
            if (card == null) continue;
            long delay = i * 16L;
            card.animate().cancel();
            card.setAlpha(0.72f);
            card.setTranslationY(Ui.dp(ctx, 4));
            card.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(190L)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
            VerticalVoltageRail rail = voltageRails[i];
            if (rail != null) rail.pulseWave(delay);
        }
    }

    private FrameLayout createCellCard(int index) {
        int leftW = Ui.dp(ctx, 58);
        int railW = Ui.dp(ctx, 10);

        FrameLayout card = new FrameLayout(ctx);
        card.setClipToOutline(true);
        card.setBackground(Ui.round(ctx, Ui.SURFACE_HIGH, 12, 0));
        card.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0x14)),
                null, Ui.round(ctx, android.graphics.Color.WHITE, 12, 0)));

        LinearLayout split = Ui.row(ctx);
        split.setGravity(Gravity.CENTER_VERTICAL);

        // Left panel: CELL 01 + delta (bg color changes on MAX / MIN / BAL)
        LinearLayout left = Ui.column(ctx);
        left.setGravity(Gravity.CENTER);
        left.setPadding(Ui.dp(ctx, 4), 0, Ui.dp(ctx, 5), 0);
        left.setBackgroundColor(normalHeaderColor());
        cellHeaders[index] = left;

        TextView lbl = new TextView(ctx);
        lbl.setText(String.format(Locale.US, "CELL %02d", index + 1));
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        lbl.setTextColor(normalLabelColor());
        lbl.setTypeface(Ui.uiSemiBold(lbl.getContext()));
        lbl.setLetterSpacing(0f);
        lbl.setIncludeFontPadding(false);
        lbl.setGravity(Gravity.CENTER);
        lbl.setSingleLine(true);
        tvCellIds[index] = lbl;
        left.addView(lbl);

        TextView tag = new TextView(ctx);
        tag.setText(Ui.DASH);
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tag.setTextColor(Ui.TEXT);
        tag.setTypeface(Ui.uiSemiBold(tag.getContext()));
        tag.setFontFeatureSettings("tnum");
        tag.setLetterSpacing(0f);
        tag.setIncludeFontPadding(false);
        tag.setGravity(Gravity.CENTER);
        tag.setSingleLine(true);
        tag.setPadding(0, Ui.dp(ctx, 2), 0, 0);
        tvCellTags[index] = tag;
        left.addView(tag);

        split.addView(left, new LinearLayout.LayoutParams(leftW, ViewGroup.LayoutParams.MATCH_PARENT));

        // Right panel: crisp voltage value matched to neighbor metric tiles
        FrameLayout right = new FrameLayout(ctx);
        right.setPadding(Ui.dp(ctx, 6), 0, Ui.dp(ctx, 4), 0);

        TextView v = new TextView(ctx);
        v.setText(Ui.DASH);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        v.setTextColor(Ui.TEXT);
        v.setTypeface(Ui.uiSemiBold(v.getContext()));
        v.setFontFeatureSettings("tnum");
        v.setGravity(Gravity.CENTER);
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        tvCellVoltages[index] = v;
        right.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        split.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        card.addView(split, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Thin vertical indicator placed inside the right panel with a clean gap from the left fill
        VerticalVoltageRail rail = new VerticalVoltageRail(ctx);
        voltageRails[index] = rail;
        FrameLayout.LayoutParams railLp = new FrameLayout.LayoutParams(
                railW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START);
        railLp.setMarginStart(leftW - railW / 2);
        card.addView(rail, railLp);

        // Tap (and long-press) opens cell inspection dialog
        card.setClickable(true);
        card.setFocusable(true);
        final int cIdx = index;
        View.OnClickListener openDetail = view -> {
            Ui.haptic(view);
            ParameterDialog.show(activity, String.format(Locale.US, "Series Cell %02d", cIdx + 1), "BMS Cell",
                    () -> tvCellVoltages[cIdx].getText().toString(), "V", "Cell_Voltage_Cell_" + (cIdx + 1),
                    (cIdx < 4 ? "0x1A5" : (cIdx < 8 ? "0x1A6" : (cIdx < 12 ? "0x1A9" : "0x1AA"))),
                    "3.00 V - 4.20 V",
                    "Direct terminal voltage of series cell " + (cIdx + 1)
                            + " measured by the Analog Front End (AFE) IC.");
        };
        card.setOnClickListener(openDetail);
        card.setOnLongClickListener(view -> {
            openDetail.onClick(view);
            return true;
        });

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, Ui.dp(ctx, 48), 1f);
        card.setLayoutParams(cardLp);
        return card;
    }

    private int normalHeaderColor() {
        return Ui.isDarkTheme() ? Ui.BG : 0xFFB0BCCB;
    }

    private int normalLabelColor() {
        return Ui.isDarkTheme() ? Ui.MUTED : 0xFF334155;
    }

    void render(Live.Snapshot s, CellReadings cells, long now) {
        int activeCount = 0;
        for (int i = 0; i < cellCards.length; i++) {
            boolean hasFlag = CellReadings.fresh(s.balancingAt[i], now);
            boolean active = hasFlag && s.balancing[i];
            if (active) activeCount++;
            int mv = cells.lastKnownMillivolts(i);
            Ui.set(tvCellVoltages[i], mv > 0 ? String.format(Locale.US, "%.3f", mv / 1000.0) : Ui.DASH);
            int comparable = cells.millivolts(i);
            double offset = cells.offsetFromMeanMv(i);
            String label = "";
            int tint = Ui.MUTED;
            if (mv > 0) {
                if (active) {
                    tint = Ui.POSITIVE;
                } else if (cells.highMv != cells.lowMv && comparable == cells.highMv) {
                    tint = Ui.WARNING;
                } else if (comparable > 0 && cells.highMv != cells.lowMv && comparable == cells.lowMv) {
                    tint = Ui.PRIMARY;
                }
                if (Double.isFinite(offset)) {
                    long deviation = Math.round(offset);
                    label = (deviation >= 0 ? "+" : "") + deviation;
                } else if (!CellReadings.fresh(s.cellAt[i], now)) {
                    label = Ui.DASH;
                }
            } else {
                label = Ui.DASH;
            }
            int railTint = active ? Ui.POSITIVE
                    : !Double.isFinite(offset) ? Ui.MUTED
                    : offset > 1.0 ? Ui.WARNING
                    : offset < -1.0 ? Ui.PRIMARY : Ui.POSITIVE;
            voltageRails[i].setOffsetMillivolts(offset, cells.scaleMv, railTint);
            TextView tag = tvCellTags[i];
            Ui.set(tag, label);
            tag.setVisibility(View.VISIBLE);
            if (tagColors[i] != tint) {
                tagColors[i] = tint;
                boolean highlighted = tint != Ui.MUTED;
                if (highlighted) {
                    int onColor = Ui.isDarkTheme() ? 0xFF0F172A : 0xFFFFFFFF;
                    cellHeaders[i].setBackgroundColor(tint);
                    tvCellIds[i].setTextColor(Ui.alpha(onColor, 0xD9));
                    tag.setTextColor(onColor);
                } else {
                    cellHeaders[i].setBackgroundColor(normalHeaderColor());
                    tvCellIds[i].setTextColor(normalLabelColor());
                    tag.setTextColor(Ui.TEXT);
                }
            }
            String spokenState = label.isEmpty() ? "" : ", " + label;
            cellCards[i].setContentDescription(String.format(Locale.US,
                    "Cell %d, %s%s. Tap for details", i + 1,
                    mv > 0 ? String.format(Locale.US, "%.3f volts", mv / 1000.0) : "unavailable",
                    spokenState));
        }
        String balText = activeCount > 0 ? activeCount + " BAL" : "0 BAL";
        int balColor = activeCount > 0 ? Ui.POSITIVE : Ui.MUTED;
        if (!balText.equals(balCountBadge.getText().toString()) || balCountBadge.getCurrentTextColor() != balColor) {
            balCountBadge.setText(balText);
            balCountBadge.setTextColor(balColor);
        }
        fingerprintView.setCellReadings(cells, s, now);
    }

    private static int blendSurface(int base, int tint, float fraction) {
        float inv = 1f - fraction;
        int r = Math.round(android.graphics.Color.red(base) * inv + android.graphics.Color.red(tint) * fraction);
        int g = Math.round(android.graphics.Color.green(base) * inv + android.graphics.Color.green(tint) * fraction);
        int b = Math.round(android.graphics.Color.blue(base) * inv + android.graphics.Color.blue(tint) * fraction);
        return android.graphics.Color.argb(255, r, g, b);
    }

    static int spreadColor(double millivolts, boolean partial) {
        if (!Double.isFinite(millivolts)) return Ui.MUTED;
        if (millivolts > 60) return Ui.ERROR;
        if (millivolts > 30) return Ui.WARNING;
        return partial ? Ui.TEXT : Ui.POSITIVE;
    }

    /** Vertical mean-centered deviation indicator drawn flush along the panel seam. */
    private static final class VerticalVoltageRail extends View {
        private static final PathInterpolator SETTLE = new PathInterpolator(0.20f, 0f, 0f, 1f);
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float fraction = 0.5f;
        private boolean hasValue;
        private int color = Ui.PRIMARY;
        private ValueAnimator animator;

        VerticalVoltageRail(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        private static final float FIXED_SCALE_MV = 100f;

        void setOffsetMillivolts(double offsetMv, int scaleMv, int tint) {
            hasValue = Double.isFinite(offsetMv);
            // Fixed ±100 mV absolute scale: +100 mV = top, 0 mV = center tick, -100 mV = bottom
            float target = hasValue
                    ? Math.max(0f, Math.min(1f, 0.5f - (float) offsetMv / (FIXED_SCALE_MV * 2f)))
                    : 0.5f;
            color = tint;
            if (!Ui.motionEnabled() || !isLaidOut() || Math.abs(target - fraction) < 0.003f) {
                fraction = target;
                invalidate();
                return;
            }
            if (animator != null) animator.cancel();
            animator = ValueAnimator.ofFloat(fraction, target);
            animator.setDuration(220L);
            animator.setInterpolator(SETTLE);
            animator.addUpdateListener(value -> {
                fraction = (float) value.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        void pulseWave(long delayMs) {
            if (!Ui.motionEnabled()) return;
            float end = fraction;
            if (animator != null) animator.cancel();
            fraction = 0.5f;
            animator = ValueAnimator.ofFloat(0.5f, end);
            animator.setStartDelay(delayMs);
            animator.setDuration(240L);
            animator.setInterpolator(SETTLE);
            animator.addUpdateListener(value -> {
                fraction = (float) value.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        // SOLA-PROV:DFA5856202 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float barHalf = Ui.dp(getContext(), 2) * 0.5f;
            float tickHalf = Math.max(1f, Ui.dp(getContext(), 1) * 0.6f);

            int trackColor = Ui.isDarkTheme()
                    ? Ui.DIM
                    : blendSurface(Ui.SURFACE_HIGH, Ui.MUTED, 0.36f);
            track.setColor(trackColor);
            // Thin full-height vertical track with gap from the left panel
            canvas.drawRect(cx - barHalf, 0f, cx + barHalf, h, track);
            // Thin horizontal center mean reference tick
            canvas.drawRect(cx - Ui.dp(getContext(), 4), cy - tickHalf,
                    cx + Ui.dp(getContext(), 4), cy + tickHalf, track);

            if (hasValue) {
                float valueY = h * fraction;
                float top = Math.min(cy, valueY);
                float bottom = Math.max(cy, valueY);
                if (bottom - top < Ui.dp(getContext(), 2)) {
                    top = cy - Ui.dp(getContext(), 1);
                    bottom = cy + Ui.dp(getContext(), 1);
                }
                rect.set(cx - barHalf, top, cx + barHalf, bottom);
                fill.setColor(color);
                canvas.drawRect(rect, fill);
            }
        }
    }
}
