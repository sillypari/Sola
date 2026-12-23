/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:9C8EEC924A | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Records incoming raw CAN frames to disk in standard SocketCAN / candump format.
 *
 * <p>Frames are buffered through a background writer thread so high-frequency
 * bursts (~1000 frames/s) never block the gRPC delivery thread or cause UI stutter.
 *
 * <p>Output format is standard Linux SocketCAN log format:
 * {@code (1793961869.837330) vcan0 11C#0688E1C726042000}
 * This format can be replayed directly via {@code canplayer}, opened in SavvyCAN,
 * or parsed with python-can ({@code can.LogReader}).
 */
public final class CanRecorder {

    // SOLA-PROV:9C8EEC924A | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    public enum Profile {
        RAW("Raw CAN"),
        RIDE_REPORT("Ride log");

        public final String label;

        Profile(String label) {
            this.label = label;
        }
    }

    private static final int QUEUE_CAPACITY = 20_000;
    private static final int BUFFER_SIZE = 64 * 1024; // 64 KB write buffer

    private static final class QueuedFrame {
        final long timeMicros;
        final int id;
        final int dlc;
        final byte[] data;

        QueuedFrame(long timeMicros, int id, int dlc, byte[] data) {
            this.timeMicros = timeMicros;
            this.id = id;
            this.dlc = dlc;
            this.data = data;
        }
    }

    // Special poison pill to gracefully terminate the worker thread
    private static final QueuedFrame POISON_PILL = new QueuedFrame(0, 0, 0, new byte[0]);

    private final AtomicBoolean recording = new AtomicBoolean(false);
    private final AtomicLong frameCount = new AtomicLong(0);
    private final AtomicLong bytesWritten = new AtomicLong(0);
    private final AtomicLong droppedFrames = new AtomicLong(0);
    private final AtomicLong observedFrames = new AtomicLong(0);
    private final AtomicLong filteredFrames = new AtomicLong(0);

    private volatile File currentFile;
    private volatile long startTimeMs;
    private volatile long startNanos;
    private volatile Thread workerThread;
    private volatile Profile profile = Profile.RAW;
    private volatile boolean chargingIntent;
    private volatile boolean[] standardFilter;
    private volatile Set<Integer> extendedFilter;
    private volatile String lastError = "";
    private BlockingQueue<QueuedFrame> queue;

    private static final String[] HEX_BYTES = new String[256];
    private static final char[] HEX_DIGITS = "0123456789ABCDEF".toCharArray();

    static {
        for (int i = 0; i < 256; i++) {
            HEX_BYTES[i] = "" + HEX_DIGITS[(i >>> 4) & 0x0F] + HEX_DIGITS[i & 0x0F];
        }
    }

    private static void appendHex3(StringBuilder sb, int id) {
        sb.append(HEX_DIGITS[(id >>> 8) & 0x0F]);
        sb.append(HEX_DIGITS[(id >>> 4) & 0x0F]);
        sb.append(HEX_DIGITS[id & 0x0F]);
        sb.append('#');
    }

    private static void appendHex8(StringBuilder sb, int id) {
        for (int i = 28; i >= 0; i -= 4) {
            sb.append(HEX_DIGITS[(id >>> i) & 0x0F]);
        }
        sb.append('#');
    }

    private static void appendTimestamp(StringBuilder sb, long timeMicros) {
        long sec = timeMicros / 1_000_000L;
        long micros = timeMicros % 1_000_000L;
        sb.append(sec).append('.');
        if (micros < 100_000L) sb.append('0');
        if (micros < 10_000L) sb.append('0');
        if (micros < 1_000L) sb.append('0');
        if (micros < 100L) sb.append('0');
        if (micros < 10L) sb.append('0');
        sb.append(micros);
    }

    // SOLA-PROV:9C8EEC924A | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    public CanRecorder() {
    }

    /**
     * Starts recording CAN frames to the given target file.
     *
     * @param targetFile destination log file.
     * @return true if recording successfully started, false if already recording or error.
     */
    public synchronized boolean start(File targetFile) {
        return start(targetFile, Profile.RAW, null);
    }

    /** Starts a raw or filtered recording. Filter ids are only applied to ride reports. */
    public synchronized boolean start(File targetFile, Profile requestedProfile, int[] includedIds) {
        return start(targetFile, requestedProfile, includedIds, false);
    }

    /** Starts a recording and persists the user's intended session type in the log header. */
    public synchronized boolean start(File targetFile, Profile requestedProfile, int[] includedIds,
                                      boolean treatAsCharging) {
        if (recording.get()) {
            return false;
        }
        if (targetFile == null) {
            return false;
        }

        File parent = targetFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        this.currentFile = targetFile;
        this.startTimeMs = System.currentTimeMillis();
        this.startNanos = System.nanoTime();
        this.profile = requestedProfile == null ? Profile.RAW : requestedProfile;
        this.chargingIntent = treatAsCharging;
        this.frameCount.set(0);
        this.bytesWritten.set(0);
        this.droppedFrames.set(0);
        this.observedFrames.set(0);
        this.filteredFrames.set(0);
        this.lastError = "";
        configureFilter(this.profile, includedIds);
        this.queue = new LinkedBlockingQueue<>(QUEUE_CAPACITY);
        this.recording.set(true);

        this.workerThread = new Thread(this::writerLoop, "CanRecorder-Writer");
        this.workerThread.setDaemon(true);
        this.workerThread.start();
        return true;
    }

    private void configureFilter(Profile requestedProfile, int[] includedIds) {
        if (requestedProfile != Profile.RIDE_REPORT || includedIds == null || includedIds.length == 0) {
            standardFilter = null;
            extendedFilter = null;
            return;
        }
        boolean[] standard = new boolean[0x800];
        Set<Integer> extended = new HashSet<>();
        for (int id : includedIds) {
            if (id >= 0 && id < standard.length) standard[id] = true;
            else if (id >= 0 && id <= 0x1FFFFFFF) extended.add(id);
        }
        standardFilter = standard;
        extendedFilter = extended;
    }

    /**
     * Records a frame if active. Thread-safe and non-blocking for callers.
     */
    public void record(Can.Frame frame) {
        if (!recording.get() || frame == null) {
            return;
        }
        observedFrames.incrementAndGet();
        boolean[] standard = standardFilter;
        if (standard != null) {
            boolean included = frame.id >= 0 && frame.id < standard.length
                    ? standard[frame.id]
                    : extendedFilter != null && extendedFilter.contains(frame.id);
            if (!included) {
                filteredFrames.incrementAndGet();
                return;
            }
        }

        byte[] copy = null;
        if (frame.data != null) {
            int len = Math.min(frame.dlc, frame.data.length);
            copy = new byte[len];
            System.arraycopy(frame.data, 0, copy, 0, len);
        }

        long timeMicros = startTimeMs * 1_000L + Math.max(0L, (System.nanoTime() - startNanos) / 1_000L);
        QueuedFrame qf = new QueuedFrame(timeMicros, frame.id, frame.dlc, copy);
        BlockingQueue<QueuedFrame> q = this.queue;
        if (q != null && !q.offer(qf)) {
            // Queue full - bump dropped count
            droppedFrames.incrementAndGet();
        }
    }

    /**
     * Stops the active recording session, flushes remaining frames, and closes the file.
     *
     * @return the saved File, or null if was not recording.
     */
    public synchronized File stop() {
        if (!recording.compareAndSet(true, false)) {
            return null;
        }

        File saved = currentFile;
        Thread t = workerThread;
        if (t != null) {
            try {
                t.join(3000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            workerThread = null;
        }
        return saved;
    }

    public boolean isRecording() {
        return recording.get();
    }

    public File currentFile() {
        return currentFile;
    }

    public long frameCount() {
        return frameCount.get();
    }

    public long bytesWritten() {
        return bytesWritten.get();
    }

    public long droppedFrames() {
        return droppedFrames.get();
    }

    public long observedFrames() {
        return observedFrames.get();
    }

    public long filteredFrames() {
        return filteredFrames.get();
    }

    public Profile profile() {
        return profile;
    }

    public boolean chargingIntent() {
        return chargingIntent;
    }

    public String lastError() {
        return lastError;
    }

    public long startTimeMs() {
        return startTimeMs;
    }

    public long elapsedMs() {
        if (!recording.get()) {
            return 0;
        }
        return Math.max(0, System.currentTimeMillis() - startTimeMs);
    }

    // ----------------------------------------------------------- background writer

    private void writerLoop() {
        File file = currentFile;
        if (file == null) {
            return;
        }

        try (FileOutputStream fos = new FileOutputStream(file, true);
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(fos, StandardCharsets.UTF_8), BUFFER_SIZE)) {

            // Header comments with metadata
            String header = String.format(Locale.ROOT,
                    "# CAN Recording Session\n# Started: %d (%s)\n# Profile: %s\n"
                            + "# Intended session: %s\n# Interface: vcan0\n"
                            + "# Format: (timestamp) vcan0 ID#DATA\n",
                    startTimeMs, new java.util.Date(startTimeMs).toString(), profile.label,
                    chargingIntent ? "Charging" : "Automatic");
            writer.write(header);
            bytesWritten.addAndGet(header.length());

            StringBuilder line = new StringBuilder(64);
            long count = 0;
            long flushInterval = 0;
            long lastFlushMs = System.currentTimeMillis();

            while (recording.get() || !queue.isEmpty()) {
                QueuedFrame qf = queue.poll(500, TimeUnit.MILLISECONDS);
                if (qf == null) {
                    writer.flush();
                    lastFlushMs = System.currentTimeMillis();
                    continue;
                }

                line.setLength(0);
                line.append('(');
                appendTimestamp(line, qf.timeMicros);
                line.append(") vcan0 ");

                if (qf.id > 0x7FF) {
                    appendHex8(line, qf.id);
                } else {
                    appendHex3(line, qf.id);
                }

                if (qf.data != null) {
                    int n = Math.min(qf.dlc, qf.data.length);
                    for (int i = 0; i < n; i++) {
                        line.append(HEX_BYTES[qf.data[i] & 0xFF]);
                    }
                }
                line.append('\n');

                String str = line.toString();
                writer.write(str);
                bytesWritten.addAndGet(str.length());
                count++;
                frameCount.set(count);

                // Periodic flush every 250 frames or 500 ms
                long nowMs = System.currentTimeMillis();
                if (++flushInterval >= 250 || nowMs - lastFlushMs >= 500L) {
                    writer.flush();
                    flushInterval = 0;
                    lastFlushMs = nowMs;
                }
            }

            // Drain any lingering items remaining in queue
            QueuedFrame leftover;
            while ((leftover = queue.poll()) != null && leftover != POISON_PILL) {
                line.setLength(0);
                line.append('(');
                appendTimestamp(line, leftover.timeMicros);
                line.append(") vcan0 ");
                if (leftover.id > 0x7FF) {
                    appendHex8(line, leftover.id);
                } else {
                    appendHex3(line, leftover.id);
                }
                if (leftover.data != null) {
                    int n = Math.min(leftover.dlc, leftover.data.length);
                    for (int i = 0; i < n; i++) {
                        line.append(HEX_BYTES[leftover.data[i] & 0xFF]);
                    }
                }
                line.append('\n');
                String str = line.toString();
                writer.write(str);
                bytesWritten.addAndGet(str.length());
                count++;
                frameCount.set(count);
            }

            String footer = String.format(Locale.ROOT,
                    "# Completed: observed=%d recorded=%d filtered=%d dropped=%d\n",
                    observedFrames.get(), count, filteredFrames.get(), droppedFrames.get());
            writer.write(footer);
            bytesWritten.addAndGet(footer.length());
            writer.flush();
        } catch (IOException | InterruptedException e) {
            lastError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            recording.set(false);
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
        }
    }

    public static String formatDuration(long ms) {
        long s = ms / 1000;
        long m = s / 60;
        long h = m / 60;
        if (h > 0) {
            return String.format(Locale.ROOT, "%02d:%02d:%02d", h, m % 60, s % 60);
        }
        return String.format(Locale.ROOT, "%02d:%02d", m, s % 60);
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        char pre = "KMGTPE".charAt(exp - 1);
        return String.format(Locale.ROOT, "%.1f %cB", bytes / Math.pow(1024, exp), pre);
    }
}

