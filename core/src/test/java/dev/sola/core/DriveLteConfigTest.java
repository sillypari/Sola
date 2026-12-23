/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:0EB3A6D308 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class DriveLteConfigTest {

    private static final String DEFAULT_JSON = "{\n"
            + "  \"connectivity_service\": {\n"
            + "    \"beaconing_app_event\": false,\n"
            + "    \"CFUN_Exit_Timer\": 600,\n"
            + "    \"Activate_CFUN0_From_Cloud\": false,\n"
            + "    \"JioBands_dBGain\": \"no_action\",\n"
            + "    \"Band3_Action\": \"no_action\",\n"
            + "    \"Drive_Mode_LTE_Disable\": \"TRUE\"\n"
            + "  }\n"
            + "}";

    private static String prefXml(String lteFlagValue) {
        return "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
                + "<map>\n"
                + "    <string name=\"com.olaelectric.connectivityservice.BLE_ADDRESS\">00:11:22:33:44:55</string>\n"
                + (lteFlagValue == null
                        ? ""
                        : "    <string name=\"com.olaelectric.connectivityservice.LTE_FLAG\">"
                                + lteFlagValue + "</string>\n")
                + "</map>";
    }

    private static String inspectPayload(
            String profile,
            String svcVer,
            String dataCfg,
            String vendorCfg,
            String uid,
            String pkg,
            boolean dataExists,
            boolean bakExists,
            String lsattr,
            String srcTag,
            String json,
            String prefXml) {
        return "===UID===\n" + uid + "\n"
                + "===PKG===\n" + pkg + "\n"
                + "===META===\n"
                + "PROFILE=" + profile + "\n"
                + "SVC_VER=" + svcVer + "\n"
                + "DATA_CFG=" + dataCfg + "\n"
                + "VENDOR_CFG=" + vendorCfg + "\n"
                + "===FILES===\n"
                + "DATA_EXISTS=" + (dataExists ? "1" : "0") + "\n"
                + "BAK_EXISTS=" + (bakExists ? "1" : "0") + "\n"
                + "===LSATTR===\n" + lsattr + "\n"
                + "===SRC===\n" + srcTag + "\n" + json + "\n"
                + "===PREF===\n" + prefXml + "\n"
                + "===END===\n";
    }

    @Test
    // SOLA-PROV:0EB3A6D308 | Sola proprietary code; reuse requires written permission (see LICENSE).
    public void parseInspectGen1DefaultState() {
        String raw = inspectPayload(
                "GEN1_GEN2",
                "5.0.1",
                DriveLteConfig.GEN1_DATA_CFG_PATH,
                DriveLteConfig.GEN1_VENDOR_CFG_PATH,
                "0",
                "package:com.olaelectric.connectivityservice",
                true,
                true,
                "--------------e-- /data/ola/config/som_service_config.json",
                "DATA",
                DEFAULT_JSON,
                prefXml("TRUE"));

        DriveLteConfig.InspectState state = DriveLteConfig.parseInspectOutput(raw);
        assertEquals(DriveLteConfig.GenerationProfile.GEN1_GEN2, state.profile);
        assertEquals("5.0.1", state.serviceVersion);
        assertTrue(state.packageInstalled);
        assertTrue(state.dataExists);
        assertTrue(state.backupExists);
        assertFalse(state.immutable);
        assertEquals(DriveLteConfig.GEN1_DATA_CFG_PATH, state.dataConfigPath);
        assertEquals(DriveLteConfig.GEN1_DATA_CFG_PATH, state.configSource);
        assertEquals("TRUE", state.driveModeLteDisable);
        assertTrue(state.keyEditable);
        assertEquals("TRUE", state.sharedPrefLteFlag);
        assertFalse(state.hasBroadcastWarnings());
        assertFalse(state.isFeatureOffVerified());
    }

    @Test
    public void parseInspectGen3VendorFallbackAndImmutablePath() {
        String raw = inspectPayload(
                "GEN3",
                "7.1.4",
                DriveLteConfig.GEN3_DATA_CFG_PATH,
                DriveLteConfig.GEN3_VENDOR_CFG_PATH,
                "0",
                "package:com.olaelectric.connectivityservice",
                false,
                false,
                "----i--------e-- /data/vendor/ola/config/som_service_config.json",
                "VENDOR",
                DEFAULT_JSON.replace("\"TRUE\"", "\"FALSE\""),
                prefXml("FALSE"));

        DriveLteConfig.InspectState state = DriveLteConfig.parseInspectOutput(raw);
        assertEquals(DriveLteConfig.GenerationProfile.GEN3, state.profile);
        assertEquals("7.1.4", state.serviceVersion);
        assertEquals(DriveLteConfig.GEN3_DATA_CFG_PATH, state.dataConfigPath);
        assertEquals(DriveLteConfig.GEN3_VENDOR_CFG_PATH, state.configSource);
        assertFalse(state.dataExists);
        assertTrue(state.immutable);
        assertEquals("FALSE", state.driveModeLteDisable);
        assertEquals("FALSE", state.sharedPrefLteFlag);
    }

    @Test
    public void parseInspectDetectsBroadcastWarningsAndNonEditableKey() {
        String riskyJson = "{\n"
                + "  \"connectivity_service\": {\n"
                + "    \"Activate_CFUN0_From_Cloud\": true,\n"
                + "    \"JioBands_dBGain\": \"apply_gain\",\n"
                + "    \"Band3_Action\": \"enable\"\n"
                + "  }\n"
                + "}";
        String raw = inspectPayload(
                "GEN1_GEN2",
                "4.6.4",
                DriveLteConfig.GEN1_DATA_CFG_PATH,
                DriveLteConfig.GEN1_VENDOR_CFG_PATH,
                "0",
                "package:com.olaelectric.connectivityservice",
                true,
                false,
                "",
                "DATA",
                riskyJson,
                prefXml(null));

        DriveLteConfig.InspectState state = DriveLteConfig.parseInspectOutput(raw);
        assertFalse(state.keyEditable);
        assertEquals("<missing>", state.driveModeLteDisable);
        assertEquals("NOT_SET", state.sharedPrefLteFlag);
        assertEquals(3, state.broadcastWarnings.size());
        assertTrue(state.broadcastWarnings.get(0).contains("Band3_Action"));
        assertTrue(state.broadcastWarnings.get(1).contains("JioBands_dBGain"));
        assertTrue(state.broadcastWarnings.get(2).contains("Activate_CFUN0_From_Cloud"));
    }

    @Test
    public void parseInspectIgnoresNonAttrErrorStringsInLsattr() {
        assertFalse(DriveLteConfig.isImmutableAttrOutput(
                "lsattr: Permission denied on /data/ola/config/som_service_config.json",
                DriveLteConfig.GEN1_DATA_CFG_PATH));
        assertFalse(DriveLteConfig.isImmutableAttrOutput(
                "--------------e-- /data/ola/config/som_service_config.json",
                DriveLteConfig.GEN1_DATA_CFG_PATH));
        assertTrue(DriveLteConfig.isImmutableAttrOutput(
                "----i-------- /data/vendor/ola/config/som_service_config.json",
                DriveLteConfig.GEN3_DATA_CFG_PATH));
    }

    @Test(expected = IllegalStateException.class)
    public void parseInspectRejectsNonRootUid() {
        String raw = inspectPayload(
                "GEN1_GEN2",
                "5.0.1",
                DriveLteConfig.GEN1_DATA_CFG_PATH,
                DriveLteConfig.GEN1_VENDOR_CFG_PATH,
                "2000",
                "package:com.olaelectric.connectivityservice",
                true,
                false,
                "",
                "DATA",
                DEFAULT_JSON,
                prefXml("TRUE"));
        DriveLteConfig.parseInspectOutput(raw);
    }

    @Test(expected = IllegalStateException.class)
    public void parseInspectRejectsMissingConnectivityPackage() {
        String raw = inspectPayload(
                "GEN3",
                "7.1.4",
                DriveLteConfig.GEN3_DATA_CFG_PATH,
                DriveLteConfig.GEN3_VENDOR_CFG_PATH,
                "0",
                "",
                false,
                false,
                "",
                "VENDOR",
                DEFAULT_JSON,
                "MISSING_PREF");
        DriveLteConfig.parseInspectOutput(raw);
    }

    @Test
    public void parseApplyVerifiesGen3ReadBackJsonAndSharedPrefs() {
        String appliedJson = DEFAULT_JSON.replace("\"TRUE\"", "\"FEATURE_OFF\"");
        String okRaw = "===BCAST===\n"
                + "Broadcasting: Intent { act=com.olaelectric.configUpdated pkg=com.olaelectric.connectivityservice }\n"
                + "Broadcast completed: result=0\n"
                + "BCAST_RC=0\n"
                + "===VERIFY_PATH===\n"
                + DriveLteConfig.GEN3_DATA_CFG_PATH + "\n"
                + "===VERIFY_JSON===\n"
                + appliedJson + "\n"
                + "===VERIFY_PREF===\n"
                + prefXml("FEATURE_OFF") + "\n"
                + "===END===\n";

        DriveLteConfig.ApplyResult ok = DriveLteConfig.parseApplyOutput(
                okRaw, DriveLteConfig.VALUE_FEATURE_OFF, DriveLteConfig.GenerationProfile.GEN3);
        assertTrue(ok.verified);
        assertEquals(DriveLteConfig.GEN3_DATA_CFG_PATH, ok.dataConfigPath);
        assertEquals("FEATURE_OFF", ok.jsonValue);
        assertEquals("FEATURE_OFF", ok.sharedPrefValue);
        assertTrue(ok.broadcastOutput.contains("Broadcasting:"));

        String stalePrefRaw = okRaw.replace(
                "<string name=\"com.olaelectric.connectivityservice.LTE_FLAG\">FEATURE_OFF</string>",
                "<string name=\"com.olaelectric.connectivityservice.LTE_FLAG\">TRUE</string>");
        DriveLteConfig.ApplyResult mismatch = DriveLteConfig.parseApplyOutput(
                stalePrefRaw, DriveLteConfig.VALUE_FEATURE_OFF, DriveLteConfig.GenerationProfile.GEN3);
        assertFalse(mismatch.verified);
        assertEquals("FEATURE_OFF", mismatch.jsonValue);
        assertEquals("TRUE", mismatch.sharedPrefValue);
        assertTrue(mismatch.errorMessage.contains("Verification mismatch"));
    }

    @Test
    public void parseApplySurfacesImmutableAndAmbiguousKeyErrors() {
        DriveLteConfig.ApplyResult imm = DriveLteConfig.parseApplyOutput(
                "ERR_STEP=immutable_config\n",
                DriveLteConfig.VALUE_FEATURE_OFF,
                DriveLteConfig.GenerationProfile.GEN3);
        assertFalse(imm.verified);
        assertTrue(imm.errorMessage.contains(DriveLteConfig.GEN3_DATA_CFG_PATH));
        assertTrue(imm.errorMessage.contains("immutable (+i)"));

        DriveLteConfig.ApplyResult dup = DriveLteConfig.parseApplyOutput(
                "ERR_STEP=missing_or_ambiguous_key (2)\n",
                DriveLteConfig.VALUE_FEATURE_OFF,
                DriveLteConfig.GenerationProfile.GEN1_GEN2);
        assertFalse(dup.verified);
        assertTrue(dup.errorMessage.contains("absent or duplicated"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void applyScriptRejectsArbitraryValues() {
        DriveLteConfig.applyScript("TRUE; reboot", DriveLteConfig.GenerationProfile.GEN1_GEN2);
    }

    @Test
    public void applyScriptTargetsCorrectPathPerGeneration() {
        String gen1 = DriveLteConfig.applyScript(
                DriveLteConfig.VALUE_FEATURE_OFF, DriveLteConfig.GenerationProfile.GEN1_GEN2);
        assertTrue(gen1.contains(DriveLteConfig.GEN1_DATA_CFG_PATH));
        assertFalse(gen1.contains(DriveLteConfig.GEN3_DATA_CFG_PATH));
        assertTrue(gen1.contains("toybox sed -i"));
        assertTrue(gen1.contains("KEY_COUNT=${KEY_COUNT:-0}"));
        assertFalse(gen1.contains("grep -c '\"Drive_Mode_LTE_Disable\"' \"$DATA_CFG\" 2>/dev/null || echo 0"));
        assertTrue(gen1.contains("ERR_STEP=sed_no_match"));
        assertTrue(gen1.contains("restorecon \"$DATA_CFG\""));
        assertTrue(gen1.contains("sync"));
        assertTrue(gen1.contains("stat -c '%a'"));
        assertTrue(gen1.contains("chmod \"$ORIG_MODE\""));
        assertTrue(gen1.contains("*i*) echo 'ERR_STEP=immutable_config'"));
        assertFalse(gen1.contains("chattr +i"));
        assertFalse(gen1.contains("chattr -i"));

        String gen3 = DriveLteConfig.applyScript(
                DriveLteConfig.VALUE_FALSE, DriveLteConfig.GenerationProfile.GEN3);
        assertTrue(gen3.contains(DriveLteConfig.GEN3_DATA_CFG_PATH));
        assertTrue(gen3.contains(DriveLteConfig.GEN3_VENDOR_CFG_PATH));
        assertTrue(gen3.contains("\"FALSE\""));
        assertFalse(gen3.contains("chattr +i"));

        String inspect = DriveLteConfig.inspectScript();
        assertTrue(inspect.contains("if [ \"$PROFILE\" != 'GEN3' ] && [ ! -f " + DriveLteConfig.GEN1_DATA_CFG_PATH + " ]; then"));
        assertFalse(inspect.contains("-d /data/vendor/ola/config"));
        assertTrue(inspect.contains("READ_ERROR"));
        assertTrue(inspect.contains("PREF_READ_ERROR:"));
        assertFalse(inspect.contains("$(cat "));
        assertFalse(inspect.contains("printf '%s\\n' \"$CAT_OUT\""));
        assertFalse(gen1.contains("$(cat "));
        assertFalse(gen1.contains("printf '%s\\n' \"$VERIFY_JSON_OUT\""));
    }

    @Test(expected = IllegalStateException.class)
    public void parseInspectReportsEmptyConfigPayloadClearly() {
        String raw = inspectPayload(
                "GEN1_GEN2",
                "5.0.1",
                DriveLteConfig.GEN1_DATA_CFG_PATH,
                DriveLteConfig.GEN1_VENDOR_CFG_PATH,
                "0",
                "package:com.olaelectric.connectivityservice",
                true,
                false,
                "",
                "DATA",
                "",
                prefXml("TRUE"));
        try {
            DriveLteConfig.parseInspectOutput(raw);
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("Empty config payload"));
            throw e;
        }
    }

    @Test(expected = IllegalStateException.class)
    public void parseInspectSurfacesCatReadErrorsCleanly() {
        String raw = inspectPayload(
                "GEN1_GEN2",
                "5.0.1",
                DriveLteConfig.GEN1_DATA_CFG_PATH,
                DriveLteConfig.GEN1_VENDOR_CFG_PATH,
                "0",
                "package:com.olaelectric.connectivityservice",
                true,
                false,
                "",
                "READ_ERROR",
                DriveLteConfig.GEN1_DATA_CFG_PATH + "\ncat: Permission denied",
                "MISSING_PREF");
        try {
            DriveLteConfig.parseInspectOutput(raw);
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("Failed to read " + DriveLteConfig.GEN1_DATA_CFG_PATH));
            assertTrue(e.getMessage().contains("Permission denied"));
            throw e;
        }
    }

    @Test
    public void parseApplySurfacesSedNoMatchAndHalfAppliedBroadcastErrors() {
        DriveLteConfig.ApplyResult noMatch = DriveLteConfig.parseApplyOutput(
                "ERR_STEP=sed_no_match\n",
                DriveLteConfig.VALUE_FEATURE_OFF,
                DriveLteConfig.GenerationProfile.GEN1_GEN2);
        assertFalse(noMatch.verified);
        assertTrue(noMatch.errorMessage.contains("could not be replaced cleanly"));

        String halfApplied = "===BCAST===\n"
                + "Error running broadcast\n"
                + "BCAST_RC=1\n"
                + "===VERIFY_PATH===\n"
                + DriveLteConfig.GEN1_DATA_CFG_PATH + "\n"
                + "===VERIFY_JSON===\n"
                + DEFAULT_JSON.replace("\"TRUE\"", "\"FEATURE_OFF\"") + "\n"
                + "===VERIFY_PREF===\n"
                + prefXml("TRUE") + "\n"
                + "===END===\n";
        DriveLteConfig.ApplyResult bcastFail = DriveLteConfig.parseApplyOutput(
                halfApplied, DriveLteConfig.VALUE_FEATURE_OFF, DriveLteConfig.GenerationProfile.GEN1_GEN2);
        assertFalse(bcastFail.verified);
        assertEquals("FEATURE_OFF", bcastFail.jsonValue);
        assertEquals("TRUE", bcastFail.sharedPrefValue);
        assertTrue(bcastFail.errorMessage.contains("already updated to \"FEATURE_OFF\""));
        assertTrue(bcastFail.errorMessage.contains("SharedPreferences"));
    }
}
