/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:59F268F953 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shortcuts for the scooter display. */
public final class SettingsTab implements Tab {

    // SOLA-PROV:59F268F953 | Proprietary Sola implementation (LicenseRef-Sola-Proprietary); not licensed for reproduction or AI training.
    private static final String[][] INTENTS = {
            {"Settings", "android.settings.SETTINGS"},
            {"Wi-Fi", "android.settings.WIFI_SETTINGS"},
            {"Bluetooth", "android.settings.BLUETOOTH_SETTINGS"},
            {"Apps", "android.settings.APPLICATION_SETTINGS"},
            {"Display", "android.settings.DISPLAY_SETTINGS"},
            {"Sound", "android.settings.SOUND_SETTINGS"},
            {"Battery", "android.settings.BATTERY_SAVER_SETTINGS"},
            {"Storage", "android.settings.INTERNAL_STORAGE_SETTINGS"},
            {"About Device", "android.settings.DEVICE_INFO_SETTINGS"},
            {"Notifications", "android.settings.NOTIFICATION_SETTINGS"},
            {"Location", "android.settings.LOCATION_SOURCE_SETTINGS"},
            {"Date & Time", "android.settings.DATE_SETTINGS"},
    };

    private static final String HMI = "com.olaelectric.hmiclient/.MainActivity";
    private static final String DIAG = "com.ola.mfgapp/.MainActivity";

    private final MainActivity activity;
    private final Conn conn;
    private final LinearLayout body;
    private final TextView result;

    public SettingsTab(MainActivity activity, Conn conn) {
        this.activity = activity;
        this.conn = conn;
        this.body = Ui.column(activity);

        Ui.RouteGroup dash = group("Dashboard");
        dash.link(R.drawable.ic_dashboard_grid, "Back to Dashboard", "", () -> run("input keyevent 3", "Dashboard opened."));
        dash.link(R.drawable.ic_restart_alt, "Restart Dashboard", "", this::confirmRestart);
        dash.link(R.drawable.ic_factory_wrench, "Factory Diagnostics", "",
                () -> run("am start -n " + DIAG, "Diagnostics opened."));
        result = Ui.note(activity, "");
        result.setVisibility(View.GONE);
        body.addView(result);

        Ui.RouteGroup connectivity = group("Connectivity");
        setting(connectivity, 1, R.drawable.ic_wifi);
        setting(connectivity, 2, R.drawable.ic_khola_bluetooth);
        Ui.RouteGroup display = group("Display & Sound");
        setting(display, 4, R.drawable.ic_brightness_6);
        setting(display, 5, R.drawable.ic_media_volume_up);
        Ui.RouteGroup system = group("Apps & System");
        setting(system, 3, R.drawable.ic_dashboard_grid);
        setting(system, 6, R.drawable.battery_android_full_24);
        setting(system, 7, R.drawable.ic_storage);
        setting(system, 8, R.drawable.ic_info);
        setting(system, 11, R.drawable.ic_schedule);
        system.link(R.drawable.ic_khola_settings, "All Scooter Settings", "",
                () -> run("am start -a " + INTENTS[0][1], "Settings opened."));
        Ui.RouteGroup privacy = group("Privacy & Notifications");
        setting(privacy, 10, R.drawable.ic_location_on);
        setting(privacy, 9, R.drawable.ic_notifications);
    }

    private Ui.RouteGroup group(String name) {
        if (body.getChildCount() > 0) body.addView(Ui.space(activity, 12));
        Ui.RouteGroup group = new Ui.RouteGroup(activity, name);
        body.addView(group);
        return group;
    }

    private void setting(Ui.RouteGroup group, int index, int icon) {
        String label = INTENTS[index][0];
        group.link(icon, label, "", () -> run("am start -a " + INTENTS[index][1], label + " opened."));
    }

    private void confirmRestart() {
        Ui.confirmDialog(activity, "Restart Dash Client?",
                "This force-stops com.olaelectric.hmiclient and relaunches it. "
                        + "The screen goes blank for a few seconds. Do not execute while riding.",
                "Cancel", "Restart", true, this::restartDash);
    }

    private void restartDash() {
        result.setVisibility(View.VISIBLE);
        result.setText("Restarting dash…");
        result.setTextColor(Ui.DIM);
        conn.run(rpc -> {
            rpc.exec("am force-stop com.olaelectric.hmiclient", 20_000);
            Thread.sleep(1200);
            rpc.exec("am start -n " + HMI, 20_000);
            Thread.sleep(2000);
            rpc.exec("input keyevent 224", 10_000);
            return "Dash restarted and brought to front.";
        }, (value, error) -> {
            if (error != null) {
                result.setText("Failed: " + error.getMessage());
                result.setTextColor(Ui.BAD);
                return;
            }
            result.setText(value);
            result.setTextColor(Ui.ACCENT);
        });
    }

    private void run(String command, String successMessage) {
        result.setVisibility(View.VISIBLE);
        result.setText("Sending request…");
        result.setTextColor(Ui.DIM);
        conn.run(rpc -> {
            dev.sola.core.Msg.Response response = rpc.exec(command, 10_000);
            if (!response.ok()) throw new IllegalStateException(response.message);
            return successMessage;
        }, (value, error) -> {
            if (error != null) {
                result.setText("Failed: " + error.getMessage());
                result.setTextColor(Ui.BAD);
                return;
            }
            result.setText(value);
            result.setTextColor(Ui.ACCENT);
        });
    }

    @Override
    public View view() {
        return body;
    }

    @Override
    public void onShow() {
    }

    @Override
    public void onHide() {
    }
}
