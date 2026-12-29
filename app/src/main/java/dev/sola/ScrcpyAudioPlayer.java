/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:5A4A8EE477 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaFormat;

import com.flyfishxu.kadb.stream.AdbStream;

import java.io.EOFException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import okio.BufferedSource;

/** Decodes scrcpy audio stream (Opus / AAC / FLAC) into Android AudioTrack PCM playback. */
final class ScrcpyAudioPlayer {
    private static final long PACKET_FLAG_CONFIG = 1L << 62;
    // SOLA-PROV:5A4A8EE477 | Sola proprietary code; reuse requires written permission (see LICENSE).
    private static final long PACKET_FLAG_KEY_FRAME = 1L << 61;
    private static final long PACKET_PTS_MASK = PACKET_FLAG_KEY_FRAME - 1;
    private static final int SAMPLE_RATE = 48000;
    private static final int CHANNELS = 2;

    private volatile boolean running;
    private volatile boolean muted;
    private MediaCodec codec;
    private AudioTrack track;

    void setMuted(boolean muted) {
        this.muted = muted;
        AudioTrack t = this.track;
        if (t != null) {
            try {
                t.setVolume(muted ? 0f : 1f);
            } catch (Exception ignored) {
            }
        }
    }

    boolean isMuted() {
        return muted;
    }

    void decodeLoop(AdbStream stream) {
        running = true;
        BufferedSource source = stream.getSource();
        try {
            int codecId;
            try {
                codecId = source.readInt();
            } catch (Exception ignored) {
                return;
            }
            if (codecId == 0 || codecId == 1) {
                return;
            }

            String mime = mimeForCodecId(codecId);
            int minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            AudioTrack audioTrack = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build())
                    .setBufferSizeInBytes(Math.max(minBuf, 2048))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build();
            audioTrack.setVolume(muted ? 0f : 1f);
            audioTrack.play();
            this.track = audioTrack;

            boolean configured = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            byte[] headerBuf = new byte[12];

            while (running && !source.exhausted()) {
                try {
                    source.readFully(headerBuf);
                } catch (EOFException eof) {
                    break;
                }
                ByteBuffer bb = ByteBuffer.wrap(headerBuf).order(ByteOrder.BIG_ENDIAN);
                long ptsAndFlags = bb.getLong(0);
                int packetSize = bb.getInt(8);
                if (packetSize <= 0 || packetSize > 1024 * 1024) {
                    break;
                }
                byte[] packetData = source.readByteArray(packetSize);
                boolean isConfig = (ptsAndFlags & PACKET_FLAG_CONFIG) != 0L;
                long pts = isConfig ? 0L : (ptsAndFlags & PACKET_PTS_MASK);

                if (isConfig && !configured) {
                    configured = initCodec(mime, packetData);
                    continue;
                }
                if (!configured) {
                    configured = initCodec(mime, null);
                }

                MediaCodec mc = this.codec;
                if (mc == null) break;

                int inIdx = mc.dequeueInputBuffer(10_000L);
                if (inIdx >= 0) {
                    ByteBuffer inBuf = mc.getInputBuffer(inIdx);
                    if (inBuf != null) {
                        inBuf.clear();
                        inBuf.put(packetData);
                        mc.queueInputBuffer(inIdx, 0, packetData.length, pts, 0);
                    }
                }

                int outIdx = mc.dequeueOutputBuffer(info, 0L);
                while (outIdx >= 0) {
                    ByteBuffer outBuf = mc.getOutputBuffer(outIdx);
                    if (outBuf != null && info.size > 0 && !muted) {
                        outBuf.position(info.offset);
                        outBuf.limit(info.offset + info.size);
                        byte[] pcm = new byte[info.size];
                        outBuf.get(pcm);
                        audioTrack.write(pcm, 0, pcm.length);
                    }
                    mc.releaseOutputBuffer(outIdx, false);
                    outIdx = mc.dequeueOutputBuffer(info, 0L);
                }
            }
        } catch (Exception ignored) {
        } finally {
            stop();
        }
    }

    private boolean initCodec(String mime, byte[] configPacket) throws Exception {
        MediaFormat format = MediaFormat.createAudioFormat(mime, SAMPLE_RATE, CHANNELS);
        if ("audio/opus".equals(mime) && configPacket != null) {
            ByteBuffer[] csd = extractOpusCsd(configPacket);
            if (csd != null) {
                format.setByteBuffer("csd-0", csd[0]);
                format.setByteBuffer("csd-1", csd[1]);
                format.setByteBuffer("csd-2", csd[2]);
            }
        }
        MediaCodec mc = MediaCodec.createDecoderByType(mime);
        mc.configure(format, null, null, 0);
        mc.start();
        this.codec = mc;
        return true;
    }

    private static String mimeForCodecId(int codecId) {
        switch (codecId) {
            case 0x6f707573: return "audio/opus";
            case 0x61616320: return "audio/mp4a-latm";
            case 0x666c6163: return "audio/flac";
            case 0x72617720: return "audio/raw";
            default: return "audio/opus";
        }
    }

    private static ByteBuffer[] extractOpusCsd(byte[] packet) {
        byte[] opusHdr = {'A', 'O', 'P', 'U', 'S', 'H', 'D', 'R'};
        byte[] opusHead = {'O', 'p', 'u', 's', 'H', 'e', 'a', 'd'};
        byte[] head = null;

        if (packet.length >= 24 && startsWith(packet, opusHdr)) {
            ByteBuffer bb = ByteBuffer.wrap(packet);
            bb.position(8);
            int len = (int) bb.getLong();
            if (len > 0 && bb.remaining() >= len) {
                head = new byte[len];
                bb.get(head);
            }
        } else if (packet.length >= 19 && startsWith(packet, opusHead)) {
            head = packet;
        }
        if (head == null || head.length < 19) return null;

        ByteBuffer csd0 = ByteBuffer.wrap(head);
        int preSkipSamples = (head[10] & 0xFF) | ((head[11] & 0xFF) << 8);
        long preSkipNs = preSkipSamples * 1_000_000_000L / 48_000L;
        ByteBuffer csd1 = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(preSkipNs);
        csd1.flip();
        ByteBuffer csd2 = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(80_000_000L);
        csd2.flip();
        return new ByteBuffer[]{csd0, csd1, csd2};
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) return false;
        }
        return true;
    }

    void stop() {
        running = false;
        AudioTrack t = this.track;
        this.track = null;
        if (t != null) {
            try {
                t.stop();
                t.release();
            } catch (Exception ignored) {
            }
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
}
