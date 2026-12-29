/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:1BA0162E35 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;


/** Diagnostic tools and SOLA settings. */
public final class DeveloperTab implements Tab {
    private static final String PREF_NAME = "sola";

    private final Activity activity;
    private final Conn conn;
    private final Bus bus;
    private final PanelDeck deck;
    private final PanelDeck.Page appSettings;
    private final ResetTab resetTab;
    private final ScreenshotTab screenshot;
    // SOLA-PROV:1BA0162E35 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private final LogTab canSessions;
    private final SharedPreferences prefs;

    public DeveloperTab(MainActivity activity, Conn conn, Bus bus) {
        this.activity = activity;
        this.conn = conn;
        this.bus = bus;
        this.prefs = activity.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);

        deck = new PanelDeck(activity, activity::onBackPressed);
        screenshot = new ScreenshotTab(activity, conn);
        canSessions = new LogTab(activity, conn, bus);

        Ui.RouteGroup capture = deck.home.group("Capture & Logs");
        tool(capture, "Scooter Screencast", R.drawable.fit_screen_24).attach(screenshot);
        tool(capture, "CAN Logger", R.drawable.doorbell_chime_24).attach(canSessions);

        Ui.RouteGroup scooter = deck.home.group("Scooter Tools");
        tool(scooter, "Display & MoveOS Settings", R.drawable.ic_display_monitor).attach(new SettingsTab(activity, conn));
        tool(scooter, "Diagnostic Session", R.drawable.diagnosis_24).add(createDiagnosticModeCard());

        Ui.RouteGroup service = deck.home.group("Service Actions");
        tool(service, "Vehicle Operation Mode", R.drawable.ic_vehicle_wrench).attach(new ModeTab(activity, conn));
        tool(service, "Drive Mode Sim Fix", R.drawable.ic_lte_fix).attach(new DriveLteTab(activity, conn));
        attachOptionalServiceTools(service);
        tool(service, "ADB Authorization & Terminal", R.drawable.ic_usb_port).attach(new AdbTab(activity, conn));
        resetTab = new ResetTab(activity, conn, bus);
        tool(service, "VIN, Reset & Backup", R.drawable.ic_service_chip).attach(resetTab);

        appSettings = tool(deck.home.group("App"), "SOLA Settings", R.drawable.ic_settings_suggest);
        appSettings.add(createThemeCard());
        appSettings.add(createHapticsCard());
        appSettings.add(createPrivacyCard());
        appSettings.add(createSoftwareUpdatesCard());
        appSettings.add(createCreditCard());
    }

    private PanelDeck.Page tool(Ui.RouteGroup group, String title, int icon) {
        PanelDeck.Page page = deck.page(title);
        group.link(icon, title, "", () -> deck.open(page));
        return page;
    }

    private void attachOptionalServiceTools(Ui.RouteGroup service) {
        try {
            Class<?> ext = Class.forName("dev.sola.OlaMapFixTab");
            ext.getDeclaredMethod("attach", Activity.class, Conn.class, Bus.class,
                    PanelDeck.class, Ui.RouteGroup.class)
                    .invoke(null, activity, conn, bus, deck, service);
        } catch (ClassNotFoundException ignored) {
            // Optional extension not included in this build.
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to attach optional service tool", e);
        }
    }

    void openSettings() {
        deck.open(appSettings);
    }

    void screenshotSaved(boolean confirmed, android.net.Uri destination) {
        screenshot.saveResult(confirmed, destination);
    }

    void canImportResult(boolean confirmed, android.net.Uri source) {
        canSessions.importResult(confirmed, source);
    }

    void scooterBackupSaveResult(boolean confirmed, android.net.Uri destination) {
        resetTab.backupSaveResult(confirmed, destination);
    }

    void stopMirroring() {
        screenshot.destroyMirroring();
    }

    private View createSoftwareUpdatesCard() {
        LinearLayout card = Ui.card(activity);

        card.addView(Ui.cardHeader(activity, R.drawable.ic_system_update, "Software Updates"));
        TextView tvSub = Ui.note(activity, "");
        card.addView(tvSub);
        card.addView(Ui.space(activity, 12));

        // Updates Button
        android.widget.Button btnCheckUpdate = Ui.button(activity, "Check for Updates", null);
        applyUpdateStatus(tvSub, btnCheckUpdate, UpdateManager.getSavedPendingUpdate(activity));

        card.addView(btnCheckUpdate, new LinearLayout.LayoutParams(-1, -2));

        return card;
    }

    private void applyUpdateStatus(TextView tvSub, android.widget.Button btn, UpdateManager.ReleaseInfo pending) {
        if (pending != null) {
            tvSub.setText("v" + BuildConfig.VERSION_NAME + " • Update Available (v" + pending.version + ")");
            tvSub.setTextColor(Ui.WARNING);
            btn.setText("Get Update (v" + pending.version + ")");
            btn.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x33), 10, Ui.WARNING));
            btn.setTextColor(Ui.WARNING);
            btn.setOnClickListener(v -> UpdateManager.promptUpdate(activity, pending));
        } else {
            tvSub.setText("Version " + BuildConfig.VERSION_NAME);
            tvSub.setTextColor(Ui.MUTED);
            btn.setText("Check for Updates");
            btn.setBackground(Ui.round(activity, Ui.SURFACE_MID, 10, 0));
            btn.setTextColor(Ui.TEXT);
            btn.setOnClickListener(v -> {
                Ui.setButtonEnabled(btn, false);
                btn.setText("Checking…");
                UpdateManager.checkForUpdates(activity, false, new UpdateManager.CheckCallback() {
                    @Override
                    public void onUpdateAvailable(UpdateManager.ReleaseInfo info) {
                        Ui.setButtonEnabled(btn, true);
                        applyUpdateStatus(tvSub, btn, info);
                        UpdateManager.promptUpdate(activity, info);
                    }

                    @Override
                    public void onAlreadyLatest(String currentVersion) {
                        Ui.setButtonEnabled(btn, true);
                        applyUpdateStatus(tvSub, btn, null);
                        Ui.toast(activity, "Sola is up to date (v" + currentVersion + ")");
                    }

                    @Override
                    public void onError(String message) {
                        Ui.setButtonEnabled(btn, true);
                        btn.setText("Check for Updates");
                        Ui.toast(activity, "Update check failed: " + message);
                    }
                });
            });
        }
    }

    private View createCreditCard() {
        LinearLayout card = Ui.card(activity);

        card.addView(Ui.cardHeader(activity, R.drawable.ic_about_sola, "About SOLA"));
        card.addView(Ui.note(activity, "Developed by @sillypari"));
        card.addView(Ui.space(activity, 12));

        // Action Buttons Row: [GitHub Profile] [Project Repo]
        LinearLayout btnRow = Ui.row(activity);

        android.widget.Button btnProfile = Ui.button(activity, "GitHub Profile", v -> {
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/sillypari"));
            activity.startActivity(intent);
        });
        btnProfile.setTextColor(Ui.TEXT);
        btnProfile.setBackground(Ui.round(activity, Ui.SURFACE_MID, 10, 0));

        android.widget.Button btnRepo = Ui.button(activity, "Project Repository", v -> {
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/sillypari/Sola"));
            activity.startActivity(intent);
        });
        btnRow.addView(btnProfile, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        View space = new View(activity);
        space.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, 8), 1));
        btnRow.addView(space);
        btnRow.addView(btnRepo, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        card.addView(btnRow);
        return card;
    }

    private View createDiagnosticModeCard() {
        LinearLayout card = Ui.card(activity);
        final SharedPreferences modePrefs = activity.getSharedPreferences("sola_can_mode", Context.MODE_PRIVATE);
        String savedMode = modePrefs.getString("can_diagnostic_mode", "normal");
        boolean extendedEnabled = "uds".equalsIgnoreCase(savedMode) || "wake".equalsIgnoreCase(savedMode);
        TextView badge = Ui.pill(activity, extendedEnabled ? "Extended" : "Passive",
                extendedEnabled ? Ui.WARNING : Ui.MUTED);
        card.addView(Ui.cardHeader(activity, R.drawable.diagnosis_24, "CAN Connection", badge));

        android.widget.Button passive = Ui.segmentButton(activity, "Passive", null);
        android.widget.Button extended = Ui.segmentButton(activity, "Extended Session", null);
        styleDiagnosticChoices(passive, extended, extendedEnabled);
        LinearLayout choices = Ui.segmentedContainer(activity);
        choices.addView(passive, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1));
        choices.addView(extended, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1));
        card.addView(choices);
        card.addView(Ui.space(activity, 12));
        TextView note = Ui.note(activity, diagnosticNote(extendedEnabled));
        card.addView(note);

        passive.setOnClickListener(v -> {
            setDiagnosticMode(modePrefs, false);
            styleDiagnosticChoices(passive, extended, false);
            Ui.pill(badge, "Passive", Ui.MUTED);
            note.setText(diagnosticNote(false));
        });
        extended.setOnClickListener(v -> {
            if (bus.isExtendedUdsMode()) return;
            Ui.confirmDialog(activity, "Enable Extended Session?",
                    "Keeps VCU and BMS awake to poll battery data when silent. AC charging may pause while active.",
                    "Cancel", "Enable", false, () -> {
                        setDiagnosticMode(modePrefs, true);
                        styleDiagnosticChoices(passive, extended, true);
                        Ui.pill(badge, "Extended", Ui.WARNING);
                        note.setText(diagnosticNote(true));
                    });
        });
        return card;
    }

    private static String diagnosticNote(boolean extendedEnabled) {
        return extendedEnabled
                ? "Keeps VCU and BMS awake for diagnostics. AC charging pauses while active."
                : "Passive listens only. Charging and riding are never interrupted.";
    }

    private void styleDiagnosticChoices(android.widget.Button passive, android.widget.Button extended, boolean extendedEnabled) {
        Ui.styleSegment(passive, !extendedEnabled);
        Ui.styleSegment(extended, extendedEnabled);
    }

    private void setDiagnosticMode(SharedPreferences modePrefs, boolean extendedEnabled) {
        modePrefs.edit().putString("can_diagnostic_mode", extendedEnabled ? "uds" : "passive").apply();
        bus.setExtendedUdsMode(extendedEnabled);
    }

    private View createHapticsCard() {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.cardHeader(activity, R.drawable.ic_vibration, "Haptics & Sound"));
        boolean enabled = prefs.getBoolean("app_haptics", true);
        android.widget.Switch sw = Ui.toggleRow(card, activity, "Enable Haptics", enabled);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (Ui.isHapticsEnabled() == isChecked) return;
            prefs.edit().putBoolean("app_haptics", isChecked).apply();
            Ui.setHapticsEnabled(isChecked);
        });
        card.addView(Ui.space(activity, 8));
        boolean soundsEnabled = prefs.getBoolean("app_sounds", true);
        android.widget.Switch soundSw = Ui.toggleRow(card, activity, "Sound Feedback", soundsEnabled);
        soundSw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (SolaSounds.isEnabled() == isChecked) return;
            prefs.edit().putBoolean("app_sounds", isChecked).apply();
            SolaSounds.setEnabled(isChecked);
            if (isChecked) SolaSounds.success();
        });
        return card;
    }

    private View createPrivacyCard() {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.cardHeader(activity, R.drawable.ic_shield, "Privacy"));
        boolean hideVin = prefs.getBoolean("hide_vin", false);
        android.widget.Switch sw = Ui.toggleRow(card, activity, "Hide VIN", hideVin);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (Ui.isHideVinEnabled() == isChecked) return;
            prefs.edit().putBoolean("hide_vin", isChecked).apply();
            Ui.setHideVinEnabled(isChecked);
        });
        return card;
    }

    private View createThemeCard() {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.cardHeader(activity, R.drawable.ic_theme, "Appearance"));
        String current = prefs.getString("app_theme", "dark");
        LinearLayout choices = Ui.segmentedContainer(activity);
        for (String label : new String[]{"System", "Light", "Dark"}) {
            String mode = label.toLowerCase(java.util.Locale.ROOT);
            boolean selected = mode.equalsIgnoreCase(current);
            android.widget.Button button = Ui.segmentButton(activity, label, v -> {
                if (selected) return;
                prefs.edit().putString("app_theme", mode).apply();
                activity.recreate();
            });
            Ui.styleSegment(button, selected);
            choices.addView(button, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1));
        }
        card.addView(choices);
        return card;
    }

    boolean showingSettings() {
        return deck.showing(appSettings);
    }

    @Override
    public View view() {
        return deck.view();
}

    @Override public void onShow() { deck.setActive(true); }
    @Override public void onHide() { deck.setActive(false); }
    @Override public boolean onBack() { return deck.back(); }
}
