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
 * Clean Axiom scooter attitude indicator: artificial horizon bar for lean/roll
 * plus a vertical pitch scale on the side.
 */
public final class TiltLevelView extends View {
    private static final float MAX_BAR_DEG = 45f;

    // Gravity-zeroed scooter frame (Rear / Rider POV)
    // Upright reference vector from candump_20261226_195504.log: (-874, 10, 529) mg
    private static final double REF_AX = -874.0, REF_AY = 10.0, REF_AZ = 529.0;
    private static final double UP_X, UP_Y, UP_Z;
    private static final double RIGHT_X, RIGHT_Y, RIGHT_Z;
    private static final double FWD_X, FWD_Y, FWD_Z;

    static {
        double rLen = Math.sqrt(REF_AX * REF_AX + REF_AY * REF_AY + REF_AZ * REF_AZ);
        UP_X = REF_AX / rLen;
        UP_Y = REF_AY / rLen;
        UP_Z = REF_AZ / rLen;
        // Project sensor Y perpendicular to up -> right axis
        double yDot = UP_Y;
        double rx = -yDot * UP_X, ry = 1.0 - yDot * UP_Y, rz = -yDot * UP_Z;
        double ryLen = Math.sqrt(rx * rx + ry * ry + rz * rz);
        RIGHT_X = rx / ryLen;
        RIGHT_Y = ry / ryLen;
        RIGHT_Z = rz / ryLen;
        // Forward = right x up
        FWD_X = RIGHT_Y * UP_Z - RIGHT_Z * UP_Y;
        FWD_Y = RIGHT_Z * UP_X - RIGHT_X * UP_Z;
        FWD_Z = RIGHT_X * UP_Y - RIGHT_Y * UP_X;
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private boolean hasData;
    private float smoothRoll;
    private float smoothPitch;
    private boolean showSlopeLabel;

    public TiltLevelView(Context context) {
        super(context);
    }

    public void setShowSlopeLabel(boolean show) {
        if (this.showSlopeLabel != show) {
            this.showSlopeLabel = show;
            requestLayout();
            invalidate();
        }
    }

    public void setAccelMg(double ax, double ay, double az) {
        if (Double.isNaN(ax) || Double.isNaN(ay) || Double.isNaN(az)) {
            hasData = false;
            invalidate();
            return;
        }
        double mag = Math.sqrt(ax * ax + ay * ay + az * az);
        if (mag < 100.0) return;
        double vu = ax * UP_X + ay * UP_Y + az * UP_Z;
        double vr = ax * RIGHT_X + ay * RIGHT_Y + az * RIGHT_Z;
        double vf = ax * FWD_X + ay * FWD_Y + az * FWD_Z;
        float r = (float) Math.toDegrees(Math.atan2(vr, vu));
        float p = (float) Math.toDegrees(Math.atan2(-vf, Math.hypot(vr, vu)));
        if (!hasData) {
            smoothRoll = r;
            smoothPitch = p;
        } else {
            smoothRoll += (r - smoothRoll) * 0.25f;
            smoothPitch += (p - smoothPitch) * 0.25f;
        }
        hasData = true;
        invalidate();
    }

    public float rollDeg() { return smoothRoll; }
    public float pitchDeg() { return smoothPitch; }
    public boolean hasData() { return hasData; }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = Ui.dp(getContext(), showSlopeLabel ? 156 : 132);
        int h = Ui.dp(getContext(), 116);
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth();
        float h = getHeight();
        float half = h * 0.43f; // optically balanced beside circular CompassDialView (0.46f)
        float cy = h * 0.5f;
        float boxLeft = 2f * d;
        float boxRight = boxLeft + half * 2f;
        float cx = (boxLeft + boxRight) * 0.5f;
        float boxR = half;

        // Horizon housing
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.SURFACE_MID);
        rect.set(boxLeft, cy - boxR, boxRight, cy + boxR);
        canvas.drawRoundRect(rect, 16f * d, 16f * d, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.2f, d));
        paint.setColor(Ui.LINE);
        canvas.drawRoundRect(rect, 16f * d, 16f * d, paint);

        // Fixed center reference ticks (scooter upright)
        paint.setStrokeWidth(1.5f * d);
        paint.setColor(Ui.alpha(Ui.DIM, 0x88));
        canvas.drawLine(boxLeft + 7f * d, cy, boxLeft + 16f * d, cy, paint);
        canvas.drawLine(boxRight - 16f * d, cy, boxRight - 7f * d, cy, paint);

        // Rotating horizon line showing lean angle
        float lean = hasData ? smoothRoll : 0f;
        float clampedRoll = Math.max(-MAX_BAR_DEG, Math.min(MAX_BAR_DEG, lean));
        int accent = !hasData ? Ui.alpha(Ui.DIM, 0x80)
                : Math.abs(lean) >= 35f ? Ui.ERROR
                : Math.abs(lean) >= 20f ? Ui.WARNING
                : Ui.PRIMARY;

        canvas.save();
        canvas.rotate(clampedRoll, cx, cy);
        paint.setColor(accent);
        paint.setStrokeWidth(2.6f * d);
        canvas.drawLine(cx - boxR * 0.68f, cy, cx + boxR * 0.68f, cy, paint);
        paint.setStrokeWidth(2.0f * d);
        canvas.drawLine(cx, cy, cx, cy - boxR * 0.52f, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, 3.2f * d, paint);
        canvas.restore();

        // Side vertical pitch bar (matches top/bottom edge of CompassDialView with clear gap from box)
        float px = Math.min(w - (showSlopeLabel ? 36f : 6f) * d, boxRight + 14f * d);
        float pTop = cy - half;
        float pBot = cy + half;
        float barW = 5f * d;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.SURFACE_HIGH);
        rect.set(px - barW * 0.5f, pTop, px + barW * 0.5f, pBot);
        canvas.drawRoundRect(rect, barW * 0.5f, barW * 0.5f, paint);
        paint.setColor(Ui.alpha(Ui.DIM, 0x99));
        canvas.drawLine(px - 6f * d, cy, px + 6f * d, cy, paint);

        if (hasData) {
            float pFrac = Math.max(-1f, Math.min(1f, smoothPitch / MAX_BAR_DEG));
            float py = cy - pFrac * (half - 4f * d);
            paint.setColor(Math.abs(smoothPitch) >= 25f ? Ui.WARNING : Ui.PRIMARY);
            canvas.drawCircle(px, py, 3.8f * d, paint);
        }

        if (showSlopeLabel) {
            float pitch = Math.abs(smoothPitch) < 0.5f ? 0f : smoothPitch;
            String label = hasData ? String.format(java.util.Locale.US, "%.0f°", pitch) : Ui.DASH;
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(Ui.uiSemiBold(getContext()));
            paint.setTextSize(Ui.dp(getContext(), 11));
            paint.setFontFeatureSettings("tnum");
            paint.setColor(!hasData ? Ui.MUTED : Math.abs(pitch) >= 25f ? Ui.WARNING : Ui.TEXT);
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = cy - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(label, px + 9.5f * d, baseline, paint);
        }
    }
}
