/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:BA3F5B5496 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Script builders and response parsers for disabling MoveOS's Drive-mode cellular
 * shutdown ({@code Drive_Mode_LTE_Disable}) on {@code com.olaelectric.connectivityservice}.
 *
 * <p>Aware of generation-specific config paths matching OpenDash's {@code StockProfile}:
 * <ul>
 *   <li><b>Gen 1 / Gen 2 (service &lt; 7):</b> {@code /data/ola/config/som_service_config.json}
 *       with factory fallback {@code /vendor/etc/config/som_service_config.json}.</li>
 *   <li><b>Gen 3 (service 7.x):</b> {@code /data/vendor/ola/config/som_service_config.json}
 *       with factory fallback {@code /vendor/etc/ola/config/som_service_config.json}
 *       (falling back to {@code /vendor/etc/config/som_service_config.json} if absent).</li>
 * </ul>
 *
 * <p>Setting {@code Drive_Mode_LTE_Disable} to {@code "FEATURE_OFF"} prevents MoveOS's
 * {@code VehicleParserManager} from flipping {@code "FALSE"} back to {@code "TRUE"}
 * on {@code CommandFromVehicle.DCDC_LOW_THRESH_REACHED} while still triggering
 * {@code setSimModule(true)} when {@code com.olaelectric.configUpdated} is broadcast.
 */
public final class DriveLteConfig {

    public static final String GEN1_DATA_CFG_PATH = "/data/ola/config/som_service_config.json";
    public static final String GEN1_VENDOR_CFG_PATH = "/vendor/etc/config/som_service_config.json";
    public static final String GEN3_DATA_CFG_PATH = "/data/vendor/ola/config/som_service_config.json";
    public static final String GEN3_VENDOR_CFG_PATH = "/vendor/etc/ola/config/som_service_config.json";

    public static final String SHARED_PREF_PATH =
            "/data/data/com.olaelectric.connectivityservice/shared_prefs/"
                    + "com.olaelectric.connectivityservice.xml";

    public static final String CONNECTIVITY_PKG = "com.olaelectric.connectivityservice";
    public static final String BROADCAST_ACTION = "com.olaelectric.configUpdated";
    // SOLA-PROV:BA3F5B5496 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    public static final String KEY_DRIVE_LTE = "Drive_Mode_LTE_Disable";
    public static final String KEY_PREF_LTE = "com.olaelectric.connectivityservice.LTE_FLAG";

    public static final String VALUE_FEATURE_OFF = "FEATURE_OFF";
    public static final String VALUE_FALSE = "FALSE";

    private static final String SCRIPT_CHECK = "/data/local/tmp/sola-drive-lte-check.sh";
    private static final String SCRIPT_APPLY = "/data/local/tmp/sola-drive-lte-apply.sh";

    private static final Pattern STRING_TAG_PATTERN = Pattern.compile(
            "<string\\b([^>]*)>([\\s\\S]*?)</string>");
    private static final Pattern NAME_ATTR_PATTERN = Pattern.compile(
            "\\bname\\s*=\\s*(['\"])(.*?)\\1");
    private static final Pattern LSATTR_MODE_PATTERN = Pattern.compile(
            "^([-aAcCdDeijsStTu]{6,})\\s+(.+)$");
    private static final Pattern LTE_KEY_PATTERN = Pattern.compile(
            "\"Drive_Mode_LTE_Disable\"\\s*:\\s*\"[^\"]*\"");

    public enum GenerationProfile {
        GEN1_GEN2(GEN1_DATA_CFG_PATH, GEN1_VENDOR_CFG_PATH),
        GEN3(GEN3_DATA_CFG_PATH, GEN3_VENDOR_CFG_PATH);

        public final String dataPath;
        public final String defaultVendorPath;

        GenerationProfile(String dataPath, String defaultVendorPath) {
            this.dataPath = dataPath;
            this.defaultVendorPath = defaultVendorPath;
        }
    }

    private DriveLteConfig() {
    }

    public static final class InspectState {
        public final GenerationProfile profile;
        public final String serviceVersion;
        public final String uid;
        public final boolean packageInstalled;
        public final boolean dataExists;
        public final boolean backupExists;
        public final boolean immutable;
        public final String dataConfigPath;
        public final String vendorConfigPath;
        public final String configSource;
        public final String driveModeLteDisable;
        public final boolean keyEditable;
        public final String sharedPrefLteFlag;
        public final String band3Action;
        public final String jioGain;
        public final String activateCfunCloud;
        public final List<String> broadcastWarnings;

        public InspectState(
                GenerationProfile profile,
                String serviceVersion,
                String uid,
                boolean packageInstalled,
                boolean dataExists,
                boolean backupExists,
                boolean immutable,
                String dataConfigPath,
                String vendorConfigPath,
                String configSource,
                String driveModeLteDisable,
                boolean keyEditable,
                String sharedPrefLteFlag,
                String band3Action,
                String jioGain,
                String activateCfunCloud,
                List<String> broadcastWarnings) {
            this.profile = profile;
            this.serviceVersion = serviceVersion;
            this.uid = uid;
            this.packageInstalled = packageInstalled;
            this.dataExists = dataExists;
            this.backupExists = backupExists;
            this.immutable = immutable;
            this.dataConfigPath = dataConfigPath;
            this.vendorConfigPath = vendorConfigPath;
            this.configSource = configSource;
            this.driveModeLteDisable = driveModeLteDisable;
            this.keyEditable = keyEditable;
            this.sharedPrefLteFlag = sharedPrefLteFlag;
            this.band3Action = band3Action;
            this.jioGain = jioGain;
            this.activateCfunCloud = activateCfunCloud;
            this.broadcastWarnings = Collections.unmodifiableList(new ArrayList<>(broadcastWarnings));
        }

        public boolean hasBroadcastWarnings() {
            return !broadcastWarnings.isEmpty();
        }

        public boolean isFeatureOffVerified() {
            return VALUE_FEATURE_OFF.equals(driveModeLteDisable)
                    && VALUE_FEATURE_OFF.equals(sharedPrefLteFlag);
        }
    }

    public static final class ApplyResult {
        public final boolean verified;
        public final String targetValue;
        public final String dataConfigPath;
        public final String jsonValue;
        public final String sharedPrefValue;
        public final String broadcastOutput;
        public final String errorMessage;

        private ApplyResult(
                boolean verified,
                String targetValue,
                String dataConfigPath,
                String jsonValue,
                String sharedPrefValue,
                String broadcastOutput,
                String errorMessage) {
            this.verified = verified;
            this.targetValue = targetValue;
            this.dataConfigPath = dataConfigPath;
            this.jsonValue = jsonValue;
            this.sharedPrefValue = sharedPrefValue;
            this.broadcastOutput = broadcastOutput;
            this.errorMessage = errorMessage;
        }

        public static ApplyResult verified(
                String targetValue,
                String dataConfigPath,
                String jsonValue,
                String sharedPrefValue,
                String broadcastOutput) {
            return new ApplyResult(
                    true, targetValue, dataConfigPath, jsonValue, sharedPrefValue, broadcastOutput, "");
        }

        public static ApplyResult failed(
                String targetValue,
                String dataConfigPath,
                String jsonValue,
                String sharedPrefValue,
                String broadcastOutput,
                String errorMessage) {
            return new ApplyResult(
                    false, targetValue, dataConfigPath, jsonValue, sharedPrefValue, broadcastOutput, errorMessage);
        }
    }

    /**
     * Read-only shell script detecting the scooter's generation config path
     * ({@code /data/ola/config} vs Gen 3 {@code /data/vendor/ola/config}), root status,
     * connectivity service package presence, immutability attribute, config JSON, and
     * SharedPreferences XML.
     */
    public static String inspectScript() {
        return "#!/system/bin/sh\n"
                + "ERR_TMP=/data/local/tmp/sola-drive-lte-check.err\n"
                + "trap 'rm -f " + SCRIPT_CHECK + " \"$ERR_TMP\"' EXIT\n"
                + "echo '===UID==='\n"
                + "id -u 2>&1\n"
                + "echo '===PKG==='\n"
                + "pm list packages " + CONNECTIVITY_PKG + " 2>&1\n"
                + detectPathsSnippet(null)
                + "echo '===META==='\n"
                + "echo \"PROFILE=$PROFILE\"\n"
                + "echo \"SVC_VER=$SVC_VER\"\n"
                + "echo \"DATA_CFG=$DATA_CFG\"\n"
                + "echo \"VENDOR_CFG=$VENDOR_CFG\"\n"
                + "echo '===FILES==='\n"
                + "if [ -f \"$DATA_CFG\" ]; then echo 'DATA_EXISTS=1'; else echo 'DATA_EXISTS=0'; fi\n"
                + "if [ -f \"${DATA_CFG}.bak\" ]; then echo 'BAK_EXISTS=1'; else echo 'BAK_EXISTS=0'; fi\n"
                + "echo '===LSATTR==='\n"
                + "if [ -f \"$DATA_CFG\" ]; then\n"
                + "  if command -v toybox >/dev/null 2>&1; then\n"
                + "    toybox lsattr \"$DATA_CFG\" 2>&1\n"
                + "  elif command -v lsattr >/dev/null 2>&1; then\n"
                + "    lsattr \"$DATA_CFG\" 2>&1\n"
                + "  fi\n"
                + "fi\n"
                + "echo '===SRC==='\n"
                + "if [ -f \"$DATA_CFG\" ]; then\n"
                + "  if cat \"$DATA_CFG\" >/dev/null 2>\"$ERR_TMP\"; then\n"
                + "    echo 'DATA'\n"
                + "    cat \"$DATA_CFG\"\n"
                + "    echo ''\n"
                + "  else\n"
                + "    echo 'READ_ERROR'\n"
                + "    echo \"$DATA_CFG\"\n"
                + "    cat \"$ERR_TMP\"\n"
                + "  fi\n"
                + "elif [ -f \"$VENDOR_CFG\" ]; then\n"
                + "  if cat \"$VENDOR_CFG\" >/dev/null 2>\"$ERR_TMP\"; then\n"
                + "    echo 'VENDOR'\n"
                + "    cat \"$VENDOR_CFG\"\n"
                + "    echo ''\n"
                + "  else\n"
                + "    echo 'READ_ERROR'\n"
                + "    echo \"$VENDOR_CFG\"\n"
                + "    cat \"$ERR_TMP\"\n"
                + "  fi\n"
                + "else\n"
                + "  echo 'MISSING'\n"
                + "fi\n"
                + "echo '===PREF==='\n"
                + "if [ -f " + SHARED_PREF_PATH + " ]; then\n"
                + "  if cat " + SHARED_PREF_PATH + " >/dev/null 2>\"$ERR_TMP\"; then\n"
                + "    cat " + SHARED_PREF_PATH + "\n"
                + "    echo ''\n"
                + "  else\n"
                + "    printf 'PREF_READ_ERROR:'\n"
                + "    cat \"$ERR_TMP\"\n"
                + "  fi\n"
                + "else\n"
                + "  echo 'MISSING_PREF'\n"
                + "fi\n"
                + "echo '===END==='\n";
    }

    /**
     * Builds the root script that updates {@code Drive_Mode_LTE_Disable} to either
     * {@code "FEATURE_OFF"} or {@code "FALSE"} for the resolved scooter generation profile,
     * sends {@code com.olaelectric.configUpdated}, and reads back both JSON and
     * SharedPreferences for verification.
     */
    public static String applyScript(String targetValue, GenerationProfile profile) {
        if (!VALUE_FEATURE_OFF.equals(targetValue) && !VALUE_FALSE.equals(targetValue)) {
            throw new IllegalArgumentException(
                    "targetValue must be FEATURE_OFF or FALSE, got: " + targetValue);
        }
        if (profile == null) {
            throw new IllegalArgumentException("GenerationProfile must not be null");
        }
        return "#!/system/bin/sh\n"
                + "TMP_CFG=''\n"
                + "ERR_TMP=/data/local/tmp/sola-drive-lte-apply.err\n"
                + "trap 'rm -f " + SCRIPT_APPLY + " \"$TMP_CFG\" \"$ERR_TMP\"' EXIT\n"
                + "if [ \"$(id -u 2>/dev/null)\" != '0' ]; then\n"
                + "  echo 'ERR_STEP=not_root'\n"
                + "  exit 0\n"
                + "fi\n"
                + "if ! pm list packages " + CONNECTIVITY_PKG + " 2>/dev/null | grep -q '" + CONNECTIVITY_PKG + "'; then\n"
                + "  echo 'ERR_STEP=missing_connectivity_package'\n"
                + "  exit 0\n"
                + "fi\n"
                + detectPathsSnippet(profile)
                + "DATA_DIR=$(dirname \"$DATA_CFG\")\n"
                + "TMP_CFG=\"${DATA_CFG}.sola-tmp\"\n"
                + "if [ ! -f \"$DATA_CFG\" ]; then\n"
                + "  if [ ! -f \"$VENDOR_CFG\" ]; then\n"
                + "    echo \"ERR_STEP=missing_vendor_json ($VENDOR_CFG)\"\n"
                + "    exit 0\n"
                + "  fi\n"
                + "  mkdir -p \"$DATA_DIR\" 2>&1 || { echo 'ERR_STEP=mkdir_failed'; exit 0; }\n"
                + "  cp \"$VENDOR_CFG\" \"$DATA_CFG\" 2>&1 || { echo 'ERR_STEP=copy_vendor_failed'; exit 0; }\n"
                + "fi\n"
                + "ATTR_OUT=''\n"
                + "if command -v toybox >/dev/null 2>&1; then\n"
                + "  ATTR_OUT=$(toybox lsattr \"$DATA_CFG\" 2>/dev/null)\n"
                + "elif command -v lsattr >/dev/null 2>&1; then\n"
                + "  ATTR_OUT=$(lsattr \"$DATA_CFG\" 2>/dev/null)\n"
                + "fi\n"
                + "case \"$ATTR_OUT\" in\n"
                + "  *\"$DATA_CFG\"*)\n"
                + "    ATTR_FLAGS=${ATTR_OUT%% *}\n"
                + "    case \"$ATTR_FLAGS\" in\n"
                + "      *[!aAcCdDeijsStTu-]*|'') ;;\n"
                + "      *)\n"
                + "        if [ \"${#ATTR_FLAGS}\" -ge 6 ]; then\n"
                + "          case \"$ATTR_FLAGS\" in\n"
                + "            *i*) echo 'ERR_STEP=immutable_config'; exit 0 ;;\n"
                + "          esac\n"
                + "        fi\n"
                + "        ;;\n"
                + "    esac\n"
                + "    ;;\n"
                + "esac\n"
                + "ORIG_MODE=''\n"
                + "ORIG_OWNER=''\n"
                + "if command -v toybox >/dev/null 2>&1; then\n"
                + "  ORIG_MODE=$(toybox stat -c '%a' \"$DATA_CFG\" 2>/dev/null || true)\n"
                + "  ORIG_OWNER=$(toybox stat -c '%u:%g' \"$DATA_CFG\" 2>/dev/null || true)\n"
                + "elif command -v stat >/dev/null 2>&1; then\n"
                + "  ORIG_MODE=$(stat -c '%a' \"$DATA_CFG\" 2>/dev/null || true)\n"
                + "  ORIG_OWNER=$(stat -c '%u:%g' \"$DATA_CFG\" 2>/dev/null || true)\n"
                + "fi\n"
                + "case \"$ORIG_MODE\" in\n"
                + "  [0-7][0-7][0-7]|[0-7][0-7][0-7][0-7]) ;;\n"
                + "  *) ORIG_MODE='644' ;;\n"
                + "esac\n"
                + "if [ ! -f \"${DATA_CFG}.bak\" ]; then\n"
                + "  cp -p \"$DATA_CFG\" \"${DATA_CFG}.bak\" 2>&1 || cp \"$DATA_CFG\" \"${DATA_CFG}.bak\" 2>&1 || { echo 'ERR_STEP=backup_failed'; exit 0; }\n"
                + "fi\n"
                + "KEY_COUNT=$(grep -c '\"Drive_Mode_LTE_Disable\"' \"$DATA_CFG\" 2>/dev/null)\n"
                + "KEY_COUNT=${KEY_COUNT:-0}\n"
                + "if [ \"$KEY_COUNT\" != '1' ]; then\n"
                + "  echo \"ERR_STEP=missing_or_ambiguous_key ($KEY_COUNT)\"\n"
                + "  exit 0\n"
                + "fi\n"
                + "cp \"$DATA_CFG\" \"$TMP_CFG\" 2>&1 || { echo 'ERR_STEP=stage_copy_failed'; exit 0; }\n"
                + "if command -v toybox >/dev/null 2>&1; then\n"
                + "  toybox sed -i 's/\\(\"Drive_Mode_LTE_Disable\"[[:space:]]*:[[:space:]]*\\)\"[^\"]*\"/\\1\""
                + targetValue + "\"/g' \"$TMP_CFG\" 2>&1 || { echo 'ERR_STEP=sed_replace_failed'; exit 0; }\n"
                + "else\n"
                + "  sed -i 's/\\(\"Drive_Mode_LTE_Disable\"[[:space:]]*:[[:space:]]*\\)\"[^\"]*\"/\\1\""
                + targetValue + "\"/g' \"$TMP_CFG\" 2>&1 || { echo 'ERR_STEP=sed_replace_failed'; exit 0; }\n"
                + "fi\n"
                + "if ! grep -Eq '\"Drive_Mode_LTE_Disable\"[[:space:]]*:[[:space:]]*\"" + targetValue + "\"' \"$TMP_CFG\"; then\n"
                + "  echo 'ERR_STEP=sed_no_match'\n"
                + "  exit 0\n"
                + "fi\n"
                + "chmod \"$ORIG_MODE\" \"$TMP_CFG\" 2>&1 || chmod 644 \"$TMP_CFG\" 2>&1 || { echo 'ERR_STEP=chmod_failed'; exit 0; }\n"
                + "case \"$ORIG_OWNER\" in\n"
                + "  [0-9]*:[0-9]*) chown \"$ORIG_OWNER\" \"$TMP_CFG\" 2>/dev/null || true ;;\n"
                + "esac\n"
                + "mv \"$TMP_CFG\" \"$DATA_CFG\" 2>&1 || { echo 'ERR_STEP=atomic_swap_failed'; exit 0; }\n"
                + "TMP_CFG=''\n"
                + "restorecon \"$DATA_CFG\" 2>/dev/null || true\n"
                + "sync 2>/dev/null || true\n"
                + "if ! pidof " + CONNECTIVITY_PKG + " >/dev/null 2>&1; then\n"
                + "  am startservice -n " + CONNECTIVITY_PKG + "/.SystemSettings >/dev/null 2>&1\n"
                + "  sleep 1\n"
                + "fi\n"
                + "echo '===BCAST==='\n"
                + "am broadcast -a " + BROADCAST_ACTION + " -p " + CONNECTIVITY_PKG + " 2>&1\n"
                + "echo \"BCAST_RC=$?\"\n"
                + "sleep 2\n"
                + "echo '===VERIFY_PATH==='\n"
                + "echo \"$DATA_CFG\"\n"
                + "echo '===VERIFY_JSON==='\n"
                + "if cat \"$DATA_CFG\" >/dev/null 2>\"$ERR_TMP\"; then\n"
                + "  cat \"$DATA_CFG\"\n"
                + "  echo ''\n"
                + "else\n"
                + "  printf 'JSON_READ_ERROR:'\n"
                + "  cat \"$ERR_TMP\"\n"
                + "fi\n"
                + "echo '===VERIFY_PREF==='\n"
                + "if [ -f " + SHARED_PREF_PATH + " ]; then\n"
                + "  if cat " + SHARED_PREF_PATH + " >/dev/null 2>\"$ERR_TMP\"; then\n"
                + "    cat " + SHARED_PREF_PATH + "\n"
                + "    echo ''\n"
                + "  else\n"
                + "    printf 'PREF_READ_ERROR:'\n"
                + "    cat \"$ERR_TMP\"\n"
                + "  fi\n"
                + "else\n"
                + "  echo 'MISSING_PREF'\n"
                + "fi\n"
                + "echo '===END==='\n";
    }

    private static String detectPathsSnippet(GenerationProfile forcedProfile) {
        if (forcedProfile == GenerationProfile.GEN1_GEN2) {
            return "PROFILE=GEN1_GEN2\n"
                    + "DATA_CFG=" + GEN1_DATA_CFG_PATH + "\n"
                    + "VENDOR_CFG=" + GEN1_VENDOR_CFG_PATH + "\n";
        }
        if (forcedProfile == GenerationProfile.GEN3) {
            return "PROFILE=GEN3\n"
                    + "DATA_CFG=" + GEN3_DATA_CFG_PATH + "\n"
                    + "if [ -f " + GEN3_VENDOR_CFG_PATH + " ]; then\n"
                    + "  VENDOR_CFG=" + GEN3_VENDOR_CFG_PATH + "\n"
                    + "elif [ -f " + GEN1_VENDOR_CFG_PATH + " ]; then\n"
                    + "  VENDOR_CFG=" + GEN1_VENDOR_CFG_PATH + "\n"
                    + "else\n"
                    + "  VENDOR_CFG=" + GEN3_VENDOR_CFG_PATH + "\n"
                    + "fi\n";
        }
        return "SVC_VER=$(dumpsys package " + CONNECTIVITY_PKG + " 2>/dev/null | grep -m1 'versionName=' | sed 's/.*versionName=//' | tr -d '\\r')\n"
                + "SVC_MAJOR=${SVC_VER%%.*}\n"
                + "PROFILE=GEN1_GEN2\n"
                + "case \"$SVC_MAJOR\" in\n"
                + "  [0-9]|[0-9][0-9]|[0-9][0-9][0-9])\n"
                + "    if [ \"$SVC_MAJOR\" -ge 7 ] 2>/dev/null; then PROFILE=GEN3; fi\n"
                + "    ;;\n"
                + "esac\n"
                + "if [ \"$PROFILE\" != 'GEN3' ] && [ ! -f " + GEN1_DATA_CFG_PATH + " ]; then\n"
                + "  if [ -f " + GEN3_DATA_CFG_PATH + " ] || [ -f " + GEN3_VENDOR_CFG_PATH + " ]; then\n"
                + "    PROFILE=GEN3\n"
                + "  fi\n"
                + "fi\n"
                + "if [ \"$PROFILE\" = 'GEN3' ]; then\n"
                + "  DATA_CFG=" + GEN3_DATA_CFG_PATH + "\n"
                + "  if [ -f " + GEN3_VENDOR_CFG_PATH + " ]; then\n"
                + "    VENDOR_CFG=" + GEN3_VENDOR_CFG_PATH + "\n"
                + "  elif [ -f " + GEN1_VENDOR_CFG_PATH + " ]; then\n"
                + "    VENDOR_CFG=" + GEN1_VENDOR_CFG_PATH + "\n"
                + "  else\n"
                + "    VENDOR_CFG=" + GEN3_VENDOR_CFG_PATH + "\n"
                + "  fi\n"
                + "else\n"
                + "  DATA_CFG=" + GEN1_DATA_CFG_PATH + "\n"
                + "  VENDOR_CFG=" + GEN1_VENDOR_CFG_PATH + "\n"
                + "fi\n";
    }

    public static InspectState parseInspectOutput(String output) {
        String uid = nonNull(extractSection(output, "===UID===", "===PKG===")).trim();
        if (!"0".equals(uid)) {
            throw new IllegalStateException(
                    "diagnostics_server did not run as root (uid=" + (uid.isEmpty() ? "<empty>" : uid) + ").");
        }

        String pkgSection = nonNull(extractSection(output, "===PKG===", "===META==="));
        boolean packageInstalled = pkgSection.contains(CONNECTIVITY_PKG);
        if (!packageInstalled) {
            throw new IllegalStateException(
                    CONNECTIVITY_PKG + " is not installed on this scooter variant.");
        }

        String metaSection = nonNull(extractSection(output, "===META===", "===FILES==="));
        String profileRaw = metaValue(metaSection, "PROFILE");
        GenerationProfile profile = "GEN3".equals(profileRaw)
                ? GenerationProfile.GEN3
                : GenerationProfile.GEN1_GEN2;
        String svcVer = metaValue(metaSection, "SVC_VER");
        String dataCfgPath = metaValue(metaSection, "DATA_CFG");
        if (dataCfgPath.isEmpty()) {
            dataCfgPath = profile.dataPath;
        }
        String vendorCfgPath = metaValue(metaSection, "VENDOR_CFG");
        if (vendorCfgPath.isEmpty()) {
            vendorCfgPath = profile.defaultVendorPath;
        }

        String filesSection = nonNull(extractSection(output, "===FILES===", "===LSATTR==="));
        boolean dataExists = filesSection.contains("DATA_EXISTS=1");
        boolean backupExists = filesSection.contains("BAK_EXISTS=1");

        String lsattrSection = nonNull(extractSection(output, "===LSATTR===", "===SRC==="));
        boolean immutable = isImmutableAttrOutput(lsattrSection, dataCfgPath);

        String srcSection = extractSection(output, "===SRC===", "===PREF===");
        if (srcSection == null || srcSection.trim().isEmpty()) {
            throw new IllegalStateException("Empty config response from scooter.");
        }
        int nl = srcSection.indexOf('\n');
        String srcTag = nl >= 0 ? srcSection.substring(0, nl).trim() : srcSection.trim();
        String jsonRaw = nl >= 0 ? srcSection.substring(nl + 1).trim() : "";

        if ("READ_ERROR".equals(srcTag)) {
            int secondNl = jsonRaw.indexOf('\n');
            String errPath = secondNl >= 0 ? jsonRaw.substring(0, secondNl).trim() : dataCfgPath;
            String errDetail = secondNl >= 0 ? jsonRaw.substring(secondNl + 1).trim() : jsonRaw;
            throw new IllegalStateException(
                    "Failed to read " + errPath + (errDetail.isEmpty() ? "" : ": " + errDetail));
        }
        if ("MISSING".equals(srcTag)) {
            throw new IllegalStateException(
                    "Neither " + dataCfgPath + " nor " + vendorCfgPath + " exists on this scooter.");
        }

        String configSource = "DATA".equals(srcTag) ? dataCfgPath : vendorCfgPath;
        if (jsonRaw.startsWith("\uFEFF")) {
            jsonRaw = jsonRaw.substring(1).trim();
        }
        if (jsonRaw.isEmpty()) {
            throw new IllegalStateException("Empty config payload from " + configSource + " (tag=" + srcTag + ").");
        }
        Map<String, Object> root;
        try {
            root = Json.object(jsonRaw);
        } catch (RuntimeException e) {
            String preview = jsonRaw.length() > 80 ? jsonRaw.substring(0, 80) + "..." : jsonRaw;
            throw new IllegalStateException(
                    "Invalid JSON in " + configSource + " (" + e.getMessage() + "): " + preview, e);
        }
        Object connRaw = root.get("connectivity_service");
        if (!(connRaw instanceof Map)) {
            throw new IllegalStateException(
                    "Missing \"connectivity_service\" section in " + configSource + ".");
        }
        Map<String, Object> conn = Json.cast(connRaw);

        Object driveDisableObj = conn.get(KEY_DRIVE_LTE);
        String driveDisable = driveDisableObj instanceof String ? (String) driveDisableObj
                : (conn.containsKey(KEY_DRIVE_LTE) ? String.valueOf(driveDisableObj) : "<missing>");
        boolean keyEditable = driveDisableObj instanceof String && countLteKeys(jsonRaw) == 1;

        String band3Action = conn.containsKey("Band3_Action")
                ? String.valueOf(conn.get("Band3_Action"))
                : "<missing>";
        String jioGain = conn.containsKey("JioBands_dBGain")
                ? String.valueOf(conn.get("JioBands_dBGain"))
                : "<missing>";
        Object cfunObj = conn.containsKey("Activate_CFUN0_From_Cloud")
                ? conn.get("Activate_CFUN0_From_Cloud")
                : null;
        String activateCfunCloud = cfunObj == null ? "<missing>" : String.valueOf(cfunObj);

        List<String> warnings = new ArrayList<>();
        if (!"no_action".equals(band3Action)) {
            warnings.add("Band3_Action = \"" + band3Action
                    + "\" (expected \"no_action\"). Broadcasting configUpdated calls setBand3Toggle(), which triggers a headunit reboot after 2s.");
        }
        if (!"no_action".equals(jioGain)) {
            warnings.add("JioBands_dBGain = \"" + jioGain
                    + "\" (expected \"no_action\"). Broadcasting configUpdated writes RF NV band gains.");
        }
        if (!Boolean.FALSE.equals(cfunObj)) {
            warnings.add("Activate_CFUN0_From_Cloud = " + activateCfunCloud
                    + " (expected false). Broadcasting configUpdated can run AT+CFUN=0 for CFUN_Exit_Timer seconds.");
        }

        String prefSection = extractSection(output, "===PREF===", "===END===");
        String prefValue = parseSharedPrefLteFlag(prefSection);

        return new InspectState(
                profile,
                svcVer,
                uid,
                packageInstalled,
                dataExists,
                backupExists,
                immutable,
                dataCfgPath,
                vendorCfgPath,
                configSource,
                driveDisable,
                keyEditable,
                prefValue,
                band3Action,
                jioGain,
                activateCfunCloud,
                warnings);
    }

    public static ApplyResult parseApplyOutput(
            String output, String targetValue, GenerationProfile profile) {
        String defaultPath = profile != null ? profile.dataPath : GEN1_DATA_CFG_PATH;
        if (output == null || output.trim().isEmpty()) {
            return ApplyResult.failed(targetValue, defaultPath, "", "", "", "Empty response from scooter.");
        }
        if (output.contains("ERR_STEP=not_root")) {
            return ApplyResult.failed(targetValue, defaultPath, "", "", "",
                    "diagnostics_server did not run as root (uid=0 required).");
        }
        if (output.contains("ERR_STEP=missing_connectivity_package")) {
            return ApplyResult.failed(targetValue, defaultPath, "", "", "",
                    CONNECTIVITY_PKG + " is not installed on this scooter variant.");
        }
        if (output.contains("ERR_STEP=immutable_config")) {
            return ApplyResult.failed(targetValue, defaultPath, "", "", "",
                    defaultPath + " is marked immutable (+i), e.g. by OpenDash's firmware block. Disable that lock first or manage the flag inside OpenDash.");
        }
        if (output.contains("ERR_STEP=missing_or_ambiguous_key")) {
            return ApplyResult.failed(targetValue, defaultPath, "", "", "",
                    "Drive_Mode_LTE_Disable was absent or duplicated in som_service_config.json; left untouched for safety.");
        }
        if (output.contains("ERR_STEP=sed_no_match")) {
            return ApplyResult.failed(targetValue, defaultPath, "", "", "",
                    "Drive_Mode_LTE_Disable could not be replaced cleanly (value may not be a JSON string); left original config untouched.");
        }
        if (output.contains("ERR_STEP=")) {
            return ApplyResult.failed(targetValue, defaultPath, "", "", "",
                    "Config update script stopped: " + output.trim());
        }

        String bcastSection = nonNull(extractSection(output, "===BCAST===", "===VERIFY_PATH===")).trim();
        String verifyPath = nonNull(extractSection(output, "===VERIFY_PATH===", "===VERIFY_JSON===")).trim();
        if (verifyPath.isEmpty()) {
            verifyPath = defaultPath;
        }
        String jsonRaw = nonNull(extractSection(output, "===VERIFY_JSON===", "===VERIFY_PREF===")).trim();
        String prefRaw = nonNull(extractSection(output, "===VERIFY_PREF===", "===END===")).trim();

        String readBackJson = "";
        String jsonReadError = null;
        if (jsonRaw.startsWith("JSON_READ_ERROR:")) {
            readBackJson = "<read error>";
            jsonReadError = jsonRaw.substring("JSON_READ_ERROR:".length()).trim();
        } else if (!jsonRaw.isEmpty()) {
            try {
                Map<String, Object> root = Json.object(jsonRaw);
                Object connRaw = root.get("connectivity_service");
                if (!(connRaw instanceof Map)) {
                    readBackJson = "<missing section>";
                    jsonReadError = "Read-back JSON is missing connectivity_service.";
                } else {
                    Map<String, Object> conn = Json.cast(connRaw);
                    if (!conn.containsKey(KEY_DRIVE_LTE)) {
                        readBackJson = "<missing key>";
                        jsonReadError = "Read-back JSON is missing connectivity_service." + KEY_DRIVE_LTE + ".";
                    } else {
                        readBackJson = String.valueOf(conn.get(KEY_DRIVE_LTE));
                    }
                }
            } catch (RuntimeException e) {
                readBackJson = "<parse error>";
                jsonReadError = "Failed to parse read-back JSON: " + e.getMessage();
            }
        }

        String readBackPref = parseSharedPrefLteFlag(prefRaw);
        boolean jsonAlreadyUpdated = targetValue.equals(readBackJson);

        if (!bcastSection.contains("BCAST_RC=0")) {
            StringBuilder err = new StringBuilder();
            err.append("Failed to send ").append(BROADCAST_ACTION).append(" broadcast.");
            if (jsonAlreadyUpdated) {
                err.append(" Note: ").append(verifyPath).append(" was already updated to \"")
                        .append(targetValue).append("\" while SharedPreferences (")
                        .append(KEY_PREF_LTE).append(") was not updated (\"").append(readBackPref).append("\").");
            } else if (jsonReadError != null) {
                err.append(" (Also failed reading back JSON: ").append(jsonReadError).append(')');
            }
            return ApplyResult.failed(
                    targetValue, verifyPath, readBackJson, readBackPref, bcastSection, err.toString());
        }

        if (jsonReadError != null) {
            return ApplyResult.failed(targetValue, verifyPath, readBackJson, readBackPref, bcastSection,
                    jsonRaw.startsWith("JSON_READ_ERROR:")
                            ? "Failed to read back " + verifyPath + ": " + jsonReadError
                            : jsonReadError);
        }

        if (!targetValue.equals(readBackJson) || !targetValue.equals(readBackPref)) {
            String message = jsonAlreadyUpdated
                    ? "Verification mismatch on " + verifyPath + ": JSON was already updated to \""
                            + readBackJson + "\", while SharedPreferences (" + KEY_PREF_LTE
                            + ") was not updated (still \"" + readBackPref + "\", expected \"" + targetValue + "\")."
                    : "Verification mismatch on " + verifyPath + ": JSON=\"" + readBackJson
                            + "\", SharedPrefs=\"" + readBackPref + "\" (expected \"" + targetValue + "\").";
            return ApplyResult.failed(
                    targetValue, verifyPath, readBackJson, readBackPref, bcastSection, message);
        }

        return ApplyResult.verified(
                targetValue, verifyPath, readBackJson, readBackPref, extractBroadcastLine(bcastSection));
    }

    public static String parseSharedPrefLteFlag(String xmlRaw) {
        if (xmlRaw == null || xmlRaw.trim().isEmpty()) {
            return "<empty>";
        }
        String trimmed = xmlRaw.trim();
        if ("MISSING_PREF".equals(trimmed)) {
            return "<missing file>";
        }
        if (trimmed.startsWith("PREF_READ_ERROR:")) {
            String err = trimmed.substring("PREF_READ_ERROR:".length()).trim();
            return err.isEmpty() ? "<read error>" : "<read error: " + err + ">";
        }
        if (!trimmed.contains("<map")) {
            return "<unexpected pref output>";
        }
        Matcher tagMatcher = STRING_TAG_PATTERN.matcher(trimmed);
        while (tagMatcher.find()) {
            String attrs = tagMatcher.group(1);
            Matcher nameMatcher = NAME_ATTR_PATTERN.matcher(attrs);
            if (nameMatcher.find() && KEY_PREF_LTE.equals(nameMatcher.group(2))) {
                return unescapeXml(tagMatcher.group(2).trim());
            }
        }
        return "NOT_SET";
    }

    static int countLteKeys(String jsonRaw) {
        Matcher m = LTE_KEY_PATTERN.matcher(jsonRaw);
        int count = 0;
        while (m.find()) {
            count++;
        }
        return count;
    }

    static boolean isImmutableAttrOutput(String lsattrSection, String expectedPath) {
        if (lsattrSection == null) {
            return false;
        }
        for (String line : lsattrSection.split("\\r?\\n")) {
            Matcher m = LSATTR_MODE_PATTERN.matcher(line.trim());
            if (m.matches() && m.group(2).contains(expectedPath) && m.group(1).indexOf('i') >= 0) {
                return true;
            }
        }
        return false;
    }

    static String extractSection(String text, String startMarker, String endMarker) {
        if (text == null) {
            return null;
        }
        int startIdx = text.indexOf(startMarker);
        if (startIdx < 0) {
            return null;
        }
        int bodyStart = startIdx + startMarker.length();
        if (bodyStart < text.length() && text.charAt(bodyStart) == '\r') {
            bodyStart++;
        }
        if (bodyStart < text.length() && text.charAt(bodyStart) == '\n') {
            bodyStart++;
        }
        int endIdx = text.indexOf(endMarker, bodyStart);
        if (endIdx < 0) {
            return text.substring(bodyStart).trim();
        }
        return text.substring(bodyStart, endIdx).trim();
    }

    private static String metaValue(String metaSection, String key) {
        String prefix = key + "=";
        for (String line : metaSection.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(prefix)) {
                return trimmed.substring(prefix.length()).trim();
            }
        }
        return "";
    }

    private static String extractBroadcastLine(String bcastSection) {
        for (String line : bcastSection.split("\\r?\\n")) {
            String t = line.trim();
            if (!t.isEmpty() && !t.startsWith("BCAST_RC=")) {
                return t;
            }
        }
        return "ok";
    }

    private static String unescapeXml(String s) {
        return s.replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&");
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }
}
