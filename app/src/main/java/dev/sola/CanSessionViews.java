/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:21B1C9113C | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import dev.sola.core.CanDumpAnalyzer;

/** Native, dependency-free visualizations for recorded CAN sessions. */
final class CanSessionTimelineView extends View {
    static final int RIDE = 0;
    static final int POWER = 1;
    static final int THERMAL = 2;
    static final int CELLS = 3;
    static final int CHARGE = 4;
    static final int CHARGE_TAPER = 5;
    static final int CHARGE_THERMAL = 6;
    static final int CHARGE_DIVERGENCE = 7;

    interface SelectionListener {
        void onSelected(int index);
    }

    private interface Value {
        double get(CanDumpAnalyzer.Point point);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF axisPill = new RectF();
    private final DashPathEffect zeroDash = new DashPathEffect(new float[]{10f, 8f}, 0f);
    private final TimeViewport viewport = new TimeViewport();
    private final TimeChartTouchHandler touchHandler;
    // SOLA-PROV:21B1C9113C | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private CanDumpAnalyzer.Session session;
    private TimelineProjection projection = TimelineProjection.EMPTY;
    private boolean hideStops;
    private int mode = RIDE;
    private int selectedIndex;
    private SelectionListener listener;

    CanSessionTimelineView(Context context) {
        super(context);
        paint.setTypeface(Ui.uiRegular(context));
        setMinimumHeight(Ui.dp(context, 272));
        setFocusable(true);
        setContentDescription("Recorded session timeline");
        touchHandler = new TimeChartTouchHandler(this, viewport, new TimeChartTouchHandler.Callback() {
            @Override public float plotLeft() { return CanSessionTimelineView.this.plotLeft(); }
            @Override public float plotRight() { return CanSessionTimelineView.this.plotRight(); }
            @Override public CanDumpAnalyzer.Session session() { return session; }
            @Override public boolean allowZoom() { return !isSocMode(); }
            @Override public int nearestIndexAtPixel(float x) {
                if (isSocMode()) return nearestIndexForSocPixel(x, plotLeft(), plotRight());
                return viewport.nearestIndexAtPixel(session, projection, hideStops, x, plotLeft(), plotRight());
            }
            @Override public void onSelectIndex(int index) {
                selectedIndex = index;
                invalidate();
                if (listener != null) listener.onSelected(index);
            }
        });
    }

    void setSession(CanDumpAnalyzer.Session session) {
        this.session = session;
        this.projection = TimelineProjection.build(session);
        viewport.reset();
        selectedIndex = session == null || session.points.isEmpty() ? 0 : session.points.size() - 1;
        invalidate();
    }

    TimelineProjection projection() {
        return projection;
    }

    boolean isHideStops() {
        return hideStops;
    }

    void setHideStops(boolean hideStops) {
        if (this.hideStops == hideStops) return;
        this.hideStops = hideStops;
        viewport.reset();
        invalidate();
    }

    void setMode(int mode) {
        if (isSocMode(this.mode) != isSocMode(mode)) {
            viewport.reset();
        }
        this.mode = mode;
        invalidate();
    }

    private static final int PLOT_LEFT_DP = 2;
    private static final int PLOT_RIGHT_DUAL_DP = 2;
    private static final int PLOT_RIGHT_SINGLE_DP = 2;

    void setSelectedIndex(int index) {
        if (session == null || session.points.isEmpty()) return;
        selectedIndex = Math.max(0, Math.min(index, session.points.size() - 1));
        long vMs = activeProjection().realToVirtual(session.points.get(selectedIndex).elapsedMs);
        viewport.ensureVisible(vMs, activeDurationMs());
        invalidate();
    }

    int selectByElapsedMs(long elapsedMs) {
        if (session == null || session.points.isEmpty()) return 0;
        selectedIndex = TimeViewport.nearestIndexForTime(session, elapsedMs);
        long vMs = activeProjection().realToVirtual(session.points.get(selectedIndex).elapsedMs);
        viewport.ensureVisible(vMs, activeDurationMs());
        invalidate();
        return selectedIndex;
    }

    int selectByFraction(float fraction) {
        if (session == null || session.points.isEmpty()) return 0;
        float clamped = Math.max(0f, Math.min(1f, fraction));
        if (hideStops && !isSocMode()) {
            long targetVirtual = Math.round(clamped * Math.max(1L, projection.virtualDurationMs));
            long realMs = projection.virtualToReal(targetVirtual);
            selectedIndex = TimeViewport.nearestIndexForTime(session, realMs);
        } else {
            selectedIndex = nearestIndex(clamped);
        }
        long vMs = activeProjection().realToVirtual(session.points.get(selectedIndex).elapsedMs);
        viewport.ensureVisible(vMs, activeDurationMs());
        invalidate();
        return selectedIndex;
    }

    float selectedFraction() {
        if (session == null || session.points.isEmpty()) return 0f;
        long duration = activeDurationMs();
        long elapsed = session.points.get(Math.max(0, Math.min(selectedIndex, session.points.size() - 1))).elapsedMs;
        long mapped = activeProjection().realToVirtual(elapsed);
        return Math.max(0f, Math.min(1f, mapped / (float) Math.max(1L, duration)));
    }

    int progressForSelected(int maxProgress) {
        return Math.max(0, Math.min(maxProgress, Math.round(maxProgress * selectedFraction())));
    }

    private TimelineProjection activeProjection() {
        return hideStops && !isSocMode() ? projection : TimelineProjection.EMPTY;
    }

    private long activeDurationMs() {
        if (session == null) return 1L;
        return hideStops && !isSocMode()
                ? Math.max(1L, projection.virtualDurationMs)
                : Math.max(1L, session.durationMs());
    }

    int plotLeftDp() {
        return PLOT_LEFT_DP;
    }

    int plotRightDp() {
        return isDualMode() ? PLOT_RIGHT_DUAL_DP : PLOT_RIGHT_SINGLE_DP;
    }

    void setSelectionListener(SelectionListener listener) {
        this.listener = listener;
    }

    private boolean isDualMode() {
        return mode != THERMAL && mode != CHARGE_TAPER;
    }

    private boolean isSocMode() {
        return isSocMode(mode);
    }

    private static boolean isSocMode(int chartMode) {
        return chartMode == CHARGE_TAPER || chartMode == CHARGE_DIVERGENCE;
    }

    private float plotLeft() {
        return dp(PLOT_LEFT_DP);
    }

    private float plotRight() {
        return getWidth() - dp(plotRightDp());
    }

    @Override
    // SOLA-PROV:21B1C9113C | Sola proprietary code; reuse requires written permission (see LICENSE).
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (session == null || session.points.size() < 2) {
            paint.setColor(Ui.MUTED);
            paint.setTextSize(sp(12));
            paint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText("Analyze a recording to show its timeline", dp(14), getHeight() / 2f, paint);
            return;
        }

        float left = plotLeft();
        float right = plotRight();
        if (right <= left + dp(20)) return;
        float top = dp(40);
        float bottom = getHeight() - dp(38);
        drawGrid(canvas, left, top, right, bottom);

        CanDumpAnalyzer.Point selected = session.points.get(selectedIndex);
        TimelineProjection proj = activeProjection();
        long duration = activeDurationMs();
        float markerX = viewport.elapsedToX(proj.realToVirtual(selected.elapsedMs), duration, left, right);

        switch (mode) {
            case CHARGE:
                drawDual(canvas, left, top, right, bottom, selected, markerX,
                        p -> p.packV, Ui.PRIMARY, "Pack", "V", 2, false,
                        p -> p.packA, Ui.POSITIVE, "Current", "A", 1, false);
                break;
            case CHARGE_TAPER:
                drawChargeTaper(canvas, left, top, right, bottom, selected);
                return;
            case CHARGE_THERMAL:
                drawDual(canvas, left, top, right, bottom, selected, markerX,
                        p -> p.packC, Ui.POSITIVE, "Pack", "°C", 1, false,
                        p -> p.packTempSpreadC, Ui.WARNING, "Temp Δ", "°C", 1, false);
                break;
            case CHARGE_DIVERGENCE:
                drawChargeDivergence(canvas, left, top, right, bottom, selected);
                return;
            case POWER:
                drawDual(canvas, left, top, right, bottom, selected, markerX,
                        p -> p.powerKw, Ui.PRIMARY, "Power", "kW", 2, true,
                        p -> p.soc, Ui.POSITIVE, "SoC", "%", 1, false);
                break;
            case THERMAL:
                drawShared(canvas, left, top, right, bottom, selected, markerX,
                        new Value[]{p -> p.packC, p -> p.mcuC, p -> p.motorC},
                        new int[]{Ui.POSITIVE, Ui.WARNING, Ui.ERROR},
                        new String[]{"Pack", "MCU", "Motor"}, "°C");
                break;
            case CELLS:
                drawDual(canvas, left, top, right, bottom, selected, markerX,
                        p -> meanCell(p.cells), Ui.PRIMARY, "Cell mean", "V", 3, false,
                        p -> p.cellSpreadMv, Ui.WARNING, "Spread", "mV", 0, false);
                break;
            case RIDE:
            default:
                drawDual(canvas, left, top, right, bottom, selected, markerX,
                        p -> p.speedKph, Ui.PRIMARY, "Speed", "km/h", 1, false,
                        p -> p.acceleration, Ui.alpha(Ui.WARNING, 0xCC), "Accel", "m/s²", 1, true, 1.35f);
                break;
        }

        viewport.drawZoomBadge(canvas, paint, right, top, dp(1), sp(9.5f));
        viewport.drawTimeAxis(canvas, paint, session, projection, hideStops,
                left, right, getHeight() - dp(7), sp(10));
    }

    private void drawGrid(Canvas canvas, float left, float top, float right, float bottom) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(Ui.alpha(Ui.LINE, 0x90));
        for (int i = 0; i <= 4; i++) {
            float y = top + (bottom - top) * i / 4f;
            canvas.drawLine(left, y, right, y, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawDual(Canvas canvas, float left, float top, float right, float bottom,
                          CanDumpAnalyzer.Point selected, float markerX,
                          Value first, int firstColor, String firstName, String firstUnit, int firstDecimals,
                          boolean zeroCenteredFirst,
                          Value second, int secondColor, String secondName, String secondUnit, int secondDecimals,
                          boolean zeroCenteredSecond) {
        drawDual(canvas, left, top, right, bottom, selected, markerX,
                first, firstColor, firstName, firstUnit, firstDecimals, zeroCenteredFirst,
                second, secondColor, secondName, secondUnit, secondDecimals, zeroCenteredSecond, 1.9f);
    }

    private void drawDual(Canvas canvas, float left, float top, float right, float bottom,
                          CanDumpAnalyzer.Point selected, float markerX,
                          Value first, int firstColor, String firstName, String firstUnit, int firstDecimals,
                          boolean zeroCenteredFirst,
                          Value second, int secondColor, String secondName, String secondUnit, int secondDecimals,
                          boolean zeroCenteredSecond, float secondStrokeDp) {
        Range a = paddedRange(first, zeroCenteredFirst);
        Range b = paddedRange(second, zeroCenteredSecond);

        canvas.save();
        canvas.clipRect(left, top - dp(6), right, bottom + dp(6));

        viewport.drawStopMarkers(canvas, paint, projection, hideStops, left, top, right, bottom, dp(1), sp(8.5f));

        if (zeroCenteredFirst && a.min < 0.0 && a.max > 0.0) {
            float zeroY = valueToY(0.0, a, top, bottom);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Ui.alpha(Ui.MUTED, 0x88));
            paint.setPathEffect(zeroDash);
            canvas.drawLine(left, zeroY, right, zeroY, paint);
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.FILL);
        } else if (zeroCenteredSecond && b.min < 0.0 && b.max > 0.0) {
            float zeroY = valueToY(0.0, b, top, bottom);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Ui.alpha(secondColor, 0x60));
            paint.setPathEffect(zeroDash);
            canvas.drawLine(left, zeroY, right, zeroY, paint);
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.FILL);
        }

        drawSeries(canvas, first, a, firstColor, left, top, right, bottom, 1.9f);
        drawSeries(canvas, second, b, secondColor, left, top, right, bottom, secondStrokeDp);

        drawScrubberLine(canvas, markerX, top, bottom);
        drawSelectionDot(canvas, markerX, first.get(selected), a, firstColor, top, bottom);
        drawSelectionDot(canvas, markerX, second.get(selected), b, secondColor, top, bottom);
        canvas.restore();

        drawAxis(canvas, a, firstUnit, firstDecimals, firstColor, left, top, bottom, true);
        drawAxis(canvas, b, secondUnit, secondDecimals, secondColor, right, top, bottom, false);

        drawLegendItem(canvas, firstName, formatLegendValue(first.get(selected), firstDecimals, firstUnit),
                firstColor, left);
        drawLegendItemRight(canvas, secondName, formatLegendValue(second.get(selected), secondDecimals, secondUnit),
                secondColor, right);
    }

    private void drawShared(Canvas canvas, float left, float top, float right, float bottom,
                            CanDumpAnalyzer.Point selected, float markerX,
                            Value[] values, int[] colors, String[] labels, String unit) {
        Range range = new Range();
        for (Value value : values) {
            range.include(rawRange(value, false));
        }
        // Pad once across the combined bounds so multi-series thermal charts don't double-pad.
        range.pad();

        canvas.save();
        canvas.clipRect(left, top - dp(6), right, bottom + dp(6));
        viewport.drawStopMarkers(canvas, paint, projection, hideStops, left, top, right, bottom, dp(1), sp(8.5f));
        for (int i = 0; i < values.length; i++) {
            drawSeries(canvas, values[i], range, colors[i], left, top, right, bottom);
        }
        drawScrubberLine(canvas, markerX, top, bottom);
        for (int i = 0; i < values.length; i++) {
            drawSelectionDot(canvas, markerX, values[i].get(selected), range, colors[i], top, bottom);
        }
        canvas.restore();

        drawAxis(canvas, range, unit, 1, Ui.MUTED, left, top, bottom, true);

        if (values.length == 3) {
            drawLegendItem(canvas, labels[0], formatLegendValue(values[0].get(selected), 1, unit),
                    colors[0], left);
            drawLegendItemCenter(canvas, labels[1], formatLegendValue(values[1].get(selected), 1, unit),
                    colors[1], (left + right) / 2f);
            drawLegendItemRight(canvas, labels[2], formatLegendValue(values[2].get(selected), 1, unit),
                    colors[2], right);
        } else {
            float slotW = (right - left) / (float) values.length;
            for (int i = 0; i < values.length; i++) {
                drawLegendItem(canvas, labels[i], formatLegendValue(values[i].get(selected), 1, unit),
                        colors[i], left + i * slotW);
            }
        }
    }

    void drawScrubberLine(Canvas canvas, float markerX, float top, float bottom) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Ui.alpha(Ui.TEXT, 0x88));
        paint.setStrokeWidth(dp(1.2f));
        canvas.drawLine(markerX, top, markerX, bottom, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawSelectionDot(Canvas canvas, float markerX, double v, Range range,
                                  int color, float top, float bottom) {
        if (!finite(v)) return;
        float y = valueToY(v, range, top, bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.SURFACE);
        canvas.drawCircle(markerX, y, dp(4.5f), paint);
        paint.setColor(color);
        canvas.drawCircle(markerX, y, dp(3.0f), paint);
    }

    private void drawLegendItem(Canvas canvas, String label, String valText, int color, float x) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(sp(10.5f));
        paint.setTypeface(Ui.uiSemiBold(getContext()));
        paint.setColor(color);
        canvas.drawText(label, x, dp(14f), paint);
        float labelW = paint.measureText(label + " ");
        paint.setTypeface(Ui.uiRegular(getContext()));
        paint.setFontFeatureSettings("tnum");
        paint.setColor(Ui.TEXT);
        canvas.drawText(valText, x + labelW, dp(14f), paint);
        paint.setFontFeatureSettings(null);
    }

    private void drawLegendItemCenter(Canvas canvas, String label, String valText, int color, float centerX) {
        paint.setTextSize(sp(10.5f));
        paint.setTypeface(Ui.uiSemiBold(getContext()));
        float labelW = paint.measureText(label + " ");
        paint.setTypeface(Ui.uiRegular(getContext()));
        paint.setFontFeatureSettings("tnum");
        float valW = paint.measureText(valText);
        paint.setFontFeatureSettings(null);
        float totalW = labelW + valW;
        drawLegendItem(canvas, label, valText, color, centerX - totalW / 2f);
    }

    private void drawLegendItemRight(Canvas canvas, String label, String valText, int color, float rightX) {
        paint.setTextSize(sp(10.5f));
        paint.setTypeface(Ui.uiSemiBold(getContext()));
        float spaceW = paint.measureText(" ");
        paint.setTypeface(Ui.uiRegular(getContext()));
        paint.setFontFeatureSettings("tnum");
        float valW = paint.measureText(valText);
        paint.setFontFeatureSettings(null);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setFontFeatureSettings("tnum");
        paint.setColor(Ui.TEXT);
        canvas.drawText(valText, rightX, dp(14f), paint);
        paint.setFontFeatureSettings(null);

        paint.setTypeface(Ui.uiSemiBold(getContext()));
        paint.setColor(color);
        canvas.drawText(label, rightX - valW - spaceW, dp(14f), paint);
        paint.setTypeface(Ui.uiRegular(getContext()));
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawAxis(Canvas canvas, Range range, String unit, int decimals, int color,
                          float edgeX, float top, float bottom, boolean isLeft) {
        paint.setFontFeatureSettings("tnum");
        paint.setTextSize(sp(9.5f));
        Paint.Align align = isLeft ? Paint.Align.LEFT : Paint.Align.RIGHT;
        paint.setTextAlign(align);

        String high = formatAxis(range.max, unit, decimals) + " " + unit;
        String mid = formatAxis((range.min + range.max) * 0.5, unit, decimals);
        String low = formatAxis(range.min, unit, decimals) + " " + unit;

        paint.setColor(Ui.alpha(color, 0xEB));
        canvas.drawText(high, edgeX, top - dp(6), paint);
        canvas.drawText(low, edgeX, bottom + dp(13), paint);

        float midX = isLeft ? edgeX + dp(4) : edgeX - dp(4);
        drawAxisChip(canvas, mid, midX, (top + bottom) * 0.5f - dp(4), Ui.alpha(Ui.MUTED, 0xCC), align);

        paint.setTextAlign(Paint.Align.LEFT);
        paint.setFontFeatureSettings(null);
    }

    private void drawAxisChip(Canvas canvas, String text, float anchorX, float baselineY,
                              int textColor, Paint.Align align) {
        float w = paint.measureText(text);
        float padH = dp(3);
        float left = align == Paint.Align.LEFT ? anchorX - padH : anchorX - w - padH;
        float right = align == Paint.Align.LEFT ? anchorX + w + padH : anchorX + padH;
        axisPill.set(left, baselineY - sp(8.5f), right, baselineY + sp(2.5f));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.alpha(Ui.SURFACE, 0xD8));
        canvas.drawRoundRect(axisPill, dp(4), dp(4), paint);
        paint.setTextAlign(align);
        paint.setColor(textColor);
        canvas.drawText(text, anchorX, baselineY, paint);
    }

    private float valueToY(double v, Range range, float top, float bottom) {
        return bottom - (float) ((v - range.min) / range.span()) * (bottom - top);
    }

    private void drawChargeTaper(Canvas canvas, float left, float top, float right, float bottom,
                                 CanDumpAnalyzer.Point selected) {
        Range socRange = socRange();
        Range kwRange = new Range();
        for (CanDumpAnalyzer.Point point : session.points) {
            if (finite(point.soc) && finite(point.powerKw)) kwRange.add(point.powerKw);
        }
        kwRange.add(0.0);
        kwRange.pad();

        float markerX = finite(selected.soc) ? socToX(selected.soc, socRange, left, right) : left;

        canvas.save();
        canvas.clipRect(left, top - dp(6), right, bottom + dp(6));
        if (kwRange.min < 0.0 && kwRange.max > 0.0) {
            float zeroY = valueToY(0.0, kwRange, top, bottom);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Ui.alpha(Ui.MUTED, 0x88));
            paint.setPathEffect(zeroDash);
            canvas.drawLine(left, zeroY, right, zeroY, paint);
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.FILL);
        }
        drawSocSeries(canvas, p -> p.powerKw, socRange, kwRange, Ui.PRIMARY, dp(2.0f), left, top, right, bottom);
        if (finite(selected.soc)) {
            drawScrubberLine(canvas, markerX, top, bottom);
            drawSelectionDot(canvas, markerX, selected.powerKw, kwRange, Ui.PRIMARY, top, bottom);
        }
        canvas.restore();

        drawAxis(canvas, kwRange, "kW", 2, Ui.PRIMARY, left, top, bottom, true);
        drawLegendItem(canvas, "Charge", formatLegendValue(selected.powerKw, 2, "kW"), Ui.PRIMARY, left);
        drawLegendItemRight(canvas, "SoC", formatLegendValue(selected.soc, 1, "%"), Ui.POSITIVE, right);
        drawSocAxis(canvas, socRange, left, right, getHeight() - dp(7));
    }

    private void drawChargeDivergence(Canvas canvas, float left, float top, float right, float bottom,
                                      CanDumpAnalyzer.Point selected) {
        Range socRange = socRange();
        Range vRange = new Range();
        Range sRange = new Range();
        for (CanDumpAnalyzer.Point point : session.points) {
            if (!finite(point.soc)) continue;
            vRange.add(minCell(point));
            vRange.add(maxCell(point));
            vRange.add(meanCell(point.cells));
            sRange.add(spreadCellMv(point));
        }
        vRange.padWithMinSpan(0.05);
        sRange.add(0.0);
        sRange.pad();

        float markerX = finite(selected.soc) ? socToX(selected.soc, socRange, left, right) : left;

        canvas.save();
        canvas.clipRect(left, top - dp(6), right, bottom + dp(6));
        drawSocSeries(canvas, CanSessionTimelineView::spreadCellMv, socRange, sRange,
                Ui.alpha(Ui.ERROR, 0xCC), dp(1.5f), left, top, right, bottom);
        drawSocSeries(canvas, p -> meanCell(p.cells), socRange, vRange,
                Ui.PRIMARY, dp(1.8f), left, top, right, bottom);
        drawSocSeries(canvas, CanSessionTimelineView::minCell, socRange, vRange,
                Ui.POSITIVE, dp(1.7f), left, top, right, bottom);
        drawSocSeries(canvas, CanSessionTimelineView::maxCell, socRange, vRange,
                Ui.WARNING, dp(1.7f), left, top, right, bottom);

        if (finite(selected.soc)) {
            drawScrubberLine(canvas, markerX, top, bottom);
            drawSelectionDot(canvas, markerX, spreadCellMv(selected), sRange, Ui.ERROR, top, bottom);
            drawSelectionDot(canvas, markerX, meanCell(selected.cells), vRange, Ui.PRIMARY, top, bottom);
            drawSelectionDot(canvas, markerX, minCell(selected), vRange, Ui.POSITIVE, top, bottom);
            drawSelectionDot(canvas, markerX, maxCell(selected), vRange, Ui.WARNING, top, bottom);
        }
        canvas.restore();

        drawAxis(canvas, vRange, "V", 3, Ui.PRIMARY, left, top, bottom, true);
        drawAxis(canvas, sRange, "mV", 0, Ui.ERROR, right, top, bottom, false);

        String[] names = {"Max", "Mean", "Min", "Δ"};
        String[] vals = {
                finite(maxCell(selected)) ? String.format(Locale.ROOT, "%.3f", maxCell(selected)) : "-",
                finite(meanCell(selected.cells)) ? String.format(Locale.ROOT, "%.3f", meanCell(selected.cells)) : "-",
                finite(minCell(selected)) ? String.format(Locale.ROOT, "%.3f", minCell(selected)) : "-",
                finite(spreadCellMv(selected)) ? String.format(Locale.ROOT, "%.0f mV", spreadCellMv(selected)) : "-"
        };
        int[] colors = {Ui.WARNING, Ui.PRIMARY, Ui.POSITIVE, Ui.ERROR};
        drawCompactLegendRow(canvas, names, vals, colors, left, right);
        drawSocAxis(canvas, socRange, left, right, getHeight() - dp(7));
    }

    private void drawCompactLegendRow(Canvas canvas, String[] labels, String[] vals, int[] colors,
                                      float left, float right) {
        float slot = (right - left) / labels.length;
        for (int i = 0; i < labels.length; i++) {
            paint.setTextSize(sp(9.5f));
            paint.setTypeface(Ui.uiSemiBold(getContext()));
            float lw = paint.measureText(labels[i] + " ");
            paint.setTypeface(Ui.uiRegular(getContext()));
            paint.setFontFeatureSettings("tnum");
            float vw = paint.measureText(vals[i]);
            paint.setFontFeatureSettings(null);
            float total = lw + vw;
            float x = i == 0 ? left : (i == labels.length - 1 ? right - total : left + slot * (i + 0.5f) - total * 0.5f);

            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(Ui.uiSemiBold(getContext()));
            paint.setColor(colors[i]);
            canvas.drawText(labels[i], x, dp(14f), paint);
            paint.setTypeface(Ui.uiRegular(getContext()));
            paint.setFontFeatureSettings("tnum");
            paint.setColor(Ui.TEXT);
            canvas.drawText(vals[i], x + lw, dp(14f), paint);
            paint.setFontFeatureSettings(null);
        }
    }

    private void drawSocSeries(Canvas canvas, Value value, Range socRange, Range yRange, int color,
                               float strokeWidth, float left, float top, float right, float bottom) {
        path.reset();
        boolean started = false;
        for (CanDumpAnalyzer.Point point : session.points) {
            double soc = point.soc;
            double v = value.get(point);
            if (!finite(soc) || !finite(v)) {
                started = false;
                continue;
            }
            float x = socToX(soc, socRange, left, right);
            float y = valueToY(v, yRange, top, bottom);
            if (!started) {
                path.moveTo(x, y);
                started = true;
            } else {
                path.lineTo(x, y);
            }
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawSocAxis(Canvas canvas, Range socRange, float left, float right, float y) {
        double mid = (socRange.min + socRange.max) * 0.5;
        paint.setColor(Ui.MUTED);
        paint.setTextSize(sp(10));
        paint.setFontFeatureSettings("tnum");
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(String.format(Locale.ROOT, "%.0f%%", socRange.min), left, y, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(String.format(Locale.ROOT, "%.0f%% SoC", mid), (left + right) / 2f, y, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(String.format(Locale.ROOT, "%.0f%%", socRange.max), right, y, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setFontFeatureSettings(null);
    }

    private Range socRange() {
        Range range = new Range();
        for (CanDumpAnalyzer.Point point : session.points) {
            if (finite(point.soc)) range.add(point.soc);
        }
        if (!finite(range.min) || !finite(range.max)) {
            range.min = 0.0;
            range.max = 100.0;
            return range;
        }
        double lo = Math.max(0.0, Math.floor(range.min));
        double hi = Math.min(100.0, Math.ceil(range.max));
        if (hi - lo < 1.0) {
            lo = Math.max(0.0, Math.min(99.0, lo));
            hi = Math.min(100.0, lo + 1.0);
        }
        range.min = lo;
        range.max = hi;
        return range;
    }

    private float socToX(double soc, Range socRange, float left, float right) {
        double t = (soc - socRange.min) / socRange.span();
        t = Math.max(0.0, Math.min(1.0, t));
        return left + (float) t * (right - left);
    }

    private int nearestIndexForSocPixel(float x, float left, float right) {
        if (session == null || session.points.isEmpty()) return 0;
        Range range = socRange();
        double frac = Math.max(0.0, Math.min(1.0, (x - left) / Math.max(1f, right - left)));
        double wantedSoc = range.min + frac * range.span();
        int best = selectedIndex;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < session.points.size(); i++) {
            double soc = session.points.get(i).soc;
            if (!finite(soc)) continue;
            double d = Math.abs(soc - wantedSoc);
            if (d < bestDist || (d == bestDist && Math.abs(i - selectedIndex) < Math.abs(best - selectedIndex))) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    private static double minCell(CanDumpAnalyzer.Point point) {
        if (point == null) return Double.NaN;
        double min = Double.NaN;
        if (point.cells != null) {
            for (double v : point.cells) {
                if (finite(v) && v > 1.5 && v < 5.0 && (!finite(min) || v < min)) min = v;
            }
        }
        return finite(min) ? min : point.cellMinV;
    }

    private static double maxCell(CanDumpAnalyzer.Point point) {
        if (point == null) return Double.NaN;
        double max = Double.NaN;
        if (point.cells != null) {
            for (double v : point.cells) {
                if (finite(v) && v > 1.5 && v < 5.0 && (!finite(max) || v > max)) max = v;
            }
        }
        return finite(max) ? max : point.cellMaxV;
    }

    private static double spreadCellMv(CanDumpAnalyzer.Point point) {
        if (point == null) return Double.NaN;
        if (finite(point.cellSpreadMv)) return point.cellSpreadMv;
        double lo = minCell(point);
        double hi = maxCell(point);
        return finite(lo) && finite(hi) ? (hi - lo) * 1000.0 : Double.NaN;
    }

    private void drawSeries(Canvas canvas, Value value, Range range, int color,
                            float left, float top, float right, float bottom) {
        drawSeries(canvas, value, range, color, left, top, right, bottom, 1.9f);
    }

    private void drawSeries(Canvas canvas, Value value, Range range, int color,
                            float left, float top, float right, float bottom, float strokeDp) {
        List<CanDumpAnalyzer.Point> points = session.points;
        TimelineProjection proj = activeProjection();
        long duration = activeDurationMs();
        boolean collapsing = hideStops && !isSocMode() && !projection.stops.isEmpty();
        path.reset();
        boolean started = false;
        int runLength = 0;
        long prevElapsedMs = -1L;
        float lastX = 0f;
        float lastY = 0f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        for (CanDumpAnalyzer.Point point : points) {
            if (collapsing && projection.isStrictlyInsideStop(point.elapsedMs)) {
                if (started && runLength == 1) {
                    canvas.drawCircle(lastX, lastY, dp(1.8f), paint);
                }
                started = false;
                runLength = 0;
                prevElapsedMs = -1L;
                continue;
            }
            double v = value.get(point);
            if (!finite(v)) {
                if (started && runLength == 1) {
                    canvas.drawCircle(lastX, lastY, dp(1.8f), paint);
                }
                started = false;
                runLength = 0;
                prevElapsedMs = -1L;
                continue;
            }
            if (collapsing && prevElapsedMs >= 0L && projection.stopBetween(prevElapsedMs, point.elapsedMs) != null) {
                if (started && runLength == 1) {
                    canvas.drawCircle(lastX, lastY, dp(1.8f), paint);
                }
                started = false;
                runLength = 0;
            }
            float x = viewport.elapsedToX(proj.realToVirtual(point.elapsedMs), duration, left, right);
            float y = valueToY(v, range, top, bottom);
            if (!started) {
                path.moveTo(x, y);
                started = true;
                runLength = 1;
            } else {
                path.lineTo(x, y);
                runLength++;
            }
            lastX = x;
            lastY = y;
            prevElapsedMs = point.elapsedMs;
        }
        if (started && runLength == 1) {
            canvas.drawCircle(lastX, lastY, dp(1.8f), paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(strokeDp));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private Range rawRange(Value value, boolean zeroCentered) {
        Range range = new Range();
        TimelineProjection proj = activeProjection();
        long duration = activeDurationMs();
        boolean collapsing = hideStops && !isSocMode() && !projection.stops.isEmpty();
        int windowCount = 0;
        if (viewport.isZoomed()) {
            for (CanDumpAnalyzer.Point point : session.points) {
                if (collapsing && projection.isStrictlyInsideStop(point.elapsedMs)) continue;
                if (viewport.inWindow(proj.realToVirtual(point.elapsedMs), duration)) {
                    double v = value.get(point);
                    if (finite(v)) {
                        range.add(v);
                        windowCount++;
                    }
                }
            }
        }
        if (windowCount < 2) {
            range = new Range();
            for (CanDumpAnalyzer.Point point : session.points) {
                if (collapsing && projection.isStrictlyInsideStop(point.elapsedMs)) continue;
                range.add(value.get(point));
            }
        }
        if (zeroCentered) range.add(0.0);
        return range;
    }

    private Range paddedRange(Value value, boolean zeroCentered) {
        Range range = rawRange(value, zeroCentered);
        range.pad();
        return range;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (touchHandler.onTouchEvent(event)) return true;
        return super.onTouchEvent(event);
    }

    private int nearestIndex(float fraction) {
        return TimeViewport.nearestIndexForTime(session,
                (long) (Math.max(0f, Math.min(1f, fraction)) * Math.max(1L, session == null ? 1L : session.durationMs())));
    }

    static final class Range {
        double min = Double.NaN;
        double max = Double.NaN;

        void add(double value) {
            if (!finite(value)) return;
            min = !finite(min) || value < min ? value : min;
            max = !finite(max) || value > max ? value : max;
        }

        void include(Range other) {
            add(other.min);
            add(other.max);
        }

        void pad() {
            if (!finite(min) || !finite(max)) {
                min = 0;
                max = 1;
                return;
            }
            boolean nonNegative = min >= 0.0;
            if (Math.abs(max - min) < 0.0001) {
                double p = Math.max(1.0, Math.abs(max) * 0.1);
                min -= p;
                max += p;
            } else {
                double p = (max - min) * 0.06;
                min -= p;
                max += p;
            }
            if (nonNegative && min < 0.0) min = 0.0;
        }

        void padWithMinSpan(double minSpan) {
            if (!finite(min) || !finite(max)) {
                min = 0;
                max = minSpan;
                return;
            }
            if (max - min < minSpan) {
                double mid = (min + max) * 0.5;
                min = mid - minSpan * 0.5;
                max = mid + minSpan * 0.5;
            } else {
                double p = (max - min) * 0.08;
                min -= p;
                max += p;
            }
        }

        double span() {
            return Math.max(0.0001, max - min);
        }
    }

    static double meanCell(double[] cells) {
        if (cells == null) return Double.NaN;
        double sum = 0;
        int count = 0;
        for (double value : cells) {
            if (finite(value) && value > 1.5 && value < 5.0) {
                sum += value;
                count++;
            }
        }
        return count == 0 ? Double.NaN : sum / count;
    }

    static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private static String formatAxis(double value, String unit, int decimals) {
        if (!finite(value)) return "-";
        if ("V".equals(unit)) return String.format(Locale.ROOT, decimals >= 3 ? "%.3f" : "%.2f", value);
        double abs = Math.abs(value);
        if (abs >= 100 || decimals == 0) return String.format(Locale.ROOT, "%.0f", value);
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String formatLegendValue(double value, int decimals, String unit) {
        if (!finite(value)) return "-";
        return String.format(Locale.ROOT, "%." + decimals + "f %s", value, unit);
    }

    static final long IST_WALL_CLOCK_MIN_MS = 1_000_000_000_000L;
    private static final TimeZone IST = TimeZone.getTimeZone("Asia/Kolkata");
    private static final ThreadLocal<SimpleDateFormat> IST_CLOCK = ThreadLocal.withInitial(() -> {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm:ss", Locale.ROOT);
        f.setTimeZone(IST);
        return f;
    });
    private static final ThreadLocal<SimpleDateFormat> IST_SHORT = ThreadLocal.withInitial(() -> {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.ROOT);
        f.setTimeZone(IST);
        return f;
    });
    private static final ThreadLocal<SimpleDateFormat> IST_CLOCK_MS = ThreadLocal.withInitial(() -> {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);
        f.setTimeZone(IST);
        return f;
    });
    private static final ThreadLocal<SimpleDateFormat> IST_SESSION_DATE = ThreadLocal.withInitial(() -> {
        SimpleDateFormat f = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US);
        f.setTimeZone(IST);
        return f;
    });
    private static final ThreadLocal<SimpleDateFormat> IST_FILE_DATE = ThreadLocal.withInitial(() -> {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT);
        f.setTimeZone(IST);
        return f;
    });

    static boolean isWallClock(CanDumpAnalyzer.Session session) {
        return session != null && session.firstTimestampMs >= IST_WALL_CLOCK_MIN_MS;
    }

    static String formatClockIst(long epochMs) {
        return IST_CLOCK.get().format(new Date(epochMs));
    }

    static String formatClockShortIst(long epochMs) {
        return IST_SHORT.get().format(new Date(epochMs));
    }

    static String formatClockMsIst(long epochMs) {
        return IST_CLOCK_MS.get().format(new Date(epochMs));
    }

    static String formatSessionDateIst(long epochMs) {
        return IST_SESSION_DATE.get().format(new Date(epochMs));
    }

    static String formatFileDateIst(long epochMs) {
        return IST_FILE_DATE.get().format(new Date(epochMs));
    }

    static String formatAxisTime(CanDumpAnalyzer.Session session, long elapsedMs, boolean shortFormat) {
        if (isWallClock(session)) {
            long epochMs = session.firstTimestampMs + Math.max(0L, elapsedMs);
            return shortFormat ? formatClockShortIst(epochMs) : formatClockIst(epochMs);
        }
        return formatDuration(elapsedMs);
    }

    static String formatCompactDuration(long ms) {
        long sec = Math.max(0L, Math.round(ms / 1000.0));
        if (sec >= 3600L) {
            long h = sec / 3600L;
            long m = (sec % 3600L) / 60L;
            return m > 0 ? h + "h" + m + "m" : h + "h";
        }
        if (sec >= 60L) {
            long m = sec / 60L;
            long s = sec % 60L;
            return (s >= 10 && m < 10) ? m + "m" + s + "s" : m + "m";
        }
        return sec + "s";
    }

    static String formatDuration(long ms) {
        long seconds = Math.max(0L, ms) / 1000L;
        if (seconds >= 3600L) {
            return String.format(Locale.ROOT, "%d:%02d:%02d",
                    seconds / 3600L, (seconds % 3600L) / 60L, seconds % 60L);
        }
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60L, seconds % 60L);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return Ui.typeSize(value) * getResources().getDisplayMetrics().scaledDensity;
    }
}

/** Multi-cell 14S time-series line chart with per-cell filtering and pack mean reference line. */
final class CanCellGraphView extends View {
    private static final int[] DARK_CELL_COLORS = {
            0xFF38BDF8, 0xFF4ADE80, 0xFFFBBF24, 0xFFF87171, 0xFFA78BFA, 0xFF2DD4BF, 0xFFF472B6,
            0xFFA3E635, 0xFFFB923C, 0xFF60A5FA, 0xFFFB7185, 0xFF34D399, 0xFF818CF8, 0xFFFACC15
    };
    private static final int[] LIGHT_CELL_COLORS = {
            0xFF0284C7, 0xFF16A34A, 0xFFD97706, 0xFFDC2626, 0xFF7C3AED, 0xFF0D9488, 0xFFDB2777,
            0xFF65A30D, 0xFFEA580C, 0xFF2563EB, 0xFFE11D48, 0xFF059669, 0xFF4F46E5, 0xFFCA8A04
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF axisPill = new RectF();
    private final DashPathEffect meanDash = new DashPathEffect(new float[]{12f, 7f}, 0f);
    private final boolean[] visibleCells = new boolean[14];
    private final TimeViewport viewport = new TimeViewport();
    private final TimeChartTouchHandler touchHandler;
    private CanDumpAnalyzer.Session session;
    private int selectedIndex;
    private boolean showMean = true;
    private CanSessionTimelineView.SelectionListener listener;

    CanCellGraphView(Context context) {
        super(context);
        paint.setTypeface(Ui.uiRegular(context));
        for (int i = 0; i < visibleCells.length; i++) visibleCells[i] = true;
        setMinimumHeight(Ui.dp(context, 256));
        setFocusable(true);
        setContentDescription("Fourteen cell voltage line graph");
        touchHandler = new TimeChartTouchHandler(this, viewport, new TimeChartTouchHandler.Callback() {
            @Override public float plotLeft() { return dp(2); }
            @Override public float plotRight() { return getWidth() - dp(2); }
            @Override public CanDumpAnalyzer.Session session() { return session; }
            @Override public void onSelectIndex(int index) {
                selectedIndex = index;
                invalidate();
                if (listener != null) listener.onSelected(index);
            }
        });
    }

    static int cellColor(int index) {
        int[] palette = Ui.isDarkTheme() ? DARK_CELL_COLORS : LIGHT_CELL_COLORS;
        return palette[Math.max(0, Math.min(index, palette.length - 1))];
    }

    void setSession(CanDumpAnalyzer.Session session) {
        this.session = session;
        viewport.reset();
        selectedIndex = session == null || session.points.isEmpty() ? 0 : session.points.size() - 1;
        invalidate();
    }

    void setSelectedIndex(int index) {
        if (session == null || session.points.isEmpty()) return;
        selectedIndex = Math.max(0, Math.min(index, session.points.size() - 1));
        viewport.ensureVisible(session.points.get(selectedIndex).elapsedMs, session.durationMs());
        invalidate();
    }

    void setSelectionListener(CanSessionTimelineView.SelectionListener listener) {
        this.listener = listener;
    }

    boolean isCellVisible(int index) {
        return index >= 0 && index < visibleCells.length && visibleCells[index];
    }

    void setCellVisible(int index, boolean visible) {
        if (index < 0 || index >= visibleCells.length) return;
        visibleCells[index] = visible;
        invalidate();
    }

    void setAllCellsVisible(boolean visible) {
        for (int i = 0; i < visibleCells.length; i++) visibleCells[i] = visible;
        invalidate();
    }

    void setVisibleMask(boolean[] mask) {
        if (mask == null) return;
        int len = Math.min(visibleCells.length, mask.length);
        for (int i = 0; i < len; i++) visibleCells[i] = mask[i];
        invalidate();
    }

    boolean isShowMean() {
        return showMean;
    }

    void setShowMean(boolean showMean) {
        this.showMean = showMean;
        invalidate();
    }

    int visibleCellCount() {
        int count = 0;
        for (boolean v : visibleCells) if (v) count++;
        return count;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (session == null || session.points.size() < 2) {
            paint.setColor(Ui.MUTED);
            paint.setTextSize(sp(12));
            paint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText("Analyze a recording to plot cell voltages", dp(14), getHeight() / 2f, paint);
            return;
        }

        float left = dp(2);
        float right = getWidth() - dp(2);
        if (right <= left + dp(20)) return;
        float top = dp(40);
        float bottom = getHeight() - dp(38);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(Ui.alpha(Ui.LINE, 0x90));
        for (int i = 0; i <= 4; i++) {
            float y = top + (bottom - top) * i / 4f;
            canvas.drawLine(left, y, right, y, paint);
        }
        paint.setStyle(Paint.Style.FILL);

        int visibleCount = visibleCellCount();
        long duration = Math.max(1L, session.durationMs());
        if (visibleCount == 0 && !showMean) {
            paint.setColor(Ui.MUTED);
            paint.setTextSize(sp(12));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Select one or more cells or Mean below", (left + right) / 2f, (top + bottom) / 2f, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            viewport.drawTimeAxis(canvas, paint, left, right, getHeight() - dp(7), duration, sp(10));
            return;
        }

        CanSessionTimelineView.Range range = computeCellRange(duration);
        float cellStroke = visibleCount <= 3 ? dp(2.0f) : dp(1.35f);
        int cellAlpha = visibleCount <= 4 ? 0xFF : 0xD2;

        CanDumpAnalyzer.Point selected = session.points.get(Math.max(0, Math.min(selectedIndex, session.points.size() - 1)));
        float markerX = viewport.elapsedToX(selected.elapsedMs, duration, left, right);

        canvas.save();
        canvas.clipRect(left, top - dp(6), right, bottom + dp(6));

        for (int i = 0; i < 14; i++) {
            if (!visibleCells[i]) continue;
            drawCellCurve(canvas, i, range, Ui.alpha(cellColor(i), cellAlpha), cellStroke,
                    false, left, top, right, bottom, duration);
        }

        if (showMean) {
            drawMeanCurve(canvas, range, Ui.alpha(Ui.TEXT, 0xEC), dp(1.9f), left, top, right, bottom, duration);
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Ui.alpha(Ui.TEXT, 0x88));
        paint.setStrokeWidth(dp(1.2f));
        canvas.drawLine(markerX, top, markerX, bottom, paint);
        paint.setStyle(Paint.Style.FILL);

        drawSelectedMarkers(canvas, selected, visibleCount, range, markerX, top, bottom);
        canvas.restore();

        drawAxisLabels(canvas, range, left, top, bottom);
        drawTopLegend(canvas, selected, visibleCount, left, right);
        viewport.drawZoomBadge(canvas, paint, right, top, dp(1), sp(9.5f));
        viewport.drawTimeAxis(canvas, paint, session, TimelineProjection.EMPTY, false,
                left, right, getHeight() - dp(7), sp(10));
    }

    private CanSessionTimelineView.Range computeCellRange(long duration) {
        CanSessionTimelineView.Range range = new CanSessionTimelineView.Range();
        int windowSamples = 0;
        if (viewport.isZoomed()) {
            for (CanDumpAnalyzer.Point point : session.points) {
                if (viewport.inWindow(point.elapsedMs, duration) && addPointToRange(range, point)) {
                    windowSamples++;
                }
            }
        }
        if (windowSamples < 2) {
            range = new CanSessionTimelineView.Range();
            for (CanDumpAnalyzer.Point point : session.points) addPointToRange(range, point);
        }
        range.padWithMinSpan(0.020);
        return range;
    }

    private boolean addPointToRange(CanSessionTimelineView.Range range, CanDumpAnalyzer.Point point) {
        if (point.cells == null) return false;
        boolean added = false;
        for (int i = 0; i < 14 && i < point.cells.length; i++) {
            if (visibleCells[i] && validCell(point.cells[i])) {
                range.add(point.cells[i]);
                added = true;
            }
        }
        if (showMean) {
            double mean = CanSessionTimelineView.meanCell(point.cells);
            if (CanSessionTimelineView.finite(mean)) {
                range.add(mean);
                added = true;
            }
        }
        return added;
    }

    private void drawCellCurve(Canvas canvas, int cellIndex, CanSessionTimelineView.Range range,
                               int color, float strokeWidth, boolean dashed,
                               float left, float top, float right, float bottom, long duration) {
        path.reset();
        boolean started = false;
        for (CanDumpAnalyzer.Point point : session.points) {
            double v = point.cells != null && cellIndex < point.cells.length ? point.cells[cellIndex] : Double.NaN;
            if (!validCell(v)) {
                started = false;
                continue;
            }
            float x = viewport.elapsedToX(point.elapsedMs, duration, left, right);
            float y = valueToY(v, range, top, bottom);
            if (!started) {
                path.moveTo(x, y);
                started = true;
            } else {
                path.lineTo(x, y);
            }
        }
        strokePath(canvas, color, strokeWidth, dashed);
    }

    private void drawMeanCurve(Canvas canvas, CanSessionTimelineView.Range range,
                               int color, float strokeWidth,
                               float left, float top, float right, float bottom, long duration) {
        path.reset();
        boolean started = false;
        for (CanDumpAnalyzer.Point point : session.points) {
            double v = CanSessionTimelineView.meanCell(point.cells);
            if (!CanSessionTimelineView.finite(v)) {
                started = false;
                continue;
            }
            float x = viewport.elapsedToX(point.elapsedMs, duration, left, right);
            float y = valueToY(v, range, top, bottom);
            if (!started) {
                path.moveTo(x, y);
                started = true;
            } else {
                path.lineTo(x, y);
            }
        }
        strokePath(canvas, color, strokeWidth, true);
    }

    private void strokePath(Canvas canvas, int color, float strokeWidth, boolean dashed) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setPathEffect(dashed ? meanDash : null);
        paint.setColor(color);
        canvas.drawPath(path, paint);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawSelectedMarkers(Canvas canvas, CanDumpAnalyzer.Point selected, int visibleCount,
                                     CanSessionTimelineView.Range range, float markerX, float top, float bottom) {
        if (selected.cells != null) {
            if (visibleCount <= 6) {
                for (int i = 0; i < 14 && i < selected.cells.length; i++) {
                    if (visibleCells[i] && validCell(selected.cells[i])) {
                        drawDot(canvas, markerX, selected.cells[i], range, cellColor(i), top, bottom, dp(2.8f));
                    }
                }
            } else {
                int minIdx = -1;
                int maxIdx = -1;
                for (int i = 0; i < 14 && i < selected.cells.length; i++) {
                    double v = selected.cells[i];
                    if (!visibleCells[i] || !validCell(v)) continue;
                    if (minIdx < 0 || v < selected.cells[minIdx]) minIdx = i;
                    if (maxIdx < 0 || v > selected.cells[maxIdx]) maxIdx = i;
                }
                if (minIdx >= 0) drawDot(canvas, markerX, selected.cells[minIdx], range, cellColor(minIdx), top, bottom, dp(3.0f));
                if (maxIdx >= 0 && maxIdx != minIdx) {
                    drawDot(canvas, markerX, selected.cells[maxIdx], range, cellColor(maxIdx), top, bottom, dp(3.0f));
                }
            }
        }
        if (showMean) {
            double mean = CanSessionTimelineView.meanCell(selected.cells);
            if (CanSessionTimelineView.finite(mean)) {
                drawDot(canvas, markerX, mean, range, Ui.TEXT, top, bottom, dp(3.0f));
            }
        }
    }

    private void drawDot(Canvas canvas, float x, double v, CanSessionTimelineView.Range range,
                         int color, float top, float bottom, float radius) {
        float y = valueToY(v, range, top, bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.SURFACE);
        canvas.drawCircle(x, y, radius + dp(1.4f), paint);
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void drawAxisLabels(Canvas canvas, CanSessionTimelineView.Range range,
                                float left, float top, float bottom) {
        paint.setFontFeatureSettings("tnum");
        paint.setTextSize(sp(9.5f));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(Ui.alpha(Ui.MUTED, 0xEB));
        canvas.drawText(String.format(Locale.ROOT, "%.3f V", range.max), left, top - dp(6), paint);
        canvas.drawText(String.format(Locale.ROOT, "%.3f V", range.min), left, bottom + dp(13), paint);

        String midText = String.format(Locale.ROOT, "%.3f", (range.min + range.max) * 0.5);
        float midX = left + dp(4);
        float baselineY = (top + bottom) * 0.5f - dp(4);
        float w = paint.measureText(midText);
        float padH = dp(3);
        axisPill.set(midX - padH, baselineY - sp(8.5f), midX + w + padH, baselineY + sp(2.5f));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.alpha(Ui.SURFACE, 0xD8));
        canvas.drawRoundRect(axisPill, dp(4), dp(4), paint);
        paint.setColor(Ui.alpha(Ui.MUTED, 0xCC));
        canvas.drawText(midText, midX, baselineY, paint);
        paint.setFontFeatureSettings(null);
    }

    private void drawTopLegend(Canvas canvas, CanDumpAnalyzer.Point selected, int visibleCount,
                               float left, float right) {
        double mean = CanSessionTimelineView.meanCell(selected.cells);
        if (showMean) {
            // Dashed swatch + "Mean X.XXX V" on the left
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.8f));
            paint.setColor(Ui.alpha(Ui.TEXT, 0xEB));
            canvas.drawLine(left, dp(10.5f), left + dp(6), dp(10.5f), paint);
            canvas.drawLine(left + dp(9), dp(10.5f), left + dp(15), dp(10.5f), paint);
            paint.setStyle(Paint.Style.FILL);
            String meanVal = CanSessionTimelineView.finite(mean)
                    ? String.format(Locale.ROOT, "%.3f V", mean) : "-";
            drawLegendPairLeft(canvas, "Mean", meanVal, Ui.TEXT, left + dp(19));
        } else {
            drawLegendPairLeft(canvas, "Cells", visibleCount + " / 14", Ui.PRIMARY, left);
        }

        if (selected.cells == null || visibleCount == 0) return;

        int soloIdx = -1;
        int minIdx = -1;
        double minV = Double.NaN;
        double maxV = Double.NaN;
        for (int i = 0; i < 14 && i < selected.cells.length; i++) {
            double v = selected.cells[i];
            if (!visibleCells[i] || !validCell(v)) continue;
            soloIdx = visibleCount == 1 ? i : -1;
            if (!CanSessionTimelineView.finite(minV) || v < minV) {
                minV = v;
                minIdx = i;
            }
            if (!CanSessionTimelineView.finite(maxV) || v > maxV) maxV = v;
        }

        if (soloIdx >= 0 && CanSessionTimelineView.finite(minV)) {
            String cellTag = String.format(Locale.ROOT, "C%02d", soloIdx + 1);
            String val = String.format(Locale.ROOT, "%.3f V", minV);
            if (CanSessionTimelineView.finite(mean)) {
                long deltaMv = Math.round((minV - mean) * 1000.0);
                val += String.format(Locale.ROOT, " (%+d mV)", deltaMv);
            }
            drawLegendPairRight(canvas, cellTag, val, cellColor(soloIdx), right);
        } else if (minIdx >= 0 && CanSessionTimelineView.finite(maxV)) {
            double spreadMv = (maxV - minV) * 1000.0;
            String label = String.format(Locale.ROOT, "Min C%02d", minIdx + 1);
            String val = String.format(Locale.ROOT, "%.3f V · %.0f mV", minV, spreadMv);
            int col = spreadMv > 50 ? Ui.ERROR : spreadMv > 30 ? Ui.WARNING : Ui.POSITIVE;
            drawLegendPairRight(canvas, label, val, col, right);
        }
    }

    private void drawLegendPairLeft(Canvas canvas, String label, String valText, int labelColor, float x) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(sp(10.5f));
        paint.setTypeface(Ui.uiSemiBold(getContext()));
        paint.setColor(labelColor);
        canvas.drawText(label, x, dp(14f), paint);
        float labelW = paint.measureText(label + " ");
        paint.setTypeface(Ui.uiRegular(getContext()));
        paint.setFontFeatureSettings("tnum");
        paint.setColor(Ui.TEXT);
        canvas.drawText(valText, x + labelW, dp(14f), paint);
        paint.setFontFeatureSettings(null);
    }

    private void drawLegendPairRight(Canvas canvas, String label, String valText, int labelColor, float rightX) {
        paint.setTextSize(sp(10.5f));
        paint.setTypeface(Ui.uiSemiBold(getContext()));
        float spaceW = paint.measureText(" ");
        paint.setTypeface(Ui.uiRegular(getContext()));
        paint.setFontFeatureSettings("tnum");
        float valW = paint.measureText(valText);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setColor(Ui.TEXT);
        canvas.drawText(valText, rightX, dp(14f), paint);
        paint.setFontFeatureSettings(null);

        paint.setTypeface(Ui.uiSemiBold(getContext()));
        paint.setColor(labelColor);
        canvas.drawText(label, rightX - valW - spaceW, dp(14f), paint);
        paint.setTypeface(Ui.uiRegular(getContext()));
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private float valueToY(double v, CanSessionTimelineView.Range range, float top, float bottom) {
        return bottom - (float) ((v - range.min) / range.span()) * (bottom - top);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (touchHandler.onTouchEvent(event)) return true;
        return super.onTouchEvent(event);
    }

    private static boolean validCell(double value) {
        return CanSessionTimelineView.finite(value) && value > 1.5 && value < 5.0;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return Ui.typeSize(value) * getResources().getDisplayMetrics().scaledDensity;
    }
}

/** Detects long stationary/idle/off spans and projects elapsed time onto a collapsed active timeline. */
final class TimelineProjection {
    static final long MIN_STOP_MS = 30_000L;
    static final long EDGE_KEEP_MS = 2_000L;
    static final TimelineProjection EMPTY = new TimelineProjection(new ArrayList<>(), 0L, 1L, 1L);

    static final class StopSpan {
        final long startMs;
        final long endMs;
        final long rawDurationMs;
        final boolean mcuOffline;
        final long virtualStartMs;
        final long virtualWidthMs;

        StopSpan(long startMs, long endMs, boolean mcuOffline, long virtualStartMs, long virtualWidthMs) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.rawDurationMs = Math.max(0L, endMs - startMs);
            this.mcuOffline = mcuOffline;
            this.virtualStartMs = virtualStartMs;
            this.virtualWidthMs = virtualWidthMs;
        }

        String label() {
            return CanSessionTimelineView.formatCompactDuration(rawDurationMs)
                    + (mcuOffline ? " off" : " stop");
        }
    }

    final List<StopSpan> stops;
    final long totalStoppedMs;
    final long realDurationMs;
    final long virtualDurationMs;

    private TimelineProjection(List<StopSpan> stops, long totalStoppedMs, long realDurationMs, long virtualDurationMs) {
        this.stops = stops;
        this.totalStoppedMs = totalStoppedMs;
        this.realDurationMs = Math.max(1L, realDurationMs);
        this.virtualDurationMs = Math.max(1L, virtualDurationMs);
    }

    static TimelineProjection build(CanDumpAnalyzer.Session session) {
        if (session == null || session.points.size() < 4) return EMPTY;
        long totalDuration = Math.max(1L, session.durationMs());
        List<long[]> rawSpans = new ArrayList<>();
        List<Boolean> rawOffline = new ArrayList<>();

        int runStart = -1;
        int offlineCount = 0;
        int runCount = 0;
        List<CanDumpAnalyzer.Point> pts = session.points;
        for (int i = 0; i < pts.size(); i++) {
            CanDumpAnalyzer.Point p = pts.get(i);
            boolean speedIdle = !CanSessionTimelineView.finite(p.speedKph) || p.speedKph < 1.0;
            boolean currentIdle = !CanSessionTimelineView.finite(p.packA) || Math.abs(p.packA) < 2.0;
            boolean stopped = speedIdle && currentIdle && !p.charging;
            if (stopped) {
                if (runStart < 0) {
                    runStart = i;
                    offlineCount = 0;
                    runCount = 0;
                }
                if (!CanSessionTimelineView.finite(p.mcuC)) offlineCount++;
                runCount++;
            } else if (runStart >= 0) {
                maybeAddSpan(pts, runStart, i - 1, offlineCount, runCount, rawSpans, rawOffline);
                runStart = -1;
            }
        }
        if (runStart >= 0) {
            maybeAddSpan(pts, runStart, pts.size() - 1, offlineCount, runCount, rawSpans, rawOffline);
        }
        if (rawSpans.isEmpty()) return new TimelineProjection(new ArrayList<>(), 0L, totalDuration, totalDuration);

        long totalStopped = 0L;
        for (long[] s : rawSpans) totalStopped += (s[1] - s[0]);
        long activeRaw = Math.max(1L, totalDuration - totalStopped);
        if (activeRaw < 5_000L && totalStopped > totalDuration * 0.96) {
            return new TimelineProjection(new ArrayList<>(), 0L, totalDuration, totalDuration);
        }

        long rawSlot = Math.max(1_000L, Math.round(activeRaw * 0.032));
        long maxAllSlots = Math.round(activeRaw * 0.22);
        long slotWidth = rawSpans.size() * rawSlot > maxAllSlots
                ? Math.max(500L, maxAllSlots / rawSpans.size())
                : rawSlot;

        List<StopSpan> spans = new ArrayList<>(rawSpans.size());
        long realCursor = 0L;
        long virtualCursor = 0L;
        for (int i = 0; i < rawSpans.size(); i++) {
            long start = rawSpans.get(i)[0];
            long end = rawSpans.get(i)[1];
            virtualCursor += Math.max(0L, start - realCursor);
            spans.add(new StopSpan(start, end, rawOffline.get(i), virtualCursor, slotWidth));
            virtualCursor += slotWidth;
            realCursor = end;
        }
        virtualCursor += Math.max(0L, totalDuration - realCursor);
        return new TimelineProjection(spans, totalStopped, totalDuration, Math.max(1L, virtualCursor));
    }

    private static void maybeAddSpan(List<CanDumpAnalyzer.Point> pts, int startIdx, int endIdx,
                                     int offlineCount, int runCount,
                                     List<long[]> outSpans, List<Boolean> outOffline) {
        if (endIdx <= startIdx) return;
        long s = pts.get(startIdx).elapsedMs;
        long e = pts.get(endIdx).elapsedMs;
        if (e - s < MIN_STOP_MS) return;
        long trimS = startIdx == 0 ? s : s + EDGE_KEEP_MS;
        long trimE = endIdx == pts.size() - 1 ? e : e - EDGE_KEEP_MS;
        if (trimE - trimS < 20_000L) return;
        outSpans.add(new long[]{trimS, trimE});
        outOffline.add(runCount > 0 && offlineCount * 2 > runCount);
    }

    boolean hasStops() {
        return !stops.isEmpty();
    }

    boolean isStrictlyInsideStop(long elapsedMs) {
        for (StopSpan s : stops) {
            if (elapsedMs > s.startMs && elapsedMs < s.endMs) return true;
        }
        return false;
    }

    StopSpan stopBetween(long fromMs, long toMs) {
        for (StopSpan s : stops) {
            if (fromMs <= s.startMs && toMs >= s.endMs) return s;
        }
        return null;
    }

    long realToVirtual(long elapsedMs) {
        if (stops.isEmpty()) return elapsedMs;
        long clamped = Math.max(0L, Math.min(realDurationMs, elapsedMs));
        long removed = 0L;
        for (StopSpan s : stops) {
            if (clamped <= s.startMs) {
                return Math.max(0L, clamped - removed);
            }
            if (clamped < s.endMs) {
                double frac = (clamped - s.startMs) / (double) Math.max(1L, s.rawDurationMs);
                return s.virtualStartMs + Math.round(frac * s.virtualWidthMs);
            }
            removed += s.rawDurationMs - s.virtualWidthMs;
        }
        return Math.max(0L, Math.min(virtualDurationMs, clamped - removed));
    }

    long virtualToReal(long virtualMs) {
        if (stops.isEmpty()) return virtualMs;
        long clamped = Math.max(0L, Math.min(virtualDurationMs, virtualMs));
        long added = 0L;
        for (StopSpan s : stops) {
            if (clamped <= s.virtualStartMs) {
                return Math.max(0L, clamped + added);
            }
            if (clamped < s.virtualStartMs + s.virtualWidthMs) {
                double frac = (clamped - s.virtualStartMs) / (double) Math.max(1L, s.virtualWidthMs);
                return s.startMs + Math.round(frac * s.rawDurationMs);
            }
            added += s.rawDurationMs - s.virtualWidthMs;
        }
        return Math.max(0L, Math.min(realDurationMs, clamped + added));
    }
}

/** Shared horizontal time-window viewport for pinch-to-zoom, pan, and reset across charts. */
final class TimeViewport {
    private static final float MAX_ZOOM = 15f;

    private float startFrac = 0f;
    private float endFrac = 1f;
    private final RectF resetRect = new RectF();
    private final RectF resetHitRect = new RectF();
    private final DashPathEffect stopDash = new DashPathEffect(new float[]{6f, 5f}, 0f);
    private final RectF stopPill = new RectF();

    boolean isZoomed() {
        return (endFrac - startFrac) < 0.985f;
    }

    float zoomFactor() {
        return 1f / Math.max(1f / MAX_ZOOM, endFrac - startFrac);
    }

    void reset() {
        startFrac = 0f;
        endFrac = 1f;
        resetRect.setEmpty();
        resetHitRect.setEmpty();
    }

    long startMs(long durationMs) {
        return Math.round(startFrac * Math.max(1L, durationMs));
    }

    long endMs(long durationMs) {
        long d = Math.max(1L, durationMs);
        return Math.max(startMs(d) + 1L, Math.round(endFrac * d));
    }

    float elapsedToX(long elapsedMs, long durationMs, float left, float right) {
        long d = Math.max(1L, durationMs);
        long s = startMs(d);
        long span = Math.max(1L, endMs(d) - s);
        return left + (right - left) * (float) ((elapsedMs - s) / (double) span);
    }

    boolean inWindow(long elapsedMs, long durationMs) {
        long d = Math.max(1L, durationMs);
        return elapsedMs >= startMs(d) && elapsedMs <= endMs(d);
    }

    void ensureVisible(long elapsedMs, long durationMs) {
        if (!isZoomed()) return;
        long d = Math.max(1L, durationMs);
        float frac = Math.max(0f, Math.min(1f, (float) elapsedMs / d));
        float span = endFrac - startFrac;
        if (frac < startFrac) {
            startFrac = Math.max(0f, frac - span * 0.1f);
            endFrac = startFrac + span;
        } else if (frac > endFrac) {
            endFrac = Math.min(1f, frac + span * 0.1f);
            startFrac = endFrac - span;
        }
    }

    void zoomAroundPixel(float scaleFactor, float prevFocusX, float currFocusX, float left, float right) {
        float width = Math.max(1f, right - left);
        float oldSpan = Math.max(1f / MAX_ZOOM, endFrac - startFrac);
        float clampedScale = Math.max(0.25f, Math.min(4f, scaleFactor));
        float newSpan = Math.max(1f / MAX_ZOOM, Math.min(1f, oldSpan / clampedScale));
        float uPrev = Math.max(0f, Math.min(1f, (prevFocusX - left) / width));
        float uCurr = Math.max(0f, Math.min(1f, (currFocusX - left) / width));
        float anchor = startFrac + oldSpan * uPrev;
        float newStart = Math.max(0f, Math.min(1f - newSpan, anchor - newSpan * uCurr));
        startFrac = newStart;
        endFrac = newStart + newSpan;
        if (!isZoomed()) reset();
    }

    void panByPixels(float dx, float left, float right) {
        float width = Math.max(1f, right - left);
        float span = endFrac - startFrac;
        float deltaFrac = -(dx / width) * span;
        float newStart = Math.max(0f, Math.min(1f - span, startFrac + deltaFrac));
        startFrac = newStart;
        endFrac = newStart + span;
    }

    void toggleDoubleTapZoom(float tapX, float left, float right) {
        if (isZoomed()) {
            reset();
            return;
        }
        float width = Math.max(1f, right - left);
        float u = Math.max(0f, Math.min(1f, (tapX - left) / width));
        float newSpan = 1f / 3.5f;
        float newStart = Math.max(0f, Math.min(1f - newSpan, u - newSpan * u));
        startFrac = newStart;
        endFrac = newStart + newSpan;
    }

    boolean hitResetBadge(float x, float y) {
        return isZoomed() && resetHitRect.contains(x, y);
    }

    int nearestIndexAtPixel(CanDumpAnalyzer.Session session, TimelineProjection proj, boolean hideStops,
                              float x, float left, float right) {
        if (session == null || session.points.isEmpty()) return 0;
        boolean collapse = hideStops && proj != null && proj.hasStops();
        long d = collapse ? proj.virtualDurationMs : Math.max(1L, session.durationMs());
        long s = startMs(d);
        long e = endMs(d);
        float fraction = Math.max(0f, Math.min(1f, (x - left) / Math.max(1f, right - left)));
        long wantedVirtual = s + Math.round(fraction * (e - s));
        long wantedReal = collapse ? proj.virtualToReal(wantedVirtual) : wantedVirtual;
        return nearestIndexForTime(session, wantedReal);
    }

    int nearestIndexAtPixel(CanDumpAnalyzer.Session session, float x, float left, float right) {
        return nearestIndexAtPixel(session, TimelineProjection.EMPTY, false, x, left, right);
    }

    static int nearestIndexForTime(CanDumpAnalyzer.Session session, long wantedMs) {
        if (session == null || session.points.isEmpty()) return 0;
        int best = 0;
        long distance = Long.MAX_VALUE;
        for (int i = 0; i < session.points.size(); i++) {
            long candidate = Math.abs(session.points.get(i).elapsedMs - wantedMs);
            if (candidate < distance) {
                distance = candidate;
                best = i;
            } else if (session.points.get(i).elapsedMs > wantedMs) {
                break;
            }
        }
        return best;
    }

    void drawStopMarkers(Canvas canvas, Paint paint, TimelineProjection proj, boolean hideStops,
                         float left, float top, float right, float bottom, float dp1, float textSizeSp) {
        if (proj == null || !proj.hasStops()) return;
        long d = hideStops ? proj.virtualDurationMs : proj.realDurationMs;
        float lastLabelEnd = -999f;
        for (TimelineProjection.StopSpan s : proj.stops) {
            float x0 = elapsedToX(hideStops ? s.virtualStartMs : s.startMs, d, left, right);
            float x1 = elapsedToX(hideStops ? s.virtualStartMs + s.virtualWidthMs : s.endMs, d, left, right);
            if (x1 < left || x0 > right) continue;
            if (hideStops) {
                float cx = (x0 + x1) * 0.5f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Ui.alpha(Ui.SURFACE_HIGH, 0xA8));
                canvas.drawRect(Math.max(left, x0), top, Math.min(right, x1), bottom, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp1 * 1.1f);
                paint.setColor(Ui.alpha(Ui.MUTED, 0x99));
                paint.setPathEffect(stopDash);
                canvas.drawLine(cx, top, cx, bottom, paint);
                paint.setPathEffect(null);
                paint.setStyle(Paint.Style.FILL);
                String lbl = s.label();
                paint.setTextSize(textSizeSp);
                paint.setFontFeatureSettings("tnum");
                float tw = paint.measureText(lbl);
                float pillL = cx - tw * 0.5f - dp1 * 4f;
                float pillR = cx + tw * 0.5f + dp1 * 4f;
                if (pillL >= left + dp1 * 2f && pillR <= right - dp1 * 2f && pillL > lastLabelEnd + dp1 * 6f) {
                    stopPill.set(pillL, top + dp1 * 4f, pillR, top + dp1 * 18f);
                    paint.setColor(Ui.alpha(Ui.SURFACE, 0xE8));
                    canvas.drawRoundRect(stopPill, dp1 * 4f, dp1 * 4f, paint);
                    paint.setColor(Ui.alpha(Ui.MUTED, 0xDD));
                    paint.setTextAlign(Paint.Align.CENTER);
                    Paint.FontMetrics fm = paint.getFontMetrics();
                    canvas.drawText(lbl, cx, stopPill.centerY() - (fm.ascent + fm.descent) * 0.5f, paint);
                    paint.setTextAlign(Paint.Align.LEFT);
                    lastLabelEnd = pillR;
                }
                paint.setFontFeatureSettings(null);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Ui.alpha(Ui.MUTED, s.mcuOffline ? 0x20 : 0x16));
                canvas.drawRect(Math.max(left, x0), top, Math.min(right, x1), bottom, paint);
                if (x1 - x0 >= dp1 * 34f) {
                    float cx = (Math.max(left, x0) + Math.min(right, x1)) * 0.5f;
                    String lbl = s.label();
                    paint.setTextSize(textSizeSp);
                    paint.setFontFeatureSettings("tnum");
                    float tw = paint.measureText(lbl);
                    if (tw + dp1 * 8f <= Math.min(right, x1) - Math.max(left, x0)
                            && cx - tw * 0.5f > lastLabelEnd + dp1 * 6f) {
                        paint.setColor(Ui.alpha(Ui.MUTED, 0xB8));
                        paint.setTextAlign(Paint.Align.CENTER);
                        canvas.drawText(lbl, cx, top + dp1 * 13f, paint);
                        paint.setTextAlign(Paint.Align.LEFT);
                        lastLabelEnd = cx + tw * 0.5f;
                    }
                    paint.setFontFeatureSettings(null);
                }
            }
        }
    }

    void drawTimeAxis(Canvas canvas, Paint paint, CanDumpAnalyzer.Session session,
                      TimelineProjection proj, boolean hideStops,
                      float left, float right, float y, float textSizeSp) {
        boolean collapse = hideStops && proj != null && proj.hasStops();
        long d = collapse ? proj.virtualDurationMs : Math.max(1L, session.durationMs());
        long vs = startMs(d);
        long ve = endMs(d);
        long sReal = collapse ? proj.virtualToReal(vs) : vs;
        long mReal = collapse ? proj.virtualToReal((vs + ve) / 2L) : (vs + ve) / 2L;
        long eReal = collapse ? proj.virtualToReal(ve) : ve;
        boolean shortIst = CanSessionTimelineView.isWallClock(session) && (eReal - sReal) > 30L * 60_000L;

        paint.setColor(Ui.MUTED);
        paint.setTextSize(textSizeSp);
        paint.setFontFeatureSettings("tnum");
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(CanSessionTimelineView.formatAxisTime(session, sReal, shortIst), left, y, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(CanSessionTimelineView.formatAxisTime(session, mReal, shortIst), (left + right) / 2f, y, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(CanSessionTimelineView.formatAxisTime(session, eReal, shortIst), right, y, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setFontFeatureSettings(null);
    }

    void drawTimeAxis(Canvas canvas, Paint paint, float left, float right, float y, long durationMs, float textSizeSp) {
        long s = startMs(durationMs);
        long e = endMs(durationMs);
        paint.setColor(Ui.MUTED);
        paint.setTextSize(textSizeSp);
        paint.setFontFeatureSettings("tnum");
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(CanSessionTimelineView.formatDuration(s), left, y, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(CanSessionTimelineView.formatDuration((s + e) / 2L), (left + right) / 2f, y, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(CanSessionTimelineView.formatDuration(e), right, y, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setFontFeatureSettings(null);
    }

    void drawZoomBadge(Canvas canvas, Paint paint, float right, float top, float dp1, float textSizeSp) {
        if (!isZoomed()) {
            resetRect.setEmpty();
            resetHitRect.setEmpty();
            return;
        }
        String label = String.format(Locale.ROOT, "%.1f× · Reset", zoomFactor());
        paint.setTextSize(textSizeSp);
        paint.setFakeBoldText(true);
        paint.setFontFeatureSettings("tnum");
        float textW = paint.measureText(label);
        float padH = dp1 * 8f;
        float boxH = dp1 * 21f;
        float boxR = right - dp1 * 4f;
        float boxL = boxR - textW - padH * 2f;
        float boxT = top + dp1 * 5f;
        float boxB = boxT + boxH;
        resetRect.set(boxL, boxT, boxR, boxB);
        resetHitRect.set(boxL - dp1 * 8f, boxT - dp1 * 8f, boxR + dp1 * 6f, boxB + dp1 * 8f);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.alpha(Ui.SURFACE, 0xE6));
        canvas.drawRoundRect(resetRect, dp1 * 7f, dp1 * 7f, paint);
        paint.setColor(Ui.alpha(Ui.PRIMARY, 0x28));
        canvas.drawRoundRect(resetRect, dp1 * 7f, dp1 * 7f, paint);

        paint.setColor(Ui.PRIMARY);
        paint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float textY = resetRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(label, resetRect.centerX(), textY, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setFontFeatureSettings(null);
        paint.setFakeBoldText(false);
    }
}

/** Shared pinch-to-zoom, zoomed pan, double-tap toggle, and single-finger scrub touch handler. */
final class TimeChartTouchHandler {
    interface Callback {
        float plotLeft();
        float plotRight();
        CanDumpAnalyzer.Session session();
        default boolean allowZoom() { return true; }
        default int nearestIndexAtPixel(float x) { return -1; }
        void onSelectIndex(int index);
    }

    private final View host;
    private final TimeViewport viewport;
    private final Callback cb;
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector doubleTapDetector;
    private final int touchSlop;
    private float downX;
    private float downY;
    private float lastX;
    private float lastScaleFocusX;
    private boolean dragging;
    private boolean wasMultiTouch;
    private boolean handledDoubleTap;

    TimeChartTouchHandler(View host, TimeViewport viewport, Callback cb) {
        this.host = host;
        this.viewport = viewport;
        this.cb = cb;
        this.touchSlop = ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
        this.scaleDetector = new ScaleGestureDetector(host.getContext(),
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                        lastScaleFocusX = detector.getFocusX();
                        wasMultiTouch = true;
                        if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }

                    @Override public boolean onScale(ScaleGestureDetector detector) {
                        float focusX = detector.getFocusX();
                        viewport.zoomAroundPixel(detector.getScaleFactor(), lastScaleFocusX, focusX,
                                cb.plotLeft(), cb.plotRight());
                        lastScaleFocusX = focusX;
                        host.invalidate();
                        return true;
                    }
                });
        this.doubleTapDetector = new GestureDetector(host.getContext(),
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDoubleTap(MotionEvent e) {
                        handledDoubleTap = true;
                        viewport.toggleDoubleTapZoom(e.getX(), cb.plotLeft(), cb.plotRight());
                        Ui.haptic(host);
                        host.invalidate();
                        return true;
                    }
                });
    }

    boolean onTouchEvent(MotionEvent event) {
        CanDumpAnalyzer.Session session = cb.session();
        if (session == null || session.points.isEmpty()) return false;

        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            lastX = downX;
            dragging = false;
            wasMultiTouch = false;
            handledDoubleTap = false;
        }

        if (cb.allowZoom()) {
            scaleDetector.onTouchEvent(event);
            doubleTapDetector.onTouchEvent(event);
        }

        if (cb.allowZoom() && (event.getPointerCount() > 1 || scaleDetector.isInProgress())) {
            wasMultiTouch = true;
            dragging = false;
            if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(true);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                wasMultiTouch = false;
                if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(false);
            }
            return true;
        }

        if (action == MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (wasMultiTouch) return true;
            float x = event.getX();
            float dx = Math.abs(x - downX);
            float dy = Math.abs(event.getY() - downY);
            if (!dragging && dx > touchSlop && dx > dy) {
                dragging = true;
                if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (dragging) {
                if (cb.allowZoom() && viewport.isZoomed()) {
                    viewport.panByPixels(x - lastX, cb.plotLeft(), cb.plotRight());
                    host.invalidate();
                } else {
                    int best = cb.nearestIndexAtPixel(x);
                    if (best < 0) best = viewport.nearestIndexAtPixel(session, x, cb.plotLeft(), cb.plotRight());
                    cb.onSelectIndex(best);
                }
                lastX = x;
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            if (!wasMultiTouch && !handledDoubleTap && !dragging && Math.abs(event.getX() - downX) <= touchSlop) {
                if (cb.allowZoom() && viewport.hitResetBadge(event.getX(), event.getY())) {
                    viewport.reset();
                    Ui.haptic(host);
                    host.invalidate();
                } else {
                    int best = cb.nearestIndexAtPixel(event.getX());
                    if (best < 0) best = viewport.nearestIndexAtPixel(session, event.getX(), cb.plotLeft(), cb.plotRight());
                    cb.onSelectIndex(best);
                }
            }
            if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(false);
            dragging = false;
            wasMultiTouch = false;
            handledDoubleTap = false;
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(false);
            dragging = false;
            wasMultiTouch = false;
            handledDoubleTap = false;
            return true;
        }
        return false;
    }
}

/** Compact 14S replay grid synchronized to the selected timeline point. */
final class CanCellReplayView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tile = new RectF();
    private CanDumpAnalyzer.Point point;

    CanCellReplayView(Context context) {
        super(context);
        paint.setTypeface(Ui.uiRegular(context));
        setMinimumHeight(Ui.dp(context, 196));
        setContentDescription("Fourteen cell voltage replay");
    }

    void setPoint(CanDumpAnalyzer.Point point) {
        this.point = point;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (point == null || point.cells == null) return;
        double mean = mean(point.cells);
        double min = min(point.cells);
        double max = max(point.cells);
        double spreadMv = finite(min) && finite(max) ? (max - min) * 1000.0 : Double.NaN;
        float gap = dp(4);
        float rowGap = dp(6);
        float left = dp(2);
        float top = dp(4);
        float width = (getWidth() - left * 2 - gap * 6) / 7f;
        float height = dp(64);

        for (int i = 0; i < 14; i++) {
            int row = i / 7;
            int column = i % 7;
            float x = left + column * (width + gap);
            float y = top + row * (height + rowGap);
            tile.set(x, y, x + width, y + height);
            double value = point.cells[i];
            int color = Ui.MUTED;
            if (finite(value)) {
                if (finite(min) && finite(max) && max > min && Math.abs(value - min) < 0.00001) {
                    color = spreadMv > 50 ? Ui.ERROR : Ui.PRIMARY;
                } else if (finite(min) && finite(max) && max > min && Math.abs(value - max) < 0.00001) {
                    color = Ui.WARNING;
                } else if (finite(mean) && mean - value >= 0.030) {
                    color = Ui.ERROR;
                } else if (finite(mean) && value - mean >= 0.030) {
                    color = Ui.WARNING;
                } else {
                    color = Ui.TEXT;
                }
            }
            paint.setColor(Ui.SURFACE_HIGH);
            canvas.drawRoundRect(tile, dp(10), dp(10), paint);
            paint.setColor(Ui.MUTED);
            paint.setTextSize(sp(9.5f));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(String.format(Locale.ROOT, "C%02d", i + 1), tile.centerX(), y + dp(21), paint);
            paint.setColor(color);
            paint.setTypeface(Ui.uiSemiBold(getContext()));
            paint.setFontFeatureSettings("tnum");
            paint.setTextSize(sp(11.5f));
            canvas.drawText(finite(value) ? String.format(Locale.ROOT, "%.3f", value) : "-",
                    tile.centerX(), y + dp(45), paint);
            paint.setFontFeatureSettings(null);
            paint.setTypeface(Ui.uiRegular(getContext()));
        }

        // Clean 4-column balanced summary strip directly under the 14 tiles
        float summaryTop = top + 2 * height + rowGap + dp(10);
        if (!finite(mean)) {
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(sp(10.5f));
            paint.setColor(Ui.MUTED);
            canvas.drawText("Cell voltage data unavailable at this point", getWidth() / 2f, summaryTop + dp(20), paint);
            paint.setTextAlign(Paint.Align.LEFT);
            return;
        }

        String[] labels = {"MEAN", "MIN", "MAX", "SPREAD"};
        String[] vals = {
                String.format(Locale.ROOT, "%.3f V", mean),
                String.format(Locale.ROOT, "%.3f V", min),
                String.format(Locale.ROOT, "%.3f V", max),
                String.format(Locale.ROOT, "%.0f mV", spreadMv)
        };
        int[] colors = {
                Ui.TEXT,
                spreadMv > 50 ? Ui.ERROR : Ui.PRIMARY,
                Ui.WARNING,
                spreadMv > 50 ? Ui.ERROR : spreadMv > 30 ? Ui.WARNING : Ui.POSITIVE
        };

        float colW = (getWidth() - left * 2 - gap * 3) / 4f;
        for (int i = 0; i < 4; i++) {
            float cx = left + i * (colW + gap);
            tile.set(cx, summaryTop, cx + colW, summaryTop + dp(42));
            paint.setColor(Ui.SURFACE_HIGH);
            canvas.drawRoundRect(tile, dp(10), dp(10), paint);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(sp(9.5f));
            paint.setColor(Ui.MUTED);
            canvas.drawText(labels[i], tile.centerX(), summaryTop + dp(15.5f), paint);
            paint.setTextSize(sp(12f));
            paint.setTypeface(Ui.uiSemiBold(getContext()));
            paint.setFontFeatureSettings("tnum");
            paint.setColor(colors[i]);
            canvas.drawText(vals[i], tile.centerX(), summaryTop + dp(32.5f), paint);
            paint.setFontFeatureSettings(null);
            paint.setTypeface(Ui.uiRegular(getContext()));
        }
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private static double mean(double[] values) {
        double sum = 0;
        int count = 0;
        for (double value : values) {
            if (finite(value) && value > 1.5 && value < 5.0) {
                sum += value;
                count++;
            }
        }
        return count == 0 ? Double.NaN : sum / count;
    }

    private static double min(double[] values) {
        double result = Double.NaN;
        for (double value : values) if (finite(value) && (!finite(result) || value < result)) result = value;
        return result;
    }

    private static double max(double[] values) {
        double result = Double.NaN;
        for (double value : values) if (finite(value) && (!finite(result) || value > result)) result = value;
        return result;
    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return Ui.typeSize(value) * getResources().getDisplayMetrics().scaledDensity;
    }
}

/** Energy-flow and speed-distribution visual summary for one session. */
final class CanSessionBreakdownView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private CanDumpAnalyzer.Session session;

    CanSessionBreakdownView(Context context) {
        super(context);
        paint.setTypeface(Ui.uiRegular(context));
        setMinimumHeight(Ui.dp(context, 236));
        setContentDescription("Session efficiency and speed distribution");
    }

    void setSession(CanDumpAnalyzer.Session session) {
        this.session = session;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (session == null) return;
        float left = dp(4);
        float right = getWidth() - dp(4);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(sp(11));
        paint.setTypeface(Ui.uiSemiBold(getContext()));
        paint.setColor(Ui.TEXT);
        canvas.drawText("Energy flow", left, dp(16), paint);
        paint.setTypeface(Ui.uiRegular(getContext()));

        double gross = Math.max(0.0, session.energyUsedWh);
        double regen = Math.max(0.0, session.regenWh);
        double net = session.netEnergyWh();
        float fullWidth = right - left - dp(100);
        drawEnergyBar(canvas, "Gross", gross, gross, Ui.WARNING, left, dp(29), fullWidth);
        drawEnergyBar(canvas, "Regen", regen, gross, Ui.POSITIVE, left, dp(55), fullWidth);
        drawEnergyBar(canvas, "Net", net, gross, Ui.PRIMARY, left, dp(81), fullWidth);

        paint.setTextSize(sp(11));
        paint.setTypeface(Ui.uiSemiBold(getContext()));
        paint.setColor(Ui.TEXT);
        canvas.drawText("Time by speed (km/h)", left, dp(124), paint);
        paint.setTypeface(Ui.uiRegular(getContext()));

        String[] labels = {"0-10", "10-25", "25-40", "40-55", "55+"};
        long maximum = 1L;
        for (long value : session.speedBucketMs) maximum = Math.max(maximum, value);
        float gap = dp(7);
        float columnWidth = (right - left - gap * 4) / 5f;
        float chartTop = dp(146);
        float chartBottom = dp(200);
        for (int i = 0; i < labels.length; i++) {
            float x = left + i * (columnWidth + gap);
            long ms = session.speedBucketMs[i];
            float height = ms <= 0 ? dp(2) : Math.max(dp(3), (chartBottom - chartTop) * ms / maximum);
            bar.set(x, chartBottom - height, x + columnWidth, chartBottom);
            paint.setColor(ms <= 0 ? Ui.SURFACE_HIGH : (i >= 3 ? Ui.WARNING : Ui.PRIMARY));
            canvas.drawRoundRect(bar, dp(5), dp(5), paint);

            // Duration label cleanly centered above each column
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFontFeatureSettings("tnum");
            paint.setTextSize(sp(8.5f));
            paint.setColor(ms > 0 ? Ui.TEXT : Ui.MUTED);
            long sec = ms / 1000L;
            String dur = String.format(Locale.ROOT, "%d:%02d", sec / 60L, sec % 60L);
            canvas.drawText(dur, x + columnWidth / 2f, chartBottom - height - dp(4), paint);

            paint.setTextSize(sp(9));
            paint.setColor(Ui.MUTED);
            canvas.drawText(labels[i], x + columnWidth / 2f, dp(215), paint);
            paint.setFontFeatureSettings(null);
        }
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawEnergyBar(Canvas canvas, String label, double value, double maximum,
                               int color, float left, float y, float fullWidth) {
        paint.setTextSize(sp(9.5f));
        paint.setColor(Ui.MUTED);
        canvas.drawText(label, left, y + dp(11), paint);
        float start = left + dp(44);
        bar.set(start, y, start + fullWidth, y + dp(13));
        paint.setColor(Ui.SURFACE_HIGH);
        canvas.drawRoundRect(bar, dp(6), dp(6), paint);
        float width = maximum <= 0.0 ? 0f : (float) Math.min(1.0, value / maximum) * fullWidth;
        if (width > dp(2)) {
            bar.set(start, y, start + width, y + dp(13));
            paint.setColor(color);
            canvas.drawRoundRect(bar, dp(6), dp(6), paint);
        }
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setFontFeatureSettings("tnum");
        paint.setColor(color);
        canvas.drawText(String.format(Locale.ROOT, "%.0f Wh", value), getWidth() - dp(4), y + dp(11), paint);
        paint.setFontFeatureSettings(null);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return Ui.typeSize(value) * getResources().getDisplayMetrics().scaledDensity;
    }
}

/** Tactile timeline scrubber with stop bands, fault pins, expanding thumb, and IST drag bubble. */
final class TimelineScrubberView extends View {
    interface Listener {
        void onScrub(float fraction);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF fillRect = new RectF();
    private final RectF stopRect = new RectF();
    private final RectF bubbleRect = new RectF();
    private final Path pointerPath = new Path();
    private final int touchSlop;

    private CanDumpAnalyzer.Session session;
    private TimelineProjection projection = TimelineProjection.EMPTY;
    private boolean hideStops;
    private float fraction = 1f;
    private long selectedElapsedMs = -1L;
    private boolean dragging;
    private float dragScale = 0f;
    private ValueAnimator dragAnim;
    private int lastFaultHaptic = -1;
    private int sidePadPx;
    private Listener listener;

    TimelineScrubberView(Context context) {
        super(context);
        paint.setTypeface(Ui.uiRegular(context));
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.sidePadPx = Ui.dp(context, 10);
        setMinimumHeight(Ui.dp(context, 58));
        setFocusable(true);
        setContentDescription("Session timeline scrubber");
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void setSession(CanDumpAnalyzer.Session session, TimelineProjection projection, boolean hideStops) {
        this.session = session;
        this.projection = projection == null ? TimelineProjection.EMPTY : projection;
        this.hideStops = hideStops;
        this.selectedElapsedMs = -1L;
        this.lastFaultHaptic = -1;
        invalidate();
    }

    void setHideStops(boolean hideStops) {
        if (this.hideStops == hideStops) return;
        this.hideStops = hideStops;
        invalidate();
    }

    void setFraction(float fraction) {
        float clamped = Math.max(0f, Math.min(1f, fraction));
        if (Math.abs(this.fraction - clamped) < 0.0005f) return;
        this.fraction = clamped;
        invalidate();
    }

    void setSelectedElapsedMs(long elapsedMs) {
        this.selectedElapsedMs = elapsedMs;
        if (dragScale > 0.05f) invalidate();
    }

    void setSidePaddingPx(int px) {
        this.sidePadPx = Math.max(Ui.dp(getContext(), 8), px);
        invalidate();
    }

    private float trackLeft() {
        return Math.max(dp(10), sidePadPx);
    }

    private float trackRight() {
        return getWidth() - Math.max(dp(10), sidePadPx);
    }

    private void animateDrag(boolean active) {
        if (dragAnim != null) dragAnim.cancel();
        dragAnim = ValueAnimator.ofFloat(dragScale, active ? 1f : 0f);
        dragAnim.setDuration(active ? 110L : 170L);
        dragAnim.setInterpolator(new DecelerateInterpolator());
        dragAnim.addUpdateListener(a -> {
            dragScale = (float) a.getAnimatedValue();
            invalidate();
        });
        dragAnim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = trackLeft();
        float right = trackRight();
        if (right <= left + dp(12)) return;
        float trackY = getHeight() - dp(15);
        float trackH = dp(4.5f) + dp(1.5f) * dragScale;
        float halfH = trackH * 0.5f;
        float width = right - left;

        // Base track
        trackRect.set(left, trackY - halfH, right, trackY + halfH);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.SURFACE_HIGH);
        canvas.drawRoundRect(trackRect, halfH, halfH, paint);

        // Stop bands (Full) or compact break notches (Active)
        boolean collapse = hideStops && projection != null && projection.hasStops();
        if (projection != null && projection.hasStops()) {
            long denom = collapse ? projection.virtualDurationMs : projection.realDurationMs;
            for (TimelineProjection.StopSpan s : projection.stops) {
                float u0 = (collapse ? s.virtualStartMs : s.startMs) / (float) Math.max(1L, denom);
                float u1 = (collapse ? s.virtualStartMs + s.virtualWidthMs : s.endMs) / (float) Math.max(1L, denom);
                float sx0 = left + Math.max(0f, Math.min(1f, u0)) * width;
                float sx1 = left + Math.max(0f, Math.min(1f, u1)) * width;
                if (collapse) {
                    float cx = (sx0 + sx1) * 0.5f;
                    paint.setColor(Ui.alpha(Ui.MUTED, 0xA8));
                    stopRect.set(cx - dp(1f), trackY - halfH - dp(2.5f), cx + dp(1f), trackY + halfH + dp(2.5f));
                    canvas.drawRoundRect(stopRect, dp(1f), dp(1f), paint);
                } else {
                    paint.setColor(Ui.alpha(Ui.MUTED, s.mcuOffline ? 0x55 : 0x38));
                    stopRect.set(sx0, trackY - halfH, Math.max(sx0 + dp(2f), sx1), trackY + halfH);
                    canvas.drawRect(stopRect, paint);
                }
            }
        }

        // Active fill
        float thumbX = left + fraction * width;
        fillRect.set(left, trackY - halfH, Math.max(left, thumbX), trackY + halfH);
        paint.setColor(Ui.PRIMARY);
        canvas.drawRoundRect(fillRect, halfH, halfH, paint);

        // Fault markers pinned cleanly above the track
        if (session != null && !session.faultEvents.isEmpty()) {
            long denom = collapse ? projection.virtualDurationMs : Math.max(1L, session.durationMs());
            for (CanDumpAnalyzer.FaultEvent fe : session.faultEvents) {
                long mapped = collapse ? projection.realToVirtual(fe.firstElapsedMs) : fe.firstElapsedMs;
                float fx = left + Math.max(0f, Math.min(1f, mapped / (float) Math.max(1L, denom))) * width;
                int fColor = fe.critical() ? Ui.ERROR : fe.warning() ? Ui.WARNING : Ui.PRIMARY;
                paint.setColor(Ui.SURFACE);
                canvas.drawCircle(fx, trackY - halfH - dp(4.5f), dp(3.4f), paint);
                paint.setColor(fColor);
                canvas.drawCircle(fx, trackY - halfH - dp(4.5f), dp(2.3f), paint);
            }
        }

        // Thumb halo + ring + core
        if (dragScale > 0.01f) {
            paint.setColor(Ui.alpha(Ui.PRIMARY, Math.round(0x2E * dragScale)));
            canvas.drawCircle(thumbX, trackY, dp(11.5f) + dp(3f) * dragScale, paint);
        }
        float outerR = dp(8.5f) + dp(2.2f) * dragScale;
        float innerR = dp(6.0f) + dp(1.8f) * dragScale;
        paint.setColor(Ui.SURFACE);
        canvas.drawCircle(thumbX, trackY, outerR, paint);
        paint.setColor(Ui.PRIMARY);
        canvas.drawCircle(thumbX, trackY, innerR, paint);

        // Floating IST time pill while scrubbing (synced to exact snapped sample timestamp)
        if (dragScale > 0.05f && session != null && session.durationMs() > 0L) {
            long realMs = selectedElapsedMs >= 0L ? selectedElapsedMs
                    : (collapse
                        ? projection.virtualToReal(Math.round(fraction * projection.virtualDurationMs))
                        : Math.round(fraction * session.durationMs()));
            String label = CanSessionTimelineView.isWallClock(session)
                    ? CanSessionTimelineView.formatClockIst(session.firstTimestampMs + realMs)
                            + " · " + CanSessionTimelineView.formatDuration(realMs)
                    : CanSessionTimelineView.formatDuration(realMs);
            paint.setTextSize(sp(10f));
            paint.setTypeface(Ui.uiSemiBold(getContext()));
            paint.setFontFeatureSettings("tnum");
            float tw = paint.measureText(label);
            float pillW = tw + dp(14f);
            float pillH = dp(19f);
            float cx = Math.max(left + pillW * 0.5f, Math.min(right - pillW * 0.5f, thumbX));
            float pillB = trackY - outerR - dp(4.5f);
            float pillT = Math.max(dp(2f), pillB - pillH);
            pillB = pillT + pillH;
            bubbleRect.set(cx - pillW * 0.5f, pillT, cx + pillW * 0.5f, pillB);

            int alpha = Math.round(0xF0 * dragScale);
            paint.setColor(Ui.alpha(Ui.TEXT, alpha));
            canvas.drawRoundRect(bubbleRect, dp(7f), dp(7f), paint);

            // Subtle pointer nub aimed at thumbX
            float tipX = Math.max(bubbleRect.left + dp(7f), Math.min(bubbleRect.right - dp(7f), thumbX));
            pointerPath.reset();
            pointerPath.moveTo(tipX - dp(4f), pillB - dp(0.5f));
            pointerPath.lineTo(tipX + dp(4f), pillB - dp(0.5f));
            pointerPath.lineTo(tipX, pillB + dp(3.5f));
            pointerPath.close();
            canvas.drawPath(pointerPath, paint);

            paint.setColor(Ui.alpha(Ui.SURFACE, alpha));
            paint.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = paint.getFontMetrics();
            canvas.drawText(label, cx, bubbleRect.centerY() - (fm.ascent + fm.descent) * 0.5f, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setFontFeatureSettings(null);
            paint.setTypeface(Ui.uiRegular(getContext()));
        }
    }

    private void updateFromX(float x) {
        float left = trackLeft();
        float width = Math.max(1f, trackRight() - left);
        float next = Math.max(0f, Math.min(1f, (x - left) / width));
        boolean crossedFault = false;
        if (session != null && !session.faultEvents.isEmpty()) {
            boolean collapse = hideStops && projection != null && projection.hasStops();
            long denom = collapse ? projection.virtualDurationMs : Math.max(1L, session.durationMs());
            int nearest = -1;
            for (int i = 0; i < session.faultEvents.size(); i++) {
                long mapped = collapse
                        ? projection.realToVirtual(session.faultEvents.get(i).firstElapsedMs)
                        : session.faultEvents.get(i).firstElapsedMs;
                float ff = mapped / (float) Math.max(1L, denom);
                if (Math.abs(next - ff) < 0.014f) {
                    nearest = i;
                    break;
                }
            }
            if (nearest >= 0 && nearest != lastFaultHaptic) {
                lastFaultHaptic = nearest;
                crossedFault = true;
            } else if (nearest < 0) {
                lastFaultHaptic = -1;
            }
        }
        if ((fraction > 0.002f && next <= 0.002f) || (fraction < 0.998f && next >= 0.998f) || crossedFault) {
            Ui.haptic(this);
        }
        fraction = next;
        invalidate();
        if (listener != null) listener.onScrub(fraction);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (session == null || session.points.size() < 2) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            dragging = true;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            animateDrag(true);
            updateFromX(event.getX());
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (!dragging) return false;
            updateFromX(event.getX());
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (dragging) {
                dragging = false;
                animateDrag(false);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return Ui.typeSize(value) * getResources().getDisplayMetrics().scaledDensity;
    }
}
