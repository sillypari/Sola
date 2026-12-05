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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import dev.sola.core.CellReadings;
import dev.sola.core.Live;

final class CellVoltageCard {
    private final Activity activity;
    private final Context ctx;
    final LinearLayout view;
    private final TextView[] tvCellVoltages = new TextView[CellReadings.GROUPS];
    private final TextView[] tvCellTags = new TextView[CellReadings.GROUPS];
    private final LinearLayout[] cellCards = new LinearLayout[CellReadings.GROUPS];
    private final VoltageRail[] voltageRails = new VoltageRail[CellReadings.GROUPS];
    private final int[] tagColors = new int[CellReadings.GROUPS];
    private final TextView balCountBadge;

    CellVoltageCard(Activity activity) {
        this.activity = activity;
        ctx = activity;
        view = Ui.card(ctx);
        balCountBadge = Ui.pin(ctx, "0 BAL", Ui.MUTED);
        view.addView(Ui.cardHeader(ctx, R.drawable.ic_cell_grid, "14-cell voltages", balCountBadge));

        for (int row = 0; row < 7; row++) {
            LinearLayout rowLayout = Ui.row(ctx);
            rowLayout.setPadding(0, 0, 0, Ui.dp(ctx, 6));

            int c1Idx = row * 2;
            int c2Idx = row * 2 + 1;

            cellCards[c1Idx] = createCellCard(c1Idx);
            cellCards[c2Idx] = createCellCard(c2Idx);

            rowLayout.addView(cellCards[c1Idx]);
            View space = new View(ctx);
            space.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(ctx, 8), 1));
            rowLayout.addView(space);
            rowLayout.addView(cellCards[c2Idx]);

            view.addView(rowLayout);
        }
    }

    private LinearLayout createCellCard(int index) {
        LinearLayout card = Ui.column(ctx);
        int padH = Ui.dp(ctx, 10);
        int padV = Ui.dp(ctx, 6);
        card.setPadding(padH, padV, padH, padV);
        card.setBackground(Ui.round(ctx, Ui.SURFACE_HIGH, 10, 0));
        card.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout top = Ui.row(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView lbl = Ui.text(ctx, String.format(Locale.US, "CELL %02d", index + 1), 9.5f, Ui.MUTED);
        lbl.setTypeface(Typeface.DEFAULT_BOLD);
        lbl.setLetterSpacing(0.04f);
        lbl.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lbl.setLayoutParams(lp);

        TextView tag = new TextView(ctx);
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f);
        tag.setTypeface(Typeface.DEFAULT_BOLD);
        tag.setLetterSpacing(0.04f);
        tag.setGravity(Gravity.CENTER);
        tag.setIncludeFontPadding(false);
        tag.setSingleLine(true);
        tag.setPadding(Ui.dp(ctx, 5), Ui.dp(ctx, 2), Ui.dp(ctx, 5), Ui.dp(ctx, 2));
        tag.setMinWidth(Ui.dp(ctx, 62));
        tag.setVisibility(View.GONE);
        tvCellTags[index] = tag;

        top.addView(lbl);
        top.addView(tag);

        TextView v = Ui.text(ctx, Ui.DASH + " V", 14.5f, Ui.TEXT);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setSingleLine(true);
        v.setPadding(0, Ui.dp(ctx, 2), 0, 0);
        tvCellVoltages[index] = v;

        card.addView(top);
        card.addView(v);
        VoltageRail rail = new VoltageRail(ctx);
        voltageRails[index] = rail;
        LinearLayout.LayoutParams railParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 7));
        railParams.topMargin = Ui.dp(ctx, 4);
        card.addView(rail, railParams);

        // Long-Press Tooltip for Individual Cell
        card.setClickable(true);
        card.setFocusable(true);
        final int cIdx = index;
        card.setOnLongClickListener(view -> {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            String vStr = tvCellVoltages[cIdx].getText().toString();
            ParameterDialog.show(activity, String.format(Locale.US, "Series Cell %02d", cIdx + 1), "BMS CELL",
                    vStr, "V", "Cell_Voltage_Cell_" + (cIdx + 1), (cIdx < 4 ? "0x1A5" : (cIdx < 8 ? "0x1A6" : (cIdx < 12 ? "0x1A9" : "0x1AA"))),
                    "3.00 V - 4.20 V", "Direct terminal voltage of series cell " + (cIdx + 1) + " measured by the Analog Front End (AFE) IC.");
            return true;
        });

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, Ui.dp(ctx, 64), 1f);
        card.setLayoutParams(cardLp);
        return card;
    }

    void render(Live.Snapshot s, CellReadings cells, long now) {
        int activeCount = 0;
        for (int i = 0; i < cellCards.length; i++) {
            boolean hasFlag = CellReadings.fresh(s.balancingAt[i], now);
            boolean active = hasFlag && s.balancing[i];
            if (active) activeCount++;
            int mv = cells.lastKnownMillivolts(i);
            Ui.set(tvCellVoltages[i], mv > 0 ? String.format(Locale.US, "%.3f V", mv / 1000.0) : Ui.DASH + " V");
            int comparable = cells.millivolts(i);
            double offset = cells.offsetFromMeanMv(i);
            String label = "";
            int tint = Ui.MUTED;
            if (mv > 0) {
                if (active) {
                    label = "BAL";
                    tint = Ui.POSITIVE;
                } else if (cells.highMv != cells.lowMv && comparable == cells.highMv) {
                    label = "MAX";
                    tint = Ui.WARNING;
                } else if (comparable > 0 && cells.highMv != cells.lowMv && comparable == cells.lowMv) {
                    label = "MIN";
                    tint = Ui.PRIMARY;
                }
                if (Double.isFinite(offset)) {
                    long deviation = Math.round(offset);
                    label += (label.isEmpty() ? "" : " ") + (deviation >= 0 ? "+" : "") + deviation + " mV";
                } else if (label.isEmpty() && !CellReadings.fresh(s.cellAt[i], now)) {
                    label = "Last seen";
                }
            }
            int railTint = active ? Ui.POSITIVE
                    : !Double.isFinite(offset) ? Ui.MUTED
                    : offset > 1.0 ? Ui.WARNING
                    : offset < -1.0 ? Ui.PRIMARY : Ui.POSITIVE;
            voltageRails[i].setOffsetMillivolts(offset, cells.scaleMv, railTint);
            TextView tag = tvCellTags[i];
            Ui.set(tag, label);
            tag.setVisibility(label.isEmpty() ? View.GONE : View.VISIBLE);
            if (tagColors[i] != tint) {
                tagColors[i] = tint;
                boolean marked = tint != Ui.MUTED;
                tag.setTextColor(tint);
                tag.setBackground(Ui.round(ctx, Ui.alpha(tint, marked ? 0x28 : 0x18), 6, 0));
                cellCards[i].setBackground(Ui.round(ctx, Ui.SURFACE_HIGH, 10, 0));
            }
            String spokenState = label.isEmpty() ? "" : ", " + label;
            cellCards[i].setContentDescription(String.format(Locale.US,
                    "Cell %d, %s%s. Hold for details", i + 1,
                    mv > 0 ? String.format(Locale.US, "%.3f volts", mv / 1000.0) : "unavailable",
                    spokenState));
        }
        String balText = activeCount > 0 ? activeCount + " BAL" : "0 BAL";
        int balColor = activeCount > 0 ? Ui.POSITIVE : Ui.MUTED;
        if (!balText.equals(balCountBadge.getText().toString()) || balCountBadge.getCurrentTextColor() != balColor) {
            balCountBadge.setText(balText);
            balCountBadge.setTextColor(balColor);
            balCountBadge.setBackground(Ui.round(ctx,
                    activeCount > 0 ? Ui.alpha(Ui.POSITIVE, 0x24) : Ui.SURFACE_HIGH, 12, 0));
        }
    }

    static int spreadColor(double millivolts, boolean partial) {
        if (!Double.isFinite(millivolts)) return Ui.MUTED;
        if (millivolts > 60) return Ui.ERROR;
        if (millivolts > 30) return Ui.WARNING;
        return partial ? Ui.TEXT : Ui.POSITIVE;
    }

    /** Mean-centered deviation rail. The vertical marker is the shared mean reference. */
    private static final class VoltageRail extends View {
        private static final PathInterpolator SETTLE = new PathInterpolator(0.20f, 0f, 0f, 1f);
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float fraction = 0.5f;
        private boolean hasValue;
        private int color = Ui.PRIMARY;
        private ValueAnimator animator;

        VoltageRail(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setOffsetMillivolts(double offsetMv, int scaleMv, int tint) {
            hasValue = Double.isFinite(offsetMv);
            float scale = Math.max(10f, scaleMv);
            float target = hasValue
                    ? Math.max(0f, Math.min(1f, 0.5f + (float) offsetMv / (scale * 2f)))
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

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float centerY = getHeight() * 0.5f;
            float railHalf = Math.max(1f, Ui.dp(getContext(), 1));
            float radius = railHalf;
            rect.set(0f, centerY - railHalf, getWidth(), centerY + railHalf);
            track.setColor(Ui.LINE);
            canvas.drawRoundRect(rect, radius, radius, track);

            float meanX = getWidth() * 0.5f;
            if (hasValue) {
                float valueX = getWidth() * fraction;
                rect.left = Math.min(meanX, valueX);
                rect.right = Math.max(meanX, valueX);
                if (rect.width() < Ui.dp(getContext(), 2)) {
                    rect.left = meanX - Ui.dp(getContext(), 1);
                    rect.right = meanX + Ui.dp(getContext(), 1);
                }
                fill.setColor(color);
                canvas.drawRoundRect(rect, radius, radius, fill);
            }

            marker.setColor(Ui.alpha(Ui.TEXT, 0xD8));
            float markerHalf = Math.max(0.75f, Ui.dp(getContext(), 1) * 0.5f);
            rect.set(meanX - markerHalf, 0f, meanX + markerHalf, getHeight());
            canvas.drawRoundRect(rect, markerHalf, markerHalf, marker);

            if (hasValue) {
                fill.setColor(color);
                canvas.drawCircle(getWidth() * fraction, centerY,
                        Math.max(Ui.dp(getContext(), 2), getHeight() * 0.28f), fill);
            }
        }
    }
}
