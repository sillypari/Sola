package dev.sola;

enum VehicleSystem {
    BATTERY("Battery & charging", R.drawable.ic_sola_battery, "Cell voltages, pack health and charging"),
    MOTOR("Motor & inverter", R.drawable.ic_motor, "Torque, speed and temperatures"),
    CONTROLS("Vehicle controls", R.drawable.ic_vcu_controller, "Handlebars, lights and interlocks"),
    AUXILIARY("12 V supply", R.drawable.ic_sola_aux, "Auxiliary battery and DC/DC rails"),
    HEAD_UNIT("Head unit", R.drawable.ic_head_unit_robot, "Display, MoveOS and connectivity");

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
