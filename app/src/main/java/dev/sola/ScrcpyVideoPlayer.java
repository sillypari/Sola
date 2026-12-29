/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:DC539CFBD8 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Build;
import android.os.Process;
import android.view.Surface;

import com.flyfishxu.kadb.stream.AdbStream;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import okio.BufferedSource;

/**
 * Decodes scrcpy H.264 video frames to a {@link Surface} and optionally muxes
 * live H.264 packets into an MP4 file without re-encoding.
 */
final class ScrcpyVideoPlayer {
    interface Listener {
        void onVideoSizeChanged(int width, int height);
        void onStatus(String message);
        void onStreamEnded(String reason);
    }

    private static final long PACKET_FLAG_CONFIG = 1L << 62;
    // SOLA-PROV:DC539CFBD8 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static final long PACKET_FLAG_KEY_FRAME = 1L << 61;
    private static final long PACKET_PTS_MASK = PACKET_FLAG_KEY_FRAME - 1;
    private static final int MAX_GOP_PACKETS = 240;
    private static final int MAX_GOP_BYTES = 8 * 1024 * 1024;

    private static final class GopPacket {
        final byte[] data;
        final long pts;
        final boolean keyFrame;

        GopPacket(byte[] data, long pts, boolean keyFrame) {
            this.data = data;
            this.pts = pts;
            this.keyFrame = keyFrame;
        }
    }

    private volatile boolean running;
    private MediaCodec codec;
    private Thread outputThread;
    private int videoWidth = 800;
    private int videoHeight = 480;
    private byte[] cachedConfig;

    private final Object muxerLock = new Object();
    private final List<GopPacket> gopBuffer = new ArrayList<>();
    private int gopBufferBytes;
    private MediaMuxer muxer;
    private int muxerTrack = -1;
    private boolean muxerHasKeyFrame;
    private long lastMuxedPts = -1L;
    private long lastRawPts = -1L;
    private int muxedFrames;
    private File recordingFile;

    int videoWidth() {
        return videoWidth;
    }

    int videoHeight() {
        return videoHeight;
    }

    boolean isRecording() {
        synchronized (muxerLock) {
            return muxer != null;
        }
    }

    void decodeLoop(AdbStream stream, Surface surface, Listener listener) {
        running = true;
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
        } catch (Throwable ignored) {
        }
        BufferedSource source = stream.getSource();
        try {
            source.readByte(); // dummy byte
            source.readByteArray(64); // device name
            source.readInt(); // codec ID

            boolean configured = false;
            byte[] headerBuf = new byte[12];

            while (running && !source.exhausted()) {
                source.readFully(headerBuf);

                if ((headerBuf[0] & 0x80) != 0) {
                    ByteBuffer bb = ByteBuffer.wrap(headerBuf).order(ByteOrder.BIG_ENDIAN);
                    int w = bb.getInt(4);
                    int h = bb.getInt(8);
                    if (w > 0 && h > 0) {
                        boolean changed = (w != videoWidth || h != videoHeight);
                        videoWidth = w;
                        videoHeight = h;
                        if (changed && listener != null) {
                            listener.onVideoSizeChanged(w, h);
                            listener.onStatus("Mirroring active (" + w + " × " + h + ")");
                        }
                    }
                    if (!configured) {
                        configured = initDecoder(surface, videoWidth, videoHeight, listener);
                    }
                    continue;
                }

                if (!configured) {
                    configured = initDecoder(surface, videoWidth, videoHeight, listener);
                }

                MediaCodec mc = this.codec;
                if (mc == null) break;

                ByteBuffer bb = ByteBuffer.wrap(headerBuf).order(ByteOrder.BIG_ENDIAN);
                long ptsAndFlags = bb.getLong(0);
                int packetSize = bb.getInt(8);
                if (packetSize <= 0 || packetSize > 10 * 1024 * 1024) {
                    break;
                }

                byte[] packetData = source.readByteArray(packetSize);
                boolean isConfig = (ptsAndFlags & PACKET_FLAG_CONFIG) != 0L;
                boolean isKeyFrame = (ptsAndFlags & PACKET_FLAG_KEY_FRAME) != 0L;
                long pts = isConfig ? 0L : (ptsAndFlags & PACKET_PTS_MASK);

                handleRecordingPacket(packetData, pts, isConfig, isKeyFrame);

                int inIdx = -1;
                while (running && inIdx < 0) {
                    inIdx = mc.dequeueInputBuffer(20_000L);
                }
                if (!running || inIdx < 0) break;

                ByteBuffer inBuf = mc.getInputBuffer(inIdx);
                if (inBuf != null) {
                    inBuf.clear();
                    inBuf.put(packetData);
                    int flags = isConfig ? MediaCodec.BUFFER_FLAG_CODEC_CONFIG
                            : isKeyFrame ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    mc.queueInputBuffer(inIdx, 0, packetData.length, pts, flags);
                }
            }

            if (running && listener != null) {
                listener.onStreamEnded("Stream ended by scooter");
            }
        } catch (Exception e) {
            if (running && listener != null) {
                listener.onStreamEnded("Mirroring disconnected: " + e.getMessage());
            }
        } finally {
            stop();
        }
    }

    private boolean initDecoder(Surface surface, int w, int h, Listener listener) throws Exception {
        MediaCodec mc = configureLowLatencyDecoder(surface, w, h);
        mc.start();
        this.codec = mc;
        startOutputDrainThread(mc);
        if (listener != null) {
            listener.onVideoSizeChanged(w, h);
            listener.onStatus("Mirroring active (" + w + " × " + h + ")");
        }
        return true;
    }

    private static MediaCodec configureLowLatencyDecoder(Surface surface, int w, int h) throws Exception {
        MediaCodec mc = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaFormat lowLatency = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lowLatency.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
        }
        lowLatency.setInteger(MediaFormat.KEY_PRIORITY, 0);
        lowLatency.setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE);
        lowLatency.setInteger("vendor.qti-ext-dec-low-latency.enable", 1);
        try {
            mc.configure(lowLatency, surface, null, 0);
            return mc;
        } catch (Exception ignored) {
            try {
                mc.release();
            } catch (Exception ignored2) {
            }
        }
        MediaCodec fallback = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaFormat basic = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            basic.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
        }
        fallback.configure(basic, surface, null, 0);
        return fallback;
    }

    private void startOutputDrainThread(MediaCodec mc) {
        Thread outThread = new Thread(() -> {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
            } catch (Throwable ignored) {
            }
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (running) {
                try {
                    int outIdx = mc.dequeueOutputBuffer(info, 10_000L);
                    while (outIdx >= 0 && running) {
                        mc.releaseOutputBuffer(outIdx, true);
                        outIdx = mc.dequeueOutputBuffer(info, 0L);
                    }
                } catch (Exception e) {
                    if (running) {
                        break;
                    }
                }
            }
        }, "sola-scrcpy-vout");
        outThread.setDaemon(true);
        this.outputThread = outThread;
        outThread.start();
    }

    private void handleRecordingPacket(byte[] packetData, long pts, boolean isConfig, boolean isKeyFrame) {
        synchronized (muxerLock) {
            if (isConfig) {
                cachedConfig = packetData.clone();
                return;
            }
            if (isKeyFrame) {
                gopBuffer.clear();
                gopBufferBytes = 0;
            }
            if (gopBuffer.size() < MAX_GOP_PACKETS && gopBufferBytes + packetData.length <= MAX_GOP_BYTES) {
                if (!gopBuffer.isEmpty() || isKeyFrame) {
                    gopBuffer.add(new GopPacket(packetData, pts, isKeyFrame));
                    gopBufferBytes += packetData.length;
                }
            }
            if (muxer != null && muxerTrack >= 0) {
                writePacketToMuxerLocked(packetData, pts, isKeyFrame, false);
            }
        }
    }

    private void writePacketToMuxerLocked(byte[] packetData, long pts, boolean isKeyFrame, boolean capDeltaForPreroll) {
        if (!muxerHasKeyFrame) {
            if (!isKeyFrame) return;
            muxerHasKeyFrame = true;
            lastMuxedPts = 0L;
            lastRawPts = pts;
        } else {
            long rawDelta = pts > lastRawPts ? (pts - lastRawPts) : 1_000L;
            long step = capDeltaForPreroll ? Math.min(Math.max(1_000L, rawDelta), 33_333L) : Math.max(1_000L, rawDelta);
            lastMuxedPts += step;
            lastRawPts = pts;
        }
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        bi.offset = 0;
        bi.size = packetData.length;
        bi.presentationTimeUs = lastMuxedPts;
        bi.flags = isKeyFrame ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
        muxer.writeSampleData(muxerTrack, ByteBuffer.wrap(packetData), bi);
        muxedFrames++;
    }

    void startRecording(File outputMp4) throws Exception {
        synchronized (muxerLock) {
            if (muxer != null) return;
            if (cachedConfig == null) {
                throw new IllegalStateException("Wait for video stream to initialize before recording.");
            }
            MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoWidth, videoHeight);
            applyAvcConfig(format, cachedConfig);

            MediaMuxer m = new MediaMuxer(outputMp4.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int track = m.addTrack(format);
            m.start();

            this.muxer = m;
            this.muxerTrack = track;
            this.muxerHasKeyFrame = false;
            this.lastMuxedPts = -1L;
            this.lastRawPts = -1L;
            this.muxedFrames = 0;
            this.recordingFile = outputMp4;

            if (!gopBuffer.isEmpty() && gopBuffer.get(0).keyFrame) {
                for (GopPacket pkt : gopBuffer) {
                    writePacketToMuxerLocked(pkt.data, pkt.pts, pkt.keyFrame, true);
                }
            }
        }
    }

    File stopRecording() {
        synchronized (muxerLock) {
            MediaMuxer m = this.muxer;
            File file = this.recordingFile;
            int frames = this.muxedFrames;
            this.muxer = null;
            this.muxerTrack = -1;
            this.muxerHasKeyFrame = false;
            this.lastMuxedPts = -1L;
            this.lastRawPts = -1L;
            this.muxedFrames = 0;
            this.recordingFile = null;
            if (m != null) {
                try {
                    if (frames > 0) m.stop();
                } catch (Exception ignored) {
                }
                try {
                    m.release();
                } catch (Exception ignored) {
                }
            }
            return (frames > 0 && file != null && file.exists()) ? file : null;
        }
    }

    void stop() {
        running = false;
        Thread out = this.outputThread;
        this.outputThread = null;
        if (out != null) {
            out.interrupt();
            try {
                out.join(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        stopRecording();
        synchronized (muxerLock) {
            gopBuffer.clear();
            gopBufferBytes = 0;
        }
        MediaCodec mc = this.codec;
        this.codec = null;
        if (mc != null) {
            try {
                mc.stop();
                mc.release();
            } catch (Exception ignored) {
            }
        }
    }

    private static void applyAvcConfig(MediaFormat format, byte[] config) {
        byte[][] csd = splitAvcConfig(config);
        if (csd[0] != null && csd[1] != null) {
            format.setByteBuffer("csd-0", ByteBuffer.wrap(csd[0]));
            format.setByteBuffer("csd-1", ByteBuffer.wrap(csd[1]));
        } else {
            format.setByteBuffer("csd-0", ByteBuffer.wrap(config));
        }
    }

    /**
     * Splits an H.264 Annex-B config blob (typically SPS + PPS) into {@code [sps, pps]}
     * with Annex-B start codes preserved so {@link MediaMuxer} builds a valid {@code avcC} box.
     */
    static byte[][] splitAvcConfig(byte[] data) {
        byte[] sps = null;
        byte[] pps = null;
        if (data == null || data.length < 5) {
            return new byte[][]{null, null};
        }
        int nalStart = findStartCode(data, 0);
        while (nalStart >= 0) {
            int prefixLen = (nalStart + 3 < data.length && data[nalStart + 2] == 0) ? 4 : 3;
            int headerIdx = nalStart + prefixLen;
            int nextStart = findStartCode(data, headerIdx);
            int nalEnd = nextStart >= 0 ? nextStart : data.length;
            if (headerIdx < nalEnd) {
                int nalType = data[headerIdx] & 0x1F;
                if (nalType == 7 && sps == null) {
                    sps = Arrays.copyOfRange(data, nalStart, nalEnd);
                } else if (nalType == 8 && pps == null) {
                    pps = Arrays.copyOfRange(data, nalStart, nalEnd);
                }
            }
            nalStart = nextStart;
        }
        return new byte[][]{sps, pps};
    }

    private static int findStartCode(byte[] data, int fromIndex) {
        int limit = data.length - 3;
        for (int i = Math.max(0, fromIndex); i <= limit; i++) {
            if (data[i] == 0 && data[i + 1] == 0) {
                if (data[i + 2] == 1) {
                    return i;
                }
                if (i + 3 < data.length && data[i + 2] == 0 && data[i + 3] == 1) {
                    return i;
                }
            }
        }
        return -1;
    }
}
