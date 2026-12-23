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
    private CellVoltageCard cellVoltage;
    private TextView telemetryState;
    private TextView tvResistance;
    private Ui.Kv cellSpread;
    private Ui.Kv lamps, packPower;
    private Ui.Kv moveOs, mcuHardware, displaySw, wifiSw, bleFw;
    private View motorOutputCard;

    // 3. 8-Point Battery Pack Thermal Heatmap
    private ImageView thermalHeaderIcon;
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
    private final List<View> catalogItemViews = new ArrayList<>();
    private final List<ParameterCatalog.Item> catalogFilteredItems = new ArrayList<>();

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
        }
    }

    void openCellSpread() {
        PanelDeck.Page battery = systemPages.get(VehicleSystem.BATTERY);
        deck.open(battery);
        renderFromSnapshot();
        battery.scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                battery.scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                if (deck.showing(battery)) battery.scroll.scrollTo(0, cellVoltage.view.getTop());
                return true;
            }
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
        telemetryState.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        telemetryState.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 10));
        telemetryState.setBackground(Ui.round(ctx, Ui.alpha(Ui.WARNING, Ui.isDarkTheme() ? 0x1E : 0x18), 14, 0));
        telemetryState.setVisibility(View.GONE);
        deck.home.add(telemetryState);
        Ui.RouteGroup powertrain = deck.home.group("Powertrain");
        Ui.RouteGroup electronics = deck.home.group("Vehicle Electronics");
        for (VehicleSystem system : VehicleSystem.values()) {
            if (system == VehicleSystem.HEAD_UNIT) continue;
            PanelDeck.Page page = deck.page(system.title);
            systemPages.put(system, page);
            Ui.RouteGroup group = system.inPowertrain() ? powertrain : electronics;
            group.link(system.icon, system.title, "", () -> openSystem(system));
        }
        PanelDeck.Page battery = systemPages.get(VehicleSystem.BATTERY);
        PanelDeck.Page motor = systemPages.get(VehicleSystem.MOTOR);
        PanelDeck.Page controls = systemPages.get(VehicleSystem.CONTROLS);
        PanelDeck.Page auxiliary = systemPages.get(VehicleSystem.AUXILIARY);
        PanelDeck.Page firmwarePage = deck.page("Firmware & Resets");
        deck.home.group("Service").link(R.drawable.ic_firmware, "Firmware & Resets",
                "", () -> deck.open(firmwarePage));
        signalsPage = deck.page("Search Signals");
        deck.home.group("Reference").link(R.drawable.ic_search, "Search Signals",
                "", () -> {
                    deck.open(signalsPage);
                    if (catalogFilteredItems.isEmpty()) filterCatalog();
                });

        cellVoltage = new CellVoltageCard(activity);

        LinearLayout batterySummary = metricCard(R.drawable.battery_android_full_24, "Battery Summary");
        LinearLayout summaryRow1 = Ui.row(ctx);
        LinearLayout summarySoc = createMetricTile("State of Charge", Ui.DASH, Ui.PRIMARY);
        tvSummarySoc = (TextView) summarySoc.getChildAt(1);
        attachTooltip(summarySoc, "Battery State of Charge", "BMS", "Pack_SOC_00", "0x11C",
                "0% - 100%", "Remaining usable state of charge reported by the Battery Management System.");
        LinearLayout summaryPower = createMetricTile("Pack Power", Ui.DASH, Ui.TEXT);
        tvSummaryPower = (TextView) summaryPower.getChildAt(1);
        attachTooltip(summaryPower, "Live Pack Power", "BMS", "Pack_Power", "0x150",
                "Regen - Peak kW", "Instantaneous electrical power drawn from or returned to the battery pack.");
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
        attachTooltip(summaryCurrent, "Battery Pack Current", "BMS", "Pack_Current", "0x150",
                "Charge - Discharge A", "Live current flowing into (positive/charge) or out of (negative/discharge) the pack.");
        summaryRow2.addView(summaryVoltage);
        addGridDivider(summaryRow2);
        summaryRow2.addView(summaryCurrent);
        batterySummary.addView(summaryRow2);

        LinearLayout summaryRow3 = Ui.row(ctx);
        summaryRow3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout summaryMean = createMetricTile("Mean Cell", Ui.DASH, Ui.TEXT);
        tvSummaryMeanCell = (TextView) summaryMean.getChildAt(1);
        attachTooltip(summaryMean, "Mean Cell Voltage", "BMS", "Cell_Voltage_Mean", "0x1A5–0x1AA",
                "3.00 V - 4.20 V", "Arithmetic average voltage across all fresh 14S cell group readings.");
        LinearLayout summarySpread = createMetricTile("Cell Spread", Ui.DASH, Ui.MUTED);
        tvSummarySpread = (TextView) summarySpread.getChildAt(1);
        attachTooltip(summarySpread, "Pack Cell Spread", "BMS", "Cell_Voltage_Delta", "0x1A5–0x1AA",
                "< 30 mV healthy", "Voltage difference between the highest and lowest cell groups. Compare at matching SOC and load.");
        summaryRow3.addView(summaryMean);
        addGridDivider(summaryRow3);
        summaryRow3.addView(summarySpread);
        batterySummary.addView(summaryRow3);

        LinearLayout detailsToggle = Ui.row(ctx);
        detailsToggle.setGravity(Gravity.CENTER_VERTICAL);
        detailsToggle.setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 11), Ui.dp(ctx, 4), Ui.dp(ctx, 2));
        TextView detailsLabel = Ui.text(ctx, "Pack Details", 12f, Ui.MUTED);
        detailsLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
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
        attachTooltip(summaryMax, "Highest Cell Group", "BMS", "Max_Cell_Voltage", "0x1A5–0x1AA",
                "3.00 V - 4.20 V", "Highest currently reporting series cell group voltage in the 14S pack.");
        LinearLayout summaryMin = createMetricTile("Min Cell", Ui.DASH, Ui.PRIMARY);
        tvSummaryMinCell = (TextView) summaryMin.getChildAt(1);
        tvSummaryMinCellChip = addMetricTileContext(summaryMin, Ui.PRIMARY);
        attachTooltip(summaryMin, "Lowest Cell Group", "BMS", "Min_Cell_Voltage", "0x1A5–0x1AA",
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
        attachTooltip(summaryRdc, "Pack DC Internal Resistance", "BMS", "Pack_Internal_Resistance", "0x150",
                "35 mΩ - 65 mΩ", "Calculated DC equivalent internal series resistance of the battery stack.");
        batteryDetails.addView(summaryMax);
        addGridDivider(batteryDetails);
        batteryDetails.addView(summaryMin);
        addGridDivider(batteryDetails);
        batteryDetails.addView(summaryRdc);
        batterySummary.addView(batteryDetails);
        detailsToggle.setOnClickListener(v -> {
            boolean expand = batteryDetails.getVisibility() != View.VISIBLE;
            batteryDetails.setVisibility(expand ? View.VISIBLE : View.GONE);
            detailsChevron.animate().rotation(expand ? 180f : 0f).setDuration(160L).start();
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
        badgeThermalVerdict = Ui.pin(ctx, Ui.DASH, Ui.MUTED);
        thermalHeaderIcon = Ui.sectionIcon(ctx, R.drawable.ic_temp_0, Ui.SURFACE_HIGH);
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
                "0.0 °C - 5.0 °C", "Exact |PDU 01 − PDU 02| computed from the same 0x1A8 frame (0.1 °C precision, avoiding the 0.5 °C downward rounding of 0x1A7). Falls back to 0x1A7 if one sensor is missing.");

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
        attachTooltip(tDisA, "Max Discharge Current Limit", "BMS", "Overall_Discharge_current_limit", "0x170",
                "0 A - 180 A", "Continuous safe discharge current limit enforced by MBMS based on cell temperature.");

        LinearLayout tChgA = Ui.subCard(ctx, "Charge Current", Ui.DASH, Ui.TEXT);
        tvMaxChargeCurrent = (TextView) tChgA.getChildAt(1);
        attachTooltip(tChgA, "Max Charge Current Limit", "BMS", "Overall_Charge_current_limit", "0x170",
                "0 A - 40 A", "Maximum allowable charging current accepted by BMS from slow or fast charger.");

        eGrid1.addView(tDisA);
        addGridDivider(eGrid1);
        eGrid1.addView(tChgA);
        bmsEnvCard.addView(eGrid1);

        LinearLayout eGrid2 = Ui.row(ctx);
        eGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tDisKw = Ui.subCard(ctx, "Discharge Power", Ui.DASH, Ui.TEXT);
        tvMaxDischargePower = (TextView) tDisKw.getChildAt(1);
        attachTooltip(tDisKw, "Max Discharge Power Limit", "BMS", "Overall_Discharge_Power_Limit", "0x170",
                "0 kW - 8.5 kW", "Instantaneous maximum powertrain power envelope allowed for motor inverter.");

        LinearLayout tRegKw = Ui.subCard(ctx, "Regen Power Limit", Ui.DASH, Ui.TEXT);
        tvMaxRegenPower = (TextView) tRegKw.getChildAt(1);
        attachTooltip(tRegKw, "Max Regen Power Limit", "BMS", "Overall_Regen_Power_Limit", "0x170",
                "0 kW - 2.5 kW", "Maximum regenerative kinetic braking power envelope allowed to recharge pack.");

        eGrid2.addView(tDisKw);
        addGridDivider(eGrid2);
        eGrid2.addView(tRegKw);
        bmsEnvCard.addView(eGrid2);

        LinearLayout eGrid3 = Ui.row(ctx);
        eGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tCutV = Ui.subCard(ctx, "Cutoff Voltage", Ui.DASH, Ui.TEXT);
        tvChargeCutoffVolt = (TextView) tCutV.getChildAt(1);
        attachTooltip(tCutV, "Charge Cutoff Voltage Limit", "BMS", "Overall_Charge_Voltage_limit", "0x170",
                "57.8 V - 58.8 V", "Upper hardware protection voltage limit terminating pack charging.");

        LinearLayout tAvailCap = Ui.subCard(ctx, "Available Capacity", Ui.DASH, Ui.PRIMARY);
        tvAvailableCapacity = (TextView) tAvailCap.getChildAt(1);
        attachTooltip(tAvailCap, "Usable Pack Capacity", "BMS", "Available_Capacity_00", "0x170",
                "0 % - 100 %", "Available net energy capacity for traction motor propulsion.");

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
        attachTooltip(tDevChg, "Max Cell Spread in Charge", "BMS", "Max_Cell_Deviation_Observed_during_Charge", "0x6D8",
                "0 mV - 60 mV", "Worst cell voltage deviation recorded during battery charging.");

        LinearLayout tDevDis = Ui.subCard(ctx, "Max Spread (Dis)", Ui.DASH, Ui.TEXT);
        tvMaxDevDischarge = (TextView) tDevDis.getChildAt(1);
        attachTooltip(tDevDis, "Max Cell Spread in Discharge", "BMS", "Max_Cell_Deviation_Observed_during_Discharge", "0x6D8",
                "0 mV - 80 mV", "Worst cell voltage deviation recorded during full-throttle acceleration.");

        lGrid2.addView(tDevChg);
        addGridDivider(lGrid2);
        lGrid2.addView(tDevDis);
        lifeCard.addView(lGrid2);

        LinearLayout lGrid3 = Ui.row(ctx);
        lGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tBalEv = Ui.subCard(ctx, "Balancing Events", Ui.DASH, Ui.TEXT);
        tvBalancingEvents = (TextView) tBalEv.getChildAt(1);
        attachTooltip(tBalEv, "Balancing Trigger Count", "BMS", "Number_of_times_balancing_started_due_to_Deviation", "0x6D8",
                "Count", "Lifetime number of times cell balancing was triggered by cell voltage deviation.");

        LinearLayout tBalDur = Ui.subCard(ctx, "Balancing Time", Ui.DASH, Ui.TEXT);
        tvBalancingDuration = (TextView) tBalDur.getChildAt(1);
        attachTooltip(tBalDur, "Total Balancing Duration", "BMS", "Total_Balancing_Duration", "0x6D8",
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
                "0 %/h - 120 %/h", "Real-time battery charging speed expressed in percentage per hour.");

        LinearLayout tDuration = Ui.subCard(ctx, "Session Duration", Ui.DASH, Ui.TEXT);
        tvTotalChargeTime = (TextView) tDuration.getChildAt(1);
        attachTooltip(tDuration, "Total Charge Time", "BMS", "Total_Charge_Time", "0x190",
                "0 min - 500 min", "Elapsed time in minutes for current active charging session.");

        cGrid1.addView(tRate);
        addGridDivider(cGrid1);
        cGrid1.addView(tDuration);
        chgCard.addView(cGrid1);

        LinearLayout cGrid2 = Ui.row(ctx);
        cGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tSessKwh = Ui.subCard(ctx, "Session Energy", Ui.DASH, Ui.TEXT);
        tvSessionKwh = (TextView) tSessKwh.getChildAt(1);
        attachTooltip(tSessKwh, "Session Energy Charged", "BMS", "Total_Kwhr_Charged_in_the_Mode", "0x6D8",
                "0.00 kWh - 4.50 kWh", "Cumulative electrical energy delivered from AC charger in this session.");

        LinearLayout tSessAh = Ui.subCard(ctx, "Session Throughput", Ui.DASH, Ui.TEXT);
        tvSessionAh = (TextView) tSessAh.getChildAt(1);
        attachTooltip(tSessAh, "Session Ampere-Hours", "BMS", "Factored_Charge_Amphr", "0x6D8",
                "0.00 Ah - 85.00 Ah", "Cumulative electrical charge in ampere-hours delivered in this session.");

        cGrid2.addView(tSessKwh);
        addGridDivider(cGrid2);
        cGrid2.addView(tSessAh);
        chgCard.addView(cGrid2);

        LinearLayout cycleEnergy = Ui.row(ctx);
        cycleEnergy.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tCycleKwh = Ui.subCard(ctx, "Energy This Cycle", Ui.DASH, Ui.TEXT);
        tvEnergyCycleKwh = (TextView) tCycleKwh.getChildAt(1);
        attachTooltip(tCycleKwh, "Accumulated Cycle kWh", "BMS", "Kwhr_Accumulated_Current_Cycle", "0x6D8",
                "0.0 kWh - 4.5 kWh", "Integrated kilowatt-hours delivered into battery in current charge session.");

        cycleEnergy.addView(tCycleKwh);
        chgCard.addView(cycleEnergy);

        LinearLayout cGrid3 = Ui.row(ctx);
        cGrid3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tEta80 = Ui.subCard(ctx, "Slow Charge to 80%", Ui.DASH, Ui.TEXT);
        tvTimeTo80 = (TextView) tEta80.getChildAt(1);
        attachTooltip(tEta80, "Time to 80% (Slow)", "BMS", "Time_to_chargeSC_80", "0x190",
                "0 min - 300 min", "Estimated minutes remaining to reach 80% SoC on portable AC charger.");

        LinearLayout tEta100 = Ui.subCard(ctx, "Slow Charge to 100%", Ui.DASH, Ui.TEXT);
        tvTimeTo100 = (TextView) tEta100.getChildAt(1);
        attachTooltip(tEta100, "Time to 100% (Slow)", "BMS", "Time_to_Full_chargeSC_00", "0x190",
                "0 min - 380 min", "Estimated minutes remaining to reach 100% full charge on portable AC charger.");

        cGrid3.addView(tEta80);
        addGridDivider(cGrid3);
        cGrid3.addView(tEta100);
        chgCard.addView(cGrid3);

        LinearLayout cGrid4 = Ui.row(ctx);
        cGrid4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tFc80 = Ui.subCard(ctx, "Hypercharge to 80%", Ui.DASH, Ui.PRIMARY);
        tvFcTimeTo80 = (TextView) tFc80.getChildAt(1);
        attachTooltip(tFc80, "Time to 80% (Hypercharge)", "BMS", "Time_to_chargeFC_80", "0x190",
                "0 min - 25 min", "Estimated minutes remaining to reach 80% SoC on DC Hypercharger network.");

        LinearLayout tFc100 = Ui.subCard(ctx, "Hypercharge to 100%", Ui.DASH, Ui.TEXT);
        tvFcTimeTo100 = (TextView) tFc100.getChildAt(1);
        attachTooltip(tFc100, "Time to 100% (Hypercharge)", "BMS", "Time_to_chargeFC_100", "0x190",
                "0 min - 45 min", "Estimated minutes remaining to reach 100% full charge on DC Hypercharger network.");

        cGrid4.addView(tFc80);
        addGridDivider(cGrid4);
        cGrid4.addView(tFc100);
        chgCard.addView(cGrid4);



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
        attachTooltip(tFreq, "Motor Frequency", "MCU", "Motor_Frequency", "0x313",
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
        motorTempIcon = Ui.sectionIcon(ctx, R.drawable.ic_temp_0, Ui.SURFACE_HIGH);
        motorTemps.addView(Ui.cardHeader(ctx, motorTempIcon, "Motor & Inverter", null));
        motorTemps.addView(mGrid4);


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
        attachTooltip(tAuxSt, "Aux 12V Battery State", "VCU", "Charging_status_of_AUX_battery", "0x6BE",
                "Standby / Charging", "State of the auxiliary low-voltage battery trickle charging circuit.");

        axGrid1.addView(tDcdc);
        addGridDivider(axGrid1);
        axGrid1.addView(tAuxSt);
        auxCard.addView(axGrid1);

        LinearLayout axGrid2 = Ui.row(ctx);
        axGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tDrain = Ui.subCard(ctx, "Idle Drain", Ui.DASH, Ui.TEXT);
        tvAuxDrain = (TextView) tDrain.getChildAt(1);
        attachTooltip(tDrain, "Auxiliary Idle Drain", "VCU", "Total_Ah_Lost_in_charging_Aux_battery_in_Idle", "0x6BE",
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
        attachTooltip(tFrBrake, "Front Brake Switch", "VCU", "BRAKE_L_SIGNAL", "0x15B",
                "RELEASED / PRESSED", "Front hydraulic brake lever microswitch sensor.");

        LinearLayout tRrBrake = Ui.subCard(ctx, "Rear Brake", Ui.DASH, Ui.TEXT);
        tvRearBrake = (TextView) tRrBrake.getChildAt(1);
        attachTooltip(tRrBrake, "Rear Brake Switch", "VCU", "BRAKE_R_SIGNAL", "0x15B",
                "RELEASED / PRESSED", "Rear hydraulic brake lever microswitch sensor.");

        ctrlGrid1.addView(tFrBrake);
        addGridDivider(ctrlGrid1);
        ctrlGrid1.addView(tRrBrake);
        ctrlCard.addView(ctrlGrid1);

        LinearLayout ctrlGrid2 = Ui.row(ctx);
        ctrlGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tRegen = Ui.subCard(ctx, "Brake Regen", Ui.DASH, Ui.PRIMARY);
        tvBrakeRegen = (TextView) tRegen.getChildAt(1);
        attachTooltip(tRegen, "Brake Regen Percentage", "MCU", "Brake_Regen_Percentage", "0x113",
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
        attachTooltip(tSeat, "Under-Seat Latch Status", "VCU", "Seat_Lock_Status", "0x6C1",
                "LOCKED / UNLOCKED", "Electric trunk lock latch physical position.");

        LinearLayout tLock = Ui.subCard(ctx, "Vehicle Lock", Ui.DASH, Ui.TEXT);
        tvLockStatus = (TextView) tLock.getChildAt(1);
        attachTooltip(tLock, "Vehicle Security State", "VCU", "Vehicle_state_BCM_ULock", "0x144",
                "LOCKED / UNLOCKED", "Central vehicle anti-theft immobilization security state.");

        ctrlGrid3.addView(tStand);
        addGridDivider(ctrlGrid3);
        ctrlGrid3.addView(tSeat);
        ctrlCard.addView(ctrlGrid3);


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
        attachTooltip(tPosCount, "Motor Position Counter", "MCU", "Position_Counter", "0x113", "Counts", "Motor resolver electronic position counter pulses.");



        LinearLayout aGrid2 = Ui.row(ctx);
        aGrid2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tRotAng = Ui.subCard(ctx, "Rotor Resolver Angle", Ui.DASH + " °", Ui.PRIMARY);
        tvRotorAngle = (TextView) tRotAng.getChildAt(1);
        attachTooltip(tRotAng, "Rotor Resolver Angle", "MCU", "Rotor_Angle", "0x113", "0.0 ° - 360.0 °", "High-speed electrical rotor position angle for FOC commutation.");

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
        attachTooltip(tAxes, "Gradient Axes (X/Y/Z)", "VCU", "Gradient_Information_X_axis", "0x363", "Degrees", "3-axis gradient inclination information.");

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
        attachTooltip(tMbms, "BMS Application Firmware", "BMS", "MBMS_Firmware_Version", "0x620", "Version", "Primary BMS application firmware build decoded from CAN 0x620.");

        LinearLayout tBmsBl = Ui.subCard(ctx, "Bootloader", Ui.DASH, Ui.TEXT);
        tvBmsBl = (TextView) tBmsBl.getChildAt(1);
        attachTooltip(tBmsBl, "BMS Bootloader Version", "BMS", "BMS00_Bootloader_version", "0x612", "Version", "BMS primary bootloader revision broadcast on CAN 0x612.");

        cEcu1.addView(tMbms);
        addGridDivider(cEcu1);
        cEcu1.addView(tBmsBl);
        bmsFw.addView(cEcu1);

        LinearLayout cEcu2 = Ui.row(ctx);
        cEcu2.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tMcu = Ui.subCard(ctx, "Firmware", Ui.DASH, Ui.TEXT);
        tvMcuFw = (TextView) tMcu.getChildAt(1);
        attachTooltip(tMcu, "MCU Firmware Version", "MCU", "MCU_Firmware_Version", "0x623", "Version", "Motor Control Unit FOC inverter firmware decoded from CAN 0x623.");

        LinearLayout tVcu = Ui.subCard(ctx, "Firmware", Ui.DASH, Ui.TEXT);
        tvVcuFw = (TextView) tVcu.getChildAt(1);
        attachTooltip(tVcu, "VCU Firmware", "VCU", "VCU_Firmware_Version", "0x679", "Version", "Vehicle Control Unit application firmware revision (0x679).");

        LinearLayout tVcuBl = Ui.subCard(ctx, "Bootloader", Ui.DASH, Ui.TEXT);
        tvVcuBl = (TextView) tVcuBl.getChildAt(1);
        attachTooltip(tVcuBl, "VCU Bootloader", "VCU", "VCU_Bootloader_Version", "0x632", "Version", "Vehicle Control Unit bootloader revision (0x632).");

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
        attachTooltip(tVcuRst, "VCU Reset History", "VCU", "VCU_System_Reset_Counter", "0x7D6 / 0x7D7", "Counter / Flags", "Passive reset counter and cause flags broadcast by the VCU. Memory and stack bytes remain raw until their firmware meaning is proven.");
        vcuResetRow.addView(tVcuRst);
        vcuFw.addView(vcuResetRow);

        LinearLayout cEcu3 = Ui.row(ctx);
        cEcu3.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tHu = Ui.subCard(ctx, "Firmware", Ui.DASH, Ui.TEXT);
        tvHuFw = (TextView) tHu.getChildAt(1);
        attachTooltip(tHu, "Head Unit OS Version", "HU", "HU_Firmware_Version", "0x634", "MoveOS", "Touchscreen Head Unit application firmware revision (0x634).");

        LinearLayout tHuBl = Ui.subCard(ctx, "Bootloader", Ui.DASH, Ui.TEXT);
        tvHuBl = (TextView) tHuBl.getChildAt(1);
        attachTooltip(tHuBl, "Head Unit Bootloader", "HU", "HU_Bootloader_Version", "0x635", "Version", "Touchscreen Head Unit bootloader revision (0x635).");

        LinearLayout tTcu = Ui.subCard(ctx, "TCU Firmware", Ui.DASH, Ui.TEXT);
        tvTcuSw = (TextView) tTcu.getChildAt(1);
        attachTooltip(tTcu, "TCU Firmware", "TCU", "TCU_SW_version", "0x697", "Version", "Telematics firmware version.");

        cEcu3.addView(tHu);
        addGridDivider(cEcu3);
        cEcu3.addView(tHuBl);
        huFw.addView(cEcu3);
        LinearLayout telematics = Ui.row(ctx);
        telematics.addView(tTcu);
        communications.addView(telematics);

        LinearLayout cEcu4 = Ui.row(ctx);
        cEcu4.setPadding(0, Ui.dp(ctx, 8), 0, 0);
        LinearLayout tBmsRst = Ui.subCard(ctx, "Resets", Ui.DASH, Ui.TEXT);
        tvBmsResetInfo = (TextView) tBmsRst.getChildAt(1);
        attachTooltip(tBmsRst, "BMS FlexNVM Reset Counter", "BMS", "BMS_System_Reset_Counter", "0x7E6", "Counter / Flags", "Hardware reset counter and reset-cause flags (WDOG/LVD/POR/SW) broadcast on 0x7E6.");

        LinearLayout tAfeDbg = Ui.subCard(ctx, "MCU Drops", Ui.DASH, Ui.TEXT);
        tvAfeDebugInfo = (TextView) tAfeDbg.getChildAt(1);
        attachTooltip(tAfeDbg, "MCU Frame Dropouts", "MCU", "MCU_Frame_Drops", "0x313", "0 = Clean", "Observed all-zero 0x313 MCU frame dropouts during this session.");

        cEcu4.addView(tBmsRst);
        addGridDivider(cEcu4);
        cEcu4.addView(tAfeDbg);
        bmsFw.addView(cEcu4);

        motor.add(motorCard);
        motor.add(motorTemps);
        motor.add(motorSensors);
        controls.add(handlebar.view);
        controls.add(ctrlCard);
        controls.add(throttle);
        controls.add(lights);
        controls.add(controlSensors);
        battery.add(batterySummary);
        battery.add(cellVoltage.view);
        battery.add(cellsCard);
        battery.add(thermalCard);
        battery.add(chgCard);
        battery.add(bmsEnvCard);
        battery.add(lifeCard);
        firmwarePage.add(bmsFw);
        firmwarePage.add(motorFw);
        firmwarePage.add(vcuFw);
        firmwarePage.add(huFw);
        firmwarePage.add(communications);
        buildCatalogSection(signalsPage.body);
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
        tvCatalogCountBadge = Ui.text(ctx, total + " signals", 11, Ui.MUTED);
        catalogRowsContainer = Ui.column(ctx);

        // Search is the primary control; the All filter already carries the total count.
        catalogRowsContainer.addView(Ui.searchBar(ctx, query -> {
            signalQuery = query.trim().toLowerCase(Locale.ROOT);
            filterCatalog();
        }, "Search for \"Pack current\"", "Search for \"Cell voltage\"",
                "Search for \"Motor RPM\"", "Search for \"CAN 0x120\""));

        // Equal controller filters follow the uniform outline-free segmented bar.
        LinearLayout chipsRow = Ui.segmentedContainer(ctx);
        LinearLayout.LayoutParams chipsRowLp = new LinearLayout.LayoutParams(-1, -2);
        chipsRowLp.topMargin = Ui.dp(ctx, 10);
        chipsRowLp.bottomMargin = Ui.dp(ctx, 12);
        String[] cats = {"ALL", "BMS", "MCU", "VCU"};

        for (int i = 0; i < cats.length; i++) {
            final String catKey = cats[i];
            boolean isSel = selectedCategory.equals(catKey);
            int count = catKey.equals("ALL") ? total : catalog.getByCategory(catKey).size();
            Button chip = Ui.segmentButton(ctx, (catKey.equals("ALL") ? "All" : catKey) + " (" + count + ")", null);
            chip.setTextSize(11f);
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

        // Items Container
        LinearLayout itemsBox = Ui.column(ctx);
        itemsBox.setId(View.generateViewId());
        catalogRowsContainer.addView(itemsBox);

        catalogSection.addView(catalogRowsContainer);
        content.addView(catalogSection);
    }

    private void filterCatalog() {
        if (catalogRowsContainer == null) return;
        LinearLayout itemsBox = (LinearLayout) catalogRowsContainer.getChildAt(2);
        if (itemsBox == null) return;

        itemsBox.removeAllViews();
        catalogItemViews.clear();
        catalogFilteredItems.clear();

        String query = signalQuery;

        List<ParameterCatalog.Item> sourceList = selectedCategory.equals("ALL")
                ? catalog.getAll()
                : catalog.getByCategory(selectedCategory);

        int matched = 0;
        int shown = 0;
        final int MAX_DISPLAY = 60; // Smooth scrolling limit

        for (ParameterCatalog.Item item : sourceList) {
            boolean matches = query.isEmpty()
                    || item.name.toLowerCase(Locale.ROOT).contains(query)
                    || item.dbcName.toLowerCase(Locale.ROOT).contains(query)
                    || item.canIdHex.toLowerCase(Locale.ROOT).contains(query);

            if (matches) {
                matched++;
                if (shown >= MAX_DISPLAY) continue;
                catalogFilteredItems.add(item);
                View rowView = createCatalogItemRow(item);
                itemsBox.addView(rowView);
                catalogItemViews.add(rowView);
                if (shown < 8) Ui.reveal(rowView, shown * 12L);
                shown++;
            }
        }

        Ui.set(tvCatalogCountBadge, matched + (matched == 1 ? " signal" : " signals"));

        if (matched == 0) {
            TextView emptyText = Ui.text(ctx, "No matching diagnostic signals found.", 13, Ui.MUTED);
            emptyText.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 16));
            emptyText.setGravity(Gravity.CENTER);
            itemsBox.addView(emptyText);
        } else if (matched > MAX_DISPLAY) {
            TextView moreText = Ui.text(ctx, String.format(Locale.US,
                    "Showing 60 of %d signals · refine the search to narrow the list", matched), 11, Ui.DIM);
            moreText.setPadding(0, Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8));
            moreText.setGravity(Gravity.CENTER);
            itemsBox.addView(moreText);
        }
    }

    private View createCatalogItemRow(ParameterCatalog.Item item) {
        LinearLayout row = Ui.column(ctx);
        row.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 10));
        row.setBackground(Ui.round(ctx, Ui.SURFACE_HIGH, 12, 0));
        row.setMinimumHeight(Ui.dp(ctx, 72));
        row.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Ui.alpha(Ui.PRIMARY, 0x20)),
                null, Ui.round(ctx, android.graphics.Color.WHITE, 12, 0)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(ctx, 8);
        row.setLayoutParams(lp);

        // Top Row: Title + Live Value
        LinearLayout top = Ui.row(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvName = Ui.text(ctx, item.name, 14, Ui.TEXT);
        tvName.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvName.setMaxLines(2);
        tvName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(tvName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String liveVal = catalog.resolveLiveValue(item, bus != null ? bus.live() : null, bus != null ? bus.snapshot() : null);
        TextView tvVal = Ui.text(ctx, liveVal, 14, Ui.PRIMARY);
        tvVal.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(tvVal);
        row.addView(top);

        // Bottom Row: Category Pill + DBC Tag + Safe Range
        LinearLayout bot = Ui.row(ctx);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        bot.setPadding(0, Ui.dp(ctx, 4), 0, 0);

        TextView pill = Ui.pin(ctx, item.getEcuPillText(), Ui.MUTED);
        bot.addView(pill);

        if (!item.dbcName.isEmpty()) {
            String source = "  " + item.dbcName + (item.canIdHex.isEmpty() ? "" : "  ·  " + item.canIdHex);
            TextView tvDbc = Ui.text(ctx, source, 10, Ui.DIM);
            tvDbc.setTypeface(Typeface.MONOSPACE);
            tvDbc.setSingleLine(true);
            tvDbc.setEllipsize(android.text.TextUtils.TruncateAt.END);
            bot.addView(tvDbc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            View s = new View(ctx);
            bot.addView(s, new LinearLayout.LayoutParams(0, 1, 1f));
        }

        ImageView info = new ImageView(ctx);
        info.setImageResource(R.drawable.ic_info);
        info.setColorFilter(Ui.MUTED);
        info.setPadding(Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3));
        info.setBackground(Ui.round(ctx, Ui.SURFACE_MID, 10, 0));
        info.setContentDescription("Signal details");
        bot.addView(info, new LinearLayout.LayoutParams(Ui.dp(ctx, 24), Ui.dp(ctx, 24)));
        row.addView(bot);

        // Interactive Tap & Long-Press Handler
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(item.name + ", " + liveVal + ". Open signal details");
        View.OnClickListener clickListener = v -> {
            String currentLive = catalog.resolveLiveValue(item, bus != null ? bus.live() : null, bus != null ? bus.snapshot() : null);
            ParameterDialog.show(activity, item.name, item.category, currentLive, item.unit,
                    item.dbcName, item.canIdHex, item.safeRange, item.description);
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
            String liveVal = getLiveValForTile(title, dbcName);
            if ((liveVal == null || liveVal.isEmpty() || Ui.DASH.equals(liveVal))
                    && view instanceof ViewGroup && ((ViewGroup) view).getChildCount() >= 2
                    && ((ViewGroup) view).getChildAt(1) instanceof TextView) {
                CharSequence shown = ((TextView) ((ViewGroup) view).getChildAt(1)).getText();
                if (shown != null && shown.length() > 0) liveVal = shown.toString();
            }
            ParameterDialog.show(activity, title, category, liveVal, "", dbcName, canId, safeRange, desc);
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
        tile.setBackground(Ui.round(ctx, Ui.SURFACE_HIGH, 12, 0));

        TextView lbl = Ui.text(ctx, label.toUpperCase(Locale.ROOT), 10, Ui.DIM);
        lbl.setTypeface(Typeface.DEFAULT_BOLD);
        lbl.setLetterSpacing(0f);
        lbl.setSingleLine(true);
        lbl.setEllipsize(android.text.TextUtils.TruncateAt.END);

        TextView val = Ui.text(ctx, value, 16, valColor);
        val.setTypeface(Typeface.DEFAULT_BOLD);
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
        chip.setTypeface(Typeface.DEFAULT_BOLD);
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
        context.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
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
        String notice = !connected || fresh ? "" : s.frames == 0 ? "Waiting for latest frames to arrive" : "Live readings paused";
        Ui.set(telemetryState, notice);
        telemetryState.setVisibility(notice.isEmpty() ? View.GONE : View.VISIBLE);
        deck.setDetailNotice(!connected ? "Scooter disconnected"
                : s.frames == 0 ? "Waiting for vehicle data" : !fresh ? "Last seen · live readings paused" : "");
        if (deck.showing(deck.home)) return;
        if (deck.showing(signalsPage)) {
            updateCatalog(s);
            return;
        }
        if (deck.showing(systemPages.get(VehicleSystem.BATTERY))) {
            CellReadings cells = CellReadings.lastKnown(s, now);
            cellVoltage.render(s, cells, now);
            int delta = cells.spreadMv();
            boolean partial = delta >= 0 && cells.count < CellReadings.GROUPS;
            double mv = delta >= 0 ? delta : cells.reportedSpreadMv;
            String value = !Double.isFinite(mv) ? Ui.DASH : Math.round(mv) + " mV"
                    + (partial ? " observed" : delta < 0 ? " reported" : "");
            if (cells.spreadAt() > 0 && !CellReadings.fresh(cells.spreadAt(), now)) value += " · Last seen";
            cellSpread.set(value, CellVoltageCard.spreadColor(mv, partial));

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
            tvSummarySpread.setTextColor(CellVoltageCard.spreadColor(mv, partial));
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
                    statusColor(badgeThermalVerdict, Ui.POSITIVE, Ui.alpha(Ui.POSITIVE, 0x22));
                } else if (maxTemp < 50.0) {
                    Ui.set(badgeThermalVerdict, "WARM");
                    statusColor(badgeThermalVerdict, Ui.WARNING, Ui.alpha(Ui.WARNING, 0x22));
                } else {
                    Ui.set(badgeThermalVerdict, "OVERHEAT");
                    statusColor(badgeThermalVerdict, Ui.ERROR, Ui.alpha(Ui.ERROR, 0x22));
                }
            }
        }

        else {
            Ui.set(badgeThermalSpread, Ui.DASH);
            Ui.set(badgeThermalVerdict, Ui.DASH);
            statusColor(badgeThermalVerdict, Ui.MUTED, Ui.SURFACE_HIGH);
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
            Ui.set(tvAvailableCapacity, !Double.isNaN(s.availableCapacityAh) ? String.format(Locale.US, "%.2f %%", s.availableCapacityAh) : Ui.DASH);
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
            setTextIfChanged(tvBalBleedPower, received ? String.format(Locale.US, "%.2f W (%d CH)", bleedW, activeBal) : Ui.DASH);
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
            Ui.set(tvSessionKwh, !Double.isNaN(s.sessionKwh) ? String.format(Locale.US, "%.2f kWh", s.sessionKwh) : Ui.DASH);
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
                Ui.set(tvMbmsFw, !s.mbmsFw.isEmpty() ? s.mbmsFw : Ui.DASH);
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
                String tStr = !s.bleFw.isEmpty() ? ("BLE " + s.bleFw) : (!s.tcuSw.isEmpty() ? s.tcuSw : Ui.DASH);
                Ui.set(tvTcuSw, tStr);
            }
            if (tvBmsResetInfo != null) {
                if (s.bmsResetCounter >= 0) {
                    Ui.set(tvBmsResetInfo, String.format(Locale.US, "%d (%s)", s.bmsResetCounter,
                            s.bmsResetFlags.isEmpty() ? "OK" : s.bmsResetFlags));
                } else {
                    Ui.set(tvBmsResetInfo, Ui.DASH);
                }
            }
            if (tvVcuResetInfo != null) {
                if (s.vcuResetCounter >= 0) {
                    Ui.set(tvVcuResetInfo, String.format(Locale.US, "%d (%s)", s.vcuResetCounter,
                            s.vcuResetFlags.isEmpty() ? "OK" : s.vcuResetFlags));
                } else {
                    Ui.set(tvVcuResetInfo, Ui.DASH);
                }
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
        }

    }

    private void statusColor(TextView badge, int foreground, int fill) {
        if (badge.getCurrentTextColor() == foreground) return;
        badge.setTextColor(foreground);
        badge.setBackground(Ui.round(ctx, fill, 12, 0));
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
        if (!catalogItemViews.isEmpty() && bus.live() != null) {
            for (int i = 0; i < catalogItemViews.size() && i < catalogFilteredItems.size(); i++) {
                View row = catalogItemViews.get(i);
                ParameterCatalog.Item item = catalogFilteredItems.get(i);
                if (row instanceof ViewGroup) {
                    ViewGroup top = (ViewGroup) ((ViewGroup) row).getChildAt(0);
                    if (top != null && top.getChildCount() > 1 && top.getChildAt(1) instanceof TextView) {
                        TextView tvVal = (TextView) top.getChildAt(1);
                        String liveVal = catalog.resolveLiveValue(item, bus.live(), s);
                        if (!liveVal.contentEquals(tvVal.getText())) {
                            tvVal.setText(liveVal);
                        }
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
