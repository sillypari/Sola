/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:A8A33FD4F1 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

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
    // SOLA-PROV:A8A33FD4F1 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private final LinearLayout vinRow;
    private final TextView tvVin;
    private final ImageView btnCopyVin;
    private final TextView moveOs;
    private final TextView odometer;
    private final TextView speed;
    private final TextView speedLabel;
    private final View speedDot;
    private int speedMode; // 0 = Vehicle Speed, 1 = HMI Speed
    private final TextView motorRpm;
    private final Ui.Kv variant;
    private final Ui.Kv uptime;
    private final TiltLevelView tiltLevelView;
    private final CompassDialView compassDialView;
    private final TextView tvTiltLean;
    private final TextView tvCompassHeading;

    private final TextView charge;
    private final ImageView batteryIcon;
    private final ImageView chargingArrow;
    private final LinearLayout batteryHeader;
    private int shownBatteryIcon;
    private final TextView ecoRange, normalRange, sportRange, hyperRange;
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
    private final Ui.Kv rowVcuTemp;
    private final Ui.Kv rowSomTemp;
    private final Ui.Kv rowScreenTemp;
    private final Ui.Kv rowScreenPcbTemp;
    private final Ui.Kv rowSlope;
    private final Ui.Kv rowDcdc;
    private final Ui.Kv rowContactor;
    private final Ui.Kv rowEscl;

    private final LinearLayout faultCard;
    private int lastFaultWashAccent = -1;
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

        model = Ui.text(activity, "YOUR SCOOTER", 22, Ui.TEXT);
        model.setTypeface(Ui.uiSemiBold(model.getContext()));
        identityHeader.addView(model, new LinearLayout.LayoutParams(0, -2, 1f));

        vehicleArtwork = new ImageView(activity);
        vehicleArtwork.setImageResource(R.drawable.ic_scooter);
        vehicleArtwork.setColorFilter(Ui.MUTED);
        vehicleArtwork.setAlpha(0.55f);
        vehicleArtwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
        vehicleArtwork.setBackground(null);
        vehicleArtwork.setContentDescription("Scooter connection status");
        vehicleArtwork.setClickable(true);
        vehicleArtwork.setFocusable(true);
        vehicleArtwork.setOnClickListener(v -> {
            Ui.haptic(v);
            boolean connectedNow = conn.ready();
            int baseTint = connectedNow ? Ui.PRIMARY : Ui.MUTED;
            float baseAlpha = connectedNow ? 1f : 0.55f;
            if (!Ui.motionEnabled()) return;
            vehicleArtwork.animate().cancel();
            vehicleArtwork.setColorFilter(Ui.PRIMARY);
            vehicleArtwork.setAlpha(1f);
            float hopPx = -Ui.dp(activity, 5);
            vehicleArtwork.animate()
                    .translationY(hopPx)
                    .scaleY(1.06f)
                    .scaleX(0.95f)
                    .setDuration(110L)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withEndAction(() -> vehicleArtwork.animate()
                            .translationY(0f)
                            .scaleY(1f)
                            .scaleX(1f)
                            .setDuration(210L)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(2.6f))
                            .withEndAction(() -> {
                                vehicleArtwork.setColorFilter(baseTint);
                                vehicleArtwork.setAlpha(baseAlpha);
                            })
                            .start())
                    .start();
        });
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
        banner.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x16), 12, 0));
        LinearLayout bannerHeader = Ui.row(activity);
        bannerHeader.setGravity(Gravity.CENTER_VERTICAL);
        ImageView warningIcon = new ImageView(activity);
        warningIcon.setImageResource(R.drawable.ic_warning);
        warningIcon.setColorFilter(Ui.WARNING);
        LinearLayout.LayoutParams warningIconParams = new LinearLayout.LayoutParams(Ui.dp(activity, 18), Ui.dp(activity, 18));
        warningIconParams.setMarginEnd(Ui.dp(activity, 8));
        bannerHeader.addView(warningIcon, warningIconParams);
        TextView bannerTitle = Ui.text(activity, "Scooter Asleep or Locked", 13, Ui.WARNING);
        bannerTitle.setTypeface(Ui.uiSemiBold(bannerTitle.getContext()));
        bannerHeader.addView(bannerTitle);
        banner.addView(bannerHeader);
        bannerBody = Ui.text(activity, "", 12, Ui.TEXT);
        bannerBody.setPadding(0, Ui.dp(activity, 4), 0, 0);
        banner.addView(bannerBody);
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(-1, -2);
        bannerParams.topMargin = Ui.dp(activity, 10);
        identity.addView(banner, bannerParams);

        identity.addView(Ui.space(activity, 12));
        LinearLayout identityMetrics = Ui.row(activity);
        moveOs = metricTile(identityMetrics, "MoveOS");
        odometer = metricTile(identityMetrics, "Odometer");
        identity.addView(identityMetrics);
        identity.addView(Ui.space(activity, 12));
        LinearLayout rideMetrics = Ui.row(activity);
        speed = metricTile(rideMetrics, "Vehicle Speed");
        LinearLayout speedTile = (LinearLayout) speed.getParent();
        speedLabel = (TextView) speedTile.getChildAt(0);
        // Move tile into a FrameLayout so cyan indicator dot sits diagonally at top-right corner
        int stIdx = rideMetrics.indexOfChild(speedTile);
        LinearLayout.LayoutParams stLp = (LinearLayout.LayoutParams) speedTile.getLayoutParams();
        rideMetrics.removeViewAt(stIdx);
        android.widget.FrameLayout speedWrap = new android.widget.FrameLayout(activity);
        speedWrap.addView(speedTile, new android.widget.FrameLayout.LayoutParams(-1, -2));
        speedDot = new View(activity);
        speedDot.setBackground(Ui.round(activity, Ui.PRIMARY, 4, 0));
        android.widget.FrameLayout.LayoutParams dotLp = new android.widget.FrameLayout.LayoutParams(
                Ui.dp(activity, 5), Ui.dp(activity, 5), Gravity.TOP | Gravity.END);
        dotLp.topMargin = Ui.dp(activity, 7);
        dotLp.setMarginEnd(Ui.dp(activity, 7));
        speedWrap.addView(speedDot, dotLp);
        rideMetrics.addView(speedWrap, stIdx, stLp);
        speedTile.setClickable(true);
        speedTile.setFocusable(true);
        speedTile.setOnClickListener(v -> {
            Ui.haptic(v);
            speedMode = (speedMode + 1) % 2;
            render(bus != null && conn.ready() ? bus.snapshot() : empty);
        });
        speedTile.setOnLongClickListener(v -> {
            Ui.haptic(v);
            if (speedMode == 0) {
                ParameterDialog.show(activity, "Vehicle Speed", "MCU", () -> speed.getText().toString(), "",
                        "Vehicle_speed_in_kmph", "0x313", "km/h", "Measured wheel/vehicle speed reported by the motor controller.");
            } else {
                ParameterDialog.show(activity, "HMI Speed", "HU", () -> speed.getText().toString(), "",
                        "Display_Speedometer", "0x354", "km/h", "Speed value displayed on the scooter dashboard.");
            }
            return true;
        });
        motorRpm = metricTile(rideMetrics, "Motor RPM", activity::showMotorOutput);
        speed.setTextColor(Ui.PRIMARY);
        identity.addView(rideMetrics);

        vinRow = Ui.row(activity);
        vinRow.setGravity(Gravity.CENTER_VERTICAL);
        vinRow.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 10), Ui.dp(activity, 8));
        vinRow.setBackground(Ui.subCardWash(activity));
        vinRow.setOnClickListener(v -> copyVin());

        tvVin = Ui.text(activity, Ui.DASH, 13, Ui.TEXT);
        tvVin.setTypeface(Ui.monoSemiBold(activity));
        tvVin.setSingleLine(true);
        tvVin.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        vinRow.addView(tvVin, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnCopyVin = new ImageView(activity);
        btnCopyVin.setImageResource(R.drawable.ic_copy);
        btnCopyVin.setColorFilter(Ui.TEXT);
        btnCopyVin.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btnCopyVin.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6));
        btnCopyVin.setBackground(Ui.round(activity, Ui.SURFACE, 10, 0));
        btnCopyVin.setContentDescription("Copy VIN");
        btnCopyVin.setOnClickListener(v -> copyVin());
        vinRow.addView(btnCopyVin, new LinearLayout.LayoutParams(Ui.dp(activity, 30), Ui.dp(activity, 30)));
        identity.addView(Ui.space(activity, 12));
        identity.addView(vinRow);
        identity.addView(Ui.space(activity, 12));
        variant = metric(identity, "Pack Variant").inset(6);
        uptime = metric(identity, "Head Unit Uptime").inset(6);

        // Expandable Attitude & Compass panel (collapsed by default)
        LinearLayout attitudeToggle = Ui.row(activity);
        attitudeToggle.setGravity(Gravity.CENTER_VERTICAL);
        attitudeToggle.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 11), Ui.dp(activity, 6), Ui.dp(activity, 2));
        TextView attitudeLabel = Ui.text(activity, "Attitude & Compass", 12f, Ui.MUTED);
        attitudeLabel.setTypeface(Ui.uiMedium(activity));
        attitudeToggle.addView(attitudeLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView attitudeChevron = new ImageView(activity);
        attitudeChevron.setImageResource(R.drawable.arrow_drop_down_circle_24);
        attitudeChevron.setColorFilter(Ui.MUTED);
        attitudeChevron.setContentDescription("Show attitude and compass");
        attitudeToggle.addView(attitudeChevron, new LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20)));
        identity.addView(attitudeToggle);

        LinearLayout attitudePanel = Ui.row(activity);
        attitudePanel.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 2));
        attitudePanel.setGravity(Gravity.TOP);
        attitudePanel.setVisibility(View.GONE);

        LinearLayout tiltCol = Ui.column(activity);
        tiltCol.setGravity(Gravity.CENTER_HORIZONTAL);
        tiltLevelView = new TiltLevelView(activity);
        tiltLevelView.setShowSlopeLabel(true);
        LinearLayout.LayoutParams tViewLp = new LinearLayout.LayoutParams(-2, -2);
        tViewLp.gravity = Gravity.CENTER_HORIZONTAL;
        tiltCol.addView(tiltLevelView, tViewLp);
        TextView tiltCap = Ui.text(activity, "ATTITUDE", 10f, Ui.DIM);
        tiltCap.setTypeface(Ui.uiSemiBold(activity));
        tiltCap.setLetterSpacing(0.05f);
        tiltCap.setGravity(Gravity.CENTER);
        // Align with horizon rectangle center (51.88dp) vs 156dp view midpoint (78.0dp) -> -26.12dp
        tiltCap.setPadding(0, Ui.dp(activity, 8), Ui.dp(activity, 52), 0);
        tiltCol.addView(tiltCap, new LinearLayout.LayoutParams(-1, -2));
        tvTiltLean = Ui.text(activity, Ui.DASH, 13.5f, Ui.TEXT);
        tvTiltLean.setTypeface(Ui.uiSemiBold(activity));
        tvTiltLean.setFontFeatureSettings("tnum");
        tvTiltLean.setGravity(Gravity.CENTER);
        tvTiltLean.setPadding(0, Ui.dp(activity, 2), Ui.dp(activity, 52), 0);
        tiltCol.addView(tvTiltLean, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout compCol = Ui.column(activity);
        compCol.setGravity(Gravity.CENTER_HORIZONTAL);
        compassDialView = new CompassDialView(activity);
        LinearLayout.LayoutParams cViewLp = new LinearLayout.LayoutParams(-2, -2);
        cViewLp.gravity = Gravity.CENTER_HORIZONTAL;
        compCol.addView(compassDialView, cViewLp);
        TextView compCap = Ui.text(activity, "HEADING", 10f, Ui.DIM);
        compCap.setTypeface(Ui.uiSemiBold(activity));
        compCap.setLetterSpacing(0.05f);
        compCap.setGravity(Gravity.CENTER);
        compCap.setPadding(0, Ui.dp(activity, 8), 0, 0);
        compCol.addView(compCap, new LinearLayout.LayoutParams(-1, -2));
        tvCompassHeading = Ui.text(activity, Ui.DASH, 13.5f, Ui.PRIMARY);
        tvCompassHeading.setTypeface(Ui.uiSemiBold(activity));
        tvCompassHeading.setFontFeatureSettings("tnum");
        tvCompassHeading.setGravity(Gravity.CENTER);
        tvCompassHeading.setPadding(0, Ui.dp(activity, 2), 0, 0);
        compCol.addView(tvCompassHeading, new LinearLayout.LayoutParams(-1, -2));
        compassDialView.setOnHeadingListener(heading -> Ui.set(tvCompassHeading, heading));

        attitudePanel.addView(tiltCol, new LinearLayout.LayoutParams(0, -2, 1.34f));
        attitudePanel.addView(compCol, new LinearLayout.LayoutParams(0, -2, 1f));
        identity.addView(attitudePanel);

        attitudeToggle.setOnClickListener(v -> {
            Ui.haptic(v);
            boolean expand = attitudePanel.getVisibility() != View.VISIBLE;
            Ui.animateExpand(identity, attitudePanel, attitudeChevron, expand);
            attitudeChevron.setContentDescription(expand ? "Hide attitude and compass" : "Show attitude and compass");
        });

        Ui.applyCardWash(identity, 0);
        addCard(body, identity);

        // Battery Charge & Live Pack Summary Card (with 0.01% SoC precision)
        LinearLayout battery = Ui.card(activity);
        batteryIcon = Ui.sectionIcon(activity, R.drawable.ic_khola_battery_empty, Ui.SURFACE_HIGH);
        chargingArrow = cardArrow();
        chargingArrow.setVisibility(View.GONE);
        batteryHeader = Ui.cardHeader(activity, batteryIcon, "Battery Charge", chargingArrow);
        batteryHeader.setOnClickListener(v -> {
            if (chargingArrow.getVisibility() == View.VISIBLE) {
                Ui.haptic(v);
                activity.showCharging();
            }
        });
        battery.addView(batteryHeader);

        charge = Ui.text(activity, Ui.DASH, 30, Ui.TEXT);
        charge.setTypeface(Ui.uiMedium(charge.getContext()));
        charge.setFontFeatureSettings("tnum");
        battery.addView(charge);
        chargeBar = new ChargeBar(activity);
        chargeBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 18));
        barParams.topMargin = Ui.dp(activity, 2);
        battery.addView(chargeBar, barParams);
        chargeStatus = Ui.note(activity, "");
        chargeStatus.setPadding(0, Ui.dp(activity, 6), 0, 0);
        battery.addView(chargeStatus);
        battery.addView(Ui.space(activity, 12));
        LinearLayout batteryMetrics = Ui.row(activity);
        batteryMetrics.setBaselineAligned(false);
        range = metricTile(batteryMetrics, "Estimated Range");
        spread = metricTile(batteryMetrics, "Cell Spread", activity::showCellSpread);
        battery.addView(batteryMetrics);
        battery.addView(Ui.space(activity, 12));
        voltage = metric(battery, "Pack Voltage").inset(6);
        current = metric(battery, "Pack Current").inset(6);
        power = metric(battery, "Pack Power").inset(6);
        timeToFull = metric(battery, "Time to Full").inset(6);
        timeToFull.setVisibility(View.GONE);
        Ui.applyCardWash(battery, Ui.PRIMARY);
        addCard(body, battery);

        LinearLayout ranges = Ui.card(activity);
        ranges.addView(Ui.cardHeader(activity, R.drawable.ic_range, "Estimated Range"));
        LinearLayout firstModes = Ui.row(activity);
        ecoRange = metricTile(firstModes, "Eco");
        normalRange = metricTile(firstModes, "Normal");
        ecoRange.setTextColor(Ui.POSITIVE);
        normalRange.setTextColor(Ui.PRIMARY);
        ranges.addView(firstModes);
        ranges.addView(Ui.space(activity, 12));
        LinearLayout nextModes = Ui.row(activity);
        sportRange = metricTile(nextModes, "Sport");
        hyperRange = metricTile(nextModes, "Hyper");
        sportRange.setTextColor(Ui.WARNING);
        hyperRange.setTextColor(Ui.ERROR);
        ranges.addView(nextModes);
        Ui.applyCardWash(ranges, 0);
        addCard(body, ranges);

        // Quick-Glance Temperatures & System Health Card
        LinearLayout healthCard = Ui.card(activity);
        tempOverviewIcon = Ui.sectionIcon(activity, R.drawable.ic_temperature, Ui.SURFACE_HIGH);
        healthCard.addView(Ui.cardHeader(activity, tempOverviewIcon, "Temperatures & Status", null));
        rowPackTemp = metric(healthCard, "Battery Pack Temp").inset(6);
        rowMcuTemp = metric(healthCard, "MCU Temp").inset(6);
        rowMotorTemp = metric(healthCard, "Motor Stator Temp").inset(6);
        rowVcuTemp = metric(healthCard, "VCU Temp").inset(6);
        rowSomTemp = metric(healthCard, "SOM Temp").inset(6);
        rowScreenTemp = metric(healthCard, "Screen Temp").inset(6);
        rowScreenPcbTemp = metric(healthCard, "Screen PCB").inset(6);
        rowSlope = metric(healthCard, "Road Slope").inset(6);
        rowDcdc = metric(healthCard, "12V Rail (DC/DC)").inset(6);
        rowContactor = metric(healthCard, "HV Contactors").inset(6);
        rowEscl = metric(healthCard, "Steering Lock (ESCL)").inset(6);
        makeRowLink(rowPackTemp, activity::showBattery);
        makeRowLink(rowMcuTemp, activity::showMotorOutput);
        makeRowLink(rowMotorTemp, activity::showMotorOutput);
        makeRowLink(rowVcuTemp, activity::showHeadUnit);
        makeRowLink(rowSomTemp, activity::showHeadUnit);
        makeRowLink(rowScreenTemp, activity::showHeadUnit);
        makeRowLink(rowScreenPcbTemp, activity::showHeadUnit);
        Ui.applyCardWash(healthCard, 0);
        addCard(body, healthCard);

        LinearLayout firmware = Ui.card(activity);
        firmware.addView(Ui.cardHeader(activity, R.drawable.ic_firmware, "Firmware Versions", cardArrow()));
        bmsFw = metric(firmware, "BMS");
        mcuFw = metric(firmware, "MCU");
        vcuFw = metric(firmware, "VCU");
        headFw = metric(firmware, "Head Unit");
        makeCardLink(firmware, activity::showFirmware);
        Ui.applyCardWash(firmware, 0);
        addCard(body, firmware);

        faultCard = Ui.card(activity);
        faultCard.addView(Ui.cardHeader(activity, R.drawable.ic_can_fault_overview, "CAN Faults", cardArrow()));
        faultStatus = metric(faultCard, "Status");
        faultSummary = metric(faultCard, "Highest Priority");
        makeCardLink(faultCard, activity::showFaults);
        Ui.applyCardWash(faultCard, 0);
        addCard(body, faultCard);

        render(empty);
    }

    private ImageView cardArrow() {
        ImageView arrow = new ImageView(activity);
        arrow.setImageResource(R.drawable.expand_circle_right_24);
        arrow.setColorFilter(Ui.MUTED);
        arrow.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20)));
        return arrow;
    }

    private void makeCardLink(LinearLayout card, Runnable open) {
        card.setForeground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(Ui.PRIMARY, 0x20)),
                null, Ui.round(activity, Ui.SURFACE, 18, 0)));
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> {
            Ui.haptic(v);
            open.run();
        });
    }

    private void makeRowLink(View row, Runnable open) {
        row.setBackground(Ui.rippleRound(activity, Color.TRANSPARENT, 8, Ui.alpha(Ui.PRIMARY, 0x18)));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            Ui.haptic(v);
            open.run();
        });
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
        label.setTypeface(bold ? Ui.uiSemiBold(label.getContext()) : Ui.uiMedium(label.getContext()));
        label.setBackground(Ui.round(activity, Ui.alpha(color, 0x20), 14, 0));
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
            String status = s.vehicleAt > 0
                    ? "Last live vehicle frame " + age(now, s.vehicleAt) + "."
                    : s.frames > 0
                    ? "Only background status frames received."
                    : "Waiting for vehicle CAN data.";
            Ui.set(bannerBody, status + " Wake the scooter to resume live telemetry.");
        }

        VehicleInfo info = connected ? activity.vehicleInfo() : null;

        VinDecoder.Identity fromVin = info == null ? null : info.vinIdentity;
        String name = fromVin != null ? fromVin.model : info == null ? "" : info.model;
        String generation = fromVin != null ? fromVin.generation : info == null ? "" : info.generation;
        String title = name.isEmpty() ? "Your Scooter" : generation.isEmpty() || name.contains(generation)
                ? name : name + " " + generation;
        Ui.set(model, title.toUpperCase(Locale.ROOT));
        Live live = connected ? bus.live() : null;
        boolean modeCurrent = recent(live, "Vehicle_Discharge_Mode", now);
        boolean parked = modeCurrent && s.driveMode.equals("Parked");
        String mode = !modeCurrent || s.driveMode.startsWith("Mode ") ? "" : s.driveMode;
        setState(driveModeState, mode, parked ? 0 : R.drawable.ic_ride_mode,
                driveModeColor(s.driveMode), parked);
        driveModeState.setContentDescription(parked ? "Parked" : mode);
        if (speedMode == 0) {
            Ui.set(speedLabel, "VEHICLE SPEED");
            Ui.set(speed, recent(live, "Vehicle_speed_in_kmph", now) ? finite(s.speedKph, 1, "km/h") : Ui.DASH);
        } else {
            Ui.set(speedLabel, "HMI SPEED");
            Ui.set(speed, recent(live, "Display_Speedometer", now) ? finite(s.displaySpeedKph, 0, "km/h") : Ui.DASH);
        }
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
        Ui.set(tvVin, shown(Ui.maskVin(id)));
        Ui.setButtonEnabled(vinRow, !id.isEmpty());
        Ui.setButtonEnabled(btnCopyVin, !id.isEmpty());

        Ui.set(moveOs, shown(info == null ? "" : info.moveOs));
        double distance = Double.isFinite(s.odoKm) ? s.odoKm : info != null && info.odometerKm >= 0
                ? info.odometerKm : Double.NaN;
        Ui.set(odometer, Double.isFinite(distance) ? String.format(Locale.US, "%,.0f km", distance) : Ui.DASH);
        Ui.set(variant.value, shown(fromVin != null && !fromVin.nominalBattery.isEmpty()
                ? fromVin.nominalBattery : info == null ? "" : info.batteryVariant));
        Ui.set(uptime.value, shown(info == null ? "" : info.uptime));

        tiltLevelView.setAccelMg(s.imuAccelXMg, s.imuAccelYMg, s.imuAccelZMg);
        if (tiltLevelView.hasData()) {
            float roll = Math.abs(tiltLevelView.rollDeg()) < 0.5f ? 0f : tiltLevelView.rollDeg();
            Ui.set(tvTiltLean, String.format(Locale.US, "%.0f°", roll));
            tvTiltLean.setTextColor(Math.abs(roll) >= 35f ? Ui.ERROR : Math.abs(roll) >= 20f ? Ui.WARNING : Ui.TEXT);
        } else {
            Ui.set(tvTiltLean, Ui.DASH);
            tvTiltLean.setTextColor(Ui.MUTED);
        }
        compassDialView.setMagnetometer(s.magX, s.magY);

        boolean validCharge = Double.isFinite(s.soc) && s.soc >= 0 && s.soc <= 100;
        charge.setTextSize(validCharge ? 30 : 15);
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
            chargingArrow.setVisibility(View.VISIBLE);
            batteryHeader.setClickable(true);
            batteryHeader.setFocusable(true);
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
            chargingArrow.setVisibility(View.GONE);
            batteryHeader.setClickable(false);
            batteryHeader.setFocusable(false);
            timeToFull.setVisibility(View.GONE);
        }
        Ui.set(range, finite(s.rangeKm, 0, "km"));
        Ui.set(ecoRange, finite(s.rangeEcoKm, 0, "km"));
        Ui.set(normalRange, finite(s.rangeNormalKm, 0, "km"));
        Ui.set(sportRange, finite(s.rangeSportKm, 0, "km"));
        Ui.set(hyperRange, finite(s.rangeHyperKm, 0, "km"));

        CellReadings cells = CellReadings.lastKnown(s, now);
        boolean fullPack = cells.count >= CellReadings.GROUPS && cells.spreadMv() >= 0;
        double spreadMv = fullPack ? cells.spreadMv() : cells.reportedSpreadMv;
        String source = !fullPack && Double.isFinite(spreadMv) ? "BMS" : "";
        boolean retained = Double.isFinite(spreadMv) && cells.spreadAt() > 0 && !CellReadings.fresh(cells.spreadAt(), now);
        String compactSource = retained ? "OLD" : source;
        String spreadText = Double.isFinite(spreadMv) ? Math.round(spreadMv) + " mV" : Ui.DASH;
        if (!compactSource.isEmpty()) spreadText += " " + compactSource;
        Ui.set(spread, spreadText);
        spread.setContentDescription("Cell spread " + spreadText
                + (retained && !source.isEmpty() ? ", last seen from " + source : retained ? ", last seen" : ""));
        int spreadColor = Double.isFinite(spreadMv) ? CellVoltageCard.spreadColor(spreadMv, false) : Ui.MUTED;
        if (spread.getCurrentTextColor() != spreadColor) {
            spread.setTextColor(spreadColor);
            boolean highlight = spreadColor == Ui.POSITIVE || spreadColor == Ui.WARNING || spreadColor == Ui.ERROR;
            int fill = highlight ? Ui.alpha(spreadColor, 0x24) : Ui.SURFACE_HIGH;
            ((View) spread.getParent()).setBackground(Ui.round(activity, fill, 12, 0));
        }

        // Quick Glance Temps & System Health
        renderTempRow(rowPackTemp.value, s.packC, 42, 50, 1);
        if (s.mcuDisconnected) {
            Ui.set(rowMcuTemp.value, Ui.DASH);
            rowMcuTemp.value.setTextColor(Ui.MUTED);
            Ui.set(rowMotorTemp.value, Ui.DASH);
            rowMotorTemp.value.setTextColor(Ui.MUTED);
        } else {
            renderTempRow(rowMcuTemp.value, s.mcuC, 84, 93, 2);
            renderTempRow(rowMotorTemp.value, s.motorC, 147, 157, 2);
        }
        renderTempRow(rowVcuTemp.value, s.vcuTempC, 55, 65, 1);
        renderTempRow(rowSomTemp.value, s.somTempC, 65, 75, 1);
        renderTempRow(rowScreenTemp.value, s.huLedTempC, 50, 60, 1);
        renderTempRow(rowScreenPcbTemp.value, s.huBoardTempC, 45, 55, 1);
        double maxTemp = Double.NaN;
        for (double t : new double[]{s.packC, s.mcuC, s.motorC, s.vcuTempC, s.somTempC}) {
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
        int faultWash = primary == null ? 0 : primary.critical() ? Ui.ERROR : Ui.WARNING;
        if (faultWash != lastFaultWashAccent) {
            lastFaultWashAccent = faultWash;
            faultCard.setBackground(Ui.cardWash(activity, faultWash));
        }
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
        Ui.applyBatteryIcon(batteryIcon, soc, charging, plugged);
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
            Ui.toast(activity, "VIN not yet available");
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            ClipData clip = ClipData.newPlainText("VIN", info.vin);
            clipboard.setPrimaryClip(clip);
            Ui.flashCopyIcon(btnCopyVin, R.drawable.ic_copy, Ui.TEXT);
            Ui.toast(activity, Ui.isHideVinEnabled() ? "VIN copied" : "VIN copied: " + info.vin);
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
                        int glowColor = Ui.alpha(Ui.PRIMARY, dark ? 0xD0 : 0xB8);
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
