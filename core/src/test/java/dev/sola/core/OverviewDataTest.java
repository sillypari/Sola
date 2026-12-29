/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:458A83C054 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public final class OverviewDataTest {
    @Test
    public void calculatesMedianAndKeepsTiedCellExtremes() {
        int[] values = {4106, 4111, 4110, 4107, 4110, 4090, 4104, 4096, 4109, 4108, 4108, 4109, 4085, 4111};
        Live.Snapshot s = new Live.Snapshot();
        for (int i = 0; i < values.length; i++) {
            s.cells[i] = values[i] / 1000.0;
            s.cellAt[i] = 10000;
        }
        CellReadings reading = new CellReadings(s, 10200);
        assertEquals(14, reading.count);
        assertEquals(26, reading.spreadMv());
        assertEquals(57464 / 14.0, reading.meanMv, 0.0);
        assertEquals(4108.0, reading.medianMv, 0.0);
        assertEquals(-23.0, reading.offsetMv(12), 0.0);
        assertEquals("C13", reading.groupsAt(reading.lowMv));
        assertEquals("C02, C14", reading.groupsAt(reading.highMv));
        assertEquals(25, reading.scaleMv);
    }

    @Test
    public void staleAndOutOfWindowGroupsAreExcludedFromOffsets() {
        Live.Snapshot s = new Live.Snapshot();
        s.cells[0] = 4.1;
        s.cells[1] = 4.2;
        s.cells[2] = 3.0;
        s.cellAt[0] = s.cellAt[1] = 10000;
        s.cellAt[2] = 8000;
        s.reportedCellSpreadV = 0.051;
        s.reportedCellSpreadAt = 10000;
        CellReadings reading = new CellReadings(s, 10100);
        assertEquals(2, reading.count);
        assertEquals(100, reading.spreadMv());
        assertTrue(Double.isNaN(reading.offsetMv(2)));
        assertEquals(51, reading.reportedSpreadMv, 0.01);
        reading = new CellReadings(s, 14000);
        assertTrue(reading.hadReadings);
        assertEquals(0, reading.count);
        assertEquals(-1, reading.spreadMv());
        assertTrue(Double.isNaN(reading.reportedSpreadMv));
    }

    @Test
    public void lastKnownCellsStayVisibleDuringSilenceAndPartialRefresh() {
        Live.Snapshot s = new Live.Snapshot();
        s.cells[0] = 4.10;
        s.cells[1] = 4.15;
        s.cells[2] = 4.20;
        s.cellAt[0] = s.cellAt[1] = s.cellAt[2] = 10000;
        CellReadings reading = CellReadings.lastKnown(s, 60000);
        assertEquals(3, reading.count);
        assertEquals(100, reading.spreadMv());
        assertFalse(CellReadings.fresh(reading.spreadAt(), 60000));

        s.cells[2] = 4.18;
        s.cellAt[2] = 60000;
        reading = CellReadings.lastKnown(s, 60000);
        assertEquals(2, reading.count);
        assertEquals(50, reading.spreadMv());
        assertEquals(4125.0, reading.meanMv, 0.0);
        assertEquals(-25.0, reading.offsetFromMeanMv(0), 0.0);
        assertTrue(Double.isNaN(reading.offsetFromMeanMv(2)));
        assertEquals(4180, reading.lastKnownMillivolts(2));
        assertTrue(Double.isNaN(reading.offsetMv(2)));

        s.cellAt[0] = s.cellAt[1] = 60000;
        reading = CellReadings.lastKnown(s, 60000);
        assertEquals(3, reading.count);
        assertEquals(80, reading.spreadMv());
        assertTrue(CellReadings.fresh(reading.spreadAt(), 60000));
    }

    @Test
    // SOLA-PROV:458A83C054 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    public void lastKnownBmsSpreadIsRetainedOnlyWithItsVehicleSnapshot() {
        Live.Snapshot s = new Live.Snapshot();
        s.reportedCellSpreadV = 0.051;
        s.reportedCellSpreadAt = 10000;
        CellReadings reading = CellReadings.lastKnown(s, 60000);
        assertEquals(51, reading.reportedSpreadMv, 0.01);
        assertEquals(10000, reading.spreadAt());
        reading = CellReadings.lastKnown(new Live.Snapshot(), 60000);
        assertTrue(Double.isNaN(reading.reportedSpreadMv));
        assertEquals(0, reading.spreadAt());
    }

    @Test
    public void equalGroupsAndSingleSamplesKeepDistinctStates() {
        Live.Snapshot s = new Live.Snapshot();
        s.cells[0] = s.cells[1] = 4.0;
        s.cellAt[0] = 10000;
        CellReadings reading = new CellReadings(s, 10001);
        assertEquals(1, reading.count);
        assertTrue(Double.isNaN(reading.meanMv));
        assertTrue(Double.isNaN(reading.offsetMv(0)));
        s.cellAt[1] = 10000;
        reading = new CellReadings(s, 10001);
        assertEquals(0, reading.spreadMv());
        assertEquals(0.0, reading.offsetMv(0), 0.0);
    }

    @Test
    public void exactVinSeriesTakePriorityOverBroaderFamilies() {
        VinDecoder.Identity base = VinDecoder.decode("p53ac000000000000");
        assertNotNull(base);
        assertEquals("Ola S1", base.model);
        assertEquals("Gen 1", base.generation);
        assertEquals("3.0 kWh", base.nominalBattery);
        VinDecoder.Identity flagship = VinDecoder.decode("P53CC000000000000");
        assertEquals("Ola S1 Pro+ (4680)", flagship.model);
        assertEquals("Gen 3", flagship.generation);
        assertEquals("5.2 kWh", flagship.nominalBattery);
        assertEquals("Ola S1 family", VinDecoder.decode("P53AD000000000000").model);
        assertNull(VinDecoder.decode("P53CC"));
        assertNull(VinDecoder.decode("ZZXXX000000000000"));
    }

    @Test
    public void handlebarPressSurvivesAReleaseBetweenUiTicks() throws Exception {
        Live live = loadLive();
        live.onFrame(new Can.Frame(0x6AC, 8, new byte[]{4, 0, 0, 0, 0, 0, 0, 0}));
        long pressed = live.handlebarPressedAtMs("Left_Indicator");
        assertTrue(pressed > 0);
        live.onFrame(new Can.Frame(0x6AC, 8, new byte[8]));
        assertEquals(0.0, live.value("Left_Indicator"), 0.0);
        assertEquals(pressed, live.handlebarPressedAtMs("Left_Indicator"));
        live.reset();
        assertEquals(0, live.handlebarPressedAtMs("Left_Indicator"));
    }

    @Test
    public void convertsSignedBatteryPowerLimitsFromWatts() throws Exception {
        Live live = loadLive();
        live.onFrame(new Can.Frame(0x121, 8, new byte[]{0, 0, 0, 0, 25, 0, 0x45, (byte) 0x9E}));
        assertEquals(-9.483, live.snapshot().maxDischargePower, 0.001);
        assertEquals(0.025, live.snapshot().maxRegenPower, 0.001);
    }

    @Test
    public void preservesHundredthAmpBatteryCurrentAndLimits() throws Exception {
        Live live = loadLive();
        live.onFrame(new Can.Frame(0x140, 8, new byte[]{0, 0, 0, 0, 0x02, 0x7A, 0, 0}));
        assertEquals(12.34, live.snapshot().packA, 0.0001);

        live.onFrame(new Can.Frame(0x121, 8,
                new byte[]{0x15, 0x03, 0x79, (byte) 0xCC, 0, 0, 0, 0}));
        assertEquals(7.89, live.snapshot().maxChargeCurrent, 0.0001);
        assertEquals(123.45, live.snapshot().maxDischargeCurrent, 0.0001);
    }

    @Test
    public void decodesBcmLockEnumWithoutTreatingFailuresAsUnlocked() throws Exception {
        Live live = loadLive();
        live.onFrame(new Can.Frame(0x144, 8, new byte[]{1, 0, 0, 0, 0, 0, 0, 0}));
        assertEquals(1, live.snapshot().unlocked);

        live.onFrame(new Can.Frame(0x144, 8, new byte[]{3, 0, 0, 0, 0, 0, 0, 0}));
        assertEquals(0, live.snapshot().unlocked);

        live.onFrame(new Can.Frame(0x144, 8, new byte[]{2, 0, 0, 0, 0, 0, 0, 0}));
        assertEquals(-1, live.snapshot().unlocked);
    }

    @Test
    public void canSnapshotDoesNotTreat1AaAverageAsFifteenthCell() {
        Can.Snapshot snapshot = new Can.Snapshot();
        snapshot.apply(new Can.Frame(0x1AA, 8, new byte[]{
                (byte) 0x90, 0x0E, (byte) 0xFA, 0x0E,
                (byte) 0xEA, 0x0E, 0, 0
        }));

        assertEquals(14, snapshot.cells.length);
        assertEquals(3728.0, snapshot.cells[12], 0.0);
        assertEquals(3834.0, snapshot.cells[13], 0.0);
        assertEquals(2, snapshot.cellCount());
    }

    @Test
    public void decodesResetHistoryAndObservedDiagnosticRequests() throws Exception {
        Live live = loadLive();
        live.onFrame(new Can.Frame(0x7D6, 8,
                new byte[]{(byte) 0x82, 0, 0, 0x28, 0x01, 0, 0, 0x03}));
        live.onFrame(new Can.Frame(0x7D7, 8,
                new byte[]{1, 0, 0, 0, 0, 0, 0, 0}));
        live.onFrame(new Can.Frame(0x7E6, 8,
                new byte[]{0, 0x04, 0, (byte) 0xF2, 0x0F, 0, 0, 0}));
        live.onFrame(new Can.Frame(0x786, 8,
                new byte[]{0x02, 0x3E, (byte) 0x80, 0, 0, 0, 0, 0}));
        live.onFrame(new Can.Frame(0x78E, 8,
                new byte[]{0x02, 0x3E, (byte) 0x80, 0, 0, 0, 0, 0}));

        Live.Snapshot snapshot = live.snapshot();
        assertEquals(296, snapshot.vcuResetCounter);
        assertEquals("LVD POR", snapshot.vcuResetFlags);
        assertEquals(3, snapshot.vcuMemoryLeakage);
        assertEquals(1, snapshot.vcuStackOverflow);
        assertEquals(4082, snapshot.bmsResetCounter);
        assertEquals("SW", snapshot.bmsResetFlags);
        assertEquals(0x3E, snapshot.vcuDiagnosticRequestSid);
        assertEquals(0x3E, snapshot.bmsDiagnosticRequestSid);
        assertTrue(snapshot.vcuDiagnosticRequestAt > 0);
        assertTrue(snapshot.bmsDiagnosticRequestAt > 0);
    }

    @Test
    public void asleepTrickleAndStaticVersionFramesDoNotKeepTelemetryFresh() throws Exception {
        Live live = loadLive();
        long t0 = 100_000L;
        // Background telematics + static ECU/OS/version + UDS echo + all-zero 0x313
        live.onFrame(new Can.Frame(0x6D2, 8, new byte[8]), t0);
        live.onFrame(new Can.Frame(0x634, 8, new byte[]{5, 0, 1, 0, 0, 0, 0, 0}), t0 + 100);
        live.onFrame(new Can.Frame(0x635, 8, new byte[]{1, 2, 3, 0, 0, 0, 0, 0}), t0 + 200);
        live.onFrame(new Can.Frame(0x679, 8, new byte[]{4, 0, 1, 0, 0, 0, 0, 0}), t0 + 300);
        live.onFrame(new Can.Frame(0x7B0, 8, new byte[]{0x02, 0x7E, 0x00, 0, 0, 0, 0, 0}), t0 + 400);
        live.onFrame(new Can.Frame(0x313, 8, new byte[8]), t0 + 500);
        assertTrue(live.snapshot().vehicleStale(t0 + 1000, 6000));

        // Real live battery frame wakes vehicleAt
        live.onFrame(new Can.Frame(0x150, 8, new byte[]{0, 0, 0, 0, 0, 0, 0, 0}), t0 + 1000);
        assertFalse(live.snapshot().vehicleStale(t0 + 2000, 6000));

        // Only background frames arrive for 7s -> becomes stale again
        live.onFrame(new Can.Frame(0x634, 8, new byte[]{5, 0, 1, 0, 0, 0, 0, 0}), t0 + 8000);
        assertTrue(live.snapshot().vehicleStale(t0 + 8000, 6000));
    }

    private static Live loadLive() throws Exception {
        Path assets = Path.of("../app/src/main/assets");
        Dbc dbc = Dbc.parse(Files.readString(assets.resolve("can_database.json")));
        return new Live(dbc, Faults.parse("{}"));
    }
}
