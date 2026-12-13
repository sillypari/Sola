package dev.sola;

import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.sola.core.CellReadings;
import dev.sola.core.Faults;
import dev.sola.core.Live;
import dev.sola.core.VehicleInfo;
import dev.sola.core.VinDecoder;

/** At-a-glance vehicle identity, battery readings, faults and firmware. */
public final class VehicleTab implements Tab, Bus.Listener {
    private static final long VEHICLE_STALE_MS = 6000L;

    private final MainActivity activity;
    private final Conn conn;
    private final Bus bus;
    private final ScrollView page;

    private final LinearLayout banner;
    private final TextView bannerBody;

    private final TextView model;
    private final ImageView vehicleArtwork;
    private boolean artworkConnected;
    private final LinearLayout vehicleStates;
    private final TextView driveModeState;
    private final TextView lockState;
    private final TextView standState;
    private final LinearLayout vinRow;
    private final TextView tvVin;
    private final ImageView btnCopyVin;
    private final TextView moveOs;
    private final TextView odometer;
    private final TextView speed;
    private final TextView motorRpm;
    private final Ui.Kv variant;
    private final Ui.Kv uptime;

    private final TextView charge;
    private final ImageView batteryIcon;
    private int shownBatteryIcon;
    private final TextView ecoRange, normalRange, sportRange, hyperRange;
    private final TextView sohBadge;
    private final TextView chargeStatus;
    private final ChargeBar chargeBar;
    private final Ui.Kv voltage;
    private final Ui.Kv current;
    private final Ui.Kv power;
    private final Ui.Kv timeToFull;
    private final TextView range;
    private final TextView spread;

    private final ImageView tempOverviewIcon;
    private final Ui.Kv rowPackTemp;
    private final Ui.Kv rowMcuTemp;
    private final Ui.Kv rowMotorTemp;
    private final Ui.Kv rowSlope;
    private final Ui.Kv rowDcdc;
    private final Ui.Kv rowContactor;
    private final Ui.Kv rowEscl;

    private final Ui.Kv faultStatus;
    private final Ui.Kv faultSummary;
    private final Ui.Kv bmsFw;
    private final Ui.Kv mcuFw;
    private final Ui.Kv vcuFw;
    private final Ui.Kv headFw;
    private final Live.Snapshot empty = new Live.Snapshot();

    public VehicleTab(MainActivity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;

        page = Ui.page(activity);
        LinearLayout body = Ui.body(page);

        LinearLayout identity = Ui.card(activity);
        LinearLayout identityHeader = Ui.row(activity);
        identityHeader.setGravity(Gravity.CENTER_VERTICAL);

        model = Ui.text(activity, "Your scooter", 22, Ui.TEXT);
        model.setTypeface(Typeface.DEFAULT_BOLD);
        identityHeader.addView(model, new LinearLayout.LayoutParams(0, -2, 1f));

        vehicleArtwork = new ImageView(activity);
        vehicleArtwork.setImageResource(R.drawable.ic_scooter);
        vehicleArtwork.setColorFilter(Ui.MUTED);
        vehicleArtwork.setAlpha(0.55f);
        vehicleArtwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
        vehicleArtwork.setBackground(null);
        vehicleArtwork.setContentDescription("Scooter connection status");
        LinearLayout.LayoutParams artworkParams = new LinearLayout.LayoutParams(
                Ui.dp(activity, 46), Ui.dp(activity, 36));
        artworkParams.gravity = Gravity.TOP;
        artworkParams.topMargin = -Ui.dp(activity, 4);
        artworkParams.setMarginStart(Ui.dp(activity, 8));
        artworkParams.setMarginEnd(-Ui.dp(activity, 2));
        identityHeader.addView(vehicleArtwork, artworkParams);
        identity.addView(identityHeader);

        vehicleStates = Ui.row(activity);
        vehicleStates.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(-1, -2);
        stateParams.topMargin = Ui.dp(activity, 8);
        identity.addView(vehicleStates, stateParams);
        driveModeState = stateLabel(true);
        lockState = stateLabel(true);
        standState = stateLabel(false);

        banner = Ui.card(activity, 12);
        banner.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x16), 12, Ui.alpha(Ui.WARNING, 0x55)));
        LinearLayout bannerHeader = Ui.row(activity);
        bannerHeader.setGravity(Gravity.CENTER_VERTICAL);
        ImageView warningIcon = new ImageView(activity);
        warningIcon.setImageResource(R.drawable.ic_warning);
        warningIcon.setColorFilter(Ui.WARNING);
        LinearLayout.LayoutParams warningIconParams = new LinearLayout.LayoutParams(Ui.dp(activity, 18), Ui.dp(activity, 18));
        warningIconParams.setMarginEnd(Ui.dp(activity, 8));
        bannerHeader.addView(warningIcon, warningIconParams);
        TextView bannerTitle = Ui.text(activity, "No live scooter data", 13, Ui.WARNING);
        bannerTitle.setTypeface(Typeface.DEFAULT_BOLD);
        bannerHeader.addView(bannerTitle);
        banner.addView(bannerHeader);
        bannerBody = Ui.text(activity, "", 12, Ui.TEXT);
        bannerBody.setPadding(0, Ui.dp(activity, 4), 0, 0);
        banner.addView(bannerBody);
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(-1, -2);
        bannerParams.topMargin = Ui.dp(activity, 10);
        identity.addView(banner, bannerParams);

        identity.addView(Ui.space(activity, 10));
        LinearLayout identityMetrics = Ui.row(activity);
        moveOs = metricTile(identityMetrics, "MoveOS");
        odometer = metricTile(identityMetrics, "Odometer");
        identity.addView(identityMetrics);
        identity.addView(Ui.space(activity, 8));
        LinearLayout rideMetrics = Ui.row(activity);
        speed = metricTile(rideMetrics, "Vehicle speed");
        motorRpm = metricTile(rideMetrics, "Motor RPM", activity::showMotorOutput);
        speed.setTextColor(Ui.PRIMARY);
        identity.addView(rideMetrics);

        vinRow = Ui.row(activity);
        vinRow.setGravity(Gravity.CENTER_VERTICAL);
        vinRow.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 10), Ui.dp(activity, 8));
        vinRow.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        vinRow.setOnClickListener(v -> copyVin());

        tvVin = Ui.text(activity, Ui.DASH, 13, Ui.TEXT);
        tvVin.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvVin.setSingleLine(true);
        tvVin.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        vinRow.addView(tvVin, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnCopyVin = new ImageView(activity);
        btnCopyVin.setImageResource(R.drawable.ic_copy);
        btnCopyVin.setColorFilter(Ui.TEXT);
        btnCopyVin.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btnCopyVin.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6));
        btnCopyVin.setBackground(Ui.round(activity, Ui.SURFACE, 8, 0));
        btnCopyVin.setContentDescription("Copy VIN");
        btnCopyVin.setOnClickListener(v -> copyVin());
        vinRow.addView(btnCopyVin, new LinearLayout.LayoutParams(Ui.dp(activity, 30), Ui.dp(activity, 30)));
        identity.addView(Ui.space(activity, 8));
        identity.addView(vinRow);
        identity.addView(Ui.space(activity, 8));
        variant = metric(identity, "Pack variant").inset(12);
        uptime = metric(identity, "Head unit uptime").inset(12);
        addCard(body, identity);

        // Battery Charge & Live Pack Summary Card (with 0.01% SoC precision)
        LinearLayout battery = Ui.card(activity);
        sohBadge = Ui.badge(activity, "BMS SOH " + Ui.DASH, Ui.POSITIVE);
        sohBadge.setVisibility(View.GONE);
        batteryIcon = Ui.sectionIcon(activity, R.drawable.ic_khola_battery_empty, Ui.SURFACE_HIGH);
        battery.addView(Ui.cardHeader(activity, batteryIcon, "Battery charge", sohBadge));

        charge = Ui.text(activity, Ui.DASH, 30, Ui.TEXT);
        charge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        battery.addView(charge);
        chargeBar = new ChargeBar(activity);
        chargeBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 18));
        barParams.topMargin = Ui.dp(activity, 2);
        battery.addView(chargeBar, barParams);
        chargeStatus = Ui.note(activity, "");
        chargeStatus.setPadding(0, Ui.dp(activity, 6), 0, 0);
        battery.addView(chargeStatus);
        battery.addView(Ui.space(activity, 10));
        LinearLayout batteryMetrics = Ui.row(activity);
        batteryMetrics.setBaselineAligned(false);
        range = metricTile(batteryMetrics, "Estimated range");
        spread = metricTile(batteryMetrics, "Cell spread", activity::showCellSpread);
        battery.addView(batteryMetrics);
        battery.addView(Ui.space(activity, 8));
        voltage = metric(battery, "Pack voltage").inset(12);
        current = metric(battery, "Pack current").inset(12);
        power = metric(battery, "Pack power").inset(12);
        timeToFull = metric(battery, "Time to full").inset(12);
        timeToFull.setVisibility(View.GONE);
        addCard(body, battery);

        LinearLayout ranges = Ui.card(activity);
        ranges.addView(Ui.cardHeader(activity, R.drawable.ic_range, "Estimated range by mode"));
        LinearLayout firstModes = Ui.row(activity);
        ecoRange = metricTile(firstModes, "Eco");
        normalRange = metricTile(firstModes, "Normal");
        ecoRange.setTextColor(Ui.POSITIVE);
        normalRange.setTextColor(Ui.PRIMARY);
        ranges.addView(firstModes);
        ranges.addView(Ui.space(activity, 8));
        LinearLayout nextModes = Ui.row(activity);
        sportRange = metricTile(nextModes, "Sport");
        hyperRange = metricTile(nextModes, "Hyper");
        sportRange.setTextColor(Ui.WARNING);
        hyperRange.setTextColor(Ui.ERROR);
        ranges.addView(nextModes);
        addCard(body, ranges);

        // Quick-Glance Temperatures & System Health Card
        LinearLayout healthCard = Ui.card(activity);
        tempOverviewIcon = Ui.sectionIcon(activity, R.drawable.ic_temp_0, Ui.SURFACE_HIGH);
        healthCard.addView(Ui.cardHeader(activity, tempOverviewIcon, "Temperatures & vehicle status", null));
        rowPackTemp = metric(healthCard, "Battery pack temp");
        rowMcuTemp = metric(healthCard, "Inverter (MCU) temp");
        rowMotorTemp = metric(healthCard, "Motor stator temp");
        rowSlope = metric(healthCard, "Road slope");
        rowDcdc = metric(healthCard, "Auxiliary 12 V (DCDC)");
        rowContactor = metric(healthCard, "HV contactors");
        rowEscl = metric(healthCard, "Steering lock (ESCL)");
        addCard(body, healthCard);

        LinearLayout firmware = Ui.card(activity);
        firmware.addView(Ui.cardHeader(activity, R.drawable.ic_firmware, "Firmware versions"));
        bmsFw = metric(firmware, "Battery management");
        mcuFw = metric(firmware, "Motor controller");
        vcuFw = metric(firmware, "Vehicle controller");
        headFw = metric(firmware, "Head unit");
        addCard(body, firmware);

        LinearLayout faultCard = Ui.card(activity);
        faultCard.addView(Ui.cardHeader(activity, R.drawable.ic_can_fault_overview, "CAN faults"));
        faultStatus = metric(faultCard, "Status");
        faultSummary = metric(faultCard, "Highest priority");
        addCard(body, faultCard);

        render(empty);
    }

    private void addCard(LinearLayout body, View card) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = Ui.dp(activity, 8);
        body.addView(card, params);
    }

    private Ui.Kv metric(LinearLayout parent, String label) {
        Ui.Kv row = new Ui.Kv(activity, label);
        parent.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private TextView metricTile(LinearLayout row, String label) {
        return metricTile(row, label, null);
    }

    private TextView metricTile(LinearLayout row, String label, Runnable open) {
        LinearLayout tile = Ui.subCard(activity, label, Ui.DASH, Ui.TEXT);
        tile.setMinimumHeight(Ui.dp(activity, 64));
        TextView labelView = (TextView) tile.getChildAt(0);
        TextView valueView = (TextView) tile.getChildAt(1);
        labelView.setSingleLine(true);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        valueView.setSingleLine(true);
        valueView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) tile.getLayoutParams();
        if (row.getChildCount() > 0) params.setMarginStart(Ui.dp(activity, 8));
        row.addView(tile, params);
        if (open != null) {
            Drawable chevron = activity.getDrawable(R.drawable.expand_circle_right_24).mutate();
            int size = Ui.dp(activity, 16);
            chevron.setBounds(0, 0, size, size);
            chevron.setTint(Ui.MUTED);
            labelView.setCompoundDrawablesRelative(null, null, chevron, null);
            labelView.setCompoundDrawablePadding(Ui.dp(activity, 4));
            tile.setForeground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(Ui.PRIMARY, 0x24)),
                    null, Ui.round(activity, Ui.SURFACE_HIGH, 12, 0)));
            tile.setFocusable(true);
            tile.setOnClickListener(v -> open.run());
        }
        return valueView;
    }

    private TextView stateLabel(boolean trailingGap) {
        TextView label = Ui.text(activity, "", 12f, Ui.MUTED);
        label.setSingleLine(true);
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setMinHeight(Ui.dp(activity, 32));
        label.setPadding(Ui.dp(activity, 9), Ui.dp(activity, 5), Ui.dp(activity, 9), Ui.dp(activity, 5));
        label.setCompoundDrawablePadding(Ui.dp(activity, 5));
        label.setVisibility(View.GONE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        if (trailingGap) params.setMarginEnd(Ui.dp(activity, 5));
        vehicleStates.addView(label, params);
        return label;
    }

    private void setState(TextView label, String text, int icon, int color, boolean bold) {
        String style = icon + ":" + color + ":" + bold;
        if (TextUtils.equals(label.getText(), text) && style.equals(label.getTag())) return;
        Ui.set(label, text);
        label.setTag(style);
        label.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        label.setTextColor(color);
        label.setTypeface(bold ? Typeface.DEFAULT_BOLD
                : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setBackground(Ui.round(activity, Ui.alpha(color, 0x20), 16, 0));
        if (text.isEmpty() || icon == 0) {
            label.setCompoundDrawablesRelative(null, null, null, null);
            return;
        }
        Drawable glyph = activity.getDrawable(icon);
        int size = Ui.dp(activity, 18);
        glyph.setBounds(0, 0, size, size);
        glyph.setTint(color);
        label.setCompoundDrawablesRelative(glyph, null, null, null);
    }

    @Override public View view() { return page; }
    @Override public boolean onBack() { return false; }

    @Override public void onShow() {
        bus.attach(this);
        onTick(bus.snapshot());
    }

    @Override public void onHide() {
        bus.detach(this);
    }

    @Override public void onTick(Live.Snapshot s) {
        render(conn.ready() && s != null ? s : empty);
    }

    private void render(Live.Snapshot s) {
        long now = System.currentTimeMillis();
        boolean connected = conn.ready();
        boolean quiet = connected && (s.empty() || s.vehicleStale(now, VEHICLE_STALE_MS));
        renderVehicleArtwork(connected);
        banner.setVisibility(quiet ? View.VISIBLE : View.GONE);
        if (quiet) {
            String status = s.vehicleAt > 0 ? "Last vehicle data " + age(now, s.vehicleAt) + "."
                    : "Waiting for vehicle CAN data.";
            Ui.set(bannerBody, status + " Wake the display if the scooter is asleep or locked.");
        }

        VehicleInfo info = connected ? activity.vehicleInfo() : null;

        VinDecoder.Identity fromVin = info == null ? null : info.vinIdentity;
        String name = fromVin != null ? fromVin.model : info == null ? "" : info.model;
        String generation = fromVin != null ? fromVin.generation : info == null ? "" : info.generation;
        Ui.set(model, name.isEmpty() ? "Your scooter" : generation.isEmpty() || name.contains(generation)
                ? name : name + " " + generation);
        Live live = connected ? bus.live() : null;
        boolean modeCurrent = recent(live, "Vehicle_Discharge_Mode", now);
        boolean parked = modeCurrent && s.driveMode.equals("Parked");
        String mode = !modeCurrent || s.driveMode.startsWith("Mode ") ? "" : s.driveMode;
        setState(driveModeState, mode, parked ? 0 : R.drawable.ic_ride_mode,
                driveModeColor(s.driveMode), parked);
        driveModeState.setContentDescription(parked ? "Parked" : mode);
        Ui.set(speed, recent(live, "Vehicle_speed_in_kmph", now) ? finite(s.speedKph, 1, "km/h") : Ui.DASH);
        Ui.set(motorRpm, recent(live, "Motor_RPM", now) ? finite(s.rpm, 0, "RPM") : Ui.DASH);
        int shownLock = recent(live, "Vehicle_state_BCM_ULock", now) ? s.unlocked : -1;
        int shownStand = recent(live, "Side_Stand_Status", now) ? s.sideStandUp : -1;
        setState(lockState, shownLock < 0 ? "" : shownLock == 1 ? "Unlocked" : "Locked",
                shownLock == 1 ? R.drawable.ic_unlock : R.drawable.ic_lock,
                shownLock == 0 ? Ui.POSITIVE : Ui.PRIMARY, false);
        setState(standState, shownStand < 0 ? "" : shownStand == 1 ? "Stand up" : "Stand down",
                R.drawable.ic_ola_side_stand, shownStand == 1 ? Ui.POSITIVE : Ui.WARNING, false);
        vehicleStates.setVisibility(mode.isEmpty() && shownLock < 0 && shownStand < 0
                ? View.GONE : View.VISIBLE);

        String id = info == null ? "" : info.vin;
        Ui.set(tvVin, shown(id));
        vinRow.setEnabled(!id.isEmpty());
        btnCopyVin.setEnabled(!id.isEmpty());
        btnCopyVin.setAlpha(id.isEmpty() ? 0.35f : 1.0f);

        Ui.set(moveOs, shown(info == null ? "" : info.moveOs));
        double distance = Double.isFinite(s.odoKm) ? s.odoKm : info != null && info.odometerKm >= 0
                ? info.odometerKm : Double.NaN;
        Ui.set(odometer, Double.isFinite(distance) ? String.format(Locale.US, "%,.0f km", distance) : Ui.DASH);
        Ui.set(variant.value, shown(fromVin != null && !fromVin.nominalBattery.isEmpty()
                ? fromVin.nominalBattery : info == null ? "" : info.batteryVariant));
        Ui.set(uptime.value, shown(info == null ? "" : info.uptime));

        boolean validCharge = Double.isFinite(s.soc) && s.soc >= 0 && s.soc <= 100;
        charge.setTextSize(validCharge ? 32 : 15);
        Ui.set(charge, validCharge ? String.format(Locale.US, "%.2f%%", s.soc)
                : connected ? "Waiting for battery data" : Ui.DASH);
        chargeBar.setVisibility(validCharge ? View.VISIBLE : View.GONE);
        boolean chargerModeCharging = (s.chargerModeReq == 1 || s.chargerModeReq == 2)
                && recent(live, "Charger_Mode_Request", now);
        boolean chargingLive = connected && !quiet && live != null
                && ((s.charging == 1 && CellReadings.fresh(live.valueAtMs("Charger_Status_Signal"), now))
                || chargerModeCharging);
        boolean pluggedLive = connected && !quiet && s.plugged == 1 && live != null
                && (recent(live, "Charger_Plugged_In", now) || recent(live, "Charger_Connected", now));
        showBatteryIcon(s.soc, chargingLive, pluggedLive);
        chargeBar.setCharge(s.soc, chargingLive);
        String chargingLabel = chargingLive ? "Charging" : pluggedLive ? "Plugged in" : "";
        chargeStatus.setVisibility(chargingLabel.isEmpty() ? View.GONE : View.VISIBLE);
        Ui.set(chargeStatus, chargingLabel);

        double effSoh = Double.isFinite(s.sohCalculated) && s.sohCalculated > 0 ? s.sohCalculated : s.soh;
        if (Double.isFinite(effSoh) && effSoh > 0) {
            sohBadge.setVisibility(View.VISIBLE);
            sohBadge.setText(String.format(Locale.US, "%.2f%% BMS SOH", effSoh));
            sohBadge.setTextColor(effSoh < 80 ? Ui.WARNING : Ui.POSITIVE);
        } else {
            sohBadge.setVisibility(View.GONE);
        }

        Ui.set(voltage.value, finite(s.packV, 3, "V"));
        if (Double.isFinite(s.packA)) {
            Ui.set(current.value, String.format(Locale.US, "%+.2f A", s.packA));
            current.value.setTextColor(s.packA > 0 ? Ui.POSITIVE : (s.packA < -10 ? Ui.PRIMARY : Ui.TEXT));
        } else {
            Ui.set(current.value, Ui.DASH);
            current.value.setTextColor(Ui.TEXT);
        }
        double w = s.powerW();
        if (Double.isFinite(w)) {
            String pStr = Math.abs(w) >= 1000.0
                    ? String.format(Locale.US, "%.2f kW", w / 1000.0)
                    : String.format(Locale.US, "%.0f W", w);
            Ui.set(power.value, pStr);
        } else {
            Ui.set(power.value, Ui.DASH);
        }
        if (chargingLive || pluggedLive) {
            timeToFull.setVisibility(View.VISIBLE);
            double etaMin = (Double.isFinite(s.timeToChargeFC100) && s.timeToChargeFC100 > 0
                    && (Double.isNaN(s.timeToCharge100) || s.timeToCharge100 <= 0 || s.chargerAvailCurrent > 15))
                    ? s.timeToChargeFC100 : s.timeToCharge100;
            if (Double.isFinite(etaMin) && etaMin > 0) {
                long mins = Math.round(etaMin);
                String etaText = mins >= 60
                        ? String.format(Locale.US, "%dh %dm", mins / 60, mins % 60)
                        : String.format(Locale.US, "%d min", mins);
                Ui.set(timeToFull.value, etaText);
            } else {
                Ui.set(timeToFull.value, Ui.DASH);
            }
        } else {
            timeToFull.setVisibility(View.GONE);
        }
        Ui.set(range, finite(s.rangeKm, 0, "km"));
        Ui.set(ecoRange, finite(s.rangeEcoKm, 0, "km"));
        Ui.set(normalRange, finite(s.rangeNormalKm, 0, "km"));
        Ui.set(sportRange, finite(s.rangeSportKm, 0, "km"));
        Ui.set(hyperRange, finite(s.rangeHyperKm, 0, "km"));

        CellReadings cells = CellReadings.lastKnown(s, now);
        int delta = cells.spreadMv();
        double spreadMv = delta >= 0 ? delta : cells.reportedSpreadMv;
        boolean partial = delta >= 0 && cells.count < CellReadings.GROUPS;
        String source = partial ? cells.count + "/" + CellReadings.GROUPS + " cells"
                : delta < 0 && Double.isFinite(spreadMv) ? "BMS" : "";
        boolean retained = cells.spreadAt() > 0 && !CellReadings.fresh(cells.spreadAt(), now);
        String compactSource = retained ? "old" : partial ? cells.count + "/" + CellReadings.GROUPS : source;
        String spreadText = Double.isFinite(spreadMv) ? Math.round(spreadMv) + " mV" : Ui.DASH;
        if (!compactSource.isEmpty()) spreadText += " · " + compactSource;
        Ui.set(spread, spreadText);
        spread.setContentDescription("Cell spread " + spreadText
                + (retained && !source.isEmpty() ? ", last seen from " + source : retained ? ", last seen" : ""));
        int spreadColor = CellVoltageCard.spreadColor(spreadMv, partial);
        if (spread.getCurrentTextColor() != spreadColor) {
            spread.setTextColor(spreadColor);
            boolean highlight = spreadColor == Ui.POSITIVE || spreadColor == Ui.WARNING || spreadColor == Ui.ERROR;
            int fill = highlight ? Ui.alpha(spreadColor, 0x24) : Ui.SURFACE_HIGH;
            ((View) spread.getParent()).setBackground(Ui.round(activity, fill, 12, 0));
        }

        // Quick Glance Temps & System Health
        renderTempRow(rowPackTemp.value, s.packC, 42, 50, 1);
        renderTempRow(rowMcuTemp.value, s.mcuC, 55, 70, 2);
        renderTempRow(rowMotorTemp.value, s.motorC, 60, 75, 2);
        double maxTemp = Double.NaN;
        for (double t : new double[]{s.packC, s.mcuC, s.motorC}) {
            if (Double.isFinite(t) && t > -45 && t < 200 && (!Double.isFinite(maxTemp) || t > maxTemp)) {
                maxTemp = t;
            }
        }
        Ui.applyTempIcon(tempOverviewIcon, maxTemp, 45, 55);

        if (recent(live, "Vehicle_Resultant_Inclination", now) && Double.isFinite(s.inclinationDeg)) {
            Ui.set(rowSlope.value, String.format(Locale.US, "%+.1f°", s.inclinationDeg));
            rowSlope.value.setTextColor(Math.abs(s.inclinationDeg) >= 15 ? Ui.WARNING : Ui.PRIMARY);
        } else {
            Ui.set(rowSlope.value, Ui.DASH);
            rowSlope.value.setTextColor(Ui.TEXT);
        }

        if (Double.isFinite(s.dcdcVoltage) && s.dcdcVoltage > 0) {
            Ui.set(rowDcdc.value, String.format(Locale.US, "%.2f V", s.dcdcVoltage));
            rowDcdc.value.setTextColor((s.dcdcVoltage < 11.5 || s.dcdcVoltage > 15.0) ? Ui.ERROR
                    : (s.dcdcVoltage < 12.8 ? Ui.WARNING : Ui.POSITIVE));
        } else {
            Ui.set(rowDcdc.value, Ui.DASH);
            rowDcdc.value.setTextColor(Ui.TEXT);
        }

        if (s.contactorState >= 0) {
            String cName = s.contactorName();
            Ui.set(rowContactor.value, Double.isFinite(s.packV) && s.packV > 0
                    ? String.format(Locale.US, "%s (%.2f V)", cName, s.packV) : cName);
            rowContactor.value.setTextColor(s.contactorState == 3 ? Ui.ERROR
                    : (s.contactorState == 1 ? Ui.WARNING : Ui.POSITIVE));
        } else {
            Ui.set(rowContactor.value, Ui.DASH);
            rowContactor.value.setTextColor(Ui.TEXT);
        }

        if (s.esclStatus >= 0) {
            Ui.set(rowEscl.value, s.esclName());
            rowEscl.value.setTextColor(s.esclStatus == 3 ? Ui.ERROR
                    : (s.esclStatus == 1 ? Ui.WARNING : Ui.POSITIVE));
        } else {
            Ui.set(rowEscl.value, Ui.DASH);
            rowEscl.value.setTextColor(Ui.TEXT);
        }

        int active = s.activeFaults.size();
        int coverage = connected && live != null ? live.freshFaultFrameCount(now, VEHICLE_STALE_MS) : 0;
        Faults.Fault primary = s.activeFaults.stream().filter(Faults.Fault::critical).findFirst()
                .orElse(active > 0 ? s.activeFaults.get(0) : null);
        Ui.set(faultStatus.value, !connected ? Ui.DASH : active > 0 ? active + " last reported"
                : coverage > 0 ? "None observed" : "Waiting for fault data");
        int faultColor = primary == null ? Ui.MUTED : primary.critical() ? Ui.ERROR : Ui.WARNING;
        if (faultStatus.value.getCurrentTextColor() != faultColor) faultStatus.value.setTextColor(faultColor);
        Ui.set(faultSummary.value, primary == null ? "" : primary.title);
        faultSummary.setVisibility(primary == null ? View.GONE : View.VISIBLE);

        Ui.set(bmsFw.value, shown(s.mbmsFw));
        Ui.set(mcuFw.value, shown(s.mcuFw));
        Ui.set(vcuFw.value, shown(s.vcuFw));
        Ui.set(headFw.value, shown(s.huFw));
    }

    private void renderVehicleArtwork(boolean connected) {
        if (connected == artworkConnected) return;
        artworkConnected = connected;
        vehicleArtwork.setContentDescription(connected ? "Scooter connected" : "Scooter disconnected");
        vehicleArtwork.setColorFilter(connected ? Ui.PRIMARY : Ui.MUTED);
        vehicleArtwork.setBackground(null);
        vehicleArtwork.setAlpha(connected ? 1f : 0.55f);
    }

    private static boolean recent(Live live, String signal, long now) {
        long at = live == null ? 0 : live.valueAtMs(signal);
        return at > 0 && at <= now && now - at <= VEHICLE_STALE_MS;
    }

    private static int driveModeColor(String mode) {
        if (mode == null) return Ui.PRIMARY;
        switch (mode.toLowerCase(Locale.ROOT)) {
            case "eco": return Ui.POSITIVE;
            case "sport": return Ui.WARNING;
            case "hyper": return Ui.ERROR;
            default: return Ui.PRIMARY;
        }
    }

    private void showBatteryIcon(double soc, boolean charging, boolean plugged) {
        int icon;
        int color = Ui.TEXT;
        if (charging || plugged) {
            icon = R.drawable.ic_ev_plug_type2;
            color = charging ? Ui.POSITIVE : Ui.PRIMARY;
        } else if (!Double.isFinite(soc) || soc < 0 || soc > 100) {
            icon = R.drawable.ic_khola_battery_empty;
            color = Ui.MUTED;
        } else if (soc <= 15) {
            icon = R.drawable.ic_khola_battery_alert;
            color = Ui.ERROR;
        } else if (soc <= 35) {
            icon = R.drawable.ic_khola_battery_low;
            color = Ui.WARNING;
        } else if (soc <= 65) {
            icon = R.drawable.ic_khola_battery_mid;
        } else if (soc <= 85) {
            icon = R.drawable.ic_khola_battery_high;
        } else {
            icon = R.drawable.ic_khola_battery_full;
        }
        if (shownBatteryIcon != icon) {
            shownBatteryIcon = icon;
            batteryIcon.setImageResource(icon);
        }
        batteryIcon.setColorFilter(color);
    }

    private void renderTempRow(TextView tv, double tempC, double warnC, double errC, int decimals) {
        if (Double.isFinite(tempC) && tempC > -45 && tempC < 200) {
            Ui.set(tv, String.format(Locale.US, "%." + decimals + "f °C", tempC));
            tv.setTextColor(tempC > errC ? Ui.ERROR : (tempC > warnC ? Ui.WARNING : Ui.POSITIVE));
        } else {
            Ui.set(tv, Ui.DASH);
            tv.setTextColor(Ui.TEXT);
        }
    }

    private void copyVin() {
        VehicleInfo info = activity.vehicleInfo();
        if (info == null || info.vin.isEmpty() || !conn.ready()) {
            Toast.makeText(activity, "VIN not yet available", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            ClipData clip = ClipData.newPlainText("VIN", info.vin);
            clipboard.setPrimaryClip(clip);
            Toast.makeText(activity, "VIN copied: " + info.vin, Toast.LENGTH_SHORT).show();
        }
    }

    static String activeLights(Live live, long now) {
        if (live == null) return Ui.DASH;
        String[] signals = {"Low_Beam_TTL", "High_Beam_TTL", "Position_Lamp_TTL", "Left_Indicator_TTL", "Right_Indicator_TTL"};
        String[] names = {"Low beam", "High beam", "Position lamp", "Left indicator", "Right indicator"};
        List<String> active = new ArrayList<>(signals.length);
        boolean observed = false;
        for (int i = 0; i < signals.length; i++) {
            if (!CellReadings.fresh(live.valueAtMs(signals[i]), now)) continue;
            observed = true;
            if (live.value(signals[i]) >= 1) active.add(names[i]);
        }
        return !active.isEmpty() ? String.join(", ", active) : observed ? "Off" : Ui.DASH;
    }

    private static String age(long now, long at) {
        if (at <= 0) return "unavailable";
        long seconds = Math.max(0, (now - at) / 1000);
        return seconds < 60 ? seconds + " s ago" : (seconds / 60) + " min ago";
    }

    private static String shown(String value) {
        return value == null || value.isEmpty() ? Ui.DASH : value;
    }

    private static String finite(double value, int precision, String unit) {
        return Double.isFinite(value) ? Ui.fmt(value, precision) + " " + unit : Ui.DASH;
    }

    private static final class ChargeBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();
        private final RectF fillRect = new RectF();
        private final RectF trackRect = new RectF();
        private final RectF tickRect = new RectF();
        private final ValueAnimator edgePulse = ValueAnimator.ofFloat(0f, 1f);
        private final float glowWidth;
        private final float barInset;
        private final float tickWidth;
        private LinearGradient edgeGlow;
        private float lastGlowFill = -1f;
        private boolean lastDarkTheme;
        private float targetFraction;
        private float displayFraction;
        private boolean charging;
        private boolean visible;

        ChargeBar(Context context) {
            super(context);
            glowWidth = Ui.dp(context, 42);
            barInset = Ui.dp(context, 3);
            tickWidth = Ui.dp(context, 3);
            edgePulse.setDuration(1500);
            edgePulse.setRepeatMode(ValueAnimator.REVERSE);
            edgePulse.setRepeatCount(ValueAnimator.INFINITE);
            edgePulse.setInterpolator(new AccelerateDecelerateInterpolator());
            edgePulse.addUpdateListener(animator -> {
                if (Math.abs(targetFraction - displayFraction) > 0.001f) {
                    displayFraction += (targetFraction - displayFraction) * 0.25f;
                } else {
                    displayFraction = targetFraction;
                }
                invalidate();
            });
        }

        void setCharge(double percent, boolean charging) {
            float next = Double.isFinite(percent) ? (float) Math.max(0, Math.min(1, percent / 100)) : 0;
            if (targetFraction == next && this.charging == charging) return;
            targetFraction = next;
            if (!this.charging && !charging) displayFraction = next;
            this.charging = charging;
            updateAnimation();
            if (!edgePulse.isRunning()) {
                displayFraction = next;
                invalidate();
            }
        }

        @Override public void onVisibilityAggregated(boolean isVisible) {
            super.onVisibilityAggregated(isVisible);
            visible = isVisible;
            updateAnimation();
        }

        @Override protected void onDetachedFromWindow() {
            visible = false;
            edgePulse.cancel();
            super.onDetachedFromWindow();
        }

        private void updateAnimation() {
            boolean animate = visible && charging && targetFraction > 0 && ValueAnimator.areAnimatorsEnabled();
            if (animate && !edgePulse.isRunning()) edgePulse.start();
            else if (!animate && edgePulse.isRunning()) edgePulse.cancel();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            if (width <= 0 || height <= 0) return;

            float top = barInset;
            float bottom = Math.max(top + 2f, height - barInset);
            float barH = bottom - top;
            float radius = barH / 2f;
            float activeFraction = edgePulse.isRunning() ? displayFraction : targetFraction;
            float fill = Math.max(activeFraction > 0 ? barH : 0f, width * activeFraction);

            // Blank track stays neutral gray
            trackRect.set(0, top, width, bottom);
            paint.setShader(null);
            paint.setColor(Ui.LINE);
            canvas.drawRoundRect(trackRect, radius, radius, paint);

            if (fill > 0f) {
                fillRect.set(0, top, fill, bottom);
                paint.setColor(Ui.PRIMARY);
                canvas.drawRoundRect(fillRect, radius, radius, paint);

                // Option C: Soft cyan breathing glow right at the | charging edge (no white streak)
                if (edgePulse.isRunning()) {
                    float phase = (float) edgePulse.getAnimatedValue();
                    boolean dark = Ui.isDarkTheme();
                    if (edgeGlow == null || Math.abs(lastGlowFill - fill) > 0.5f || lastDarkTheme != dark) {
                        lastGlowFill = fill;
                        lastDarkTheme = dark;
                        float startX = Math.max(0f, fill - glowWidth);
                        int glowColor = dark ? 0xFFA5F3FC : 0xFF38BDF8;
                        edgeGlow = new LinearGradient(startX, 0, fill, 0,
                                new int[]{Color.TRANSPARENT, glowColor}, null, Shader.TileMode.CLAMP);
                    }
                    canvas.save();
                    clipPath.reset();
                    clipPath.addRoundRect(fillRect, radius, radius, Path.Direction.CW);
                    canvas.clipPath(clipPath);
                    paint.setShader(edgeGlow);
                    paint.setAlpha(Math.round((0.25f + 0.70f * phase) * 255));
                    canvas.drawRoundRect(fillRect, radius, radius, paint);
                    paint.setShader(null);
                    paint.setAlpha(255);
                    canvas.restore();
                }

                // Crisp "|" vertical cursor showing current progress position
                float tickCenter = Math.max(tickWidth, Math.min(width - tickWidth, fill));
                float pad = tickWidth * 0.5f;
                tickRect.set(tickCenter - tickWidth * 0.5f - pad * 0.6f, 0,
                        tickCenter + tickWidth * 0.5f + pad * 0.6f, height);
                paint.setColor(Ui.SURFACE);
                canvas.drawRoundRect(tickRect, tickWidth, tickWidth, paint);

                tickRect.set(tickCenter - tickWidth * 0.5f, Ui.dp(getContext(), 1),
                        tickCenter + tickWidth * 0.5f, height - Ui.dp(getContext(), 1));
                paint.setColor(Ui.TEXT);
                canvas.drawRoundRect(tickRect, tickWidth * 0.5f, tickWidth * 0.5f, paint);
            }
        }
    }
}
