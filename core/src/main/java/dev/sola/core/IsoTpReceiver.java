package dev.sola.core;

import java.util.Arrays;

/** Receive-side ISO-TP assembly for classic CAN. The caller owns flow control. */
final class IsoTpReceiver {
    private byte[] payload;
    private int filled;
    private int nextSequence;

    boolean inProgress() {
        return payload != null;
    }

    byte[] accept(Can.Frame frame) {
        int bytes = frame.payloadLength();
        if (bytes == 0) throw new IllegalArgumentException("Empty ISO-TP frame");
        byte[] data = frame.data;
        int type = (data[0] & 0xF0) >>> 4;
        int low = data[0] & 0x0F;
        switch (type) {
            case 0:
                if (low == 0 || low >= bytes) throw new IllegalArgumentException("Truncated single frame");
                return Arrays.copyOfRange(data, 1, 1 + low);
            case 1:
                if (bytes != 8) throw new IllegalArgumentException("Truncated first frame");
                int total = (low << 8) | (data[1] & 0xFF);
                if (total <= 7) throw new IllegalArgumentException("Invalid first-frame length");
                payload = new byte[total];
                filled = 6;
                nextSequence = 1;
                System.arraycopy(data, 2, payload, 0, filled);
                return null;
            case 2:
                if (payload == null) return null;
                if (low != nextSequence) throw new IllegalArgumentException("ISO-TP sequence mismatch");
                int count = Math.min(7, payload.length - filled);
                if (bytes - 1 < count) throw new IllegalArgumentException("Truncated consecutive frame");
                System.arraycopy(data, 1, payload, filled, count);
                filled += count;
                nextSequence = (nextSequence + 1) & 0x0F;
                if (filled != payload.length) return null;
                byte[] complete = payload;
                payload = null;
                return complete;
            default:
                return null;
        }
    }
}
