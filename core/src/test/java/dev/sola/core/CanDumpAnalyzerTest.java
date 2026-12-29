/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:CF61EBC6CB | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// SOLA-PROV:CF61EBC6CB | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
public class CanDumpAnalyzerTest {

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void streamsRideAndFindsRepeatedSeriesSag() throws Exception {
        Dbc dbc = Dbc.parse(database());
        Faults faults = Faults.parse("{\"faults\":[]}");
        File dump = temporary.newFile("ride.log");
        List<String> lines = new ArrayList<>();
        lines.add("# CAN Recording Session");
        lines.add("# Profile: Ride report");
        double time = 1_700_000_000.0;
        for (int sample = 0; sample < 7; sample++) {
            boolean loaded = (sample & 1) == 1;
            int currentRaw = loaded ? 2790 : 2990; // -21 A / -1 A with offset -300.
            int packMv = loaded ? 56_000 : 58_000;
            int normalCellMv = loaded ? 3_980 : 4_000;
            int cell13Mv = loaded ? 3_940 : 4_000;
            lines.add(frame(time + 0.001, 0x140, words(currentRaw, 0, 0, 0)));
            lines.add(frame(time + 0.002, 0x150, words(packMv, 0, 0, 0)));
            lines.add(frame(time + 0.003, 0x1A5, words(normalCellMv, normalCellMv, normalCellMv, normalCellMv)));
            lines.add(frame(time + 0.004, 0x1A6, words(normalCellMv, normalCellMv, normalCellMv, normalCellMv)));
            lines.add(frame(time + 0.005, 0x1A9, words(normalCellMv, normalCellMv, normalCellMv, normalCellMv)));
            lines.add(frame(time + 0.006, 0x1AA, words(cell13Mv, normalCellMv, normalCellMv, 0)));
            time += 1.0;
        }
        Files.write(dump.toPath(), lines, StandardCharsets.UTF_8);

        CanDumpAnalyzer.Session session = CanDumpAnalyzer.analyze(dump, dbc, faults, null);

        assertEquals("Ride report", session.profile);
        assertEquals(42, session.frames);
        assertEquals(6, session.uniqueIds);
        assertTrue(session.points.size() >= 6);
        assertTrue(session.resistanceStepSamples >= 3);
        assertEquals(12, session.highestResistanceCell);
        assertEquals(12, session.mostFrequentLowestCell);
        assertTrue(session.apparentPackResistanceMilliOhm > 90.0);
        assertTrue(session.apparentCellResistanceMilliOhm[12]
                > session.apparentCellResistanceMilliOhm[0]);
    }

    @Test
    public void computesApparentResistanceWhenOverduePointsOccurBetweenFiveSecondCellSweeps() throws Exception {
        Dbc dbc = Dbc.parse(database());
        Faults faults = Faults.parse("{\"faults\":[]}");
        File dump = temporary.newFile("ride_5s_cells.log");
        List<String> lines = new ArrayList<>();
        lines.add("# CAN Recording Session");
        lines.add("# Profile: Ride report");
        double time = 1_700_000_000.0;
        for (int sec = 0; sec < 30; sec++) {
            boolean loaded = ((sec / 5) & 1) == 1;
            int currentRaw = loaded ? 2790 : 2990; // -21 A vs -1 A
            int packMv = loaded ? 56_000 : 58_000;
            int normalCellMv = loaded ? 3_980 : 4_000;
            int cell13Mv = loaded ? 3_940 : 4_000;
            // High-rate current & voltage frames trigger 1s overdue chart points between 5s cell bursts.
            lines.add(frame(time + 0.100, 0x140, words(currentRaw, 0, 0, 0)));
            lines.add(frame(time + 0.105, 0x150, words(packMv, 0, 0, 0)));
            if (sec % 5 == 0) {
                lines.add(frame(time + 0.395, 0x1A5, words(normalCellMv, normalCellMv, normalCellMv, normalCellMv)));
                lines.add(frame(time + 0.396, 0x1A6, words(normalCellMv, normalCellMv, normalCellMv, normalCellMv)));
                lines.add(frame(time + 0.397, 0x1A9, words(normalCellMv, normalCellMv, normalCellMv, normalCellMv)));
                lines.add(frame(time + 0.398, 0x1AA, words(cell13Mv, normalCellMv, normalCellMv, 0)));
            }
            time += 1.0;
        }
        Files.write(dump.toPath(), lines, StandardCharsets.UTF_8);

        CanDumpAnalyzer.Session session = CanDumpAnalyzer.analyze(dump, dbc, faults, null);

        assertTrue("Expected resistance step samples across 5s cell sweeps, got " + session.resistanceStepSamples,
                session.resistanceStepSamples >= 3);
        assertEquals(12, session.highestResistanceCell);
        assertTrue(session.apparentPackResistanceMilliOhm > 90.0);
    }

    @Test
    public void autoClassifiesAChargingCaptureEvenWhenItsProfileSaysRide() throws Exception {
        Dbc dbc = Dbc.parse(database());
        Faults faults = Faults.parse("{\"faults\":[]}");
        File dump = temporary.newFile("ride_recorded_while_charging.log");
        List<String> lines = new ArrayList<>();
        lines.add("# CAN Recording Session");
        lines.add("# Profile: Ride log");
        lines.add("# Intended session: Automatic");
        double time = 1_700_000_000.0;
        for (int second = 0; second < 42; second++) {
            lines.add(frame(time + 0.001, 0x213, new byte[]{1, 0, 0, 0, 0, 0, 0, 0}));
            lines.add(frame(time + 0.002, 0x62D, new byte[]{1, 0, 0, 0, 0, 0, 0, 0}));
            lines.add(frame(time + 0.003, 0x150, words(58_000, 0, 0, 0)));
            lines.add(frame(time + 0.004, 0x140, words(3_100, 0, 0, 0))); // +10 A
            time += 1.0;
        }
        Files.write(dump.toPath(), lines, StandardCharsets.UTF_8);

        CanDumpAnalyzer.Session session = CanDumpAnalyzer.analyze(dump, dbc, faults, null);

        assertEquals("Ride log", session.profile);
        assertEquals("Automatic", session.intendedSession);
        assertTrue(session.hasChargingEvidence());
        assertFalse(session.chargingIntentMismatch());
        assertEquals("Charging", session.sessionKind());
        assertTrue(session.prefersChargingReport());
        assertTrue(session.chargeInputWh > 5.0);
        assertTrue(session.peakChargeKw > 0.5);
        assertTrue(session.averageChargeKw() > 0.5);
    }

    @Test
    public void preservesAChargingIntentAndReportsMissingEvidence() throws Exception {
        Dbc dbc = Dbc.parse(database());
        Faults faults = Faults.parse("{\"faults\":[]}");
        File dump = temporary.newFile("charge_without_activity.log");
        Files.write(dump.toPath(), java.util.Arrays.asList(
                "# CAN Recording Session",
                "# Profile: Ride log",
                "# Intended session: Charging",
                frame(1_700_000_000.0, 0x150, words(58_000, 0, 0, 0))), StandardCharsets.UTF_8);

        CanDumpAnalyzer.Session session = CanDumpAnalyzer.analyze(dump, dbc, faults, null);

        assertEquals("Charging", session.sessionKind());
        assertTrue(session.prefersChargingReport());
        assertTrue(session.chargingIntentMismatch());
    }

    @Test
    public void recognizesLegacyRideFilterChargeFromStationaryInputAndRisingSoc() throws Exception {
        Dbc dbc = Dbc.parse(database());
        Faults faults = Faults.parse("{\"faults\":[]}");
        File dump = temporary.newFile("legacy_ride_charge.log");
        List<String> lines = new ArrayList<>();
        lines.add("# CAN Recording Session");
        lines.add("# Profile: Ride log");
        double time = 1_700_000_000.0;
        for (int second = 0; second < 42; second++) {
            int socHundredths = 2_000 + second * 3; // 20.00% to 21.23%
            lines.add(frame(time + 0.001, 0x120, words(socHundredths, 0, 0, 0)));
            lines.add(frame(time + 0.002, 0x150, words(58_000, 0, 0, 0)));
            lines.add(frame(time + 0.003, 0x140, words(3_100, 0, 0, 0)));
            time += 1.0;
        }
        Files.write(dump.toPath(), lines, StandardCharsets.UTF_8);

        CanDumpAnalyzer.Session session = CanDumpAnalyzer.analyze(dump, dbc, faults, null);

        assertEquals("Charging", session.sessionKind());
        assertTrue(session.chargeInferredFromFlow);
        assertTrue(session.hasChargingEvidence());
        assertTrue(session.chargeInputWh > 5.0);
    }

    @Test
    public void skipsAllZeroMcuPowerOffFramesAndTracksFaultEvents() throws Exception {
        Dbc dbc = Dbc.parse(databaseWithMcuAndFault());
        Faults faults = Faults.parse("{\"faults\":["
                + "{\"id\":\"bmsOverTemp\",\"title\":\"Pack Over-Temp\",\"severity\":\"CRITICAL\",\"component\":\"BMS\"},"
                + "{\"id\":\"vcuWarnFlag\",\"title\":\"VCU Warning\",\"severity\":\"WARNING\",\"component\":\"VCU\"}"
                + "]}");
        File dump = temporary.newFile("ride_mcu_off_and_faults.log");
        List<String> lines = new ArrayList<>();
        lines.add("# CAN Recording Session");
        lines.add("# Profile: Ride log");
        double t = 1_700_000_000.0;
        // 0-2s: warm MCU (42 C) & Motor (55 C)
        for (int s = 0; s < 3; s++) {
            lines.add(frame(t + s, 0x313, new byte[]{20, 0, 0, 0, 42, 55, 0, 0}));
            lines.add(frame(t + s + 0.05, 0x150, words(58_000, 0, 0, 0)));
            lines.add(frame(t + s + 0.1, 0x410, new byte[]{s == 1 ? (byte) 0x02 : 0, 0, 0, 0, 0, 0, 0, 0}));
        }
        // 3-4s: scooter powered off -> all-zero 0x313 frames
        lines.add(frame(t + 3, 0x313, new byte[8]));
        lines.add(frame(t + 3.05, 0x150, words(58_000, 0, 0, 0)));
        lines.add(frame(t + 4, 0x313, new byte[8]));
        lines.add(frame(t + 4.05, 0x150, words(58_000, 0, 0, 0)));
        // 5s: non-zero 0x313 with sudden 0/0 C temperature dropout
        lines.add(frame(t + 5, 0x313, new byte[]{10, 0, 0, 0, 0, 0, 0, 0}));
        lines.add(frame(t + 5.05, 0x410, new byte[]{0x01, 0, 0, 0, 0, 0, 0, 0}));
        // 6s: back to warm 44/57 C, critical cleared, warn fires again
        lines.add(frame(t + 6, 0x313, new byte[]{25, 0, 0, 0, 44, 57, 0, 0}));
        lines.add(frame(t + 6.05, 0x410, new byte[]{0x02, 0, 0, 0, 0, 0, 0, 0}));
        Files.write(dump.toPath(), lines, StandardCharsets.UTF_8);

        CanDumpAnalyzer.Session session = CanDumpAnalyzer.analyze(dump, dbc, faults, null);

        assertEquals(2, session.mcuZeroFramesSkipped);
        assertEquals(1, session.mcuTempZeroDropouts);
        assertEquals(44.0, session.maxMcuC, 0.01);
        assertEquals(57.0, session.maxMotorC, 0.01);
        boolean sawNaNDuringOff = false;
        for (CanDumpAnalyzer.Point p : session.points) {
            if (p.elapsedMs >= 3000L && p.elapsedMs <= 5100L && Double.isNaN(p.mcuC) && Double.isNaN(p.motorC)) {
                sawNaNDuringOff = true;
            }
        }
        assertTrue("Expected NaN MCU/Motor temp during power-off/dropout", sawNaNDuringOff);
        assertEquals(2, session.faultEvents.size());
        assertEquals("CRITICAL", session.faultEvents.get(0).severity);
        assertEquals("bmsOverTemp", session.faultEvents.get(0).id);
        assertEquals("WARNING", session.faultEvents.get(1).severity);
        assertEquals(2, session.faultEvents.get(1).occurrences);
    }

    private static String databaseWithMcuAndFault() {
        return "{\"messages\":["
                + message(0x150, "BMS_Voltage", signal("Bus_Voltage_00", 0, 16, 0.001, 0.0)) + ","
                + message(0x313, "MCU_Speed",
                        signal("Vehicle_speed_in_kmph", 0, 8, 1.0, 0.0) + ","
                        + signal("MCU_Temperatute", 32, 8, 1.0, 0.0) + ","
                        + signal("Motor_Temprature", 40, 8, 1.0, 0.0)) + ","
                + message(0x410, "Test_Faults",
                        signal("BMS_Over_Temp", 0, 1, 1.0, 0.0) + ","
                        + signal("VCU_Warn_Flag", 1, 1, 1.0, 0.0))
                + "]}";
    }

    private static String database() {
        return "{\"messages\":["
                + message(0x120, "BMS_SOC", signal("Pack_SOC_00", 0, 16, 0.01, 0.0)) + ","
                + message(0x140, "BMS_Current", signal("Battery_Current_00", 0, 16, 0.1, -300.0)) + ","
                + message(0x150, "BMS_Voltage", signal("Bus_Voltage_00", 0, 16, 0.001, 0.0)) + ","
                + message(0x213, "Charger_Status", signal("Charger_Status_Signal", 0, 1, 1.0, 0.0)) + ","
                + message(0x62D, "Charger_Plug", signal("Charger_Plugged_In", 0, 1, 1.0, 0.0)
                        + "," + signal("Charger_Connected", 1, 1, 1.0, 0.0)) + ","
                + cellMessage(0x1A5, 1, 4) + ","
                + cellMessage(0x1A6, 5, 4) + ","
                + cellMessage(0x1A9, 9, 4) + ","
                + cellMessage(0x1AA, 13, 2)
                + "]}";
    }

    private static String message(int id, String name, String signals) {
        return String.format(Locale.ROOT,
                "{\"id\":%d,\"name\":\"%s\",\"dlc\":8,\"signals\":[%s]}",
                id, name, signals);
    }

    private static String cellMessage(int id, int first, int count) {
        StringBuilder signals = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) signals.append(',');
            signals.append(signal("Cell_Voltage_Cell_" + (first + i), i * 16, 16, 0.001, 0.0));
        }
        return message(id, "Cells_" + first, signals.toString());
    }

    private static String signal(String name, int start, int length, double scale, double offset) {
        return String.format(Locale.ROOT,
                "{\"name\":\"%s\",\"startbit\":%d,\"bitlength\":%d,"
                        + "\"endianess\":\"intel\",\"signed\":false,"
                        + "\"scaling\":%s,\"offset\":%s,\"units\":\"\"}",
                name, start, length, Double.toString(scale), Double.toString(offset));
    }

    private static String frame(double timestamp, int id, byte[] data) {
        StringBuilder hex = new StringBuilder();
        for (byte value : data) hex.append(String.format(Locale.ROOT, "%02X", value & 0xFF));
        return String.format(Locale.ROOT, "(%.6f) vcan0 %03X#%s", timestamp, id, hex);
    }

    private static byte[] words(int a, int b, int c, int d) {
        int[] words = {a, b, c, d};
        byte[] data = new byte[8];
        for (int i = 0; i < words.length; i++) {
            data[i * 2] = (byte) words[i];
            data[i * 2 + 1] = (byte) (words[i] >>> 8);
        }
        return data;
    }
}
