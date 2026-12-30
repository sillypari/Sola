/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:23B71739B2 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

/**
 * Address handling.
 *
 * <p>The app only ever asks for the scooter's IPv4 address. The scooter's own
 * firewall blocks TCP 50005 and 5555 over IPv4 in customer mode (see
 * docs/03-adb-and-full-access.md), so the real connection has to be IPv6. The
 * IPv6 address is derived from the access point's MAC with EUI-64: a Wi-Fi AP
 * built by Android puts its own MAC into the low 64 bits of its link-local
 * address, so {@code fe80::} + EUI-64 of the BSSID is the address to dial.
 *
 * <p>That relation is exact, not a guess. Measured on the scooter:
 * {@code 3a:2b:7c:06:5d:a8} is {@code fe80::382b:7cff:fe06:5da8}.
 */
public final class Addr {

    private Addr() {
    }

    /** A place to connect to. {@code host} may carry a {@code %scope} suffix. */
    public static final class Target {
        public final String host;
        public final int port;
        public final boolean ipv6;

        public Target(String host, int port, boolean ipv6) {
            this.host = host;
            this.port = port;
            this.ipv6 = ipv6;
        }

        public boolean isLinkLocal() {
            return ipv6 && host.toLowerCase().startsWith("fe80");
        }

        @Override
        public String toString() {
            return ipv6 ? "[" + host + "]:" + port : host + ":" + port;
        }
    }

    /**
     * Normalises whatever the user typed into a host and a port. Accepts
     * {@code 192.168.1.5}, {@code fe80::1}, {@code fe80::1%wlan0},
     * {@code [fe80::1]:50005} and {@code ipv6:fe80::1}.
     */
    public static Target parse(String input, int defaultPort) {
        if (input == null) {
            throw new IllegalArgumentException("no address");
        }
        String s = input.trim();
        if (s.isEmpty()) {
            throw new IllegalArgumentException("no address");
        }
        if (s.regionMatches(true, 0, "ipv6:", 0, 5)) {
            s = s.substring(5).trim();
        }

        int port = defaultPort;
        if (s.startsWith("[")) {
            int end = s.indexOf(']');
            if (end < 0) {
                throw new IllegalArgumentException("unclosed [");
            }
            String rest = s.substring(end + 1).trim();
            s = s.substring(1, end);
            if (rest.startsWith(":")) {
                port = parsePort(rest.substring(1));
            }
        } else if (s.chars().filter(c -> c == ':').count() == 1 && s.indexOf(':') == s.lastIndexOf(':')) {
            int colon = s.indexOf(':');
            port = parsePort(s.substring(colon + 1));
            s = s.substring(0, colon);
        }

        boolean ipv6 = s.chars().filter(c -> c == ':').count() >= 2;
        return new Target(s, port, ipv6);
    }

    // SOLA-PROV:23B71739B2 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    private static int parsePort(String text) {
        try {
            int p = Integer.parseInt(text.trim());
            if (p < 1 || p > 65535) {
                throw new IllegalArgumentException("port out of range: " + text);
            }
            return p;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad port: " + text);
        }
    }

    /** True for a dotted-quad IPv4 literal. */
    public static boolean isIpv4(String text) {
        if (text == null) {
            return false;
        }
        String s = text.trim();
        String[] parts = s.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 3) {
                return false;
            }
            for (int i = 0; i < p.length(); i++) {
                if (!Character.isDigit(p.charAt(i))) {
                    return false;
                }
            }
            if (Integer.parseInt(p) > 255) {
                return false;
            }
        }
        return true;
    }

    /** True for a MAC in colon, dash or bare form. */
    public static boolean isMac(String text) {
        return macBytes(text) != null;
    }

    private static byte[] macBytes(String text) {
        if (text == null) {
            return null;
        }
        String s = text.trim().replace("-", ":").toLowerCase();
        if (s.equals("02:00:00:00:00:00") || s.isEmpty()) {
            return null;   // Android's placeholder for "redacted"
        }
        String[] parts = s.split(":", -1);
        if (parts.length != 6) {
            return null;
        }
        byte[] out = new byte[6];
        for (int i = 0; i < 6; i++) {
            if (parts[i].length() != 2) {
                return null;
            }
            try {
                out[i] = (byte) Integer.parseInt(parts[i], 16);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }

    /**
     * EUI-64 of a MAC, as a bare IPv6 literal: flip the universal/local bit of
     * the first byte, splice {@code ff:fe} into the middle.
     *
     * @return {@code fe80::382b:7cff:fe06:5da8}, or null if the MAC is not a
     *         usable unicast address
     */
    public static String linkLocalFromMac(String mac) {
        byte[] b = macBytes(mac);
        if (b == null) {
            return null;
        }
        if ((b[0] & 0x01) != 0) {
            return null;   // multicast / broadcast group address
        }
        int[] o = new int[8];
        o[0] = (b[0] ^ 0x02) & 0xFF;
        o[1] = b[1] & 0xFF;
        o[2] = b[2] & 0xFF;
        o[3] = 0xFF;
        o[4] = 0xFE;
        o[5] = b[3] & 0xFF;
        o[6] = b[4] & 0xFF;
        o[7] = b[5] & 0xFF;

        StringBuilder sb = new StringBuilder("fe80::");
        for (int i = 0; i < 8; i += 2) {
            int group = (o[i] << 8) | o[i + 1];
            if (i > 0) {
                sb.append(':');
            }
            sb.append(Integer.toHexString(group));
        }
        return sb.toString();
    }

    /**
     * The address to dial for an access point whose MAC is {@code bssid}, seen
     * through interface {@code ifName}. The scope id is required: a link-local
     * address is only meaningful on one interface.
     */
    public static String scopedLinkLocal(String bssid, String ifName) {
        String ll = linkLocalFromMac(bssid);
        if (ll == null) {
            return null;
        }
        if (ifName == null || ifName.isEmpty()) {
            return ll;
        }
        return ll + "%" + ifName;
    }

    /** Compares the first {@code prefixBits} bits of two IPv4 literals. */
    public static boolean sameIpv4Subnet(String a, String b, int prefixBits) {
        if (!isIpv4(a) || !isIpv4(b)) {
            return false;
        }
        long na = ipv4ToLong(a);
        long nb = ipv4ToLong(b);
        int shift = 32 - Math.max(0, Math.min(32, prefixBits));
        return (na >>> shift) == (nb >>> shift);
    }

    public static long ipv4ToLong(String text) {
        String[] parts = text.trim().split("\\.");
        long v = 0;
        for (String p : parts) {
            v = (v << 8) | (Integer.parseInt(p) & 0xFF);
        }
        return v;
    }

    /** "192.168.1.5" -> "192.168.85." ; null when it is not IPv4. */
    public static String ipv4Prefix24(String text) {
        if (!isIpv4(text)) {
            return null;
        }
        return text.trim().substring(0, text.trim().lastIndexOf('.') + 1);
    }

    /** One public global IPv6 address discovered on a scooter interface. */
    public static final class PublicIpv6Candidate {
        public final String address;
        public final String iface;
        public final boolean stable;
        public final boolean wifi;
        public final boolean cellular;
        public final String source;

        public PublicIpv6Candidate(String address, String iface, boolean stable,
                                   boolean wifi, boolean cellular, String source) {
            this.address = address;
            this.iface = iface;
            this.stable = stable;
            this.wifi = wifi;
            this.cellular = cellular;
            this.source = source;
        }

        int priorityRank() {
            if (wifi && stable) return 0;
            if (wifi) return 1;
            if (!cellular && stable) return 2;
            if (!cellular) return 3;
            if (cellular && stable) return 4;
            return 5;
        }
    }

    /** Parsed public IPv6 probe report from {@code ip -6 addr} and {@code dumpsys}. */
    public static final class PublicIpv6Report {
        public final String bestAddress;
        public final java.util.List<PublicIpv6Candidate> candidates;
        public final boolean sawLinkLocalOnly;

        public PublicIpv6Report(String bestAddress,
                                java.util.List<PublicIpv6Candidate> candidates,
                                boolean sawLinkLocalOnly) {
            this.bestAddress = bestAddress;
            this.candidates = candidates;
            this.sawLinkLocalOnly = sawLinkLocalOnly;
        }

        public boolean hasPublicAddress() {
            return !bestAddress.isEmpty();
        }

        public String formattedShellOutput() {
            StringBuilder sb = new StringBuilder();
            if (bestAddress.isEmpty()) {
                sb.append("No public IPv6 found.\n");
                sb.append(sawLinkLocalOnly
                        ? "Only link-local (fe80::) or IPv4 is active.\n"
                        : "No global IPv6 prefix on active interfaces.\n");
                sb.append("Check hotspot APN is IPv4/IPv6 and retry.");
                return sb.toString();
            }
            for (int i = 0; i < candidates.size(); i++) {
                PublicIpv6Candidate c = candidates.get(i);
                if (i > 0) sb.append("\n\n");
                String kind = c.cellular ? "eSIM" : (c.wifi ? "Wi-Fi" : "Interface");
                String ifaceLabel = c.iface.isEmpty() ? c.source : c.iface;
                String detail = c.cellular ? ifaceLabel : ifaceLabel + " · " + (c.stable ? "stable" : "temporary");
                if (i == 0) {
                    sb.append("Primary · ");
                }
                sb.append(kind).append(" (").append(detail).append(")\n");
                sb.append(c.address);
            }
            return sb.toString();
        }
    }

    /** True for routable global unicast IPv6 literals ({@code 2000::/3}, excluding link-local/ULA/loopback). */
    public static boolean isPublicGlobalIpv6(String text) {
        if (text == null) return false;
        String s = text.trim();
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int pct = s.indexOf('%');
        if (pct >= 0) s = s.substring(0, pct);
        if (s.chars().filter(ch -> ch == ':').count() < 2) return false;
        if (s.startsWith(":") || s.contains(".")) return false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9')
                    || (ch >= 'a' && ch <= 'f')
                    || (ch >= 'A' && ch <= 'F');
            if (!hex && ch != ':') return false;
        }
        int colon = s.indexOf(':');
        if (colon <= 0 || colon > 4) return false;
        try {
            int firstHextet = Integer.parseInt(s.substring(0, colon), 16);
            return firstHextet >= 0x2000 && firstHextet <= 0x3FFF;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Parses combined {@code ip -6 addr} and {@code dumpsys connectivity/wifi} output
     * into ranked public IPv6 candidates (preferring stable Wi-Fi over temporary/cellular).
     */
    public static PublicIpv6Report parsePublicIpv6(String rawOutput) {
        java.util.LinkedHashMap<String, PublicIpv6Candidate> byAddr = new java.util.LinkedHashMap<>();
        boolean sawLinkLocal = false;
        if (rawOutput != null && !rawOutput.isEmpty()) {
            String section = "IP";
            String currentIface = "";
            String[] lines = rawOutput.split("\\r?\\n");
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.isEmpty()) continue;
                if (line.startsWith("===IP")) {
                    section = "IP";
                    currentIface = "";
                    continue;
                }
                if (line.startsWith("===CONNECTIVITY")) {
                    section = "CONNECTIVITY";
                    currentIface = "";
                    continue;
                }
                if (line.startsWith("===WIFI")) {
                    section = "WIFI";
                    currentIface = "wlan0";
                    continue;
                }

                if ("IP".equals(section)) {
                    String maybeIface = parseIpLinkInterface(line);
                    if (!maybeIface.isEmpty()) {
                        currentIface = maybeIface;
                        continue;
                    }
                    if (line.startsWith("inet6 ")) {
                        String[] parts = line.split("\\s+");
                        if (parts.length >= 2) {
                            String addr = stripPrefixAndScope(parts[1]);
                            if (addr.toLowerCase(java.util.Locale.ROOT).startsWith("fe80:")) {
                                sawLinkLocal = true;
                            } else if (isPublicGlobalIpv6(addr)) {
                                boolean stable = !line.contains(" temporary") && !line.contains(" deprecated");
                                addCandidate(byAddr, addr, currentIface, stable, "ip");
                            }
                        }
                    }
                } else {
                    int ifaceIdx = line.indexOf("InterfaceName:");
                    if (ifaceIdx >= 0) {
                        String rest = line.substring(ifaceIdx + "InterfaceName:".length()).trim();
                        String[] tokens = rest.split("\\s+");
                        if (tokens.length > 0 && !tokens[0].isEmpty()) {
                            currentIface = tokens[0].trim();
                        }
                    }
                    int laIdx = line.indexOf("LinkAddresses:");
                    if (laIdx >= 0) {
                        String slice = line.substring(laIdx + "LinkAddresses:".length());
                        int closeBracket = slice.indexOf(']');
                        if (closeBracket >= 0) {
                            slice = slice.substring(0, closeBracket);
                        }
                        for (String token : slice.split("[\\s,\\[\\]]+")) {
                            String addr = stripPrefixAndScope(token);
                            if (addr.toLowerCase(java.util.Locale.ROOT).startsWith("fe80:")) {
                                sawLinkLocal = true;
                            } else if (isPublicGlobalIpv6(addr)) {
                                boolean stable = !isEphemeralPattern(addr);
                                addCandidate(byAddr, addr, currentIface, stable, "dumpsys");
                            }
                        }
                    }
                }
            }
        }

        java.util.List<PublicIpv6Candidate> ranked = new java.util.ArrayList<>(byAddr.values());
        ranked.sort((a, b) -> Integer.compare(a.priorityRank(), b.priorityRank()));
        String best = ranked.isEmpty() ? "" : ranked.get(0).address;
        return new PublicIpv6Report(best, java.util.Collections.unmodifiableList(ranked), sawLinkLocal && best.isEmpty());
    }

    private static String parseIpLinkInterface(String line) {
        int c1 = line.indexOf(':');
        if (c1 <= 0) return "";
        for (int i = 0; i < c1; i++) {
            if (!Character.isDigit(line.charAt(i))) return "";
        }
        String rest = line.substring(c1 + 1).trim();
        int c2 = rest.indexOf(':');
        if (c2 <= 0) return "";
        String iface = rest.substring(0, c2).trim();
        int at = iface.indexOf('@');
        return at > 0 ? iface.substring(0, at) : iface;
    }

    private static String stripPrefixAndScope(String token) {
        String s = token == null ? "" : token.trim();
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int pct = s.indexOf('%');
        if (pct >= 0) s = s.substring(0, pct);
        return s;
    }

    private static boolean isEphemeralPattern(String addr) {
        String lower = addr.toLowerCase(java.util.Locale.ROOT);
        return !lower.contains("ff:fe");
    }

    private static void addCandidate(java.util.Map<String, PublicIpv6Candidate> byAddr,
                                     String addr, String iface, boolean stable, String source) {
        String key = addr.toLowerCase(java.util.Locale.ROOT);
        if (byAddr.containsKey(key)) return;
        String lowerIface = iface == null ? "" : iface.trim().toLowerCase(java.util.Locale.ROOT);
        boolean wifi = lowerIface.startsWith("wlan") || lowerIface.startsWith("mlan") || lowerIface.startsWith("ap");
        boolean cellular = lowerIface.startsWith("rmnet") || lowerIface.startsWith("ccmni");
        byAddr.put(key, new PublicIpv6Candidate(addr, iface == null ? "" : iface.trim(),
                stable, wifi, cellular, source));
    }
}
