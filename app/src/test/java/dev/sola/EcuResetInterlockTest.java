/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 */

package dev.sola;

import dev.sola.core.VinDecoder;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class EcuResetInterlockTest {
    private static final long NOW = 10_000;
    private static final long FRESH = NOW - 250;
    private static final VinDecoder.Identity S1_PRO = VinDecoder.decode("P53AW000000000001");
    private static final VinDecoder.Identity S1X_PLUS = VinDecoder.decode("P53BT000000000001");

    @Test
    public void acceptsKnownModelsWithFreshStationarySpeed() {
        assertEquals("", EcuResetInterlock.blocker(S1_PRO, 0, FRESH, NOW, false));
        assertEquals("", EcuResetInterlock.blocker(S1X_PLUS, 0, FRESH, NOW, false));
    }

    @Test
    public void blocksAnUnknownModelEvenWithFreshStationarySpeed() {
        assertTrue(EcuResetInterlock.blocker(null, 0, FRESH, NOW, false).contains("Read the VCU VIN"));
    }

    @Test
    public void requiresLiveSpeedOnBothS1xGenerations() {
        VinDecoder.Identity gen2 = VinDecoder.decode("P53BB000000000001");
        assertEquals("Waiting for live vehicle speed.",
                EcuResetInterlock.blocker(gen2, Double.NaN, 0, NOW, false));
        assertEquals("Waiting for live vehicle speed.",
                EcuResetInterlock.blocker(S1X_PLUS, 0, NOW - 2001, NOW, false));
    }

    @Test
    public void blocksMotionAndCharging() {
        assertTrue(EcuResetInterlock.blocker(S1X_PLUS, -1, FRESH, NOW, false).startsWith("Stop"));
        assertTrue(EcuResetInterlock.blocker(S1X_PLUS, 0, FRESH, NOW, true).startsWith("Unplug"));
    }

    @Test
    public void requiresUsableAndCurrentSpeedOnOtherModels() {
        assertEquals("Waiting for live vehicle speed.",
                EcuResetInterlock.blocker(S1_PRO, 0, NOW - 2001, NOW, false));
        assertEquals("Waiting for live vehicle speed.",
                EcuResetInterlock.blocker(S1_PRO, 0, NOW + 1, NOW, false));
        assertEquals("Waiting for live vehicle speed.",
                EcuResetInterlock.blocker(S1_PRO, Double.NaN, FRESH, NOW, false));
    }
}
