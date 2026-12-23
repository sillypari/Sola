/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:CBB63C9DC6 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.function.Consumer;

/**
 * Read-only, adaptive collector for MCU configuration Data Identifiers.
 *
 * <p>Known Gen-1/Gen-2 records are decoded conservatively. Payloads from integrated or newer
 * motor controllers are retained byte-for-byte without assigning unverified meanings. No UDS
 * write, routine-control, security-access or reset service is used by this class.
 */
public final class McuConfig {
    // SOLA-PROV:CBB63C9DC6 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    public static final int DID_NORMAL_CURVE = 0xB131;
    public static final int DID_SPORT_CURVE = 0xB132;
    public static final int DID_HYPER_CURVE = 0xB133;
    public static final int DID_ECO_LIMP_CURVE = 0xB134;
    public static final int DID_UNRESOLVED_CURVE = 0xB135;
    public static final int DID_REVERSE = 0xB136;
    public static final int DID_NORMAL_RAMP = 0xB137;
    public static final int DID_HYPER_RAMP = 0xB138;

    private static final int[] CORE_DIDS = {
            0xB131, 0xB132, 0xB133, 0xB134, 0xB135, 0xB136, 0xB137, 0xB138
    };
    private static final int[] DISCOVERY_DIDS = {
            0xB139, 0xB13A, 0xB13B, 0xB13C, 0xB13D
    };

    private McuConfig() {
    }

    public enum Status {
        READ,
        UNSUPPORTED,
        NO_RESPONSE,
        ERROR
    }

    public enum Family {
        STANDARD,
        INTEGRATED,
        UNKNOWN
    }

    public static final class Point {
        public final double speedHz;
        public final double torquePercent;

        Point(double speedHz, double torquePercent) {
            this.speedHz = speedHz;
            this.torquePercent = torquePercent;
        }
    }

    public static final class DidResult {
        public final int did;
        public final String label;
        public final Status status;
        public final byte[] response;
        public final byte[] data;
        public final String error;
        public final List<Point> points;
        public final Double speedHz;
        public final Double torquePercent;
        public final Double seconds;
        public final boolean trailingBytes;

        // SOLA-PROV:CBB63C9DC6 | Sola proprietary code; reuse requires written permission (see LICENSE).
        private DidResult(int did, Status status, byte[] response, byte[] data, String error,
                          List<Point> points, Double speedHz, Double torquePercent,
                          Double seconds, boolean trailingBytes) {
            this.did = did;
            this.label = labelFor(did);
            this.status = status;
            this.response = response == null ? new byte[0] : response.clone();
            this.data = data == null ? new byte[0] : data.clone();
            this.error = error == null ? "" : error;
            this.points = points == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(points));
            this.speedHz = speedHz;
            this.torquePercent = torquePercent;
            this.seconds = seconds;
            this.trailingBytes = trailingBytes;
        }

        public String didHex() {
            return String.format(Locale.US, "%04X", did);
        }

        public String rawHex() {
            return hex(data);
        }

        public String responseHex() {
            return hex(response);
        }

        public String summary() {
            if (status != Status.READ) {
                if (status == Status.UNSUPPORTED) return "Not supported";
                if (status == Status.NO_RESPONSE) return "No response";
                return "Read error";
            }
            if (!points.isEmpty()) return points.size() + (points.size() == 1 ? " point" : " points");
            if (speedHz != null && torquePercent != null) {
                return decimal(speedHz) + " Hz / " + decimal(torquePercent) + "%";
            }
            if (seconds != null) return decimal(seconds) + " s";
            return data.length + " raw bytes";
        }
    }

    public static final class Snapshot {
        public final long capturedAtMs;
        public final String firmware;
        public final Family family;
        // SOLA-PROV:CBB63C9DC6 | Sola proprietary code; reuse requires written permission (see LICENSE).
        public final List<DidResult> results;
        private final Map<Integer, DidResult> byDid;

        Snapshot(long capturedAtMs, String firmware, List<DidResult> results) {
            this.capturedAtMs = capturedAtMs;
            this.firmware = clean(firmware);
            this.results = Collections.unmodifiableList(new ArrayList<>(results));
            LinkedHashMap<Integer, DidResult> index = new LinkedHashMap<>();
            for (DidResult result : results) index.put(result.did, result);
            byDid = Collections.unmodifiableMap(index);
            family = inferFamily(this.firmware, results);
        }

        public DidResult get(int did) {
            return byDid.get(did);
        }

        public int readCount() {
            int count = 0;
            for (DidResult result : results) if (result.status == Status.READ) count++;
            return count;
        }

        public int attemptedCount() {
            return results.size();
        }
    }

    public static Snapshot read(UdsClient.FrameSender sender, UdsClient.FrameSource source,
                                String firmware, Consumer<String> logger) throws Exception {
        wake(sender, logger);
        byte[] session = UdsClient.exchangeAudited(sender, source,
                SeedKey.Ecu.MCU.txId, SeedKey.Ecu.MCU.rxId,
                new byte[]{0x10, 0x03}, 2500, logger);
        if (session.length < 2 || (session[0] & 0xFF) != 0x50 || (session[1] & 0xFF) != 0x03) {
            throw new UdsClient.UdsException("MCU did not enter Extended Diagnostic Session: "
                    + hex(session));
        }

        List<DidResult> results = new ArrayList<>();
        try {
            for (int did : CORE_DIDS) {
                results.add(readDid(sender, source, did, 1400, logger));
            }
            for (int did : DISCOVERY_DIDS) {
                results.add(readDid(sender, source, did, 850, logger));
            }
        } finally {
            try {
                UdsClient.exchangeAudited(sender, source,
                        SeedKey.Ecu.MCU.txId, SeedKey.Ecu.MCU.rxId,
                        new byte[]{0x10, 0x01}, 1200, logger);
            } catch (Exception cleanupError) {
                log(logger, "[MCU] Default-session cleanup was not acknowledged: "
                        + safeMessage(cleanupError));
            }
        }
        return new Snapshot(System.currentTimeMillis(), firmware, results);
    }

    // SOLA-PROV:CBB63C9DC6 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static DidResult readDid(UdsClient.FrameSender sender, UdsClient.FrameSource source,
                                     int did, long timeoutMs, Consumer<String> logger) {
        byte[] request = new byte[]{0x22, (byte) (did >>> 8), (byte) did};
        try {
            byte[] response = UdsClient.exchangeAudited(sender, source,
                    SeedKey.Ecu.MCU.txId, SeedKey.Ecu.MCU.rxId,
                    request, timeoutMs, logger);
            if (response.length < 3 || (response[0] & 0xFF) != 0x62
                    || (response[1] & 0xFF) != ((did >>> 8) & 0xFF)
                    || (response[2] & 0xFF) != (did & 0xFF)) {
                return failed(did, Status.ERROR, response, "Unexpected response: " + hex(response));
            }
            return decode(did, response, Arrays.copyOfRange(response, 3, response.length));
        } catch (UdsClient.UdsException error) {
            Status status;
            String message = safeMessage(error);
            String normalized = message.toLowerCase(Locale.ROOT);
            if (error.nrc == 0x31 || error.nrc == 0x11 || error.nrc == 0x12
                    || normalized.contains("request out of range")
                    || normalized.contains("not supported")) {
                status = Status.UNSUPPORTED;
            } else if (error.reason == UdsClient.UdsException.Reason.NO_RESPONSE) {
                status = Status.NO_RESPONSE;
            } else {
                status = Status.ERROR;
            }
            log(logger, "[MCU] DID " + String.format(Locale.US, "%04X", did)
                    + " not read: " + message);
            return failed(did, status, new byte[0], message);
        } catch (Exception error) {
            String message = safeMessage(error);
            log(logger, "[MCU] DID " + String.format(Locale.US, "%04X", did)
                    + " not read: " + message);
            return failed(did, Status.ERROR, new byte[0], message);
        }
    }

    static DidResult decode(int did, byte[] response, byte[] data) {
        List<Point> points = Collections.emptyList();
        Double speed = null;
        Double torque = null;
        Double seconds = null;
        boolean trailing = false;

        if ((did == DID_NORMAL_CURVE || did == DID_SPORT_CURVE || did == DID_HYPER_CURVE)
                && data.length == 16) {
            points = decodeDescendingPoints(data, 4);
        } else if (did == DID_ECO_LIMP_CURVE && data.length == 8) {
            points = decodeDescendingPoints(data, 2);
        } else if (did == DID_REVERSE && data.length >= 4) {
            speed = u16le(data, 0) * 0.1;
            torque = u16le(data, 2) * 0.1;
            trailing = data.length > 4;
        } else if ((did == DID_NORMAL_RAMP || did == DID_HYPER_RAMP) && data.length >= 2) {
            seconds = u16le(data, 0) * 0.01;
            trailing = data.length > 2;
        }
        return new DidResult(did, Status.READ, response, data, "", points,
                speed, torque, seconds, trailing);
    }

    private static List<Point> decodeDescendingPoints(byte[] data, int count) {
        List<Point> points = new ArrayList<>(count);
        for (int point = 0; point < count; point++) {
            int offset = (count - 1 - point) * 4;
            points.add(new Point(u16le(data, offset) * 0.1,
                    u16le(data, offset + 2) * 0.1));
        }
        return points;
    }

    private static DidResult failed(int did, Status status, byte[] response, String error) {
        return new DidResult(did, status, response, new byte[0], error,
                null, null, null, null, false);
    }

    private static Family inferFamily(String firmware, List<DidResult> results) {
        for (DidResult result : results) {
            if (result.did >= 0xB131 && result.did <= 0xB135 && result.status == Status.READ) {
                if (result.data.length == 20) return Family.INTEGRATED;
                if (result.data.length == 16 || (result.did == 0xB134 && result.data.length == 8)) {
                    return Family.STANDARD;
                }
            }
        }
        String value = clean(firmware).replace('.', '_');
        if (value.startsWith("52_")) return Family.INTEGRATED;
        if (value.startsWith("72_") || value.startsWith("82_") || value.startsWith("92_")) {
            return Family.STANDARD;
        }
        return Family.UNKNOWN;
    }

    public static String toJson(Snapshot snapshot, String vin, String appVersion) {
        if (snapshot == null) throw new IllegalArgumentException("Snapshot must not be null");
        StringBuilder out = new StringBuilder(8192);
        out.append("{\n");
        jsonField(out, "schema", "sola-mcu-config-1", true, 1);
        jsonField(out, "capturedAtUtc", utc(snapshot.capturedAtMs), true, 1);
        jsonField(out, "appVersion", clean(appVersion), true, 1);
        jsonField(out, "vin", clean(vin), true, 1);
        jsonField(out, "mcuFirmware", snapshot.firmware, true, 1);
        jsonField(out, "controllerFamily", snapshot.family.name().toLowerCase(Locale.ROOT), true, 1);
        out.append("  \"transport\": {\"requestId\": \"0x7A6\", \"responseId\": \"0x7B4\"},\n");
        out.append("  \"readOnly\": true,\n");
        out.append("  \"results\": [\n");
        for (int i = 0; i < snapshot.results.size(); i++) {
            DidResult result = snapshot.results.get(i);
            out.append("    {\n");
            jsonField(out, "did", "0x" + result.didHex(), true, 3);
            jsonField(out, "label", result.label, true, 3);
            jsonField(out, "status", result.status.name().toLowerCase(Locale.ROOT), true, 3);
            out.append("      \"dataLength\": ").append(result.data.length).append(",\n");
            jsonField(out, "rawData", result.rawHex(), true, 3);
            jsonField(out, "rawResponse", result.responseHex(), true, 3);
            jsonField(out, "error", result.error, true, 3);
            out.append("      \"decoded\": ");
            appendDecodedJson(out, result);
            out.append("\n    }");
            if (i < snapshot.results.size() - 1) out.append(',');
            out.append('\n');
        }
        out.append("  ],\n");
        out.append("  \"notes\": [\n");
        out.append("    \"Unknown payloads are intentionally retained without inferred meanings.\",\n");
        out.append("    \"B134 is labelled ECO / Limp because official sources use both names for the same profile.\",\n");
        out.append("    \"B136 may contain trailing bytes on newer firmware; only the verified first pair is decoded.\"\n");
        out.append("  ]\n");
        out.append("}\n");
        return out.toString();
    }

    private static void appendDecodedJson(StringBuilder out, DidResult result) {
        if (!result.points.isEmpty()) {
            out.append("{\"points\": [");
            for (int i = 0; i < result.points.size(); i++) {
                Point point = result.points.get(i);
                if (i > 0) out.append(',');
                out.append("{\"index\": ").append(i + 1)
                        .append(", \"speedHz\": ").append(number(point.speedHz))
                        .append(", \"torquePercent\": ").append(number(point.torquePercent))
                        .append('}');
            }
            out.append("]}");
        } else if (result.speedHz != null && result.torquePercent != null) {
            out.append("{\"speedHz\": ").append(number(result.speedHz))
                    .append(", \"torquePercent\": ").append(number(result.torquePercent))
                    .append(", \"trailingBytesPreserved\": ").append(result.trailingBytes).append('}');
        } else if (result.seconds != null) {
            out.append("{\"seconds\": ").append(number(result.seconds))
                    .append(", \"trailingBytesPreserved\": ").append(result.trailingBytes).append('}');
        } else {
            out.append("null");
        }
    }

    private static void jsonField(StringBuilder out, String key, String value,
                                  boolean comma, int indent) {
        for (int i = 0; i < indent; i++) out.append("  ");
        out.append('"').append(escape(key)).append("\": \"")
                .append(escape(value)).append('"');
        if (comma) out.append(',');
        out.append('\n');
    }

    private static String escape(String value) {
        StringBuilder out = new StringBuilder(value == null ? 0 : value.length() + 16);
        if (value == null) return "";
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) out.append(String.format(Locale.US, "\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        return out.toString();
    }

    private static int u16le(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static String labelFor(int did) {
        switch (did) {
            case 0xB131: return "Normal curve";
            case 0xB132: return "Sport curve";
            case 0xB133: return "Hyper curve";
            case 0xB134: return "ECO / Limp curve";
            case 0xB135: return "Unresolved curve record";
            case 0xB136: return "Reverse limits";
            case 0xB137: return "Normal ramp time";
            case 0xB138: return "Hyper ramp time";
            default: return "Discovery record";
        }
    }

    private static String hex(byte[] value) {
        if (value == null || value.length == 0) return "";
        StringBuilder out = new StringBuilder(value.length * 3 - 1);
        for (int i = 0; i < value.length; i++) {
            if (i > 0) out.append(' ');
            out.append(String.format(Locale.US, "%02X", value[i] & 0xFF));
        }
        return out.toString();
    }

    private static String decimal(double value) {
        return Math.abs(value - Math.rint(value)) < 0.00001
                ? String.format(Locale.US, "%.0f", value)
                : String.format(Locale.US, "%.1f", value);
    }

    private static String number(double value) {
        return Math.abs(value - Math.rint(value)) < 0.00001
                ? String.format(Locale.US, "%.0f", value)
                : String.format(Locale.US, "%.2f", value);
    }

    private static String utc(long atMs) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(atMs));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeMessage(Throwable error) {
        String message = error == null ? "" : error.getMessage();
        return message == null || message.trim().isEmpty()
                ? (error == null ? "Unknown error" : error.getClass().getSimpleName())
                : message.trim();
    }

    private static void wake(UdsClient.FrameSender sender, Consumer<String> logger)
            throws Exception {
        log(logger, "[CAN] Sending NM wake frame 0x003...");
        sender.send(0x003, new byte[]{0x01, 0, 0, 0, 0, 0, 0, 0});
        Thread.sleep(120);
    }

    private static void log(Consumer<String> logger, String message) {
        if (logger != null) logger.accept(message);
    }
}
