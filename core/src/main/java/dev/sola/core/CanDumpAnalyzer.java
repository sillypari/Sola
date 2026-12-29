/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:F09B9028C0 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Streaming, bounded-memory analysis for SocketCAN/candump recordings.
 *
 * <p>The analyzer deliberately does not retain raw frames. A large recording is
 * decoded once, statistics are accumulated, and the ride is reduced to at most
 * {@value #MAX_POINTS} time-series points. This keeps 30-50 MB captures usable
 * on older head units and phones without losing the report-level trends.</p>
 */
public final class CanDumpAnalyzer {

    private static final int MAX_POINTS = 1_800;
    private static final long INITIAL_SAMPLE_MS = 1_000L;

    public interface Progress {
        void onProgress(long bytesRead, long totalBytes);
    }

    public static final class IdStat {
        public final int id;
        public final String name;
        public final long frames;
        public final double sharePercent;
        public final boolean known;

        IdStat(int id, String name, long frames, double sharePercent, boolean known) {
            this.id = id;
            this.name = name;
            this.frames = frames;
            this.sharePercent = sharePercent;
            this.known = known;
        }

        public String hexId() {
            return String.format(Locale.ROOT, "0x%03X", id);
        }
    }

    /** A report-safe time sample. Cells are volts and spread is millivolts. */
    public static final class Point {
        public final long elapsedMs;
        public final double speedKph;
        public final double soc;
        public final double packV;
        public final double packA;
        public final double powerKw;
        public final double rpm;
        public final double odoKm;
        public final double packC;
        // SOLA-PROV:F09B9028C0 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
        public final double mcuC;
        public final double motorC;
        public final double inclinationDeg;
        public final double acceleration;
        public final double dischargeLimitKw;
        public final double regenLimitKw;
        public final double dcdcV;
        public final double packTempSpreadC;
        public final double bmsSoh;
        public final double cycleSoh;
        public final double learnedUsableCellAh;
        public final double[] bmsCellDcirMilliOhm;
        public final double cellMinV;
        public final double cellMaxV;
        public final double cellSpreadMv;
        public final double[] cells;
        public final boolean cellsSynchronized;
        public final boolean[] balancing;
        public final boolean charging;
        public final boolean plugged;
        public final String driveMode;
        public final int activeFaults;
        public final String[] faultLabels;

        Point(long elapsedMs, Live.Snapshot s, boolean cellsSynchronized) {
            this(elapsedMs, s, cellsSynchronized, false);
        }

        Point(long elapsedMs, Live.Snapshot s, boolean cellsSynchronized, boolean mcuSilent) {
            this.elapsedMs = elapsedMs;
            this.speedKph = mcuSilent ? Double.NaN : s.speedKph;
            this.soc = s.soc;
            this.packV = s.packV;
            this.packA = s.packA;
            this.powerKw = finite(s.powerW()) ? s.powerW() / 1000.0 : Double.NaN;
            this.rpm = mcuSilent ? Double.NaN : s.rpm;
            this.odoKm = s.odoKm;
            this.packC = s.packC;
            this.mcuC = mcuSilent ? Double.NaN : s.mcuC;
            this.motorC = mcuSilent ? Double.NaN : s.motorC;
            this.inclinationDeg = s.inclinationDeg;
            this.acceleration = s.acceleration;
            this.dischargeLimitKw = s.maxDischargePower;
            this.regenLimitKw = s.maxRegenPower;
            this.dcdcV = s.dcdcVoltage;
            this.packTempSpreadC = spread(s.packTemps);
            this.bmsSoh = s.soh;
            this.cycleSoh = s.cycleSoh;
            this.learnedUsableCellAh = s.learnedUsableCellAh;
            this.bmsCellDcirMilliOhm = s.cellDcirMilliOhm.clone();
            this.cellMinV = s.cellMinV;
            this.cellMaxV = s.cellMaxV;
            this.cellSpreadMv = finite(s.cellSpreadV()) ? s.cellSpreadV() * 1000.0 : Double.NaN;
            this.cells = s.cells.clone();
            this.cellsSynchronized = cellsSynchronized;
            this.balancing = s.balancing.clone();
            this.charging = s.charging == 1;
            this.plugged = s.plugged == 1;
            this.driveMode = s.driveMode == null ? "" : s.driveMode;
            this.activeFaults = s.activeFaults == null ? 0 : s.activeFaults.size();
            if (s.activeFaults == null || s.activeFaults.isEmpty()) {
                this.faultLabels = new String[0];
            } else {
                this.faultLabels = new String[s.activeFaults.size()];
                for (int i = 0; i < s.activeFaults.size(); i++) {
                    Faults.Fault fault = s.activeFaults.get(i);
                    this.faultLabels[i] = fault.component + ": " + fault.title;
                }
            }
        }
    }

    /** Aggregated fault occurrence window captured from decoded frames. */
    public static final class FaultEvent {
        public final String id;
        public final String title;
        public final String component;
        public final String severity;
        public final String source;
        public final String mappedCode;
        public final long firstElapsedMs;
        public long lastElapsedMs;
        public int occurrences;

        FaultEvent(Faults.Fault fault, long elapsedMs) {
            this.id = fault.id;
            this.title = fault.title;
            this.component = fault.component;
            this.severity = fault.severity;
            this.source = fault.source == null ? "" : fault.source;
            this.mappedCode = fault.mappedCode == null ? "" : fault.mappedCode;
            this.firstElapsedMs = elapsedMs;
            this.lastElapsedMs = elapsedMs;
            this.occurrences = 1;
        }

        public String label() {
            return component + ": " + title;
        }

        public long durationMs() {
            return Math.max(0L, lastElapsedMs - firstElapsedMs);
        }

        public boolean critical() {
            return Faults.CRITICAL.equals(severity);
        }

        public boolean warning() {
            return Faults.WARNING.equals(severity);
        }

        private int severityRank() {
            if (critical()) return 0;
            if (warning()) return 1;
            return 2;
        }
    }

    /** Per-mode energy and distance. Values are accumulated from full-rate frames. */
    public static final class ModeStat {
        public long timeMs;
        public double distanceKm;
        public double dischargeWh;
        public double regenWh;

        public double netWh() {
            return Math.max(0.0, dischargeWh - regenWh);
        }

        public double netWhPerKm() {
            return distanceKm > 0.02 ? netWh() / distanceKm : Double.NaN;
        }

        public double regenPercent() {
            return dischargeWh > 1.0 ? regenWh * 100.0 / dischargeWh : Double.NaN;
        }
    }

    public static final class Session {
        public final String sourceName;
        public final long sourceBytes;
        // SOLA-PROV:F09B9028C0 | Sola proprietary code; reuse requires written permission (see LICENSE).
        public String profile = "Imported recording";
        public String intendedSession = "Automatic";
        public long frames;
        public long knownFrames;
        public long invalidLines;
        public long firstTimestampMs = -1;
        public long lastTimestampMs = -1;
        public int uniqueIds;
        public double startSoc = Double.NaN;
        public double endSoc = Double.NaN;
        public double startOdoKm = Double.NaN;
        public double endOdoKm = Double.NaN;
        public double distanceKm;
        public double energyUsedWh;
        public double regenWh;
        public double chargeInputWh;
        public double dischargeAh;
        public double regenAh;
        public double chargeInputAh;
        public long chargeInputMs;
        public boolean chargeInferredFromFlow;
        public double brakeRegenWh;
        public double coastRegenWh;
        public int energySamples;
        public long movingMs;
        public long idleMs;
        public int speedSamples;
        /** Time in <10, 10-25, 25-40, 40-55 and 55+ km/h buckets. */
        public final long[] speedBucketMs = new long[5];
        public double peakSpeedKph = Double.NaN;
        public double peakRpm = Double.NaN;
        public double peakDischargeKw = Double.NaN;
        public double peakRegenKw = Double.NaN;
        public double peakChargeKw = Double.NaN;
        public double peakChargeA = Double.NaN;
        public double minPackV = Double.NaN;
        public double maxPackV = Double.NaN;
        public double minPackA = Double.NaN;
        public double maxPackA = Double.NaN;
        public double maxCellSpreadMv = Double.NaN;
        public double maxPackC = Double.NaN;
        public double maxMcuC = Double.NaN;
        public double maxMotorC = Double.NaN;
        public double minPackC = Double.NaN;
        public double maxPackTempSpreadC = Double.NaN;
        public double minDcdcV = Double.NaN;
        public double maxDcdcV = Double.NaN;
        public double averageDcdcV = Double.NaN;
        public double minDischargeLimitKw = Double.NaN;
        public double minRegenLimitKw = Double.NaN;
        public double maxDischargeLimitUsePercent = Double.NaN;
        public double maxRegenLimitUsePercent = Double.NaN;
        public double minInclinationDeg = Double.NaN;
        public double maxInclinationDeg = Double.NaN;
        public double peakAcceleration = Double.NaN;
        public int frontBrakePresses;
        public int rearBrakePresses;
        public long brakeHeldMs;
        public long brakeRegenMs;
        // SOLA-PROV:F09B9028C0 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
        public int maxMcuDeration;
        public int maxMotorDeration;
        public long deratingMs;
        public boolean balancingObserved;
        public int maxBalancingCells;
        public long balancingMs;
        public boolean railFaultObserved;
        public boolean grade3ContactorLatchObserved;
        public int contactorTransitions;
        public long maxFrameGapMs;
        public long maxSpeedGapMs;
        public int streamGapCount;
        public int movingSpeedGapCount;
        public int mcuZeroFramesSkipped;
        public int mcuTempZeroDropouts;
        /** Ride-derived DC step resistance. It is not a controlled HPPC result. */
        public double apparentPackResistanceMilliOhm = Double.NaN;
        public final double[] apparentCellResistanceMilliOhm = new double[14];
        public int resistanceStepSamples;
        public final int[] lowestCellUnderLoadCount = new int[14];
        public int loadedCellSamples;
        public int mostFrequentLowestCell = -1;
        public double mostFrequentLowestPercent = Double.NaN;
        public int highestResistanceCell = -1;
        public double highestResistanceDeviationPercent = Double.NaN;
        public double bmsReportedSoh = Double.NaN;
        public double bmsCycleSoh = Double.NaN;
        public double learnedUsableCellAh = Double.NaN;
        public final double[] bmsCellDcirMilliOhm = new double[14];
        public double bmsCellDcirMedianMilliOhm = Double.NaN;
        public int bmsHighestDcirCell = -1;
        public double bmsHighestDcirDeviationPercent = Double.NaN;
        public final List<Point> points = new ArrayList<>();
        public final List<IdStat> topIds = new ArrayList<>();
        public final Set<String> faults = new LinkedHashSet<>();
        public final List<FaultEvent> faultEvents = new ArrayList<>();
        public final Map<String, Long> modeMs = new LinkedHashMap<>();
        public final Map<String, ModeStat> modeStats = new LinkedHashMap<>();

        Session(String sourceName, long sourceBytes) {
            this.sourceName = sourceName;
            this.sourceBytes = sourceBytes;
            for (int i = 0; i < apparentCellResistanceMilliOhm.length; i++) {
                apparentCellResistanceMilliOhm[i] = Double.NaN;
                bmsCellDcirMilliOhm[i] = Double.NaN;
            }
        }

        public long durationMs() {
            return firstTimestampMs >= 0 && lastTimestampMs >= firstTimestampMs
                    ? lastTimestampMs - firstTimestampMs : 0L;
        }

        public double knownPercent() {
            return frames == 0 ? 0.0 : knownFrames * 100.0 / frames;
        }

        public double socChange() {
            return finite(startSoc) && finite(endSoc) ? endSoc - startSoc : Double.NaN;
        }

        public double efficiencyWhPerKm() {
            return distanceKm > 0.02 ? energyUsedWh / distanceKm : Double.NaN;
        }

        public double netEnergyWh() {
            return Math.max(0.0, energyUsedWh - regenWh);
        }

        public double netEfficiencyWhPerKm() {
            return distanceKm > 0.02 ? netEnergyWh() / distanceKm : Double.NaN;
        }

        public double regenRecoveryPercent() {
            return energyUsedWh > 1.0 ? regenWh * 100.0 / energyUsedWh : Double.NaN;
        }

        // SOLA-PROV:F09B9028C0 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
        public double averageMovingSpeedKph() {
            return movingMs > 0 ? distanceKm / (movingMs / 3_600_000.0) : Double.NaN;
        }

        public double brakeRegenCoveragePercent() {
            return brakeHeldMs > 0 ? brakeRegenMs * 100.0 / brakeHeldMs : Double.NaN;
        }

        public double brakeShareOfRegenPercent() {
            return regenWh > 0.1 ? brakeRegenWh * 100.0 / regenWh : Double.NaN;
        }

        public String sessionKind() {
            boolean charging = hasChargingEvidence();
            boolean ride = hasRideEvidence();
            if (charging && ride) return "Mixed";
            if (charging || (intendedCharging() && !ride)) return "Charging";
            if (ride) return "Ride";
            return "Stationary capture";
        }

        public boolean intendedCharging() {
            return "Charging".equalsIgnoreCase(intendedSession);
        }

        public boolean hasChargingEvidence() {
            return chargeInputWh > 5.0 && chargeInputMs >= 5_000L;
        }

        public boolean hasRideEvidence() {
            return distanceKm > 0.2 || movingMs > 30_000L;
        }

        /** The explicit switch wins; otherwise only a charging-only capture opens as charging. */
        public boolean prefersChargingReport() {
            return intendedCharging() || "Charging".equals(sessionKind());
        }

        public boolean chargingIntentMismatch() {
            return intendedCharging() && !hasChargingEvidence();
        }

        public double averageChargeKw() {
            return chargeInputMs > 0L ? chargeInputWh * 3_600.0 / chargeInputMs : Double.NaN;
        }

        /** Full-window projection is intentionally unavailable for narrow SOC slices. */
        public double projectedFullCapacityAh() {
            double drop = -socChange();
            double netAh = dischargeAh - regenAh;
            return drop >= 30.0 && netAh > 0.1 ? netAh * 100.0 / drop : Double.NaN;
        }

        public double projectedFullEnergyWh() {
            double drop = -socChange();
            return drop >= 30.0 && netEnergyWh() > 1.0
                    ? netEnergyWh() * 100.0 / drop : Double.NaN;
        }
    }

    private static final class ParsedFrame {
        long timestampMs;
        int id;
        byte[] payload;
    }

    private CanDumpAnalyzer() {
    }

    public static Session analyze(File file, Dbc dbc, Faults faults, Progress progress) throws IOException {
        if (file == null || !file.isFile()) throw new IOException("Recording not found");
        if (dbc == null || faults == null) throw new IOException("CAN database is unavailable");

        Session out = new Session(file.getName(), file.length());
        Live live = new Live(dbc, faults);
        LiveFaultMap faultMap = new LiveFaultMap(dbc, faults);
        RawStatistics raw = new RawStatistics(dbc, out);
        Map<Integer, Long> idCounts = new LinkedHashMap<>();
        Map<String, FaultEvent> faultEventMap = new LinkedHashMap<>();
        Set<String> prevActiveFaultIds = new LinkedHashSet<>();
        Set<String> currentActiveFaultIds = new LinkedHashSet<>();
        ParsedFrame parsed = new ParsedFrame();
        long readChars = 0L;
        long lastProgressAt = 0L;
        long sampleIntervalMs = INITIAL_SAMPLE_MS;
        long nextSampleAt = Long.MIN_VALUE;
        long lastMcuFrameAt = -1L;
        long cell1To4At = -1L;
        long cell5To8At = -1L;
        long cell9To12At = -1L;
        Point previousPoint = null;
        Point previousSyncPoint = null;
        List<Double> packResistanceSamples = new ArrayList<>();
        @SuppressWarnings("unchecked")
        List<Double>[] cellResistanceSamples = new List[14];
        for (int i = 0; i < cellResistanceSamples.length; i++) {
            cellResistanceSamples[i] = new ArrayList<>();
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8), 128 * 1024)) {
            String line;
            while ((line = reader.readLine()) != null) {
                readChars += line.length() + 1L;
                if (line.startsWith("#")) {
                    if (line.startsWith("# Profile:")) {
                        out.profile = line.substring("# Profile:".length()).trim();
                    } else if (line.startsWith("# Intended session:")) {
                        out.intendedSession = line.substring("# Intended session:".length()).trim();
                    }
                    continue;
                }
                if (line.trim().isEmpty()) continue;
                if (!parseCandumpLine(line, parsed)) {
                    out.invalidLines++;
                    continue;
                }

                if (out.firstTimestampMs < 0) {
                    out.firstTimestampMs = parsed.timestampMs;
                    nextSampleAt = parsed.timestampMs;
                }
                out.lastTimestampMs = parsed.timestampMs;
                out.frames++;
                idCounts.put(parsed.id, idCounts.getOrDefault(parsed.id, 0L) + 1L);
                if (dbc.message(parsed.id) != null) out.knownFrames++;

                Can.Frame frame = new Can.Frame(parsed.id, parsed.payload.length, parsed.payload);
                live.onFrame(frame);
                raw.onFrame(parsed.timestampMs, parsed.id, parsed.payload, live);
                if (parsed.id == 0x313 && !isAllZero(parsed.payload)) {
                    lastMcuFrameAt = parsed.timestampMs;
                }
                if (parsed.id == 0x6D0 || faultMap.flags(parsed.id) != null) {
                    updateFaultEvents(parsed.timestampMs - out.firstTimestampMs,
                            live.activeFaults(), faultEventMap,
                            prevActiveFaultIds, currentActiveFaultIds, out.faults);
                }

                if (parsed.id == 0x1A5) cell1To4At = parsed.timestampMs;
                else if (parsed.id == 0x1A6) cell5To8At = parsed.timestampMs;
                else if (parsed.id == 0x1A9) cell9To12At = parsed.timestampMs;

                // 0x1AA closes the 14S cell burst. Prefer it as the sample boundary so
                // a chart point never mixes half of one cell sweep with the next one.
                boolean cellSweepComplete = parsed.id == Can.ID_CELLS_13_14
                        && cell1To4At >= 0L && cell5To8At >= cell1To4At
                        && cell9To12At >= cell5To8At && parsed.timestampMs >= cell9To12At
                        && parsed.timestampMs - cell1To4At <= 100L;
                boolean cellFragment = parsed.id == 0x1A5 || parsed.id == 0x1A6
                        || parsed.id == 0x1A9 || parsed.id == Can.ID_CELLS_13_14;
                boolean overdue = !cellFragment
                        && parsed.timestampMs >= nextSampleAt + sampleIntervalMs;
                boolean emitPoint = parsed.timestampMs >= nextSampleAt && (cellSweepComplete || overdue);
                boolean mcuSilent = lastMcuFrameAt >= 0L && parsed.timestampMs - lastMcuFrameAt > 5_000L;
                Point emittedPoint = null;
                if (emitPoint) {
                    Live.Snapshot snap = live.snapshot();
                    emittedPoint = new Point(parsed.timestampMs - out.firstTimestampMs,
                            snap, cellSweepComplete, mcuSilent);
                    accumulate(out, previousPoint, emittedPoint);
                    updateFaultEvents(emittedPoint.elapsedMs, snap.activeFaults,
                            faultEventMap, prevActiveFaultIds, currentActiveFaultIds, out.faults);
                    previousPoint = emittedPoint;
                    out.points.add(emittedPoint);
                    nextSampleAt = parsed.timestampMs + sampleIntervalMs;

                    if (out.points.size() > MAX_POINTS) {
                        compactPoints(out.points);
                        sampleIntervalMs *= 2L;
                    }
                }
                if (cellSweepComplete) {
                    Point syncPoint = emittedPoint != null ? emittedPoint
                            : new Point(parsed.timestampMs - out.firstTimestampMs, live.snapshot(), true, mcuSilent);
                    accumulateBatteryEvidence(out, previousSyncPoint, syncPoint,
                            packResistanceSamples, cellResistanceSamples);
                    previousSyncPoint = syncPoint;
                }

                if (progress != null && readChars - lastProgressAt >= 512 * 1024L) {
                    lastProgressAt = readChars;
                    progress.onProgress(Math.min(readChars, file.length()), file.length());
                }
            }
        }

        if (out.frames == 0) throw new IOException("No candump frames were found");
        if (out.points.isEmpty() || out.points.get(out.points.size() - 1).elapsedMs < out.durationMs()) {
            boolean mcuSilent = lastMcuFrameAt >= 0L && out.lastTimestampMs - lastMcuFrameAt > 5_000L;
            Live.Snapshot snap = live.snapshot();
            Point point = new Point(out.durationMs(), snap, false, mcuSilent);
            accumulate(out, previousPoint, point);
            updateFaultEvents(point.elapsedMs, snap.activeFaults,
                    faultEventMap, prevActiveFaultIds, currentActiveFaultIds, out.faults);
            out.points.add(point);
        }
        out.faultEvents.addAll(faultEventMap.values());
        out.faultEvents.sort((a, b) -> {
            int cmp = Integer.compare(a.severityRank(), b.severityRank());
            return cmp != 0 ? cmp : Long.compare(a.firstElapsedMs, b.firstElapsedMs);
        });

        if (finite(out.startOdoKm) && finite(out.endOdoKm)
                && out.endOdoKm >= out.startOdoKm && out.endOdoKm - out.startOdoKm < 1_000.0) {
            double odometerDistance = out.endOdoKm - out.startOdoKm;
            if (odometerDistance > 0.01) out.distanceKm = odometerDistance;
        }

        out.uniqueIds = idCounts.size();
        raw.finish();
        finishBatteryEvidence(out, packResistanceSamples, cellResistanceSamples);
        finishBmsHealthEvidence(out);
        List<Map.Entry<Integer, Long>> sorted = new ArrayList<>(idCounts.entrySet());
        sorted.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        for (int i = 0; i < Math.min(20, sorted.size()); i++) {
            Map.Entry<Integer, Long> entry = sorted.get(i);
            Dbc.Message message = dbc.message(entry.getKey());
            out.topIds.add(new IdStat(entry.getKey(), message == null ? "Unknown" : message.name,
                    entry.getValue(), entry.getValue() * 100.0 / out.frames, message != null));
        }
        if (progress != null) progress.onProgress(file.length(), file.length());
        return out;
    }

    private static void accumulate(Session out, Point previous, Point current) {
        out.peakSpeedKph = max(out.peakSpeedKph, current.speedKph);
        out.peakRpm = max(out.peakRpm, current.rpm);
        out.minPackV = min(out.minPackV, current.packV);
        out.maxPackV = max(out.maxPackV, current.packV);
        out.minPackA = min(out.minPackA, current.packA);
        out.maxPackA = max(out.maxPackA, current.packA);
        out.maxCellSpreadMv = max(out.maxCellSpreadMv, current.cellSpreadMv);
        out.maxPackC = max(out.maxPackC, current.packC);
        out.maxMcuC = max(out.maxMcuC, current.mcuC);
        out.maxMotorC = max(out.maxMotorC, current.motorC);
        if (finite(current.bmsSoh)) out.bmsReportedSoh = current.bmsSoh;
        if (finite(current.cycleSoh)) out.bmsCycleSoh = current.cycleSoh;
        if (finite(current.learnedUsableCellAh)) {
            out.learnedUsableCellAh = current.learnedUsableCellAh;
        }
        for (int i = 0; i < 14; i++) {
            if (finite(current.bmsCellDcirMilliOhm[i]) && current.bmsCellDcirMilliOhm[i] > 0.0) {
                out.bmsCellDcirMilliOhm[i] = current.bmsCellDcirMilliOhm[i];
            }
        }
        out.minInclinationDeg = min(out.minInclinationDeg, current.inclinationDeg);
        out.maxInclinationDeg = max(out.maxInclinationDeg, current.inclinationDeg);
        out.peakAcceleration = maxAbs(out.peakAcceleration, current.acceleration);
        if (finite(current.soc)) {
            if (!finite(out.startSoc)) out.startSoc = current.soc;
            out.endSoc = current.soc;
        }
        if (finite(current.odoKm)) {
            if (!finite(out.startOdoKm)) out.startOdoKm = current.odoKm;
            out.endOdoKm = current.odoKm;
        }
        Collections.addAll(out.faults, current.faultLabels);

        if (previous != null) {
            if (finite(current.soc)) out.endSoc = current.soc;
            if (finite(previous.soc) && !finite(out.startSoc)) out.startSoc = previous.soc;
        }
    }

    /**
     * Full-rate statistics kept separate from the bounded chart timeline.
     * Energy follows the validated 0x140 current clock and the latest 0x150 bus
     * voltage. Distance follows the 0x313 speed clock. Chart downsampling can
     * therefore never alter report totals or hide short acceleration events.
     */
    private static final class RawStatistics {
        private static final long MAX_INTEGRATION_GAP_MS = 2_000L;
        private final Dbc dbc;
        private final Session out;
        private double busV = Double.NaN;
        private double lastPowerW = Double.NaN;
        private double lastCurrentA = Double.NaN;
        private long lastPowerAt = -1L;
        private double lastSpeed = Double.NaN;
        private long lastSpeedAt = -1L;
        private double lastValidMcuC = Double.NaN;
        private double lastValidMotorC = Double.NaN;
        private long lastFrameAt = -1L;
        private String driveMode = "Unknown";
        private long lastModeAt = -1L;
        private int frontBrake;
        private int rearBrake;
        private long lastBrakeAt = -1L;
        private boolean charging;
        private boolean plugged;
        private long lastDeratingAt = -1L;
        private boolean derating;
        private long lastBalancingAt = -1L;
        private int balancingCells;
        private int lastContactorState = -1;
        private double dischargeLimitKw = Double.NaN;
        private double regenLimitKw = Double.NaN;
        private double dcdcSum;
        private int dcdcSamples;
        private double stationaryInputWh;
        private double stationaryInputAh;
        private long stationaryInputMs;
        private double stationaryInputPeakKw = Double.NaN;
        private double stationaryInputPeakA = Double.NaN;

        RawStatistics(Dbc dbc, Session out) {
            this.dbc = dbc;
            this.out = out;
        }

        void onFrame(long at, int id, byte[] payload, Live live) {
            if (lastFrameAt >= 0L) {
                long gap = at - lastFrameAt;
                out.maxFrameGapMs = Math.max(out.maxFrameGapMs, gap);
                if (gap > 250L) out.streamGapCount++;
            }
            lastFrameAt = at;

            switch (id) {
                case 0x113:
                    onMode(at, payload);
                    break;
                case 0x11C:
                    onContactor(payload);
                    break;
                case 0x121:
                case 0x130:
                    onLimits(live.snapshot());
                    break;
                case 0x140:
                    onLimits(live.snapshot());
                    onCurrent(at, payload);
                    break;
                case 0x150:
                    busV = signal(dbc, id, payload, "Bus_Voltage_00");
                    out.minPackV = min(out.minPackV, busV);
                    out.maxPackV = max(out.maxPackV, busV);
                    break;
                case 0x153:
                    onDcdc(payload);
                    break;
                case 0x15B:
                    onBrakes(at, payload);
                    break;
                case 0x170:
                    onBalancing(at, live.snapshot());
                    break;
                case 0x1A4:
                case 0x1A7:
                    onPackTemps(live.snapshot());
                    break;
                case 0x213:
                    charging = signal(dbc, id, payload, "Charger_Status_Signal") >= 1.0;
                    break;
                case 0x223:
                    // Motor torque is retained in the timeline through Live. It is
                    // intentionally not assigned a unit here until each DBC variant
                    // has been validated against the physical inverter value.
                    break;
                case 0x313:
                    onSpeed(at, payload);
                    break;
                case 0x62D:
                    double pluggedIn = signal(dbc, id, payload, "Charger_Plugged_In");
                    double connected = signal(dbc, id, payload, "Charger_Connected");
                    plugged = pluggedIn >= 1.0 || connected >= 1.0;
                    break;
                case 0x682:
                    onDynamics(payload);
                    break;
                case 0x684:
                    onDerating(at, payload);
                    break;
                case 0x6BE:
                    onRails(payload);
                    break;
                case 0x6D0:
                    if (live.snapshot().grade3ContactLatch) out.grade3ContactorLatchObserved = true;
                    break;
                default:
                    break;
            }
        }

        private void onCurrent(long at, byte[] payload) {
            double currentA = signal(dbc, 0x140, payload, "Battery_Current_00");
            out.minPackA = min(out.minPackA, currentA);
            out.maxPackA = max(out.maxPackA, currentA);
            if (!finite(currentA) || !finite(busV)) return;

            double powerW = currentA * busV;
            boolean stationary = !finite(lastSpeed) || lastSpeed < 1.0;
            boolean chargeFlow = powerW > 0.0 && (charging || plugged) && stationary;
            if (powerW < 0.0) {
                out.peakDischargeKw = max(out.peakDischargeKw, -powerW / 1000.0);
            } else if (chargeFlow) {
                out.peakChargeKw = max(out.peakChargeKw, powerW / 1000.0);
                out.peakChargeA = max(out.peakChargeA, currentA);
            } else if (stationary) {
                stationaryInputPeakKw = max(stationaryInputPeakKw, powerW / 1000.0);
                stationaryInputPeakA = max(stationaryInputPeakA, currentA);
            } else {
                out.peakRegenKw = max(out.peakRegenKw, powerW / 1000.0);
            }

            if (finite(lastPowerW) && lastPowerAt >= 0L) {
                long dt = at - lastPowerAt;
                if (dt > 0L && dt <= MAX_INTEGRATION_GAP_MS) {
                    double averagePowerW = (lastPowerW + powerW) * 0.5;
                    double wh = Math.abs(averagePowerW) * dt / 3_600_000.0;
                    double averageCurrentA = averageFinite(lastCurrentA, currentA);
                    double ah = finite(averageCurrentA)
                            ? Math.abs(averageCurrentA) * dt / 3_600_000.0 : 0.0;
                    ModeStat mode = modeStat(driveMode);
                    if (averagePowerW < 0.0) {
                        out.energyUsedWh += wh;
                        out.dischargeAh += ah;
                        mode.dischargeWh += wh;
                    } else if ((charging || plugged) && stationary) {
                        out.chargeInputWh += wh;
                        out.chargeInputAh += ah;
                        out.chargeInputMs += dt;
                    } else if (stationary) {
                        stationaryInputWh += wh;
                        stationaryInputAh += ah;
                        stationaryInputMs += dt;
                    } else {
                        out.regenWh += wh;
                        out.regenAh += ah;
                        mode.regenWh += wh;
                        if (frontBrake != 0 || rearBrake != 0) {
                            out.brakeRegenWh += wh;
                            out.brakeRegenMs += dt;
                        } else {
                            out.coastRegenWh += wh;
                        }
                    }
                    out.energySamples++;
                }
            }

            if (finite(dischargeLimitKw) && dischargeLimitKw > 0.05 && powerW < 0.0) {
                out.maxDischargeLimitUsePercent = max(out.maxDischargeLimitUsePercent,
                        (-powerW / 1000.0) * 100.0 / dischargeLimitKw);
            }
            if (finite(regenLimitKw) && regenLimitKw > 0.05 && powerW > 0.0) {
                out.maxRegenLimitUsePercent = max(out.maxRegenLimitUsePercent,
                        (powerW / 1000.0) * 100.0 / regenLimitKw);
            }
            lastPowerW = powerW;
            lastCurrentA = currentA;
            lastPowerAt = at;
        }

        private void onSpeed(long at, byte[] payload) {
            if (isAllZero(payload)) {
                out.mcuZeroFramesSkipped++;
                lastSpeed = Double.NaN;
                lastSpeedAt = -1L;
                return;
            }
            double speed = signal(dbc, 0x313, payload, "Vehicle_speed_in_kmph");
            double rpm = signal(dbc, 0x313, payload, "Motor_RPM");
            double mcuC = signal(dbc, 0x313, payload, "MCU_Temperatute");
            double motorC = signal(dbc, 0x313, payload, "Motor_Temprature");
            boolean warmBefore = (finite(lastValidMcuC) && lastValidMcuC >= 10.0)
                    || (finite(lastValidMotorC) && lastValidMotorC >= 10.0);
            if (warmBefore && finite(mcuC) && finite(motorC) && mcuC == 0.0 && motorC == 0.0) {
                out.mcuTempZeroDropouts++;
                mcuC = Double.NaN;
                motorC = Double.NaN;
            } else {
                if (finite(mcuC) && mcuC != 0.0) lastValidMcuC = mcuC;
                if (finite(motorC) && motorC != 0.0) lastValidMotorC = motorC;
            }
            out.peakSpeedKph = max(out.peakSpeedKph, speed);
            if (finite(rpm)) out.peakRpm = max(out.peakRpm, Math.abs(rpm));
            out.maxMcuC = max(out.maxMcuC, mcuC);
            out.maxMotorC = max(out.maxMotorC, motorC);
            out.speedSamples++;

            if (lastSpeedAt >= 0L) {
                long dt = at - lastSpeedAt;
                out.maxSpeedGapMs = Math.max(out.maxSpeedGapMs, dt);
                if (dt > 500L && (speed >= 1.0 || lastSpeed >= 1.0)) out.movingSpeedGapCount++;
                if (dt > 0L && dt <= MAX_INTEGRATION_GAP_MS) {
                    double averageSpeed = averageFinite(lastSpeed, speed);
                    if (finite(averageSpeed)) {
                        double distance = averageSpeed * dt / 3_600_000.0;
                        out.distanceKm += distance;
                        modeStat(driveMode).distanceKm += distance;
                        if (averageSpeed >= 1.0) out.movingMs += dt;
                        else out.idleMs += dt;
                        int bucket = averageSpeed < 10.0 ? 0 : averageSpeed < 25.0 ? 1
                                : averageSpeed < 40.0 ? 2 : averageSpeed < 55.0 ? 3 : 4;
                        out.speedBucketMs[bucket] += dt;
                    }
                }
            }
            lastSpeed = speed;
            lastSpeedAt = at;
        }

        private void onMode(long at, byte[] payload) {
            if (lastModeAt >= 0L) {
                long dt = at - lastModeAt;
                if (dt > 0L && dt <= MAX_INTEGRATION_GAP_MS) {
                    out.modeMs.put(driveMode, out.modeMs.getOrDefault(driveMode, 0L) + dt);
                    modeStat(driveMode).timeMs += dt;
                }
            }
            double raw = signal(dbc, 0x113, payload, "Vehicle_Discharge_Mode");
            if (finite(raw)) driveMode = driveMode((int) raw);
            lastModeAt = at;
        }

        private void onBrakes(long at, byte[] payload) {
            int nextFront = on(signal(dbc, 0x15B, payload, "Front_Brake_Press"));
            int nextRear = on(signal(dbc, 0x15B, payload, "Rear_Brake_Press"));
            if (lastBrakeAt >= 0L) {
                long dt = at - lastBrakeAt;
                if (dt > 0L && dt <= MAX_INTEGRATION_GAP_MS && (frontBrake != 0 || rearBrake != 0)) {
                    out.brakeHeldMs += dt;
                }
            }
            if (nextFront != 0 && frontBrake == 0) out.frontBrakePresses++;
            if (nextRear != 0 && rearBrake == 0) out.rearBrakePresses++;
            frontBrake = nextFront;
            rearBrake = nextRear;
            lastBrakeAt = at;
        }

        private void onDynamics(byte[] payload) {
            double incline = signal(dbc, 0x682, payload, "Vehicle_Resultant_Inclination");
            double acceleration = signal(dbc, 0x682, payload, "Vehicle_Acceleration");
            out.minInclinationDeg = min(out.minInclinationDeg, incline);
            out.maxInclinationDeg = max(out.maxInclinationDeg, incline);
            out.peakAcceleration = maxAbs(out.peakAcceleration, acceleration);
        }

        private void onPackTemps(Live.Snapshot snapshot) {
            double low = Double.NaN;
            double high = Double.NaN;
            for (double value : snapshot.packTemps) {
                low = min(low, value);
                high = max(high, value);
                out.minPackC = min(out.minPackC, value);
                out.maxPackC = max(out.maxPackC, value);
            }
            if (finite(low) && finite(high)) {
                out.maxPackTempSpreadC = max(out.maxPackTempSpreadC, high - low);
            }
        }

        private void onDcdc(byte[] payload) {
            double voltage = signal(dbc, 0x153, payload, "DCDC_Output_Voltage");
            if (!finite(voltage)) return;
            out.minDcdcV = min(out.minDcdcV, voltage);
            out.maxDcdcV = max(out.maxDcdcV, voltage);
            dcdcSum += voltage;
            dcdcSamples++;
        }

        private void onLimits(Live.Snapshot snapshot) {
            if (finite(snapshot.maxDischargePower) && snapshot.maxDischargePower > 0.0) {
                dischargeLimitKw = snapshot.maxDischargePower;
                out.minDischargeLimitKw = min(out.minDischargeLimitKw, snapshot.maxDischargePower);
            }
            if (finite(snapshot.maxRegenPower) && snapshot.maxRegenPower > 0.0) {
                regenLimitKw = snapshot.maxRegenPower;
                out.minRegenLimitKw = min(out.minRegenLimitKw, snapshot.maxRegenPower);
            }
        }

        private void onDerating(long at, byte[] payload) {
            int mcu = integer(signal(dbc, 0x684, payload, "Deration_MCU"));
            int motor = integer(signal(dbc, 0x684, payload, "Deration_Motor"));
            if (lastDeratingAt >= 0L) {
                long dt = at - lastDeratingAt;
                if (dt > 0L && dt <= MAX_INTEGRATION_GAP_MS && derating) out.deratingMs += dt;
            }
            out.maxMcuDeration = Math.max(out.maxMcuDeration, mcu);
            out.maxMotorDeration = Math.max(out.maxMotorDeration, motor);
            derating = mcu > 0 || motor > 0;
            lastDeratingAt = at;
        }

        private void onBalancing(long at, Live.Snapshot snapshot) {
            if (lastBalancingAt >= 0L) {
                long dt = at - lastBalancingAt;
                if (dt > 0L && dt <= 10_000L && balancingCells > 0) out.balancingMs += dt;
            }
            balancingCells = snapshot.activeBalancingCount();
            out.maxBalancingCells = Math.max(out.maxBalancingCells, balancingCells);
            if (balancingCells > 0) out.balancingObserved = true;
            lastBalancingAt = at;
        }

        private void onRails(byte[] payload) {
            double p38 = signal(dbc, 0x6BE, payload, "Sig_3_8V_DC_DC_PGOOD_STATUS");
            double p50 = signal(dbc, 0x6BE, payload, "Sig_5V_Dc_Dc_PGOOD_STATUS");
            double p33 = signal(dbc, 0x6BE, payload, "Sig__V3_LDO_PGOOD_STATUS");
            if ((finite(p38) && p38 < 1.0) || (finite(p50) && p50 < 1.0)
                    || (finite(p33) && p33 < 1.0)) out.railFaultObserved = true;
        }

        private void onContactor(byte[] payload) {
            int state = integer(signal(dbc, 0x11C, payload, "Contactor_state_00"));
            if (state >= 0 && lastContactorState >= 0 && state != lastContactorState) {
                out.contactorTransitions++;
            }
            if (state >= 0) lastContactorState = state;
        }

        private ModeStat modeStat(String name) {
            String safe = name == null || name.isEmpty() ? "Unknown" : name;
            ModeStat stat = out.modeStats.get(safe);
            if (stat == null) {
                stat = new ModeStat();
                out.modeStats.put(safe, stat);
            }
            return stat;
        }

        void finish() {
            if (dcdcSamples > 0) out.averageDcdcV = dcdcSum / dcdcSamples;
            boolean inferredCharge = out.chargeInputWh <= 5.0
                    && stationaryInputWh > 5.0
                    && stationaryInputMs >= 10_000L
                    && finite(out.socChange()) && out.socChange() >= 0.2
                    && !out.hasRideEvidence();
            if (out.chargeInputMs > 0L || inferredCharge) {
                out.chargeInputWh += stationaryInputWh;
                out.chargeInputAh += stationaryInputAh;
                out.chargeInputMs += stationaryInputMs;
                out.peakChargeKw = max(out.peakChargeKw, stationaryInputPeakKw);
                out.peakChargeA = max(out.peakChargeA, stationaryInputPeakA);
                out.chargeInferredFromFlow = inferredCharge;
            } else {
                out.regenWh += stationaryInputWh;
                out.regenAh += stationaryInputAh;
                out.coastRegenWh += stationaryInputWh;
                out.peakRegenKw = max(out.peakRegenKw, stationaryInputPeakKw);
            }
        }
    }

    private static void compactPoints(List<Point> points) {
        int write = 1;
        for (int read = 2; read < points.size(); read += 2) {
            points.set(write++, points.get(read));
        }
        while (points.size() > write) points.remove(points.size() - 1);
    }

    /**
     * Extracts observational DC step resistance from naturally occurring ride steps.
     * The calculation is the standard dV/dI relationship, but uncontrolled step
     * duration, SoC and temperature mean the result must be presented as apparent
     * resistance rather than a laboratory HPPC/IEC resistance value.
     */
    private static void accumulateBatteryEvidence(Session out, Point previous, Point current,
                                                   List<Double> packSamples,
                                                   List<Double>[] cellSamples) {
        if (current.cellsSynchronized && allCellsValid(current.cells)
                && finite(current.packA) && current.packA <= -10.0) {
            int lowest = 0;
            for (int i = 1; i < current.cells.length; i++) {
                if (current.cells[i] < current.cells[lowest]) lowest = i;
            }
            out.lowestCellUnderLoadCount[lowest]++;
            out.loadedCellSamples++;
        }
        if (previous == null || !finite(previous.packA) || !finite(current.packA)
                || !previous.cellsSynchronized || !current.cellsSynchronized
                || !allCellsValid(previous.cells) || !allCellsValid(current.cells)) return;
        long dt = current.elapsedMs - previous.elapsedMs;
        double deltaI = current.packA - previous.packA;
        if (dt < 250L || dt > 12_000L || Math.abs(deltaI) < 10.0) return;

        int acceptedCells = 0;
        for (int i = 0; i < 14; i++) {
            double resistance = (current.cells[i] - previous.cells[i]) / deltaI * 1000.0;
            // Reject non-physical correlations and gross transients. This range is a
            // parser quality guard, not a battery pass/fail threshold.
            if (finite(resistance) && resistance > 0.0 && resistance < 100.0) {
                cellSamples[i].add(resistance);
                acceptedCells++;
            }
        }
        if (finite(previous.packV) && finite(current.packV)) {
            double packResistance = (current.packV - previous.packV) / deltaI * 1000.0;
            if (finite(packResistance) && packResistance > 0.0 && packResistance < 2_000.0) {
                packSamples.add(packResistance);
            }
        }
        if (acceptedCells >= 10) out.resistanceStepSamples++;
    }

    private static void finishBatteryEvidence(Session out, List<Double> packSamples,
                                              List<Double>[] cellSamples) {
        out.apparentPackResistanceMilliOhm = median(packSamples);
        double[] validCellMedians = new double[14];
        int validCount = 0;
        double highest = Double.NaN;
        for (int i = 0; i < 14; i++) {
            double value = median(cellSamples[i]);
            out.apparentCellResistanceMilliOhm[i] = value;
            if (finite(value)) {
                validCellMedians[validCount++] = value;
                if (!finite(highest) || value > highest) {
                    highest = value;
                    out.highestResistanceCell = i;
                }
            }
        }
        if (validCount > 0 && out.highestResistanceCell >= 0) {
            List<Double> medians = new ArrayList<>(validCount);
            for (int i = 0; i < validCount; i++) medians.add(validCellMedians[i]);
            double center = median(medians);
            if (finite(center) && center > 0) {
                out.highestResistanceDeviationPercent = (highest - center) * 100.0 / center;
            }
        }

        int most = 0;
        for (int i = 0; i < out.lowestCellUnderLoadCount.length; i++) {
            if (out.lowestCellUnderLoadCount[i] > most) {
                most = out.lowestCellUnderLoadCount[i];
                out.mostFrequentLowestCell = i;
            }
        }
        if (out.loadedCellSamples > 0 && most > 0) {
            out.mostFrequentLowestPercent = most * 100.0 / out.loadedCellSamples;
        }
    }

    private static void finishBmsHealthEvidence(Session out) {
        List<Double> values = new ArrayList<>();
        double highest = Double.NaN;
        for (int i = 0; i < out.bmsCellDcirMilliOhm.length; i++) {
            double value = out.bmsCellDcirMilliOhm[i];
            if (!finite(value) || value <= 0.0) continue;
            values.add(value);
            if (!finite(highest) || value > highest) {
                highest = value;
                out.bmsHighestDcirCell = i;
            }
        }
        out.bmsCellDcirMedianMilliOhm = median(values);
        if (finite(highest) && finite(out.bmsCellDcirMedianMilliOhm)
                && out.bmsCellDcirMedianMilliOhm > 0.0) {
            out.bmsHighestDcirDeviationPercent = (highest - out.bmsCellDcirMedianMilliOhm)
                    * 100.0 / out.bmsCellDcirMedianMilliOhm;
        }
    }

    private static boolean allCellsValid(double[] cells) {
        if (cells == null || cells.length < 14) return false;
        for (int i = 0; i < 14; i++) {
            if (!finite(cells[i]) || cells[i] <= 1.5 || cells[i] >= 5.0) return false;
        }
        return true;
    }

    private static double median(List<Double> values) {
        if (values == null || values.isEmpty()) return Double.NaN;
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int middle = sorted.size() / 2;
        return (sorted.size() & 1) == 0
                ? (sorted.get(middle - 1) + sorted.get(middle)) * 0.5
                : sorted.get(middle);
    }

    static boolean parseCandumpLine(String line, ParsedFrame out) {
        if (line == null || out == null) return false;
        int open = line.indexOf('(');
        int close = open >= 0 ? line.indexOf(')', open + 1) : -1;
        int hash = close >= 0 ? line.indexOf('#', close + 1) : -1;
        if (open < 0 || close <= open + 1 || hash <= close + 1) return false;

        int idEnd = hash;
        int idStart = idEnd - 1;
        while (idStart >= 0 && isHex(line.charAt(idStart))) idStart--;
        idStart++;
        if (idStart >= idEnd) return false;

        try {
            double seconds = Double.parseDouble(line.substring(open + 1, close));
            long idLong = Long.parseLong(line.substring(idStart, idEnd), 16);
            if (idLong < 0 || idLong > 0x1FFFFFFFL) return false;
            int dataStart = hash + 1;
            int dataEnd = dataStart;
            while (dataEnd < line.length() && isHex(line.charAt(dataEnd))) dataEnd++;
            int hexLength = dataEnd - dataStart;
            if ((hexLength & 1) != 0 || hexLength > 16) return false;
            byte[] payload = new byte[hexLength / 2];
            for (int i = 0; i < payload.length; i++) {
                int hi = Character.digit(line.charAt(dataStart + i * 2), 16);
                int lo = Character.digit(line.charAt(dataStart + i * 2 + 1), 16);
                if (hi < 0 || lo < 0) return false;
                payload[i] = (byte) ((hi << 4) | lo);
            }
            out.timestampMs = Math.round(seconds * 1000.0);
            out.id = (int) idLong;
            out.payload = payload;
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'A' && c <= 'F') || (c >= 'a' && c <= 'f');
    }

    private static double signal(Dbc dbc, int id, byte[] payload, String name) {
        Dbc.Message message = dbc == null ? null : dbc.message(id);
        Dbc.Signal signal = message == null ? null : message.signal(name);
        return signal == null || payload == null ? Double.NaN : signal.value(payload);
    }

    private static int integer(double value) {
        return finite(value) ? (int) Math.round(value) : -1;
    }

    private static int on(double value) {
        return finite(value) && value >= 1.0 ? 1 : 0;
    }

    private static String driveMode(int value) {
        switch (value) {
            case 0: return "Parked";
            case 2: return "Normal";
            case 3: return "Sport";
            case 4: return "Custom";
            case 5:
            case 10:
            case 13: return "Reverse";
            case 6: return "Eco";
            case 7: return "Hyper";
            default: return "Mode " + value;
        }
    }

    private static double spread(double[] values) {
        if (values == null) return Double.NaN;
        double low = Double.NaN;
        double high = Double.NaN;
        for (double value : values) {
            low = min(low, value);
            high = max(high, value);
        }
        return finite(low) && finite(high) ? high - low : Double.NaN;
    }

    private static void updateFaultEvents(long elapsedMs,
                                          List<Faults.Fault> activeFaults,
                                          Map<String, FaultEvent> faultEventMap,
                                          Set<String> prevActiveIds,
                                          Set<String> currentActiveIds,
                                          Set<String> faultLabels) {
        currentActiveIds.clear();
        if (activeFaults != null) {
            for (Faults.Fault fault : activeFaults) {
                if (fault == null || fault.id == null) continue;
                currentActiveIds.add(fault.id);
                FaultEvent event = faultEventMap.get(fault.id);
                if (event == null) {
                    event = new FaultEvent(fault, elapsedMs);
                    faultEventMap.put(fault.id, event);
                } else {
                    if (!prevActiveIds.contains(fault.id)) {
                        event.occurrences++;
                    }
                    event.lastElapsedMs = Math.max(event.lastElapsedMs, elapsedMs);
                }
                faultLabels.add(event.label());
            }
        }
        prevActiveIds.clear();
        prevActiveIds.addAll(currentActiveIds);
    }

    private static boolean isAllZero(byte[] payload) {
        if (payload == null || payload.length == 0) return true;
        for (byte b : payload) {
            if (b != 0) return false;
        }
        return true;
    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private static double min(double current, double value) {
        if (!finite(value)) return current;
        return !finite(current) || value < current ? value : current;
    }

    private static double max(double current, double value) {
        if (!finite(value)) return current;
        return !finite(current) || value > current ? value : current;
    }

    private static double maxAbs(double current, double value) {
        if (!finite(value)) return current;
        return !finite(current) || Math.abs(value) > Math.abs(current) ? value : current;
    }

    private static double averageFinite(double a, double b) {
        if (finite(a) && finite(b)) return (a + b) * 0.5;
        if (finite(a)) return a;
        return finite(b) ? b : Double.NaN;
    }
}
