/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:BBA4F29105 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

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
