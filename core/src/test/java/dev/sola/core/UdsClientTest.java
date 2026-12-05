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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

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
                }
            } else if (pciType == 1) {
                assertEquals(0x27, data8[2] & 0xFF);
                assertEquals(0x02, data8[3] & 0xFF);
                stages.add(ecu.name() + ":2702FF");
                System.arraycopy(data8, 4, cfg.rxKeyBuf, 0, 4);
                cfg.rxKeyPos = 4;
                reply(ecu.rxId, 0x30, 0x00, 0x00);
            } else if (pciType == 2) {
                stages.add(ecu.name() + ":2702CF");
                int remaining = cfg.expectedKey.length - cfg.rxKeyPos;
                System.arraycopy(data8, 1, cfg.rxKeyBuf, cfg.rxKeyPos, remaining);
                assertArrayEquals(cfg.expectedKey, cfg.rxKeyBuf);
                reply(ecu.rxId, 0x02, 0x67, 0x02);
            } else if (pciType == 3) {
                int remaining = cfg.seed.length - 4;
                byte[] cf = new byte[8];
                cf[0] = 0x21;
                System.arraycopy(cfg.seed, 4, cf, 1, remaining);
                emit(ecu.rxId, cf);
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
