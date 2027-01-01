/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 */

package dev.sola;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.Locale;

/**
 * Clean Axiom magnetic heading dial driven by scooter magnetometer X/Y.
 */
public final class CompassDialView extends View {
    // Calibrated against upright phone compass on scooter screen:
    // phone read 324° NW while raw atan2(cy, cx) read 96° E -> +228° (-132°) offset.
    private static final float CALIBRATION_OFFSET_DEG = 228f;

    public interface OnHeadingListener {
        void onHeadingChanged(String formattedHeading);
    }

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lubberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path lubberPath = new Path();

    private boolean hasData;
    private float smoothHeadingDeg;
    private OnHeadingListener listener;

    public CompassDialView(Context context) {
        super(context);
        fillPaint.setStyle(Paint.Style.FILL);
        tickPaint.setStyle(Paint.Style.STROKE);
        lubberPaint.setStyle(Paint.Style.FILL);
        centerPaint.setStyle(Paint.Style.FILL);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(Ui.uiSemiBold(context));
        labelPaint.setTextSize(Ui.dp(context, 10));
    }

    public void setOnHeadingListener(OnHeadingListener listener) {
        this.listener = listener;
    }

    public void setMagnetometer(double mx, double my) {
        if (Double.isNaN(mx) || Double.isNaN(my) || (mx == 0.0 && my == 0.0)) {
            hasData = false;
            if (listener != null) listener.onHeadingChanged(Ui.DASH);
            invalidate();
            return;
        }
        double cx = mx < -180.0 ? mx + 360.0 : mx;
        double cy = my < -180.0 ? my + 360.0 : my;
        float angle = normalize((float) Math.toDegrees(Math.atan2(cy, cx)) + CALIBRATION_OFFSET_DEG);
        if (!hasData) {
            smoothHeadingDeg = angle;
        } else {
            smoothHeadingDeg = normalize(smoothHeadingDeg + shortestDelta(smoothHeadingDeg, angle) * 0.22f);
        }
        hasData = true;
        if (listener != null) {
            listener.onHeadingChanged(String.format(Locale.US, "%.0f° %s", smoothHeadingDeg, cardinal(smoothHeadingDeg)));
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int size = Ui.dp(getContext(), 116);
        setMeasuredDimension(resolveSize(size, widthMeasureSpec), resolveSize(size, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float radius = Math.min(w, h) * 0.46f;
        float d = getResources().getDisplayMetrics().density;
        float stroke = Math.max(1.2f, d);

        fillPaint.setColor(Ui.SURFACE_MID);
        canvas.drawCircle(cx, cy, radius, fillPaint);

        tickPaint.setStrokeWidth(stroke);
        tickPaint.setColor(Ui.LINE);
        canvas.drawCircle(cx, cy, radius, tickPaint);

        canvas.save();
        canvas.rotate(hasData ? -smoothHeadingDeg : 0f, cx, cy);
        for (int deg = 0; deg < 360; deg += 15) {
            boolean cardinal = deg % 90 == 0;
            boolean major = deg % 45 == 0;
            float inner = radius - d * (cardinal ? 9f : major ? 6f : 3.5f);
            float outer = radius - d * 1.5f;
            tickPaint.setStrokeWidth(cardinal ? stroke * 1.5f : stroke);
            tickPaint.setColor(deg == 0 ? Ui.PRIMARY : cardinal ? Ui.TEXT : Ui.alpha(Ui.DIM, 0x80));
            double rad = Math.toRadians(deg - 90);
            canvas.drawLine(cx + (float) Math.cos(rad) * inner, cy + (float) Math.sin(rad) * inner,
                    cx + (float) Math.cos(rad) * outer, cy + (float) Math.sin(rad) * outer, tickPaint);
        }
        String[] dirs = {"N", "E", "S", "W"};
        float textR = radius - d * 19f;
        for (int i = 0; i < 4; i++) {
            double rad = Math.toRadians(i * 90 - 90);
            float tx = cx + (float) Math.cos(rad) * textR;
            float ty = cy + (float) Math.sin(rad) * textR + 3.5f * d;
            labelPaint.setColor(i == 0 ? Ui.PRIMARY : Ui.MUTED);
            canvas.drawText(dirs[i], tx, ty, labelPaint);
        }
        canvas.restore();

        float tipY = cy - radius + d;
        lubberPath.reset();
        lubberPath.moveTo(cx, tipY + 6f * d);
        lubberPath.lineTo(cx - 4.5f * d, tipY);
        lubberPath.lineTo(cx + 4.5f * d, tipY);
        lubberPath.close();
        lubberPaint.setColor(hasData ? Ui.PRIMARY : Ui.alpha(Ui.DIM, 0x80));
        canvas.drawPath(lubberPath, lubberPaint);

        centerPaint.setColor(Ui.alpha(Ui.PRIMARY, 0x70));
        canvas.drawCircle(cx, cy, 2.5f * d, centerPaint);
    }

    private static String cardinal(float deg) {
        String[] c = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return c[Math.round(normalize(deg) / 45f) % 8];
    }

    private static float normalize(float deg) {
        float r = deg % 360f;
        return r < 0f ? r + 360f : r;
    }

    private static float shortestDelta(float from, float to) {
        float d = (to - from) % 360f;
        if (d > 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }
}
