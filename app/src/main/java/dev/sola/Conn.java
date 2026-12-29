/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:EBF5D44AEC | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.sola.core.Addr;
import dev.sola.core.Rpc;

/**
 * Holds the one live connection and keeps every RPC off the UI thread.
 *
 * <p>There is a single {@code Conn} for the lifetime of the activity, so a
 * reconnect swaps the {@link Rpc} underneath without the screens having to be
 * rebuilt.
 */
public final class Conn {

    /** Work that needs the connection. Runs on the IO thread. */
    public interface Task<T> {
        T run(Rpc rpc) throws Exception;
    }

    /** Result of a {@link Task}, delivered on the UI thread. */
    public interface Done<T> {
        void done(T value, Exception error);
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ola-io");
        t.setDaemon(true);
        return t;
    });
    // Separate bounded pool for independent non-UDS tasks so long stateful ECU routines
    // on ola-io do not block unrelated reads.
    private final ExecutorService background = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "ola-bg");
        t.setDaemon(true);
        return t;
    });
    private final Handler ui = new Handler(Looper.getMainLooper());

    // SOLA-PROV:EBF5D44AEC | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private volatile Rpc rpc;
    private volatile Addr.Target target;
    private volatile boolean ipv6;
    private volatile String note = "";

    public Rpc rpc() {
        return rpc;
    }

    public boolean ready() {
        return rpc != null;
    }

    /** True when the live link is IPv6. Mode switching is only safe then. */
    public boolean ipv6() {
        return ipv6;
    }

    public Addr.Target target() {
        return target;
    }

    public String note() {
        return note;
    }

    public void install(Rpc fresh, Addr.Target where, boolean overIpv6, String why) {
        Rpc old = this.rpc;
        this.rpc = fresh;
        this.target = where;
        this.ipv6 = overIpv6;
        this.note = why == null ? "" : why;
        if (old != null && old != fresh) {
            old.close();
        }
    }

    public void clear() {
        Rpc old = this.rpc;
        this.rpc = null;
        this.target = null;
        this.note = "";
        if (old != null) {
            old.close();
        }
    }

    public <T> void run(Task<T> task, Done<T> done) {
        submit(io, task, done);
    }

    /** Runs an independent read-only/non-UDS task without waiting behind stateful ECU routines. */
    public <T> void runConcurrent(Task<T> task, Done<T> done) {
        submit(background, task, done);
    }

    private <T> void submit(ExecutorService executor, Task<T> task, Done<T> done) {
        executor.execute(() -> {
            T value = null;
            Exception error = null;
            try {
                Rpc live = rpc;
                if (live == null) {
                    throw new IllegalStateException("Not connected yet.");
                }
                value = task.run(live);
            } catch (Exception e) {
                error = e;
            }
            final T v = value;
            final Exception e = error;
            if (done != null) {
                ui.post(() -> done.done(v, e));
            }
        });
    }

    public void post(Runnable r) {
        ui.post(r);
    }

    public void close() {
        io.shutdownNow();
        background.shutdownNow();
        clear();
    }
}
