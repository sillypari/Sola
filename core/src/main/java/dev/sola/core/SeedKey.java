/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:66833DA4AF | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.nio.charset.StandardCharsets;

/**
 * UDS SecurityAccess (service 0x27) seed-to-key computation for Ola S1 ECUs.
 *
 * <p>Implements both paths used by the OEM diagnostic stack:
 * <ul>
 *   <li>Non-8-byte seeds (legacy 4/6-byte ECUs) for levels {@code "01"} and {@code "03"}:
 *       per-byte {@code (((seed[i] ^ 0x33) + 1) & 0xFF) ^ 0x96}.</li>
 *   <li>8-byte seeds: column-rotated ASCII-hex fold, Vigenere subtraction mod 127,
 *       affine map mod 127, mod-255 multipliers, XOR chain, and low-nibble-first
 *       8-byte uppercase ASCII hex output.</li>
 * </ul>
 */
public final class SeedKey {

    /** Diagnostic ECU addressing pairs (physical request ID -> physical response ID). */
    public enum Ecu {
        BMS(0x078E, 0x07B1, new int[]{0x36, 0x2B, 0x4F, 0x13}, new int[]{0x4D, 0x0D, 0x35, 0x2F}),
        VCU(0x0786, 0x07B0, new int[]{0x63, 0x3D, 0x45, 0x13}, new int[]{0x1E, 0x2B, 0x04, 0x3E}),
        MCU(0x07A6, 0x07B4, new int[]{0x27, 0x43, 0x02, 0x17}, new int[]{0x27, 0x43, 0x02, 0x17});

        public final int txId;
        public final int rxId;
        private final int[] vigLevel01;
        private final int[] vigOther;

        Ecu(int txId, int rxId, int[] vigLevel01, int[] vigOther) {
            this.txId = txId;
            this.rxId = rxId;
            this.vigLevel01 = vigLevel01;
            this.vigOther = vigOther;
        }

        int[] vigTable(String securityLevel) {
            return "01".equals(securityLevel) ? vigLevel01 : vigOther;
        }
    }

    private static final int[] MOD255_MULT = {7, 5, 1, 8};
    // SOLA-PROV:66833DA4AF | Sola proprietary code; reuse requires written permission (see LICENSE).
    private static final int[] XOR_CONST = {0x17, 0x43, 0x08, 0x2D};
    private static final char[] HEX_DIGITS = "0123456789ABCDEF".toCharArray();

    private SeedKey() {
    }

    /**
     * Derives the SecurityAccess key bytes for the given ECU, security level (e.g. {@code "01"}),
     * and raw seed returned by {@code 67 <level> <seed...>}.
     */
    public static byte[] generateKey(Ecu ecu, String securityLevel, byte[] seed) {
        if (ecu == null) {
            throw new IllegalArgumentException("ECU must not be null");
        }
        if (seed == null || seed.length == 0) {
            throw new IllegalArgumentException("Seed must not be empty");
        }
        String level = securityLevel == null ? "01" : securityLevel;
        if (seed.length != 8) {
            return generateLegacyKey(level, seed);
        }
        return generateModernKey(ecu.vigTable(level), seed);
    }

    private static byte[] generateLegacyKey(String level, byte[] seed) {
        if (!"01".equals(level) && !"03".equals(level)) {
            throw new IllegalArgumentException("Unsupported legacy SecurityAccess level: " + level);
        }
        byte[] out = new byte[seed.length];
        for (int i = 0; i < seed.length; i++) {
            int b = seed[i] & 0xFF;
            out[i] = (byte) ((((b ^ 0x33) + 1) & 0xFF) ^ 0x96);
        }
        return out;
    }

    private static byte[] generateModernKey(int[] vig, byte[] seed) {
        int[] s = new int[8];
        for (int i = 0; i < 8; i++) {
            s[i] = seed[i] & 0xFF;
        }

        // Rotate first column of 4x2 byte matrix: [[s2,s1], [s4,s3], [s6,s5], [s0,s7]]
        int[][] rows = {
                {s[2], s[1]},
                {s[4], s[3]},
                {s[6], s[5]},
                {s[0], s[7]}
        };

        int[] q = new int[4];
        for (int i = 0; i < 4; i++) {
            int t = hex2decPair(rows[i][0], rows[i][1]);
            int u = (t - vig[i] + 127) % 127;
            if (u < 0) {
                u += 127;
            }
            int r = (u * 91 + 75) % 127;
            int p = (r * MOD255_MULT[i]) % 255;
            q[i] = p ^ XOR_CONST[i];
        }

        int[] c = {
                q[0] ^ q[1],
                q[1] ^ q[2],
                q[2] ^ q[3],
                q[3] ^ q[0]
        };

        StringBuilder asciiHex = new StringBuilder(8);
        for (int i = 0; i < 4; i++) {
            // Low nibble emitted first, then high nibble, matching dec2hex()
            asciiHex.append(HEX_DIGITS[c[i] & 0x0F]);
            asciiHex.append(HEX_DIGITS[(c[i] >>> 4) & 0x0F]);
        }
        return asciiHex.toString().getBytes(StandardCharsets.US_ASCII);
    }

    // SOLA-PROV:66833DA4AF | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static int hex2decPair(int lowAscii, int highAscii) {
        return asciiHexDigit(lowAscii) + 16 * asciiHexDigit(highAscii);
    }

    private static int asciiHexDigit(int code) {
        if (code >= '0' && code <= '9') {
            return code - '0';
        }
        if (code >= 'A' && code <= 'F') {
            return code - 0x37;
        }
        throw new IllegalArgumentException("Invalid ASCII hex digit in seed: 0x"
                + Integer.toHexString(code & 0xFF));
    }

    /** Returns true if every byte in the seed is zero (ECU already unlocked). */
    public static boolean isAllZero(byte[] seed) {
        if (seed == null || seed.length == 0) {
            return false;
        }
        for (byte b : seed) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }
}
