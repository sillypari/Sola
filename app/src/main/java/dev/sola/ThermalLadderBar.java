/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 */

package dev.sola;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Flat Axiom segmented thermal ladder bar showing live temperature relative to
 * nominal / warn / chill / park thresholds.
 */
public final class ThermalLadderBar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private double currentC = Double.NaN;
    private double warnC = Double.NaN;
    private double chillC = Double.NaN;
    private double parkC = Double.NaN;

    public ThermalLadderBar(Context context) {
        super(context);
    }

    public void setValues(double currentC, double warnC, double chillC, double parkC) {
        this.currentC = currentC;
        this.warnC = warnC;
        this.chillC = chillC;
        this.parkC = parkC;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int h = Ui.dp(getContext(), 12);
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 120), widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float barH = Ui.dp(getContext(), 5);
        float top = (h - barH) * 0.5f;
        float r = barH * 0.5f;

        paint.setStyle(Paint.Style.FILL);
        if (Double.isNaN(warnC) || Double.isNaN(parkC) || parkC <= warnC) {
            paint.setColor(Ui.SURFACE_HIGH);
            rect.set(0, top, w, top + barH);
            canvas.drawRoundRect(rect, r, r, paint);
            return;
        }

        double maxScale = parkC + 15.0;
        double minScale = 20.0;
        double span = Math.max(1.0, maxScale - minScale);
        float xWarn = (float) ((warnC - minScale) / span) * w;
        float xChill = !Double.isNaN(chillC) ? (float) ((chillC - minScale) / span) * w : (xWarn + (float) ((parkC - minScale) / span) * w) * 0.5f;
        float xPark = (float) ((parkC - minScale) / span) * w;

        // Track background
        paint.setColor(Ui.alpha(Ui.PRIMARY, 0x26));
        rect.set(0, top, Math.max(0, xWarn), top + barH);
        canvas.drawRect(rect, paint);

        paint.setColor(Ui.alpha(Ui.WARNING, 0x45));
        rect.set(xWarn, top, Math.max(xWarn, xChill), top + barH);
        canvas.drawRect(rect, paint);

        paint.setColor(Ui.alpha(Ui.WARNING, 0x80));
        rect.set(xChill, top, Math.max(xChill, xPark), top + barH);
        canvas.drawRect(rect, paint);

        paint.setColor(Ui.alpha(Ui.ERROR, 0xAA));
        rect.set(xPark, top, w, top + barH);
        canvas.drawRect(rect, paint);

        if (!Double.isNaN(currentC)) {
            float frac = (float) Math.max(0.0, Math.min(1.0, (currentC - minScale) / span));
            float cx = frac * w;
            int markerColor = currentC >= parkC ? Ui.ERROR
                    : (!Double.isNaN(chillC) && currentC >= chillC) ? Ui.ERROR
                    : currentC >= warnC ? Ui.WARNING
                    : Ui.PRIMARY;
            paint.setColor(markerColor);
            float mw = 2.5f * getResources().getDisplayMetrics().density;
            rect.set(Math.max(0, cx - mw * 0.5f), 0, Math.min(w, cx + mw * 0.5f), h);
            canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, paint);
        }
    }
}
