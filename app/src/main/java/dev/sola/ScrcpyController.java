/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:081525DA63 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.os.Process;

import com.flyfishxu.kadb.stream.AdbStream;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import okio.BufferedSink;

/** Sends scrcpy touch and keycode packets over the control ADB stream. */
final class ScrcpyController {
    // SOLA-PROV:081525DA63 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    private static final byte TYPE_INJECT_KEYCODE = 0;
    private static final byte TYPE_INJECT_TOUCH_EVENT = 2;

    private final ExecutorService txExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(() -> {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
            } catch (Throwable ignored) {
            }
            r.run();
        }, "sola-scrcpy-ctrl");
        t.setDaemon(true);
        return t;
    });
    private final AtomicReference<byte[]> pendingMove = new AtomicReference<>();
    private volatile AdbStream controlStream;

    void attach(AdbStream stream) {
        this.controlStream = stream;
    }

    void sendKeycode(int keycode) {
        byte[] down = buildKeyPacket((byte) 0, keycode);
        byte[] up = buildKeyPacket((byte) 1, keycode);
        txExecutor.execute(() -> {
            AdbStream stream = controlStream;
            if (stream == null) return;
            try {
                BufferedSink sink = stream.getSink();
                sink.write(down);
                sink.write(up);
                sink.flush();
            } catch (Exception ignored) {
            }
        });
    }

    void sendTouchEvent(int action, long pointerId, float touchX, float touchY,
                        int viewWidth, int viewHeight, int videoWidth, int videoHeight,
                        float pressure, boolean isRotated) {
        if (controlStream == null || viewWidth <= 0 || viewHeight <= 0
                || videoWidth <= 0 || videoHeight <= 0) {
            return;
        }
        float normX = clamp01(touchX / (float) viewWidth);
        float normY = clamp01(touchY / (float) viewHeight);

        int targetX;
        int targetY;
        if (isRotated) {
            targetX = clampInt((int) (normY * videoWidth), videoWidth - 1);
            targetY = clampInt((int) ((1.0f - normX) * videoHeight), videoHeight - 1);
        } else {
            targetX = clampInt((int) (normX * videoWidth), videoWidth - 1);
            targetY = clampInt((int) (normY * videoHeight), videoHeight - 1);
        }

        ByteBuffer buf = ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN);
        buf.put(TYPE_INJECT_TOUCH_EVENT);
        buf.put((byte) action);
        buf.putLong(pointerId);
        buf.putInt(targetX);
        buf.putInt(targetY);
        buf.putShort((short) videoWidth);
        buf.putShort((short) videoHeight);
        short u16Pressure = (short) Math.max(0, Math.min(0xFFFF, (int) (pressure * 0xFFFF)));
        buf.putShort(u16Pressure);
        int button = (action == 1) ? 0 : 1;
        buf.putInt(button);
        buf.putInt(button);
        byte[] bytes = buf.array();

        if (action == 2) {
            boolean wasEmpty = pendingMove.getAndSet(bytes) == null;
            if (wasEmpty) {
                txExecutor.execute(() -> {
                    byte[] latest = pendingMove.getAndSet(null);
                    AdbStream stream = controlStream;
                    if (latest == null || stream == null) return;
                    try {
                        BufferedSink sink = stream.getSink();
                        sink.write(latest);
                        sink.flush();
                    } catch (Exception ignored) {
                    }
                });
            }
            return;
        }

        pendingMove.set(null);
        txExecutor.execute(() -> {
            AdbStream stream = controlStream;
            if (stream == null) return;
            try {
                BufferedSink sink = stream.getSink();
                sink.write(bytes);
                sink.flush();
            } catch (Exception ignored) {
            }
        });
    }

    void close() {
        pendingMove.set(null);
        AdbStream stream = controlStream;
        controlStream = null;
        if (stream != null) {
            try {
                stream.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static byte[] buildKeyPacket(byte action, int keycode) {
        ByteBuffer buf = ByteBuffer.allocate(14).order(ByteOrder.BIG_ENDIAN);
        buf.put(TYPE_INJECT_KEYCODE);
        buf.put(action);
        buf.putInt(keycode);
        buf.putInt(0);
        buf.putInt(0);
        return buf.array();
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static int clampInt(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }
}
