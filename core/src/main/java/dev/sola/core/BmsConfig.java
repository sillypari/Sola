/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:CD3DA234D3 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.TimeZone;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Firmware-aware access to the small, verified subset of writable BMS pack configuration.
 *
 * <p>The profile DID stores a literal parallel-cell count. This class intentionally does not
 * expose the BMS firmware's broad raw current-field bounds as user-safe limits. Applying a
 * profile writes only an allowlisted parallel count, lets the firmware select its matching
 * table, resets the BMS, and verifies the resulting configuration by reading it back.
 */
public final class BmsConfig {
    // SOLA-PROV:CD3DA234D3 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    public static final int DID_PARALLEL_COUNT = 0xE4BA;
    public static final int DID_CURRENT_LIMIT_D0 = 0xE4D0;
    public static final int DID_CURRENT_LIMIT_D1 = 0xE4D1;

    private static final ExperimentalDefinition[] EXPERIMENTAL_DEFINITIONS = {
            new ExperimentalDefinition(0xE417, "Balancing", "Start delta", 2, 0,
                    "mV", 0, 2500),
            new ExperimentalDefinition(0xE427, "Balancing", "Stop delta", 2, 0,
                    "mV", 0, 4500),
            new ExperimentalDefinition(0xE418, "Balancing", "Delta debounce", 1, 0,
                    "s", 0, 250),
            new ExperimentalDefinition(0xE425, "Balancing", "Minimum cell voltage", 2, 0,
                    "mV", 0, 4500),
            new ExperimentalDefinition(0xE424, "Balancing", "Start voltage ceiling", 2, 0,
                    "mV", 0, 4500),
            new ExperimentalDefinition(0xE42E, "Balancing", "Start temperature", 1, -50,
                    "°C", -50, 200),
            new ExperimentalDefinition(0xE430, "Balancing", "Stop temperature", 1, -50,
                    "°C", -50, 200),
            new ExperimentalDefinition(0xE42F, "Balancing", "Temperature debounce", 1, 0,
                    "s", 0, 250),
            new ExperimentalDefinition(0xE4C4, "Charging", "CC-to-CV cell voltage", 2, 0,
                    "mV", 2500, 4500),
            new ExperimentalDefinition(0xE4C5, "Charging", "Charge-end cell voltage", 2, 0,
                    "mV", 2500, 4500),
            new ExperimentalDefinition(0xE4C6, "Charging", "Restart charge below", 1, 0,
                    "%", 0, 100),
            new ExperimentalDefinition(0xE431, "Charging", "Charge-warning derate", 1, 0,
                    "A", 0, 120)
    };

    private static final Pattern VERSION_NUMBER = Pattern.compile("(\\d+)");
    private static final int[] LEGACY_PROFILES = {8, 12, 16};
    private static final int[] EXPANDED_PROFILES = {4, 8, 12, 14, 16, 18, 24};

    private BmsConfig() {
    }

    public static final class Snapshot {
        public final int parallelCount;
        public final int currentLimitD0A;
        public final int currentLimitD1A;

        Snapshot(int parallelCount, int currentLimitD0A, int currentLimitD1A) {
            this.parallelCount = parallelCount;
            this.currentLimitD0A = currentLimitD0A;
            this.currentLimitD1A = currentLimitD1A;
        }
    }

    /** Firmware/ODX-correlated BMS calibration record. Experimental access is read-only. */
    public static final class ExperimentalDefinition {
        // SOLA-PROV:CD3DA234D3 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
        public final int did;
        public final String group;
        public final String label;
        public final int bytes;
        public final int offset;
        public final String unit;
        public final int minimum;
        public final int maximum;

        ExperimentalDefinition(int did, String group, String label, int bytes,
                               int offset, String unit, int minimum, int maximum) {
            this.did = did;
            this.group = group;
            this.label = label;
            this.bytes = bytes;
            this.offset = offset;
            this.unit = unit;
            this.minimum = minimum;
            this.maximum = maximum;
        }
    }

    public static final class ExperimentalValue {
        public final ExperimentalDefinition definition;
        public final Integer rawValue;

        ExperimentalValue(ExperimentalDefinition definition, Integer rawValue) {
            this.definition = definition;
            this.rawValue = rawValue;
        }

        public boolean available() {
            return rawValue != null;
        }

        public int physicalValue() {
            if (rawValue == null) throw new IllegalStateException("BMS value is unavailable.");
            return rawValue + definition.offset;
        }
    }

    public static final class ExperimentalSnapshot {
        public final long capturedAtMs;
        public final List<ExperimentalValue> values;

        ExperimentalSnapshot(long capturedAtMs, List<ExperimentalValue> values) {
            this.capturedAtMs = capturedAtMs;
            this.values = Collections.unmodifiableList(new ArrayList<>(values));
        }

        public int availableCount() {
            int count = 0;
            for (ExperimentalValue value : values) if (value.available()) count++;
            return count;
        }
    }

    public enum ExperimentalWriteStage {
        SECURITY_ACCESS,
        READ_CURRENT,
        WRITE_VALUE,
        READ_BACK,
        VERIFY_RESULT
    }

    public static final class ExperimentalWriteException extends Exception {
        public final ExperimentalWriteStage stage;
        public final boolean changeMayHaveBeenApplied;

        ExperimentalWriteException(ExperimentalWriteStage stage,
                                   boolean changeMayHaveBeenApplied, Exception cause) {
            super(stage.name().toLowerCase(Locale.ROOT).replace('_', ' ') + ": "
                    + (cause.getMessage() == null ? "operation did not complete"
                    : cause.getMessage()), cause);
            this.stage = stage;
            this.changeMayHaveBeenApplied = changeMayHaveBeenApplied;
        }
    }

    public static final class ExperimentalWriteResult {
        public final ExperimentalDefinition definition;
        public final int beforeRaw;
        public final int afterRaw;

        ExperimentalWriteResult(ExperimentalDefinition definition, int beforeRaw, int afterRaw) {
            this.definition = definition;
            this.beforeRaw = beforeRaw;
            this.afterRaw = afterRaw;
        }
    }

    public static final class ApplyResult {
        public final Snapshot before;
        public final Snapshot afterWrite;
        // SOLA-PROV:CD3DA234D3 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
        public final Snapshot afterReset;

        ApplyResult(Snapshot before, Snapshot afterWrite, Snapshot afterReset) {
            this.before = before;
            this.afterWrite = afterWrite;
            this.afterReset = afterReset;
        }
    }

    public enum ApplyStage {
        READ_CURRENT,
        SECURITY_ACCESS,
        WRITE_PROFILE,
        READ_AFTER_WRITE,
        RESET_CONTROLLER,
        READ_AFTER_RESET,
        VERIFY_RESULT
    }

    /**
     * Identifies where an apply operation stopped and whether a write may already have reached
     * the controller. Callers must not describe the original configuration as unchanged when
     * {@link #changeMayHaveBeenApplied} is true.
     */
    public static final class ApplyException extends Exception {
        public final ApplyStage stage;
        public final boolean changeMayHaveBeenApplied;

        ApplyException(ApplyStage stage, boolean changeMayHaveBeenApplied, Exception cause) {
            super(stageMessage(stage, cause), cause);
            this.stage = stage;
            this.changeMayHaveBeenApplied = changeMayHaveBeenApplied;
        }
    }

    /** Returns the profile counts statically verified for the supplied BMS firmware family. */
    public static int[] allowedProfiles(String firmware) {
        if (isExpandedFirmware(firmware)) return EXPANDED_PROFILES.clone();
        if (isLegacyFirmware(firmware)) return LEGACY_PROFILES.clone();
        return new int[0];
    }

    public static boolean supportsProfile(String firmware, int parallelCount) {
        for (int allowed : allowedProfiles(firmware)) {
            if (allowed == parallelCount) return true;
        }
        return false;
    }

    /** True for the verified legacy build where E4D0/E4D1 are 12P/16P stored limits. */
    public static boolean usesLegacyDualCurrentFields(String firmware) {
        return isLegacyFirmware(firmware);
    }

    /**
     * Exact E4D0 factory-table value verified in 66.13.25 and 66.13.27. A negative return means
     * that SOLA has no exact table value for this firmware/profile combination.
     */
    public static int verifiedFactoryD0A(String firmware, int parallelCount) {
        if (!hasVerifiedCurrentTables(firmware)) return -1;
        switch (parallelCount) {
            case 4: return 290;
            case 12: return 165;
            case 14: return 200;
            case 16: return 220;
            case 18: return 250;
            case 24: return 220;
            default: return -1;
        }
    }

    /** Exact E4D1 factory-table value verified in 66.13.25 and 66.13.27. */
    public static int verifiedFactoryD1A(String firmware, int parallelCount) {
        return hasVerifiedCurrentTables(firmware) && parallelCount != 8
                && supportsProfile(firmware, parallelCount) ? 220 : -1;
    }

    // SOLA-PROV:CD3DA234D3 | Sola proprietary code; reuse requires written permission (see LICENSE).
    public static Snapshot read(UdsClient.FrameSender sender, UdsClient.FrameSource source,
                                Consumer<String> logger) throws Exception {
        wake(sender, logger);
        byte[] session = UdsClient.exchangeAudited(sender, source,
                SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                new byte[]{0x10, 0x03}, 2500, logger);
        if (session.length < 2 || (session[0] & 0xFF) != 0x50 || (session[1] & 0xFF) != 0x03) {
            throw new UdsClient.UdsException("BMS did not enter Extended Diagnostic Session: "
                    + Can.Frame.formatHex(session, session.length));
        }
        try {
            return readInActiveSession(sender, source, logger);
        } finally {
            try {
                UdsClient.exchangeAudited(sender, source,
                        SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                        new byte[]{0x10, 0x01}, 1200, logger);
            } catch (Exception cleanupError) {
                // Read-only cleanup is best effort; the ECU will also leave the session on timeout.
                log(logger, "[BMS] Default-session cleanup was not acknowledged: "
                        + cleanupError.getMessage());
            }
        }
    }

    /**
     * Reads the firmware/ODX-correlated balancing and charging calibrations without unlocking
     * security and without exposing a write path. Unsupported DIDs are retained as unavailable.
     */
    public static ExperimentalSnapshot readExperimental(UdsClient.FrameSender sender,
                                                        UdsClient.FrameSource source,
                                                        Consumer<String> logger) throws Exception {
        wake(sender, logger);
        byte[] session = UdsClient.exchangeAudited(sender, source,
                SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                new byte[]{0x10, 0x03}, 2500, logger);
        if (session.length < 2 || (session[0] & 0xFF) != 0x50 || (session[1] & 0xFF) != 0x03) {
            throw new UdsClient.UdsException("BMS did not enter Extended Diagnostic Session: "
                    + Can.Frame.formatHex(session, session.length));
        }
        try {
            List<ExperimentalValue> values = new ArrayList<>(EXPERIMENTAL_DEFINITIONS.length);
            for (ExperimentalDefinition definition : EXPERIMENTAL_DEFINITIONS) {
                Integer raw = tryReadUnsigned(sender, source, definition, logger);
                values.add(new ExperimentalValue(definition, raw));
            }
            ExperimentalSnapshot snapshot = new ExperimentalSnapshot(
                    System.currentTimeMillis(), values);
            log(logger, String.format(Locale.US,
                    "[BMS] Experimental read complete: %d/%d parameters available.",
                    snapshot.availableCount(), snapshot.values.size()));
            return snapshot;
        } finally {
            try {
                UdsClient.exchangeAudited(sender, source,
                        SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                        new byte[]{0x10, 0x01}, 1200, logger);
            } catch (Exception cleanupError) {
                log(logger, "[BMS] Default-session cleanup was not acknowledged: "
                        + cleanupError.getMessage());
            }
        }
    }

    public static ExperimentalDefinition[] experimentalDefinitions() {
        return EXPERIMENTAL_DEFINITIONS.clone();
    }

    public static ExperimentalDefinition experimentalDefinition(int did) {
        for (ExperimentalDefinition definition : EXPERIMENTAL_DEFINITIONS) {
            if (definition.did == did) return definition;
        }
        return null;
    }

    public static ExperimentalValue experimentalValue(ExperimentalSnapshot snapshot, int did) {
        if (snapshot == null) return null;
        for (ExperimentalValue value : snapshot.values) {
            if (value.definition.did == did) return value;
        }
        return null;
    }

    public static int rawFromPhysical(ExperimentalDefinition definition, int physicalValue) {
        if (definition == null || experimentalDefinition(definition.did) != definition) {
            throw new IllegalArgumentException("Parameter is not in the experimental allowlist.");
        }
        if (physicalValue < definition.minimum || physicalValue > definition.maximum) {
            throw new IllegalArgumentException(definition.label + " must be between "
                    + definition.minimum + " and " + definition.maximum + " "
                    + definition.unit + ".");
        }
        int raw = physicalValue - definition.offset;
        int maximumRaw = definition.bytes == 1 ? 0xFF : 0xFFFF;
        if (raw < 0 || raw > maximumRaw) {
            throw new IllegalArgumentException("Encoded value does not fit the DID payload.");
        }
        return raw;
    }

    /**
     * Writes one explicitly allowlisted experimental DID and verifies immediate readback.
     * No reset is sent: activation and persistence remain firmware-dependent.
     */
    public static ExperimentalWriteResult writeExperimental(
            UdsClient.FrameSender sender, UdsClient.FrameSource source,
            ExperimentalDefinition requestedDefinition, int expectedRaw, int physicalValue,
            Consumer<String> logger, BooleanSupplier mayContinue) throws Exception {
        ExperimentalDefinition definition = requestedDefinition == null
                ? null : experimentalDefinition(requestedDefinition.did);
        if (definition == null || definition != requestedDefinition) {
            throw new IllegalArgumentException("Parameter is not in the experimental allowlist.");
        }
        int requestedRaw = rawFromPhysical(definition, physicalValue);
        boolean sessionAttempted = false;
        try {
            requireExperimentalContinue(mayContinue, ExperimentalWriteStage.SECURITY_ACCESS, false);
            sessionAttempted = true;
            try {
                UdsClient.unlockExtendedSecurityAudited(sender, source, SeedKey.Ecu.BMS, logger);
            } catch (Exception e) {
                throw experimentalFailure(ExperimentalWriteStage.SECURITY_ACCESS, false, e);
            }

            int beforeRaw;
            try {
                beforeRaw = readUnsigned(sender, source, definition, logger);
                if (beforeRaw != expectedRaw) {
                    throw new UdsClient.UdsException(String.format(Locale.US,
                            "BMS DID %04X changed from the reviewed raw value %d to %d. "
                                    + "Read parameters again before writing.",
                            definition.did, expectedRaw, beforeRaw));
                }
            } catch (Exception e) {
                throw experimentalFailure(ExperimentalWriteStage.READ_CURRENT, false, e);
            }

            requireExperimentalContinue(mayContinue, ExperimentalWriteStage.WRITE_VALUE, false);
            byte[] request = new byte[3 + definition.bytes];
            request[0] = 0x2E;
            request[1] = (byte) (definition.did >>> 8);
            request[2] = (byte) definition.did;
            for (int i = 0; i < definition.bytes; i++) {
                request[3 + i] = (byte) (requestedRaw >>> (8 * i));
            }
            try {
                log(logger, String.format(Locale.US,
                        "[BMS] Writing experimental DID %04X: %d -> %d %s.",
                        definition.did, expectedRaw + definition.offset,
                        physicalValue, definition.unit));
                byte[] response = UdsClient.exchangeAudited(sender, source,
                        SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                        request, 4000, logger);
                requireDidResponse(response, 0x6E, definition.did, "experimental write");
            } catch (Exception e) {
                throw experimentalFailure(ExperimentalWriteStage.WRITE_VALUE, true, e);
            }

            requireExperimentalContinue(mayContinue, ExperimentalWriteStage.READ_BACK, true);
            int afterRaw;
            try {
                afterRaw = readUnsigned(sender, source, definition, logger);
            } catch (Exception e) {
                throw experimentalFailure(ExperimentalWriteStage.READ_BACK, true, e);
            }
            if (afterRaw != requestedRaw) {
                throw experimentalFailure(ExperimentalWriteStage.VERIFY_RESULT, true,
                        new UdsClient.UdsException(String.format(Locale.US,
                                "BMS DID %04X read back raw %d, expected %d.",
                                definition.did, afterRaw, requestedRaw)));
            }
            log(logger, String.format(Locale.US,
                    "[BMS] Experimental DID %04X read back at %d %s. No reset was sent.",
                    definition.did, physicalValue, definition.unit));
            return new ExperimentalWriteResult(definition, beforeRaw, afterRaw);
        } finally {
            if (sessionAttempted) {
                try {
                    UdsClient.exchangeAudited(sender, source,
                            SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                            new byte[]{0x10, 0x01}, 1200, logger);
                } catch (Exception cleanupError) {
                    log(logger, "[BMS] Default-session cleanup was not acknowledged: "
                            + cleanupError.getMessage());
                }
            }
        }
    }

    public static ExperimentalSnapshot withExperimentalValue(ExperimentalSnapshot snapshot,
                                                              int did, int rawValue) {
        if (snapshot == null || experimentalDefinition(did) == null) {
            throw new IllegalArgumentException("Experimental snapshot or DID is unavailable.");
        }
        List<ExperimentalValue> values = new ArrayList<>(snapshot.values.size());
        boolean replaced = false;
        for (ExperimentalValue value : snapshot.values) {
            if (value.definition.did == did) {
                values.add(new ExperimentalValue(value.definition, rawValue));
                replaced = true;
            } else {
                values.add(value);
            }
        }
        if (!replaced) throw new IllegalArgumentException("DID is not present in the snapshot.");
        return new ExperimentalSnapshot(System.currentTimeMillis(), values);
    }

    /** Creates a portable read-only backup. It is deliberately not accepted as a restore input. */
    public static String toBackupJson(Snapshot profile, ExperimentalSnapshot experimental,
                                      String firmware, String vin, String appVersion) {
        if (experimental == null) throw new IllegalArgumentException("Experimental read required.");
        StringBuilder out = new StringBuilder(4096);
        out.append("{\n");
        jsonField(out, "schema", "sola-bms-config-backup-1", true, 1);
        jsonField(out, "capturedAtUtc", utc(experimental.capturedAtMs), true, 1);
        jsonField(out, "appVersion", clean(appVersion), true, 1);
        jsonField(out, "vin", clean(vin), true, 1);
        jsonField(out, "bmsFirmware", clean(firmware), true, 1);
        out.append("  \"transport\": {\"requestId\": \"0x78E\", \"responseId\": \"0x7B1\"},\n");
        out.append("  \"readOnlyBackup\": true,\n");
        out.append("  \"profile\": {\n");
        out.append("    \"available\": ").append(profile != null).append(",\n");
        out.append("    \"parallelCount\": ")
                .append(profile == null ? "null" : Integer.toString(profile.parallelCount))
                .append(",\n");
        out.append("    \"e4d0Amps\": ")
                .append(profile == null ? "null" : nullable(profile.currentLimitD0A)).append(",\n");
        out.append("    \"e4d1Amps\": ")
                .append(profile == null ? "null" : nullable(profile.currentLimitD1A)).append("\n");
        out.append("  },\n");
        out.append("  \"parameters\": [\n");
        for (int i = 0; i < experimental.values.size(); i++) {
            ExperimentalValue value = experimental.values.get(i);
            ExperimentalDefinition definition = value.definition;
            out.append("    {\n");
            jsonField(out, "did", String.format(Locale.US, "0x%04X", definition.did), true, 3);
            jsonField(out, "group", definition.group, true, 3);
            jsonField(out, "label", definition.label, true, 3);
            out.append("      \"available\": ").append(value.available()).append(",\n");
            out.append("      \"rawValue\": ")
                    .append(value.rawValue == null
                            ? "null" : Integer.toString(value.rawValue)).append(",\n");
            out.append("      \"decodedValue\": ")
                    .append(value.available() ? Integer.toString(value.physicalValue()) : "null")
                    .append(",\n");
            jsonField(out, "unit", definition.unit, false, 3);
            out.append("    }");
            if (i < experimental.values.size() - 1) out.append(',');
            out.append('\n');
        }
        out.append("  ],\n");
        out.append("  \"notes\": [\n");
        out.append("    \"This file records observed values and is not an automatic restore package.\",\n");
        out.append("    \"This backup is observational; it does not prove that a DID is active or persistent.\"\n");
        out.append("  ]\n");
        out.append("}\n");
        return out.toString();
    }

    private static Snapshot readInActiveSession(UdsClient.FrameSender sender,
                                                UdsClient.FrameSource source,
                                                Consumer<String> logger) throws Exception {
        int parallel = readU16(sender, source, DID_PARALLEL_COUNT, logger);
        int d0 = tryReadU16(sender, source, DID_CURRENT_LIMIT_D0, logger);
        int d1 = tryReadU16(sender, source, DID_CURRENT_LIMIT_D1, logger);
        log(logger, String.format(Locale.US,
                "[BMS] Config readback: %dP, E4D0=%s A, E4D1=%s A",
                parallel, display(d0), display(d1)));
        return new Snapshot(parallel, d0, d1);
    }

    public static ApplyResult applyProfile(UdsClient.FrameSender sender,
                                           UdsClient.FrameSource source,
                                           String firmware, int parallelCount,
                                           Consumer<String> logger) throws Exception {
        return applyProfile(sender, source, firmware, parallelCount, logger, () -> true);
    }

    public static ApplyResult applyProfile(UdsClient.FrameSender sender,
                                           UdsClient.FrameSource source,
                                           String firmware, int parallelCount,
                                           Consumer<String> logger,
                                           BooleanSupplier mayContinue) throws Exception {
        if (!supportsProfile(firmware, parallelCount)) {
            throw new IllegalArgumentException("Profile " + parallelCount
                    + "P is not verified for BMS firmware " + cleanFirmware(firmware) + ".");
        }

        Snapshot before;
        try {
            before = read(sender, source, logger);
        } catch (Exception e) {
            throw applyFailure(ApplyStage.READ_CURRENT, false, e);
        }
        requireContinue(mayContinue, ApplyStage.SECURITY_ACCESS, false);
        try {
            UdsClient.unlockExtendedSecurityAudited(sender, source, SeedKey.Ecu.BMS, logger);
        } catch (Exception e) {
            throw applyFailure(ApplyStage.SECURITY_ACCESS, false, e);
        }

        requireContinue(mayContinue, ApplyStage.WRITE_PROFILE, false);
        try {
            log(logger, "[BMS] Writing verified pack profile " + parallelCount + "P (2E E4 BA)...");
            byte[] write = UdsClient.exchangeAudited(sender, source,
                    SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                    new byte[]{0x2E, (byte) 0xE4, (byte) 0xBA,
                            (byte) (parallelCount & 0xFF), (byte) ((parallelCount >>> 8) & 0xFF)},
                    4000, logger);
            requireDidResponse(write, 0x6E, DID_PARALLEL_COUNT, "profile write");
        } catch (Exception e) {
            // A timeout does not prove the ECU ignored a request already placed on CAN.
            throw applyFailure(ApplyStage.WRITE_PROFILE, true, e);
        }

        Snapshot afterWrite;
        try {
            afterWrite = readInActiveSession(sender, source, logger);
            if (afterWrite.parallelCount != parallelCount) {
                throw new UdsClient.UdsException("BMS profile readback did not match requested "
                        + parallelCount + "P value.");
            }
        } catch (Exception e) {
            throw applyFailure(ApplyStage.READ_AFTER_WRITE, true, e);
        }

        requireContinue(mayContinue, ApplyStage.RESET_CONTROLLER, true);
        try {
            log(logger, "[BMS] Applying profile with ECUReset HardReset (11 01)...");
            byte[] reset = UdsClient.exchangeAudited(sender, source,
                    SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                    new byte[]{0x11, 0x01}, 4000, logger);
            if (reset.length < 2 || (reset[0] & 0xFF) != 0x51 || (reset[1] & 0xFF) != 0x01) {
                throw new UdsClient.UdsException("Unexpected BMS reset response: "
                        + Can.Frame.formatHex(reset, reset.length));
            }
        } catch (Exception e) {
            throw applyFailure(ApplyStage.RESET_CONTROLLER, true, e);
        }

        Snapshot afterReset = null;
        Exception lastReadError = null;
        try {
            for (int attempt = 0; attempt < 4 && afterReset == null; attempt++) {
                sleep(attempt == 0 ? 1400L : 900L);
                try {
                    afterReset = read(sender, source, logger);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw e;
                } catch (Exception e) {
                    lastReadError = e;
                    log(logger, "[BMS] Waiting for controller restart before readback...");
                }
            }
            if (afterReset == null) {
                throw new UdsClient.UdsException("BMS accepted the reset, but post-reset "
                        + "configuration could not be read"
                        + (lastReadError == null ? "." : ": " + lastReadError.getMessage()));
            }
        } catch (Exception e) {
            throw applyFailure(ApplyStage.READ_AFTER_RESET, true, e);
        }
        try {
            verifyAppliedProfile(firmware, parallelCount, afterReset);
        } catch (Exception e) {
            throw applyFailure(ApplyStage.VERIFY_RESULT, true, e);
        }
        log(logger, "[BMS] Profile " + parallelCount + "P verified after controller restart.");
        return new ApplyResult(before, afterWrite, afterReset);
    }

    private static void verifyAppliedProfile(String firmware, int parallelCount, Snapshot value)
            throws UdsClient.UdsException {
        if (value.parallelCount != parallelCount) {
            throw new UdsClient.UdsException("Post-reset BMS profile is " + value.parallelCount
                    + "P, expected " + parallelCount + "P.");
        }
        int expectedD0 = verifiedFactoryD0A(firmware, parallelCount);
        int expectedD1 = verifiedFactoryD1A(firmware, parallelCount);
        if (expectedD0 >= 0 && value.currentLimitD0A != expectedD0) {
            throw new UdsClient.UdsException("Post-reset E4D0 is " + value.currentLimitD0A
                    + " A; verified profile table expects " + expectedD0 + " A.");
        }
        if (expectedD1 >= 0 && value.currentLimitD1A != expectedD1) {
            throw new UdsClient.UdsException("Post-reset E4D1 is " + value.currentLimitD1A
                    + " A; verified profile table expects " + expectedD1 + " A.");
        }
    }

    private static int readU16(UdsClient.FrameSender sender, UdsClient.FrameSource source,
                               int did, Consumer<String> logger) throws Exception {
        byte[] response = UdsClient.exchangeAudited(sender, source,
                SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                new byte[]{0x22, (byte) (did >>> 8), (byte) did}, 2000, logger);
        requireDidResponse(response, 0x62, did, "read");
        if (response.length < 5) {
            throw new UdsClient.UdsException(String.format(Locale.US,
                    "BMS DID %04X returned no 16-bit value.", did));
        }
        return (response[3] & 0xFF) | ((response[4] & 0xFF) << 8);
    }

    private static Integer tryReadUnsigned(UdsClient.FrameSender sender,
                                           UdsClient.FrameSource source,
                                           ExperimentalDefinition definition,
                                           Consumer<String> logger) throws InterruptedException {
        try {
            return readUnsigned(sender, source, definition, logger);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } catch (Exception e) {
            log(logger, String.format(Locale.US, "[BMS] DID %04X unavailable: %s",
                    definition.did, e.getMessage()));
            return null;
        }
    }

    private static int readUnsigned(UdsClient.FrameSender sender,
                                    UdsClient.FrameSource source,
                                    ExperimentalDefinition definition,
                                    Consumer<String> logger) throws Exception {
        byte[] response = UdsClient.exchangeAudited(sender, source,
                SeedKey.Ecu.BMS.txId, SeedKey.Ecu.BMS.rxId,
                new byte[]{0x22, (byte) (definition.did >>> 8), (byte) definition.did},
                2000, logger);
        requireDidResponse(response, 0x62, definition.did, "read");
        if (response.length < 3 + definition.bytes) {
            throw new UdsClient.UdsException(String.format(Locale.US,
                    "BMS DID %04X returned %d data bytes; expected %d.", definition.did,
                    Math.max(0, response.length - 3), definition.bytes));
        }
        int value = 0;
        for (int i = 0; i < definition.bytes; i++) {
            value |= (response[3 + i] & 0xFF) << (8 * i);
        }
        return value;
    }

    private static int tryReadU16(UdsClient.FrameSender sender, UdsClient.FrameSource source,
                                  int did, Consumer<String> logger) throws InterruptedException {
        try {
            return readU16(sender, source, did, logger);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } catch (Exception e) {
            log(logger, String.format(Locale.US, "[BMS] DID %04X unavailable: %s", did,
                    e.getMessage()));
            return -1;
        }
    }

    private static void requireDidResponse(byte[] response, int sid, int did, String action)
            throws UdsClient.UdsException {
        if (response.length < 3 || (response[0] & 0xFF) != sid
                || (response[1] & 0xFF) != ((did >>> 8) & 0xFF)
                || (response[2] & 0xFF) != (did & 0xFF)) {
            throw new UdsClient.UdsException(String.format(Locale.US,
                    "Unexpected BMS %s response for DID %04X: %s", action, did,
                    Can.Frame.formatHex(response, response.length)));
        }
    }

    private static void wake(UdsClient.FrameSender sender, Consumer<String> logger) throws Exception {
        sender.send(0x003, new byte[]{0x01, 0, 0, 0, 0, 0, 0, 0});
        log(logger, "[AUDIT] TX 0x003  01 00 00 00 00 00 00 00  | CAN network wake");
        sleep(100L);
    }

    private static void requireContinue(BooleanSupplier mayContinue, ApplyStage stage,
                                        boolean mayHaveChanged) throws ApplyException {
        boolean allowed;
        try {
            allowed = mayContinue != null && mayContinue.getAsBoolean();
        } catch (RuntimeException e) {
            throw applyFailure(stage, mayHaveChanged, e);
        }
        if (!allowed) {
            throw applyFailure(stage, mayHaveChanged,
                    new IllegalStateException("Vehicle safety state or scooter connection changed."));
        }
    }

    private static void requireExperimentalContinue(BooleanSupplier mayContinue,
                                                     ExperimentalWriteStage stage,
                                                     boolean mayHaveChanged)
            throws ExperimentalWriteException {
        boolean allowed;
        try {
            allowed = mayContinue != null && mayContinue.getAsBoolean();
        } catch (RuntimeException e) {
            throw experimentalFailure(stage, mayHaveChanged, e);
        }
        if (!allowed) {
            throw experimentalFailure(stage, mayHaveChanged,
                    new IllegalStateException(
                            "Vehicle safety state or scooter connection changed."));
        }
    }

    private static ExperimentalWriteException experimentalFailure(
            ExperimentalWriteStage stage, boolean mayHaveChanged, Exception cause) {
        if (cause instanceof InterruptedException) Thread.currentThread().interrupt();
        return new ExperimentalWriteException(stage, mayHaveChanged, cause);
    }

    private static ApplyException applyFailure(ApplyStage stage, boolean mayHaveChanged,
                                               Exception cause) {
        if (cause instanceof InterruptedException) Thread.currentThread().interrupt();
        return new ApplyException(stage, mayHaveChanged, cause);
    }

    private static String stageMessage(ApplyStage stage, Exception cause) {
        String detail = cause == null || cause.getMessage() == null || cause.getMessage().trim().isEmpty()
                ? "operation did not complete" : cause.getMessage().trim();
        return stage.name().toLowerCase(Locale.ROOT).replace('_', ' ') + ": " + detail;
    }

    private static void sleep(long millis) throws InterruptedException {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    private static boolean isExpandedFirmware(String firmware) {
        int[] v = version(firmware);
        if (v[0] != 66 || v[1] != 13) return false;
        return v[2] == 13 || v[2] == 16 || v[2] == 18 || v[2] == 25 || v[2] == 27;
    }

    private static boolean isLegacyFirmware(String firmware) {
        int[] v = version(firmware);
        return v[0] == 65 && v[1] == 5 && v[2] == 101;
    }

    private static boolean hasVerifiedCurrentTables(String firmware) {
        int[] v = version(firmware);
        return v[0] == 66 && v[1] == 13 && (v[2] == 25 || v[2] == 27);
    }

    private static int[] version(String firmware) {
        int[] out = {-1, -1, -1};
        if (firmware == null) return out;
        Matcher matcher = VERSION_NUMBER.matcher(firmware);
        for (int i = 0; i < out.length && matcher.find(); i++) {
            try {
                out[i] = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
                return new int[]{-1, -1, -1};
            }
        }
        return out;
    }

    private static String cleanFirmware(String firmware) {
        return firmware == null || firmware.trim().isEmpty() ? "unknown" : firmware.trim();
    }

    private static String nullable(int value) {
        return value < 0 ? "null" : Integer.toString(value);
    }

    private static void jsonField(StringBuilder out, String key, String value,
                                  boolean comma, int indent) {
        for (int i = 0; i < indent; i++) out.append("  ");
        out.append('"').append(escape(key)).append("\": \"")
                .append(escape(value)).append('"');
        if (comma) out.append(',');
        out.append('\n');
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }

    private static String utc(long atMs) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(atMs));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static String display(int value) {
        return value < 0 ? "unavailable" : Integer.toString(value);
    }

    private static void log(Consumer<String> logger, String line) {
        if (logger != null) logger.accept(line);
    }
}
