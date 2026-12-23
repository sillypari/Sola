/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:038CE69BB4 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import dev.sola.core.BmsConfig;
import dev.sola.core.Can;
import dev.sola.core.Live;
import dev.sola.core.McuConfig;
import dev.sola.core.Rpc;
import dev.sola.core.SeedKey;
import dev.sola.core.UdsClient;
import dev.sola.core.VehicleInfo;

/**
 * Axiom-styled Vehicle ECU Testing & Actuation Suite for Sola.
 * Implements a curated set of hardware actuations and controller routines verified against
 * the factory diagnostic tool and local firmware evidence. Factory-only power-stage commands
 * remain intentionally unavailable unless their behavior and recovery path are established.
 * Features expandable detail cards explaining test behavior, safety preconditions,
 * inline live test execution output, and CAN protocol wire frames.
 * Zero emojis. Material 3 Obsidian dark theme.
 */
public final class TestingTab implements Tab, Bus.Listener {

    static final int SAVE_BMS_BACKUP_REQUEST = 4318;

    private final Activity activity;
    private final Conn conn;
    private final Bus bus;
    private final PanelDeck deck;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

    // Safety Interlock Banner
    private final LinearLayout safetyBanner;
    private final TextView safetyConnection;
    private final TextView safetySpeed;
    private final TextView safetyCharger;

    // Test Cards Registry
    private final List<TestItemView> testItemViews = new ArrayList<>();

    // Master Diagnostic Console Output (Bottom of tab)
    private TextView tvConsoleLog;
    private android.widget.ScrollView consoleScroll;
    private Button btnAutoTest;
    private TextView tvHeroSafetyStatus;
    private boolean autoTestRunning = false;
    private boolean testActionRunning = false;

    // BMS configuration page
    private final List<TextView> bmsProfileChoices = new ArrayList<>();
    // SOLA-PROV:038CE69BB4 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    private TextView bmsConfigFirmware;
    private TextView bmsConfigParallel;
    private TextView bmsConfigD0Label;
    private TextView bmsConfigD1Label;
    private TextView bmsConfigD0;
    private TextView bmsConfigD1;
    private TextView bmsConfigStatus;
    private TextView bmsProfileHint;
    private TextView bmsConfigBadge;
    private Button btnReadBmsConfig;
    private Button btnApplyBmsConfig;
    private Button bmsTabProfile;
    private Button bmsTabExperimental;
    private LinearLayout bmsProfileSection;
    private LinearLayout bmsExperimentalSection;
    private LinearLayout bmsExperimentalResults;
    private TextView bmsExperimentalFirmware;
    private TextView bmsExperimentalStatus;
    private Button btnReadBmsExperimental;
    private Button btnExportBmsBackup;
    private BmsConfig.Snapshot lastBmsConfig;
    private BmsConfig.ExperimentalSnapshot lastBmsExperimental;
    private byte[] pendingBmsBackup;
    private String pendingBmsBackupName;
    private boolean bmsExperimentalSelected;
    private String bmsProfileBadgeText = "Not Read";
    private int bmsProfileBadgeColor = Ui.MUTED;
    private String bmsExperimentalBadgeText = "Not Read";
    private int bmsExperimentalBadgeColor = Ui.MUTED;
    private final List<String> bmsTechnicalLines = new ArrayList<>();
    private LinearLayout bmsTechnicalBody;
    private android.widget.ScrollView bmsTechnicalScroll;
    private TextView bmsTechnicalText;
    private TextView bmsTechnicalCount;
    private ImageView bmsTechnicalChevron;
    private int selectedBmsProfile = -1;
    private String bmsFirmware = "";
    private boolean bmsConfigRunning;

    // Read-only MCU configuration research page
    private TextView mcuConfigFirmware;
    private TextView mcuConfigFamily;
    private TextView mcuConfigReadCount;
    private TextView mcuConfigCaptured;
    private TextView mcuConfigBadge;
    private TextView mcuConfigStatus;
    private LinearLayout mcuConfigResults;
    private Button btnReadMcuConfig;
    private Button btnExportMcuConfig;
    private McuConfig.Snapshot lastMcuConfig;
    private String mcuFirmware = "";
    private boolean mcuConfigRunning;

    public TestingTab(Activity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;

        deck = new PanelDeck(activity, activity::onBackPressed);
        LinearLayout body = deck.home.body;
        safetyBanner = Ui.warningBanner(activity, "Waiting for latest frames to arrive");
        safetyConnection = (TextView) safetyBanner.getChildAt(1);
        safetySpeed = safetyConnection;
        safetyCharger = safetyConnection;
        safetyBanner.setVisibility(View.GONE);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(-1, -2);
        sbLp.bottomMargin = Ui.dp(activity, 10);
        body.addView(safetyBanner, sbLp);

        LinearLayout staging = Ui.column(activity);
        registerAllTestItems(staging);
        staging.removeAllViews();
        EnumMap<VehicleSystem, PanelDeck.Page> systemPages = new EnumMap<>(VehicleSystem.class);
        EnumMap<VehicleSystem, String> lastSection = new EnumMap<>(VehicleSystem.class);
        Ui.RouteGroup powertrain = deck.home.group("Powertrain");
        Ui.RouteGroup electronics = deck.home.group("Vehicle Electronics");
        for (VehicleSystem system : VehicleSystem.values()) {
            PanelDeck.Page systemPage = deck.page(system.title);
            systemPages.put(system, systemPage);
            Ui.RouteGroup group = system.inPowertrain() ? powertrain : electronics;
            group.link(system.icon, system.title, "",
                    () -> deck.open(systemPage));
        }
        for (TestItemView item : testItemViews) {
            if (item.ecuReset) continue;
            VehicleSystem system = systemFor(item.category);
            PanelDeck.Page systemPage = systemPages.get(system);
            if (!item.category.equals(lastSection.put(system, item.category))) {
                systemPage.add(Ui.heading(activity, sectionName(item.category)));
            }
            systemPage.add(item.card);
        }

        PanelDeck.Page ecuResetPage = deck.page("ECU Reset");
        ecuResetPage.add(Ui.heading(activity, "Select Controller"));
        for (String controller : new String[]{"BMS", "MCU", "VCU"}) {
            for (TestItemView item : testItemViews) {
                if (item.ecuReset && item.title.startsWith(controller + " ")) {
                    ecuResetPage.add(item.card);
                }
            }
        }
        deck.home.group("ECU Reset").link(R.drawable.ic_restart_alt, "Hard Reset",
                "", () -> deck.open(ecuResetPage));

        Ui.RouteGroup ecuConfig = deck.home.group("ECU Config");

        PanelDeck.Page bmsConfigPage = deck.page("BMS Configuration");
        bmsConfigPage.add(buildBmsConfigCard());
        ecuConfig.link(R.drawable.ic_bms_config, "BMS Configuration",
                "", () -> deck.open(bmsConfigPage));

        PanelDeck.Page mcuConfigPage = deck.page("MCU Configuration");
        mcuConfigPage.add(buildMcuConfigCard());
        ecuConfig.link(R.drawable.ic_mcu_config, "MCU Configuration",
                "", () -> deck.open(mcuConfigPage));

        PanelDeck.Page console = deck.page("Test Log");
        LinearLayout log = Ui.card(activity);
        tvHeroSafetyStatus = Ui.note(activity, "Waiting for speed data");
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, -2);
        statusLp.bottomMargin = Ui.dp(activity, 12);
        log.addView(tvHeroSafetyStatus, statusLp);
        btnAutoTest = Ui.button(activity, "Review Automated Test", v -> confirmSequence());
        log.addView(btnAutoTest, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
        tvConsoleLog = Ui.terminalBox(activity, "Test results appear here.", 0);
        consoleScroll = Ui.terminalViewport(activity, tvConsoleLog, 420);
        LinearLayout.LayoutParams consoleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        consoleLp.topMargin = Ui.dp(activity, 14);
        log.addView(consoleScroll, consoleLp);
        console.add(log);
        deck.home.group("Results").link(R.drawable.ic_sola_terminal, "Test Log",
                "", () -> deck.open(console));
    }

    @Override public boolean onBack() { return deck.back(); }

    private static VehicleSystem systemFor(String category) {
        switch (category) {
            case "BMS": return VehicleSystem.BATTERY;
            case "MCU":
            case "MOTOR_BUS": return VehicleSystem.MOTOR;
            case "AUX": return VehicleSystem.AUXILIARY;
            case "BUS": return VehicleSystem.HEAD_UNIT;
            default: return VehicleSystem.CONTROLS;
        }
    }

    private static String sectionName(String category) {
        switch (category) {
            case "BMS": return "Pack Service";
            case "MCU": return "Motor Tuning";
            case "MOTOR_BUS": return "Controller Communication";
            case "AUX": return "Auxiliary Charging";
            case "BUS": return "Module Communication";
            case "VCU": return "Controller Reset";
            case "LOCKS": return "Locks, Latch & Alarm";
            case "LIGHTS": return "Lights";
            case "AUDIO": return "Audio & Locator";
            default: return "Switches & Sensors";
        }
    }

    @Override
    public View view() {
        return deck.view();
    }

    /** Wrapping horizontal flow layout that vertically centers every step and chevron icon. */
    private static final class StepFlowLayout extends ViewGroup {
        private final int hGap;
        private final int vGap;

        StepFlowLayout(android.content.Context c, int hGap, int vGap) {
            super(c);
            this.hGap = hGap;
            this.vGap = vGap;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxW = MeasureSpec.getSize(widthMeasureSpec);
            int curX = 0, rowH = 0, totalH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (curX > 0 && curX + cw > maxW) {
                    totalH += rowH + vGap;
                    curX = 0;
                    rowH = 0;
                }
                curX += cw + hGap;
                if (ch > rowH) rowH = ch;
            }
            totalH += rowH;
            setMeasuredDimension(maxW, totalH);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxW = r - l;
            int count = getChildCount();
            int start = 0;
            int y = 0;
            while (start < count) {
                int x = 0, rowH = 0, end = start;
                while (end < count) {
                    View child = getChildAt(end);
                    int cw = child.getMeasuredWidth();
                    int ch = child.getMeasuredHeight();
                    if (end > start && x + cw > maxW) break;
                    x += cw + hGap;
                    if (ch > rowH) rowH = ch;
                    end++;
                }
                int lx = 0;
                for (int i = start; i < end; i++) {
                    View child = getChildAt(i);
                    int cw = child.getMeasuredWidth();
                    int ch = child.getMeasuredHeight();
                    int cy = y + (rowH - ch) / 2;
                    child.layout(lx, cy, lx + cw, cy + ch);
                    lx += cw + hGap;
                }
                y += rowH + vGap;
                start = end;
            }
        }
    }

    @Override
    public void onShow() {
        if (bus != null) {
            bus.attach(this);
        }
    }

    @Override
    public void onHide() {
        if (bus != null) {
            bus.detach(this);
        }
    }

    @Override
    public void onTick(Live.Snapshot snapshot) {
        updateBmsFirmware(snapshot == null ? "" : snapshot.mbmsFw);
        updateMcuFirmware(snapshot == null ? "" : snapshot.mcuFw);
        String blocker = testBlocker(conn.rpc());
        updateReadinessStrip(snapshot);
        deck.setDetailNotice("");
        Ui.set(tvHeroSafetyStatus, blocker.isEmpty()
                ? "Stationary with charger disconnected" : blocker);
        updateActionButtons(blocker.isEmpty());
    }

    private TextView readinessValue(String label, String value) {
        TextView view = Ui.text(activity, label + "\n" + value, 10.5f, Ui.MUTED);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setGravity(Gravity.CENTER);
        view.setLineSpacing(0, 0.95f);
        view.setIncludeFontPadding(false);
        return view;
    }

    private void setReadiness(TextView view, String label, String value) {
        Ui.set(view, label + "\n" + value);
        view.setTextColor(Ui.TEXT);
    }

    private void updateReadinessStrip(Live.Snapshot snapshot) {
        boolean linked = conn.rpc() != null;
        Live live = bus.live();
        long now = System.currentTimeMillis();
        double speed = live == null ? Double.NaN : live.value("Vehicle_speed_in_kmph");
        boolean speedFresh = live != null
                && fresh(live, "Vehicle_speed_in_kmph", now, 2000)
                && Double.isFinite(speed);
        boolean moving = speedFresh && Math.abs(speed) > 0.5;
        boolean plugged = snapshot != null && (snapshot.charging == 1 || snapshot.plugged == 1
                || snapshot.chargerModeReq == 1 || snapshot.chargerModeReq == 2
                || snapshot.chargerModeReq == 4 || snapshot.chargerModeReq == 5
                || snapshot.chargerModeReq == 6);

        String notice;
        if (!linked) {
            notice = "Connect to scooter to run tests";
        } else if (!speedFresh) {
            notice = "Waiting for latest frames to arrive";
        } else if (moving) {
            notice = "Stop the scooter to run tests";
        } else if (plugged) {
            notice = "Unplug the charger for safety-gated tests";
        } else {
            notice = "";
        }
        Ui.set(safetyConnection, notice);
        safetyBanner.setVisibility(notice.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private String testBlocker(Rpc target) {
        return testBlocker(target, false);
    }

    private String testBlocker(Rpc target, boolean allowWhileCharging) {
        if (target == null || conn.rpc() != target) return "Connect to your scooter to run tests.";
        Live live = bus.live();
        if (live == null) return "Waiting for live vehicle speed.";
        long at = live.valueAtMs("Vehicle_speed_in_kmph");
        double speed = live.value("Vehicle_speed_in_kmph");
        if (at == 0 || System.currentTimeMillis() - at > 2000 || !Double.isFinite(speed)) {
            return "Waiting for a fresh vehicle speed reading.";
        }
        if (Math.abs(speed) > 0.5) return "Stop the scooter before running tests.";

        long now = System.currentTimeMillis();
        Live.Snapshot state = live.snapshot();
        boolean charging = state.charging == 1
                && fresh(live, "Charger_Status_Signal", now, 5000);
        boolean plugged = state.plugged == 1
                && (fresh(live, "Charger_Plugged_In", now, 5000)
                || fresh(live, "Charger_Connected", now, 5000));
        boolean chargingMode = fresh(live, "Charger_Mode_Request", now, 5000)
                && (state.chargerModeReq == 1 || state.chargerModeReq == 2
                || state.chargerModeReq == 4 || state.chargerModeReq == 5
                || state.chargerModeReq == 6);
        return !allowWhileCharging && (charging || plugged || chargingMode)
                ? "Charger connected. Passive cell balancing is available; other tests are disabled."
                : "";
    }

    private static boolean fresh(Live live, String signal, long now, long maxAgeMs) {
        long at = live.valueAtMs(signal);
        return at > 0 && now - at <= maxAgeMs;
    }

    private void updateActionButtons(boolean safetyReady) {
        boolean enabled = safetyReady && !testActionRunning && !autoTestRunning;
        for (TestItemView item : testItemViews) {
            boolean itemEnabled = testBlocker(conn.rpc(), item.allowWhileCharging).isEmpty()
                    && !testActionRunning && !autoTestRunning;
            Ui.setButtonEnabled(item.actionButton, itemEnabled);
        }
        if (btnAutoTest != null) {
            Ui.setButtonEnabled(btnAutoTest, enabled);
        }
        updateBmsConfigButtons(enabled);
        updateMcuConfigButtons(enabled);
    }

    private void requireStationary(Rpc target) {
        String blocker = testBlocker(target);
        if (!blocker.isEmpty()) throw new IllegalStateException(blocker);
    }

    private void requireStationary(Rpc target, boolean allowWhileCharging) {
        String blocker = testBlocker(target, allowWhileCharging);
        if (!blocker.isEmpty()) throw new IllegalStateException(blocker);
    }

    // SOLA-PROV:038CE69BB4 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private View buildBmsConfigCard() {
        LinearLayout card = Ui.card(activity);
        bmsConfigBadge = Ui.badge(activity, "Not Read", Ui.MUTED);
        card.addView(Ui.cardHeader(activity, R.drawable.ic_bms_config,
                "BMS Configuration", bmsConfigBadge));

        LinearLayout tabs = Ui.segmentedContainer(activity);
        bmsTabProfile = Ui.segmentButton(activity, "Cell Profile",
                v -> selectBmsConfigSection(false));
        bmsTabExperimental = Ui.segmentButton(activity, "Experimental",
                v -> selectBmsConfigSection(true));
        tabs.addView(bmsTabProfile, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f));
        tabs.addView(bmsTabExperimental, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f));
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabsLp.topMargin = Ui.dp(activity, 12);
        tabsLp.bottomMargin = Ui.dp(activity, 12);
        tabsLp.leftMargin = Ui.dp(activity, 4);
        tabsLp.rightMargin = Ui.dp(activity, 4);
        card.addView(tabs, tabsLp);

        bmsProfileSection = Ui.column(activity);

        TextView intro = Ui.note(activity,
                "Read BMS first. Match parallel count to pack.");
        intro.setLineSpacing(0, 1.15f);
        intro.setPadding(0, 0, 0, Ui.dp(activity, 12));
        bmsProfileSection.addView(intro);

        LinearLayout identityRow = Ui.row(activity);
        LinearLayout firmwareTile = Ui.subCard(activity, "BMS Firmware", Ui.DASH, Ui.TEXT);
        bmsConfigFirmware = metricValue(firmwareTile);
        addConfigTile(identityRow, firmwareTile, true);
        LinearLayout profileTile = Ui.subCard(activity, "Active Profile", Ui.DASH, Ui.PRIMARY);
        bmsConfigParallel = metricValue(profileTile);
        addConfigTile(identityRow, profileTile, false);
        bmsProfileSection.addView(identityRow);

        LinearLayout currentRow = Ui.row(activity);
        currentRow.setPadding(0, Ui.dp(activity, 8), 0, 0);
        LinearLayout d0Tile = Ui.subCard(activity, "Profile Limit E4D0", Ui.DASH, Ui.TEXT);
        bmsConfigD0Label = (TextView) d0Tile.getChildAt(0);
        bmsConfigD0 = metricValue(d0Tile);
        addConfigTile(currentRow, d0Tile, true);
        LinearLayout d1Tile = Ui.subCard(activity, "Profile Limit E4D1", Ui.DASH, Ui.TEXT);
        bmsConfigD1Label = (TextView) d1Tile.getChildAt(0);
        bmsConfigD1 = metricValue(d1Tile);
        addConfigTile(currentRow, d1Tile, false);
        bmsProfileSection.addView(currentRow);

        TextView choose = Ui.heading(activity, "Parallel-Cell Profile");
        choose.setPadding(0, Ui.dp(activity, 16), 0, Ui.dp(activity, 8));
        bmsProfileSection.addView(choose);
        bmsProfileSection.addView(profileChoiceRow(new int[]{4, 8, 12, 14}));
        LinearLayout secondChoices = profileChoiceRow(new int[]{16, 18, 24});
        secondChoices.setPadding(0, Ui.dp(activity, 6), 0, 0);
        bmsProfileSection.addView(secondChoices);

        bmsProfileHint = Ui.note(activity, "Wait for the BMS firmware broadcast.");
        bmsProfileHint.setLineSpacing(0, 1.15f);
        bmsProfileHint.setPadding(0, Ui.dp(activity, 10), 0, 0);
        bmsProfileSection.addView(bmsProfileHint);

        LinearLayout actions = Ui.row(activity);
        actions.setPadding(0, Ui.dp(activity, 14), 0, 0);
        btnReadBmsConfig = Ui.button(activity, "Read Configuration", v -> readBmsConfiguration());
        btnReadBmsConfig.setMinimumHeight(Ui.dp(activity, 44));
        LinearLayout.LayoutParams readLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        readLp.rightMargin = Ui.dp(activity, 6);
        actions.addView(btnReadBmsConfig, readLp);
        btnApplyBmsConfig = Ui.accent(activity, "Apply Profile", v -> reviewBmsProfileChange());
        btnApplyBmsConfig.setMinimumHeight(Ui.dp(activity, 44));
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        applyLp.leftMargin = Ui.dp(activity, 6);
        actions.addView(btnApplyBmsConfig, applyLp);
        bmsProfileSection.addView(actions);

        bmsConfigStatus = Ui.note(activity, "No read yet.");
        bmsConfigStatus.setPadding(0, Ui.dp(activity, 10), 0, 0);
        bmsConfigStatus.setLineSpacing(0, 1.15f);
        bmsProfileSection.addView(bmsConfigStatus);
        card.addView(bmsProfileSection);

        bmsExperimentalSection = buildBmsExperimentalSection();
        bmsExperimentalSection.setVisibility(View.GONE);
        card.addView(bmsExperimentalSection);
        card.addView(buildBmsTechnicalLog());
        selectBmsConfigSection(false);
        updateBmsConfigButtons(false);
        return card;
    }

    private LinearLayout buildBmsExperimentalSection() {
        LinearLayout section = Ui.column(activity);

        TextView intro = Ui.note(activity,
                "Read and compare firmware-correlated calibrations. Writes are for bench testing.");
        intro.setLineSpacing(0, 1.15f);
        intro.setPadding(0, 0, 0, Ui.dp(activity, 12));
        section.addView(intro);

        LinearLayout identity = Ui.row(activity);
        LinearLayout firmwareTile = Ui.subCard(activity, "BMS Firmware", Ui.DASH, Ui.TEXT);
        bmsExperimentalFirmware = metricValue(firmwareTile);
        addConfigTile(identity, firmwareTile, true);
        LinearLayout scopeTile = Ui.subCard(activity, "Verified Reads", "12 Parameters", Ui.PRIMARY);
        addConfigTile(identity, scopeTile, false);
        section.addView(identity);

        LinearLayout actions = Ui.row(activity);
        actions.setPadding(0, Ui.dp(activity, 14), 0, 0);
        btnReadBmsExperimental = Ui.accent(activity, "Read Parameters", v -> readBmsExperimental());
        LinearLayout.LayoutParams readLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        readLp.rightMargin = Ui.dp(activity, 6);
        actions.addView(btnReadBmsExperimental, readLp);
        btnExportBmsBackup = Ui.button(activity, "Save or Share", v -> exportBmsBackup());
        LinearLayout.LayoutParams exportLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        exportLp.leftMargin = Ui.dp(activity, 6);
        actions.addView(btnExportBmsBackup, exportLp);
        section.addView(actions);

        bmsExperimentalStatus = Ui.note(activity, "Read parameters before exporting or writing.");
        bmsExperimentalStatus.setPadding(0, Ui.dp(activity, 10), 0, 0);
        section.addView(bmsExperimentalStatus);

        bmsExperimentalResults = Ui.column(activity);
        bmsExperimentalResults.setPadding(0, Ui.dp(activity, 10), 0, 0);
        section.addView(bmsExperimentalResults);
        return section;
    }

    // SOLA-PROV:038CE69BB4 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private void selectBmsConfigSection(boolean experimental) {
        if (bmsProfileSection == null || bmsExperimentalSection == null) return;
        bmsExperimentalSelected = experimental;
        bmsProfileSection.setVisibility(experimental ? View.GONE : View.VISIBLE);
        bmsExperimentalSection.setVisibility(experimental ? View.VISIBLE : View.GONE);
        Ui.styleSegment(bmsTabProfile, !experimental);
        Ui.styleSegment(bmsTabExperimental, experimental);
        if (!bmsConfigRunning && bmsConfigBadge != null) {
            Ui.pill(bmsConfigBadge,
                    experimental ? bmsExperimentalBadgeText : bmsProfileBadgeText,
                    experimental ? bmsExperimentalBadgeColor : bmsProfileBadgeColor);
        }
        Ui.reveal(experimental ? bmsExperimentalSection : bmsProfileSection, 0L);
    }

    private View buildBmsTechnicalLog() {
        LinearLayout surface = Ui.column(activity);
        surface.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10),
                Ui.dp(activity, 12), Ui.dp(activity, 12));
        surface.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 14, 0));
        LinearLayout.LayoutParams surfaceLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        surfaceLp.topMargin = Ui.dp(activity, 14);
        surface.setLayoutParams(surfaceLp);

        LinearLayout header = Ui.row(activity);
        header.setMinimumHeight(Ui.dp(activity, 48));
        header.setFocusable(true);
        header.setClickable(true);
        header.setContentDescription("Technical log, collapsed");
        header.addView(Ui.sectionIcon(activity, R.drawable.ic_sola_terminal, Ui.SURFACE_MID));

        LinearLayout labels = Ui.column(activity);
        TextView title = Ui.text(activity, "Technical Log", 14, Ui.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labels.addView(title);
        LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelsLp.leftMargin = Ui.dp(activity, 10);
        header.addView(labels, labelsLp);

        bmsTechnicalCount = Ui.text(activity, "0 events", 11, Ui.MUTED);
        bmsTechnicalCount.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bmsTechnicalCount.setFontFeatureSettings("tnum");
        header.addView(bmsTechnicalCount);
        bmsTechnicalChevron = new ImageView(activity);
        bmsTechnicalChevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
        bmsTechnicalChevron.setColorFilter(Ui.MUTED);
        bmsTechnicalChevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams chevronLp = new LinearLayout.LayoutParams(
                Ui.dp(activity, 20), Ui.dp(activity, 20));
        chevronLp.leftMargin = Ui.dp(activity, 8);
        header.addView(bmsTechnicalChevron, chevronLp);
        surface.addView(header);

        bmsTechnicalBody = Ui.column(activity);
        bmsTechnicalBody.setVisibility(View.GONE);
        bmsTechnicalBody.setPadding(0, Ui.dp(activity, 10), 0, 0);
        bmsTechnicalText = Ui.terminalBox(activity, "No output yet.", 0);
        bmsTechnicalScroll = Ui.terminalViewport(activity, bmsTechnicalText, 380);
        bmsTechnicalBody.addView(bmsTechnicalScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = Ui.row(activity);
        actions.setPadding(0, Ui.dp(activity, 10), 0, 0);
        Button copy = Ui.button(activity, "Copy Log", v -> copyBmsTechnicalLog());
        Button clear = Ui.button(activity, "Clear", v -> clearBmsTechnicalLog());
        int trayBtnBg = Ui.isDarkTheme() ? Ui.SURFACE_MID : Ui.SURFACE;
        copy.setBackground(Ui.rippleRound(activity, trayBtnBg, 10, Ui.alpha(Ui.TEXT, 0x10)));
        clear.setBackground(Ui.rippleRound(activity, trayBtnBg, 10, Ui.alpha(Ui.TEXT, 0x10)));
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(
                0, Ui.dp(activity, 44), 1f);
        copyLp.rightMargin = Ui.dp(activity, 4);
        actions.addView(copy, copyLp);
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                0, Ui.dp(activity, 44), 1f);
        clearLp.leftMargin = Ui.dp(activity, 4);
        actions.addView(clear, clearLp);
        bmsTechnicalBody.addView(actions);
        surface.addView(bmsTechnicalBody);

        header.setOnClickListener(v -> {
            boolean expand = bmsTechnicalBody.getVisibility() != View.VISIBLE;
            bmsTechnicalBody.setVisibility(expand ? View.VISIBLE : View.GONE);
            bmsTechnicalChevron.animate().cancel();
            bmsTechnicalChevron.animate().rotation(expand ? 180f : 0f)
                    .setDuration(Ui.motionEnabled() ? 180 : 0).start();
            header.setContentDescription("Technical log, " + (expand ? "expanded" : "collapsed"));
            Ui.haptic(header);
        });
        return surface;
    }

    private void startBmsTechnicalLog(String operation) {
        bmsTechnicalLines.clear();
        long now = System.currentTimeMillis();
        appendBmsTechnicalLine(now, "OP  " + operation);
        appendBmsTechnicalLine(now,
                "ID  0x78E → 0x7B1 · "
                        + (bmsFirmware.isEmpty() ? "Unknown FW" : "FW " + bmsFirmware));
    }

    private Consumer<String> bmsTechnicalLogger() {
        return line -> {
            final long at = System.currentTimeMillis();
            ui.post(() -> appendBmsTechnicalLine(at, line));
        };
    }

    private void appendBmsTechnicalLine(long at, String line) {
        if (line == null || line.trim().isEmpty()) return;
        String clean = line.trim();
        if (clean.startsWith("[AUDIT] ")) clean = clean.substring(8);
        else if (clean.startsWith("[AUDIT]")) clean = clean.substring(7).trim();
        if (clean.startsWith("[BMS] ")) clean = clean.substring(6);
        String entry = timeFmt.format(new Date(at)) + "  " + clean;
        bmsTechnicalLines.add(entry);
        while (bmsTechnicalLines.size() > 180) bmsTechnicalLines.remove(0);
        if (bmsTechnicalText != null) {
            bmsTechnicalText.setTextColor(Ui.TEXT);
            bmsTechnicalText.setText(Ui.formatLogText(String.join("\n", bmsTechnicalLines)));
        }
        if (bmsTechnicalScroll != null) {
            bmsTechnicalScroll.post(() -> bmsTechnicalScroll.fullScroll(View.FOCUS_DOWN));
        }
        if (bmsTechnicalCount != null) {
            int n = bmsTechnicalLines.size();
            bmsTechnicalCount.setText(n + (n == 1 ? " event" : " events"));
            bmsTechnicalCount.setTextColor(Ui.MUTED);
            bmsTechnicalCount.setBackground(null);
        }
    }

    private void clearBmsTechnicalLog() {
        bmsTechnicalLines.clear();
        if (bmsTechnicalText != null) {
            bmsTechnicalText.setText("No output yet.");
            bmsTechnicalText.setTextColor(Ui.MUTED);
        }
        if (bmsTechnicalScroll != null) {
            bmsTechnicalScroll.scrollTo(0, 0);
        }
        if (bmsTechnicalCount != null) {
            bmsTechnicalCount.setText("0 events");
            bmsTechnicalCount.setTextColor(Ui.MUTED);
            bmsTechnicalCount.setBackground(null);
        }
    }

    private void copyBmsTechnicalLog() {
        if (bmsTechnicalLines.isEmpty()) {
            android.widget.Toast.makeText(activity, "No technical log to copy.",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            android.widget.Toast.makeText(activity, "Clipboard is unavailable.",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                "SOLA BMS technical log", String.join("\n", bmsTechnicalLines)));
        android.widget.Toast.makeText(activity, "Technical log copied.",
                android.widget.Toast.LENGTH_SHORT).show();
    }

    private LinearLayout profileChoiceRow(int[] profiles) {
        LinearLayout row = Ui.row(activity);
        for (int i = 0; i < profiles.length; i++) {
            int profile = profiles[i];
            TextView choice = Ui.text(activity, profile + "P", 13, Ui.MUTED);
            choice.setTypeface(Typeface.DEFAULT_BOLD);
            choice.setGravity(Gravity.CENTER);
            choice.setMinHeight(Ui.dp(activity, 44));
            choice.setTag(profile);
            choice.setFocusable(true);
            choice.setClickable(true);
            Ui.styleChoice(choice, false);
            choice.setOnClickListener(v -> selectBmsProfile(profile));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
            if (i > 0) lp.leftMargin = Ui.dp(activity, 3);
            if (i < profiles.length - 1) lp.rightMargin = Ui.dp(activity, 3);
            row.addView(choice, lp);
            bmsProfileChoices.add(choice);
        }
        return row;
    }

    private void addConfigTile(LinearLayout row, LinearLayout tile, boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (first) lp.rightMargin = Ui.dp(activity, 4);
        else lp.leftMargin = Ui.dp(activity, 4);
        row.addView(tile, lp);
    }

    private static TextView metricValue(LinearLayout tile) {
        return (TextView) tile.getChildAt(1);
    }

    private void updateBmsFirmware(String firmware) {
        String clean = firmware == null ? "" : firmware.trim();
        if (clean.equals(bmsFirmware)) return;
        bmsFirmware = clean;
        if (bmsConfigFirmware != null) Ui.set(bmsConfigFirmware, clean.isEmpty() ? Ui.DASH : clean);
        if (bmsExperimentalFirmware != null) {
            Ui.set(bmsExperimentalFirmware, clean.isEmpty() ? Ui.DASH : clean);
        }
        updateBmsCurrentLabels(lastBmsConfig == null ? -1 : lastBmsConfig.parallelCount);

        boolean selectionStillValid = selectedBmsProfile > 0
                && BmsConfig.supportsProfile(clean, selectedBmsProfile);
        if (!selectionStillValid) selectedBmsProfile = -1;
        for (TextView choice : bmsProfileChoices) {
            int profile = (Integer) choice.getTag();
            boolean supported = BmsConfig.supportsProfile(clean, profile);
            Ui.setButtonEnabled(choice, supported);
            Ui.styleChoice(choice, supported && profile == selectedBmsProfile);
        }
        updateBmsProfileHint();
        updateBmsConfigButtons(testBlocker(conn.rpc()).isEmpty());
    }

    private void selectBmsProfile(int profile) {
        if (!BmsConfig.supportsProfile(bmsFirmware, profile)) return;
        selectedBmsProfile = profile;
        for (TextView choice : bmsProfileChoices) {
            Ui.styleChoice(choice, (Integer) choice.getTag() == profile);
        }
        updateBmsProfileHint();
        updateBmsConfigButtons(testBlocker(conn.rpc()).isEmpty());
    }

    private void updateBmsProfileHint() {
        if (bmsProfileHint == null) return;
        int[] allowed = BmsConfig.allowedProfiles(bmsFirmware);
        if (allowed.length == 0) {
            Ui.set(bmsProfileHint, bmsFirmware.isEmpty()
                    ? "Wait for the BMS firmware broadcast before selecting a profile."
                    : "Writes are disabled because this firmware family has not been verified.");
            return;
        }
        if (selectedBmsProfile < 0) {
            Ui.set(bmsProfileHint, "Select the physical pack's parallel-cell count. VIN and pack "
                    + "capacity do not prove this value.");
            return;
        }
        if (BmsConfig.usesLegacyDualCurrentFields(bmsFirmware) && lastBmsConfig != null) {
            String explanation;
            if (lastBmsConfig.parallelCount == 12) {
                explanation = "Active 12P uses E4D0 "
                        + formatCurrentField(lastBmsConfig.currentLimitD0A)
                        + ". E4D1 " + formatCurrentField(lastBmsConfig.currentLimitD1A)
                        + " is the stored 16P calibration.";
            } else if (lastBmsConfig.parallelCount == 16) {
                explanation = "Active 16P uses E4D1 "
                        + formatCurrentField(lastBmsConfig.currentLimitD1A)
                        + ". E4D0 " + formatCurrentField(lastBmsConfig.currentLimitD0A)
                        + " is the stored 12P calibration.";
            } else {
                explanation = "E4D0 and E4D1 are the stored 12P and 16P calibrations; "
                        + "the active profile is " + lastBmsConfig.parallelCount + "P.";
            }
            if (selectedBmsProfile != lastBmsConfig.parallelCount) {
                explanation += " Selected target: " + selectedBmsProfile + "P.";
            }
            Ui.set(bmsProfileHint, explanation);
            return;
        }
        int d0 = BmsConfig.verifiedFactoryD0A(bmsFirmware, selectedBmsProfile);
        int d1 = BmsConfig.verifiedFactoryD1A(bmsFirmware, selectedBmsProfile);
        if (d0 >= 0 && d1 >= 0) {
            Ui.set(bmsProfileHint, selectedBmsProfile + "P verified table: E4D0 " + d0
                    + " A, E4D1 " + d1 + " A. These are firmware profile values, not a "
                    + "general safe-current recommendation.");
        } else {
            Ui.set(bmsProfileHint, selectedBmsProfile + "P is accepted by this firmware family. "
                    + "Exact current-table values are not projected from another build.");
        }
    }

    // SOLA-PROV:038CE69BB4 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private void updateBmsConfigButtons(boolean safetyReady) {
        boolean idle = safetyReady && !testActionRunning && !autoTestRunning && !bmsConfigRunning;
        if (btnReadBmsConfig != null) {
            Ui.setButtonEnabled(btnReadBmsConfig, idle);
        }
        if (btnApplyBmsConfig != null) {
            boolean profileChanged = lastBmsConfig != null && selectedBmsProfile > 0
                    && selectedBmsProfile != lastBmsConfig.parallelCount;
            boolean enabled = idle && profileChanged
                    && BmsConfig.supportsProfile(bmsFirmware, selectedBmsProfile);
            Ui.setButtonEnabled(btnApplyBmsConfig, enabled);
            btnApplyBmsConfig.setText(lastBmsConfig != null
                    && selectedBmsProfile == lastBmsConfig.parallelCount
                    ? "Profile Active" : "Apply Profile");
        }
        if (btnReadBmsExperimental != null) {
            Ui.setButtonEnabled(btnReadBmsExperimental, idle);
        }
        if (btnExportBmsBackup != null) {
            Ui.setButtonEnabled(btnExportBmsBackup,
                    !bmsConfigRunning && lastBmsExperimental != null);
        }
    }

    private void readBmsExperimental() {
        Rpc target = conn.rpc();
        String blocker = testBlocker(target);
        if (!blocker.isEmpty() || bmsConfigRunning || testActionRunning || autoTestRunning) {
            Ui.set(bmsExperimentalStatus,
                    blocker.isEmpty() ? "Another vehicle operation is running." : blocker);
            return;
        }
        bmsConfigRunning = true;
        testActionRunning = true;
        startBmsTechnicalLog("READ EXPERIMENTAL BMS PARAMETERS");
        Consumer<String> technicalLogger = bmsTechnicalLogger();
        setBmsExperimentalState("READING", Ui.WARNING,
                "Reading verified calibration DIDs without unlocking writes...");
        updateActionButtons(true);
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            requireStationary(target);
            return runUdsWithBusGuard(rpc,
                    new int[]{0x003, SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId},
                    source -> BmsConfig.readExperimental(UdsClient.rpcSender(rpc), source,
                            technicalLogger));
        }, (value, error) -> {
            bmsConfigRunning = false;
            testActionRunning = false;
            if (error != null) {
                appendBmsTechnicalLine(System.currentTimeMillis(),
                        "RESULT  EXPERIMENTAL READ STOPPED - " + rootErrorMessage(error));
                setBmsExperimentalState("READ FAILED", Ui.ERROR, rootErrorMessage(error));
            } else {
                lastBmsExperimental = value;
                renderBmsExperimental(value);
                appendBmsTechnicalLine(System.currentTimeMillis(),
                        "RESULT  EXPERIMENTAL READ COMPLETE - " + value.availableCount()
                                + "/" + value.values.size());
                setBmsExperimentalState("READ", Ui.POSITIVE,
                        value.availableCount() + " of " + value.values.size()
                                + " parameters replied. Tap a value to review a bench write.");
            }
            updateActionButtons(testBlocker(conn.rpc()).isEmpty());
        });
    }

    private void renderBmsExperimental(BmsConfig.ExperimentalSnapshot snapshot) {
        bmsExperimentalResults.removeAllViews();
        addBmsExperimentalGroup(snapshot, "Balancing");
        addBmsExperimentalGroup(snapshot, "Charging");
    }

    private void addBmsExperimentalGroup(BmsConfig.ExperimentalSnapshot snapshot, String group) {
        TextView heading = Ui.heading(activity, group);
        heading.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 6));
        bmsExperimentalResults.addView(heading);

        LinearLayout surface = Ui.column(activity);
        surface.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 3),
                Ui.dp(activity, 12), Ui.dp(activity, 3));
        surface.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        for (BmsConfig.ExperimentalValue value : snapshot.values) {
            if (!group.equals(value.definition.group)) continue;
            Ui.Kv row = new Ui.Kv(activity, value.definition.label);
            if (value.available()) {
                row.set(value.physicalValue() + " " + value.definition.unit);
                row.setClickable(true);
                row.setFocusable(true);
                row.setContentDescription("Edit " + value.definition.label);
                row.setBackground(new android.graphics.drawable.RippleDrawable(
                        ColorStateList.valueOf(Ui.alpha(Ui.PRIMARY, 0x22)),
                        Ui.round(activity, android.graphics.Color.TRANSPARENT, 10, 0), null));
                row.setOnClickListener(v -> reviewExperimentalWrite(value));
            } else {
                row.set(Ui.DASH, Ui.MUTED);
            }
            surface.addView(row);
        }
        bmsExperimentalResults.addView(surface);
    }

    // SOLA-PROV:038CE69BB4 | Sola proprietary code; reuse requires written permission (see LICENSE).
    private void reviewExperimentalWrite(BmsConfig.ExperimentalValue value) {
        if (value == null || !value.available() || lastBmsExperimental == null) return;
        Rpc target = conn.rpc();
        String blocker = testBlocker(target);
        if (!blocker.isEmpty() || bmsConfigRunning || testActionRunning || autoTestRunning) {
            setBmsExperimentalState("BLOCKED", Ui.WARNING,
                    blocker.isEmpty() ? "Another vehicle operation is running." : blocker);
            return;
        }

        BmsConfig.ExperimentalDefinition definition = value.definition;
        LinearLayout content = Ui.column(activity);
        content.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 20),
                Ui.dp(activity, 20), Ui.dp(activity, 18));
        content.setBackground(Ui.round(activity, Ui.SURFACE, 20,
                Ui.isDarkTheme() ? Ui.LINE : 0));

        TextView title = Ui.text(activity, definition.label, 18f, Ui.TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(title);

        TextView did = Ui.text(activity,
                String.format(Locale.US, "BMS DID %04X", definition.did), 11f, Ui.PRIMARY);
        did.setTypeface(Typeface.MONOSPACE);
        did.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 12));
        content.addView(did);

        LinearLayout facts = Ui.column(activity);
        facts.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 4),
                Ui.dp(activity, 12), Ui.dp(activity, 4));
        facts.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        facts.addView(new Ui.Kv(activity, "Current")
                .set(value.physicalValue() + " " + definition.unit));
        facts.addView(new Ui.Kv(activity, "ODX bounds")
                .set(definition.minimum + " to " + definition.maximum + " " + definition.unit));
        content.addView(facts);

        android.widget.EditText input = Ui.inputField(activity,
                "New value in " + definition.unit, true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        input.setText(Integer.toString(value.physicalValue()));
        input.setSelection(input.length());
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 44));
        inputLp.topMargin = Ui.dp(activity, 12);
        content.addView(input, inputLp);

        TextView warning = Ui.note(activity,
                "Protocol bounds are not certified safe limits. Use a spare controller and "
                        + "keep the original backup. No automatic reset is sent.");
        warning.setLineSpacing(0, 1.2f);
        warning.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 12));
        content.addView(warning);

        AlertDialog dialog = Ui.dialog(activity).setView(content).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        LinearLayout actions = Ui.row(activity);
        Button cancel = Ui.button(activity, "Cancel", v -> dialog.dismiss());
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0,
                Ui.dp(activity, 44), 1f);
        cancelLp.rightMargin = Ui.dp(activity, 6);
        actions.addView(cancel, cancelLp);
        Button review = Ui.accent(activity, "Review Change", v -> {
            int requested;
            try {
                requested = Integer.parseInt(input.getText().toString().trim());
                BmsConfig.rawFromPhysical(definition, requested);
            } catch (Exception error) {
                input.setError(error.getMessage() == null ? "Enter a valid value." : error.getMessage());
                return;
            }
            if (requested == value.physicalValue()) {
                input.setError("Enter a value different from the current reading.");
                return;
            }
            dialog.dismiss();
            confirmExperimentalWrite(target, value, requested);
        });
        LinearLayout.LayoutParams reviewLp = new LinearLayout.LayoutParams(0,
                Ui.dp(activity, 44), 1f);
        reviewLp.leftMargin = Ui.dp(activity, 6);
        actions.addView(review, reviewLp);
        content.addView(actions);
        dialog.show();
    }

    // SOLA-PROV:038CE69BB4 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private void confirmExperimentalWrite(Rpc target, BmsConfig.ExperimentalValue value,
                                          int requestedPhysical) {
        BmsConfig.ExperimentalDefinition definition = value.definition;
        String unit = definition.unit;
        String warning = "Experimental BMS calibration write for spare-board testing. "
                + "Reviewed change: " + value.physicalValue() + " " + unit + " to "
                + requestedPhysical + " " + unit + ". The ODX range is a protocol bound, not "
                + "a certified safe setting. SOLA will re-read the old raw value, send one "
                + "write and verify immediate readback. Acceptance and readback do not prove "
                + "active algorithm use or persistence. No reset is sent.";
        showConfirmationSlider("Write " + definition.label,
                String.format(Locale.US, "BMS 0x78E · DID %04X", definition.did), warning,
                String.format(Locale.US, "Slide to write E%03X", definition.did & 0x0FFF),
                "Release to send one write", Ui.WARNING, target,
                () -> executeExperimentalWrite(target, value, requestedPhysical),
                message -> setBmsExperimentalState("BLOCKED", Ui.WARNING, message));
    }

    private void executeExperimentalWrite(Rpc target, BmsConfig.ExperimentalValue reviewed,
                                          int requestedPhysical) {
        if (bmsConfigRunning || testActionRunning || autoTestRunning
                || lastBmsExperimental == null) return;
        String blocker = testBlocker(target);
        if (!blocker.isEmpty()) {
            setBmsExperimentalState("BLOCKED", Ui.WARNING, blocker);
            return;
        }
        bmsConfigRunning = true;
        testActionRunning = true;
        startBmsTechnicalLog(String.format(Locale.US,
                "WRITE EXPERIMENTAL BMS DID %04X", reviewed.definition.did));
        Consumer<String> technicalLogger = bmsTechnicalLogger();
        setBmsExperimentalState("WRITING", Ui.WARNING,
                "Checking the reviewed value, writing once and reading it back...");
        updateActionButtons(true);
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            requireStationary(target);
            return runUdsWithBusGuard(rpc,
                    new int[]{0x003, SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId},
                    source -> BmsConfig.writeExperimental(UdsClient.rpcSender(rpc), source,
                            reviewed.definition, reviewed.rawValue, requestedPhysical,
                            technicalLogger,
                            () -> conn.rpc() == target && testBlocker(target).isEmpty()));
        }, (result, error) -> {
            bmsConfigRunning = false;
            testActionRunning = false;
            if (error != null) {
                BmsConfig.ExperimentalWriteException failure = experimentalWriteFailure(error);
                appendBmsTechnicalLine(System.currentTimeMillis(),
                        "RESULT  EXPERIMENTAL WRITE STOPPED - " + rootErrorMessage(error));
                if (failure != null && failure.changeMayHaveBeenApplied) {
                    lastBmsExperimental = null;
                    bmsExperimentalResults.removeAllViews();
                    setBmsExperimentalState("CHECK REQUIRED", Ui.ERROR,
                            "The write may have reached the BMS. Read all parameters again "
                                    + "before exporting or attempting another change.");
                } else {
                    setBmsExperimentalState("NOT WRITTEN", Ui.ERROR,
                            rootErrorMessage(error));
                }
            } else {
                lastBmsExperimental = BmsConfig.withExperimentalValue(lastBmsExperimental,
                        result.definition.did, result.afterRaw);
                renderBmsExperimental(lastBmsExperimental);
                appendBmsTechnicalLine(System.currentTimeMillis(), String.format(Locale.US,
                        "RESULT  WRITE READ BACK - DID %04X - %d %s",
                        result.definition.did, requestedPhysical, result.definition.unit));
                setBmsExperimentalState("READ BACK", Ui.WARNING,
                        result.definition.label + " read back at " + requestedPhysical + " "
                                + result.definition.unit
                                + ". Active use and persistence are not confirmed. No reset was sent.");
            }
            updateActionButtons(testBlocker(conn.rpc()).isEmpty());
        });
    }

    private static BmsConfig.ExperimentalWriteException experimentalWriteFailure(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof BmsConfig.ExperimentalWriteException) {
                return (BmsConfig.ExperimentalWriteException) current;
            }
            if (current.getCause() == current) break;
            current = current.getCause();
        }
        return null;
    }

    private void exportBmsBackup() {
        if (lastBmsExperimental == null) {
            Toast.makeText(activity, "Read Experimental parameters first.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            VehicleInfo info = activity instanceof MainActivity
                    ? ((MainActivity) activity).vehicleInfo() : null;
            String vin = info == null ? "" : info.vin;
            String json = BmsConfig.toBackupJson(lastBmsConfig, lastBmsExperimental,
                    bmsFirmware, vin, BuildConfig.VERSION_NAME);
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                    .format(new Date(lastBmsExperimental.capturedAtMs));
            String fileName = "SOLA_BMS_Config_Backup_" + stamp + ".json";
            Ui.dialog(activity)
                    .setTitle("BMS configuration backup")
                    .setItems(new String[]{"Save to Files", "Share"}, (dialog, which) -> {
                        if (which == 0) {
                            saveBmsBackupWithPicker(json, fileName);
                        } else {
                            shareBmsBackup(json, fileName);
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (Exception error) {
            Toast.makeText(activity, "Backup failed: " + rootErrorMessage(error),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void saveBmsBackupWithPicker(String json, String fileName) {
        pendingBmsBackup = json.getBytes(StandardCharsets.UTF_8);
        pendingBmsBackupName = fileName;
        Intent destination = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        destination.addCategory(Intent.CATEGORY_OPENABLE);
        destination.setType("application/json");
        destination.putExtra(Intent.EXTRA_TITLE, fileName);
        activity.startActivityForResult(destination, SAVE_BMS_BACKUP_REQUEST);
    }

    private void shareBmsBackup(String json, String fileName) {
        try {
            File directory = activity.getExternalFilesDir("can_recordings");
            if (directory == null) directory = new File(activity.getFilesDir(), "can_recordings");
            if (!directory.exists() && !directory.mkdirs()) {
                throw new java.io.IOException("Cannot create the backup directory.");
            }
            File backup = new File(directory, fileName);
            try (OutputStreamWriter writer = new OutputStreamWriter(
                    new FileOutputStream(backup), StandardCharsets.UTF_8)) {
                writer.write(json);
            }
            Uri uri = GenericFileProvider.getUriForFile(backup);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, "SOLA BMS configuration backup");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent, "Share BMS backup"));
        } catch (Exception error) {
            Toast.makeText(activity, "Backup failed: " + rootErrorMessage(error),
                    Toast.LENGTH_LONG).show();
        }
    }

    void bmsBackupSaveResult(boolean confirmed, Uri destination) {
        byte[] bytes = pendingBmsBackup;
        String fileName = pendingBmsBackupName;
        pendingBmsBackup = null;
        pendingBmsBackupName = null;
        if (!confirmed || destination == null || bytes == null) return;
        new Thread(() -> {
            String outcome;
            try (OutputStream output = activity.getContentResolver()
                    .openOutputStream(destination, "w")) {
                if (output == null) throw new IllegalStateException("Destination unavailable");
                output.write(bytes);
                outcome = fileName + " saved.";
            } catch (Exception error) {
                outcome = "BMS configuration backup could not be saved.";
            }
            String message = outcome;
            activity.runOnUiThread(() -> Toast.makeText(activity, message,
                    Toast.LENGTH_LONG).show());
        }, "sola-save-bms-backup").start();
    }

    // SOLA-PROV:038CE69BB4 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private void readBmsConfiguration() {
        Rpc target = conn.rpc();
        String blocker = testBlocker(target);
        if (!blocker.isEmpty() || bmsConfigRunning || testActionRunning || autoTestRunning) {
            if (bmsConfigStatus != null) Ui.set(bmsConfigStatus,
                    blocker.isEmpty() ? "Another vehicle operation is running." : blocker);
            return;
        }
        bmsConfigRunning = true;
        testActionRunning = true;
        startBmsTechnicalLog("READ BMS CONFIGURATION");
        Consumer<String> technicalLogger = bmsTechnicalLogger();
        setBmsConfigState("READING", Ui.WARNING, "Reading E4BA, E4D0 and E4D1 from the BMS…");
        updateActionButtons(true);
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            requireStationary(target);
            return runUdsWithBusGuard(rpc, new int[]{0x003, SeedKey.Ecu.BMS.txId,
                            SeedKey.Ecu.BMS.rxId},
                    source -> BmsConfig.read(UdsClient.rpcSender(rpc), source, technicalLogger));
        }, (value, error) -> {
            bmsConfigRunning = false;
            testActionRunning = false;
            if (error != null) {
                handleBmsConfigError(error, false);
            } else {
                lastBmsConfig = value;
                selectedBmsProfile = value.parallelCount;
                renderBmsConfiguration(value);
                appendBmsTechnicalLine(System.currentTimeMillis(),
                        "RESULT  READ COMPLETE · " + value.parallelCount + "P · E4D0 "
                                + formatCurrentField(value.currentLimitD0A) + " · E4D1 "
                                + formatCurrentField(value.currentLimitD1A));
                setBmsConfigState("READ", Ui.POSITIVE,
                        "Current BMS values read successfully. Select a different profile only "
                                + "when it matches the physical pack.");
            }
            refreshBmsProfileChoices();
            updateActionButtons(testBlocker(conn.rpc()).isEmpty());
        });
    }

    private void reviewBmsProfileChange() {
        Rpc target = conn.rpc();
        String blocker = testBlocker(target);
        if (!blocker.isEmpty()) {
            setBmsConfigState("BLOCKED", Ui.WARNING, blocker);
            return;
        }
        if (lastBmsConfig == null) {
            setBmsConfigState("READ FIRST", Ui.WARNING,
                    "Read the current BMS configuration before applying a profile.");
            return;
        }
        final int requested = selectedBmsProfile;
        if (!BmsConfig.supportsProfile(bmsFirmware, requested)) {
            setBmsConfigState("BLOCKED", Ui.WARNING,
                    "The selected profile is not verified for this BMS firmware.");
            return;
        }
        String warning = "Changing the parallel-cell profile changes battery calibration and "
                + "current-table selection. Confirm " + requested + "P from the physical pack, "
                + "not from VIN or advertised kWh. SOLA will reset the BMS and verify readback.";
        showConfirmationSlider("Apply " + requested + "P BMS profile",
                "BMS 0x78E", warning,
                "Slide to apply " + requested + "P", "Release to apply and reset BMS",
                Ui.WARNING, target,
                () -> executeBmsProfile(target, requested),
                message -> setBmsConfigState("BLOCKED", Ui.WARNING, message));
    }

    private void executeBmsProfile(Rpc target, int requested) {
        if (bmsConfigRunning || testActionRunning || autoTestRunning) return;
        String blocker = testBlocker(target);
        if (!blocker.isEmpty()) {
            setBmsConfigState("BLOCKED", Ui.WARNING, blocker);
            return;
        }
        final String firmwareAtStart = bmsFirmware;
        bmsConfigRunning = true;
        testActionRunning = true;
        startBmsTechnicalLog("APPLY " + requested + "P BMS PROFILE");
        Consumer<String> technicalLogger = bmsTechnicalLogger();
        setBmsConfigState("APPLYING", Ui.WARNING,
                "Unlocking BMS, applying " + requested + "P, then verifying after reset…");
        updateActionButtons(true);
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            requireStationary(target);
            return runUdsWithBusGuard(rpc, new int[]{0x003, SeedKey.Ecu.BMS.txId,
                            SeedKey.Ecu.BMS.rxId},
                    source -> BmsConfig.applyProfile(UdsClient.rpcSender(rpc), source,
                            firmwareAtStart, requested,
                            technicalLogger,
                            () -> conn.rpc() == target && testBlocker(target).isEmpty()));
        }, (value, error) -> {
            bmsConfigRunning = false;
            testActionRunning = false;
            if (error != null) {
                handleBmsConfigError(error, true);
            } else {
                lastBmsConfig = value.afterReset;
                selectedBmsProfile = value.afterReset.parallelCount;
                renderBmsConfiguration(value.afterReset);
                appendBmsTechnicalLine(System.currentTimeMillis(),
                        "RESULT  VERIFIED AFTER RESET · " + requested + "P");
                setBmsConfigState("VERIFIED", Ui.POSITIVE,
                        requested + "P is active and was read back after the BMS reset.");
            }
            refreshBmsProfileChoices();
            updateActionButtons(testBlocker(conn.rpc()).isEmpty());
        });
    }

    // SOLA-PROV:038CE69BB4 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private void handleBmsConfigError(Exception error, boolean applying) {
        appendBmsTechnicalLine(System.currentTimeMillis(),
                "RESULT  " + (applying ? "APPLY STOPPED" : "READ STOPPED")
                        + " · " + rootErrorMessage(error));
        if (error instanceof BmsConfig.ApplyException) {
            BmsConfig.ApplyException failure = (BmsConfig.ApplyException) error;
            String stage = failure.stage.name().toLowerCase(Locale.ROOT).replace('_', ' ');
            if (failure.changeMayHaveBeenApplied) {
                lastBmsConfig = null;
                Ui.set(bmsConfigParallel, "CHECK");
                Ui.set(bmsConfigD0, Ui.DASH);
                Ui.set(bmsConfigD1, Ui.DASH);
                setBmsConfigState("CHECK REQUIRED", Ui.ERROR,
                        "Operation stopped during " + stage + ". The BMS may have accepted a "
                                + "change. Read the configuration again before any retry. "
                                + rootErrorMessage(failure));
            } else {
                setBmsConfigState("NOT APPLIED", Ui.ERROR,
                        "Operation stopped during " + stage + " before a confirmed write. "
                                + rootErrorMessage(failure));
            }
            return;
        }
        if (error instanceof UdsClient.UdsException) {
            UdsClient.UdsException uds = (UdsClient.UdsException) error;
            String badge = uds.reason == UdsClient.UdsException.Reason.ECU_REJECTED
                    ? "REJECTED" : uds.reason == UdsClient.UdsException.Reason.NO_RESPONSE
                    ? "NO RESPONSE" : "INCOMPLETE";
            setBmsConfigState(badge, Ui.ERROR,
                    rootErrorMessage(uds) + (applying
                            ? " Read the BMS configuration before retrying." : ""));
            return;
        }
        String message = rootErrorMessage(error);
        setBmsConfigState(applying ? "NOT APPLIED" : "READ FAILED", Ui.ERROR, message);
    }

    private static String rootErrorMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.trim().isEmpty()
                ? "The operation did not complete." : message.trim();
    }

    private void renderBmsConfiguration(BmsConfig.Snapshot value) {
        Ui.set(bmsConfigParallel, value.parallelCount + "P");
        Ui.set(bmsConfigD0, formatCurrentField(value.currentLimitD0A));
        Ui.set(bmsConfigD1, formatCurrentField(value.currentLimitD1A));
        updateBmsCurrentLabels(value.parallelCount);
    }

    private void updateBmsCurrentLabels(int activeProfile) {
        if (bmsConfigD0Label == null || bmsConfigD1Label == null) return;
        if (BmsConfig.usesLegacyDualCurrentFields(bmsFirmware)) {
            Ui.set(bmsConfigD0Label, activeProfile == 12
                    ? "12P Active Limit" : "12P Stored Limit");
            Ui.set(bmsConfigD1Label, activeProfile == 16
                    ? "16P Active Limit" : "16P Stored Limit");
            bmsConfigD0.setTextColor(activeProfile == 12 ? Ui.PRIMARY : Ui.TEXT);
            bmsConfigD1.setTextColor(activeProfile == 16 ? Ui.PRIMARY : Ui.TEXT);
        } else {
            Ui.set(bmsConfigD0Label, "Profile Field E4D0");
            Ui.set(bmsConfigD1Label, "Profile Field E4D1");
            bmsConfigD0.setTextColor(Ui.TEXT);
            bmsConfigD1.setTextColor(Ui.TEXT);
        }
    }

    private static String formatCurrentField(int value) {
        return value < 0 ? Ui.DASH : value + " A";
    }

    private void refreshBmsProfileChoices() {
        for (TextView choice : bmsProfileChoices) {
            int profile = (Integer) choice.getTag();
            boolean supported = BmsConfig.supportsProfile(bmsFirmware, profile);
            Ui.setButtonEnabled(choice, supported);
            Ui.styleChoice(choice, supported && profile == selectedBmsProfile);
        }
        updateBmsProfileHint();
    }

    private void setBmsConfigState(String badge, int color, String status) {
        bmsProfileBadgeText = badge;
        bmsProfileBadgeColor = color;
        if (bmsConfigBadge != null && !bmsExperimentalSelected) {
            Ui.pill(bmsConfigBadge, badge, color);
        }
        if (bmsConfigStatus != null) Ui.set(bmsConfigStatus,
                status == null || status.trim().isEmpty() ? "Operation did not complete." : status);
    }

    private void setBmsExperimentalState(String badge, int color, String status) {
        bmsExperimentalBadgeText = badge;
        bmsExperimentalBadgeColor = color;
        if (bmsConfigBadge != null && bmsExperimentalSelected) {
            Ui.pill(bmsConfigBadge, badge, color);
        }
        if (bmsExperimentalStatus != null) Ui.set(bmsExperimentalStatus,
                status == null || status.trim().isEmpty() ? "Operation did not complete." : status);
    }

    // SOLA-PROV:038CE69BB4 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private View buildMcuConfigCard() {
        LinearLayout card = Ui.card(activity);
        mcuConfigBadge = Ui.text(activity, "", 11, Ui.MUTED);
        mcuConfigBadge.setVisibility(View.GONE);
        card.addView(Ui.cardHeader(activity, R.drawable.ic_mcu_config,
                "Motor Controller Profile", mcuConfigBadge));

        TextView intro = Ui.note(activity,
                "Read-only export. Never writes or unlocks security.");
        intro.setLineSpacing(0, 1.15f);
        intro.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 12));
        card.addView(intro);

        LinearLayout identityRow = Ui.row(activity);
        LinearLayout firmwareTile = Ui.subCard(activity, "MCU Firmware", Ui.DASH, Ui.TEXT);
        mcuConfigFirmware = metricValue(firmwareTile);
        addConfigTile(identityRow, firmwareTile, true);
        LinearLayout familyTile = Ui.subCard(activity, "Detected Family", "Not Read", Ui.PRIMARY);
        mcuConfigFamily = metricValue(familyTile);
        addConfigTile(identityRow, familyTile, false);
        card.addView(identityRow);

        LinearLayout captureRow = Ui.row(activity);
        captureRow.setPadding(0, Ui.dp(activity, 8), 0, 0);
        LinearLayout countTile = Ui.subCard(activity, "DIDs Read", Ui.DASH, Ui.TEXT);
        mcuConfigReadCount = metricValue(countTile);
        addConfigTile(captureRow, countTile, true);
        LinearLayout timeTile = Ui.subCard(activity, "Captured", "This Session", Ui.TEXT);
        mcuConfigCaptured = metricValue(timeTile);
        addConfigTile(captureRow, timeTile, false);
        card.addView(captureRow);

        LinearLayout actions = Ui.row(activity);
        actions.setPadding(0, Ui.dp(activity, 14), 0, 0);
        btnReadMcuConfig = Ui.accent(activity, "Read Configuration", v -> readMcuConfiguration());
        btnReadMcuConfig.setMinimumHeight(Ui.dp(activity, 44));
        LinearLayout.LayoutParams readLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        readLp.rightMargin = Ui.dp(activity, 6);
        actions.addView(btnReadMcuConfig, readLp);
        btnExportMcuConfig = Ui.button(activity, "Export Report", v -> exportMcuConfiguration());
        btnExportMcuConfig.setMinimumHeight(Ui.dp(activity, 44));
        LinearLayout.LayoutParams exportLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        exportLp.leftMargin = Ui.dp(activity, 6);
        actions.addView(btnExportMcuConfig, exportLp);
        card.addView(actions);

        mcuConfigStatus = Ui.note(activity, "No controller values read in this session.");
        mcuConfigStatus.setPadding(0, Ui.dp(activity, 10), 0, 0);
        mcuConfigStatus.setLineSpacing(0, 1.15f);
        card.addView(mcuConfigStatus);

        TextView resultsHeading = Ui.heading(activity, "Configuration Records");
        resultsHeading.setPadding(0, Ui.dp(activity, 18), 0, Ui.dp(activity, 8));
        card.addView(resultsHeading);
        mcuConfigResults = Ui.column(activity);
        TextView empty = Ui.note(activity,
                "Known records will be decoded. Unknown records remain raw for comparison.");
        empty.setPadding(Ui.dp(activity, 2), Ui.dp(activity, 4), Ui.dp(activity, 2), 0);
        mcuConfigResults.addView(empty);
        card.addView(mcuConfigResults);

        updateMcuConfigButtons(false);
        return card;
    }

    private void updateMcuFirmware(String firmware) {
        String clean = firmware == null ? "" : firmware.trim();
        if (clean.equals(mcuFirmware)) return;
        mcuFirmware = clean;
        if (mcuConfigFirmware != null) {
            Ui.set(mcuConfigFirmware, clean.isEmpty() ? Ui.DASH : clean);
        }
    }

    private void updateMcuConfigButtons(boolean safetyReady) {
        boolean idle = safetyReady && !testActionRunning && !autoTestRunning && !mcuConfigRunning;
        if (btnReadMcuConfig != null) {
            Ui.setButtonEnabled(btnReadMcuConfig, idle);
        }
        if (btnExportMcuConfig != null) {
            boolean enabled = !mcuConfigRunning && lastMcuConfig != null;
            Ui.setButtonEnabled(btnExportMcuConfig, enabled);
        }
    }

    private void readMcuConfiguration() {
        Rpc target = conn.rpc();
        String blocker = testBlocker(target);
        if (!blocker.isEmpty() || mcuConfigRunning || testActionRunning || autoTestRunning) {
            if (mcuConfigStatus != null) Ui.set(mcuConfigStatus,
                    blocker.isEmpty() ? "Another vehicle operation is running." : blocker);
            return;
        }
        final String firmwareAtStart = mcuFirmware;
        mcuConfigRunning = true;
        testActionRunning = true;
        setMcuConfigState("Reading", Ui.WARNING,
                "Reading known and discovery DIDs from the MCU. Unsupported records are retained.");
        updateActionButtons(true);
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            requireStationary(target);
            return runUdsWithBusGuard(rpc,
                    new int[]{0x003, SeedKey.Ecu.MCU.txId, SeedKey.Ecu.MCU.rxId},
                    source -> McuConfig.read(UdsClient.rpcSender(rpc), source,
                            firmwareAtStart, null));
        }, (value, error) -> {
            mcuConfigRunning = false;
            testActionRunning = false;
            if (error != null) {
                setMcuConfigState("Read failed", Ui.ERROR, rootErrorMessage(error));
            } else {
                lastMcuConfig = value;
                renderMcuConfiguration(value);
                setMcuConfigState("Read", Ui.POSITIVE,
                        value.readCount() + " of " + value.attemptedCount()
                                + " records replied. Export the report to share raw and decoded values.");
            }
            updateActionButtons(testBlocker(conn.rpc()).isEmpty());
        });
    }

    // SOLA-PROV:038CE69BB4 | Sola proprietary code; reuse requires written permission (see LICENSE).
    private void renderMcuConfiguration(McuConfig.Snapshot snapshot) {
        Ui.set(mcuConfigFamily, mcuFamilyLabel(snapshot.family));
        Ui.set(mcuConfigReadCount, snapshot.readCount() + " / " + snapshot.attemptedCount());
        Ui.set(mcuConfigCaptured, timeFmt.format(new Date(snapshot.capturedAtMs)));
        mcuConfigResults.removeAllViews();

        boolean discoveryHeadingAdded = false;
        for (McuConfig.DidResult result : snapshot.results) {
            if (!discoveryHeadingAdded && result.did >= 0xB139) {
                TextView heading = Ui.heading(activity, "Discovery Records");
                heading.setPadding(0, Ui.dp(activity, 14), 0, Ui.dp(activity, 7));
                mcuConfigResults.addView(heading);
                discoveryHeadingAdded = true;
            }
            mcuConfigResults.addView(buildMcuResultCard(result));
        }
    }

    private View buildMcuResultCard(McuConfig.DidResult result) {
        LinearLayout surface = Ui.column(activity);
        surface.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10),
                Ui.dp(activity, 12), Ui.dp(activity, 10));
        surface.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 14, 0));
        LinearLayout.LayoutParams surfaceLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        surfaceLp.bottomMargin = Ui.dp(activity, 7);
        surface.setLayoutParams(surfaceLp);

        LinearLayout header = Ui.row(activity);
        header.setMinimumHeight(Ui.dp(activity, 46));
        header.setClickable(true);
        header.setFocusable(true);
        header.setContentDescription(result.label + ", collapsed");

        LinearLayout labels = Ui.column(activity);
        TextView title = Ui.text(activity, result.label, 14, Ui.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labels.addView(title);
        TextView summary = Ui.note(activity, result.summary());
        labels.addView(summary);
        header.addView(labels, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int statusColor = result.status == McuConfig.Status.READ ? Ui.POSITIVE
                : result.status == McuConfig.Status.UNSUPPORTED ? Ui.MUTED : Ui.WARNING;
        TextView did = Ui.badge(activity, "0x" + result.didHex(), statusColor);
        header.addView(did);
        ImageView chevron = new ImageView(activity);
        chevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
        chevron.setColorFilter(Ui.MUTED);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams chevronLp = new LinearLayout.LayoutParams(
                Ui.dp(activity, 20), Ui.dp(activity, 20));
        chevronLp.leftMargin = Ui.dp(activity, 8);
        header.addView(chevron, chevronLp);
        surface.addView(header);

        LinearLayout details = Ui.column(activity);
        details.setVisibility(View.GONE);
        details.setPadding(0, Ui.dp(activity, 9), 0, 0);
        if (!result.points.isEmpty()) {
            for (int i = 0; i < result.points.size(); i++) {
                McuConfig.Point point = result.points.get(i);
                details.addView(mcuValueRow("Point " + (i + 1),
                        formatMcuNumber(point.speedHz) + " Hz",
                        formatMcuNumber(point.torquePercent) + "%"));
            }
        } else if (result.speedHz != null && result.torquePercent != null) {
            details.addView(mcuValueRow("Verified pair",
                    formatMcuNumber(result.speedHz) + " Hz",
                    formatMcuNumber(result.torquePercent) + "%"));
        } else if (result.seconds != null) {
            details.addView(mcuValueRow("Decoded time",
                    formatMcuNumber(result.seconds) + " s", ""));
        }
        if (result.trailingBytes) {
            TextView note = Ui.note(activity,
                    "Only the verified leading fields are decoded; trailing bytes remain raw.");
            note.setPadding(0, Ui.dp(activity, 6), 0, 0);
            details.addView(note);
        }
        String rawText = result.status == McuConfig.Status.READ
                ? (result.rawHex().isEmpty() ? "No data bytes" : result.rawHex())
                : (result.error.isEmpty() ? result.summary() : result.error);
        TextView raw = Ui.text(activity,
                (result.status == McuConfig.Status.READ
                        ? result.data.length + " bytes  " : "") + rawText,
                11, result.status == McuConfig.Status.READ ? Ui.MUTED : statusColor);
        raw.setTypeface(Typeface.MONOSPACE);
        raw.setTextIsSelectable(true);
        raw.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 9),
                Ui.dp(activity, 10), Ui.dp(activity, 9));
        raw.setBackground(Ui.round(activity, Ui.SURFACE_MID, 10, 0));
        details.addView(raw);
        surface.addView(details);

        header.setOnClickListener(v -> {
            boolean expand = details.getVisibility() != View.VISIBLE;
            details.setVisibility(expand ? View.VISIBLE : View.GONE);
            chevron.animate().cancel();
            chevron.animate().rotation(expand ? 180f : 0f)
                    .setDuration(Ui.motionEnabled() ? 180 : 0).start();
            header.setContentDescription(result.label + ", "
                    + (expand ? "expanded" : "collapsed"));
            Ui.haptic(header);
        });
        return surface;
    }

    private View mcuValueRow(String label, String primary, String secondary) {
        LinearLayout row = Ui.row(activity);
        row.setPadding(Ui.dp(activity, 2), Ui.dp(activity, 5), Ui.dp(activity, 2), Ui.dp(activity, 5));
        TextView left = Ui.note(activity, label);
        row.addView(left, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView first = Ui.text(activity, primary, 12.5f, Ui.TEXT);
        first.setTypeface(Typeface.DEFAULT_BOLD);
        first.setFontFeatureSettings("tnum");
        row.addView(first);
        if (secondary != null && !secondary.isEmpty()) {
            TextView second = Ui.text(activity, secondary, 12.5f, Ui.PRIMARY);
            second.setTypeface(Typeface.DEFAULT_BOLD);
            second.setFontFeatureSettings("tnum");
            second.setPadding(Ui.dp(activity, 12), 0, 0, 0);
            row.addView(second);
        }
        return row;
    }

    private void exportMcuConfiguration() {
        if (lastMcuConfig == null) {
            Toast.makeText(activity, "Read the MCU configuration first.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            VehicleInfo info = activity instanceof MainActivity
                    ? ((MainActivity) activity).vehicleInfo() : null;
            String vin = info == null ? "" : info.vin;
            String json = McuConfig.toJson(lastMcuConfig, vin, BuildConfig.VERSION_NAME);
            File directory = activity.getExternalFilesDir("can_recordings");
            if (directory == null) directory = new File(activity.getFilesDir(), "can_recordings");
            if (!directory.exists() && !directory.mkdirs()) {
                throw new java.io.IOException("Cannot create the report directory.");
            }
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                    .format(new Date(lastMcuConfig.capturedAtMs));
            File report = new File(directory, "SOLA_MCU_Config_" + stamp + ".json");
            try (OutputStreamWriter writer = new OutputStreamWriter(
                    new FileOutputStream(report), StandardCharsets.UTF_8)) {
                writer.write(json);
            }
            Uri uri = GenericFileProvider.getUriForFile(report);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, "SOLA MCU configuration report");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent, "Share MCU configuration"));
        } catch (Exception error) {
            Toast.makeText(activity, "Export failed: " + rootErrorMessage(error),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void setMcuConfigState(String badge, int color, String status) {
        if (mcuConfigBadge != null) mcuConfigBadge.setVisibility(View.GONE);
        if (mcuConfigStatus != null) Ui.set(mcuConfigStatus,
                status == null || status.trim().isEmpty()
                        ? "Operation did not complete." : status);
    }

    private static String mcuFamilyLabel(McuConfig.Family family) {
        if (family == McuConfig.Family.STANDARD) return "Standard MCU";
        if (family == McuConfig.Family.INTEGRATED) return "Integrated MCU";
        return "Unknown";
    }

    private static String formatMcuNumber(double value) {
        return Math.abs(value - Math.rint(value)) < 0.00001
                ? String.format(Locale.US, "%.0f", value)
                : String.format(Locale.US, "%.1f", value);
    }

    // -------------------------------------------------------------------------
    // Test Item Registration & Setup
    // -------------------------------------------------------------------------

    private void registerAllTestItems(LinearLayout container) {
        // --- Category: BMS (Pack & Battery Electronics) ---
        addTestItem(container, "BMS", R.drawable.ic_battery_sync,
                "Passive Cell Balancing Routine",
                "ROx05F8 (31 01 05 F8) - Requests BMS-managed passive balancing",
                "BMS 0x78E", "START ROUTINE",
                "10 03 → 27 01/02 → 3E 80 → 31 01 05 F8",
                "Requests the BMS balancing routine. The BMS decides which cell channels bleed "
                        + "and whether charging, voltage and temperature conditions permit it.",
                "Target ECU: BMS (CAN 0x78E → 0x7B1)\n"
                        + "1. ExtendedSession: [10 03] → [50 03]\n"
                        + "2. SecurityAccess:  [27 01] → [67 01 <seed>], [27 02 <key>] → [67 02]\n"
                        + "3. TesterPresent:   [3E 80]\n"
                        + "4. RoutineControl:  [31 01 05 F8] → [71 01 05 F8 00]\n"
                        + "Result 00: start accepted. Result 01: start unsuccessful.",
                true,
                (rpc, logger) -> runUdsWithBusGuard(rpc,
                        new int[]{0x003, SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId},
                        source -> {
                            byte[] response = UdsClient.startBmsPassiveBalancing(
                                    UdsClient.rpcSender(rpc), source, logger);
                            return "BMS accepted the balancing start request ("
                                    + Can.Frame.formatHex(response, response.length)
                                    + "). Active channels remain BMS-controlled.";
                        }));

        // Pre-charge FET, gate-driver and AFE reset actions are intentionally not exposed.

        addSingleEcuResetItem(container, "BMS", SeedKey.Ecu.BMS,
                "Full BMS controller hard reset. Do not run while charging.");

        addSingleEcuResetItem(container, "VCU", SeedKey.Ecu.VCU,
                "Full Vehicle Control Unit hard reset. Briefly interrupts cluster/relay control.");

        addVcuOutputTest(container, "AUX", 0,
                "Auxiliary Battery Charger Output",
                "IOx0423 - briefly enables the factory auxiliary-battery charger output",
                "PULSE 2s", new int[]{0x0423}, 2000,
                "Requests the VCU auxiliary-battery charger output for two seconds. A positive "
                        + "reply confirms that the VCU accepted the override; physical voltage "
                        + "or charging performance must be checked separately.",
                false, "");

        // --- Category: MCU (Motor & Inverter) ---
        addMcuAutoTuneTest(container, "Motor Auto-Tune Start",
                "ROx06F1 (31 01 06 F1) - starts the firmware-defined motor calibration",
                "START", 0x01, true,
                "The rear wheel may rotate. Secure the scooter on its centre stand with the "
                        + "rear wheel clear of the ground. The MCU is reset before the protected "
                        + "routine, matching the factory calibration sequence.");

        addMcuAutoTuneTest(container, "Motor Auto-Tune Stop",
                "ROx06F1 (31 02 06 F1) - requests the active calibration to stop",
                "STOP", 0x02, false,
                "Stops the firmware-defined motor auto-tune routine and verifies the MCU result byte.");

        addMcuAutoTuneTest(container, "Motor Auto-Tune Result",
                "ROx06F1 (31 03 06 F1) - reads state and attempt/success counters",
                "READ RESULT", 0x03, false,
                "Reads the MCU routine state, attempted count and successful count. It does not "
                        + "change the motor calibration.");

        addSingleEcuResetItem(container, "MCU", SeedKey.Ecu.MCU,
                "Full Motor Control Unit hard reset. Run only when stationary.");

        // --- Category: BUS (CAN, LIN & UART Transceivers) ---
        addVcuRoutineTest(container, "BUS", "Smart Module UART Communication",
                "ROxBF03 + ROxBF04 - runs factory transmission and reception routines",
                "RUN BOTH", new int[]{0xBF03, 0xBF04},
                "Runs both official VCU UART routines and requires a successful result from each. "
                        + "Support is controller-variant dependent.", false, "");

        addVcuRoutineTest(container, "BUS", "Handlebar LIN Communication",
                "ROxBF05 - runs the factory HBC LIN communication routine",
                "RUN CHECK", new int[]{0xBF05},
                "Runs the VCU's factory HBC LIN routine and reports the controller's result. "
                        + "It does not independently identify a wiring or switch failure.", false, "");

        addVcuRoutineTest(container, "BUS", "Head Unit CAN Communication",
                "ROxBF06 - runs the factory head-unit CAN communication routine",
                "RUN CHECK", new int[]{0xBF06},
                "Runs the VCU's factory head-unit CAN routine and reports the controller's result. "
                        + "Support is controller-variant dependent.", false, "");

        addVcuRoutineTest(container, "BUS", "Smart Module Self-Check",
                "ROxBF02 - runs the factory SOM self-check routine",
                "RUN CHECK", new int[]{0xBF02},
                "Runs the factory routine and displays only the VCU-reported result. The ODX does "
                        + "not define individual storage, thermal or watchdog sub-results.", false, "");

        addVcuRoutineTest(container, "MOTOR_BUS", "MCU Peripheral EOL Routine",
                "ROxBF01 - variant-dependent end-of-line peripheral routine",
                "RUN CHECK", new int[]{0xBF01},
                "Requests the official BF01 end-of-line routine. Some VCU firmware does not "
                        + "implement this routine, so unsupported NRCs are reported rather than "
                        + "presented as a failed component.", false, "");

        // --- Category: LOCKS ---
        addVcuOutputTest(container, "LOCKS", R.drawable.ic_ola_trunk_opened,
                "Trunk / Boot Latch Release", "IOx0402 - pulses the seat-lock 12 V output",
                "RELEASE", new int[]{0x0402}, 800,
                "Briefly requests the factory seat-lock output, then returns control to the VCU. "
                        + "The positive reply confirms command acceptance, not latch movement.",
                false, "");

        addVcuOutputTest(container, "LOCKS", 0,
                "Steering Lock 12V Supply", "IOx0400 - pulses the steering-lock supply output",
                "PULSE", new int[]{0x0400}, 800,
                "Requests the steering-lock 12 V supply output. This does not read lock position "
                        + "or motor current, so physical state must be checked separately.",
                true, "Centre the handlebar and keep hands clear of the steering mechanism. The "
                        + "output can move or energise the steering-lock assembly.");

        addVcuRoutineTest(container, "LOCKS", "Factory Lock / Unlock CAN Routine",
                "ROxBF07 - requests the controller-defined lock/unlock sequence",
                "RUN ROUTINE", new int[]{0xBF07},
                "Runs the factory BF07 routine and verifies its result byte. The resulting lock "
                        + "state is controller- and vehicle-state dependent.",
                true, "This routine can change the vehicle lock or immobilizer state. Keep the "
                        + "vehicle parked and ensure you can recover access before continuing.");

        addVcuOutputTest(container, "LOCKS", 0,
                "Security Alarm Supply", "IOx0401 - pulses the alarm 12 V output",
                "PULSE 1s", new int[]{0x0401}, 1000,
                "Requests the alarm supply for one second and verifies execute and return-control "
                        + "responses. Expect an audible output if fitted and functional.", false, "");

        // --- Category: LIGHTS ---
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_low_beam,
                "Front Low Beam", "IOx0406 - front low-beam output",
                "PULSE 3s", new int[]{0x0406}, 3000,
                "Pulses the low-beam output and verifies execute and return-control replies. "
                        + "Inspect the lamp physically for illumination.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_high_beam,
                "Front High Beam", "IOx0407 - front high-beam output",
                "PULSE 3s", new int[]{0x0407}, 3000,
                "Pulses the high-beam output and verifies execute and return-control replies. "
                        + "Inspect the lamp physically for illumination.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_halo_lamp,
                "Front DRL", "IOx0405 - daytime-running-light output",
                "PULSE 3s", new int[]{0x0405}, 3000,
                "Pulses the front DRL output and verifies execute and return-control replies.",
                false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_turn_left,
                "Left Turn Indicators", "IOx0409 - left indicator output",
                "PULSE 3s", new int[]{0x0409}, 3000,
                "Pulses the left indicator output and verifies execute and return-control replies.",
                false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_turn_right,
                "Right Turn Indicators", "IOx0408 - right indicator output",
                "PULSE 3s", new int[]{0x0408}, 3000,
                "Pulses the right indicator output and verifies execute and return-control replies.",
                false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_brake_alert,
                "Rear Brake Light", "IOx040A - rear brake-light output",
                "PULSE 3s", new int[]{0x040A}, 3000,
                "Pulses the rear brake-light output and verifies execute and return-control replies.",
                false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_light,
                "Rear Position Light", "IOx040B - rear position-light output",
                "PULSE 3s", new int[]{0x040B}, 3000,
                "Pulses the rear position-light output and verifies execute and return-control replies.",
                false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_boot_lamp,
                "Under-Seat Boot Lamp", "IOx040C - boot-lamp output",
                "PULSE 3s", new int[]{0x040C}, 3000,
                "Pulses the boot-lamp output and verifies execute and return-control replies.",
                false, "");

        // --- Category: AUDIO ---
        addVcuOutputTest(container, "AUDIO", R.drawable.ic_ola_horn,
                "Vehicle Horn", "IOx0410 - horn 12 V output",
                "PULSE", new int[]{0x0410}, 300,
                "Pulses the horn output for 300 ms and verifies execute and return-control replies.",
                false, "");
        addVcuOutputTest(container, "AUDIO", 0,
                "Speaker Supply", "IOx03FF - speaker supply output",
                "PULSE 2s", new int[]{0x03FF}, 2000,
                "Pulses the factory speaker-supply output. This confirms VCU command acceptance, "
                        + "not amplifier or speaker audio quality.", false, "");
        addVcuOutputTest(container, "AUDIO", R.drawable.ic_ola_horn,
                "Locator Horn and Indicators",
                "IOx0410 + IOx0408 + IOx0409 - horn with both indicator outputs",
                "TRIGGER", new int[]{0x0410, 0x0408, 0x0409}, 450,
                "Briefly requests the horn and both indicator outputs together. Unlike the old "
                        + "implementation, this uses the actual left and right indicator DIDs, not DRL.",
                false, "");

        // --- Category: SWITCHES ---
        addVcuOutputTest(container, "SWITCHES", 0,
                "Side-Stand Switch Supply", "IOx03F7 - side-stand switch supply output",
                "PULSE 1s", new int[]{0x03F7}, 1000,
                "Pulses the side-stand switch supply. It does not read the side-stand input or "
                        + "prove the sensor changed state.", false, "");
        addVcuOutputTest(container, "SWITCHES", 0,
                "Seat-Occupant Switch Supply", "IOx03F8 - seat-occupant switch supply output",
                "PULSE 1s", new int[]{0x03F8}, 1000,
                "Pulses the seat-occupant switch supply. It does not read or diagnose the sensor input.",
                false, "");
        addVcuOutputTest(container, "SWITCHES", 0,
                "Start / Stop Switch Supply", "IOx03F9 - SSB switch supply output",
                "PULSE 1s", new int[]{0x03F9}, 1000,
                "Pulses the SSB switch supply. It does not test button continuity or read button state.",
                false, "");
        addVcuOutputTest(container, "SWITCHES", 0,
                "Brake-Pad Wear Supplies", "IOx03FA + IOx03FB - right and left wear-sensor supplies",
                "RUN BOTH", new int[]{0x03FA, 0x03FB}, 1000,
                "Pulses both official right and left brake-pad-wear supply outputs. It does not "
                        + "interpret pad wear without the corresponding input reading.", false, "");
    }

    private void addVcuOutputTest(LinearLayout parent, String category, int iconResId,
                                  String title, String subtitle, String actionText,
                                  int[] dids, long holdMs, String explanation,
                                  boolean slideConfirmation, String safetyWarning) {
        int icon = iconResId == 0 ? defaultTestIcon(category, title) : iconResId;
        String didList = formatDidList(dids);
        String command = "10 03 → 27 01/02 → 3E 80 → 2F " + didList
                + " 03 01 → hold → 2F " + didList + " 00 → 10 01";
        String protocol = "Target ECU: VCU (CAN 0x786 → 0x7B0)\n"
                + "Extended Session and SecurityAccess Level 01 are verified first.\n"
                + "Override DID(s): " + didList + " with control parameter 03 and value 01.\n"
                + "ReturnControlToECU (00) is sent from a finally block and must receive 6F.\n"
                + "A positive response confirms command acceptance, not physical component health.";
        addTestItem(parent, category, icon, title, subtitle,
                "VCU 0x786 → 0x7B0", actionText, command, explanation, protocol,
                false, slideConfirmation, safetyWarning,
                (rpc, logger) -> runUdsWithBusGuard(rpc,
                        new int[]{0x003, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId},
                        source -> {
                            UdsClient.IoControlResult result = UdsClient.pulseIoControls(
                                    UdsClient.rpcSender(rpc), source, SeedKey.Ecu.VCU,
                                    SeedKey.Ecu.VCU, dids, 1, holdMs, logger);
                            return "VCU accepted " + result.executeResponses.length
                                    + " output override(s); return control confirmed for all.";
                        }));
    }

    private void addVcuRoutineTest(LinearLayout parent, String category,
                                   String title, String subtitle, String actionText,
                                   int[] routineIds, String explanation,
                                   boolean slideConfirmation, String safetyWarning) {
        String routineList = formatDidList(routineIds);
        String command = "10 03 → 27 01/02 → 3E 80 → 31 01 " + routineList;
        String protocol = "Target ECU: VCU (CAN 0x786 → 0x7B0)\n"
                + "RoutineControl Start for RID(s): " + routineList + "\n"
                + "Each response must echo 71 01 <RID> with result 00.\n"
                + "The VCU is returned to Default Session after each result.";
        addTestItem(parent, category, defaultTestIcon(category, title), title, subtitle,
                "VCU 0x786 → 0x7B0", actionText, command, explanation, protocol,
                false, slideConfirmation, safetyWarning,
                (rpc, logger) -> runUdsWithBusGuard(rpc,
                        new int[]{0x003, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId},
                        source -> {
                            StringBuilder accepted = new StringBuilder();
                            for (int routineId : routineIds) {
                                byte[] response = UdsClient.routineControl(
                                        UdsClient.rpcSender(rpc), source, SeedKey.Ecu.VCU,
                                        SeedKey.Ecu.VCU, 0x01, routineId, true, logger);
                                if (accepted.length() > 0) accepted.append("; ");
                                accepted.append(String.format(Locale.US, "%04X: %s", routineId,
                                        Can.Frame.formatHex(response, response.length)));
                            }
                            return "VCU routine result(s) accepted: " + accepted;
                        }));
    }

    private void addMcuAutoTuneTest(LinearLayout parent, String title, String subtitle,
                                    String actionText, int subFunction,
                                    boolean slideConfirmation, String explanation) {
        String command = subFunction == 1
                ? "11 01 → wait → 10 03 → 27 01/02 → 31 01 06 F1"
                : String.format(Locale.US,
                "10 03 → 27 01/02 → 31 %02X 06 F1", subFunction);
        String protocol = "Target ECU: MCU (CAN 0x7A6 → 0x7B4)\n"
                + "Firmware-verified routine identifier: 0x06F1.\n"
                + "Start: 31 01 06 F1; Stop: 31 02 06 F1; Result: 31 03 06 F1.\n"
                + "Start and stop require result 00. Result returns state plus attempt/success counts.";
        addTestItem(parent, "MCU", defaultTestIcon("MCU", title), title, subtitle,
                "MCU 0x7A6 → 0x7B4", actionText, command, explanation, protocol,
                false, slideConfirmation, explanation,
                (rpc, logger) -> runUdsWithBusGuard(rpc,
                        new int[]{0x003, SeedKey.Ecu.MCU.txId, SeedKey.Ecu.MCU.rxId},
                        source -> {
                            SeedKey.Ecu keyAlgorithm = resetKeyAlgorithm(SeedKey.Ecu.MCU);
                            if (subFunction == 1) {
                                UdsClient.hardReset(UdsClient.rpcSender(rpc), source,
                                        SeedKey.Ecu.MCU, keyAlgorithm, logger);
                                Thread.sleep(1100);
                            }
                            byte[] response = UdsClient.routineControl(
                                    UdsClient.rpcSender(rpc), source, SeedKey.Ecu.MCU,
                                    keyAlgorithm, subFunction, 0x06F1,
                                    subFunction != 1, logger);
                            if (subFunction == 3) {
                                if (response.length < 7) {
                                    throw new UdsClient.UdsException(
                                            "Auto-tune result did not include state and both counters: "
                                                    + Can.Frame.formatHex(response, response.length));
                                }
                                int state = response[4] & 0xFF;
                                int attempted = response[5] & 0xFF;
                                int successful = response[6] & 0xFF;
                                String stateText = state == 0 ? "Not active"
                                        : state == 1 ? "Pending"
                                        : state == 2 ? "In progress"
                                        : state == 3 ? "Done"
                                        : String.format(Locale.US, "Unknown 0x%02X", state);
                                return "Auto-tune state: " + stateText + " · attempted "
                                        + attempted + " · successful " + successful;
                            }
                            if (subFunction == 1 && response.length >= 6) {
                                return "MCU accepted auto-tune start · count "
                                        + (response[5] & 0xFF)
                                        + ". Use Read Result to verify completion.";
                            }
                            return "MCU accepted auto-tune "
                                    + (subFunction == 1 ? "start" : "stop") + " ("
                                    + Can.Frame.formatHex(response, response.length) + ").";
                        }));
    }

    private static String formatDidList(int[] values) {
        StringBuilder out = new StringBuilder();
        for (int value : values) {
            if (out.length() > 0) out.append(", ");
            out.append(String.format(Locale.US, "%04X", value));
        }
        return out.toString();
    }

    private void addSingleEcuResetItem(LinearLayout parent, String category, SeedKey.Ecu ecu, String safetyNote) {
        String tx = String.format(Locale.US, "%03X", ecu.txId);
        String rx = String.format(Locale.US, "%03X", ecu.rxId);
        addTestItem(parent, category, R.drawable.ic_restart_alt, ecu.name() + " Hard Reset",
                "ECUReset 11 01 (10 03 → 27 01/02 → 11 01) - " + ecu.name() + " controller hard reset",
                ecu.name() + " 0x" + tx + " → 0x" + rx, "RESET",
                tx + "#0210030000000000 → " + tx + "#0227010000000000 → " + tx + "#2702<key> → " + tx + "#0211010000000000",
                "Unlocks " + ecu.name() + " Extended Session (10 03) + SecurityAccess Level 01 (27 01/02) and sends UDS ECUReset HardReset (11 01) expecting 51 01 on 0x" + rx + ". " + safetyNote,
                "Target ECU: " + ecu.name() + " (CAN 0x" + tx + " → 0x" + rx + ")\n"
                        + "1. ExtendedSession: [02 10 03 00 00 00 00 00] → [50 03]\n"
                        + "2. SecurityAccess:  [02 27 01] → [67 01 <seed>], [27 02 <key>] → [67 02]\n"
                        + "3. ECUReset:        [02 11 01 00 00 00 00 00] → [51 01]",
                (rpc, logger) -> runUdsWithBusGuard(rpc,
                        new int[]{0x003, ecu.txId, ecu.rxId},
                        source -> {
                            SeedKey.Ecu keyAlgorithmEcu = resetKeyAlgorithm(ecu);
                            byte[] resp = UdsClient.hardReset(UdsClient.rpcSender(rpc), source,
                                    ecu, keyAlgorithmEcu, logger);
                            return "ECU accepted reset (" + Can.Frame.formatHex(resp, resp.length)
                                    + "). Reboot completion is not independently verified.";
                        }));
    }

    private SeedKey.Ecu resetKeyAlgorithm(SeedKey.Ecu targetEcu) {
        if (targetEcu != SeedKey.Ecu.MCU) return targetEcu;
        VehicleInfo info = activity instanceof MainActivity
                ? ((MainActivity) activity).vehicleInfo() : null;
        String generation = info != null && info.vinIdentity != null
                ? info.vinIdentity.generation : info == null ? "" : info.generation;
        String normalized = generation == null ? ""
                : generation.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (normalized.contains("GEN3")) return SeedKey.Ecu.VCU;
        if (normalized.contains("GEN1") || normalized.contains("GEN2")) return SeedKey.Ecu.MCU;
        throw new IllegalStateException("Vehicle generation is unknown. Wait for VIN/vehicle "
                + "details before resetting the MCU; SOLA will not guess a security key table.");
    }

    @FunctionalInterface
    private interface GuardedUdsWork<T> {
        T run(UdsClient.FrameSource source) throws Exception;
    }

    private <T> T runUdsWithBusGuard(Rpc rpc, int[] canIds, GuardedUdsWork<T> work) throws Exception {
        UdsClient.FrameSource source = bus != null && bus.isStreaming()
                ? bus.frameSource()
                : UdsClient.rpcStreamSource(rpc);
        if (bus != null) bus.pauseDiagnosticAndWait();
        try {
            rpc.initCan(canIds);
            return work.run(source);
        } finally {
            if (bus != null) bus.setUdsPaused(false);
        }
    }

    private void addTestItem(LinearLayout parent, String category, String title, String subtitle,
                             String ecu, String actionText, String canCommand,
                             String explanation, String protocolDetails) {
        addTestItem(parent, category, defaultTestIcon(category, title), title, subtitle, ecu, actionText,
                canCommand, explanation, protocolDetails, null);
    }

    private void addTestItem(LinearLayout parent, String category, int iconResId, String title, String subtitle,
                             String ecu, String actionText, String canCommand,
                             String explanation, String protocolDetails) {
        addTestItem(parent, category, iconResId, title, subtitle, ecu, actionText,
                canCommand, explanation, protocolDetails, null);
    }

    private static int defaultTestIcon(String category, String title) {
        if ("BMS".equals(category)) {
            if (title.contains("Balancing")) return R.drawable.ic_battery_sync;
            if (title.contains("Pre-Charge")) return R.drawable.ic_electrical_services;
            if (title.contains("Gate Driver")) return R.drawable.ic_bms_gate_driver;
            if (title.contains("AFE")) return R.drawable.ic_analog_afe;
            return R.drawable.ic_restart_alt;
        }
        if ("AUX".equals(category)) return R.drawable.ic_sola_aux;
        if ("MCU".equals(category)) {
            if (title.contains("FOC")) return R.drawable.ic_foc_tune;
            if (title.contains("Counter")) return R.drawable.ic_tune_counter;
            return R.drawable.ic_motor_test;
        }
        if ("MOTOR_BUS".equals(category)) return R.drawable.ic_motor_test;
        if ("BUS".equals(category)) {
            if (title.contains("Handlebar")) return R.drawable.ic_handlebar_switch;
            if (title.contains("Smart Module")) return R.drawable.ic_som;
            if (title.contains("Head Unit")) return R.drawable.ic_head_unit_test;
            if (title.contains("Self-Check")) return R.drawable.ic_health_safety;
            return R.drawable.ic_terminal;
        }
        if ("LOCKS".equals(category)) {
            if (title.contains("Steering")) return R.drawable.ic_lock;
            if (title.contains("Lock / Unlock")) return R.drawable.ic_unlock;
            if (title.contains("Alarm")) return R.drawable.ic_security_alarm;
            return R.drawable.ic_warning;
        }
        if ("AUDIO".equals(category)) return R.drawable.ic_ola_horn;
        if ("SWITCHES".equals(category)) {
            if (title.contains("Side Stand") || title.contains("Side-Stand")) {
                return R.drawable.ic_ola_side_stand;
            }
            if (title.contains("Seat")) return R.drawable.ic_ola_trunk_closed;
            if (title.contains("Start / Stop")) return R.drawable.ic_ola_power;
            return R.drawable.ic_brake_alert;
        }
        return R.drawable.ic_testing;
    }

    private void addTestItem(LinearLayout parent, String category, int iconResId, String title, String subtitle,
                             String ecu, String actionText, String canCommand,
                             String explanation, String protocolDetails, UdsAction udsAction) {
        addTestItem(parent, category, iconResId, title, subtitle, ecu, actionText, canCommand,
                explanation, protocolDetails, false, udsAction);
    }

    private void addTestItem(LinearLayout parent, String category, int iconResId, String title, String subtitle,
                             String ecu, String actionText, String canCommand,
                             String explanation, String protocolDetails,
                             boolean allowWhileCharging, UdsAction udsAction) {
        addTestItem(parent, category, iconResId, title, subtitle, ecu, actionText, canCommand,
                explanation, protocolDetails, allowWhileCharging, false, "", udsAction);
    }

    private void addTestItem(LinearLayout parent, String category, int iconResId, String title, String subtitle,
                             String ecu, String actionText, String canCommand,
                             String explanation, String protocolDetails,
                             boolean allowWhileCharging, boolean slideConfirmation,
                             String safetyWarning, UdsAction udsAction) {
        LinearLayout card = Ui.card(activity);
        LinearLayout topRow = Ui.row(activity);
        if (iconResId != 0) topRow.addView(Ui.sectionIcon(activity, iconResId, Ui.SURFACE_HIGH));

        LinearLayout textCol = Ui.column(activity);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = Ui.text(activity, title, 15, Ui.TEXT);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textCol.addView(tvTitle);
        topRow.addView(textCol);

        TextView badgeStatus = createStatusPill(activity, "IDLE", Ui.DIM);
        badgeStatus.setSingleLine(true);
        badgeStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.leftMargin = Ui.dp(activity, 8);
        topRow.addView(badgeStatus, bp);

        ImageView chevron = new ImageView(activity);
        chevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
        chevron.setColorFilter(Ui.MUTED);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20));
        cp.leftMargin = Ui.dp(activity, 6);
        topRow.addView(chevron, cp);

        card.addView(topRow);

        LinearLayout actionRow = Ui.row(activity);
        actionRow.setPadding(0, Ui.dp(activity, 12), 0, 0);
        Button btnAction = Ui.button(activity, actionText, null);
        btnAction.setTextColor(Ui.PRIMARY);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 44));
        actionRow.addView(btnAction, actionLp);
        card.addView(actionRow);

        // Expandable details: plain-language purpose first, protocol evidence second.
        LinearLayout detailsContainer = Ui.column(activity);
        detailsContainer.setVisibility(View.GONE);
        detailsContainer.setPadding(0, Ui.dp(activity, 12), 0, 0);

        TextView purposeLabel = Ui.text(activity, "What This Does", 11.5f, Ui.MUTED);
        purposeLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        purposeLabel.setLetterSpacing(0f);
        detailsContainer.addView(purposeLabel);

        TextView tvExp = Ui.text(activity, explanation, 12.5f, Ui.MUTED);
        tvExp.setLineSpacing(0, 1.25f);
        tvExp.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 10));
        detailsContainer.addView(tvExp);

        // Technical Spec Box (Uniform terminal-grade monospace formatting)
        LinearLayout specBox = Ui.column(activity);
        specBox.setBackground(Ui.round(activity, Ui.isDarkTheme() ? Ui.BG : Ui.SURFACE_HIGH, 12,
                Ui.isDarkTheme() ? Ui.LINE : 0));
        specBox.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));

        TextView tvEcuBadge = Ui.text(activity, "UDS Transaction", 11f, Ui.MUTED);
        tvEcuBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvEcuBadge.setLetterSpacing(0f);
        specBox.addView(tvEcuBadge);

        String rawRoute = Ui.protocolRoute(canCommand).replace(" -> ", " → ");
        String[] steps = rawRoute.split("\\s*→\\s*");
        StepFlowLayout flow = new StepFlowLayout(activity, Ui.dp(activity, 5), Ui.dp(activity, 6));
        LinearLayout.LayoutParams flowLp = new LinearLayout.LayoutParams(-1, -2);
        flowLp.topMargin = Ui.dp(activity, 7);
        for (int s = 0; s < steps.length; s++) {
            String token = steps[s].trim();
            if (token.isEmpty()) continue;
            if (s > 0) {
                ImageView arrow = new ImageView(activity);
                arrow.setImageResource(R.drawable.ic_step_chevron);
                arrow.setColorFilter(Ui.DIM);
                arrow.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                flow.addView(arrow, new ViewGroup.LayoutParams(Ui.dp(activity, 12), Ui.dp(activity, 12)));
            }
            TextView tvStep = Ui.text(activity, token.replace(' ', '\u00A0'), 11.5f, Ui.PRIMARY);
            tvStep.setTypeface(Typeface.MONOSPACE);
            tvStep.setFontFeatureSettings("tnum");
            tvStep.setIncludeFontPadding(false);
            tvStep.setGravity(Gravity.CENTER_VERTICAL);
            tvStep.setSingleLine(true);
            flow.addView(tvStep, new ViewGroup.LayoutParams(-2, -2));
        }
        specBox.addView(flow, flowLp);

        detailsContainer.addView(specBox);

        TextView tvInlineConsole = Ui.terminalBox(activity, "", 0);
        android.widget.ScrollView inlineScroll = Ui.terminalViewport(activity, tvInlineConsole, 240);
        inlineScroll.setVisibility(View.GONE);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        icLp.topMargin = Ui.dp(activity, 10);
        detailsContainer.addView(inlineScroll, icLp);

        card.addView(detailsContainer);

        TestItemView item = new TestItemView(category, card, badgeStatus, detailsContainer, chevron,
                tvInlineConsole, inlineScroll, btnAction, title, actionText, canCommand, allowWhileCharging,
                slideConfirmation, safetyWarning, udsAction);

        // Click on topRow or card background toggles expandable details
        topRow.setOnClickListener(v -> toggleCardExpansion(item));

        // Click on button triggers test execution and auto-expands card to show live output
        btnAction.setOnClickListener(v -> {
            if (detailsContainer.getVisibility() != View.VISIBLE) {
                expandCard(item);
            }
            reviewTest(item, ecu, explanation);
        });

        parent.addView(card);
        testItemViews.add(item);
    }

    private void toggleCardExpansion(TestItemView item) {
        Ui.haptic(item.card);
        boolean expand = item.detailsContainer.getVisibility() != View.VISIBLE;
        if (expand) {
            expandCard(item);
        } else {
            collapseCard(item);
        }
    }

    private void expandCard(TestItemView item) {
        item.detailsContainer.setVisibility(View.VISIBLE);
        item.chevron.animate().rotation(180f).setDuration(180).start();
    }

    private void collapseCard(TestItemView item) {
        item.detailsContainer.setVisibility(View.GONE);
        item.chevron.animate().rotation(0f).setDuration(180).start();
    }

    private void reviewTest(TestItemView item, String ecu, String explanation) {
        if (testActionRunning || autoTestRunning) {
            logInline(item, "Another vehicle test is already running.");
            return;
        }
        Rpc target = conn.rpc();
        String blocker = testBlocker(target, item.allowWhileCharging);
        if (!blocker.isEmpty()) {
            logInline(item, blocker);
            return;
        }
        String posLabel = item.ecuReset ? "Continue"
                : "RESET".equals(item.actionText) ? "Run reset" : "Run test";
        boolean isDestructive = item.ecuReset || "RESET".equals(item.actionText);
        Ui.confirmDialog(activity, item.title,
                Ui.protocolRoute(ecu) + "\n\n" + explanation,
                "Cancel", posLabel, isDestructive, () -> {
                    if (item.ecuReset) {
                        showResetSlider(item, target, ecu);
                    } else if (item.slideConfirmation) {
                        showTestSlider(item, target, ecu);
                    } else {
                        executeTest(item, target);
                    }
                });
    }

    private void showResetSlider(TestItemView item, Rpc target, String ecu) {
        String blocker = testBlocker(target, item.allowWhileCharging);
        if (!blocker.isEmpty()) {
            logInline(item, blocker);
            return;
        }
        if ("MCU Hard Reset".equals(item.title)) {
            try {
                resetKeyAlgorithm(SeedKey.Ecu.MCU);
            } catch (IllegalStateException e) {
                logInline(item, e.getMessage());
                return;
            }
        }
        String warning = "The scooter must remain parked with the charger disconnected. The "
                + "controller may briefly stop reporting data. An accepted UDS reply confirms "
                + "the reset request, not completion of the reboot.";
        showConfirmationSlider(item.title, Ui.protocolRoute(ecu), warning,
                "Slide to reset " + item.category, "Release to send one reset command",
                Ui.ERROR, target,
                () -> executeTest(item, target),
                message -> logInline(item, message));
    }

    private void showTestSlider(TestItemView item, Rpc target, String ecu) {
        String blocker = testBlocker(target, item.allowWhileCharging);
        if (!blocker.isEmpty()) {
            logInline(item, blocker);
            return;
        }
        String warning = item.safetyWarning == null || item.safetyWarning.trim().isEmpty()
                ? "This operation can actuate vehicle hardware. Keep the scooter parked and "
                + "clear of people and obstacles."
                : item.safetyWarning;
        showConfirmationSlider(item.title, Ui.protocolRoute(ecu), warning,
                "Slide to run " + item.actionText.toLowerCase(Locale.ROOT),
                "Release to send the verified command", Ui.WARNING, target,
                () -> executeTest(item, target),
                message -> logInline(item, message));
    }

    private void showConfirmationSlider(String title, String targetLabel, String warningText,
                                        String instructionText, String readyText, int accent,
                                        Rpc target, Runnable approved, Consumer<String> blocked) {
        LinearLayout content = Ui.column(activity);
        int horizontal = Ui.dp(activity, 20);
        int padH = Ui.dp(activity, 22);
        content.setPadding(padH, Ui.dp(activity, 22), padH, Ui.dp(activity, 20));
        content.setBackground(Ui.round(activity, Ui.SURFACE, 20, Ui.isDarkTheme() ? Ui.LINE : 0));

        TextView tvTitle = Ui.text(activity, title, 18f, Ui.TEXT);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setPadding(0, 0, 0, Ui.dp(activity, 10));
        content.addView(tvTitle);

        LinearLayout targetRow = Ui.row(activity);
        TextView targetPill = Ui.protocolBadge(activity, targetLabel, accent);
        targetRow.addView(targetPill);
        TextView oneAction = Ui.note(activity, "One command only");
        oneAction.setGravity(Gravity.END);
        targetRow.addView(oneAction,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(targetRow);

        LinearLayout conditions = Ui.column(activity);
        conditions.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10),
                Ui.dp(activity, 12), Ui.dp(activity, 10));
        conditions.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        LinearLayout.LayoutParams conditionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        conditionsLp.topMargin = Ui.dp(activity, 12);
        conditions.setLayoutParams(conditionsLp);
        addConfirmationCondition(conditions, "Vehicle", "Stationary");
        addConfirmationCondition(conditions, "Charger", "Disconnected");
        addConfirmationCondition(conditions, "Target", "Connection unchanged");
        content.addView(conditions);

        TextView warning = Ui.text(activity, warningText, 12.5f, Ui.MUTED);
        warning.setLineSpacing(0, 1.25f);
        warning.setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 14));
        content.addView(warning);

        android.widget.FrameLayout pillTrack = new android.widget.FrameLayout(activity);
        pillTrack.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 20, 0));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 48));
        trackLp.bottomMargin = Ui.dp(activity, 12);

        TextView hint = Ui.text(activity, instructionText, 12.5f, Ui.MUTED);
        hint.setTypeface(Typeface.DEFAULT_BOLD);
        hint.setGravity(Gravity.CENTER);
        pillTrack.addView(hint, new android.widget.FrameLayout.LayoutParams(-1, -1));

        SeekBar slider = new SeekBar(activity);
        slider.setMax(100);
        slider.setProgress(0);
        slider.setSplitTrack(false);
        slider.setPadding(Ui.dp(activity, 24), 0, Ui.dp(activity, 24), 0);
        slider.setProgressDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        android.graphics.drawable.GradientDrawable knob = new android.graphics.drawable.GradientDrawable();
        knob.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        knob.setSize(Ui.dp(activity, 40), Ui.dp(activity, 40));
        knob.setColor(accent);
        slider.setThumb(knob);
        pillTrack.addView(slider, new android.widget.FrameLayout.LayoutParams(-1, -1));
        content.addView(pillTrack, trackLp);

        AlertDialog dialog = Ui.dialog(activity)
                .setView(content)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        Button cancelBtn = Ui.button(activity, "Cancel", v -> dialog.dismiss());
        content.addView(cancelBtn, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));

        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dispatched;
            private boolean thresholdHaptic;

            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                boolean armed = progress >= 95;
                hint.setText(armed ? readyText : instructionText);
                hint.setTextColor(armed ? accent : Ui.MUTED);
                if (armed && !thresholdHaptic) {
                    Ui.confirm(seekBar);
                    thresholdHaptic = true;
                } else if (!armed) {
                    thresholdHaptic = false;
                }
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (dispatched) return;
                if (seekBar.getProgress() < 95) {
                    ObjectAnimator.ofInt(seekBar, "progress", seekBar.getProgress(), 0)
                            .setDuration(180).start();
                    return;
                }
                String changedBlocker = testBlocker(target);
                if (!changedBlocker.isEmpty() || testActionRunning || autoTestRunning
                        || conn.rpc() != target) {
                    String message = changedBlocker.isEmpty()
                            ? "Another vehicle operation is running or the connection changed."
                            : changedBlocker;
                    blocked.accept(message);
                    dialog.dismiss();
                    return;
                }
                dispatched = true;
                seekBar.setEnabled(false);
                dialog.dismiss();
                approved.run();
            }
        });
        dialog.show();
    }

    private void addConfirmationCondition(LinearLayout parent, String label, String value) {
        LinearLayout row = Ui.row(activity);
        TextView left = Ui.note(activity, label);
        TextView right = Ui.text(activity, value, 12, Ui.TEXT);
        right.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        right.setGravity(Gravity.END);
        row.addView(left, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(right, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
    }

    private void executeTest(TestItemView item, Rpc target) {
        if (testActionRunning || autoTestRunning) return;
        String blocker = testBlocker(target, item.allowWhileCharging);
        if (!blocker.isEmpty()) {
            logInline(item, blocker);
            return;
        }
        testActionRunning = true;
        updateActionButtons(true);
        item.statusBadge.setVisibility(View.VISIBLE);
        Ui.pill(item.statusBadge, "RUNNING", Ui.WARNING);
        item.inlineLines.clear();
        logInline(item, "Starting " + item.title + "…");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            requireStationary(target, item.allowWhileCharging);
            if (item.udsAction == null) {
                throw new IllegalStateException("This test has no verified UDS transaction.");
            }
            return item.udsAction.run(rpc, msg -> ui.post(() -> {
                logInline(item, msg);
                logConsole(item.title + " - " + msg);
            }));
        }, (value, error) -> {
            if (error != null) {
                Ui.pill(item.statusBadge, "FAILED", Ui.ERROR);
            } else {
                Ui.pill(item.statusBadge, "ACCEPTED", Ui.PRIMARY);
            }
            String result;
            if (error != null) {
                result = error.getMessage();
            } else {
                result = (value == null || value.trim().isEmpty()) ? "Confirmed" : value.trim();
            }
            logInline(item, result);
            logConsole(item.title + " - " + result);
            testActionRunning = false;
            updateActionButtons(testBlocker(conn.rpc()).isEmpty());
        });
    }

    private static String cleanLogTag(String line) {
        if (line == null) return "";
        String s = line.trim();
        for (String prefix : new String[]{"[UDS] ", "[AUDIT] ", "[BMS] "}) {
            if (s.startsWith(prefix)) s = s.substring(prefix.length()).trim();
        }
        return s.replace("...", "…");
    }

    private void logInline(TestItemView item, String message) {
        if (message == null || message.trim().isEmpty()) return;
        item.inlineScroll.setVisibility(View.VISIBLE);
        String entry = timeFmt.format(new Date()) + "  " + cleanLogTag(message);
        item.inlineLines.add(entry);
        while (item.inlineLines.size() > 80) item.inlineLines.remove(0);
        item.tvInlineConsole.setTextColor(Ui.TEXT);
        item.tvInlineConsole.setText(Ui.formatLogText(String.join("\n", item.inlineLines)));
        item.inlineScroll.post(() -> item.inlineScroll.fullScroll(View.FOCUS_DOWN));
    }

    private final List<String> consoleLogLines = new ArrayList<>();

    private void logConsole(String line) {
        if (line == null || line.trim().isEmpty()) return;
        String entry = timeFmt.format(new Date()) + "  " + cleanLogTag(line);
        consoleLogLines.add(entry);
        while (consoleLogLines.size() > 160) consoleLogLines.remove(0);
        tvConsoleLog.setTextColor(Ui.TEXT);
        tvConsoleLog.setText(Ui.formatLogText(String.join("\n", consoleLogLines)));
        if (consoleScroll != null) {
            consoleScroll.post(() -> consoleScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    // -------------------------------------------------------------------------
    // Automated Self-Test Wizard
    // -------------------------------------------------------------------------

    private void confirmSequence() {
        Rpc target = conn.rpc();
        if (testActionRunning || autoTestRunning || !testBlocker(target).isEmpty()) return;
        Ui.confirmDialog(activity, "Run Automated Checks?",
                "This verifies diagnostic replies from the VCU, BMS and MCU, runs the "
                        + "factory smart-module routine, and briefly pulses the front running lamp. "
                        + "It is a communication and function check, not a complete vehicle-health verdict.",
                "Cancel", "Run Checks", false, () -> runAutomatedSelfTest(target));
    }

    private void runAutomatedSelfTest(Rpc target) {
        if (autoTestRunning || testActionRunning) return;
        if (!testBlocker(target).isEmpty()) return;

        autoTestRunning = true;
        testActionRunning = true;
        updateActionButtons(true);
        btnAutoTest.setText("Testing…");
        btnAutoTest.setTextColor(Ui.WARNING);
        logConsole("=== STARTING 6-STEP COMMUNICATION AND FUNCTION CHECK ===");

        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            requireStationary(target);
            ui.post(() -> logConsole("[1/6] Reading Smart Module identity…"));
            String som = rpc.getprop("ro.serialno", 4000);
            ui.post(() -> logConsole("  Smart Module serial: "
                    + (som == null || som.trim().isEmpty() ? "Unavailable" : "Received")));

            return runUdsWithBusGuard(rpc, new int[]{
                    0x003,
                    SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId,
                    SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                    SeedKey.Ecu.MCU.txId, SeedKey.Ecu.MCU.rxId}, source -> {
                Consumer<String> logger = message -> ui.post(() -> logConsole(message));

                ui.post(() -> logConsole("[2/6] Verifying VCU diagnostic reply…"));
                UdsClient.probeEcu(UdsClient.rpcSender(rpc), source,
                        SeedKey.Ecu.VCU, logger);

                ui.post(() -> logConsole("[3/6] Verifying BMS diagnostic reply…"));
                UdsClient.probeEcu(UdsClient.rpcSender(rpc), source,
                        SeedKey.Ecu.BMS, logger);

                ui.post(() -> logConsole("[4/6] Verifying MCU diagnostic reply…"));
                UdsClient.probeEcu(UdsClient.rpcSender(rpc), source,
                        SeedKey.Ecu.MCU, logger);

                ui.post(() -> logConsole("[5/6] Running VCU smart-module routine BF02…"));
                UdsClient.routineControl(UdsClient.rpcSender(rpc), source,
                        SeedKey.Ecu.VCU, SeedKey.Ecu.VCU,
                        0x01, 0xBF02, true, logger);

                ui.post(() -> logConsole("[6/6] Pulsing front running lamp with cleanup…"));
                UdsClient.pulseIoControl(UdsClient.rpcSender(rpc), source,
                        SeedKey.Ecu.VCU, SeedKey.Ecu.VCU,
                        0x0405, 1, 400, logger);
                return "All ECU replies and the lamp return-control response were verified.";
            });
        }, (result, error) -> {
            if (error == null) {
                logConsole(result);
                btnAutoTest.setTextColor(Ui.PRIMARY);
            } else {
                logConsole("AUTOMATED CHECK STOPPED: " + error.getMessage());
                btnAutoTest.setTextColor(Ui.ERROR);
            }
            btnAutoTest.setText("Review Automated Test");
            autoTestRunning = false;
            testActionRunning = false;
            updateActionButtons(testBlocker(conn.rpc()).isEmpty());
        });
    }

    // -------------------------------------------------------------------------
    // UI Helpers
    // -------------------------------------------------------------------------

    private TextView createStatusPill(Activity a, String text, int color) {
        TextView v = new TextView(a);
        v.setText(text);
        v.setTextSize(11);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        v.setTextColor(color);
        v.setBackground(Ui.round(a, Ui.SURFACE_HIGH, 10, 0));
        v.setPadding(Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 6));
        return v;
    }

    @FunctionalInterface
    private interface UdsAction {
        String run(Rpc rpc, Consumer<String> logger) throws Exception;
    }

    private static class TestItemView {
        final String category;
        final LinearLayout card;
        final TextView statusBadge;
        final LinearLayout detailsContainer;
        final ImageView chevron;
        final TextView tvInlineConsole;
        final android.widget.ScrollView inlineScroll;
        final List<String> inlineLines = new ArrayList<>();
        final Button actionButton;
        final String title;
        final String actionText;
        final String canCommand;
        final UdsAction udsAction;
        final boolean allowWhileCharging;
        final boolean slideConfirmation;
        final String safetyWarning;
        final boolean ecuReset;

        TestItemView(String category, LinearLayout card, TextView statusBadge,
                     LinearLayout detailsContainer, ImageView chevron,
                     TextView tvInlineConsole, android.widget.ScrollView inlineScroll,
                     Button actionButton, String title, String actionText,
                     String canCommand, boolean allowWhileCharging, boolean slideConfirmation,
                     String safetyWarning, UdsAction udsAction) {
            this.category = category;
            this.card = card;
            this.statusBadge = statusBadge;
            this.detailsContainer = detailsContainer;
            this.chevron = chevron;
            this.tvInlineConsole = tvInlineConsole;
            this.inlineScroll = inlineScroll;
            this.actionButton = actionButton;
            this.title = title;
            this.actionText = actionText;
            this.canCommand = canCommand;
            this.allowWhileCharging = allowWhileCharging;
            this.slideConfirmation = slideConfirmation;
            this.safetyWarning = safetyWarning;
            this.udsAction = udsAction;
            this.ecuReset = udsAction != null && "RESET".equals(actionText);
        }
    }
}
