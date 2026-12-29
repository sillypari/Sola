/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:9CC0BEB3D4 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** One completed ECU report for the Ola diagnostic application's status filter. */
public final class DtcReport {
    // SOLA-PROV:9CC0BEB3D4 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    public static final int STATUS_FILTER = 0x09;
    static final int SERVICE = 0x19;
    static final int SUBFUNCTION = 0x02;
    static final int SUBFUNCTION_COUNT = 0x01;

    /** Result of an optional UDS {@code 19 01 09} ({@code reportNumberOfDTCByStatusMask}) probe. */
    public static final class CountResult {
        public final int availableStatusMask;
        public final int formatIdentifier;
        public final int dtcCount;

        private CountResult(int availableStatusMask, int formatIdentifier, int dtcCount) {
            this.availableStatusMask = availableStatusMask;
            this.formatIdentifier = formatIdentifier;
            this.dtcCount = dtcCount;
        }
    }

    public enum Ecu {
        VCU(0x786, 0x7B0), BMS(0x78E, 0x7B1), MCU(0x7A6, 0x7B4);

        public final int requestId;
        public final int replyId;

        Ecu(int requestId, int replyId) {
            this.requestId = requestId;
            this.replyId = replyId;
        }
    }

    /** Whether the ECU payload ended on a complete 4-byte DTC record boundary. */
    public enum Quality {
        COMPLETE,
        MALFORMED_TRAILING_BYTES
    }

    public static final class Record {
        public final String code;
        public final int status;

        private Record(int code, int status) {
            this.code = String.format(Locale.ROOT, "%06X", code);
            this.status = status;
        }

        /** UDS testFailed: the diagnostic test reports the fault at the time of this read. */
        public boolean isCurrent() {
            return (status & 0x01) != 0;
        }

        /** UDS confirmedDTC: the ECU has promoted the event to a confirmed stored DTC. */
        public boolean isConfirmed() {
            return (status & 0x08) != 0;
        }

        /**
         * A short state derived only from the UDS {@code testFailed} bit.
         *
         * <p>This is deliberately independent of {@link #isConfirmed()}. A confirmed DTC can be
         * either failing now ({@code 0x09}) or retained in history without a current failure
         * ({@code 0x08}, {@code 0x28}, and similar combinations).</p>
         */
        public String currentStateLabel() {
            return isCurrent() ? "Failed now" : "Not failed now";
        }
    }

    public final Ecu ecu;
    public final int availableStatusMask;
    public final List<Record> records;
    public final Quality quality;
    private final byte[] rawPayload;
    private final byte[] trailingBytes;

    private DtcReport(Ecu ecu, int availableStatusMask, List<Record> records,
                      byte[] rawPayload, byte[] trailingBytes) {
        this.ecu = ecu;
        this.availableStatusMask = availableStatusMask;
        this.records = Collections.unmodifiableList(records);
        this.rawPayload = Arrays.copyOf(rawPayload, rawPayload.length);
        this.trailingBytes = Arrays.copyOf(trailingBytes, trailingBytes.length);
        this.quality = trailingBytes.length == 0
                ? Quality.COMPLETE : Quality.MALFORMED_TRAILING_BYTES;
    }

    public static DtcReport read(Ecu ecu, UdsClient.FrameSender sender, UdsClient.FrameSource source,
                                 BooleanSupplier connected) throws Exception {
        byte[] request = {SERVICE, SUBFUNCTION, STATUS_FILTER};
        byte[] reply = UdsClient.exchange(sender, source, ecu.requestId, ecu.replyId,
                request, 4000, null, connected);
        return decode(ecu, reply);
    }

    public static CountResult readCount(Ecu ecu, UdsClient.FrameSender sender,
                                        UdsClient.FrameSource source,
                                        BooleanSupplier connected) throws Exception {
        byte[] request = {SERVICE, SUBFUNCTION_COUNT, STATUS_FILTER};
        byte[] reply = UdsClient.exchange(sender, source, ecu.requestId, ecu.replyId,
                request, 2000, null, connected);
        return decodeCount(reply);
    }

    public static CountResult decodeCount(byte[] reply) {
        if (reply == null || reply.length < 6) {
            throw new IllegalArgumentException("DTC count reply is shorter than 6 bytes: "
                    + replyPreview(reply));
        }
        if ((reply[0] & 0xFF) != SERVICE + 0x40 || (reply[1] & 0xFF) != SUBFUNCTION_COUNT) {
            throw new IllegalArgumentException("Unexpected DTC count header: " + replyPreview(reply));
        }
        // Ola ECUs serialize the 16-bit 19 01 DTC count little-endian (confirmed in bcm_file.bin @ 0x352BE
        // and live BMS returning 02 00 for 2 stored DTCs).
        int count = (reply[4] & 0xFF) | ((reply[5] & 0xFF) << 8);
        return new CountResult(reply[2] & 0xFF, reply[3] & 0xFF, count);
    }

    public static DtcReport decode(Ecu ecu, byte[] reply) {
        if (reply == null || reply.length < 3) {
            throw new IllegalArgumentException("DTC reply is shorter than its 3-byte header: "
                    + replyPreview(reply));
        }
        if ((reply[0] & 0xFF) != SERVICE + 0x40 || (reply[1] & 0xFF) != SUBFUNCTION) {
            throw new IllegalArgumentException("Unexpected DTC response header: " + replyPreview(reply));
        }
        List<Record> records = new ArrayList<>();
        int completeEnd = 3 + ((reply.length - 3) / 4) * 4;
        for (int i = 3; i < completeEnd; i += 4) {
            int code = ((reply[i] & 0xFF) << 16) | ((reply[i + 1] & 0xFF) << 8)
                    | (reply[i + 2] & 0xFF);
            records.add(new Record(code, reply[i + 3] & 0xFF));
        }
        byte[] trailing = Arrays.copyOfRange(reply, completeEnd, reply.length);
        return new DtcReport(ecu, reply[2] & 0xFF, records, reply, trailing);
    }

    /** Full UDS application payload, without ISO-TP PCI or CAN padding. */
    public byte[] rawPayload() {
        return Arrays.copyOf(rawPayload, rawPayload.length);
    }

    /**
     * Bytes after the last complete DTC/status record. These bytes are retained for diagnosis but
     * are never padded or converted into a guessed DTC.
     */
    public byte[] trailingBytes() {
        return Arrays.copyOf(trailingBytes, trailingBytes.length);
    }

    public boolean hasMalformedTrailer() {
        return quality == Quality.MALFORMED_TRAILING_BYTES;
    }

    /**
     * Matches the 5-byte VCU stub response observed on {@code bcm_file.bin}: {@code 59 02 <mask> 00 <stale>}.
     * Byte 3 is forced to {@code 0x00} and byte 4 is uninitialized leftover buffer data because the
     * firmware's {@code 0x19 0x02} callback increments response length by 2 without emitting a DTC.
     */
    public boolean isKnownVcuEmptyStub() {
        return ecu == Ecu.VCU
                && records.isEmpty()
                && rawPayload.length == 5
                && trailingBytes.length == 2
                && (trailingBytes[0] & 0xFF) == 0x00;
    }

    public String trailingHex() {
        return replyPreview(trailingBytes);
    }

    public String rawHex() {
        return replyPreview(rawPayload);
    }

    private static String replyPreview(byte[] reply) {
        if (reply == null) return "null";
        int shown = Math.min(reply.length, 24);
        StringBuilder out = new StringBuilder(shown * 3 + 12);
        for (int i = 0; i < shown; i++) {
            if (i > 0) out.append(' ');
            out.append(String.format(Locale.ROOT, "%02X", reply[i] & 0xFF));
        }
        if (reply.length > shown) out.append(" ...");
        return out.toString();
    }

    /**
     * Decodes all eight ISO 14229 DTC status-byte flags.
     *
     * <p>The status-availability mask in the response header describes ECU support. It must not be
     * ANDed with each returned status byte: an ECU may return additional meaningful status bits even
     * when the request mask was {@link #STATUS_FILTER}. Keeping the raw returned bits is particularly
     * important for {@code 0x28}, which means confirmed and failed since the last clear, not currently
     * failed.</p>
     */
    public static List<String> statusLabels(int status) {
        int value = status & 0xFF;
        List<String> labels = new ArrayList<>();
        if ((value & 0x01) != 0) labels.add("Failed now");
        if ((value & 0x02) != 0) labels.add("Failed this cycle");
        if ((value & 0x04) != 0) labels.add("Pending");
        if ((value & 0x08) != 0) labels.add("Confirmed");
        if ((value & 0x10) != 0) labels.add("Test incomplete since clear");
        if ((value & 0x20) != 0) labels.add("Failed since clear");
        if ((value & 0x40) != 0) labels.add("Test incomplete this cycle");
        if ((value & 0x80) != 0) labels.add("Warning requested");
        return Collections.unmodifiableList(labels);
    }
}
