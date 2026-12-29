/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:761E7FA8FF | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.util.Arrays;
import java.util.Locale;

/** Comparable 14S cell voltages at the precision used in the UI. */
public final class CellReadings {
    // SOLA-PROV:761E7FA8FF | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    public static final int GROUPS = 14;
    public static final long MAX_AGE_MS = 3500;
    private static final long COHERENCE_MS = 1500;
    private static final int[] SCALES_MV = {25, 50, 100, 250, 500, 1000, 2000, 4000};
    private final int[] voltages = new int[GROUPS];
    private final int[] lastKnownVoltages = new int[GROUPS];
    public final int count;
    public final int lowMv;
    public final int highMv;
    public final double medianMv;
    public final double meanMv;
    public final int scaleMv;
    public final boolean hadReadings;
    public final double reportedSpreadMv;
    private final long sampleAt;
    private final long reportedAt;

    public CellReadings(Live.Snapshot snapshot, long now) {
        this(snapshot, now, false);
    }

    /** Uses readings retained by the current scooter session when the stream goes quiet. */
    public static CellReadings lastKnown(Live.Snapshot snapshot, long now) {
        return new CellReadings(snapshot, now, true);
    }

    private CellReadings(Live.Snapshot snapshot, long now, boolean retain) {
        long newest = 0;
        boolean hasReadings = false;
        for (int i = 0; i < GROUPS; i++) {
            double voltage = snapshot.cells[i];
            long at = snapshot.cellAt[i];
            if (!(voltage > 1.5 && voltage < 5.0) || at <= 0 || at > now) continue;
            hasReadings = true;
            lastKnownVoltages[i] = (int) Math.round(voltage * 1000);
            if (retain || fresh(at, now)) newest = Math.max(newest, at);
        }
        if (retain) newest = comparableSampleEnd(snapshot, newest);
        long oldest = newest;
        int[] sorted = new int[GROUPS];
        int available = 0;
        int sumMv = 0;
        for (int i = 0; i < GROUPS; i++) {
            long at = snapshot.cellAt[i];
            int mv = lastKnownVoltages[i];
            if (mv > 0 && at <= newest && newest - at <= COHERENCE_MS && (retain || fresh(at, now))) {
                voltages[i] = mv;
                sorted[available++] = mv;
                sumMv += mv;
                oldest = Math.min(oldest, at);
            }
        }
        sampleAt = oldest;
        count = available;
        meanMv = count >= 2 ? (double) sumMv / count : Double.NaN;
        hadReadings = hasReadings;
        if (count >= 2) {
            Arrays.sort(sorted, 0, count);
            lowMv = sorted[0];
            highMv = sorted[count - 1];
            medianMv = (sorted[(count - 1) / 2] + sorted[count / 2]) / 2.0;
        } else {
            lowMv = 0;
            highMv = 0;
            medianMv = Double.NaN;
        }
        double offset = Math.max(medianMv - lowMv, highMv - medianMv);
        int scale = SCALES_MV[0];
        for (int step : SCALES_MV) {
            scale = step;
            if (!(offset > step)) break;
        }
        scaleMv = scale;
        reportedAt = snapshot.reportedCellSpreadAt;
        boolean hasReport = retain ? reportedAt > 0 && reportedAt <= now : fresh(reportedAt, now);
        reportedSpreadMv = hasReport && Double.isFinite(snapshot.reportedCellSpreadV)
                && snapshot.reportedCellSpreadV >= 0 ? snapshot.reportedCellSpreadV * 1000 : Double.NaN;
    }

    private long comparableSampleEnd(Live.Snapshot snapshot, long newest) {
        long previous = 0;
        int groups = 0;
        for (int i = 0; i < GROUPS; i++) {
            if (lastKnownVoltages[i] == 0) continue;
            long at = snapshot.cellAt[i];
            if (newest - at <= COHERENCE_MS) groups++;
            else previous = Math.max(previous, at);
        }
        if (groups >= 2 || previous == 0) return newest;
        int previousGroups = 0;
        for (int i = 0; i < GROUPS; i++) {
            long at = snapshot.cellAt[i];
            if (lastKnownVoltages[i] > 0 && at <= previous && previous - at <= COHERENCE_MS
                    && ++previousGroups >= 2) return previous;
        }
        return newest;
    }

    public static boolean fresh(long at, long now) {
        return at > 0 && at <= now && now - at <= MAX_AGE_MS;
    }

    public int millivolts(int index) {
        return voltages[index];
    }

    public int lastKnownMillivolts(int index) {
        return lastKnownVoltages[index];
    }

    public long spreadAt() {
        if (count >= 2) return sampleAt;
        return Double.isFinite(reportedSpreadMv) ? reportedAt : 0;
    }

    public double offsetMv(int index) {
        return voltages[index] == 0 ? Double.NaN : voltages[index] - medianMv;
    }

    public double offsetFromMeanMv(int index) {
        return voltages[index] == 0 ? Double.NaN : voltages[index] - meanMv;
    }

    public int spreadMv() {
        return count >= 2 ? highMv - lowMv : -1;
    }

    public String groupsAt(int mv) {
        if (mv <= 0) return "";
        StringBuilder groups = new StringBuilder();
        for (int i = 0; i < GROUPS; i++) {
            if (voltages[i] != mv) continue;
            if (groups.length() > 0) groups.append(", ");
            groups.append(String.format(Locale.ROOT, "C%02d", i + 1));
        }
        return groups.toString();
    }
}
