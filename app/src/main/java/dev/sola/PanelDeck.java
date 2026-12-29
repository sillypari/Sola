/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:4359C822D0 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A tab's main screen and its direct detail screens. The hub keeps its scroll position. */
final class PanelDeck {
    private final Context context;
    private final LinearLayout root;
    private final LinearLayout bar;
    private final TextView detailTitle;
    private final TextView detailNotice;
    private final FrameLayout frame;
    final Page home;
    private Page current;
    private boolean active;

    PanelDeck(Context context, Runnable goBack) {
        this.context = context;
        root = Ui.column(context);
        root.setBackgroundColor(Ui.BG);
        bar = Ui.row(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(context, 4), 0, Ui.dp(context, 16), 0);
        bar.setMinimumHeight(Ui.dp(context, 56));
        ImageButton back = new ImageButton(context);
        back.setImageResource(R.drawable.arrow_circle_left_24);
        back.setColorFilter(Ui.TEXT);
        back.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0x22)),
                null, Ui.round(context, android.graphics.Color.WHITE, 20, 0)));
        back.setContentDescription("Navigate up");
        back.setOnClickListener(v -> goBack.run());
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(context, 48), Ui.dp(context, 48)));
        detailTitle = Ui.text(context, "", 20, Ui.TEXT);
        detailTitle.setTypeface(Ui.uiSemiBold(detailTitle.getContext()));
        if (android.os.Build.VERSION.SDK_INT >= 28) detailTitle.setAccessibilityHeading(true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleParams.setMarginStart(Ui.dp(context, 4));
        bar.addView(detailTitle, titleParams);
        root.addView(bar);
        detailNotice = Ui.note(context, "");
        detailNotice.setPadding(Ui.dp(context, 16), 0, Ui.dp(context, 16), Ui.dp(context, 6));
        root.addView(detailNotice);
        frame = new FrameLayout(context);
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        home = new Page(context, "");
        display(home, false);
    }

    Page page(String title) {
        return new Page(context, title);
    }

    View view() {
        return root;
    }

    boolean showing(Page page) {
        return page == current;
    }

    void setDetailNotice(String message) {
        Ui.set(detailNotice, message);
        detailNotice.setVisibility(current != home && !message.isEmpty() ? View.VISIBLE : View.GONE);
    }

    void setActive(boolean active) {
        if (this.active == active) return;
        this.active = active;
        if (current.tool != null) {
            if (active) current.tool.onShow();
            else current.tool.onHide();
        }
    }

    void open(Page page) {
        if (page != current) {
            Ui.haptic(frame);
            display(page, true);
        }
    }

    boolean back() {
        if (current == home) return false;
        if (current.tool != null && current.tool.onBack()) {
            Ui.haptic(frame);
            return true;
        }
        Ui.haptic(frame);
        display(home, false);
        return true;
    }

    // SOLA-PROV:4359C822D0 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private void display(Page page, boolean resetToTop) {
        if (active && current != null && current.tool != null) current.tool.onHide();
        boolean forward = page != home;
        current = page;
        frame.removeAllViews();
        frame.addView(page.scroll, new FrameLayout.LayoutParams(-1, -1));
        Ui.slideIn(page.scroll, forward);
        bar.setVisibility(page == home ? View.GONE : View.VISIBLE);
        detailNotice.setVisibility(page != home && detailNotice.length() > 0 ? View.VISIBLE : View.GONE);
        detailTitle.setText(page.title);
        if (resetToTop) page.scroll.post(() -> page.scroll.scrollTo(0, 0));
        if (active && page.tool != null) page.tool.onShow();
    }

    static final class Page {
        final String title;
        final ScrollView scroll;
        final LinearLayout body;
        private Tab tool;

        Page(Context context, String title) {
            this.title = title;
            scroll = Ui.page(context);
            body = Ui.body(scroll);
        }

        void add(View view) {
            LinearLayout.LayoutParams layout = view.getLayoutParams() instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams) view.getLayoutParams() : new LinearLayout.LayoutParams(-1, -2);
            if (body.getChildCount() > 0) layout.topMargin = Ui.dp(body.getContext(), 8);
            body.addView(view, layout);
        }

        void attach(Tab tab) {
            tool = tab;
            add(tab.view());
        }

        Ui.RouteGroup group(String title) {
            Ui.RouteGroup group = new Ui.RouteGroup(body.getContext(), title);
            add(group);
            return group;
        }
    }
}
