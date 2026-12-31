/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:4C73C6FD08 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import dev.sola.core.Faults;
import dev.sola.core.Live;
import dev.sola.core.Rpc;

/** Live CAN faults, ECU scan results and the offline code reference. */
public final class FaultsTab implements Tab, Bus.Listener {

    private static final String[] CATEGORIES = {
            "ALL", "BMS", "MCU", "VCU", "LIGHTING", "VOLTAGE", "THERMAL",
            "INVERTER", "SENSORS", "CHARGER", "COMMUNICATION", "CRITICAL"
    };
    private static final int REGISTRY_BATCH_SIZE = 24;

    private final Activity activity;
    private final Conn conn;
    private final Bus bus;
    private final LinearLayout root;
    private final FrameLayout viewport;
    private final ScrollView[] pages = new ScrollView[3];
    private final Button[] segments = new Button[3];
    private boolean loadedReference;
    // SOLA-PROV:4C73C6FD08 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private final EcuScanPanel ecuScan;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // Exceptional State Banner (Locked/Asleep/Stale)
    private final LinearLayout banner;
    private final TextView bannerBody;
    private final View bannerSpacer;

    // Status Hero Card Views
    private final ImageView headerIcon;
    private final TextView tvHeaderTitle;
    private final TextView tvHeaderSubtitle;
    private TextView tvSubActiveCount;
    private TextView tvSubRegistry;
    private final Button btnTopClear;
    private List<Faults.Fault> renderedActive;
    private List<Live.FaultRecord> renderedHistory;
    private Boolean renderedConnected;

    // Filter Chips
    private final TextView[] filterChips = new TextView[CATEGORIES.length];
    private String selectedCategory = "ALL";

    // Containers
    private final LinearLayout statusContainer;
    private final LinearLayout registryContainer;
    private final TextView tvRegistryCount;
    private final List<DtcCatalog.DtcItem> registryMatches = new ArrayList<>();
    private int registryRendered;
    private boolean appendingRegistry;

    private int currentPage;
    private boolean visible;
    private String currentQuery = "";
    private List<DtcCatalog.DtcItem> allDtcItems;

    public FaultsTab(Activity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;

        root = Ui.column(activity);
        root.setBackgroundColor(Ui.BG);
        root.setClipChildren(true);
        LinearLayout header = Ui.column(activity);
        header.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 12),
                Ui.dp(activity, 16), Ui.dp(activity, 8));
        header.setBackgroundColor(Ui.BG);
        header.setTranslationZ(Ui.dp(activity, 2));
        LinearLayout selector = Ui.segmentedContainer(activity);
        String[] labels = {"Live", "ECU Scan", "Fault Library"};
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            pages[i] = Ui.page(activity);
            segments[i] = Ui.segmentButton(activity, labels[i], v -> selectPage(index));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1);
            selector.addView(segments[i], params);
        }
        header.addView(selector);
        root.addView(header);
        viewport = new FrameLayout(activity);
        viewport.setClipChildren(true);
        viewport.setClipToPadding(true);
        root.addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = Ui.body(pages[0]);
        LinearLayout scanBody = Ui.body(pages[1]);
        LinearLayout referenceBody = Ui.body(pages[2]);

        // Preload DTC catalog
        allDtcItems = DtcCatalog.getItems(activity);

        // 0. Exceptional State Banner
        banner = Ui.column(activity);
        banner.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 12), Ui.dp(activity, 14), Ui.dp(activity, 12));
        banner.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x16), 14, 0));
        banner.setVisibility(View.GONE);

        LinearLayout bannerHeader = Ui.row(activity);
        ImageView warnIcon = new ImageView(activity);
        warnIcon.setImageResource(R.drawable.ic_warning);
        warnIcon.setColorFilter(Ui.WARNING);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(Ui.dp(activity, 18), Ui.dp(activity, 18));
        wp.rightMargin = Ui.dp(activity, 8);
        bannerHeader.addView(warnIcon, wp);

        TextView bannerTitle = Ui.text(activity, "Contactor lockout reported", 13, Ui.WARNING);
        bannerTitle.setTypeface(Ui.uiSemiBold(bannerTitle.getContext()));
        bannerTitle.setLetterSpacing(0f);
        bannerHeader.addView(bannerTitle);
        banner.addView(bannerHeader);

        bannerBody = Ui.text(activity, "", 12, Ui.TEXT);
        bannerBody.setPadding(Ui.dp(activity, 26), Ui.dp(activity, 4), 0, 0);
        banner.addView(bannerBody);

        body.addView(banner);

        bannerSpacer = new View(activity);
        bannerSpacer.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 10)));
        bannerSpacer.setVisibility(View.GONE);
        body.addView(bannerSpacer);

        // 1. Systems Operational / Faults Status Hero Card (Axiom Style)
        LinearLayout heroCard = Ui.card(activity);

        // Header Row: Health Icon + Title/Eyebrow + Action Button on Right
        LinearLayout topRow = Ui.row(activity);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        headerIcon = Ui.sectionIcon(activity, R.drawable.ic_live_faults, Ui.SURFACE_HIGH);
        topRow.addView(headerIcon);

        LinearLayout titleCol = Ui.column(activity);
        tvHeaderTitle = Ui.text(activity, "Fault Monitoring", 17, Ui.TEXT);
        tvHeaderTitle.setTypeface(Ui.uiMedium(tvHeaderTitle.getContext()));

        tvHeaderSubtitle = Ui.text(activity, "", 12, Ui.MUTED);
        tvHeaderSubtitle.setPadding(0, Ui.dp(activity, 2), 0, 0);

        titleCol.addView(tvHeaderTitle);
        titleCol.addView(tvHeaderSubtitle);
        topRow.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnTopClear = Ui.button(activity, "Clear ECU Codes", v -> confirmClear());
        btnTopClear.setBackground(Ui.rippleRound(activity, Ui.isDarkTheme() ? Ui.SURFACE_HIGH : Ui.SURFACE, 12, Ui.alpha(Ui.WARNING, 0x18)));
        btnTopClear.setTextSize(13);
        btnTopClear.setTypeface(Ui.uiSemiBold(btnTopClear.getContext()));
        btnTopClear.setTextColor(Ui.WARNING);
        btnTopClear.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 6), Ui.dp(activity, 14), Ui.dp(activity, 6));
        btnTopClear.setMinHeight(Ui.dp(activity, 44));
        btnTopClear.setMinimumHeight(Ui.dp(activity, 44));

        heroCard.addView(topRow);
        heroCard.addView(Ui.space(activity, 12));

        // 2 Evenly Sized Sub-Cards: Active Faults - DTC Registry
        LinearLayout subCardRow = Ui.row(activity);

        LinearLayout cardActive = Ui.subCard(activity, "Active", Ui.DASH, Ui.MUTED);
        tvSubActiveCount = (TextView) cardActive.getChildAt(1);

        LinearLayout cardReg = Ui.subCard(activity, "Session History", Ui.DASH, Ui.MUTED);
        tvSubRegistry = (TextView) cardReg.getChildAt(1);

        subCardRow.addView(cardActive);
        View sp1 = new View(activity);
        sp1.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, 8), 1));
        subCardRow.addView(sp1);
        subCardRow.addView(cardReg);

        heroCard.addView(subCardRow);

        body.addView(heroCard);

        addSpace(body, 12);
        ecuScan = new EcuScanPanel(activity, conn, bus);
        scanBody.addView(ecuScan.view());
        addSpace(scanBody, 12);
        scanBody.addView(btnTopClear);

        // 2. Active / Latched Diagnostic State Container
        statusContainer = Ui.column(activity);
        body.addView(statusContainer);

        addSpace(body, 14);

        // 3. MoveOS Factory DTC Knowledge Base (Search + filters directly at top, no redundant header)
        LinearLayout catalogCard = Ui.card(activity);

        tvRegistryCount = Ui.text(activity, allDtcItems.size() + " codes", 11.5f, Ui.DIM);
        tvRegistryCount.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 8), 0, Ui.dp(activity, 2));
        LinearLayout regDrawer = Ui.column(activity);
        regDrawer.setPadding(0, 0, 0, 0);

        // 4. Search Bar
        LinearLayout searchContainer = Ui.searchBar(activity, query -> {
            currentQuery = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
            renderRegistry();
        }, "Search for \"1142F2\"", "Search for \"precharge\"",
                "Search for \"BMS voltage\"", "Search for \"headlamp\"");
        regDrawer.addView(searchContainer);

        addSpace(regDrawer, 14);

        // 5. Category Filter Chips (Horizontal Scroll)
        HorizontalScrollView hScroll = new HorizontalScrollView(activity);
        hScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipsRow = Ui.row(activity);
        chipsRow.setPadding(0, 0, 0, Ui.dp(activity, 4));

        for (int i = 0; i < CATEGORIES.length; i++) {
            final String cat = CATEGORIES[i];
            TextView chip = new TextView(activity);
            chip.setText(cat);
            chip.setTextSize(11);
            chip.setTypeface(Ui.uiSemiBold(chip.getContext()));
            chip.setGravity(Gravity.CENTER);
            chip.setIncludeFontPadding(false);
            chip.setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0);

            boolean isSelected = cat.equals(selectedCategory);
            Ui.styleChoice(chip, isSelected);

            chip.setOnClickListener(v -> {
                selectedCategory = cat;
                updateFilterChipsUI();
                renderRegistry();
            });

            filterChips[i] = chip;

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 32));
            if (i > 0) clp.leftMargin = Ui.dp(activity, 8);
            chipsRow.addView(chip, clp);
        }
        hScroll.addView(chipsRow);
        regDrawer.addView(hScroll);

        addSpace(regDrawer, 10);

        // 6. Registry Item List
        registryContainer = Ui.column(activity);
        regDrawer.addView(registryContainer);

        pages[2].setOnScrollChangeListener((view, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            View content = pages[2].getChildAt(0);
            if (content == null || registryRendered >= registryMatches.size()) return;
            int remaining = content.getHeight() - (scrollY + pages[2].getHeight());
            if (remaining <= Ui.dp(activity, 640)) appendRegistryBatch();
        });

        catalogCard.addView(regDrawer);

        referenceBody.addView(catalogCard);

        // Initial render
        updateHeader(0, 0, conn.ready(), 0, 0, bus != null && bus.ready());
        Ui.setButtonEnabled(btnTopClear, conn.ready());
        renderStatusSection(Collections.emptyList(), Collections.emptyList(), conn.ready());
        selectPage(0);
    }

    private void selectPage(int index) {
        boolean changed = currentPage != index;
        currentPage = index;
        if (pages[index].getParent() != viewport) {
            viewport.removeAllViews();
            viewport.addView(pages[index], new FrameLayout.LayoutParams(-1, -1));
            if (changed) Ui.reveal(pages[index], 0L);
        }
        for (int i = 0; i < segments.length; i++) {
            Button button = segments[i];
            boolean selected = i == index;
            Ui.styleSegment(button, selected);
        }
        if (index == 2 && !loadedReference) {
            loadedReference = true;
            renderRegistry();
        }
    }

    private void updateFilterChipsUI() {
        for (int i = 0; i < CATEGORIES.length; i++) {
            boolean isSelected = CATEGORIES[i].equals(selectedCategory);
            Ui.styleChoice(filterChips[i], isSelected);
        }
    }

    private void addSpace(LinearLayout parent, int dp) {
        View spacer = new View(activity);
        parent.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, dp)));
    }

    @Override
    public View view() {
        return root;
    }

    @Override
    public void onShow() {
        visible = true;
        if (bus != null) {
            bus.attach(this);
            onTick(bus.snapshot());
        }
    }

    @Override
    public void onHide() {
        visible = false;
        if (bus != null) {
            bus.detach(this);
        }
    }

    @Override
    public void onTick(Live.Snapshot snapshot) {
        if (!visible) return;
        ui.post(() -> {
            if (!visible) return;
            ecuScan.refresh();
            long now = System.currentTimeMillis();
            boolean connected = conn != null && conn.ready();

            boolean contactorFault = connected && snapshot != null && snapshot.grade3ContactLatch;
            banner.setVisibility(contactorFault ? View.VISIBLE : View.GONE);
            bannerSpacer.setVisibility(contactorFault ? View.VISIBLE : View.GONE);
            if (contactorFault) {
                bannerBody.setText(snapshot.bmsResetCounter >= 0
                        ? "CAN 0x6D0 · BMS resets " + snapshot.bmsResetCounter : "CAN 0x6D0");
            }

            Live live = bus != null ? bus.live() : null;
            List<Faults.Fault> active = connected && snapshot != null
                    ? snapshot.activeFaults : Collections.emptyList();
            List<Live.FaultRecord> history = live != null
                    ? live.faultHistory() : Collections.emptyList();
            int freshFrames = connected && live != null ? live.freshFaultFrameCount(now, 6000) : 0;
            int expectedFrames = live == null ? 0 : live.faultFrameCount();
            updateHeader(active.size(), history.size(), connected, freshFrames, expectedFrames, live != null);
            Ui.setButtonEnabled(btnTopClear, connected);
            renderStatusSection(active, historyExcept(history, active), connected);
        });
    }

    private List<Live.FaultRecord> historyExcept(List<Live.FaultRecord> history, List<Faults.Fault> active) {
        if (history == null || history.isEmpty()) return new ArrayList<>();
        if (active == null || active.isEmpty()) return history;
        List<Live.FaultRecord> filtered = new ArrayList<>();
        for (Live.FaultRecord r : history) {
            boolean inActive = false;
            if (r.fault != null) {
                for (Faults.Fault a : active) {
                    if (a.id.equals(r.fault.id)) {
                        inActive = true;
                        break;
                    }
                }
            }
            if (!inActive) filtered.add(r);
        }
        return filtered;
    }

    private void updateHeader(int active, int history, boolean connected,
                              int freshFrames, int expectedFrames, boolean hasLive) {
        boolean anyFresh = freshFrames > 0;
        boolean covered = anyFresh && freshFrames == expectedFrames;
        String title;
        if (!connected) {
            title = "Scooter disconnected";
        } else if (!anyFresh) {
            title = active > 0 ? "Last reported faults" : "Fault monitoring";
        } else if (active > 0) {
            title = "Faults reported";
        } else {
            title = "No active faults observed";
        }
        int color = active > 0 ? Ui.WARNING : covered ? Ui.POSITIVE : Ui.MUTED;
        headerIcon.setImageResource(active > 0 ? R.drawable.ic_warning : covered ? R.drawable.ic_system_normal : R.drawable.ic_live_faults);
        headerIcon.setColorFilter(color);
        tvHeaderTitle.setText(title);
        tvHeaderSubtitle.setVisibility(anyFresh ? View.VISIBLE : View.GONE);
        tvHeaderSubtitle.setText(anyFresh ? freshFrames + "/" + expectedFrames + " live frames received" : "");
        tvHeaderSubtitle.setTextColor(Ui.MUTED);
        tvSubActiveCount.setText(anyFresh || active > 0 ? String.valueOf(active) : Ui.DASH);
        tvSubActiveCount.setTextColor(color);
        tvSubRegistry.setText(hasLive ? String.valueOf(history) : Ui.DASH);
        tvSubRegistry.setTextColor(Ui.TEXT);
    }

    private void renderStatusSection(List<Faults.Fault> active, List<Live.FaultRecord> history, boolean connected) {
        if (active.equals(renderedActive) && history.equals(renderedHistory)
                && renderedConnected != null && renderedConnected == connected) return;
        renderedActive = active;
        renderedHistory = history;
        renderedConnected = connected;
        statusContainer.removeAllViews();

        if ((active == null || active.isEmpty()) && (history == null || history.isEmpty())) {
            // The hero already communicates connection, coverage and zero counts. A second empty
            // card repeated the same state and made the Live page look busier than it is.
            statusContainer.setVisibility(View.GONE);
            return;
        }
        statusContainer.setVisibility(View.VISIBLE);

        // Active Faults List
        if (active != null && !active.isEmpty()) {
            statusContainer.addView(Ui.heading(activity, "Active Faults"));
            for (Faults.Fault f : active) {
                statusContainer.addView(buildLiveFaultCard(f, null, "ACTIVE", Ui.WARNING));
                addSpace(statusContainer, 8);
            }
        }

        // Latched Faults List
        if (history != null && !history.isEmpty()) {
            LinearLayout latchedHeader = Ui.row(activity);
            latchedHeader.addView(Ui.heading(activity, "Session History"),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView btnClear = Ui.text(activity, "Clear History", 12f, Ui.MUTED);
            btnClear.setTypeface(Ui.uiMedium(btnClear.getContext()));
            btnClear.setIncludeFontPadding(false);
            btnClear.setGravity(Gravity.CENTER);
            btnClear.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 6), Ui.dp(activity, 4), Ui.dp(activity, 6));
            btnClear.setOnClickListener(v -> {
                if (bus != null) bus.clearLatched();
                Ui.toast(activity, "Fault history cleared");
                onTick(bus != null && bus.live() != null ? bus.live().snapshot() : null);
            });
            latchedHeader.addView(btnClear);
            statusContainer.addView(latchedHeader);

            for (Live.FaultRecord r : history) {
                String stateLabel = r.isCleared() ? "CLEARED" : (connected ? "ACTIVE" : "SEEN");
                int stateColor = r.isCleared() ? Ui.POSITIVE : (connected ? Ui.WARNING : Ui.MUTED);
                statusContainer.addView(buildLiveFaultCard(r.fault, r, stateLabel, stateColor));
                addSpace(statusContainer, 8);
            }
        }
    }

    private View buildLiveFaultCard(Faults.Fault f, Live.FaultRecord record, String stateLabel, int stateColor) {
        LinearLayout card = Ui.card(activity, 16);

        LinearLayout summary = Ui.row(activity);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout summaryText = Ui.column(activity);
        summaryText.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout chipRow = Ui.row(activity);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        String comp = (f.component != null ? f.component : "SYSTEM").toUpperCase(Locale.US);
        chipRow.addView(plainTag(comp, Ui.TEXT));
        chipRow.addView(tagDot());

        String sev = (f.severity != null ? f.severity : "INFO").toUpperCase(Locale.US);
        int sevColor = "CRITICAL".equals(sev) ? Ui.ERROR
                : ("WARNING".equals(sev) || "WARN".equals(sev)) ? Ui.WARNING
                : "INFO".equals(sev) ? Ui.MUTED : Ui.PRIMARY;
        chipRow.addView(plainTag(sev, sevColor));
        chipRow.addView(tagDot());
        chipRow.addView(plainTag(stateLabel.toUpperCase(Locale.US), stateColor));
        summaryText.addView(chipRow);

        TextView tvTitle = Ui.text(activity, f.title != null ? f.title : "Condition", 14.5f, Ui.TEXT);
        tvTitle.setTypeface(Ui.uiSemiBold(tvTitle.getContext()));
        tvTitle.setPadding(0, Ui.dp(activity, 8), 0, 0);
        tvTitle.setMaxLines(2);
        summaryText.addView(tvTitle);
        if (record != null && record.firstSeenAt > 0L) {
            TextView tvTime = Ui.text(activity, formatFaultSummaryTime(record), 11.5f, Ui.MUTED);
            tvTime.setPadding(0, Ui.dp(activity, 4), 0, 0);
            summaryText.addView(tvTime);
        }
        summary.addView(summaryText);

        ImageView expandIcon = new ImageView(activity);
        expandIcon.setImageResource(R.drawable.arrow_drop_down_circle_24);
        expandIcon.setColorFilter(Ui.MUTED);
        expandIcon.setContentDescription("Show fault details");
        LinearLayout.LayoutParams expandParams = new LinearLayout.LayoutParams(
                Ui.dp(activity, 24), Ui.dp(activity, 24));
        expandParams.setMarginStart(Ui.dp(activity, 10));
        summary.addView(expandIcon, expandParams);
        card.addView(summary);

        LinearLayout details = Ui.column(activity);
        details.setVisibility(View.GONE);
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailsParams.topMargin = Ui.dp(activity, 10);

        if (f.description != null && !f.description.trim().isEmpty()) {
            details.addView(detailBody(f.description.trim(), Ui.TEXT, false));
        }

        if (record != null && record.firstSeenAt > 0L) {
            if (details.getChildCount() > 0) addSectionDivider(details);
            details.addView(detailPanel("Timing", formatFaultDetailTiming(record), Ui.TEXT, true));
        }

        if (f.mappedCode != null && !f.mappedCode.trim().isEmpty()) {
            if (details.getChildCount() > 0) addSectionDivider(details);
            details.addView(detailPanel("Related Saved Code", f.mappedCode.trim(), Ui.PRIMARY, true));
            DtcCatalog.DtcItem matched = DtcCatalog.find(activity, f.component, f.mappedCode.trim());
            if (matched != null && matched.explanation != null && !matched.explanation.trim().isEmpty()
                    && (f.description == null || f.description.trim().isEmpty())) {
                addSectionDivider(details);
                details.addView(detailBody(matched.explanation.trim(), Ui.TEXT, false));
            }
        }
        if (f.postFixMessage != null && !f.postFixMessage.trim().isEmpty()) {
            if (details.getChildCount() > 0) addSectionDivider(details);
            details.addView(detailPanel("Diagnostic Note", f.postFixMessage.trim(), Ui.TEXT, false));
        }
        if (details.getChildCount() == 0) {
            details.addView(detailBody(
                    "No extra details available. Run ECU Scan for stored codes.",
                    Ui.MUTED, false));
        }
        card.addView(details, detailsParams);

        card.setOnClickListener(v -> {
            Ui.haptic(card);
            boolean expand = details.getVisibility() != View.VISIBLE;
            Ui.animateExpand(card, details, expandIcon, expand);
            expandIcon.setContentDescription(expand ? "Hide fault details" : "Show fault details");
        });

        return card;
    }

    private TextView plainTag(String label, int color) {
        TextView tv = Ui.text(activity, label, 10.5f, color);
        tv.setTypeface(Ui.uiSemiBold(tv.getContext()));
        tv.setLetterSpacing(0.05f);
        tv.setSingleLine(true);
        return tv;
    }

    private TextView tagDot() {
        TextView dot = Ui.text(activity, "·", 10.5f, Ui.MUTED);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(activity, 5);
        lp.rightMargin = Ui.dp(activity, 5);
        dot.setLayoutParams(lp);
        return dot;
    }

    private String formatFaultSummaryTime(Live.FaultRecord r) {
        if (r.isCleared()) {
            return "Seen " + formatCompactTimestamp(r.firstSeenAt)
                    + " · Cleared " + formatCompactTimestamp(r.clearedAt);
        }
        if (r.lastSeenAt > r.firstSeenAt) {
            return "First seen " + formatCompactTimestamp(r.firstSeenAt)
                    + " · Last " + formatCompactTimestamp(r.lastSeenAt);
        }
        return "Seen " + formatCompactTimestamp(r.firstSeenAt);
    }

    private String formatFaultDetailTiming(Live.FaultRecord r) {
        SimpleDateFormat full = new SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.US);
        StringBuilder sb = new StringBuilder();
        sb.append("First seen: ").append(full.format(new Date(r.firstSeenAt)));
        sb.append("\nLast seen:  ").append(full.format(new Date(r.lastSeenAt > 0L ? r.lastSeenAt : r.firstSeenAt)));
        if (r.isCleared()) {
            sb.append("\nCleared:    ").append(full.format(new Date(r.clearedAt)));
        }
        return sb.toString();
    }

    private String formatCompactTimestamp(long ms) {
        Calendar now = Calendar.getInstance();
        Calendar ts = Calendar.getInstance();
        ts.setTimeInMillis(ms);
        boolean sameDay = now.get(Calendar.YEAR) == ts.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == ts.get(Calendar.DAY_OF_YEAR);
        String pattern = sameDay ? "HH:mm:ss" : "dd MMM, HH:mm";
        return new SimpleDateFormat(pattern, Locale.US).format(new Date(ms));
    }

    private void renderRegistry() {
        registryContainer.removeAllViews();
        registryMatches.clear();
        registryRendered = 0;
        appendingRegistry = false;
        pages[2].scrollTo(0, 0);
        if (allDtcItems == null || allDtcItems.isEmpty()) {
            TextView tv = Ui.note(activity, "Loading MoveOS DTC definitions…");
            registryContainer.addView(tv);
            return;
        }

        for (DtcCatalog.DtcItem item : allDtcItems) {
            if (!categoryMatches(item, selectedCategory)) continue;
            if (!currentQuery.isEmpty() && !item.matches(currentQuery)) continue;
            registryMatches.add(item);
        }

        tvRegistryCount.setText(String.format(Locale.US, "%d matching", registryMatches.size()));

        if (registryMatches.isEmpty()) {
            TextView none = Ui.note(activity, "No DTC matching \"" + currentQuery + "\" under category " + selectedCategory + ".");
            none.setPadding(0, Ui.dp(activity, 14), 0, 0);
            registryContainer.addView(none);
            return;
        }
        appendRegistryBatch();
        if (Ui.motionEnabled()) {
            registryContainer.animate().cancel();
            registryContainer.setAlpha(0.35f);
            registryContainer.animate().alpha(1f).setDuration(120L).start();
        }
    }

    private void appendRegistryBatch() {
        if (appendingRegistry || registryRendered >= registryMatches.size()) return;
        appendingRegistry = true;
        int start = registryRendered;
        int end = Math.min(registryMatches.size(), start + REGISTRY_BATCH_SIZE);
        for (int i = start; i < end; i++) {
            View card = buildDtcItemCard(registryMatches.get(i), i + 1);
            registryContainer.addView(card);
            if (start == 0 && i - start < 6) Ui.reveal(card, (i - start) * 10L);
            addSpace(registryContainer, 8);
        }
        registryRendered = end;
        appendingRegistry = false;
    }

    private boolean categoryMatches(DtcCatalog.DtcItem item, String cat) {
        if ("ALL".equalsIgnoreCase(cat)) return true;
        if ("CRITICAL".equalsIgnoreCase(cat)) return "CRITICAL".equalsIgnoreCase(item.severity);
        if ("BMS".equalsIgnoreCase(cat)) return "BMS".equalsIgnoreCase(item.ecu);
        if ("MCU".equalsIgnoreCase(cat)) return "MCU".equalsIgnoreCase(item.ecu);
        if ("VCU".equalsIgnoreCase(cat)) return "VCU".equalsIgnoreCase(item.ecu);
        return item.category.equalsIgnoreCase(cat);
    }

    private View buildDtcItemCard(DtcCatalog.DtcItem item, int indexNumber) {
        LinearLayout card = Ui.card(activity, 16);
        card.setBackground(Ui.subCardWash(activity));

        // Header Row (Clickable anywhere to toggle expand/collapse)
        LinearLayout topRow = Ui.row(activity);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        // Index badge matching Battery % UI number style (Manrope + tabular figures)
        int sevColor = "CRITICAL".equalsIgnoreCase(item.severity) ? Ui.ERROR
                : "WARNING".equalsIgnoreCase(item.severity) ? Ui.WARNING
                : Ui.MUTED;
        TextView idxBadge = new TextView(activity);
        idxBadge.setText(String.format(Locale.US, "%03d", indexNumber));
        idxBadge.setTypeface(Ui.uiMedium(activity));
        idxBadge.setFontFeatureSettings("tnum");
        idxBadge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f);
        idxBadge.setTextColor(sevColor == Ui.MUTED ? Ui.TEXT : sevColor);
        idxBadge.setIncludeFontPadding(false);
        idxBadge.setGravity(Gravity.CENTER);
        idxBadge.setSingleLine(true);
        idxBadge.setBackground(Ui.round(activity,
                sevColor == Ui.MUTED ? Ui.SURFACE : Ui.alpha(sevColor, 0x1A), 10, 0));
        LinearLayout.LayoutParams idxLp = new LinearLayout.LayoutParams(
                Ui.dp(activity, 40), Ui.dp(activity, 34));
        idxLp.rightMargin = Ui.dp(activity, 10);
        topRow.addView(idxBadge, idxLp);

        LinearLayout textCol = Ui.column(activity);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Clean collapsed row: DTC title only (code, ECU, and category live in expanded details)
        TextView title = Ui.text(activity, item.title, 13.5f, Ui.TEXT);
        title.setTypeface(Ui.uiSemiBold(title.getContext()));
        title.setMaxLines(2);
        textCol.addView(title);

        topRow.addView(textCol);

        // Severity Pin (right side)
        TextView sPin = Ui.severityPin(activity, item.severity);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.leftMargin = Ui.dp(activity, 8);
        topRow.addView(sPin, spLp);

        // Filled circular disclosure control.
        ImageView chevron = new ImageView(activity);
        chevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
        chevron.setColorFilter(Ui.MUTED);
        chevron.setContentDescription("Show code details");
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(Ui.dp(activity, 24), Ui.dp(activity, 24));
        chLp.leftMargin = Ui.dp(activity, 8);
        topRow.addView(chevron, chLp);

        card.addView(topRow);

        // Detail panels are created only when requested. Constructing them for all 213 rows made
        // the first Reference selection block the main thread and stall in-flight animations.
        LinearLayout details = Ui.column(activity);
        details.setVisibility(View.GONE);
        details.setPadding(0, Ui.dp(activity, 10), 0, 0);
        card.addView(details);

        View.OnClickListener toggle = v -> {
            Ui.haptic(card);
            boolean expand = details.getVisibility() != View.VISIBLE;
            if (expand && details.getChildCount() == 0) populateDtcDetails(details, item);
            Ui.animateExpand(card, details, chevron, expand);
            chevron.setContentDescription(expand ? "Hide code details" : "Show code details");
        };
        card.setOnClickListener(toggle);

        return card;
    }

    private void populateDtcDetails(LinearLayout details, DtcCatalog.DtcItem item) {
        TextView meta = Ui.text(activity,
                item.code + "  ·  " + item.ecu + "  ·  " + item.category,
                11f, Ui.MUTED);
        meta.setTypeface(Ui.uiMedium(meta.getContext()));
        meta.setPadding(0, 0, 0, Ui.dp(activity, 4));
        details.addView(meta);

        if ("BMS FIRMWARE".equals(item.category)) {
            TextView note = Ui.text(activity, "Unverified firmware code", 10.5f, Ui.WARNING);
            note.setTypeface(Ui.uiMedium(note.getContext()));
            note.setPadding(0, 0, 0, Ui.dp(activity, 4));
            details.addView(note);
        }

        addSectionDivider(details);
        details.addView(detailPanel("Reported", item.explanation, Ui.MUTED, Ui.TEXT, false));

        addSectionDivider(details);
        details.addView(detailPanel("Possible Cause", item.possibleCause, Ui.WARNING, Ui.TEXT, false));

        if (item.remedy != null && !item.remedy.trim().isEmpty()) {
            addSectionDivider(details);
            details.addView(detailPanel("Check Next", item.remedy, Ui.MUTED, Ui.TEXT, false));
        }
    }

    private void addSectionDivider(LinearLayout parent) {
        View div = new View(activity);
        div.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(activity, 1)));
        lp.topMargin = Ui.dp(activity, 10);
        lp.bottomMargin = Ui.dp(activity, 10);
        parent.addView(div, lp);
    }

    private TextView detailBody(String value, int valueColor, boolean monospace) {
        String shown = value == null || value.trim().isEmpty() ? "Not documented" : value.trim();
        TextView body = Ui.text(activity, shown, 12.5f, valueColor);
        body.setLineSpacing(0, 1.24f);
        if (monospace) body.setTypeface(Ui.monoRegular(activity));
        return body;
    }

    private LinearLayout detailPanel(String label, String value, int valueColor, boolean monospace) {
        return detailPanel(label, value, Ui.MUTED, valueColor, monospace);
    }

    private LinearLayout detailPanel(String label, String value, int labelColor, int valueColor, boolean monospace) {
        LinearLayout panel = Ui.column(activity);
        panel.setPadding(0, 0, 0, 0);

        TextView heading = Ui.text(activity, label, 11f, labelColor);
        heading.setTypeface(Ui.uiSemiBold(heading.getContext()));
        heading.setLetterSpacing(0f);
        panel.addView(heading);

        String shown = value == null || value.trim().isEmpty() ? "Not documented" : value.trim();
        TextView body = Ui.text(activity, shown, 12.5f, valueColor);
        body.setPadding(0, Ui.dp(activity, 4), 0, 0);
        body.setLineSpacing(0, 1.24f);
        if (monospace) body.setTypeface(Ui.monoRegular(activity));
        panel.addView(body);
        return panel;
    }

    private void confirmClear() {
        Rpc target = conn.rpc();
        if (target == null) return;
        Ui.confirmDialog(activity, "Clear ECU Codes?",
                "Send a request to clear all stored trouble codes on the VCU, BMS and MCU. "
                        + "Save any scan results you need for diagnosis before continuing.",
                "Cancel", "Clear Codes", true, () -> executeUdsClearAll(target));
    }

    @Override
    public boolean onBack() {
        if (currentPage != 0) {
            selectPage(0);
            return true;
        }
        return false;
    }

    private void executeUdsClearAll(Rpc target) {
        if (target != conn.rpc()) {
            Ui.toast(activity, "Scooter connection changed");
            return;
        }

        Ui.toast(activity, "Clearing codes…");
        String cmd = "cansend vcan0 786#0414FFFFFF000000; cansend vcan0 78E#0414FFFFFF000000; cansend vcan0 7A6#0414FFFFFF000000";

        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed");
            String out = rpc.shell(cmd, 6000);
            try {
                Thread.sleep(350L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            return out;
        }, (value, error) -> {
            if (error != null) {
                Ui.toast(activity, "Clear DTC failed: " + error.getMessage(), Ui.ToastKind.ERROR, true);
            } else if (target == conn.rpc()) {
                ecuScan.verifyAfterClear();
            } else {
                Ui.toast(activity, "Scooter connection changed", Ui.ToastKind.WARNING);
            }
        });
    }
}
