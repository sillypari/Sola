/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:80D52BDB91 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The CAN signal table: 226 messages, 1260 signals, decoded from a JSON file
 * shaped like the one Axiom ships.
 *
 * <p>Every signal in that file is Intel (little-endian), so the Motorola branch
 * is kept only so an edited table does not silently decode as garbage.
 *
 * <p>Bit numbering is the DBC one: bit 0 is the least significant bit of byte 0,
 * and an Intel signal runs upward from {@code startbit}. Values are
 * {@code raw * scaling + offset}.
 */
public final class Dbc {

    /** One signal inside a message. */
    public static final class Signal {
        public final String name;
        public final int startBit;
        public final int bitLength;
        public final boolean intel;
        // SOLA-PROV:80D52BDB91 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
        public final boolean signed;
        public final double scaling;
        public final double offset;
        public final String units;

        public final int minByte;
        public final int maxByte;
        public final int shift;
        public final long mask;
        public final long signMask;

        Signal(String name, int startBit, int bitLength, boolean intel,
               boolean signed, double scaling, double offset, String units) {
            this.name = name;
            this.startBit = startBit;
            this.bitLength = bitLength;
            this.intel = intel;
            this.signed = signed;
            this.scaling = scaling;
            this.offset = offset;
            this.units = units == null ? "" : units;

            this.minByte = startBit >> 3;
            int endBit = startBit + bitLength;
            this.maxByte = (endBit + 7) >> 3;
            this.shift = startBit - (minByte << 3);
            this.mask = bitLength >= 64 ? -1L : ((1L << bitLength) - 1L);
            this.signMask = (signed && bitLength < 64) ? (1L << (bitLength - 1)) : 0L;
        }

        /** The physical value of this signal inside an 8-byte payload. */
        public double value(byte[] payload) {
            long raw = raw(payload);
            return raw * scaling + offset;
        }

        boolean fits(int bytes) {
            if (bitLength <= 0 || bitLength > 64 || startBit < 0) return false;
            if (intel) return maxByte <= bytes;
            int pos = startBit;
            for (int i = 0; i < bitLength; i++) {
                if ((pos >> 3) >= bytes) return false;
                pos = (pos & 7) == 0 ? pos + 15 : pos - 1;
            }
            return true;
        }

        /** The un-scaled integer, which is what the raw view shows. */
        public long raw(byte[] payload) {
            if (payload == null || payload.length == 0
                    || bitLength <= 0 || bitLength > 64) {
                return 0;
            }
            long value = 0;
            if (intel) {
                if (minByte >= payload.length) {
                    return 0;
                }
                int limit = Math.min(payload.length, maxByte);
                long packed = 0;
                for (int b = minByte; b < limit; b++) {
                    packed |= ((long) (payload[b] & 0xFF)) << ((b - minByte) << 3);
                }
                value = (packed >>> shift) & mask;
            } else {
                // DBC sawtooth numbering: the start bit is the MSB, bit 7 of a
                // byte is 7, bit 0 is 0, and after bit 0 comes bit 15 (the MSB
                // of the next byte). Axiom's reader shifts the other way; the
                // shipped table has no Motorola rows, so this follows the DBC
                // spec rather than that code.
                int pos = startBit;
                for (int i = 0; i < bitLength; i++) {
                    int index = pos >> 3;
                    int bit = pos & 7;
                    if (index < payload.length) {
                        long one = (payload[index] >> bit) & 1L;
                        value = (value << 1) | one;
                    }
                    pos = bit == 0 ? pos + 15 : pos - 1;
                }
            }
            if (signMask != 0 && (value & signMask) != 0) {
                value |= ~mask;
            }
            return value;
        }

        @Override
        public String toString() {
            return name + (units.isEmpty() ? "" : " [" + units + "]");
        }
    }

    /** One CAN message and the signals it carries. */
    public static final class Message {
        public final int id;
        public final String name;
        public final int dlc;
        public final Signal[] signals;
        private final Map<String, Signal> byName = new LinkedHashMap<>();

        Message(int id, String name, int dlc, List<Signal> signals) {
            this.id = id;
            this.name = name;
            this.dlc = dlc;
            this.signals = signals.toArray(new Signal[0]);
            for (Signal s : this.signals) {
                byName.put(s.name, s);
            }
        }

        public Signal signal(String name) {
            return byName.get(name);
        }

        public String hexId() {
            return String.format("0x%03X", id);
        }
    }

    /** A decoded message: the raw bytes plus every physical value. */
    public static final class Frame {
        public final int id;
        public final String name;
        public final byte[] payload;
        public final Map<String, Double> signals;
        public final boolean known;

        Frame(int id, String name, byte[] payload,
              Map<String, Double> signals, boolean known) {
            this.id = id;
            this.name = name;
            this.payload = payload;
            this.signals = signals;
            this.known = known;
        }

        public String hexId() {
            return String.format("0x%03X", id);
        }
    }

    private final Map<Integer, Message> messages = new LinkedHashMap<>();
    private final Message[] direct = new Message[0x800];

    private Dbc() {
    }

    /** Parses the {@code {"messages": [...]}} document. */
    public static Dbc parse(String json) {
        Dbc dbc = new Dbc();
        Map<String, Object> root = Json.object(json);
        for (Object o : Json.array(root, "messages")) {
            if (!(o instanceof Map)) {
                continue;
            }
            Map<String, Object> m = Json.cast(o);
            int id = (int) Json.number(m, "id", -1);
            if (id < 0) {
                continue;
            }
            String name = Json.string(m, "name", "Message_" + id);
            int dlc = (int) Json.number(m, "dlc", 8);
            List<Signal> signals = new ArrayList<>();
            for (Object so : Json.array(m, "signals")) {
                if (!(so instanceof Map)) {
                    continue;
                }
                Map<String, Object> s = Json.cast(so);
                String sigName = Json.string(s, "name", "");
                if (sigName.isEmpty()) {
                    continue;
                }
                String endian = Json.string(s, "endianess", "intel");
                signals.add(new Signal(
                        sigName,
                        (int) Json.number(s, "startbit", 0),
                        (int) Json.number(s, "bitlength", 0),
                        !"motorola".equalsIgnoreCase(endian),
                        Json.flag(s, "signed"),
                        Json.number(s, "scaling", 1.0),
                        Json.number(s, "offset", 0.0),
                        Json.string(s, "units", "")));
            }
            Message msg = new Message(id, name, dlc, signals);
            dbc.messages.put(id, msg);
            if (id >= 0 && id < 0x800) {
                dbc.direct[id] = msg;
            }
        }
        return dbc;
    }

    public int size() {
        return messages.size();
    }

    public int signalCount() {
        int n = 0;
        for (Message m : messages.values()) {
            n += m.signals.length;
        }
        return n;
    }

    public Collection<Message> messages() {
        return Collections.unmodifiableCollection(messages.values());
    }

    /** Direct O(1) zero-allocation lookup for standard CAN IDs. */
    public Message message(int id) {
        if (id >= 0 && id < 0x800) {
            return direct[id];
        }
        return messages.get(id);
    }

    /**
     * High-throughput zero-allocation decoder: decodes signals directly into the target map.
     * Eliminates intermediate Map and Frame allocations at 1000+ frames/sec.
     */
    public void decodeInto(int canId, byte[] payload, Map<String, Double> target, Map<String, Long> targetTime, long now) {
        Message m = message(canId);
        if (m == null || payload == null || target == null) return;
        for (Signal s : m.signals) {
            target.put(s.name, s.value(payload));
            if (targetTime != null) {
                targetTime.put(s.name, now);
            }
        }
    }

    /** Every signal value in the payload, keyed by signal name. */
    public Map<String, Double> decode(int canId, byte[] payload) {
        Message m = message(canId);
        if (m == null) {
            return Collections.emptyMap();
        }
        Map<String, Double> out = new LinkedHashMap<>(m.signals.length * 2);
        for (Signal s : m.signals) {
            out.put(s.name, s.value(payload));
        }
        return out;
    }

    /** Decodes a whole frame; unknown ids come back with an empty signal map. */
    public Frame decodeFrame(Can.Frame f) {
        Message m = message(f.id);
        Map<String, Double> values = m == null
                ? Collections.<String, Double>emptyMap()
                : decode(f.id, f.data);
        String name = m == null ? "Unknown" : m.name;
        return new Frame(f.id, name, f.data, values, m != null);
    }
}
