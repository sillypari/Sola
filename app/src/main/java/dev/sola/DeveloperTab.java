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
    private final ScreenshotTab screenshot;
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

        Ui.RouteGroup capture = deck.home.group("Capture & logs");
        tool(capture, "Scooter screencast", R.drawable.fit_screen_24).attach(screenshot);
        tool(capture, "CAN Logger and Report", R.drawable.doorbell_chime_24).attach(canSessions);

        Ui.RouteGroup scooter = deck.home.group("Scooter tools");
        tool(scooter, "Display & MoveOS settings", R.drawable.ic_display_monitor).attach(new SettingsTab(activity, conn));
        tool(scooter, "Diagnostic session", R.drawable.diagnosis_24).add(createDiagnosticModeCard());

        Ui.RouteGroup service = deck.home.group("Service actions");
        tool(service, "Vehicle operation mode", R.drawable.ic_vehicle_wrench).attach(new ModeTab(activity, conn));
        tool(service, "Drive-mode LTE fix", R.drawable.ev_mobiledata_badge_24).attach(new DriveLteTab(activity, conn));
        tool(service, "ADB authorization & terminal", R.drawable.ic_usb_port).attach(new AdbTab(activity, conn));
        tool(service, "VIN, reset & backup", R.drawable.ic_service_chip).attach(new ResetTab(activity, conn, bus));

        appSettings = tool(deck.home.group("App"), "SOLA settings", R.drawable.ic_settings_suggest);
        appSettings.add(createThemeCard());
        appSettings.add(createHapticsCard());
        appSettings.add(createSoftwareUpdatesCard());
        appSettings.add(createCreditCard());
    }

    private PanelDeck.Page tool(Ui.RouteGroup group, String title, int icon) {
        PanelDeck.Page page = deck.page(title);
        group.link(icon, title, "", () -> deck.open(page));
        return page;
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

    void stopMirroring() {
        screenshot.destroyMirroring();
    }

    private View createSoftwareUpdatesCard() {
        LinearLayout card = Ui.card(activity);

        card.addView(Ui.cardHeader(activity, R.drawable.ic_system_update, "Software updates"));
        TextView tvSub = Ui.note(activity, "");
        card.addView(tvSub);
        card.addView(Ui.space(activity, 10));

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
                btn.setEnabled(false);
                btn.setText("Checking...");
                UpdateManager.checkForUpdates(activity, false, new UpdateManager.CheckCallback() {
                    @Override
                    public void onUpdateAvailable(UpdateManager.ReleaseInfo info) {
                        btn.setEnabled(true);
                        applyUpdateStatus(tvSub, btn, info);
                        UpdateManager.promptUpdate(activity, info);
                    }

                    @Override
                    public void onAlreadyLatest(String currentVersion) {
                        btn.setEnabled(true);
                        applyUpdateStatus(tvSub, btn, null);
                        android.widget.Toast.makeText(activity, "Sola is up to date (v" + currentVersion + ")", android.widget.Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(String message) {
                        btn.setEnabled(true);
                        btn.setText("Check for Updates");
                        android.widget.Toast.makeText(activity, "Update check failed: " + message, android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
            });
        }
    }

    private View createCreditCard() {
        LinearLayout card = Ui.card(activity);

        card.addView(Ui.cardHeader(activity, R.drawable.ic_about_sola, "About SOLA"));
        card.addView(Ui.note(activity, "Developed by @sillypari"));
        card.addView(Ui.space(activity, 10));

        // Action Buttons Row: [GitHub Profile] [Project Repo]
        LinearLayout btnRow = Ui.row(activity);

        android.widget.Button btnProfile = Ui.button(activity, "GitHub Profile", v -> {
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/sillypari"));
            activity.startActivity(intent);
        });
        btnProfile.setTextColor(Ui.TEXT);
        btnProfile.setBackground(Ui.round(activity, Ui.SURFACE_MID, 10, 0));

        android.widget.Button btnRepo = Ui.accent(activity, "Project Repository", v -> {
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
        card.addView(Ui.cardHeader(activity, R.drawable.diagnosis_24, "CAN connection"));
        final SharedPreferences modePrefs = activity.getSharedPreferences("sola_can_mode", Context.MODE_PRIVATE);
        String savedMode = modePrefs.getString("can_diagnostic_mode", "normal");
        boolean wakeEnabled = "wake".equalsIgnoreCase(savedMode) || "uds".equalsIgnoreCase(savedMode);
        android.widget.Button passive = Ui.button(activity, "Passive", null);
        android.widget.Button wake = Ui.button(activity, "Wake assist", null);
        styleDiagnosticChoices(passive, wake, wakeEnabled);
        LinearLayout choices = Ui.row(activity);
        choices.addView(passive, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1));
        LinearLayout.LayoutParams wakeParams = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1);
        wakeParams.setMarginStart(Ui.dp(activity, 8));
        choices.addView(wake, wakeParams);
        card.addView(choices);
        card.addView(Ui.space(activity, 8));
        card.addView(Ui.note(activity,
                "Passive only listens. Wake assist sends CAN network management 0x003 when the scooter is silent; diagnostic sessions run only when you start a test."));
        passive.setOnClickListener(v -> {
            setDiagnosticMode(modePrefs, false);
            styleDiagnosticChoices(passive, wake, false);
        });
        wake.setOnClickListener(v -> {
            if (bus.isWakeAssistEnabled()) return;
            Ui.dialog(activity)
                    .setTitle("Enable wake assist?")
                    .setMessage("When CAN is silent, SOLA may send network-management frame 0x003. It will not keep a UDS session open or poll ECUs in the background.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Enable", (dialog, which) -> {
                        setDiagnosticMode(modePrefs, true);
                        styleDiagnosticChoices(passive, wake, true);
                    }).show();
        });
        return card;
    }

    private void styleDiagnosticChoices(android.widget.Button passive, android.widget.Button wake, boolean wakeEnabled) {
        Ui.styleChoice(passive, !wakeEnabled);
        Ui.styleChoice(wake, wakeEnabled);
    }

    private void setDiagnosticMode(SharedPreferences modePrefs, boolean wakeEnabled) {
        modePrefs.edit().putString("can_diagnostic_mode", wakeEnabled ? "wake" : "passive").apply();
        bus.setWakeAssistEnabled(wakeEnabled);
    }

    private View createHapticsCard() {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.cardHeader(activity, R.drawable.ic_vibration, "Haptic feedback"));
        boolean enabled = prefs.getBoolean("app_haptics", true);
        android.widget.Button onBtn = Ui.button(activity, "On", null);
        android.widget.Button offBtn = Ui.button(activity, "Off", null);
        Ui.styleChoice(onBtn, enabled);
        Ui.styleChoice(offBtn, !enabled);

        LinearLayout choices = Ui.row(activity);
        choices.addView(onBtn, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1));
        LinearLayout.LayoutParams offParams = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1);
        offParams.setMarginStart(Ui.dp(activity, 8));
        choices.addView(offBtn, offParams);
        card.addView(choices);
        card.addView(Ui.space(activity, 8));
        card.addView(Ui.note(activity,
                "Tactile clicks when switching tabs, modes, and expandable cards."));

        onBtn.setOnClickListener(v -> {
            if (Ui.isHapticsEnabled()) return;
            prefs.edit().putBoolean("app_haptics", true).apply();
            Ui.setHapticsEnabled(true);
            Ui.styleChoice(onBtn, true);
            Ui.styleChoice(offBtn, false);
        });
        offBtn.setOnClickListener(v -> {
            if (!Ui.isHapticsEnabled()) return;
            prefs.edit().putBoolean("app_haptics", false).apply();
            Ui.setHapticsEnabled(false);
            Ui.styleChoice(onBtn, false);
            Ui.styleChoice(offBtn, true);
        });
        return card;
    }

    private View createThemeCard() {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.cardHeader(activity, R.drawable.ic_theme, "Appearance"));
        String current = prefs.getString("app_theme", "dark");
        LinearLayout choices = Ui.row(activity);
        for (String label : new String[]{"System", "Light", "Dark"}) {
            String mode = label.toLowerCase(java.util.Locale.ROOT);
            boolean selected = mode.equalsIgnoreCase(current);
            android.widget.Button button = Ui.button(activity, label, v -> {
                if (selected) return;
                prefs.edit().putString("app_theme", mode).apply();
                activity.recreate();
            });
            Ui.styleChoice(button, selected);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            if (choices.getChildCount() > 0) params.setMarginStart(Ui.dp(activity, 6));
            choices.addView(button, params);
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
