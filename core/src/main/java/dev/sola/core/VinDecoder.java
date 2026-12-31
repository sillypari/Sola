/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:1F35E7AD28 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Model and generation rules adapted from OlaVinLookup's offline VIN decoder. */
public final class VinDecoder {
    // SOLA-PROV:1F35E7AD28 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static final Pattern VIN = Pattern.compile("[A-HJ-NPR-Z0-9]{17}");
    private static final int[] ISO_VALUES = {
            1, 2, 3, 4, 5, 6, 7, 8, 0,
            1, 2, 3, 4, 5, 0, 7, 0, 9,
            2, 3, 4, 5, 6, 7, 8, 9
    };
    private static final int[] ISO_WEIGHTS = {8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final Set<String> OEM_EXPLICIT_VINS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "P53AFDCB6BAA02855", "P53AFDCB5BAA06604", "P53ACDCC5AGA01900", "P53ACDCC5AGA00013",
            "P53AFDCB5BAA06601", "P53ABDCB5BHE00317", "P53ABDCB5BHA00287", "P53AFDCB7BAA00000",
            "P53ABDCB2BHBPF246", "P53ABDCB5BHE00287", "P53AFDCB2BAA04595", "P53ACDCC5AGA09841",
            "P53ABDCB5SCAAQ180", "P53ABDCB5SCAAQ380", "P53ACDCC6AGA00039", "P53AFDCB2BAA04614",
            "P53AFDCB6BAA028CC", "P53AFDCB8BBAO8906", "P53ACDCC5AGA00003", "P53ACDCC5AGA01349",
            "P53ABDCB5BHE00314", "P53ACDCC5AGA06352", "P53AFDCB2BAA04602", "P53AFDCB5BAA06989",
            "P53AFDCB2BAA04612", "P53ABDCB5SCAAQ394", "P53ABDCB5SCAA1293", "P53AFDCB2BAA04605"
    )));

    public static final class Identity {
        public final String model;
        public final String generation;
        public final String nominalBattery;

        private Identity(String model, int generation, String nominalBattery) {
            this.model = model;
            this.generation = "Gen " + generation;
            this.nominalBattery = nominalBattery;
        }
    }

    private VinDecoder() {}

    public static String normalizeVin(String rawVin) {
        return rawVin == null ? "" : rawVin.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Validates a 17-character VIN using the same rules as OlaDiagnostics {@code StringUtils.isValidVin}:
     * explicit OEM allow-list, no {@code I/O/Q}, not all identical, and ISO-3779 check digit at index 8.
     *
     * @return {@code null} if valid, otherwise a human-readable validation error message.
     */
    public static String validationError(String rawVin) {
        String vin = normalizeVin(rawVin);
        if (vin.length() != 17) {
            return "VIN must be exactly 17 characters (got " + vin.length() + ").";
        }
        if (OEM_EXPLICIT_VINS.contains(vin)) {
            return null;
        }
        Set<Character> distinct = new HashSet<>();
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            char c = vin.charAt(i);
            distinct.add(c);
            int val;
            if (c >= 'A' && c <= 'Z') {
                val = ISO_VALUES[c - 'A'];
                if (val == 0) {
                    return "Invalid VIN character '" + c + "' (I, O, Q are not allowed).";
                }
            } else if (c >= '0' && c <= '9') {
                val = c - '0';
            } else {
                return "Invalid VIN character '" + c + "' (use A-Z excluding I/O/Q, or 0-9).";
            }
            sum += ISO_WEIGHTS[i] * val;
        }
        if (distinct.size() == 1) {
            return "VIN cannot consist of a single repeated character.";
        }
        int rem = sum % 11;
        char expected = rem == 10 ? 'X' : (char) ('0' + rem);
        char actual = vin.charAt(8);
        if (actual != expected) {
            return "Invalid ISO-3779 check digit at position 9 (got '" + actual + "', expected '" + expected + "').";
        }
        return null;
    }

    public static boolean isValidVin(String rawVin) {
        return validationError(rawVin) == null;
    }

    public static Identity decode(String rawVin) {
        if (rawVin == null) return null;
        String vin = rawVin.trim().toUpperCase(Locale.ROOT);
        if (!VIN.matcher(vin).matches()) return null;
        String series = vin.substring(0, 5);
        switch (series) {
            case "P53AB":
            case "P53AC": return new Identity("Ola S1", 1, "3.0 kWh");
            case "P53AF": return new Identity("Ola S1 Pro / Pro Upgrade", 1, "4.0 kWh");
            case "P53AU": return new Identity("Ola S1 Air", 2, "3.0 kWh");
            case "P53AW": return new Identity("Ola S1 Pro", 2, "4.0 kWh");
            case "P53BA": return new Identity("Ola S1 X+ Phase 1", 2, "3.0 kWh");
            case "P53BD": return new Identity("Ola S1 X+ Phase 1", 2, "3.0 / 4.0 kWh");
            case "P53BE": return new Identity("Ola S1 X+ Phase 2", 2, "3.0 kWh");
            case "P53BF": return new Identity("Ola S1 X+ Phase 2", 2, "4.0 kWh");
            case "P53BP": return new Identity("Ola S1 Pro", 3, "3.0 kWh");
            case "P53BR": return new Identity("Ola S1 Pro", 3, "4.0 kWh");
            case "P53BS": return new Identity("Ola S1 Pro+", 3, "4.0 kWh");
            case "P53BT": return new Identity("Ola S1 X+", 3, "4.0 kWh");
            case "P53BU": return new Identity("Ola S1 X", 3, "4.0 kWh");
            case "P53BV": return new Identity("Ola S1 X", 3, "3.0 kWh");
            case "P53BW": return new Identity("Ola S1 X", 3, "2.0 kWh");
            case "P53CC": return new Identity("Ola S1 Pro+ (4680)", 3, "5.2 kWh");
            case "P53CD": return new Identity("Ola Roadster X", 3, "9.1 kWh");
            case "P53CE": return new Identity("Ola Roadster X+ (ABS)", 3, "4.5 kWh");
            case "P53CH": return new Identity("Ola S1 X+ (ABS)", 3, "4.0 kWh");
            case "P53CJ": return new Identity("Ola S1 X+ (non-ABS)", 3, "4.0 kWh");
            case "P53CK": return new Identity("Ola S1 X+ (non-ABS)", 3, "3.0 kWh");
            case "P53CL": return new Identity("Ola S1 X+ (non-ABS)", 3, "2.0 kWh");
            case "P53CM": return new Identity("Ola Roadster X (ABS)", 3, "3.5 kWh");
            case "P53CN": return new Identity("Ola Roadster X (ABS)", 3, "4.5 kWh");
            case "P53BB": return new Identity("Ola S1 X", 2, "3.0 kWh");
            case "P53BC": return new Identity("Ola S1 X", 2, "2.0 kWh");
            case "P53BG": return new Identity("Ola S1 X", 2, "4.0 kWh");
            case "P53BH":
            case "P53BJ":
            case "P53BK": return new Identity("Ola Roadster X", 3, "");
            case "P53BX": return new Identity("Ola Roadster X+", 3, "");
            case "P53AD": return new Identity("Ola S1 family", 1, "");
            default:
                if (series.startsWith("P53A") && "EGHJKLMNPR".indexOf(series.charAt(4)) >= 0) {
                    return new Identity("Ola S1 Pro family", 1, "4.0 kWh");
                }
                return null;
        }
    }
}
