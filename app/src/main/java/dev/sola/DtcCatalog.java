/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:3B530B9C9D | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Master catalog of 201 official factory MoveOS Diagnostic Trouble Codes (DTCs),
 * loaded directly from the factory diagnostic database (dtc_ecu_list.json), plus BMS codes
 * proven to exist in the firmware but omitted from that database.
 * The bundled Ola data is authoritative only for ECU, code and description. SOLA adds
 * subsystem, triage priority and diagnostic guidance from the decoded fault maps and
 * component behavior. Added guidance is deliberately phrased as a diagnostic candidate,
 * not an Ola repair procedure.
 * Zero emojis.
 */
public final class DtcCatalog {

    /** Exact code/slot pairs from the 88-entry table in Gen-1 BMS firmware 65.05.101. */
    private static final String[][] BMS_FIRMWARE_ONLY_CODES = {
            {"1154F0", "75"}, {"1155F0", "76"}, {"1156F0", "77"},
            {"1157F0", "78"}, {"1158F0", "79"}, {"1159F0", "80"},
            {"115AF0", "81"}, {"115BF0", "82"}, {"115CF0", "83"},
            {"115DF0", "84"}, {"115EF0", "85"}, {"115FF0", "86"}
    };

    // SOLA-PROV:3B530B9C9D | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    public static final class DtcItem {
        public final String code;          // e.g. "0x920711"
        public final String rawCode;       // e.g. "920711"
        public final String ecu;           // "BMS", "MCU", "VCU"
        public final String title;         // "Head lamp low Short"
        public final String category;      // "LIGHTING", "THERMAL", "VOLTAGE", etc.
        public final String severity;      // SOLA triage priority, not the UDS status byte
        public final String explanation;   // What the factory description identifies
        public final String possibleCause; // Diagnostic candidates, not a confirmed cause
        public final String remedy;        // Safe checks and escalation guidance

        public DtcItem(String code, String rawCode, String ecu, String title,
                       String category, String severity, String explanation,
                       String possibleCause, String remedy) {
            this.code = code;
            this.rawCode = rawCode;
            this.ecu = ecu;
            this.title = title;
            this.category = category;
            this.severity = severity;
            this.explanation = explanation;
            this.possibleCause = possibleCause;
            this.remedy = remedy;
        }

        public boolean matches(String query) {
            if (query == null || query.isEmpty()) return true;
            String q = query.toLowerCase(Locale.ROOT);
            return rawCode.toLowerCase(Locale.ROOT).contains(q)
                    || code.toLowerCase(Locale.ROOT).contains(q)
                    || title.toLowerCase(Locale.ROOT).contains(q)
                    || ecu.toLowerCase(Locale.ROOT).contains(q)
                    || category.toLowerCase(Locale.ROOT).contains(q)
                    || explanation.toLowerCase(Locale.ROOT).contains(q)
                    || possibleCause.toLowerCase(Locale.ROOT).contains(q)
                    || remedy.toLowerCase(Locale.ROOT).contains(q);
        }
    }

    private static volatile List<DtcItem> cachedItems = null;

    static String description(Context context, String ecu, String code) {
        DtcItem item = find(context, ecu, code);
        return item != null ? item.title : "Unknown code";
    }

    static DtcItem find(Context context, String ecu, String code) {
        if (ecu == null || code == null) return null;
        for (DtcItem item : getItems(context)) {
            if (item.ecu.equals(ecu) && item.rawCode.equalsIgnoreCase(code)) return item;
        }
        return null;
    }

    public static synchronized List<DtcItem> getItems(Context context) {
        if (cachedItems != null) {
            return cachedItems;
        }

        List<DtcItem> list = new ArrayList<>();
        try (InputStream in = context.getAssets().open("dtc_ecu_list.json");
             ByteArrayOutputStream contents = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            for (int count; (count = in.read(buffer)) != -1;) contents.write(buffer, 0, count);
            String jsonStr = new String(contents.toByteArray(), StandardCharsets.UTF_8);
            JSONObject root = new JSONObject(jsonStr);

            // 1. BMS DTCs
            if (root.has("BMS")) {
                JSONArray bmsArr = root.getJSONArray("BMS");
                for (int i = 0; i < bmsArr.length(); i++) {
                    JSONObject obj = bmsArr.getJSONObject(i);
                    String raw = obj.optString("DTC Code", "");
                    String desc = obj.optString("Description", "");
                    list.add(createDtcItem("BMS", raw, desc));
                }
            }

            // 2. MCU DTCs
            if (root.has("MCU")) {
                JSONArray mcuArr = root.getJSONArray("MCU");
                for (int i = 0; i < mcuArr.length(); i++) {
                    JSONObject obj = mcuArr.getJSONObject(i);
                    String raw = obj.optString("DTC Code", "");
                    String desc = obj.optString("Description", "");
                    list.add(createDtcItem("MCU", raw, desc));
                }
            }

            // 3. VCU DTCs
            if (root.has("VCU")) {
                JSONArray vcuArr = root.getJSONArray("VCU");
                for (int i = 0; i < vcuArr.length(); i++) {
                    JSONObject obj = vcuArr.getJSONObject(i);
                    String raw = obj.optString("DTC Code", "");
                    String desc = obj.optString("Description", "");
                    list.add(createDtcItem("VCU", raw, desc));
                }
            }

            addFirmwareOnlyBmsItems(list);

            cachedItems = Collections.unmodifiableList(list);
        } catch (Exception e) {
            return Collections.emptyList();
        }

        return cachedItems;
    }

    private static void addFirmwareOnlyBmsItems(List<DtcItem> list) {
        for (String[] definition : BMS_FIRMWARE_ONLY_CODES) {
            String raw = definition[0];
            boolean alreadyDocumented = false;
            for (DtcItem item : list) {
                if ("BMS".equals(item.ecu) && raw.equalsIgnoreCase(item.rawCode)) {
                    alreadyDocumented = true;
                    break;
                }
            }
            if (alreadyDocumented) continue;

            String slot = definition[1];
            list.add(new DtcItem("0x" + raw, raw, "BMS",
                    "Firmware-defined BMS DTC (slot " + slot + ")",
                    "BMS FIRMWARE", "INFO",
                    "This exact code is present in slot " + slot
                            + " of the 88-entry DTC evaluator in Gen-1 BMS firmware 65.05.101. "
                            + "It is absent from Ola Diagnostics' bundled DTC catalog, so the "
                            + "component and failure meaning are not established by the available factory data.",
                    "No code-specific cause is proven. The firmware DTC table order does not match "
                            + "the CAN 0x410/0x411 fault-bit order, so a nearby code or bit name must "
                            + "not be used to guess a component.",
                    "Keep the raw code and full UDS status byte. Save all companion BMS codes, the "
                            + "0x410/0x411 live fault flags, cell voltages, temperatures, pack current "
                            + "and operating state before clearing. Do not replace a component from "
                            + "this undocumented code alone."));
        }
    }

    private static DtcItem createDtcItem(String ecu, String rawCode, String desc) {
        String normalizedCode = rawCode.toUpperCase(Locale.ROOT);
        String dLower = desc.toLowerCase(Locale.ROOT).trim();
        Reference reference;
        if ("BMS".equals(ecu)) {
            reference = bmsReference(dLower);
        } else if ("MCU".equals(ecu)) {
            reference = mcuReference(dLower);
        } else {
            reference = vcuReference(normalizedCode, dLower);
        }
        return new DtcItem("0x" + normalizedCode, normalizedCode, ecu, desc,
                reference.category, reference.priority, reference.context,
                reference.causes, reference.guidance);
    }

    private static Reference bmsReference(String d) {
        if (d.contains("vcu bus signal/message")) {
            return ref("COMMUNICATION", "WARNING",
                    "The BMS did not receive or validate an expected VCU bus signal or message. This identifies a communication or data-availability fault, not a failed battery pack by itself.",
                    "VCU or BMS power/wake state, CAN wiring or connector damage, termination or bus interference, or a missing/corrupt expected message.",
                    "Save the full ECU scan before clearing. Verify VCU and BMS power and wake state, check whether other VCU messages are present, then inspect the CAN physical layer and rescan.");
        }
        if (d.contains("voltage sensor failure")) {
            return ref("VOLTAGE", "WARNING",
                    "The BMS analog front end reported a measurement-integrity fault for the named cell channel. This is distinct from a cell voltage that is genuinely outside its allowed range.",
                    "An open, high-resistance, shorted or leaking cell-tap path; connector or filter damage; or an analog-front-end channel fault. The code alone does not prove the cell is defective.",
                    "Do not open the high-voltage pack unless qualified. Compare the named channel with adjacent cells and pack voltage, note whether balancing is active, preserve the snapshot, and have the tap circuit and analog front end inspected if the fault repeats.");
        }
        if (d.contains("voltage out of range")) {
            return ref("VOLTAGE", "WARNING",
                    "The measured voltage of the named cell group crossed a BMS-configured validity or protection range. The factory description does not state whether the excursion was high or low.",
                    "A genuinely high or low cell group, pack imbalance, a transient under charge or load, or a biased/open cell-sense path.",
                    "Capture all 14 cell voltages, pack voltage, current and operating state before clearing. Stop charging or riding if the value is extreme or persistent; qualified service should distinguish a real cell condition from a sensing-path fault.");
        }
        if (d.contains("temperature") && d.contains("sensor failure")) {
            return ref("THERMAL", "WARNING",
                    "The BMS reported an electrical or plausibility fault on the named pack-temperature channel. It does not by itself mean the pack is overheated.",
                    "An open or shorted temperature sensor, damaged harness or connector, sensor-reference fault, or BMS analog-input fault.",
                    "Compare the six reported pack-temperature channels for an implausible, fixed or missing value. Avoid charging or high load until the reading is credible, then inspect the affected low-voltage sensor circuit or seek battery service.");
        }
        if (d.contains("temperature") && d.contains("out of range")) {
            return ref("THERMAL", "WARNING",
                    "The named pack-temperature reading crossed a configured operating range. This may represent a real thermal condition or a biased sensor circuit.",
                    "Very hot or cold pack conditions, uneven pack temperature, sensor placement/contact problems, or an inaccurate sensor or wiring path.",
                    "Stop charging or riding when temperatures are unsafe. Let the pack stabilize away from heat sources, compare all temperature channels, preserve current and charger state, and service a persistent or implausible reading.");
        }
        if (d.contains("current sensor failure")) {
            return ref("SENSORS", "CRITICAL",
                    "The BMS current-measurement circuit was diagnosed as electrically open or shorted. Charge, power and state-of-charge calculations may be unreliable while this is present.",
                    "Current-sensor supply, signal or connector failure; damaged measurement wiring; or an internal BMS current-acquisition fault.",
                    "Avoid charging and high-current riding. Save the raw current and related supply/AFE faults, then use qualified battery service; do not treat a code clear as a repair.");
        }
        if (d.contains("over current charge")) {
            return ref("CURRENT & FETS", d.contains("error") ? "CRITICAL" : "WARNING",
                    "The BMS detected charge current above its configured protection level. The Warning and Error entries are separate factory states.",
                    "Charger output above the requested limit, incorrect charger/BMS limit exchange, a charge transient, or an inaccurate current measurement.",
                    "Disconnect charging if the condition remains active. Compare measured current with the BMS charge-current limit, inspect charger-related faults and communication, and retry only after the cause is understood.");
        }
        if (d.contains("precharge")) {
            String cause;
            if (d.contains("too fast")) {
                cause = "Residual DC-link voltage, a bypassed or welded main path, or bus-voltage sensing that makes the DC link appear to rise too quickly.";
            } else if (d.contains("too slow")) {
                cause = "An open or high-resistance precharge path, weak switch/driver, excessive downstream load or leakage, DC-link fault, or incorrect bus-voltage feedback.";
            } else {
                cause = "A precharge resistor/switch/contactor path fault, DC-link short or leakage, voltage-feedback error, or an interrupted precharge sequence.";
            }
            return ref("CHARGER", d.contains("failure") ? "CRITICAL" : "WARNING",
                    "Precharge limits inrush while the traction inverter DC-link capacitance rises toward pack voltage before the main high-voltage path closes. This code describes abnormal rise time or failure to complete.",
                    cause,
                    "Do not repeatedly command drive or contactor closure. Record pack and bus voltage behavior and related BMS/MCU codes. High-voltage precharge and contactor diagnosis must be performed by qualified service.");
        }
        if (d.contains("mosfets connection") || d.contains("mosfets disconnection")) {
            return ref("CURRENT & FETS", "CRITICAL",
                    "The BMS commanded a pack switching state but the monitored connection/disconnection result did not agree. The description does not identify the failed switch or feedback path.",
                    "High-voltage switch or gate-drive fault, welded/open power path, feedback or bus-voltage sensing error, or a downstream condition preventing the requested state.",
                    "Do not continue cycling the high-voltage path. Preserve precharge, pack/bus voltage and switch-state data and use qualified battery service.");
        }
        if (d.contains("pdu temperature")) {
            return ref("THERMAL", d.contains("error") ? "CRITICAL" : "WARNING",
                    "The battery power-distribution-unit temperature monitor reached the factory Warning or Error state.",
                    "Sustained high current, repeated switching losses, high ambient temperature, poor thermal transfer, or a biased temperature sensor.",
                    "Stop charging or high-load operation for an Error state and allow the system to cool. Correlate PDU temperature with pack current and other thermal channels; service a recurring or implausible value.");
        }
        if (d.contains("over voltage charge")) {
            return batteryLimitRef("Charging raised a cell or pack voltage into the BMS overvoltage protection state.",
                    "Charger output or requested limit mismatch, a high or imbalanced cell group, charge-control interruption, or inaccurate voltage sensing.",
                    "Stop charging, capture all cell voltages and charger/BMS limits, and inspect charger-related codes. A Permanent Fault requires qualified battery service before reuse.", d);
        }
        if (d.contains("over voltage regen")) {
            return ref("VOLTAGE", d.contains("error") ? "CRITICAL" : "WARNING",
                    "Regenerative braking raised a cell or pack voltage into the BMS overvoltage protection state.",
                    "High state of charge, an imbalanced/high cell group, excessive requested regeneration for current conditions, or inaccurate voltage sensing.",
                    "Reduce load and avoid regeneration until cell voltages are reviewed. Capture SOC, current and all cell voltages; service a repeated Error state.");
        }
        if (d.contains("under voltage")) {
            return batteryLimitRef("A cell or pack voltage entered the BMS undervoltage protection state.",
                    "Low state of charge, a weak or imbalanced cell group, voltage sag under load, an internal connection issue, or inaccurate voltage sensing.",
                    "Stop riding for an Error or Permanent Fault. Record all cell voltages at rest and under the preceding load; charge only if the pack is otherwise safe and seek qualified battery service for a persistent or permanent condition.", d);
        }
        if (d.contains("over temperature charge") || d.contains("over temperature drive")) {
            boolean charge = d.contains("charge");
            return ref("THERMAL", d.contains("error") ? "CRITICAL" : "WARNING",
                    "The pack entered its overtemperature protection state during " + (charge ? "charging" : "driving") + ".",
                    "High ambient temperature, sustained current, insufficient cooling time, uneven cell temperature, or an inaccurate temperature channel.",
                    "Stop " + (charge ? "charging" : "riding") + " and allow the pack to cool in a safe location. Compare all temperature channels and current history; service repeated or uneven heating.");
        }
        if (d.contains("cell vent")) {
            return ref("THERMAL", "CRITICAL",
                    "The BMS associated an overtemperature condition with its cell-vent safety logic. Treat this as a possible battery thermal event, even if the scooter currently appears normal.",
                    "Severe internal cell heating or venting, sensor evidence that matches the vent-detection strategy, or a fault in the associated sensing circuit.",
                    "Stop riding and charging, park away from people and combustible material, and do not open or energize the pack. If there is heat, odor, smoke or hissing, move away and contact emergency services; otherwise arrange qualified battery recovery.");
        }
        if (d.contains("short circuit detection")) {
            return ref("CURRENT & FETS", "CRITICAL",
                    "The BMS short-circuit protection logic detected a severe current condition. A permanent state indicates that the protection has latched according to the BMS strategy.",
                    "A downstream high-voltage short, damaged power wiring or inverter, failed switching hardware, or a current-measurement/protection-circuit fault.",
                    "Do not charge, ride, reset or repeatedly reconnect the high-voltage path. Isolate the vehicle and use qualified high-voltage service after preserving the fault record.");
        }
        if (d.contains("cell failure permanent")) {
            return ref("VOLTAGE", "CRITICAL",
                    "The BMS has latched its factory cell-failure condition. The code does not identify chemistry, capacity or mechanical root cause.",
                    "Persistent cell voltage/thermal behavior outside the BMS acceptance logic, internal cell degradation, connection failure, or a sensing fault that survived the confirmation logic.",
                    "Do not continue charging or riding. Preserve cell voltages, temperatures and related codes and arrange qualified battery-pack diagnosis.");
        }
        if (d.contains("parallel cell disconnection")) {
            return ref("VOLTAGE", "CRITICAL",
                    "The BMS detected behavior consistent with loss of a parallel cell connection inside a monitored series group.",
                    "An internal weld or interconnect failure, cell isolation within a parallel group, or measurement behavior that meets the BMS disconnection diagnostic.",
                    "Avoid charging and high load. This is an internal pack condition; do not open the pack outside a qualified battery facility.");
        }
        if (d.contains("low temperature")) {
            boolean charging = d.contains("charging");
            return ref("THERMAL", d.contains("error") ? "CRITICAL" : "WARNING",
                    "The pack entered its low-temperature protection state during " + (charging ? "charging" : "driving") + ".",
                    "A genuinely cold pack, uneven pack temperature, or a temperature channel reading lower than the actual pack condition.",
                    "Stop " + (charging ? "charging" : "high-load operation") + " and let the pack warm naturally within the vehicle's supported environment. Compare all temperature channels; do not apply direct external heat to the pack.");
        }
        if (d.contains("fast charge")) {
            return ref("CHARGER", "WARNING",
                    "The fast-charge sequence exceeded the time allowed by the BMS before reaching the expected state.",
                    "EVSE/vehicle communication delay, charger output not following requested limits, connector or contactor interruption, thermal/voltage limiting, or a BMS/charger state mismatch.",
                    "End the session safely and save BMS, VCU and fast-charger states. Check connector/EVSE status and related voltage, temperature and contactor faults before retrying.");
        }
        if (d.contains("fault present in afe")) {
            return ref("SENSORS", "WARNING",
                    "The BMS reports that its battery-monitor analog front end has at least one active internal or external diagnostic fault. This summary code does not identify the affected channel.",
                    "Cell-tap or temperature-input faults, supply/reference problems, communication/CRC faults, or an internal analog-front-end diagnostic.",
                    "Review companion cell, temperature, supply and communication faults before replacing hardware. Preserve the snapshot and use qualified battery service if the AFE summary remains active.");
        }
        return undocumented("BMS", "SENSORS");
    }

    private static Reference batteryLimitRef(String context, String causes, String guidance, String d) {
        String priority = d.contains("permanent fault") || d.contains("error") ? "CRITICAL" : "WARNING";
        return ref("VOLTAGE", priority, context, causes, guidance);
    }

    private static Reference mcuReference(String d) {
        if (d.contains("can communication")) {
            return ref("COMMUNICATION", "WARNING",
                    "The motor controller reported abnormal CAN communication. This may affect commands or status exchange even when the inverter hardware is healthy.",
                    "Controller power/wake interruption, CAN wiring or connector damage, termination or bus interference, or missing/corrupt expected messages.",
                    "Save all ECU codes, verify motor-controller supply and wake state, inspect the CAN physical layer, and check which expected MCU frames are absent before clearing.");
        }
        if (d.contains("throttle wiper")) {
            return ref("SENSORS", "CRITICAL",
                    "The motor controller rejected one of the two throttle-wiper feedback channels. Redundant throttle channels are used for plausibility and safe torque control.",
                    "Throttle sensor/channel failure, connector or harness damage, supply/reference problem, water ingress, or disagreement between the redundant signals.",
                    "Do not ride while the throttle signal is unreliable. Compare both channels through their full travel without commanding torque, inspect the handlebar connector and wiring, and service any mismatch or dropout.");
        }
        if (d.contains("hall")) {
            return ref("SENSORS", "CRITICAL",
                    "The motor controller reported a fault, disconnection or abnormal value on the named U/V/W phase Hall-feedback channel. This is separate from resolver/encoder position feedback.",
                    "Hall sensor or supply fault, loose or damaged motor-signal harness, connector contamination, or an inverter measurement-channel fault.",
                    "Do not command drive. Compare all three phase-feedback channels, inspect the motor/inverter signal connector and harness, and repair the measurement path before any approved calibration is attempted.");
        }
        if (d.contains("resolver") || d.contains("encoder")) {
            return ref("SENSORS", "CRITICAL",
                    "The motor controller lost or rejected rotor-position feedback from the resolver/encoder path. Accurate position feedback is required for controlled motor torque.",
                    "Loose connector, damaged or shield-compromised signal wiring, sensor excitation/return fault, sensor failure, or invalid position feedback inside the controller.",
                    "Do not ride. Inspect and reseat the position-sensor circuit only with the vehicle safely powered down; review related phase and calibration faults before using an approved service calibration.");
        }
        if (d.contains("temperature sensor disconnection")) {
            return ref("THERMAL", "WARNING",
                    "The motor-temperature measurement circuit appears disconnected. This is a sensor-circuit diagnosis, not proof that the motor is overheated.",
                    "Open sensor or harness, loose connector, damaged reference/return, or controller analog-input fault.",
                    "Avoid high torque until temperature protection is trustworthy. Compare motor and inverter readings, inspect the sensor circuit, and rescan after repair.");
        }
        if (d.contains("overtemperature")) {
            boolean motor = d.contains("motor");
            return ref("THERMAL", "CRITICAL",
                    "The " + (motor ? "motor" : "inverter drive") + " reached the controller's Grade 3 overtemperature state.",
                    "Sustained high torque or low-speed load, high ambient temperature, restricted heat rejection, or an inaccurate temperature measurement.",
                    "Stop riding and allow the powertrain to cool. Compare motor and inverter temperatures and preceding current/load; service recurring, uneven or implausible heating.");
        }
        if (d.contains("overcurrent")) {
            boolean hardware = d.contains("hardware");
            return ref("INVERTER", "CRITICAL",
                    "The motor controller's " + (hardware ? "hardware" : "software") + " protection detected current above its allowed level. Hardware and software detections are distinct factory codes.",
                    "Motor or phase-cable short, stalled or mechanically blocked motor, inverter power-stage fault, incorrect current feedback, or an abrupt torque/current transient.",
                    "Stop drive commands. Preserve DC-bus, phase-current, speed and related position-sensor faults; qualified service should check motor insulation, phase wiring and inverter before re-energizing.");
        }
        if (d.contains("overvoltagebaseline")) {
            return ref("SENSORS", "CRITICAL",
                    "The hardware overvoltage comparator/reference baseline failed its plausibility check. This is not the same as a measured DC bus overvoltage.",
                    "Comparator/reference drift, controller supply instability, measurement-path fault, or an internal inverter control-board fault.",
                    "Do not replace the battery based on this code alone. Compare software DC-bus voltage with related supply faults and use qualified controller diagnosis.");
        }
        if (d.contains("overvoltage")) {
            return ref("INVERTER", "CRITICAL",
                    "The motor controller detected DC-bus voltage above its protection limit through the named software or hardware path.",
                    "High pack/DC-bus voltage, regeneration at high state of charge, voltage-sense error, or controller power-stage/supply fault.",
                    "Stop riding, capture DC-bus and pack voltage plus BMS overvoltage codes, and service the vehicle if the reading or code persists.");
        }
        if (d.contains("dc bus undervoltage") || d.contains("drive power under-voltage")) {
            return ref("INVERTER", "CRITICAL",
                    "The inverter drive/DC bus fell below the controller's required operating voltage.",
                    "Low pack voltage or sag, contactor/precharge or high-voltage connection resistance, DC-bus sensing fault, or an internal drive-supply fault.",
                    "Stop drive commands. Compare BMS pack voltage with MCU DC-bus voltage under the same timestamp and inspect related precharge, undervoltage and supply codes through qualified service.");
        }
        if (d.contains("power supplyof drive board") || d.contains("low-voltage power supply")) {
            return ref("INVERTER", "CRITICAL",
                    "An internal motor-controller drive-board supply was outside its allowed upper or lower limit.",
                    "Auxiliary supply instability, internal regulator or gate-drive supply fault, wiring/ground issue, or an inaccurate supply monitor.",
                    "Do not command torque. Check auxiliary-supply and reset history, then use qualified inverter diagnosis; this code does not establish that the traction battery is faulty.");
        }
        if (d.contains("motor parameter tuning")) {
            return ref("INVERTER", "WARNING",
                    "The motor-controller parameter-identification or tuning procedure did not finish with a valid result.",
                    "Motor unable to rotate as required, unsafe test conditions, incorrect motor/controller pairing, phase or position-sensor fault, or interrupted calibration.",
                    "Resolve phase, Hall, resolver/encoder and supply faults first. Repeat only the approved service calibration with the driven wheel safely unloaded and all documented prerequisites met.");
        }
        if (d.contains("stalling")) {
            return ref("INVERTER", "CRITICAL",
                    "The controller detected commanded torque/current without the expected motor movement and entered its Grade 3 stall protection state.",
                    "Mechanically blocked drivetrain, excessive load, phase loss, incorrect position feedback, motor fault, or inverter current-control fault.",
                    "Release the throttle and do not repeatedly command torque. Check for mechanical binding and correlate speed, current, phase and position-sensor faults before qualified service.");
        }
        if (d.contains("over speed")) {
            return ref("INVERTER", "CRITICAL",
                    "The controller calculated motor speed above its Grade 3 limit.",
                    "Actual overspeed, incorrect resolver/encoder feedback, calibration error, or controller speed-estimation fault.",
                    "Stop riding and preserve speed and position-feedback data. Inspect resolver/encoder and calibration state before the motor is driven again.");
        }
        if (d.contains("drive overload") || d.contains("drive protection") || d.contains("controller drive abnormal")) {
            return ref("INVERTER", d.contains("grade 3") || d.contains("abnormal") ? "CRITICAL" : "WARNING",
                    "The motor controller entered a factory drive-protection state. The bundled description does not expose the internal sub-condition.",
                    "Sustained electrical/mechanical load, inverter protection trigger, motor/phase fault, supply excursion, or another MCU fault that caused torque shutdown.",
                    "Treat companion MCU codes and the timestamped speed, current, voltage and temperature values as the root-cause evidence. Do not repeatedly clear and command drive.");
        }
        return undocumented("MCU", "INVERTER");
    }

    private static Reference vcuReference(String code, String d) {
        if ("921800".equals(code) || "921900".equals(code) || "921C00".equals(code)) {
            String source = "921800".equals(code) ? "motor controller" : "921900".equals(code) ? "BMS" : "electronic steering lock";
            return ref("COMMUNICATION", "WARNING",
                    "The VCU is relaying that the " + source + " reported a fault. This is a gateway summary, not enough information to diagnose the VCU or source component.",
                    "One or more source-ECU faults, source ECU unavailable or restarting, or a source status message that reports degraded operation.",
                    "Scan the " + source + " directly and use its specific DTC and status as the diagnostic starting point. Preserve this VCU summary for correlation rather than replacing the source code with it.");
        }
        if ("921D00".equals(code) || "921E00".equals(code)) {
            String side = "921D00".equals(code) ? "Android-facing" : "vehicle-facing";
            return ref("COMMUNICATION", "WARNING",
                    "The VCU detected an error on the " + side + " communication path to the handlebar controller (HBC). The two factory codes identify different interfaces.",
                    "HBC or peer power/wake issue, connector or communication wiring fault, interface process not responding, or corrupt/missing messages.",
                    "Check HBC button data and both communication paths separately, then inspect power, connectors and missing messages. Do not assume the handlebar switch pack itself has failed.");
        }
        if ("922400".equals(code) || "922500".equals(code)) {
            String axle = "922400".equals(code) ? "front" : "rear";
            return ref("SENSORS", "WARNING",
                    "The VCU reports the " + axle + " brake-pad-wear status. The signal can indicate actual wear or a wear-sensor circuit condition, depending on the fitted hardware.",
                    "Brake pad material at its service limit, damaged or disconnected wear sensor, connector corrosion, or wiring short/open.",
                    "Inspect pad thickness and braking hardware physically before relying on an electrical reset. Repair the sensor circuit if the pads are serviceable, then verify that the status changes.");
        }
        if ("922600".equals(code) || "923500".equals(code)) {
            boolean fast = "923500".equals(code);
            return ref("CHARGER", "WARNING",
                    "The VCU received a fault indication from the " + (fast ? "DC fast charger" : "slow/AC charger") + ". This summary code does not identify the charger sub-fault.",
                    "Charger internal protection, supply/EVSE problem, connector or authentication issue, requested-limit mismatch, timeout, or interrupted vehicle communication.",
                    "End charging safely and inspect the charger/EVSE status plus BMS voltage, current, temperature and contactor faults from the same session. Diagnose the reported sub-fault before retrying.");
        }

        String mode = vcuFailureMode(d);
        if (mode != null) {
            String component = vcuComponent(code);
            boolean hv = code.startsWith("9239") || code.startsWith("923B")
                    || code.startsWith("923C") || code.startsWith("923D") || code.startsWith("923E");
            return ref(vcuCategory(code), hv ? "CRITICAL" : "WARNING",
                    vcuContext(component, mode, hv),
                    vcuCauses(component, mode),
                    vcuGuidance(code, component, mode, hv));
        }
        return undocumented("VCU", "SENSORS");
    }

    private static String vcuFailureMode(String d) {
        if (d.contains("overtemperature")) return "overtemperature";
        if (d.contains("overcurrent")) return "overcurrent";
        if (d.contains("overvoltage")) return "overvoltage";
        if (d.contains("undervoltage")) return "undervoltage";
        if (d.contains("short")) return "short-circuit";
        if (d.contains("open")) return "open-circuit";
        return null;
    }

    private static String vcuComponent(String code) {
        String prefix = code.length() >= 4 ? code.substring(0, 4) : code;
        if ("9207".equals(prefix)) return "low-beam headlamp";
        if ("9208".equals(prefix)) return "high-beam headlamp";
        if ("9209".equals(prefix)) return "rear position lamp";
        if ("920A".equals(prefix)) return "number-plate lamp";
        if ("920B".equals(prefix)) return "brake lamp";
        if ("920C".equals(prefix)) return "front position lamp";
        if ("920D".equals(prefix)) return "front-left indicator";
        if ("920E".equals(prefix)) return "front-right indicator";
        if ("920F".equals(prefix)) return "rear-left indicator";
        if ("9210".equals(prefix)) return "rear-right indicator";
        if ("9211".equals(prefix)) return "horn";
        if ("9213".equals(prefix)) return "seat lock";
        if ("9214".equals(prefix)) return "head-unit supply";
        if ("9215".equals(prefix)) return "side-stand sensor supply";
        if ("9216".equals(prefix)) return "handlebar-controller supply";
        if ("9217".equals(prefix)) return "USB charger";
        if ("9236".equals(prefix)) return "speaker 1";
        if ("9237".equals(prefix)) return "speaker 2";
        if ("9238".equals(prefix)) return "CPW circuit";
        if ("9239".equals(prefix)) return "fast-charge positive contactor circuit";
        if ("923B".equals(prefix) || "923C".equals(prefix)
                || "923D".equals(prefix) || "923E".equals(prefix)) return "vehicle DC-DC converter";
        if ("923F".equals(prefix)) return "electronic steering lock";
        if ("9240".equals(prefix)) return "microphone circuit";
        return "named VCU circuit";
    }

    private static String vcuCategory(String code) {
        if (code.compareTo("920700") >= 0 && code.compareTo("921099") <= 0) return "LIGHTING";
        if (code.startsWith("9213") || code.startsWith("923F")) return "LOCKS";
        if (code.startsWith("9211") || code.startsWith("9236")
                || code.startsWith("9237") || code.startsWith("9240")) return "AUDIO";
        if (code.startsWith("9239")) return "CHARGER";
        if (code.startsWith("923B") || code.startsWith("923C")
                || code.startsWith("923D") || code.startsWith("923E")) return "CURRENT & FETS";
        return "SENSORS";
    }

    private static String vcuContext(String component, String mode, boolean highVoltage) {
        if ("vehicle DC-DC converter".equals(component)) {
            return "The VCU reported a " + mode + " condition from the vehicle DC-DC converter monitor. This can affect the low-voltage supply but does not identify the failed part by itself.";
        }
        String voltage = highVoltage ? " high-voltage" : " low-voltage";
        return "The VCU's" + voltage + " circuit diagnostics reported a " + mode + " condition on the " + component + ". The failure mode identifies the circuit behavior, not a confirmed failed component.";
    }

    private static String vcuCauses(String component, String mode) {
        if ("open-circuit".equals(mode)) {
            return "Disconnected connector, broken wire or ground return, failed " + component + ", or a fault in the driver's diagnostic path.";
        }
        if ("short-circuit".equals(mode)) {
            return "Pinched or damaged wiring, water/corrosion in a connector, an internally shorted " + component + ", or a failed driver channel.";
        }
        if ("overcurrent".equals(mode)) {
            return "Shorted or incorrect load, stalled actuator, harness damage, excessive converter load, or a failing output/power stage.";
        }
        if ("overtemperature".equals(mode)) {
            return "Repeated overload or short, high duty cycle or ambient temperature, poor thermal transfer, or a failing driver/power stage. This does not necessarily mean the external load itself is hot.";
        }
        if ("overvoltage".equals(mode)) {
            return "DC-DC regulation fault, load-dump or supply transient, incorrect voltage feedback, wiring/ground fault, or an unstable low-voltage battery connection.";
        }
        return "Excessive low-voltage load or weak auxiliary supply, converter regulation fault, high-resistance wiring/ground, or inaccurate voltage feedback.";
    }

    private static String vcuGuidance(String code, String component, String mode, boolean highVoltage) {
        if (highVoltage) {
            return "Stop charging or riding if the condition is active. Preserve charger, contactor, pack and low-voltage-bus data. Do not probe or cycle high-voltage circuits; use qualified high-voltage service.";
        }
        if (code.startsWith("9207") || code.startsWith("9208") || code.startsWith("9209")
                || code.startsWith("920B") || code.startsWith("920D") || code.startsWith("920E")
                || code.startsWith("920F") || code.startsWith("9210")) {
            return "Verify the safety-related lamp actually operates before riding. Save the code/status, inspect its connector, wiring and ground, and do not repeatedly actuate a shorted or overheating output.";
        }
        if (code.startsWith("9215") || code.startsWith("9216")) {
            return "Do not ride if side-stand or handlebar controls are unreliable. Compare the live input state with the physical control, inspect supply and wiring, then rescan after repair.";
        }
        return "Save the code and status before clearing. Inspect the " + component + " connector, wiring, ground and load; verify operation only when safe, and do not repeatedly reactivate a " + mode + " output.";
    }

    private static Reference undocumented(String ecu, String category) {
        return ref(category, "WARNING",
                "This is a factory-defined " + ecu + " code. Ola's bundled reference supplies the code and description but no code-specific root-cause or repair procedure.",
                "No code-specific cause is documented in the bundled diagnostic data. Related ECU codes, live values, fault-frame state and the operating condition are required to narrow it down.",
                "Record the raw DTC status and surrounding data before clearing. Diagnose companion codes first and escalate to the relevant qualified service path if the condition repeats.");
    }

    private static Reference ref(String category, String priority, String context,
                                 String causes, String guidance) {
        return new Reference(category, priority, context, causes, guidance);
    }

    private static final class Reference {
        final String category;
        final String priority;
        final String context;
        final String causes;
        final String guidance;

        Reference(String category, String priority, String context, String causes, String guidance) {
            this.category = category;
            this.priority = priority;
            this.context = context;
            this.causes = causes;
            this.guidance = guidance;
        }
    }
}
