/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:B4DF62B3AF | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Method 1: Mobile Hotspot and Subnet Auto-Discovery.
 * Scans local hotspot subnets (192.168.43.x, 192.168.44.x, 192.168.50.x, or current LAN)
 * to automatically discover the Ola S1 scooter daemon on port 50005.
 */
public final class HotspotScanner {

    // SOLA-PROV:B4DF62B3AF | Sola proprietary code; reuse requires written permission (see LICENSE).
    public interface ScanCallback {
        void onProgress(int scanned, int total);
        void onFound(String ipAddress);
        void onComplete(boolean found);
    }

    private static final int PORT = 50005;
    private static final int TIMEOUT_MS = 250;

    /**
     * Attempts to find the scooter on known hotspot/LAN subnets asynchronously.
     */
    public static void discoverScooter(ScanCallback callback) {
        discoverScooter(callback, () -> false);
    }

    public static void discoverScooter(ScanCallback callback, BooleanSupplier cancelled) {
        new Thread(() -> {
            List<String> candidates = getCandidateSubnets();
            AtomicBoolean found = new AtomicBoolean(false);

            // First check ARP table for known connected devices
            List<String> arpIps = readArpTableIps();
            for (String ip : arpIps) {
                if (cancelled.getAsBoolean()) return;
                if (testPort(ip, PORT, 300)) {
                    found.set(true);
                    if (callback != null) {
                        callback.onFound(ip);
                        callback.onComplete(true);
                    }
                    return;
                }
            }

            // Next scan subnets
            for (String subnet : candidates) {
                if (found.get() || cancelled.getAsBoolean()) break;
                scanSubnet(subnet, found, callback, cancelled);
            }

            if (!found.get() && !cancelled.getAsBoolean() && callback != null) {
                callback.onComplete(false);
            }
        }, "HotspotScannerThread").start();
    }

    private static void scanSubnet(String subnetPrefix, AtomicBoolean found, ScanCallback callback,
                                   BooleanSupplier cancelled) {
        ExecutorService pool = Executors.newFixedThreadPool(32);
        int total = 254;

        for (int i = 1; i <= 254; i++) {
            // SOLA-PROV:B4DF62B3AF | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
            final String targetIp = subnetPrefix + "." + i;
            final int index = i;

            pool.execute(() -> {
                if (found.get() || cancelled.getAsBoolean()) return;

                if (testPort(targetIp, PORT, TIMEOUT_MS)) {
                    if (!cancelled.getAsBoolean() && found.compareAndSet(false, true)) {
                        if (callback != null) {
                            callback.onFound(targetIp);
                            callback.onComplete(true);
                        }
                    }
                }

                if (callback != null && index % 16 == 0) {
                    callback.onProgress(index, total);
                }
            });
        }

        pool.shutdown();
        try {
            pool.awaitTermination(3500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean testPort(String host, int port, int timeout) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeout);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Inspects active network interfaces to find the phone's hotspot or LAN subnet.
     */
    public static List<String> getCandidateSubnets() {
        List<String> subnets = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces != null) {
                for (NetworkInterface iface : Collections.list(interfaces)) {
                    if (iface.isLoopback() || !iface.isUp()) continue;
                    for (InetAddress addr : Collections.list(iface.getInetAddresses())) {
                        String ip = addr.getHostAddress();
                        if (ip != null && ip.contains(".") && !ip.startsWith("127.")) {
                            int lastDot = ip.lastIndexOf('.');
                            if (lastDot > 0) {
                                String prefix = ip.substring(0, lastDot);
                                if (!subnets.contains(prefix)) {
                                    subnets.add(prefix);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}

        // Common hotspot subnets if not already listed
        String[] defaults = new String[]{"192.168.43", "192.168.44", "192.168.50", "192.168.1"};
        for (String def : defaults) {
            if (!subnets.contains(def)) {
                subnets.add(def);
            }
        }

        return subnets;
    }

    private static List<String> readArpTableIps() {
        List<String> ips = new ArrayList<>();
        File arp = new File("/proc/net/arp");
        if (arp.exists() && arp.canRead()) {
            try (BufferedReader reader = new BufferedReader(new FileReader(arp))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] tokens = line.split("\\s+");
                    if (tokens.length >= 4 && !tokens[0].equals("IP") && !tokens[3].equals("00:00:00:00:00:00")) {
                        ips.add(tokens[0]);
                    }
                }
            } catch (Exception ignored) {}
        }
        return ips;
    }
}

