/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:1A9BED2134 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.text.style.StyleSpan;
import android.text.method.ScrollingMovementMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Axiom Design System for Sola.
 * Authentic Material 3 Obsidian dark theme, 20dp card containers, 12dp sub-cards,
 * clean typography with uppercase tracked labels, and zero emojis.
 */
public final class Ui {

    private static final Pattern HEX_ID = Pattern.compile("0x[0-9A-Fa-f]+");

    private static final long MOTION_SHORT_MS = 150L;
    private static final long MOTION_PAGE_MS = 220L;
    private static final PathInterpolator MOTION_STANDARD =
            new PathInterpolator(0.20f, 0.0f, 0.0f, 1.0f);

    // Material You / Pixel Quick-Settings Teal & Electric Cyan Palette
    // SOLA-PROV:1A9BED2134 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    public static int BG = 0xFF0D1217;                 // Base Canvas
    public static int SURFACE = 0xFF151C22;            // Surface Container (Outer Card, solid)
    public static int SURFACE_MID = 0xFF1A222A;        // Surface Container Mid (Option bars, grouped rows)
    public static int SURFACE_HIGH = 0xFF1E2730;       // Surface Container High (Inner Sub-card, solid)
    public static int LINE = 0xFF2A3642;               // Outline / Subtle Dividers

    public static int PRIMARY = 0xFF55D6F5;            // Electric Cyan Accent (#55D6F5)
    public static int PRIMARY_CONTAINER = 0xFF01687B;  // Deep Teal (#01687B)
    public static int POSITIVE = 0xFF4ADE80;           // Soft Mint Green
    public static int WARNING = 0xFFFBBF24;            // Warm Amber
    public static int ERROR = 0xFFF87171;              // Coral Red

    public static int TEXT = 0xFFE6EDF3;               // On Surface
    public static int MUTED = 0xFF94A3B8;              // On Surface Variant
    public static int DIM = 0xFF64748B;                // Muted Outline

    // Legacy aliases for REA tab compatibility
    public static int CARD = SURFACE;
    public static int CARD_ELEV = SURFACE_HIGH;
    public static int ACCENT = PRIMARY;
    public static int ACCENT_TEXT = 0xFF003640;
    public static int INFO = PRIMARY;
    public static int WARN = WARNING;
    public static int BAD = ERROR;
    public static final String DASH = "—";

    private static boolean isDark = true;
    private static boolean hapticsEnabled = true;
    private static boolean hideVinEnabled = false;

    public static boolean isDarkTheme() {
        return isDark;
    }

    public static boolean isHapticsEnabled() {
        return hapticsEnabled;
    }

    public static void setHapticsEnabled(boolean enabled) {
        hapticsEnabled = enabled;
    }

    public static boolean isHideVinEnabled() {
        return hideVinEnabled;
    }

    public static void setHideVinEnabled(boolean enabled) {
        hideVinEnabled = enabled;
    }

    public static String maskVin(String vin) {
        if (vin == null || vin.isEmpty()) return "";
        if (!hideVinEnabled
                || DASH.equals(vin)
                || "(deleted)".equals(vin)
                || "(missing)".equals(vin)
                || "00000000000000000".equals(vin)) {
            return vin;
        }
        StringBuilder masked = new StringBuilder(vin.length());
        for (int i = 0; i < vin.length(); i++) {
            masked.append('*');
        }
        return masked.toString();
    }

    /** Partially masks a BLE MAC address (e.g. ED:27:**:**:**:AF) when Privacy mode is enabled. */
    public static String maskMac(String mac) {
        if (mac == null || mac.isEmpty()) return "";
        if (!hideVinEnabled || DASH.equals(mac)) return mac;
        String[] parts = mac.split(":");
        if (parts.length == 6) {
            return parts[0] + ":" + parts[1] + ":**:**:**:" + parts[5];
        }
        return mac.length() > 6 ? mac.substring(0, 2) + "****" + mac.substring(mac.length() - 2) : "****";
    }

    static void haptic(View view) {
        if (hapticsEnabled && view != null && view.isAttachedToWindow()) {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        }
    }

    public static void applyTheme(String mode, boolean isSystemNight) {
        boolean dark;
        if ("light".equalsIgnoreCase(mode)) {
            dark = false;
        } else if ("dark".equalsIgnoreCase(mode)) {
            dark = true;
        } else {
            dark = isSystemNight;
        }
        isDark = dark;

        if (dark) {
            BG = 0xFF0D1217;
            SURFACE = 0xFF151C22;
            SURFACE_MID = 0xFF1A222A;
            SURFACE_HIGH = 0xFF1E2730;
            LINE = 0xFF2A3642;
            PRIMARY = 0xFF55D6F5;
            PRIMARY_CONTAINER = 0xFF01687B;
            POSITIVE = 0xFF4ADE80;
            WARNING = 0xFFFBBF24;
            ERROR = 0xFFF87171;
            TEXT = 0xFFE6EDF3;
            MUTED = 0xFF94A3B8;
            DIM = 0xFF64748B;
            ACCENT_TEXT = 0xFF003640;
        } else {
            BG = 0xFFF1F5F9;
            SURFACE = 0xFFFFFFFF;
            SURFACE_MID = 0xFFF0F4F8;
            SURFACE_HIGH = 0xFFE2E8F0;
            LINE = 0xFFCBD5E1;
            PRIMARY = 0xFF0284C7;
            PRIMARY_CONTAINER = 0xFFBAE6FD;
            POSITIVE = 0xFF16A34A;
            WARNING = 0xFFD97706;
            ERROR = 0xFFDC2626;
            TEXT = 0xFF0F172A;
            MUTED = 0xFF64748B;
            DIM = 0xFF94A3B8;
            ACCENT_TEXT = 0xFFFFFFFF;
        }

        CARD = SURFACE;
        CARD_ELEV = SURFACE_HIGH;
        ACCENT = PRIMARY;
        INFO = PRIMARY;
        WARN = WARNING;
        BAD = ERROR;
    }

    public static String fmt(double v, int decimals) {
        if (Double.isNaN(v)) return DASH;
        return String.format(java.util.Locale.US, "%." + decimals + "f", v);
    }

    public static String fmt(Double v, int decimals) {
        if (v == null || Double.isNaN(v)) return DASH;
        return String.format(java.util.Locale.US, "%." + decimals + "f", v);
    }

    public static String pct(double v) {
        if (Double.isNaN(v)) return DASH;
        return String.format(java.util.Locale.US, "%.0f%%", v);
    }

    public static TextView pill(Context c, String text, int color) {
        return pin(c, text, color);
    }

    public static void pill(TextView v, String text, int color) {
        v.setText(cleanCopy(text));
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(0, 0, 0, 0);
        v.setBackground(null);
    }

    public static View space(Context c, int dp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, dp)));
        return v;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 1)));
        return v;
    }

    public static int dp(Context c, int value) {
        return (int) (value * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static int alpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    public static GradientDrawable round(Context c, int fill, int radiusDp, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusToken(radiusDp)));
        if (stroke != 0) {
            d.setStroke(dp(c, 1), stroke);
        }
        return d;
    }

    private static Typeface tfUiRegular;
    private static Typeface tfUiMedium;
    private static Typeface tfUiSemiBold;
    private static Typeface tfUiBold;
    private static Typeface tfMonoRegular;
    private static Typeface tfMonoMedium;
    private static Typeface tfMonoSemiBold;

    private static Typeface loadFont(Context c, int resId, Typeface fallback) {
        if (c == null) return fallback;
        try {
            return c.getResources().getFont(resId);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    public static Typeface uiRegular(Context c) {
        if (tfUiRegular == null) tfUiRegular = loadFont(c, R.font.manrope_regular, Typeface.SANS_SERIF);
        return tfUiRegular;
    }

    public static Typeface uiMedium(Context c) {
        if (tfUiMedium == null) tfUiMedium = loadFont(c, R.font.manrope_medium, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return tfUiMedium;
    }

    public static Typeface uiSemiBold(Context c) {
        if (tfUiSemiBold == null) tfUiSemiBold = loadFont(c, R.font.manrope_semibold, Typeface.DEFAULT_BOLD);
        return tfUiSemiBold;
    }

    public static Typeface uiBold(Context c) {
        if (tfUiBold == null) tfUiBold = loadFont(c, R.font.manrope_bold, Typeface.DEFAULT_BOLD);
        return tfUiBold;
    }

    public static Typeface monoRegular(Context c) {
        if (tfMonoRegular == null) tfMonoRegular = loadFont(c, R.font.jetbrains_mono_regular, Typeface.MONOSPACE);
        return tfMonoRegular;
    }

    public static Typeface mono(Context c) {
        if (tfMonoMedium == null) tfMonoMedium = loadFont(c, R.font.jetbrains_mono_medium, Typeface.MONOSPACE);
        return tfMonoMedium;
    }

    public static Typeface monoSemiBold(Context c) {
        if (tfMonoSemiBold == null) tfMonoSemiBold = loadFont(c, R.font.jetbrains_mono_semibold, Typeface.MONOSPACE);
        return tfMonoSemiBold;
    }

    public static TextView text(Context c, CharSequence s, float sizeSp, int color) {
        TextView v = new TextView(c);
        v.setText(cleanCopy(s));
        v.setTextSize(typeSize(sizeSp));
        v.setTextColor(color);
        v.setTypeface(uiRegular(c));
        v.setIncludeFontPadding(false);
        v.setLetterSpacing(-0.01f);
        v.setFontFeatureSettings("tnum");
        return v;
    }

    /** Six-step SOLA typography scale. */
    public static float typeSize(float requestedSp) {
        if (requestedSp >= 28f) return requestedSp >= 30f ? 30f : 28f;
        if (requestedSp >= 16.5f) return 18f;
        if (requestedSp >= 14.25f) return 15f;
        if (requestedSp >= 12.75f) return 13.5f;
        if (requestedSp >= 11.5f) return 12f;
        return 11f;
    }

    private static int radiusToken(int requestedDp) {
        if (requestedDp <= 0 || requestedDp == 3) return requestedDp;
        if (requestedDp <= 10) return 10;
        if (requestedDp <= 12) return 12;
        if (requestedDp <= 17) return 14;
        return 20;
    }

    /** Normalizes punctuation shown to users while leaving wire data untouched. */
    public static CharSequence cleanCopy(CharSequence value) {
        if (value == null) return "";
        String original = value.toString();
        String cleaned = original.replace("...", "…").replace(" -> ", " → ");
        return original.equals(cleaned) ? value : cleaned;
    }

    public static TextView heading(Context c, String s) {
        TextView v = text(c, s, 15, TEXT);
        v.setTypeface(uiSemiBold(c));
        v.setLetterSpacing(-0.015f);
        v.setPadding(dp(c, 6), dp(c, 14), 0, dp(c, 10));
        return v;
    }

    public static TextView note(Context c, String s) {
        TextView v = text(c, s, 12f, MUTED);
        v.setTypeface(uiRegular(c));
        v.setLetterSpacing(-0.008f);
        v.setLineSpacing(0f, 1.14f);
        return v;
    }

    /** Compact controller/CAN-route metadata with technical values in a dedicated numeral face. */
    public static TextView protocolMeta(Context c, String label) {
        return protocolLabel(c, label, MUTED, TEXT, SURFACE_HIGH);
    }

    /** Accent variant used for protocol targets inside confirmation surfaces. */
    public static TextView protocolBadge(Context c, String label, int color) {
        return protocolLabel(c, label, color, color, alpha(color, 0x22));
    }

    public static String protocolRoute(String label) {
        if (label == null) return "";
        return cleanCopy(label).toString();
    }

    private static final class BundledTypefaceSpan extends MetricAffectingSpan {
        private final Typeface typeface;
        BundledTypefaceSpan(Typeface typeface) {
            this.typeface = typeface;
        }
        @Override public void updateDrawState(TextPaint ds) { ds.setTypeface(typeface); }
        @Override public void updateMeasureState(TextPaint ds) { ds.setTypeface(typeface); }
    }

    private static TextView protocolLabel(Context c, String label, int baseColor,
                                          int idColor, int fillColor) {
        String display = protocolRoute(label);
        SpannableString styled = new SpannableString(display);
        Matcher matcher = HEX_ID.matcher(display);
        int firstId = -1;
        while (matcher.find()) {
            if (firstId < 0) firstId = matcher.start();
            styled.setSpan(new BundledTypefaceSpan(monoSemiBold(c)), matcher.start(), matcher.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(new ForegroundColorSpan(idColor), matcher.start(), matcher.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (firstId > 0) {
            styled.setSpan(new BundledTypefaceSpan(uiMedium(c)), 0, firstId,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        TextView value = text(c, styled, 11, baseColor);
        value.setSingleLine(true);
        value.setIncludeFontPadding(false);
        value.setGravity(Gravity.CENTER_VERTICAL);
        value.setMinHeight(dp(c, 28));
        value.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
        value.setBackground(round(c, fillColor, 10, 0));
        value.setContentDescription(display.replace("→", "to"));
        return value;
    }

    /** Rounded solid background with clipped Material press ripple. */
    static android.graphics.drawable.Drawable rippleRound(Context c, int fill, int radiusDp, int rippleColor) {
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(rippleColor),
                round(c, fill, radiusDp, 0),
                round(c, Color.WHITE, radiusDp, 0));
    }

    public static Button button(Context c, String label, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(cleanCopy(label));
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTypeface(uiSemiBold(c));
        b.setTextColor(TEXT);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setBackground(rippleRound(c, isDarkTheme() ? 0xFF232E39 : SURFACE_HIGH, 10, alpha(TEXT, 0x16)));
        b.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        b.setMinHeight(dp(c, 44));
        b.setMinimumHeight(dp(c, 44));
        b.setTransformationMethod(null);
        attachPressDetent(b);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    /** Crisp GPU-only press detent (zero layout pass, does not consume touch events). */
    static void attachPressDetent(View v) {
        v.setOnTouchListener((view, event) -> {
            if (!motionEnabled() || !view.isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                view.animate().cancel();
                view.animate().scaleX(0.975f).scaleY(0.975f).setDuration(55L)
                        .setInterpolator(MOTION_STANDARD).start();
            } else if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                view.animate().cancel();
                view.animate().scaleX(1f).scaleY(1f).setDuration(90L)
                        .setInterpolator(MOTION_STANDARD).start();
            }
            return false;
        });
    }

    static void styleChoice(TextView choice, boolean selected) {
        Context c = choice.getContext();
        boolean changed = choice.isSelected() != selected;
        choice.setSelected(selected);
        choice.setTextColor(selected ? ACCENT_TEXT : MUTED);
        int fill = selected ? PRIMARY : SURFACE_HIGH;
        choice.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(alpha(PRIMARY, 0x22)), round(c, fill, 10, 0), null));
        if (changed && selected) confirm(choice);
    }

    /** Recessed single-track container with an animated sliding active pill thumb. */
    public static LinearLayout segmentedContainer(Context c) {
        SlidingSegmentTrack track = new SlidingSegmentTrack(c);
        int pad = dp(c, 4);
        track.setPadding(pad, pad, pad, pad);
        track.setBackground(round(c, SURFACE_HIGH, 14, 0));
        return track;
    }

    /** LinearLayout that slides a rounded PRIMARY pill smoothly behind its selected segment. */
    private static final class SlidingSegmentTrack extends LinearLayout {
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF thumbRect = new RectF();
        private final float radius;
        private View target;
        private boolean hasThumb;
        private float startLeft;
        private float startRight;
        private ValueAnimator anim;

        SlidingSegmentTrack(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setWillNotDraw(false);
            radius = dp(c, 10);
        }

        void moveThumbTo(View seg, boolean animate) {
            target = seg;
            if (!isLaidOut() || seg.getWidth() <= 0) {
                hasThumb = false;
                invalidate();
                return;
            }
            float dstLeft = seg.getLeft();
            float dstRight = seg.getRight();
            float dstTop = seg.getTop();
            float dstBottom = seg.getBottom();
            if (!hasThumb || !animate || !motionEnabled()) {
                if (anim != null) anim.cancel();
                thumbRect.set(dstLeft, dstTop, dstRight, dstBottom);
                hasThumb = true;
                invalidate();
                return;
            }
            if (Math.abs(thumbRect.left - dstLeft) < 0.5f && Math.abs(thumbRect.right - dstRight) < 0.5f) {
                thumbRect.set(dstLeft, dstTop, dstRight, dstBottom);
                invalidate();
                return;
            }
            if (anim != null) anim.cancel();
            startLeft = thumbRect.left;
            startRight = thumbRect.right;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(190L);
            anim.setInterpolator(MOTION_STANDARD);
            anim.addUpdateListener(a -> {
                float f = (float) a.getAnimatedValue();
                float t = target != null ? target.getTop() : dstTop;
                float b = target != null ? target.getBottom() : dstBottom;
                float curDstL = target != null ? target.getLeft() : dstLeft;
                float curDstR = target != null ? target.getRight() : dstRight;
                thumbRect.set(
                        startLeft + (curDstL - startLeft) * f,
                        t,
                        startRight + (curDstR - startRight) * f,
                        b);
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (target != null && target.getParent() == this && target.getWidth() > 0) {
                if (!hasThumb || (anim == null || !anim.isRunning())) {
                    thumbRect.set(target.getLeft(), target.getTop(), target.getRight(), target.getBottom());
                    hasThumb = true;
                    invalidate();
                }
            }
        }

        private float thumbAlpha = 1f;

        void setThumbAlpha(float alpha) {
            if (Math.abs(thumbAlpha - alpha) < 0.01f) return;
            thumbAlpha = alpha;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (hasThumb && thumbRect.width() > 0f) {
                thumbPaint.setColor(PRIMARY);
                thumbPaint.setAlpha(Math.round(255f * thumbAlpha));
                canvas.drawRoundRect(thumbRect, radius, radius, thumbPaint);
            }
            super.onDraw(canvas);
        }
    }

    /** Borderless button designed to live inside {@link #segmentedContainer(Context)}. */
    public static Button segmentButton(Context c, String label, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTypeface(uiSemiBold(c));
        b.setTextColor(MUTED);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        b.setMinHeight(dp(c, 36));
        b.setMinimumHeight(dp(c, 36));
        b.setTransformationMethod(null);
        b.setBackground(round(c, Color.TRANSPARENT, 10, 0));
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    /** Styles a segment child inside {@link #segmentedContainer(Context)} using Sola tokens. */
    static void styleSegment(TextView seg, boolean selected) {
        Context c = seg.getContext();
        boolean changed = seg.isSelected() != selected;
        seg.setSelected(selected);
        seg.setTextColor(selected ? ACCENT_TEXT : MUTED);
        seg.setTypeface(selected ? uiSemiBold(seg.getContext()) : uiMedium(seg.getContext()));
        boolean inSlidingTrack = seg.getParent() instanceof SlidingSegmentTrack;
        if (inSlidingTrack) {
            seg.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(alpha(selected ? ACCENT_TEXT : PRIMARY, 0x22)),
                    null,
                    round(c, Color.WHITE, 10, 0)));
            if (selected) ((SlidingSegmentTrack) seg.getParent()).moveThumbTo(seg, changed);
        } else {
            int fill = selected ? PRIMARY : Color.TRANSPARENT;
            seg.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(alpha(selected ? ACCENT_TEXT : PRIMARY, 0x22)),
                    round(c, fill, 10, 0),
                    round(c, Color.WHITE, 10, 0)));
        }
        seg.setElevation(0f);
        if (changed && selected) {
            if (inSlidingTrack) haptic(seg);
            else confirm(seg);
        }
    }

    /** Pill toggle switch using Sola theme colors (PRIMARY on, LINE/SURFACE_HIGH off). */
    public static Switch toggleSwitch(Context c, boolean checked) {
        PillSwitch sw = new PillSwitch(c);
        sw.setCheckedImmediate(checked);
        return sw;
    }

    /** Deterministic 46x26dp pill switch immune to OEM Switch drawable stretching. */
    private static final class PillSwitch extends Switch {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final int trackW;
        private final int trackH;
        private final float thumbR;
        private final float inset;
        private float progress;
        private ValueAnimator anim;
        private boolean suppressAnim;

        PillSwitch(Context c) {
            super(c);
            trackW = dp(c, 46);
            trackH = dp(c, 26);
            inset = dp(c, 3);
            thumbR = (trackH - 2f * inset) * 0.5f;
            setShowText(false);
            setSplitTrack(false);
            setBackground(null);
            setTrackDrawable(null);
            setThumbDrawable(null);
            setText("");
            setTextOn("");
            setTextOff("");
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(dp(c, 1));
            thumbPaint.setColor(0xFFFFFFFF);
            thumbStrokePaint.setStyle(Paint.Style.STROKE);
            thumbStrokePaint.setStrokeWidth(Math.max(1f, dp(c, 1) * 0.6f));
        }

        void setCheckedImmediate(boolean checked) {
            suppressAnim = true;
            setChecked(checked);
            suppressAnim = false;
            progress = checked ? 1f : 0f;
            invalidate();
        }

        @Override
        public void setChecked(boolean checked) {
            boolean was = isChecked();
            super.setChecked(checked);
            float target = checked ? 1f : 0f;
            if (suppressAnim || !isAttachedToWindow() || was == checked) {
                if (anim != null) anim.cancel();
                progress = target;
                invalidate();
                return;
            }
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(progress, target);
            anim.setDuration(150L);
            anim.setInterpolator(MOTION_STANDARD);
            anim.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        public void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(trackW, trackH);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            int saveAlpha = isEnabled() ? 255 : 115;
            boolean useLayer = saveAlpha < 255;
            int layer = useLayer ? canvas.saveLayerAlpha(0, 0, w, h, saveAlpha) : -1;

            int offColor = isDarkTheme() ? SURFACE_HIGH : LINE;
            int onColor = PRIMARY;
            trackPaint.setColor(blendColor(offColor, onColor, progress));
            float halfStroke = dp(getContext(), 1) * 0.5f;
            trackRect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke);
            float radius = trackRect.height() * 0.5f;
            canvas.drawRoundRect(trackRect, radius, radius, trackPaint);

            if (isDarkTheme() && progress < 0.99f) {
                strokePaint.setColor(alpha(LINE, Math.round(255 * (1f - progress))));
                canvas.drawRoundRect(trackRect, radius, radius, strokePaint);
            }

            float minCx = inset + thumbR;
            float maxCx = w - inset - thumbR;
            float cx = minCx + (maxCx - minCx) * progress;
            float cy = h * 0.5f;
            thumbPaint.setColor(isDarkTheme()
                    ? blendColor(0xFF94A3B8, ACCENT_TEXT, progress)
                    : 0xFFFFFFFF);
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
            if (!isDarkTheme()) {
                thumbStrokePaint.setColor(alpha(TEXT, 0x1A));
                canvas.drawCircle(cx, cy, thumbR, thumbStrokePaint);
            }

            if (useLayer) canvas.restoreToCount(layer);
        }
    }

    private static int blendColor(int from, int to, float t) {
        float inv = 1f - t;
        int a = Math.round(Color.alpha(from) * inv + Color.alpha(to) * t);
        int r = Math.round(Color.red(from) * inv + Color.red(to) * t);
        int g = Math.round(Color.green(from) * inv + Color.green(to) * t);
        int b = Math.round(Color.blue(from) * inv + Color.blue(to) * t);
        return Color.argb(a, r, g, b);
    }

    /** Clean hairline-ready row containing a label and a uniform {@link #toggleSwitch}. */
    public static Switch toggleRow(ViewGroup parent, Context c, String label, boolean checked) {
        LinearLayout row = row(c);
        row.setMinimumHeight(dp(c, 48));
        row.setPadding(0, dp(c, 6), 0, dp(c, 6));

        TextView tv = text(c, label, 13f, TEXT);
        tv.setTypeface(uiMedium(c));
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

        Switch sw = toggleSwitch(c, checked);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.setMarginStart(dp(c, 12));
        row.addView(sw, sp);

        row.setOnClickListener(v -> {
            sw.toggle();
            haptic(v);
        });
        parent.addView(row);
        return sw;
    }

    public static Button accent(Context c, String label, View.OnClickListener l) {
        Button b = button(c, label, l);
        b.setTextColor(ACCENT_TEXT);
        b.setBackground(rippleRound(c, PRIMARY, 10, alpha(ACCENT_TEXT, 0x26)));
        return b;
    }

    public static Button danger(Context c, String label, View.OnClickListener l) {
        Button b = button(c, label, l);
        b.setTextColor(ERROR);
        b.setBackground(rippleRound(c, alpha(ERROR, 0x1E), 10, alpha(ERROR, 0x28)));
        return b;
    }

    private static final java.util.WeakHashMap<View, Object[]> ENABLED_STYLE =
            new java.util.WeakHashMap<>();

    /** Consistent enabled/disabled styling: disabled buttons render clean neutral grey. */
    public static void setButtonEnabled(View v, boolean enabled) {
        if (v == null) return;
        v.setEnabled(enabled);
        if (v instanceof Button) {
            Button b = (Button) v;
            if (b.getParent() instanceof SlidingSegmentTrack) {
                SlidingSegmentTrack track = (SlidingSegmentTrack) b.getParent();
                b.setAlpha(enabled ? 1f : 0.45f);
                boolean anyEnabled = false;
                for (int i = 0; i < track.getChildCount(); i++) {
                    if (track.getChildAt(i).isEnabled()) {
                        anyEnabled = true;
                        break;
                    }
                }
                track.setThumbAlpha(anyEnabled ? 1f : 0.35f);
                return;
            }
            Object[] saved = ENABLED_STYLE.get(b);
            if (!enabled) {
                if (saved == null) {
                    ENABLED_STYLE.put(b, new Object[]{b.getCurrentTextColor(), b.getBackground()});
                }
                b.setAlpha(1f);
                b.setTextColor(MUTED);
                b.setBackground(round(b.getContext(), SURFACE_HIGH, 10, 0));
            } else {
                b.setAlpha(1f);
                if (saved != null) {
                    b.setTextColor((Integer) saved[0]);
                    b.setBackground((android.graphics.drawable.Drawable) saved[1]);
                    ENABLED_STYLE.remove(b);
                }
            }
            return;
        }
        v.setAlpha(enabled ? 1f : 0.42f);
    }

    /** Clean modern inline warning banner matching Sola's borderless card language. */
    public static LinearLayout warningBanner(Context c, String message) {
        LinearLayout bar = row(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        bar.setBackground(round(c, alpha(WARNING, isDarkTheme() ? 0x1E : 0x18), 14, 0));

        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_warning);
        icon.setColorFilter(WARNING);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18));
        ip.setMarginEnd(dp(c, 10));
        bar.addView(icon, ip);

        TextView tv = text(c, message, 12.5f, WARNING);
        tv.setTypeface(uiMedium(c));
        bar.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        return bar;
    }

    /** Shared terminal/console output TextView with uniform Sola radius, font, and spacing. */
    public static TextView terminalBox(Context c, String emptyText, int minLines) {
        String initial = emptyText == null || emptyText.trim().isEmpty() ? "No output yet." : emptyText;
        TextView tv = text(c, initial, 12f, DIM);
        tv.setTypeface(monoRegular(c));
        tv.setLineSpacing(0, 1.35f);
        tv.setTextIsSelectable(true);
        tv.setFontFeatureSettings("tnum");
        tv.setMovementMethod(new ScrollingMovementMethod());
        tv.setVerticalScrollBarEnabled(true);
        tv.setMaxLines(12);
        tv.setBackground(round(c, isDarkTheme() ? BG : SURFACE_HIGH, 12, isDarkTheme() ? LINE : 0));
        tv.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        if (minLines > 0) tv.setMinLines(minLines);
        tv.setOnTouchListener((v, event) -> {
            if (v.canScrollVertically(-1) || v.canScrollVertically(1)) {
                v.getParent().requestDisallowInterceptTouchEvent(
                        event.getActionMasked() != android.view.MotionEvent.ACTION_UP
                                && event.getActionMasked() != android.view.MotionEvent.ACTION_CANCEL);
            }
            return false;
        });
        return tv;
    }

    /** Scrollable vertical+horizontal terminal viewport that cooperates with an outer ScrollView. */
    public static ScrollView terminalViewport(Context c, TextView content, int maxHeightDp) {
        final int maxPx = dp(c, maxHeightDp);
        ScrollView vScroll = new ScrollView(c) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int capped = MeasureSpec.makeMeasureSpec(maxPx, MeasureSpec.AT_MOST);
                super.onMeasure(widthMeasureSpec, capped);
            }

            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                int action = ev.getActionMasked();
                android.view.ViewParent p = getParent();
                if (p != null) {
                    if (action == android.view.MotionEvent.ACTION_DOWN
                            || action == android.view.MotionEvent.ACTION_MOVE) {
                        if (canScrollVertically(-1) || canScrollVertically(1)
                                || canChildScrollHorizontally(this)) {
                            p.requestDisallowInterceptTouchEvent(true);
                        }
                    } else if (action == android.view.MotionEvent.ACTION_UP
                            || action == android.view.MotionEvent.ACTION_CANCEL) {
                        p.requestDisallowInterceptTouchEvent(false);
                    }
                }
                return super.dispatchTouchEvent(ev);
            }

            private boolean canChildScrollHorizontally(ViewGroup vg) {
                if (vg.getChildCount() > 0) {
                    View child = vg.getChildAt(0);
                    return child.canScrollHorizontally(-1) || child.canScrollHorizontally(1);
                }
                return false;
            }
        };
        vScroll.setVerticalScrollBarEnabled(true);
        vScroll.setScrollbarFadingEnabled(false);
        vScroll.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        vScroll.setNestedScrollingEnabled(true);
        vScroll.setBackground(null);

        android.widget.HorizontalScrollView hScroll = new android.widget.HorizontalScrollView(c) {
            private float downX, downY;

            @Override
            public boolean onInterceptTouchEvent(android.view.MotionEvent ev) {
                int action = ev.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    downX = ev.getX();
                    downY = ev.getY();
                } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                    float dx = Math.abs(ev.getX() - downX);
                    float dy = Math.abs(ev.getY() - downY);
                    android.view.ViewParent p = getParent();
                    if (p != null && dx > dy && (canScrollHorizontally(-1) || canScrollHorizontally(1))) {
                        p.requestDisallowInterceptTouchEvent(true);
                    }
                }
                return super.onInterceptTouchEvent(ev);
            }
        };
        hScroll.setFillViewport(true);
        hScroll.setHorizontalScrollBarEnabled(true);
        hScroll.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        hScroll.setScrollbarFadingEnabled(true);

        content.setBackground(null);
        content.setMovementMethod(null);
        content.setHorizontallyScrolling(true);
        content.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        content.setLineSpacing(0, 1.45f);
        content.setMaxLines(Integer.MAX_VALUE);
        content.setVerticalScrollBarEnabled(false);
        content.setTextIsSelectable(false);
        content.setPadding(0, dp(c, 4), dp(c, 8), dp(c, 6));

        hScroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        vScroll.addView(hScroll, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return vScroll;
    }

    /** Keeps a bounded terminal pinned to its newest complete line. */
    public static void scrollTerminalToEnd(TextView terminal) {
        if (terminal == null) return;
        terminal.post(() -> {
            if (terminal.getLayout() == null) return;
            int bottom = terminal.getLayout().getLineTop(terminal.getLineCount());
            int available = terminal.getHeight() - terminal.getCompoundPaddingTop()
                    - terminal.getCompoundPaddingBottom();
            terminal.scrollTo(0, Math.max(0, bottom - Math.max(0, available)));
        });
    }

    /** Applies semantic colorization to timestamped, UDS TX/RX, and status console log text. */
    public static CharSequence formatLogText(CharSequence raw) {
        if (raw == null || raw.length() == 0) return "";
        String s = cleanCopy(raw).toString();
        SpannableString out = new SpannableString(s);
        int lineStart = 0;
        while (lineStart < s.length()) {
            int nl = s.indexOf('\n', lineStart);
            int lineEnd = nl < 0 ? s.length() : nl;
            String line = s.substring(lineStart, lineEnd);
            int contentStart = lineStart;

            // Dim leading timestamp "[HH:mm:ss]" or "HH:mm:ss"
            if (line.length() >= 10 && line.charAt(0) == '[' && line.charAt(9) == ']') {
                out.setSpan(new ForegroundColorSpan(DIM), lineStart, lineStart + 10,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                contentStart = lineStart + 10;
            } else if (line.length() >= 8 && Character.isDigit(line.charAt(0))
                    && line.charAt(2) == ':' && line.charAt(5) == ':') {
                int tsEnd = line.length() >= 12 && line.charAt(8) == '.' ? 12 : 8;
                out.setSpan(new ForegroundColorSpan(DIM), lineStart, lineStart + tsEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                contentStart = lineStart + tsEnd;
            }

            String upper = line.toUpperCase(java.util.Locale.ROOT);
            if (line.startsWith("$ ")) {
                out.setSpan(new ForegroundColorSpan(PRIMARY), lineStart, lineStart + 1,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new StyleSpan(Typeface.BOLD), lineStart, lineEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (upper.contains("ERROR") || upper.contains("FAILED") || upper.contains("FAIL:")
                    || upper.contains("STOPPED") || upper.contains("REJECTED") || upper.contains("NRC ")) {
                out.setSpan(new ForegroundColorSpan(ERROR), contentStart, lineEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (upper.contains("WARN") || upper.contains("SKIPPED") || upper.contains("MISMATCH")) {
                out.setSpan(new ForegroundColorSpan(WARNING), contentStart, lineEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (upper.contains("VERIFIED") || upper.contains("SUCCESS")
                    || upper.contains("COMPLETE") || upper.contains("CONFIRMED")
                    || upper.contains("GRANTED") || upper.contains("ACCEPTED")
                    || upper.contains("OK ") || upper.contains(" ACK:") || upper.contains("] ACK:")
                    || upper.contains("RESTORED")) {
                out.setSpan(new ForegroundColorSpan(POSITIVE), contentStart, lineEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                // Dim trailing comment after " | "
                int pipe = line.indexOf(" | ");
                int dataEnd = pipe >= 0 ? lineStart + pipe : lineEnd;
                if (pipe >= 0) {
                    out.setSpan(new ForegroundColorSpan(MUTED), lineStart + pipe, lineEnd,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                // Highlight TX / RX direction tokens
                int relStart = contentStart - lineStart;
                String rest = line.substring(relStart);
                String trimmed = rest.trim();
                int leadWs = rest.indexOf(trimmed);
                int tokStart = contentStart + Math.max(0, leadWs);
                if (trimmed.startsWith("TX ") || trimmed.startsWith("TX\t")) {
                    out.setSpan(new ForegroundColorSpan(PRIMARY), tokStart, tokStart + 2,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new StyleSpan(Typeface.BOLD), tokStart, tokStart + 2,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if (trimmed.startsWith("RX ") || trimmed.startsWith("RX\t")) {
                    out.setSpan(new ForegroundColorSpan(POSITIVE), tokStart, tokStart + 2,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new StyleSpan(Typeface.BOLD), tokStart, tokStart + 2,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    for (String tag : new String[]{"OP ", "ID ", "BMS ", "TARGET ", "RESULT ", "OPERATION "}) {
                        if (trimmed.startsWith(tag)) {
                            int tagLen = tag.length() - 1;
                            out.setSpan(new ForegroundColorSpan(MUTED), tokStart, tokStart + tagLen,
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            out.setSpan(new StyleSpan(Typeface.BOLD), tokStart, tokStart + tagLen,
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            break;
                        }
                    }
                }
                // Slightly emphasize CAN IDs like 0x78E before the pipe comment
                Matcher m = HEX_ID.matcher(line.substring(0, dataEnd - lineStart));
                while (m.find()) {
                    if (m.start() >= relStart) {
                        out.setSpan(new StyleSpan(Typeface.BOLD), lineStart + m.start(), lineStart + m.end(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
            }
            if (nl < 0) break;
            lineStart = nl + 1;
        }
        return out;
    }

    /** Shared rounded horizontal progress bar using Sola tokens (full 8dp pill height, zero inset). */
    public static android.widget.ProgressBar progressBar(Context c) {
        android.widget.ProgressBar pb = new android.widget.ProgressBar(
                c, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setIndeterminate(true);
        int radius = dp(c, 999);
        GradientDrawable track = new GradientDrawable();
        track.setShape(GradientDrawable.RECTANGLE);
        track.setCornerRadius(radius);
        track.setColor(SURFACE_HIGH);
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.RECTANGLE);
        fill.setCornerRadius(radius);
        fill.setColor(PRIMARY);
        android.graphics.drawable.ClipDrawable clipFill =
                new android.graphics.drawable.ClipDrawable(fill, Gravity.START,
                        android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{track, clipFill});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        pb.setProgressDrawable(layers);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(PRIMARY));
        pb.setBackground(round(c, SURFACE_HIGH, 999, 0));
        // Replace stock thin indeterminate line with a full-height rounded sliding pill drawable.
        pb.setIndeterminateDrawable(new SolaIndeterminateDrawable(c, PRIMARY));
        return pb;
    }

    /** Full-height rounded pill sweep for indeterminate horizontal progress bars. */
    private static final class SolaIndeterminateDrawable extends android.graphics.drawable.Drawable
            implements android.graphics.drawable.Animatable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();
        private android.animation.ValueAnimator animator;
        private float fraction;

        SolaIndeterminateDrawable(Context c, int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
        }

        private void ensureAnimator() {
            if (animator != null) return;
            animator = android.animation.ValueAnimator.ofFloat(-0.35f, 1.0f);
            animator.setDuration(1250L);
            animator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            animator.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            animator.addUpdateListener(a -> {
                fraction = (Float) a.getAnimatedValue();
                invalidateSelf();
            });
        }

        @Override
        public void start() {
            ensureAnimator();
            if (!animator.isStarted()) animator.start();
        }

        @Override
        public void stop() {
            if (animator != null) animator.cancel();
        }

        @Override
        public boolean isRunning() {
            return animator != null && animator.isRunning();
        }

        @Override
        public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            if (visible) start();
            else stop();
            return changed;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0 || h <= 0) return;
            float segW = w * 0.34f;
            float left = Math.max(b.left, b.left + fraction * w);
            float right = Math.min(b.right, b.left + fraction * w + segW);
            if (right <= left) return;
            float r = h * 0.5f;
            rect.set(left, b.top, right, b.bottom);
            canvas.drawRoundRect(rect, r, r, paint);
            if (motionEnabled() && (animator == null || !animator.isRunning())) {
                start();
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** Horizontal 8dp rounded progress bar with optional right-aligned tabular percentage label. */
    static final class PercentProgressRow extends LinearLayout {
        private final android.widget.ProgressBar bar;
        private final TextView pct;
        private android.animation.ObjectAnimator fillAnim;

        PercentProgressRow(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setVisibility(View.GONE);
            bar = progressBar(c);
            addView(bar, new LayoutParams(0, dp(c, 8), 1f));
            pct = text(c, "", 12f, PRIMARY);
            pct.setTypeface(uiSemiBold(c));
            pct.setFontFeatureSettings("tnum");
            pct.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            pct.setSingleLine(true);
            pct.setMinWidth(dp(c, 36));
            LayoutParams plp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            plp.setMarginStart(dp(c, 10));
            addView(pct, plp);
            pct.setVisibility(View.GONE);
        }

        void startIndeterminate() {
            if (fillAnim != null) fillAnim.cancel();
            setVisibility(View.VISIBLE);
            bar.setIndeterminate(true);
            pct.setVisibility(View.GONE);
        }

        void setProgress(int done, int total) {
            if (total <= 0) {
                startIndeterminate();
                return;
            }
            setVisibility(View.VISIBLE);
            int clamped = Math.max(0, Math.min(100, Math.round(done * 100f / total)));
            if (bar.isIndeterminate()) {
                bar.setIndeterminate(false);
                bar.setProgress(0);
            }
            if (fillAnim != null) fillAnim.cancel();
            if (motionEnabled()) {
                fillAnim = android.animation.ObjectAnimator.ofInt(bar, "progress", bar.getProgress(), clamped);
                fillAnim.setDuration(140L);
                fillAnim.setInterpolator(MOTION_STANDARD);
                fillAnim.start();
            } else {
                bar.setProgress(clamped);
            }
            pct.setText(clamped + "%");
            pct.setVisibility(View.VISIBLE);
        }

        void hide() {
            if (fillAnim != null) fillAnim.cancel();
            setVisibility(View.GONE);
            bar.setIndeterminate(false);
            bar.setProgress(0);
            pct.setVisibility(View.GONE);
        }
    }

    /** Shared 44dp rounded input field matching Sola's surface tokens. */
    public static android.widget.EditText inputField(Context c, String hint, boolean mono) {
        android.widget.EditText et = new android.widget.EditText(c);
        et.setHint(hint);
        et.setHintTextColor(MUTED);
        et.setTextColor(TEXT);
        et.setTextSize(13.5f);
        et.setSingleLine(true);
        et.setGravity(Gravity.CENTER_VERTICAL);
        if (mono) et.setTypeface(monoRegular(c));
        et.setBackground(round(c, SURFACE_HIGH, 12, 0));
        et.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        et.setMinHeight(dp(c, 44));
        et.setMinimumHeight(dp(c, 44));
        return et;
    }

    /** Calm centered empty-state placeholder with icon badge, title, and muted hint. */
    public static LinearLayout emptyState(Context c, int iconRes, String title, String subtitle) {
        LinearLayout box = column(c);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        box.setBackground(cardWash(c, 0));
        if (iconRes != 0) {
            LinearLayout badge = row(c);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(round(c, SURFACE_HIGH, 12, 0));
            ImageView iv = new ImageView(c);
            iv.setImageResource(iconRes);
            iv.setColorFilter(MUTED);
            badge.addView(iv, new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18)));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40));
            bp.bottomMargin = dp(c, 10);
            box.addView(badge, bp);
        }
        TextView tvTitle = text(c, title, 14f, TEXT);
        tvTitle.setTypeface(uiSemiBold(c));
        tvTitle.setGravity(Gravity.CENTER);
        box.addView(tvTitle);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = text(c, subtitle, 12f, MUTED);
            tvSub.setGravity(Gravity.CENTER);
            tvSub.setPadding(0, dp(c, 4), 0, 0);
            box.addView(tvSub);
        }
        return box;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Axiom 20dp Solid Outer Card Container (Material 3 surfaceContainer, zero outline) */
    public static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        l.setBackground(cardWash(c, 0));
        return l;
    }

    public static LinearLayout card(Context c, int padDp) {
        LinearLayout l = column(c);
        int padding = padDp == 12 ? 12 : 16;
        l.setPadding(dp(c, padding), dp(c, padding), dp(c, padding), dp(c, padding));
        l.setBackground(cardWash(c, 0));
        return l;
    }

    public static LinearLayout elevatedCard(Context c, int padDp, int strokeColor) {
        LinearLayout l = column(c);
        l.setPadding(dp(c, padDp), dp(c, padDp), dp(c, padDp), dp(c, padDp));
        l.setBackground(round(c, SURFACE_HIGH, 12, strokeColor));
        return l;
    }

    /** Shared visual treatment for a section or destination icon. */
    static ImageView sectionIcon(Context c, int resource, int background) {
        ImageView icon = new ImageView(c);
        icon.setImageResource(resource);
        icon.setColorFilter(TEXT);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int inset = dp(c, 7);
        icon.setPadding(inset, inset, inset, inset);
        icon.setBackground(round(c, background, 10, 0));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(c, 36), dp(c, 36));
        size.setMarginEnd(dp(c, 12));
        icon.setLayoutParams(size);
        return icon;
    }

    /** Applies the dynamic SoC/charging battery icon used on Home and Diagnostics. */
    static void applyBatteryIcon(ImageView view, double soc, boolean charging, boolean plugged) {
        if (view == null) return;
        int icon;
        int color = TEXT;
        if (charging || plugged) {
            icon = R.drawable.ic_ev_plug_type2;
            color = charging ? POSITIVE : PRIMARY;
        } else if (!Double.isFinite(soc) || soc < 0 || soc > 100) {
            icon = R.drawable.ic_khola_battery_empty;
            color = MUTED;
        } else if (soc <= 15) {
            icon = R.drawable.ic_khola_battery_alert;
            color = ERROR;
        } else if (soc <= 35) {
            icon = R.drawable.ic_khola_battery_low;
            color = WARNING;
        } else if (soc <= 65) {
            icon = R.drawable.ic_khola_battery_mid;
        } else if (soc <= 85) {
            icon = R.drawable.ic_khola_battery_high;
        } else {
            icon = R.drawable.ic_khola_battery_full;
        }
        String key = icon + ":" + color;
        if (key.equals(view.getTag())) return;
        view.setTag(key);
        view.setImageResource(icon);
        view.setColorFilter(color);
    }

    /** Applies the thermometer icon tinted based on temperature thresholds. */
    static void applyTempIcon(ImageView view, double tempC, double warnC, double errC) {
        if (view == null) return;
        int res = R.drawable.ic_temperature;
        int tint;
        if (!Double.isFinite(tempC) || tempC <= -45 || tempC >= 200) {
            tint = MUTED;
        } else if (tempC >= errC) {
            tint = ERROR;
        } else if (tempC >= warnC) {
            tint = WARNING;
        } else if (tempC >= 35.0) {
            tint = PRIMARY;
        } else {
            tint = POSITIVE;
        }
        String key = res + ":" + tint;
        if (key.equals(view.getTag())) return;
        view.setTag(key);
        view.setImageResource(res);
        view.setColorFilter(tint);
    }

    public static LinearLayout cardHeader(Context c, int iconResId, String title) {
        return cardHeader(c, iconResId, title, null);
    }

    static LinearLayout cardHeader(Context c, int iconResId, String title, View trailing) {
        return cardHeader(c, iconResId == 0 ? null : sectionIcon(c, iconResId, SURFACE_HIGH), title, trailing);
    }

    static LinearLayout cardHeader(Context c, ImageView icon, String title, View trailing) {
        LinearLayout h = row(c);
        h.setPadding(0, 0, 0, dp(c, 12));
        h.setGravity(Gravity.CENTER_VERTICAL);

        if (icon != null) h.addView(icon);
        TextView t = text(c, title, 15.5f, TEXT);
        t.setTypeface(uiSemiBold(c));
        t.setLetterSpacing(-0.015f);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        h.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (trailing != null) h.addView(trailing);
        return h;
    }

    private static final int TAG_SUB_CARD = 0x534F4C01;

    /**
     * Option B: Right-Diagonal Ambient Wash (TR_BL, fade 7%) card background.
     * Pass {@code accent == 0} for neutral cards (SURFACE_MID -> SURFACE), or a semantic color
     * (PRIMARY / WARNING / ERROR) for a subtle ~6% -> 1% -> transparent diagonal tint.
     */
    static android.graphics.drawable.Drawable cardWash(Context c, int accent) {
        if (!isDarkTheme()) {
            return round(c, SURFACE, 20, 0);
        }
        float r = dp(c, 20);
        GradientDrawable base = new GradientDrawable();
        base.setShape(GradientDrawable.RECTANGLE);
        base.setCornerRadius(r);
        if (accent == 0) {
            base.setOrientation(GradientDrawable.Orientation.TR_BL);
            base.setColors(new int[]{SURFACE_MID, SURFACE});
            return base;
        }
        base.setColor(SURFACE);
        GradientDrawable wash = new GradientDrawable(
                GradientDrawable.Orientation.TR_BL,
                new int[]{alpha(accent, 0x0F), alpha(accent, 0x03), Color.TRANSPARENT});
        wash.setShape(GradientDrawable.RECTANGLE);
        wash.setCornerRadius(r);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, wash});
    }

    /** Option B sub-card sheen (Dark Theme only); flat solid SURFACE_HIGH in Light Theme. */
    static android.graphics.drawable.Drawable subCardWash(Context c) {
        if (!isDarkTheme()) {
            return round(c, SURFACE_HIGH, 12, 0);
        }
        float r = dp(c, 12);
        GradientDrawable base = new GradientDrawable();
        base.setShape(GradientDrawable.RECTANGLE);
        base.setCornerRadius(r);
        base.setColor(SURFACE_HIGH);
        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TR_BL,
                new int[]{Color.argb(12, 255, 255, 255), Color.TRANSPARENT});
        sheen.setShape(GradientDrawable.RECTANGLE);
        sheen.setCornerRadius(r);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, sheen});
    }

    /** Applies Option B Diagonal Ambient Wash to a card and its nested {@link #subCard} tiles. */
    static void applyCardWash(ViewGroup card, int accent) {
        if (card == null) return;
        card.setBackground(cardWash(card.getContext(), accent));
        applySubCardWashRecursive(card);
    }

    private static void applySubCardWashRecursive(View view) {
        if (Boolean.TRUE.equals(view.getTag(TAG_SUB_CARD))) {
            view.setBackground(subCardWash(view.getContext()));
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applySubCardWashRecursive(vg.getChildAt(i));
            }
        }
    }

    /** Axiom 12dp Rounded Sub-Card with Option B right-diagonal sheen (zero outline). */
    public static LinearLayout subCard(Context c, String label, String value, int valColor) {
        LinearLayout box = column(c);
        box.setTag(TAG_SUB_CARD, Boolean.TRUE);
        box.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        box.setBackground(subCardWash(c));

        TextView lbl = text(c, label == null ? "" : label.toUpperCase(java.util.Locale.ROOT), 10f, DIM);
        lbl.setTypeface(uiSemiBold(c));
        lbl.setLetterSpacing(0f);
        lbl.setSingleLine(true);
        lbl.setEllipsize(android.text.TextUtils.TruncateAt.END);

        TextView val = text(c, value, 15, valColor != 0 ? valColor : TEXT);
        val.setTypeface(uiSemiBold(c));
        val.setFontFeatureSettings("tnum");
        val.setPadding(0, dp(c, 3), 0, 0);

        box.addView(lbl);
        box.addView(val);

        box.setMinimumHeight(dp(c, 58));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        box.setLayoutParams(lp);
        return box;
    }

    /** Plain colored status label (replaces legacy pill badge across the app). */
    public static TextView badge(Context c, String label, int color) {
        TextView tv = text(c, label.toUpperCase(), 10.5f, color);
        tv.setTypeface(uiSemiBold(c));
        tv.setLetterSpacing(0.05f);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setSingleLine(true);
        return tv;
    }

    /** Plain colored status label (replaces legacy chip/pin across the app). */
    public static TextView pin(Context c, String text, int color) {
        TextView tv = text(c, text.toUpperCase(), 10.5f, color);
        tv.setTypeface(uiSemiBold(c));
        tv.setLetterSpacing(0.05f);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setSingleLine(true);
        return tv;
    }

    /** Material 3 Severity Pin */
    public static TextView severityPin(Context c, String severity) {
        int color;
        if ("CRITICAL".equalsIgnoreCase(severity)) {
            color = ERROR;
        } else if ("WARNING".equalsIgnoreCase(severity) || "WARN".equalsIgnoreCase(severity)) {
            color = WARNING;
        } else {
            color = PRIMARY;
        }
        return pin(c, severity, color);
    }

    /** Plain colored component label (e.g. BMS, MCU, MOTOR, VCU). */
    public static TextView componentPin(Context c, String comp) {
        TextView tv = text(c, comp.toUpperCase(), 10.5f, TEXT);
        tv.setTypeface(uiSemiBold(c));
        tv.setLetterSpacing(0.05f);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setSingleLine(true);
        return tv;
    }

    /** Interface for query changes in Material 3 Search Bar */
    public interface SearchCallback {
        void onQuery(String query);
    }

    /**
     * Material 3 Search Bar with leading search vector icon,
     * smooth rounded container, and trailing clear button.
     */
    public static LinearLayout searchBar(Context c, String hint, SearchCallback callback) {
        return searchBar(c, callback, hint);
    }

    /** Search field with a restrained rotating hint and debounced result updates. */
    public static LinearLayout searchBar(Context c, SearchCallback callback, String... hints) {
        String[] shownHints = hints == null || hints.length == 0
                ? new String[]{"Search"} : hints;
        LinearLayout container = row(c);
        container.setPadding(dp(c, 14), dp(c, 4), dp(c, 12), dp(c, 4));
        container.setBackground(round(c, SURFACE_HIGH, 12, 0));
        container.setMinimumHeight(dp(c, 48));

        ImageView searchIcon = new ImageView(c);
        searchIcon.setImageResource(R.drawable.ic_search);
        searchIcon.setColorFilter(MUTED);
        LinearLayout.LayoutParams sip = new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20));
        sip.rightMargin = dp(c, 10);
        container.addView(searchIcon, sip);

        android.widget.EditText input = new android.widget.EditText(c);
        input.setHint(shownHints[0]);
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setTextSize(13.5f);
        input.setSingleLine(true);
        input.setBackground(null);
        input.setPadding(0, dp(c, 8), 0, dp(c, 8));
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        container.addView(input, ip);

        ImageView clearIcon = new ImageView(c);
        clearIcon.setImageResource(R.drawable.ic_close);
        clearIcon.setColorFilter(MUTED);
        clearIcon.setVisibility(View.GONE);
        clearIcon.setContentDescription("Clear search");
        clearIcon.setFocusable(true);
        LinearLayout.LayoutParams cip = new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20));
        container.addView(clearIcon, cip);

        clearIcon.setOnClickListener(v -> {
            input.setText("");
        });

        android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable[] pendingSearch = new Runnable[1];
        int[] hintIndex = {0};
        Runnable[] cycleHint = new Runnable[1];
        cycleHint[0] = () -> {
            if (!container.isAttachedToWindow()) return;
            boolean canCycle = shownHints.length > 1 && input.getText().length() == 0
                    && motionEnabled() && !touchExplorationEnabled(c);
            if (canCycle) {
                input.animate().cancel();
                input.animate()
                        .alpha(0.35f)
                        .translationY(-dp(c, 2))
                        .setDuration(90L)
                        .withEndAction(() -> {
                            if (input.getText().length() != 0 || !input.isAttachedToWindow()) {
                                input.setAlpha(1f);
                                input.setTranslationY(0f);
                                return;
                            }
                            hintIndex[0] = (hintIndex[0] + 1) % shownHints.length;
                            input.setHint(shownHints[hintIndex[0]]);
                            input.setTranslationY(dp(c, 2));
                            input.animate()
                                    .alpha(1f)
                                    .translationY(0f)
                                    .setDuration(MOTION_SHORT_MS)
                                    .setInterpolator(MOTION_STANDARD)
                                    .start();
                        })
                        .start();
            }
            if (input.getText().length() == 0) {
                handler.postDelayed(cycleHint[0], 3000L);
            }
        };

        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s != null ? s.toString() : "";
                clearIcon.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                input.animate().cancel();
                input.setAlpha(1f);
                input.setTranslationY(0f);
                handler.removeCallbacks(cycleHint[0]);
                if (q.isEmpty() && container.isAttachedToWindow() && shownHints.length > 1
                        && motionEnabled() && !touchExplorationEnabled(c)) {
                    handler.postDelayed(cycleHint[0], 2200L);
                }
                if (pendingSearch[0] != null) handler.removeCallbacks(pendingSearch[0]);
                if (callback != null) {
                    pendingSearch[0] = () -> callback.onQuery(q);
                    handler.postDelayed(pendingSearch[0], 120L);
                }
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {}
        });

        container.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                handler.removeCallbacks(cycleHint[0]);
                if (shownHints.length > 1 && motionEnabled() && !touchExplorationEnabled(c)) {
                    handler.postDelayed(cycleHint[0], 2200L);
                }
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                handler.removeCallbacks(cycleHint[0]);
                if (pendingSearch[0] != null) handler.removeCallbacks(pendingSearch[0]);
                input.animate().cancel();
                input.setAlpha(1f);
                input.setTranslationY(0f);
            }
        });

        return container;
    }

    private static boolean touchExplorationEnabled(Context c) {
        android.view.accessibility.AccessibilityManager manager =
                (android.view.accessibility.AccessibilityManager) c.getSystemService(
                        Context.ACCESSIBILITY_SERVICE);
        return manager != null && manager.isTouchExplorationEnabled();
    }

    public static ScrollView page(Context c) {
        ScrollView s = new ScrollView(c);
        s.setFillViewport(true);
        s.setBackgroundColor(BG);
        LinearLayout body = column(c);
        body.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 24));
        s.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return s;
    }

    public static LinearLayout body(ScrollView page) {
        return (LinearLayout) page.getChildAt(0);
    }

    /** A titled outer card with directly accessible destinations. */
    static final class RouteGroup extends LinearLayout {
        private final LinearLayout rows;

        RouteGroup(Context c, String title) {
            super(c);
            setOrientation(VERTICAL);
            int inset = dp(c, 12);
            setPadding(inset, inset, inset, inset);
            setBackground(cardWash(c, 0));
            TextView heading = text(c, title, 16, TEXT);
            heading.setTypeface(uiSemiBold(c));
            heading.setPadding(dp(c, 4), 0, 0, dp(c, 10));
            if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            addView(heading);
            rows = column(c);
            addView(rows);
        }

        void link(int icon, String title, String detail, Runnable open) {
            Context c = getContext();
            rows.addView(new RouteRow(c, icon, title, detail, open));
        }
    }

    static android.app.AlertDialog.Builder dialog(Context c) {
        return new android.app.AlertDialog.Builder(c, isDarkTheme() ? R.style.SolaDialogDark : R.style.SolaDialogLight);
    }

    /** Modern Sola-styled confirmation dialog with rounded card and equal button row. */
    public static android.app.AlertDialog confirmDialog(
            Context c, String title, CharSequence message,
            String negativeLabel, String positiveLabel,
            boolean destructive, Runnable onConfirm) {
        LinearLayout card = column(c);
        int padH = dp(c, 22);
        card.setPadding(padH, dp(c, 22), padH, dp(c, 20));
        card.setBackground(cardWash(c, 0));

        TextView tvTitle = text(c, title, 18f, TEXT);
        tvTitle.setTypeface(uiSemiBold(c));
        card.addView(tvTitle);

        if (message != null && message.length() > 0) {
            TextView tvMsg = text(c, message, 13.5f, MUTED);
            tvMsg.setLineSpacing(0, 1.3f);
            tvMsg.setPadding(0, dp(c, 10), 0, dp(c, 18));
            card.addView(tvMsg);
        } else {
            card.addView(space(c, 16));
        }

        android.app.AlertDialog dlg = dialog(c).setView(card).create();
        android.view.Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        }

        LinearLayout btnRow = row(c);
        Button cancel = button(c, negativeLabel, v -> dlg.dismiss());
        Button confirm = destructive
                ? danger(c, positiveLabel, v -> {
                    dlg.dismiss();
                    if (onConfirm != null) onConfirm.run();
                })
                : accent(c, positiveLabel, v -> {
                    dlg.dismiss();
                    if (onConfirm != null) onConfirm.run();
                });
        btnRow.addView(cancel, new LinearLayout.LayoutParams(0, dp(c, 44), 1f));
        View gap = new View(c);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 10), 1));
        btnRow.addView(gap);
        btnRow.addView(confirm, new LinearLayout.LayoutParams(0, dp(c, 44), 1f));
        card.addView(btnRow);

        dlg.show();
        return dlg;
    }

    /** Modern single-action informational/error dialog using Sola rounded card styling. */
    public static android.app.AlertDialog infoDialog(Context c, String title, CharSequence message, String buttonLabel) {
        LinearLayout card = column(c);
        int padH = dp(c, 22);
        card.setPadding(padH, dp(c, 22), padH, dp(c, 20));
        card.setBackground(cardWash(c, 0));

        TextView tvTitle = text(c, title, 18f, TEXT);
        tvTitle.setTypeface(uiSemiBold(c));
        card.addView(tvTitle);

        if (message != null && message.length() > 0) {
            TextView tvMsg = text(c, message, 13.5f, MUTED);
            tvMsg.setLineSpacing(0, 1.3f);
            tvMsg.setPadding(0, dp(c, 10), 0, dp(c, 18));
            card.addView(tvMsg);
        } else {
            card.addView(space(c, 16));
        }

        android.app.AlertDialog dlg = dialog(c).setView(card).create();
        android.view.Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        }
        Button ok = accent(c, buttonLabel, v -> dlg.dismiss());
        card.addView(ok, new LinearLayout.LayoutParams(-1, dp(c, 44)));
        dlg.show();
        return dlg;
    }

    /** Action descriptor for {@link #actionMenu}. */
    public static final class MenuItem {
        final int iconRes;
        final String label;
        final boolean destructive;
        final Runnable action;

        public MenuItem(int iconRes, String label, boolean destructive, Runnable action) {
            this.iconRes = iconRes;
            this.label = label;
            this.destructive = destructive;
            this.action = action;
        }
    }

    /** Modern Sola-themed floating popup menu replacing Android's dark Holo PopupMenu. */
    public static void actionMenu(Context c, View anchor, MenuItem... items) {
        LinearLayout panel = column(c);
        int pad = dp(c, 6);
        panel.setPadding(pad, pad, pad, pad);
        panel.setBackground(round(c, SURFACE, 20, LINE));
        panel.setElevation(dp(c, 10));

        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                panel, dp(c, 224), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(c, 10));

        for (MenuItem item : items) {
            int fg = item.destructive ? ERROR : TEXT;
            LinearLayout r = row(c);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(c, 44));
            r.setPadding(dp(c, 12), dp(c, 8), dp(c, 14), dp(c, 8));
            r.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(alpha(item.destructive ? ERROR : TEXT, 0x14)),
                    null, round(c, Color.WHITE, 10, 0)));
            if (item.iconRes != 0) {
                ImageView iv = new ImageView(c);
                iv.setImageResource(item.iconRes);
                iv.setColorFilter(item.destructive ? ERROR : MUTED);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18));
                ip.setMarginEnd(dp(c, 12));
                r.addView(iv, ip);
            }
            TextView tv = text(c, item.label, 13.5f, fg);
            tv.setTypeface(uiMedium(c));
            tv.setSingleLine(true);
            r.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
            r.setOnClickListener(v -> {
                popup.dismiss();
                if (item.action != null) item.action.run();
            });
            panel.addView(r);
        }

        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int screenW = c.getResources().getDisplayMetrics().widthPixels;
        int margin = dp(c, 12);
        int menuW = Math.min(dp(c, 224), screenW - margin * 2);
        popup.setWidth(menuW);
        int desiredLeft = loc[0] + anchor.getWidth() - menuW;
        int clampedLeft = Math.max(margin, Math.min(desiredLeft, screenW - margin - menuW));
        int xOff = clampedLeft - loc[0];
        int yOff = dp(c, 6);

        panel.setAlpha(0f);
        panel.setScaleX(0.95f);
        panel.setScaleY(0.95f);
        panel.setPivotX(menuW);
        panel.setPivotY(0f);
        popup.showAsDropDown(anchor, xOff, yOff);
        panel.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(120L)
                .setInterpolator(MOTION_STANDARD)
                .start();
    }

    static void reviewVehicleChange(Context c, Conn conn, String title, String impact, String action,
                                    java.util.function.Consumer<dev.sola.core.Rpc> approved) {
        dev.sola.core.Rpc target = conn.rpc();
        if (target == null) return;
        confirmDialog(c, title, impact + "\n\nScooter · " + conn.target(),
                "Cancel", "Continue", false, () -> {
                    if (conn.rpc() != target) return;
                    confirmDialog(c, "Confirm " + title.toLowerCase(java.util.Locale.ROOT),
                            "Apply this change to the connected scooter?",
                            "Cancel", action, true, () -> {
                                if (conn.rpc() == target) approved.accept(target);
                                else toast(c, "Scooter connection changed", ToastKind.WARNING);
                            });
                });
    }

    private static final class RouteRow extends LinearLayout {
        RouteRow(Context c, int icon, String title, String detail, Runnable open) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(c, detail.isEmpty() ? 52 : 60));
            setPadding(dp(c, 4), dp(c, 6), dp(c, 4), dp(c, 6));
            setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(alpha(PRIMARY, 0x24)),
                    null, round(c, Color.WHITE, 0, 0)));
            addView(sectionIcon(c, icon, SURFACE_HIGH));
            LinearLayout labels = column(c);
            TextView name = text(c, title, 15, TEXT);
            name.setTypeface(uiMedium(c));
            labels.addView(name);
            if (!detail.isEmpty()) {
                TextView subtitle = text(c, detail, 12, MUTED);
                labels.addView(subtitle);
            }
            addView(labels, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            ImageView chevron = new ImageView(c);
            chevron.setImageResource(R.drawable.expand_circle_right_24);
            chevron.setColorFilter(MUTED);
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(chevron, new LayoutParams(dp(c, 18), dp(c, 18)));
            setFocusable(true);
            setOnClickListener(v -> open.run());
        }
    }

    public static void set(TextView v, CharSequence s) {
        CharSequence cleaned = cleanCopy(s);
        if (!android.text.TextUtils.equals(cleaned, v.getText())) {
            v.setText(cleaned);
        }
    }

    /**
     * Updates a changing metric without moving surrounding content. The short opacity/position
     * settle makes a new reading perceptible while remaining quiet during continuous telemetry.
     */
    static void setAnimated(TextView view, CharSequence value) {
        CharSequence cleaned = cleanCopy(value);
        if (android.text.TextUtils.equals(cleaned, view.getText())) return;
        boolean canAnimate = motionEnabled() && view.isLaidOut()
                && view.getText() != null && view.getText().length() > 0;
        view.animate().cancel();
        view.setText(cleaned);
        if (!canAnimate) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        view.setAlpha(0.72f);
        view.setTranslationY(dp(view.getContext(), 1));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(MOTION_SHORT_MS)
                .setInterpolator(MOTION_STANDARD)
                .start();
    }

    /** Reveals newly created content with a small vertical settle and optional stagger. */
    static void reveal(View view, long delayMs) {
        view.animate().cancel();
        if (!motionEnabled()) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        view.setAlpha(0.82f);
        view.setTranslationY(dp(view.getContext(), 7));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.max(0L, delayMs))
                .setDuration(MOTION_PAGE_MS)
                .setInterpolator(MOTION_STANDARD)
                .start();
    }

    /** One-level navigation transition: details arrive from the right, their parent from left. */
    static void slideIn(View view, boolean forward) {
        view.animate().cancel();
        if (!motionEnabled()) {
            view.setAlpha(1f);
            view.setTranslationX(0f);
            return;
        }
        view.setAlpha(0.88f);
        view.setTranslationX(dp(view.getContext(), forward ? 12 : -12));
        view.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(MOTION_PAGE_MS)
                .setInterpolator(MOTION_STANDARD)
                .start();
    }

    /** Restrained confirmation used for a selected destination or a newly verified connection. */
    static void confirm(View view) {
        haptic(view);
        view.animate().cancel();
        if (!motionEnabled()) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setAlpha(1f);
            return;
        }
        view.setScaleX(0.94f);
        view.setScaleY(0.94f);
        view.setAlpha(0.78f);
        view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(MOTION_PAGE_MS)
                .setInterpolator(MOTION_STANDARD)
                .start();
    }

    /** Smoothly expands/collapses a card's detail container and rotates its disclosure chevron. */
    static void animateExpand(ViewGroup card, View details, ImageView chevron, boolean expand) {
        if (card != null && motionEnabled() && card.isLaidOut() && card.getParent() instanceof ViewGroup) {
            android.transition.TransitionSet set = new android.transition.TransitionSet()
                    .setOrdering(android.transition.TransitionSet.ORDERING_TOGETHER)
                    .addTransition(new android.transition.ChangeBounds().setDuration(190L))
                    .addTransition(new android.transition.Fade(expand
                            ? android.transition.Fade.IN : android.transition.Fade.OUT).setDuration(140L))
                    .setInterpolator(MOTION_STANDARD);
            android.transition.TransitionManager.beginDelayedTransition((ViewGroup) card.getParent(), set);
        }
        details.setVisibility(expand ? View.VISIBLE : View.GONE);
        if (chevron != null) {
            chevron.animate().cancel();
            if (!motionEnabled()) {
                chevron.setRotation(expand ? 180f : 0f);
            } else {
                chevron.animate()
                        .rotation(expand ? 180f : 0f)
                        .setDuration(190L)
                        .setInterpolator(MOTION_STANDARD)
                        .start();
            }
        }
    }

    /** Morphs a copy icon button to a green checkmark briefly, then restores its original icon. */
    static void flashCopyIcon(ImageView btn, int originalRes, int originalTint) {
        if (btn == null) return;
        haptic(btn);
        Object oldTask = btn.getTag(R.id.copy_flash_tag);
        if (oldTask instanceof Runnable) btn.removeCallbacks((Runnable) oldTask);
        btn.animate().cancel();
        if (!motionEnabled()) {
            btn.setImageResource(R.drawable.ic_check);
            btn.setColorFilter(POSITIVE);
        } else {
            btn.animate().scaleX(0.65f).scaleY(0.65f).alpha(0.3f).setDuration(70L).withEndAction(() -> {
                btn.setImageResource(R.drawable.ic_check);
                btn.setColorFilter(POSITIVE);
                btn.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150L)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.0f))
                        .start();
            }).start();
        }
        Runnable revert = () -> {
            btn.animate().cancel();
            if (!motionEnabled()) {
                btn.setImageResource(originalRes);
                btn.setColorFilter(originalTint);
                return;
            }
            btn.animate().scaleX(0.7f).scaleY(0.7f).alpha(0.3f).setDuration(70L).withEndAction(() -> {
                btn.setImageResource(originalRes);
                btn.setColorFilter(originalTint);
                btn.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(130L).start();
            }).start();
        };
        btn.setTag(R.id.copy_flash_tag, revert);
        btn.postDelayed(revert, 1400L);
    }

    /** Briefly flips a Copy text/button label to "Copied" in POSITIVE green, then restores it. */
    static void flashCopyLabel(TextView btn, String originalLabel, int originalColor) {
        if (btn == null) return;
        haptic(btn);
        Object oldTask = btn.getTag(R.id.copy_flash_tag);
        if (oldTask instanceof Runnable) btn.removeCallbacks((Runnable) oldTask);
        btn.setText("Copied");
        btn.setTextColor(POSITIVE);
        if (motionEnabled()) {
            btn.animate().cancel();
            btn.setScaleX(0.93f);
            btn.setScaleY(0.93f);
            btn.animate().scaleX(1f).scaleY(1f).setDuration(140L)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.8f))
                    .start();
        }
        Runnable revert = () -> {
            btn.setText(originalLabel);
            btn.setTextColor(originalColor);
        };
        btn.setTag(R.id.copy_flash_tag, revert);
        btn.postDelayed(revert, 1400L);
    }

    static boolean motionEnabled() {
        return android.animation.ValueAnimator.areAnimatorsEnabled();
    }

    /** Key-value row for tables */
    public static final class Kv extends LinearLayout {
        public final TextView value;

        public Kv(Context c, String label) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(c, 6), dp(c, 8), dp(c, 6), dp(c, 8));
            TextView key = text(c, label == null ? "" : label, 13f, MUTED);
            key.setTypeface(uiRegular(c));
            addView(key, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.50f));
            value = text(c, DASH, 13f, TEXT);
            value.setTypeface(uiSemiBold(c));
            value.setFontFeatureSettings("tnum");
            value.setGravity(Gravity.END);
            addView(value, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.50f));
        }

        /** Inset the row to align with the content padding of an adjacent sub-card grid. */
        public Kv inset(int horizontalDp) {
            int horizontal = Ui.dp(getContext(), horizontalDp);
            setPadding(horizontal, getPaddingTop(), horizontal, getPaddingBottom());
            return this;
        }

        public Kv set(String s) {
            value.setText(s);
            value.setTextColor(TEXT);
            return this;
        }

        public Kv set(String s, int color) {
            value.setText(s);
            value.setTextColor(color);
            return this;
        }

        /** Adds a subtle right arrow beside the label and makes the row jump to another page. */
        public Kv link(Runnable open) {
            if (open == null) return this;
            Context c = getContext();
            TextView key = (TextView) getChildAt(0);
            removeViewAt(0);
            LinearLayout labelWrap = row(c);
            labelWrap.setGravity(Gravity.CENTER_VERTICAL);
            labelWrap.addView(key, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            ImageView chevron = new ImageView(c);
            chevron.setImageResource(R.drawable.expand_circle_right_24);
            chevron.setColorFilter(MUTED);
            LayoutParams clp = new LayoutParams(dp(c, 16), dp(c, 16));
            clp.setMarginStart(dp(c, 5));
            labelWrap.addView(chevron, clp);
            addView(labelWrap, 0, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.46f));
            setBackground(rippleRound(c, android.graphics.Color.TRANSPARENT, 10, alpha(PRIMARY, 0x20)));
            setClickable(true);
            setFocusable(true);
            setOnClickListener(v -> {
                haptic(v);
                open.run();
            });
            return this;
        }
    }

    /** Stat tile */
    public static final class Stat extends LinearLayout {
        public final TextView value;
        public final TextView unit;

        public Stat(Context c, String label) {
            super(c);
            setOrientation(VERTICAL);
            setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
            setBackground(subCardWash(c));

            TextView key = text(c, label.toUpperCase(), 9, MUTED);
            key.setTypeface(uiSemiBold(c));
            key.setLetterSpacing(0f);
            addView(key);

            LinearLayout line = row(c);
            line.setPadding(0, dp(c, 2), 0, 0);
            value = text(c, DASH, 18, TEXT);
            value.setTypeface(uiSemiBold(c));
            value.setFontFeatureSettings("tnum");
            line.addView(value);

            unit = text(c, "", 11, MUTED);
            LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            up.leftMargin = dp(c, 4);
            line.addView(unit, up);
            addView(line);
        }

        public Stat set(String text) {
            Ui.set(value, text);
            return this;
        }

        public Stat set(String text, int color) {
            set(text);
            if (value.getCurrentTextColor() != color) {
                value.setTextColor(color);
            }
            return this;
        }

        public Stat unit(String text) {
            Ui.set(unit, text);
            return this;
        }
    }

    public static LinearLayout statRow(Context c, View left, View right) {
        LinearLayout r = row(c);
        r.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        r.addView(left, lp);
        if (right != null) {
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            rp.leftMargin = dp(c, 8);
            r.addView(right, rp);
        }
        return r;
    }

    public static Button pillButton(Context ctx, String text, int bgColor, int textColor, View.OnClickListener onClick) {
        Button btn = new Button(ctx);
        btn.setText(cleanCopy(text));
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setTypeface(uiSemiBold(ctx));
        btn.setTransformationMethod(null);
        btn.setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8));
        btn.setBackground(rippleRound(ctx, bgColor, 10, alpha(textColor, 0x20)));
        btn.setMinHeight(dp(ctx, 32));
        btn.setMinimumHeight(dp(ctx, 32));
        if (onClick != null) btn.setOnClickListener(onClick);
        return btn;
    }

    // --------------------------------------------------------- khOLA-style toast

    public static void confirmSlider(android.app.Activity activity,
                                     String title,
                                     String badgeLabel,
                                     String warningText,
                                     String slideHint,
                                     String readyHint,
                                     int accent,
                                     View extraPanel,
                                     java.util.function.BooleanSupplier canRun,
                                     Runnable approved) {
        LinearLayout content = column(activity);
        int padH = dp(activity, 22);
        content.setPadding(padH, dp(activity, 22), padH, dp(activity, 20));
        content.setBackground(cardWash(activity, 0));

        TextView tvTitle = text(activity, title, 18f, TEXT);
        tvTitle.setTypeface(uiSemiBold(activity));
        tvTitle.setPadding(0, 0, 0, dp(activity, 10));
        content.addView(tvTitle);

        if (badgeLabel != null && !badgeLabel.isEmpty()) {
            LinearLayout badgeRow = row(activity);
            badgeRow.addView(protocolBadge(activity, badgeLabel, accent));
            content.addView(badgeRow);
        }

        if (extraPanel != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(activity, 12);
            content.addView(extraPanel, lp);
        }

        TextView warning = text(activity, warningText, 13f, MUTED);
        warning.setLineSpacing(0, 1.25f);
        warning.setPadding(0, dp(activity, 12), 0, dp(activity, 14));
        content.addView(warning);

        int ballColor = accent == ERROR ? ERROR : PRIMARY;
        int glyphColor = ballColor == ERROR ? 0xFFFFFFFF : ACCENT_TEXT;
        SwipeConfirmView swipe = new SwipeConfirmView(activity, slideHint, readyHint, ballColor, glyphColor);
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 60));
        trackLp.bottomMargin = dp(activity, 12);
        content.addView(swipe, trackLp);

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(content, new android.widget.ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        android.app.AlertDialog dialog = dialog(activity).setView(scroll).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        Button cancelBtn = button(activity, "Cancel", v -> dialog.dismiss());
        content.addView(cancelBtn, new LinearLayout.LayoutParams(-1, dp(activity, 44)));

        swipe.setOnConfirm(() -> {
            dialog.dismiss();
            if (canRun != null && !canRun.getAsBoolean()) {
                toast(activity, "Scooter connection changed", ToastKind.WARNING);
                return;
            }
            approved.run();
        });
        dialog.show();
    }

    /** Compact precondition row with right-aligned toast-style check/cross badge. */
    static LinearLayout conditionRow(Context c, String label, boolean ok) {
        LinearLayout row = row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = text(c, label, 13f, ok ? TEXT : ERROR);
        tv.setTypeface(uiMedium(c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(tv, lp);
        int bg = ok ? alpha(PRIMARY, 0x22) : alpha(ERROR, 0x24);
        int fg = ok ? PRIMARY : ERROR;
        ToastBadgeView icon = new ToastBadgeView(c, ok ? ToastKind.SUCCESS : ToastKind.ERROR, bg, fg);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20));
        ilp.leftMargin = dp(c, 10);
        row.addView(icon, ilp);
        return row;
    }

    /** khOLA-grade custom pill swipe-to-confirm track with trailing fill, fading label, and 50dp knob. */
    static final class SwipeConfirmView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private final android.graphics.Path chevronPath = new android.graphics.Path();

        private final String slideHint;
        private final String readyHint;
        private final int accentColor;
        private final int insetPx;
        private final int thumbSizePx;

        private float dragX;
        private float touchStartX;
        private float dragStartX;
        private boolean dragging;
        private boolean armedHaptic;
        private boolean dispatched;
        private ValueAnimator snapAnim;
        private Runnable onConfirm;

        SwipeConfirmView(Context c, String slideHint, String readyHint, int ballColor, int glyphColor) {
            super(c);
            this.slideHint = slideHint == null ? "Slide to confirm" : slideHint;
            this.readyHint = readyHint == null ? "Release to confirm" : readyHint;
            this.accentColor = ballColor;
            this.insetPx = dp(c, 5);
            this.thumbSizePx = dp(c, 50);

            trackPaint.setColor(SURFACE_HIGH);
            fillPaint.setColor(alpha(ballColor, 0x26));
            thumbPaint.setColor(ballColor);
            chevronPaint.setColor(glyphColor);
            chevronPaint.setStyle(Paint.Style.STROKE);
            chevronPaint.setStrokeWidth(dp(c, 2));
            chevronPaint.setStrokeCap(Paint.Cap.ROUND);
            chevronPaint.setStrokeJoin(Paint.Join.ROUND);

            textPaint.setTypeface(uiSemiBold(c));
            textPaint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 13f, c.getResources().getDisplayMetrics()));
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        void setOnConfirm(Runnable onConfirm) {
            this.onConfirm = onConfirm;
        }

        private float maxDrag() {
            return Math.max(0f, getWidth() - thumbSizePx - insetPx * 2f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float r = h * 0.5f;
            trackRect.set(0, 0, w, h);
            canvas.drawRoundRect(trackRect, r, r, trackPaint);

            float max = maxDrag();
            float fraction = max > 0f ? Math.max(0f, Math.min(1f, dragX / max)) : 0f;
            float thumbLeft = insetPx + dragX;
            float thumbRight = thumbLeft + thumbSizePx;
            float cx = (thumbLeft + thumbRight) * 0.5f;
            float cy = h * 0.5f;

            // Clipped trailing accent fill matching khOLA SwipeToConfirm.
            if (fraction > 0.01f) {
                canvas.save();
                android.graphics.Path clip = new android.graphics.Path();
                clip.addRoundRect(trackRect, r, r, android.graphics.Path.Direction.CW);
                canvas.clipPath(clip);
                fillRect.set(0, 0, Math.min(w, thumbRight + insetPx * 0.5f), h);
                canvas.drawRoundRect(fillRect, r, r, fillPaint);
                canvas.restore();
            }

            // Label smoothly fades out while dragging, then shows readyHint once armed.
            boolean armed = fraction >= 0.80f;
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float textY = cy - (fm.ascent + fm.descent) * 0.5f;
            float textX = w * 0.5f + (armed ? 0f : thumbSizePx * 0.16f);
            if (armed) {
                textPaint.setColor(accentColor);
                textPaint.setAlpha(255);
                canvas.drawText(readyHint, w * 0.5f - thumbSizePx * 0.12f, textY, textPaint);
            } else {
                float fade = Math.max(0f, Math.min(1f, 1f - fraction * 1.45f));
                textPaint.setColor(MUTED);
                textPaint.setAlpha(Math.round(255f * fade));
                if (fade > 0.02f) canvas.drawText(slideHint, textX, textY, textPaint);
            }

            // 50dp circular thumb with crisp static ">>" chevrons.
            float thumbR = thumbSizePx * 0.5f;
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
            float ch = thumbR * 0.25f;
            float cw = thumbR * 0.16f;
            float gap = thumbR * 0.23f;
            float sx = cx - gap * 0.5f - cw * 0.5f;
            drawChevron(canvas, sx, cy, cw, ch);
            drawChevron(canvas, sx + gap, cy, cw, ch);
        }

        private void drawChevron(Canvas canvas, float x, float cy, float w, float h) {
            chevronPath.reset();
            chevronPath.moveTo(x, cy - h);
            chevronPath.lineTo(x + w, cy);
            chevronPath.lineTo(x, cy + h);
            canvas.drawPath(chevronPath, chevronPaint);
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            if (dispatched || !isEnabled()) return false;
            float max = maxDrag();
            if (max <= 0f) return false;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    float thumbLeft = insetPx + dragX;
                    float thumbRight = thumbLeft + thumbSizePx;
                    // Only grab when pressing near the circular thumb (no accidental jump on bar tap).
                    if (e.getX() < thumbLeft - dp(getContext(), 12)
                            || e.getX() > thumbRight + dp(getContext(), 20)) {
                        return false;
                    }
                    if (snapAnim != null) snapAnim.cancel();
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    touchStartX = e.getX();
                    dragStartX = dragX;
                    dragging = true;
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (!dragging) return false;
                    dragX = Math.max(0f, Math.min(max, dragStartX + (e.getX() - touchStartX)));
                    boolean armed = dragX >= max * 0.80f;
                    if (armed && !armedHaptic) {
                        confirm(this);
                        armedHaptic = true;
                    } else if (!armed) {
                        armedHaptic = false;
                    }
                    invalidate();
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (!dragging) return false;
                    dragging = false;
                    if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            && dragX >= max * 0.80f) {
                        dispatched = true;
                        animateTo(max, 90L, () -> {
                            if (onConfirm != null) onConfirm.run();
                        });
                    } else {
                        armedHaptic = false;
                        animateTo(0f, 180L, null);
                    }
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        private void animateTo(float target, long durationMs, Runnable after) {
            if (snapAnim != null) snapAnim.cancel();
            snapAnim = ValueAnimator.ofFloat(dragX, target);
            snapAnim.setDuration(durationMs);
            snapAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
            snapAnim.addUpdateListener(a -> {
                dragX = (Float) a.getAnimatedValue();
                invalidate();
            });
            if (after != null) {
                snapAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator animation) {
                        after.run();
                    }
                });
            }
            snapAnim.start();
        }
    }

    public enum ToastKind { SUCCESS, INFO, WARNING, ERROR }

    private static final String TOAST_TAG = "sola_toast_pill";
    private static final android.os.Handler TOAST_HANDLER = new android.os.Handler(android.os.Looper.getMainLooper());
    private static Runnable pendingToastDismiss;

    public static void toast(Context c, String message) {
        toast(c, message, inferToastKind(message), false);
    }

    public static void toast(Context c, String message, ToastKind kind) {
        toast(c, message, kind, kind == ToastKind.ERROR);
    }

    public static void toast(Context c, String message, ToastKind kind, boolean longDuration) {
        if (c == null || message == null) return;
        String clean = cleanCopy(message).toString().trim();
        if (clean.isEmpty()) return;
        if (!(c instanceof android.app.Activity)) {
            android.widget.Toast.makeText(c, clean,
                    longDuration ? android.widget.Toast.LENGTH_LONG : android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        android.app.Activity activity = (android.app.Activity) c;
        TOAST_HANDLER.post(() -> showOverlayToast(activity, clean, kind == null ? ToastKind.INFO : kind, longDuration));
    }

    private static ToastKind inferToastKind(String msg) {
        String s = msg.toLowerCase(java.util.Locale.US);
        if (s.contains("fail") || s.contains("error") || s.contains("invalid")
                || s.contains("unable") || s.contains("unavailable") || s.contains("rejected")) {
            return ToastKind.ERROR;
        }
        if (s.contains("warn") || s.contains("mismatch") || s.contains("changed")
                || s.contains("required") || s.contains("park") || s.contains("no ")) {
            return ToastKind.WARNING;
        }
        if (s.contains("saved") || s.contains("copied") || s.contains("cleared")
                || s.contains("restored") || s.contains("complete") || s.contains("exported")
                || s.contains("up to date") || s.contains("success")) {
            return ToastKind.SUCCESS;
        }
        return ToastKind.INFO;
    }

    private static void showOverlayToast(android.app.Activity activity, String message,
                                         ToastKind kind, boolean longDuration) {
        if (activity.isFinishing()) return;
        if (android.os.Build.VERSION.SDK_INT >= 17 && activity.isDestroyed()) return;
        ViewGroup host = activity.findViewById(android.R.id.content);
        if (!(host instanceof android.widget.FrameLayout)) {
            android.widget.Toast.makeText(activity, message,
                    longDuration ? android.widget.Toast.LENGTH_LONG : android.widget.Toast.LENGTH_SHORT).show();
            return;
        }

        if (pendingToastDismiss != null) {
            TOAST_HANDLER.removeCallbacks(pendingToastDismiss);
            pendingToastDismiss = null;
        }
        View existing = host.findViewWithTag(TOAST_TAG);
        if (existing != null) {
            existing.animate().cancel();
            host.removeView(existing);
        }

        int badgeBg;
        int glyphColor;
        switch (kind) {
            case SUCCESS:
                badgeBg = PRIMARY;
                glyphColor = ACCENT_TEXT;
                break;
            case ERROR:
                badgeBg = ERROR;
                glyphColor = 0xFFFFFFFF;
                break;
            case WARNING:
                badgeBg = WARNING;
                glyphColor = 0xFF1E1400;
                break;
            default:
                badgeBg = alpha(PRIMARY, 0x22);
                glyphColor = PRIMARY;
                break;
        }

        LinearLayout pill = new LinearLayout(activity);
        pill.setTag(TOAST_TAG);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(activity, 14), dp(activity, 9), dp(activity, 20), dp(activity, 9));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(SURFACE_HIGH);
        bg.setCornerRadius(dp(activity, 999));
        bg.setStroke(dp(activity, 1), alpha(LINE, 0x80));
        pill.setBackground(bg);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            pill.setElevation(dp(activity, 10));
        }

        ToastBadgeView badge = new ToastBadgeView(activity, kind, badgeBg, glyphColor);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(activity, 26), dp(activity, 26));
        pill.addView(badge, blp);

        TextView tv = new TextView(activity);
        tv.setText(message);
        tv.setTextColor(TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tv.setTypeface(uiSemiBold(activity));
        tv.setIncludeFontPadding(false);
        tv.setMaxLines(2);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(activity, 12);
        pill.addView(tv, tlp);

        android.widget.FrameLayout.LayoutParams flp = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        flp.bottomMargin = dp(activity, 92);
        flp.leftMargin = dp(activity, 20);
        flp.rightMargin = dp(activity, 20);

        pill.setAlpha(0f);
        pill.setTranslationY(dp(activity, 14));
        host.addView(pill, flp);
        pill.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();

        Runnable dismiss = () -> {
            if (pill.getParent() == null) return;
            pill.animate()
                    .alpha(0f)
                    .translationY(dp(activity, 10))
                    .setDuration(160)
                    .withEndAction(() -> {
                        if (pill.getParent() == host) host.removeView(pill);
                    })
                    .start();
        };
        pill.setOnClickListener(v -> {
            if (pendingToastDismiss != null) {
                TOAST_HANDLER.removeCallbacks(pendingToastDismiss);
                pendingToastDismiss = null;
            }
            dismiss.run();
        });
        pendingToastDismiss = dismiss;
        TOAST_HANDLER.postDelayed(dismiss, longDuration ? 3800L : 2400L);
    }

    private static final class ToastBadgeView extends View {
        private final ToastKind kind;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();

        ToastBadgeView(Context c, ToastKind kind, int bgColor, int fgColor) {
            super(c);
            this.kind = kind;
            bgPaint.setColor(bgColor);
            bgPaint.setStyle(Paint.Style.FILL);
            fgPaint.setColor(fgColor);
            fgPaint.setStyle(Paint.Style.STROKE);
            fgPaint.setStrokeWidth(dp(c, 2));
            fgPaint.setStrokeCap(Paint.Cap.ROUND);
            fgPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float r = Math.min(w, h) * 0.5f;
            canvas.drawCircle(cx, cy, r, bgPaint);
            switch (kind) {
                case SUCCESS:
                    path.reset();
                    path.moveTo(cx - r * 0.38f, cy + r * 0.02f);
                    path.lineTo(cx - r * 0.10f, cy + r * 0.30f);
                    path.lineTo(cx + r * 0.40f, cy - r * 0.26f);
                    canvas.drawPath(path, fgPaint);
                    break;
                case ERROR:
                    float d = r * 0.30f;
                    canvas.drawLine(cx - d, cy - d, cx + d, cy + d, fgPaint);
                    canvas.drawLine(cx + d, cy - d, cx - d, cy + d, fgPaint);
                    break;
                case WARNING:
                    canvas.drawLine(cx, cy - r * 0.36f, cx, cy + r * 0.08f, fgPaint);
                    fgPaint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, cy + r * 0.34f, r * 0.10f, fgPaint);
                    fgPaint.setStyle(Paint.Style.STROKE);
                    break;
                default:
                    fgPaint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, cy - r * 0.30f, r * 0.10f, fgPaint);
                    fgPaint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(cx, cy - r * 0.04f, cx, cy + r * 0.36f, fgPaint);
                    break;
            }
        }
    }
}
