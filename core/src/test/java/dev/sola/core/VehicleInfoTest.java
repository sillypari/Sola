/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 */

package dev.sola.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class VehicleInfoTest {
    private static final String S1X_PLUS_VIN = "P53BT000000000001";

    @Test
    public void readsVinFromExistingEspCanGun() {
        String vin = VehicleInfo.vinFromManifest("{\"vin\":\"" + S1X_PLUS_VIN + "\"}");

        assertEquals(S1X_PLUS_VIN, vin);
        assertEquals("Ola S1 X+", VinDecoder.decode(vin).model);
    }

    @Test
    public void prefersCanonicalManifestVin() {
        assertEquals(S1X_PLUS_VIN, VehicleInfo.vinFromManifest(
                "{\"vin\":\"P53BV000000000001\",\"VIN\":\"" + S1X_PLUS_VIN + "\"}"));
    }

    @Test
    public void leavesVinEmptyBeforeTheBridgeHasSeenIt() {
        assertEquals("", VehicleInfo.vinFromManifest("{}"));
    }
}
