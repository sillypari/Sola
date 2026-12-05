package dev.sola.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Lightweight ISO 14229 UDS-over-ISO-TP client running on top of {@link Rpc}.
 *
 * <p>Supports single-frame and multi-frame requests/responses, ISO-TP Flow Control (0x30),
 * {@code 0x78} responsePending retries, SecurityAccess ({@code 0x27}), and VCU VIN
 * read/write ({@code 22 F1 90} / {@code 2E F1 90}).
 */
public final class UdsClient {

    /** Subscribes callers to incoming CAN frames without opening a duplicate gRPC stream when Bus is live. */
    public interface FrameSource {
        AutoCloseable subscribe(Consumer<Can.Frame> consumer);
    }

    /** Hardware/gRPC transport abstraction for sending 8-byte CAN frames. */
    public interface FrameSender {
        void send(int canId, byte[] data8) throws Exception;
    }

    public static final class UdsException extends Exception {
        public enum Reason { NO_RESPONSE, INCOMPLETE, INVALID_RESPONSE, ECU_REJECTED }

        public final int sid;
        public final int nrc;
        public final Reason reason;

        public UdsException(String message) {
            this(Reason.INVALID_RESPONSE, message);
        }

        private UdsException(Reason reason, String message) {
            super(message);
            this.sid = -1;
            this.nrc = -1;
            this.reason = reason;
        }

        public UdsException(int sid, int nrc) {
            super(String.format(Locale.US, "UDS NRC on SID 0x%02X: 0x%02X (%s)", sid, nrc, describeNrc(nrc)));
            this.sid = sid;
            this.nrc = nrc;
            this.reason = Reason.ECU_REJECTED;
        }
    }

    private UdsClient() {
    }

    /** Creates a {@link FrameSender} backed by {@link Rpc#writeCanFrame(int, byte[])}. */
    public static FrameSender rpcSender(Rpc rpc) {
        return (canId, data8) -> {
            Msg.Response result = rpc.writeCanFrame(canId, data8);
            if (!result.ok()) {
                throw new IllegalStateException(
                        result.message.isEmpty() ? "Scooter rejected the CAN send" : result.message);
            }
        };
    }

    /** Fallback {@link FrameSource} backed by a scoped {@link Rpc#dumpCanFrames} stream. */
    public static FrameSource rpcStreamSource(Rpc rpc) {
        return consumer -> {
            Rpc.Cancel cancel = rpc.dumpCanFrames(new Rpc.FrameSink() {
                @Override
                public void frame(Can.Frame frame) {
                    consumer.accept(frame);
                }

                @Override
                public void ended(String reason) {
                }
            });
            return cancel::close;
        };
    }

    /** Reads the 17-character VCU VIN via UDS {@code 22 F1 90} on {@code 0x786 -> 0x7B0}. */
    public static String readVin(FrameSender sender, FrameSource source) throws Exception {
        byte[] resp = exchange(sender, source, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId,
                new byte[]{0x22, (byte) 0xF1, (byte) 0x90}, 4000, null);
        if (resp.length < 20 || (resp[0] & 0xFF) != 0x62
                || (resp[1] & 0xFF) != 0xF1 || (resp[2] & 0xFF) != 0x90) {
            throw new UdsException("Unexpected 22 F1 90 response: " + Can.Frame.formatHex(resp, resp.length));
        }
        return new String(resp, 3, 17, StandardCharsets.US_ASCII);
    }

    /**
     * Wakes CAN NM ({@code 0x003}), enters Extended Diagnostic Session ({@code 10 03}),
     * and unlocks SecurityAccess Level 01 ({@code 27 01 -> 27 02}) for {@code ecu}.
     */
    public static void unlockExtendedSecurity(FrameSender sender, FrameSource source,
                                              SeedKey.Ecu ecu, Consumer<String> logger) throws Exception {
        unlockExtendedSecurity(sender, source, ecu, ecu, true, logger);
    }

    private static void wakeCanNm(FrameSender sender, Consumer<String> logger) throws Exception {
        log(logger, "[CAN] Sending NM wake frame 0x003...");
        sender.send(0x003, new byte[]{0x01, 0, 0, 0, 0, 0, 0, 0});
        Thread.sleep(120);
    }

    private static void unlockExtendedSecurity(FrameSender sender, FrameSource source,
                                               SeedKey.Ecu ecu, SeedKey.Ecu keyAlgorithmEcu,
                                               boolean sendWake,
                                               Consumer<String> logger) throws Exception {
        if (ecu == null) throw new IllegalArgumentException("ECU must not be null");
        if (keyAlgorithmEcu == null) throw new IllegalArgumentException("Security key ECU must not be null");

        if (sendWake) {
            wakeCanNm(sender, logger);
        }

        log(logger, String.format(Locale.US,
                "[UDS] Entering Extended Session (10 03) on %s 0x%03X -> 0x%03X...",
                ecu.name(), ecu.txId, ecu.rxId));
        byte[] ses = exchange(sender, source, ecu.txId, ecu.rxId,
                new byte[]{0x10, 0x03}, 3000, logger);
        if (ses.length < 2 || (ses[0] & 0xFF) != 0x50 || (ses[1] & 0xFF) != 0x03) {
            throw new UdsException("Extended session rejected: " + Can.Frame.formatHex(ses, ses.length));
        }
        log(logger, "[UDS] Extended Session ACK: " + Can.Frame.formatHex(ses, ses.length));

        log(logger, String.format(Locale.US, "[UDS] Requesting %s SecurityAccess Level 01 seed (27 01)...", ecu.name()));
        byte[] seedResp = exchange(sender, source, ecu.txId, ecu.rxId,
                new byte[]{0x27, 0x01}, 3000, logger);
        if (seedResp.length < 3 || (seedResp[0] & 0xFF) != 0x67 || (seedResp[1] & 0xFF) != 0x01) {
            throw new UdsException("Seed request failed: " + Can.Frame.formatHex(seedResp, seedResp.length));
        }
        byte[] seed = Arrays.copyOfRange(seedResp, 2, seedResp.length);
        log(logger, "[UDS] Seed (" + seed.length + " B): " + Can.Frame.formatHex(seed, seed.length));

        if (SeedKey.isAllZero(seed)) {
            log(logger, "[UDS] ECU returned zero seed (SecurityAccess already unlocked).");
            return;
        }

        if (keyAlgorithmEcu != ecu) {
            log(logger, "[UDS] Using " + keyAlgorithmEcu.name() + " SecurityAccess key table for "
                    + ecu.name() + ".");
        }
        byte[] key = SeedKey.generateKey(keyAlgorithmEcu, "01", seed);
        byte[] keyReq = new byte[2 + key.length];
        keyReq[0] = 0x27;
        keyReq[1] = 0x02;
        System.arraycopy(key, 0, keyReq, 2, key.length);
        log(logger, "[UDS] Sending derived key (27 02, " + key.length + " B)...");
        byte[] keyResp = exchange(sender, source, ecu.txId, ecu.rxId, keyReq, 3500, logger);
        if (keyResp.length < 2 || (keyResp[0] & 0xFF) != 0x67 || (keyResp[1] & 0xFF) != 0x02) {
            throw new UdsException("SecurityAccess key rejected: " + Can.Frame.formatHex(keyResp, keyResp.length));
        }
        log(logger, "[UDS] SecurityAccess Level 01 granted (67 02).");
    }

    /**
     * Unlocks {@code ecu} via {@code 10 03 -> 27 01/02} and issues UDS {@code ECUReset}
     * HardReset ({@code 11 01}), matching OlaDiagnostics {@code initBmsHardReset}.
     */
    public static byte[] hardReset(FrameSender sender, FrameSource source,
                                   SeedKey.Ecu ecu, Consumer<String> logger) throws Exception {
        return hardReset(sender, source, ecu, ecu, logger);
    }

    /**
     * Variant used when the target ECU deliberately shares another controller's seed-key table.
     * Ola Gen 3 vehicles use the VCU table when unlocking the MCU.
     */
    public static byte[] hardReset(FrameSender sender, FrameSource source,
                                   SeedKey.Ecu ecu, SeedKey.Ecu keyAlgorithmEcu,
                                   Consumer<String> logger) throws Exception {
        unlockExtendedSecurity(sender, source, ecu, keyAlgorithmEcu, true, logger);

        log(logger, String.format(Locale.US,
                "[UDS] Sending ECUReset HardReset (11 01) on %s 0x%03X...", ecu.name(), ecu.txId));
        byte[] resp = exchange(sender, source, ecu.txId, ecu.rxId,
                new byte[]{0x11, 0x01}, 4000, logger);
        if (resp.length < 2 || (resp[0] & 0xFF) != 0x51 || (resp[1] & 0xFF) != 0x01) {
            throw new UdsException("Unexpected 11 01 response: " + Can.Frame.formatHex(resp, resp.length));
        }
        log(logger, "[UDS] " + ecu.name() + " ECUReset HardReset ACK: " + Can.Frame.formatHex(resp, resp.length));
        return resp;
    }

    /**
     * Unlocks VCU SecurityAccess (10 03 -> 27 01/02) and writes {@code vin17} to DID {@code F190},
     * followed by a {@code 22 F1 90} verification readback.
     */
    public static String writeVcuVin(FrameSender sender, FrameSource source, String vin17, Consumer<String> logger)
            throws Exception {
        if (vin17 == null || vin17.length() != 17) {
            throw new IllegalArgumentException("VIN must be exactly 17 ASCII characters.");
        }
        byte[] vinBytes = vin17.getBytes(StandardCharsets.US_ASCII);
        if (vinBytes.length != 17) {
            throw new IllegalArgumentException("VIN must be pure ASCII (17 bytes).");
        }

        wakeCanNm(sender, logger);

        String before = tryReadVinQuiet(sender, source);
        log(logger, "[UDS] Current VCU VIN (22 F1 90): " + (before.isEmpty() ? "(unreadable/timeout)" : before));

        unlockExtendedSecurity(sender, source, SeedKey.Ecu.VCU, SeedKey.Ecu.VCU, false, logger);

        // Keep session alive right before multi-frame DID write
        sender.send(SeedKey.Ecu.VCU.txId, padFrame(new byte[]{0x02, 0x3E, (byte) 0x80}));
        Thread.sleep(50);

        byte[] writePayload = new byte[3 + vinBytes.length];
        writePayload[0] = 0x2E;
        writePayload[1] = (byte) 0xF1;
        writePayload[2] = (byte) 0x90;
        System.arraycopy(vinBytes, 0, writePayload, 3, vinBytes.length);

        log(logger, "[UDS] Writing VIN '" + vin17 + "' via ISO-TP 2E F1 90 (20 bytes)...");
        byte[] writeResp = exchange(sender, source, SeedKey.Ecu.VCU.txId, SeedKey.Ecu.VCU.rxId,
                writePayload, 5000, logger);
        if (writeResp.length < 3 || (writeResp[0] & 0xFF) != 0x6E
                || (writeResp[1] & 0xFF) != 0xF1 || (writeResp[2] & 0xFF) != 0x90) {
            throw new UdsException("VIN write did not return 6E F1 90: "
                    + Can.Frame.formatHex(writeResp, writeResp.length));
        }
        log(logger, "[UDS] WriteDataByIdentifier ACK: " + Can.Frame.formatHex(writeResp, writeResp.length));

        Thread.sleep(150);
        String verified = readVin(sender, source);
        if (!verified.equals(vin17)) throw new UdsException("VIN readback did not match the requested value");
        log(logger, "[UDS] Readback verification (22 F1 90): " + verified);
        return verified;
    }

    private static String tryReadVinQuiet(FrameSender sender, FrameSource source) {
        try {
            return readVin(sender, source);
        } catch (Exception ignored) {
            return "";
        }
    }

    /**
     * Queries BMS passive balancing calibration DIDs ({@code E417/27/18/25/24/2E/30/C4/C5/C6}
     * and {@code E10C}) over {@code 0x78E -> 0x7B1} and feeds decoded responses into {@code live}.
     */
    public static int readBmsCalibration(FrameSender sender, FrameSource source, Live live, Consumer<String> logger)
            throws Exception {
        final int txId = SeedKey.Ecu.BMS.txId;
        final int rxId = SeedKey.Ecu.BMS.rxId;
        sender.send(0x003, new byte[]{0x01, 0, 0, 0, 0, 0, 0, 0});
        Thread.sleep(60);

        int[][] dids = {
                {0xE4, 0x17}, {0xE4, 0x27}, {0xE4, 0x18},
                {0xE4, 0x25}, {0xE4, 0x24}, {0xE4, 0x2E},
                {0xE4, 0x30}, {0xE4, 0xC4}, {0xE4, 0xC5},
                {0xE4, 0xC6}, {0xE1, 0x0C}
        };
        int ok = 0;
        for (int[] d : dids) {
            try {
                byte[] resp = exchange(sender, source, txId, rxId,
                        new byte[]{0x22, (byte) d[0], (byte) d[1]}, 1200, logger);
                if (live != null && resp != null && resp.length >= 4 && (resp[0] & 0xFF) == 0x62) {
                    live.ingestUdsPayload(rxId, resp);
                }
                ok++;
            } catch (Exception e) {
                log(logger, String.format(Locale.US, "[BMS] DID 22 %02X %02X: %s", d[0], d[1], e.getMessage()));
            }
        }
        return ok;
    }

    /** Executes one full ISO-TP UDS request/response exchange on {@code txId -> rxId}. */
    public static byte[] exchange(FrameSender sender, FrameSource source, int txId, int rxId,
                                  byte[] payload, long timeoutMs, Consumer<String> logger) throws Exception {
        return exchange(sender, source, txId, rxId, payload, timeoutMs, logger, () -> true);
    }

    static byte[] exchange(FrameSender sender, FrameSource source, int txId, int rxId,
                           byte[] payload, long timeoutMs, Consumer<String> logger,
                           BooleanSupplier connected) throws Exception {
        if (payload == null || payload.length == 0 || payload.length > 4095) {
            throw new IllegalArgumentException("Invalid UDS payload length");
        }
        BlockingQueue<Can.Frame> rxQueue = new LinkedBlockingQueue<>(1024);
        try (AutoCloseable sub = source.subscribe(frame -> {
            if (frame != null && frame.id == rxId && frame.payloadLength() > 0) {
                rxQueue.offer(frame);
            }
        })) {
            rxQueue.clear();
            if (!connected.getAsBoolean()) throw new IllegalStateException("CAN stream unavailable");
            long deadline = nowMs() + timeoutMs;

            if (payload.length <= 7) {
                byte[] sf = new byte[8];
                sf[0] = (byte) payload.length;
                System.arraycopy(payload, 0, sf, 1, payload.length);
                sender.send(txId, sf);
            } else {
                sendMultiFrame(sender, rxQueue, txId, payload, deadline, logger);
            }

            return receiveIsoTpResponse(sender, rxQueue, txId, payload, deadline, connected);
        }
    }

    private static void sendMultiFrame(FrameSender sender, BlockingQueue<Can.Frame> rxQueue,
                                       int txId, byte[] payload, long deadline, Consumer<String> logger)
            throws Exception {
        int len = payload.length;
        byte[] ff = new byte[8];
        ff[0] = (byte) (0x10 | ((len >>> 8) & 0x0F));
        ff[1] = (byte) (len & 0xFF);
        System.arraycopy(payload, 0, ff, 2, 6);
        sender.send(txId, ff);

        // Wait for ISO-TP Flow Control (0x30 / 0x31 / 0x32) or immediate Negative Response (7F)
        int blockSize = 0;
        int stMinMs = 15;
        while (true) {
            Can.Frame f = pollUntil(rxQueue, deadline, "Timeout waiting for ISO-TP Flow Control on 0x7B0");
            int pciType = (f.data[0] & 0xF0);
            if (pciType == 0x30 && f.payloadLength() >= 3) {
                int fs = f.data[0] & 0x0F;
                if (fs == 0x00) {
                    blockSize = f.data[1] & 0xFF;
                    stMinMs = decodeStMinMs(f.data[2] & 0xFF);
                    break;
                } else if (fs == 0x01) {
                    continue; // Wait (WT)
                } else {
                    throw new UdsException("ECU Flow Control overflow (0x32)");
                }
            } else if (pciType == 0x00 && f.payloadLength() >= 4 && (f.data[1] & 0xFF) == 0x7F) {
                int nrc = f.data[3] & 0xFF;
                if (nrc == 0x78) {
                    continue;
                }
                throw new UdsException(f.data[2] & 0xFF, nrc);
            }
        }

        if (logger != null) {
            logger.accept(String.format(Locale.US, "[ISO-TP] FC CTS received (BS=%d, STmin=%dms)", blockSize, stMinMs));
        }

        int offset = 6;
        int seq = 1;
        int blockCount = 0;
        while (offset < len) {
            if (blockSize > 0 && blockCount >= blockSize) {
                // Wait for next Flow Control CTS before continuing
                while (true) {
                    Can.Frame f = pollUntil(rxQueue, deadline, "Timeout waiting for subsequent Flow Control CTS");
                    if ((f.data[0] & 0xF0) == 0x30 && f.payloadLength() >= 3) {
                        int fs = f.data[0] & 0x0F;
                        if (fs == 0x00) {
                            blockSize = f.data[1] & 0xFF;
                            stMinMs = decodeStMinMs(f.data[2] & 0xFF);
                            blockCount = 0;
                            break;
                        } else if (fs == 0x02) {
                            throw new UdsException("ECU Flow Control overflow (0x32)");
                        }
                    }
                }
            }

            if (stMinMs > 0) {
                Thread.sleep(stMinMs);
            }

            byte[] cf = new byte[8];
            cf[0] = (byte) (0x20 | (seq & 0x0F));
            int chunk = Math.min(7, len - offset);
            System.arraycopy(payload, offset, cf, 1, chunk);
            sender.send(txId, cf);

            offset += chunk;
            seq = (seq + 1) & 0x0F;
            blockCount++;
        }
    }

    private static byte[] receiveIsoTpResponse(FrameSender sender, BlockingQueue<Can.Frame> rxQueue,
                                               int txId, byte[] request, long deadline,
                                               BooleanSupplier connected) throws Exception {
        int requestSid = request[0] & 0xFF;
        int positiveSid = (requestSid + 0x40) & 0xFF;
        long hardDeadline = deadline + 6000;
        IsoTpReceiver receiver = new IsoTpReceiver();
        boolean pending = false;
        long nextFragmentDeadline = Long.MAX_VALUE;
        while (true) {
            long waitDeadline = Math.min(nextFragmentDeadline, deadline);
            Can.Frame frame = pollUntil(rxQueue, waitDeadline, connected);
            if (frame == null) {
                if (receiver.inProgress() || pending) {
                    throw new UdsException(UdsException.Reason.INCOMPLETE, "ECU reply did not finish");
                }
                throw new UdsException(UdsException.Reason.NO_RESPONSE, "ECU did not reply");
            }
            byte[] data = frame.data;
            int length = frame.payloadLength();
            int type = (data[0] & 0xF0) >>> 4;
            if (type == 0 || type == 1) {
                int start = type == 0 ? 1 : 2;
                if (length <= start) continue;
                int sid = data[start] & 0xFF;
                if (sid == 0x7F && type == 0) {
                    if (length <= start + 1 || (data[start + 1] & 0xFF) != requestSid) continue;
                    byte[] reply = accept(receiver, frame);
                    if (reply.length < 3) throw new UdsException("Truncated negative response");
                    int nrc = reply[2] & 0xFF;
                    if (nrc != 0x78) throw new UdsException(requestSid, nrc);
                    pending = true;
                    deadline = Math.min(hardDeadline, Math.max(deadline, nowMs() + 3000));
                    continue;
                }
                if (sid != positiveSid) continue;
                if (requestSid == DtcReport.SERVICE && request.length > 1) {
                    if (length <= start + 1 || (type == 0 && (data[0] & 0x0F) < 2)) {
                        throw new UdsException("DTC reply has no subfunction");
                    }
                    if ((data[start + 1] & 0xFF) != (request[1] & 0x7F)) continue;
                }
                if (receiver.inProgress()) throw new UdsException("New response before previous reply finished");
            }

            byte[] payload = accept(receiver, frame);
            if (payload != null) return payload;
            if (receiver.inProgress() && (type == 1 || type == 2)) {
                if (type == 1) {
                    if (!connected.getAsBoolean()) throw new IllegalStateException("CAN stream ended");
                    sender.send(txId, new byte[]{0x30, 0x00, 0x14, 0, 0, 0, 0, 0});
                }
                nextFragmentDeadline = nowMs() + 1500;
            }
        }
    }

    private static byte[] accept(IsoTpReceiver receiver, Can.Frame frame) throws UdsException {
        try {
            return receiver.accept(frame);
        } catch (IllegalArgumentException e) {
            throw new UdsException(e.getMessage());
        }
    }

    private static long nowMs() {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }

    private static Can.Frame pollUntil(BlockingQueue<Can.Frame> queue, long deadlineMs,
                                       BooleanSupplier connected) throws InterruptedException {
        while (connected.getAsBoolean()) {
            long remaining = deadlineMs - nowMs();
            if (remaining <= 0) return null;
            Can.Frame frame = queue.poll(Math.min(remaining, 100), TimeUnit.MILLISECONDS);
            if (frame != null && connected.getAsBoolean()) return frame;
        }
        throw new IllegalStateException("CAN stream ended");
    }

    private static Can.Frame pollUntil(BlockingQueue<Can.Frame> queue, long deadlineMs,
                                       String timeoutMsg) throws Exception {
        Can.Frame frame = pollUntil(queue, deadlineMs, () -> true);
        if (frame == null) throw new UdsException(UdsException.Reason.NO_RESPONSE, timeoutMsg);
        return frame;
    }

    private static int decodeStMinMs(int raw) {
        if (raw <= 0x7F) {
            return Math.max(5, raw);
        }
        return 5; // 0xF1..0xF9 is sub-millisecond; floor at 5ms over gRPC/vcan bridge
    }

    private static byte[] padFrame(byte[] shortData) {
        byte[] out = new byte[8];
        System.arraycopy(shortData, 0, out, 0, Math.min(8, shortData.length));
        return out;
    }

    private static void log(Consumer<String> logger, String line) {
        if (logger != null) {
            logger.accept(line);
        }
    }

    public static String describeNrc(int nrc) {
        switch (nrc) {
            case 0x10: return "generalReject";
            case 0x11: return "serviceNotSupported";
            case 0x12: return "subFunctionNotSupported";
            case 0x13: return "incorrectMessageLengthOrInvalidFormat";
            case 0x22: return "conditionsNotCorrect";
            case 0x24: return "requestSequenceError";
            case 0x31: return "requestOutOfRange";
            case 0x33: return "securityAccessDenied";
            case 0x35: return "invalidKey";
            case 0x36: return "exceedNumberOfAttempts";
            case 0x37: return "requiredTimeDelayNotExpired";
            case 0x72: return "generalProgrammingFailure";
            case 0x78: return "responsePending";
            case 0x7E: return "subFunctionNotSupportedInActiveSession";
            case 0x7F: return "serviceNotSupportedInActiveSession";
            default: return "unknownNrc";
        }
    }
}
