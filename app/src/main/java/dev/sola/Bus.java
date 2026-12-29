/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:3373E477B2 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import dev.sola.core.Can;
import dev.sola.core.CanRecorder;
import dev.sola.core.Dbc;
import dev.sola.core.DtcReport;
import dev.sola.core.Faults;
import dev.sola.core.Live;
import dev.sola.core.Msg;
import dev.sola.core.Rpc;
import dev.sola.core.UdsClient;

/**
 * One CAN stream for the whole app.
 *
 * <p>The daemon pushes frames through {@code CanDumpStream}, the unfiltered tap
 * on {@code vcan0}. {@code ReadCanStream} looks equivalent on paper but stays
 * silent on this unit even after {@code Init}, so the dump tap is the one that
 * actually carries data. The stream has to be opened once: if every tab opened
 * its own, they would steal frames from each other and the bus would look half
 * dead. So this class owns the one stream, decodes into a single {@link Live},
 * and hands the same {@link Live.Snapshot} to every screen at 10 Hz.
 *
 * <p>It does not do any connection work: it reads {@link Conn#rpc()} and
 * re-opens the stream when that changes. The address discovery stays in
 * {@link Net}, untouched.
 *
 * <p>Tables load on a background thread the first time the bus starts, because
 * the signal file is a few hundred kilobytes of JSON.
 */
public final class Bus {

    /** Called on the UI thread, about ten times a second. */
    public interface Listener {
        void onTick(Live.Snapshot snapshot);
    }

    /** Called synchronously on the gRPC receiver thread for every raw CAN frame. */
    public interface FrameObserver {
        void onFrame(Can.Frame frame);
    }

    private static final long TICK_MS = 100;

    /** Wait this long before opening a new stream after the old one ended. */
    private static final long RETRY_MS = 2000;

    /**
     * A stream that is open but silent for this long is reopened. The daemon
     * sometimes keeps the call alive after the scooter sleeps, so waiting for
     * it to end is not enough.
     */
    private static final long SILENCE_MS = 15000;
    private static final long RESUME_GRACE_MS = 1600;
    private static final long STALE_ON_RESUME_MS = 5000;

    private final Context context;
    private final Conn conn;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<FrameObserver> frameObservers = new CopyOnWriteArrayList<>();
    // SOLA-PROV:3373E477B2 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private final CanRecorder recorder = new CanRecorder();

    private volatile Live live;
    private volatile Rpc.Cancel cancel;
    private volatile Rpc streamedOn;
    private Rpc telemetryOwner;
    private volatile String state = "idle";
    private volatile boolean running;
    private volatile boolean foreground;
    private volatile boolean loading;
    private volatile long persistedHistoryRevision = -1L;

    private static final String FAULT_HISTORY_PREFS = "sola_fault_history";
    private static final String KEY_FAULT_HISTORY = "fault_history";

    /**
     * When the last stream ended, the ticker waits until this time before
     * opening another one. Without it a dead stream would never come back.
     */
    private volatile long retryAt;

    /** Bumped every time a stream is opened or closed, so old callbacks are ignored. */
    private volatile int generation;

    /** When the current stream was opened; used to retry if no frame ever arrives. */
    private volatile long openedAt;

    private final Set<String> simulated = new LinkedHashSet<>();
    private final java.util.concurrent.ExecutorService wakeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final AtomicBoolean wakeInFlight = new AtomicBoolean(false);
    private final Object diagnosticTraffic = new Object();
    private volatile boolean extendedUdsMode;
    private volatile boolean udsPaused = false;

    private final Runnable wakeAssist = new Runnable() {
        @Override
        public void run() {
            if (!running || !foreground) return;
            final Rpc rpc = conn.rpc();
            if (extendedUdsMode && rpc != null && conn.ready() && !udsPaused) {
                long now = System.currentTimeMillis();
                Live l = live;
                Live.Snapshot snap = l == null ? null : l.snapshot();
                final boolean isQuiet = snap == null || snap.pps <= 5
                        || (snap.lastFrameMs > 0 && now - snap.lastFrameMs > 3000);

                if (wakeInFlight.compareAndSet(false, true)) {
                    wakeExecutor.submit(() -> {
                        try {
                            synchronized (diagnosticTraffic) {
                                if (!running || !foreground || conn.rpc() != rpc || udsPaused || !extendedUdsMode) {
                                    return;
                                }
                                if (isQuiet) {
                                    // Extended UDS Session & Battery Polling when vehicle is asleep/quiet
                                    rpc.writeCanFrame(0x003, new byte[]{0x01, 0, 0, 0, 0, 0, 0, 0}, 1500);
                                    rpc.writeCanFrame(0x786, new byte[]{0x02, 0x10, 0x03, 0, 0, 0, 0, 0}, 1500);
                                    rpc.writeCanFrame(0x78E, new byte[]{0x02, 0x10, 0x03, 0, 0, 0, 0, 0}, 1500);
                                    rpc.writeCanFrame(0x78E, new byte[]{0x02, 0x3E, (byte) 0x80, 0, 0, 0, 0, 0}, 1500);
                                    rpc.writeCanFrame(0x786, new byte[]{0x02, 0x3E, (byte) 0x80, 0, 0, 0, 0, 0}, 1500);
                                    rpc.writeCanFrame(0x78E, new byte[]{0x03, 0x22, (byte) 0xE1, 0x00, 0, 0, 0, 0}, 1500);
                                    rpc.writeCanFrame(0x78E, new byte[]{0x03, 0x22, (byte) 0xE1, 0x03, 0, 0, 0, 0}, 1500);
                                    rpc.writeCanFrame(0x78E, new byte[]{0x03, 0x22, (byte) 0xE3, 0x01, 0, 0, 0, 0}, 1500);
                                } else {
                                    // Vehicle is awake: send lightweight Tester Present keep-alive
                                    rpc.writeCanFrame(0x786, new byte[]{0x02, 0x3E, (byte) 0x80, 0, 0, 0, 0, 0}, 1500);
                                    rpc.writeCanFrame(0x78E, new byte[]{0x02, 0x3E, (byte) 0x80, 0, 0, 0, 0, 0}, 1500);
                                }
                            }
                        } catch (Exception e) {
                            android.util.Log.w("SOLA.Bus", "Wake/keep-alive failed: " + e.getMessage());
                        } finally {
                            wakeInFlight.set(false);
                        }
                    });
                }
            }
            if (running && foreground) {
                ui.postDelayed(this, 5000);
            }
        }
    };

    public Bus(Context context, Conn conn) {
        this.context = context.getApplicationContext();
        this.conn = conn;
        android.content.SharedPreferences prefs = context.getSharedPreferences("sola_can_mode", Context.MODE_PRIVATE);
        String mode = prefs.getString("can_diagnostic_mode", "normal");
        this.extendedUdsMode = "uds".equalsIgnoreCase(mode) || "wake".equalsIgnoreCase(mode);
    }

    public void setExtendedUdsMode(boolean enabled) {
        this.extendedUdsMode = enabled;
        ui.removeCallbacks(wakeAssist);
        if (enabled && running && foreground) {
            ui.post(wakeAssist);
        }
    }

    public boolean isExtendedUdsMode() {
        return extendedUdsMode;
    }

    public void setUdsPaused(boolean paused) {
        this.udsPaused = paused;
    }

    /** Pauses wake-assist frames and waits until any in-flight wake frame completes. */
    public void pauseDiagnosticAndWait() {
        this.udsPaused = true;
        synchronized (diagnosticTraffic) {
            // Drain any active wakeAssist RPC before multi-frame UDS begins.
        }
    }

    public boolean isStreaming() {
        return streamedOn != null;
    }

    public UdsClient.FrameSource frameSource() {
        return consumer -> {
            FrameObserver obs = consumer::accept;
            frameObservers.add(obs);
            return () -> frameObservers.remove(obs);
        };
    }

    public boolean canScan() {
        Rpc rpc = conn.rpc();
        Live local = live;
        return rpc != null && running && streamedOn == rpc && local != null
                && local.snapshot().lastFrameMs >= openedAt;
    }

    interface DtcResultListener {
        void result(DtcReport.Ecu ecu, DtcReport report, DtcReport.CountResult countResult,
                    Exception error);
    }

    void scanStoredFaults(Rpc rpc, DtcResultListener listener) {
        synchronized (diagnosticTraffic) {
            int streamGeneration = generation;
            BooleanSupplier connected = () -> running && rpc == conn.rpc()
                    && rpc == streamedOn && streamGeneration == generation;
            UdsClient.FrameSource source = consumer -> frameSource().subscribe(frame -> {
                if (connected.getAsBoolean()) consumer.accept(frame);
            });
            UdsClient.FrameSender sender = (id, data) -> {
                if (!connected.getAsBoolean()) throw new IllegalStateException("CAN stream ended");
                Msg.Response result = rpc.writeCanFrame(id, data, 1500);
                if (!result.ok()) throw new IllegalStateException("Scooter rejected the CAN send");
            };
            for (DtcReport.Ecu ecu : DtcReport.Ecu.values()) {
                try {
                    DtcReport report = readStoredFaultsWithRetry(ecu, sender, source, connected);
                    DtcReport.CountResult countResult = null;
                    if (connected.getAsBoolean()) {
                        try {
                            countResult = DtcReport.readCount(ecu, sender, source, connected);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            listener.result(ecu, report, null, ie);
                            return;
                        } catch (Exception ignored) {
                            // 19 01 count check is optional; never fail a completed 19 02 scan.
                        }
                    }
                    listener.result(ecu, report, countResult, null);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    listener.result(ecu, null, null, e);
                    return;
                } catch (Exception e) {
                    listener.result(ecu, null, null, e);
                }
            }
        }
    }

    private static DtcReport readStoredFaultsWithRetry(DtcReport.Ecu ecu,
                                                        UdsClient.FrameSender sender,
                                                        UdsClient.FrameSource source,
                                                        BooleanSupplier connected) throws Exception {
        for (int attempt = 0; ; attempt++) {
            try {
                return DtcReport.read(ecu, sender, source, connected);
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                if (attempt > 0 || !isRetryableDtcRead(e) || !connected.getAsBoolean()) throw e;
                Thread.sleep(120);
            }
        }
    }

    private static boolean isRetryableDtcRead(Exception error) {
        if (error instanceof IllegalArgumentException) return true;
        if (!(error instanceof UdsClient.UdsException)) return false;
        UdsClient.UdsException.Reason reason = ((UdsClient.UdsException) error).reason;
        return reason == UdsClient.UdsException.Reason.NO_RESPONSE
                || reason == UdsClient.UdsException.Reason.INCOMPLETE
                || reason == UdsClient.UdsException.Reason.INVALID_RESPONSE;
    }

    // --------------------------------------------------------------- control

    /** Loads the tables if needed, then starts streaming and ticking. */
    public void start() {
        running = true;
        if (live == null) {
            if (!loading) {
                loading = true;
                new Thread(this::loadTables, "ola-bus-load").start();
            }
        } else if (streamedOn != conn.rpc()) {
            open();
        }
        ui.removeCallbacks(tick);
        ui.post(tick);
        ui.removeCallbacks(wakeAssist);
        if (foreground) ui.post(wakeAssist);
    }

    void enterForeground() {
        foreground = true;
        if (!running || live == null) start();
        if (streamedOn == null) retryAt = 0;
        ui.removeCallbacks(tick);
        ui.post(tick);
        ui.removeCallbacks(wakeAssist);
        ui.post(wakeAssist);
        ui.removeCallbacks(checkResumedStream);
        ui.postDelayed(checkResumedStream, RESUME_GRACE_MS);
    }

    void leaveForeground() {
        foreground = false;
        ui.removeCallbacks(checkResumedStream);
        ui.removeCallbacks(wakeAssist);
        saveFaultHistory(true);
    }

    private final Runnable checkResumedStream = this::recoverResumedStream;

    private void recoverResumedStream() {
        Live local = live;
        Rpc rpc = conn.rpc();
        if (!foreground || !running || rpc == null || streamedOn != rpc || local == null) return;
        long last = Math.max(local.snapshot().lastFrameMs, openedAt);
        if (System.currentTimeMillis() - last >= STALE_ON_RESUME_MS) open();
    }

    /** Stops the stream and the ticker. The tables stay loaded. */
    public void stop() {
        running = false;
        leaveForeground();
        ui.removeCallbacks(tick);
        ui.removeCallbacks(wakeAssist);
        closeStream();
        saveFaultHistory(true);
        if (recorder.isRecording()) {
            recorder.stop();
        }
        state = "stopped";
    }

    public CanRecorder recorder() {
        return recorder;
    }

    public void attach(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void detach(Listener listener) {
        listeners.remove(listener);
    }

    // ----------------------------------------------------------------- state

    /** Null until the tables finish loading. */
    public Live live() {
        return live;
    }

    public boolean ready() {
        return live != null;
    }

    /** A short line for a status label: loading, streaming, or why it stopped. */
    public String state() {
        return state;
    }

    /** Latest snapshot, or an empty one before the first frame. */
    public Live.Snapshot snapshot() {
        Live l = live;
        return l == null ? null : l.snapshot();
    }

    public void clearLatched() {
        Live l = live;
        if (l != null) {
            l.clearLatched();
            persistedHistoryRevision = l.faultHistoryRevision();
        }
        context.getSharedPreferences(FAULT_HISTORY_PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY_FAULT_HISTORY).apply();
    }

    public void reset() {
        Live l = live;
        if (l != null) {
            l.reset();
            saveFaultHistory(true);
        }
    }

    private void loadFaultHistory(Live target) {
        String saved = context.getSharedPreferences(FAULT_HISTORY_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_FAULT_HISTORY, "");
        if (saved != null && !saved.isEmpty()) {
            target.importFaultHistoryJson(saved);
        }
        persistedHistoryRevision = target.faultHistoryRevision();
    }

    private void saveFaultHistory(boolean force) {
        Live l = live;
        if (l == null) return;
        long rev = l.faultHistoryRevision();
        if (!force && rev == persistedHistoryRevision) return;
        persistedHistoryRevision = rev;
        String json = l.exportFaultHistoryJson();
        context.getSharedPreferences(FAULT_HISTORY_PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_FAULT_HISTORY, json).apply();
    }

    // ------------------------------------------------------------ simulation

    /**
     * Adds a fault row to a local "simulated" set so the fault screen can be
     * tried without a real fault. Nothing is sent to the vehicle.
     */
    public synchronized boolean simulate(String id) {
        Live l = live;
        if (l == null || id == null) {
            return false;
        }
        Faults.Fault fault = l.faults().get(id.trim());
        if (fault == null) {
            return false;
        }
        simulated.add(fault.id);
        return true;
    }

    public synchronized void clearSimulated() {
        simulated.clear();
    }

    public synchronized List<Faults.Fault> simulatedFaults() {
        List<Faults.Fault> out = new ArrayList<>();
        Live l = live;
        if (l == null) {
            return out;
        }
        for (String id : simulated) {
            Faults.Fault fault = l.faults().get(id);
            if (fault != null) {
                out.add(fault);
            }
        }
        return out;
    }

    // --------------------------------------------------------------- stream

    private void loadTables() {
        try {
            Dbc dbc = Dbc.parse(readAsset("can_database.json"));
            Faults faults = Faults.parse(readAsset("faults.json"));
            Live loaded = new Live(dbc, faults);
            loadFaultHistory(loaded);
            live = loaded;
            state = "table " + dbc.size() + " messages, " + dbc.signalCount()
                    + " signals, " + faults.size() + " faults";
            open();
        } catch (Exception e) {
            state = "cannot load tables: " + e.getMessage();
        } finally {
            loading = false;
        }
    }

    private synchronized void open() {
        Rpc rpc = conn.rpc();
        Live l = live;
        if (!running) return;
        if (rpc == null) {
            state = "not connected";
            return;
        }
        if (l == null) {
            return;
        }
        closeStream();
        if (telemetryOwner == rpc) {
            l.resetTransport();
        } else {
            l.reset();
            telemetryOwner = rpc;
        }
        final int gen = generation;
        streamedOn = rpc;
        retryAt = 0;
        openedAt = System.currentTimeMillis();
        state = "streaming";
        ui.removeCallbacks(wakeAssist);
        if (foreground) ui.post(wakeAssist);
        cancel = rpc.dumpCanFrames(new Rpc.FrameSink() {
            @Override
            public void frame(Can.Frame frame) {
                if (gen != generation || conn.rpc() != rpc || streamedOn != rpc) return;
                recorder.record(frame);
                for (FrameObserver obs : frameObservers) {
                    try {
                        obs.onFrame(frame);
                    } catch (RuntimeException e) {
                        android.util.Log.w("SOLA.Bus", "Frame observer error: " + e.getMessage());
                    }
                }
                Live target = live;
                if (target == null) {
                    return;
                }
                synchronized (Bus.this) {
                    if (gen != generation || conn.rpc() != rpc) return;
                    try {
                        target.onFrame(frame);
                    } catch (RuntimeException e) {
                        // One malformed frame must not stop the stream.
                    }
                }
            }

            @Override
            public void ended(String reason) {
                synchronized (Bus.this) {
                    if (gen != generation) {
                        // A newer stream is already running; ignore this one.
                        return;
                    }
                    cancel = null;
                    streamedOn = null;
                    retryAt = System.currentTimeMillis() + RETRY_MS;
                    state = "stream ended: " + reason + " (retrying)";
                }
            }
        });
    }

    private synchronized void closeStream() {
        generation++;
        Rpc.Cancel old = cancel;
        cancel = null;
        streamedOn = null;
        if (old != null) {
            old.close();
        }
        saveFaultHistory(true);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            Live l = live;
            saveFaultHistory(false);
            Live.Snapshot snapshot = l == null ? null : l.snapshot();
            long now = System.currentTimeMillis();

            if (!conn.ready()) {
                if (cancel != null) {
                    closeStream();
                    state = "not connected";
                }
            } else if (conn.rpc() != streamedOn && now >= retryAt) {
                open();
                snapshot = l == null ? null : l.snapshot();
            } else if (foreground && streamedOn != null && snapshot != null
                    && now - Math.max(snapshot.lastFrameMs, openedAt) > SILENCE_MS) {
                state = "CAN stream silent (retrying)";
                closeStream();
                retryAt = now + RETRY_MS;
            } else if (streamedOn != null && snapshot != null) {
                if (snapshot.pps <= 5 && "streaming".equals(state)) {
                    state = extendedUdsMode ? "extended session active (vehicle in sleep standby)"
                            : "vehicle in sleep standby";
                } else if (snapshot.pps > 5 && ("extended session active (vehicle in sleep standby)".equals(state)
                        || "vehicle in sleep standby".equals(state))) {
                    state = "streaming";
                }
            }

            if (snapshot != null) {
                for (Listener listener : listeners) {
                    try {
                        listener.onTick(snapshot);
                    } catch (RuntimeException e) {
                        // A broken screen must not stop the ticker for every
                        // other screen, which would look like frozen old data.
                        android.util.Log.w("Bus", "listener failed", e);
                    }
                }
            }
            ui.postDelayed(this, TICK_MS);
        }
    };

    // --------------------------------------------------------------- assets

    private String readAsset(String name) throws Exception {
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(256 * 1024);
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
