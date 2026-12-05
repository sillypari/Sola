package dev.sola;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class ScooterDiscoveryTest {
    @Test
    public void parsesScopedToyboxPingReply() {
        String output = "64 bytes from fe80::382b:7cff:fe06:5da8%wlan0: "
                + "icmp_seq=1 ttl=64 time=1.02 ms\n";

        List<String> addresses = ScooterDiscovery.parsePingAddresses(output, "ap0");

        assertEquals(1, addresses.size());
        assertTrue(addresses.get(0).startsWith("fe80:"));
        assertTrue(addresses.get(0).endsWith("%wlan0"));
    }

    @Test
    public void appliesFallbackScopeWhenPingOmitsIt() {
        String output = "64 bytes from fe80::a8bb:ccff:fedd:eeff: "
                + "icmp_seq=2 ttl=64 time=0.9 ms\n";

        List<String> addresses = ScooterDiscovery.parsePingAddresses(output, "swlan0");

        assertEquals(1, addresses.size());
        assertTrue(addresses.get(0).endsWith("%swlan0"));
    }

    @Test
    public void replacesNumericPingZoneWithKnownInterface() {
        String output = "64 bytes from fe80::1%7: icmp_seq=1 ttl=64 time=1 ms\n";

        List<String> addresses = ScooterDiscovery.parsePingAddresses(output, "wlan0");

        assertEquals(1, addresses.size());
        assertTrue(addresses.get(0).endsWith("%wlan0"));
    }

    @Test
    public void ignoresNonReplyAndNonLinkLocalLines() {
        String output = "PING ff02::1%wlan0 56 data bytes\n"
                + "From fe80::1 icmp_seq=1 Destination unreachable\n"
                + "64 bytes from 2001:db8::1: icmp_seq=2 ttl=64 time=1 ms\n";

        assertTrue(ScooterDiscovery.parsePingAddresses(output, "wlan0").isEmpty());
    }
}
