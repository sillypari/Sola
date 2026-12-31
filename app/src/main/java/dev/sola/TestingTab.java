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
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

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
import java.util.TimeZone;
import java.util.function.Consumer;
import java.util.function.Supplier;

import dev.sola.core.Can;
import dev.sola.core.Live;
import dev.sola.core.Rpc;
import dev.sola.core.SeedKey;
import dev.sola.core.UdsClient;
import dev.sola.core.VehicleInfo;
import dev.sola.core.VinDecoder;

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

    static final int SAVE_EXTENSION_REQUEST = 4318;

    private final Activity activity;
    private final Conn conn;
    private final Bus bus;
    private final PanelDeck deck;
    final Handler ui = new Handler(Looper.getMainLooper());
    final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

    // Safety Interlock Banner
    private final LinearLayout safetyBanner;
    private final TextView safetyConnection;
    private final TextView safetySpeed;
    private final TextView safetyCharger;
    private final TextView ecuResetNotice;

    // Test Cards Registry
    private final List<TestItemView> testItemViews = new ArrayList<>();

    // Master Diagnostic Console Output (Bottom of tab)
    private TextView tvConsoleLog;
    private android.widget.ScrollView consoleScroll;
    private Button btnAutoTest;
    private TextView tvHeroSafetyStatus;
    private boolean autoTestRunning = false;
    private boolean testActionRunning = false;
    private final PanelExtension extension;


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
        ecuResetNotice = Ui.note(activity, "Waiting for live vehicle data.");
        ecuResetPage.add(ecuResetNotice);
        ecuResetPage.add(Ui.heading(activity, "Select Controller"));
        for (String controller : new String[]{"BMS", "MCU", "VCU"}) {
            for (TestItemView item : testItemViews) {
                if (item.ecuReset && item.title.startsWith(controller + " ")) {
                    ecuResetPage.add(item.card);
                }
            }
        }
        deck.home.group("ECU Reset").link(R.drawable.ic_ecu_reset, "Hard Reset",
                "", () -> {
                    updateActionButtons(testBlocker(conn.rpc()).isEmpty());
                    deck.open(ecuResetPage);
                });

        extension = loadExtension(deck);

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

    private PanelExtension loadExtension(PanelDeck deck) {
        try {
            Class<?> ext = Class.forName("dev.sola.EcuConfigPanels");
            return (PanelExtension) ext.getDeclaredConstructor(
                    TestingTab.class, Activity.class, Conn.class, Bus.class, PanelDeck.class)
                    .newInstance(this, activity, conn, bus, deck);
        } catch (ClassNotFoundException ignored) {
            return null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to load testing panel extension", e);
        }
    }

    void extensionSaveResult(boolean confirmed, Uri destination) {
        if (extension != null) {
            extension.onSaveResult(confirmed, destination);
        }
    }

    boolean isActionRunning() {
        return testActionRunning || autoTestRunning;
    }

    void setTestActionRunning(boolean running) {
        testActionRunning = running;
    }

    interface PanelExtension {
        void onShow();
        void onTick(Live.Snapshot snapshot);
        void updateButtons(boolean enabled);
        void onSaveResult(boolean confirmed, Uri destination);
    }

    @Override
    public void onShow() {
        if (bus != null) {
            bus.attach(this);
        }
        if (extension != null) {
            extension.onShow();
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
        if (extension != null) {
            extension.onTick(snapshot);
        }
        String blocker = testBlocker(conn.rpc());
        updateReadinessStrip(snapshot);
        deck.setDetailNotice("");
        Ui.set(tvHeroSafetyStatus, blocker.isEmpty()
                ? "Stationary with charger disconnected" : blocker);
        updateActionButtons(blocker.isEmpty());
    }

    private TextView readinessValue(String label, String value) {
        TextView view = Ui.text(activity, label + "\n" + value, 10.5f, Ui.MUTED);
        view.setTypeface(Ui.uiMedium(view.getContext()));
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
        boolean chargerActive = isChargerActive(live, snapshot, now);

        String notice;
        if (!linked) {
            notice = "Connect to scooter to run tests";
        } else if (moving) {
            notice = "Stop the scooter to run tests";
        } else if (chargerActive) {
            notice = "Unplug the charger for safety-gated tests";
        } else if (!speedFresh) {
            notice = "Waiting for latest frames to arrive";
        } else {
            notice = "";
        }
        Ui.set(safetyConnection, notice);
        safetyBanner.setVisibility(notice.isEmpty() ? View.GONE : View.VISIBLE);
    }

    String testBlocker(Rpc target) {
        return testBlocker(target, false);
    }

    String testBlocker(Rpc target, boolean allowWhileCharging) {
        if (target == null || conn.rpc() != target) return "Connect to your scooter to run tests.";
        Live live = bus.live();
        if (live == null) return "Waiting for live vehicle speed.";
        long now = System.currentTimeMillis();
        double speed = live.value("Vehicle_speed_in_kmph");
        boolean speedFresh = fresh(live, "Vehicle_speed_in_kmph", now, 2000)
                && Double.isFinite(speed);
        if (speedFresh && Math.abs(speed) > 0.5) return "Stop the scooter before running tests.";

        // During charging the MCU powers off and emits all-zero 0x313 frames, so Live clears
        // Vehicle_speed_in_kmph. Check fresh charging frames before flagging speed as missing.
        boolean chargerActive = isChargerActive(live, live.snapshot(), now);
        if (chargerActive) {
            return allowWhileCharging
                    ? ""
                    : "Charger connected. Passive cell balancing is available; other tests are disabled.";
        }
        if (!speedFresh) {
            return "Waiting for a fresh vehicle speed reading.";
        }
        return "";
    }

    private VinDecoder.Identity resetVehicleIdentity() {
        VehicleInfo info = activity instanceof MainActivity ? ((MainActivity) activity).vehicleInfo() : null;
        return info == null ? null : info.vinIdentity;
    }

    private String ecuResetBlocker(Rpc target, VinDecoder.Identity identity) {
        if (target == null || conn.rpc() != target) return "Connect to your scooter.";
        Live live = bus.live();
        if (live == null || !bus.canScan()) return "Waiting for live vehicle data.";
        synchronized (live) {
            long now = System.currentTimeMillis();
            return EcuResetInterlock.blocker(identity, live.value("Vehicle_speed_in_kmph"),
                    live.valueAtMs("Vehicle_speed_in_kmph"), now, isChargerActive(live, live.snapshot(), now));
        }
    }

    private String testItemBlocker(Rpc target, TestItemView item) {
        return item.ecuReset ? ecuResetBlocker(target, resetVehicleIdentity())
                : testBlocker(target, item.allowWhileCharging);
    }

    private static boolean isChargerActive(Live live, Live.Snapshot state, long now) {
        if (live == null || state == null) return false;
        boolean charging = state.charging == 1
                && fresh(live, "Charger_Status_Signal", now, 5000);
        boolean plugged = state.plugged == 1
                && (fresh(live, "Charger_Plugged_In", now, 5000)
                || fresh(live, "Charger_Connected", now, 5000));
        boolean chargingMode = (fresh(live, "Charging_Mode_00", now, 5000)
                || fresh(live, "Charger_Mode_Request", now, 5000))
                && (state.chargerModeReq == 1 || state.chargerModeReq == 2
                || state.chargerModeReq == 4 || state.chargerModeReq == 5
                || state.chargerModeReq == 6);
        return charging || plugged || chargingMode;
    }

    private static boolean fresh(Live live, String signal, long now, long maxAgeMs) {
        long at = live.valueAtMs(signal);
        return at > 0 && now - at <= maxAgeMs;
    }

    void updateActionButtons(boolean safetyReady) {
        boolean enabled = safetyReady && !testActionRunning && !autoTestRunning;
        Rpc target = conn.rpc();
        String resetBlocker = ecuResetBlocker(target, resetVehicleIdentity());
        Ui.set(ecuResetNotice, resetBlocker);
        ecuResetNotice.setVisibility(resetBlocker.isEmpty() ? View.GONE : View.VISIBLE);
        for (TestItemView item : testItemViews) {
            String blocker = item.ecuReset ? resetBlocker : testBlocker(target, item.allowWhileCharging);
            boolean itemEnabled = blocker.isEmpty()
                    && !testActionRunning && !autoTestRunning;
            Ui.setButtonEnabled(item.actionButton, itemEnabled);
        }
        if (btnAutoTest != null) {
            Ui.setButtonEnabled(btnAutoTest, enabled);
        }
        if (extension != null) {
            extension.updateButtons(enabled);
        }
    }

    void requireStationary(Rpc target) {
        String blocker = testBlocker(target);
        if (!blocker.isEmpty()) throw new IllegalStateException(blocker);
    }


    // -------------------------------------------------------------------------
    // Test Item Registration & Setup
    // -------------------------------------------------------------------------

    private void registerAllTestItems(LinearLayout container) {
        // --- Category: BMS (Pack & Battery Electronics) ---
        addTestItem(container, "BMS", R.drawable.ic_battery_sync,
                "Passive Cell Balancing Routine",
                "Requests BMS-managed passive balancing",
                "BMS 0x78E", "START ROUTINE",
                "10 03 → 27 01/02 → 3E 80 → 31 01 05 F8",
                "Asks the BMS to start passive balancing. The BMS decides which cells bleed "
                        + "based on charge state, voltage, and temperature.",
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
                "Do not run while charging.");

        addSingleEcuResetItem(container, "VCU", SeedKey.Ecu.VCU,
                "Briefly interrupts display and relay control.");

        addVcuOutputTest(container, "AUX", 0,
                "Auxiliary Battery Charger Output",
                "Briefly turns on the auxiliary battery charger output",
                "PULSE 2s", new int[]{0x0423}, 2000,
                "Turns on the auxiliary charger output for 2 seconds. A reply confirms the VCU accepted "
                        + "the command; check actual voltage separately.",
                false, "");

        // --- Category: MCU (Motor & Inverter) ---
        addMcuAutoTuneTest(container, "Motor Auto-Tune Start",
                "Starts factory motor calibration",
                "START", 0x01, true,
                "The rear wheel may spin. Put the scooter on its centre stand with the rear wheel "
                        + "off the ground. The MCU restarts first to match the factory calibration flow.");

        addMcuAutoTuneTest(container, "Motor Auto-Tune Stop",
                "Stops the active motor calibration",
                "STOP", 0x02, false,
                "Stops the running motor auto-tune routine.");

        addMcuAutoTuneTest(container, "Motor Auto-Tune Result",
                "Reads calibration state and counters",
                "READ RESULT", 0x03, false,
                "Reads the latest calibration state, attempts, and successes. Does not change calibration.");

        addSingleEcuResetItem(container, "MCU", SeedKey.Ecu.MCU,
                "Run only when parked.");

        // --- Category: BUS (CAN, LIN & UART Transceivers) ---
        addVcuRoutineTest(container, "BUS", "Smart Module UART Communication",
                "Runs smart-module send and receive checks",
                "RUN BOTH", new int[]{0xBF03, 0xBF04},
                "Runs both smart-module UART checks and expects both to pass. Availability depends on firmware variant.", false, "");

        addVcuRoutineTest(container, "BUS", "Handlebar LIN Communication",
                "Runs the handlebar controller link check",
                "RUN CHECK", new int[]{0xBF05},
                "Runs the factory handlebar link check and reports the result. Does not pinpoint a specific wire or switch.", false, "");

        addVcuRoutineTest(container, "BUS", "Head Unit CAN Communication",
                "Runs the head-unit link check",
                "RUN CHECK", new int[]{0xBF06},
                "Runs the factory head-unit link check and reports the result. Availability depends on firmware variant.", false, "");

        addVcuRoutineTest(container, "BUS", "Smart Module Self-Check",
                "Runs the factory smart-module self-check",
                "RUN CHECK", new int[]{0xBF02},
                "Runs the factory self-check and shows the overall result only (no separate storage, thermal, or watchdog detail).", false, "");

        addVcuRoutineTest(container, "MOTOR_BUS", "MCU Peripheral EOL Routine",
                "Variant-dependent factory peripheral check",
                "RUN CHECK", new int[]{0xBF01},
                "Runs the factory peripheral check. Some firmware versions do not support it, so unsupported replies do not mean a bad part.", false, "");

        // --- Category: LOCKS ---
        addVcuOutputTest(container, "LOCKS", R.drawable.ic_ola_trunk_opened,
                "Trunk / Boot Latch Release", "Pulses the seat-lock 12 V output",
                "RELEASE", new int[]{0x0402}, 800,
                "Briefly triggers the seat-lock output, then hands control back to the VCU. "
                        + "A reply confirms the command was accepted, not that the latch popped.",
                false, "");

        addVcuOutputTest(container, "LOCKS", 0,
                "Steering Lock 12V Supply", "Pulses the steering-lock supply output",
                "PULSE", new int[]{0x0400}, 800,
                "Pulses the steering-lock 12 V supply. Does not read lock position or motor current — check physically.",
                true, "Centre the handlebar and keep hands clear of the steering lock mechanism.");

        addVcuRoutineTest(container, "LOCKS", "Factory Lock / Unlock CAN Routine",
                "Runs the controller lock/unlock sequence",
                "RUN ROUTINE", new int[]{0xBF07},
                "Runs the factory lock/unlock sequence and reports the result. Final lock state depends on vehicle state.",
                true, "This can change lock or immobilizer state. Keep parked and make sure you can unlock the scooter.");

        addVcuOutputTest(container, "LOCKS", 0,
                "Security Alarm Supply", "Pulses the alarm 12 V output",
                "PULSE 1s", new int[]{0x0401}, 1000,
                "Pulses the alarm supply for 1 second. Expect a sound if the alarm is fitted and working.", false, "");

        // --- Category: LIGHTS ---
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_low_beam,
                "Front Low Beam", "Front low-beam output",
                "PULSE 3s", new int[]{0x0406}, 3000,
                "Turns on the low beam for 3 seconds. Check the lamp visually.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_high_beam,
                "Front High Beam", "Front high-beam output",
                "PULSE 3s", new int[]{0x0407}, 3000,
                "Turns on the high beam for 3 seconds. Check the lamp visually.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_halo_lamp,
                "Front DRL", "Daytime running light output",
                "PULSE 3s", new int[]{0x0405}, 3000,
                "Turns on the front DRL for 3 seconds. Check the lamp visually.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_turn_left,
                "Left Turn Indicators", "Left indicator output",
                "PULSE 3s", new int[]{0x0409}, 3000,
                "Turns on the left indicators for 3 seconds. Check the lamps visually.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_ola_turn_right,
                "Right Turn Indicators", "Right indicator output",
                "PULSE 3s", new int[]{0x0408}, 3000,
                "Turns on the right indicators for 3 seconds. Check the lamps visually.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_brake_alert,
                "Rear Brake Light", "Rear brake-light output",
                "PULSE 3s", new int[]{0x040A}, 3000,
                "Turns on the rear brake light for 3 seconds. Check the lamp visually.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_light,
                "Rear Position Light", "Rear position-light output",
                "PULSE 3s", new int[]{0x040B}, 3000,
                "Turns on the rear position light for 3 seconds. Check the lamp visually.", false, "");
        addVcuOutputTest(container, "LIGHTS", R.drawable.ic_boot_lamp,
                "Under-Seat Boot Lamp", "Boot-lamp output",
                "PULSE 3s", new int[]{0x040C}, 3000,
                "Turns on the under-seat boot lamp for 3 seconds. Check the lamp visually.", false, "");

        // --- Category: AUDIO ---
        addVcuOutputTest(container, "AUDIO", R.drawable.ic_ola_horn,
                "Vehicle Horn", "Horn 12 V output",
                "PULSE", new int[]{0x0410}, 300,
                "Pulses the horn output briefly (300 ms).",
                false, "");
        addVcuOutputTest(container, "AUDIO", 0,
                "Speaker Supply", "Speaker supply output",
                "PULSE 2s", new int[]{0x03FF}, 2000,
                "Pulses the speaker supply for 2 seconds. Confirms command acceptance, not audio quality.", false, "");
        addVcuOutputTest(container, "AUDIO", R.drawable.ic_ola_horn,
                "Locator Horn and Indicators",
                "Horn with both indicator outputs",
                "TRIGGER", new int[]{0x0410, 0x0408, 0x0409}, 450,
                "Briefly triggers the horn along with both left and right indicators.",
                false, "");

        // --- Category: SWITCHES ---
        addVcuOutputTest(container, "SWITCHES", 0,
                "Side-Stand Switch Supply", "Side-stand switch supply output",
                "PULSE 1s", new int[]{0x03F7}, 1000,
                "Pulses the side-stand switch supply. Does not read whether the stand is up or down.", false, "");
        addVcuOutputTest(container, "SWITCHES", 0,
                "Seat-Occupant Switch Supply", "Seat-occupant switch supply output",
                "PULSE 1s", new int[]{0x03F8}, 1000,
                "Pulses the seat-occupant switch supply. Does not read the sensor input.", false, "");
        addVcuOutputTest(container, "SWITCHES", 0,
                "Start / Stop Switch Supply", "Start/stop switch supply output",
                "PULSE 1s", new int[]{0x03F9}, 1000,
                "Pulses the start/stop switch supply. Does not read button state.", false, "");
        addVcuOutputTest(container, "SWITCHES", 0,
                "Brake-Pad Wear Supplies", "Left and right wear-sensor supplies",
                "RUN BOTH", new int[]{0x03FA, 0x03FB}, 1000,
                "Pulses both brake-pad wear sensor supplies. Does not report pad wear level.", false, "");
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
        addTestItem(parent, category, 0, ecu.name() + " Hard Reset",
                "Restarts the " + ecu.name() + " controller",
                ecu.name() + " 0x" + tx + " → 0x" + rx, "RESET",
                tx + "#0210030000000000 → " + tx + "#0227010000000000 → " + tx + "#2702<key> → " + tx + "#0211010000000000",
                "Restarts the " + ecu.name() + " controller. " + safetyNote,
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

    SeedKey.Ecu resetKeyAlgorithm(SeedKey.Ecu targetEcu) {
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
    interface GuardedUdsWork<T> {
        T run(UdsClient.FrameSource source) throws Exception;
    }

    <T> T runUdsWithBusGuard(Rpc rpc, int[] canIds, GuardedUdsWork<T> work) throws Exception {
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
        if ("RESET".equals(actionText)
                && ("BMS".equals(category) || "MCU".equals(category) || "VCU".equals(category))) {
            topRow.addView(EcuScanPanel.ecuTile(activity, category, Ui.MUTED, Ui.SURFACE_HIGH),
                    EcuScanPanel.ecuTileParams(activity));
        } else if (iconResId != 0) {
            topRow.addView(Ui.sectionIcon(activity, iconResId, Ui.SURFACE_HIGH));
        }

        LinearLayout textCol = Ui.column(activity);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = Ui.text(activity, title, 15, Ui.TEXT);
        tvTitle.setTypeface(Ui.uiMedium(tvTitle.getContext()));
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

        TextView tvExp = Ui.text(activity, explanation, 12.5f, Ui.MUTED);
        tvExp.setLineSpacing(0, 1.18f);
        tvExp.setPadding(0, 0, 0, Ui.dp(activity, 10));
        detailsContainer.addView(tvExp);

        // Technical Spec Box (Uniform terminal-grade monospace formatting)
        LinearLayout specBox = Ui.column(activity);
        specBox.setBackground(Ui.round(activity, Ui.isDarkTheme() ? Ui.BG : Ui.SURFACE_HIGH, 12,
                Ui.isDarkTheme() ? Ui.LINE : 0));
        specBox.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));

        TextView tvEcuBadge = Ui.text(activity, "Command steps", 11f, Ui.MUTED);
        tvEcuBadge.setTypeface(Ui.uiMedium(activity));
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
            tvStep.setTypeface(Ui.monoRegular(activity));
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
        Ui.animateExpand(item.card, item.detailsContainer, item.chevron, true);
    }

    private void collapseCard(TestItemView item) {
        Ui.animateExpand(item.card, item.detailsContainer, item.chevron, false);
    }

    private void reviewTest(TestItemView item, String ecu, String explanation) {
        if (testActionRunning || autoTestRunning) {
            logInline(item, "Another vehicle test is already running.");
            return;
        }
        Rpc target = conn.rpc();
        String blocker = testItemBlocker(target, item);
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
        String blocker = testItemBlocker(target, item);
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
        String warning = "Keep parked with the charger unplugged. The controller may briefly stop "
                + "reporting data. A reply confirms the restart was accepted, not that reboot finished.";
        showConfirmationSlider(item.title, Ui.protocolRoute(ecu), warning,
                "Slide to reset " + item.category, "Release to send one reset command",
                Ui.ERROR, target, null, () -> testItemBlocker(target, item),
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

    void showConfirmationSlider(String title, String targetLabel, String warningText,
                                String instructionText, String readyText, int accent,
                                Rpc target, Runnable approved, Consumer<String> blocked) {
        showConfirmationSlider(title, targetLabel, warningText, instructionText, readyText,
                accent, target, null, approved, blocked);
    }

    void showConfirmationSlider(String title, String targetLabel, String warningText,
                                String instructionText, String readyText, int accent,
                                Rpc target, View reviewPanel, Runnable approved,
                                Consumer<String> blocked) {
        showConfirmationSlider(title, targetLabel, warningText, instructionText, readyText,
                accent, target, reviewPanel, () -> testBlocker(target), approved, blocked);
    }

    private void showConfirmationSlider(String title, String targetLabel, String warningText,
                                        String instructionText, String readyText, int accent,
                                        Rpc target, View reviewPanel, Supplier<String> currentBlocker,
                                        Runnable approved, Consumer<String> blocked) {
        LinearLayout content = Ui.column(activity);
        int horizontal = Ui.dp(activity, 20);
        int padH = Ui.dp(activity, 22);
        content.setPadding(padH, Ui.dp(activity, 22), padH, Ui.dp(activity, 20));
        content.setBackground(Ui.cardWash(activity, 0));

        TextView tvTitle = Ui.text(activity, title, 18f, Ui.TEXT);
        tvTitle.setTypeface(Ui.uiSemiBold(tvTitle.getContext()));
        tvTitle.setPadding(0, 0, 0, Ui.dp(activity, 4));
        content.addView(tvTitle);

        if (reviewPanel != null) {
            LinearLayout.LayoutParams reviewLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            reviewLp.topMargin = Ui.dp(activity, 8);
            content.addView(reviewPanel, reviewLp);
        }

        Live liveNow = bus.live();
        long nowMs = System.currentTimeMillis();
        double speedNow = liveNow == null ? Double.NaN : liveNow.value("Vehicle_speed_in_kmph");
        boolean speedFresh = liveNow != null && fresh(liveNow, "Vehicle_speed_in_kmph", nowMs, 2000)
                && Double.isFinite(speedNow);
        boolean chargerNow = liveNow != null && isChargerActive(liveNow, liveNow.snapshot(), nowMs);
        boolean stationaryOk = (speedFresh && Math.abs(speedNow) <= 0.5) || chargerNow;
        boolean chargerOk = !chargerNow;

        LinearLayout conditions = Ui.column(activity);
        conditions.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10),
                Ui.dp(activity, 12), Ui.dp(activity, 10));
        conditions.setBackground(Ui.subCardWash(activity));
        LinearLayout.LayoutParams conditionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        conditionsLp.topMargin = Ui.dp(activity, 10);
        conditions.setLayoutParams(conditionsLp);
        conditions.addView(Ui.conditionRow(activity, "Stationary", stationaryOk));
        LinearLayout chargerRow = Ui.conditionRow(activity, "Charger unplugged", chargerOk);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.topMargin = Ui.dp(activity, 8);
        conditions.addView(chargerRow, chLp);
        content.addView(conditions);

        TextView warning = Ui.text(activity, warningText, 12.5f, Ui.MUTED);
        warning.setLineSpacing(0, 1.25f);
        warning.setPadding(0, Ui.dp(activity, 12), 0, dpIfEmpty(warningText) ? 0 : Ui.dp(activity, 14));
        if (dpIfEmpty(warningText)) warning.setVisibility(View.GONE);
        content.addView(warning);

        int ballColor = accent == Ui.ERROR ? Ui.ERROR : Ui.PRIMARY;
        int glyphColor = ballColor == Ui.ERROR ? 0xFFFFFFFF : Ui.ACCENT_TEXT;
        Ui.SwipeConfirmView swipe = new Ui.SwipeConfirmView(
                activity, instructionText, readyText, ballColor, glyphColor);
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 60));
        trackLp.bottomMargin = Ui.dp(activity, 12);
        content.addView(swipe, trackLp);

        ScrollView confirmationScroll = new ScrollView(activity);
        confirmationScroll.setFillViewport(true);
        confirmationScroll.setClipToPadding(false);
        confirmationScroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = Ui.dialog(activity)
                .setView(confirmationScroll)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        Button cancelBtn = Ui.button(activity, "Cancel", v -> dialog.dismiss());
        content.addView(cancelBtn, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));

        swipe.setOnConfirm(() -> {
            String changedBlocker = currentBlocker.get();
            if (!changedBlocker.isEmpty() || testActionRunning || autoTestRunning
                    || conn.rpc() != target) {
                String message = changedBlocker.isEmpty()
                        ? "Another vehicle operation is running or the connection changed."
                        : changedBlocker;
                blocked.accept(message);
                dialog.dismiss();
                return;
            }
            dialog.dismiss();
            approved.run();
        });
        dialog.show();
    }

    private static boolean dpIfEmpty(String s) {
        return s == null || s.trim().isEmpty();
    }

    void addConfirmationCondition(LinearLayout parent, String label, String value) {
        LinearLayout row = Ui.row(activity);
        TextView left = Ui.note(activity, label);
        TextView right = Ui.text(activity, value, 12, Ui.TEXT);
        right.setTypeface(Ui.uiMedium(right.getContext()));
        right.setGravity(Gravity.END);
        row.addView(left, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(right, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
    }

    private void executeTest(TestItemView item, Rpc target) {
        if (testActionRunning || autoTestRunning) return;
        VinDecoder.Identity resetIdentity = item.ecuReset ? resetVehicleIdentity() : null;
        String blocker = item.ecuReset ? ecuResetBlocker(target, resetIdentity)
                : testBlocker(target, item.allowWhileCharging);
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
            String currentBlocker = item.ecuReset ? ecuResetBlocker(target, resetIdentity)
                    : testBlocker(target, item.allowWhileCharging);
            if (!currentBlocker.isEmpty()) throw new IllegalStateException(currentBlocker);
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
                SolaSounds.error();
            } else {
                Ui.pill(item.statusBadge, "ACCEPTED", Ui.PRIMARY);
                SolaSounds.success();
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
        v.setTextSize(10.5f);
        v.setLetterSpacing(0.05f);
        v.setTypeface(Ui.uiSemiBold(v.getContext()));
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine(true);
        v.setTextColor(color);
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
