package dev.sola;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Axiom Design System for Sola.
 * Authentic Material 3 Obsidian dark theme, 20dp card containers, 12dp sub-cards,
 * clean typography with uppercase tracked labels, and zero emojis.
 */
public final class Ui {

    private static final long MOTION_SHORT_MS = 150L;
    private static final long MOTION_PAGE_MS = 220L;
    private static final PathInterpolator MOTION_STANDARD =
            new PathInterpolator(0.20f, 0.0f, 0.0f, 1.0f);

    // Material You / Pixel Quick-Settings Teal & Electric Cyan Palette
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

    public static boolean isDarkTheme() {
        return isDark;
    }

    public static boolean isHapticsEnabled() {
        return hapticsEnabled;
    }

    public static void setHapticsEnabled(boolean enabled) {
        hapticsEnabled = enabled;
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
        v.setText(text);
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setGravity(Gravity.CENTER);
        v.setBackground(round(v.getContext(), alpha(color, 0x22), 12, 0));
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
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) {
            d.setStroke(dp(c, 1), stroke);
        }
        return d;
    }

    public static TextView text(Context c, CharSequence s, float sizeSp, int color) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(sizeSp);
        v.setTextColor(color);
        return v;
    }

    public static TextView heading(Context c, String s) {
        TextView v = text(c, s, 15, TEXT);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(c, 4), 0, dp(c, 8));
        return v;
    }

    public static TextView note(Context c, String s) {
        return text(c, s, 12, MUTED);
    }

    public static Button button(Context c, String label, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(TEXT);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setBackground(round(c, SURFACE_MID, 10, 0));
        b.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        b.setMinHeight(dp(c, 36));
        b.setMinimumHeight(dp(c, 36));
        b.setTransformationMethod(null);
        if (l != null) b.setOnClickListener(l);
        return b;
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

    public static Button accent(Context c, String label, View.OnClickListener l) {
        Button b = button(c, label, l);
        b.setTextColor(ACCENT_TEXT);
        b.setBackground(round(c, PRIMARY, 10, 0));
        return b;
    }

    public static Button danger(Context c, String label, View.OnClickListener l) {
        Button b = button(c, label, l);
        b.setTextColor(ERROR);
        b.setBackground(round(c, alpha(ERROR, 0x1E), 10, 0));
        return b;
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
        l.setBackground(round(c, SURFACE, 20, 0));
        return l;
    }

    public static LinearLayout card(Context c, int padDp) {
        LinearLayout l = column(c);
        l.setPadding(dp(c, padDp), dp(c, padDp), dp(c, padDp), dp(c, padDp));
        l.setBackground(round(c, SURFACE, 20, 0));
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

    /** Picks a stepped thermometer icon and tint based on temperature thresholds. */
    static void applyTempIcon(ImageView view, double tempC, double warnC, double errC) {
        if (view == null) return;
        int res;
        int tint;
        if (!Double.isFinite(tempC) || tempC <= -45 || tempC >= 200) {
            res = R.drawable.ic_temp_0;
            tint = MUTED;
        } else if (tempC >= errC) {
            res = R.drawable.ic_temp_4;
            tint = ERROR;
        } else if (tempC >= warnC) {
            res = R.drawable.ic_temp_3;
            tint = WARNING;
        } else if (tempC >= 35.0) {
            res = R.drawable.ic_temp_2;
            tint = PRIMARY;
        } else if (tempC >= 25.0) {
            res = R.drawable.ic_temp_1;
            tint = POSITIVE;
        } else {
            res = R.drawable.ic_temp_0;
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
        h.setPadding(0, 0, 0, dp(c, 14));
        h.setGravity(Gravity.CENTER_VERTICAL);

        if (icon != null) h.addView(icon);
        TextView t = text(c, title, 17, TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        h.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (trailing != null) h.addView(trailing);
        return h;
    }

    /** Axiom 12dp Rounded Solid Sub-Card (InfoSubCard - surfaceContainerHigh, zero outline) */
    public static LinearLayout subCard(Context c, String label, String value, int valColor) {
        LinearLayout box = column(c);
        box.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        box.setBackground(round(c, SURFACE_HIGH, 12, 0));

        TextView lbl = text(c, label, 11.5f, MUTED);
        lbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        TextView val = text(c, value, 15, valColor != 0 ? valColor : TEXT);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setPadding(0, dp(c, 3), 0, 0);
        val.setFontFeatureSettings("tnum");

        box.addView(lbl);
        box.addView(val);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        box.setLayoutParams(lp);
        return box;
    }

    /** Pill badge (e.g. LOCKED, ARMED, OPTIMAL) */
    public static TextView badge(Context c, String label, int color) {
        TextView tv = text(c, label.toUpperCase(), 10, color);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.04f);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        tv.setBackground(round(c, SURFACE_HIGH, 12, 0));
        return tv;
    }

    /** Material 3 Status Pin / Chip (Axiom style) */
    public static TextView pin(Context c, String text, int color) {
        TextView tv = text(c, text.toUpperCase(), 10, color);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.06f);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        tv.setBackground(round(c, SURFACE_HIGH, 12, 0));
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

    /** Material 3 Component Pin (e.g. BMS, MCU, MOTOR, VCU) */
    public static TextView componentPin(Context c, String comp) {
        TextView tv = text(c, comp.toUpperCase(), 10, TEXT);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.06f);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 8), dp(c, 3), dp(c, 8), dp(c, 3));
        tv.setBackground(round(c, SURFACE_HIGH, 8, 0));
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
        container.setBackground(round(c, SURFACE_HIGH, 16, 0));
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
        input.setTextSize(13);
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
            setBackground(round(c, SURFACE, 20, 0));
            TextView heading = text(c, title, 16, TEXT);
            heading.setTypeface(Typeface.DEFAULT_BOLD);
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

    static void reviewVehicleChange(Context c, Conn conn, String title, String impact, String action,
                                    java.util.function.Consumer<dev.sola.core.Rpc> approved) {
        dev.sola.core.Rpc target = conn.rpc();
        if (target == null) return;
        android.app.AlertDialog.Builder review = dialog(c)
                .setTitle(title)
                .setMessage(impact + "\n\nScooter · " + conn.target())
                .setNegativeButton("Cancel", null);
        review.setPositiveButton("Continue", (first, which) -> {
            if (conn.rpc() != target) return;
            dialog(c)
                    .setTitle("Confirm " + title.toLowerCase(java.util.Locale.ROOT))
                    .setMessage("Apply this change to the connected scooter?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton(action, (second, accepted) -> {
                        if (conn.rpc() == target) approved.accept(target);
                        else android.widget.Toast.makeText(c, "Scooter connection changed.", android.widget.Toast.LENGTH_SHORT).show();
                    })
                    .show();
        }).show();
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
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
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
        if (!android.text.TextUtils.equals(s, v.getText())) {
            v.setText(s);
        }
    }

    /**
     * Updates a changing metric without moving surrounding content. The short opacity/position
     * settle makes a new reading perceptible while remaining quiet during continuous telemetry.
     */
    static void setAnimated(TextView view, CharSequence value) {
        if (android.text.TextUtils.equals(value, view.getText())) return;
        boolean canAnimate = motionEnabled() && view.isLaidOut()
                && view.getText() != null && view.getText().length() > 0;
        view.animate().cancel();
        view.setText(value);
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
            setPadding(0, dp(c, 8), 0, dp(c, 8));
            TextView key = text(c, label, 13, MUTED);
            addView(key, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.46f));
            value = text(c, DASH, 13, TEXT);
            value.setTypeface(Typeface.DEFAULT_BOLD);
            value.setGravity(Gravity.END);
            addView(value, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.54f));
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
    }

    /** Stat tile */
    public static final class Stat extends LinearLayout {
        public final TextView value;
        public final TextView unit;

        public Stat(Context c, String label) {
            super(c);
            setOrientation(VERTICAL);
            setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
            setBackground(round(c, SURFACE_HIGH, 12, 0));

            TextView key = text(c, label.toUpperCase(), 9, MUTED);
            key.setTypeface(Typeface.DEFAULT_BOLD);
            key.setLetterSpacing(0.06f);
            addView(key);

            LinearLayout line = row(c);
            line.setPadding(0, dp(c, 2), 0, 0);
            value = text(c, DASH, 18, TEXT);
            value.setTypeface(Typeface.DEFAULT_BOLD);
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
        btn.setText(text);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTransformationMethod(null);
        btn.setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8));
        btn.setBackground(round(ctx, bgColor, 12, 0));
        if (onClick != null) btn.setOnClickListener(onClick);
        return btn;
    }
}
