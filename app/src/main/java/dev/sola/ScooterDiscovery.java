/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:57F21193F9 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import dev.sola.core.Addr;
import dev.sola.core.HotspotScanner;
import dev.sola.core.Rpc;

/** Discovers the scooter on both customer-mode IPv6 and service-mode IPv4 networks. */
final class ScooterDiscovery {
    interface Callback {
        void onFound(String address);
        void onComplete(boolean found);
    }

    // SOLA-PROV:57F21193F9 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    private static final int PORT = Rpc.DEFAULT_PORT;
    private static final int PORT_TIMEOUT_MS = 850;
    private static final int MAX_NEIGHBORS = 96;

    private ScooterDiscovery() {
    }

    static void discover(Context context, Callback callback, BooleanSupplier cancelled) {
        Context app = context.getApplicationContext();
        new Thread(() -> discoverIpv6ThenIpv4(app, callback, cancelled),
                "sola-scooter-discovery").start();
    }

    private static void discoverIpv6ThenIpv4(Context context, Callback callback,
                                               BooleanSupplier cancelled) {
        WifiManager.MulticastLock multicastLock = acquireMulticastLock(context);
        try {
            Set<String> interfaces = activeLocalInterfaces(context);
            Map<String, Candidate> candidates = new LinkedHashMap<>();

            addNeighborTableCandidates(candidates, interfaces);
            String found = probeCandidates(candidates.values(), cancelled);

            if (found == null && !cancelled.getAsBoolean() && !interfaces.isEmpty()) {
                addMulticastPingCandidates(candidates, interfaces, cancelled);
                // The ping also populates the kernel neighbor table on devices whose
                // ping output omits the scope or uses a vendor-specific format.
                addNeighborTableCandidates(candidates, interfaces);
                found = probeCandidates(candidates.values(), cancelled);
            }

            if (found != null && !cancelled.getAsBoolean()) {
                if (callback != null) {
                    callback.onFound(found);
                    callback.onComplete(true);
                }
                return;
            }
        } finally {
            releaseMulticastLock(multicastLock);
        }

        if (!cancelled.getAsBoolean()) {
            HotspotScanner.discoverScooter(new HotspotScanner.ScanCallback() {
                @Override public void onProgress(int scanned, int total) {
                    // IPv4 is the final compatibility fallback; the dialog stays indeterminate.
                }

                @Override public void onFound(String ipAddress) {
                    if (callback != null) callback.onFound(ipAddress);
                }

                @Override public void onComplete(boolean found) {
                    if (callback != null) callback.onComplete(found);
                }
            }, cancelled);
        }
    }

    private static WifiManager.MulticastLock acquireMulticastLock(Context context) {
        try {
            WifiManager manager = context.getSystemService(WifiManager.class);
            if (manager == null) return null;
            WifiManager.MulticastLock lock = manager.createMulticastLock("SolaScooterDiscovery");
            lock.setReferenceCounted(false);
            lock.acquire();
            return lock;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static void releaseMulticastLock(WifiManager.MulticastLock lock) {
        if (lock == null) return;
        try {
            if (lock.isHeld()) lock.release();
        } catch (RuntimeException ignored) {
        }
    }

    /** Returns real, active interfaces. Guessed names are deliberately not added. */
    private static Set<String> activeLocalInterfaces(Context context) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        try {
            ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
            if (manager != null) {
                for (Network network : manager.getAllNetworks()) {
                    NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
                    LinkProperties properties = manager.getLinkProperties(network);
                    if (capabilities != null && properties != null
                            && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            && properties.getInterfaceName() != null) {
                        result.add(properties.getInterfaceName());
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }

        try {
            Enumeration<NetworkInterface> enumeration = NetworkInterface.getNetworkInterfaces();
            if (enumeration == null) return result;
            for (NetworkInterface network : Collections.list(enumeration)) {
                if (!network.isUp() || network.isLoopback()) continue;
                String name = network.getName();
                if (isLocalInterfaceName(name) || hasLinkLocalAddress(network)) result.add(name);
            }
        } catch (Exception ignored) {
        }

        result.removeIf(ScooterDiscovery::isExcludedInterfaceName);
        return result;
    }

    private static boolean isLocalInterfaceName(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return lower.startsWith("wlan") || lower.startsWith("ap")
                || lower.startsWith("swlan") || lower.startsWith("softap")
                || lower.startsWith("p2p") || lower.startsWith("wifi")
                || lower.startsWith("eth") || lower.startsWith("rndis");
    }

    private static boolean isExcludedInterfaceName(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return lower.equals("lo") || lower.startsWith("rmnet") || lower.startsWith("ccmni")
                || lower.startsWith("pdp") || lower.startsWith("dummy")
                || lower.startsWith("tun") || lower.startsWith("vpn")
                || lower.startsWith("sit") || lower.startsWith("ip6tnl")
                || lower.startsWith("v4-");
    }

    private static boolean hasLinkLocalAddress(NetworkInterface network) {
        try {
            for (InetAddress address : Collections.list(network.getInetAddresses())) {
                if (address instanceof Inet6Address && address.isLinkLocalAddress()) return true;
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    private static void addNeighborTableCandidates(Map<String, Candidate> candidates,
                                                    Set<String> interfaces) {
        String output = runCommand(2000, "ip", "neigh");
        if (output.isEmpty()) return;

        for (String line : output.split("\\R")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 3) continue;
            int dev = indexOf(parts, "dev");
            if (dev < 0 || dev + 1 >= parts.length) continue;
            String iface = parts[dev + 1];
            if (!interfaces.contains(iface)) continue;

            String state = parts[parts.length - 1].toUpperCase(Locale.ROOT);
            if ("FAILED".equals(state) || "INCOMPLETE".equals(state)) continue;

            String address = unscopedLinkLocal(parts[0]);
            if (address != null) addCandidate(candidates, address, iface, "neighbor");

            int lladdr = indexOf(parts, "lladdr");
            if (lladdr >= 0 && lladdr + 1 < parts.length) {
                String derived = Addr.linkLocalFromMac(parts[lladdr + 1]);
                if (derived != null) addCandidate(candidates, derived, iface, "neighbor-mac");
            }
        }
    }

    private static void addMulticastPingCandidates(Map<String, Candidate> candidates,
                                                    Set<String> interfaces,
                                                    BooleanSupplier cancelled) {
        int threads = Math.max(1, Math.min(4, interfaces.size()));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<List<Candidate>>> futures = new ArrayList<>();
        for (String iface : interfaces) {
            futures.add(pool.submit(() -> pingInterface(iface, cancelled)));
        }
        pool.shutdown();
        for (Future<List<Candidate>> future : futures) {
            if (cancelled.getAsBoolean()) break;
            try {
                for (Candidate candidate : future.get(5, TimeUnit.SECONDS)) {
                    addCandidate(candidates, candidate.address, candidate.iface, candidate.source);
                }
            } catch (Exception ignored) {
                future.cancel(true);
            }
        }
        pool.shutdownNow();
    }

    private static List<Candidate> pingInterface(String iface, BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) return Collections.emptyList();
        String target = "ff02::1%" + iface;
        String output = runCommand(4000, "ping6", "-c", "2", "-w", "2", target);
        List<Candidate> result = parsePingReplies(output, iface);
        if (result.isEmpty() && !cancelled.getAsBoolean()) {
            output = runCommand(4000, "ping", "-6", "-c", "2", "-W", "2", target);
            result = parsePingReplies(output, iface);
        }
        return result;
    }

    static List<String> parsePingAddresses(String output, String fallbackInterface) {
        List<String> result = new ArrayList<>();
        for (Candidate candidate : parsePingReplies(output, fallbackInterface)) {
            result.add(candidate.scopedAddress());
        }
        return result;
    }

    private static List<Candidate> parsePingReplies(String output, String fallbackInterface) {
        List<Candidate> result = new ArrayList<>();
        if (output == null || output.isEmpty()) return result;
        for (String line : output.split("\\R")) {
            String lower = line.toLowerCase(Locale.ROOT);
            int from = lower.indexOf("bytes from ");
            if (from < 0) continue;
            String tail = line.substring(from + "bytes from ".length()).trim();
            if (tail.isEmpty()) continue;
            String token = tail.split("\\s+", 2)[0].trim();
            if (token.startsWith("[") && token.endsWith("]")) {
                token = token.substring(1, token.length() - 1);
            }
            if (token.endsWith(":") && !token.endsWith("::")) {
                token = token.substring(0, token.length() - 1);
            }
            String iface = fallbackInterface;
            int percent = token.indexOf('%');
            if (percent >= 0) {
                String reportedScope = token.substring(percent + 1);
                if (!reportedScope.matches("\\d+")) iface = reportedScope;
                // Numeric zone identifiers are replaced with the interface we pinged.
                token = token.substring(0, percent);
            }
            String address = unscopedLinkLocal(token);
            if (address != null && iface != null && !iface.isEmpty()) {
                result.add(new Candidate(address, iface, "ipv6-multicast"));
            }
        }
        return result;
    }

    private static String unscopedLinkLocal(String value) {
        if (value == null) return null;
        String raw = value.trim();
        int percent = raw.indexOf('%');
        if (percent >= 0) raw = raw.substring(0, percent);
        try {
            InetAddress address = InetAddress.getByName(raw);
            if (address instanceof Inet6Address && address.isLinkLocalAddress()) {
                String host = address.getHostAddress();
                int scope = host.indexOf('%');
                return scope < 0 ? host : host.substring(0, scope);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void addCandidate(Map<String, Candidate> candidates, String address,
                                     String iface, String source) {
        if (candidates.size() >= MAX_NEIGHBORS || address == null || iface == null
                || iface.isEmpty()) return;
        Candidate candidate = new Candidate(address, iface, source);
        candidates.putIfAbsent(candidate.scopedAddress().toLowerCase(Locale.ROOT), candidate);
    }

    private static String probeCandidates(Iterable<Candidate> candidates,
                                          BooleanSupplier cancelled) {
        List<Candidate> list = new ArrayList<>();
        for (Candidate candidate : candidates) list.add(candidate);
        if (list.isEmpty() || cancelled.getAsBoolean()) return null;

        ExecutorService pool = Executors.newFixedThreadPool(Math.min(12, list.size()));
        CompletionService<String> completion = new ExecutorCompletionService<>(pool);
        for (Candidate candidate : list) {
            completion.submit(() -> canOpen(candidate) ? candidate.scopedAddress() : null);
        }
        try {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PORT_TIMEOUT_MS + 500L);
            for (int i = 0; i < list.size() && !cancelled.getAsBoolean(); i++) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) break;
                Future<String> future = completion.poll(remaining, TimeUnit.NANOSECONDS);
                if (future == null) break;
                String found = future.get();
                if (found != null) return found;
            }
        } catch (Exception ignored) {
        } finally {
            pool.shutdownNow();
        }
        return null;
    }

    private static boolean canOpen(Candidate candidate) {
        try {
            NetworkInterface network = NetworkInterface.getByName(candidate.iface);
            if (network == null) return false;
            InetAddress raw = InetAddress.getByName(candidate.address);
            if (!(raw instanceof Inet6Address)) return false;
            Inet6Address scoped = Inet6Address.getByAddress(null, raw.getAddress(), network);
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(scoped, PORT), PORT_TIMEOUT_MS);
                return true;
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String runCommand(long timeoutMs, String... command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                process.destroy();
                if (!process.waitFor(200, TimeUnit.MILLISECONDS)) process.destroyForcibly();
            }
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) output.append(line).append('\n');
            }
            return output.toString();
        } catch (Exception ignored) {
            if (process != null) process.destroy();
            return "";
        }
    }

    private static int indexOf(String[] values, String wanted) {
        for (int i = 0; i < values.length; i++) {
            if (wanted.equalsIgnoreCase(values[i])) return i;
        }
        return -1;
    }

    private static final class Candidate {
        final String address;
        final String iface;
        final String source;

        Candidate(String address, String iface, String source) {
            this.address = address;
            this.iface = iface;
            this.source = source;
        }

        String scopedAddress() {
            return address + "%" + iface;
        }
    }
}
