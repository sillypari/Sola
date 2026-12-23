/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:6458754FAF | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// SOLA-PROV:6458754FAF | Sola proprietary code; reuse requires written permission (see LICENSE).
public final class McuConfigTest {

    @Test
    public void fourPointCurveIsReorderedFromStoredPointFourToPointOne() {
        byte[] data = wordsLe(400, 800, 300, 700, 200, 600, 100, 500);
        McuConfig.DidResult result = McuConfig.decode(
                McuConfig.DID_NORMAL_CURVE, response(0xB131, data), data);

        assertEquals(4, result.points.size());
        assertEquals(10.0, result.points.get(0).speedHz, 0.001);
        assertEquals(50.0, result.points.get(0).torquePercent, 0.001);
        assertEquals(40.0, result.points.get(3).speedHz, 0.001);
        assertEquals(80.0, result.points.get(3).torquePercent, 0.001);
    }

    @Test
    public void reverseDecodesVerifiedPairAndPreservesTrailingBytes() {
        byte[] data = wordsLe(125, 680, 7, 9);
        McuConfig.DidResult result = McuConfig.decode(
                McuConfig.DID_REVERSE, response(0xB136, data), data);

        assertEquals(12.5, result.speedHz, 0.001);
        assertEquals(68.0, result.torquePercent, 0.001);
        assertTrue(result.trailingBytes);
        assertEquals(8, result.data.length);
    }

    @Test
    public void rampTimeUsesHundredthsOfASecond() {
        byte[] data = wordsLe(275);
        McuConfig.DidResult result = McuConfig.decode(
                McuConfig.DID_NORMAL_RAMP, response(0xB137, data), data);

        assertEquals(2.75, result.seconds, 0.001);
        assertFalse(result.trailingBytes);
    }

    @Test
    public void twentyByteCurveIsClassifiedIntegratedButNotInvented() {
        byte[] data = wordsLe(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        McuConfig.DidResult result = McuConfig.decode(
                McuConfig.DID_NORMAL_CURVE, response(0xB131, data), data);
        McuConfig.Snapshot snapshot = new McuConfig.Snapshot(1L, "52.02.126",
                Collections.singletonList(result));

        assertEquals(McuConfig.Family.INTEGRATED, snapshot.family);
        assertTrue(result.points.isEmpty());
        assertEquals("20 raw bytes", result.summary());
    }

    @Test
    public void exportContainsIdentityRawValuesAndReadOnlyMarker() {
        byte[] data = wordsLe(100, 500);
        McuConfig.DidResult result = McuConfig.decode(
                McuConfig.DID_REVERSE, response(0xB136, data), data);
        McuConfig.Snapshot snapshot = new McuConfig.Snapshot(1L, "72.01.58",
                Arrays.asList(result));

        String json = McuConfig.toJson(snapshot, "P53TEST0000000000", "1.0.7");

        assertTrue(json.contains("\"schema\": \"sola-mcu-config-1\""));
        assertTrue(json.contains("\"vin\": \"P53TEST0000000000\""));
        assertTrue(json.contains("\"did\": \"0xB136\""));
        assertTrue(json.contains("\"rawData\": \"64 00 F4 01\""));
        assertTrue(json.contains("\"readOnly\": true"));
        assertTrue(Json.parse(json) instanceof java.util.Map);
    }

    private static byte[] wordsLe(int... words) {
        byte[] out = new byte[words.length * 2];
        for (int i = 0; i < words.length; i++) {
            out[i * 2] = (byte) (words[i] & 0xFF);
            out[i * 2 + 1] = (byte) ((words[i] >>> 8) & 0xFF);
        }
        return out;
    }

    private static byte[] response(int did, byte[] data) {
        byte[] out = new byte[data.length + 3];
        out[0] = 0x62;
        out[1] = (byte) (did >>> 8);
        out[2] = (byte) did;
        System.arraycopy(data, 0, out, 3, data.length);
        return out;
    }
}
