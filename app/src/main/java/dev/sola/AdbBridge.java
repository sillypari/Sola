/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:59204862D9 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;
import android.content.SharedPreferences;

import com.flyfishxu.kadb.Kadb;
import com.flyfishxu.kadb.cert.KadbCert;
import com.flyfishxu.kadb.shell.AdbShellResponse;
import com.flyfishxu.kadb.stream.AdbStream;

import java.io.File;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.util.function.Consumer;

import dev.sola.core.Addr;
import dev.sola.core.Provision;
import dev.sola.core.Rpc;

/**
 * Shared RSA-authenticated ADB client over TCP port 5555 using Kadb.
 *
 * <p>Reuses the key pair stored by {@link AdbTab} in {@code SharedPreferences("ola")},
 * imports it into {@link KadbCert}, and provisions the scooter over gRPC if ADB is
 * not authorized yet.
 */
final class AdbBridge {
    private static final String PREFS = "ola";
    // SOLA-PROV:59204862D9 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    private static final String KEY_PRIVATE = "adb_private_pem";
    private static final String KEY_PUBLIC = "adb_public_pem";
    private static final String KEY_PREVIOUS = "adb_previous_mode";
    private static final int ADB_PORT = 5555;

    private volatile Kadb kadb;
    private volatile String connectedHost = "";

    static KeyPair getOrCreateKeyPair(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String storedPrivate = prefs.getString(KEY_PRIVATE, null);
        String storedPublic = prefs.getString(KEY_PUBLIC, null);
        if (storedPrivate != null && storedPublic != null) {
            try {
                PrivateKey privateKey = Provision.parsePrivateKey(storedPrivate);
                PublicKey publicKey = Provision.parsePublicKey(storedPublic);
                return new KeyPair(publicKey, privateKey);
            } catch (Exception ignored) {
                // Replace invalid key pair.
            }
        }
        KeyPair pair = Provision.newKeyPair();
        prefs.edit()
                .putString(KEY_PRIVATE, Provision.privateKeyPem(pair.getPrivate()))
                .putString(KEY_PUBLIC, Provision.publicKeyPem(pair.getPublic()))
                .apply();
        return pair;
    }

    private static String resolveHost(Addr.Target target) {
        String host = target == null || target.host == null ? "" : target.host.trim();
        if (host.isEmpty()) throw new IllegalArgumentException("Scooter host is empty");
        try {
            String resolved = InetAddress.getByName(host).getHostAddress();
            return resolved != null && !resolved.isEmpty() ? resolved : host;
        } catch (Exception ignored) {
            return host;
        }
    }

    private static void importIdentity(KeyPair pair) {
        String pem = Provision.privateKeyPem(pair.getPrivate());
        KadbCert.INSTANCE.importPrivateKey(pem.getBytes(StandardCharsets.UTF_8));
    }

    synchronized boolean isConnectedTo(Addr.Target target) {
        if (kadb == null || target == null) return false;
        String resolved = resolveHost(target);
        if (!resolved.equals(connectedHost)) return false;
        try {
            AdbShellResponse res = kadb.shell("echo test");
            return res.getOutput().contains("test");
        } catch (Exception ignored) {
            disconnect();
            return false;
        }
    }

    synchronized void ensureConnected(Context context, Rpc rpc, Addr.Target target,
                                        Consumer<String> logger) throws Exception {
        String host = resolveHost(target);
        KeyPair pair = getOrCreateKeyPair(context);
        importIdentity(pair);

        if (isConnectedTo(target)) {
            return;
        }

        disconnect();
        if (probeAndAttach(host, 600)) {
            if (logger != null) logger.accept("ADB already authorized on " + host + ":" + ADB_PORT);
            return;
        }

        if (logger != null) logger.accept("Provisioning SOLA ADB key over gRPC…");
        String previous = rpc.networkMode();
        String line = Provision.publicKeyLine((RSAPublicKey) pair.getPublic(), "olatool");
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PREVIOUS, previous == null ? "" : previous)
                .apply();
        rpc.runScript("olatool-adb.sh", Provision.provisionScript(line, previous), 45_000);
        Thread.sleep(500);

        if (!probeAndAttach(host, 1500)) {
            throw new IllegalStateException("ADB authorization failed on " + host + ":" + ADB_PORT);
        }
        if (logger != null) logger.accept("ADB connected and authorized on port " + ADB_PORT);
    }

    private boolean probeAndAttach(String host, int authTimeoutMs) {
        try {
            try (Kadb probe = new Kadb(host, ADB_PORT, 1500, authTimeoutMs)) {
                AdbShellResponse res = probe.shell("echo test");
                if (!res.getOutput().contains("test")) {
                    return false;
                }
            }
            Kadb full = new Kadb(host, ADB_PORT, 1500, 60_000);
            this.kadb = full;
            this.connectedHost = host;
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    void pushFile(File localFile, String remotePath) throws Exception {
        Kadb client = this.kadb;
        if (client == null) throw new IllegalStateException("ADB not connected");
        Exception last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                client.push(localFile, remotePath, 0100644, System.currentTimeMillis());
                return;
            } catch (Exception e) {
                last = e;
                if (attempt < 3) Thread.sleep(800);
            }
        }
        throw last != null ? last : new IllegalStateException("ADB file push failed");
    }

    AdbStream openStream(String destination) {
        Kadb client = this.kadb;
        if (client == null) throw new IllegalStateException("ADB not connected");
        return client.open(destination);
    }

    String shell(String command) {
        Kadb client = this.kadb;
        if (client == null) return "";
        try {
            AdbShellResponse res = client.shell(command);
            String out = res.getOutput() == null ? "" : res.getOutput();
            String err = res.getErrorOutput() == null ? "" : res.getErrorOutput();
            return (out + err).trim();
        } catch (Exception e) {
            return e.getMessage() == null ? "" : e.getMessage();
        }
    }

    synchronized void disconnect() {
        Kadb client = this.kadb;
        this.kadb = null;
        this.connectedHost = "";
        if (client != null) {
            try {
                client.close();
            } catch (Exception ignored) {
            }
        }
    }
}
