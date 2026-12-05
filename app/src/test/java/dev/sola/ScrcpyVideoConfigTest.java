package dev.sola;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

public final class ScrcpyVideoConfigTest {

    @Test
    public void splitAvcConfigSeparatesFourByteAnnexBSpsAndPps() {
        byte[] combined = new byte[]{
                0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1E,
                0x00, 0x00, 0x00, 0x01, 0x68, (byte) 0xCE, 0x3C, (byte) 0x80
        };

        byte[][] csd = ScrcpyVideoPlayer.splitAvcConfig(combined);

        assertArrayEquals(new byte[]{0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1E}, csd[0]);
        assertArrayEquals(new byte[]{0x00, 0x00, 0x00, 0x01, 0x68, (byte) 0xCE, 0x3C, (byte) 0x80}, csd[1]);
    }

    @Test
    public void splitAvcConfigHandlesThreeByteStartCodesAndMissingPps() {
        byte[] spsOnly = new byte[]{0x00, 0x00, 0x01, 0x67, 0x64, 0x00, 0x28};

        byte[][] csd = ScrcpyVideoPlayer.splitAvcConfig(spsOnly);

        assertArrayEquals(spsOnly, csd[0]);
        assertNull(csd[1]);
    }
}
