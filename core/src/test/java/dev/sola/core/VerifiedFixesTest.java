/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 */

package dev.sola.core;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public final class VerifiedFixesTest {

    @Test
    public void chargerModeNamesMatchOfficialConversionTable() {
        Live.Snapshot snap = new Live.Snapshot();
        snap.chargerModeReq = 0; assertEquals("CHARGE DISABLED", snap.chargerModeName());
        snap.chargerModeReq = 1; assertEquals("CC CHARGE", snap.chargerModeName());
        snap.chargerModeReq = 2; assertEquals("CV CHARGE", snap.chargerModeName());
        snap.chargerModeReq = 3; assertEquals("CHARGE COMPLETE", snap.chargerModeName());
        snap.chargerModeReq = 4; assertEquals("CC END", snap.chargerModeName());
        snap.chargerModeReq = 5; assertEquals("CV END", snap.chargerModeName());
        snap.chargerModeReq = 6; assertEquals("BALANCING", snap.chargerModeName());
        snap.chargerModeReq = 7; assertEquals("STANDBY", snap.chargerModeName());
    }

    @Test
    public void livePrefersChargingMode00From0x130WithFallbackTo0x120() throws Exception {
        Path assets = Path.of("../app/src/main/assets");
        Dbc dbc = Dbc.parse(Files.readString(assets.resolve("can_database.json")));
        Live live = new Live(dbc, Faults.parse(Files.readString(assets.resolve("faults.json"))));

        byte[] f120 = new byte[8];
        f120[6] = 0x07; // Charger_Mode_Request = 7 (Standby)
        live.onFrame(new Can.Frame(0x120, 8, f120), 1000L);
        assertEquals(7, live.snapshot().chargerModeReq);
        assertEquals("STANDBY", live.snapshot().chargerModeName());

        byte[] f130 = new byte[8];
        f130[6] = 0x04; // Charging_Mode_00 = 4 (CC End)
        live.onFrame(new Can.Frame(0x130, 8, f130), 1100L);
        assertEquals(4, live.snapshot().chargerModeReq);
        assertEquals("CC END", live.snapshot().chargerModeName());
    }

    @Test
    public void vinDecoderCoversS1xAndRoadsterXPrefixes() {
        String[][] cases = {
                {"P53BB", "Ola S1 X", "Gen 2", "3.0 kWh"},
                {"P53BC", "Ola S1 X", "Gen 2", "2.0 kWh"},
                {"P53BG", "Ola S1 X", "Gen 2", "4.0 kWh"},
                {"P53BU", "Ola S1 X", "Gen 3", "4.0 kWh"},
                {"P53BV", "Ola S1 X", "Gen 3", "3.0 kWh"},
                {"P53BW", "Ola S1 X", "Gen 3", "2.0 kWh"},
                {"P53CD", "Ola Roadster X", "Gen 3", "9.1 kWh"},
                {"P53CE", "Ola Roadster X+ (ABS)", "Gen 3", "4.5 kWh"},
                {"P53CH", "Ola S1 X+ (ABS)", "Gen 3", "4.0 kWh"},
                {"P53CJ", "Ola S1 X+ (non-ABS)", "Gen 3", "4.0 kWh"},
                {"P53CK", "Ola S1 X+ (non-ABS)", "Gen 3", "3.0 kWh"},
                {"P53CL", "Ola S1 X+ (non-ABS)", "Gen 3", "2.0 kWh"},
                {"P53CM", "Ola Roadster X (ABS)", "Gen 3", "3.5 kWh"},
                {"P53CN", "Ola Roadster X (ABS)", "Gen 3", "4.5 kWh"}
        };
        for (String[] c : cases) {
            VinDecoder.Identity id = VinDecoder.decode(c[0] + "000000000000");
            assertNotNull("Expected match for " + c[0], id);
            assertEquals(c[1], id.model);
            assertEquals(c[2], id.generation);
            assertEquals(c[3], id.nominalBattery);
        }
    }

    @Test
    public void liveDecodesEc200VehicleSwAndSecondaryBmsVersions() throws Exception {
        Path assets = Path.of("../app/src/main/assets");
        Dbc dbc = Dbc.parse(Files.readString(assets.resolve("can_database.json")));
        Live live = new Live(dbc, Faults.parse(Files.readString(assets.resolve("faults.json"))));

        byte[] f6ee = new byte[]{14, 0, 12, 5, 3, 1, 0, 0};
        live.onFrame(new Can.Frame(0x6EE, 8, f6ee), 1000L);
        assertEquals("14.00.12", live.snapshot().ec200Fw);
        assertEquals("5.03.01", live.snapshot().vehicleSw);

        byte[] f777 = new byte[]{66, 8, 43, 'B', 0, 0, 0, 0};
        live.onFrame(new Can.Frame(0x777, 8, f777), 1100L);
        assertEquals("66.08.43B", live.snapshot().bmsSecondaryFw);
    }

    @Test
    public void mergedDbcContainsNewGen3AndDebugMessages() throws Exception {
        Path assets = Path.of("../app/src/main/assets");
        Dbc dbc = Dbc.parse(Files.readString(assets.resolve("can_database.json")));
        assertNotNull(dbc.message(0x312));
        assertNotNull(dbc.message(0x316));
        assertNotNull(dbc.message(0x318));
        assertNotNull(dbc.message(0x649));
        assertNotNull(dbc.message(0x661));
        assertNotNull(dbc.message(0x6F1));
        assertNotNull(dbc.message(0x7B5));
        assertNotNull(dbc.message(0x7E8));
        assertNotNull(dbc.message(0x7E9));
        assertNotNull(dbc.message(0x320));
    }

    @Test
    public void parsePublicIpv6PrefersStableWifiAndFallsBackToDumpsys() {
        String ipAndDumpsys = ""
                + "===IP_GLOBAL===\n"
                + "9: rmnet_data0: <UP,LOWER_UP> mtu 1500\n"
                + "    inet6 2001:db8:9::10/64 scope global dynamic mngtmpaddr\n"
                + "29: wlan0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500\n"
                + "    inet6 2001:db8:1::abcd/64 scope global temporary dynamic\n"
                + "    inet6 2001:db8:1::1234/64 scope global dynamic mngtmpaddr\n"
                + "    inet6 fe80::1111:22ff:fe33:4455/64 scope link\n";
        Addr.PublicIpv6Report report = Addr.parsePublicIpv6(ipAndDumpsys);
        assertEquals("2001:db8:1::1234", report.bestAddress);
        assertEquals(3, report.candidates.size());
        org.junit.Assert.assertTrue(report.formattedShellOutput().contains("Primary · Wi-Fi (wlan0 · stable)\n2001:db8:1::1234"));

        String dumpsysOnly = ""
                + "===IP_ALL===\n"
                + "29: wlan0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500\n"
                + "    inet6 fe80::1111:22ff:fe33:4455/64 scope link\n"
                + "===CONNECTIVITY===\n"
                + "InterfaceName: wlan0 LinkAddresses: [ 192.168.43.10/24, fe80::1111:22ff:fe33:4455/64, 2001:db8:2::5678/64 ]\n";
        Addr.PublicIpv6Report fallback = Addr.parsePublicIpv6(dumpsysOnly);
        assertEquals("2001:db8:2::5678", fallback.bestAddress);

        Addr.PublicIpv6Report localOnly = Addr.parsePublicIpv6(
                "===IP_ALL===\n29: wlan0:\n    inet6 fe80::1111:22ff:fe33:4455/64 scope link\n");
        assertEquals("", localOnly.bestAddress);
        org.junit.Assert.assertTrue(localOnly.sawLinkLocalOnly);
    }
}
