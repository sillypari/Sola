/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:9717865125 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ProvisionTest {

    @Test
    // SOLA-PROV:9717865125 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    public void keyPairPemRoundTripAndAdbdLineLayout() throws Exception {
        KeyPair pair = Provision.newKeyPair();
        String privPem = Provision.privateKeyPem(pair.getPrivate());
        String pubPem = Provision.publicKeyPem(pair.getPublic());

        assertEquals(pair.getPrivate(), Provision.parsePrivateKey(privPem));
        assertEquals(pair.getPublic(), Provision.parsePublicKey(pubPem));

        String line = Provision.publicKeyLine((RSAPublicKey) pair.getPublic(), "olatool");
        String[] parts = line.split(" ");
        assertEquals(2, parts.length);
        assertEquals("olatool", parts[1]);

        byte[] struct = Base64.getDecoder().decode(parts[0]);
        assertEquals(524, struct.length);
        ByteBuffer bb = ByteBuffer.wrap(struct).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(64, bb.getInt(0));
    }

    @Test
    public void provisionScriptHandlesMoveOs3AndMoveOs4AndSanitizesQuotes() {
        String script = Provision.provisionScript("AAA'BBB olatool", "cust");

        assertTrue(script.contains("if [ -f /data/misc/adb/adbkeymoveos3_pub_prod ]; then"));
        assertTrue(script.contains("/data/misc/adb/adb_keys"));
        assertTrue(script.contains("stop adbd; start adbd"));
        assertTrue(script.contains("mount --bind " + Provision.KEY_FILE + " /adb_keys"));
        assertTrue(script.contains("AAABBB olatool"));
        assertFalse(script.contains("AAA'BBB"));
        assertTrue(script.contains("OLD='cust'"));
        assertTrue(script.contains("setprop persist.ola.security.scootermode mfg"));
    }

    @Test
    public void undoScriptRestoresCustByDefault() {
        String script = Provision.undoScript("");
        assertTrue(script.contains("umount /adb_keys"));
        assertTrue(script.contains("setprop persist.ola.security.scootermode 'cust'"));
    }

    @Test
    public void vinValidationAndProvisionPayloadMatchOfficialRules() {
        assertTrue(VinDecoder.isValidVin("P53ABDCB6BKA02291"));
        assertTrue(VinDecoder.isValidVin("P53AFDCB6BAA028CC")); // explicit OEM allow-list
        assertFalse(VinDecoder.isValidVin("00000000000000000"));
        assertTrue(VinDecoder.validationError("P53I0000000000000").contains("I, O, Q"));
        assertTrue(VinDecoder.validationError("P53ABDCB0BKA02291").contains("check digit"));

        byte[] encoded = Msg.vin("P53ABDCB6BKA02291");
        Proto.Reader r = new Proto.Reader(encoded);
        assertTrue(r.hasMore());
        assertEquals(1, r.tag());
        assertEquals(Proto.WIRE_LENGTH, r.wire());
        assertEquals("P53ABDCB6BKA02291", r.string());

        String del = VehicleReset.deleteManifestScript();
        assertFalse(del.contains("BACKUP_OK"));
        assertTrue(del.contains("set -e"));

        String wipe = VehicleReset.ghostCloudWipeScript(false, false);
        assertFalse(wipe.contains("BACKUP_OK"));

        String restore = VehicleReset.restoreCloudAndManifestScript();
        assertTrue(restore.contains("set -e"));
        assertTrue(restore.contains("RESTORE_OK"));
        assertFalse(restore.contains("go+rX"));
    }
}
