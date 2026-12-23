/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:4BC5A1A768 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

// SOLA-PROV:4BC5A1A768 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
enum VehicleSystem {
    BATTERY("Battery & Charging", R.drawable.ic_sola_battery, "Cell voltages, pack health and charging"),
    MOTOR("Motor & Inverter", R.drawable.ic_motor, "Torque, speed and temperatures"),
    CONTROLS("Vehicle Controls", R.drawable.ic_vcu_controller, "Handlebars, lights and interlocks"),
    AUXILIARY("12V Supply", R.drawable.ic_sola_aux, "Auxiliary battery and DC/DC rails"),
    HEAD_UNIT("Head Unit", R.drawable.ic_head_unit_robot, "Display, MoveOS and connectivity");

    boolean inPowertrain() {
        return this == BATTERY || this == MOTOR;
    }

    final String title;
    final int icon;
    final String description;

    VehicleSystem(String title, int icon, String description) {
        this.title = title;
        this.icon = icon;
        this.description = description;
    }
}
