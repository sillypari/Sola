package dev.sola.hud;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class CellOffsetBar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private double offset = Double.NaN;
    private int scale = 25;

    CellOffsetBar(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void set(double value, int scale) {
        if (Double.compare(value, offset) == 0 && this.scale == scale) return;
        offset = value;
        this.scale = scale;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!Double.isFinite(offset)) return;
        float mid = getWidth() / 2f;
        float y = getHeight() / 2f;
        paint.setColor(HudUi.LINE);
        canvas.drawRoundRect(0, y - 3, getWidth(), y + 3, 3, 3, paint);
        if (offset != 0) {
            float end = mid + (float) (offset / scale) * mid;
            paint.setColor(HudUi.PRIMARY);
            canvas.drawRoundRect(Math.min(mid, end), y - 3, Math.max(mid, end), y + 3, 3, 3, paint);
        }
        paint.setColor(HudUi.MUTED);
        canvas.drawRect(mid - 1, y - 7, mid + 1, y + 7, paint);
    }
}
