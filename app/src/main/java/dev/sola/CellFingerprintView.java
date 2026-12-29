/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:F2D43D7DD1 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.Arrays;
import java.util.Locale;

import dev.sola.core.CanDumpAnalyzer;
import dev.sola.core.CellReadings;
import dev.sola.core.Live;

/** Compact mean-centred polar view of the fourteen series-cell voltages. */
final class CellFingerprintView extends View {
    private static final int CELLS = 14;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path polygon = new Path();
    private final int[] millivolts = new int[CELLS];
    private final boolean[] balancing = new boolean[CELLS];
    private final boolean[] comparable = new boolean[CELLS];
    private final float[] pointX = new float[CELLS];
    private final float[] pointY = new float[CELLS];
    private final DashPathEffect meanDash = new DashPathEffect(new float[]{8f, 7f}, 0f);
    private int selected;
    private int count;
    private int lowMv;
    private int highMv;
    private double meanMv = Double.NaN;
    private int scaleMv = 25;
    private boolean partial;
    private float bloom = 1f;
    private android.animation.ValueAnimator bloomAnim;

    CellFingerprintView(Context context) {
        super(context);
        setMinimumHeight(Ui.dp(context, 340));
        setClickable(true);
        setFocusable(true);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        updateContentDescription();
    }

    void setCellReadings(CellReadings readings, Live.Snapshot snapshot, long now) {
        if (readings == null || snapshot == null) {
            clear();
            return;
        }
        Arrays.fill(balancing, false);
        Arrays.fill(comparable, false);
        for (int i = 0; i < CELLS; i++) {
            millivolts[i] = readings.lastKnownMillivolts(i);
            comparable[i] = readings.millivolts(i) > 0;
            balancing[i] = CellReadings.fresh(snapshot.balancingAt[i], now) && snapshot.balancing[i];
        }
        count = readings.count;
        lowMv = readings.lowMv;
        highMv = readings.highMv;
        meanMv = readings.meanMv;
        scaleMv = Math.max(25, readings.scaleMv);
        partial = count < CELLS;
        updateContentDescription();
        invalidate();
    }

    void setPoint(CanDumpAnalyzer.Point point) {
        if (point == null) {
            clear();
            return;
        }
        Arrays.fill(comparable, false);
        int available = 0;
        int sum = 0;
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        for (int i = 0; i < CELLS; i++) {
            double volts = i < point.cells.length ? point.cells[i] : Double.NaN;
            int mv = Double.isFinite(volts) && volts > 1.5 && volts < 5.0
                    ? (int) Math.round(volts * 1000.0) : 0;
            millivolts[i] = mv;
            comparable[i] = mv > 0;
            balancing[i] = i < point.balancing.length && point.balancing[i];
            if (comparable[i]) {
                available++;
                sum += mv;
                low = Math.min(low, mv);
                high = Math.max(high, mv);
            }
        }
        count = available;
        lowMv = available > 0 ? low : 0;
        highMv = available > 0 ? high : 0;
        meanMv = available > 0 ? (double) sum / available : Double.NaN;
        scaleMv = steppedScale(available > 1 ? Math.max(meanMv - lowMv, highMv - meanMv) : 0.0);
        partial = available < CELLS;
        updateContentDescription();
        invalidate();
    }

    private void clear() {
        Arrays.fill(millivolts, 0);
        Arrays.fill(balancing, false);
        Arrays.fill(comparable, false);
        count = 0;
        lowMv = 0;
        highMv = 0;
        meanMv = Double.NaN;
        partial = true;
        updateContentDescription();
        invalidate();
    }

    @Override
    // SOLA-PROV:F2D43D7DD1 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float summaryTop = getHeight() - dp(62);
        float plotBottom = summaryTop - dp(8);
        float centerX = getWidth() * 0.5f;
        float centerY = plotBottom * 0.50f + dp(2);
        float radius = Math.min(getWidth() * 0.365f, plotBottom * 0.405f);

        drawAxesAndRings(canvas, centerX, centerY, radius);
        if (count >= 2 && Double.isFinite(meanMv)) {
            drawPolygon(canvas, centerX, centerY, radius);
        }
        drawCenter(canvas, centerX, centerY);
        drawSummary(canvas, summaryTop);
    }

    private void drawAxesAndRings(Canvas canvas, float cx, float cy, float radius) {
        int lineColor = Ui.alpha(Ui.LINE, 0xA0);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(lineColor);
        canvas.drawCircle(cx, cy, radius, paint);
        for (int i = 0; i < CELLS; i++) {
            double angle = angle(i);
            float x = cx + (float) Math.cos(angle) * radius;
            float y = cy + (float) Math.sin(angle) * radius;
            paint.setColor(lineColor);
            canvas.drawLine(cx, cy, x, y, paint);

            float labelR = radius + dp(17);
            float lx = cx + (float) Math.cos(angle) * labelR;
            float ly = cy + (float) Math.sin(angle) * labelR + dp(3);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(sp(i == selected ? 10f : 9f));
            paint.setTypeface(i == selected ? Ui.uiSemiBold(getContext()) : Ui.uiRegular(getContext()));
            paint.setFakeBoldText(false);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(i == selected ? Ui.PRIMARY : Ui.MUTED);
            canvas.drawText(String.format(Locale.ROOT, "C%02d", i + 1), lx, ly, paint);
            paint.setTypeface(Ui.uiRegular(getContext()));
            paint.setStyle(Paint.Style.STROKE);
        }

        float meanRadius = radius * 0.70f;
        paint.setColor(Ui.alpha(Ui.PRIMARY, 0xCC));
        paint.setPathEffect(meanDash);
        canvas.drawCircle(cx, cy, meanRadius, paint);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
    }

    void playBloom() {
        if (!Ui.motionEnabled()) {
            bloom = 1f;
            invalidate();
            return;
        }
        if (bloomAnim != null) bloomAnim.cancel();
        bloom = 0.08f;
        bloomAnim = android.animation.ValueAnimator.ofFloat(0.08f, 1f);
        bloomAnim.setDuration(200L);
        bloomAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        bloomAnim.addUpdateListener(a -> {
            bloom = (float) a.getAnimatedValue();
            invalidate();
        });
        bloomAnim.start();
    }

    private void drawPolygon(Canvas canvas, float cx, float cy, float radius) {
        float baseline = radius * 0.70f;
        float deviationSpan = radius * 0.24f;
        polygon.reset();
        boolean started = false;
        for (int i = 0; i < CELLS; i++) {
            double offset = comparable[i] ? millivolts[i] - meanMv : 0.0;
            float normalized = (float) Math.max(-1.0, Math.min(1.0, offset / scaleMv));
            float pointRadius = (baseline + normalized * deviationSpan) * bloom;
            double angle = angle(i);
            float x = cx + (float) Math.cos(angle) * pointRadius;
            float y = cy + (float) Math.sin(angle) * pointRadius;
            pointX[i] = x;
            pointY[i] = y;
            if (!started) {
                polygon.moveTo(x, y);
                started = true;
            } else {
                polygon.lineTo(x, y);
            }
        }
        polygon.close();

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.alpha(Ui.PRIMARY, 0x24));
        canvas.drawPath(polygon, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.7f));
        paint.setColor(Ui.PRIMARY);
        canvas.drawPath(polygon, paint);

        for (int i = 0; i < CELLS; i++) {
            int color = pointColor(i);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.SURFACE);
            canvas.drawCircle(pointX[i], pointY[i], dp(i == selected ? 5.8f : 4.4f), paint);
            paint.setColor(color);
            canvas.drawCircle(pointX[i], pointY[i], dp(i == selected ? 4.0f : 3.0f), paint);
            if (!comparable[i]) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                paint.setColor(Ui.MUTED);
                canvas.drawCircle(pointX[i], pointY[i], dp(4.2f), paint);
            }
        }
    }

    private void drawCenter(Canvas canvas, float cx, float cy) {
        float holeRadius = dp(27);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.SURFACE);
        canvas.drawCircle(cx, cy, holeRadius, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(partial ? Ui.WARNING : Ui.alpha(Ui.LINE, 0xA0));
        canvas.drawCircle(cx, cy, holeRadius, paint);

        double spreadMv = count >= 2 ? (highMv - lowMv) : Double.NaN;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStyle(Paint.Style.FILL);
        paint.setFakeBoldText(true);
        paint.setColor(CellVoltageCard.spreadColor(spreadMv, partial));
        paint.setTextSize(sp(12.5f));
        String spread = count >= 2 ? (highMv - lowMv) + " mV" : Ui.DASH;
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float baseline = cy - (metrics.ascent + metrics.descent) * 0.5f;
        canvas.drawText(spread, cx, baseline, paint);
        paint.setFakeBoldText(false);
    }

    private void drawSummary(Canvas canvas, float top) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.SURFACE_HIGH);
        canvas.drawRoundRect(dp(2), top, getWidth() - dp(2), getHeight(), dp(12), dp(12), paint);
        String selectedLabel = String.format(Locale.ROOT, "C%02d%s", selected + 1,
                balancing[selected] ? " BAL" : "");
        String[] labels = {"MIN", "MEAN", "MAX", selectedLabel};
        String[] values = {
                formatVolts(lowMv),
                Double.isFinite(meanMv) ? String.format(Locale.ROOT, "%.3f V", meanMv / 1000.0) : Ui.DASH,
                formatVolts(highMv),
                formatVolts(millivolts[selected])
        };
        int[] colors = {Ui.PRIMARY, Ui.TEXT, Ui.WARNING, pointColor(selected)};
        float slot = getWidth() / 4f;
        for (int i = 0; i < 4; i++) {
            float x = slot * (i + 0.5f);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(sp(8.5f));
            paint.setFakeBoldText(true);
            paint.setColor(Ui.MUTED);
            canvas.drawText(labels[i], x, top + dp(20), paint);
            paint.setTextSize(sp(12));
            paint.setColor(colors[i]);
            canvas.drawText(values[i], x, top + dp(41), paint);
            paint.setFakeBoldText(false);
        }
    }

    private int pointColor(int index) {
        if (balancing[index]) return Ui.POSITIVE;
        if (comparable[index] && highMv != lowMv && millivolts[index] == highMv) return Ui.WARNING;
        if (comparable[index] && highMv != lowMv && millivolts[index] == lowMv) return Ui.PRIMARY;
        return Ui.MUTED;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        float best = Float.MAX_VALUE;
        int nearest = selected;
        for (int i = 0; i < CELLS; i++) {
            float dx = event.getX() - pointX[i];
            float dy = event.getY() - pointY[i];
            float distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                nearest = i;
            }
        }
        selected = nearest;
        Ui.haptic(this);
        updateContentDescription();
        invalidate();
        performClick();
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void updateContentDescription() {
        String value = millivolts[selected] > 0
                ? String.format(Locale.ROOT, "%.3f volts", millivolts[selected] / 1000.0) : "unavailable";
        setContentDescription(String.format(Locale.ROOT,
                "Fourteen cell fingerprint. Spread %s. Selected cell %d, %s%s.",
                count >= 2 ? (highMv - lowMv) + " millivolts" : "unavailable",
                selected + 1, value, balancing[selected] ? ", balancing" : ""));
    }

    private static int steppedScale(double largestOffsetMv) {
        for (int step : new int[]{25, 50, 100, 250, 500, 1000}) {
            if (largestOffsetMv <= step) return step;
        }
        return 2000;
    }

    private static String formatVolts(int mv) {
        return mv > 0 ? String.format(Locale.ROOT, "%.3f V", mv / 1000.0) : Ui.DASH;
    }

    private static double angle(int index) {
        return -Math.PI / 2.0 + index * Math.PI * 2.0 / CELLS;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return Ui.typeSize(value) * getResources().getDisplayMetrics().scaledDensity;
    }
}
