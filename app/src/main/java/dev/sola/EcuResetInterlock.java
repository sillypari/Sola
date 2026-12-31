/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 */

package dev.sola;

import dev.sola.core.VinDecoder;

final class EcuResetInterlock {
    private EcuResetInterlock() {}

    static String blocker(VinDecoder.Identity identity, double speedKph, long speedAtMs,
                          long nowMs, boolean chargerActive) {
        boolean speedFresh = speedAtMs > 0 && speedAtMs <= nowMs
                && nowMs - speedAtMs <= 2000 && Double.isFinite(speedKph);
        if (speedFresh && Math.abs(speedKph) > 0.5) {
            return "Stop the scooter before restarting the controller.";
        }
        if (chargerActive) {
            return "Unplug the charger before restarting the controller.";
        }
        if (identity == null) {
            return "Read the VCU VIN to identify the scooter.";
        }

        return speedFresh ? "" : "Waiting for live vehicle speed.";
    }
}
