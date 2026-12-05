package dev.sola;

import android.view.View;

/** One of the screens. */
public interface Tab {
    View view();

    /** Called when the tab becomes visible. Start timers here. */
    void onShow();

    /** Called when the tab is replaced. Stop timers here. */
    void onHide();

    /** Returns true when a detail page handled Back. */
    default boolean onBack() { return false; }
}
