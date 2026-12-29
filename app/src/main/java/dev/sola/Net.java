/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:36C4ADF6A8 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import dev.sola.core.Addr;
import dev.sola.core.Rpc;

/**
 * Turns the IPv4 address the user typed into a working IPv6 connection.
 *
 * <p>Why bother: the scooter's own init script drops TCP 50005 and 5555 over
 * IPv4 when it is in customer mode (docs/03-adb-and-full-access.md). That rule
 * is IPv4 only, so IPv6 keeps working in every mode. A session that starts on
 * IPv4 therefore dies the moment the user switches to Customer, which is
 * exactly when this app is most useful.
 *
 * <p>There are three ways to learn the scooter's IPv6 address, tried in order:
 *
 * <ol>
 *   <li><b>We are the scooter.</b> The typed IPv4 belongs to one of this
 *       device's own interfaces, so dial this device's own link-local address.
 *       (This is the case when the APK is installed on the dash itself.)</li>
 *   <li><b>We are on the scooter's own access point.</b> The scooter derives
 *       its link-local address from its MAC with EUI-64, and Android reports
 *       that MAC as the BSSID of the network we joined.</li>
 *   <li><b>We are on a normal network the scooter also joined.</b> The BSSID is
 *       then the router's, so instead read the scooter's MAC out of the ARP
 *       table for the IPv4 we typed, and run EUI-64 on that.</li>
 * </ol>
 *
 * <p>If all three fail the app falls back to plain IPv4 and says so. Mode
 * switching is disabled on that path, because switching to Customer would cut
 * the connection the app is using.
 */
public final class Net {

    private Net() {
    }

    static boolean hasWifiConnection(Context context) {
        return wifiInterface(context) != null;
    }

    static String connectedHotspotAddress(Context context) {
        String iface = wifiInterface(context);
        return iface == null ? null : Addr.scopedLinkLocal(bssid(context), iface);
    }

    private static String wifiInterface(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        if (manager == null) return null;
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
            if (capabilities == null || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            LinkProperties properties = manager.getLinkProperties(network);
            if (properties != null && properties.getInterfaceName() != null) return properties.getInterfaceName();
        }
        return null;
    }

    public static final class Result {
        // SOLA-PROV:36C4ADF6A8 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
        public final Rpc rpc;
        public final Addr.Target target;
        public final boolean ipv6;
        public final String note;

        Result(Rpc rpc, Addr.Target target, boolean ipv6, String note) {
            this.rpc = rpc;
            this.target = target;
            this.ipv6 = ipv6;
            this.note = note;
        }
    }

    public static Result connect(Context context, String typed, long timeoutMs) {
        String input = typed == null ? "" : typed.trim();
        if (input.isEmpty()) {
            throw new IllegalArgumentException("Type the scooter's IPv4 address first.");
        }

        LinkProperties lp = linkProperties(context);
        String ifName = findBestInterface(context);
        List<String> tried = new ArrayList<>();
        String failure = null;

        // Escape hatch for testing: an IPv6 literal is accepted as typed.
        if (input.contains(":") && !Addr.isMac(input)) {
            Addr.Target target = Addr.parse(input, Rpc.DEFAULT_PORT);
            if (target.isLinkLocal() && !target.host.contains("%") && ifName != null && !ifName.isEmpty()) {
                target = new Addr.Target(target.host + "%" + ifName, target.port, true);
            }
            return new Result(Rpc.open(target, timeoutMs), target, true, "IPv6 as typed");
        }

        // Direct MAC address entry (e.g. E8:97:9A:FE:A5:76 or E8-97-9A-FE-A5-76)
        if (Addr.isMac(input)) {
            String fromMac = Addr.scopedLinkLocal(input, ifName);
            if (fromMac != null) {
                Addr.Target target = new Addr.Target(fromMac, Rpc.DEFAULT_PORT, true);
                try {
                    Rpc rpc = Rpc.open(target, timeoutMs);
                    return new Result(rpc, target, true, "derived from typed MAC address");
                } catch (RuntimeException e) {
                    tried.add(fromMac);
                    failure = e.getMessage();
                }
            }
        }

        if (!Addr.isIpv4(input)) {
            throw new IllegalArgumentException("Enter the scooter's IPv4 or MAC address: " + input);
        }

        boolean onSubnet = onSameSubnet(lp, input);

        // 1. Running on the scooter itself: the typed address is our own, so
        //    there is no network hop at all. ::1 rather than 127.0.0.1, because
        //    customer mode drops port 50005 over IPv4 and IPv6 is never filtered.
        if (isOwnIpv4(input)) {
            Addr.Target target = new Addr.Target("::1", Rpc.DEFAULT_PORT, true);
            try {
                Rpc rpc = Rpc.open(target, timeoutMs);
                return new Result(rpc, target, true,
                        "running on the scooter — dialled its own loopback");
            } catch (RuntimeException e) {
                tried.add("::1");
                failure = e.getMessage();
            }
        }

        // 2. FAST-PATH: mDNS discovery over UDP 5353 directly to the typed IPv4.
        //    MoveOS runs Android mdnsd which advertises _adb._tcp.local.
        //    Responds in ~15 ms with the scooter's fe80:: IPv6 link-local address.
        //    We query this first so we never waste seconds attempting to dial
        //    the home router's BSSID on port 50005.
        String fromMdns = mdnsIpv6(input, ifName);
        if (fromMdns != null && !tried.contains(fromMdns)) {
            Addr.Target target = new Addr.Target(fromMdns, Rpc.DEFAULT_PORT, true);
            try {
                Rpc rpc = Rpc.open(target, timeoutMs);
                return new Result(rpc, target, true, "resolved automatically via mDNS");
            } catch (RuntimeException e) {
                tried.add(fromMdns);
                failure = e.getMessage();
            }
        }

        // 3. Joined to the scooter's own access point: BSSID is the scooter.
        String bssid = bssid(context);
        String fromBssid = Addr.scopedLinkLocal(bssid, ifName);
        if (fromBssid != null && !tried.contains(fromBssid)) {
            Addr.Target target = new Addr.Target(fromBssid, Rpc.DEFAULT_PORT, true);
            try {
                Rpc rpc = Rpc.open(target, timeoutMs);
                String note = onSubnet ? "derived from the Wi-Fi BSSID"
                        : "derived from the Wi-Fi BSSID (the IPv4 you typed is on another subnet)";
                return new Result(rpc, target, true, note);
            } catch (RuntimeException e) {
                tried.add(fromBssid);
                failure = e.getMessage();
            }
        }

        // 4. Plain network: look the scooter's MAC up in the ARP table.
        String fromArp = Addr.scopedLinkLocal(arpMac(input, ifName), ifName);
        if (fromArp != null && !tried.contains(fromArp)) {
            Addr.Target target = new Addr.Target(fromArp, Rpc.DEFAULT_PORT, true);
            try {
                Rpc rpc = Rpc.open(target, timeoutMs);
                return new Result(rpc, target, true, "derived from the ARP entry for " + input);
            } catch (RuntimeException e) {
                tried.add(fromArp);
                failure = e.getMessage();
            }
        }

        // 5. Fallback: plain IPv4. Works while the scooter is not in customer mode.
        Addr.Target target = new Addr.Target(input, Rpc.DEFAULT_PORT, false);
        try {
            Rpc rpc = Rpc.open(target, timeoutMs);
            return new Result(rpc, target, false,
                    "IPv4 fallback — mode switching is disabled on this path");
        } catch (RuntimeException e) {
            StringBuilder hint = new StringBuilder();
            if (tried.isEmpty()) {
                hint.append("Could not work out an IPv6 address for it: ")
                        .append(bssid == null ? "no mDNS response, no BSSID, and no ARP entry" : "no mDNS response and no ARP entry")
                        .append(".");
            } else {
                hint.append("Tried ");
                for (int i = 0; i < tried.size(); i++) {
                    hint.append(i == 0 ? "" : ", ").append(tried.get(i));
                }
                hint.append('.');
            }
            throw new IllegalStateException(
                    "Cannot reach the scooter.\n" + hint + "\n"
                            + "Is it awake, and are you on its hotspot or the same Wi-Fi?\n"
                            + (failure == null ? "" : failure), e);
        }
    }

    // ------------------------------------------------------------- discovery

    /**
     * True when {@code typed} is one of this device's own IPv4 addresses, which
     * means the scooter we are talking to is the device running this app.
     */
    public static boolean isOwnIpv4(String typed) {
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp()) {
                    continue;
                }
                for (InetAddress a : Collections.list(nif.getInetAddresses())) {
                    if (a instanceof Inet4Address && typed.equals(a.getHostAddress())) {
                        return true;
                    }
                }
            }
        } catch (SocketException ignored) {
            // No interfaces readable: fall through to the other paths.
        }
        return false;
    }

    /**
     * Resolves the best network interface for scoping IPv6 link-local addresses.
     * When cellular data is on and personal hotspot is active, LinkProperties
     * returns cellular (e.g. rmnet0) or null. In that case, we search for the
     * active hotspot or Wi-Fi interface (ap*, swlan*, softap*, wlan*).
     */
    private static String findBestInterface(Context context) {
        LinkProperties lp = linkProperties(context);
        String ifName = lp == null ? null : lp.getInterfaceName();
        if (ifName != null && !ifName.isEmpty()) {
            String lower = ifName.toLowerCase(Locale.ROOT);
            if (!lower.startsWith("rmnet") && !lower.startsWith("pdp") &&
                    !lower.startsWith("dummy") && !lower.startsWith("lo")) {
                return ifName;
            }
        }
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) {
                    continue;
                }
                String name = nif.getName().toLowerCase(Locale.ROOT);
                if (name.startsWith("ap") || name.startsWith("swlan") ||
                        name.startsWith("softap") || name.startsWith("wlan")) {
                    return nif.getName();
                }
            }
        } catch (SocketException ignored) {
        }
        return ifName;
    }

    /** The MAC the kernel has for {@code ipv4}, or null. */
    private static String arpMac(String ipv4, String ifName) {
        // 1. Try /proc/net/arp (standard on Android 9 and older, or rooted environments)
        try (BufferedReader in = new BufferedReader(new FileReader("/proc/net/arp"))) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] f = line.trim().split("\\s+");
                if (f.length < 6 || !ipv4.equals(f[0])) {
                    continue;
                }
                // Flags 0x2 means the entry is complete; 0x0 is a placeholder.
                if (!"0x2".equalsIgnoreCase(f[2])) {
                    continue;
                }
                if (ifName != null && !ifName.isEmpty() && !ifName.equals(f[5])) {
                    continue;
                }
                String mac = f[3].toUpperCase(Locale.ROOT);
                if (Addr.isMac(mac) && !"00:00:00:00:00:00".equals(mac)) {
                    return mac;
                }
            }
        } catch (IOException ignored) {
            // Android 10 and later restrict /proc/net/arp to non-root apps
        }

        // 2. Fallback: inspect 'ip neigh' table (works on unprivileged Android 10+)
        try {
            Process process = Runtime.getRuntime().exec(new String[]{"ip", "neigh"});
            try (BufferedReader in = new BufferedReader(new java.io.InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = in.readLine()) != null) {
                    String[] f = line.trim().split("\\s+");
                    if (f.length >= 5 && ipv4.equals(f[0])) {
                        for (int i = 1; i < f.length - 1; i++) {
                            if ("lladdr".equalsIgnoreCase(f[i])) {
                                String mac = f[i + 1].toUpperCase(Locale.ROOT);
                                if (Addr.isMac(mac) && !"00:00:00:00:00:00".equals(mac)) {
                                    return mac;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        return null;
    }

    /**
     * Resolves the scooter's link-local IPv6 address by querying its open mDNS
     * daemon on UDP 5353 over IPv4.
     * MoveOS runs Android's mdnsd which advertises _adb._tcp.local with AAAA records.
     * UDP 5353 is never blocked by Customer Mode, and standard UDP datagrams
     * work across Android 10-15 without root or special permissions.
     */
    public static String mdnsIpv6(String ipv4, String ifName) {
        if (!Addr.isIpv4(ipv4)) {
            return null;
        }
        // mDNS query for _adb._tcp.local (Type: PTR = 12, Class: IN = 1)
        byte[] query = new byte[] {
            0x00, 0x00, // Transaction ID
            0x00, 0x00, // Flags: Standard query
            0x00, 0x01, // Questions: 1
            0x00, 0x00, // Answer RRs: 0
            0x00, 0x00, // Authority RRs: 0
            0x00, 0x00, // Additional RRs: 0
            0x04, '_', 'a', 'd', 'b',
            0x04, '_', 't', 'c', 'p',
            0x05, 'l', 'o', 'c', 'a', 'l',
            0x00,       // End of name
            0x00, 0x0C, // Type: PTR (12)
            0x00, 0x01  // Class: IN (1)
        };

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(600);
            InetAddress dest = InetAddress.getByName(ipv4);
            DatagramPacket packet = new DatagramPacket(query, query.length, dest, 5353);
            socket.send(packet);

            byte[] buf = new byte[2048];
            DatagramPacket reply = new DatagramPacket(buf, buf.length);
            socket.receive(reply);
            int len = reply.getLength();

            // Search for AAAA record: Type 0x001C, Class 0x0001
            for (int i = 0; i <= len - 26; i++) {
                if (buf[i] == 0x00 && buf[i + 1] == 0x1C && buf[i + 2] == 0x00 && buf[i + 3] == 0x01) {
                    int rdLen = ((buf[i + 8] & 0xFF) << 8) | (buf[i + 9] & 0xFF);
                    if (rdLen == 16 && (i + 10 + 16) <= len) {
                        byte[] ipBytes = new byte[16];
                        System.arraycopy(buf, i + 10, ipBytes, 0, 16);
                        // Link-local prefix: fe80:: (0xFE, 0x80)
                        if ((ipBytes[0] & 0xFF) == 0xFE && (ipBytes[1] & 0xC0) == 0x80) {
                            InetAddress addr = InetAddress.getByAddress(ipBytes);
                            String host = addr.getHostAddress();
                            if (host != null) {
                                if (host.contains("%")) {
                                    host = host.substring(0, host.indexOf('%'));
                                }
                                return (ifName != null && !ifName.isEmpty()) ? host + "%" + ifName : host;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Socket timeout or packet dropped
        }
        return null;
    }

    // ------------------------------------------------------------- utilities

    private static LinkProperties linkProperties(Context context) {
        ConnectivityManager cm =
                (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return null;
        }
        Network network = cm.getActiveNetwork();
        return network == null ? null : cm.getLinkProperties(network);
    }

    /** True when the typed address shares a subnet with one of our own. */
    private static boolean onSameSubnet(LinkProperties lp, String typed) {
        if (lp == null) {
            return false;
        }
        for (LinkAddress la : lp.getLinkAddresses()) {
            InetAddress a = la.getAddress();
            if (a instanceof Inet4Address) {
                if (Addr.sameIpv4Subnet(a.getHostAddress(), typed, la.getPrefixLength())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The MAC of the access point we are joined to, or null. */
    @SuppressWarnings("deprecation")
    private static String bssid(Context context) {
        try {
            WifiManager wm = (WifiManager) context.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm == null) {
                return null;
            }
            WifiInfo info = wm.getConnectionInfo();
            if (info == null) {
                return null;
            }
            String mac = info.getBSSID();
            if ("02:00:00:00:00:00".equalsIgnoreCase(mac) || "00:00:00:00:00:00".equalsIgnoreCase(mac)) return null;
            return Addr.isMac(mac) ? mac : null;
        } catch (SecurityException e) {
            return null;
        }
    }

    /** Our own IPv4 on the current network, for the status line. */
    public static String ourIpv4(Context context) {
        LinkProperties lp = linkProperties(context);
        if (lp == null) {
            return "";
        }
        for (LinkAddress la : lp.getLinkAddresses()) {
            InetAddress a = la.getAddress();
            if (a instanceof Inet4Address) {
                return a.getHostAddress();
            }
        }
        return "";
    }
}
