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
}
