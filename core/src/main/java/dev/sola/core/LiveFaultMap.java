/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:819F38E9C5 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola.core;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Compiles broadcast fault definitions once, separately from the telemetry names. */
final class LiveFaultMap {
    // Standard MCU cross-reference from OlaDocs/data/mcu_fault_dbc.json, indexed by bit.
    // SOLA-PROV:819F38E9C5 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static final String[] MCU_CODES = {
            "1301F0", "1301F1", "1302F0", "1303F0", "1305F0", "1307F0", "130BF0",
            "130CF0", "130EF0", "1314F0", "1316F0", "1318F0", "131AF2", "131BF0",
            "131BF1", "131DF0", "131EF1", "131FF0", "1320F0", "1321F0", "1322F0",
            "1323F0", "1324F0", "1324F1", "1324F2", "1324F3", "1324F4", "1325F0", "1325F1"
    };
    // Conflicting definitions in the standard and IMCU maps, or within the IMCU map.
    private static final long AMBIGUOUS_MCU_BITS = bits(0, 1, 2, 3, 10, 11, 24, 25, 26, 27, 28,
            50, 51, 52, 53, 54, 55);

    private final Map<Integer, Faults.Fault[]> byFrame = new LinkedHashMap<>();

    LiveFaultMap(Dbc dbc, Faults catalog) {
        // 0x122 contains operating summaries as well as fault summaries. Only surface entries
        // that the reviewed fault catalog explicitly names; do not turn every asserted status
        // bit (for example a normal derating flag) into a new fault.
        addFrame(dbc, catalog, 0x122, "BMS", true);
        addFrame(dbc, catalog, 0x410, "BMS");
        addFrame(dbc, catalog, 0x411, "BMS");
        addFrame(dbc, catalog, 0x333, "MCU");
        addFrame(dbc, catalog, 0x334, "MCU");
        addFrame(dbc, catalog, 0x430, "VCU");
        addFrame(dbc, catalog, 0x431, "VCU");
        addFrame(dbc, catalog, 0x66E, "VCU");

        // Individual fault/status signals outside the dedicated fault-register frames. Keep
        // these explicit so display commands such as Vehicle_Error_Indicator_TTL cannot be
        // mistaken for an independent root fault merely because a catalog label matches.
        addFrame(dbc, catalog, 0x210, "MCU", true);
        addFrame(dbc, catalog, 0x670, "VCU", true);
        addFrame(dbc, catalog, 0x6DA, "BMS", true);

        // Charger faults in 0x213 (bits 40-48) and 0x508 (bit 0). Explicit bit-to-catalog
        // mapping avoids treating non-fault status flags on those frames (e.g. 0x213 bit 0
        // Charger_Status_Signal or 0x508 EVSE readiness/latch bits) as faults, while matching
        // the existing charger entries in faults.json.
        addExplicitBits(dbc, catalog, 0x213, "CHARGER",
                new int[]{40, 41, 42, 43, 44, 45, 46, 47, 48},
                new String[]{
                        "chargerShortErr",
                        "chargerUndertempError",
                        "chargerOvertemp",
                        "chargerLowAc",
                        "chargerRectifierErr",
                        "chargerAuthErr",
                        "chargerTimeoutErr",
                        "chargerDataCorruptionError",
                        "chargeControlTimeoutError"
                });
        addExplicitBits(dbc, catalog, 0x508, "CHARGER",
                new int[]{0},
                new String[]{"fastChargingSystemError"});

        // Defined in the dedicated BMS map and absent from the master DBC.
        supplement(0x411, 40, "BMS", "Cell voltage rise derating during high-current charging");
        supplement(0x411, 41, "BMS", "Cell deviation drive warning");
        supplement(0x411, 50, "BMS", "PDU Eco derating");
        supplement(0x411, 51, "BMS", "Battery Eco derating");
        supplement(0x411, 54, "BMS", "EEPROM configuration check");

        for (int bit : new int[]{36, 37, 49, 50, 51, 52, 53, 54, 55}) {
            supplement(0x333, bit, "MCU", null);
        }
    }

    private void addFrame(Dbc dbc, Faults catalog, int id, String ecu) {
        addFrame(dbc, catalog, id, ecu, false);
    }

    private void addFrame(Dbc dbc, Faults catalog, int id, String ecu, boolean catalogOnly) {
        Dbc.Message message = dbc.message(id);
        if (message == null) return;
        Faults.Fault[] flags = new Faults.Fault[64];
        byFrame.put(id, flags);
        for (Dbc.Signal signal : message.signals) {
            int bit = signal.startBit;
            if (!signal.intel || signal.bitLength != 1 || bit < 0 || bit >= flags.length) continue;
            Faults.Fault existing = catalog.forSignal(signal.name);
            if (catalogOnly && existing == null) continue;
            if (id == 0x333 && bit >= MCU_CODES.length && existing == null) continue;
            flags[bit] = describe(id, bit, ecu, signal.name, existing);
        }
    }

    private void addExplicitBits(Dbc dbc, Faults catalog, int id, String ecu,
                                 int[] bits, String[] catalogIds) {
        Dbc.Message message = dbc.message(id);
        if (message == null) return;
        Faults.Fault[] flags = byFrame.computeIfAbsent(id, k -> new Faults.Fault[64]);
        for (int i = 0; i < bits.length; i++) {
            int bit = bits[i];
            if (bit < 0 || bit >= flags.length) continue;
            Dbc.Signal matched = null;
            for (Dbc.Signal signal : message.signals) {
                if (signal.intel && signal.bitLength == 1 && signal.startBit == bit) {
                    matched = signal;
                    break;
                }
            }
            if (matched == null) continue;
            Faults.Fault existing = catalog.get(catalogIds[i]);
            if (existing == null) existing = catalog.forSignal(matched.name);
            flags[bit] = describe(id, bit, ecu, matched.name, existing);
        }
    }

    Faults.Fault[] flags(int id) {
        return byFrame.get(id);
    }

    int frameCount() {
        return byFrame.size();
    }

    private void supplement(int id, int bit, String ecu, String title) {
        Faults.Fault[] flags = byFrame.get(id);
        if (flags != null && flags[bit] == null) flags[bit] = describe(id, bit, ecu, title, null);
    }

    private static Faults.Fault describe(int id, int bit, String ecu, String name, Faults.Fault existing) {
        String source = String.format(Locale.ROOT, "CAN 0x%03X · bit %d", id, bit);
        String key = "can:" + Integer.toHexString(id) + ":" + bit;
        boolean ambiguous = (id == 0x411 && bit == 10)
                || (id == 0x333 && (AMBIGUOUS_MCU_BITS & (1L << bit)) != 0);
        if (ambiguous || name == null) {
            return new Faults.Fault(key, ecu + " fault flag",
                    "The flag is set. Its meaning depends on the ECU variant.",
                    Faults.INFO, ecu, false, null, source, "");
        }
        String code = id == 0x333 && bit < MCU_CODES.length ? MCU_CODES[bit] : "";
        if (existing != null) {
            return new Faults.Fault(existing.id, existing.title, existing.description,
                    existing.severity, existing.component, existing.fixable, existing.postFixMessage, source, code);
        }
        String title = name.replaceFirst("^BMS00_", "").replace('_', ' ').trim();
        if (id == 0x410 && bit == 38) title = "Precharge too fast";
        if (id == 0x411 && bit == 16) title = "SOC regeneration warning";
        String severity = id == 0x411 && bit == 16 ? Faults.WARNING : Faults.INFO;
        return new Faults.Fault(key, title, "", severity, ecu, false, null, source, code);
    }

    private static long bits(int... positions) {
        long mask = 0;
        for (int position : positions) mask |= 1L << position;
        return mask;
    }
}
