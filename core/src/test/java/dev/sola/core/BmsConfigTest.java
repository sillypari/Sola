/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:E73D26AC2F | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// SOLA-PROV:E73D26AC2F | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
public final class BmsConfigTest {

    @Test
    public void expandedFirmwareUsesOnlyBinaryVerifiedProfiles() {
        int[] expected = {4, 8, 12, 14, 16, 18, 24};
        assertArrayEquals(expected, BmsConfig.allowedProfiles("66.13.13"));
        assertArrayEquals(expected, BmsConfig.allowedProfiles("bms_66_13_27_o"));
        assertTrue(BmsConfig.supportsProfile("66.13.25", 14));
        assertTrue(BmsConfig.supportsProfile("66.13.27", 24));
        assertFalse(BmsConfig.supportsProfile("66.13.27", 20));
        assertArrayEquals(new int[0], BmsConfig.allowedProfiles("66.13.28"));
    }

    @Test
    public void legacyAndUnknownFirmwareDoNotGainNewProfiles() {
        assertArrayEquals(new int[]{8, 12, 16}, BmsConfig.allowedProfiles("65.05.101"));
        assertFalse(BmsConfig.supportsProfile("65.05.101", 14));
        assertArrayEquals(new int[0], BmsConfig.allowedProfiles(""));
        assertArrayEquals(new int[0], BmsConfig.allowedProfiles("unparsed"));
    }

    @Test
    public void latestFactoryCurrentTablesKeepTwelveAndFourteenParallelDistinct() {
        assertEquals(165, BmsConfig.verifiedFactoryD0A("66.13.25", 12));
        assertEquals(200, BmsConfig.verifiedFactoryD0A("66.13.25", 14));
        assertEquals(250, BmsConfig.verifiedFactoryD0A("66.13.27", 18));
        assertEquals(220, BmsConfig.verifiedFactoryD1A("66.13.27", 24));
        assertEquals(-1, BmsConfig.verifiedFactoryD0A("66.13.18", 14));
        assertEquals(-1, BmsConfig.verifiedFactoryD0A("66.13.27", 8));
    }

    @Test
    public void experimentalReaderUsesOnlyCorrelatedDefinitions() {
        BmsConfig.ExperimentalDefinition[] definitions = BmsConfig.experimentalDefinitions();
        assertEquals(12, definitions.length);
        assertEquals(0xE417, definitions[0].did);
        assertEquals("Balancing", definitions[0].group);
        assertEquals(2, definitions[0].bytes);
        assertEquals("mV", definitions[0].unit);
        assertEquals(0xE42E, definitions[5].did);
        assertEquals(-50, definitions[5].offset);
        assertEquals("°C", definitions[5].unit);
        assertEquals(-50, definitions[5].minimum);
        assertEquals(200, definitions[5].maximum);
        assertEquals(0xE4C6, definitions[10].did);
        assertEquals("Charging", definitions[10].group);
        assertEquals("%", definitions[10].unit);
    }

    @Test
    public void backupKeepsRawAndDecodedValuesWithoutBecomingRestoreInput() {
        BmsConfig.ExperimentalDefinition temperature =
                BmsConfig.experimentalDefinitions()[5];
        BmsConfig.ExperimentalSnapshot experimental = new BmsConfig.ExperimentalSnapshot(
                1_700_000_000_000L,
                Arrays.asList(new BmsConfig.ExperimentalValue(temperature, 50)));
        String json = BmsConfig.toBackupJson(new BmsConfig.Snapshot(12, 165, 220),
                experimental, "66.13.27", "P53TEST", "1.0.7");
        assertTrue(json.contains("\"schema\": \"sola-bms-config-backup-1\""));
        assertTrue(json.contains("\"parallelCount\": 12"));
        assertTrue(json.contains("\"did\": \"0xE42E\""));
        assertTrue(json.contains("\"rawValue\": 50"));
        assertTrue(json.contains("\"decodedValue\": 0"));
        assertTrue(json.contains("\"readOnlyBackup\": true"));
    }

    @Test
    public void experimentalOnlyBackupRemainsShareableAndMarksProfileUnavailable() {
        BmsConfig.ExperimentalDefinition definition = BmsConfig.experimentalDefinitions()[0];
        BmsConfig.ExperimentalSnapshot experimental = new BmsConfig.ExperimentalSnapshot(
                1_700_000_000_000L,
                Arrays.asList(new BmsConfig.ExperimentalValue(definition, 50)));
        String json = BmsConfig.toBackupJson(null, experimental,
                "65.05.101", "P53TEST", "1.0.7");
        assertTrue(json.contains("\"available\": false"));
        assertTrue(json.contains("\"parallelCount\": null"));
        assertTrue(json.contains("\"rawValue\": 50"));
    }

    @Test
    public void experimentalWriteEncodingUsesPhysicalBoundsAndTemperatureOffset() {
        BmsConfig.ExperimentalDefinition temperature =
                BmsConfig.experimentalDefinition(0xE42E);
        assertEquals(50, BmsConfig.rawFromPhysical(temperature, 0));
        assertEquals(0, BmsConfig.rawFromPhysical(temperature, -50));

        BmsConfig.ExperimentalDefinition voltage =
                BmsConfig.experimentalDefinition(0xE4C4);
        assertEquals(4130, BmsConfig.rawFromPhysical(voltage, 4130));
        boolean rejected = false;
        try {
            BmsConfig.rawFromPhysical(voltage, 2499);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        assertTrue(rejected);
    }
}
