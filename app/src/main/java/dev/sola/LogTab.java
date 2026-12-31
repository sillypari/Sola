/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:062071BB58 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import dev.sola.core.Can;
import dev.sola.core.CanDumpAnalyzer;
import dev.sola.core.CanRecorder;
import dev.sola.core.Dbc;
import dev.sola.core.Live;

/** Efficient CAN capture, live ride context, import, and offline reports. */
public final class LogTab implements Tab {

    static final int IMPORT_REQUEST = 4317;
    private static final String PREFS = "sola";
    // SOLA-PROV:062071BB58 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private static final String PREF_PROFILE = "can_recording_profile";
    private static final String PREF_CHARGING_INTENT = "can_charging_intent";
    private static final int PAGE_CAPTURE = 0;
    private static final int PAGE_SESSIONS = 1;
    private static final int PAGE_ANALYZE = 2;
    private static final int MAX_LOG_LINES = 8;
    private static final int TOP_LIVE_IDS = 6;
    private static final long RENDER_MS = 300L;

    private final MainActivity activity;
    private final Conn conn;
    private final Bus bus;
    private final SharedPreferences prefs;
    private int currentWorkspace = PAGE_CAPTURE;
    private int reportOrigin = PAGE_CAPTURE;
    private final LinearLayout root;
    private final LinearLayout capturePage;
    private final LinearLayout sessionsPage;
    private final LinearLayout analyzePage;
    private final TextView tabCapture;
    private final TextView tabSessions;
    private final TextView tabAnalyze;

    private final ImageView recordIcon;
    private final TextView recordPill;
    private final TextView rideProfile;
    private final TextView rawProfile;
    private final TextView profileDescription;
    private final Switch chargingIntentSwitch;
    private final Button recordButton;
    private final TextView recordStats;
    private ObjectAnimator recordPulse;
    private CanRecorder.Profile selectedProfile;

    private final Metric liveSpeed;
    private final Metric liveSoc;
    private final Metric livePower;
    private final Metric liveRpm;
    private final Metric liveSpread;
    private final Metric liveTemp;
    private final TextView liveSnapshotTitle;
    private final TextView busStatus;
    private final TextView busiest;
    private final TextView rawLog;
    private final Button rawToggle;

    private final TextView sessionsSummary;
    private final LinearLayout savedList;

    private final TextView analysisBadge;
    private final TextView analysisHeaderTitle;
    private final TextView analysisTitle;
    private final TextView analysisState;
    private final LinearLayout analysisStatsStrip;
    private final TextView analysisSizeVal;
    private final TextView analysisFramesVal;
    private final TextView analysisDecodedVal;
    private final TextView analysisProgress;
    private final TextView analysisPercent;
    private final LinearLayout analysisProgressRow;
    private final LinearLayout analysisProgressTrack;
    private final View analysisProgressFill;
    private final View analysisProgressRemain;
    private final LinearLayout analysisContent;
    private final Metric reportDuration;
    private final Metric reportDistance;
    private final Metric reportSoc;
    private final Metric reportEnergy;
    private final Metric reportSpeed;
    private final Metric reportEfficiency;
    private final TextView reportSummaryTitle;
    private final TextView chartRide;
    private final TextView chartPower;
    private final TextView chartThermal;
    private final TextView chartCells;
    private final CanSessionBreakdownView breakdown;
    private final CanSessionTimelineView timeline;
    private final LinearLayout stopToggleRow;
    private final TextView stopToggleHint;
    private final TextView stopModeActive;
    private final TextView stopModeFull;
    private final TimelineScrubberView scrubber;
    private final ScrubStrip scrubStrip;
    private final CanCellReplayView cellReplay;
    private final CanCellGraphView cellGraph;
    private final CellFingerprintView cellFingerprint;
    private final TextView cellViewGrid;
    private final TextView cellViewGraph;
    private final TextView cellViewFingerprint;
    private final LinearLayout cellFilterPanel;
    private final TextView[] cellFilterChips = new TextView[14];
    private final TextView cellMeanToggle;
    private int cellViewMode;
    private final TimelineScrubberView cellScrubber;
    private final TextView cellReplayTime;
    private final TextView cellReplayLoad;
    private final LinearLayout batteryFindingsHost;
    private final LinearLayout rideFindingsHost;
    private final LinearLayout faultListHost;
    private final LinearLayout busCoverageHost;
    private final ChipStrip efficiencyCardSummary;
    private final ChipStrip timelineCardSummary;
    private final ChipStrip cellsCardSummary;
    private final ChipStrip batteryFindingsSummary;
    private final ChipStrip rideFindingsSummary;
    private final ChipStrip faultsCardSummary;
    private final ChipStrip coverageCardSummary;
    private final LinearLayout efficiencyCard;
    private final LinearLayout timelineCard;
    private final View timelineDetails;
    private final ImageView[] timelineArrowHolder = new ImageView[1];
    private final LinearLayout rideFindingsCard;
    private final Button shareReport;

    private static final TimeZone IST = TimeZone.getTimeZone("Asia/Kolkata");
    private final SimpleDateFormat clock = istFormat("HH:mm:ss.SSS", Locale.ROOT);
    private final SimpleDateFormat fileDate = istFormat("yyyyMMdd_HHmmss", Locale.ROOT);
    private final SimpleDateFormat sessionDate = istFormat("dd MMM yyyy, HH:mm", Locale.US);

    private static SimpleDateFormat istFormat(String pattern, Locale locale) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, locale);
        f.setTimeZone(IST);
        return f;
    }

    private boolean visible;
    private boolean rawVisible;
    private long lastRender;
    private File lastSavedFile;
    private File analyzedFile;
    private CanDumpAnalyzer.Session analyzedSession;
    private int analysisGeneration;
    private boolean chargingAnalysis;
    private int selectedPointIndex;

    private final Bus.Listener listener = snapshot -> {
        if (visible) render(snapshot);
    };

    public LogTab(MainActivity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;
        this.prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.selectedProfile = "raw".equals(prefs.getString(PREF_PROFILE, "ride"))
                ? CanRecorder.Profile.RAW : CanRecorder.Profile.RIDE_REPORT;
        this.root = Ui.column(activity);

        LinearLayout tabs = Ui.segmentedContainer(activity);
        tabCapture = workspaceTab("Capture", PAGE_CAPTURE);
        tabSessions = workspaceTab("Logs", PAGE_SESSIONS);
        tabAnalyze = workspaceTab("Report", PAGE_ANALYZE);
        tabs.addView(tabCapture, equalTabParams());
        tabs.addView(tabSessions, equalTabParams());
        tabs.addView(tabAnalyze, equalTabParams());
        root.addView(tabs);
        root.addView(Ui.space(activity, 12));

        capturePage = Ui.column(activity);
        sessionsPage = Ui.column(activity);
        analyzePage = Ui.column(activity);

        LinearLayout recordCard = Ui.card(activity);
        recordPill = Ui.pill(activity, "IDLE", Ui.MUTED);
        recordIcon = Ui.sectionIcon(activity, R.drawable.ic_rec_pulse, Ui.SURFACE_HIGH);
        recordCard.addView(Ui.cardHeader(activity, recordIcon, "CAN Logger", recordPill));
        TextView modeLabel = Ui.text(activity, "Recording profile", 11, Ui.MUTED);
        modeLabel.setTypeface(Ui.uiSemiBold(modeLabel.getContext()));
        recordCard.addView(modeLabel);

        LinearLayout profileRow = choiceRow();
        rideProfile = choice("Ride Log", v -> chooseProfile(CanRecorder.Profile.RIDE_REPORT));
        rawProfile = choice("Raw CAN", v -> chooseProfile(CanRecorder.Profile.RAW));
        profileRow.addView(rideProfile, equalChoiceParams());
        profileRow.addView(rawProfile, equalChoiceParams());
        LinearLayout.LayoutParams profileParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44));
        profileParams.topMargin = Ui.dp(activity, 7);
        recordCard.addView(profileRow, profileParams);

        profileDescription = Ui.note(activity, "");
        profileDescription.setVisibility(View.GONE);
        recordCard.addView(profileDescription);
        recordCard.addView(Ui.space(activity, 10));
        recordButton = Ui.accent(activity, "Start Ride Log", v -> toggleRecording());
        recordCard.addView(recordButton, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));

        recordCard.addView(Ui.space(activity, 10));
        chargingIntentSwitch = Ui.toggleRow(recordCard, activity, "Treat This as Charging Log",
                prefs.getBoolean(PREF_CHARGING_INTENT, false));

        recordStats = Ui.text(activity, "Ready to record", 11.5f, Ui.MUTED);
        recordStats.setFontFeatureSettings("tnum");
        recordStats.setGravity(Gravity.CENTER);
        recordStats.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 4), Ui.dp(activity, 8), Ui.dp(activity, 2));
        recordStats.setBackground(null);
        LinearLayout.LayoutParams statsParams = new LinearLayout.LayoutParams(-1, -2);
        statsParams.topMargin = Ui.dp(activity, 8);
        recordCard.addView(recordStats, statsParams);
        capturePage.addView(recordCard);
        capturePage.addView(Ui.space(activity, 12));

        LinearLayout snapshotCard = Ui.card(activity);
        LinearLayout liveSnapshotHeader = Ui.cardHeader(activity, R.drawable.ic_signal_trace, "Live Snapshot");
        liveSnapshotTitle = (TextView) liveSnapshotHeader.getChildAt(1);
        snapshotCard.addView(liveSnapshotHeader);
        liveSpeed = new Metric("Speed", "-", Ui.PRIMARY);
        liveSoc = new Metric("Battery", "-", Ui.POSITIVE);
        livePower = new Metric("Pack Power", "-", Ui.PRIMARY);
        liveRpm = new Metric("Motor", "-", Ui.TEXT);
        liveSpread = new Metric("Cell Spread", "-", Ui.WARNING);
        liveTemp = new Metric("Hottest", "-", Ui.TEXT);
        snapshotCard.addView(metricRow(liveSpeed, liveSoc));
        snapshotCard.addView(metricRow(livePower, liveRpm), spacedRowParams());
        snapshotCard.addView(metricRow(liveSpread, liveTemp), spacedRowParams());
        capturePage.addView(snapshotCard);
        capturePage.addView(Ui.space(activity, 12));

        LinearLayout activityCard = Ui.card(activity);
        activityCard.addView(Ui.cardHeader(activity, R.drawable.ic_can_router, "CAN Activity"));
        busStatus = Ui.text(activity, "Waiting for frames", 12, Ui.MUTED);
        busStatus.setFontFeatureSettings("tnum");
        activityCard.addView(busStatus);
        activityCard.addView(Ui.space(activity, 10));

        LinearLayout feedTabs = Ui.segmentedContainer(activity);
        Button topIdsTab = Ui.segmentButton(activity, "Top IDs", null);
        rawToggle = Ui.segmentButton(activity, "Recent Frames", null);
        Ui.styleSegment(topIdsTab, !rawVisible);
        Ui.styleSegment(rawToggle, rawVisible);
        feedTabs.addView(topIdsTab, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f));
        feedTabs.addView(rawToggle, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f));
        activityCard.addView(feedTabs);

        busiest = Ui.text(activity, "", 11, Ui.PRIMARY);
        busiest.setVisibility(View.GONE);
        activityCard.addView(busiest);

        rawLog = Ui.terminalBox(activity, "Waiting for frames…", 0);
        rawLog.setTextColor(Ui.TEXT);
        android.widget.ScrollView rawLogScroll = Ui.terminalViewport(activity, rawLog, 230);
        LinearLayout.LayoutParams rawLogParams = new LinearLayout.LayoutParams(-1, -2);
        rawLogParams.topMargin = Ui.dp(activity, 8);
        activityCard.addView(rawLogScroll, rawLogParams);
        topIdsTab.setOnClickListener(v -> {
            rawVisible = false;
            Ui.styleSegment(topIdsTab, true);
            Ui.styleSegment(rawToggle, false);
            Live live = bus.live();
            if (live != null) rawLog.setText(Ui.formatLogText(topIds(live)));
        });
        rawToggle.setOnClickListener(v -> {
            rawVisible = true;
            Ui.styleSegment(topIdsTab, false);
            Ui.styleSegment(rawToggle, true);
            Live live = bus.live();
            if (live != null) rawLog.setText(Ui.formatLogText(recentFrames(live)));
        });
        capturePage.addView(activityCard);

        chargingIntentSwitch.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(PREF_CHARGING_INTENT, checked).apply();
            Ui.haptic(button);
            updateCaptureLabels();
            render(bus.snapshot());
        });

        LinearLayout sessionActions = Ui.card(activity);
        sessionActions.addView(Ui.cardHeader(activity, R.drawable.ic_storage, "Recorded Logs"));
        sessionsSummary = Ui.note(activity, "0 recordings · 0 B stored");
        sessionActions.addView(sessionsSummary);
        LinearLayout importRow = Ui.row(activity);
        Button importButton = Ui.accent(activity, "Import CAN Dump", v -> requestImport());
        Button refreshButton = Ui.button(activity, "Refresh", v -> refreshSavedRecordings());
        importRow.addView(importButton, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1.4f));
        addGap(importRow, 8);
        importRow.addView(refreshButton, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, -2);
        actionParams.topMargin = Ui.dp(activity, 12);
        sessionActions.addView(importRow, actionParams);
        sessionsPage.addView(sessionActions);
        sessionsPage.addView(Ui.space(activity, 12));
        savedList = Ui.column(activity);
        sessionsPage.addView(savedList);

        LinearLayout analysisHeader = Ui.card(activity);
        analysisBadge = Ui.text(activity, "", 11, Ui.MUTED);
        analysisBadge.setVisibility(View.GONE);
        LinearLayout analysisHeaderLine = Ui.cardHeader(activity, R.drawable.ic_session_report, "Session Report", analysisBadge);
        analysisHeaderTitle = (TextView) analysisHeaderLine.getChildAt(1);
        analysisHeader.addView(analysisHeaderLine);
        analysisTitle = Ui.text(activity, "Choose or import a recording", 15, Ui.TEXT);
        analysisTitle.setTypeface(Ui.uiSemiBold(analysisTitle.getContext()));
        analysisState = Ui.note(activity, "Works offline.");
        analysisTitle.setPadding(Ui.dp(activity, 6), 0, Ui.dp(activity, 6), 0);
        analysisState.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 4), Ui.dp(activity, 6), 0);

        analysisStatsStrip = Ui.row(activity);
        analysisStatsStrip.setBackground(clickableSurfaceBg());
        analysisStatsStrip.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        analysisStatsStrip.setVisibility(View.GONE);
        analysisSizeVal = addStripCol(analysisStatsStrip, "Size", "-");
        analysisStatsStrip.addView(verticalDivider());
        analysisFramesVal = addStripCol(analysisStatsStrip, "Frames", "-");
        analysisStatsStrip.addView(verticalDivider());
        analysisDecodedVal = addStripCol(analysisStatsStrip, "Decoded", "-");
        analysisStatsStrip.setClickable(true);
        analysisStatsStrip.setFocusable(true);
        analysisStatsStrip.setOnClickListener(v -> {
            if (analyzedSession == null || analyzedFile == null) return;
            showFindingDialog(analyzedSession.profile, "Log file & bus summary",
                    String.format(Locale.ROOT, "%.1f%%", analyzedSession.knownPercent()), Ui.PRIMARY,
                    "Tap any finding card below for detailed methodology and decoded sub-metrics.",
                    "File", analyzedFile.getName(),
                    "Size", CanRecorder.formatBytes(analyzedSession.sourceBytes),
                    "Total frames", String.format(Locale.ROOT, "%,d", analyzedSession.frames),
                    "Unique IDs", String.valueOf(analyzedSession.uniqueIds),
                    "Stream quality", streamQuality(analyzedSession));
        });
        LinearLayout.LayoutParams statsStripParams = new LinearLayout.LayoutParams(-1, -2);
        statsStripParams.topMargin = Ui.dp(activity, 10);

        analysisProgressRow = Ui.row(activity);
        analysisProgressRow.setGravity(Gravity.CENTER_VERTICAL);
        analysisProgressRow.setPadding(0, Ui.dp(activity, 10), 0, 0);
        analysisProgressRow.setVisibility(View.GONE);
        analysisProgress = Ui.text(activity, "", 12f, Ui.PRIMARY);
        analysisProgress.setTypeface(Ui.uiMedium(analysisProgress.getContext()));
        analysisPercent = Ui.text(activity, "", 12f, Ui.PRIMARY);
        analysisPercent.setTypeface(Ui.uiSemiBold(analysisPercent.getContext()));
        analysisPercent.setFontFeatureSettings("tnum");
        analysisProgressRow.addView(analysisProgress, new LinearLayout.LayoutParams(0, -2, 1f));
        analysisProgressRow.addView(analysisPercent);

        analysisProgressTrack = Ui.row(activity);
        analysisProgressTrack.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 10, 0));
        analysisProgressTrack.setVisibility(View.GONE);
        analysisProgressFill = new View(activity);
        analysisProgressFill.setBackground(Ui.round(activity, Ui.PRIMARY, 10, 0));
        analysisProgressRemain = new View(activity);
        analysisProgressTrack.addView(analysisProgressFill, new LinearLayout.LayoutParams(0, Ui.dp(activity, 6), 0f));
        analysisProgressTrack.addView(analysisProgressRemain, new LinearLayout.LayoutParams(0, Ui.dp(activity, 6), 1f));
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(-1, -2);
        trackParams.topMargin = Ui.dp(activity, 6);

        analysisHeader.addView(analysisTitle);
        analysisHeader.addView(analysisState);
        analysisHeader.addView(analysisStatsStrip, statsStripParams);
        analysisHeader.addView(analysisProgressRow);
        analysisHeader.addView(analysisProgressTrack, trackParams);
        analyzePage.addView(analysisHeader);
        analyzePage.addView(Ui.space(activity, 12));

        analysisContent = Ui.column(activity);
        analysisContent.setVisibility(View.GONE);
        LinearLayout summaryCard = Ui.card(activity);
        LinearLayout reportSummaryHeader = Ui.cardHeader(activity, R.drawable.ic_dashboard_grid, "Session Summary");
        reportSummaryTitle = (TextView) reportSummaryHeader.getChildAt(1);
        summaryCard.addView(reportSummaryHeader);
        reportDuration = new Metric("Duration", "-", Ui.TEXT);
        reportDistance = new Metric("Distance", "-", Ui.PRIMARY);
        reportSoc = new Metric("SoC Change", "-", Ui.POSITIVE);
        reportEnergy = new Metric("Energy Used", "-", Ui.WARNING);
        reportSpeed = new Metric("Peak Speed", "-", Ui.PRIMARY);
        reportEfficiency = new Metric("Efficiency", "-", Ui.TEXT);
        summaryCard.addView(metricRow(reportDuration, reportDistance));
        summaryCard.addView(metricRow(reportSoc, reportEnergy), spacedRowParams());
        summaryCard.addView(metricRow(reportSpeed, reportEfficiency), spacedRowParams());
        analysisContent.addView(summaryCard);
        analysisContent.addView(Ui.space(activity, 12));

        LinearLayout breakdownDetails = Ui.column(activity);
        breakdown = new CanSessionBreakdownView(activity);
        breakdownDetails.addView(breakdown, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 236)));
        efficiencyCardSummary = new ChipStrip(activity);
        efficiencyCard = disclosureCard(R.drawable.ic_electric_meter, "Efficiency Breakdown",
                efficiencyCardSummary, breakdownDetails);
        analysisContent.addView(efficiencyCard);
        analysisContent.addView(Ui.space(activity, 12));

        LinearLayout trendDetails = Ui.column(activity);
        LinearLayout chartModes = choiceRow();
        chartRide = choice("Ride", v -> setChartMode(
                chargingAnalysis ? CanSessionTimelineView.CHARGE : CanSessionTimelineView.RIDE));
        chartPower = choice("Power", v -> setChartMode(
                chargingAnalysis ? CanSessionTimelineView.CHARGE_TAPER : CanSessionTimelineView.POWER));
        chartThermal = choice("Heat", v -> setChartMode(
                chargingAnalysis ? CanSessionTimelineView.CHARGE_THERMAL : CanSessionTimelineView.THERMAL));
        chartCells = choice("Cells", v -> setChartMode(
                chargingAnalysis ? CanSessionTimelineView.CHARGE_DIVERGENCE : CanSessionTimelineView.CELLS));
        chartModes.addView(chartRide, equalChoiceParams());
        chartModes.addView(chartPower, equalChoiceParams());
        chartModes.addView(chartThermal, equalChoiceParams());
        chartModes.addView(chartCells, equalChoiceParams());
        trendDetails.addView(chartModes, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));

        stopToggleRow = Ui.row(activity);
        stopToggleRow.setGravity(Gravity.CENTER_VERTICAL);
        stopToggleRow.setVisibility(View.GONE);
        stopToggleHint = Ui.text(activity, "", 11f, Ui.MUTED);
        stopToggleHint.setFontFeatureSettings("tnum");
        stopToggleHint.setSingleLine(true);
        stopToggleHint.setEllipsize(TextUtils.TruncateAt.END);
        stopToggleRow.addView(stopToggleHint, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout stopSeg = Ui.segmentedContainer(activity);
        stopModeActive = compactSegment("Active", v -> setHideStops(true));
        stopModeFull = compactSegment("Full", v -> setHideStops(false));
        stopSeg.addView(stopModeActive, new LinearLayout.LayoutParams(Ui.dp(activity, 58), -1));
        stopSeg.addView(stopModeFull, new LinearLayout.LayoutParams(Ui.dp(activity, 52), -1));
        stopToggleRow.addView(stopSeg, new LinearLayout.LayoutParams(-2, Ui.dp(activity, 32)));
        LinearLayout.LayoutParams stopRowParams = new LinearLayout.LayoutParams(-1, -2);
        stopRowParams.topMargin = Ui.dp(activity, 8);
        trendDetails.addView(stopToggleRow, stopRowParams);

        scrubStrip = new ScrubStrip();
        LinearLayout.LayoutParams scrubParams = new LinearLayout.LayoutParams(-1, -2);
        scrubParams.topMargin = Ui.dp(activity, 10);
        scrubParams.bottomMargin = Ui.dp(activity, 10);
        trendDetails.addView(scrubStrip.root, scrubParams);
        scrubber = new TimelineScrubberView(activity);
        cellScrubber = new TimelineScrubberView(activity);
        timeline = new CanSessionTimelineView(activity);
        timeline.setSelectionListener(index -> updateSelectedPoint(index, null));
        LinearLayout.LayoutParams timelineParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 272));
        timelineParams.topMargin = Ui.dp(activity, 2);
        trendDetails.addView(timeline, timelineParams);
        scrubber.setFraction(1f);
        scrubber.setListener(fraction -> {
            int idx = timeline.selectByFraction(fraction);
            updateSelectedPoint(idx, scrubber);
        });
        LinearLayout.LayoutParams scrubberParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 58));
        scrubberParams.topMargin = Ui.dp(activity, 2);
        trendDetails.addView(scrubber, scrubberParams);
        timelineDetails = trendDetails;
        timelineCardSummary = new ChipStrip(activity);
        timelineCard = disclosureCard(R.drawable.ic_ride_timeline, "Ride Timeline",
                timelineCardSummary, trendDetails, timelineArrowHolder);
        analysisContent.addView(timelineCard);
        analysisContent.addView(Ui.space(activity, 12));

        cellReplay = new CanCellReplayView(activity);
        cellGraph = new CanCellGraphView(activity);
        cellFingerprint = new CellFingerprintView(activity);
        cellGraph.setSelectionListener(index -> {
            timeline.setSelectedIndex(index);
            updateSelectedPoint(index, null);
        });
        LinearLayout cellDetails = Ui.column(activity);
        LinearLayout cellViewModes = choiceRow();
        cellViewGrid = choice("Grid", v -> setCellViewMode(0));
        cellViewGraph = choice("Graph", v -> setCellViewMode(1));
        cellViewFingerprint = choice("Fingerprint", v -> setCellViewMode(2));
        cellViewModes.addView(cellViewGrid, equalChoiceParams());
        cellViewModes.addView(cellViewGraph, equalChoiceParams());
        cellViewModes.addView(cellViewFingerprint, equalChoiceParams());
        LinearLayout.LayoutParams cellModeParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44));
        cellModeParams.bottomMargin = Ui.dp(activity, 10);
        cellDetails.addView(cellViewModes, cellModeParams);

        cellDetails.addView(cellReplay, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 196)));
        LinearLayout.LayoutParams cellGraphParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 260));
        cellDetails.addView(cellGraph, cellGraphParams);
        cellDetails.addView(cellFingerprint, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 340)));

        LinearLayout cellMetaRow = Ui.row(activity);
        cellMetaRow.setGravity(Gravity.CENTER_VERTICAL);
        cellMetaRow.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 8), Ui.dp(activity, 4), 0);
        cellReplayTime = Ui.text(activity, "-", 11.5f, Ui.TEXT);
        cellReplayTime.setTypeface(Ui.uiSemiBold(cellReplayTime.getContext()));
        cellReplayTime.setFontFeatureSettings("tnum");
        cellReplayLoad = Ui.text(activity, "-", 11.5f, Ui.MUTED);
        cellReplayLoad.setTypeface(Ui.uiMedium(cellReplayLoad.getContext()));
        cellReplayLoad.setFontFeatureSettings("tnum");
        cellReplayLoad.setGravity(Gravity.END);
        cellMetaRow.addView(cellReplayTime, new LinearLayout.LayoutParams(0, -2, 1f));
        cellMetaRow.addView(cellReplayLoad);
        cellDetails.addView(cellMetaRow);

        cellScrubber.setSidePaddingPx(Ui.dp(activity, 10));
        cellScrubber.setFraction(1f);
        cellScrubber.setListener(fraction -> {
            int idx = timeline.selectByFraction(fraction);
            updateSelectedPoint(idx, cellScrubber);
        });
        cellDetails.addView(cellScrubber, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 58)));

        cellFilterPanel = Ui.column(activity);
        LinearLayout.LayoutParams filterPanelParams = new LinearLayout.LayoutParams(-1, -2);
        filterPanelParams.topMargin = Ui.dp(activity, 6);
        LinearLayout filterActions = Ui.row(activity);
        filterActions.setGravity(Gravity.CENTER_VERTICAL);
        TextView filterAll = filterActionChip("All", v -> {
            Ui.haptic(v);
            cellGraph.setAllCellsVisible(true);
            refreshCellFilterUi();
        });
        TextView filterOutliers = filterActionChip("Outliers", v -> {
            Ui.haptic(v);
            selectOutlierCells();
        });
        TextView filterNone = filterActionChip("Clear", v -> {
            Ui.haptic(v);
            cellGraph.setAllCellsVisible(false);
            refreshCellFilterUi();
        });
        filterActions.addView(filterAll);
        addGap(filterActions, 6);
        filterActions.addView(filterOutliers);
        addGap(filterActions, 6);
        filterActions.addView(filterNone);
        filterActions.addView(new View(activity), new LinearLayout.LayoutParams(0, 0, 1f));
        cellMeanToggle = filterActionChip("Mean line", v -> {
            Ui.haptic(v);
            cellGraph.setShowMean(!cellGraph.isShowMean());
            styleMeanToggle();
        });
        filterActions.addView(cellMeanToggle);
        cellFilterPanel.addView(filterActions);

        for (int rowIdx = 0; rowIdx < 2; rowIdx++) {
            LinearLayout chipRow = Ui.row(activity);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 32));
            rowParams.topMargin = Ui.dp(activity, rowIdx == 0 ? 8 : 5);
            for (int colIdx = 0; colIdx < 7; colIdx++) {
                final int cellIdx = rowIdx * 7 + colIdx;
                TextView chip = Ui.text(activity, String.format(Locale.ROOT, "C%02d", cellIdx + 1), 10.5f, Ui.TEXT);
                chip.setTypeface(Ui.uiSemiBold(chip.getContext()));
                chip.setFontFeatureSettings("tnum");
                chip.setGravity(Gravity.CENTER);
                chip.setOnClickListener(v -> {
                    Ui.haptic(v);
                    cellGraph.setCellVisible(cellIdx, !cellGraph.isCellVisible(cellIdx));
                    styleCellFilterChip(cellIdx);
                });
                cellFilterChips[cellIdx] = chip;
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (colIdx > 0) cp.setMarginStart(Ui.dp(activity, 4));
                chipRow.addView(chip, cp);
            }
            cellFilterPanel.addView(chipRow, rowParams);
        }
        cellDetails.addView(cellFilterPanel, filterPanelParams);
        setCellViewMode(0);
        refreshCellFilterUi();

        cellsCardSummary = new ChipStrip(activity);
        analysisContent.addView(disclosureCard(R.drawable.ic_cell_grid, "14S Cell Replay",
                cellsCardSummary, cellDetails));
        analysisContent.addView(Ui.space(activity, 12));

        batteryFindingsHost = Ui.column(activity);
        batteryFindingsSummary = new ChipStrip(activity);
        analysisContent.addView(disclosureCard(R.drawable.ic_battery_health, "Battery Findings",
                batteryFindingsSummary, batteryFindingsHost));
        analysisContent.addView(Ui.space(activity, 12));

        LinearLayout rideDetails = Ui.column(activity);
        rideFindingsHost = Ui.column(activity);
        rideDetails.addView(rideFindingsHost);
        shareReport = Ui.button(activity, "Share Report", v -> shareAnalysisReport());
        LinearLayout.LayoutParams reportButtonParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44));
        reportButtonParams.topMargin = Ui.dp(activity, 8);
        rideDetails.addView(shareReport, reportButtonParams);
        rideFindingsSummary = new ChipStrip(activity);
        rideFindingsCard = disclosureCard(R.drawable.ic_ride_mode, "Ride Findings",
                rideFindingsSummary, rideDetails);
        analysisContent.addView(rideFindingsCard);
        analysisContent.addView(Ui.space(activity, 12));

        faultListHost = Ui.column(activity);
        faultsCardSummary = new ChipStrip(activity);
        analysisContent.addView(disclosureCard(R.drawable.ic_khola_warning, "Fault Correlation",
                faultsCardSummary, faultListHost));
        analysisContent.addView(Ui.space(activity, 12));

        busCoverageHost = Ui.column(activity);
        coverageCardSummary = new ChipStrip(activity);
        analysisContent.addView(disclosureCard(R.drawable.ic_can_router, "Bus Coverage",
                coverageCardSummary, busCoverageHost));
        analyzePage.addView(analysisContent);

        root.addView(capturePage);
        root.addView(sessionsPage);
        root.addView(analyzePage);
        chooseProfile(selectedProfile);
        setChartMode(CanSessionTimelineView.RIDE);
        showWorkspace(PAGE_CAPTURE);
        refreshSavedRecordings();
    }

    private TextView disclosureSummary(String text) {
        TextView summary = Ui.text(activity, text, 12, Ui.MUTED);
        summary.setMaxLines(2);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        summary.setLineSpacing(0, 1.08f);
        summary.setPadding(Ui.dp(activity, 6), 0, Ui.dp(activity, 6), 0);
        return summary;
    }

    /** SOLA summary-first card: one concise line until the user opens the detail. */
    private LinearLayout disclosureCard(int icon, String title, View summary, View details) {
        return disclosureCard(icon, title, summary, details, null);
    }

    private LinearLayout disclosureCard(int icon, String title, View summary, View details,
                                        ImageView[] arrowOut) {
        LinearLayout card = Ui.card(activity);
        LinearLayout trigger = Ui.column(activity);
        trigger.setClickable(true);
        trigger.setFocusable(true);

        ImageView disclosure = new ImageView(activity);
        disclosure.setImageResource(R.drawable.arrow_drop_down_circle_24);
        disclosure.setColorFilter(Ui.MUTED);
        disclosure.setContentDescription("Show " + title.toLowerCase(Locale.ROOT));
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(
                Ui.dp(activity, 24), Ui.dp(activity, 24));
        disclosure.setLayoutParams(arrowParams);
        if (arrowOut != null && arrowOut.length > 0) arrowOut[0] = disclosure;
        trigger.addView(Ui.cardHeader(activity, icon, title, disclosure));
        trigger.addView(summary);
        card.addView(trigger);

        details.setVisibility(View.GONE);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = Ui.dp(activity, 8);
        card.addView(details, detailParams);

        trigger.setOnClickListener(v -> {
            Ui.haptic(trigger);
            boolean expand = details.getVisibility() != View.VISIBLE;
            summary.setVisibility(expand ? View.GONE : View.VISIBLE);
            Ui.animateExpand(card, details, disclosure, expand);
            disclosure.setContentDescription((expand ? "Hide " : "Show ")
                    + title.toLowerCase(Locale.ROOT));
        });
        return card;
    }

    private TextView compactSegment(String label, View.OnClickListener listener) {
        TextView view = Ui.text(activity, label, 11f, Ui.MUTED);
        view.setTypeface(Ui.uiSemiBold(view.getContext()));
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(v -> {
            Ui.haptic(v);
            listener.onClick(v);
        });
        return view;
    }

    private void setHideStops(boolean hide) {
        if (analyzedSession == null) return;
        long keepElapsed = currentSelectedElapsedMs();
        timeline.setHideStops(hide);
        scrubber.setHideStops(hide);
        cellScrubber.setHideStops(hide);
        refreshStopToggleUi();
        int idx = timeline.selectByElapsedMs(keepElapsed);
        updateSelectedPoint(idx, null);
    }

    private long currentSelectedElapsedMs() {
        if (analyzedSession == null || analyzedSession.points.isEmpty()) return 0L;
        int idx = Math.max(0, Math.min(analyzedSession.points.size() - 1, selectedPointIndex));
        return analyzedSession.points.get(idx).elapsedMs;
    }

    private void refreshStopToggleUi() {
        TimelineProjection proj = timeline.projection();
        if (chargingAnalysis || proj == null || !proj.hasStops()) {
            stopToggleRow.setVisibility(View.GONE);
            return;
        }
        stopToggleRow.setVisibility(View.VISIBLE);
        boolean hide = timeline.isHideStops();
        Ui.styleSegment(stopModeActive, hide);
        Ui.styleSegment(stopModeFull, !hide);
        int count = proj.stops.size();
        String dur = CanSessionTimelineView.formatCompactDuration(proj.totalStoppedMs);
        stopToggleHint.setText(count + (count == 1 ? " stop · " : " stops · ") + dur
                + (hide ? " hidden" : " shown"));
    }

    private void setDisclosureTitle(LinearLayout card, String title) {
        if (card == null || card.getChildCount() == 0) return;
        View triggerView = card.getChildAt(0);
        if (!(triggerView instanceof LinearLayout)) return;
        LinearLayout trigger = (LinearLayout) triggerView;
        if (trigger.getChildCount() == 0 || !(trigger.getChildAt(0) instanceof LinearLayout)) return;
        LinearLayout header = (LinearLayout) trigger.getChildAt(0);
        if (header.getChildCount() > 1 && header.getChildAt(1) instanceof TextView) {
            ((TextView) header.getChildAt(1)).setText(title);
        }
        View trailing = header.getChildAt(header.getChildCount() - 1);
        if (trailing instanceof ImageView) {
            trailing.setContentDescription("Show " + title.toLowerCase(Locale.ROOT));
        }
    }

    @Override public View view() { return root; }

    @Override public void onShow() {
        visible = true;
        bus.attach(listener);
        lastRender = 0L;
        updateRecordingUi();
        refreshSavedRecordings();
        render(bus.snapshot());
    }

    @Override public void onHide() {
        visible = false;
        bus.detach(listener);
        setRecordingPulse(false);
    }

    @Override public boolean onBack() {
        if (currentWorkspace == PAGE_ANALYZE) {
            showWorkspace(reportOrigin == PAGE_ANALYZE ? PAGE_CAPTURE : reportOrigin);
            scrollParentToTop();
            return true;
        }
        if (currentWorkspace == PAGE_SESSIONS) {
            showWorkspace(PAGE_CAPTURE);
            scrollParentToTop();
            return true;
        }
        return false;
    }

    private void scrollParentToTop() {
        android.view.ViewParent p = root.getParent();
        while (p != null) {
            if (p instanceof ScrollView) {
                ScrollView sv = (ScrollView) p;
                sv.post(() -> sv.scrollTo(0, 0));
                return;
            }
            p = p.getParent();
        }
    }

    void importResult(boolean accepted, Uri uri) {
        if (!accepted || uri == null) return;
        showWorkspace(PAGE_SESSIONS);
        sessionsSummary.setText("Importing recording…");
        final int generation = ++analysisGeneration;
        new Thread(() -> {
            try {
                String name = displayName(uri);
                if (name.isEmpty()) name = "imported_" + fileDate.format(new Date()) + ".log";
                name = sanitizeName(name);
                if (!supportedRecordingName(name)) name += ".log";
                File destination = uniqueFile(getRecordingsDir(), name);
                try (InputStream in = activity.getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(destination)) {
                    copy(in, out);
                }
                activity.runOnUiThread(() -> {
                    if (generation != analysisGeneration || activity.isDestroyed()) return;
                    refreshSavedRecordings();
                    analyze(destination);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    sessionsSummary.setText("Import failed");
                    Ui.toast(activity, "Import failed: " + safeMessage(e), Ui.ToastKind.ERROR, true);
                });
            }
        }, "can-import").start();
    }

    private void showWorkspace(int page) {
        boolean changed = currentWorkspace != page;
        currentWorkspace = page;
        capturePage.setVisibility(page == PAGE_CAPTURE ? View.VISIBLE : View.GONE);
        sessionsPage.setVisibility(page == PAGE_SESSIONS ? View.VISIBLE : View.GONE);
        analyzePage.setVisibility(page == PAGE_ANALYZE ? View.VISIBLE : View.GONE);
        Ui.styleSegment(tabCapture, page == PAGE_CAPTURE);
        Ui.styleSegment(tabSessions, page == PAGE_SESSIONS);
        Ui.styleSegment(tabAnalyze, page == PAGE_ANALYZE);
        if (changed) {
            View incoming = page == PAGE_CAPTURE ? capturePage
                    : page == PAGE_SESSIONS ? sessionsPage : analyzePage;
            Ui.reveal(incoming, 0L);
        }
    }

    private TextView workspaceTab(String label, int page) {
        return Ui.segmentButton(activity, label, v -> showWorkspace(page));
    }

    private LinearLayout.LayoutParams equalTabParams() {
        return new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f);
    }

    private LinearLayout choiceRow() {
        return Ui.segmentedContainer(activity);
    }

    private TextView choice(String label, View.OnClickListener listener) {
        return Ui.segmentButton(activity, label, listener);
    }

    private LinearLayout.LayoutParams equalChoiceParams() { return new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f); }

    private void chooseProfile(CanRecorder.Profile profile) {
        if (bus.recorder().isRecording()) return;
        selectedProfile = profile;
        prefs.edit().putString(PREF_PROFILE, profile == CanRecorder.Profile.RAW ? "raw" : "ride").apply();
        styleProfileChoice(rideProfile, Ui.POSITIVE, profile == CanRecorder.Profile.RIDE_REPORT);
        styleProfileChoice(rawProfile, Ui.WARNING, profile == CanRecorder.Profile.RAW);
        updateCaptureLabels();
    }

    private void updateCaptureLabels() {
        boolean charging = chargingIntentSwitch.isChecked();
        String nextLabel = selectedProfile == CanRecorder.Profile.RIDE_REPORT
                ? (charging ? "Start Charging Log" : "Start Ride Log")
                : "Start Raw Log";
        if (!nextLabel.contentEquals(recordButton.getText())) {
            recordButton.setText(nextLabel);
            if (Ui.motionEnabled()) {
                recordButton.animate().cancel();
                recordButton.setAlpha(0.55f);
                recordButton.animate().alpha(1f).setDuration(120L).start();
            }
        }
        liveSnapshotTitle.setText(charging ? "Live Charging Snapshot" : "Live Ride Snapshot");
        liveSpeed.setLabel(charging ? "Pack Voltage" : "Speed");
        livePower.setLabel(charging ? "Charge Power" : "Pack Power");
        liveRpm.setLabel(charging ? "Pack Current" : "Motor");
    }

    private void styleProfileChoice(TextView choice, int accent, boolean selected) {
        Ui.styleSegment(choice, selected);
    }

    private File getRecordingsDir() {
        File directory = activity.getExternalFilesDir("can_recordings");
        if (directory == null) directory = new File(activity.getFilesDir(), "can_recordings");
        if (!directory.exists()) directory.mkdirs();
        return directory;
    }

    private void toggleRecording() {
        CanRecorder recorder = bus.recorder();
        if (recorder.isRecording()) {
            lastSavedFile = recorder.stop();
            CanRecordingService.stop(activity);
            setRecordingPulse(false);
            if (lastSavedFile != null) {
                SolaSounds.recStop();
                Ui.toast(activity, "CAN log saved");
            }
            updateRecordingUi();
            refreshSavedRecordings();
            return;
        }
        boolean chargingIntent = chargingIntentSwitch.isChecked();
        String prefix = selectedProfile == CanRecorder.Profile.RAW ? "candump_"
                : chargingIntent ? "charge_" : "ride_";
        File target = new File(getRecordingsDir(), prefix + fileDate.format(new Date()) + ".log");
        int[] important = selectedProfile == CanRecorder.Profile.RIDE_REPORT ? rideReportIds() : null;
        if (!recorder.start(target, selectedProfile, important, chargingIntent)) {
            SolaSounds.error();
            Ui.toast(activity, "Could not start CAN capture");
            return;
        }
        SolaSounds.recStart();
        if (Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 4318);
        }
        CanRecordingService.start(activity, bus, conn);
        setRecordingPulse(true);
        updateRecordingUi();
    }

    private int[] rideReportIds() {
        Set<Integer> ids = new LinkedHashSet<>();
        for (int id : Can.BATTERY_IDS) ids.add(id);
        int[] base = {0x113, 0x115, 0x11C, 0x120, 0x121, 0x130, 0x140, 0x143, 0x150, 0x153, 0x15B,
                0x160, 0x170, 0x1A4, 0x1A5, 0x1A6, 0x1A7, 0x1A8, 0x1A9, 0x1AA,
                0x213, 0x223, 0x313, 0x352, 0x353, 0x356, 0x62D, 0x682, 0x683, 0x684,
                0x6AC, 0x6AD, 0x6BE, 0x6D0};
        for (int id : base) ids.add(id);
        Live live = bus.live();
        if (live != null && live.dbc() != null) {
            for (Dbc.Message message : live.dbc().messages()) {
                String messageName = message.name.toLowerCase(Locale.ROOT);
                boolean important = containsDiagnosticWord(messageName);
                for (Dbc.Signal signal : message.signals) {
                    if (containsDiagnosticWord(signal.name.toLowerCase(Locale.ROOT))) {
                        important = true;
                        break;
                    }
                }
                if (important) ids.add(message.id);
            }
        }
        int[] result = new int[ids.size()];
        int index = 0;
        for (int id : ids) result[index++] = id;
        return result;
    }

    private static boolean containsDiagnosticWord(String text) {
        return text.contains("fault") || text.contains("error") || text.contains("warning")
                || text.contains("failure") || text.contains("interlock");
    }

    private void updateRecordingUi() {
        CanRecorder recorder = bus.recorder();
        boolean recording = recorder.isRecording();
        Ui.setButtonEnabled(rideProfile, !recording);
        Ui.setButtonEnabled(rawProfile, !recording);
        Ui.setButtonEnabled(chargingIntentSwitch, !recording);
        if (!recording) {
            setRecordingPulse(false);
            recordButton.setBackground(Ui.round(activity, Ui.PRIMARY, 10, 0));
            recordButton.setTextColor(Ui.ACCENT_TEXT);
            updateCaptureLabels();
            if (lastSavedFile != null && lastSavedFile.exists()) {
                Ui.pill(recordPill, "SAVED", Ui.POSITIVE);
                recordStats.setGravity(Gravity.CENTER_VERTICAL);
                recordStats.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12), Ui.dp(activity, 8));
                recordStats.setBackground(Ui.subCardWash(activity));
                recordStats.setText(lastSavedFile.getName() + "\n" + CanRecorder.formatBytes(lastSavedFile.length()) + " saved locally");
            } else if (!recorder.lastError().isEmpty()) {
                Ui.pill(recordPill, "ERROR", Ui.ERROR);
                recordStats.setGravity(Gravity.CENTER_VERTICAL);
                recordStats.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12), Ui.dp(activity, 8));
                recordStats.setBackground(Ui.subCardWash(activity));
                recordStats.setText("Recording stopped: " + recorder.lastError());
            } else {
                Ui.pill(recordPill, "IDLE", Ui.MUTED);
                recordStats.setGravity(Gravity.CENTER);
                recordStats.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 4), Ui.dp(activity, 8), Ui.dp(activity, 2));
                recordStats.setBackground(null);
                recordStats.setText("Ready to record");
            }
            return;
        }
        setRecordingPulse(true);
        recordButton.setText("Stop and Save");
        recordButton.setBackground(Ui.round(activity, Ui.alpha(Ui.ERROR, 0x24), 10, 0));
        recordButton.setTextColor(Ui.ERROR);
        Ui.pill(recordPill, "RECORDING", Ui.ERROR);
        recordStats.setGravity(Gravity.CENTER_VERTICAL);
        recordStats.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12), Ui.dp(activity, 8));
        recordStats.setBackground(Ui.subCardWash(activity));
        long elapsed = recorder.elapsedMs();
        long frames = recorder.frameCount();
        String secondLine = String.format(Locale.ROOT, "%,d frames · %s",
                frames, CanRecorder.formatBytes(recorder.bytesWritten()));
        if (recorder.droppedFrames() > 0) secondLine += " · " + recorder.droppedFrames() + " dropped";
        String activeLabel = recorder.chargingIntent() ? "Charging Log" : recorder.profile().label;
        recordStats.setText(activeLabel + " · " + CanRecorder.formatDuration(elapsed) + "\n" + secondLine);
    }

    private void setRecordingPulse(boolean recording) {
        if (recording) {
            recordIcon.setColorFilter(Ui.ERROR);
            if (visible && recordPulse == null) {
                recordPulse = ObjectAnimator.ofFloat(recordIcon, View.ALPHA, 1f, 0.38f);
                recordPulse.setDuration(700L);
                recordPulse.setRepeatMode(ValueAnimator.REVERSE);
                recordPulse.setRepeatCount(ValueAnimator.INFINITE);
                recordPulse.start();
            }
        } else {
            if (recordPulse != null) {
                recordPulse.cancel();
                recordPulse = null;
            }
            recordIcon.setAlpha(1f);
            recordIcon.setColorFilter(Ui.TEXT);
        }
    }

    private void toggleRawFeed() {
        rawVisible = !rawVisible;
        Live live = bus.live();
        if (live != null) {
            rawLog.setText(Ui.formatLogText(rawVisible ? recentFrames(live) : topIds(live)));
        }
    }

    private void render(Live.Snapshot snapshot) {
        long now = System.currentTimeMillis();
        if (now - lastRender < RENDER_MS) return;
        lastRender = now;
        updateRecordingUi();
        Live live = bus.live();
        if (live == null || snapshot == null) {
            busStatus.setText("Waiting for CAN data");
            return;
        }
        boolean chargingView = chargingIntentSwitch.isChecked();
        liveSpeed.set(chargingView
                        ? value(snapshot.packV, 2, " V")
                        : value(snapshot.speedKph, 1, " km/h"),
                Ui.PRIMARY);
        liveSoc.set(value(snapshot.soc, 1, " %"), socColor(snapshot.soc));
        double power = snapshot.powerW();
        livePower.set(value(finite(power) ? power / 1000.0 : Double.NaN, 2, " kW"), powerColor(power));
        liveRpm.set(chargingView
                        ? value(snapshot.packA, 2, " A")
                        : value(snapshot.rpm, 0, " RPM"),
                Ui.TEXT);
        double spreadMv = finite(snapshot.cellSpreadV()) ? snapshot.cellSpreadV() * 1000.0 : Double.NaN;
        liveSpread.set(value(spreadMv, 0, " mV"), spreadColor(spreadMv));
        double hottest = maxFinite(snapshot.packC, snapshot.mcuC, snapshot.motorC);
        liveTemp.set(value(hottest, 1, " C"), tempColor(hottest));
        busStatus.setText(String.format(Locale.ROOT,
                "%,d frames · %,d/s · %d IDs · %d signals",
                snapshot.frames, snapshot.pps, snapshot.messagesSeen, snapshot.signalsSeen));
        rawLog.setText(Ui.formatLogText(rawVisible ? recentFrames(live) : topIds(live)));
    }

    private void refreshSavedRecordings() {
        savedList.removeAllViews();
        File[] files = recordingFiles();
        long bytes = 0L;
        for (File file : files) bytes += file.length();
        sessionsSummary.setText(files.length + (files.length == 1 ? " recording" : " recordings")
                + " · " + CanRecorder.formatBytes(bytes) + " stored");
        if (files.length == 0) {
            savedList.addView(Ui.emptyState(activity, R.drawable.ic_storage,
                    "No Saved Logs", "Start a recording or import a SocketCAN candump file."));
            return;
        }
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 0; i < Math.min(files.length, 40); i++) addSessionRow(files[i]);
    }

    private File[] recordingFiles() {
        File[] files = getRecordingsDir().listFiles((dir, name) -> supportedRecordingName(name));
        return files == null ? new File[0] : files;
    }

    private void addSessionRow(File file) {
        LinearLayout card = Ui.card(activity);
        String profLabel = recordingProfile(file);

        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String profLower = profLabel.toLowerCase(Locale.ROOT);
        int iconTint;
        int iconBg;
        if (profLower.contains("charg")) {
            iconTint = Ui.POSITIVE;
            iconBg = Ui.alpha(Ui.POSITIVE, 0x1E);
        } else if (profLower.contains("ride")) {
            iconTint = Ui.PRIMARY;
            iconBg = Ui.alpha(Ui.PRIMARY, 0x1E);
        } else {
            iconTint = Ui.MUTED;
            iconBg = Ui.SURFACE_HIGH;
        }
        ImageView routeIcon = Ui.sectionIcon(activity, R.drawable.ic_route, iconBg);
        routeIcon.setColorFilter(iconTint);
        row.addView(routeIcon);

        LinearLayout titleCol = Ui.column(activity);
        TextView title = Ui.text(activity, sessionDate.format(new Date(file.lastModified())), 15f, Ui.TEXT);
        title.setTypeface(Ui.uiSemiBold(title.getContext()));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView meta = Ui.text(activity, CanRecorder.formatBytes(file.length()) + " · " + profLabel, 12f, Ui.MUTED);
        meta.setTypeface(Ui.uiMedium(meta.getContext()));
        meta.setFontFeatureSettings("tnum");
        meta.setSingleLine(true);
        meta.setPadding(0, Ui.dp(activity, 2), 0, 0);
        titleCol.addView(title);
        titleCol.addView(meta);
        row.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));

        addGap(row, 8);
        Button analyze = Ui.accent(activity, "Analyze", v -> analyze(file));
        analyze.setMinWidth(0);
        analyze.setMinimumWidth(0);
        analyze.setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0);
        row.addView(analyze, new LinearLayout.LayoutParams(-2, Ui.dp(activity, 36)));

        addGap(row, 6);
        TextView more = Ui.text(activity, "⋮", 18f, Ui.TEXT);
        more.setTypeface(Ui.uiSemiBold(more.getContext()));
        more.setGravity(Gravity.CENTER);
        more.setBackground(Ui.round(activity, Ui.SURFACE_MID, 10, 0));
        more.setContentDescription("More options");
        more.setOnClickListener(v -> Ui.actionMenu(activity, more,
                new Ui.MenuItem(R.drawable.ic_share_24, "Share", false, () -> shareFile(file)),
                new Ui.MenuItem(R.drawable.ic_download_24, "Export to Downloads", false, () -> exportToDownloads(file)),
                new Ui.MenuItem(R.drawable.ic_trash, "Delete", true, () -> confirmDelete(file))));
        row.addView(more, new LinearLayout.LayoutParams(Ui.dp(activity, 36), Ui.dp(activity, 36)));
        card.addView(row);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        if (savedList.getChildCount() > 0) params.topMargin = Ui.dp(activity, 8);
        savedList.addView(card, params);
    }

    private void confirmDelete(File file) {
        Ui.confirmDialog(activity, "Delete Recording?",
                file.getName() + "\n\nThis removes the local file from SOLA.",
                "Cancel", "Delete", true, () -> {
                    if (file.delete()) {
                        if (file.equals(analyzedFile)) clearAnalysis();
                        refreshSavedRecordings();
                    } else Ui.toast(activity, "Could not delete recording");
                });
    }

    private void requestImport() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "text/csv", "application/octet-stream"});
        activity.startActivityForResult(intent, IMPORT_REQUEST);
    }

    private void analyze(File file) {
        if (file == null || !file.isFile()) return;
        if (currentWorkspace != PAGE_ANALYZE) reportOrigin = currentWorkspace;
        showWorkspace(PAGE_ANALYZE);
        scrollParentToTop();
        analyzedFile = file;
        analyzedSession = null;
        analysisContent.setVisibility(View.GONE);
        analysisTitle.setText(sessionDate.format(new Date(file.lastModified())));
        analysisState.setVisibility(View.VISIBLE);
        analysisState.setText(CanRecorder.formatBytes(file.length()));
        analysisBadge.setText("PARSING");
        analysisStatsStrip.setVisibility(View.GONE);
        setAnalysisProgressState(true, "Reading CAN frames…", 0, Ui.PRIMARY);
        final int generation = ++analysisGeneration;
        Live live = bus.live();
        if (live == null) {
            setAnalysisProgressState(false, "CAN database is unavailable", -1, Ui.ERROR);
            return;
        }
        new Thread(() -> {
            try {
                CanDumpAnalyzer.Session session = CanDumpAnalyzer.analyze(file, live.dbc(), live.faults(),
                        (read, total) -> {
                            int percent = total <= 0 ? 0 : (int) Math.min(99L, read * 100L / total);
                            activity.runOnUiThread(() -> {
                                if (generation == analysisGeneration) {
                                    setAnalysisProgressState(true, "Reading CAN frames…", percent, Ui.PRIMARY);
                                }
                            });
                        });
                activity.runOnUiThread(() -> {
                    if (generation != analysisGeneration || activity.isDestroyed()) return;
                    showAnalysis(file, session);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    if (generation != analysisGeneration) return;
                    setAnalysisProgressState(false, "Analysis failed: " + safeMessage(e), -1, Ui.ERROR);
                    analysisContent.setVisibility(View.GONE);
                });
            }
        }, "can-analysis").start();
    }

    private void showAnalysis(File file, CanDumpAnalyzer.Session session) {
        analyzedFile = file;
        analyzedSession = session;
        chargingAnalysis = session.prefersChargingReport();
        String sessionKind = session.sessionKind();
        analysisTitle.setText(sessionDate.format(new Date(file.lastModified())));
        if (session.chargingIntentMismatch()) {
            analysisState.setVisibility(View.VISIBLE);
            analysisState.setText("Charging log selected, but no charging activity was observed.");
            analysisState.setTextColor(Ui.WARNING);
        } else {
            analysisState.setVisibility(View.GONE);
            analysisState.setTextColor(Ui.MUTED);
        }
        Ui.pill(analysisBadge, sessionKind.toUpperCase(Locale.ROOT),
                "Mixed".equals(sessionKind) ? Ui.WARNING : Ui.MUTED);
        analysisHeaderTitle.setText(chargingAnalysis ? "Charging Report"
                : "Mixed".equals(sessionKind) ? "Mixed Session Report" : "Ride Report");
        reportSummaryTitle.setText(chargingAnalysis ? "Charging Summary" : "Ride Summary");
        setDisclosureTitle(timelineCard, chargingAnalysis ? "Charging Timeline" : "Ride Timeline");
        setDisclosureTitle(rideFindingsCard, chargingAnalysis ? "Charging Findings" : "Ride Findings");
        shareReport.setText(chargingAnalysis ? "Share Charging Report" : "Share Ride Report");
        efficiencyCard.setVisibility(chargingAnalysis ? View.GONE : View.VISIBLE);
        chartRide.setText(chargingAnalysis ? "CC/CV" : "Ride");
        chartPower.setText(chargingAnalysis ? "Taper" : "Power");
        chartThermal.setText(chargingAnalysis ? "Thermal" : "Heat");
        chartCells.setText("Cells");
        scrubStrip.setCharging(chargingAnalysis);
        analysisStatsStrip.setVisibility(View.VISIBLE);
        analysisSizeVal.setText(CanRecorder.formatBytes(session.sourceBytes));
        analysisFramesVal.setText(String.format(Locale.ROOT, "%,d", session.frames));
        analysisDecodedVal.setText(String.format(Locale.ROOT, "%.1f%%", session.knownPercent()));
        setAnalysisProgressState(false, "", -1, Ui.POSITIVE);
        analysisContent.setVisibility(View.VISIBLE);
        double socChange = session.socChange();
        reportDuration.setLabel("Duration");
        reportDuration.set(CanRecorder.formatDuration(session.durationMs()), Ui.TEXT);
        if (chargingAnalysis) {
            reportDistance.setLabel("SoC Gained");
            reportSoc.setLabel("Energy Added");
            reportEnergy.setLabel("Charge Added");
            reportSpeed.setLabel("Peak Power");
            reportEfficiency.setLabel("Average Power");
            reportDistance.set(signedValue(socChange, 1, " %"), Ui.POSITIVE);
            reportSoc.set(value(session.chargeInputWh, 0, " Wh"), Ui.POSITIVE);
            reportEnergy.set(value(session.chargeInputAh, 2, " Ah"), Ui.PRIMARY);
            reportSpeed.set(value(session.peakChargeKw, 2, " kW"), Ui.PRIMARY);
            reportEfficiency.set(value(session.averageChargeKw(), 2, " kW"), Ui.TEXT);
            timelineCardSummary.setChips(
                    Chip.of(value(session.peakChargeKw, 2, " kW peak"), Ui.MUTED),
                    Chip.of(value(session.chargeInputWh, 0, " Wh into pack"), Ui.MUTED),
                    Chip.of(session.points.size() + " samples", Ui.MUTED));
        } else {
            reportDistance.setLabel("Distance");
            reportSoc.setLabel("SoC Change");
            reportEnergy.setLabel("Energy Used");
            reportSpeed.setLabel("Peak Speed");
            reportEfficiency.setLabel("Efficiency");
            reportDistance.set(value(session.distanceKm, 2, " km"), Ui.PRIMARY);
            reportSoc.set(signedValue(socChange, 1, " %"), socChange < -10 ? Ui.WARNING : Ui.POSITIVE);
            reportEnergy.set(value(session.energyUsedWh, 0, " Wh"), Ui.WARNING);
            reportSpeed.set(value(session.peakSpeedKph, 1, " km/h"), Ui.PRIMARY);
            reportEfficiency.set(value(session.netEfficiencyWhPerKm(), 1, " Wh/km"), Ui.TEXT);
            efficiencyCardSummary.setChips(
                    Chip.of(value(session.energyUsedWh, 0, " Wh gross"), Ui.MUTED),
                    Chip.of(value(session.regenWh, 0, " Wh regen"), Ui.MUTED),
                    Chip.of(value(session.netEfficiencyWhPerKm(), 1, " Wh/km net"), Ui.MUTED));
            timelineCardSummary.setChips(
                    Chip.of(value(session.peakSpeedKph, 1, " km/h peak"), Ui.MUTED),
                    Chip.of(CanRecorder.formatDuration(session.movingMs) + " moving", Ui.MUTED),
                    Chip.of(session.points.size() + " samples", Ui.MUTED));
        }

        int spCol = spreadColor(session.maxCellSpreadMv);
        if (session.mostFrequentLowestCell >= 0) {
            cellsCardSummary.setChips(
                    Chip.of("C" + String.format(Locale.ROOT, "%02d",
                            session.mostFrequentLowestCell + 1) + " lowest under load", Ui.WARNING),
                    Chip.of(value(session.maxCellSpreadMv, 0, " mV peak spread"), spCol));
        } else {
            cellsCardSummary.setChips(
                    Chip.of(value(session.maxCellSpreadMv, 0, " mV peak spread"), spCol),
                    Chip.of("14S sync replay", Ui.MUTED));
        }

        updateBatteryFindingsChips(session);
        updateRideFindingsChips(session);
        updateFaultsCardSummary(session);
        String quality = streamQuality(session);
        int qCol = "Continuous capture".equals(quality) ? Ui.MUTED : Ui.WARNING;
        if (session.mcuZeroFramesSkipped > 0 || session.mcuTempZeroDropouts > 0) {
            coverageCardSummary.setChips(
                    Chip.of(String.format(Locale.ROOT, "%.1f%% decoded", session.knownPercent()), Ui.MUTED),
                    Chip.of(session.uniqueIds + " IDs", Ui.MUTED),
                    Chip.of(quality, qCol),
                    Chip.of("MCU off: " + (session.mcuZeroFramesSkipped + session.mcuTempZeroDropouts) + " skipped", Ui.MUTED));
        } else {
            coverageCardSummary.setChips(
                    Chip.of(String.format(Locale.ROOT, "%.1f%% decoded", session.knownPercent()), Ui.MUTED),
                    Chip.of(session.uniqueIds + " IDs", Ui.MUTED),
                    Chip.of(quality, qCol));
        }

        timeline.setSession(session);
        boolean defaultHideStops = !chargingAnalysis && timeline.projection().hasStops();
        timeline.setHideStops(defaultHideStops);
        scrubber.setSession(session, timeline.projection(), defaultHideStops);
        cellScrubber.setSession(session, timeline.projection(), defaultHideStops);
        refreshStopToggleUi();
        cellGraph.setSession(session);
        cellGraph.setAllCellsVisible(true);
        cellGraph.setShowMean(true);
        refreshCellFilterUi();
        breakdown.setSession(session);
        int lastIndex = Math.max(0, session.points.size() - 1);
        timeline.setSelectedIndex(lastIndex);
        updateSelectedPoint(lastIndex, null);
        setCellViewMode(0);
        setChartMode(chargingAnalysis ? CanSessionTimelineView.CHARGE : CanSessionTimelineView.RIDE);
        populateFindings(session);
        populateFaultCorrelation(session);
        populateBusCoverage(session);
        Ui.reveal(analysisContent, 0L);
    }

    private void updateBatteryFindingsChips(CanDumpAnalyzer.Session session) {
        if (chargingAnalysis) {
            batteryFindingsSummary.setChips(
                    Chip.of(value(session.maxCellSpreadMv, 0, " mV peak spread"),
                            spreadColor(session.maxCellSpreadMv)),
                    Chip.of(session.balancingObserved
                                    ? "Up to " + session.maxBalancingCells + " balancing"
                                    : "No balancing observed",
                            session.balancingObserved ? Ui.WARNING : Ui.MUTED));
            return;
        }
        String cellChip = session.mostFrequentLowestCell >= 0 && session.loadedCellSamples >= 3
                ? "C" + String.format(Locale.ROOT, "%02d", session.mostFrequentLowestCell + 1) + " lowest under load"
                : "Needs more load samples";
        int cellCol = session.mostFrequentLowestCell >= 0 && session.loadedCellSamples >= 3 ? Ui.WARNING : Ui.MUTED;
        if (session.resistanceStepSamples >= 3 && finite(session.apparentPackResistanceMilliOhm)) {
            batteryFindingsSummary.setChips(
                    Chip.of(cellChip, cellCol),
                    Chip.of(value(session.apparentPackResistanceMilliOhm, 1, " mΩ pack R"), Ui.MUTED));
        } else {
            batteryFindingsSummary.setChips(Chip.of(cellChip, cellCol));
        }
    }

    private void updateRideFindingsChips(CanDumpAnalyzer.Session session) {
        if (chargingAnalysis) {
            if (session.chargingIntentMismatch()) {
                rideFindingsSummary.setChips(
                        Chip.of("No charging activity detected", Ui.WARNING),
                        Chip.of(value(session.maxPackC, 1, " °C pack peak"), tempColor(session.maxPackC)));
            } else {
                rideFindingsSummary.setChips(
                        Chip.of(value(session.chargeInputWh, 0, " Wh into pack"), Ui.MUTED),
                        Chip.of(value(session.averageChargeKw(), 2, " kW average"), Ui.MUTED),
                        Chip.of(value(session.maxPackC, 1, " °C pack peak"), tempColor(session.maxPackC)));
            }
            return;
        }
        String topMode = null;
        long topMs = -1L;
        for (Map.Entry<String, CanDumpAnalyzer.ModeStat> entry : session.modeStats.entrySet()) {
            CanDumpAnalyzer.ModeStat stat = entry.getValue();
            if (stat.timeMs >= 200L && stat.timeMs > topMs) {
                topMs = stat.timeMs;
                topMode = entry.getKey();
            }
        }
        String thirdText = session.railFaultObserved ? "Rail fault"
                : (topMode != null ? topMode + " mode" : "Rails healthy");
        int thirdColor = session.railFaultObserved ? Ui.ERROR
                : (topMode != null ? Ui.MUTED : Ui.POSITIVE);
        rideFindingsSummary.setChips(
                Chip.of(value(session.regenRecoveryPercent(), 1, "% regen"), Ui.MUTED),
                Chip.of(value(session.maxMotorC, 1, " °C motor"), tempColor(session.maxMotorC)),
                Chip.of(thirdText, thirdColor));
    }

    private String streamQuality(CanDumpAnalyzer.Session session) {
        if (session.invalidLines > 0 || session.movingSpeedGapCount > 0) return "Review gaps";
        if (session.streamGapCount > 0) return "Minor pauses";
        return "Continuous capture";
    }

    private void clearAnalysis() {
        analysisGeneration++;
        analyzedFile = null;
        analyzedSession = null;
        analysisContent.setVisibility(View.GONE);
        analysisTitle.setText("Choose or import a recording");
        analysisState.setVisibility(View.VISIBLE);
        analysisState.setText("Works offline.");
        analysisBadge.setText("OFFLINE");
        stopToggleRow.setVisibility(View.GONE);
        analysisStatsStrip.setVisibility(View.GONE);
        setAnalysisProgressState(false, "", -1, Ui.PRIMARY);
    }

    private void setAnalysisProgressState(boolean showBar, String label, int percent, int color) {
        boolean hasLabel = label != null && !label.isEmpty();
        analysisProgressRow.setVisibility(hasLabel ? View.VISIBLE : View.GONE);
        analysisProgress.setText(hasLabel ? label : "");
        analysisProgress.setTextColor(color);
        if (percent >= 0 && showBar) {
            analysisPercent.setVisibility(View.VISIBLE);
            analysisPercent.setText(percent + "%");
            analysisPercent.setTextColor(color);
        } else {
            analysisPercent.setVisibility(View.GONE);
            analysisPercent.setText("");
        }
        analysisProgressTrack.setVisibility(showBar ? View.VISIBLE : View.GONE);
        if (showBar) {
            int clamped = Math.max(0, Math.min(100, percent));
            float fillW = clamped / 100f;
            ((LinearLayout.LayoutParams) analysisProgressFill.getLayoutParams()).weight = fillW;
            ((LinearLayout.LayoutParams) analysisProgressRemain.getLayoutParams()).weight = 1f - fillW;
            analysisProgressFill.requestLayout();
            analysisProgressRemain.requestLayout();
        }
    }

    private void setChartMode(int mode) {
        timeline.setMode(mode);
        scrubber.setSidePaddingPx(Ui.dp(activity, timeline.plotLeftDp()));
        Ui.styleSegment(chartRide, mode == CanSessionTimelineView.RIDE
                || mode == CanSessionTimelineView.CHARGE);
        Ui.styleSegment(chartPower, mode == CanSessionTimelineView.POWER
                || mode == CanSessionTimelineView.CHARGE_TAPER);
        Ui.styleSegment(chartThermal, mode == CanSessionTimelineView.THERMAL
                || mode == CanSessionTimelineView.CHARGE_THERMAL);
        Ui.styleSegment(chartCells, mode == CanSessionTimelineView.CELLS
                || mode == CanSessionTimelineView.CHARGE_DIVERGENCE);
        boolean isSocMode = mode == CanSessionTimelineView.CHARGE_TAPER
                || mode == CanSessionTimelineView.CHARGE_DIVERGENCE;
        scrubber.setHideStops(timeline.isHideStops() && !isSocMode);
        scrubber.setFraction(timeline.selectedFraction());
    }

    private void setCellViewMode(int mode) {
        cellViewMode = Math.max(0, Math.min(2, mode));
        Ui.styleSegment(cellViewGrid, cellViewMode == 0);
        Ui.styleSegment(cellViewGraph, cellViewMode == 1);
        Ui.styleSegment(cellViewFingerprint, cellViewMode == 2);
        cellReplay.setVisibility(cellViewMode == 0 ? View.VISIBLE : View.GONE);
        cellGraph.setVisibility(cellViewMode == 1 ? View.VISIBLE : View.GONE);
        cellFingerprint.setVisibility(cellViewMode == 2 ? View.VISIBLE : View.GONE);
        cellFilterPanel.setVisibility(cellViewMode == 1 ? View.VISIBLE : View.GONE);
    }

    private TextView filterActionChip(String label, View.OnClickListener listener) {
        TextView view = Ui.text(activity, label, 11f, Ui.TEXT);
        view.setTypeface(Ui.uiSemiBold(view.getContext()));
        view.setPadding(Ui.dp(activity, 11), Ui.dp(activity, 6), Ui.dp(activity, 11), Ui.dp(activity, 6));
        view.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 10, 0));
        view.setOnClickListener(listener);
        return view;
    }

    private void styleCellFilterChip(int index) {
        TextView chip = cellFilterChips[index];
        if (chip == null) return;
        boolean on = cellGraph.isCellVisible(index);
        int accent = CanCellGraphView.cellColor(index);
        if (on) {
            chip.setTextColor(accent);
            chip.setBackground(Ui.round(activity, Ui.alpha(accent, 0x26), 10, 0));
        } else {
            chip.setTextColor(Ui.alpha(Ui.MUTED, 0x75));
            chip.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 10, 0));
        }
    }

    private void styleMeanToggle() {
        boolean on = cellGraph.isShowMean();
        if (on) {
            cellMeanToggle.setTextColor(Ui.ACCENT_TEXT);
            cellMeanToggle.setBackground(Ui.round(activity, Ui.PRIMARY, 10, 0));
        } else {
            cellMeanToggle.setTextColor(Ui.MUTED);
            cellMeanToggle.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 10, 0));
        }
    }

    private void refreshCellFilterUi() {
        for (int i = 0; i < 14; i++) styleCellFilterChip(i);
        styleMeanToggle();
    }

    private void selectOutlierCells() {
        if (analyzedSession == null || analyzedSession.points.isEmpty()) return;
        double[] peakDev = new double[14];
        for (CanDumpAnalyzer.Point point : analyzedSession.points) {
            double mean = CanSessionTimelineView.meanCell(point.cells);
            if (!CanSessionTimelineView.finite(mean) || point.cells == null) continue;
            for (int i = 0; i < 14 && i < point.cells.length; i++) {
                double v = point.cells[i];
                if (CanSessionTimelineView.finite(v) && v > 1.5 && v < 5.0) {
                    peakDev[i] = Math.max(peakDev[i], Math.abs(v - mean));
                }
            }
        }
        boolean[] mask = new boolean[14];
        int count = 0;
        for (int i = 0; i < 14; i++) {
            if (peakDev[i] >= 0.015) {
                mask[i] = true;
                count++;
            }
        }
        if (count < 2) {
            int first = -1;
            int second = -1;
            for (int i = 0; i < 14; i++) {
                if (first < 0 || peakDev[i] > peakDev[first]) {
                    second = first;
                    first = i;
                } else if (second < 0 || peakDev[i] > peakDev[second]) {
                    second = i;
                }
            }
            if (first >= 0) mask[first] = true;
            if (second >= 0) mask[second] = true;
        }
        cellGraph.setVisibleMask(mask);
        refreshCellFilterUi();
    }

    private void updateSelectedPoint(int index, TimelineScrubberView source) {
        if (analyzedSession == null || analyzedSession.points.isEmpty()) return;
        index = Math.max(0, Math.min(index, analyzedSession.points.size() - 1));
        selectedPointIndex = index;
        CanDumpAnalyzer.Point point = analyzedSession.points.get(index);
        cellReplay.setPoint(point);
        cellFingerprint.setPoint(point);
        cellGraph.setSelectedIndex(index);
        scrubStrip.update(analyzedSession, point);
        String replayClock = CanSessionTimelineView.isWallClock(analyzedSession)
                ? CanSessionTimelineView.formatClockIst(analyzedSession.firstTimestampMs + point.elapsedMs)
                        + " · " + CanRecorder.formatDuration(point.elapsedMs)
                : CanRecorder.formatDuration(point.elapsedMs);
        cellReplayTime.setText(replayClock);
        cellReplayLoad.setText(value(point.packA, 1, " A") + " · "
                + (chargingAnalysis ? value(point.packV, 2, " V") : value(point.speedKph, 1, " km/h")));
        float fraction = timeline.selectedFraction();
        scrubber.setSelectedElapsedMs(point.elapsedMs);
        cellScrubber.setSelectedElapsedMs(point.elapsedMs);
        if (source != scrubber) scrubber.setFraction(fraction);
        if (source != cellScrubber) cellScrubber.setFraction(fraction);
    }

    private void populateFindings(CanDumpAnalyzer.Session session) {
        batteryFindingsHost.removeAllViews();
        rideFindingsHost.removeAllViews();
        if (session == null) return;
        if (chargingAnalysis) {
            populateChargingFindings(session);
            return;
        }

        addHeaderTo(batteryFindingsHost, "HEALTH & CELL BALANCE", true);
        String dcirMedian = value(session.bmsCellDcirMedianMilliOhm, 2, " mΩ");
        String dcirPeak = session.bmsHighestDcirCell >= 0
                ? cellTag(session.bmsHighestDcirCell) + " ("
                        + value(session.bmsHighestDcirDeviationPercent, 0, "% above med)")
                : "-";
        String capStatus = finite(session.projectedFullCapacityAh())
                ? value(session.projectedFullCapacityAh(), 2, " Ah") + " / " + value(session.projectedFullEnergyWh(), 0, " Wh")
                : "Skipped (" + value(Math.abs(session.socChange()), 1, "% / 30% ΔSOC)");
        String healthNote = finite(session.projectedFullCapacityAh())
                ? "BMS SOH values are controller-reported, not a SOLA controlled discharge test."
                : "BMS SOH values are controller-reported. Capacity SOH requires ≥ 30% ΔSOC plus a rated-capacity reference.";
        View.OnClickListener healthDialog = v -> showFindingDialog(
                "HEALTH", "Battery health sources", value(session.bmsReportedSoh, 0, "%"), sohColor(session.bmsReportedSoh),
                healthNote,
                "BMS reported SOH", value(session.bmsReportedSoh, 0, "%"),
                "BMS cycle metric", value(session.bmsCycleSoh, 0, "%"),
                "Learned cell cap", value(session.learnedUsableCellAh, 2, " Ah"),
                "Window projection", capStatus,
                "BMS cell DCIR median", dcirMedian,
                "BMS highest DCIR cell", dcirPeak);

        String weakVal = (session.mostFrequentLowestCell >= 0 && session.loadedCellSamples >= 3)
                ? cellTag(session.mostFrequentLowestCell) + " · " + value(session.mostFrequentLowestPercent, 0, "%")
                : "-";
        int weakCol = (session.mostFrequentLowestCell >= 0 && session.loadedCellSamples >= 3)
                ? (session.mostFrequentLowestPercent >= 60 ? Ui.WARNING : Ui.PRIMARY) : Ui.MUTED;
        View.OnClickListener spreadDialog = v -> showFindingDialog(
                "BALANCE", "Cell spread & load sag", value(session.maxCellSpreadMv, 0, " mV"), spreadColor(session.maxCellSpreadMv),
                "Peak synchronized cell spread and lowest-cell frequency reflect voltage behavior across real ride loads.",
                "Peak sync spread", value(session.maxCellSpreadMv, 0, " mV"),
                "Lowest under load", weakVal,
                "Loaded sync samples", String.valueOf(session.loadedCellSamples),
                "Pack temp spread", value(session.maxPackTempSpreadC, 1, " °C"),
                "Balancing", session.balancingObserved
                        ? "Observed (up to " + session.maxBalancingCells + " cells)" : "Not observed");

        String packRVal = (session.resistanceStepSamples >= 3 && finite(session.apparentPackResistanceMilliOhm))
                ? value(session.apparentPackResistanceMilliOhm, 1, " mΩ") : "-";
        int packRCol = (session.resistanceStepSamples >= 3 && finite(session.apparentPackResistanceMilliOhm))
                ? Ui.PRIMARY : Ui.MUTED;
        String highRCell = (session.resistanceStepSamples >= 3 && session.highestResistanceCell >= 0)
                ? cellTag(session.highestResistanceCell) + " "
                        + value(session.apparentCellResistanceMilliOhm[session.highestResistanceCell], 2, " mΩ")
                        + " (" + signedValue(session.highestResistanceDeviationPercent, 0, "% vs med)")
                : "-";
        View.OnClickListener resDialog = v -> showFindingDialog(
                "IMPEDANCE", "Ride-derived resistance", packRVal, packRCol,
                "Estimated from matched ΔV/ΔI load transitions during the ride. Not a lab HPPC impedance test.",
                "Apparent pack R", packRVal,
                "Matched ΔI steps", session.resistanceStepSamples + " (min 3)",
                "Highest cell R", highRCell,
                "Pack temp spread", value(session.maxPackTempSpreadC, 1, " °C"),
                "Balancing", session.balancingObserved
                        ? "Observed (" + session.maxBalancingCells + " cells)" : "Not observed");

        addTileRowTo(batteryFindingsHost,
                makeFindingTile("BMS SOH", value(session.bmsReportedSoh, 0, "%"),
                        sohColor(session.bmsReportedSoh), healthDialog),
                makeFindingTile("Learned cell", value(session.learnedUsableCellAh, 2, " Ah"),
                        Ui.TEXT, healthDialog));
        addTileRowTo(batteryFindingsHost,
                makeFindingTile("Peak cell spread", value(session.maxCellSpreadMv, 0, " mV"),
                        spreadColor(session.maxCellSpreadMv), spreadDialog),
                makeFindingTile("Weakest cell", weakVal, weakCol, spreadDialog));
        addTileRowTo(batteryFindingsHost,
                makeFindingTile("Pack temp spread", value(session.maxPackTempSpreadC, 1, " °C"),
                        session.maxPackTempSpreadC >= 5.0 ? Ui.WARNING : Ui.TEXT, spreadDialog),
                makeFindingTile("Apparent pack R", packRVal, packRCol, resDialog));

        addHeaderTo(rideFindingsHost, "ENERGY & RECOVERY", true);
        View.OnClickListener energyDialog = v -> showFindingDialog(
                "ENERGY", "Energy & recovery balance", value(session.netEnergyWh(), 0, " Wh"), Ui.PRIMARY,
                "Recovery ratio divides battery-side regen energy by gross discharge energy (not drivetrain efficiency).",
                "Gross discharge", value(session.energyUsedWh, 1, " Wh") + " / " + value(session.dischargeAh, 3, " Ah"),
                "Regen recovered", value(session.regenWh, 0, " Wh") + " / " + value(session.regenAh, 3, " Ah"),
                "Recovery ratio", value(session.regenRecoveryPercent(), 1, "%"),
                "Net energy used", value(session.netEnergyWh(), 0, " Wh"),
                "Net efficiency", value(session.netEfficiencyWhPerKm(), 1, " Wh/km"),
                "Gross efficiency", value(session.efficiencyWhPerKm(), 1, " Wh/km"));
        View.OnClickListener brakeDialog = v -> showFindingDialog(
                "BRAKING", "Braking & regen split", value(session.brakeRegenCoveragePercent(), 0, "% of hold"), Ui.POSITIVE,
                "Compares energy recovered while either brake switch was active versus coasting off-throttle regen.",
                "Front / rear presses", session.frontBrakePresses + " / " + session.rearBrakePresses,
                "Brake held total", CanRecorder.formatDuration(session.brakeHeldMs),
                "Brake regen energy", value(session.brakeRegenWh, 1, " Wh"),
                "Coast regen energy", value(session.coastRegenWh, 1, " Wh"),
                "Regen on brakes", value(session.brakeRegenCoveragePercent(), 0, "% of hold time"));
        View.OnClickListener powerDialog = v -> showFindingDialog(
                "POWER", "Peak power & BMS limits", value(session.peakDischargeKw, 2, " kW"), Ui.TEXT,
                "Minimum BMS limits indicate whether thermal or low-SOC derating constrained discharge or regen.",
                "Peak discharge", value(session.peakDischargeKw, 2, " kW"),
                "Peak regen", value(session.peakRegenKw, 2, " kW"),
                "Min discharge limit", value(session.minDischargeLimitKw, 2, " kW"),
                "Min regen limit", value(session.minRegenLimitKw, 2, " kW"),
                "Derating observed", session.deratingMs > 0
                        ? CanRecorder.formatDuration(session.deratingMs) : "Not observed");

        addTileRowTo(rideFindingsHost,
                makeFindingTile("Net energy", value(session.netEnergyWh(), 0, " Wh"), Ui.PRIMARY, energyDialog),
                makeFindingTile("Regen recovered", value(session.regenRecoveryPercent(), 1, "%"),
                        Ui.POSITIVE, energyDialog));
        addTileRowTo(rideFindingsHost,
                makeFindingTile("Peak discharge", value(session.peakDischargeKw, 2, " kW"), Ui.TEXT, powerDialog),
                makeFindingTile("Brakes (F / R)", session.frontBrakePresses + " / " + session.rearBrakePresses,
                        Ui.TEXT, brakeDialog));
        addRegenSplitBarCard(rideFindingsHost, session, brakeDialog);

        java.util.List<Map.Entry<String, CanDumpAnalyzer.ModeStat>> activeModes = new java.util.ArrayList<>();
        long totalModeMs = 0L;
        for (Map.Entry<String, CanDumpAnalyzer.ModeStat> entry : session.modeStats.entrySet()) {
            CanDumpAnalyzer.ModeStat stat = entry.getValue();
            if (stat.timeMs < 200L && stat.distanceKm < 0.005) continue;
            activeModes.add(entry);
            totalModeMs += Math.max(0L, stat.timeMs);
        }
        if (totalModeMs > 0L && !activeModes.isEmpty()) {
            addHeaderTo(rideFindingsHost, "DRIVE MODES", false);
            addModeBreakdownCard(rideFindingsHost, activeModes, totalModeMs);
        }

        addHeaderTo(rideFindingsHost, "THERMALS & RAILS", false);
        View.OnClickListener rideDialog = v -> showFindingDialog(
                "RIDE", "Motion & grade", CanRecorder.formatDuration(session.movingMs), Ui.TEXT,
                "Average moving speed excludes idle/stationary segments.",
                "Moving time", CanRecorder.formatDuration(session.movingMs),
                "Idle time", CanRecorder.formatDuration(session.idleMs),
                "Avg moving speed", value(session.averageMovingSpeedKph(), 1, " km/h"),
                "Min inclination", value(session.minInclinationDeg, 1, "°"),
                "Max inclination", value(session.maxInclinationDeg, 1, "°"));
        View.OnClickListener thermalDialog = v -> showFindingDialog(
                "THERMALS", "Peak temperatures", value(session.maxMotorC, 1, " °C"), tempColor(session.maxMotorC),
                "Highest decoded sensor readings recorded during this session. All-zero MCU power-off frames are excluded.",
                "Pack peak", value(session.maxPackC, 1, " °C"),
                "MCU peak", value(session.maxMcuC, 1, " °C"),
                "Motor peak", value(session.maxMotorC, 1, " °C"),
                "Pack temp spread", value(session.maxPackTempSpreadC, 1, " °C"));
        String packRange = finite(session.minPackV) && finite(session.maxPackV)
                ? value(session.minPackV, 2, "") + "–" + value(session.maxPackV, 2, " V") : "-";
        View.OnClickListener voltDialog = v -> showFindingDialog(
                "VOLTAGE", "Pack voltage window", packRange, Ui.TEXT,
                "Minimum pack voltage reflects heavy load sag; maximum reflects regen peaks or resting charge.",
                "Pack min voltage", value(session.minPackV, 2, " V"),
                "Pack max voltage", value(session.maxPackV, 2, " V"),
                "Peak sync spread", value(session.maxCellSpreadMv, 0, " mV"));
        String dcdcRange = finite(session.minDcdcV) && finite(session.maxDcdcV)
                ? value(session.minDcdcV, 1, "") + "–" + value(session.maxDcdcV, 1, " V") : "-";
        int railColor = !finite(session.minDcdcV) ? Ui.MUTED : session.railFaultObserved ? Ui.ERROR : Ui.POSITIVE;
        View.OnClickListener railDialog = v -> showFindingDialog(
                "12V RAIL", "Auxiliary & power limits", dcdcRange, railColor,
                "Monitors 12V DCDC regulation and BMS PGOOD stability alongside power limits.",
                "12V DCDC range", dcdcRange,
                "Rail status", session.railFaultObserved ? "PGOOD drop observed" : "Rails healthy",
                "Min disch limit", value(session.minDischargeLimitKw, 2, " kW"),
                "Min regen limit", value(session.minRegenLimitKw, 2, " kW"),
                "Derating time", session.deratingMs > 0
                        ? CanRecorder.formatDuration(session.deratingMs) : "Not observed");

        addTileRowTo(rideFindingsHost,
                makeFindingTile("Moving / idle",
                        CanRecorder.formatDuration(session.movingMs) + " / " + CanRecorder.formatDuration(session.idleMs),
                        Ui.TEXT, rideDialog),
                makeFindingTile("Motor peak", value(session.maxMotorC, 1, " °C"),
                        tempColor(session.maxMotorC), thermalDialog));
        addTileRowTo(rideFindingsHost,
                makeFindingTile("Pack voltage", packRange, Ui.TEXT, voltDialog),
                makeFindingTile("12V DCDC rail", dcdcRange, railColor, railDialog));
    }

    private void populateChargingFindings(CanDumpAnalyzer.Session session) {
        addHeaderTo(batteryFindingsHost, "CELLS & BALANCING", true);
        View.OnClickListener cellsDialog = v -> showFindingDialog(
                "CELLS", "Charging cell behaviour", value(session.maxCellSpreadMv, 0, " mV"),
                spreadColor(session.maxCellSpreadMv),
                "Uses synchronized 14S samples captured during this recording.",
                "Peak cell spread", value(session.maxCellSpreadMv, 0, " mV"),
                "Pack temperature spread", value(session.maxPackTempSpreadC, 1, " °C"),
                "Balancing", session.balancingObserved
                        ? "Observed, up to " + session.maxBalancingCells + " cells" : "Not observed",
                "Balancing time", CanRecorder.formatDuration(session.balancingMs),
                "BMS cell DCIR median", value(session.bmsCellDcirMedianMilliOhm, 2, " mΩ"));
        addTileRowTo(batteryFindingsHost,
                makeFindingTile("Peak cell spread", value(session.maxCellSpreadMv, 0, " mV"),
                        spreadColor(session.maxCellSpreadMv), cellsDialog),
                makeFindingTile("Pack temp spread", value(session.maxPackTempSpreadC, 1, " °C"),
                        session.maxPackTempSpreadC >= 5.0 ? Ui.WARNING : Ui.TEXT, cellsDialog));
        addTileRowTo(batteryFindingsHost,
                makeFindingTile("Balancing", session.balancingObserved
                                ? session.maxBalancingCells + " cells" : "Not observed",
                        session.balancingObserved ? Ui.WARNING : Ui.MUTED, cellsDialog),
                makeFindingTile("BMS cell DCIR", value(session.bmsCellDcirMedianMilliOhm, 2, " mΩ"),
                        Ui.TEXT, cellsDialog));

        addHeaderTo(rideFindingsHost, "CHARGE INPUT", true);
        View.OnClickListener energyDialog = v -> showFindingDialog(
                "CHARGING", "Energy accepted by pack", value(session.chargeInputWh, 0, " Wh"), Ui.POSITIVE,
                "Pack-side DC energy only. Wall energy and charger efficiency require an external AC measurement.",
                "Energy accepted", value(session.chargeInputWh, 1, " Wh"),
                "Charge accepted", value(session.chargeInputAh, 3, " Ah"),
                "Average charge power", value(session.averageChargeKw(), 2, " kW"),
                "Peak charge power", value(session.peakChargeKw, 2, " kW"),
                "Peak charge current", value(session.peakChargeA, 2, " A"),
                "Charging evidence", session.hasChargingEvidence() ? "Observed" : "Not observed");
        addTileRowTo(rideFindingsHost,
                makeFindingTile("Energy into pack", value(session.chargeInputWh, 0, " Wh"),
                        session.hasChargingEvidence() ? Ui.POSITIVE : Ui.MUTED, energyDialog),
                makeFindingTile("Charge added", value(session.chargeInputAh, 2, " Ah"),
                        session.hasChargingEvidence() ? Ui.PRIMARY : Ui.MUTED, energyDialog));
        addTileRowTo(rideFindingsHost,
                makeFindingTile("Average power", value(session.averageChargeKw(), 2, " kW"),
                        Ui.TEXT, energyDialog),
                makeFindingTile("Peak power", value(session.peakChargeKw, 2, " kW"),
                        Ui.PRIMARY, energyDialog));

        addHeaderTo(rideFindingsHost, "CHARGE CONDITIONS", false);
        View.OnClickListener conditionsDialog = v -> showFindingDialog(
                "CONDITIONS", "Charging conditions", value(session.maxPackC, 1, " °C"),
                tempColor(session.maxPackC),
                "Temperature, voltage and cell spread provide the context needed to compare charging sessions.",
                "SoC start", value(session.startSoc, 1, "%"),
                "SoC end", value(session.endSoc, 1, "%"),
                "SoC gained", signedValue(session.socChange(), 1, "%"),
                "Pack voltage", value(session.minPackV, 2, " V") + " to "
                        + value(session.maxPackV, 2, " V"),
                "Pack temperature peak", value(session.maxPackC, 1, " °C"),
                "Peak cell spread", value(session.maxCellSpreadMv, 0, " mV"));
        addTileRowTo(rideFindingsHost,
                makeFindingTile("SoC gained", signedValue(session.socChange(), 1, " %"),
                        Ui.POSITIVE, conditionsDialog),
                makeFindingTile("Pack temp peak", value(session.maxPackC, 1, " °C"),
                        tempColor(session.maxPackC), conditionsDialog));
        addTileRowTo(rideFindingsHost,
                makeFindingTile("Pack voltage min", value(session.minPackV, 2, " V"), Ui.TEXT, conditionsDialog),
                makeFindingTile("Pack voltage max", value(session.maxPackV, 2, " V"), Ui.TEXT, conditionsDialog));
    }

    private LinearLayout clickableSurface(View.OnClickListener clickListener) {
        LinearLayout box = Ui.column(activity);
        box.setBackground(clickableSurfaceBg());
        if (clickListener != null) {
            box.setClickable(true);
            box.setFocusable(true);
            box.setOnClickListener(clickListener);
        }
        return box;
    }

    private android.graphics.drawable.Drawable clickableSurfaceBg() {
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Ui.alpha(Ui.PRIMARY, 0x22)),
                Ui.subCardWash(activity), null);
    }

    private TextView addStripCol(LinearLayout strip, String label, String initial) {
        LinearLayout col = Ui.column(activity);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView lbl = Ui.text(activity, label.toUpperCase(Locale.ROOT), 10f, Ui.DIM);
        lbl.setTypeface(Ui.uiSemiBold(lbl.getContext()));
        lbl.setLetterSpacing(0f);
        lbl.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView val = Ui.text(activity, initial, 16f, Ui.TEXT);
        val.setTypeface(Ui.uiSemiBold(val.getContext()));
        val.setFontFeatureSettings("tnum");
        val.setSingleLine(true);
        val.setGravity(Gravity.CENTER_HORIZONTAL);
        val.setPadding(0, Ui.dp(activity, 2), 0, 0);
        col.addView(lbl);
        col.addView(val);
        strip.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        return val;
    }

    private void addHeaderTo(LinearLayout target, String title, boolean first) {
        TextView header = Ui.text(activity, title, 11f, Ui.MUTED);
        header.setTypeface(Ui.uiSemiBold(header.getContext()));
        header.setLetterSpacing(0f);
        header.setPadding(Ui.dp(activity, 6), Ui.dp(activity, first ? 4 : 14), Ui.dp(activity, 6), Ui.dp(activity, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        target.addView(header, lp);
    }

    private LinearLayout makeFindingTile(String label, String valueText, int valueColor,
                                         View.OnClickListener clickListener) {
        LinearLayout tile = clickableSurface(clickListener);
        tile.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        tile.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout top = Ui.row(activity);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.text(activity, label.toUpperCase(Locale.ROOT), 10f, Ui.DIM);
        name.setTypeface(Ui.uiSemiBold(name.getContext()));
        name.setLetterSpacing(0f);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView val = Ui.text(activity, valueText, 16f, valueColor);
        val.setTypeface(Ui.uiSemiBold(val.getContext()));
        val.setFontFeatureSettings("tnum");
        val.setSingleLine(true);
        val.setEllipsize(android.text.TextUtils.TruncateAt.END);
        val.setPadding(0, Ui.dp(activity, 2), 0, 0);
        tile.addView(top);
        tile.addView(val);
        return tile;
    }

    private void addTileRowTo(LinearLayout target, View left, View right) {
        if (right == null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(activity, 8);
            target.addView(left, lp);
            return;
        }
        LinearLayout row = Ui.row(activity);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, -1, 1f);
        leftLp.rightMargin = Ui.dp(activity, 8);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, -1, 1f);
        row.addView(left, leftLp);
        row.addView(right, rightLp);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = Ui.dp(activity, 8);
        target.addView(row, rowLp);
    }

    private void populateBusCoverage(CanDumpAnalyzer.Session session) {
        busCoverageHost.removeAllViews();
        if (session == null) return;

        String quality = streamQuality(session);
        int qCol = "Continuous capture".equals(quality) ? Ui.POSITIVE : Ui.WARNING;
        View.OnClickListener detailsDialog = v -> showFindingDialog(
                "BUS STREAM", "CAN bus stream diagnostics",
                String.format(Locale.ROOT, "%.1f%%", session.knownPercent()), Ui.PRIMARY,
                "Summarizes decoded DBC frame coverage, sampling cadence, and recording gaps across the CAN bus.",
                "Known frames", String.format(Locale.ROOT, "%.1f%%", session.knownPercent()),
                "Unique CAN IDs", String.valueOf(session.uniqueIds),
                "Invalid lines", String.format(Locale.ROOT, "%,d", session.invalidLines),
                "Energy ticks", String.format(Locale.ROOT, "%,d", session.energySamples),
                "Speed ticks", String.format(Locale.ROOT, "%,d", session.speedSamples),
                "Max bus pause", session.maxFrameGapMs + " ms",
                "Max speed pause", session.maxSpeedGapMs + " ms",
                "Moving speed gaps", String.valueOf(session.movingSpeedGapCount),
                "Bus gaps >250ms", String.valueOf(session.streamGapCount),
                "MCU zero frames skipped", String.format(Locale.ROOT, "%,d", session.mcuZeroFramesSkipped),
                "MCU 0/0°C dropouts skipped", String.format(Locale.ROOT, "%,d", session.mcuTempZeroDropouts),
                "Stream status", quality);

        addTileRowTo(busCoverageHost,
                makeFindingTile("Decoded rate", String.format(Locale.ROOT, "%.1f%%", session.knownPercent()),
                        Ui.PRIMARY, detailsDialog),
                makeFindingTile("Unique CAN IDs", String.valueOf(session.uniqueIds),
                        Ui.TEXT, detailsDialog));
        addTileRowTo(busCoverageHost,
                makeFindingTile("Ticks (E / S)", String.format(Locale.ROOT, "%,d / %,d",
                        session.energySamples, session.speedSamples), Ui.TEXT, detailsDialog),
                makeFindingTile("Stream quality", quality, qCol, detailsDialog));

        if (session.topIds.isEmpty()) return;
        addHeaderTo(busCoverageHost, "BUSIEST IDS", false);

        LinearLayout table = Ui.column(activity);
        table.setPadding(0, Ui.dp(activity, 2), 0, 0);

        LinearLayout head = Ui.row(activity);
        head.setPadding(0, 0, 0, Ui.dp(activity, 6));
        head.addView(monoCell("ID", 10.5f, Ui.MUTED, true, Gravity.START),
                new LinearLayout.LayoutParams(Ui.dp(activity, 56), -2));
        head.addView(monoCell("MESSAGE", 10.5f, Ui.MUTED, true, Gravity.START),
                new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(monoCell("FRAMES", 10.5f, Ui.MUTED, true, Gravity.END),
                new LinearLayout.LayoutParams(Ui.dp(activity, 64), -2));
        head.addView(monoCell("SHARE", 10.5f, Ui.MUTED, true, Gravity.END),
                new LinearLayout.LayoutParams(Ui.dp(activity, 48), -2));
        table.addView(head);

        int count = Math.min(12, session.topIds.size());
        for (int i = 0; i < count; i++) {
            CanDumpAnalyzer.IdStat stat = session.topIds.get(i);
            String fullName = stat.name != null && !stat.name.isEmpty() ? stat.name : "Unknown";
            LinearLayout row = Ui.row(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 6));
            row.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(Ui.alpha(Ui.PRIMARY, 0x1A)),
                    null, Ui.round(activity, 0xFFFFFFFF, 10, 0)));
            row.addView(monoCell(stat.hexId(), 11.5f, Ui.PRIMARY, true, Gravity.START),
                    new LinearLayout.LayoutParams(Ui.dp(activity, 56), -2));
            row.addView(monoCell(fullName, 11.5f, Ui.TEXT, false, Gravity.START),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(monoCell(String.format(Locale.ROOT, "%,d", stat.frames), 11.5f, Ui.TEXT, true, Gravity.END),
                    new LinearLayout.LayoutParams(Ui.dp(activity, 64), -2));
            row.addView(monoCell(String.format(Locale.ROOT, "%.1f%%", stat.sharePercent), 11.5f, Ui.MUTED, false, Gravity.END),
                    new LinearLayout.LayoutParams(Ui.dp(activity, 48), -2));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> showFindingDialog(
                    stat.hexId(), fullName,
                    String.format(Locale.ROOT, "%.1f%%", stat.sharePercent), Ui.PRIMARY,
                    "Total frame volume observed on this arbitration ID during the recording.",
                    "CAN ID", stat.hexId(),
                    "Message name", fullName,
                    "Frames decoded", String.format(Locale.ROOT, "%,d", stat.frames),
                    "Traffic share", String.format(Locale.ROOT, "%.2f%%", stat.sharePercent)));
            table.addView(row);
        }
        busCoverageHost.addView(table);
    }

    private TextView monoCell(String text, float sp, int color, boolean bold, int gravity) {
        TextView tv = Ui.text(activity, text, sp, color);
        tv.setTypeface(bold ? Ui.monoSemiBold(tv.getContext()) : Ui.monoRegular(tv.getContext()));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(gravity);
        if (gravity == Gravity.START) {
            tv.setPadding(0, 0, Ui.dp(activity, 6), 0);
        }
        return tv;
    }

    private View verticalDivider() {
        View d = new View(activity);
        d.setBackgroundColor(Ui.alpha(Ui.LINE, 140));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(activity, 1), Ui.dp(activity, 34));
        lp.leftMargin = Ui.dp(activity, 4);
        lp.rightMargin = Ui.dp(activity, 4);
        d.setLayoutParams(lp);
        return d;
    }

    private void addHorizontalSegmentBar(LinearLayout parent, double[] rawWeights, int[] colors) {
        LinearLayout bar = Ui.row(activity);
        double total = 0.0;
        for (double w : rawWeights) total += Math.max(0.0, w);
        int activeCount = 0;
        for (int i = 0; i < rawWeights.length; i++) {
            double w = rawWeights[i];
            if (total <= 0.0 && i == 0) w = 1.0;
            if (total > 0.0 && w <= 0.0) continue;
            activeCount++;
        }
        if (activeCount == 0) {
            View empty = new View(activity);
            empty.setBackground(Ui.round(activity, Ui.alpha(Ui.LINE, 160), 10, 0));
            bar.addView(empty, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 8)));
        } else {
            int seen = 0;
            for (int i = 0; i < rawWeights.length; i++) {
                double w = rawWeights[i];
                if (total > 0.0 && w <= 0.0) continue;
                float weight = total <= 0.0 ? 1f : (float) Math.max(0.025, w / total);
                View seg = new View(activity);
                seg.setBackground(Ui.round(activity, colors[i], 10, 0));
                LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 8), weight);
                if (seen++ < activeCount - 1) segLp.rightMargin = Ui.dp(activity, 3);
                bar.addView(seg, segLp);
            }
        }
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, -2);
        barLp.topMargin = Ui.dp(activity, 10);
        barLp.bottomMargin = Ui.dp(activity, 10);
        parent.addView(bar, barLp);
    }

    private void addRegenSplitBarCard(LinearLayout target, CanDumpAnalyzer.Session session, View.OnClickListener clickListener) {
        double brake = Math.max(0.0, finite(session.brakeRegenWh) ? session.brakeRegenWh : 0.0);
        double coast = Math.max(0.0, finite(session.coastRegenWh) ? session.coastRegenWh : 0.0);
        double total = brake + coast;
        double brakePct = total > 0.0 ? brake * 100.0 / total : 0.0;
        double coastPct = total > 0.0 ? coast * 100.0 / total : 0.0;

        LinearLayout card = clickableSurface(clickListener);
        card.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 12), Ui.dp(activity, 12), Ui.dp(activity, 8));

        LinearLayout header = Ui.row(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(activity, "Regen source split", 11.5f, Ui.MUTED);
        title.setTypeface(Ui.uiMedium(title.getContext()));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView totalTv = Ui.text(activity, value(total, 1, " Wh"), 12.5f, Ui.TEXT);
        totalTv.setTypeface(Ui.uiSemiBold(totalTv.getContext()));
        totalTv.setFontFeatureSettings("tnum");
        header.addView(totalTv);
        card.addView(header);

        addHorizontalSegmentBar(card, new double[]{brake, coast}, new int[]{Ui.PRIMARY, Ui.POSITIVE});

        addSegmentRow(card, Ui.PRIMARY, "Forced Regen",
                total > 0.0 ? value(brakePct, 0, "%") : "-",
                value(session.brakeRegenWh, 1, " Wh"), Ui.TEXT, true, null);
        addSegmentRow(card, Ui.POSITIVE, "Coast Regen",
                total > 0.0 ? value(coastPct, 0, "%") : "-",
                value(session.coastRegenWh, 1, " Wh"), Ui.TEXT, true, null);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.bottomMargin = Ui.dp(activity, 8);
        target.addView(card, cardLp);
    }

    private void addModeBreakdownCard(LinearLayout target,
                                      java.util.List<Map.Entry<String, CanDumpAnalyzer.ModeStat>> activeModes,
                                      long totalModeMs) {
        LinearLayout card = Ui.column(activity);
        card.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 12), Ui.dp(activity, 12), Ui.dp(activity, 8));
        card.setBackground(Ui.subCardWash(activity));

        double totalModeKm = 0.0;
        double[] weights = new double[activeModes.size()];
        int[] colors = new int[activeModes.size()];
        for (int i = 0; i < activeModes.size(); i++) {
            CanDumpAnalyzer.ModeStat stat = activeModes.get(i).getValue();
            totalModeKm += Math.max(0.0, stat.distanceKm);
            weights[i] = Math.max(0L, stat.timeMs);
            colors[i] = modeColor(activeModes.get(i).getKey());
        }

        LinearLayout header = Ui.row(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(activity, "Mode split", 11.5f, Ui.MUTED);
        title.setTypeface(Ui.uiMedium(title.getContext()));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView totalTv = Ui.text(activity,
                CanRecorder.formatDuration(totalModeMs) + " · " + value(totalModeKm, 2, " km"),
                12f, Ui.TEXT);
        totalTv.setTypeface(Ui.uiMedium(totalTv.getContext()));
        totalTv.setFontFeatureSettings("tnum");
        header.addView(totalTv);
        card.addView(header);

        addHorizontalSegmentBar(card, weights, colors);

        for (int i = 0; i < activeModes.size(); i++) {
            String mode = activeModes.get(i).getKey();
            CanDumpAnalyzer.ModeStat stat = activeModes.get(i).getValue();
            int mColor = colors[i];
            double sharePct = totalModeMs > 0L ? stat.timeMs * 100.0 / totalModeMs : 0.0;
            addSegmentRow(card, mColor, mode,
                    String.format(Locale.ROOT, "%.0f%%", sharePct),
                    CanRecorder.formatDuration(stat.timeMs) + " · " + value(stat.netWhPerKm(), 1, " Wh/km"),
                    Ui.MUTED, false, v -> showFindingDialog(
                            mode, mode + " mode breakdown", value(stat.netWhPerKm(), 1, " Wh/km"), mColor,
                            "Efficiency and recovery stats isolated to frames decoded while " + mode + " mode was active.",
                            "Time share", String.format(Locale.ROOT, "%.0f%%", sharePct),
                            "Duration", CanRecorder.formatDuration(stat.timeMs),
                            "Distance", value(stat.distanceKm, 2, " km"),
                            "Gross discharge", value(stat.dischargeWh, 1, " Wh"),
                            "Regen recovered", value(stat.regenWh, 1, " Wh"),
                            "Regen ratio", value(stat.regenPercent(), 1, "%")));
        }

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.bottomMargin = Ui.dp(activity, 8);
        target.addView(card, cardLp);
    }

    private void addSegmentRow(LinearLayout card, int dotColor, String label, String pctText,
                               String rightText, int rightColor, boolean boldRight,
                               View.OnClickListener clickListener) {
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 6));
        if (clickListener != null) {
            row.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(Ui.alpha(Ui.PRIMARY, 0x1A)),
                    null, Ui.round(activity, 0xFFFFFFFF, 10, 0)));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(clickListener);
        }

        View dot = new View(activity);
        dot.setBackground(Ui.round(activity, dotColor, 10, 0));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(Ui.dp(activity, 8), Ui.dp(activity, 8));
        dotLp.rightMargin = Ui.dp(activity, 8);
        row.addView(dot, dotLp);

        TextView name = Ui.text(activity, label, 13f, Ui.TEXT);
        name.setTypeface(Ui.uiMedium(name.getContext()));
        row.addView(name);

        TextView share = Ui.text(activity, pctText, 12.5f, dotColor);
        share.setTypeface(Ui.uiSemiBold(share.getContext()));
        share.setFontFeatureSettings("tnum");
        share.setPadding(Ui.dp(activity, 8), 0, Ui.dp(activity, 8), 0);
        row.addView(share, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView meta = Ui.text(activity, rightText, boldRight ? 13.5f : 12.5f, rightColor);
        meta.setTypeface(boldRight ? Ui.uiSemiBold(meta.getContext()) : Ui.uiMedium(meta.getContext()));
        meta.setFontFeatureSettings("tnum");
        meta.setGravity(Gravity.END);
        row.addView(meta);
        card.addView(row);
    }

    private void showFindingDialog(String tag, String title, String heroValue, int heroColor,
                                   String note, String... kvPairs) {
        Ui.haptic(root);
        android.app.Dialog dialog = new android.app.Dialog(activity);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);

        LinearLayout box = Ui.column(activity);
        box.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 18), Ui.dp(activity, 20), Ui.dp(activity, 20));
        box.setBackground(Ui.cardWash(activity, 0));

        TextView tvTitle = Ui.text(activity, title, 18, Ui.TEXT);
        tvTitle.setTypeface(Ui.uiSemiBold(tvTitle.getContext()));
        tvTitle.setPadding(0, 0, 0, Ui.dp(activity, 4));
        box.addView(tvTitle);

        TextView tvHero = Ui.text(activity, heroValue, 26, heroColor);
        tvHero.setTypeface(Ui.uiSemiBold(tvHero.getContext()));
        tvHero.setFontFeatureSettings("tnum");
        tvHero.setPadding(0, 0, 0, Ui.dp(activity, 14));
        box.addView(tvHero);

        if (kvPairs != null && kvPairs.length >= 2) {
            LinearLayout specBox = Ui.column(activity);
            specBox.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 8), Ui.dp(activity, 14), Ui.dp(activity, 8));
            specBox.setBackground(Ui.subCardWash(activity));
            for (int i = 0; i + 1 < kvPairs.length; i += 2) {
                LinearLayout r = Ui.row(activity);
                r.setGravity(Gravity.TOP);
                r.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 6));
                TextView k = Ui.text(activity, kvPairs[i], 12.5f, Ui.MUTED);
                k.setPadding(0, 0, Ui.dp(activity, 12), 0);
                k.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
                TextView v = Ui.text(activity, kvPairs[i + 1], 12.5f, Ui.TEXT);
                v.setTypeface(Ui.uiMedium(v.getContext()));
                v.setFontFeatureSettings("tnum");
                v.setLineSpacing(0, 1.15f);
                v.setGravity(Gravity.END);
                v.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.35f));
                r.addView(k);
                r.addView(v);
                specBox.addView(r);
            }
            box.addView(specBox);
        }

        if (note != null && !note.isEmpty()) {
            TextView tvNote = Ui.text(activity, note, 12.5f, Ui.MUTED);
            tvNote.setLineSpacing(Ui.dp(activity, 2), 1.0f);
            tvNote.setPadding(0, Ui.dp(activity, 12), 0, 0);
            box.addView(tvNote);
        }

        Button close = Ui.button(activity, "Close", v -> dialog.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44));
        cLp.topMargin = Ui.dp(activity, 16);
        box.addView(close, cLp);

        scroll.addView(box);
        dialog.setContentView(scroll);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            dialog.getWindow().setLayout(
                    (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.90),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    private static String cellTag(int zeroBasedIndex) {
        return "C" + String.format(Locale.ROOT, "%02d", zeroBasedIndex + 1);
    }

    private static int sohColor(double soh) {
        if (!finite(soh)) return Ui.MUTED;
        if (soh < 75) return Ui.ERROR;
        if (soh < 85) return Ui.WARNING;
        return Ui.POSITIVE;
    }

    private static int modeColor(String mode) {
        if (mode == null) return Ui.PRIMARY;
        String upper = mode.toUpperCase(Locale.ROOT);
        if (upper.contains("HYPER")) return Ui.ERROR;
        if (upper.contains("SPORT")) return Ui.WARNING;
        if (upper.contains("ECO")) return Ui.POSITIVE;
        if (upper.contains("CUSTOM")) return Ui.PRIMARY;
        if (upper.contains("REVERSE")) return Ui.MUTED;
        if (upper.contains("PARKED") || upper.contains("UNKNOWN")) return Ui.MUTED;
        return Ui.PRIMARY;
    }

    private String buildHighlights(CanDumpAnalyzer.Session session) {
        StringBuilder text = new StringBuilder();
        text.append("Health sources\n")
                .append("• BMS reported: ").append(value(session.bmsReportedSoh, 0, "%")).append('\n')
                .append("• BMS cycle metric: ").append(value(session.bmsCycleSoh, 0, "%")).append('\n')
                .append("• Learned cell cap: ").append(value(session.learnedUsableCellAh, 2, " Ah"));
        if (finite(session.projectedFullCapacityAh())) {
            text.append("\n• Window projection: ")
                    .append(value(session.projectedFullCapacityAh(), 2, " Ah"))
                    .append(" / ").append(value(session.projectedFullEnergyWh(), 0, " Wh"))
                    .append(" (medium confidence; needs rated reference)");
        } else {
            text.append("\n• Capacity SOH skipped: covers ")
                    .append(value(Math.abs(session.socChange()), 1, "% SOC"))
                    .append(" (needs ≥ 30% + rated capacity)");
        }
        if (finite(session.bmsCellDcirMedianMilliOhm)) {
            text.append("\n• BMS cell DCIR median: ")
                    .append(value(session.bmsCellDcirMedianMilliOhm, 2, " mΩ"));
            if (session.bmsHighestDcirCell >= 0) {
                text.append(" (peak C")
                        .append(String.format(Locale.ROOT, "%02d", session.bmsHighestDcirCell + 1))
                        .append(' ').append(value(session.bmsHighestDcirDeviationPercent, 0,
                                "% above median")).append(')');
            }
        }
        text.append("\nBMS values are controller-reported, not a SOLA capacity test.")
                .append("\n\nBattery evidence\n")
                .append("• Peak sync cell spread: ").append(value(session.maxCellSpreadMv, 0, " mV")).append('\n')
                .append("• Pack temp spread: ").append(value(session.maxPackTempSpreadC, 1, " °C"));
        if (session.resistanceStepSamples >= 3 && finite(session.apparentPackResistanceMilliOhm)) {
            text.append("\n• Apparent pack R: ")
                    .append(value(session.apparentPackResistanceMilliOhm, 1, " mΩ"))
                    .append(" (").append(session.resistanceStepSamples).append(" steps)");
            if (session.highestResistanceCell >= 0) {
                text.append("\n• Highest cell R: C")
                        .append(String.format(Locale.ROOT, "%02d", session.highestResistanceCell + 1))
                        .append(' ').append(value(session.apparentCellResistanceMilliOhm[session.highestResistanceCell], 2, " mΩ"))
                        .append(" (").append(signedValue(session.highestResistanceDeviationPercent, 0, "% vs median")).append(')');
            }
        } else {
            text.append("\n• Resistance estimate: insufficient matched current steps");
        }
        if (session.mostFrequentLowestCell >= 0 && session.loadedCellSamples >= 3) {
            text.append("\n• Lowest cell under load: C")
                    .append(String.format(Locale.ROOT, "%02d", session.mostFrequentLowestCell + 1))
                    .append(" in ").append(value(session.mostFrequentLowestPercent, 0, "% of sync samples"));
        }
        text.append("\n• Balancing: ").append(session.balancingObserved
                        ? "observed, up to " + session.maxBalancingCells + " cells"
                        : "not observed in this session")
                .append("\nRide-derived resistance reflects real driving loads, not a controlled HPPC test.")
                .append("\n\nEnergy and recovery\n")
                .append("• Gross discharge: ").append(value(session.energyUsedWh, 1, " Wh"))
                .append(" (").append(value(session.dischargeAh, 3, " Ah)")).append('\n')
                .append("• Regen recovered: ").append(value(session.regenWh, 0, " Wh"))
                .append(" (").append(value(session.regenAh, 3, " Ah · "))
                .append(value(session.regenRecoveryPercent(), 1, "%)")).append('\n')
                .append("• Net consumed: ").append(value(session.netEnergyWh(), 0, " Wh"))
                .append(" (").append(value(session.netEfficiencyWhPerKm(), 1, " Wh/km net · "))
                .append(value(session.efficiencyWhPerKm(), 1, " Wh/km gross)")).append('\n')
                .append("• Peak discharge / regen: ").append(value(session.peakDischargeKw, 2, " kW"))
                .append(" / ").append(value(session.peakRegenKw, 2, " kW"))
                .append("\n\nBraking and regen\n")
                .append("• Presses (F / R): ").append(session.frontBrakePresses)
                .append(" / ").append(session.rearBrakePresses)
                .append(" (held ").append(CanRecorder.formatDuration(session.brakeHeldMs)).append(")\n")
                .append("• Brake vs coast regen: ").append(value(session.brakeRegenWh, 1, " Wh"))
                .append(" / ").append(value(session.coastRegenWh, 1, " Wh"))
                .append(" (").append(value(session.brakeRegenCoveragePercent(), 0, "% of brake time)")).append('\n')
                .append("\nRide and thermals\n")
                .append("• Moving / idle: ").append(CanRecorder.formatDuration(session.movingMs))
                .append(" / ").append(CanRecorder.formatDuration(session.idleMs))
                .append(" (avg ").append(value(session.averageMovingSpeedKph(), 1, " km/h)")).append('\n')
                .append("• Inclination: ").append(value(session.minInclinationDeg, 1, "°"))
                .append(" to ").append(value(session.maxInclinationDeg, 1, "°")).append('\n')
                .append("• Pack voltage: ").append(value(session.minPackV, 2, " V"))
                .append(" to ").append(value(session.maxPackV, 2, " V")).append('\n')
                .append("• Peak temps: Pack ").append(value(session.maxPackC, 1, " °C"))
                .append(" · MCU ").append(value(session.maxMcuC, 1, " °C"))
                .append(" · Motor ").append(value(session.maxMotorC, 1, " °C"))
                .append("\n\nLimits and auxiliary rail\n")
                .append("• Min limits (disch / regen): ")
                .append(value(session.minDischargeLimitKw, 2, " kW")).append(" / ")
                .append(value(session.minRegenLimitKw, 2, " kW")).append('\n')
                .append("• Derating: ").append(session.deratingMs > 0
                        ? CanRecorder.formatDuration(session.deratingMs) : "not observed").append('\n')
                .append("• DCDC 12V rail: ").append(value(session.minDcdcV, 1, " V"))
                .append(" to ").append(value(session.maxDcdcV, 1, " V"))
                .append(" (").append(session.railFaultObserved
                        ? "PGOOD drop observed)" : "rails healthy)");
        if (!session.modeStats.isEmpty()) {
            text.append("\n\nDrive modes");
            for (Map.Entry<String, CanDumpAnalyzer.ModeStat> entry : session.modeStats.entrySet()) {
                CanDumpAnalyzer.ModeStat stat = entry.getValue();
                if (stat.timeMs < 500L && stat.distanceKm < 0.01) continue;
                text.append("\n• ").append(entry.getKey()).append(": ")
                        .append(CanRecorder.formatDuration(stat.timeMs)).append(" · ")
                        .append(value(stat.distanceKm, 2, " km")).append(" · ")
                        .append(value(stat.netWhPerKm(), 1, " Wh/km")).append(" (")
                        .append(value(stat.regenPercent(), 1, "% regen)"));
            }
        }
        return text.toString();
    }

    private void updateFaultsCardSummary(CanDumpAnalyzer.Session session) {
        if (session == null || session.faultEvents.isEmpty()) {
            faultsCardSummary.setChips(
                    Chip.of("0 flags", Ui.POSITIVE),
                    Chip.of("ECU DTC scan separate", Ui.MUTED));
            return;
        }
        int critical = 0;
        int warning = 0;
        for (CanDumpAnalyzer.FaultEvent fe : session.faultEvents) {
            if (fe.critical()) critical++;
            else if (fe.warning()) warning++;
        }
        int total = session.faultEvents.size();
        String totalChip = total + (total == 1 ? " flag" : " flags");
        if (critical > 0 && warning > 0) {
            faultsCardSummary.setChips(
                    Chip.of(totalChip, Ui.TEXT),
                    Chip.of(critical + " critical", Ui.ERROR),
                    Chip.of(warning + " warning", Ui.WARNING));
        } else if (critical > 0) {
            faultsCardSummary.setChips(
                    Chip.of(totalChip, Ui.ERROR),
                    Chip.of(critical + " critical", Ui.ERROR));
        } else if (warning > 0) {
            faultsCardSummary.setChips(
                    Chip.of(totalChip, Ui.WARNING),
                    Chip.of(warning + " warning", Ui.WARNING));
        } else {
            faultsCardSummary.setChips(Chip.of(totalChip, Ui.MUTED));
        }
    }

    private void populateFaultCorrelation(CanDumpAnalyzer.Session session) {
        faultListHost.removeAllViews();
        if (session == null || session.faultEvents.isEmpty()) {
            TextView empty = Ui.note(activity,
                    "No decoded faults in this recording. Run an ECU scan to check stored DTCs.");
            empty.setPadding(0, Ui.dp(activity, 2), 0, Ui.dp(activity, 2));
            faultListHost.addView(empty);
            return;
        }

        TextView hint = Ui.text(activity, "Tap an event to jump on the timeline.", 11.5f, Ui.MUTED);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-1, -2);
        hintLp.bottomMargin = Ui.dp(activity, 10);
        faultListHost.addView(hint, hintLp);

        for (int i = 0; i < session.faultEvents.size(); i++) {
            final CanDumpAnalyzer.FaultEvent fe = session.faultEvents.get(i);
            int sevColor = fe.critical() ? Ui.ERROR : fe.warning() ? Ui.WARNING : Ui.PRIMARY;

            LinearLayout row = Ui.row(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 11),
                    Ui.dp(activity, 12), Ui.dp(activity, 11));
            row.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(Ui.alpha(sevColor, 0x1A)),
                    Ui.subCardWash(activity),
                    Ui.round(activity, 0xFFFFFFFF, 12, 0)));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> jumpToFaultEvent(fe));

            String ecuLabel = (fe.component == null || fe.component.trim().isEmpty())
                    ? "ECU" : fe.component.trim().toUpperCase(Locale.US);
            row.addView(EcuScanPanel.ecuTile(activity, ecuLabel, sevColor),
                    EcuScanPanel.ecuTileParams(activity));

            LinearLayout textCol = Ui.column(activity);
            LinearLayout topLine = Ui.row(activity);
            topLine.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = Ui.text(activity, fe.title, 13f, Ui.TEXT);
            title.setTypeface(Ui.uiSemiBold(title.getContext()));
            title.setLineSpacing(0, 1.08f);
            topLine.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView sev = Ui.text(activity, fe.severity.toUpperCase(Locale.US), 10f, sevColor);
            sev.setTypeface(Ui.uiSemiBold(sev.getContext()));
            sev.setLetterSpacing(0.05f);
            sev.setSingleLine(true);
            LinearLayout.LayoutParams sevLp = new LinearLayout.LayoutParams(-2, -2);
            sevLp.leftMargin = Ui.dp(activity, 8);
            topLine.addView(sev, sevLp);
            textCol.addView(topLine);

            StringBuilder meta = new StringBuilder();
            if (!fe.mappedCode.isEmpty()) meta.append(fe.mappedCode).append(" · ");
            String when = CanSessionTimelineView.isWallClock(session)
                    ? CanSessionTimelineView.formatClockIst(session.firstTimestampMs + fe.firstElapsedMs) + " IST"
                    : CanRecorder.formatDuration(fe.firstElapsedMs);
            meta.append(when);
            if (fe.durationMs() >= 1_000L) {
                meta.append(" · ").append(CanSessionTimelineView.formatCompactDuration(fe.durationMs()));
            }
            if (fe.occurrences > 1) {
                meta.append(" · ").append(fe.occurrences).append("×");
            }
            TextView sub = Ui.text(activity, meta.toString(), 11.5f, Ui.MUTED);
            sub.setFontFeatureSettings("tnum");
            sub.setPadding(0, Ui.dp(activity, 4), 0, 0);
            textCol.addView(sub);

            row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rowLp.topMargin = Ui.dp(activity, 8);
            faultListHost.addView(row, rowLp);
        }
    }

    private void jumpToFaultEvent(CanDumpAnalyzer.FaultEvent fe) {
        if (analyzedSession == null || fe == null) return;
        Ui.haptic(root);
        if (timeline.isHideStops() && timeline.projection().isStrictlyInsideStop(fe.firstElapsedMs)) {
            timeline.setHideStops(false);
            scrubber.setHideStops(false);
            cellScrubber.setHideStops(false);
            refreshStopToggleUi();
        }
        int idx = timeline.selectByElapsedMs(fe.firstElapsedMs);
        updateSelectedPoint(idx, null);
        if (timelineDetails.getVisibility() != View.VISIBLE) {
            timelineCardSummary.setVisibility(View.GONE);
            ImageView arrow = timelineArrowHolder[0];
            Ui.animateExpand(timelineCard, timelineDetails, arrow, true);
            if (arrow != null) arrow.setContentDescription("Hide ride timeline");
        }
        timelineCard.post(() -> {
            android.view.ViewParent p = timelineCard.getParent();
            while (p != null && !(p instanceof ScrollView)) {
                p = p.getParent();
            }
            if (p instanceof ScrollView) {
                ScrollView sv = (ScrollView) p;
                int[] cardLoc = new int[2];
                int[] svLoc = new int[2];
                timelineCard.getLocationInWindow(cardLoc);
                sv.getLocationInWindow(svLoc);
                int targetY = Math.max(0, sv.getScrollY() + (cardLoc[1] - svLoc[1]) - Ui.dp(activity, 12));
                sv.smoothScrollTo(0, targetY);
            }
        });
    }

    private String buildFaultSummary(CanDumpAnalyzer.Session session) {
        if (session.faultEvents.isEmpty()) {
            return "No active fault flags were observed in the decoded timeline. This does not replace an ECU DTC scan.";
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < session.faultEvents.size(); i++) {
            CanDumpAnalyzer.FaultEvent fe = session.faultEvents.get(i);
            if (i > 0) text.append('\n');
            String when = CanSessionTimelineView.isWallClock(session)
                    ? CanSessionTimelineView.formatClockIst(session.firstTimestampMs + fe.firstElapsedMs) + " IST"
                    : CanRecorder.formatDuration(fe.firstElapsedMs);
            text.append('[').append(fe.severity).append("] ")
                    .append(fe.component).append(": ").append(fe.title)
                    .append(" · ").append(when);
            if (fe.durationMs() >= 1_000L) {
                text.append(" · ").append(CanSessionTimelineView.formatCompactDuration(fe.durationMs()));
            }
            if (fe.occurrences > 1) text.append(" · ").append(fe.occurrences).append("×");
        }
        return text.toString();
    }

    private String buildBusSummary(CanDumpAnalyzer.Session session) {
        StringBuilder text = new StringBuilder();
        text.append(String.format(Locale.ROOT,
                "Coverage: %.1f%% known · %,d IDs · %,d invalid\n"
                        + "Ticks: %,d energy · %,d speed\n"
                        + "Max pause: %d ms bus · %d ms speed\n"
                        + "Gaps: %d moving speed · %d bus >250ms\n\n",
                session.knownPercent(), session.uniqueIds, session.invalidLines,
                session.energySamples, session.speedSamples,
                session.maxFrameGapMs, session.maxSpeedGapMs,
                session.movingSpeedGapCount, session.streamGapCount));
        text.append("Busiest IDs\n");
        for (int i = 0; i < Math.min(12, session.topIds.size()); i++) {
            CanDumpAnalyzer.IdStat stat = session.topIds.get(i);
            text.append(String.format(Locale.ROOT, "%-6s  %-22s  %,8d  %5.1f%%\n",
                    stat.hexId(), trim(stat.name, 22), stat.frames, stat.sharePercent));
        }
        return text.toString().trim();
    }

    private void shareAnalysisReport() {
        if (analyzedSession == null || analyzedFile == null) return;
        String base = analyzedFile.getName().replaceAll("(?i)\\.(log|txt|candump)$", "");
        File report = new File(getRecordingsDir(), base + "_report.txt");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(report))) {
            writer.write(chargingAnalysis ? "SOLA Charging Report\n" : "SOLA Ride Report\n");
            writer.write("Source: " + analyzedFile.getName() + "\n");
            writer.write("Profile: " + analyzedSession.profile + "\n");
            writer.write("Detected session: " + analyzedSession.sessionKind() + "\n");
            if (CanSessionTimelineView.isWallClock(analyzedSession)) {
                writer.write("Started (IST): " + CanSessionTimelineView.formatSessionDateIst(
                        analyzedSession.firstTimestampMs) + " IST\n");
            }
            writer.write("Duration: " + CanRecorder.formatDuration(analyzedSession.durationMs()) + "\n");
            writer.write("SoC change: " + signedValue(analyzedSession.socChange(), 1, " %") + "\n");
            if (chargingAnalysis) {
                writer.write("Energy accepted by pack: " + value(analyzedSession.chargeInputWh, 1, " Wh") + "\n");
                writer.write("Charge accepted: " + value(analyzedSession.chargeInputAh, 3, " Ah") + "\n");
                writer.write("Average / peak power: " + value(analyzedSession.averageChargeKw(), 2, " kW")
                        + " / " + value(analyzedSession.peakChargeKw, 2, " kW") + "\n\n");
                writer.write(buildChargingHighlights(analyzedSession) + "\n\nFault correlation\n");
            } else {
                writer.write("Distance: " + value(analyzedSession.distanceKm, 2, " km") + "\n");
                writer.write("Peak speed: " + value(analyzedSession.peakSpeedKph, 1, " km/h") + "\n\n");
                writer.write(buildHighlights(analyzedSession) + "\n\nFault correlation\n");
            }
            writer.write(buildFaultSummary(analyzedSession) + "\n\n" + buildBusSummary(analyzedSession) + "\n");
        } catch (Exception e) {
            Ui.toast(activity, "Report failed: " + safeMessage(e));
            return;
        }
        shareFile(report);
    }

    private String buildChargingHighlights(CanDumpAnalyzer.Session session) {
        return "Pack-side charge\n"
                + "Energy: " + value(session.chargeInputWh, 1, " Wh") + "\n"
                + "Charge: " + value(session.chargeInputAh, 3, " Ah") + "\n"
                + "Average / peak: " + value(session.averageChargeKw(), 2, " kW") + " / "
                + value(session.peakChargeKw, 2, " kW") + "\n"
                + "Charging evidence: " + (session.hasChargingEvidence() ? "observed" : "not observed") + "\n\n"
                + "Battery conditions\n"
                + "Pack voltage: " + value(session.minPackV, 2, " V") + " to "
                + value(session.maxPackV, 2, " V") + "\n"
                + "Pack temperature peak: " + value(session.maxPackC, 1, " °C") + "\n"
                + "Peak cell spread: " + value(session.maxCellSpreadMv, 0, " mV") + "\n"
                + "Balancing: " + (session.balancingObserved
                        ? "observed, up to " + session.maxBalancingCells + " cells" : "not observed") + "\n\n"
                + "Pack-side DC energy is not wall energy or charger efficiency.";
    }

    private void shareFile(File file) {
        if (file == null || !file.exists()) return;
        try {
            Uri uri = GenericFileProvider.getUriForFile(file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, "SOLA CAN report");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent, "Share CAN report"));
        } catch (Exception e) {
            Ui.toast(activity, "Cannot share: " + safeMessage(e));
        }
    }

    private void exportToDownloads(File source) {
        if (source == null || !source.exists()) return;
        new Thread(() -> {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME, source.getName());
                    values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SolaCAN");
                    Uri uri = activity.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (uri == null) throw new java.io.IOException("Downloads destination unavailable");
                    try (InputStream in = new FileInputStream(source);
                         OutputStream out = activity.getContentResolver().openOutputStream(uri)) { copy(in, out); }
                } else {
                    File directory = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "SolaCAN");
                    if (!directory.exists()) directory.mkdirs();
                    try (InputStream in = new FileInputStream(source);
                         OutputStream out = new FileOutputStream(new File(directory, source.getName()))) { copy(in, out); }
                }
                activity.runOnUiThread(() -> Ui.toast(activity, "Exported to Downloads/SolaCAN"));
            } catch (Exception e) {
                activity.runOnUiThread(() -> Ui.toast(activity, "Export failed: " + safeMessage(e)));
            }
        }, "can-export").start();
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = activity.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (Exception e) {
            android.util.Log.w("SOLA.LogTab", "Could not query display name for " + uri + ": " + e.getMessage());
        }
        return "";
    }

    private String recordingProfile(File file) {
        String profile = "";
        boolean charging = false;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            for (int i = 0; i < 8; i++) {
                String line = reader.readLine();
                if (line == null || !line.startsWith("#")) break;
                if (line.startsWith("# Profile:")) profile = line.substring(10).trim();
                else if (line.startsWith("# Intended session:")) {
                    charging = "Charging".equalsIgnoreCase(
                            line.substring("# Intended session:".length()).trim());
                }
            }
        } catch (Exception e) {
            android.util.Log.w("SOLA.LogTab", "Could not read recording header for " + file.getName() + ": " + e.getMessage());
        }
        if (charging) return "Charging";
        if (!profile.isEmpty()) return profile;
        if (file.getName().startsWith("charge_")) return "Charging";
        return file.getName().startsWith("ride_") ? "Ride log" : "Raw CAN";
    }

    private String recentFrames(Live live) {
        List<Live.Entry> entries = live.log();
        if (entries.isEmpty()) return "No frames received";
        StringBuilder text = new StringBuilder();
        int count = 0;
        for (Live.Entry entry : entries) {
            text.append(clock.format(new Date(entry.at))).append("  ")
                    .append(String.format(Locale.ROOT, "%03X", entry.id)).append("  ")
                    .append(String.format(Locale.ROOT, "%-18s  ", trim(entry.name, 18)))
                    .append(entry.hex).append('\n');
            if (++count >= MAX_LOG_LINES) break;
        }
        return text.toString().trim();
    }

    private String topIds(Live live) {
        List<Map.Entry<Integer, Integer>> entries = live.busiest();
        if (entries.isEmpty()) return "No bus activity";
        StringBuilder text = new StringBuilder();
        int count = 0;
        for (Map.Entry<Integer, Integer> entry : entries) {
            Dbc.Message message = live.dbc().message(entry.getKey());
            text.append(String.format(Locale.ROOT, "%03X  %-20s  %,d\n", entry.getKey(),
                    trim(message == null ? "Unknown" : message.name, 20), entry.getValue()));
            if (++count >= TOP_LIVE_IDS) break;
        }
        return text.toString().trim();
    }

    private LinearLayout metricRow(Metric first, Metric second) {
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.TOP);
        row.addView(first.root, new LinearLayout.LayoutParams(0, -2, 1f));
        addGap(row, 8);
        row.addView(second.root, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private LinearLayout.LayoutParams spacedRowParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Ui.dp(activity, 8);
        return params;
    }

    private static void copy(InputStream in, OutputStream out) throws java.io.IOException {
        if (in == null || out == null) throw new java.io.IOException("File stream unavailable");
        byte[] buffer = new byte[128 * 1024];
        int count;
        while ((count = in.read(buffer)) >= 0) if (count > 0) out.write(buffer, 0, count);
    }

    private void addGap(LinearLayout row, int dp) {
        row.addView(new View(activity), new LinearLayout.LayoutParams(Ui.dp(activity, dp), 1));
    }

    private static File uniqueFile(File directory, String name) {
        File file = new File(directory, name);
        if (!file.exists()) return file;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            file = new File(directory, base + "_" + i + extension);
            if (!file.exists()) return file;
        }
        return new File(directory, base + "_" + System.currentTimeMillis() + extension);
    }

    private static boolean supportedRecordingName(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".log") || lower.endsWith(".candump") || lower.endsWith(".log.txt");
    }

    private static String sanitizeName(String name) {
        String clean = name == null ? "" : name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        return clean.isEmpty() ? "imported.log" : clean;
    }

    private static String value(double number, int decimals, String suffix) {
        if (!finite(number)) return "-";
        return String.format(Locale.ROOT, "%." + decimals + "f%s", number, suffix);
    }

    private static String signedValue(double number, int decimals, String suffix) {
        if (!finite(number)) return "-";
        return String.format(Locale.ROOT, "%+." + decimals + "f%s", number, suffix);
    }

    private static boolean finite(double value) { return !Double.isNaN(value) && !Double.isInfinite(value); }

    private static double maxFinite(double... values) {
        double max = Double.NaN;
        for (double value : values) if (finite(value) && (!finite(max) || value > max)) max = value;
        return max;
    }

    private static int socColor(double soc) {
        if (!finite(soc)) return Ui.MUTED;
        if (soc <= 15) return Ui.ERROR;
        if (soc <= 30) return Ui.WARNING;
        return Ui.POSITIVE;
    }

    private static int spreadColor(double spreadMv) {
        if (!finite(spreadMv)) return Ui.MUTED;
        if (spreadMv > 50) return Ui.ERROR;
        if (spreadMv > 30) return Ui.WARNING;
        return Ui.POSITIVE;
    }

    private static int powerColor(double watts) {
        if (!finite(watts)) return Ui.MUTED;
        return watts > 200 ? Ui.POSITIVE : watts < -200 ? Ui.PRIMARY : Ui.TEXT;
    }

    private static int tempColor(double celsius) {
        if (!finite(celsius)) return Ui.MUTED;
        if (celsius >= 75) return Ui.ERROR;
        if (celsius >= 55) return Ui.WARNING;
        return Ui.POSITIVE;
    }

    private static String trim(String text, int max) {
        if (text == null) return "Unknown";
        return text.length() <= max ? text : text.substring(0, Math.max(1, max - 1)) + "~";
    }

    private static String safeMessage(Throwable error) {
        String message = error == null ? null : error.getMessage();
        return message == null || message.trim().isEmpty() ? "Unknown error" : message;
    }

    private final class Metric {
        final LinearLayout root;
        final TextView label;
        final TextView value;

        Metric(String label, String initial, int color) {
            root = Ui.column(activity);
            root.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
            root.setBackground(Ui.subCardWash(activity));
            root.setGravity(Gravity.CENTER_VERTICAL);
            this.label = Ui.text(activity, label.toUpperCase(Locale.ROOT), 10f, Ui.DIM);
            this.label.setTypeface(Ui.uiSemiBold(this.label.getContext()));
            this.label.setLetterSpacing(0f);
            value = Ui.text(activity, initial, 16f, color);
            value.setTypeface(Ui.uiSemiBold(value.getContext()));
            value.setFontFeatureSettings("tnum");
            value.setSingleLine(true);
            value.setPadding(0, Ui.dp(activity, 2), 0, 0);
            root.addView(this.label);
            root.addView(value);
        }

        void setLabel(String text) {
            Ui.set(label, text.toUpperCase(Locale.ROOT));
        }

        void set(String text, int color) {
            Ui.set(value, text);
            value.setTextColor(color);
        }
    }

    private static final class Chip {
        final String label;
        final int color;

        Chip(String label, int color) {
            this.label = label;
            this.color = color;
        }

        static Chip of(String label, int color) {
            return new Chip(label, color);
        }
    }

    /** Flat inline dot-separated summary metrics (no pill boxes) with semantic color accents. */
    private final class ChipStrip extends LinearLayout {
        private final TextView line;

        ChipStrip(Context context) {
            super(context);
            setOrientation(VERTICAL);
            line = Ui.text(activity, "", 12f, Ui.MUTED);
            line.setTypeface(Ui.uiMedium(line.getContext()));
            line.setFontFeatureSettings("tnum");
            line.setLineSpacing(0, 1.25f);
            line.setPadding(Ui.dp(activity, 2), Ui.dp(activity, 2), Ui.dp(activity, 2), 0);
            addView(line, new LayoutParams(-1, -2));
        }

        void setChips(Chip... chips) {
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
            for (int i = 0; i < chips.length; i++) {
                Chip chip = chips[i];
                if (chip == null || chip.label == null) continue;
                String trimmed = chip.label.trim();
                if (trimmed.isEmpty() || Ui.DASH.equals(trimmed) || "-".equals(trimmed)) continue;
                if (sb.length() > 0) {
                    int sepStart = sb.length();
                    sb.append("  ·  ");
                    sb.setSpan(new android.text.style.ForegroundColorSpan(Ui.alpha(Ui.MUTED, 0x7A)),
                            sepStart, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                int start = sb.length();
                sb.append(trimmed);
                sb.setSpan(new android.text.style.ForegroundColorSpan(chip.color),
                        start, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            line.setText(sb);
        }
    }

    /** Balanced 5-column telemetry strip above the timeline chart (zero column collision). */
    private final class ScrubStrip {
        final LinearLayout root;
        final TextView timeVal;
        final TextView speedLabel;
        final TextView speedVal;
        final TextView currentVal;
        final TextView socVal;
        final TextView spreadVal;

        ScrubStrip() {
            root = Ui.row(activity);
            root.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 9), Ui.dp(activity, 6), Ui.dp(activity, 9));
            root.setBackground(Ui.subCardWash(activity));
            timeVal = addSlot("TIME", "-", Ui.TEXT, 1.22f);
            LinearLayout speedSlot = addSlotRoot("SPEED", "-", Ui.PRIMARY, 1.26f);
            speedLabel = (TextView) speedSlot.getChildAt(0);
            speedVal = (TextView) speedSlot.getChildAt(1);
            currentVal = addSlot("CURRENT", "-", Ui.TEXT, 0.96f);
            socVal = addSlot("SOC", "-", Ui.POSITIVE, 0.84f);
            spreadVal = addSlot("SPREAD", "-", Ui.WARNING, 0.98f);
        }

        private TextView addSlot(String label, String initial, int color, float weight) {
            LinearLayout col = addSlotRoot(label, initial, color, weight);
            return (TextView) col.getChildAt(1);
        }

        private LinearLayout addSlotRoot(String label, String initial, int color, float weight) {
            LinearLayout col = Ui.column(activity);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setPadding(Ui.dp(activity, 2), 0, Ui.dp(activity, 2), 0);
            TextView lbl = Ui.text(activity, label, 9.5f, Ui.MUTED);
            lbl.setGravity(Gravity.CENTER_HORIZONTAL);
            lbl.setTypeface(Ui.uiSemiBold(lbl.getContext()));
            lbl.setLetterSpacing(0f);
            lbl.setIncludeFontPadding(false);
            TextView val = Ui.text(activity, initial, 11.5f, color);
            val.setGravity(Gravity.CENTER_HORIZONTAL);
            val.setTypeface(Ui.uiSemiBold(val.getContext()));
            val.setFontFeatureSettings("tnum");
            val.setSingleLine(true);
            val.setPadding(0, Ui.dp(activity, 2), 0, 0);
            col.addView(lbl);
            col.addView(val);
            root.addView(col, new LinearLayout.LayoutParams(0, -2, weight));
            return col;
        }

        void setCharging(boolean charging) {
            speedLabel.setText(charging ? "VOLTAGE" : "SPEED");
        }

        void update(CanDumpAnalyzer.Session session, CanDumpAnalyzer.Point point) {
            String timeText = CanSessionTimelineView.isWallClock(session)
                    ? CanSessionTimelineView.formatClockIst(session.firstTimestampMs + point.elapsedMs)
                    : CanRecorder.formatDuration(point.elapsedMs);
            Ui.set(timeVal, timeText);
            Ui.set(speedVal, chargingAnalysis
                    ? value(point.packV, 2, " V") : value(point.speedKph, 1, " km/h"));
            Ui.set(currentVal, value(point.packA, 1, " A"));
            currentVal.setTextColor(!finite(point.packA) ? Ui.MUTED
                    : point.packA > 0.5 ? Ui.POSITIVE
                    : point.packA < -0.5 ? Ui.PRIMARY : Ui.TEXT);
            Ui.set(socVal, value(point.soc, 1, "%"));
            socVal.setTextColor(socColor(point.soc));
            Ui.set(spreadVal, value(point.cellSpreadMv, 0, " mV"));
            spreadVal.setTextColor(spreadColor(point.cellSpreadMv));
        }
    }
}
