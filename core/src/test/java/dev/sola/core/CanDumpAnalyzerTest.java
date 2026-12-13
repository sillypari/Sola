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
import static org.junit.Assert.assertTrue;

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

    private static String database() {
        return "{\"messages\":["
                + message(0x140, "BMS_Current", signal("Battery_Current_00", 0, 16, 0.1, -300.0)) + ","
                + message(0x150, "BMS_Voltage", signal("Bus_Voltage_00", 0, 16, 0.001, 0.0)) + ","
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
