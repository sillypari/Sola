/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:7A36377E2F | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Everything the app learns from the bus, kept in one place.
 *
 * <p>Feed it frames with {@link #onFrame}; read it with {@link #snapshot}.
 * Values stay {@link Double#NaN} until a frame carrying them arrives, so "not
 * reported yet" and "zero" never look the same.
 *
 * <p>This is the Java equivalent of Axiom's parser + interpreter + stream
 * manager, minus the Android and coroutine parts.
 */
public final class Live {

    /** How many frames the log keeps. Enough to scroll, small enough to be cheap. */
    public static final int LOG_MAX = 500;

    /** Maximum number of latched fault history records retained across reconnects and restarts. */
    public static final int MAX_FAULT_HISTORY = 20;

    /** One fault history entry with first-seen, last-seen, and cleared timestamps (epoch ms). */
    public static final class FaultRecord {
        public final Faults.Fault fault;
        public final long firstSeenAt;
        public final long lastSeenAt;
        public final long clearedAt;

        FaultRecord(Faults.Fault fault, long firstSeenAt, long lastSeenAt, long clearedAt) {
            this.fault = fault;
            this.firstSeenAt = firstSeenAt;
            this.lastSeenAt = lastSeenAt;
            this.clearedAt = clearedAt;
        }

        public boolean isCleared() {
            return clearedAt > 0L;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof FaultRecord)) return false;
            FaultRecord other = (FaultRecord) o;
            return firstSeenAt == other.firstSeenAt
                    && lastSeenAt == other.lastSeenAt
                    && clearedAt == other.clearedAt
                    && Objects.equals(fault != null ? fault.id : null,
                                      other.fault != null ? other.fault.id : null);
        }

        @Override
        public int hashCode() {
            return Objects.hash(fault != null ? fault.id : null, firstSeenAt, lastSeenAt, clearedAt);
        }
    }

    private static final class HistoryEntry {
        Faults.Fault fault;
        long firstSeenAt;
        long lastSeenAt;
        long clearedAt;

        HistoryEntry(Faults.Fault fault, long firstSeenAt, long lastSeenAt, long clearedAt) {
            this.fault = fault;
            this.firstSeenAt = firstSeenAt;
            this.lastSeenAt = lastSeenAt;
            this.clearedAt = clearedAt;
        }

        FaultRecord toRecord() {
            return new FaultRecord(fault, firstSeenAt, lastSeenAt, clearedAt);
        }
    }

    /** One logged frame. */
    public static final class Entry {
        public final long at;
        public final int id;
        public final String name;
        public final String hex;

        Entry(long at, int id, String name, String hex) {
            this.at = at;
            this.id = id;
            this.name = name;
            this.hex = hex;
        }
    }

    /** A consistent read of the current state. */
    public static final class Snapshot {
        public long frames;
        public int pps;
        public int messagesSeen;
        // SOLA-PROV:7A36377E2F | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
        public int signalsSeen;
        public long lastFrameMs;
        public long firstFrameMs;

        /** Last frame from a vehicle ECU, ignoring the telematics sleep trickle. */
        public long vehicleAt;

        /** Last frame that actually carried SOH. */
        public long sohAt;

        public double soc = Double.NaN;
        public double displaySoc = Double.NaN;
        public double soh = Double.NaN;
        /** Reserved for a future validated capacity-test result; never inferred from odometer or one ride. */
        public double sohCalculated = Double.NaN;
        public double cycleSoh = Double.NaN;
        public double learnedUsableCellAh = Double.NaN;
        public final double[] sohHistory = new double[5];
        public int sohHistoryIndex = -1;
        /** BMS-broadcast cell DCIR converted from micro-ohms to milliohms. */
        public final double[] cellDcirMilliOhm = new double[14];
        public double totalAvailableEnergyWh = Double.NaN;
        public double nominalPackKwh = 2.98;
        public double speedKph = Double.NaN;
        public double rangeKm = Double.NaN;
        public double rangeEcoKm = Double.NaN;
        public double rangeNormalKm = Double.NaN;
        public double rangeSportKm = Double.NaN;
        public double rangeHyperKm = Double.NaN;
        public double odoKm = Double.NaN;
        public double packV = Double.NaN;
        public double packA = Double.NaN;
        public double mcuV = Double.NaN;
        public double imbalanceV = Double.NaN;
        public double cellMinV = Double.NaN;
        public double cellMaxV = Double.NaN;
        public double packC = Double.NaN;
        public double mcuC = Double.NaN;
        public double motorC = Double.NaN;
        public double rpm = Double.NaN;
        public double throttleV = Double.NaN;
        public double chargeRate = Double.NaN;
        public double cycles = Double.NaN;
        public int charging = -1;
        public int plugged = -1;
        public int sideStandUp = -1;
        public int seatUnlocked = -1;
        public int unlocked = -1;
        public int fallState = -1;
        public int towState = -1;
        public int regenState = -1;
        public int hillState = -1;
        public String driveMode = "";
        public final double[] cells = new double[14];
        public final long[] cellAt = new long[14];
        public final boolean[] balancing = new boolean[14];
        public final long[] balancingAt = new long[14];
        public double reportedCellSpreadV = Double.NaN;
        public long reportedCellSpreadAt;
        public double balancingTemp = Double.NaN;
        public int frontBrake = -1;
        public int rearBrake = -1;
        public double brakeRegen = Double.NaN;
        public double totalChargeTime = Double.NaN;
        public double sessionKwh = Double.NaN;
        public double sessionAh = Double.NaN;
        public double timeToCharge80 = Double.NaN;
        public double timeToCharge100 = Double.NaN;
        public double motorTorque = Double.NaN;
        public double motorCurrent = Double.NaN;
        public double motorFreq = Double.NaN;

        // Energy & usable capacity
        /**
         * BMS {@code Available_Capacity_00} (CAN 0x150 byte 4, 0-100 %): minimum of the
         * 14 per-cell charge-derived capacity estimates, updated during charging when a
         * cell crosses 4.09 V. Not Ah, pack SoC, or remaining range.
         */
        public double availableCapacityPct = Double.NaN;
        public double totalEnergyKwh = Double.NaN;
        public double instantEnergyKwh = Double.NaN;
        public double cycleKwh = Double.NaN;
        public double tripDistanceKm = Double.NaN;

        // Aux & DC-DC (12V)
        public double dcdcVoltage = Double.NaN;
        public int auxBatteryCharging = -1;
        public double auxIdleDrainAh = Double.NaN;

        // BMS Safe Operating Envelope & Current Limits
        public double maxDischargeCurrent = Double.NaN;
        public double maxChargeCurrent = Double.NaN;
        public double maxDischargePower = Double.NaN;
        public double maxRegenPower = Double.NaN;
        public double chargeVoltageLimit = Double.NaN;
        public int contactorState = -1;

        // Motion, IMU & Incline
        public double acceleration = Double.NaN;
        public double inclinationDeg = Double.NaN;
        public double gradientX = Double.NaN;
        public double gradientY = Double.NaN;
        public double gradientZ = Double.NaN;
        public double ambientLight = Double.NaN;
        public double gyroTheta = Double.NaN;
        public double magnetometerZ = Double.NaN;

        // Safety, Theft & Interlocks
        public int hillHoldResponse = -1;
        public int regenStatus = -1;
        public int leftBrakeCutoff = -1;
        public int rightBrakeCutoff = -1;

        // Dual Throttle & Motor Stator Resolver
        public double throttle2V = Double.NaN;
        public double idleThrottleCount = Double.NaN;
        public double driveStartThrottleCount = Double.NaN;
        public double positionCounter = Double.NaN;
        public double rotorAngle = Double.NaN;

        // Fast Charging & Hypercharger
        public double timeToChargeFC80 = Double.NaN;
        public double timeToChargeFC100 = Double.NaN;
        public double chargerAvailVolt = Double.NaN;
        public double chargerAvailCurrent = Double.NaN;

        // Slow Charger Identity (0x00B), Connection (0x62D) & Status/Faults (0x213)
        public int chargerWakeupReq = -1;
        public long chargerSerial = -1;
        public int chargerFw = -1;
        public int chargerHw = -1;
        public int chargerMfg = -1;
        public int chargerBl = -1;
        public int chargerConnectedState = -1;
        public int chargerPluggedInFlag = -1;
        public int scMode = -1;
        public int scFaultInfo = -1;
        public int scFaultBits = -1;

        // Hypercharger Parameters & Status (0x508, 0x509, 0x510, 0x439, 0x441)
        public boolean hasFc508;
        public int fcSysError = -1;
        public int fcMalfunction = -1;
        public int fcIncompatible = -1;
        public int fcStopCtrl = -1;
        public int fcEvseStatus = -1;
        public int fcEvseReady = -1;
        public int fcWaiting = -1;
        public int fcEstop = -1;
        public double fcRatedV = Double.NaN;
        public double fcAvailA = Double.NaN;
        public double fcConfirmedLimitV = Double.NaN;
        public boolean hasFc509;
        public int fcProtocolNum = -1;
        public double fcAvailPowerW = Double.NaN;
        public double fcOutputV = Double.NaN;
        public double fcOutputA = Double.NaN;
        public double fcRemTimeMin = Double.NaN;
        public int fcVoltageCtrlOpt = -1;
        public int fcDueStatus = -1;
        public int fcVehConnectivity = -1;
        public int fcPaymentState = -1;

        // Charger Hardware Sense (0x6A0, 0x6C1, 0x6C2, 0x6BE, 0x6BF)
        public double fcSense12v = Double.NaN;
        public double cpwSense12v = Double.NaN;
        public double cpwVoltageSense = Double.NaN;
        public double fcContactorSense = Double.NaN;
        public int fcCanTrxStandby = -1;
        public int fcContactorPosCmd = -1;
        public int fcContactorNegCmd = -1;
        public int cpwCtrlCmd = -1;
        public int auxChgPin = -1;
        public int plugSensePin = -1;

        // Lifetime Balancing Analytics
        public double lifetimeBalancingCount = Double.NaN;
        public double lifetimeBalancingDurationMin = Double.NaN;
        public double lifetimeBalancingAhLost = Double.NaN;
        public double maxCellDevDischarge = Double.NaN;
        public double maxCellDevCharge = Double.NaN;

        // ECU Hardware & Firmware Registry
        public String mbmsFw = "";
        public String bmsSecondaryFw = "";
        public String mbmsBl = "";
        public String mcuFw = "";
        public String mcuHw = "";
        public String vcuFw = "";
        public String vcuBl = "";
        public String huFw = "";
        public String huBl = "";
        public String bleFw = "";
        public String ec200Fw = "";
        public String vehicleSw = "";
        public String displaySw = "";
        public String tcuSw = "";
        public String wifiBtSw = "";
        public int esclStatus = -1;

        // Charger Mode & Cell Balancing Intelligence
        public int chargerModeReq = -1;
        public boolean balCalLoaded;
        public int balStartDeltaMv = -1;
        public int balStopDeltaMv = -1;
        public int balDebounceSec = -1;
        public int balMinCellMv = -1;
        public int balMaxCellMv = -1;
        public int balStartTempC = Integer.MIN_VALUE;
        public int balStopTempC = Integer.MIN_VALUE;
        public int balCcEndMv = -1;
        public int balChgEndMv = -1;
        public double balRestartSoc = Double.NaN;
        public double pduStatusE10CTempC = Double.NaN;
        public int pduStatusE10CMask = -1;

        // BMS 9-Rail PDU & Hardware Fault Status (0x6DA)
        public boolean hasPdu6DA;
        public int pdu12vEn = -1;
        public int pdu9vDis = -1;
        public int pdu5vEn = -1;
        public int pduGateDriversEn = -1;
        public int pduChgMosfetEn = -1;
        public int pduDisMosfetEn = -1;
        public int pduPrechargeEn = -1;
        public int pduAfeReset = -1;
        public int pduOverloadClr = -1;
        public int pduSbcLimp = -1;
        public int pduAfeFault = -1;
        public int pduChgOverCurrent = -1;
        public int pduDisOverCurrent = -1;
        public int pduNvmFail = -1;

        // Grade-3 Crash / Contact Lockout (0x6D0), 0x313 Dropout & BMS HardFault/Reset (0x7E2..0x7E6)
        public int lastCommand6D0 = -1;
        public boolean grade3ContactLatch;
        public int mcuZeroDropouts;
        public double afeMinTemp = Double.NaN;
        public double afeMaxTemp = Double.NaN;
        public int afeFault1 = -1;
        public int afeFault2 = -1;
        public int afeFault3 = -1;
        public long bmsResetCounter = -1;
        public String bmsResetFlags = "";
        public long vcuResetCounter = -1;
        public String vcuResetFlags = "";
        public int vcuMemoryLeakage = -1;
        public int vcuStackOverflow = -1;

        // Requests observed on the shared diagnostic bus. These can belong to
        // SOLA, the factory app, or another client, so no ownership is assumed.
        public long vcuDiagnosticRequestAt;
        public long bmsDiagnosticRequestAt;
        public long mcuDiagnosticRequestAt;
        public int vcuDiagnosticRequestSid = -1;
        public int bmsDiagnosticRequestSid = -1;
        public int mcuDiagnosticRequestSid = -1;

        // Measured DC Internal Resistance
        public double rDcMilliOhms = Double.NaN;
        public double rDcRestingV = Double.NaN;
        public int rDcSamples;

        // Pack Thermal Map & PDU
        public final double[] packTemps = new double[6];
        public double pduTemp = Double.NaN;
        public double pduTemp1 = Double.NaN;
        public double pduTemp2 = Double.NaN;
        public double pduDeltaTemp = Double.NaN;
        public double packMeasuredV = Double.NaN;
        public double busV = Double.NaN;

        // Chassis Rails & Current Senses
        public int pgood3v8 = -1;
        public int pgood5v0 = -1;
        public int pgoodLdo = -1;
        public double brakePadStatus = Double.NaN;
        public double demandChargeCurrent = Double.NaN;
        public double demandChargeVoltage = Double.NaN;

        // Newly merged Gen 3 / debug DBC signals (Dev 8.0.37)
        public int bmsHwVariant = -1;
        public int bmsDipSwitchVariant = -1;
        public int boostChargerType = -1;
        public double frontBrakeAnalogV = Double.NaN;
        public double rearBrakeAnalogV = Double.NaN;
        public double mcuIgnition12V = Double.NaN;
        public double mcuSupply5V = Double.NaN;
        public double mcuSupply3v3 = Double.NaN;
        public double mcuCanTxErrCount = Double.NaN;
        public double mcuCanFailCount = Double.NaN;
        public double hardBrakingCount = Double.NaN;
        public int hardBrakingFlag = -1;
        public double hillHoldCount = Double.NaN;
        public int milWarningLamp = -1;
        public int accidentRecovered = -1;
        public int tamperPseudoWakeup = -1;

        // Verified Gen 1 telemetry additions (no raw enums / no switch demand / no SOH_Array)
        public double packMinC = Double.NaN;
        public double packMaxC = Double.NaN;
        public double displaySpeedKph = Double.NaN;
        public int vehicleModeL1 = -1;
        public boolean mcuDisconnected;
        public double packOcvV = Double.NaN;
        public double busVolt10ms = Double.NaN;
        public double socMinOcv = Double.NaN;
        public double forcedRegenPct = Double.NaN;
        public double coastRegenPct = Double.NaN;
        public double regenSocUpperLim = Double.NaN;
        public int regenInhibit10ms = -1;
        public int regenInhibitFlag = -1;

        // Pack architecture & BMS limits (0x651-0x655, 0x219, 0x220)
        public int cellType = -1;
        public int cellsSeries = -1;
        public int cellsParallel = -1;
        public double cfgOvervoltErrMv = Double.NaN;
        public double cfgOvervoltHealMv = Double.NaN;
        public double cfgUndervoltWarnMv = Double.NaN;
        public double cfgUndervoltErrMv = Double.NaN;
        public double cfgUndervoltResmMv = Double.NaN;
        public double cfgChgEndCellMv = Double.NaN;
        public double cfgBalStartMv = Double.NaN;
        public double cfgMaxDsch12pA = Double.NaN;
        public double cfgMaxDsch16pA = Double.NaN;
        public double cfgThermalCutoffC = Double.NaN;
        public double cfgPduCutoffC = Double.NaN;
        public double cfgDrvOvertempWarnC = Double.NaN;
        public double cfgDrvOvertempErrC = Double.NaN;
        public double cfgChgOvertempWarnC = Double.NaN;
        public double cfgChgOvertempErrC = Double.NaN;

        // Battery lifetime & session counters (0x647, 0x6DC, 0x6DE, 0x6E0)
        public double factoredDischargeAh = Double.NaN;
        public double sessionDischargeAh = Double.NaN;
        public double activeModeDurationMin = Double.NaN;
        public double driveStops = Double.NaN;
        public double chargeStops = Double.NaN;

        // MCU & Motor thermal ladders (0x217, 0x218) + resolver/regen (0x225, 0x226)
        public double mcuWarnSetC = Double.NaN;
        public double mcuWarnResetC = Double.NaN;
        public double mcuChillSetC = Double.NaN;
        public double mcuChillResetC = Double.NaN;
        public double mcuParkSetC = Double.NaN;
        public double motorWarnSetC = Double.NaN;
        public double motorWarnResetC = Double.NaN;
        public double motorChillSetC = Double.NaN;
        public double motorChillResetC = Double.NaN;
        public double motorParkSetC = Double.NaN;
        public double regenTorquePct = Double.NaN;
        public double pwmRotorAngle = Double.NaN;
        public double syncMotorAngle = Double.NaN;

        // Controls, switch power feedbacks & steer lock (0x6C4, 0x440, 0x6AD, 0x353)
        public int frontBrakeSwPwr = -1;
        public int rearBrakeSwPwr = -1;
        public int sideStandSwPwr = -1;
        public int ssbSwPwr = -1;
        public int strLockCmd = -1;
        public int driveModeLongPress = -1;
        public int driveModeShortPress = -1;
        public int cruiseTtl = -1;
        public int serviceTtl = -1;
        public int vehErrTtl = -1;
        public int chargeTtl = -1;
        public int lowBattTtl = -1;
        public double ambientBrightnessPct = Double.NaN;

        // 3-axis IMU (0x61D, 0x63D, 0x64D) & magnetometer (0x65D)
        public double imuAccelXMg = Double.NaN;
        public double imuAccelYMg = Double.NaN;
        public double imuAccelZMg = Double.NaN;
        public double imuGyroXDps = Double.NaN;
        public double imuGyroYDps = Double.NaN;
        public double imuGyroZDps = Double.NaN;
        public double magX = Double.NaN;
        public double magY = Double.NaN;

        // 12V load current senses (mA) & paired 0x6BF command states
        public double curHeadUnitMa = Double.NaN;
        public int cmdHeadUnit = -1;
        public double curUsbMa = Double.NaN;
        public int cmdUsb = -1;
        public double curHbcMa = Double.NaN;
        public int cmdHbc = -1;
        public double curSideStandMa = Double.NaN;
        public int cmdSideStand = -1;
        public double curLowBeamMa = Double.NaN;
        public int cmdLowBeam = -1;
        public double curHighBeamMa = Double.NaN;
        public int cmdHighBeam = -1;
        public double curDrlMa = Double.NaN;
        public int cmdDrl = -1;
        public double curPosLampMa = Double.NaN;
        public int cmdPosLamp = -1;
        public double curBrakeLampMa = Double.NaN;
        public int cmdBrakeLamp = -1;
        public double curBootLightMa = Double.NaN;
        public int cmdBootLight = -1;
        public double curIndicatorsMa = Double.NaN;
        public int cmdIndicators = -1;
        public double curHornMa = Double.NaN;
        public int cmdHorn = -1;
        public double curSirenMa = Double.NaN;
        public int cmdSiren = -1;
        public double curSpeakerMa = Double.NaN;
        public int cmdSpeaker = -1;
        public double curEsclMa = Double.NaN;
        public int cmdEscl = -1;

        // Head Unit & VCU thermals/status (0x641, 0x642, 0x643, 0x362, 0x64B)
        public double huSupplyMv = Double.NaN;
        public double huBoardTempC = Double.NaN;
        public double huLedTempC = Double.NaN;
        public int huPowerGood = -1;
        public int huAlsInterrupt = -1;
        public double userBrightnessPct = Double.NaN;
        public int touchState = -1;
        public double vcuTempC = Double.NaN;
        public double somTempC = Double.NaN;

        // Extra identity, LIN health & clock (0x669, 0x4C2, 0x637, 0x633, 0x678, 0x650, 0x696, 0x7D1, 0x64E)
        public String hbcLeftFw = "";
        public String hbcRightFw = "";
        public String esclVersion = "";
        public int vcuBlInfo = -1;
        public String huHwVersion = "";
        public int displayHwVariant = -1;
        public String bmsAswVersion = "";
        public String bleMac = "";
        public int linMngSts = -1;
        public int linRxBusy = -1;
        public int linBusBusy = -1;
        public long scooterEpochSec = -1L;

        // Active vehicle broadcast config (0x211-0x216, 0x660)
        public int cfgVariant = -1;
        public int cfgHillHold = -1;
        public int cfgCruise = -1;
        public int cfgReverse = -1;
        public int cfgEcoMode = -1;
        public int cfgBoostMode = -1;
        public int cfgHazardLights = -1;
        public int cfgSmartDrl = -1;
        public int cfgAutoIndOff = -1;
        public int cfgFallDetection = -1;
        public int cfgTowProtection = -1;
        public int cfgProximityLock = -1;

        public List<Faults.Fault> activeFaults = Collections.emptyList();

        public Snapshot() {
            for (int i = 0; i < cells.length; i++) {
                cells[i] = Double.NaN;
            }
            for (int i = 0; i < packTemps.length; i++) {
                packTemps[i] = Double.NaN;
            }
            for (int i = 0; i < sohHistory.length; i++) {
                sohHistory[i] = Double.NaN;
            }
            for (int i = 0; i < cellDcirMilliOhm.length; i++) {
                cellDcirMilliOhm[i] = Double.NaN;
            }
        }

        public double powerW() {
            if (Double.isNaN(packV) || Double.isNaN(packA)) {
                return Double.NaN;
            }
            return packV * packA;
        }

        public double cellSpreadV() {
            if (!Double.isNaN(imbalanceV)) {
                return imbalanceV;
            }
            if (Double.isNaN(cellMinV) || Double.isNaN(cellMaxV)) {
                return Double.NaN;
            }
            return cellMaxV - cellMinV;
        }

        public int activeBalancingCount() {
            int n = 0;
            for (int i = 0; i < 14 && i < balancing.length; i++) {
                if (balancing[i]) n++;
            }
            return n;
        }

        /** Estimated passive bleed heat dissipation across the 14.0 ohm resistor bank (W = sum(V^2 / 14.0)). */
        public double bleedPowerW() {
            double totalW = 0.0;
            for (int i = 0; i < 14 && i < balancing.length; i++) {
                if (balancing[i]) {
                    double cv = (cells != null && i < cells.length && !Double.isNaN(cells[i]) && cells[i] > 2.0)
                            ? cells[i] : 4.13;
                    totalW += (cv * cv) / 14.0;
                }
            }
            return totalW;
        }

        public String chargerModeName() {
            switch (chargerModeReq) {
                case 0: return "CHARGE DISABLED";
                case 1: return "CC CHARGE";
                case 2: return "CV CHARGE";
                case 3: return "CHARGE COMPLETE";
                case 4: return "CC END";
                case 5: return "CV END";
                case 6: return "BALANCING";
                case 7: return "STANDBY";
                default: return chargerModeReq < 0 ? "—" : "MODE " + chargerModeReq;
            }
        }

        /** Human label for 0x213 Charger_Mode (0/1/2/3/7 verified against 0x130 & HECOS). */
        public String slowChargerModeName() {
            switch (scMode) {
                case 0: return "Off";
                case 1: return "CC";
                case 2: return "CV";
                case 3: return "Complete";
                case 7: return "Standby";
                default: return scMode < 0 ? "—" : "Mode " + scMode;
            }
        }

        public int cellCount() {
            int n = 0;
            for (double v : cells) {
                if (!Double.isNaN(v) && v > 0) {
                    n++;
                }
            }
            return n;
        }

        public boolean empty() {
            return frames == 0;
        }

        /**
         * True when frames are arriving but none of them are vehicle data.
         * The telematics unit keeps a five-ID trickle alive while the scooter
         * sleeps; treating that as "live" is what made a stale pack look
         * healthy or degraded.
         */
        public boolean vehicleStale(long nowMs, long ms) {
            return frames > 0 && (vehicleAt == 0 || nowMs - vehicleAt > ms);
        }

        /** True when SOH was seen once but has not been refreshed since. */
        public boolean sohStale(long nowMs, long ms) {
            return sohAt > 0 && nowMs - sohAt > ms;
        }

        // ---------------------------------------------------------- safety

        public String fallName() {
            switch (fallState) {
                case 1: return "active";
                case 2: return "inactive";
                case 3: return "recovered";
                case 0: return "off (SNA)";
                default: return "unknown";
            }
        }

        public String towName() {
            switch (towState) {
                case 1: return "active";
                case 2: return "inactive";
                case 0: return "off (SNA)";
                default: return "unknown";
            }
        }

        public String regenName() {
            switch (regenState) {
                case 1: return "available";
                case 2: return "throttle limited";
                case 0: return "not available";
                default: return "unknown";
            }
        }

        public String hillName() {
            switch (hillState) {
                case 1: return "unavailable";
                case 2: return "active";
                case 3: return "not active";
                case 6: return "activated";
                case 0: return "unknown (SNA)";
                default: return "state " + hillState;
            }
        }

        public String contactorName() {
            switch (contactorState) {
                case 0: return "OPEN";
                case 1: return "PRECHARGE";
                case 2: return "CLOSED";
                case 3: return "WELDED FAULT";
                default: return contactorState < 0 ? "—" : "STATE " + contactorState;
            }
        }

        public String esclName() {
            switch (esclStatus) {
                case 0: return "UNLOCKED";
                case 1: return "LOCKED";
                case 2: return "MOVING";
                case 3: return "FAULT";
                default: return esclStatus < 0 ? "—" : "STATE " + esclStatus;
            }
        }
    }

    private static final String[] CELL_VOLTAGE_NAMES = new String[28];
    private static final String[] BALANCING_STATUS_NAMES = new String[28];
    private static final String[] BMS00_PACK_TEMP_NAMES = new String[4];

    static {
        for (int i = 0; i < 28; i++) {
            CELL_VOLTAGE_NAMES[i] = "Cell_Voltage_Cell_" + (i + 1);
            BALANCING_STATUS_NAMES[i] = "Balancing_Status_Battery_Cell_" + (i + 1);
        }
        for (int i = 0; i < 4; i++) {
            BMS00_PACK_TEMP_NAMES[i] = "BMS00_Pack_Temperature_0" + (i + 1);
        }
    }

    private static final class RawLogEntry {
        long at;
        int id;
        String name;
        int dlc;
        final byte[] data = new byte[8];
    }

    private static final class IsoTpAssembler {
        final IsoTpReceiver receiver = new IsoTpReceiver();
        long lastFragmentAt;
    }

    private final Dbc dbc;
    private final Faults faults;
    private final LiveFaultMap faultMap;
    private final Map<Integer, Long> faultFrameAt = new LinkedHashMap<>();

    private final Map<String, Double> values = new LinkedHashMap<>(256);
    private final Map<String, Long> valueAt = new LinkedHashMap<>(256);
    private final Map<String, Long> handlebarPressedAt = new HashMap<>();
    private final long[] fastLastSeen = new long[0x800];
    private final int[] fastCounts = new int[0x800];
    private final Map<Integer, Long> extendedLastSeen = new HashMap<>();
    private final Map<Integer, Integer> extendedCounts = new HashMap<>();
    private int uniqueMessagesSeen = 0;

    private final Map<String, Faults.Fault> activeFaultsMap = new LinkedHashMap<>();
    private final Map<String, Faults.Fault> latched = new LinkedHashMap<>();
    private final Map<String, HistoryEntry> faultHistory = new LinkedHashMap<>();
    private long faultHistoryRevision = 0L;

    // Decoded dotted ECU versions & special CAN diagnostics
    private final Map<String, String> ecuVersions = new HashMap<>();
    private int lastCommand6D0 = -1;
    private boolean grade3ContactLatch;
    private int mcuZeroDropouts;
    private double lastValidMcuC = Double.NaN;
    private double lastValidMotorC = Double.NaN;
    private double restingPackV = Double.NaN;
    private double lastMeasuredRDcMilliOhms = Double.NaN;
    private int rDcSampleCount;
    private boolean balCalLoaded;

    private final RawLogEntry[] logRing = new RawLogEntry[LOG_MAX];
    private int logHead = 0;
    private int logCount = 0;

    private final Map<Integer, IsoTpAssembler> udsAssemblers = new HashMap<>();
    private final IsoTpReceiver singleFrameReceiver = new IsoTpReceiver();
    private volatile Snapshot publishedSnapshot = new Snapshot();
    private volatile boolean dirty = true;

    private long frames;
    private long firstFrameMs;
    private long lastFrameMs;
    private long vehicleAt;
    private long windowStartMs;
    private long windowStartMonoMs;
    private int windowFrames;
    private int pps;

    public Live(Dbc dbc, Faults faults) {
        this.dbc = dbc;
        this.faults = faults;
        this.faultMap = new LiveFaultMap(dbc, faults);
        for (int i = 0; i < LOG_MAX; i++) {
            logRing[i] = new RawLogEntry();
        }
    }

    public Dbc dbc() {
        return dbc;
    }

    public Faults faults() {
        return faults;
    }

    /** Decodes one frame and merges it into the live state. */
    public synchronized void onFrame(Can.Frame frame) {
        onFrame(frame, System.currentTimeMillis(), true);
    }

    /** Deterministic timestamp overload for tests. */
    synchronized void onFrame(Can.Frame frame, long now) {
        onFrame(frame, now, false);
    }

    private void onFrame(Can.Frame frame, long now, boolean monotonicPps) {
        if (frame == null) return;
        int payloadLength = frame.payloadLength();
        if (payloadLength == 0) return;
        Dbc.Message m = dbc.message(frame.id);
        Faults.Fault[] flags = faultMap.flags(frame.id);
        boolean mcuAllZero = false;
        if (frame.id == 0x313 && payloadLength >= 8) {
            mcuAllZero = true;
            for (int i = 0; i < 8; i++) {
                if (frame.data[i] != 0) {
                    mcuAllZero = false;
                    break;
                }
            }
            if (mcuAllZero) {
                if (frames > 10) mcuZeroDropouts++;
                values.remove("MCU_Temperatute");
                values.remove("Motor_Temprature");
                values.remove("Vehicle_speed_in_kmph");
                values.remove("Motor_RPM");
                valueAt.remove("MCU_Temperatute");
                valueAt.remove("Motor_Temprature");
                valueAt.remove("Vehicle_speed_in_kmph");
                valueAt.remove("Motor_RPM");
            }
        }
        if (m != null && !mcuAllZero) {
            byte[] payload = frame.data;
            if (frame.id == 0x313) {
                Dbc.Signal mcuSig = m.signal("MCU_Temperatute");
                Dbc.Signal motorSig = m.signal("Motor_Temprature");
                double mcuVal = mcuSig != null && mcuSig.fits(payloadLength) ? mcuSig.value(payload) : Double.NaN;
                double motorVal = motorSig != null && motorSig.fits(payloadLength) ? motorSig.value(payload) : Double.NaN;
                boolean warmBefore = (!Double.isNaN(lastValidMcuC) && lastValidMcuC >= 10.0)
                        || (!Double.isNaN(lastValidMotorC) && lastValidMotorC >= 10.0);
                boolean zeroTempDropout = warmBefore
                        && !Double.isNaN(mcuVal) && !Double.isNaN(motorVal)
                        && mcuVal == 0.0 && motorVal == 0.0;
                for (Dbc.Signal s : m.signals) {
                    if (!s.fits(payloadLength)) continue;
                    boolean isTemp = "MCU_Temperatute".equals(s.name) || "Motor_Temprature".equals(s.name);
                    if (zeroTempDropout && isTemp) {
                        values.remove(s.name);
                        valueAt.remove(s.name);
                        continue;
                    }
                    double val = s.value(payload);
                    values.put(s.name, val);
                    valueAt.put(s.name, now);
                }
                if (zeroTempDropout) {
                    mcuZeroDropouts++;
                } else {
                    if (!Double.isNaN(mcuVal) && mcuVal != 0.0) lastValidMcuC = mcuVal;
                    if (!Double.isNaN(motorVal) && motorVal != 0.0) lastValidMotorC = motorVal;
                }
            } else {
                for (Dbc.Signal s : m.signals) {
                    if (!s.fits(payloadLength)) continue;
                    double val = s.value(payload);
                    values.put(s.name, val);
                    valueAt.put(s.name, now);
                    if (val >= 1 && (frame.id == 0x6AC || frame.id == 0x6AD
                            || (frame.id == 0x153 && "SSB_Button_Status".equals(s.name)))) {
                        handlebarPressedAt.put(s.name, now);
                    }
                }
            }
        }
        if (flags != null) {
            for (int bit = 0; bit < payloadLength * 8; bit++) {
                updateFault(flags[bit], (frame.data[bit >> 3] & (1 << (bit & 7))) != 0, now);
            }
            if (m != null && payloadLength >= m.dlc) faultFrameAt.put(frame.id, now);
        }

        if (frame.id == 0x7B0 || frame.id == 0x7B1 || frame.id == 0x7B4) {
            parseUdsFrame(frame, now);
        } else if (payloadLength == 8) {
            decodeSpecialCanFrame(frame.id, frame.data, now);
        }

        frames++;
        if (firstFrameMs == 0) {
            firstFrameMs = now;
            windowStartMs = now;
        }
        lastFrameMs = now;
        if (isAwakeVehicleFrame(frame.id, mcuAllZero)) {
            vehicleAt = now;
        }

        if (frame.id >= 0 && frame.id < 0x800) {
            fastLastSeen[frame.id] = now;
            if (fastCounts[frame.id]++ == 0) {
                uniqueMessagesSeen++;
            }
        } else {
            extendedLastSeen.put(frame.id, now);
            Integer c = extendedCounts.get(frame.id);
            if (c == null) {
                extendedCounts.put(frame.id, 1);
                uniqueMessagesSeen++;
            } else {
                extendedCounts.put(frame.id, c + 1);
            }
        }

        windowFrames++;
        if (monotonicPps) {
            long monoMs = System.nanoTime() / 1_000_000L;
            if (windowStartMonoMs == 0L) {
                windowStartMonoMs = monoMs;
            }
            long elapsed = monoMs - windowStartMonoMs;
            if (elapsed >= 1000L) {
                pps = (int) ((windowFrames * 1000L) / elapsed);
                windowFrames = 0;
                windowStartMonoMs = monoMs;
            }
        } else {
            long elapsed = now - windowStartMs;
            if (elapsed >= 1000L) {
                pps = (int) ((windowFrames * 1000L) / elapsed);
                windowFrames = 0;
                windowStartMs = now;
            }
        }

        // Zero-allocation circular log ring
        RawLogEntry le = logRing[logHead];
        le.at = now;
        le.id = frame.id;
        le.name = m == null ? "Unknown" : m.name;
        le.dlc = frame.dlc;
        if (frame.data != null) {
            System.arraycopy(frame.data, 0, le.data, 0, Math.min(8, frame.data.length));
        }
        logHead = (logHead + 1) % LOG_MAX;
        if (logCount < LOG_MAX) {
            logCount++;
        }
        dirty = true;
    }

    /** Forgets everything, e.g. after a reconnect. */
    public synchronized void reset() {
        values.clear();
        valueAt.clear();
        handlebarPressedAt.clear();
        extendedLastSeen.clear();
        extendedCounts.clear();
        Arrays.fill(fastLastSeen, 0L);
        Arrays.fill(fastCounts, 0);
        uniqueMessagesSeen = 0;
        activeFaultsMap.clear();
        faultFrameAt.clear();
        closeOpenHistoryOnReset(System.currentTimeMillis());
        udsAssemblers.clear();
        ecuVersions.clear();
        lastCommand6D0 = -1;
        grade3ContactLatch = false;
        mcuZeroDropouts = 0;
        lastValidMcuC = Double.NaN;
        lastValidMotorC = Double.NaN;
        restingPackV = Double.NaN;
        lastMeasuredRDcMilliOhms = Double.NaN;
        rDcSampleCount = 0;
        balCalLoaded = false;
        logHead = 0;
        logCount = 0;
        frames = 0;
        firstFrameMs = 0;
        lastFrameMs = 0;
        vehicleAt = 0;
        windowStartMs = 0;
        windowStartMonoMs = 0;
        windowFrames = 0;
        pps = 0;
        publishedSnapshot = new Snapshot();
        dirty = true;
    }

    public synchronized boolean hasData() {
        return frames > 0;
    }

    public synchronized void resetTransport() {
        udsAssemblers.clear();
    }

    /** All signal values, latest frame wins. */
    public synchronized Map<String, Double> values() {
        return new LinkedHashMap<>(values);
    }

    public synchronized double value(String signal) {
        Double v = values.get(signal);
        return v == null ? Double.NaN : v;
    }

    /** Frame counts per CAN id, generated on-demand without per-frame allocations. */
    public synchronized Map<Integer, Integer> counts() {
        Map<Integer, Integer> out = new LinkedHashMap<>(uniqueMessagesSeen + 16);
        for (int i = 0; i < 0x800; i++) {
            if (fastCounts[i] > 0) {
                out.put(i, fastCounts[i]);
            }
        }
        if (!extendedCounts.isEmpty()) {
            out.putAll(extendedCounts);
        }
        return out;
    }

    public synchronized long lastSeenMs(int canId) {
        if (canId >= 0 && canId < 0x800) {
            return fastLastSeen[canId];
        }
        Long t = extendedLastSeen.get(canId);
        return t == null ? 0 : t;
    }

    /** When a signal last arrived, or 0 if it never has. */
    public synchronized long valueAtMs(String signal) {
        Long t = valueAt.get(signal);
        return t == null ? 0 : t;
    }

    public synchronized long handlebarPressedAtMs(String signal) {
        Long at = handlebarPressedAt.get(signal);
        return at == null ? 0 : at;
    }

    /**
     * The five IDs the telematics unit keeps alive while the vehicle sleeps.
     * They carry GPS/LTE/Wi-Fi state, not battery or motor health.
     */
    private static boolean sleepTrickle(int id) {
        switch (id) {
            case 0x6D2:
            case 0x643:
            case 0x6DB:
            case 0x66D:
            case 0x65D:
                return true;
            default:
                return false;
        }
    }

    /**
     * Returns true only for active powertrain, battery, chassis, or fault-register frames.
     * Telematics keepalives, static ECU/OS/version broadcasts, UDS echoes, and all-zero
     * 0x313 power-off frames do not count as live vehicle data while asleep or locked.
     */
    private static boolean isAwakeVehicleFrame(int id, boolean mcuAllZero) {
        if (id == 0x313 && mcuAllZero) return false;
        if (sleepTrickle(id)) return false;
        if (id == 0x7B0 || id == 0x7B1 || id == 0x7B4) return false;
        switch (id) {
            case 0x612:
            case 0x620:
            case 0x623:
            case 0x632:
            case 0x634:
            case 0x635:
            case 0x679:
            case 0x697:
            case 0x6EE:
            case 0x777:
                return false;
            default:
                break;
        }
        if (id >= 0 && id < 0x600) return true;
        switch (id) {
            case 0x62D:
            case 0x682:
            case 0x684:
            case 0x6AC:
            case 0x6AD:
            case 0x6BE:
            case 0x6D0:
                return true;
            default:
                return false;
        }
    }

    private void parseUdsFrame(Can.Frame frame, long now) {
        int type = (frame.data[0] & 0xF0) >>> 4;
        int canId = frame.id;
        try {
            if (type == 0) {
                // Other UDS services can report while a multi-frame reply is in flight.
                decodeUdsPayload(canId, singleFrameReceiver.accept(frame), now);
            } else if (type == 1) {
                IsoTpAssembler transfer = new IsoTpAssembler();
                transfer.receiver.accept(frame);
                transfer.lastFragmentAt = now;
                udsAssemblers.put(canId, transfer);
            } else if (type == 2) {
                IsoTpAssembler transfer = udsAssemblers.get(canId);
                if (transfer == null) return;
                if (now - transfer.lastFragmentAt > 1500) {
                    udsAssemblers.remove(canId);
                    return;
                }
                byte[] payload = transfer.receiver.accept(frame);
                transfer.lastFragmentAt = now;
                if (payload != null) {
                    udsAssemblers.remove(canId);
                    decodeUdsPayload(canId, payload, now);
                }
            }
        } catch (IllegalArgumentException malformed) {
            udsAssemblers.remove(canId);
        }
    }

    /** Feeds an already-assembled UDS payload (e.g. from {@link UdsClient#exchange}) into Live state. */
    public synchronized void ingestUdsPayload(int canId, byte[] payload) {
        if (payload == null || payload.length < 1) return;
        decodeUdsPayload(canId, payload, System.currentTimeMillis());
        dirty = true;
    }

    private void decodeSpecialCanFrame(int canId, byte[] d, long now) {
        if (d.length < 8) return;
        switch (canId) {
            case 0x612:
                ecuVersions.put("BMS_BL", formatDotted3(d, 0));
                break;
            case 0x620:
                ecuVersions.put("BMS_FW", formatDotted3(d, 0));
                break;
            case 0x623:
                ecuVersions.put("MCU_HW", formatDotted4(d, 0));
                ecuVersions.put("MCU_FW", formatDotted4(d, 4));
                break;
            case 0x632:
                ecuVersions.put("VCU_BL", formatDotted3(d, 0));
                break;
            case 0x634:
                ecuVersions.put("HU_FW", formatDotted3(d, 0));
                break;
            case 0x635:
                ecuVersions.put("HU_BL", ((d[1] & 0xFF) == 0xFF) ? formatDotted3(d, 3) : formatDotted3(d, 0));
                break;
            case 0x679:
                ecuVersions.put("VCU_FW", formatDotted3(d, 0));
                break;
            case 0x697:
                ecuVersions.put("BLE_FW", (d[0] & 0xFF) + "." + (d[1] & 0xFF) + "." + (d[2] & 0xFF));
                break;
            case 0x696:
                ecuVersions.put("BLE_MAC", String.format(Locale.US, "%02X:%02X:%02X:%02X:%02X:%02X",
                        d[0] & 0xFF, d[1] & 0xFF, d[2] & 0xFF, d[3] & 0xFF, d[4] & 0xFF, d[5] & 0xFF));
                break;
            case 0x669:
                ecuVersions.put("HBC_L", (d[2] & 0xFF) + "." + (d[1] & 0xFF) + "." + (d[0] & 0xFF));
                ecuVersions.put("HBC_R", (d[6] & 0xFF) + "." + (d[5] & 0xFF) + "." + (d[4] & 0xFF));
                break;
            case 0x4C2: {
                StringBuilder sb = new StringBuilder(6);
                for (int i = 0; i < 6; i++) {
                    int ch = d[i] & 0xFF;
                    if (ch >= 0x20 && ch <= 0x7E) sb.append((char) ch);
                }
                if (sb.length() > 0) ecuVersions.put("ESCL_VER", sb.toString());
                break;
            }
            case 0x633:
                ecuVersions.put("HU_HW", formatDotted3(d, 0));
                break;
            case 0x650:
                ecuVersions.put("BMS_ASW", String.format(Locale.US, "%02X.%02X.%02X.%02X",
                        d[3] & 0xFF, d[2] & 0xFF, d[1] & 0xFF, d[0] & 0xFF));
                break;
            case 0x64E: {
                long epoch = (d[0] & 0xFFL) | ((d[1] & 0xFFL) << 8)
                        | ((d[2] & 0xFFL) << 16) | ((d[3] & 0xFFL) << 24);
                if (epoch > 1577836800L && epoch < 4102444800L) {
                    values.put("SCOOTER_EPOCH_SEC", (double) epoch);
                    valueAt.put("SCOOTER_EPOCH_SEC", now);
                }
                break;
            }
            case 0x6EE: {
                String ec = formatVersionWithSuffix(d, 0, 7);
                String vs = formatVersionWithSuffix(d, 3, 7);
                if (!ec.isEmpty()) ecuVersions.put("EC200_FW", ec);
                if (!vs.isEmpty()) ecuVersions.put("VEHICLE_SW", vs);
                break;
            }
            case 0x777: {
                String bms2 = formatVersionWithSuffix(d, 0, 3);
                if (!bms2.isEmpty()) ecuVersions.put("BMS_FW_2", bms2);
                break;
            }
            case 0x6D0: {
                int cmd = d[0] & 0xFF;
                lastCommand6D0 = cmd;
                if (cmd == 0x4C) {
                    grade3ContactLatch = true;
                    Faults.Fault gf = new Faults.Fault(
                            "mcuGrade3ContactCs",
                            "Grade-3 Contactor / Critical Lockout (0x6D0=0x4C)",
                            "Powertrain / BMS asserted MCU_GRADE3_CONTACT_CS on CAN 0x6D0. Vehicle enters restricted contact-safe state until fault clear / reset.",
                            Faults.CRITICAL,
                            "MCU / BMS",
                            true,
                            "Inspect 0x313 MCU dropouts, 0x6DA FET gates, and clear DTCs via UDS 0x14.");
                    activeFaultsMap.put(gf.id, gf);
                    recordFaultSeen(gf, now);
                } else if (cmd == 0x01) {
                    grade3ContactLatch = false;
                    if (activeFaultsMap.remove("mcuGrade3ContactCs") != null) {
                        recordFaultCleared("mcuGrade3ContactCs", now);
                    }
                }
                break;
            }
            case 0x313: {
                // Zero-frame and 0/0 temperature dropouts are counted in onFrame() before generic decoding.
                break;
            }
            case 0x140:
            case 0x150: {
                Double pv = values.get("Bus_Voltage_00");
                Double pa = values.get("Battery_Current_00");
                if (pa == null) pa = values.get("Overall_Battery_Current");
                if (pv != null && pa != null && pv > 40.0 && pv < 65.0) {
                    if (Math.abs(pa) < 1.5) {
                        restingPackV = Double.isNaN(restingPackV) ? pv : (restingPackV * 0.8 + pv * 0.2);
                    } else if (pa <= -8.0 && !Double.isNaN(restingPackV) && restingPackV > pv + 0.05) {
                        double rMohm = ((restingPackV - pv) / Math.abs(pa)) * 1000.0;
                        if (rMohm >= 8.0 && rMohm <= 300.0) {
                            lastMeasuredRDcMilliOhms = Double.isNaN(lastMeasuredRDcMilliOhms)
                                    ? rMohm
                                    : (lastMeasuredRDcMilliOhms * 0.75 + rMohm * 0.25);
                            rDcSampleCount++;
                        }
                    }
                }
                break;
            }
            case 0x7E3: {
                int s1 = (d[0] & 0xFF) | ((d[1] & 0xFF) << 8);
                int s2 = (d[2] & 0xFF) | ((d[3] & 0xFF) << 8);
                int s3 = (d[4] & 0xFF) | ((d[5] & 0xFF) << 8);
                values.put("AFE_Fault_Status1", (double) s1);
                values.put("AFE_Fault_Status2", (double) s2);
                values.put("AFE_Fault_Status3", (double) s3);
                valueAt.put("AFE_Fault_Status1", now);
                break;
            }
            case 0x7E6: {
                int mask = (d[0] & 0xFF) | ((d[1] & 0xFF) << 8);
                long cnt = (d[3] & 0xFFL) | ((d[4] & 0xFFL) << 8)
                        | ((d[5] & 0xFFL) << 16) | ((d[6] & 0xFFL) << 24);
                values.put("BMS_Reset_Cause_Mask", (double) mask);
                values.put("BMS_System_Reset_Counter", (double) cnt);
                valueAt.put("BMS_System_Reset_Counter", now);
                break;
            }
            case 0x7D6: {
                int mask = (d[0] & 0xFF) | ((d[1] & 0xFF) << 8);
                long cnt = (d[3] & 0xFFL) | ((d[4] & 0xFFL) << 8)
                        | ((d[5] & 0xFFL) << 16) | ((d[6] & 0xFFL) << 24);
                values.put("VCU_Reset_Cause_Mask", (double) mask);
                values.put("VCU_System_Reset_Counter", (double) cnt);
                values.put("VCU_Memory_Leakage_Raw", (double) (d[7] & 0xFF));
                valueAt.put("VCU_System_Reset_Counter", now);
                break;
            }
            case 0x7D7: {
                boolean any = false;
                for (int i = 0; i < 8; i++) {
                    if (d[i] != 0) {
                        any = true;
                        break;
                    }
                }
                values.put("VCU_Stack_Overflow_Present", any ? 1.0 : 0.0);
                valueAt.put("VCU_Stack_Overflow_Present", now);
                break;
            }
            case 0x786:
                recordDiagnosticRequest("VCU", d, now);
                break;
            case 0x78E:
                recordDiagnosticRequest("BMS", d, now);
                break;
            case 0x7A6:
                recordDiagnosticRequest("MCU", d, now);
                break;
        }
    }

    private void recordDiagnosticRequest(String ecu, byte[] d, long now) {
        int frameType = (d[0] & 0xF0) >>> 4;
        int sid = -1;
        if (frameType == 0 && (d[0] & 0x0F) >= 1) {
            sid = d[1] & 0xFF;
        } else if (frameType == 1) {
            sid = d[2] & 0xFF;
        }
        if (sid < 0) return;
        String key = ecu + "_Diagnostic_Request_SID";
        values.put(key, (double) sid);
        valueAt.put(key, now);
    }

    private static String formatDotted3(byte[] d, int off) {
        if (d == null || d.length < off + 3) return "";
        int a = d[off] & 0xFF;
        int b = d[off + 1] & 0xFF;
        int c = d[off + 2] & 0xFF;
        if (a == 0 && b == 0 && c == 0) return "";
        return String.format(Locale.US, "%d.%02d.%02d", a, b, c);
    }

    private static String formatVersionWithSuffix(byte[] d, int off, int suffixIdx) {
        String base = formatDotted3(d, off);
        if (base.isEmpty()) return "";
        if (d.length > suffixIdx) {
            int s = d[suffixIdx] & 0xFF;
            if (s >= 32 && s < 127) {
                return base + Character.toUpperCase((char) s);
            }
        }
        return base;
    }

    private static String formatDotted4(byte[] d, int off) {
        if (d == null || d.length < off + 4) return "";
        int a = d[off] & 0xFF;
        int b = d[off + 1] & 0xFF;
        int c = d[off + 2] & 0xFF;
        int e = d[off + 3] & 0xFF;
        if (a == 0 && b == 0 && c == 0 && e == 0) return "";
        return String.format(Locale.US, "%d.%02d.%02d.%02d", a, b, c, e);
    }

    private void decodeUdsPayload(int canId, byte[] payload, long now) {
        int sid = payload[0] & 0xFF;
        int offset = 1;

        // Positive Response to 0x10 (DiagnosticSessionControl) -> SID 0x50
        if (sid == 0x50) {
            values.put("UDS_Session_Active", 1.0);
            valueAt.put("UDS_Session_Active", now);
            return;
        }

        // Positive Response to 0x3E (TesterPresent) -> SID 0x7E
        if (sid == 0x7E) {
            values.put("UDS_Tester_Present_Ack", 1.0);
            valueAt.put("UDS_Tester_Present_Ack", now);
            return;
        }

        // Positive Response to 0x22 (ReadDataByIdentifier) -> SID 0x62
        if (sid == 0x62 && payload.length >= offset + 2) {
            int did = ((payload[offset] & 0xFF) << 8) | (payload[offset + 1] & 0xFF);
            int dataStart = offset + 2;

            if (canId == 0x7B1) { // BMS Responses
                switch (did) {
                    case 0xE100: // Battery Information 1
                        if (payload.length >= dataStart + 4) {
                            int minMv = (payload[dataStart] & 0xFF) | ((payload[dataStart + 1] & 0xFF) << 8);
                            int maxMv = (payload[dataStart + 2] & 0xFF) | ((payload[dataStart + 3] & 0xFF) << 8);
                            if (minMv > 2000 && minMv < 4600) {
                                values.put("BMS0_Cell_Min_Voltage", minMv / 1000.0);
                                values.put("Cell_Voltage_Min", minMv / 1000.0);
                                valueAt.put("BMS0_Cell_Min_Voltage", now);
                            }
                            if (maxMv > 2000 && maxMv < 4600) {
                                values.put("BMS0_Cell_Max_Voltage", maxMv / 1000.0);
                                values.put("Cell_Voltage_Max", maxMv / 1000.0);
                                valueAt.put("BMS0_Cell_Max_Voltage", now);
                            }
                            if (maxMv >= minMv) {
                                double deltaMv = maxMv - minMv;
                                values.put("Delta_Voltage_00", deltaMv / 1000.0);
                                values.put("Cell_Voltage_Deviation", deltaMv / 1000.0);
                                valueAt.put("Delta_Voltage_00", now);
                            }
                        }
                        break;

                    case 0xE103: // Battery Status (SOC and SOH)
                        if (payload.length >= dataStart + 4) {
                            int rawSoc = (payload[dataStart] & 0xFF) | ((payload[dataStart + 1] & 0xFF) << 8);
                            int rawSoh = (payload[dataStart + 2] & 0xFF) | ((payload[dataStart + 3] & 0xFF) << 8);
                            double socVal = rawSoc * 0.01;
                            double sohVal = rawSoh * 0.01;
                            if (socVal >= 0.0 && socVal <= 100.0) {
                                values.put("State_Of_Charge", socVal);
                                values.put("Display_SoC", socVal);
                                valueAt.put("Display_SoC", now);
                            }
                            if (sohVal > 0.0 && sohVal <= 100.0) {
                                values.put("Pack_SoH", sohVal);
                                values.put("SOH_Disp", sohVal);
                                valueAt.put("Pack_SoH", now);
                            }
                        }
                        break;

                    case 0xE10C: // PDU Balancing Temp & Status (10-byte schema on 65.08.27 vs short on 65.05.101)
                        if (payload.length >= dataStart + 10) {
                            int balTempRaw = (payload[dataStart + 6] & 0xFF) | ((payload[dataStart + 7] & 0xFF) << 8);
                            int balMask = (payload[dataStart + 8] & 0xFF) | ((payload[dataStart + 9] & 0xFF) << 8);
                            double bt = balTempRaw > 200 ? (balTempRaw * 0.1 - 40.0) : balTempRaw;
                            values.put("BMS_E10C_BalTemp", bt);
                            values.put("BMS_E10C_BalMask", (double) balMask);
                            balCalLoaded = true;
                        } else if (payload.length >= dataStart + 2) {
                            int balMask = (payload[dataStart] & 0xFF) | ((payload[dataStart + 1] & 0xFF) << 8);
                            values.put("BMS_E10C_BalMask", (double) balMask);
                            balCalLoaded = true;
                        }
                        break;

                    case 0xE417: // SLC_MV_DEVVTG_CELLBLNG (Start Delta mV)
                    case 0xE427: // SLC_MV_VGDEV_STPCELLBAL (Stop Delta mV)
                    case 0xE418: // SLC_SEC_DEBTIME_STRTSTPCELLBLNG (Debounce s)
                    case 0xE425: // SLC_MV_MINVG_STRTCELLBAL (Min Voltage Floor mV)
                    case 0xE424: // SLC_MV_THVG_STRTBALCELL (Max Voltage Ceiling mV)
                    case 0xE4C4: // THDVTG_CCEND (mV)
                    case 0xE4C5: // CHRGEND_CELL (mV)
                        if (payload.length >= dataStart + 2) {
                            int valU16 = (payload[dataStart] & 0xFF) | ((payload[dataStart + 1] & 0xFF) << 8);
                            values.put(String.format(Locale.US, "UDS_BMS_%04X", did), (double) valU16);
                            balCalLoaded = true;
                        } else if (payload.length >= dataStart + 1) {
                            int valU8 = payload[dataStart] & 0xFF;
                            values.put(String.format(Locale.US, "UDS_BMS_%04X", did), (double) valU8);
                            balCalLoaded = true;
                        }
                        break;

                    case 0xE42E: // BALANCESTART_TEMP (offset -50 C)
                    case 0xE430: // BALANCESTOP_TEMP (offset -50 C)
                        if (payload.length >= dataStart + 1) {
                            int rawT = payload[dataStart] & 0xFF;
                            values.put(String.format(Locale.US, "UDS_BMS_%04X", did), (double) (rawT - 50));
                            balCalLoaded = true;
                        }
                        break;

                    case 0xE4C6: // SLC_PCT_SOC_RESTRTCHG
                        if (payload.length >= dataStart + 4) {
                            int bits = (payload[dataStart] & 0xFF)
                                    | ((payload[dataStart + 1] & 0xFF) << 8)
                                    | ((payload[dataStart + 2] & 0xFF) << 16)
                                    | ((payload[dataStart + 3] & 0xFF) << 24);
                            float f = Float.intBitsToFloat(bits);
                            if (!Float.isNaN(f) && f >= 0f && f <= 100f) {
                                values.put("UDS_BMS_E4C6", (double) f);
                                balCalLoaded = true;
                            }
                        } else if (payload.length >= dataStart + 1) {
                            values.put("UDS_BMS_E4C6", (double) (payload[dataStart] & 0xFF));
                            balCalLoaded = true;
                        }
                        break;

                    case 0xE301: // Bus Voltage After Contactor
                        if (payload.length >= dataStart + 2) {
                            int rawV = (payload[dataStart] & 0xFF) | ((payload[dataStart + 1] & 0xFF) << 8);
                            double v = rawV * 0.01;
                            if (v > 20.0 && v < 70.0) {
                                values.put("Bus_Voltage_00", v);
                                values.put("Bus_Voltage_After_Contactor", v);
                                valueAt.put("Bus_Voltage_00", now);
                            }
                        }
                        break;
                }
            }
        }
    }

    /** Newest first. Formatted on-demand from raw ring buffer to eliminate hot path allocations. */
    public synchronized List<Entry> log() {
        List<Entry> out = new ArrayList<>(logCount);
        for (int i = 0; i < logCount; i++) {
            int idx = (logHead - 1 - i + LOG_MAX) % LOG_MAX;
            RawLogEntry r = logRing[idx];
            out.add(new Entry(r.at, r.id, r.name, Can.Frame.formatHex(r.data, r.dlc)));
        }
        return out;
    }

    /** Faults that have ever been seen. The table is not cleared by a 0. */
    public synchronized List<Faults.Fault> latchedFaults() {
        return new ArrayList<>(latched.values());
    }

    /** Fault history with first-seen, last-seen, and cleared timestamps, newest first. */
    public synchronized List<FaultRecord> faultHistory() {
        List<FaultRecord> out = new ArrayList<>(faultHistory.size());
        for (HistoryEntry e : faultHistory.values()) {
            out.add(e.toRecord());
        }
        out.sort((a, b) -> {
            int cmp = Long.compare(b.lastSeenAt, a.lastSeenAt);
            return cmp != 0 ? cmp : Long.compare(b.firstSeenAt, a.firstSeenAt);
        });
        return out;
    }

    public synchronized long faultHistoryRevision() {
        return faultHistoryRevision;
    }

    /** Serializes persisted fault history (id, title, component, severity, source, timestamps). */
    public synchronized String exportFaultHistoryJson() {
        List<FaultRecord> records = faultHistory();
        StringBuilder sb = new StringBuilder(records.size() * 140 + 4);
        sb.append('[');
        for (int i = 0; i < records.size(); i++) {
            if (i > 0) sb.append(',');
            FaultRecord r = records.get(i);
            Faults.Fault f = r.fault;
            sb.append("{\"id\":");
            appendJsonString(sb, f != null ? f.id : "");
            sb.append(",\"title\":");
            appendJsonString(sb, f != null ? f.title : "");
            sb.append(",\"component\":");
            appendJsonString(sb, f != null ? f.component : "OTHER");
            sb.append(",\"severity\":");
            appendJsonString(sb, f != null ? f.severity : Faults.INFO);
            sb.append(",\"source\":");
            appendJsonString(sb, f != null && f.source != null ? f.source : "");
            sb.append(",\"firstSeenAt\":").append(r.firstSeenAt);
            sb.append(",\"lastSeenAt\":").append(r.lastSeenAt);
            sb.append(",\"clearedAt\":").append(r.clearedAt);
            sb.append('}');
        }
        sb.append(']');
        return sb.toString();
    }

    /** Loads persisted fault history from disk; any open entry from a prior run is marked cleared. */
    public synchronized void importFaultHistoryJson(String json) {
        if (json == null || json.trim().isEmpty()) return;
        List<Object> rows;
        try {
            rows = Json.list(Json.parse(json));
        } catch (RuntimeException e) {
            java.util.logging.Logger.getLogger("Sola.Live")
                    .warning("Ignoring malformed persisted fault history: " + e.getMessage());
            return;
        }
        if (rows.isEmpty()) return;
        faultHistory.clear();
        latched.clear();
        for (Object item : rows) {
            if (faultHistory.size() >= MAX_FAULT_HISTORY) break;
            if (!(item instanceof Map)) continue;
            String id = Json.string(item, "id", "").trim();
            long firstSeenAt = (long) Json.number(item, "firstSeenAt", 0);
            if (id.isEmpty() || firstSeenAt <= 0L) continue;
            long lastSeenAt = (long) Json.number(item, "lastSeenAt", firstSeenAt);
            if (lastSeenAt < firstSeenAt) lastSeenAt = firstSeenAt;
            long clearedAt = (long) Json.number(item, "clearedAt", 0);
            if (clearedAt <= 0L) {
                clearedAt = lastSeenAt;
            }
            String title = Json.string(item, "title", id);
            String component = Json.string(item, "component", "OTHER");
            String severity = Json.string(item, "severity", Faults.INFO);
            String source = Json.string(item, "source", "");
            Faults.Fault catalogFault = faults.get(id);
            Faults.Fault resolved = catalogFault != null
                    ? new Faults.Fault(catalogFault.id, catalogFault.title, catalogFault.description,
                            catalogFault.severity, catalogFault.component, catalogFault.fixable,
                            catalogFault.postFixMessage, source, catalogFault.mappedCode)
                    : new Faults.Fault(id, title, "", severity, component, false, null, source, "");
            faultHistory.put(id, new HistoryEntry(resolved, firstSeenAt, lastSeenAt, clearedAt));
            latched.put(id, resolved);
        }
        faultHistoryRevision++;
        dirty = true;
    }

    /** Faults whose signal is 1 or more in latest state, suppressing expected high-SOC regen notices. */
    public synchronized List<Faults.Fault> activeFaults() {
        return filteredActiveFaults();
    }

    private List<Faults.Fault> filteredActiveFaults() {
        double soc = value("Pack_SOC_00");
        if (Double.isNaN(soc)) soc = value("Overall_Pack_SOC");
        if (Double.isNaN(soc)) soc = value("Pack_SOC");
        double lim = value("REGEN_SOC_UPPER_LIM");
        double effectiveLim = (!Double.isNaN(lim) && lim > 0.0 && lim <= 100.0) ? lim : 90.0;
        boolean suppressRegen = !Double.isNaN(soc) && soc >= effectiveLim;
        if (!suppressRegen) {
            return new ArrayList<>(activeFaultsMap.values());
        }
        List<Faults.Fault> out = new ArrayList<>(activeFaultsMap.size());
        for (Faults.Fault f : activeFaultsMap.values()) {
            if (isSocRegenLimitNotice(f)) continue;
            out.add(f);
        }
        return out;
    }

    private static boolean isSocRegenLimitNotice(Faults.Fault f) {
        if (f == null || f.id == null) return false;
        if ("can:411:10".equals(f.id) || "can:411:16".equals(f.id)) return true;
        String t = f.title == null ? "" : f.title.toLowerCase(Locale.ROOT);
        return t.contains("regen") && (t.contains("soc") || t.contains("inhibit"));
    }

    private void updateFault(Faults.Fault fault, boolean asserted, long now) {
        if (fault == null) return;
        if (asserted) {
            activeFaultsMap.put(fault.id, fault);
            recordFaultSeen(fault, now);
        } else {
            if (activeFaultsMap.remove(fault.id) != null) {
                recordFaultCleared(fault.id, now);
            }
        }
    }

    private void recordFaultSeen(Faults.Fault fault, long now) {
        latched.put(fault.id, fault);
        HistoryEntry entry = faultHistory.get(fault.id);
        if (entry == null) {
            evictHistoryIfFull();
            faultHistory.put(fault.id, new HistoryEntry(fault, now, now, 0L));
            faultHistoryRevision++;
            return;
        }
        entry.fault = fault;
        if (entry.firstSeenAt <= 0L) entry.firstSeenAt = now;
        if (now > entry.lastSeenAt) entry.lastSeenAt = now;
        if (entry.clearedAt > 0L) {
            entry.clearedAt = 0L;
            faultHistoryRevision++;
        }
    }

    private void recordFaultCleared(String faultId, long now) {
        HistoryEntry entry = faultHistory.get(faultId);
        if (entry != null && entry.clearedAt == 0L) {
            if (now > entry.lastSeenAt) entry.lastSeenAt = now;
            entry.clearedAt = now;
            faultHistoryRevision++;
        }
    }

    private void closeOpenHistoryOnReset(long fallbackNow) {
        boolean changed = false;
        for (HistoryEntry entry : faultHistory.values()) {
            if (entry.clearedAt == 0L) {
                entry.clearedAt = entry.lastSeenAt > 0L ? entry.lastSeenAt : fallbackNow;
                changed = true;
            }
        }
        if (changed) faultHistoryRevision++;
    }

    private void evictHistoryIfFull() {
        while (faultHistory.size() >= MAX_FAULT_HISTORY) {
            String victimId = null;
            HistoryEntry victim = null;
            for (Map.Entry<String, HistoryEntry> e : faultHistory.entrySet()) {
                HistoryEntry candidate = e.getValue();
                if (victim == null) {
                    victimId = e.getKey();
                    victim = candidate;
                    continue;
                }
                boolean victimCleared = victim.clearedAt > 0L;
                boolean candCleared = candidate.clearedAt > 0L;
                if (candCleared != victimCleared) {
                    if (candCleared) {
                        victimId = e.getKey();
                        victim = candidate;
                    }
                } else if (candidate.lastSeenAt < victim.lastSeenAt) {
                    victimId = e.getKey();
                    victim = candidate;
                }
            }
            if (victimId == null) break;
            faultHistory.remove(victimId);
            latched.remove(victimId);
        }
    }

    private static void appendJsonString(StringBuilder sb, String text) {
        sb.append('"');
        if (text != null) {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                switch (c) {
                    case '"': sb.append("\\\""); break;
                    case '\\': sb.append("\\\\"); break;
                    case '\n': sb.append("\\n"); break;
                    case '\r': sb.append("\\r"); break;
                    case '\t': sb.append("\\t"); break;
                    default:
                        if (c < 0x20) sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                        else sb.append(c);
                        break;
                }
            }
        }
        sb.append('"');
    }

    public synchronized int freshFaultFrameCount(long now, long maxAgeMs) {
        int count = 0;
        for (long observedAt : faultFrameAt.values()) {
            if (now - observedAt <= maxAgeMs) count++;
        }
        return count;
    }

    public int faultFrameCount() {
        return faultMap.frameCount();
    }

    public Snapshot snapshot() {
        if (!dirty) {
            return publishedSnapshot;
        }
        synchronized (this) {
            if (!dirty) {
                return publishedSnapshot;
            }
            Snapshot s = buildSnapshot();
            publishedSnapshot = s;
            dirty = false;
            return s;
        }
    }

    private Snapshot buildSnapshot() {
        Snapshot s = new Snapshot();
        s.frames = frames;
        s.pps = pps;
        s.messagesSeen = uniqueMessagesSeen;
        s.signalsSeen = values.size();
        s.firstFrameMs = firstFrameMs;
        s.lastFrameMs = lastFrameMs;
        s.vehicleAt = vehicleAt;

        // High-precision BMS State of Charge (0.01% precision from Pack_SOC_00 / Overall_SOC)
        double preciseSoc = value("Pack_SOC_00");
        if (Double.isNaN(preciseSoc) || preciseSoc <= 0.0) {
            preciseSoc = value("Overall_SOC");
        }
        if (!Double.isNaN(preciseSoc) && preciseSoc > 0.0) {
            s.soc = preciseSoc;
        } else {
            s.soc = value("Display_SoC");
            if (Double.isNaN(s.soc)) {
                s.soc = value("State_Of_Charge");
            }
        }
        s.displaySoc = value("Display_SoC");
        if (Double.isNaN(s.displaySoc)) {
            s.displaySoc = s.soc;
        }

        // On MoveOS / Gen 1, SOH_Disp is often 0 or not populated, while Pack_SoH (0x150)
        // carries the real BMS state of health. Prefer Pack_SoH if valid (> 0).
        double packSoh = value("Pack_SoH");
        if (!Double.isNaN(packSoh) && packSoh > 0) {
            s.soh = packSoh;
            s.sohAt = valueAtMs("Pack_SoH");
        } else {
            s.soh = value("SOH_Disp");
            s.sohAt = valueAtMs("SOH_Disp");
            if ((Double.isNaN(s.soh) || s.soh <= 0) && !Double.isNaN(packSoh)) {
                s.soh = packSoh;
                s.sohAt = valueAtMs("Pack_SoH");
            }
        }
        s.speedKph = value("Vehicle_speed_in_kmph");
        s.rangeKm = value("Vehicle_Range");
        s.rangeEcoKm = value("Vehicle_Range_Limp");
        s.rangeNormalKm = value("Vehicle_Range_Normal");
        s.rangeSportKm = value("Vehicle_Range_Sport");
        s.rangeHyperKm = value("Vehicle_Range_Hyper");
        // 0x143 Odometer is whole kilometres. Prefer the 0x356 metre counter so
        // short ride reports do not round a 4.9 km trip to 5 km.
        double odoMtrs = value("Odometer_Value_in_mtrs");
        double odoVal = !Double.isNaN(odoMtrs) ? odoMtrs / 1000.0 : value("Odometer");
        s.odoKm = odoVal;
        s.packV = value("Bus_Voltage_00");
        if (Double.isNaN(s.packV)) {
            s.packV = value("Bus_Voltage_After_Contactor");
        }
        // Battery current: Battery_Current_00 (0x140) or Overall_Battery_Current (0x120)
        // captures real pack charge/discharge. MCU_DC_Current only measures motor draw.
        double battA = value("Battery_Current_00");
        if (Double.isNaN(battA)) {
            battA = value("Overall_Battery_Current");
        }
        if (Double.isNaN(battA)) {
            battA = value("MCU_DC_Current");
        }
        s.packA = battA;
        s.mcuV = value("MCU_Voltage");
        // Unify 14S cell min/max/delta from live individual cells (0x1A5..0x1AA) first so
        // Overview, BatteryTab, and DiagnosticsTab always display identical cell spread.
        double liveCellMin = Double.MAX_VALUE;
        double liveCellMax = Double.MIN_VALUE;
        int validCells = 0;
        for (int i = 0; i < 14; i++) {
            double cv = value(CELL_VOLTAGE_NAMES[i]);
            s.cells[i] = cv;
            s.cellAt[i] = valueAtMs(CELL_VOLTAGE_NAMES[i]);
            if (!Double.isNaN(cv) && cv > 1.5 && cv < 5.0) {
                if (cv < liveCellMin) liveCellMin = cv;
                if (cv > liveCellMax) liveCellMax = cv;
                validCells++;
            }
            double b = value(BALANCING_STATUS_NAMES[i]);
            s.balancing[i] = !Double.isNaN(b) && b >= 1.0;
            s.balancingAt[i] = valueAtMs(BALANCING_STATUS_NAMES[i]);
        }
        s.reportedCellSpreadV = value("Delta_Voltage_00");
        s.reportedCellSpreadAt = valueAtMs("Delta_Voltage_00");
        if (Double.isNaN(s.reportedCellSpreadV)) {
            s.reportedCellSpreadV = value("Cell_Voltage_Deviation");
            s.reportedCellSpreadAt = valueAtMs("Cell_Voltage_Deviation");
        }
        if (validCells >= 2) {
            s.cellMinV = liveCellMin;
            s.cellMaxV = liveCellMax;
            s.imbalanceV = liveCellMax - liveCellMin;
        } else {
            s.cellMinV = value("BMS0_Cell_Min_Voltage");
            if (Double.isNaN(s.cellMinV)) {
                s.cellMinV = value("Cell_Voltage_Min");
            }
            s.cellMaxV = value("BMS0_Cell_Max_Voltage");
            if (Double.isNaN(s.cellMaxV)) {
                s.cellMaxV = value("Cell_Voltage_Max");
            }
            if (!Double.isNaN(s.cellMaxV) && !Double.isNaN(s.cellMinV)) {
                s.imbalanceV = s.cellMaxV - s.cellMinV;
            } else {
                s.imbalanceV = value("Delta_Voltage_00");
                if (Double.isNaN(s.imbalanceV)) {
                    s.imbalanceV = value("Cell_Voltage_Deviation");
                }
            }
        }
        s.packC = value("Effective_Battery_Temperature_00");
        if (Double.isNaN(s.packC)) {
            s.packC = value("Battery_Pack_Temperature");
        }
        s.mcuC = value("MCU_Temperatute");
        s.motorC = value("Motor_Temprature");
        s.rpm = value("Motor_RPM");
        s.throttleV = value("Throttle_Value1");
        s.chargeRate = value("Charging_Rate");
        s.cycles = value("Cycle_Number");

        double balResTemp = value("BMS00_Cell_Balancing_Temperature");
        if (Double.isNaN(balResTemp)) {
            balResTemp = value("Balancing_Temperature");
        }
        s.balancingTemp = balResTemp;
        s.frontBrake = oneIsTrue("Front_Brake_Press");
        s.rearBrake = oneIsTrue("Rear_Brake_Press");
        s.brakeRegen = value("Brake_Regen_Percentage");
        s.totalChargeTime = value("Total_Charge_Time");
        s.sessionKwh = value("Total_Kwhr_Charged_in_the_Mode");
        // 0x6D8 Factored_Charge_Amphr is scaled x1000 in BMS firmware (x10 * x100) while DBC uses 0.01;
        // divide by 10 to recover true Ah (confirmed against 0x120/0x140 integrals and 0x6DE Ah).
        double rawFactAh = value("Factored_Charge_Amphr");
        s.sessionAh = Double.isNaN(rawFactAh) ? Double.NaN : rawFactAh / 10.0;
        s.timeToCharge80 = value("Time_to_chargeSC_80");
        s.timeToCharge100 = value("Time_to_Full_chargeSC_00");
        s.motorTorque = value("Motor_Torque");
        s.motorCurrent = value("Motor_Current");
        s.motorFreq = value("Motor_Frequency");

        // Energy & usable capacity
        s.availableCapacityPct = value("Available_Capacity_00");
        double totalEn = value("Total_Available_Energy");
        s.totalEnergyKwh = Double.isNaN(totalEn) ? Double.NaN : (totalEn > 100 ? totalEn / 1000.0 : totalEn);
        s.instantEnergyKwh = value("Instantaneous_Available_Energy");
        s.cycleKwh = value("Kwhr_Accumulated_Current_Cycle");
        s.tripDistanceKm = value("Distance_covered_for_current_trip");

        // Aux & DC-DC (12V)
        s.dcdcVoltage = value("DCDC_Output_Voltage");
        s.auxBatteryCharging = flag("Charging_status_of_AUX_battery");
        s.auxIdleDrainAh = value("Total_Ah_Lost_in_charging_Aux_battery_in_Idle");

        // BMS Safe Operating Envelope & Current Limits
        double disCurrent = value("Overall_Discharge_current_limit");
        if (Double.isNaN(disCurrent)) disCurrent = value("Discharge_current_limit_00");
        s.maxDischargeCurrent = disCurrent;

        double chgCurrent = value("Overall_Charge_current_limit");
        if (Double.isNaN(chgCurrent)) chgCurrent = value("Charge_current_limit_00");
        s.maxChargeCurrent = chgCurrent;

        double disPwr = value("Overall_Discharge_Power_Limit");
        if (Double.isNaN(disPwr)) disPwr = value("Discharge_Power_Limit_00");
        s.maxDischargePower = disPwr / 1000.0;

        double regPwr = value("Overall_Regen_Power_Limit");
        if (Double.isNaN(regPwr)) regPwr = value("Regen_Power_Limit_00");
        s.maxRegenPower = regPwr / 1000.0;

        double chgVoltLim = value("Overall_Charge_Voltage_limit");
        if (Double.isNaN(chgVoltLim)) chgVoltLim = value("Charge_Voltage_limit_00");
        s.chargeVoltageLimit = chgVoltLim;

        s.contactorState = state("Contactor_state_00");

        // Motion, IMU & Incline
        s.acceleration = value("Vehicle_Acceleration");
        s.inclinationDeg = value("Vehicle_Resultant_Inclination");
        s.gradientX = value("Gradient_Information_X_axis");
        s.gradientY = value("Gradient_Information_Y_axis");
        s.gradientZ = value("Gradient_Information_Z_axis");
        s.ambientLight = value("Ambient_Light_Sensor_Value");
        s.gyroTheta = value("Gyro_X_Theta");
        s.magnetometerZ = value("Magnetometer_Zaxis");

        // Safety, Theft & Interlocks
        s.hillHoldResponse = state("Hill_Hold_Response");
        s.regenStatus = state("Regen_Status");
        s.leftBrakeCutoff = flag("Motor_Cutoff_Staus_of_Left_Brake");
        s.rightBrakeCutoff = flag("Motor_Cutoff_Staus_of_Right_Brake");

        // Dual Throttle & Motor Stator Resolver
        s.throttle2V = value("Throttle_Value2");
        s.idleThrottleCount = value("IDLE_Throttle_Count");
        s.driveStartThrottleCount = value("Drive_Start_Throttle_Count");
        s.positionCounter = value("Position_Counter");
        s.rotorAngle = value("Rotor_Angle");

        // Fast Charging & Hypercharger
        s.timeToChargeFC80 = value("Time_to_chargeFC_80");
        s.timeToChargeFC100 = value("Time_to_chargeFC_100");
        s.chargerAvailVolt = value("Charging_Voltage_Available_range");
        s.chargerAvailCurrent = value("Charging_Current_Available_range");

        // Slow Charger Identity (0x00B), Connection (0x62D) & Status/Faults (0x213)
        s.chargerWakeupReq = state("Battery_Wakeup_Request");
        double scSer = value("Serial_Number");
        s.chargerSerial = Double.isNaN(scSer) ? -1L : (long) scSer;
        s.chargerFw = state("Firmware_version");
        s.chargerHw = state("Hardware_version");
        s.chargerMfg = state("Manufacturer_Code");
        s.chargerBl = state("Bootloader_version");
        s.chargerConnectedState = state("Charger_Connected");
        s.chargerPluggedInFlag = flag("Charger_Plugged_In");
        s.scMode = state("Charger_Mode");
        s.scFaultInfo = state("Slow_Charger_Fault_Information");
        if (lastSeenMs(0x213) > 0) {
            int bits = 0;
            String[] scFaultNames = {
                    "Charger_output_Short_circuit_error",
                    "Charger_under_temperature_error",
                    "Charger_over_temperature_error",
                    "Low_AC_voltage_error",
                    "Rectifier_hardware_error",
                    "Authentication_Error",
                    "Battery_Parameter_Time_out_error",
                    "Data_Corruption_error",
                    "Charge_control_message_timeout_error"
            };
            for (int i = 0; i < scFaultNames.length; i++) {
                if (flag(scFaultNames[i]) == 1) bits |= (1 << i);
            }
            s.scFaultBits = bits;
        }

        // Hypercharger Parameters & Status (0x508, 0x509, 0x510, 0x439, 0x441)
        s.hasFc508 = lastSeenMs(0x508) > 0;
        if (s.hasFc508) {
            s.fcSysError = flag("Charging_system_error");
            s.fcMalfunction = flag("EV_supply_equipment_malfunction");
            s.fcIncompatible = flag("EV_incompatibility");
            s.fcStopCtrl = flag("EV_supply_equipment_stop_control");
            s.fcEvseStatus = flag("EV_supply_equipment_status");
            s.fcEvseReady = flag("EV_supply_equipment_ready");
            s.fcWaiting = flag("Waiting_state_before_charging_start");
            s.fcEstop = state("EVSE_Emergency_Stop");
            s.fcRatedV = value("rated_DC_output_voltage");
            s.fcAvailA = value("Available_DC_output_current");
            s.fcConfirmedLimitV = value("Confirmed_DC_output_voltage_limit");
        }
        s.hasFc509 = lastSeenMs(0x509) > 0;
        if (s.hasFc509) {
            s.fcProtocolNum = state("Control_protocol_number");
            s.fcAvailPowerW = value("Available_DC_output_power");
            s.fcOutputV = value("Output_voltage");
            s.fcOutputA = value("DC_output_current");
            s.fcRemTimeMin = value("Remaining_charging_time");
        }
        s.fcVoltageCtrlOpt = flag("Voltage_control_option");
        s.fcDueStatus = state("Due_Status");
        s.fcVehConnectivity = flag("Veh_Connectivity");
        s.fcPaymentState = state("Charger_Payment");

        // Charger Hardware Sense (0x6A0, 0x6C1, 0x6C2, 0x6BE, 0x6BF)
        s.fcSense12v = value("Sig_12V_FC_SENSE");
        s.cpwSense12v = value("Sig_12V_CPW_Sense");
        s.cpwVoltageSense = value("CPW_voltage_sense");
        s.fcContactorSense = value("Current_sense_of_FC_Contactors_supply");
        s.fcCanTrxStandby = flag("FC_CAN_TRX_Standby_command");
        s.fcContactorPosCmd = flag("FC_contactor_Positive_supply_command");
        s.fcContactorNegCmd = flag("FC_contactor_Negative_supply_command");
        s.cpwCtrlCmd = flag("Control_Pilot_Wire_CPW");
        s.auxChgPin = flag("AUX_BATTERY_CHARGING_STATUS");
        s.plugSensePin = flag("CHARGER_PLUG_SENSE_STATUS");

        // Lifetime Balancing Analytics
        s.lifetimeBalancingCount = value("Number_of_times_balancing_started_due_to_Deviation");
        s.lifetimeBalancingDurationMin = value("Total_Balancing_Duration");
        s.lifetimeBalancingAhLost = value("Total_Amphr_Lost_during_Balancing");
        s.maxCellDevDischarge = value("Max_Cell_Deviation_Observed_during_Discharge");
        s.maxCellDevCharge = value("Max_Cell_Deviation_Observed_during_Charge");

        // ECU Hardware & Firmware Registry (prefer real byte-decoded dotted CAN frames over scalar floats)
        s.mbmsFw = nonEmpty(ecuVersions.get("BMS_FW"), formatVersion(value("MBMS_Firmware_Version")));
        s.bmsSecondaryFw = nonEmpty(ecuVersions.get("BMS_FW_2"), "");
        s.mbmsBl = nonEmpty(ecuVersions.get("BMS_BL"), formatVersion(value("BMS00_Bootloader_version")));
        s.mcuHw = nonEmpty(ecuVersions.get("MCU_HW"), formatVersion(value("MCU_HW_Version")));
        s.mcuFw = nonEmpty(ecuVersions.get("MCU_FW"), formatVersion(value("MCU_Firmware_Version")));
        s.vcuFw = nonEmpty(ecuVersions.get("VCU_FW"), formatVersion(value("VCU_Firmware_Version")));
        s.vcuBl = nonEmpty(ecuVersions.get("VCU_BL"), formatVersion(value("VCU_Bootloader_version")));
        s.huFw = nonEmpty(ecuVersions.get("HU_FW"), formatVersion(value("HU_Firmware_Version")));
        s.huBl = nonEmpty(ecuVersions.get("HU_BL"), formatVersion(value("HU_Bootloader_version")));
        s.bleFw = nonEmpty(ecuVersions.get("BLE_FW"), "");
        s.ec200Fw = nonEmpty(ecuVersions.get("EC200_FW"), "");
        s.vehicleSw = nonEmpty(ecuVersions.get("VEHICLE_SW"), "");
        s.displaySw = formatVersion(value("Display_Sw_Version"));
        s.tcuSw = formatVersion(value("TCU_SW_version"));
        s.wifiBtSw = formatVersion(value("WIFI_BT_SW_version"));
        s.esclStatus = state("ESCL_Status");

        // Charger Mode & UDS Balancing Calibration (prefer 0x130 Charging_Mode_00, fallback to 0x120)
        int cm = state("Charging_Mode_00");
        s.chargerModeReq = cm >= 0 ? cm : state("Charger_Mode_Request");
        s.balCalLoaded = balCalLoaded;
        s.balStartDeltaMv = intOrMinus1(value("UDS_BMS_E417"));
        s.balStopDeltaMv = intOrMinus1(value("UDS_BMS_E427"));
        s.balDebounceSec = intOrMinus1(value("UDS_BMS_E418"));
        s.balMinCellMv = intOrMinus1(value("UDS_BMS_E425"));
        s.balMaxCellMv = intOrMinus1(value("UDS_BMS_E424"));
        double btStart = value("UDS_BMS_E42E");
        s.balStartTempC = Double.isNaN(btStart) ? Integer.MIN_VALUE : (int) Math.round(btStart);
        double btStop = value("UDS_BMS_E430");
        s.balStopTempC = Double.isNaN(btStop) ? Integer.MIN_VALUE : (int) Math.round(btStop);
        s.balCcEndMv = intOrMinus1(value("UDS_BMS_E4C4"));
        s.balChgEndMv = intOrMinus1(value("UDS_BMS_E4C5"));
        s.balRestartSoc = value("UDS_BMS_E4C6");
        s.pduStatusE10CTempC = value("BMS_E10C_BalTemp");
        s.pduStatusE10CMask = intOrMinus1(value("BMS_E10C_BalMask"));

        // BMS 9-Rail PDU & Hardware Fault Status (0x6DA)
        s.hasPdu6DA = lastSeenMs(0x6DA) > 0;
        if (s.hasPdu6DA) {
            s.pdu12vEn = flag("Sig_12V_Enable");
            s.pdu9vDis = flag("Sig_9V_Supply_Disable");
            s.pdu5vEn = flag("Sig_5V_Peripheral_Enable");
            s.pduGateDriversEn = flag("Gate_Drivers_Enable");
            s.pduChgMosfetEn = flag("Charge_MOSFET_Enable");
            s.pduDisMosfetEn = flag("Discharge_MOSFET_Enable");
            s.pduPrechargeEn = flag("Pre_Charge_Enable");
            s.pduAfeReset = flag("AFE_Reset_Command");
            s.pduOverloadClr = flag("Overload_Clear");
            s.pduSbcLimp = flag("SBC_Limp_Input");
            s.pduAfeFault = flag("AFE_Fault_Input");
            s.pduChgOverCurrent = flag("Charge_Over_Current");
            s.pduDisOverCurrent = flag("Discharge_Over_current");
            s.pduNvmFail = flag("BMS_NVM_Failure_Status");
        }

        // Grade-3 Contact Lockout, 0x313 Dropout, BMS Reset/AFE Telemetry & Rdc
        s.lastCommand6D0 = lastCommand6D0;
        s.grade3ContactLatch = grade3ContactLatch;
        s.mcuZeroDropouts = mcuZeroDropouts;
        s.afeMinTemp = value("AFE_Min_Temp");
        s.afeMaxTemp = value("AFE_Max_Temp");
        s.afeFault1 = intOrMinus1(value("AFE_Fault_Status1"));
        s.afeFault2 = intOrMinus1(value("AFE_Fault_Status2"));
        s.afeFault3 = intOrMinus1(value("AFE_Fault_Status3"));
        double rstCnt = value("BMS_System_Reset_Counter");
        s.bmsResetCounter = Double.isNaN(rstCnt) ? -1L : (long) rstCnt;
        s.bmsResetFlags = formatResetFlags(intOrMinus1(value("BMS_Reset_Cause_Mask")));
        double vcuRstCnt = value("VCU_System_Reset_Counter");
        s.vcuResetCounter = Double.isNaN(vcuRstCnt) ? -1L : (long) vcuRstCnt;
        s.vcuResetFlags = formatResetFlags(intOrMinus1(value("VCU_Reset_Cause_Mask")));
        s.vcuMemoryLeakage = intOrMinus1(value("VCU_Memory_Leakage_Raw"));
        s.vcuStackOverflow = intOrMinus1(value("VCU_Stack_Overflow_Present"));

        s.vcuDiagnosticRequestAt = valueAtMs("VCU_Diagnostic_Request_SID");
        s.bmsDiagnosticRequestAt = valueAtMs("BMS_Diagnostic_Request_SID");
        s.mcuDiagnosticRequestAt = valueAtMs("MCU_Diagnostic_Request_SID");
        s.vcuDiagnosticRequestSid = intOrMinus1(value("VCU_Diagnostic_Request_SID"));
        s.bmsDiagnosticRequestSid = intOrMinus1(value("BMS_Diagnostic_Request_SID"));
        s.mcuDiagnosticRequestSid = intOrMinus1(value("MCU_Diagnostic_Request_SID"));

        s.rDcMilliOhms = lastMeasuredRDcMilliOhms;
        s.rDcRestingV = restingPackV;
        s.rDcSamples = rDcSampleCount;

        // Pack Thermal Map & PDU
        for (int i = 0; i < 4; i++) {
            s.packTemps[i] = value(BMS00_PACK_TEMP_NAMES[i]);
        }
        s.packTemps[4] = value("BMS00_Pack_Temperature_05");
        s.packTemps[5] = value("BMS00_Pack_Temperature_06");
        s.pduTemp1 = value("BMS00_PDU_Temperature_01");
        s.pduTemp2 = value("BMS00_PDU_Temperature_02");
        s.pduTemp = !Double.isNaN(s.pduTemp1) ? s.pduTemp1 : s.pduTemp2;
        if (!Double.isNaN(s.pduTemp1) && !Double.isNaN(s.pduTemp2)) {
            s.pduDeltaTemp = Math.abs(s.pduTemp1 - s.pduTemp2);
        } else {
            s.pduDeltaTemp = value("BMS00_PDU_Delta_Temperature");
        }
        s.packMeasuredV = value("BMS00_Battery_Pack_Voltage_Measured");
        s.busV = value("Bus_Voltage_00");

        // Chassis Rails & Current Senses
        s.pgood3v8 = flag("Sig_3_8V_DC_DC_PGOOD_STATUS");
        s.pgood5v0 = flag("Sig_5V_Dc_Dc_PGOOD_STATUS");
        s.pgoodLdo = flag("Sig__V3_LDO_PGOOD_STATUS");
        s.brakePadStatus = value("Brake_Pad_Status");
        s.demandChargeCurrent = value("Charge_Demand_Current");
        s.demandChargeVoltage = value("Charge_Demand_Voltage");

        // Newly merged Gen 3 / debug DBC signals (Dev 8.0.37)
        s.bmsHwVariant = state("BMS_Hardware_Variant");
        s.bmsDipSwitchVariant = state("BMS_DipSwitch_Variant");
        s.boostChargerType = state("BoostCharger_Type");
        s.frontBrakeAnalogV = value("Front_Brake_Analog_Voltage");
        s.rearBrakeAnalogV = value("Rear_Brake_Analog_Voltage");
        s.mcuIgnition12V = value("MCU_Ignition_12V");
        s.mcuSupply5V = value("Supply_5V");
        s.mcuSupply3v3 = value("Supply_3V3");
        s.mcuCanTxErrCount = value("CAN_Tx_Error_Counter");
        s.mcuCanFailCount = value("CAN_Failure_Counter");
        s.hardBrakingCount = value("Hard_Braking_Count");
        s.hardBrakingFlag = state("Hard_Braking_Flag");
        s.hillHoldCount = value("HH_Count");
        s.milWarningLamp = state("MIL_WL");
        s.accidentRecovered = state("Accident_Recovered");
        s.tamperPseudoWakeup = state("Tamper_Pseudo_wakeup");

        s.charging = flag("Charger_Status_Signal");
        s.plugged = pluggedIn();
        s.sideStandUp = zeroIsTrue("Side_Stand_Status");
        s.seatUnlocked = zeroIsTrue("Seat_Lock_Status");
        s.unlocked = vehicleUnlocked();
        s.fallState = state("Fall_Detection_State");
        s.towState = state("Tow_Theft_Detection");
        s.regenState = state("Regen_Availability");
        s.hillState = state("Hill_Hold_Availability");
        s.driveMode = driveMode();
        s.activeFaults = filteredActiveFaults();

        // Verified Gen 1 telemetry additions
        s.packMinC = value("Battery_Temperature_Min_00");
        s.packMaxC = value("Battery_Temperature_Max_00");
        s.displaySpeedKph = value("Display_Speedometer");
        s.vehicleModeL1 = state("Vehicle_Mode_Level_1");
        boolean hasLiveMcuTemp = (Double.isFinite(s.mcuC) && s.mcuC > 0.0)
                || (Double.isFinite(s.motorC) && s.motorC > 0.0);
        boolean zeroTempReported = (s.mcuC == 0.0 && s.motorC == 0.0);
        s.mcuDisconnected = !hasLiveMcuTemp
                && (s.vehicleModeL1 == 1 || s.vehicleModeL1 == 3 || s.unlocked == 0 || zeroTempReported);
        s.packOcvV = value("Battery_voltage_OCV_00");
        s.busVolt10ms = value("Bus_Voltage_00_10ms");
        s.socMinOcv = value("SOC_value_from_minimum_OCV");
        s.forcedRegenPct = value("Forced_Regen_Percentage");
        s.coastRegenPct = value("Coast_Regen_Percentage");
        s.regenSocUpperLim = value("REGEN_SOC_UPPER_LIM");
        s.regenInhibit10ms = flag("Battery_Inhibit_Regen_Fault_10ms");
        s.regenInhibitFlag = flag("Battery_Inhibit_Regen_Fault_00");

        s.cellType = state("Battery_Cell_Type");
        s.cellsSeries = state("Battery_cell_in_Series");
        s.cellsParallel = state("Battery_cell_in_Parallel");
        s.cfgOvervoltErrMv = value("SAF_MV_CHG_OVERVG_ERROR");
        s.cfgOvervoltHealMv = value("SAF_MV_CHG_OVERVG_HEAL");
        s.cfgUndervoltWarnMv = value("SAF_MV_UNDERVG_WARNG");
        s.cfgUndervoltErrMv = value("SAF_MV_UNDERVG_ERROR");
        s.cfgUndervoltResmMv = value("SAF_MV_UNDERVG_RESM");
        s.cfgChgEndCellMv = value("SLC_MV_THDVTG_CHRGEND_CELL");
        s.cfgBalStartMv = value("SLC_MV_MINVG_STRTCELLBAL");
        s.cfgMaxDsch12pA = value("ACC_i_MAXDSCHCURRLIM_12P");
        s.cfgMaxDsch16pA = value("ACC_i_MAXDSCHCURRLIM_16P");
        s.cfgThermalCutoffC = value("SAF_DEGC_OVERTEMP_CutOff");
        s.cfgPduCutoffC = value("BCD_DEGC_THSDTEMP_PDU_CUTOFF");
        s.cfgDrvOvertempWarnC = value("SAF_DEGC_OVERTEMP_DRVWARNG");
        s.cfgDrvOvertempErrC = value("SAF_DEGC_OVERTEMP_DRVERROR");
        s.cfgChgOvertempWarnC = value("SAF_DEGC_OVERTEMP_CHGWARNG");
        s.cfgChgOvertempErrC = value("SAF_DEGC_OVERTEMP_CHGERROR");

        s.factoredDischargeAh = value("Factored_Discharge_Amphr");
        s.sessionDischargeAh = value("Discharge_AmpHr_00");
        s.activeModeDurationMin = value("Total_Active_Duration_of_the_Mode");
        s.driveStops = value("Number_of_Stops_during_Drive");
        s.chargeStops = value("Number_of_Charge_Stops_during_charge");

        s.mcuWarnSetC = value("MCU_WARN_NORMAL_SET_TEMP");
        s.mcuWarnResetC = value("MCU_WARN_NORMAL_RESET_TEMP");
        s.mcuChillSetC = value("MCU_WARN_CHILL_SET_TEMP");
        s.mcuChillResetC = value("MCU_WARN_CHILL_RESET_TEMP");
        s.mcuParkSetC = value("MCU_ERR_PARK_SET_TEMP");
        s.motorWarnSetC = value("MOTOR_WARN_NORMAL_SET_TEMP");
        s.motorWarnResetC = value("MOTOR_WARN_NORMAL_RESET_TEMP");
        s.motorChillSetC = value("MOTOR_WARN_CHILL_SET_TEMP");
        s.motorChillResetC = value("MOTOR_WARN_CHILL_RESET_TEMP");
        s.motorParkSetC = value("MOTOR_ERR_PARK_SET_TEMP");
        s.regenTorquePct = value("Regen_torque_perc");
        s.pwmRotorAngle = value("Live_PWM_rotor_angle");
        s.syncMotorAngle = value("Synchronous_motor_angle");

        s.frontBrakeSwPwr = flag("Front_Brake_supply_Feedback_Input");
        s.rearBrakeSwPwr = flag("Rear_Brake_supply_feedback_Input");
        s.sideStandSwPwr = flag("Sidestand_Supply_feedback_Input");
        s.ssbSwPwr = flag("SSB_Switch_Supply_Feedback_Input");
        s.strLockCmd = state("StrLockUnlockCmd");
        s.driveModeLongPress = flag("Drive_Mode_long_press");
        s.driveModeShortPress = flag("Drive_Mode");
        s.cruiseTtl = flag("Cruise_Control_TTL");
        s.serviceTtl = flag("Service_Indicator_TTL");
        s.vehErrTtl = flag("Vehicle_Error_Indicator_TTL");
        s.chargeTtl = flag("Charge_TTL");
        s.lowBattTtl = flag("Low_Battery_Alert_TTL");
        s.ambientBrightnessPct = value("Ambient_Brightness_Level");

        s.imuAccelXMg = value("Accelerometer_Xaxis");
        s.imuAccelYMg = value("Accelerometer_Yaxis");
        s.imuAccelZMg = value("Accelerometer_Zaxis");
        s.imuGyroXDps = value("Gyroscope_Xaxis");
        s.imuGyroYDps = value("Gyroscope_Yaxis");
        s.imuGyroZDps = value("Gyroscope_Zaxis");
        s.magX = value("Magnetometer_Xaxis");
        s.magY = value("Magnetometer_Yaxis");

        s.curHeadUnitMa = value("Current_sense_of_Head_Unit_Supply");
        s.cmdHeadUnit = flag("Head_Unit_12V_Supply_Control_Command");
        s.curUsbMa = value("Current_sense_of_USB_supply");
        s.cmdUsb = flag("Charger_USB_12V_Supply_Control_Command");
        s.curHbcMa = value("Current_Sense_of_HBC_Supply");
        s.cmdHbc = flag("HBC_12V_supply_Control_command");
        s.curSideStandMa = value("Current_Sense_Side_Stand_Supply");
        s.cmdSideStand = flag("Side_Stand_switch_supply_control_command");
        s.curLowBeamMa = value("Current_sense_of_low_beam");
        s.cmdLowBeam = flag("Front_Light_Low_Beam_12V_Supply_Control_Command");
        s.curHighBeamMa = value("Current_sense_of_High_beam");
        s.cmdHighBeam = flag("Front_Light_High_Beam_12V_Supply_Control_Command");
        s.curDrlMa = value("Current_sense_of_front_DRL_supply");
        s.cmdDrl = flag("Front_DRL_12V_Supply_Control_Command");
        s.curPosLampMa = value("Current_Sense_of_Position_Lamp");
        s.cmdPosLamp = flag("Rear_Light_POS_12V_supply_control_command");
        s.curBrakeLampMa = value("Current_Sense_of_Brake_Lamp");
        s.cmdBrakeLamp = flag("Rear_Brake_Light_POS_12V_supply_control_command");
        s.curBootLightMa = value("Current_Sense_of_Boot_light");
        s.cmdBootLight = flag("Boot_Light_12V_supply_control_command");
        s.curIndicatorsMa = value("Current_Sense_of_12V_Indicators");
        int rInd = flag("Right_Indicators_12V_Supply_Control_Command");
        int lInd = flag("Left_Indicators_12V_Supply_Control_Command");
        s.cmdIndicators = (rInd == 1 || lInd == 1) ? 1 : (rInd == 0 && lInd == 0 ? 0 : -1);
        s.curHornMa = value("Current_sense_of_Horn_supply");
        s.cmdHorn = flag("Horn_12V_supply_control_command");
        s.curSirenMa = value("Current_sense_of_Siren_Supply");
        s.cmdSiren = flag("Alarm_12V_Supply_Control_Command");
        s.curSpeakerMa = value("Current_Sense_of_Speaker_Supply");
        s.cmdSpeaker = flag("Speaker_Supply_Enable");
        s.curEsclMa = value("Current_sense_of_ESCL_Supply");
        s.cmdEscl = flag("Steering_Lock_12V_Supply_Control_Command");

        s.huSupplyMv = value("Main_Input_Supply");
        s.huBoardTempC = value("Temperature_Sensor_Input");
        s.huLedTempC = value("LED_NTC_ve_Input");
        s.huPowerGood = flag("Power_Good");
        s.huAlsInterrupt = flag("Ambient_Light_Sensor_Interrupt");
        s.userBrightnessPct = value("Brightness_Level_required_by_User");
        s.touchState = state("Touch_State");
        s.vcuTempC = value("VCU_Temperature");
        s.somTempC = value("VCU_SOM_Temperature");

        s.hbcLeftFw = nonEmpty(ecuVersions.get("HBC_L"), "");
        s.hbcRightFw = nonEmpty(ecuVersions.get("HBC_R"), "");
        s.esclVersion = nonEmpty(ecuVersions.get("ESCL_VER"), "");
        s.vcuBlInfo = state("VCU_Bootloader_Info");
        s.huHwVersion = nonEmpty(ecuVersions.get("HU_HW"), "");
        s.displayHwVariant = state("Display_Hardware_Variant");
        s.bmsAswVersion = nonEmpty(ecuVersions.get("BMS_ASW"), "");
        s.bleMac = nonEmpty(ecuVersions.get("BLE_MAC"), "");
        s.linMngSts = state("lin_mng_sts");
        s.linRxBusy = flag("Rx_Busy");
        s.linBusBusy = flag("Bus_Busy");
        double epoch = value("SCOOTER_EPOCH_SEC");
        s.scooterEpochSec = Double.isNaN(epoch) ? -1L : (long) epoch;

        s.cfgVariant = state("Vehicle_Variant");
        s.cfgHillHold = flag("Hill_Hold_Feature_Enable");
        if (s.cfgHillHold < 0) s.cfgHillHold = flag("Hill_Hold");
        s.cfgCruise = flag("Cruise_Control");
        s.cfgReverse = flag("Reverse_Mode");
        s.cfgEcoMode = flag("Eco_Mode");
        s.cfgBoostMode = flag("Boost_Mode");
        s.cfgHazardLights = flag("Hazard_Light_Feature_Enable");
        s.cfgSmartDrl = flag("Smart_DRL_Light");
        s.cfgAutoIndOff = flag("Auto_Indicator_turn_off_feature");
        if (s.cfgAutoIndOff < 0) s.cfgAutoIndOff = flag("Auto_Indicator_Off");
        s.cfgFallDetection = flag("Fall_Detection");
        s.cfgTowProtection = state("Tow_Protection");
        s.cfgProximityLock = flag("Proximity_Lock_Unlock");

        // -------------------------------------------------------------
        // BMS-reported health and available-energy indicators
        // -------------------------------------------------------------
        double cSoh = value("Cycle_SOH");
        if (!Double.isNaN(cSoh) && cSoh > 0.0 && cSoh <= 100.0) {
            s.cycleSoh = cSoh;
        }
        s.learnedUsableCellAh = value("SOC_AH_USECAP_CELL");
        for (int i = 0; i < s.sohHistory.length; i++) {
            s.sohHistory[i] = value("SOH_Array" + (i + 1));
        }
        s.sohHistoryIndex = intOrMinus1(value("SOH_update_index"));
        for (int i = 0; i < s.cellDcirMilliOhm.length; i++) {
            double microOhm = value("Cell_DCIR_" + (i + 1));
            s.cellDcirMilliOhm[i] = Double.isNaN(microOhm) ? Double.NaN : microOhm / 1000.0;
        }

        double totalWh = value("Total_Available_Energy");
        if (!Double.isNaN(totalWh) && totalWh > 200) {
            s.totalAvailableEnergyWh = totalWh;
            // Total_Available_Energy is instantaneous available Wh at current SOC.
            // Normalize by SOC to estimate 100% full capacity before classifying pack tier.
            double estFullCapWh = (!Double.isNaN(s.soc) && s.soc >= 20.0)
                    ? (totalWh / (s.soc / 100.0))
                    : totalWh;
            if (estFullCapWh >= 3400) {
                s.nominalPackKwh = 3.97;
            } else if (estFullCapWh >= 2400) {
                s.nominalPackKwh = 2.98;
            } else if (estFullCapWh >= 1500) {
                s.nominalPackKwh = 2.00;
            }
        }

        // Do not synthesize SOH from cycle count, odometer or instantaneous
        // cell spread. A defensible independent SOH requires a controlled
        // capacity/energy test, a validated resistance test, or a calibrated
        // longitudinal model. Keep Cycle_SOH and Pack_SoH as separate BMS
        // observations and leave this field unavailable until such a method
        // exists.
        s.sohCalculated = Double.NaN;

        return s;
    }

    // -------------------------------------------------------------- helpers

    private int oneIsTrue(String signal) {
        double v = value(signal);
        return Double.isNaN(v) ? -1 : (v != 0 ? 1 : 0);
    }

    private int zeroIsTrue(String signal) {
        double v = value(signal);
        return Double.isNaN(v) ? -1 : (v == 0 ? 1 : 0);
    }

    /** BCM enum: 1 unlocked, 2 unlock failed, 3 locked, 4 lock failed. */
    private int vehicleUnlocked() {
        int lockState = state("Vehicle_state_BCM_ULock");
        if (lockState == 1) return 1;
        if (lockState == 0 || lockState == 3) return 0;
        return -1;
    }

    private int flag(String signal) {
        double v = value(signal);
        if (Double.isNaN(v)) {
            return -1;
        }
        return v >= 1 ? 1 : 0;
    }

    /** A small state word (4-bit enums on 0x683); -1 when not reported. */
    private int state(String signal) {
        double v = value(signal);
        return Double.isNaN(v) ? -1 : (int) v;
    }

    private int pluggedIn() {
        double plugged = value("Charger_Plugged_In");
        double connected = value("Charger_Connected");
        if (Double.isNaN(plugged) && Double.isNaN(connected)) {
            return -1;
        }
        boolean on = (!Double.isNaN(plugged) && plugged >= 1)
                || (!Double.isNaN(connected) && connected >= 1);
        return on ? 1 : 0;
    }

    /** The dash's own mode word, decoded the way Axiom reads it. */
    public synchronized String driveMode() {
        double v = value("Vehicle_Discharge_Mode");
        if (Double.isNaN(v)) {
            return "";
        }
        switch ((int) v) {
            case 0: return "Parked";
            case 2: return "Normal";
            case 3: return "Sport";
            case 4: return "Custom";
            case 5: return "Reverse";
            case 6: return "Eco";
            case 7: return "Hyper";
            case 10: return "Reverse";
            case 13: return "Reverse";
            default: return "Mode " + (int) v;
        }
    }

    /** Signals that are 1 or more and have a fault row, keyed by signal name. */
    public synchronized Map<String, Faults.Fault> activeBySignal() {
        Map<String, Faults.Fault> out = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : values.entrySet()) {
            if (e.getValue() < 1.0) {
                continue;
            }
            Faults.Fault f = faults.forSignal(e.getKey());
            if (f != null) {
                out.put(e.getKey(), f);
            }
        }
        return out;
    }

    /** Clears the latched set and persisted fault history without touching the live values. */
    public synchronized void clearLatched() {
        latched.clear();
        faultHistory.clear();
        faultHistoryRevision++;
        mcuZeroDropouts = 0;
        dirty = true;
    }

    private static int intOrMinus1(double v) {
        return Double.isNaN(v) ? -1 : (int) Math.round(v);
    }

    private static String nonEmpty(String preferred, String fallback) {
        return (preferred != null && !preferred.isEmpty()) ? preferred : (fallback != null ? fallback : "");
    }

    private static String formatResetFlags(int mask) {
        if (mask < 0) return "";
        if (mask == 0) return "None";
        StringBuilder sb = new StringBuilder();
        if ((mask & (1 << 1)) != 0) sb.append("LVD ");
        if ((mask & (1 << 2)) != 0) sb.append("LOC ");
        if ((mask & (1 << 3)) != 0) sb.append("LOL ");
        if ((mask & (1 << 4)) != 0) sb.append("CMU ");
        if ((mask & (1 << 5)) != 0) sb.append("WDOG ");
        if ((mask & (1 << 6)) != 0) sb.append("PIN ");
        if ((mask & (1 << 7)) != 0) sb.append("POR ");
        if ((mask & (1 << 8)) != 0) sb.append("JTAG ");
        if ((mask & (1 << 9)) != 0) sb.append("LOCKUP ");
        if ((mask & (1 << 10)) != 0) sb.append("SW ");
        if ((mask & (1 << 11)) != 0) sb.append("MDM ");
        if ((mask & (1 << 13)) != 0) sb.append("STOP_ACK ");
        return sb.length() == 0 ? String.format(Locale.US, "0x%04X", mask) : sb.toString().trim();
    }

    /** Busiest message ids first, useful for the scan view. */
    public synchronized List<Map.Entry<Integer, Integer>> busiest() {
        List<Map.Entry<Integer, Integer>> list = new ArrayList<>(counts().entrySet());
        list.sort((a, b) -> b.getValue() - a.getValue());
        return list;
    }

    private static String formatVersion(double v) {
        if (Double.isNaN(v) || v <= 0) return "";
        long lv = (long) v;
        if (v == (double) lv) {
            return String.valueOf(lv);
        }
        return String.format(Locale.US, "%.1f", v);
    }

    /** Kept for callers that want an empty map rather than null. */
    public static Map<String, Double> emptyValues() {
        return new HashMap<>();
    }
}
