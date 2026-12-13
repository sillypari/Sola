package dev.sola;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import dev.sola.core.Can;
import dev.sola.core.Live;
import dev.sola.core.Rpc;
import dev.sola.core.SeedKey;
import dev.sola.core.UdsClient;
import dev.sola.core.VehicleInfo;

/**
 * Axiom-styled Vehicle ECU Testing & Actuation Suite for Sola.
 * Implements all hardware actuations, routines, switch tests, and bus verifications
 * discovered in the factory diagnostic tool (com.olaelectric.mfg.diagnosticapp).
 * Features expandable detail cards explaining test behavior, safety preconditions,
 * inline live test execution output, and CAN protocol wire frames.
 * Zero emojis. Material 3 Obsidian dark theme.
 */
public final class TestingTab implements Tab, Bus.Listener {

    private final Activity activity;
    private final Conn conn;
    private final Bus bus;
    private final PanelDeck deck;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

    // Safety Interlock Banner
    private final LinearLayout safetyBanner;
    private final TextView safetyText;

    // Test Cards Registry
    private final List<TestItemView> testItemViews = new ArrayList<>();

    // Master Diagnostic Console Output (Bottom of tab)
    private TextView tvConsoleLog;
    private Button btnAutoTest;
    private TextView tvHeroSafetyStatus;
    private boolean autoTestRunning = false;
    private boolean testActionRunning = false;

    public TestingTab(Activity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;

        deck = new PanelDeck(activity, activity::onBackPressed);
        LinearLayout body = deck.home.body;
        safetyBanner = Ui.card(activity, 12);
        safetyBanner.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x18), 12, 0));
        safetyText = Ui.text(activity, "Connect and wait for fresh speed data.", 13, Ui.WARNING);
        safetyBanner.addView(safetyText);
        body.addView(safetyBanner);

        LinearLayout staging = Ui.column(activity);
        registerAllTestItems(staging);
        staging.removeAllViews();
        EnumMap<VehicleSystem, PanelDeck.Page> systemPages = new EnumMap<>(VehicleSystem.class);
        EnumMap<VehicleSystem, String> lastSection = new EnumMap<>(VehicleSystem.class);
        Ui.RouteGroup powertrain = deck.home.group("Powertrain");
        Ui.RouteGroup electronics = deck.home.group("Vehicle electronics");
        for (VehicleSystem system : VehicleSystem.values()) {
            PanelDeck.Page systemPage = deck.page(system.title);
            systemPages.put(system, systemPage);
            long count = testItemViews.stream()
                    .filter(item -> !item.ecuReset && systemFor(item.category) == system).count();
            Ui.RouteGroup group = system.inPowertrain() ? powertrain : electronics;
            group.link(system.icon, system.title, count + (count == 1 ? " test" : " tests"),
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

        PanelDeck.Page ecuResetPage = deck.page("ECU reset");
        ecuResetPage.add(Ui.heading(activity, "Select one controller"));
        for (String controller : new String[]{"BMS", "MCU", "VCU"}) {
            for (TestItemView item : testItemViews) {
                if (item.ecuReset && item.title.startsWith(controller + " ")) {
                    ecuResetPage.add(item.card);
                }
            }
        }
        deck.home.group("ECU reset").link(R.drawable.ic_restart_alt, "Controller hard reset",
                "Choose BMS, MCU or VCU", () -> deck.open(ecuResetPage));

        PanelDeck.Page console = deck.page("Test log");
        LinearLayout log = Ui.card(activity);
        tvHeroSafetyStatus = Ui.note(activity, "Waiting for speed data");
        log.addView(tvHeroSafetyStatus);
        btnAutoTest = Ui.button(activity, "Review automated test", v -> confirmSequence());
        btnAutoTest.setMinimumHeight(Ui.dp(activity, 48));
        log.addView(btnAutoTest);
        tvConsoleLog = Ui.text(activity, "Test results appear here.", 12, Ui.MUTED);
        tvConsoleLog.setTypeface(Typeface.MONOSPACE);
        tvConsoleLog.setPadding(0, Ui.dp(activity, 12), 0, 0);
        log.addView(tvConsoleLog);
        console.add(log);
        deck.home.group("Results").link(R.drawable.ic_sola_terminal, "Test log",
                "Dispatch results and automated checks", () -> deck.open(console));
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
            case "BMS": return "Pack service";
            case "MCU": return "Motor tuning";
            case "MOTOR_BUS": return "Controller communication";
            case "AUX": return "Auxiliary charging";
            case "BUS": return "Module communication";
            case "VCU": return "Controller reset";
            case "LOCKS": return "Locks, latch & alarm";
            case "LIGHTS": return "Lights";
            case "AUDIO": return "Audio & locator";
            default: return "Switches & sensors";
        }
    }

    @Override
    public View view() {
        return deck.view();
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
        String blocker = testBlocker(conn.rpc());
        safetyBanner.setVisibility(blocker.isEmpty() ? View.GONE : View.VISIBLE);
        Ui.set(safetyText, blocker);
        deck.setDetailNotice(blocker);
        Ui.set(tvHeroSafetyStatus, blocker.isEmpty()
                ? "Stationary with charger disconnected" : blocker);
        updateActionButtons(blocker.isEmpty());
    }

    private String testBlocker(Rpc target) {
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
        return charging || plugged || chargingMode
                ? "Disconnect the charger before running vehicle tests." : "";
    }

    private static boolean fresh(Live live, String signal, long now, long maxAgeMs) {
        long at = live.valueAtMs(signal);
        return at > 0 && now - at <= maxAgeMs;
    }

    private void updateActionButtons(boolean safetyReady) {
        boolean enabled = safetyReady && !testActionRunning && !autoTestRunning;
        for (TestItemView item : testItemViews) {
            item.actionButton.setEnabled(enabled);
            item.actionButton.setAlpha(enabled ? 1f : 0.55f);
        }
        if (btnAutoTest != null) {
            btnAutoTest.setEnabled(enabled);
            btnAutoTest.setAlpha(enabled ? 1f : 0.55f);
        }
    }

    private void requireStationary(Rpc target) {
        String blocker = testBlocker(target);
        if (!blocker.isEmpty()) throw new IllegalStateException(blocker);
    }

    // -------------------------------------------------------------------------
    // Test Item Registration & Setup
    // -------------------------------------------------------------------------

    private void registerAllTestItems(LinearLayout container) {
        // --- Category: BMS (Pack & Battery Electronics) ---
        addTestItem(container, "BMS", "Active Cell Balancing Routine", "ROx05F8 (31 01 05 F8) - Initiates pack-wide cell voltage balancing", "BMS 0x78E", "START ROUTINE",
                "cansend vcan0 78E#04310105F8000000",
                "Instructs the Battery Management System (BMS) to begin cell balancing across all cell groups, bleeding excess charge through balancing resistors to equalize delta millivolts.",
                "Target ECU: BMS (CAN 0x78E)\nService: 0x31 (RoutineControl) | RID: 0x05F8 (CellBalancing)\nFrame: [04 31 01 05 F8 00 00 00]\nMonitor balancing tags live in Diagnostics tab.");

        addTestItem(container, "BMS", "BMS Pre-Charge FET Test", "IOxE70C (2F E7 0C 03) - Tests pre-charge resistor FET before main contactor", "BMS 0x78E", "TEST",
                "cansend vcan0 78E#052FE70C03010000; sleep 1; cansend vcan0 78E#042FE70C00000000",
                "Verifies the high-voltage pre-charge circuit that safely charges motor controller DC bus capacitors before the main battery contactor engages.",
                "Target ECU: BMS (CAN 0x78E)\nService: 0x2F | DID: 0xE70C (PreChargeFET)\nRequest ON Frame: [05 2F E7 0C 03 01 00 00]\nRelease Frame: [04 2F E7 0C 00 00 00 00]");

        addTestItem(container, "BMS", "BMS Gate Driver Enable", "IOxE709 (2F E7 09 03) - High-side / low-side MOSFET gate driver test", "BMS 0x78E", "TEST",
                "cansend vcan0 78E#052FE70903010000; sleep 1; cansend vcan0 78E#042FE70900000000",
                "Tests the high-side and low-side MOSFET gate driver logic on the BMS power stage.",
                "Target ECU: BMS (CAN 0x78E)\nService: 0x2F | DID: 0xE709 (GateDriver)\nRequest ON Frame: [05 2F E7 09 03 01 00 00]\nRelease Frame: [04 2F E7 09 00 00 00 00]");

        addTestItem(container, "BMS", "Analog Front End (AFE) Reset", "IOxE70D (2F E7 0D 03) - Software reset of cell monitoring AFE chip", "BMS 0x78E", "RESET",
                "cansend vcan0 78E#052FE70D03010000; sleep 1; cansend vcan0 78E#042FE70D00000000",
                "Performs a warm reset of the multichannel battery cell voltage and thermistor ADC monitoring chip (AFE) to clear communication locks.",
                "Target ECU: BMS (CAN 0x78E)\nService: 0x2F | DID: 0xE70D (AFEReset)\nRequest ON Frame: [05 2F E7 0D 03 01 00 00]\nRelease Frame: [04 2F E7 0D 00 00 00 00]");

        addSingleEcuResetItem(container, "BMS", SeedKey.Ecu.BMS,
                "Full BMS controller hard reset. Do not run while charging.");

        addSingleEcuResetItem(container, "VCU", SeedKey.Ecu.VCU,
                "Full Vehicle Control Unit hard reset. Briefly interrupts cluster/relay control.");

        addTestItem(container, "AUX", "Auxiliary 12V Battery Charger", "IOx0423 (2F 04 23 03) - DC-DC auxiliary battery charging circuit", "VCU 0x786", "TEST",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F042303010000; sleep 2; cansend vcan0 786#042F042300000000",
                "Verifies the DC-DC buck converter circuit responsible for charging the 12V auxiliary battery from the main traction pack.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0423 (Aux Battery Charger)\nRequest ON Frame: [05 2F 04 23 03 01 00 00]\nRelease Frame: [04 2F 04 23 00 00 00 00]");

        // --- Category: MCU (Motor & Inverter) ---
        addTestItem(container, "MCU", "Motor FOC Auto-Tune Start", "ROx06F1 (31 01 05 F1) - Calibrates motor resolver offset and inductance", "MCU 0x7A6", "START",
                "cansend vcan0 7A6#04310105F1000000",
                "Initiates resolver angle alignment and d/q-axis stator inductance mapping for Field-Oriented Control (FOC). Required after motor or inverter replacement.",
                "Target ECU: MCU (CAN 0x7A6)\nService: 0x31 | RID: 0x05F1 (AutoTuneStart)\nPrerequisite: Scooter MUST be on center stand with rear wheel freely suspended.\nFrame: [04 31 01 05 F1 00 00 00]");

        addTestItem(container, "MCU", "Motor FOC Auto-Tune Stop", "ROx06F1 (31 02 06 F1) - Force stops active motor auto-calibration", "MCU 0x7A6", "STOP",
                "cansend vcan0 7A6#04310206F1000000",
                "Forcefully halts the autotuning sequence and returns the motor controller to standard idle mode.",
                "Target ECU: MCU (CAN 0x7A6)\nService: 0x31 | RID: 0x06F1 (AutoTuneStop)\nFrame: [04 31 02 06 F1 00 00 00]");

        addTestItem(container, "MCU", "Motor Auto-Tune Counter Query", "ROx06F1 (31 03 06 F1) - Reads successful auto-tune calibration counter", "MCU 0x7A6", "QUERY",
                "cansend vcan0 7A6#04310306F1000000",
                "Queries the number of successful resolver calibrations recorded in motor controller flash memory.",
                "Target ECU: MCU (CAN 0x7A6)\nService: 0x31 | RID: 0x06F1 (AutotuneResult)\nSubfunction: 0x03 (RequestRoutineResults)\nFrame: [04 31 03 06 F1 00 00 00]");

        addSingleEcuResetItem(container, "MCU", SeedKey.Ecu.MCU,
                "Full Motor Control Unit hard reset. Run only when stationary.");

        // --- Category: BUS (CAN, LIN & UART Transceivers) ---
        addTestItem(container, "BUS", "Smart Module (SOM) UART Loopback", "ROxBF03/4 (31 01 BF 03) - VCU to SOM high-speed UART communication test", "VCU 0x786", "TEST",
                "cansend vcan0 786#043101BF03000000",
                "Transmits known byte patterns across the VCU-to-Android Smart Module serial bus to verify baud rate stability and frame parity.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x31 | RID: 0xBF03 & 0xBF04\nFrame: [04 31 01 BF 03 00 00 00]");

        addTestItem(container, "BUS", "Handlebar Controller (HBC) LIN Bus", "ROxBF05 (31 01 BF 05) - Tests LIN physical layer to handlebar switches", "VCU 0x786", "TEST",
                "cansend vcan0 786#043101BF05000000",
                "Performs communication loopback across the LIN transceiver to the handlebar switch pods.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x31 | RID: 0xBF05 (HBC_LIN_Communication)\nFrame: [04 31 01 BF 05 00 00 00]");

        addTestItem(container, "BUS", "Head Unit (HU) CAN Bus Check", "ROxBF06 (31 01 BF 06) - Validates display cluster CAN bus communication", "VCU 0x786", "TEST",
                "cansend vcan0 786#043101BF06000000",
                "Tests CAN transceiver frame reception between the Vehicle Control Unit and the Head Unit display cluster.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x31 | RID: 0xBF06 (HU_CAN_Communication)\nFrame: [04 31 01 BF 06 00 00 00]");

        addTestItem(container, "BUS", "Smart Module (SOM) Self-Check", "ROxBF02 (31 01 BF 02) - Internal self-diagnostic check on Android SOM", "VCU 0x786", "RUN CHECK",
                "cansend vcan0 786#043101BF02000000",
                "Executes internal diagnostics on the Smart Module covering kernel watchdog, storage read/write integrity, and thermal zones.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x31 | RID: 0xBF02 (Perform_Selfcheck_on_SOM)\nFrame: [04 31 01 BF 02 00 00 00]");

        addTestItem(container, "MOTOR_BUS", "MCU Peripherals Loopback", "ROxBF01 (31 01 BF 01) - Validates inverter and controller hardware interfaces", "VCU 0x786", "RUN CHECK",
                "cansend vcan0 786#043101BF01000000",
                "Validates inverter hardware communication, phase current transducers, gate driver fault lines, and thermistors.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x31 | RID: 0xBF01 (Check_MCU_peripherals)\nFrame: [04 31 01 BF 01 00 00 00]");

        // --- Category: LOCKS ---
        addTestItem(container, "LOCKS", R.drawable.ic_ola_trunk_opened, "Trunk / Boot Latch Release", "IOx0402 (2F 04 02 03) - Triggers under-seat electric release latch", "VCU 0x786", "ACTUATE",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040203010000; sleep 1; cansend vcan0 786#042F040200000000",
                "Sends a UDS Service 0x2F actuation command to the Vehicle Control Unit (VCU) to energize the 12V seat latch solenoid for 800ms, mechanically popping the under-seat luggage compartment open.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F (InputOutputControlByIdentifier)\nData Identifier (DID): 0x0402 (Seat Lock 12V supply)\nSession: Extended Diagnostic (0x10 0x03)\nRequest ON Frame: [05 2F 04 02 03 01 00 00]\nRelease Frame: [04 2F 04 02 00 00 00 00]\nExpected Response: 0x7B0 -> [04 6F 04 02 01 ...]");

        addTestItem(container, "LOCKS", "Electronic Steering Column Lock (ESCL)", "IOx0400 (2F 04 00 03) - Tests steering lock actuator solenoid", "VCU 0x786", "TEST",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040003010000; sleep 1; cansend vcan0 786#042F040000000000",
                "Actuates the motorized steering column lock bolt to verify solenoid drive circuitry, position sensors, and lock motor current limits.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0400\nPrerequisite: Vehicle must be stationary with handlebar centered or in lock position.\nRequest ON Frame: [05 2F 04 00 03 01 00 00]\nRelease Frame: [04 2F 04 00 00 00 00 00]");

        addTestItem(container, "LOCKS", "CAN Lock / Unlock Sequence", "ROxBF07 (31 01 BF 07) - Complete vehicle CAN lock/unlock transition routine", "VCU 0x786", "RUN ROUTINE",
                "cansend vcan0 786#043101BF07000000",
                "Triggers the vehicle-wide security state transition over CAN. Coordinates VCU, MCU power gate, and BMS sleep/wake envelopes.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x31 (RoutineControl)\nRoutine Identifier (RID): 0xBF07 (LockUnlockSequenceOverCAN)\nFrame: [04 31 01 BF 07 00 00 00]");

        addTestItem(container, "LOCKS", "Security Alarm 12V Supply", "IOx0401 (2F 04 01 03) - Powers external anti-theft alarm siren circuit", "VCU 0x786", "PULSE 1s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040103010000; sleep 1; cansend vcan0 786#042F040100000000",
                "Energizes the 12V anti-theft alarm siren circuit for 1 second to verify driver transistor functionality and wiring harness continuity.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0401 (Alarm 12V supply control)\nRequest ON Frame: [05 2F 04 01 03 01 00 00]\nRelease Frame: [04 2F 04 01 00 00 00 00]");

        // --- Category: LIGHTS ---
        addTestItem(container, "LIGHTS", R.drawable.ic_ola_low_beam, "Front Light Low Beam", "IOx0406 (2F 04 06 03) - Front low beam LED 12V control circuit", "VCU 0x786", "PULSE 3s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040603010000; sleep 3; cansend vcan0 786#042F040600000000",
                "Powers the low beam LED module for 3 seconds to verify light intensity, driver FET status, and headlamp current draw.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0406 (Front light low beam 12V control)\nRequest ON Frame: [05 2F 04 06 03 01 00 00]\nRelease Frame: [04 2F 04 06 00 00 00 00]\nExpected Response: 0x7B0 -> [04 6F 04 06 01 ...]");

        addTestItem(container, "LIGHTS", R.drawable.ic_ola_high_beam, "Front Light High Beam", "IOx0407 (2F 04 07 03) - Front high beam projector LED 12V circuit", "VCU 0x786", "PULSE 3s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040703010000; sleep 3; cansend vcan0 786#042F040700000000",
                "Activates the projector high beam LED lighting circuit for 3 seconds to verify beam throw and high-current relay operation.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0407 (Front light high beam 12V control)\nRequest ON Frame: [05 2F 04 07 03 01 00 00]\nRelease Frame: [04 2F 04 07 00 00 00 00]");

        addTestItem(container, "LIGHTS", R.drawable.ic_ola_halo_lamp, "Front DRL (Daytime Running Light)", "IOx0405 (2F 04 05 03) - Signature ring LED lighting test", "VCU 0x786", "PULSE 3s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040503010000; sleep 3; cansend vcan0 786#042F040500000000",
                "Energizes the signature circular DRL halo LED ring for 3 seconds to confirm driver rail regulation.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0405 (Front DRL 12V supply control)\nRequest ON Frame: [05 2F 04 05 03 01 00 00]\nRelease Frame: [04 2F 04 05 00 00 00 00]");

        addTestItem(container, "LIGHTS", R.drawable.ic_ola_turn_left, "Left Turn Indicators", "IOx0409 (2F 04 09 03) - Left front and rear amber flasher circuit", "VCU 0x786", "PULSE 3s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040903010000; sleep 3; cansend vcan0 786#042F040900000000",
                "Enters Extended Diagnostic Session (0x10 0x03), pulses the front left and rear left amber turn indicator LEDs for 3 seconds with state 0x01 (ON), then returns control to the VCU (0x00).",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0409 (Left Indicators 12V supply control)\nSession Request: [02 10 03 00 00 00 00 00]\nRequest ON Frame: [05 2F 04 09 03 01 00 00]\nRelease Frame: [04 2F 04 09 00 00 00 00]\nExpected Response: 0x7B0 -> [04 6F 04 09 01 ...]");

        addTestItem(container, "LIGHTS", R.drawable.ic_ola_turn_right, "Right Turn Indicators", "IOx0408 (2F 04 08 03) - Right front and rear amber flasher circuit", "VCU 0x786", "PULSE 3s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040803010000; sleep 3; cansend vcan0 786#042F040800000000",
                "Enters Extended Diagnostic Session (0x10 0x03), pulses the front right and rear right amber turn indicator LEDs for 3 seconds with state 0x01 (ON), then returns control to the VCU (0x00).",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0408 (Right Indicators 12V supply control)\nSession Request: [02 10 03 00 00 00 00 00]\nRequest ON Frame: [05 2F 04 08 03 01 00 00]\nRelease Frame: [04 2F 04 08 00 00 00 00]\nExpected Response: 0x7B0 -> [04 6F 04 08 01 ...]");

        addTestItem(container, "LIGHTS", R.drawable.ic_brake_alert, "Rear Brake Light", "IOx040A (2F 04 0A 03) - Rear high-intensity brake stop lamp circuit", "VCU 0x786", "PULSE 3s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040A03010000; sleep 3; cansend vcan0 786#042F040A00000000",
                "Activates the high-intensity rear brake stop lamp LEDs for 3 seconds to verify brake signaling independently of brake levers.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x040A (Rear Brake light 12V supply control)\nRequest ON Frame: [05 2F 04 0A 03 01 00 00]\nRelease Frame: [04 2F 04 0A 00 00 00 00]");

        addTestItem(container, "LIGHTS", R.drawable.ic_light, "Rear Position / Tail Lamp", "IOx040B (2F 04 0B 03) - Continuous rear running position light", "VCU 0x786", "PULSE 3s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040B03010000; sleep 3; cansend vcan0 786#042F040B00000000",
                "Powers the continuous rear red position running light strip to verify nighttime visibility illumination.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x040B (Rear Light POS 12V supply control)\nRequest ON Frame: [05 2F 04 0B 03 01 00 00]\nRelease Frame: [04 2F 04 0B 00 00 00 00]");

        addTestItem(container, "LIGHTS", R.drawable.ic_boot_lamp, "Under-Seat Boot Lamp", "IOx040C (2F 04 0C 03) - Luggage compartment illumination LED", "VCU 0x786", "PULSE 3s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040C03010000; sleep 3; cansend vcan0 786#042F040C00000000",
                "Illuminates the luggage compartment interior LED lamp to confirm driver circuit and bulb health.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x040C (Boot Light 12V supply control)\nRequest ON Frame: [05 2F 04 0C 03 01 00 00]\nRelease Frame: [04 2F 04 0C 00 00 00 00]");

        // --- Category: AUDIO ---
        addTestItem(container, "AUDIO", R.drawable.ic_ola_horn, "Vehicle Horn Test", "IOx0410 (2F 04 10 03) - Sends momentary pulse to 12V horn relay", "VCU 0x786", "PULSE 300ms",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F041003010000; sleep 0.3; cansend vcan0 786#042F041000000000",
                "Issues a short 300ms 12V pulse to the vehicle electromagnetic horn to test audible alerting without holding the physical handlebar button.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x0410 (Horn 12V supply control)\nRequest ON Frame: [05 2F 04 10 03 01 00 00]\nRelease Frame: [04 2F 04 10 00 00 00 00]");

        addTestItem(container, "AUDIO", "Speaker Amplifier Supply", "IOx03FF (2F 03 FF 03) - Powers internal head unit audio amplifier rail", "VCU 0x786", "ENABLE 2s",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F03FF03010000; sleep 2; cansend vcan0 786#042F03FF00000000",
                "Switches on the power supply rail for the Head Unit (HU) / SOM stereo speaker amplifier to verify sound output circuitry.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x03FF (Speaker Supply Enable)\nRequest ON Frame: [05 2F 03 FF 03 01 00 00]\nRelease Frame: [04 2F 03 FF 00 00 00 00]");

        addTestItem(container, "AUDIO", R.drawable.ic_ola_horn, "Find My Scooter Locator Pattern", "Triggers synchronized horn chime and hazard flasher locator pulse", "VCU 0x786", "TRIGGER",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F041003010000; cansend vcan0 786#052F040503010000; sleep 0.4; cansend vcan0 786#042F041000000000; sleep 0.6; cansend vcan0 786#042F040500000000",
                "Simulates the companion app locate function by coordinating a momentary horn chirp with simultaneous front and rear hazard light flashes.",
                "Target ECU: VCU (CAN 0x786)\nCombines Horn (0x0410) and Front DRL (0x0405) actuations with session control.");

        // --- Category: SWITCHES ---
        addTestItem(container, "SWITCHES", "Side Stand Switch Supply", "IOx03F7 (2F 03 F7 03) - Verifies 5V/12V sensor excitation supply rail", "VCU 0x786", "CHECK",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F03F703010000; sleep 1; cansend vcan0 786#042F03F700000000",
                "Verifies excitation voltage delivery to the hall-effect side stand deployment sensor.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x03F7 (Side Stand switch supply control)\nRequest ON Frame: [05 2F 03 F7 03 01 00 00]");

        addTestItem(container, "SWITCHES", "Seat Occupant Sensor", "IOx03F8 (2F 03 F8 03) - Under-seat pressure switch excitation circuit", "VCU 0x786", "CHECK",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F03F803010000; sleep 1; cansend vcan0 786#042F03F800000000",
                "Tests the excitation circuit for the under-seat pressure sensor used to detect rider presence.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x03F8 (Seat Occupant switch supply)\nRequest ON Frame: [05 2F 03 F8 03 01 00 00]");

        addTestItem(container, "SWITCHES", "Start / Stop SSB Switch", "IOx03F9 (2F 03 F9 03) - Handlebar power button supply circuit", "VCU 0x786", "CHECK",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F03F903010000; sleep 1; cansend vcan0 786#042F03F900000000",
                "Checks electrical continuity and excitation supply to the handlebar Start/Stop power push button.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x03F9 (SSB switch supply control)\nRequest ON Frame: [05 2F 03 F9 03 01 00 00]");

        addTestItem(container, "SWITCHES", "Brake Pad Wear Sensors", "IOx03FA/B (2F 03 FA 03) - Front and rear brake pad wear sensor circuits", "VCU 0x786", "CHECK",
                "cansend vcan0 786#0210030000000000; cansend vcan0 786#052F03FA03010000; sleep 1; cansend vcan0 786#042F03FA00000000",
                "Tests excitation voltage across the front and rear brake caliper wear sensor loops to detect worn pads or severed sensor wires.",
                "Target ECU: VCU (CAN 0x786)\nService: 0x2F | DID: 0x03FA (Right Brake pad wear) & 0x03FB (Left Brake pad wear)\nRequest ON Frame: [05 2F 03 FA 03 01 00 00]");
    }

    private void addSingleEcuResetItem(LinearLayout parent, String category, SeedKey.Ecu ecu, String safetyNote) {
        String tx = String.format(Locale.US, "%03X", ecu.txId);
        String rx = String.format(Locale.US, "%03X", ecu.rxId);
        addTestItem(parent, category, R.drawable.ic_restart_alt, ecu.name() + " Hard Reset",
                "ECUReset 11 01 (10 03 -> 27 01/02 -> 11 01) - " + ecu.name() + " controller hard reset",
                ecu.name() + " 0x" + tx + " -> 0x" + rx, "RESET",
                tx + "#0210030000000000 -> " + tx + "#0227010000000000 -> " + tx + "#2702<key> -> " + tx + "#0211010000000000",
                "Unlocks " + ecu.name() + " Extended Session (10 03) + SecurityAccess Level 01 (27 01/02) and sends UDS ECUReset HardReset (11 01) expecting 51 01 on 0x" + rx + ". " + safetyNote,
                "Target ECU: " + ecu.name() + " (CAN 0x" + tx + " -> 0x" + rx + ")\n"
                        + "1. ExtendedSession: [02 10 03 00 00 00 00 00] -> [50 03]\n"
                        + "2. SecurityAccess:  [02 27 01] -> [67 01 <seed>], [27 02 <key>] -> [67 02]\n"
                        + "3. ECUReset:        [02 11 01 00 00 00 00 00] -> [51 01]",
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
    private interface GuardedUdsWork {
        String run(UdsClient.FrameSource source) throws Exception;
    }

    private String runUdsWithBusGuard(Rpc rpc, int[] canIds, GuardedUdsWork work) throws Exception {
        UdsClient.FrameSource source = bus != null && bus.isStreaming()
                ? bus.frameSource()
                : UdsClient.rpcStreamSource(rpc);
        if (bus != null) bus.setUdsPaused(true);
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
            if (title.contains("Side Stand")) return R.drawable.ic_ola_side_stand;
            if (title.contains("Seat")) return R.drawable.ic_ola_trunk_closed;
            if (title.contains("Start / Stop")) return R.drawable.ic_ola_power;
            return R.drawable.ic_brake_alert;
        }
        return R.drawable.ic_testing;
    }

    private void addTestItem(LinearLayout parent, String category, int iconResId, String title, String subtitle,
                             String ecu, String actionText, String canCommand,
                             String explanation, String protocolDetails, UdsAction udsAction) {
        LinearLayout card = Ui.card(activity);
        LinearLayout topRow = Ui.row(activity);
        if (iconResId != 0) topRow.addView(Ui.sectionIcon(activity, iconResId, Ui.SURFACE_HIGH));

        LinearLayout textCol = Ui.column(activity);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = Ui.text(activity, title, 15, Ui.TEXT);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textCol.addView(tvTitle);
        topRow.addView(textCol);

        ImageView chevron = new ImageView(activity);
        chevron.setImageResource(R.drawable.ic_expand_more);
        chevron.setColorFilter(Ui.MUTED);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20));
        cp.leftMargin = Ui.dp(activity, 6);
        topRow.addView(chevron, cp);

        card.addView(topRow);

        TextView badgeStatus = createStatusPill(activity, "IDLE", Ui.DIM);
        badgeStatus.setSingleLine(true);
        badgeStatus.setVisibility(View.GONE);

        LinearLayout actionRow = Ui.row(activity);
        actionRow.setPadding(0, Ui.dp(activity, 8), 0, 0);
        actionRow.addView(Ui.note(activity, ecu));
        actionRow.addView(new View(activity), new LinearLayout.LayoutParams(Ui.dp(activity, 8), 1));
        actionRow.addView(badgeStatus);
        actionRow.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
        Button btnAction = Ui.button(activity, actionText, null);
        btnAction.setTextColor(Ui.PRIMARY);
        actionRow.addView(btnAction);
        card.addView(actionRow);

        // Expandable Details Container (Clean, concise, zero clutter)
        LinearLayout detailsContainer = Ui.column(activity);
        detailsContainer.setVisibility(View.GONE);
        detailsContainer.setPadding(0, Ui.dp(activity, 8), 0, 0);

        View div = Ui.divider(activity);
        detailsContainer.addView(div);

        TextView tvSub = Ui.note(activity, subtitle);
        tvSub.setPadding(0, Ui.dp(activity, 8), 0, 0);
        detailsContainer.addView(tvSub);
        TextView tvExp = Ui.text(activity, explanation, 12, Ui.TEXT);
        tvExp.setLineSpacing(0, 1.25f);
        tvExp.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 6));
        detailsContainer.addView(tvExp);

        // Technical Spec Box (Compact, monospace, dark surface)
        LinearLayout specBox = Ui.column(activity);
        specBox.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 8, 0));
        specBox.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 8), Ui.dp(activity, 10), Ui.dp(activity, 8));

        TextView tvEcuBadge = Ui.text(activity, "CAN COMMAND SEQUENCE (" + ecu + ")", 9, Ui.MUTED);
        tvEcuBadge.setTypeface(Typeface.DEFAULT_BOLD);
        tvEcuBadge.setLetterSpacing(0.06f);
        specBox.addView(tvEcuBadge);

        TextView tvCanRef = Ui.text(activity, canCommand, 10f, Ui.PRIMARY);
        tvCanRef.setTypeface(Typeface.MONOSPACE);
        tvCanRef.setPadding(0, Ui.dp(activity, 3), 0, 0);
        specBox.addView(tvCanRef);

        detailsContainer.addView(specBox);

        TextView tvInlineConsole = new TextView(activity);
        tvInlineConsole.setVisibility(View.GONE);
        tvInlineConsole.setTextSize(10.5f);
        tvInlineConsole.setTypeface(Typeface.MONOSPACE);
        tvInlineConsole.setTextColor(Ui.TEXT);
        tvInlineConsole.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 8, 0));
        tvInlineConsole.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 6), Ui.dp(activity, 10), Ui.dp(activity, 6));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        icLp.topMargin = Ui.dp(activity, 6);
        tvInlineConsole.setLayoutParams(icLp);
        detailsContainer.addView(tvInlineConsole);

        card.addView(detailsContainer);

        TestItemView item = new TestItemView(category, card, badgeStatus, detailsContainer, chevron,
                tvInlineConsole, btnAction, title, actionText, canCommand, udsAction);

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
        String blocker = testBlocker(target);
        if (!blocker.isEmpty()) {
            logInline(item, blocker);
            return;
        }
        Ui.dialog(activity)
                .setTitle(item.title)
                .setMessage(ecu + "\n\n" + explanation)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(item.ecuReset ? "Continue"
                                : "RESET".equals(item.actionText) ? "Run reset" : "Run test",
                        (dialog, which) -> {
                            if (item.ecuReset) {
                                showResetSlider(item, target, ecu);
                            } else {
                                executeTest(item, target);
                            }
                        })
                .show();
    }

    private void showResetSlider(TestItemView item, Rpc target, String ecu) {
        String blocker = testBlocker(target);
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

        LinearLayout content = Ui.column(activity);
        int horizontal = Ui.dp(activity, 20);
        content.setPadding(horizontal, Ui.dp(activity, 4), horizontal, Ui.dp(activity, 8));
        TextView warning = Ui.text(activity,
                "Keep the scooter parked and the charger disconnected. A positive UDS reply only "
                        + "confirms that the ECU accepted the reset request; it does not prove that "
                        + "the reboot completed.", 13, Ui.MUTED);
        warning.setLineSpacing(0, 1.2f);
        content.addView(warning);

        TextView instruction = Ui.text(activity, "Slide fully to reset " + ecu, 14, Ui.TEXT);
        instruction.setTypeface(Typeface.DEFAULT_BOLD);
        instruction.setGravity(Gravity.CENTER);
        instruction.setPadding(0, Ui.dp(activity, 18), 0, Ui.dp(activity, 4));
        content.addView(instruction);

        SeekBar slider = new SeekBar(activity);
        slider.setMax(100);
        slider.setProgress(0);
        slider.setSplitTrack(false);
        slider.setMinimumHeight(Ui.dp(activity, 56));
        slider.setProgressTintList(ColorStateList.valueOf(Ui.WARNING));
        slider.setThumbTintList(ColorStateList.valueOf(Ui.WARNING));
        content.addView(slider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 56)));

        AlertDialog dialog = Ui.dialog(activity)
                .setTitle("Confirm " + item.title)
                .setView(content)
                .setNegativeButton("Cancel", null)
                .create();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dispatched;

            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress >= 95) {
                    instruction.setText("Release to send reset");
                    instruction.setTextColor(Ui.WARNING);
                } else {
                    instruction.setText("Slide fully to reset " + ecu);
                    instruction.setTextColor(Ui.TEXT);
                }
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (dispatched) return;
                if (seekBar.getProgress() >= 95) {
                    String changedBlocker = testBlocker(target);
                    if (!changedBlocker.isEmpty() || testActionRunning || autoTestRunning) {
                        logInline(item, changedBlocker.isEmpty()
                                ? "Another vehicle test is already running." : changedBlocker);
                        dialog.dismiss();
                        return;
                    }
                    dispatched = true;
                    dialog.dismiss();
                    executeTest(item, target);
                } else {
                    ObjectAnimator.ofInt(seekBar, "progress", seekBar.getProgress(), 0)
                            .setDuration(180).start();
                }
            }
        });
        dialog.show();
    }

    private void executeTest(TestItemView item, Rpc target) {
        if (testActionRunning || autoTestRunning) return;
        String blocker = testBlocker(target);
        if (!blocker.isEmpty()) {
            logInline(item, blocker);
            return;
        }
        testActionRunning = true;
        updateActionButtons(true);
        item.statusBadge.setVisibility(View.VISIBLE);
        item.statusBadge.setText(item.udsAction != null ? "UNLOCKING" : "SENDING");
        item.statusBadge.setTextColor(Ui.WARNING);
        logInline(item, item.udsAction != null
                ? "Starting " + item.title + "…"
                : "Sending " + item.title + "…");
        conn.run(rpc -> {
            if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
            requireStationary(target);
            if (item.udsAction != null) {
                return item.udsAction.run(rpc, msg -> ui.post(() -> {
                    logInline(item, msg);
                    logConsole(item.title + " · " + msg);
                }));
            }
            return rpc.shell(item.canCommand, 12000);
        }, (value, error) -> {
            if (error != null) {
                item.statusBadge.setText("FAILED");
                item.statusBadge.setTextColor(Ui.ERROR);
            } else {
                item.statusBadge.setText(item.udsAction != null ? "ACCEPTED" : "SENT");
                item.statusBadge.setTextColor(Ui.PRIMARY);
            }
            String result;
            if (error != null) {
                result = error.getMessage();
            } else if (item.udsAction != null) {
                result = (value == null || value.trim().isEmpty()) ? "Confirmed" : value.trim();
            } else {
                result = "Dispatched · ECU response unverified";
                if (value != null && !value.trim().isEmpty()) result += "\n" + value.trim();
            }
            logInline(item, result);
            logConsole(item.title + " · " + result);
            testActionRunning = false;
            updateActionButtons(testBlocker(conn.rpc()).isEmpty());
        });
    }

    private void logInline(TestItemView item, String message) {
        item.tvInlineConsole.setVisibility(View.VISIBLE);
        String ts = timeFmt.format(new Date());
        String current = item.tvInlineConsole.getText().toString();
        String entry = "[" + ts + "] " + message;
        String[] lines = current.split("\n");
        StringBuilder sb = new StringBuilder();
        sb.append(entry).append("\n");
        for (int i = 0; i < Math.min(lines.length, 8); i++) {
            if (!lines[i].trim().isEmpty() && !lines[i].startsWith("Ready. Tap")) {
                sb.append(lines[i]).append("\n");
            }
        }
        item.tvInlineConsole.setText(sb.toString().trim());
        item.tvInlineConsole.setTextColor(Ui.TEXT);
    }

    private void logConsole(String line) {
        String ts = timeFmt.format(new Date());
        String current = tvConsoleLog.getText().toString();
        String entry = "[" + ts + "] " + line;
        String[] lines = current.split("\n");
        StringBuilder sb = new StringBuilder();
        sb.append(entry).append("\n");
        for (int i = 0; i < Math.min(lines.length, 12); i++) {
            if (!lines[i].trim().isEmpty()) {
                sb.append(lines[i]).append("\n");
            }
        }
        tvConsoleLog.setText(sb.toString().trim());
    }

    // -------------------------------------------------------------------------
    // Automated Self-Test Wizard
    // -------------------------------------------------------------------------

    private void confirmSequence() {
        Rpc target = conn.rpc();
        if (testActionRunning || autoTestRunning || !testBlocker(target).isEmpty()) return;
        Ui.dialog(activity)
                .setTitle("Run automated checks?")
                .setMessage("The sequence sends checks to the VCU, BMS and MCU and briefly pulses the front running lamp.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Run checks", (dialog, which) -> runAutomatedSelfTest(target))
                .show();
    }

    private void runAutomatedSelfTest(Rpc target) {
        if (autoTestRunning || testActionRunning) return;
        if (!testBlocker(target).isEmpty()) return;

        autoTestRunning = true;
        testActionRunning = true;
        updateActionButtons(true);
        btnAutoTest.setText("TESTING...");
        btnAutoTest.setTextColor(Ui.WARNING);
        logConsole("=== STARTING 6-STEP AUTOMATED VEHICLE HEALTH TEST ===");

        new Thread(() -> {
            try {
                // Step 1: SOM System Info
                ui.post(() -> logConsole("[1/6] Querying Smart Module Serial & Kernel..."));
                requireStationary(target);
                String som = target.getprop("ro.serialno", 4000);
                ui.post(() -> logConsole("  SOM serial: " + (som.isEmpty() ? "Unavailable" : "Received")));
                Thread.sleep(600);

                // Step 2: VCU CAN Diagnostic Link
                ui.post(() -> logConsole("[2/6] Sending VCU check (0x786)..."));
                requireStationary(target);
                target.shell("cansend vcan0 786#023E000000000000", 4000);
                ui.post(() -> logConsole("  VCU check sent · response unverified"));
                Thread.sleep(600);

                // Step 3: BMS Health & Balancing Status
                ui.post(() -> logConsole("[3/6] Sending BMS check (0x78E)..."));
                requireStationary(target);
                target.shell("cansend vcan0 78E#023E000000000000", 4000);
                ui.post(() -> logConsole("  BMS check sent · response unverified"));
                Thread.sleep(600);

                // Step 4: MCU Inverter Channel
                ui.post(() -> logConsole("[4/6] Verifying Motor Inverter Channel (0x7A6)..."));
                requireStationary(target);
                target.shell("cansend vcan0 7A6#023E000000000000", 4000);
                ui.post(() -> logConsole("  MCU check sent · response unverified"));
                Thread.sleep(600);

                // Step 5: SOM Loopback Verification
                ui.post(() -> logConsole("[5/6] Sending smart-module check..."));
                requireStationary(target);
                target.shell("cansend vcan0 786#043101BF02000000", 4000);
                ui.post(() -> logConsole("  Smart-module check sent · response unverified"));
                Thread.sleep(600);

                // Step 6: Locate & Audible Horn Pulse
                ui.post(() -> logConsole("[6/6] Sending front running lamp pulse..."));
                requireStationary(target);
                target.shell("cansend vcan0 786#0210030000000000; cansend vcan0 786#052F040503010000; sleep 1; cansend vcan0 786#042F040500000000", 4000);
                ui.post(() -> logConsole("  Lamp pulse sent · response unverified"));

                ui.post(() -> {
                    logConsole("Sequence dispatched. ECU responses were unverified.");
                    btnAutoTest.setText("Review automated test");
                    btnAutoTest.setTextColor(Ui.PRIMARY);
                    autoTestRunning = false;
                    testActionRunning = false;
                    updateActionButtons(testBlocker(conn.rpc()).isEmpty());
                });
            } catch (Exception e) {
                ui.post(() -> {
                    logConsole("AUTO TEST ABORTED: " + e.getMessage());
                    btnAutoTest.setText("Review automated test");
                    btnAutoTest.setTextColor(Ui.ERROR);
                    autoTestRunning = false;
                    testActionRunning = false;
                    updateActionButtons(testBlocker(conn.rpc()).isEmpty());
                });
            }
        }).start();
    }

    // -------------------------------------------------------------------------
    // UI Helpers
    // -------------------------------------------------------------------------

    private TextView createStatusPill(Activity a, String text, int color) {
        TextView v = new TextView(a);
        v.setText(text);
        v.setTextSize(10);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        v.setTextColor(color);
        v.setBackground(Ui.round(a, Ui.SURFACE_HIGH, 8, 0));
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
        final Button actionButton;
        final String title;
        final String actionText;
        final String canCommand;
        final UdsAction udsAction;
        final boolean ecuReset;

        TestItemView(String category, LinearLayout card, TextView statusBadge,
                     LinearLayout detailsContainer, ImageView chevron,
                     TextView tvInlineConsole, Button actionButton, String title, String actionText,
                     String canCommand, UdsAction udsAction) {
            this.category = category;
            this.card = card;
            this.statusBadge = statusBadge;
            this.detailsContainer = detailsContainer;
            this.chevron = chevron;
            this.tvInlineConsole = tvInlineConsole;
            this.actionButton = actionButton;
            this.title = title;
            this.actionText = actionText;
            this.canCommand = canCommand;
            this.udsAction = udsAction;
            this.ecuReset = udsAction != null && "RESET".equals(actionText);
        }
    }
}
