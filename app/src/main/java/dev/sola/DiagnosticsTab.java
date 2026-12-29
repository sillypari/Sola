/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:2769C1810D | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.sola.core.CellReadings;
import dev.sola.core.Live;
import dev.sola.core.UdsClient;

/** Live telemetry organized by vehicle system. */
public final class DiagnosticsTab implements Tab, Bus.Listener {

    private final MainActivity activity;
    private final Context ctx;
    private final Conn conn;
    private final Bus bus;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ParameterCatalog catalog;

    private View root;
    private final Live.Snapshot emptySnapshot = new Live.Snapshot();

    private PanelDeck deck;
    private final java.util.EnumMap<VehicleSystem, PanelDeck.Page> systemPages =
            new java.util.EnumMap<>(VehicleSystem.class);
    // SOLA-PROV:2769C1810D | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private PanelDeck.Page signalsPage;
    private PanelDeck.Page chargerPage;
    private PanelDeck.Page firmwarePage;
    private CellVoltageCard cellVoltage;
    private TextView telemetryState;
    private TextView tvResistance;
    private Ui.Kv cellSpread;
    private Ui.Kv lamps, packPower;
    private Ui.Kv moveOs, mcuHardware, displaySw, wifiSw, bleFw;
    private View motorOutputCard;

    // 3. 8-Point Battery Pack Thermal Heatmap
    private ImageView thermalHeaderIcon;
    private ImageView batterySummaryIcon;
    private ImageView motorTempIcon;
    private TextView tvThermalCore;
    private final TextView[] tvPackThermistor = new TextView[6];
    private TextView tvPduTemp;
    private TextView tvPduTemp2;
    private TextView tvPduDelta;
    private TextView tvBalancingResistorTemp;
    private TextView badgeThermalSpread;
    private TextView badgeThermalVerdict;

    // 4. Battery Energy, Health & Cycles
    private TextView tvEnergySoh;
    private TextView tvEnergySoc;
    private TextView tvEnergyCycleKwh;
    private TextView tvEnergyPackV;
    private TextView tvEnergyBusV;
    private TextView tvEnergyCurrentA;
    private TextView tvSummarySoc;
    private TextView tvSummaryPower;
    private TextView tvSummaryPackV;
    private TextView tvSummaryPackA;
    private TextView tvSummarySpread;
    private TextView tvSummaryMaxCell;
    private TextView tvSummaryMaxCellChip;
    private TextView tvSummaryMinCell;
    private TextView tvSummaryMinCellChip;
    private TextView tvSummaryRdc;
    private TextView tvSummaryMeanCell;

    // 5. BMS Safe Operating Envelope
    private TextView badgeContactor;
    private TextView tvMaxDischargeCurrent;
    private TextView tvMaxChargeCurrent;
    private TextView tvMaxDischargePower;
    private TextView tvMaxRegenPower;
    private TextView tvChargeCutoffVolt;
    private TextView tvAvailableCapacity;

    // 6. Motor & Powertrain Telemetry
    private TextView tvThrottle;
    private TextView tvMotorRpm;
    private TextView tvMotorTorque;
    private TextView tvMotorCurrent;
    // SOLA-PROV:2769C1810D | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private TextView tvMcuVoltage;
    private TextView tvMcuTemp;
    private TextView tvMotorTemp;
    private TextView tvMotorFreq;

    // 7. Auxiliary 12V & Chassis Power Rails
    private TextView badgeAuxCharging;
    private TextView tvDcdcVolt;
    private TextView tvAuxStatus;
    private TextView tvAuxDrain;
    private TextView tvPgood3v8;
    private TextView tvPgood5v0;
    private TextView tvPgood3v3;
    private TextView tvBrakePadWear;

    // 8. Charger & Session Telemetry
    private TextView badgeChargerStatus;
    private TextView tvChargeRate;
    private TextView tvSessionKwh;
    private TextView tvSessionAh;
    private TextView tvTotalChargeTime;
    private TextView tvTimeTo80;
    private TextView tvTimeTo100;
    private TextView tvFcTimeTo80;
    private TextView tvFcTimeTo100;

    // 9. Controls, Sensors & Safety Interlocks
    private TextView tvFrontBrake;
    private TextView tvRearBrake;
    private TextView tvBrakeRegen;
    private TextView tvStandStatus;
    private TextView tvSeatStatus;
    private TextView tvLockStatus;
    private TextView tvFallState;
    private TextView tvTowState;
    private TextView tvHillHold;
    private TextView tvRegenStatus;
    private TextView tvLeftBrakeCutoff;
    private TextView tvRightBrakeCutoff;

    private HandlebarCard handlebar;
    // 11. Battery Lifetime Analytics
    private TextView tvLifetimeCycles;
    private TextView tvMaxDevCharge;
    private TextView tvMaxDevDischarge;
    private TextView tvBalancingEvents;
    private TextView tvBalancingDuration;

    // 12. Advanced Diagnostics (Collapsible)
    private TextView btnToggleAdvanced;

    private TextView tvThrottle2;
    private TextView tvIdleCount;
    private TextView tvDriveStartCount;
    private TextView tvRotorAngle;
    private TextView tvPositionCounter;

    private TextView tvAcceleration;
    private TextView tvInclination;
    private TextView tvGradientAxes;
    private TextView tvGyroAngle;
    private TextView tvAmbientLight;

    private TextView tvMbmsFw;
    private TextView tvBmsBl;
    private TextView tvMcuFw;
    private TextView tvVcuFw;
    private TextView tvVcuBl;
    private TextView tvHuFw;
    private TextView tvHuBl;
    private TextView tvTcuSw;
    private TextView tvVehicleSw;
    private TextView tvBmsHwVariant;
    private TextView tvBmsDipVariant;
    private TextView tvBoostCharger;

    // 7b. Dedicated Charger Page (Slow Charger, Hypercharger, Hardware Sense)
    private TextView badgeSlowCharger;
    private TextView tvScConnected;
    private TextView tvScPlugged;
    private TextView tvScMode;
    private TextView tvScFaultCode;
    private TextView tvScAvailV;
    private TextView tvScAvailA;
    private TextView tvScFaults;
    private TextView tvScSerial;
    private TextView tvScMfg;
    private TextView tvScFwHw;
    private TextView tvScBl;

    private TextView badgeHyperCharger;
    private TextView tvFcOutV;
    private TextView tvFcOutA;
    private TextView tvFcAvailPwr;
    private TextView tvFcRemTime;
    private TextView tvFcRatedV;
    private TextView tvFcAvailA;
    private TextView tvFcLimitV;
    private TextView tvFcProtocol;
    private TextView tvFcReady;
    private TextView tvFcEstop;
    private TextView tvFcWaitStop;
    private TextView tvFcFaults;
    private TextView tvFcVoltCtrl;
    private TextView tvFcBilling;

    private TextView tvSenseFc12v;
    private TextView tvSenseFcContactor;
    private TextView tvSenseCpw12v;
    private TextView tvSenseCpwV;
    private TextView tvCmdFcTrx;
    private TextView tvCmdCpw;
    private TextView tvCmdFcContPos;
    private TextView tvCmdFcContNeg;
    private TextView tvPinAuxChg;
    private TextView tvPinPlugSense;
    private TextView tvFrontBrakeV;
    private TextView tvRearBrakeV;
    private TextView tvHardBrakes;
    private TextView tvHillHoldCount;
    private TextView tvMcuRails;
    private TextView tvMcu3v3;
    private TextView tvMcuCanTxErr;
    private TextView tvMcuCanFail;
    private TextView tvMilLamp;
    private TextView tvAccidentRecov;
    private TextView tvTamperWake;
    private TextView tvEsclStatus;
    private TextView tvBmsResetInfo;
    private TextView tvVcuResetInfo;
    private TextView tvDiagnosticActivity;
    private TextView tvAfeDebugInfo;
    private TextView tvAfeStatusRow;

    // 2b. Passive Balancing (Embedded inside 14-Series Card)
    private TextView tvBalChargerMode;
    private TextView tvBalBleedPower;
    private TextView tvBalCardResTemp;

    // 13. Complete 199-Signal Telemetry Catalog
    private LinearLayout catalogSection;
    private LinearLayout catalogRowsContainer;
    private TextView tvCatalogCountBadge;
    private String signalQuery = "";
    private String selectedCategory = "ALL";
    private static final int CATALOG_BATCH_SIZE = 40;
    private final List<View> catalogItemViews = new ArrayList<>();
    private final List<ParameterCatalog.Item> catalogFilteredItems = new ArrayList<>();
    private int catalogRendered;
    private boolean appendingCatalog;
    private android.widget.ScrollView catalogScroll;

    public DiagnosticsTab(MainActivity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.ctx = activity;
        this.conn = conn;
        this.bus = bus;
        this.catalog = ParameterCatalog.get(ctx);
    }

    @Override
    public View view() {
        if (root == null) {
            root = buildView();
        }
        return root;
    }

    @Override
    public void onShow() {
        if (bus != null) {
            bus.attach(this);
            renderFromSnapshot();
        }
    }

    @Override
    public void onHide() {
        if (bus != null) {
            bus.detach(this);
        }
    }

    @Override
    public void onTick(Live.Snapshot s) {
        if (s == null) return;
        ui.post(() -> updateUi(s));
    }

    private void openSystem(VehicleSystem system) {
        PanelDeck.Page page = systemPages.get(system);
        deck.open(page);
        renderFromSnapshot();
        if (system == VehicleSystem.BATTERY) {
            page.scroll.scrollTo(0, 0);
            if (cellVoltage != null) cellVoltage.playWaveSettle();
        }
    }

    void openCellSpread() {
        PanelDeck.Page battery = systemPages.get(VehicleSystem.BATTERY);
        deck.open(battery);
        renderFromSnapshot();
        battery.scroll.post(() -> {
            if (!deck.showing(battery) || cellVoltage == null) return;
            battery.scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    battery.scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (deck.showing(battery)) {
                        int y = 0;
                        View cursor = cellVoltage.view;
                        while (cursor != null && cursor != battery.scroll) {
                            y += cursor.getTop();
                            android.view.ViewParent parent = cursor.getParent();
                            cursor = parent instanceof View ? (View) parent : null;
                        }
                        battery.scroll.smoothScrollTo(0, Math.max(0, y - Ui.dp(ctx, 8)));
                        cellVoltage.playWaveSettle();
                    }
                    return true;
                }
            });
            battery.scroll.requestLayout();
        });
    }

    void openMotorOutput() {
        PanelDeck.Page motor = systemPages.get(VehicleSystem.MOTOR);
        deck.open(motor);
        renderFromSnapshot();
        motor.scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                motor.scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                if (deck.showing(motor)) {
                    int top = motorOutputCard == null ? 0 : motorOutputCard.getTop();
                    motor.scroll.scrollTo(0, top);
                }
                return true;
            }
        });
    }

    void openCharging() {
        if (chargerPage == null) return;
        deck.open(chargerPage);
        renderFromSnapshot();
        chargerPage.scroll.scrollTo(0, 0);
    }

    void openFirmware() {
        if (firmwarePage == null) return;
        deck.open(firmwarePage);
        renderFromSnapshot();
        firmwarePage.scroll.scrollTo(0, 0);
    }

    private void renderFromSnapshot() {
        Live.Snapshot snapshot = conn.ready() ? bus.snapshot() : null;
        updateUi(snapshot == null ? emptySnapshot : snapshot);
    }

    @Override
    public boolean onBack() {
        return deck != null && deck.back();
    }

    private View buildView() {
        deck = new PanelDeck(ctx, activity::onBackPressed);
        telemetryState = Ui.text(ctx, "", 12.5f, Ui.WARNING);
        telemetryState.setTypeface(Ui.uiMedium(telemetryState.getContext()));
        telemetryState.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 10));
        telemetryState.setBackground(Ui.round(ctx, Ui.alpha(Ui.WARNING, Ui.isDarkTheme() ? 0x1E : 0x18), 14, 0));
        telemetryState.setVisibility(View.GONE);
        deck.home.add(telemetryState);
        Ui.RouteGroup powertrain = deck.home.group("Powertrain");
        Ui.RouteGroup electronics = deck.home.group("Vehicle Electronics");
        chargerPage = deck.page("Charger");
        for (VehicleSystem system : VehicleSystem.values()) {
            if (system == VehicleSystem.HEAD_UNIT) continue;
            PanelDeck.Page page = deck.page(system.title);
            systemPages.put(system, page);
            Ui.RouteGroup group = system.inPowertrain() ? powertrain : electronics;
            group.link(system.icon, system.title, "", () -> openSystem(system));
            if (system == VehicleSystem.BATTERY) {
                powertrain.link(R.drawable.ic_charger, "Charger", "", () -> {
                    deck.open(chargerPage);
                    renderFromSnapshot();
                });
            }
        }
        PanelDeck.Page battery = systemPages.get(VehicleSystem.BATTERY);
        PanelDeck.Page motor = systemPages.get(VehicleSystem.MOTOR);
        PanelDeck.Page controls = systemPages.get(VehicleSystem.CONTROLS);
        PanelDeck.Page auxiliary = systemPages.get(VehicleSystem.AUXILIARY);
        firmwarePage = deck.page("Firmware & Resets");
        deck.home.group("Service").link(R.drawable.ic_firmware, "Firmware & Resets",
                "", () -> deck.open(firmwarePage));
        signalsPage = deck.page("Search Signals");
        deck.home.group("Reference").link(R.drawable.ic_search, "Search Signals",
                "", () -> {
                    deck.open(signalsPage);
                    if (catalogFilteredItems.isEmpty()) filterCatalog();
                });

        cellVoltage = new CellVoltageCard(activity);

        LinearLayout batterySummary = Ui.card(ctx);
        batterySummaryIcon = Ui.sectionIcon(ctx, R.drawable.ic_khola_battery_empty, Ui.SURFACE_HIGH);
        batterySummary.addView(Ui.cardHeader(ctx, batterySummaryIcon, "Battery Summary", null));
        LinearLayout summaryRow1 = Ui.row(ctx);
        LinearLayout summarySoc = createMetricTile("State of Charge", Ui.DASH, Ui.PRIMARY);
        tvSummarySoc = (TextView) summarySoc.getChildAt(1);
        attachTooltip(summarySoc, "Battery State of Charge", "BMS", "Pack_SOC_00", "0x11C",
                "0% - 100%", "Remaining usable state of charge reported by the Battery Management System.");
        LinearLayout summaryPower = createMetricTile("Pack Power", Ui.DASH, Ui.TEXT);
        tvSummaryPower = (TextView) summaryPower.getChildAt(1);
        attachTooltip(summaryPower, "Live Pack Power", "BMS", "Computed (V × A)", "0x1A8 / 0x140",
                "Regen - Peak kW", "Instantaneous electrical power computed from measured pack voltage and current.");
        summaryRow1.addView(summarySoc);
        addGridDivider(summaryRow1);
        summaryRow1.addView(summaryPower);
        batterySummary.addView(summaryRow1);

        LinearLayout summaryRow2 = Ui.row(ctx);
        summaryRow2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout summaryVoltage = createMetricTile("Pack Voltage", Ui.DASH, Ui.TEXT);
        tvSummaryPackV = (TextView) summaryVoltage.getChildAt(1);
        attachTooltip(summaryVoltage, "Battery Pack Voltage", "BMS", "BMS00_Battery_Pack_Voltage_Measured", "0x1A8",
                "42.0 V - 58.8 V", "Measured total terminal voltage across all 14 series cell groups.");
        LinearLayout summaryCurrent = createMetricTile("Pack Current", Ui.DASH, Ui.TEXT);
        tvSummaryPackA = (TextView) summaryCurrent.getChildAt(1);
        attachTooltip(summaryCurrent, "Battery Pack Current", "BMS", "Battery_Current_00", "0x140",
                "Charge - Discharge A", "Live pack current (+ charging/regen, − discharging).");
        summaryRow2.addView(summaryVoltage);
        addGridDivider(summaryRow2);
        summaryRow2.addView(summaryCurrent);
        batterySummary.addView(summaryRow2);

        LinearLayout summaryRow3 = Ui.row(ctx);
        summaryRow3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout summaryMean = createMetricTile("Mean Cell", Ui.DASH, Ui.TEXT);
        tvSummaryMeanCell = (TextView) summaryMean.getChildAt(1);
        attachTooltip(summaryMean, "Mean Cell Voltage", "BMS", "Computed (14S mean)", "0x1A5–0x1AA",
                "3.00 V - 4.20 V", "Arithmetic average voltage across all fresh 14S cell group readings.");
        LinearLayout summarySpread = createMetricTile("Cell Spread", Ui.DASH, Ui.MUTED);
        tvSummarySpread = (TextView) summarySpread.getChildAt(1);
        attachTooltip(summarySpread, "Pack Cell Spread", "BMS", "Computed (Max − Min)", "0x1A5–0x1AA",
                "< 30 mV healthy", "Voltage difference between the highest and lowest fresh cell groups. Compare at matching SOC and load.");
        summaryRow3.addView(summaryMean);
        addGridDivider(summaryRow3);
        summaryRow3.addView(summarySpread);
        batterySummary.addView(summaryRow3);

        LinearLayout detailsToggle = Ui.row(ctx);
        detailsToggle.setGravity(Gravity.CENTER_VERTICAL);
        detailsToggle.setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 11), Ui.dp(ctx, 4), Ui.dp(ctx, 2));
        TextView detailsLabel = Ui.text(ctx, "Pack Details", 12f, Ui.MUTED);
        detailsLabel.setTypeface(Ui.uiMedium(detailsLabel.getContext()));
        detailsToggle.addView(detailsLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView detailsChevron = new ImageView(ctx);
        detailsChevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
        detailsChevron.setColorFilter(Ui.MUTED);
        detailsChevron.setContentDescription("Show pack details");
        detailsToggle.addView(detailsChevron,
                new LinearLayout.LayoutParams(Ui.dp(ctx, 20), Ui.dp(ctx, 20)));
        batterySummary.addView(detailsToggle);

        LinearLayout batteryDetails = Ui.row(ctx);
        batteryDetails.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        batteryDetails.setVisibility(View.GONE);
        LinearLayout summaryMax = createMetricTile("Max Cell", Ui.DASH, Ui.WARNING);
        tvSummaryMaxCell = (TextView) summaryMax.getChildAt(1);
        tvSummaryMaxCellChip = addMetricTileContext(summaryMax, Ui.WARNING);
        attachTooltip(summaryMax, "Highest Cell Group", "BMS", "Computed (14S max)", "0x1A5–0x1AA",
                "3.00 V - 4.20 V", "Highest currently reporting series cell group voltage in the 14S pack.");
        LinearLayout summaryMin = createMetricTile("Min Cell", Ui.DASH, Ui.PRIMARY);
        tvSummaryMinCell = (TextView) summaryMin.getChildAt(1);
        tvSummaryMinCellChip = addMetricTileContext(summaryMin, Ui.PRIMARY);
        attachTooltip(summaryMin, "Lowest Cell Group", "BMS", "Computed (14S min)", "0x1A5–0x1AA",
                "3.00 V - 4.20 V", "Lowest currently reporting series cell group voltage in the 14S pack.");
        LinearLayout summaryRdc = createMetricTile("Impedance", Ui.DASH, Ui.MUTED);
        tvSummaryRdc = (TextView) summaryRdc.getChildAt(1);
        TextView rdcSpacer = addMetricTileContext(summaryRdc, Ui.DIM);
        rdcSpacer.setText(" ");
        rdcSpacer.setVisibility(View.INVISIBLE);
        int detailMinH = Ui.dp(ctx, 74);
        summaryMax.setMinimumHeight(detailMinH);
        summaryMin.setMinimumHeight(detailMinH);
        summaryRdc.setMinimumHeight(detailMinH);
        attachTooltip(summaryRdc, "Pack DC Internal Resistance", "BMS", "Computed (ΔV / ΔI)", "0x1A5–0x1AA / 0x140",
                "35 mΩ - 65 mΩ", "Apparent DC equivalent internal resistance estimated from voltage sag under current step changes.");
        batteryDetails.addView(summaryMax);
        addGridDivider(batteryDetails);
        batteryDetails.addView(summaryMin);
        addGridDivider(batteryDetails);
        batteryDetails.addView(summaryRdc);
        batterySummary.addView(batteryDetails);
        detailsToggle.setOnClickListener(v -> {
            Ui.haptic(v);
            boolean expand = batteryDetails.getVisibility() != View.VISIBLE;
            Ui.animateExpand(batterySummary, batteryDetails, detailsChevron, expand);
            detailsChevron.setContentDescription(expand ? "Hide pack details" : "Show pack details");
        });

        LinearLayout cellsCard = metricCard(R.drawable.ev_mobiledata_badge_24, "Cell Balancing");
        // Balancing measurements
        LinearLayout balKpiRow = Ui.row(ctx);
        LinearLayout kBleed = Ui.subCard(ctx, "Bleed Load", Ui.DASH, Ui.TEXT);
        tvBalBleedPower = (TextView) kBleed.getChildAt(1);
        attachTooltip(kBleed, "14R0 Bleed Heat Dissipation", "BMS", "Balancing_Status_Battery_Cell_1", "0x170",
                "~1.22 W per CH", "Total power bled across active 14.0 ohm SMD resistors on BMS PCB (~295 mA/CH at 4.13 V).");

        LinearLayout kResTemp = Ui.subCard(ctx, "Balancing Resistor", Ui.DASH, Ui.TEXT);
        tvBalCardResTemp = (TextView) kResTemp.getChildAt(1);
        attachTooltip(kResTemp, "Balancing Resistor Bank Temp", "BMS", "BMS00_Cell_Balancing_Temperature", "0x1A8",
                "20.0 °C - 60.0 °C", "Temperature of passive bleed balancing resistors on the BMS PCB.");

        balKpiRow.addView(kBleed);
        addGridDivider(balKpiRow);
        balKpiRow.addView(kResTemp);

        cellsCard.addView(balKpiRow);
        cellsCard.addView(Ui.space(ctx, 12));
        cellSpread = metric(cellsCard, "Voltage Spread");
        tvBalChargerMode = metric(cellsCard, "Charger Mode").value;

        // 3. 8-Point Battery Pack Thermal Heatmap Card (Assimilating Factory App)
        LinearLayout thermalCard = Ui.card(ctx);
        badgeThermalVerdict = Ui.text(ctx, Ui.DASH, 10.5f, Ui.MUTED);
        badgeThermalVerdict.setTypeface(Ui.uiSemiBold(ctx));
        badgeThermalVerdict.setLetterSpacing(0.05f);
        badgeThermalVerdict.setSingleLine(true);
        thermalHeaderIcon = Ui.sectionIcon(ctx, R.drawable.ic_temperature, Ui.SURFACE_HIGH);
        thermalCard.addView(Ui.cardHeader(ctx, thermalHeaderIcon, "Temperatures", badgeThermalVerdict));

        // Core Temp & PDU Heatsink Hero
        LinearLayout thRow1 = Ui.row(ctx);
        LinearLayout tCore = Ui.subCard(ctx, "Pack Temperature", Ui.DASH, Ui.PRIMARY);
        tvThermalCore = (TextView) tCore.getChildAt(1);
        attachTooltip(tCore, "Battery Pack Effective Temperature", "BMS", "Effective_Battery_Temperature_00", "0x160",
                "15.0 °C - 45.0 °C", "Core weighted battery temperature used by MBMS for thermal throttling.");

        LinearLayout tPdu = Ui.subCard(ctx, "PDU Temp 01", Ui.DASH, Ui.TEXT);
        tvPduTemp = (TextView) tPdu.getChildAt(1);
        attachTooltip(tPdu, "PDU Temperature 01", "BMS", "BMS00_PDU_Temperature_01", "0x1A8",
                "20.0 °C - 65.0 °C", "Operating temperature from PDU thermistor 1 (0.1 °C resolution).");

        thRow1.addView(tCore);
        addGridDivider(thRow1);
        thRow1.addView(tPdu);
        thermalCard.addView(thRow1);

        // PDU Sensor 02 & Exact Calculated Delta Row (both sensors share 0x1A8 frame)
        LinearLayout pduRow = Ui.row(ctx);
        pduRow.setPadding(0, Ui.dp(ctx, 8), 0, 0);

        LinearLayout tPdu2 = Ui.subCard(ctx, "PDU Temp 02", Ui.DASH, Ui.TEXT);
        tvPduTemp2 = (TextView) tPdu2.getChildAt(1);
        attachTooltip(tPdu2, "PDU Temperature 02", "BMS", "BMS00_PDU_Temperature_02", "0x1A8",
                "20.0 °C - 65.0 °C", "Operating temperature from PDU thermistor 2 (0.1 °C resolution).");

        LinearLayout tPduDelta = Ui.subCard(ctx, "PDU Delta", Ui.DASH, Ui.TEXT);
        tvPduDelta = (TextView) tPduDelta.getChildAt(1);
        attachTooltip(tPduDelta, "PDU Sensor Delta", "BMS", "BMS00_PDU_Temperature_01 / _02", "0x1A8",
                "0.0 °C - 5.0 °C", "Exact difference between the two PDU temperature sensors.");

        pduRow.addView(tPdu2);
        addGridDivider(pduRow);
        pduRow.addView(tPduDelta);
        thermalCard.addView(pduRow);

        // 6 Pack Thermistors Grid
        for (int r = 0; r < 3; r++) {
            LinearLayout tRow = Ui.row(ctx);
            tRow.setPadding(0, Ui.dp(ctx, 8), 0, 0);

            int t1Idx = r * 2;
            int t2Idx = r * 2 + 1;

            String canId1 = t1Idx < 4 ? "0x1A4" : "0x1A7";
            String canId2 = t2Idx < 4 ? "0x1A4" : "0x1A7";

            LinearLayout tile1 = Ui.subCard(ctx, String.format(Locale.US, "Thermistor %02d", t1Idx + 1), Ui.DASH + " °C", Ui.TEXT);
            tvPackThermistor[t1Idx] = (TextView) tile1.getChildAt(1);
            attachTooltip(tile1, "Battery Pack Temperature " + (t1Idx + 1), "BMS",
                    "BMS00_Pack_Temperature_0" + (t1Idx + 1), canId1, "15.0 °C - 45.0 °C",
                    "Individual thermistor monitoring local zone " + (t1Idx + 1) + " of the battery module.");

            LinearLayout tile2 = Ui.subCard(ctx, String.format(Locale.US, "Thermistor %02d", t2Idx + 1), Ui.DASH + " °C", Ui.TEXT);
            tvPackThermistor[t2Idx] = (TextView) tile2.getChildAt(1);
            attachTooltip(tile2, "Battery Pack Temperature " + (t2Idx + 1), "BMS",
                    "BMS00_Pack_Temperature_0" + (t2Idx + 1), canId2, "15.0 °C - 45.0 °C",
                    "Individual thermistor monitoring local zone " + (t2Idx + 1) + " of the battery module.");

            tRow.addView(tile1);
            addGridDivider(tRow);
            tRow.addView(tile2);
            thermalCard.addView(tRow);
        }

        // Balancing Resistors Temp Row
        LinearLayout thRowLast = Ui.row(ctx);
        thRowLast.setPadding(0, Ui.dp(ctx, 8), 0, 0);

        LinearLayout tBalT = Ui.subCard(ctx, "Balancing Resistors", Ui.DASH, Ui.TEXT);
        tvBalancingResistorTemp = (TextView) tBalT.getChildAt(1);
        attachTooltip(tBalT, "Balancing Resistor Bank Temp", "BMS", "BMS00_Cell_Balancing_Temperature", "0x1A8",
                "20.0 °C - 60.0 °C", "Temperature of passive bleed balancing resistors on the BMS PCB.");

        LinearLayout tSpread = Ui.subCard(ctx, "Pack Temp Spread", Ui.DASH, Ui.TEXT);
        badgeThermalSpread = (TextView) tSpread.getChildAt(1);
        attachTooltip(tSpread, "Pack Temp Spread", "BMS", "BMS00_Pack_Temperature_01–06", "0x1A4 / 0x1A7",
                "0.0 °C – 5.0 °C",
                "Live spread (max − min) across the 6 battery pack thermistors. Compare under similar charge or ride load; a growing spread can indicate uneven cooling or a hotter cell zone.");

        thRowLast.addView(tBalT);
        addGridDivider(thRowLast);
        thRowLast.addView(tSpread);
        thermalCard.addView(thRowLast);



        // 4. Battery Energy, Health & Cycles Card (Assimilating Factory App)
        LinearLayout energyCard = Ui.card(ctx);
        energyCard.addView(Ui.cardHeader(ctx, R.drawable.ic_khola_battery_outline, "Pack Readings"));

        LinearLayout enGrid1 = Ui.row(ctx);
        LinearLayout tSoh = Ui.subCard(ctx, "State of Health", Ui.DASH, Ui.POSITIVE);
        tvEnergySoh = (TextView) tSoh.getChildAt(1);
        attachTooltip(tSoh, "Battery State of Health", "BMS", "Pack_SoH", "0x150",
                "Reported value", "Health indicator reported by the BMS. It is not an independent capacity test performed by SOLA.");

        LinearLayout tSoc = Ui.subCard(ctx, "State of Charge", Ui.DASH, Ui.PRIMARY);
        tvEnergySoc = (TextView) tSoc.getChildAt(1);
        attachTooltip(tSoc, "Battery State of Charge", "BMS", "Pack_SOC_00", "0x11C",
                "10 % - 100 %", "High-precision state of charge (0.01% resolution) from BMS Coulomb counting.");

        enGrid1.addView(tSoc);
        addGridDivider(enGrid1);
        enGrid1.addView(tSoh);
        energyCard.addView(enGrid1);

        LinearLayout enGrid4 = Ui.row(ctx);
        enGrid4.setPadding(0, Ui.dp(ctx, 8), 0, 0);

        LinearLayout tPackV = Ui.subCard(ctx, "Pack Voltage", Ui.DASH, Ui.PRIMARY);
        tvEnergyPackV = (TextView) tPackV.getChildAt(1);
        attachTooltip(tPackV, "Battery Pack Measured Voltage", "BMS", "BMS00_Battery_Pack_Voltage_Measured", "0x1A8",
                "42.0 V - 58.8 V", "Direct total terminal voltage across the 14S lithium-ion battery stack.");

        LinearLayout tBusV = Ui.subCard(ctx, "DC Link Voltage", Ui.DASH, Ui.TEXT);
        tvEnergyBusV = (TextView) tBusV.getChildAt(1);
        attachTooltip(tBusV, "Bus Voltage", "BMS", "Bus_Voltage_00", "0x150",
                "42.0 V - 58.8 V", "DC link capacitor bus voltage measured at inverter input terminals.");

        enGrid4.addView(tPackV);
        addGridDivider(enGrid4);
        enGrid4.addView(tBusV);
        energyCard.addView(enGrid4);
        energyCard.addView(Ui.space(ctx, 12));
        tvEnergyCurrentA = metric(energyCard, "Pack Current").inset(12).value;
        packPower = metric(energyCard, "Pack Power").inset(12);
        tvResistance = metric(energyCard, "Pack DC Resistance").inset(12).value;



        // 5. BMS Safe Operating Envelope Card
        LinearLayout bmsEnvCard = Ui.card(ctx);
        badgeContactor = Ui.pin(ctx, Ui.DASH, Ui.MUTED);
        bmsEnvCard.addView(Ui.cardHeader(ctx, R.drawable.front_hand_24, "Operating Limits", badgeContactor));

        LinearLayout eGrid1 = Ui.row(ctx);
        LinearLayout tDisA = Ui.subCard(ctx, "Discharge Current", Ui.DASH, Ui.TEXT);
        tvMaxDischargeCurrent = (TextView) tDisA.getChildAt(1);
        attachTooltip(tDisA, "Max Discharge Current Limit", "BMS", "Overall_Discharge_current_limit", "0x121",
                "0 A - 180 A", "Continuous safe discharge current limit enforced by MBMS based on cell temperature.");

        LinearLayout tChgA = Ui.subCard(ctx, "Charge Current", Ui.DASH, Ui.TEXT);
        tvMaxChargeCurrent = (TextView) tChgA.getChildAt(1);
        attachTooltip(tChgA, "Max Charge Current Limit", "BMS", "Overall_Charge_current_limit", "0x121",
                "0 A - 40 A", "Maximum allowable charging current accepted by BMS from slow or fast charger.");

        eGrid1.addView(tDisA);
        addGridDivider(eGrid1);
        eGrid1.addView(tChgA);
        bmsEnvCard.addView(eGrid1);

        LinearLayout eGrid2 = Ui.row(ctx);
        eGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tDisKw = Ui.subCard(ctx, "Discharge Power", Ui.DASH, Ui.TEXT);
        tvMaxDischargePower = (TextView) tDisKw.getChildAt(1);
        attachTooltip(tDisKw, "Max Discharge Power Limit", "BMS", "Overall_Discharge_Power_Limit", "0x121",
                "0 kW - 8.5 kW", "Instantaneous maximum powertrain power envelope allowed for motor inverter.");

        LinearLayout tRegKw = Ui.subCard(ctx, "Regen Power Limit", Ui.DASH, Ui.TEXT);
        tvMaxRegenPower = (TextView) tRegKw.getChildAt(1);
        attachTooltip(tRegKw, "Max Regen Power Limit", "BMS", "Overall_Regen_Power_Limit", "0x121",
                "0 kW - 2.5 kW", "Maximum regenerative kinetic braking power envelope allowed to recharge pack.");

        eGrid2.addView(tDisKw);
        addGridDivider(eGrid2);
        eGrid2.addView(tRegKw);
        bmsEnvCard.addView(eGrid2);

        LinearLayout eGrid3 = Ui.row(ctx);
        eGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tCutV = Ui.subCard(ctx, "Cutoff Voltage", Ui.DASH, Ui.TEXT);
        tvChargeCutoffVolt = (TextView) tCutV.getChildAt(1);
        attachTooltip(tCutV, "Charge Cutoff Voltage Limit", "BMS", "Overall_Charge_Voltage_limit", "0x120",
                "57.8 V - 58.8 V", "Upper hardware protection voltage limit terminating pack charging.");

        LinearLayout tAvailCap = Ui.subCard(ctx, "Available Capacity", Ui.DASH, Ui.PRIMARY);
        tvAvailableCapacity = (TextView) tAvailCap.getChildAt(1);
        attachTooltip(tAvailCap, "Min Cell Capacity Est.", "BMS", "Available_Capacity_00", "0x150",
                "0 % - 100 %", "Lowest per-cell capacity estimate updated while charging near 4.09 V (not pack SoC or range).");

        eGrid3.addView(tCutV);
        addGridDivider(eGrid3);
        eGrid3.addView(tAvailCap);
        bmsEnvCard.addView(eGrid3);



        // 6. Battery Lifetime Analytics Card (Grouped with High-Voltage Pack Architecture)
        LinearLayout lifeCard = Ui.card(ctx);
        lifeCard.addView(Ui.cardHeader(ctx, R.drawable.ic_battery_health, "Battery Lifetime"));

        LinearLayout lGrid1 = Ui.row(ctx);
        LinearLayout tLifeCyc = Ui.subCard(ctx, "Charge Cycles", Ui.DASH, Ui.TEXT);
        tvLifetimeCycles = (TextView) tLifeCyc.getChildAt(1);
        attachTooltip(tLifeCyc, "Lifetime Charge Cycles", "BMS", "Cycle_Number", "0x6D8",
                "0 - 2000 Cycles", "Lifetime equivalent full charge cycles recorded in BMS non-volatile memory.");

        lGrid1.addView(tLifeCyc);
        lifeCard.addView(lGrid1);

        LinearLayout lGrid2 = Ui.row(ctx);
        lGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tDevChg = Ui.subCard(ctx, "Max Spread (Chg)", Ui.DASH, Ui.TEXT);
        tvMaxDevCharge = (TextView) tDevChg.getChildAt(1);
        attachTooltip(tDevChg, "Max Cell Spread in Charge", "BMS", "Max_Cell_Deviation_Observed_during_Charge", "0x6E2",
                "0 mV - 60 mV", "Worst cell voltage deviation recorded during battery charging.");

        LinearLayout tDevDis = Ui.subCard(ctx, "Max Spread (Dis)", Ui.DASH, Ui.TEXT);
        tvMaxDevDischarge = (TextView) tDevDis.getChildAt(1);
        attachTooltip(tDevDis, "Max Cell Spread in Discharge", "BMS", "Max_Cell_Deviation_Observed_during_Discharge", "0x6E2",
                "0 mV - 80 mV", "Worst cell voltage deviation recorded during full-throttle acceleration.");

        lGrid2.addView(tDevChg);
        addGridDivider(lGrid2);
        lGrid2.addView(tDevDis);
        lifeCard.addView(lGrid2);

        LinearLayout lGrid3 = Ui.row(ctx);
        lGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tBalEv = Ui.subCard(ctx, "Balancing Events", Ui.DASH, Ui.TEXT);
        tvBalancingEvents = (TextView) tBalEv.getChildAt(1);
        attachTooltip(tBalEv, "Balancing Trigger Count", "BMS", "Number_of_times_balancing_started_due_to_Deviation", "0x6E4",
                "Count", "Lifetime number of times cell balancing was triggered by cell voltage deviation.");

        LinearLayout tBalDur = Ui.subCard(ctx, "Balancing Time", Ui.DASH, Ui.TEXT);
        tvBalancingDuration = (TextView) tBalDur.getChildAt(1);
        attachTooltip(tBalDur, "Total Balancing Duration", "BMS", "Total_Balancing_Duration", "0x6E4",
                "Hours", "Cumulative total hours spent equalizing cell voltages.");

        lGrid3.addView(tBalEv);
        addGridDivider(lGrid3);
        lGrid3.addView(tBalDur);
        lifeCard.addView(lGrid3);



        // 7. Charger & Session Intelligence Card (Grouped with High-Voltage Pack Architecture)
        LinearLayout chgCard = Ui.card(ctx);
        badgeChargerStatus = Ui.pin(ctx, Ui.DASH, Ui.MUTED);
        chgCard.addView(Ui.cardHeader(ctx, R.drawable.ic_charging, "Charging Session", badgeChargerStatus));

        LinearLayout cGrid1 = Ui.row(ctx);
        LinearLayout tRate = Ui.subCard(ctx, "Charge Rate", Ui.DASH, Ui.PRIMARY);
        tvChargeRate = (TextView) tRate.getChildAt(1);
        attachTooltip(tRate, "Charge Rate", "BMS", "Charging_Rate", "0x180",
                "0 - 120 %/h", "How fast the battery percentage is rising per hour.");

        LinearLayout tDuration = Ui.subCard(ctx, "Session Duration", Ui.DASH, Ui.TEXT);
        tvTotalChargeTime = (TextView) tDuration.getChildAt(1);
        attachTooltip(tDuration, "Session Duration", "BMS", "Total_Charge_Time", "0x6E0",
                "min", "How many minutes this charging session has been running.");

        cGrid1.addView(tRate);
        addGridDivider(cGrid1);
        cGrid1.addView(tDuration);
        chgCard.addView(cGrid1);

        LinearLayout cGrid2 = Ui.row(ctx);
        cGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tSessKwh = Ui.subCard(ctx, "Session Energy", Ui.DASH, Ui.TEXT);
        tvSessionKwh = (TextView) tSessKwh.getChildAt(1);
        attachTooltip(tSessKwh, "Session Energy", "BMS", "Total_Kwhr_Charged_in_the_Mode", "0x6DE",
                "Wh", "Energy put into the battery during this charging session (in watt-hours).");

        LinearLayout tSessAh = Ui.subCard(ctx, "Session Throughput", Ui.DASH, Ui.TEXT);
        tvSessionAh = (TextView) tSessAh.getChildAt(1);
        attachTooltip(tSessAh, "Session Charge (Ah)", "BMS", "Factored_Charge_Amphr", "0x6D8",
                "Ah", "Amp-hours put into the battery during this charging session (adjusted for a 10× BMS scaling bug).");

        cGrid2.addView(tSessKwh);
        addGridDivider(cGrid2);
        cGrid2.addView(tSessAh);
        chgCard.addView(cGrid2);

        LinearLayout cycleEnergy = Ui.row(ctx);
        cycleEnergy.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tCycleKwh = Ui.subCard(ctx, "Energy This Cycle", Ui.DASH, Ui.TEXT);
        tvEnergyCycleKwh = (TextView) tCycleKwh.getChildAt(1);
        attachTooltip(tCycleKwh, "Energy This Cycle", "BMS", "Kwhr_Accumulated_Current_Cycle", "0x6D8",
                "kWh", "Total energy charged since the last battery cycle started.");

        cycleEnergy.addView(tCycleKwh);
        chgCard.addView(cycleEnergy);

        LinearLayout cGrid3 = Ui.row(ctx);
        cGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tEta80 = Ui.subCard(ctx, "Slow Charge to 80%", Ui.DASH, Ui.TEXT);
        tvTimeTo80 = (TextView) tEta80.getChildAt(1);
        attachTooltip(tEta80, "Time to 80% (Home Charger)", "BMS", "Time_to_chargeSC_80", "0x190",
                "min", "Estimated minutes left to reach 80% on the portable charger.");

        LinearLayout tEta100 = Ui.subCard(ctx, "Slow Charge to 100%", Ui.DASH, Ui.TEXT);
        tvTimeTo100 = (TextView) tEta100.getChildAt(1);
        attachTooltip(tEta100, "Time to 100% (Home Charger)", "BMS", "Time_to_Full_chargeSC_00", "0x190",
                "min", "Estimated minutes left to reach 100% on the portable charger.");

        cGrid3.addView(tEta80);
        addGridDivider(cGrid3);
        cGrid3.addView(tEta100);
        chgCard.addView(cGrid3);

        LinearLayout cGrid4 = Ui.row(ctx);
        cGrid4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFc80 = Ui.subCard(ctx, "Hypercharge to 80%", Ui.DASH, Ui.PRIMARY);
        tvFcTimeTo80 = (TextView) tFc80.getChildAt(1);
        attachTooltip(tFc80, "Time to 80% (Fast Charger)", "BMS", "Time_to_chargeFC_80", "0x190",
                "min", "Estimated minutes left to reach 80% on a DC fast charger.");

        LinearLayout tFc100 = Ui.subCard(ctx, "Hypercharge to 100%", Ui.DASH, Ui.TEXT);
        tvFcTimeTo100 = (TextView) tFc100.getChildAt(1);
        attachTooltip(tFc100, "Time to 100% (Fast Charger)", "BMS", "Time_to_chargeFC_100", "0x190",
                "min", "Estimated minutes left to reach 100% on a DC fast charger.");

        cGrid4.addView(tFc80);
        addGridDivider(cGrid4);
        cGrid4.addView(tFc100);
        chgCard.addView(cGrid4);

        LinearLayout cGrid5 = Ui.row(ctx);
        cGrid5.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tBoost = Ui.subCard(ctx, "Boost Charger", Ui.DASH, Ui.TEXT);
        tvBoostCharger = (TextView) tBoost.getChildAt(1);
        attachTooltip(tBoost, "Boost Charger", "BMS", "BoostCharger_Type", "0x213",
                "Yes / No", "Shows whether the connected charger reports itself as a boost charger.");
        cGrid5.addView(tBoost);
        chgCard.addView(cGrid5);

        // 7b. Slow Charger Identity, Status & Faults Card
        LinearLayout slowChgCard = Ui.card(ctx);
        badgeSlowCharger = Ui.pin(ctx, Ui.DASH, Ui.MUTED);
        slowChgCard.addView(Ui.cardHeader(ctx, R.drawable.ic_charger, "Slow Charger", badgeSlowCharger));

        LinearLayout scRow1 = Ui.row(ctx);
        LinearLayout tScConn = Ui.subCard(ctx, "Connection State", Ui.DASH, Ui.TEXT);
        tvScConnected = (TextView) tScConn.getChildAt(1);
        attachTooltip(tScConn, "Connection State", "CHARGER", "Charger_Connected", "0x62D",
                "0 - 3", "Whether the charger is actively talking to the scooter (2 = connected, 0 = disconnected).");
        LinearLayout tScPlug = Ui.subCard(ctx, "Plugged In", Ui.DASH, Ui.TEXT);
        tvScPlugged = (TextView) tScPlug.getChildAt(1);
        attachTooltip(tScPlug, "Plugged In", "CHARGER", "Charger_Plugged_In", "0x62D",
                "Yes / No", "Yes when the charger plug is inserted into the scooter.");
        scRow1.addView(tScConn);
        addGridDivider(scRow1);
        scRow1.addView(tScPlug);
        slowChgCard.addView(scRow1);

        LinearLayout scRow2 = Ui.row(ctx);
        scRow2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tScMode = Ui.subCard(ctx, "Charger Mode", Ui.DASH, Ui.PRIMARY);
        tvScMode = (TextView) tScMode.getChildAt(1);
        attachTooltip(tScMode, "Charger Mode", "CHARGER", "Charger_Mode / Charger_Status_Signal", "0x213",
                "CC / CV / Off", "Current charging stage: CC (fast), CV (top-off), Complete, Standby, or Off.");
        LinearLayout tScFaultCode = Ui.subCard(ctx, "Fault Code", Ui.DASH, Ui.TEXT);
        tvScFaultCode = (TextView) tScFaultCode.getChildAt(1);
        attachTooltip(tScFaultCode, "Fault Code", "CHARGER", "Slow_Charger_Fault_Information", "0x213",
                "0 = OK", "0 means no fault. Higher numbers (1-3) indicate a charger error.");
        scRow2.addView(tScMode);
        addGridDivider(scRow2);
        scRow2.addView(tScFaultCode);
        slowChgCard.addView(scRow2);

        LinearLayout scRow3 = Ui.row(ctx);
        scRow3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tScV = Ui.subCard(ctx, "Available Voltage", Ui.DASH, Ui.TEXT);
        tvScAvailV = (TextView) tScV.getChildAt(1);
        attachTooltip(tScV, "Available Voltage", "CHARGER", "Charging_Voltage_Available_range", "0x213",
                "V", "Maximum voltage the portable charger can supply right now.");
        LinearLayout tScA = Ui.subCard(ctx, "Available Current", Ui.DASH, Ui.TEXT);
        tvScAvailA = (TextView) tScA.getChildAt(1);
        attachTooltip(tScA, "Available Current", "CHARGER", "Charging_Current_Available_range", "0x213",
                "A", "Maximum current the portable charger can supply right now.");
        scRow3.addView(tScV);
        addGridDivider(scRow3);
        scRow3.addView(tScA);
        slowChgCard.addView(scRow3);

        LinearLayout scRow4 = Ui.row(ctx);
        scRow4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tScFaults = Ui.subCard(ctx, "Charger Fault Flags", Ui.DASH, Ui.TEXT);
        tvScFaults = (TextView) tScFaults.getChildAt(1);
        attachTooltip(tScFaults, "Charger Fault Flags", "CHARGER", "Bits 40-48", "0x213",
                "None = OK", "Shows problems reported by the charger: short circuit, too cold or hot, low wall power, internal fault, handshake error, or message timeout.");
        scRow4.addView(tScFaults);
        slowChgCard.addView(scRow4);

        LinearLayout scRow5 = Ui.row(ctx);
        scRow5.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tScSer = Ui.subCard(ctx, "Serial Number", Ui.DASH, Ui.TEXT);
        tvScSerial = (TextView) tScSer.getChildAt(1);
        attachTooltip(tScSer, "Serial Number", "CHARGER", "Serial_Number", "0x00B",
                "Number", "Unique ID sent by the portable charger. Looks like a date and unit number on some chargers (YYMMDD + serial), though not officially confirmed.");
        LinearLayout tScMfg = Ui.subCard(ctx, "Manufacturer", Ui.DASH, Ui.TEXT);
        tvScMfg = (TextView) tScMfg.getChildAt(1);
        attachTooltip(tScMfg, "Manufacturer Code", "CHARGER", "Manufacturer_Code", "0x00B",
                "0 - 15", "Supplier ID number sent by the charger. No company-name list is published, so check your charger sticker to match it.");
        scRow5.addView(tScSer);
        addGridDivider(scRow5);
        scRow5.addView(tScMfg);
        slowChgCard.addView(scRow5);

        LinearLayout scRow6 = Ui.row(ctx);
        scRow6.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tScFwHw = Ui.subCard(ctx, "FW / HW", Ui.DASH, Ui.TEXT);
        tvScFwHw = (TextView) tScFwHw.getChildAt(1);
        attachTooltip(tScFwHw, "Firmware / Hardware Version", "CHARGER", "Firmware_version / Hardware_version", "0x00B",
                "0 - 15", "Raw revision numbers sent by the charger: first is software version, second is circuit board version. No full dotted version is sent.");
        LinearLayout tScBl = Ui.subCard(ctx, "Bootloader", Ui.DASH, Ui.TEXT);
        tvScBl = (TextView) tScBl.getChildAt(1);
        attachTooltip(tScBl, "Bootloader Version", "CHARGER", "Bootloader_version", "0x00B",
                "0 - 15", "Raw startup-code revision number sent by the charger (0-15).");
        scRow6.addView(tScFwHw);
        addGridDivider(scRow6);
        scRow6.addView(tScBl);
        slowChgCard.addView(scRow6);

        // 7c. Hypercharger (DC Fast) Card
        LinearLayout hyperChgCard = Ui.card(ctx);
        badgeHyperCharger = Ui.pin(ctx, Ui.DASH, Ui.MUTED);
        hyperChgCard.addView(Ui.cardHeader(ctx, R.drawable.ic_charging, "Hypercharger (DC Fast)", badgeHyperCharger));

        LinearLayout fcRow1 = Ui.row(ctx);
        LinearLayout tFcOutV = Ui.subCard(ctx, "Output Voltage", Ui.DASH, Ui.PRIMARY);
        tvFcOutV = (TextView) tFcOutV.getChildAt(1);
        attachTooltip(tFcOutV, "Output Voltage", "CHARGER", "Output_voltage", "0x509",
                "V", "Live DC voltage coming from the fast charger.");
        LinearLayout tFcOutA = Ui.subCard(ctx, "Output Current", Ui.DASH, Ui.PRIMARY);
        tvFcOutA = (TextView) tFcOutA.getChildAt(1);
        attachTooltip(tFcOutA, "Output Current", "CHARGER", "DC_output_current", "0x509",
                "A", "Live DC current coming from the fast charger.");
        fcRow1.addView(tFcOutV);
        addGridDivider(fcRow1);
        fcRow1.addView(tFcOutA);
        hyperChgCard.addView(fcRow1);

        LinearLayout fcRow2 = Ui.row(ctx);
        fcRow2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFcPwr = Ui.subCard(ctx, "Available Power", Ui.DASH, Ui.TEXT);
        tvFcAvailPwr = (TextView) tFcPwr.getChildAt(1);
        attachTooltip(tFcPwr, "Available Power", "CHARGER", "Available_DC_output_power", "0x509",
                "W", "Maximum power the fast charger can give right now.");
        LinearLayout tFcRem = Ui.subCard(ctx, "Remaining Time", Ui.DASH, Ui.TEXT);
        tvFcRemTime = (TextView) tFcRem.getChildAt(1);
        attachTooltip(tFcRem, "Remaining Time", "CHARGER", "Remaining_charging_time", "0x509",
                "min", "Minutes left according to the fast-charging station.");
        fcRow2.addView(tFcPwr);
        addGridDivider(fcRow2);
        fcRow2.addView(tFcRem);
        hyperChgCard.addView(fcRow2);

        LinearLayout fcRow3 = Ui.row(ctx);
        fcRow3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFcRatedV = Ui.subCard(ctx, "Rated Voltage", Ui.DASH, Ui.TEXT);
        tvFcRatedV = (TextView) tFcRatedV.getChildAt(1);
        attachTooltip(tFcRatedV, "Rated Voltage", "CHARGER", "rated_DC_output_voltage", "0x508",
                "V", "Maximum voltage the fast charger is built to output.");
        LinearLayout tFcAvailA = Ui.subCard(ctx, "Available Current", Ui.DASH, Ui.TEXT);
        tvFcAvailA = (TextView) tFcAvailA.getChildAt(1);
        attachTooltip(tFcAvailA, "Available Current", "CHARGER", "Available_DC_output_current", "0x508",
                "A", "Maximum current the fast charger can deliver right now.");
        fcRow3.addView(tFcRatedV);
        addGridDivider(fcRow3);
        fcRow3.addView(tFcAvailA);
        hyperChgCard.addView(fcRow3);

        LinearLayout fcRow4 = Ui.row(ctx);
        fcRow4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFcLimV = Ui.subCard(ctx, "Confirmed V Limit", Ui.DASH, Ui.TEXT);
        tvFcLimitV = (TextView) tFcLimV.getChildAt(1);
        attachTooltip(tFcLimV, "Confirmed Voltage Limit", "CHARGER", "Confirmed_DC_output_voltage_limit", "0x508",
                "V", "Voltage cap agreed between the scooter and the fast charger.");
        LinearLayout tFcProto = Ui.subCard(ctx, "Control Protocol", Ui.DASH, Ui.TEXT);
        tvFcProtocol = (TextView) tFcProto.getChildAt(1);
        attachTooltip(tFcProto, "Control Protocol", "CHARGER", "Control_protocol_number", "0x509",
                "Number", "Protocol version the fast charger uses to talk to the scooter.");
        fcRow4.addView(tFcLimV);
        addGridDivider(fcRow4);
        fcRow4.addView(tFcProto);
        hyperChgCard.addView(fcRow4);

        LinearLayout fcRow5 = Ui.row(ctx);
        fcRow5.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFcReady = Ui.subCard(ctx, "EVSE Ready / Status", Ui.DASH, Ui.TEXT);
        tvFcReady = (TextView) tFcReady.getChildAt(1);
        attachTooltip(tFcReady, "Station Ready / Status", "CHARGER", "EV_supply_equipment_ready / status", "0x508",
                "Yes/No · 0/1", "Whether the fast charger is ready to charge, and its active status flag.");
        LinearLayout tFcEstop = Ui.subCard(ctx, "Emergency Stop", Ui.DASH, Ui.TEXT);
        tvFcEstop = (TextView) tFcEstop.getChildAt(1);
        attachTooltip(tFcEstop, "Emergency Stop", "CHARGER", "EVSE_Emergency_Stop", "0x508",
                "Clear = OK", "Shows if the emergency stop button on the charger station is active.");
        fcRow5.addView(tFcReady);
        addGridDivider(fcRow5);
        fcRow5.addView(tFcEstop);
        hyperChgCard.addView(fcRow5);

        LinearLayout fcRow6 = Ui.row(ctx);
        fcRow6.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFcWait = Ui.subCard(ctx, "Waiting / Stop Ctrl", Ui.DASH, Ui.TEXT);
        tvFcWaitStop = (TextView) tFcWait.getChildAt(1);
        attachTooltip(tFcWait, "Waiting / Stop Control", "CHARGER", "Waiting_state_before_charging_start / EV_supply_equipment_stop_control", "0x508",
                "0 / 1", "First number: waiting to start charging. Second number: station requested a stop.");
        LinearLayout tFcFaults = Ui.subCard(ctx, "EVSE Faults", Ui.DASH, Ui.TEXT);
        tvFcFaults = (TextView) tFcFaults.getChildAt(1);
        attachTooltip(tFcFaults, "Station Faults", "CHARGER", "Charging_system_error / malfunction / incompatibility", "0x508",
                "None = OK", "Shows if the fast charger reports a system error, malfunction, or incompatible scooter.");
        fcRow6.addView(tFcWait);
        addGridDivider(fcRow6);
        fcRow6.addView(tFcFaults);
        hyperChgCard.addView(fcRow6);

        LinearLayout fcRow7 = Ui.row(ctx);
        fcRow7.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFcVCtrl = Ui.subCard(ctx, "Voltage Control", Ui.DASH, Ui.TEXT);
        tvFcVoltCtrl = (TextView) tFcVCtrl.getChildAt(1);
        attachTooltip(tFcVCtrl, "Voltage Control", "CHARGER", "Voltage_control_option", "0x510",
                "0 / 1", "Fast-charger voltage control option flag.");
        LinearLayout tFcBill = Ui.subCard(ctx, "Payment / Due", Ui.DASH, Ui.TEXT);
        tvFcBilling = (TextView) tFcBill.getChildAt(1);
        attachTooltip(tFcBill, "Payment / Due", "CHARGER", "Charger_Payment / Due_Status", "0x441 / 0x439",
                "Raw code", "Station payment notification and pending-due status codes.");
        fcRow7.addView(tFcVCtrl);
        addGridDivider(fcRow7);
        fcRow7.addView(tFcBill);
        hyperChgCard.addView(fcRow7);

        // 7d. Charger Hardware Sense & Pin States Card
        LinearLayout chgSenseCard = Ui.card(ctx);
        chgSenseCard.addView(Ui.cardHeader(ctx, R.drawable.ic_vcu_controller, "Hardware Sense"));

        LinearLayout csRow1 = Ui.row(ctx);
        LinearLayout tSenseFc12 = Ui.subCard(ctx, "12V FC Sense", Ui.DASH, Ui.TEXT);
        tvSenseFc12v = (TextView) tSenseFc12.getChildAt(1);
        attachTooltip(tSenseFc12, "12V Fast-Charger Sense", "VCU", "Sig_12V_FC_SENSE", "0x6A0",
                "Raw", "Raw 12V fast-charger sense reading on the VCU board.");
        LinearLayout tSenseFcCont = Ui.subCard(ctx, "FC Contactor Sense", Ui.DASH, Ui.TEXT);
        tvSenseFcContactor = (TextView) tSenseFcCont.getChildAt(1);
        attachTooltip(tSenseFcCont, "Contactor Supply Current", "VCU", "Current_sense_of_FC_Contactors_supply", "0x6C2",
                "mA", "Current powering the charging contactor coil (also active during slow charging on Gen 1).");
        csRow1.addView(tSenseFc12);
        addGridDivider(csRow1);
        csRow1.addView(tSenseFcCont);
        chgSenseCard.addView(csRow1);

        LinearLayout csRow2 = Ui.row(ctx);
        csRow2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tSenseCpw12 = Ui.subCard(ctx, "12V CPW Sense", Ui.DASH, Ui.TEXT);
        tvSenseCpw12v = (TextView) tSenseCpw12.getChildAt(1);
        attachTooltip(tSenseCpw12, "12V Pilot Wire Sense", "VCU", "Sig_12V_CPW_Sense", "0x6C1",
                "Raw", "Raw reading on the 12V charger control-pilot wire.");
        LinearLayout tSenseCpwV = Ui.subCard(ctx, "CPW Voltage Sense", Ui.DASH, Ui.TEXT);
        tvSenseCpwV = (TextView) tSenseCpwV.getChildAt(1);
        attachTooltip(tSenseCpwV, "Pilot Wire Voltage", "VCU", "CPW_voltage_sense", "0x6C1",
                "Raw", "Raw voltage reading on the charger control-pilot wire.");
        csRow2.addView(tSenseCpw12);
        addGridDivider(csRow2);
        csRow2.addView(tSenseCpwV);
        chgSenseCard.addView(csRow2);

        LinearLayout csRow3 = Ui.row(ctx);
        csRow3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tCmdTrx = Ui.subCard(ctx, "FC CAN TRX Standby", Ui.DASH, Ui.TEXT);
        tvCmdFcTrx = (TextView) tCmdTrx.getChildAt(1);
        attachTooltip(tCmdTrx, "Fast-Charger CAN Chip", "VCU", "FC_CAN_TRX_Standby_command", "0x6BF",
                "Standby / Active", "Shows if the scooter's fast-charger CAN chip is sleeping or awake.");
        LinearLayout tCmdCpw = Ui.subCard(ctx, "CPW Output", Ui.DASH, Ui.TEXT);
        tvCmdCpw = (TextView) tCmdCpw.getChildAt(1);
        attachTooltip(tCmdCpw, "Pilot Wire Output", "VCU", "Control_Pilot_Wire_CPW", "0x6BF",
                "On / Off", "Whether the scooter is turning on the control-pilot signal for a charger.");
        csRow3.addView(tCmdTrx);
        addGridDivider(csRow3);
        csRow3.addView(tCmdCpw);
        chgSenseCard.addView(csRow3);

        LinearLayout csRow4 = Ui.row(ctx);
        csRow4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tCmdPos = Ui.subCard(ctx, "FC Contactor +", Ui.DASH, Ui.TEXT);
        tvCmdFcContPos = (TextView) tCmdPos.getChildAt(1);
        attachTooltip(tCmdPos, "Contactor + Output", "VCU", "FC_contactor_Positive_supply_command", "0x6BF",
                "On / Off", "Whether power is sent to the positive charging contactor (turns On during slow charge too on Gen 1).");
        LinearLayout tCmdNeg = Ui.subCard(ctx, "FC Contactor -", Ui.DASH, Ui.TEXT);
        tvCmdFcContNeg = (TextView) tCmdNeg.getChildAt(1);
        attachTooltip(tCmdNeg, "Contactor - Output", "VCU", "FC_contactor_Negative_supply_command", "0x6BF",
                "On / Off", "Whether power is sent to the negative fast-charging contactor.");
        csRow4.addView(tCmdPos);
        addGridDivider(csRow4);
        csRow4.addView(tCmdNeg);
        chgSenseCard.addView(csRow4);

        LinearLayout csRow5 = Ui.row(ctx);
        csRow5.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tPinAux = Ui.subCard(ctx, "Aux Chg Pin", Ui.DASH, Ui.TEXT);
        tvPinAuxChg = (TextView) tPinAux.getChildAt(1);
        attachTooltip(tPinAux, "Aux Battery Charge Pin", "VCU", "AUX_BATTERY_CHARGING_STATUS", "0x6BE",
                "High / Low", "Hardware pin showing whether the small 12V auxiliary battery is charging.");
        LinearLayout tPinPlug = Ui.subCard(ctx, "Plug Sense Pin", Ui.DASH, Ui.TEXT);
        tvPinPlugSense = (TextView) tPinPlug.getChildAt(1);
        attachTooltip(tPinPlug, "Charger Plug Pin", "VCU", "CHARGER_PLUG_SENSE_STATUS", "0x6BE",
                "High / Low", "Hardware pin meant to detect a plugged-in charger (stays Low on Gen 1 even while charging).");
        csRow5.addView(tPinAux);
        addGridDivider(csRow5);
        csRow5.addView(tPinPlug);
        chgSenseCard.addView(csRow5);



        // 8. Motor & Powertrain Telemetry Card
        LinearLayout motorCard = Ui.card(ctx);
        motorOutputCard = motorCard;
        motorCard.addView(Ui.cardHeader(ctx, R.drawable.ic_motor, "Motor Output"));

        LinearLayout mGrid1 = Ui.row(ctx);
        LinearLayout tThrot = Ui.subCard(ctx, "Throttle Input", Ui.DASH, Ui.PRIMARY);
        tvThrottle = (TextView) tThrot.getChildAt(1);
        attachTooltip(tThrot, "Throttle Primary Sensor", "MCU", "Throttle_Value1", "0x113",
                "0.85 V - 4.25 V", "Analog voltage output of primary Hall-effect twist-grip accelerator sensor.");

        LinearLayout tRpm = Ui.subCard(ctx, "Motor Speed", Ui.DASH, Ui.TEXT);
        tvMotorRpm = (TextView) tRpm.getChildAt(1);
        attachTooltip(tRpm, "Motor Speed", "MCU", "Motor_RPM", "0x313",
                "0 RPM - 8000 RPM", "Rotational speed of the IPM traction motor shaft.");

        LinearLayout mGrid2 = Ui.row(ctx);
        mGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tTorque = Ui.subCard(ctx, "Motor Torque", Ui.DASH, Ui.TEXT);
        tvMotorTorque = (TextView) tTorque.getChildAt(1);
        attachTooltip(tTorque, "Motor Torque", "MCU", "Motor_Torque", "0x223",
                "-20 Nm - 58 Nm", "Mechanical torque delivered at the electric motor output shaft.");

        LinearLayout tCurr = Ui.subCard(ctx, "Motor Current", Ui.DASH, Ui.TEXT);
        tvMotorCurrent = (TextView) tCurr.getChildAt(1);
        attachTooltip(tCurr, "Motor Phase Current", "MCU", "Motor_Current", "0x223",
                "0 A - 250 A", "Root-mean-square phase AC current supplied to three-phase motor stator windings.");

        mGrid1.addView(tRpm);
        motorCard.addView(mGrid1);

        mGrid2.addView(tTorque);
        addGridDivider(mGrid2);
        mGrid2.addView(tCurr);
        motorCard.addView(mGrid2);

        LinearLayout mGrid3 = Ui.row(ctx);
        mGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tMcuV = Ui.subCard(ctx, "Inverter Voltage", Ui.DASH, Ui.TEXT);
        tvMcuVoltage = (TextView) tMcuV.getChildAt(1);
        attachTooltip(tMcuV, "MCU Inverter Voltage", "MCU", "MCU_Voltage", "0x113",
                "42.0 V - 58.8 V", "DC link capacitor voltage measured at the motor controller inverter.");

        LinearLayout tFreq = Ui.subCard(ctx, "Motor Frequency", Ui.DASH, Ui.TEXT);
        tvMotorFreq = (TextView) tFreq.getChildAt(1);
        attachTooltip(tFreq, "Motor Frequency", "MCU", "Motor_Frequency", "0x224",
                "0 Hz - 600 Hz", "Fundamental electrical excitation frequency driven into stator windings.");

        mGrid3.addView(tMcuV);
        addGridDivider(mGrid3);
        mGrid3.addView(tFreq);
        motorCard.addView(mGrid3);

        LinearLayout mGrid4 = Ui.row(ctx);
        mGrid4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tMcuT = Ui.subCard(ctx, "Inverter Heatsink", Ui.DASH, Ui.TEXT);
        tvMcuTemp = (TextView) tMcuT.getChildAt(1);
        attachTooltip(tMcuT, "MCU Heatsink Temperature", "MCU", "MCU_Temperatute", "0x313",
                "20.0 °C - 75.0 °C", "Operating temperature of motor controller power inverter switching modules.");

        LinearLayout tMotT = Ui.subCard(ctx, "Motor Stator", Ui.DASH, Ui.TEXT);
        tvMotorTemp = (TextView) tMotT.getChildAt(1);
        attachTooltip(tMotT, "Motor Stator Temperature", "MCU", "Motor_Temprature", "0x313",
                "20.0 °C - 90.0 °C", "Internal stator winding core temperature measured by motor embedded thermistor.");

        mGrid4.addView(tMcuT);
        addGridDivider(mGrid4);
        mGrid4.addView(tMotT);
        LinearLayout motorTemps = Ui.card(ctx);
        motorTempIcon = Ui.sectionIcon(ctx, R.drawable.ic_temperature, Ui.SURFACE_HIGH);
        motorTemps.addView(Ui.cardHeader(ctx, motorTempIcon, "Motor & Inverter", null));
        motorTemps.addView(mGrid4);

        LinearLayout mDbg1 = Ui.row(ctx);
        mDbg1.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tMcuRails = Ui.subCard(ctx, "MCU 12V / 5V", Ui.DASH, Ui.TEXT);
        tvMcuRails = (TextView) tMcuRails.getChildAt(1);
        attachTooltip(tMcuRails, "MCU Supply Rails", "MCU", "MCU_Ignition_12V / Supply_5V", "0x316",
                "V", "Ignition 12V and 5V supply voltages from MCU_DebugSignal4 (0x316).");
        LinearLayout tMcu3v3 = Ui.subCard(ctx, "MCU 3.3V", Ui.DASH, Ui.TEXT);
        tvMcu3v3 = (TextView) tMcu3v3.getChildAt(1);
        attachTooltip(tMcu3v3, "MCU 3.3V Rail", "MCU", "Supply_3V3", "0x316",
                "V", "3.3V logic rail voltage from MCU_DebugSignal4 (0x316).");
        mDbg1.addView(tMcuRails);
        addGridDivider(mDbg1);
        mDbg1.addView(tMcu3v3);
        motorTemps.addView(mDbg1);

        LinearLayout mDbg2 = Ui.row(ctx);
        mDbg2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tCanTxErr = Ui.subCard(ctx, "CAN TX Errors", Ui.DASH, Ui.TEXT);
        tvMcuCanTxErr = (TextView) tCanTxErr.getChildAt(1);
        attachTooltip(tCanTxErr, "MCU CAN TX Error Counter", "MCU", "CAN_Tx_Error_Counter", "0x312",
                "Count", "Transmit error counter from FoC_Debug_and_Faults (0x312).");
        LinearLayout tCanFail = Ui.subCard(ctx, "CAN Failures", Ui.DASH, Ui.TEXT);
        tvMcuCanFail = (TextView) tCanFail.getChildAt(1);
        attachTooltip(tCanFail, "MCU CAN Failure Counter", "MCU", "CAN_Failure_Counter", "0x312",
                "Count", "CAN failure counter from FoC_Debug_and_Faults (0x312).");
        mDbg2.addView(tCanTxErr);
        addGridDivider(mDbg2);
        mDbg2.addView(tCanFail);
        motorTemps.addView(mDbg2);


        // 7. Auxiliary 12V & Chassis Power Rails Subsystem (Assimilating Factory App)
        LinearLayout auxCard = Ui.card(ctx);
        badgeAuxCharging = Ui.pin(ctx, Ui.DASH, Ui.MUTED);
        auxCard.addView(Ui.cardHeader(ctx, R.drawable.ic_sola_aux, "Auxiliary Supply", badgeAuxCharging));

        LinearLayout axGrid1 = Ui.row(ctx);
        LinearLayout tDcdc = Ui.subCard(ctx, "DC/DC Output", Ui.DASH, Ui.PRIMARY);
        tvDcdcVolt = (TextView) tDcdc.getChildAt(1);
        attachTooltip(tDcdc, "12V DC-DC Converter Rail", "VCU", "DCDC_Output_Voltage", "0x153",
                "13.8 V - 14.4 V", "Step-down DC-DC converter output supplying auxiliary lighting and horns.");

        LinearLayout tAuxSt = Ui.subCard(ctx, "Auxiliary Battery", Ui.DASH, Ui.TEXT);
        tvAuxStatus = (TextView) tAuxSt.getChildAt(1);
        attachTooltip(tAuxSt, "Aux 12V Battery State", "VCU", "Charging_status_of_AUX_battery", "0x143",
                "Standby / Charging", "State of the auxiliary low-voltage battery trickle charging circuit.");

        axGrid1.addView(tDcdc);
        addGridDivider(axGrid1);
        axGrid1.addView(tAuxSt);
        auxCard.addView(axGrid1);

        LinearLayout axGrid2 = Ui.row(ctx);
        axGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tDrain = Ui.subCard(ctx, "Idle Drain", Ui.DASH, Ui.TEXT);
        tvAuxDrain = (TextView) tDrain.getChildAt(1);
        attachTooltip(tDrain, "Auxiliary Idle Drain", "VCU", "Total_Ah_Lost_in_charging_Aux_battery_in_Idle", "0x6E0",
                "0.0 Ah - 2.0 Ah", "Total low-voltage charge lost supplying quiescent telematics in idle sleep.");

        LinearLayout tBrakePad = Ui.subCard(ctx, "Brake Pad Sensor", Ui.DASH, Ui.TEXT);
        tvBrakePadWear = (TextView) tBrakePad.getChildAt(1);
        attachTooltip(tBrakePad, "Brake Pad Wear Sensor", "VCU", "Brake_Pad_Status", "0x6C7",
                "0.5 V - 3.5 V", "Analog voltage feedback from brake caliper friction pad wear detection circuit.");

        axGrid2.addView(tDrain);

        // Power Rails PGOOD Row
        LinearLayout axGrid3 = Ui.row(ctx);
        axGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);

        LinearLayout tPg38 = Ui.subCard(ctx, "3.8V Rail", Ui.DASH, Ui.TEXT);
        tvPgood3v8 = (TextView) tPg38.getChildAt(1);
        attachTooltip(tPg38, "3.8V DC-DC PGOOD", "VCU", "Sig_3_8V_DC_DC_PGOOD_STATUS", "0x6BE",
                "Logic 1 (Good)", "Power Good status signal for internal 3.8V logic power rail.");

        LinearLayout tPg50 = Ui.subCard(ctx, "5.0V Rail", Ui.DASH, Ui.TEXT);
        tvPgood5v0 = (TextView) tPg50.getChildAt(1);
        attachTooltip(tPg50, "5.0V DC-DC PGOOD", "VCU", "Sig_5V_Dc_Dc_PGOOD_STATUS", "0x6BE",
                "Logic 1 (Good)", "Power Good status signal for 5.0V sensor and transceiver power rail.");

        axGrid3.addView(tPg38);
        addGridDivider(axGrid3);
        axGrid3.addView(tPg50);
        auxCard.addView(axGrid3);
        auxCard.addView(axGrid2);

        auxiliary.add(auxCard);




        // 9. Controls, Sensors & Safety Interlocks Card
        LinearLayout ctrlCard = Ui.card(ctx);
        ctrlCard.addView(Ui.cardHeader(ctx, R.drawable.ic_ola_side_stand, "Interlocks"));

        LinearLayout ctrlGrid1 = Ui.row(ctx);
        LinearLayout tFrBrake = Ui.subCard(ctx, "Front Brake", Ui.DASH, Ui.TEXT);
        tvFrontBrake = (TextView) tFrBrake.getChildAt(1);
        attachTooltip(tFrBrake, "Front Brake Switch", "VCU", "Front_Brake_Press", "0x15B",
                "RELEASED / PRESSED", "Front hydraulic brake lever microswitch sensor.");

        LinearLayout tRrBrake = Ui.subCard(ctx, "Rear Brake", Ui.DASH, Ui.TEXT);
        tvRearBrake = (TextView) tRrBrake.getChildAt(1);
        attachTooltip(tRrBrake, "Rear Brake Switch", "VCU", "Rear_Brake_Press", "0x15B",
                "RELEASED / PRESSED", "Rear hydraulic brake lever microswitch sensor.");

        ctrlGrid1.addView(tFrBrake);
        addGridDivider(ctrlGrid1);
        ctrlGrid1.addView(tRrBrake);
        ctrlCard.addView(ctrlGrid1);

        LinearLayout ctrlGrid2 = Ui.row(ctx);
        ctrlGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tRegen = Ui.subCard(ctx, "Brake Regen", Ui.DASH, Ui.PRIMARY);
        tvBrakeRegen = (TextView) tRegen.getChildAt(1);
        attachTooltip(tRegen, "Brake Regen Percentage", "MCU", "Brake_Regen_Percentage", "0x115",
                "0 % - 100 %", "Active electrical regenerative braking torque percentage.");

        LinearLayout tStand = Ui.subCard(ctx, "Side Stand", Ui.DASH, Ui.TEXT);
        tvStandStatus = (TextView) tStand.getChildAt(1);
        stabilizeStatusTile(tStand);
        attachTooltip(tStand, "Side Kickstand Interlock", "VCU", "Side_Stand_Status", "0x353",
                "STAND UP / STAND DOWN", "Safety kickstand interlock inhibiting motor drive when extended.");

        ctrlGrid2.addView(tRegen);
        addGridDivider(ctrlGrid2);
        ctrlGrid2.addView(tBrakePad);
        ctrlCard.addView(ctrlGrid2);

        LinearLayout ctrlGrid3 = Ui.row(ctx);
        ctrlGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tSeat = Ui.subCard(ctx, "Seat / Boot", Ui.DASH, Ui.TEXT);
        tvSeatStatus = (TextView) tSeat.getChildAt(1);
        stabilizeStatusTile(tSeat);
        attachTooltip(tSeat, "Under-Seat Latch Status", "VCU", "Seat_Lock_Status", "0x353",
                "LOCKED / UNLOCKED", "Electric trunk lock latch physical position.");

        LinearLayout tLock = Ui.subCard(ctx, "Vehicle Lock", Ui.DASH, Ui.TEXT);
        tvLockStatus = (TextView) tLock.getChildAt(1);
        attachTooltip(tLock, "Vehicle Security State", "VCU", "Vehicle_state_BCM_ULock", "0x144",
                "LOCKED / UNLOCKED", "Central vehicle anti-theft immobilization security state.");

        ctrlGrid3.addView(tStand);
        addGridDivider(ctrlGrid3);
        ctrlGrid3.addView(tSeat);
        ctrlCard.addView(ctrlGrid3);

        LinearLayout ctrlGrid4 = Ui.row(ctx);
        ctrlGrid4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFrBrV = Ui.subCard(ctx, "Front Brake V", Ui.DASH, Ui.TEXT);
        tvFrontBrakeV = (TextView) tFrBrV.getChildAt(1);
        attachTooltip(tFrBrV, "Front Brake Analog Voltage", "MCU", "Front_Brake_Analog_Voltage", "0x320",
                "V", "Analog front brake sensor voltage from MCU_Data_8 (0x320).");
        LinearLayout tRrBrV = Ui.subCard(ctx, "Rear Brake V", Ui.DASH, Ui.TEXT);
        tvRearBrakeV = (TextView) tRrBrV.getChildAt(1);
        attachTooltip(tRrBrV, "Rear Brake Analog Voltage", "MCU", "Rear_Brake_Analog_Voltage", "0x320",
                "V", "Analog rear brake sensor voltage from MCU_Data_8 (0x320).");
        ctrlGrid4.addView(tFrBrV);
        addGridDivider(ctrlGrid4);
        ctrlGrid4.addView(tRrBrV);
        ctrlCard.addView(ctrlGrid4);

        LinearLayout ctrlGrid5 = Ui.row(ctx);
        ctrlGrid5.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tHardBrk = Ui.subCard(ctx, "Hard Brakes", Ui.DASH, Ui.TEXT);
        tvHardBrakes = (TextView) tHardBrk.getChildAt(1);
        attachTooltip(tHardBrk, "Hard Braking Count", "VCU", "Hard_Braking_Count", "0x305",
                "Count", "Hard braking event count.");
        LinearLayout tHhCnt = Ui.subCard(ctx, "Hill Hold Count", Ui.DASH, Ui.TEXT);
        tvHillHoldCount = (TextView) tHhCnt.getChildAt(1);
        attachTooltip(tHhCnt, "Hill Hold Count", "VCU", "HH_Count", "0x64A",
                "Count", "Hill-hold event count from Vehicle_miscellaneous_info (0x64A).");
        ctrlGrid5.addView(tHardBrk);
        addGridDivider(ctrlGrid5);
        ctrlGrid5.addView(tHhCnt);
        ctrlCard.addView(ctrlGrid5);


        LinearLayout lights = metricCard(R.drawable.ic_ola_high_beam, "Vehicle Telltales");
        lamps = metric(lights, "Active Lights");
        handlebar = new HandlebarCard(ctx);

        LinearLayout motorSensors = metricCard(R.drawable.ic_electric_meter, "Motor Sensors");
        LinearLayout controlSensors = metricCard(R.drawable.ic_radar, "Vehicle Sensors");
        LinearLayout motorFw = metricCard(R.drawable.ic_mcu, "Motor Controller");
        LinearLayout vcuFw = metricCard(R.drawable.ic_vcu_controller, "Vehicle Controller");
        LinearLayout bmsFw = metricCard(R.drawable.ic_bms, "Battery Controller");
        LinearLayout huFw = metricCard(R.drawable.ic_head_unit_robot, "Head Unit");
        moveOs = metric(huFw, "MoveOS");
        displaySw = metric(huFw, "Display Software");
        LinearLayout communications = metricCard(R.drawable.ic_wifi, "Connectivity");
        wifiSw = metric(communications, "Wi-Fi / Bluetooth");
        bleFw = metric(communications, "BLE Firmware");
        mcuHardware = metric(motorFw, "Hardware");
        LinearLayout aGrid1 = Ui.row(ctx);
        LinearLayout tTh2 = Ui.subCard(ctx, "Throttle Sensor 2", Ui.DASH, Ui.TEXT);
        tvThrottle2 = (TextView) tTh2.getChildAt(1);
        attachTooltip(tTh2, "Throttle Sensor 2", "MCU", "Throttle_Value2", "0x113", "0.85 V - 4.25 V", "Redundant secondary throttle Hall-effect sensor voltage.");

        LinearLayout tPosCount = Ui.subCard(ctx, "Position Counter", Ui.DASH, Ui.TEXT);
        tvPositionCounter = (TextView) tPosCount.getChildAt(1);
        attachTooltip(tPosCount, "Motor Position Counter", "MCU", "Position_Counter", "0x224", "Counts", "Motor resolver electronic position counter pulses.");



        LinearLayout aGrid2 = Ui.row(ctx);
        aGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tRotAng = Ui.subCard(ctx, "Rotor Resolver Angle", Ui.DASH + " °", Ui.PRIMARY);
        tvRotorAngle = (TextView) tRotAng.getChildAt(1);
        attachTooltip(tRotAng, "Rotor Resolver Angle", "MCU", "Rotor_Angle", "0x224", "0.0 ° - 360.0 °", "High-speed electrical rotor position angle for FOC commutation.");

        LinearLayout tEscl = Ui.subCard(ctx, "Steering Lock (ESCL)", Ui.DASH, Ui.TEXT);
        tvEsclStatus = (TextView) tEscl.getChildAt(1);
        attachTooltip(tEscl, "ESCL Lock Status", "VCU", "ESCL_Status", "0x4C0", "UNLOCKED / LOCKED", "Electronic Steering Column Lock solenoid status.");

        aGrid1.addView(tPosCount);
        addGridDivider(aGrid1);
        aGrid1.addView(tRotAng);
        motorSensors.addView(aGrid1);

        LinearLayout lockGrid = Ui.row(ctx);
        lockGrid.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        lockGrid.addView(tLock);
        addGridDivider(lockGrid);
        lockGrid.addView(tEscl);
        ctrlCard.addView(lockGrid);

        LinearLayout throttle = metricCard(R.drawable.ic_straighten, "Throttle Sensors");
        aGrid2.addView(tThrot);
        addGridDivider(aGrid2);
        aGrid2.addView(tTh2);
        throttle.addView(aGrid2);

        LinearLayout bGrid1 = Ui.row(ctx);
        LinearLayout tAcc = Ui.subCard(ctx, "Longitudinal Accel", Ui.DASH + " m/s²", Ui.TEXT);
        tvAcceleration = (TextView) tAcc.getChildAt(1);
        attachTooltip(tAcc, "Vehicle Acceleration", "VCU", "Vehicle_Acceleration", "0x682", "-12.8 m/s² - +12.7 m/s²", "Longitudinal vehicle acceleration reported by the VCU dynamics frame.");

        LinearLayout tInc = Ui.subCard(ctx, "Inclination", Ui.DASH + " °", Ui.PRIMARY);
        tvInclination = (TextView) tInc.getChildAt(1);
        attachTooltip(tInc, "Resultant Inclination", "VCU", "Vehicle_Resultant_Inclination", "0x682", "-180.0 ° - +180.0 °", "Vehicle attitude reported by the VCU. Treat it as inclination, not a surveyed road-grade measurement.");

        bGrid1.addView(tAcc);
        addGridDivider(bGrid1);
        bGrid1.addView(tInc);
        controlSensors.addView(bGrid1);

        LinearLayout bGrid2 = Ui.row(ctx);
        bGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tAxes = Ui.subCard(ctx, "Gradient (X / Y / Z)", Ui.DASH + " / " + Ui.DASH + " / " + Ui.DASH, Ui.TEXT);
        tvGradientAxes = (TextView) tAxes.getChildAt(1);
        attachTooltip(tAxes, "Gradient Axes (X/Y/Z)", "VCU", "Gradient_Information_X_axis", "0x15B", "Degrees", "3-axis gradient inclination information.");

        LinearLayout tAmb = Ui.subCard(ctx, "Ambient Light", Ui.DASH + " lux", Ui.TEXT);
        tvAmbientLight = (TextView) tAmb.getChildAt(1);
        attachTooltip(tAmb, "Ambient Light Sensor", "VCU", "Ambient_Light_Sensor_Value", "0x363", "0 lux - 65535 lux", "Optical ambient light sensor reading for auto day/night brightness.");

        bGrid2.addView(tAxes);
        addGridDivider(bGrid2);
        bGrid2.addView(tAmb);
        controlSensors.addView(bGrid2);

        LinearLayout cEcu1 = Ui.row(ctx);
        LinearLayout tMbms = Ui.subCard(ctx, "Firmware", Ui.DASH, Ui.TEXT);
        tvMbmsFw = (TextView) tMbms.getChildAt(1);
        attachTooltip(tMbms, "BMS Application Firmware", "BMS", "MBMS_Firmware_Version", "0x620", "Version", "Primary BMS application firmware version.");

        LinearLayout tBmsBl = Ui.subCard(ctx, "Bootloader", Ui.DASH, Ui.TEXT);
        tvBmsBl = (TextView) tBmsBl.getChildAt(1);
        attachTooltip(tBmsBl, "BMS Bootloader Version", "BMS", "BMS00_Bootloader_version", "0x612", "Version", "BMS bootloader version.");

        cEcu1.addView(tMbms);
        addGridDivider(cEcu1);
        cEcu1.addView(tBmsBl);
        bmsFw.addView(cEcu1);

        LinearLayout cEcu2 = Ui.row(ctx);
        cEcu2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tMcu = Ui.subCard(ctx, "Firmware", Ui.DASH, Ui.TEXT);
        tvMcuFw = (TextView) tMcu.getChildAt(1);
        attachTooltip(tMcu, "MCU Firmware Version", "MCU", "MCU_Firmware_Version", "0x623", "Version", "Motor controller firmware version.");

        LinearLayout tVcu = Ui.subCard(ctx, "Firmware", Ui.DASH, Ui.TEXT);
        tvVcuFw = (TextView) tVcu.getChildAt(1);
        attachTooltip(tVcu, "VCU Firmware", "VCU", "VCU_Firmware_Version", "0x679", "Version", "VCU application firmware version.");

        LinearLayout tVcuBl = Ui.subCard(ctx, "Bootloader", Ui.DASH, Ui.TEXT);
        tvVcuBl = (TextView) tVcuBl.getChildAt(1);
        attachTooltip(tVcuBl, "VCU Bootloader", "VCU", "VCU_Bootloader_version", "0x632", "Version", "VCU bootloader version.");

        cEcu2.addView(tMcu);
        motorFw.addView(cEcu2);
        LinearLayout vcuTile = Ui.row(ctx);
        vcuTile.addView(tVcu);
        addGridDivider(vcuTile);
        vcuTile.addView(tVcuBl);
        vcuFw.addView(vcuTile);

        LinearLayout vcuResetRow = Ui.row(ctx);
        vcuResetRow.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tVcuRst = Ui.subCard(ctx, "Resets", Ui.DASH, Ui.TEXT);
        tvVcuResetInfo = (TextView) tVcuRst.getChildAt(1);
        attachTooltip(tVcuRst, "VCU Reset History", "VCU", "VCU_System_Reset_Counter", "0x7D6 / 0x7D7", "Counter / Flags", "VCU reset count and cause flags.");
        LinearLayout tMil = Ui.subCard(ctx, "MIL Lamp", Ui.DASH, Ui.TEXT);
        tvMilLamp = (TextView) tMil.getChildAt(1);
        attachTooltip(tMil, "Malfunction Indicator", "VCU", "MIL_WL", "0x6F1", "0 - 15", "Malfunction indicator lamp state.");
        vcuResetRow.addView(tVcuRst);
        addGridDivider(vcuResetRow);
        vcuResetRow.addView(tMil);
        vcuFw.addView(vcuResetRow);

        LinearLayout vcuEvRow = Ui.row(ctx);
        vcuEvRow.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tAccRec = Ui.subCard(ctx, "Accident Recov.", Ui.DASH, Ui.TEXT);
        tvAccidentRecov = (TextView) tAccRec.getChildAt(1);
        attachTooltip(tAccRec, "Accident Recovered", "VCU", "Accident_Recovered", "0x683", "0 / 1", "Indicates recovery from a detected accident event.");
        LinearLayout tTmpWake = Ui.subCard(ctx, "Tamper Wake", Ui.DASH, Ui.TEXT);
        tvTamperWake = (TextView) tTmpWake.getChildAt(1);
        attachTooltip(tTmpWake, "Tamper Pseudo Wakeup", "VCU", "Tamper_Pseudo_wakeup", "0x683", "0 / 1", "Indicates a tamper wakeup event.");
        vcuEvRow.addView(tAccRec);
        addGridDivider(vcuEvRow);
        vcuEvRow.addView(tTmpWake);
        vcuFw.addView(vcuEvRow);

        LinearLayout cEcu3 = Ui.row(ctx);
        cEcu3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tHu = Ui.subCard(ctx, "Firmware", Ui.DASH, Ui.TEXT);
        tvHuFw = (TextView) tHu.getChildAt(1);
        attachTooltip(tHu, "Head Unit OS Version", "HU", "HU_Firmware_Version", "0x634", "MoveOS", "Head unit OS version.");

        LinearLayout tHuBl = Ui.subCard(ctx, "Bootloader", Ui.DASH, Ui.TEXT);
        tvHuBl = (TextView) tHuBl.getChildAt(1);
        attachTooltip(tHuBl, "Head Unit Bootloader", "HU", "HU_Bootloader_version", "0x635", "Version", "Head unit bootloader version.");

        LinearLayout tTcu = Ui.subCard(ctx, "TCU Firmware", Ui.DASH, Ui.TEXT);
        tvTcuSw = (TextView) tTcu.getChildAt(1);
        attachTooltip(tTcu, "TCU Firmware", "TCU", "TCU_SW_version", "0x6EE", "Version", "Telematics firmware version.");

        cEcu3.addView(tHu);
        addGridDivider(cEcu3);
        cEcu3.addView(tHuBl);
        huFw.addView(cEcu3);
        LinearLayout telematics = Ui.row(ctx);
        LinearLayout tVehSw = Ui.subCard(ctx, "Vehicle SW", Ui.DASH, Ui.TEXT);
        tvVehicleSw = (TextView) tVehSw.getChildAt(1);
        attachTooltip(tVehSw, "Vehicle Software Version", "TCU", "0x6EE bytes 3-5", "0x6EE", "Version", "Vehicle software version bytes.");
        telematics.addView(tTcu);
        addGridDivider(telematics);
        telematics.addView(tVehSw);
        communications.addView(telematics);

        LinearLayout cEcu4 = Ui.row(ctx);
        cEcu4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tBmsRst = Ui.subCard(ctx, "Resets", Ui.DASH, Ui.TEXT);
        tvBmsResetInfo = (TextView) tBmsRst.getChildAt(1);
        attachTooltip(tBmsRst, "BMS FlexNVM Reset Counter", "BMS", "BMS_System_Reset_Counter", "0x7E6", "Counter / Flags", "BMS reset count and cause flags (WDOG/LVD/POR/SW).");

        LinearLayout tAfeDbg = Ui.subCard(ctx, "MCU Drops", Ui.DASH, Ui.TEXT);
        tvAfeDebugInfo = (TextView) tAfeDbg.getChildAt(1);
        attachTooltip(tAfeDbg, "MCU Frame Dropouts", "MCU", "Session counter (0x313)", "0x313", "0 = Clean", "Empty motor-controller frames observed this session.");

        cEcu4.addView(tBmsRst);
        addGridDivider(cEcu4);
        cEcu4.addView(tAfeDbg);
        bmsFw.addView(cEcu4);

        LinearLayout cEcu5 = Ui.row(ctx);
        cEcu5.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tBmsHwVar = Ui.subCard(ctx, "HW Variant", Ui.DASH, Ui.TEXT);
        tvBmsHwVariant = (TextView) tBmsHwVar.getChildAt(1);
        attachTooltip(tBmsHwVar, "BMS Hardware Variant", "BMS", "BMS_Hardware_Variant", "0x651", "0 - 3", "BMS hardware variant bits.");
        LinearLayout tBmsDip = Ui.subCard(ctx, "DIP Variant", Ui.DASH, Ui.TEXT);
        tvBmsDipVariant = (TextView) tBmsDip.getChildAt(1);
        attachTooltip(tBmsDip, "BMS DIP Switch Variant", "BMS", "BMS_DipSwitch_Variant", "0x651", "0 - 15", "BMS DIP switch variant bits.");
        cEcu5.addView(tBmsHwVar);
        addGridDivider(cEcu5);
        cEcu5.addView(tBmsDip);
        bmsFw.addView(cEcu5);

        motor.add(motorCard);
        motor.add(motorTemps);
        motor.add(motorSensors);
        controls.add(handlebar.view);
        controls.add(ctrlCard);
        controls.add(throttle);
        controls.add(lights);
        controls.add(controlSensors);
        Ui.applyCardWash(batterySummary, Ui.PRIMARY);
        Ui.applyCardWash(cellVoltage.view, 0);
        Ui.applyCardWash(cellsCard, 0);
        Ui.applyCardWash(thermalCard, 0);
        Ui.applyCardWash(bmsEnvCard, 0);
        Ui.applyCardWash(lifeCard, 0);
        battery.add(batterySummary);
        battery.add(cellVoltage.view);
        battery.add(cellsCard);
        battery.add(thermalCard);
        battery.add(bmsEnvCard);
        battery.add(lifeCard);
        chargerPage.add(chgCard);
        chargerPage.add(slowChgCard);
        chargerPage.add(hyperChgCard);
        chargerPage.add(chgSenseCard);
        firmwarePage.add(bmsFw);
        firmwarePage.add(motorFw);
        firmwarePage.add(vcuFw);
        firmwarePage.add(huFw);
        firmwarePage.add(communications);
        buildCatalogSection(signalsPage.body);
        catalogScroll = signalsPage.scroll;
        signalsPage.scroll.setOnScrollChangeListener((view, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            View content = signalsPage.scroll.getChildAt(0);
            if (content == null || catalogRendered >= catalogFilteredItems.size()) return;
            int remaining = content.getHeight() - (scrollY + signalsPage.scroll.getHeight());
            if (remaining <= Ui.dp(ctx, 720)) appendCatalogBatch();
        });
        return deck.view();
    }

    private LinearLayout metricCard(int icon, String title) {
        LinearLayout card = Ui.card(ctx);
        card.addView(Ui.cardHeader(ctx, icon, title));
        return card;
    }

    private Ui.Kv metric(LinearLayout card, String label) {
        Ui.Kv row = new Ui.Kv(ctx, label);
        card.addView(row);
        return row;
    }

    private void stabilizeStatusTile(LinearLayout tile) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) tile.getLayoutParams();
        params.height = Ui.dp(ctx, 68);
        tile.setLayoutParams(params);
        for (int i = 0; i < tile.getChildCount(); i++) {
            if (tile.getChildAt(i) instanceof TextView) {
                TextView text = (TextView) tile.getChildAt(i);
                text.setSingleLine(true);
                text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
        }
    }

    private void buildCatalogSection(LinearLayout content) {
        catalogSection = Ui.card(ctx);

        int total = catalog.getAll().size();
        tvCatalogCountBadge = Ui.text(ctx, total + " signals", 11.5f, Ui.MUTED);
        tvCatalogCountBadge.setFontFeatureSettings("tnum");
        catalogRowsContainer = Ui.column(ctx);

        // Search is the primary control.
        catalogRowsContainer.addView(Ui.searchBar(ctx, query -> {
            signalQuery = query.trim().toLowerCase(Locale.ROOT);
            filterCatalog();
        }, "Search for \"Pack current\"", "Search for \"Cell voltage\"",
                "Search for \"Motor RPM\"", "Search for \"CAN 0x120\""));

        // Clean controller filters without cramped "(count)" labels.
        LinearLayout chipsRow = Ui.segmentedContainer(ctx);
        LinearLayout.LayoutParams chipsRowLp = new LinearLayout.LayoutParams(-1, -2);
        chipsRowLp.topMargin = Ui.dp(ctx, 10);
        chipsRowLp.bottomMargin = Ui.dp(ctx, 8);
        String[] cats = {"ALL", "BMS", "MCU", "VCU"};

        for (int i = 0; i < cats.length; i++) {
            final String catKey = cats[i];
            boolean isSel = selectedCategory.equals(catKey);
            Button chip = Ui.segmentButton(ctx, catKey.equals("ALL") ? "All" : catKey, null);
            chip.setTextSize(12f);
            chip.setPadding(Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4), 0);
            Ui.styleSegment(chip, isSel);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, Ui.dp(ctx, 36), 1f);
            chip.setLayoutParams(clp);

            chip.setOnClickListener(v -> {
                selectedCategory = catKey;
                for (int c = 0; c < chipsRow.getChildCount(); c++) {
                    View cv = chipsRow.getChildAt(c);
                    if (cv instanceof TextView) {
                        boolean sel = cats[c].equals(catKey);
                        Ui.styleSegment((TextView) cv, sel);
                    }
                }
                filterCatalog();
            });
            chipsRow.addView(chip);
        }
        catalogRowsContainer.addView(chipsRow, chipsRowLp);

        // Quiet match count line directly above the flat signal list.
        tvCatalogCountBadge.setPadding(Ui.dp(ctx, 2), 0, Ui.dp(ctx, 2), Ui.dp(ctx, 4));
        catalogRowsContainer.addView(tvCatalogCountBadge);

        // Items Container (index 3 in catalogRowsContainer)
        LinearLayout itemsBox = Ui.column(ctx);
        itemsBox.setId(View.generateViewId());
        catalogRowsContainer.addView(itemsBox);

        catalogSection.addView(catalogRowsContainer);
        content.addView(catalogSection);
    }

    private void filterCatalog() {
        if (catalogRowsContainer == null) return;
        LinearLayout itemsBox = (LinearLayout) catalogRowsContainer.getChildAt(3);
        if (itemsBox == null) return;

        itemsBox.removeAllViews();
        catalogItemViews.clear();
        catalogFilteredItems.clear();
        catalogRendered = 0;
        appendingCatalog = false;
        if (catalogScroll != null) catalogScroll.scrollTo(0, 0);

        String query = signalQuery;

        List<ParameterCatalog.Item> sourceList = selectedCategory.equals("ALL")
                ? catalog.getAll()
                : catalog.getByCategory(selectedCategory);

        for (ParameterCatalog.Item item : sourceList) {
            boolean matches = query.isEmpty()
                    || item.name.toLowerCase(Locale.ROOT).contains(query)
                    || item.dbcName.toLowerCase(Locale.ROOT).contains(query)
                    || item.canIdHex.toLowerCase(Locale.ROOT).contains(query);
            if (matches) {
                catalogFilteredItems.add(item);
            }
        }

        int matched = catalogFilteredItems.size();
        Ui.set(tvCatalogCountBadge, matched + (matched == 1 ? " signal" : " signals"));

        if (matched == 0) {
            TextView emptyText = Ui.text(ctx, "No matching diagnostic signals found.", 13, Ui.MUTED);
            emptyText.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 16));
            emptyText.setGravity(Gravity.CENTER);
            itemsBox.addView(emptyText);
            return;
        }

        appendCatalogBatch();
        if (Ui.motionEnabled()) {
            itemsBox.animate().cancel();
            itemsBox.setAlpha(0.35f);
            itemsBox.animate().alpha(1f).setDuration(120L).start();
        }
    }

    private void appendCatalogBatch() {
        if (appendingCatalog || catalogRowsContainer == null) return;
        if (catalogRendered >= catalogFilteredItems.size()) return;
        LinearLayout itemsBox = (LinearLayout) catalogRowsContainer.getChildAt(3);
        if (itemsBox == null) return;
        appendingCatalog = true;
        int start = catalogRendered;
        int end = Math.min(catalogFilteredItems.size(), start + CATALOG_BATCH_SIZE);
        for (int i = start; i < end; i++) {
            if (i > 0) {
                View div = new View(ctx);
                div.setBackgroundColor(Ui.LINE);
                itemsBox.addView(div, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(ctx, 1))));
            }
            ParameterCatalog.Item item = catalogFilteredItems.get(i);
            View rowView = createCatalogItemRow(item);
            itemsBox.addView(rowView);
            catalogItemViews.add(rowView);
            if (start == 0 && i < 8) Ui.reveal(rowView, i * 10L);
        }
        catalogRendered = end;
        appendingCatalog = false;
    }

    private View createCatalogItemRow(ParameterCatalog.Item item) {
        LinearLayout row = Ui.column(ctx);
        row.setPadding(Ui.dp(ctx, 2), Ui.dp(ctx, 11), Ui.dp(ctx, 2), Ui.dp(ctx, 11));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Ui.alpha(Ui.PRIMARY, 0x16)),
                null, Ui.round(ctx, android.graphics.Color.WHITE, 8, 0)));
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Top Row: Signal Name + Right-Aligned Tabular Live Value
        LinearLayout top = Ui.row(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvName = Ui.text(ctx, item.name, 13.5f, Ui.TEXT);
        tvName.setTypeface(Ui.uiMedium(tvName.getContext()));
        tvName.setMaxLines(2);
        tvName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(tvName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String liveVal = catalog.resolveLiveValue(item, bus != null ? bus.live() : null, bus != null ? bus.snapshot() : null);
        boolean isDash = liveVal == null || liveVal.isEmpty() || Ui.DASH.equals(liveVal);
        TextView tvVal = Ui.text(ctx, liveVal, 13.5f, isDash ? Ui.MUTED : Ui.PRIMARY);
        tvVal.setTypeface(Ui.uiSemiBold(tvVal.getContext()));
        tvVal.setFontFeatureSettings("tnum");
        tvVal.setPadding(Ui.dp(ctx, 10), 0, 0, 0);
        top.addView(tvVal);
        row.addView(top);

        // Bottom Row: Single quiet inline metadata line (no ECU pill box, no repeated 'i' icon)
        StringBuilder metaText = new StringBuilder();
        String ecuLabel = item.getEcuPillText();
        if (ecuLabel != null && !ecuLabel.isEmpty()) metaText.append(ecuLabel);
        if (item.canIdHex != null && !item.canIdHex.isEmpty()) {
            if (metaText.length() > 0) metaText.append(" · ");
            metaText.append(item.canIdHex);
        }
        if (item.dbcName != null && !item.dbcName.isEmpty()) {
            if (metaText.length() > 0) metaText.append(" · ");
            metaText.append(item.dbcName);
        }
        if (metaText.length() > 0) {
            TextView tvMeta = Ui.text(ctx, metaText.toString(), 10.5f, Ui.DIM);
            tvMeta.setTypeface(Ui.monoRegular(activity));
            tvMeta.setSingleLine(true);
            tvMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tvMeta.setPadding(0, Ui.dp(ctx, 3), 0, 0);
            row.addView(tvMeta);
        }

        // Whole row opens live-updating ParameterDialog
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(item.name + ", " + liveVal + ". Tap for details");
        View.OnClickListener clickListener = v -> {
            Ui.haptic(v);
            ParameterDialog.show(activity, item.name, item.category,
                    () -> catalog.resolveLiveValue(item, bus != null ? bus.live() : null, bus != null ? bus.snapshot() : null),
                    item.unit, item.dbcName, item.canIdHex, item.safeRange, item.description);
        };
        row.setOnClickListener(clickListener);
        row.setOnLongClickListener(v -> {
            clickListener.onClick(v);
            return true;
        });

        return row;
    }

    private void attachTooltip(View view, String title, String category,
                               String dbcName, String canId, String safeRange, String desc) {
        if (view == null) return;
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(v -> {
            Ui.haptic(v);
            ParameterDialog.show(activity, title, category, () -> {
                String liveVal = getLiveValForTile(title, dbcName);
                if ((liveVal == null || liveVal.isEmpty() || Ui.DASH.equals(liveVal))
                        && view instanceof ViewGroup && ((ViewGroup) view).getChildCount() >= 2
                        && ((ViewGroup) view).getChildAt(1) instanceof TextView) {
                    CharSequence shown = ((TextView) ((ViewGroup) view).getChildAt(1)).getText();
                    if (shown != null && shown.length() > 0) liveVal = shown.toString();
                }
                return liveVal;
            }, "", dbcName, canId, safeRange, desc);
        });
    }

    private String getLiveValForTile(String title, String dbcName) {
        if (bus != null && bus.live() != null) {
            ParameterCatalog.Item item = catalog.findByDbc(dbcName);
            if (item == null) item = catalog.findByName(title);
            if (item != null) {
                return catalog.resolveLiveValue(item, bus.live(), bus.snapshot());
            }
            if (dbcName != null && !dbcName.isEmpty()) {
                double v = bus.live().value(dbcName);
                if (!Double.isNaN(v)) return String.format(Locale.US, "%.2f", v);
            }
        }
        return Ui.DASH;
    }

    private void addVerticalSpace(LinearLayout parent, int dp) {
        View spacer = new View(ctx);
        parent.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, dp)));
    }

    private void addGridDivider(LinearLayout parent) {
        View div = new View(ctx);
        parent.addView(div, new LinearLayout.LayoutParams(Ui.dp(ctx, 8), 1));
    }

    private LinearLayout createMetricTile(String label, String value, int valColor) {
        LinearLayout tile = Ui.column(ctx);
        int padH = Ui.dp(ctx, 12);
        int padV = Ui.dp(ctx, 10);
        tile.setPadding(padH, padV, padH, padV);
        tile.setBackground(Ui.subCardWash(ctx));

        TextView lbl = Ui.text(ctx, label.toUpperCase(Locale.ROOT), 10, Ui.DIM);
        lbl.setTypeface(Ui.uiSemiBold(lbl.getContext()));
        lbl.setLetterSpacing(0f);
        lbl.setSingleLine(true);
        lbl.setEllipsize(android.text.TextUtils.TruncateAt.END);

        TextView val = Ui.text(ctx, value, 16, valColor);
        val.setTypeface(Ui.uiSemiBold(val.getContext()));
        val.setFontFeatureSettings("tnum");
        val.setSingleLine(true);
        val.setEllipsize(android.text.TextUtils.TruncateAt.END);
        val.setPadding(0, Ui.dp(ctx, 2), 0, 0);

        tile.addView(lbl);
        tile.addView(val);

        tile.setMinimumHeight(Ui.dp(ctx, 58));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tile.setLayoutParams(lp);
        return tile;
    }

    private TextView addMetricTileChip(LinearLayout tile, int chipColor) {
        TextView lbl = (TextView) tile.getChildAt(0);
        tile.removeViewAt(0);
        LinearLayout top = Ui.row(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);
        lbl.setSingleLine(true);
        lbl.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lblLp.setMarginEnd(Ui.dp(ctx, 4));
        lbl.setLayoutParams(lblLp);
        top.addView(lbl);

        TextView chip = new TextView(ctx);
        chip.setTextSize(11f);
        chip.setTypeface(Ui.uiSemiBold(chip.getContext()));
        chip.setLetterSpacing(0.03f);
        chip.setIncludeFontPadding(false);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setMaxWidth(Ui.dp(ctx, 84));
        chip.setTextColor(chipColor);
        chip.setBackground(Ui.round(ctx, Ui.alpha(chipColor, 0x22), 10, 0));
        chip.setPadding(Ui.dp(ctx, 6), Ui.dp(ctx, 2), Ui.dp(ctx, 6), Ui.dp(ctx, 2));
        chip.setVisibility(View.GONE);
        top.addView(chip);

        tile.addView(top, 0);
        return chip;
    }

    private TextView addMetricTileContext(LinearLayout tile, int color) {
        TextView context = Ui.text(ctx, "", 10.5f, color);
        context.setTypeface(Ui.uiMedium(context.getContext()));
        context.setSingleLine(true);
        context.setEllipsize(android.text.TextUtils.TruncateAt.END);
        context.setPadding(0, Ui.dp(ctx, 2), 0, 0);
        context.setVisibility(View.GONE);
        tile.addView(context);
        return context;
    }

    private void updateUi(Live.Snapshot s) {
        if (root == null) return;

        long now = System.currentTimeMillis();
        boolean connected = conn.ready();
        if (!connected) s = emptySnapshot;
        boolean fresh = connected && !s.vehicleStale(now, 6000);
        String notice = !connected || fresh ? ""
                : s.frames == 0 ? "Waiting for scooter CAN data"
                : "Scooter asleep or locked · showing last known readings";
        Ui.set(telemetryState, notice);
        telemetryState.setVisibility(notice.isEmpty() ? View.GONE : View.VISIBLE);
        deck.setDetailNotice(!connected ? "Scooter disconnected"
                : s.frames == 0 ? "Waiting for vehicle data"
                : !fresh ? "Scooter asleep or locked · last seen" : "");
        if (deck.showing(deck.home)) return;
        if (deck.showing(signalsPage)) {
            updateCatalog(s);
            return;
        }
        if (deck.showing(systemPages.get(VehicleSystem.BATTERY))) {
            CellReadings cells = CellReadings.lastKnown(s, now);
            cellVoltage.render(s, cells, now);
            Ui.applyBatteryIcon(batterySummaryIcon, s.soc, s.charging == 1, s.plugged == 1);
            boolean fullPack = cells.count >= CellReadings.GROUPS && cells.spreadMv() >= 0;
            double mv = fullPack ? cells.spreadMv() : cells.reportedSpreadMv;
            String value = !Double.isFinite(mv) ? Ui.DASH : Math.round(mv) + " mV"
                    + (!fullPack ? " reported" : "");
            if (Double.isFinite(mv) && cells.spreadAt() > 0 && !CellReadings.fresh(cells.spreadAt(), now)) value += " · OLD";
            cellSpread.set(value, Double.isFinite(mv) ? CellVoltageCard.spreadColor(mv, false) : Ui.MUTED);

            Ui.set(tvSummarySoc, !Double.isNaN(s.soc)
                    ? String.format(Locale.US, "%.2f %%", s.soc) : Ui.DASH);
            double packVoltage = !Double.isNaN(s.packMeasuredV) ? s.packMeasuredV : s.packV;
            if (!Double.isNaN(packVoltage) && packVoltage > 100) packVoltage /= 1000.0;
            Ui.set(tvSummaryPackV, !Double.isNaN(packVoltage)
                    ? String.format(Locale.US, "%.3f V", packVoltage) : Ui.DASH);
            Ui.set(tvSummaryPackA, !Double.isNaN(s.packA)
                    ? String.format(Locale.US, "%+.2f A", s.packA) : Ui.DASH);
            tvSummaryPackA.setTextColor(!Double.isNaN(s.packA) && s.packA > 0 ? Ui.POSITIVE : Ui.TEXT);
            double packKw = Double.isFinite(packVoltage) && Double.isFinite(s.packA)
                    ? packVoltage * s.packA / 1000.0 : Double.NaN;
            Ui.set(tvSummaryPower, Double.isFinite(packKw)
                    ? String.format(Locale.US, "%+.2f kW", packKw) : Ui.DASH);
            tvSummaryPower.setTextColor(!Double.isFinite(packKw) ? Ui.MUTED
                    : packKw > 0 ? Ui.POSITIVE : Ui.TEXT);
            Ui.set(tvSummarySpread, !Double.isFinite(mv) ? Ui.DASH : Math.round(mv) + " mV");
            tvSummarySpread.setTextColor(Double.isFinite(mv) ? CellVoltageCard.spreadColor(mv, false) : Ui.MUTED);
            Ui.set(tvSummaryMaxCell, cells.highMv > 0
                    ? String.format(Locale.US, "%.3f V", cells.highMv / 1000.0) : Ui.DASH);
            tvSummaryMaxCell.setTextColor(cells.highMv > 0 ? Ui.WARNING : Ui.MUTED);
            String maxGroups = cells.highMv > 0 ? cells.groupsAt(cells.highMv) : "";
            Ui.set(tvSummaryMaxCellChip, maxGroups);
            tvSummaryMaxCellChip.setVisibility(maxGroups.isEmpty() ? View.GONE : View.VISIBLE);

            Ui.set(tvSummaryMinCell, cells.lowMv > 0
                    ? String.format(Locale.US, "%.3f V", cells.lowMv / 1000.0) : Ui.DASH);
            tvSummaryMinCell.setTextColor(cells.lowMv > 0 ? Ui.PRIMARY : Ui.MUTED);
            String minGroups = cells.lowMv > 0 ? cells.groupsAt(cells.lowMv) : "";
            Ui.set(tvSummaryMinCellChip, minGroups);
            tvSummaryMinCellChip.setVisibility(minGroups.isEmpty() ? View.GONE : View.VISIBLE);

            boolean hasRdc = Double.isFinite(s.rDcMilliOhms);
            Ui.set(tvSummaryRdc, hasRdc ? String.format(Locale.US, "%.1f mΩ", s.rDcMilliOhms) : Ui.DASH);
            tvSummaryRdc.setTextColor(!hasRdc ? Ui.MUTED : s.rDcMilliOhms <= 65.0 ? Ui.POSITIVE : Ui.WARNING);

            Ui.set(tvSummaryMeanCell, Double.isFinite(cells.meanMv)
                    ? String.format(Locale.US, "%.3f V", cells.meanMv / 1000.0) : Ui.DASH);
        }
        if (tvResistance != null) {
            Ui.set(tvResistance, Double.isFinite(s.rDcMilliOhms)
                    ? String.format(Locale.US, "%.1f mΩ · %d samples", s.rDcMilliOhms, s.rDcSamples)
                    : Ui.DASH);
        }
        Ui.set(packPower.value, measure(s.powerW() / 1000, 2, "kW"));
        Ui.set(lamps.value, VehicleTab.activeLights(connected ? bus.live() : null, now));
        Ui.set(moveOs.value, version(activity.vehicleInfo() == null ? "" : activity.vehicleInfo().moveOs));
        Ui.set(mcuHardware.value, version(s.mcuHw));
        Ui.set(displaySw.value, version(s.displaySw));
        Ui.set(wifiSw.value, version(s.wifiBtSw));
        Ui.set(bleFw.value, version(s.bleFw));

        // 2. Update 8-Point Battery Thermal Heatmap
        if (tvThermalCore != null) {
            Ui.set(tvThermalCore, !Double.isNaN(s.packC) ? String.format(Locale.US, "%.1f °C", s.packC) : Ui.DASH);
        }
        if (tvPduTemp != null) {
            Ui.set(tvPduTemp, !Double.isNaN(s.pduTemp1) ? String.format(Locale.US, "%.1f °C", s.pduTemp1)
                    : !Double.isNaN(s.pduTemp) ? String.format(Locale.US, "%.1f °C", s.pduTemp) : Ui.DASH);
        }
        if (tvPduTemp2 != null) {
            Ui.set(tvPduTemp2, !Double.isNaN(s.pduTemp2) ? String.format(Locale.US, "%.1f °C", s.pduTemp2) : Ui.DASH);
        }
        if (tvPduDelta != null) {
            Ui.set(tvPduDelta, !Double.isNaN(s.pduDeltaTemp) ? String.format(Locale.US, "%.1f °C", s.pduDeltaTemp) : Ui.DASH);
        }
        if (tvBalancingResistorTemp != null) {
            Ui.set(tvBalancingResistorTemp, !Double.isNaN(s.balancingTemp) ? String.format(Locale.US, "%.2f °C", s.balancingTemp) : Ui.DASH);
        }

        double minTemp = Double.MAX_VALUE;
        double maxTemp = -Double.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            if (tvPackThermistor[i] != null) {
                double t = (s.packTemps != null && i < s.packTemps.length) ? s.packTemps[i] : Double.NaN;
                if (!Double.isNaN(t)) {
                    Ui.set(tvPackThermistor[i], String.format(Locale.US, "%.1f °C", t));
                    if (t < minTemp) minTemp = t;
                    if (t > maxTemp) maxTemp = t;
                } else {
                    Ui.set(tvPackThermistor[i], Ui.DASH);
                }
            }
        }

        if (maxTemp > -Double.MAX_VALUE && minTemp < Double.MAX_VALUE) {
            double deltaT = maxTemp - minTemp;
            if (badgeThermalSpread != null) {
                Ui.set(badgeThermalSpread, String.format(Locale.US, "%.1f °C", deltaT));
            }
            if (badgeThermalVerdict != null) {
                if (maxTemp < 40.0) {
                    Ui.set(badgeThermalVerdict, "OPTIMAL");
                    badgeThermalVerdict.setTextColor(Ui.POSITIVE);
                } else if (maxTemp < 50.0) {
                    Ui.set(badgeThermalVerdict, "WARM");
                    badgeThermalVerdict.setTextColor(Ui.WARNING);
                } else {
                    Ui.set(badgeThermalVerdict, "OVERHEAT");
                    badgeThermalVerdict.setTextColor(Ui.ERROR);
                }
            }
        }

        else {
            Ui.set(badgeThermalSpread, Ui.DASH);
            Ui.set(badgeThermalVerdict, Ui.DASH);
            badgeThermalVerdict.setTextColor(Ui.MUTED);
        }
        double refPackTemp = maxTemp > -Double.MAX_VALUE ? maxTemp : s.packC;
        Ui.applyTempIcon(thermalHeaderIcon, refPackTemp, 40.0, 50.0);

        // 3. Update Battery Energy, Health & Cycles
        if (tvEnergySoh != null) {
            double effectiveSoh = !Double.isNaN(s.sohCalculated) ? s.sohCalculated : s.soh;
            if (!Double.isNaN(effectiveSoh)) {
                if (!Double.isNaN(s.soh) && Math.abs(s.soh - effectiveSoh) > 0.5) {
                    Ui.set(tvEnergySoh, String.format(Locale.US, "%.2f %% (BMS: %.2f%%)", effectiveSoh, s.soh));
                } else {
                    Ui.set(tvEnergySoh, String.format(Locale.US, "%.2f %%", effectiveSoh));
                }
            } else {
                Ui.set(tvEnergySoh, Ui.DASH);
            }
        }
        if (tvEnergySoc != null) {
            Ui.set(tvEnergySoc, !Double.isNaN(s.soc) ? String.format(Locale.US, "%.2f %%", s.soc) : Ui.DASH);
        }
        if (tvEnergyCycleKwh != null) {
            Ui.set(tvEnergyCycleKwh, !Double.isNaN(s.cycleKwh) ? String.format(Locale.US, "%.2f kWh", s.cycleKwh) : Ui.DASH);
        }
        if (tvEnergyPackV != null) {
            double pv = !Double.isNaN(s.packMeasuredV) ? s.packMeasuredV : s.packV;
            Ui.set(tvEnergyPackV, !Double.isNaN(pv) ? String.format(Locale.US, "%.3f V", pv > 100 ? pv / 1000.0 : pv) : Ui.DASH);
        }
        if (tvEnergyBusV != null) {
            double bv = !Double.isNaN(s.busV) ? s.busV : s.mcuV;
            Ui.set(tvEnergyBusV, !Double.isNaN(bv) ? String.format(Locale.US, "%.3f V", bv) : Ui.DASH);
        }
        if (tvEnergyCurrentA != null) {
            Ui.set(tvEnergyCurrentA, !Double.isNaN(s.packA) ? String.format(Locale.US, "%+.2f A", s.packA) : Ui.DASH);
            tvEnergyCurrentA.setTextColor(!Double.isNaN(s.packA) && s.packA > 0 ? Ui.POSITIVE : Ui.TEXT);
        }

        // 4. Update BMS Safe Operating Envelope
        if (badgeContactor != null) {
            String cName = s.contactorName();
            Ui.set(badgeContactor, cName);
            if ("CLOSED".equalsIgnoreCase(cName)) {
                statusColor(badgeContactor, Ui.POSITIVE, Ui.alpha(Ui.POSITIVE, 0x22));
            } else if ("PRECHARGE".equalsIgnoreCase(cName)) {
                statusColor(badgeContactor, Ui.PRIMARY, Ui.alpha(Ui.PRIMARY, 0x22));
            } else {
                statusColor(badgeContactor, Ui.DIM, Ui.SURFACE_HIGH);
            }
        }
        if (tvMaxDischargeCurrent != null) {
            Ui.set(tvMaxDischargeCurrent, !Double.isNaN(s.maxDischargeCurrent) ? String.format(Locale.US, "%.2f A", s.maxDischargeCurrent) : Ui.DASH);
        }
        if (tvMaxChargeCurrent != null) {
            Ui.set(tvMaxChargeCurrent, !Double.isNaN(s.maxChargeCurrent) ? String.format(Locale.US, "%.2f A", s.maxChargeCurrent) : Ui.DASH);
        }
        if (tvMaxDischargePower != null) {
            Ui.set(tvMaxDischargePower, !Double.isNaN(s.maxDischargePower) ? String.format(Locale.US, "%.2f kW", s.maxDischargePower) : Ui.DASH);
        }
        if (tvMaxRegenPower != null) {
            Ui.set(tvMaxRegenPower, !Double.isNaN(s.maxRegenPower) ? String.format(Locale.US, "%.2f kW", s.maxRegenPower) : Ui.DASH);
        }
        if (tvChargeCutoffVolt != null) {
            Ui.set(tvChargeCutoffVolt, !Double.isNaN(s.chargeVoltageLimit) && s.chargeVoltageLimit > 10 ? String.format(Locale.US, "%.2f V", s.chargeVoltageLimit) : Ui.DASH);
        }
        if (tvAvailableCapacity != null) {
            Ui.set(tvAvailableCapacity, !Double.isNaN(s.availableCapacityPct) ? String.format(Locale.US, "%.0f %%", s.availableCapacityPct) : Ui.DASH);
        }

        // 4b. Passive Cell Balancing (Embedded in 14-Series Card)
        if (tvBalChargerMode != null) {
            String cm = s.chargerModeName();
            setTextIfChanged(tvBalChargerMode, cm);
            tvBalChargerMode.setTextColor("BALANCING".equals(cm) ? Ui.POSITIVE : ("CC CHARGE".equals(cm) || "CV CHARGE".equals(cm) || "CV END".equals(cm) ? Ui.PRIMARY : Ui.TEXT));
        }
        int activeBal = s.activeBalancingCount();
        if (tvBalBleedPower != null) {
            double bleedW = s.bleedPowerW();
            boolean received = false;
            for (long at : s.balancingAt) received |= at > 0;
            setTextIfChanged(tvBalBleedPower, received ? String.format(Locale.US, "%.2f W", bleedW) : Ui.DASH);
            tvBalBleedPower.setTextColor(activeBal > 0 ? Ui.POSITIVE : Ui.TEXT);
        }
        if (tvBalCardResTemp != null) {
            setTextIfChanged(tvBalCardResTemp, !Double.isNaN(s.balancingTemp)
                    ? String.format(Locale.US, "%.2f °C", s.balancingTemp) : Ui.DASH);
            tvBalCardResTemp.setTextColor(Double.isNaN(s.balancingTemp) ? Ui.TEXT
                    : (s.balancingTemp >= 75 ? Ui.ERROR : (s.balancingTemp >= 55 ? Ui.WARNING : Ui.TEXT)));
        }

        // 5. Update Motor & Powertrain Telemetry
        if (tvThrottle != null) {
            if (!Double.isNaN(s.throttleV)) {
                Ui.set(tvThrottle, String.format(Locale.US, "%.2f V", s.throttleV));
                tvThrottle.setTextColor(s.throttleV > 1.2 ? Ui.POSITIVE : Ui.PRIMARY);
            } else {
                Ui.set(tvThrottle, Ui.DASH);
            }
        }
        if (tvMotorRpm != null) {
            Ui.set(tvMotorRpm, !Double.isNaN(s.rpm) ? String.format(Locale.US, "%.0f RPM", s.rpm) : Ui.DASH);
        }
        if (tvMotorTorque != null) {
            Ui.set(tvMotorTorque, !Double.isNaN(s.motorTorque) ? String.format(Locale.US, "%.3f Nm", s.motorTorque) : Ui.DASH);
        }
        if (tvMotorCurrent != null) {
            Ui.set(tvMotorCurrent, !Double.isNaN(s.motorCurrent) ? String.format(Locale.US, "%.1f A", s.motorCurrent) : Ui.DASH);
        }
        if (tvMcuVoltage != null) {
            Ui.set(tvMcuVoltage, !Double.isNaN(s.mcuV) ? String.format(Locale.US, "%.3f V", s.mcuV) : Ui.DASH);
        }
        if (tvMcuTemp != null) {
            Ui.set(tvMcuTemp, !Double.isNaN(s.mcuC) ? String.format(Locale.US, "%.2f °C", s.mcuC) : Ui.DASH);
        }
        if (tvMotorTemp != null) {
            Ui.set(tvMotorTemp, !Double.isNaN(s.motorC) ? String.format(Locale.US, "%.2f °C", s.motorC) : Ui.DASH);
        }
        double motorRef = Double.isNaN(s.mcuC) ? s.motorC
                : Double.isNaN(s.motorC) ? s.mcuC : Math.max(s.mcuC, s.motorC);
        Ui.applyTempIcon(motorTempIcon, motorRef, 55.0, 70.0);
        if (tvMotorFreq != null) {
            Ui.set(tvMotorFreq, !Double.isNaN(s.motorFreq) ? String.format(Locale.US, "%.0f Hz", s.motorFreq) : Ui.DASH);
        }

        // 6. Update Auxiliary 12V & Power Rails
        if (badgeAuxCharging != null) {
            boolean isAuxChg = s.auxBatteryCharging == 1;
            Ui.set(badgeAuxCharging, s.auxBatteryCharging < 0 ? Ui.DASH : isAuxChg ? "Charging" : "Standby");
            statusColor(badgeAuxCharging, isAuxChg ? Ui.POSITIVE : Ui.DIM, isAuxChg ? Ui.alpha(Ui.POSITIVE, 0x22) : Ui.SURFACE_HIGH);
        }
        if (tvDcdcVolt != null) {
            Ui.set(tvDcdcVolt, !Double.isNaN(s.dcdcVoltage) && s.dcdcVoltage > 5 ? String.format(Locale.US, "%.2f V", s.dcdcVoltage) : Ui.DASH);
        }
        if (tvAuxStatus != null) {
            Ui.set(tvAuxStatus, s.auxBatteryCharging < 0 ? Ui.DASH : s.auxBatteryCharging == 1 ? "Charging" : "Standby");
        }
        if (tvAuxDrain != null) {
            Ui.set(tvAuxDrain, !Double.isNaN(s.auxIdleDrainAh) ? String.format(Locale.US, "%.2f Ah", s.auxIdleDrainAh) : Ui.DASH);
        }
        if (tvPgood3v8 != null) {
            Ui.set(tvPgood3v8, s.pgood3v8 == 1 ? "Good" : s.pgood3v8 == 0 ? "Fault" : Ui.DASH);
            tvPgood3v8.setTextColor(s.pgood3v8 == 0 ? Ui.ERROR : s.pgood3v8 == 1 ? Ui.POSITIVE : Ui.MUTED);
        }
        if (tvPgood5v0 != null) {
            Ui.set(tvPgood5v0, s.pgood5v0 == 1 ? "Good" : s.pgood5v0 == 0 ? "Fault" : Ui.DASH);
            tvPgood5v0.setTextColor(s.pgood5v0 == 0 ? Ui.ERROR : s.pgood5v0 == 1 ? Ui.POSITIVE : Ui.MUTED);
        }
        if (tvBrakePadWear != null) {
            Ui.set(tvBrakePadWear, !Double.isNaN(s.brakePadStatus) ? String.format(Locale.US, "%.2f V", s.brakePadStatus) : Ui.DASH);
        }

        // 7. Update Charger & Session Intelligence
        if (badgeChargerStatus != null) {
            if (s.charging == 1) {
                double kw = s.powerW() / 1000.0;
                Ui.set(badgeChargerStatus, Double.isFinite(kw) ? String.format(Locale.US, "Charging · %.2f kW", Math.abs(kw)) : "Charging");
                statusColor(badgeChargerStatus, Ui.POSITIVE, Ui.alpha(Ui.POSITIVE, 0x22));
            } else if (s.plugged == 1) {
                Ui.set(badgeChargerStatus, "PLUGGED IN (IDLE)");
                statusColor(badgeChargerStatus, Ui.PRIMARY, Ui.alpha(Ui.PRIMARY, 0x22));
            } else {
                Ui.set(badgeChargerStatus, s.plugged == 0 ? "Unplugged" : Ui.DASH);
                statusColor(badgeChargerStatus, Ui.DIM, Ui.SURFACE_HIGH);
            }
        }
        if (tvChargeRate != null) {
            Ui.set(tvChargeRate, !Double.isNaN(s.chargeRate) && s.chargeRate > 0 ? String.format(Locale.US, "%.1f %%/h", s.chargeRate) : Ui.DASH);
        }
        if (tvTotalChargeTime != null) {
            Ui.set(tvTotalChargeTime, !Double.isNaN(s.totalChargeTime) ? String.format(Locale.US, "%.0f min", s.totalChargeTime) : Ui.DASH);
        }
        if (tvSessionKwh != null) {
            Ui.set(tvSessionKwh, !Double.isNaN(s.sessionKwh) ? String.format(Locale.US, "%.2f Wh", s.sessionKwh) : Ui.DASH);
        }
        if (tvSessionAh != null) {
            Ui.set(tvSessionAh, !Double.isNaN(s.sessionAh) ? String.format(Locale.US, "%.2f Ah", s.sessionAh) : Ui.DASH);
        }
        if (tvTimeTo80 != null) {
            Ui.set(tvTimeTo80, !Double.isNaN(s.timeToCharge80) && s.timeToCharge80 > 0 ? String.format(Locale.US, "%.0f min", s.timeToCharge80) : Ui.DASH);
        }
        if (tvTimeTo100 != null) {
            Ui.set(tvTimeTo100, !Double.isNaN(s.timeToCharge100) && s.timeToCharge100 > 0 ? String.format(Locale.US, "%.0f min", s.timeToCharge100) : Ui.DASH);
        }
        if (tvFcTimeTo80 != null) {
            Ui.set(tvFcTimeTo80, !Double.isNaN(s.timeToChargeFC80) && s.timeToChargeFC80 > 0 ? String.format(Locale.US, "%.0f min", s.timeToChargeFC80) : Ui.DASH);
        }
        if (tvFcTimeTo100 != null) {
            Ui.set(tvFcTimeTo100, !Double.isNaN(s.timeToChargeFC100) && s.timeToChargeFC100 > 0 ? String.format(Locale.US, "%.0f min", s.timeToChargeFC100) : Ui.DASH);
        }

        // 7b. Update Slow Charger Card
        if (badgeSlowCharger != null) {
            if (s.scFaultBits > 0 || s.scFaultInfo > 0) {
                Ui.set(badgeSlowCharger, "Fault");
                statusColor(badgeSlowCharger, Ui.ERROR, Ui.alpha(Ui.ERROR, 0x22));
            } else if (s.charging == 1) {
                Ui.set(badgeSlowCharger, "Active");
                statusColor(badgeSlowCharger, Ui.POSITIVE, Ui.alpha(Ui.POSITIVE, 0x22));
            } else if (s.chargerConnectedState > 0 || s.chargerPluggedInFlag == 1) {
                Ui.set(badgeSlowCharger, "Connected");
                statusColor(badgeSlowCharger, Ui.PRIMARY, Ui.alpha(Ui.PRIMARY, 0x22));
            } else {
                Ui.set(badgeSlowCharger, s.scMode >= 0 ? "Idle" : Ui.DASH);
                statusColor(badgeSlowCharger, Ui.DIM, Ui.SURFACE_HIGH);
            }
        }
        if (tvScConnected != null) {
            String cs;
            switch (s.chargerConnectedState) {
                case 0: cs = "Disconnected"; break;
                case 1: cs = "State 1"; break;
                case 2: cs = "Connected"; break;
                case 3: cs = "State 3"; break;
                default: cs = Ui.DASH; break;
            }
            Ui.set(tvScConnected, cs);
            tvScConnected.setTextColor(s.chargerConnectedState == 2 ? Ui.POSITIVE : Ui.TEXT);
        }
        if (tvScPlugged != null) {
            Ui.set(tvScPlugged, s.chargerPluggedInFlag < 0 ? Ui.DASH : (s.chargerPluggedInFlag == 1 ? "Yes" : "No"));
            tvScPlugged.setTextColor(s.chargerPluggedInFlag == 1 ? Ui.POSITIVE : Ui.TEXT);
        }
        if (tvScMode != null) {
            if (s.scMode >= 0) {
                Ui.set(tvScMode, s.slowChargerModeName() + (s.charging == 1 ? " · On" : " · Off"));
            } else {
                Ui.set(tvScMode, Ui.DASH);
            }
        }
        if (tvScFaultCode != null) {
            Ui.set(tvScFaultCode, s.scFaultInfo >= 0 ? String.valueOf(s.scFaultInfo) : Ui.DASH);
            tvScFaultCode.setTextColor(s.scFaultInfo > 0 ? Ui.WARNING : (s.scFaultInfo == 0 ? Ui.POSITIVE : Ui.TEXT));
        }
        if (tvScAvailV != null) {
            Ui.set(tvScAvailV, !Double.isNaN(s.chargerAvailVolt) ? String.format(Locale.US, "%.1f V", s.chargerAvailVolt) : Ui.DASH);
        }
        if (tvScAvailA != null) {
            Ui.set(tvScAvailA, !Double.isNaN(s.chargerAvailCurrent) ? String.format(Locale.US, "%.1f A", s.chargerAvailCurrent) : Ui.DASH);
        }
        if (tvScFaults != null) {
            if (s.scFaultBits < 0) {
                Ui.set(tvScFaults, Ui.DASH);
                tvScFaults.setTextColor(Ui.TEXT);
            } else if (s.scFaultBits == 0) {
                Ui.set(tvScFaults, "None");
                tvScFaults.setTextColor(Ui.POSITIVE);
            } else {
                String[] labels = {"Short", "Undertemp", "Overtemp", "Low AC", "Rectifier",
                        "Auth Err", "BMS Timeout", "Data Corrupt", "Ctrl Timeout"};
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < labels.length; i++) {
                    if ((s.scFaultBits & (1 << i)) != 0) {
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(labels[i]);
                    }
                }
                Ui.set(tvScFaults, sb.toString());
                tvScFaults.setTextColor(Ui.ERROR);
            }
        }
        if (tvScSerial != null) {
            Ui.set(tvScSerial, s.chargerSerial >= 0 ? String.valueOf(s.chargerSerial) : Ui.DASH);
        }
        if (tvScMfg != null) {
            Ui.set(tvScMfg, s.chargerMfg >= 0 ? String.valueOf(s.chargerMfg) : Ui.DASH);
        }
        if (tvScFwHw != null) {
            if (s.chargerFw >= 0 || s.chargerHw >= 0) {
                String fw = s.chargerFw >= 0 ? String.valueOf(s.chargerFw) : Ui.DASH;
                String hw = s.chargerHw >= 0 ? String.valueOf(s.chargerHw) : Ui.DASH;
                Ui.set(tvScFwHw, fw + " / " + hw);
            } else {
                Ui.set(tvScFwHw, Ui.DASH);
            }
        }
        if (tvScBl != null) {
            Ui.set(tvScBl, s.chargerBl >= 0 ? String.valueOf(s.chargerBl) : Ui.DASH);
        }

        // 7c. Update Hypercharger (DC Fast) Card
        boolean fcFault = s.fcSysError == 1 || s.fcMalfunction == 1 || s.fcIncompatible == 1 || s.fcEstop > 0;
        boolean fcActive = (!Double.isNaN(s.fcOutputV) && s.fcOutputV > 0)
                || (!Double.isNaN(s.fcOutputA) && s.fcOutputA > 0)
                || s.fcEvseStatus == 1;
        if (badgeHyperCharger != null) {
            if (!s.hasFc508 && !s.hasFc509) {
                Ui.set(badgeHyperCharger, Ui.DASH);
                statusColor(badgeHyperCharger, Ui.DIM, Ui.SURFACE_HIGH);
            } else if (fcFault) {
                Ui.set(badgeHyperCharger, "Fault");
                statusColor(badgeHyperCharger, Ui.ERROR, Ui.alpha(Ui.ERROR, 0x22));
            } else if (fcActive) {
                Ui.set(badgeHyperCharger, "Active");
                statusColor(badgeHyperCharger, Ui.POSITIVE, Ui.alpha(Ui.POSITIVE, 0x22));
            } else if (s.fcEvseReady == 1) {
                Ui.set(badgeHyperCharger, "Ready");
                statusColor(badgeHyperCharger, Ui.PRIMARY, Ui.alpha(Ui.PRIMARY, 0x22));
            } else {
                Ui.set(badgeHyperCharger, "Idle");
                statusColor(badgeHyperCharger, Ui.DIM, Ui.SURFACE_HIGH);
            }
        }
        if (tvFcOutV != null) {
            Ui.set(tvFcOutV, s.hasFc509 && !Double.isNaN(s.fcOutputV) ? String.format(Locale.US, "%.1f V", s.fcOutputV) : Ui.DASH);
        }
        if (tvFcOutA != null) {
            Ui.set(tvFcOutA, s.hasFc509 && !Double.isNaN(s.fcOutputA) ? String.format(Locale.US, "%.1f A", s.fcOutputA) : Ui.DASH);
        }
        if (tvFcAvailPwr != null) {
            Ui.set(tvFcAvailPwr, s.hasFc509 && !Double.isNaN(s.fcAvailPowerW) ? String.format(Locale.US, "%.0f W", s.fcAvailPowerW) : Ui.DASH);
        }
        if (tvFcRemTime != null) {
            Ui.set(tvFcRemTime, s.hasFc509 && !Double.isNaN(s.fcRemTimeMin) && s.fcRemTimeMin > 0
                    ? String.format(Locale.US, "%.0f min", s.fcRemTimeMin) : Ui.DASH);
        }
        if (tvFcRatedV != null) {
            Ui.set(tvFcRatedV, s.hasFc508 && !Double.isNaN(s.fcRatedV) ? String.format(Locale.US, "%.1f V", s.fcRatedV) : Ui.DASH);
        }
        if (tvFcAvailA != null) {
            Ui.set(tvFcAvailA, s.hasFc508 && !Double.isNaN(s.fcAvailA) ? String.format(Locale.US, "%.1f A", s.fcAvailA) : Ui.DASH);
        }
        if (tvFcLimitV != null) {
            Ui.set(tvFcLimitV, s.hasFc508 && !Double.isNaN(s.fcConfirmedLimitV) ? String.format(Locale.US, "%.1f V", s.fcConfirmedLimitV) : Ui.DASH);
        }
        if (tvFcProtocol != null) {
            Ui.set(tvFcProtocol, s.hasFc509 && s.fcProtocolNum >= 0 ? String.valueOf(s.fcProtocolNum) : Ui.DASH);
        }
        if (tvFcReady != null) {
            if (s.hasFc508) {
                String r = s.fcEvseReady == 1 ? "Yes" : (s.fcEvseReady == 0 ? "No" : Ui.DASH);
                String st = s.fcEvseStatus >= 0 ? String.valueOf(s.fcEvseStatus) : Ui.DASH;
                Ui.set(tvFcReady, r + " / " + st);
            } else {
                Ui.set(tvFcReady, Ui.DASH);
            }
        }
        if (tvFcEstop != null) {
            Ui.set(tvFcEstop, !s.hasFc508 || s.fcEstop < 0 ? Ui.DASH : (s.fcEstop == 0 ? "Clear" : "Active (" + s.fcEstop + ")"));
            tvFcEstop.setTextColor(s.hasFc508 && s.fcEstop > 0 ? Ui.ERROR : Ui.TEXT);
        }
        if (tvFcWaitStop != null) {
            if (s.hasFc508) {
                Ui.set(tvFcWaitStop, (s.fcWaiting < 0 ? Ui.DASH : String.valueOf(s.fcWaiting))
                        + " / " + (s.fcStopCtrl < 0 ? Ui.DASH : String.valueOf(s.fcStopCtrl)));
            } else {
                Ui.set(tvFcWaitStop, Ui.DASH);
            }
        }
        if (tvFcFaults != null) {
            if (!s.hasFc508) {
                Ui.set(tvFcFaults, Ui.DASH);
                tvFcFaults.setTextColor(Ui.TEXT);
            } else if (!fcFault) {
                Ui.set(tvFcFaults, "None");
                tvFcFaults.setTextColor(Ui.POSITIVE);
            } else {
                StringBuilder sb = new StringBuilder();
                if (s.fcSysError == 1) sb.append("Sys");
                if (s.fcMalfunction == 1) { if (sb.length() > 0) sb.append(", "); sb.append("EVSE"); }
                if (s.fcIncompatible == 1) { if (sb.length() > 0) sb.append(", "); sb.append("Incompat"); }
                Ui.set(tvFcFaults, sb.length() > 0 ? sb.toString() : "E-Stop");
                tvFcFaults.setTextColor(Ui.ERROR);
            }
        }
        if (tvFcVoltCtrl != null) {
            Ui.set(tvFcVoltCtrl, s.fcVoltageCtrlOpt < 0 ? Ui.DASH : String.valueOf(s.fcVoltageCtrlOpt));
        }
        if (tvFcBilling != null) {
            if (s.fcPaymentState >= 0 || s.fcDueStatus >= 0) {
                String pay = s.fcPaymentState >= 0 ? String.valueOf(s.fcPaymentState) : Ui.DASH;
                String due = s.fcDueStatus >= 0 ? String.valueOf(s.fcDueStatus) : Ui.DASH;
                Ui.set(tvFcBilling, pay + " / " + due);
            } else {
                Ui.set(tvFcBilling, Ui.DASH);
            }
        }

        // 7d. Update Hardware Sense Card
        if (tvSenseFc12v != null) {
            Ui.set(tvSenseFc12v, !Double.isNaN(s.fcSense12v) ? String.format(Locale.US, "%.1f", s.fcSense12v) : Ui.DASH);
        }
        if (tvSenseFcContactor != null) {
            Ui.set(tvSenseFcContactor, !Double.isNaN(s.fcContactorSense) ? String.format(Locale.US, "%.1f mA", s.fcContactorSense) : Ui.DASH);
        }
        if (tvSenseCpw12v != null) {
            Ui.set(tvSenseCpw12v, !Double.isNaN(s.cpwSense12v) ? String.format(Locale.US, "%.1f", s.cpwSense12v) : Ui.DASH);
        }
        if (tvSenseCpwV != null) {
            Ui.set(tvSenseCpwV, !Double.isNaN(s.cpwVoltageSense) ? String.format(Locale.US, "%.1f", s.cpwVoltageSense) : Ui.DASH);
        }
        if (tvCmdFcTrx != null) {
            Ui.set(tvCmdFcTrx, s.fcCanTrxStandby < 0 ? Ui.DASH : (s.fcCanTrxStandby == 1 ? "Standby" : "Active"));
        }
        if (tvCmdCpw != null) {
            Ui.set(tvCmdCpw, s.cpwCtrlCmd < 0 ? Ui.DASH : (s.cpwCtrlCmd == 1 ? "On" : "Off"));
        }
        if (tvCmdFcContPos != null) {
            Ui.set(tvCmdFcContPos, s.fcContactorPosCmd < 0 ? Ui.DASH : (s.fcContactorPosCmd == 1 ? "On" : "Off"));
        }
        if (tvCmdFcContNeg != null) {
            Ui.set(tvCmdFcContNeg, s.fcContactorNegCmd < 0 ? Ui.DASH : (s.fcContactorNegCmd == 1 ? "On" : "Off"));
        }
        if (tvPinAuxChg != null) {
            Ui.set(tvPinAuxChg, s.auxChgPin < 0 ? Ui.DASH : (s.auxChgPin == 1 ? "High" : "Low"));
        }
        if (tvPinPlugSense != null) {
            Ui.set(tvPinPlugSense, s.plugSensePin < 0 ? Ui.DASH : (s.plugSensePin == 1 ? "High" : "Low"));
        }

        // 8. Update Controls, Sensors & Safety Interlocks
        if (tvFrontBrake != null) {
            boolean p = s.frontBrake == 1;
            Ui.set(tvFrontBrake, s.frontBrake < 0 ? Ui.DASH : p ? "Pressed" : "Released");
            tvFrontBrake.setTextColor(p ? Ui.POSITIVE : Ui.TEXT);
        }
        if (tvRearBrake != null) {
            boolean p = s.rearBrake == 1;
            Ui.set(tvRearBrake, s.rearBrake < 0 ? Ui.DASH : p ? "Pressed" : "Released");
            tvRearBrake.setTextColor(p ? Ui.POSITIVE : Ui.TEXT);
        }
        if (tvBrakeRegen != null) {
            Ui.set(tvBrakeRegen, !Double.isNaN(s.brakeRegen) ? String.format(Locale.US, "%.0f %%", s.brakeRegen) : Ui.DASH);
        }
        Live currentLive = connected && bus != null ? bus.live() : null;
        int shownStand = recent(currentLive, "Side_Stand_Status", now) ? s.sideStandUp : -1;
        int shownSeat = recent(currentLive, "Seat_Lock_Status", now) ? s.seatUnlocked : -1;
        int shownLock = recent(currentLive, "Vehicle_state_BCM_ULock", now) ? s.unlocked : -1;
        if (tvStandStatus != null) {
            int standCol = shownStand < 0 ? Ui.MUTED : shownStand == 1 ? Ui.POSITIVE : Ui.WARNING;
            Ui.set(tvStandStatus, shownStand < 0 ? Ui.DASH : shownStand == 1 ? "Up" : "Down");
            tvStandStatus.setTextColor(standCol);
        }
        if (tvSeatStatus != null) {
            Ui.set(tvSeatStatus, shownSeat < 0 ? Ui.DASH : shownSeat == 1 ? "Unlocked" : "Locked");
            tvSeatStatus.setTextColor(shownSeat < 0 ? Ui.MUTED : shownSeat == 1 ? Ui.PRIMARY : Ui.TEXT);
            android.graphics.drawable.Drawable td = shownSeat < 0 ? null : ctx.getDrawable(
                    shownSeat == 1 ? R.drawable.ic_ola_trunk_opened : R.drawable.ic_ola_trunk_closed);
            tvSeatStatus.setCompoundDrawables(null, null, null, null);
            if (td != null) {
                td = td.mutate();
                td.setBounds(0, 0, Ui.dp(ctx, 16), Ui.dp(ctx, 16));
                td.setColorFilter(shownSeat == 1 ? Ui.PRIMARY : Ui.MUTED, android.graphics.PorterDuff.Mode.SRC_IN);
                tvSeatStatus.setCompoundDrawables(td, null, null, null);
                tvSeatStatus.setCompoundDrawablePadding(Ui.dp(ctx, 6));
            }
        }
        if (tvLockStatus != null) {
            Ui.set(tvLockStatus, shownLock < 0 ? Ui.DASH : shownLock == 1 ? "Unlocked" : "Locked");
            tvLockStatus.setTextColor(shownLock < 0 ? Ui.MUTED : shownLock == 1 ? Ui.PRIMARY : Ui.TEXT);
            android.graphics.drawable.Drawable ld = shownLock < 0 ? null : ctx.getDrawable(
                    shownLock == 1 ? R.drawable.ic_unlock : R.drawable.ic_lock);
            tvLockStatus.setCompoundDrawables(null, null, null, null);
            if (ld != null) {
                ld = ld.mutate();
                ld.setBounds(0, 0, Ui.dp(ctx, 16), Ui.dp(ctx, 16));
                ld.setColorFilter(shownLock == 1 ? Ui.PRIMARY : Ui.MUTED, android.graphics.PorterDuff.Mode.SRC_IN);
                tvLockStatus.setCompoundDrawables(ld, null, null, null);
                tvLockStatus.setCompoundDrawablePadding(Ui.dp(ctx, 6));
            }
        }
        if (tvFallState != null) {
            String f = s.fallName().toUpperCase(Locale.US);
            Ui.set(tvFallState, f);
            tvFallState.setTextColor("ACTIVE".equals(f) ? Ui.ERROR : Ui.TEXT);
        }
        if (tvTowState != null) {
            String t = s.towName().toUpperCase(Locale.US);
            Ui.set(tvTowState, t);
            tvTowState.setTextColor("ACTIVE".equals(t) ? Ui.ERROR : Ui.TEXT);
        }
        if (tvHillHold != null) {
            Ui.set(tvHillHold, s.hillName().toUpperCase(Locale.US));
        }
        if (tvRegenStatus != null) {
            Ui.set(tvRegenStatus, s.regenName().toUpperCase(Locale.US));
        }
        if (tvLeftBrakeCutoff != null) {
            boolean c = s.leftBrakeCutoff == 1;
            Ui.set(tvLeftBrakeCutoff, c ? "CUTOFF" : "RELEASED");
            tvLeftBrakeCutoff.setTextColor(c ? Ui.WARNING : Ui.TEXT);
        }
        if (tvRightBrakeCutoff != null) {
            boolean c = s.rightBrakeCutoff == 1;
            Ui.set(tvRightBrakeCutoff, c ? "CUTOFF" : "RELEASED");
            tvRightBrakeCutoff.setTextColor(c ? Ui.WARNING : Ui.TEXT);
        }

        if (deck.showing(systemPages.get(VehicleSystem.CONTROLS))) handlebar.render(connected ? bus.live() : null, now);

        // 10. Update Battery Lifetime & Health Analytics
        if (tvLifetimeCycles != null) {
            Ui.set(tvLifetimeCycles, !Double.isNaN(s.cycles) ? String.format(Locale.US, "%.0f Cycles", s.cycles) : Ui.DASH);
        }
        if (tvMaxDevCharge != null) {
            double d = !Double.isNaN(s.maxCellDevCharge) ? s.maxCellDevCharge : (bus != null && bus.live() != null ? bus.live().value("Max_Cell_Deviation_Observed_during_Charge") : Double.NaN);
            Ui.set(tvMaxDevCharge, !Double.isNaN(d) ? String.format(Locale.US, "%.0f mV", d * 1000) : Ui.DASH);
        }
        if (tvMaxDevDischarge != null) {
            double d = !Double.isNaN(s.maxCellDevDischarge) ? s.maxCellDevDischarge : (bus != null && bus.live() != null ? bus.live().value("Max_Cell_Deviation_Observed_during_Discharge") : Double.NaN);
            Ui.set(tvMaxDevDischarge, !Double.isNaN(d) ? String.format(Locale.US, "%.0f mV", d * 1000) : Ui.DASH);
        }
        if (tvBalancingEvents != null) {
            Ui.set(tvBalancingEvents, !Double.isNaN(s.lifetimeBalancingCount) ? String.format(Locale.US, "%.0f Counts", s.lifetimeBalancingCount) : Ui.DASH);
        }
        if (tvBalancingDuration != null) {
            Ui.set(tvBalancingDuration, !Double.isNaN(s.lifetimeBalancingDurationMin) ? String.format(Locale.US, "%.1f hrs", s.lifetimeBalancingDurationMin / 60.0) : Ui.DASH);
        }

        // 11. Update Advanced Diagnostics
        {
            if (tvThrottle2 != null) {
                Ui.set(tvThrottle2, !Double.isNaN(s.throttle2V) ? String.format(Locale.US, "%.2f V", s.throttle2V) : Ui.DASH);
            }
            if (tvIdleCount != null) {
                Ui.set(tvIdleCount, !Double.isNaN(s.idleThrottleCount) ? String.format(Locale.US, "%.0f", s.idleThrottleCount) : Ui.DASH);
            }
            if (tvDriveStartCount != null) {
                Ui.set(tvDriveStartCount, !Double.isNaN(s.driveStartThrottleCount) ? String.format(Locale.US, "%.0f", s.driveStartThrottleCount) : Ui.DASH);
            }
            if (tvRotorAngle != null) {
                Ui.set(tvRotorAngle, !Double.isNaN(s.rotorAngle) ? String.format(Locale.US, "%.1f °", s.rotorAngle) : Ui.DASH);
            }
            if (tvPositionCounter != null) {
                Ui.set(tvPositionCounter, !Double.isNaN(s.positionCounter) ? String.format(Locale.US, "%.0f", s.positionCounter) : "0");
            }
            if (tvAcceleration != null) {
                Ui.set(tvAcceleration, !Double.isNaN(s.acceleration) ? String.format(Locale.US, "%.2f m/s²", s.acceleration) : Ui.DASH);
            }
            if (tvInclination != null) {
                Ui.set(tvInclination, !Double.isNaN(s.inclinationDeg) ? String.format(Locale.US, "%.1f °", s.inclinationDeg) : Ui.DASH);
            }
            if (tvGradientAxes != null) {
                String gx = !Double.isNaN(s.gradientX) ? String.format(Locale.US, "%.0f", s.gradientX) : "0";
                String gy = !Double.isNaN(s.gradientY) ? String.format(Locale.US, "%.0f", s.gradientY) : "0";
                String gz = !Double.isNaN(s.gradientZ) ? String.format(Locale.US, "%.0f", s.gradientZ) : "0";
                Ui.set(tvGradientAxes, gx + " / " + gy + " / " + gz + " °");
            }
            if (tvGyroAngle != null) {
                Ui.set(tvGyroAngle, !Double.isNaN(s.gyroTheta) ? String.format(Locale.US, "%.1f °", s.gyroTheta) : Ui.DASH);
            }
            if (tvAmbientLight != null) {
                Ui.set(tvAmbientLight, !Double.isNaN(s.ambientLight) ? String.format(Locale.US, "%.0f lux", s.ambientLight) : Ui.DASH + " lux");
            }
            if (tvMbmsFw != null) {
                String bmsVer = !s.mbmsFw.isEmpty() ? s.mbmsFw : "";
                if (!s.bmsSecondaryFw.isEmpty()) {
                    bmsVer = bmsVer.isEmpty() ? ("P2 " + s.bmsSecondaryFw) : (bmsVer + " / " + s.bmsSecondaryFw);
                }
                Ui.set(tvMbmsFw, !bmsVer.isEmpty() ? bmsVer : Ui.DASH);
            }
            if (tvBmsBl != null) {
                Ui.set(tvBmsBl, !s.mbmsBl.isEmpty() ? s.mbmsBl : Ui.DASH);
            }
            if (tvMcuFw != null) {
                Ui.set(tvMcuFw, !s.mcuFw.isEmpty() ? s.mcuFw : Ui.DASH);
            }
            if (tvVcuFw != null) {
                Ui.set(tvVcuFw, !s.vcuFw.isEmpty() ? s.vcuFw : Ui.DASH);
            }
            if (tvVcuBl != null) {
                Ui.set(tvVcuBl, !s.vcuBl.isEmpty() ? s.vcuBl : Ui.DASH);
            }
            if (tvHuFw != null) {
                Ui.set(tvHuFw, !s.huFw.isEmpty() ? s.huFw : Ui.DASH);
            }
            if (tvHuBl != null) {
                Ui.set(tvHuBl, !s.huBl.isEmpty() ? s.huBl : Ui.DASH);
            }
            if (tvTcuSw != null) {
                String tStr;
                if (!s.ec200Fw.isEmpty() && !s.bleFw.isEmpty()) {
                    tStr = "EC200 " + s.ec200Fw + " · BLE " + s.bleFw;
                } else if (!s.ec200Fw.isEmpty()) {
                    tStr = "EC200 " + s.ec200Fw;
                } else if (!s.bleFw.isEmpty()) {
                    tStr = "BLE " + s.bleFw;
                } else {
                    tStr = !s.tcuSw.isEmpty() ? s.tcuSw : Ui.DASH;
                }
                Ui.set(tvTcuSw, tStr);
            }
            if (tvBmsResetInfo != null) {
                Ui.set(tvBmsResetInfo, s.bmsResetCounter >= 0
                        ? String.format(Locale.US, "%d", s.bmsResetCounter) : Ui.DASH);
            }
            if (tvVcuResetInfo != null) {
                Ui.set(tvVcuResetInfo, s.vcuResetCounter >= 0
                        ? String.format(Locale.US, "%d", s.vcuResetCounter) : Ui.DASH);
            }
            if (tvDiagnosticActivity != null) {
                String activity = recentDiagnosticActivity(s, System.currentTimeMillis());
                Ui.set(tvDiagnosticActivity, activity);
                tvDiagnosticActivity.setTextColor("Quiet".equals(activity) ? Ui.MUTED : Ui.PRIMARY);
            }
            if (tvAfeDebugInfo != null) {
                Ui.set(tvAfeDebugInfo, String.valueOf(s.mcuZeroDropouts));
                tvAfeDebugInfo.setTextColor(s.mcuZeroDropouts > 0 ? Ui.WARNING : Ui.TEXT);
            }
            if (tvAfeStatusRow != null) {
                if (s.afeFault1 >= 0) {
                    Ui.set(tvAfeStatusRow, String.format(Locale.US, "0x%04X · 0x%04X",
                            s.afeFault1, Math.max(0, s.afeFault2)));
                    tvAfeStatusRow.setTextColor((s.afeFault1 > 0 || s.afeFault2 > 0) ? Ui.WARNING : Ui.POSITIVE);
                } else {
                    Ui.set(tvAfeStatusRow, Ui.DASH);
                    tvAfeStatusRow.setTextColor(Ui.MUTED);
                }
            }
            if (tvEsclStatus != null) {
                Ui.set(tvEsclStatus, s.esclName());
            }
            if (tvVehicleSw != null) {
                Ui.set(tvVehicleSw, !s.vehicleSw.isEmpty() ? s.vehicleSw : Ui.DASH);
            }
            if (tvBmsHwVariant != null) {
                Ui.set(tvBmsHwVariant, s.bmsHwVariant >= 0 ? String.valueOf(s.bmsHwVariant) : Ui.DASH);
            }
            if (tvBmsDipVariant != null) {
                Ui.set(tvBmsDipVariant, s.bmsDipSwitchVariant >= 0 ? String.valueOf(s.bmsDipSwitchVariant) : Ui.DASH);
            }
            if (tvBoostCharger != null) {
                Ui.set(tvBoostCharger, s.boostChargerType < 0 ? Ui.DASH : (s.boostChargerType == 1 ? "Yes" : "No"));
            }
            if (tvFrontBrakeV != null) {
                Ui.set(tvFrontBrakeV, !Double.isNaN(s.frontBrakeAnalogV)
                        ? String.format(Locale.US, "%.2f V", s.frontBrakeAnalogV) : Ui.DASH);
            }
            if (tvRearBrakeV != null) {
                Ui.set(tvRearBrakeV, !Double.isNaN(s.rearBrakeAnalogV)
                        ? String.format(Locale.US, "%.2f V", s.rearBrakeAnalogV) : Ui.DASH);
            }
            if (tvHardBrakes != null) {
                Ui.set(tvHardBrakes, !Double.isNaN(s.hardBrakingCount)
                        ? String.format(Locale.US, "%.0f", s.hardBrakingCount) : Ui.DASH);
            }
            if (tvHillHoldCount != null) {
                Ui.set(tvHillHoldCount, !Double.isNaN(s.hillHoldCount)
                        ? String.format(Locale.US, "%.0f", s.hillHoldCount) : Ui.DASH);
            }
            if (tvMcuRails != null) {
                if (!Double.isNaN(s.mcuIgnition12V) || !Double.isNaN(s.mcuSupply5V)) {
                    String v12 = !Double.isNaN(s.mcuIgnition12V) ? String.format(Locale.US, "%.1fV", s.mcuIgnition12V) : Ui.DASH;
                    String v5 = !Double.isNaN(s.mcuSupply5V) ? String.format(Locale.US, "%.1fV", s.mcuSupply5V) : Ui.DASH;
                    Ui.set(tvMcuRails, v12 + " / " + v5);
                } else {
                    Ui.set(tvMcuRails, Ui.DASH);
                }
            }
            if (tvMcu3v3 != null) {
                Ui.set(tvMcu3v3, !Double.isNaN(s.mcuSupply3v3)
                        ? String.format(Locale.US, "%.2f V", s.mcuSupply3v3) : Ui.DASH);
            }
            if (tvMcuCanTxErr != null) {
                Ui.set(tvMcuCanTxErr, !Double.isNaN(s.mcuCanTxErrCount)
                        ? String.format(Locale.US, "%.0f", s.mcuCanTxErrCount) : Ui.DASH);
                tvMcuCanTxErr.setTextColor(!Double.isNaN(s.mcuCanTxErrCount) && s.mcuCanTxErrCount > 0 ? Ui.WARNING : Ui.TEXT);
            }
            if (tvMcuCanFail != null) {
                Ui.set(tvMcuCanFail, !Double.isNaN(s.mcuCanFailCount)
                        ? String.format(Locale.US, "%.0f", s.mcuCanFailCount) : Ui.DASH);
                tvMcuCanFail.setTextColor(!Double.isNaN(s.mcuCanFailCount) && s.mcuCanFailCount > 0 ? Ui.WARNING : Ui.TEXT);
            }
            if (tvMilLamp != null) {
                Ui.set(tvMilLamp, s.milWarningLamp >= 0 ? String.valueOf(s.milWarningLamp) : Ui.DASH);
                tvMilLamp.setTextColor(s.milWarningLamp > 0 ? Ui.WARNING : Ui.TEXT);
            }
            if (tvAccidentRecov != null) {
                Ui.set(tvAccidentRecov, s.accidentRecovered < 0 ? Ui.DASH : (s.accidentRecovered == 1 ? "Yes" : "No"));
            }
            if (tvTamperWake != null) {
                Ui.set(tvTamperWake, s.tamperPseudoWakeup < 0 ? Ui.DASH : (s.tamperPseudoWakeup == 1 ? "Yes" : "No"));
            }
        }

    }

    private void statusColor(TextView badge, int foreground, int fill) {
        if (badge.getCurrentTextColor() == foreground) return;
        badge.setTextColor(foreground);
        badge.setBackground(null);
    }

    private static boolean recent(Live live, String signal, long now) {
        long at = live == null ? 0 : live.valueAtMs(signal);
        return at > 0 && at <= now && now - at <= 6000;
    }

    private static String recentDiagnosticActivity(Live.Snapshot s, long now) {
        StringBuilder out = new StringBuilder();
        appendDiagnosticActivity(out, "VCU", s.vcuDiagnosticRequestSid, s.vcuDiagnosticRequestAt, now);
        appendDiagnosticActivity(out, "BMS", s.bmsDiagnosticRequestSid, s.bmsDiagnosticRequestAt, now);
        appendDiagnosticActivity(out, "MCU", s.mcuDiagnosticRequestSid, s.mcuDiagnosticRequestAt, now);
        return out.length() == 0 ? "Quiet" : out.toString();
    }

    private static void appendDiagnosticActivity(StringBuilder out, String ecu, int sid, long at, long now) {
        if (sid < 0 || at <= 0 || now < at || now - at > 12000) return;
        if (out.length() > 0) out.append(" · ");
        out.append(ecu).append(' ').append(String.format(Locale.US, "0x%02X", sid));
    }

    private void updateCatalog(Live.Snapshot s) {
        if (catalogItemViews.isEmpty() || bus.live() == null || catalogScroll == null) return;
        if (!catalogScroll.isShown()) return;
        android.graphics.Rect visible = new android.graphics.Rect();
        for (int i = 0; i < catalogItemViews.size() && i < catalogFilteredItems.size(); i++) {
            View row = catalogItemViews.get(i);
            if (!row.getGlobalVisibleRect(visible)) continue;
            ParameterCatalog.Item item = catalogFilteredItems.get(i);
            if (row instanceof ViewGroup) {
                ViewGroup top = (ViewGroup) ((ViewGroup) row).getChildAt(0);
                if (top != null && top.getChildCount() > 1 && top.getChildAt(1) instanceof TextView) {
                    TextView tvVal = (TextView) top.getChildAt(1);
                    String liveVal = catalog.resolveLiveValue(item, bus.live(), s);
                    if (!liveVal.contentEquals(tvVal.getText())) {
                        tvVal.setText(liveVal);
                        boolean isDash = liveVal == null || liveVal.isEmpty() || Ui.DASH.equals(liveVal);
                        tvVal.setTextColor(isDash ? Ui.MUTED : Ui.PRIMARY);
                    }
                }
            }
        }
    }

    private static String measure(double value, int decimals, String unit) {
        return Double.isFinite(value) ? Ui.fmt(value, decimals) + " " + unit : Ui.DASH;
    }

    private static String version(String value) {
        return value == null || value.isEmpty() ? Ui.DASH : value;
    }

    private static void setTextIfChanged(TextView tv, String text) {
        if (tv != null && text != null && !text.contentEquals(tv.getText())) {
            tv.setText(text);
        }
    }
}
