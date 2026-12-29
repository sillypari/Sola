/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:7269E26FE1 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

// SOLA-PROV:7269E26FE1 | Sola proprietary code; reuse requires written permission (see LICENSE).
public final class UdsClientTest {

    @Test
    public void hardResetBmsFollowsOlaDiagnosticsExtendedSeedKeyAndIsoTpFlow() throws Exception {
        byte[] seed = "12345678".getBytes(StandardCharsets.US_ASCII);
        byte[] expectedKey = "FB3A0ECF".getBytes(StandardCharsets.US_ASCII);
        assertArrayEquals(expectedKey, SeedKey.generateKey(SeedKey.Ecu.BMS, "01", seed));

        MockEcuBus bus = new MockEcuBus();
        bus.configure(SeedKey.Ecu.BMS, seed, expectedKey, 0);
        List<String> logs = new ArrayList<>();
        byte[] resp = UdsClient.hardReset(bus, bus, SeedKey.Ecu.BMS, logs::add);

        assertArrayEquals(new byte[]{0x51, 0x01, 0x05}, resp);
        assertEquals(Arrays.asList("003", "BMS:1003", "BMS:2701", "BMS:2702FF", "BMS:2702CF", "BMS:1101"), bus.stages);
        assertTrue(logs.stream().anyMatch(l -> l.contains("BMS ECUReset HardReset ACK: 51 01 05")));
    }

    @Test
    public void auditedSecurityAccessRecordsTrafficWithoutSeedOrKeyBytes() throws Exception {
        byte[] seed = "12345678".getBytes(StandardCharsets.US_ASCII);
        byte[] expectedKey = "FB3A0ECF".getBytes(StandardCharsets.US_ASCII);
        MockEcuBus bus = new MockEcuBus();
        bus.configure(SeedKey.Ecu.BMS, seed, expectedKey, 0);
        List<String> logs = new ArrayList<>();

        UdsClient.unlockExtendedSecurityAudited(bus, bus, SeedKey.Ecu.BMS, logs::add);

        String joined = String.join("\n", logs);
        assertTrue(joined.contains("[AUDIT] TX 0x78E  10 03"));
        assertTrue(joined.contains("[AUDIT] RX 0x7B1  50 03"));
        assertTrue(joined.contains("[seed masked: 8 B]"));
        assertTrue(joined.contains("[key masked: 8 B]"));
        assertFalse(joined.contains("31 32 33 34 35 36 37 38"));
        assertFalse(joined.contains("46 42 33 41 30 45 43 46"));
    }

    @Test
    public void hardResetBmsHandlesLegacyFourByteSeedAndResponsePending() throws Exception {
        byte[] seed = new byte[]{0x10, 0x20, 0x30, 0x40};
        byte[] expectedKey = new byte[]{
                (byte) (((0x10 ^ 0x33) + 1) ^ 0x96),
                (byte) (((0x20 ^ 0x33) + 1) ^ 0x96),
                (byte) (((0x30 ^ 0x33) + 1) ^ 0x96),
                (byte) (((0x40 ^ 0x33) + 1) ^ 0x96)
        };
        assertArrayEquals(expectedKey, SeedKey.generateKey(SeedKey.Ecu.BMS, "01", seed));

        MockEcuBus bus = new MockEcuBus();
        bus.configure(SeedKey.Ecu.BMS, seed, expectedKey, 0);
        bus.sendResponsePendingBeforeResetAck = true;
        byte[] resp = UdsClient.hardReset(bus, bus, SeedKey.Ecu.BMS, null);

        assertArrayEquals(new byte[]{0x51, 0x01, 0x05}, resp);
        assertEquals(Arrays.asList("003", "BMS:1003", "BMS:2701", "BMS:2702SF", "BMS:1101"), bus.stages);
    }

    @Test
    public void seedKeyRejectsUnsupportedLegacyLevelAndInvalidAsciiHexSeed() {
        assertThrows(IllegalArgumentException.class,
                () -> SeedKey.generateKey(SeedKey.Ecu.BMS, "05", new byte[]{1, 2, 3, 4}));
        assertThrows(IllegalArgumentException.class,
                () -> SeedKey.generateKey(SeedKey.Ecu.BMS, "01", "1234567G".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    public void hardResetSurfacesEcuNegativeResponseCode() {
        MockEcuBus bus = new MockEcuBus();
        bus.configure(SeedKey.Ecu.BMS, new byte[]{0, 0, 0, 0}, new byte[0], 0x22);

        UdsClient.UdsException err = assertThrows(UdsClient.UdsException.class,
                () -> UdsClient.hardReset(bus, bus, SeedKey.Ecu.BMS, null));
        assertEquals(UdsClient.UdsException.Reason.ECU_REJECTED, err.reason);
        assertEquals(0x11, err.sid);
        assertEquals(0x22, err.nrc);
    }

    @Test
    public void hardResetUsesTheIndividualVcuAndMcuAddressAndSecurityPaths() throws Exception {
        byte[] seed = "89ABCDEF".getBytes(StandardCharsets.US_ASCII);
        for (SeedKey.Ecu ecu : new SeedKey.Ecu[]{SeedKey.Ecu.VCU, SeedKey.Ecu.MCU}) {
            MockEcuBus bus = new MockEcuBus();
            bus.configure(ecu, seed, SeedKey.generateKey(ecu, "01", seed), 0);

            byte[] response = UdsClient.hardReset(bus, bus, ecu, null);

            assertArrayEquals(new byte[]{0x51, 0x01, 0x05}, response);
            assertEquals(Arrays.asList("003", ecu.name() + ":1003", ecu.name() + ":2701",
                    ecu.name() + ":2702FF", ecu.name() + ":2702CF", ecu.name() + ":1101"),
                    bus.stages);
        }
    }

    @Test
    public void hardResetUsesVcuSecurityTableForGen3McuWithoutRetryingAnotherKey() throws Exception {
        byte[] seed = "89ABCDEF".getBytes(StandardCharsets.US_ASCII);
        byte[] gen3Key = SeedKey.generateKey(SeedKey.Ecu.VCU, "01", seed);
        MockEcuBus bus = new MockEcuBus();
        bus.configure(SeedKey.Ecu.MCU, seed, gen3Key, 0);

        byte[] response = UdsClient.hardReset(bus, bus, SeedKey.Ecu.MCU,
                SeedKey.Ecu.VCU, null);

        assertArrayEquals(new byte[]{0x51, 0x01, 0x05}, response);
        assertEquals(Arrays.asList("003", "MCU:1003", "MCU:2701", "MCU:2702FF",
                "MCU:2702CF", "MCU:1101"), bus.stages);
    }

    @Test
    public void passiveBalancingFollowsOfficialUnlockAndRequiresSuccessfulRoutineResult()
            throws Exception {
        byte[] seed = "12345678".getBytes(StandardCharsets.US_ASCII);
        MockEcuBus bus = new MockEcuBus();
        bus.configure(SeedKey.Ecu.BMS, seed,
                SeedKey.generateKey(SeedKey.Ecu.BMS, "01", seed), 0);

        byte[] response = UdsClient.startBmsPassiveBalancing(bus, bus, null);

        assertArrayEquals(new byte[]{0x71, 0x01, 0x05, (byte) 0xF8, 0x00}, response);
        assertEquals(Arrays.asList("003", "BMS:1003", "BMS:2701", "BMS:2702FF",
                "BMS:2702CF", "BMS:3E80", "BMS:310105F8"), bus.stages);
    }

    @Test
    public void passiveBalancingDoesNotTreatStartUnsuccessfulAsSuccess() {
        byte[] seed = "12345678".getBytes(StandardCharsets.US_ASCII);
        MockEcuBus bus = new MockEcuBus();
        bus.configure(SeedKey.Ecu.BMS, seed,
                SeedKey.generateKey(SeedKey.Ecu.BMS, "01", seed), 0);
        bus.balancingResult = 1;

        UdsClient.UdsException error = assertThrows(UdsClient.UdsException.class,
                () -> UdsClient.startBmsPassiveBalancing(bus, bus, null));

        assertTrue(error.getMessage().contains("start unsuccessful"));
    }

    @Test
    public void probeEcuRequiresAnActualTesterPresentReply() throws Exception {
        MockEcuBus bus = configuredBus(SeedKey.Ecu.VCU);

        byte[] response = UdsClient.probeEcu(bus, bus, SeedKey.Ecu.VCU, null);

        assertArrayEquals(new byte[]{0x7E, 0x00}, response);
        assertEquals(Arrays.asList("003", "VCU:3E00"), bus.stages);
    }

    @Test
    public void protectedRoutineVerifiesResultAndReturnsToDefaultSession() throws Exception {
        MockEcuBus bus = configuredBus(SeedKey.Ecu.VCU);

        byte[] response = UdsClient.routineControl(bus, bus, SeedKey.Ecu.VCU,
                SeedKey.Ecu.VCU, 0x01, 0xBF02, true, null);

        assertArrayEquals(new byte[]{0x71, 0x01, (byte) 0xBF, 0x02, 0x00}, response);
        assertEquals(Arrays.asList("003", "VCU:1003", "VCU:2701", "VCU:2702FF",
                "VCU:2702CF", "VCU:3E80", "VCU:3101BF02", "VCU:1001"),
                bus.stages);
    }

    @Test
    public void ioPulseVerifiesExecuteAndReleaseResponses() throws Exception {
        MockEcuBus bus = configuredBus(SeedKey.Ecu.VCU);

        UdsClient.IoControlResult result = UdsClient.pulseIoControl(bus, bus,
                SeedKey.Ecu.VCU, SeedKey.Ecu.VCU, 0x0406, 1, 0, null);

        assertArrayEquals(new byte[]{0x6F, 0x04, 0x06, 0x01}, result.executeResponses[0]);
        assertArrayEquals(new byte[]{0x6F, 0x04, 0x06, 0x00}, result.releaseResponses[0]);
        assertEquals(Arrays.asList("003", "VCU:1003", "VCU:2701", "VCU:2702FF",
                "VCU:2702CF", "VCU:3E80", "VCU:2F0406:03:01", "VCU:3E80",
                "VCU:2F0406:00", "VCU:1001"), bus.stages);
    }

    @Test
    public void ioPulseStillReturnsControlWhenExecuteIsRejected() {
        MockEcuBus bus = configuredBus(SeedKey.Ecu.VCU);
        bus.ioExecuteRejectNrc = 0x22;

        UdsClient.UdsException error = assertThrows(UdsClient.UdsException.class,
                () -> UdsClient.pulseIoControl(bus, bus, SeedKey.Ecu.VCU,
                        SeedKey.Ecu.VCU, 0x0406, 1, 0, null));

        assertEquals(UdsClient.UdsException.Reason.ECU_REJECTED, error.reason);
        assertEquals(Arrays.asList("003", "VCU:1003", "VCU:2701", "VCU:2702FF",
                "VCU:2702CF", "VCU:3E80", "VCU:2F0406:03:01", "VCU:3E80",
                "VCU:2F0406:00", "VCU:1001"), bus.stages);
    }

    private static MockEcuBus configuredBus(SeedKey.Ecu ecu) {
        byte[] seed = "89ABCDEF".getBytes(StandardCharsets.US_ASCII);
        MockEcuBus bus = new MockEcuBus();
        bus.configure(ecu, seed, SeedKey.generateKey(ecu, "01", seed), 0);
        return bus;
    }

    @Test
    public void writeVcuVinUnlocksWritesVerifiesAndReturnsToDefaultSession() throws Exception {
        byte[] seed = "89ABCDEF".getBytes(StandardCharsets.US_ASCII);
        MockEcuBus bus = new MockEcuBus();
        bus.configure(SeedKey.Ecu.VCU, seed, SeedKey.generateKey(SeedKey.Ecu.VCU, "01", seed), 0);
        bus.storedVin = "P53ABDCB6BKA02291";

        String targetVin = "P53AFDCBXBDA03744";
        String verified = UdsClient.writeVcuVin(bus, bus, targetVin, null, 0L);

        assertEquals(targetVin, verified);
        assertEquals(targetVin, bus.storedVin);
        assertEquals(Arrays.asList(
                "003",
                "VCU:22F190",
                "VCU:1003",
                "VCU:2701",
                "VCU:2702FF",
                "VCU:2702CF",
                "VCU:3E80",
                "VCU:2EF190",
                "VCU:22F190",
                "VCU:1001",
                "VCU:22F190"), bus.stages);
    }

    @Test
    public void multiFrameReadExtendsDeadlineAfterFirstFrame() throws Exception {
        java.util.concurrent.CopyOnWriteArrayList<Consumer<Can.Frame>> subs =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        UdsClient.FrameSource source = handler -> {
            subs.add(handler);
            return () -> subs.remove(handler);
        };
        java.util.concurrent.ExecutorService worker =
                java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            UdsClient.FrameSender sender = (canId, data8) -> {
                int pciType = (data8[0] & 0xF0) >>> 4;
                if (pciType == 0) {
                    worker.execute(() -> {
                        try {
                            Thread.sleep(120);
                            byte[] ff = new byte[]{0x10, 0x0C, 0x62, (byte) 0xB1, 0x41, 0x01, 0x02, 0x03};
                            for (Consumer<Can.Frame> sub : subs) sub.accept(new Can.Frame(0x7B4, 8, ff));
                        } catch (InterruptedException ignored) {
                        }
                    });
                } else if (pciType == 3) {
                    worker.execute(() -> {
                        try {
                            Thread.sleep(220);
                            byte[] cf = new byte[]{0x21, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x00};
                            for (Consumer<Can.Frame> sub : subs) sub.accept(new Can.Frame(0x7B4, 8, cf));
                        } catch (InterruptedException ignored) {
                        }
                    });
                }
            };
            byte[] resp = UdsClient.exchange(sender, source, 0x7A6, 0x7B4,
                    new byte[]{0x22, (byte) 0xB1, 0x41}, 250, null);
            assertArrayEquals(new byte[]{0x62, (byte) 0xB1, 0x41, 0x01, 0x02, 0x03,
                    0x04, 0x05, 0x06, 0x07, 0x08, 0x09}, resp);
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    public void readDidIgnoresStaleSingleAndMultiFrameRepliesFromPreviousDid() throws Exception {
        java.util.concurrent.CopyOnWriteArrayList<Consumer<Can.Frame>> subs =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        UdsClient.FrameSource source = handler -> {
            subs.add(handler);
            return () -> subs.remove(handler);
        };
        List<Integer> flowControls = new ArrayList<>();
        UdsClient.FrameSender sender = (canId, data8) -> {
            int pciType = (data8[0] & 0xF0) >>> 4;
            if (pciType == 3) {
                flowControls.add(canId);
                return;
            }
            // Stale single-frame reply for B147
            byte[] staleSf = new byte[]{0x05, 0x62, (byte) 0xB1, 0x47, 0x7D, 0x00, 0x00, 0x00};
            // Stale multi-frame FF + CF for B147
            byte[] staleFf = new byte[]{0x10, 0x0A, 0x62, (byte) 0xB1, 0x47, 0x7D, 0x00, 0x7D};
            byte[] staleCf = new byte[]{0x21, 0x00, 0x7D, 0x00, 0x7D, 0x00, 0x00, 0x00};
            // Actual reply for requested B149
            byte[] realSf = new byte[]{0x05, 0x62, (byte) 0xB1, 0x49, 0x11, 0x22, 0x00, 0x00};
            for (Consumer<Can.Frame> sub : subs) {
                sub.accept(new Can.Frame(0x7B4, 8, staleSf));
                sub.accept(new Can.Frame(0x7B4, 8, staleFf));
                sub.accept(new Can.Frame(0x7B4, 8, staleCf));
                sub.accept(new Can.Frame(0x7B4, 8, realSf));
            }
        };

        byte[] resp = UdsClient.exchange(sender, source, 0x7A6, 0x7B4,
                new byte[]{0x22, (byte) 0xB1, 0x49}, 500, null);
        assertArrayEquals(new byte[]{0x62, (byte) 0xB1, 0x49, 0x11, 0x22}, resp);
        assertTrue("Must not send Flow Control for stale DID FF", flowControls.isEmpty());
    }

    private static final class MockEcuBus implements UdsClient.FrameSender, UdsClient.FrameSource {
        private static final class EcuConfig {
            final byte[] seed;
            final byte[] expectedKey;
            final byte[] rxKeyBuf = new byte[8];
            final int resetRejectNrc;
            int rxKeyPos;

            EcuConfig(byte[] seed, byte[] expectedKey, int resetRejectNrc) {
                this.seed = seed;
                this.expectedKey = expectedKey;
                this.resetRejectNrc = resetRejectNrc;
            }
        }

        private final Map<SeedKey.Ecu, EcuConfig> configs = new EnumMap<>(SeedKey.Ecu.class);
        private final List<String> stages = new ArrayList<>();
        private Consumer<Can.Frame> consumer;
        boolean sendResponsePendingBeforeResetAck;
        int balancingResult;
        int routineResult;
        int ioExecuteRejectNrc;
        String storedVin = "";
        private final byte[] rxWriteVinBuf = new byte[20];
        private int rxWriteVinPos = 0;
        private boolean readingVin = false;

        void configure(SeedKey.Ecu ecu, byte[] seed, byte[] expectedKey, int resetRejectNrc) {
            configs.put(ecu, new EcuConfig(seed, expectedKey, resetRejectNrc));
        }

        @Override
        public AutoCloseable subscribe(Consumer<Can.Frame> handler) {
            this.consumer = handler;
            return () -> this.consumer = null;
        }

        @Override
        public void send(int canId, byte[] data8) {
            if (canId == 0x003) {
                stages.add("003");
                return;
            }
            SeedKey.Ecu ecu = findByTx(canId);
            EcuConfig cfg = configs.get(ecu);
            if (cfg == null) throw new AssertionError("Unexpected CAN TX: 0x" + Integer.toHexString(canId));

            int pciType = (data8[0] & 0xF0) >>> 4;
            if (pciType == 0) {
                int len = data8[0] & 0x0F;
                int sid = data8[1] & 0xFF;
                if (sid == 0x10 && len == 2 && (data8[2] & 0xFF) == 0x03) {
                    stages.add(ecu.name() + ":1003");
                    reply(ecu.rxId, 0x02, 0x50, 0x03);
                } else if (sid == 0x10 && len == 2 && (data8[2] & 0xFF) == 0x01) {
                    stages.add(ecu.name() + ":1001");
                    reply(ecu.rxId, 0x02, 0x50, 0x01);
                } else if (sid == 0x3E && len == 2) {
                    int subFunction = data8[2] & 0xFF;
                    if (subFunction == 0x00) {
                        stages.add(ecu.name() + ":3E00");
                        reply(ecu.rxId, 0x02, 0x7E, 0x00);
                    } else if (subFunction == 0x80) {
                        stages.add(ecu.name() + ":3E80");
                    } else {
                        throw new AssertionError("Unexpected TesterPresent sub-function: "
                                + subFunction);
                    }
                } else if (sid == 0x22 && len == 3 && (data8[2] & 0xFF) == 0xF1 && (data8[3] & 0xFF) == 0x90) {
                    stages.add(ecu.name() + ":22F190");
                    byte[] vinBytes = storedVin.getBytes(StandardCharsets.US_ASCII);
                    int total = 3 + vinBytes.length;
                    readingVin = true;
                    emit(ecu.rxId, new byte[]{(byte) (0x10 | ((total >>> 8) & 0x0F)), (byte) (total & 0xFF),
                            0x62, (byte) 0xF1, (byte) 0x90, vinBytes[0], vinBytes[1], vinBytes[2]});
                } else if (sid == 0x27 && (data8[2] & 0xFF) == 0x01) {
                    stages.add(ecu.name() + ":2701");
                    if (cfg.seed.length + 2 <= 7) {
                        byte[] sf = new byte[8];
                        sf[0] = (byte) (cfg.seed.length + 2);
                        sf[1] = 0x67;
                        sf[2] = 0x01;
                        System.arraycopy(cfg.seed, 0, sf, 3, cfg.seed.length);
                        emit(ecu.rxId, sf);
                    } else {
                        int total = 2 + cfg.seed.length;
                        emit(ecu.rxId, new byte[]{(byte) (0x10 | ((total >>> 8) & 0x0F)), (byte) (total & 0xFF),
                                0x67, 0x01, cfg.seed[0], cfg.seed[1], cfg.seed[2], cfg.seed[3]});
                    }
                } else if (sid == 0x27 && (data8[2] & 0xFF) == 0x02) {
                    stages.add(ecu.name() + ":2702SF");
                    byte[] got = Arrays.copyOfRange(data8, 3, 1 + len);
                    assertArrayEquals(cfg.expectedKey, got);
                    reply(ecu.rxId, 0x02, 0x67, 0x02);
                } else if (sid == 0x11 && len == 2 && (data8[2] & 0xFF) == 0x01) {
                    stages.add(ecu.name() + ":1101");
                    if (cfg.resetRejectNrc != 0) {
                        reply(ecu.rxId, 0x03, 0x7F, 0x11, cfg.resetRejectNrc);
                    } else {
                        if (sendResponsePendingBeforeResetAck) {
                            reply(ecu.rxId, 0x03, 0x7F, 0x11, 0x78);
                        }
                        reply(ecu.rxId, 0x03, 0x51, 0x01, 0x05);
                    }
                } else if (sid == 0x31 && len == 4
                        && (data8[2] & 0xFF) == 0x01
                        && (data8[3] & 0xFF) == 0x05
                        && (data8[4] & 0xFF) == 0xF8) {
                    stages.add(ecu.name() + ":310105F8");
                    reply(ecu.rxId, 0x05, 0x71, 0x01, 0x05, 0xF8, balancingResult);
                } else if (sid == 0x31 && len == 4) {
                    int subFunction = data8[2] & 0xFF;
                    int routineId = ((data8[3] & 0xFF) << 8) | (data8[4] & 0xFF);
                    stages.add(String.format("%s:31%02X%04X",
                            ecu.name(), subFunction, routineId));
                    reply(ecu.rxId, 0x05, 0x71, subFunction,
                            (routineId >>> 8) & 0xFF, routineId & 0xFF, routineResult);
                } else if (sid == 0x2F && (len == 4 || len == 5)) {
                    int did = ((data8[2] & 0xFF) << 8) | (data8[3] & 0xFF);
                    int control = data8[4] & 0xFF;
                    int value = len == 5 ? data8[5] & 0xFF : 0;
                    stages.add(String.format("%s:2F%04X:%02X%s", ecu.name(), did, control,
                            len == 5 ? String.format(":%02X", value) : ""));
                    if (control == 0x03 && ioExecuteRejectNrc != 0) {
                        reply(ecu.rxId, 0x03, 0x7F, 0x2F, ioExecuteRejectNrc);
                    } else {
                        reply(ecu.rxId, 0x04, 0x6F,
                                (did >>> 8) & 0xFF, did & 0xFF, value);
                    }
                }
            } else if (pciType == 1) {
                int sid = data8[2] & 0xFF;
                if (sid == 0x27 && (data8[3] & 0xFF) == 0x02) {
                    stages.add(ecu.name() + ":2702FF");
                    System.arraycopy(data8, 4, cfg.rxKeyBuf, 0, 4);
                    cfg.rxKeyPos = 4;
                    reply(ecu.rxId, 0x30, 0x00, 0x00);
                } else if (sid == 0x2E && (data8[3] & 0xFF) == 0xF1 && (data8[4] & 0xFF) == 0x90) {
                    System.arraycopy(data8, 2, rxWriteVinBuf, 0, 6);
                    rxWriteVinPos = 6;
                    reply(ecu.rxId, 0x30, 0x00, 0x00);
                } else {
                    throw new AssertionError("Unexpected FF SID: 0x" + Integer.toHexString(sid));
                }
            } else if (pciType == 2) {
                if (rxWriteVinPos > 0) {
                    int n = Math.min(7, rxWriteVinBuf.length - rxWriteVinPos);
                    System.arraycopy(data8, 1, rxWriteVinBuf, rxWriteVinPos, n);
                    rxWriteVinPos += n;
                    if (rxWriteVinPos >= rxWriteVinBuf.length) {
                        rxWriteVinPos = 0;
                        stages.add(ecu.name() + ":2EF190");
                        storedVin = new String(rxWriteVinBuf, 3, 17, StandardCharsets.US_ASCII);
                        reply(ecu.rxId, 0x03, 0x6E, 0xF1, 0x90);
                    }
                } else {
                    stages.add(ecu.name() + ":2702CF");
                    int remaining = cfg.expectedKey.length - cfg.rxKeyPos;
                    System.arraycopy(data8, 1, cfg.rxKeyBuf, cfg.rxKeyPos, remaining);
                    assertArrayEquals(cfg.expectedKey, cfg.rxKeyBuf);
                    reply(ecu.rxId, 0x02, 0x67, 0x02);
                }
            } else if (pciType == 3) {
                if (readingVin) {
                    readingVin = false;
                    byte[] vinBytes = storedVin.getBytes(StandardCharsets.US_ASCII);
                    emit(ecu.rxId, new byte[]{0x21, vinBytes[3], vinBytes[4], vinBytes[5], vinBytes[6], vinBytes[7], vinBytes[8], vinBytes[9]});
                    emit(ecu.rxId, new byte[]{0x22, vinBytes[10], vinBytes[11], vinBytes[12], vinBytes[13], vinBytes[14], vinBytes[15], vinBytes[16]});
                } else {
                    int remaining = cfg.seed.length - 4;
                    byte[] cf = new byte[8];
                    cf[0] = 0x21;
                    System.arraycopy(cfg.seed, 4, cf, 1, remaining);
                    emit(ecu.rxId, cf);
                }
            }
        }

        private static SeedKey.Ecu findByTx(int txId) {
            for (SeedKey.Ecu ecu : SeedKey.Ecu.values()) {
                if (ecu.txId == txId) return ecu;
            }
            throw new AssertionError("Unknown TX ID: 0x" + Integer.toHexString(txId));
        }

        private void reply(int rxId, int... bytes) {
            byte[] full = new byte[8];
            for (int i = 0; i < bytes.length; i++) full[i] = (byte) bytes[i];
            emit(rxId, full);
        }

        private void emit(int rxId, byte[] data8) {
            if (consumer != null) {
                consumer.accept(new Can.Frame(rxId, 8, data8));
            }
        }
    }
}
