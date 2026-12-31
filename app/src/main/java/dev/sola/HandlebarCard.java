/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:F3C69957F2 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.sola.core.Live;

/** Passive input monitor arranged like the S1 switchgear. */
final class HandlebarCard {
    private final Context context;
    final LinearLayout view;
    // SOLA-PROV:F3C69957F2 | Sola proprietary code; reuse requires written permission (see LICENSE).
    private final List<Key> keys = new ArrayList<>();

    HandlebarCard(Context context) {
        this.context = context;
        view = Ui.card(context);
        view.addView(Ui.cardHeader(context, R.drawable.ic_handlebar_switch, "Handlebar Inputs"));

        LinearLayout groups = Ui.row(context);
        boolean narrow = context.getResources().getConfiguration().screenWidthDp < 350
                || context.getResources().getConfiguration().fontScale >= 1.3f;
        if (narrow) groups.setOrientation(LinearLayout.VERTICAL);
        LinearLayout left = pod(groups, narrow);
        pair(left, key("Lights", R.drawable.ic_ola_high_beam, "High_Low_beam_short_press", "High_Low_beam_long_press_DRL"),
                key("Cruise / Reverse", R.drawable.ic_ola_cruise, "Cruise_Mode_Short_Press", "Cruise_Mode_Long_Press", "Cruise_mode"));
        pair(left, key("Left Indicator", R.drawable.ic_handlebar_turn_left, "Left_Indicator", "Long_press_of_Left_Indicator"),
                key("Right Indicator", R.drawable.ic_handlebar_turn_right, "Right_Indicator", "Long_press_of_Right_Indicator"));
        left.addView(key("Horn", R.drawable.ic_ola_horn, "Horn").view);

        if (narrow) groups.addView(Ui.space(context, 12));
        else groups.addView(new android.view.View(context), new LinearLayout.LayoutParams(Ui.dp(context, 8), 1));
        LinearLayout right = pod(groups, narrow);
        pair(right, key("Ride Mode", R.drawable.ic_ola_mode, "Drive_Mode"),
                key("Power", R.drawable.ic_ola_power, "SSB_Button_Status"));
        pair(right, key("Volume Down / Reject", R.drawable.ic_reject, "Reject_Cancel_short_press",
                        "Reject_Cancel_long_press_Vol_down", "Reject_Cancel_double_press"),
                key("Volume Up / Accept", R.drawable.ic_accept, "Accept_Conf_short_press",
                        "Accept_Conf_long_press_Vol_Up", "Accept_Conf_double_press"));
        right.addView(key("Play / Pause", R.drawable.ic_media_play_pause, "Play_Pause_short_press",
                "Play_Pause_long_press_Voice_Assist", "Play_pause_double_press").view);
        view.addView(groups);
    }

    private LinearLayout pod(LinearLayout groups, boolean narrow) {
        LinearLayout wrapper = Ui.column(context);
        LinearLayout pod = Ui.column(context);
        wrapper.addView(pod);
        groups.addView(wrapper, narrow ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1));
        return pod;
    }

    private void pair(LinearLayout pod, Key left, Key right) {
        LinearLayout row = Ui.row(context);
        row.addView(left.view, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new android.view.View(context), new LinearLayout.LayoutParams(Ui.dp(context, 4), 1));
        row.addView(right.view, new LinearLayout.LayoutParams(0, -2, 1));
        pod.addView(row);
        pod.addView(Ui.space(context, 12));
    }

    private Key key(String name, int icon, String... signals) {
        Key key = new Key(name, icon, signals);
        keys.add(key);
        return key;
    }

    void render(Live live, long now) {
        for (Key key : keys) {
            long pressed = 0;
            if (live != null) {
                for (String signal : key.signals) {
                    long at = live.valueAtMs(signal);
                    if (at == 0 || now - at > 3500) continue;
                    pressed = Math.max(pressed, live.handlebarPressedAtMs(signal));
                }
            }
            key.render(pressed > 0 && now - pressed < 1200);
        }
    }

    private final class Key {
        final LinearLayout view;
        final TextView label;
        final ImageView image;
        final TextView extra;
        final String[] signals;
        final boolean power;
        private Boolean lit;

        Key(String name, int icon, String[] signals) {
            this.signals = signals;
            power = icon == R.drawable.ic_ola_power;
            view = Ui.column(context);
            view.setGravity(Gravity.CENTER);
            view.setMinimumHeight(Ui.dp(context, 52));
            view.setPadding(Ui.dp(context, 6), Ui.dp(context, 10), Ui.dp(context, 6), Ui.dp(context, 10));
            view.setContentDescription(name);
            LinearLayout graphics = Ui.row(context);
            graphics.setGravity(Gravity.CENTER);
            image = new ImageView(context);
            image.setImageResource(icon);
            image.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            graphics.addView(image, new LinearLayout.LayoutParams(Ui.dp(context, 22), Ui.dp(context, 22)));
            extra = icon == R.drawable.ic_ola_cruise ? Ui.text(context, "R", 12, Ui.TEXT) : null;
            if (extra != null) {
                extra.setTypeface(Ui.uiSemiBold(extra.getContext()));
                extra.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                graphics.addView(extra);
            }
            view.addView(graphics);
            view.setClickable(true);
            view.setFocusable(true);
            view.setOnClickListener(v -> {
                Ui.haptic(v);
                Ui.toast(context, "Press the button on the vehicle", Ui.ToastKind.WARNING);
            });
            label = null;
            render(false);
        }

        void render(boolean pressed) {
            if (lit != null && lit == pressed) return;
            lit = pressed;
            int color = power ? (pressed ? android.graphics.Color.WHITE : Ui.ERROR)
                    : (pressed ? android.graphics.Color.WHITE : signals.length == 0 ? Ui.MUTED : Ui.TEXT);
            int background = power ? (pressed ? Ui.ERROR : Ui.alpha(Ui.ERROR, Ui.isDarkTheme() ? 0x2A : 0x1E))
                    : (pressed ? Ui.PRIMARY : Ui.SURFACE_HIGH);
            view.setBackground(Ui.round(context, background, 10, 0));
            if (label != null) label.setTextColor(color);
            image.setColorFilter(color);
            if (extra != null) extra.setTextColor(color);
        }
    }
}
