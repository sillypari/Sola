/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:CFB1F3E8B3 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.Consumer;

import static org.junit.Assert.*;

public final class FaultDiagnosticsTest {
    @Test
    // SOLA-PROV:CFB1F3E8B3 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    public void reportsPreviouslyMissingBmsFlagsAndPreservesHistory() throws Exception {
        Live live = newLive();
        live.onFrame(flag(0x410, 38));
        Can.Frame bms = flag(0x411, 16);
        bms.data[54 / 8] |= (byte) (1 << (54 % 8));
        live.onFrame(bms);
        assertEquals(3, live.activeFaults().size());
        assertEquals("SOC regeneration warning", live.activeFaults().get(1).title);
        live.onFrame(new Can.Frame(0x411, 8, new byte[8]));
        assertEquals(1, live.activeFaults().size());
        assertEquals(3, live.latchedFaults().size());
    }

    @Test
    public void usesKnownMappingsAndKeepsAmbiguousFlagsVisible() throws Exception {
        Live live = newLive();
        live.onFrame(flag(0x333, 0));
        assertEquals(1, live.activeFaults().size());
        assertEquals("", live.activeFaults().get(0).mappedCode);
        assertTrue(live.activeFaults().get(0).source.endsWith("bit 0"));
        live.onFrame(flag(0x333, 8));
        assertEquals(1, live.activeFaults().size());
        assertEquals("130EF0", live.activeFaults().get(0).mappedCode);
    }

    @Test
    public void shortFrameCannotClearAnUnobservedBit() throws Exception {
        Live live = newLive();
        live.onFrame(flag(0x411, 16));
        live.onFrame(new Can.Frame(0x411, 2, new byte[8]));
        assertEquals(1, live.activeFaults().size());
        live.onFrame(new Can.Frame(0x411, 8, new byte[8]));
        assertTrue(live.activeFaults().isEmpty());
    }

    @Test
    public void reportsCataloguedAggregateBatteryFlagWithoutInventingADtc() throws Exception {
        Live live = newLive();
        live.onFrame(flag(0x122, 48));

        assertEquals(1, live.activeFaults().size());
        Faults.Fault fault = live.activeFaults().get(0);
        assertEquals("Battery Permanent Fault 0", fault.title);
        assertTrue(fault.source.contains("CAN 0x122"));
        assertTrue(fault.source.endsWith("bit 48"));
        assertEquals("", fault.mappedCode);
        assertNotNull(fault.postFixMessage);
        assertTrue(fault.postFixMessage.contains("BMS reset may temporarily clear Fault 0"));
        assertTrue(fault.postFixMessage.contains("allowing you to check whether it returns"));
        assertTrue(fault.postFixMessage.contains("does not resolve the underlying cause or erase stored fault codes"));
    }

    @Test
    public void onlyReviewedSignalsBecomeLiveFaults() throws Exception {
        Live live = newLive();

        // 0x353 bit 44 is a two-bit dashboard telltale command, not a root fault source.
        live.onFrame(flag(0x353, 44));
        assertTrue(live.activeFaults().isEmpty());

        // The separately reviewed throttle-deviation signal remains visible with provenance.
        live.onFrame(flag(0x210, 0));
        assertEquals(1, live.activeFaults().size());
        assertEquals("Throttle Deviation Error", live.activeFaults().get(0).title);
        assertTrue(live.activeFaults().get(0).source.contains("CAN 0x210"));
    }

    @Test
    public void decodesEmptyAndUnknownDtcReports() {
        DtcReport empty = DtcReport.decode(DtcReport.Ecu.VCU, bytes(0x59, 2, 9));
        assertEquals(9, empty.availableStatusMask);
        assertTrue(empty.records.isEmpty());
        assertEquals(DtcReport.Quality.COMPLETE, empty.quality);
        DtcReport result = DtcReport.decode(DtcReport.Ecu.VCU, bytes(0x59, 2, 0xFF, 0, 0, 0xAB, 8));
        assertEquals("0000AB", result.records.get(0).code);
        assertEquals(8, result.records.get(0).status);
    }

    @Test
    public void preservesMalformedTrailerWithoutInventingADtc() {
        DtcReport exactVehicleReply = DtcReport.decode(DtcReport.Ecu.VCU,
                bytes(0x59, 0x02, 0x09, 0x00, 0x14));

        assertTrue(exactVehicleReply.records.isEmpty());
        assertEquals(DtcReport.Quality.MALFORMED_TRAILING_BYTES, exactVehicleReply.quality);
        assertTrue(exactVehicleReply.isKnownVcuEmptyStub());
        assertArrayEquals(bytes(0x00, 0x14), exactVehicleReply.trailingBytes());
        assertEquals("00 14", exactVehicleReply.trailingHex());
        assertArrayEquals(bytes(0x59, 0x02, 0x09, 0x00, 0x14), exactVehicleReply.rawPayload());

        DtcReport trailingZerosVcu = DtcReport.decode(DtcReport.Ecu.VCU,
                bytes(0x59, 0x02, 0x09, 0x00, 0x00));
        assertTrue(trailingZerosVcu.isKnownVcuEmptyStub());

        DtcReport nonZeroFirstTrailer = DtcReport.decode(DtcReport.Ecu.VCU,
                bytes(0x59, 0x02, 0x09, 0x01, 0x00));
        assertFalse(nonZeroFirstTrailer.isKnownVcuEmptyStub());

        DtcReport bmsStubShape = DtcReport.decode(DtcReport.Ecu.BMS,
                bytes(0x59, 0x02, 0x09, 0x00, 0x00));
        assertFalse(bmsStubShape.isKnownVcuEmptyStub());

        DtcReport completePlusTrailer = DtcReport.decode(DtcReport.Ecu.BMS,
                bytes(0x59, 0x02, 0x09, 0x11, 0x48, 0xF2, 0x28, 0x55));
        assertEquals(1, completePlusTrailer.records.size());
        assertEquals("1148F2", completePlusTrailer.records.get(0).code);
        assertArrayEquals(bytes(0x55), completePlusTrailer.trailingBytes());
        assertFalse(completePlusTrailer.isKnownVcuEmptyStub());

        DtcReport.CountResult countZero = DtcReport.decodeCount(bytes(0x59, 0x01, 0x09, 0x00, 0x00, 0x00));
        assertEquals(0x09, countZero.availableStatusMask);
        assertEquals(0, countZero.formatIdentifier);
        assertEquals(0, countZero.dtcCount);

        // Live BMS returned 02 00 for 2 stored DTCs (little-endian uint16, matching bcm_file.bin @ 0x352BE).
        DtcReport.CountResult countTwo = DtcReport.decodeCount(bytes(0x59, 0x01, 0x09, 0x00, 0x02, 0x00));
        assertEquals(2, countTwo.dtcCount);

        DtcReport.CountResult countLe = DtcReport.decodeCount(bytes(0x59, 0x01, 0xFF, 0x01, 0x02, 0x01));
        assertEquals(258, countLe.dtcCount);
    }

    @Test
    public void decodesEveryUdsStatusBitWithoutApplyingTheRequestMask() {
        DtcReport stored = DtcReport.decode(DtcReport.Ecu.BMS,
                bytes(0x59, 0x02, 0x09, 0x11, 0x5B, 0xF0, 0x28));
        DtcReport.Record record = stored.records.get(0);
        assertFalse(record.isCurrent());
        assertTrue(record.isConfirmed());
        assertEquals("Not failed now", record.currentStateLabel());
        assertEquals(Arrays.asList("Confirmed", "Failed since clear"),
                DtcReport.statusLabels(record.status));

        assertEquals(Arrays.asList("Failed now", "Failed this cycle", "Pending", "Confirmed",
                        "Test incomplete since clear", "Failed since clear",
                        "Test incomplete this cycle", "Warning requested"),
                DtcReport.statusLabels(0xFF));
    }

    @Test
    public void treatsCurrentFailureAndConfirmationAsIndependentStatusBits() {
        DtcReport states = DtcReport.decode(DtcReport.Ecu.BMS,
                bytes(0x59, 0x02, 0x09,
                        0x11, 0x00, 0x01, 0x01,
                        0x11, 0x00, 0x08, 0x08,
                        0x11, 0x00, 0x09, 0x09));

        DtcReport.Record currentOnly = states.records.get(0);
        assertTrue(currentOnly.isCurrent());
        assertFalse(currentOnly.isConfirmed());
        assertEquals("Failed now", currentOnly.currentStateLabel());

        DtcReport.Record confirmedOnly = states.records.get(1);
        assertFalse(confirmedOnly.isCurrent());
        assertTrue(confirmedOnly.isConfirmed());
        assertEquals("Not failed now", confirmedOnly.currentStateLabel());

        DtcReport.Record currentAndConfirmed = states.records.get(2);
        assertTrue(currentAndConfirmed.isCurrent());
        assertTrue(currentAndConfirmed.isConfirmed());
        assertEquals("Failed now", currentAndConfirmed.currentStateLabel());
    }

    @Test
    public void scanCorrelatesEcuAndSubfunctionThenAssemblesRecords() throws Exception {
        Link link = new Link();
        DtcReport report = DtcReport.read(DtcReport.Ecu.VCU, (id, data) -> {
            assertEquals(0x786, id);
            if (data[0] == 0x30) {
                link.reply(0x7B0, 0x21, 9, 0, 0, 0xAB, 8);
            } else {
                link.reply(0x7B4, 3, 0x59, 2, 9);
                link.reply(0x7B0, 3, 0x59, 1, 9);
                link.reply(0x7B0, 3, 0x7F, 0x19, 0x78);
                link.reply(0x7B0, 0x10, 11, 0x59, 2, 9, 0x92, 7, 0x11);
            }
        }, link, () -> true);
        assertEquals(2, report.records.size());
        assertEquals("920711", report.records.get(0).code);
        assertEquals("0000AB", report.records.get(1).code);
        assertNull(link.consumer);
    }

    @Test
    public void rejectsARecordWhenTheFinalFragmentIsTruncatedOrOutOfOrder() {
        for (int[] fragment : new int[][]{{0x21, 9}, {0x22, 9, 0, 0, 0xAB, 8}}) {
            Link link = new Link();
            UdsClient.UdsException error = assertThrows(UdsClient.UdsException.class,
                    () -> DtcReport.read(DtcReport.Ecu.VCU, (id, data) -> {
                        if (data[0] == 0x30) link.reply(0x7B0, fragment);
                        else link.reply(0x7B0, 0x10, 11, 0x59, 2, 9, 0x92, 7, 0x11);
                    }, link, () -> true));
            assertEquals(UdsClient.UdsException.Reason.INVALID_RESPONSE, error.reason);
            assertNull(link.consumer);
        }
    }

    @Test
    public void distinguishesNoReplyRejectionAndDisconnection() {
        byte[] request = bytes(0x19, 2, 9);
        Link link = new Link();
        UdsClient.UdsException timeout = assertThrows(UdsClient.UdsException.class,
                () -> UdsClient.exchange((id, data) -> {}, link, 0x786, 0x7B0, request, 25, null));
        assertEquals(UdsClient.UdsException.Reason.NO_RESPONSE, timeout.reason);

        UdsClient.UdsException rejected = assertThrows(UdsClient.UdsException.class,
                () -> DtcReport.read(DtcReport.Ecu.VCU, (id, data) -> link.reply(0x7B0, 3, 0x7F, 0x19, 0x12),
                        link, () -> true));
        assertEquals(UdsClient.UdsException.Reason.ECU_REJECTED, rejected.reason);
        assertEquals(0x12, rejected.nrc);

        assertThrows(IllegalStateException.class,
                () -> DtcReport.read(DtcReport.Ecu.VCU, (id, data) -> fail("Disconnected scan sent a frame"),
                        link, () -> false));
        assertNull(link.consumer);
    }

    @Test
    public void decodesChargerFaultsAndIgnoresBenignStatusBits() throws Exception {
        Live live = newLive();

        // Non-fault status bits on 0x213 (bit 0 Charger_Status_Signal) and 0x508 (bits 1,2,8,9,11,12,15)
        live.onFrame(flag(0x213, 0), 1000L);
        for (int benignBit : new int[]{1, 2, 8, 9, 11, 12, 15}) {
            live.onFrame(flag(0x508, benignBit), 1000L);
        }
        assertTrue(live.activeFaults().isEmpty());

        // All 9 fault bits on 0x213 (bits 40..48)
        byte[] charger213 = new byte[8];
        for (int bit = 40; bit <= 48; bit++) {
            charger213[bit / 8] |= (byte) (1 << (bit % 8));
        }
        live.onFrame(new Can.Frame(0x213, 8, charger213), 2000L);
        assertEquals(9, live.activeFaults().size());
        assertEquals("chargerShortErr", live.activeFaults().get(0).id);
        assertEquals("CHARGER", live.activeFaults().get(0).component);
        assertEquals("chargeControlTimeoutError", live.activeFaults().get(8).id);

        // Fast charger fault bit 0 on 0x508
        live.onFrame(flag(0x508, 0), 2100L);
        assertEquals(10, live.activeFaults().size());
        assertEquals("fastChargingSystemError", live.activeFaults().get(9).id);
        assertEquals("CHARGER", live.activeFaults().get(9).component);
    }

    @Test
    public void tracksFaultHistoryTimestampsPersistenceAndReconnects() throws Exception {
        Live live = newLive();
        live.onFrame(flag(0x213, 42), 1_000L);
        live.onFrame(flag(0x213, 42), 2_500L);
        assertEquals(1, live.faultHistory().size());
        Live.FaultRecord activeRec = live.faultHistory().get(0);
        assertEquals("chargerOvertemp", activeRec.fault.id);
        assertEquals(1_000L, activeRec.firstSeenAt);
        assertEquals(2_500L, activeRec.lastSeenAt);
        assertFalse(activeRec.isCleared());

        // Clear on bus
        live.onFrame(new Can.Frame(0x213, 8, new byte[8]), 4_000L);
        Live.FaultRecord clearedRec = live.faultHistory().get(0);
        assertTrue(clearedRec.isCleared());
        assertEquals(1_000L, clearedRec.firstSeenAt);
        assertEquals(4_000L, clearedRec.lastSeenAt);
        assertEquals(4_000L, clearedRec.clearedAt);

        // Re-assert keeps firstSeenAt and opens again
        live.onFrame(flag(0x213, 42), 5_000L);
        Live.FaultRecord reopened = live.faultHistory().get(0);
        assertFalse(reopened.isCleared());
        assertEquals(1_000L, reopened.firstSeenAt);
        assertEquals(5_000L, reopened.lastSeenAt);

        // Reconnect reset must NOT delete history, and marks open entry cleared
        live.reset();
        assertTrue(live.activeFaults().isEmpty());
        assertEquals(1, live.faultHistory().size());
        assertTrue(live.faultHistory().get(0).isCleared());
        assertEquals(5_000L, live.faultHistory().get(0).clearedAt);

        // Export -> import across restart (20-entry cap & open fault normalization)
        Live other = newLive();
        for (int i = 0; i < 25; i++) {
            other.onFrame(flag(0x430, 2), 100L + i);
            other.onFrame(flag(0x410, 34 + (i % 25)), 200L + i);
        }
        assertEquals(Live.MAX_FAULT_HISTORY, other.faultHistory().size());
        String json = other.exportFaultHistoryJson();

        Live restarted = newLive();
        restarted.importFaultHistoryJson(json);
        assertEquals(Live.MAX_FAULT_HISTORY, restarted.faultHistory().size());
        for (Live.FaultRecord r : restarted.faultHistory()) {
            assertTrue(r.isCleared());
            assertTrue(r.firstSeenAt > 0L);
        }

        restarted.clearLatched();
        assertTrue(restarted.faultHistory().isEmpty());
        assertTrue(restarted.latchedFaults().isEmpty());
    }

    private static Live newLive() throws Exception {
        Path assets = Path.of("../app/src/main/assets");
        Dbc dbc = Dbc.parse(Files.readString(assets.resolve("can_database.json")));
        return new Live(dbc, Faults.parse(Files.readString(assets.resolve("faults.json"))));
    }

    private static Can.Frame flag(int id, int bit) {
        byte[] data = new byte[8];
        data[bit / 8] = (byte) (1 << (bit % 8));
        return new Can.Frame(id, 8, data);
    }

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) out[i] = (byte) values[i];
        return out;
    }

    private static final class Link implements UdsClient.FrameSource {
        private Consumer<Can.Frame> consumer;

        @Override
        public AutoCloseable subscribe(Consumer<Can.Frame> handler) {
            consumer = handler;
            return () -> consumer = null;
        }

        void reply(int id, int... data) {
            consumer.accept(new Can.Frame(id, data.length, Arrays.copyOf(bytes(data), 8)));
        }
    }
}
