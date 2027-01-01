/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:56E4645266 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;


import dev.sola.core.Addr;
import dev.sola.core.Live;
import dev.sola.core.Msg;
import dev.sola.core.Rpc;
import dev.sola.core.VehicleInfo;
import dev.sola.core.VehicleReset;
import dev.sola.core.VinDecoder;

/** SOLA's shared navigation and scooter session. */
public final class MainActivity extends Activity implements Bus.Listener {
    private static final String PREFS = "sola";
    // SOLA-PROV:56E4645266 | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    private static final String KEY_ADDRESS = "address";
    private static final int WIFI_LOOKUP_PERMISSION = 41;
    private static final int OVERVIEW = 0;
    private static final int DIAGNOSTICS = 1;
    private static final int FAULTS = 2;
    private static final int TESTING = 3;
    private static final int DEVELOPER = 4;
    private static final String[] TAB_TITLES = {"Overview", "Diagnostics", "Faults", "Testing", "Developer"};
    private static final int[] TAB_ICONS = {
            R.drawable.ic_scooter, R.drawable.ic_diagnostics, R.drawable.ic_warning,
            R.drawable.ic_testing, R.drawable.ic_android_dev
    };

    private static final class RetainedState {
        final Conn conn;
        final Bus bus;
        final int activeTab;
        final VehicleInfo vehicleInfo;
        final boolean settingsOpen;

        RetainedState(Conn conn, Bus bus, int activeTab, VehicleInfo vehicleInfo, boolean settingsOpen) {
            this.conn = conn;
            this.bus = bus;
            this.activeTab = activeTab;
            this.vehicleInfo = vehicleInfo;
            this.settingsOpen = settingsOpen;
        }
    }

    private Conn conn;
    private final Tab[] tabs = new Tab[5];
    private final LinearLayout[] navItemContainers = new LinearLayout[5];
    private final LinearLayout[] navPillContainers = new LinearLayout[5];
    private final ImageView[] navIcons = new ImageView[5];
    private final TextView[] navLabels = new TextView[5];
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int settingsOrigin = -1;
    private boolean returningFromOverviewShortcut;

    private Bus bus;
    private FrameLayout contentFrame;
    private TextView liveBadge;
    private int rateBadgeMode;
    private Button btnConnect;
    private BrandWordmarkView brandLogo;
    private View brandContainer;
    private boolean brandWasConnected;
    private boolean brandWasLive;
    private Drawable connectPlug;
    private SearchingOutlineDrawable searchingRing;
    private String connectionLabel;
    private ConnectionPanel connectionPanel;
    private int currentTab = -1;
    private String currentAddress;
    private int connectionAttempt;
    private boolean connecting;
    private Runnable afterWifiPermission;
    private VehicleInfo currentVehicleInfo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String themeMode = prefs.getString("app_theme", "dark");
        boolean isSystemNight = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        Ui.applyTheme(themeMode, isSystemNight);
        Ui.setHapticsEnabled(prefs.getBoolean("app_haptics", true));
        Ui.setHideVinEnabled(prefs.getBoolean("hide_vin", false));
        SolaSounds.init(this);
        SolaSounds.setEnabled(prefs.getBoolean("app_sounds", true));

        // Configure Status Bar & Navigation Bar appearance for Light / Dark themes
        Window window = getWindow();
        window.setStatusBarColor(Ui.BG);
        window.setNavigationBarColor(Ui.SURFACE);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            View decor = window.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (!Ui.isDarkTheme()) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            decor.setSystemUiVisibility(flags);
        }

        RetainedState retained = (RetainedState) getLastNonConfigurationInstance();
        if (retained != null && retained.conn != null) {
            conn = retained.conn;
            bus = retained.bus;
            currentVehicleInfo = retained.vehicleInfo;
        } else if (CanRecordingService.activeBus() != null && CanRecordingService.activeConn() != null) {
            conn = CanRecordingService.activeConn();
            bus = CanRecordingService.activeBus();
        } else {
            conn = new Conn();
            bus = new Bus(this, conn);
            bus.start();
        }

        currentAddress = prefs.getString(KEY_ADDRESS, "");
        connectionPanel = new ConnectionPanel(this, conn);
        tabs[OVERVIEW] = new VehicleTab(this, conn, bus);
        tabs[DIAGNOSTICS] = new DiagnosticsTab(this, conn, bus);
        tabs[FAULTS] = new FaultsTab(this, conn, bus);
        tabs[TESTING] = new TestingTab(this, conn, bus);
        tabs[DEVELOPER] = new DeveloperTab(this, conn, bus);

        setContentView(buildRoot());
        int initialTab = retained != null ? retained.activeTab : (savedInstanceState != null ? savedInstanceState.getInt("active_tab", 0) : 0);
        selectTab(initialTab);
        if (retained != null && retained.settingsOpen) ((DeveloperTab) tabs[DEVELOPER]).openSettings();

        bus.attach(this);
        if (retained == null && !conn.ready()) {
            ui.postDelayed(connectionPanel::startAutomaticConnection, 350);
        }

        // Background update check runs in onResume() (always invoked after onCreate()).
        DiagnosticSync.dispatchAuto(this, null, null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        bus.enterForeground();
        if (brandLogo != null) brandLogo.resume();
        refreshConnection(bus.snapshot());
        UpdateManager.resumePendingInstall(this);

        UpdateManager.checkAuto(this, new UpdateManager.CheckCallback() {
            @Override
            public void onUpdateAvailable(UpdateManager.ReleaseInfo info) {
                UpdateManager.promptUpdate(MainActivity.this, info);
            }

            @Override
            public void onAlreadyLatest(String currentVersion) {
            }

            @Override
            public void onError(String message) {
            }
        });

        DiagnosticSync.dispatchAuto(this, bus != null ? bus.snapshot() : null, currentVehicleInfo);
    }

    @Override
    protected void onPause() {
        if (searchingRing != null) searchingRing.stop();
        if (brandLogo != null) brandLogo.stop();
        bus.leaveForeground();
        super.onPause();
    }

    @Override
    public Object onRetainNonConfigurationInstance() {
        if (bus != null) {
            bus.detach(this);
        }
        boolean settingsOpen = currentTab == DEVELOPER && ((DeveloperTab) tabs[DEVELOPER]).showingSettings();
        return new RetainedState(conn, bus, currentTab, currentVehicleInfo, settingsOpen);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("active_tab", currentTab);
    }

    @Override
    protected void onDestroy() {
        if (searchingRing != null) searchingRing.stop();
        if (brandLogo != null) brandLogo.stop();
        cancelConnect();
        if (connectionPanel != null) connectionPanel.close();
        if (currentTab >= 0) tabs[currentTab].onHide();
        if (bus != null) {
            bus.detach(this);
        }
        if (!isChangingConfigurations()) {
            if (tabs[DEVELOPER] instanceof DeveloperTab) {
                ((DeveloperTab) tabs[DEVELOPER]).stopMirroring();
            }
            if (bus != null && !bus.recorder().isRecording()) {
                bus.stop();
            }
            if (conn != null && (bus == null || !bus.recorder().isRecording())) {
                conn.close();
            }
            SolaSounds.release();
        }
        super.onDestroy();
    }

    @Override
    public void onTick(Live.Snapshot s) {
        if (conn.ready() && s != null && s.pps > 0) {
            DiagnosticSync.dispatchAuto(this, s, currentVehicleInfo);
        }
        refreshConnection(s);
    }

    private void refreshConnection(Live.Snapshot data) {
        if (btnConnect == null || liveBadge == null) return;
        boolean connected = conn.ready();
        if (brandLogo != null && connected && !brandWasConnected) Ui.confirm(brandLogo);
        if (connected && !brandWasConnected) {
            SolaSounds.connected();
        } else if (!connected && brandWasConnected) {
            SolaSounds.disconnected();
        }
        brandWasConnected = connected;
        boolean live = connected && data != null && data.frames > 0
                && !data.vehicleStale(System.currentTimeMillis(), 6000);
        if (connected && !live && brandWasLive) {
            SolaSounds.warning();
        }
        brandWasLive = live;
        boolean hasRate = connected;
        liveBadge.setVisibility(hasRate ? View.VISIBLE : View.GONE);
        if (hasRate) {
            liveBadge.setTextColor(live ? Ui.POSITIVE : Ui.MUTED);
            Ui.set(liveBadge, formatRateBadge(data));
        }
        boolean searching = connectionPanel != null && connectionPanel.isSearching();
        boolean busy = connecting || searching;
        boolean recording = bus != null && bus.recorder().isRecording();
        if (brandLogo != null) {
            BrandWordmarkView.State brandState = recording ? BrandWordmarkView.State.RECORDING
                    : live ? BrandWordmarkView.State.LIVE
                    : connected ? BrandWordmarkView.State.STALE
                    : busy ? BrandWordmarkView.State.SEARCHING
                    : BrandWordmarkView.State.IDLE;
            brandLogo.setState(brandState);
        }
        String label = searching ? "Searching" : connecting ? "Connecting" : connected ? "Connected" : "Connect";
        int btnColor = live ? Ui.POSITIVE : connected || busy ? Ui.TEXT : Ui.ACCENT_TEXT;
        btnConnect.setTextColor(btnColor);
        if (connectPlug != null) connectPlug.setTint(btnColor);
        if (!label.equals(connectionLabel)) {
            connectionLabel = label;
            Ui.set(btnConnect, label);
            if (searching) {
                if (searchingRing == null) searchingRing = new SearchingOutlineDrawable(this);
                btnConnect.setBackground(searchingRing);
                searchingRing.start();
            } else {
                if (searchingRing != null) searchingRing.stop();
                int fill = connected || busy ? Ui.SURFACE_HIGH : Ui.PRIMARY;
                btnConnect.setBackground(Ui.round(this, fill, 12, 0));
            }
            if (connected && !searching) Ui.confirm(btnConnect);
        } else if (searching && searchingRing != null) {
            searchingRing.start();
        }
        connectionPanel.refresh();
    }

    // ---------------------------------------------------------------- UI Layout

    private View buildRoot() {
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        // 1. Axiom Top App Bar
        LinearLayout topBar = Ui.row(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        topBar.setBackgroundColor(Ui.BG);

        // Left: Clean Brand Wordmark (transparent background, accented animated 'S' indicator)
        LinearLayout brandCol = Ui.row(this);
        brandContainer = brandCol;
        brandCol.setGravity(Gravity.CENTER_VERTICAL);
        brandCol.setPadding(0, 0, 0, 0);
        brandCol.setBackground(null);
        brandCol.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 34)));

        brandLogo = new BrandWordmarkView(this, "SOLA", 36f);
        brandLogo.setContentDescription("SOLA");
        LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        brandCol.addView(brandLogo, brandLp);
        brandCol.setClickable(true);
        brandCol.setFocusable(true);
        brandCol.setOnClickListener(v -> {
            Ui.haptic(v);
            brandLogo.playSheenWave();
        });
        brandCol.setOnLongClickListener(v -> {
            Ui.haptic(v);
            brandLogo.playSheenWave();
            return true;
        });

        topBar.addView(brandCol);
        Ui.reveal(brandCol, 40L);

        // Spacer to push right actions cleanly to the right
        View spacer = new View(this);
        topBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        // Right Actions: Live PPS Badge + Connect Button + Settings Gear (Old-style compact bar)
        LinearLayout rightActions = Ui.row(this);
        rightActions.setGravity(Gravity.CENTER_VERTICAL);

        liveBadge = Ui.text(this, "OFFLINE", 10, Ui.DIM);
        liveBadge.setTypeface(Ui.uiSemiBold(liveBadge.getContext()));
        liveBadge.setLetterSpacing(0f);
        liveBadge.setIncludeFontPadding(false);
        liveBadge.setGravity(Gravity.CENTER);
        liveBadge.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        liveBadge.setBackground(Ui.round(this, Ui.SURFACE_HIGH, 12, 0));
        liveBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        liveBadge.setClickable(true);
        liveBadge.setFocusable(true);
        liveBadge.setOnClickListener(v -> {
            Ui.haptic(v);
            rateBadgeMode = (rateBadgeMode + 1) % 3;
            Ui.set(liveBadge, formatRateBadge(telemetrySnapshot()));
            if (Ui.motionEnabled()) {
                liveBadge.animate().cancel();
                liveBadge.setScaleX(0.92f);
                liveBadge.setScaleY(0.92f);
                liveBadge.animate().scaleX(1f).scaleY(1f).setDuration(150L)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.8f))
                        .start();
            }
        });
        rightActions.addView(liveBadge, new LinearLayout.LayoutParams(-2, Ui.dp(this, 34)));

        btnConnect = new Button(this);
        btnConnect.setText("Connect");
        btnConnect.setAllCaps(false);
        btnConnect.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
        btnConnect.setTypeface(Ui.uiSemiBold(btnConnect.getContext()));
        btnConnect.setLetterSpacing(0f);
        btnConnect.setTextColor(Ui.ACCENT_TEXT);
        connectPlug = getDrawable(R.drawable.ic_connect_plug).mutate();
        int plugSize = Ui.dp(this, 14);
        connectPlug.setBounds(0, 0, plugSize, plugSize);
        connectPlug.setTint(Ui.ACCENT_TEXT);
        btnConnect.setCompoundDrawablesRelative(connectPlug, null, null, null);
        btnConnect.setCompoundDrawablePadding(Ui.dp(this, 5));
        btnConnect.setPadding(Ui.dp(this, 11), 0, Ui.dp(this, 11), 0);
        btnConnect.setMinHeight(Ui.dp(this, 34));
        btnConnect.setMinimumHeight(Ui.dp(this, 34));
        btnConnect.setStateListAnimator(null);
        btnConnect.setElevation(0);
        btnConnect.setBackground(Ui.round(this, Ui.PRIMARY, 12, 0));
        btnConnect.setOnClickListener(v -> showConnectionDialog());
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 34));
        cpLp.leftMargin = Ui.dp(this, 6);
        rightActions.addView(btnConnect, cpLp);

        topBar.addView(rightActions);
        root.addView(topBar);
        refreshConnection(telemetrySnapshot());

        // Divider
        View topDivider = new View(this);
        topDivider.setBackgroundColor(Ui.LINE);
        root.addView(topDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));

        // 2. Main Content Frame (Hosts current active tab)
        contentFrame = new FrameLayout(this);
        root.addView(contentFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 3. Axiom Material 3 Bottom Navigation Bar
        View botDivider = new View(this);
        botDivider.setBackgroundColor(Ui.LINE);
        root.addView(botDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));

        LinearLayout bottomNav = Ui.row(this);
        bottomNav.setBackgroundColor(Ui.SURFACE);
        // Added 20dp bottom padding for Android gesture navigation insets
        bottomNav.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        bottomNav.setMinimumHeight(Ui.dp(this, 64));

        for (int i = 0; i < TAB_TITLES.length; i++) {
            final int index = i;
            LinearLayout item = Ui.column(this);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));

            // Indicator Pill (pin) container for icon
            LinearLayout pill = Ui.column(this);
            pill.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 28));
            pill.setLayoutParams(pillLp);

            ImageView icon = new ImageView(this);
            icon.setImageResource(TAB_ICONS[i]);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
            pill.addView(icon, iconLp);

            TextView label = Ui.text(this, TAB_TITLES[i], 10.5f, Ui.MUTED);
            label.setTypeface(Ui.uiSemiBold(label.getContext()));
            label.setMaxLines(2);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, Ui.dp(this, 3), 0, 0);

            item.addView(pill);
            item.addView(label);

            item.setFocusable(true);
            item.setContentDescription(TAB_TITLES[i]);
            item.setOnClickListener(v -> {
                settingsOrigin = -1;
                returningFromOverviewShortcut = false;
                tabs[index].onBack();
                selectTab(index);
            });

            navItemContainers[i] = item;
            navPillContainers[i] = pill;
            navIcons[i] = icon;
            navLabels[i] = label;

            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            bottomNav.addView(item, itemLp);
        }

        root.addView(bottomNav);

        return root;
    }

    private void selectTab(int index) {
        if (index == currentTab || index < 0 || index >= tabs.length) return;
        int previousTab = currentTab;
        if (currentTab >= 0 && currentTab < tabs.length) {
            tabs[currentTab].onHide();
        }

        currentTab = index;
        contentFrame.removeAllViews();
        View incoming = tabs[index].view();
        contentFrame.addView(incoming, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (previousTab >= 0) Ui.reveal(incoming, 0L);

        // Update Material 3 Navigation Items & Active Indicator Pins
        for (int i = 0; i < TAB_TITLES.length; i++) {
            navItemContainers[i].setSelected(i == index);
            if (i == index) {
                navPillContainers[i].setBackground(Ui.round(this, Ui.PRIMARY, 20, 0));
                navIcons[i].setColorFilter(Ui.ACCENT_TEXT);
                navLabels[i].setTextColor(Ui.PRIMARY);
                if (i != previousTab) Ui.confirm(navPillContainers[i]);
            } else {
                navPillContainers[i].setBackground(null);
                navIcons[i].setColorFilter(Ui.MUTED);
                navLabels[i].setTextColor(Ui.MUTED);
            }
        }

        tabs[index].onShow();
    }

    void showCellSpread() {
        returningFromOverviewShortcut = true;
        selectTab(DIAGNOSTICS);
        ((DiagnosticsTab) tabs[DIAGNOSTICS]).openCellSpread();
    }

    void showMotorOutput() {
        returningFromOverviewShortcut = true;
        selectTab(DIAGNOSTICS);
        ((DiagnosticsTab) tabs[DIAGNOSTICS]).openMotorOutput();
    }

    void showCharging() {
        returningFromOverviewShortcut = true;
        selectTab(DIAGNOSTICS);
        ((DiagnosticsTab) tabs[DIAGNOSTICS]).openCharging();
    }

    void showFirmware() {
        returningFromOverviewShortcut = true;
        selectTab(DIAGNOSTICS);
        ((DiagnosticsTab) tabs[DIAGNOSTICS]).openFirmware();
    }

    void showBattery() {
        returningFromOverviewShortcut = true;
        selectTab(DIAGNOSTICS);
        ((DiagnosticsTab) tabs[DIAGNOSTICS]).openBattery();
    }

    void showHeadUnit() {
        returningFromOverviewShortcut = true;
        selectTab(DIAGNOSTICS);
        ((DiagnosticsTab) tabs[DIAGNOSTICS]).openHeadUnit();
    }

    void showFaults() {
        returningFromOverviewShortcut = true;
        selectTab(FAULTS);
    }

    void showConnectionDialog() {
        connectionPanel.show();
    }

    String savedAddress() { return currentAddress; }
    boolean isConnecting() { return connecting || connectionPanel != null && connectionPanel.isSearching(); }
    VehicleInfo vehicleInfo() { return currentVehicleInfo; }

    void useVcuVinWhenIdentityMissing(String vin) {
        VehicleInfo info = currentVehicleInfo;
        if (info == null || info.vinIdentity != null || !vin.matches("[A-HJ-NPR-Z0-9]{17}")
                || vin.equals(VehicleReset.ZERO_VIN)) {
            return;
        }
        VinDecoder.Identity identity = VinDecoder.decode(vin);
        if (!info.vin.isEmpty() && identity == null) return;
        info.vin = vin;
        info.vinIdentity = identity;
        refreshConnection(bus.snapshot());
    }

    Live.Snapshot telemetrySnapshot() { return bus.snapshot(); }
    String canState() { return bus.state(); }

    void connectionSearchChanged() {
        refreshConnection(bus.snapshot());
    }

    void cancelConnect() {
        afterWifiPermission = null;
        connectionAttempt++;
        connecting = false;
        refreshConnection(telemetrySnapshot());
    }

    void disconnectScooter() {
        cancelConnect();
        currentVehicleInfo = null;
        conn.clear();
        bus.reset();
        refreshConnection(telemetrySnapshot());
    }

    void connectScooter(String address) {
        connectScooter(address, false);
    }

    void connectFoundScooter(String address) {
        connectScooter(address, true);
    }

    private void connectScooter(String address, boolean requireIdentity) {
        if (connecting || conn.ready()) return;
        connecting = true;
        final int attempt = ++connectionAttempt;
        refreshConnection(telemetrySnapshot());
        new Thread(() -> {
            try {
                Net.Result result = Net.connect(getApplicationContext(), address, 4000);
                VehicleInfo initial = probeIdentity(result.rpc);
                if (requireIdentity && !initial.loaded) {
                    result.rpc.close();
                    throw new IllegalStateException("Address found, but the scooter did not identify itself. Check the address and tap Connect.");
                }
                runOnUiThread(() -> {
                    if (attempt != connectionAttempt || isDestroyed()) {
                        new Thread(result.rpc::close, "sola-close").start();
                        return;
                    }
                    installConnection(result, initial, address);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (attempt != connectionAttempt || isDestroyed()) return;
                    connecting = false;
                    connectionPanel.showOutcome(e.getMessage() == null ? "Could not connect to scooter." : e.getMessage());
                    refreshConnection(bus.snapshot());
                });
            }
        }, "sola-connect").start();
    }

    void withWifiLookupPermission(Runnable ready) {
        android.content.Context context = getApplicationContext();
        String permission = Build.VERSION.SDK_INT >= 33
                ? android.Manifest.permission.NEARBY_WIFI_DEVICES
                : android.Manifest.permission.ACCESS_FINE_LOCATION;
        if (!Net.hasWifiConnection(context) || checkSelfPermission(permission)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            ready.run();
            return;
        }
        afterWifiPermission = ready;
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{android.Manifest.permission.NEARBY_WIFI_DEVICES},
                    WIFI_LOOKUP_PERMISSION);
        } else {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION}, WIFI_LOOKUP_PERMISSION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != WIFI_LOOKUP_PERMISSION) return;
        Runnable ready = afterWifiPermission;
        afterWifiPermission = null;
        if (ready != null) ready.run();
    }

    void tryKnownScooter(java.util.function.BooleanSupplier searching, Runnable fallback) {
        android.content.Context context = getApplicationContext();
        String saved = currentAddress;
        new Thread(() -> {
            String hotspot = Net.connectedHotspotAddress(context);
            // Prefer the current Wi-Fi scooter over a saved address, and do not
            // auto-latch onto a remote global IPv6 during local scooter discovery
            // (users can still dial global IPv6 explicitly via Connect).
            String localSaved = isRemoteIpv6(saved) ? null : saved;
            java.util.Set<String> candidates = new java.util.LinkedHashSet<>(java.util.Arrays.asList(hotspot, localSaved));
            for (String candidate : candidates) {
                if (!searching.getAsBoolean()) return;
                if (candidate == null || candidate.isEmpty()) continue;
                try {
                    Net.Result result = Net.connect(context, candidate, 1500);
                    VehicleInfo identity = probeIdentity(result.rpc);
                    if (!identity.loaded) {
                        result.rpc.close();
                        continue;
                    }
                    runOnUiThread(() -> {
                        if (!searching.getAsBoolean() || isDestroyed() || conn.ready() || connecting) {
                            new Thread(result.rpc::close, "sola-close").start();
                            return;
                        }
                        connectionPanel.discoveryConnected();
                        installConnection(result, identity, candidate);
                    });
                    return;
                } catch (RuntimeException ignored) {
                    // Continue through the other connection methods.
                }
            }
            runOnUiThread(() -> {
                if (searching.getAsBoolean() && !isDestroyed()) fallback.run();
            });
        }, "sola-find-scooter").start();
    }

    private static boolean isRemoteIpv6(String address) {
        if (address == null || !address.contains(":") || Addr.isMac(address)) return false;
        try {
            Addr.Target target = Addr.parse(address, Rpc.DEFAULT_PORT);
            return target.ipv6 && !target.isLinkLocal() && !"::1".equals(target.host);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void installConnection(Net.Result result, VehicleInfo initial, String address) {
        connecting = false;
        currentVehicleInfo = initial;
        conn.install(result.rpc, result.target, result.ipv6, result.note);
        if (initial.loaded) rememberAddress(address);
        bus.start();
        connectionPanel.close();
        refreshConnection(bus.snapshot());
        if (currentTab == OVERVIEW && tabs[OVERVIEW] instanceof VehicleTab) ((VehicleTab) tabs[OVERVIEW]).onTick(bus.snapshot());
        loadVehicleDetails(result.rpc, address);
    }

    private void rememberAddress(String address) {
        currentAddress = address;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_ADDRESS, address).apply();
    }

    private VehicleInfo probeIdentity(Rpc rpc) {
        VehicleInfo info = new VehicleInfo();
        try {
            info.vin = VehicleInfo.vinFromManifest(rpc.vehicleIdentifiers(1800));
            info.vinIdentity = VinDecoder.decode(info.vin);
        } catch (RuntimeException ignored) {}
        try {
            Msg.Response response = rpc.swVersion(1800);
            if (response.ok()) info.moveOs = VehicleInfo.swLine(response);
        } catch (RuntimeException ignored) {}
        info.loaded = info.vin.matches("[A-HJ-NPR-Z0-9]{17}") || !info.moveOs.isEmpty();
        return info;
    }

    private void loadVehicleDetails(Rpc target, String address) {
        conn.run(rpc -> rpc == target ? VehicleInfo.load(rpc) : null, (info, error) -> {
            if (isDestroyed() || conn.rpc() != target || info == null || !info.loaded) return;
            if (info.vin.isEmpty() && currentVehicleInfo != null) {
                info.vin = currentVehicleInfo.vin;
                info.vinIdentity = currentVehicleInfo.vinIdentity;
            }
            if (info.moveOs.isEmpty() && currentVehicleInfo != null) info.moveOs = currentVehicleInfo.moveOs;
            currentVehicleInfo = info;
            if (info.vin.matches("[A-HJ-NPR-Z0-9]{17}") || !info.moveOs.isEmpty()) {
                rememberAddress(address);
            }
            refreshConnection(bus.snapshot());
            if (currentTab == OVERVIEW && tabs[OVERVIEW] instanceof VehicleTab) ((VehicleTab) tabs[OVERVIEW]).onTick(bus.snapshot());
        });
    }

    void report(String text, int color) {
        ui.post(() -> Ui.toast(this, text));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ScreenshotTab.SAVE_REQUEST) {
            ((DeveloperTab) tabs[DEVELOPER]).screenshotSaved(resultCode == RESULT_OK,
                    data == null ? null : data.getData());
        } else if (requestCode == TestingTab.SAVE_EXTENSION_REQUEST) {
            ((TestingTab) tabs[TESTING]).extensionSaveResult(resultCode == RESULT_OK,
                    data == null ? null : data.getData());
        } else if (requestCode == LogTab.IMPORT_REQUEST) {
            ((DeveloperTab) tabs[DEVELOPER]).canImportResult(resultCode == RESULT_OK,
                    data == null ? null : data.getData());
        } else if (requestCode == ResetTab.SAVE_BACKUP_REQUEST) {
            ((DeveloperTab) tabs[DEVELOPER]).scooterBackupSaveResult(resultCode == RESULT_OK,
                    data == null ? null : data.getData());
        }
    }

    @Override
    public void onBackPressed() {
        if (settingsOrigin >= 0) {
            int origin = settingsOrigin;
            settingsOrigin = -1;
            tabs[DEVELOPER].onBack();
            selectTab(origin);
            return;
        }
        if (currentTab == DIAGNOSTICS && returningFromOverviewShortcut) {
            returningFromOverviewShortcut = false;
            tabs[DIAGNOSTICS].onBack();
            selectTab(OVERVIEW);
            return;
        }
        if (currentTab >= 0 && tabs[currentTab].onBack()) return;
        if (currentTab > OVERVIEW) {
            selectTab(OVERVIEW);
        } else {
            moveTaskToBack(true);
        }
    }

    /** Animated glowing outline ring around the top-bar Searching button. */
    private static final class SearchingOutlineDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Matrix matrix = new Matrix();
        private final float radius;
        private final float strokeWidth;
        private final ValueAnimator spin = ValueAnimator.ofFloat(0f, 360f);
        private SweepGradient gradient;
        private int lastPrimary;
        private float lastCx = Float.NaN;
        private float lastCy = Float.NaN;

        SearchingOutlineDrawable(Context ctx) {
            radius = Ui.dp(ctx, 12);
            strokeWidth = Math.max(2f, Ui.dp(ctx, 2));
            fillPaint.setStyle(Paint.Style.FILL);
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeWidth(strokeWidth);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(strokeWidth);
            ringPaint.setStrokeCap(Paint.Cap.ROUND);

            spin.setDuration(1100);
            spin.setRepeatCount(ValueAnimator.INFINITE);
            spin.setRepeatMode(ValueAnimator.RESTART);
            spin.setInterpolator(new LinearInterpolator());
            spin.addUpdateListener(a -> invalidateSelf());
        }

        void start() {
            if (ValueAnimator.areAnimatorsEnabled() && !spin.isRunning()) spin.start();
        }

        void stop() {
            if (spin.isRunning()) spin.cancel();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float half = strokeWidth * 0.5f;
            rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);

            fillPaint.setColor(Ui.SURFACE_HIGH);
            canvas.drawRoundRect(rect, radius, radius, fillPaint);

            trackPaint.setColor(Ui.alpha(Ui.PRIMARY, 0x33));
            canvas.drawRoundRect(rect, radius, radius, trackPaint);

            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            if (gradient == null || lastPrimary != Ui.PRIMARY || lastCx != cx || lastCy != cy) {
                lastPrimary = Ui.PRIMARY;
                lastCx = cx;
                lastCy = cy;
                gradient = new SweepGradient(cx, cy,
                        new int[]{Color.TRANSPARENT, Ui.alpha(Ui.PRIMARY, 0x44), Ui.PRIMARY, Ui.PRIMARY, Color.TRANSPARENT},
                        new float[]{0f, 0.50f, 0.80f, 0.94f, 1f});
            }
            float angle = spin.isRunning() ? (float) spin.getAnimatedValue() : 0f;
            matrix.setRotate(angle, cx, cy);
            gradient.setLocalMatrix(matrix);
            ringPaint.setShader(gradient);
            canvas.drawRoundRect(rect, radius, radius, ringPaint);
        }

        @Override public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            trackPaint.setAlpha(alpha);
            ringPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            ringPaint.setColorFilter(colorFilter);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private String formatRateBadge(Live.Snapshot data) {
        if (rateBadgeMode == 1) {
            long total = data == null ? 0L : Math.max(0L, data.frames);
            if (total >= 1_000_000L) {
                return String.format(java.util.Locale.US, "%.1fM frames", total / 1_000_000.0);
            }
            if (total >= 1_000L) {
                return String.format(java.util.Locale.US, "%.1fk frames", total / 1_000.0);
            }
            return total + " frames";
        }
        if (rateBadgeMode == 2) {
            long start = data == null ? 0L : data.firstFrameMs;
            if (start <= 0L) return "00:00 live";
            long secs = Math.max(0L, (System.currentTimeMillis() - start) / 1000L);
            long h = secs / 3600L;
            long m = (secs % 3600L) / 60L;
            long s = secs % 60L;
            return h > 0
                    ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
                    : String.format(java.util.Locale.US, "%02d:%02d live", m, s);
        }
        int rate = data == null ? 0 : Math.max(0, data.pps);
        return rate + " frames/s";
    }

    /**
     * Renders the SOLA display wordmark using tight glyph ink bounds so display-font side bearings
     * are never clipped. The leading 'S' acts as
     * an accented status indicator with smooth color transitions and subtle state animations.
     */
    private static final class BrandWordmarkView extends View {
        enum State { IDLE, SEARCHING, LIVE, STALE, RECORDING }

        private final String lead;
        private final String full;
        private final Typeface font;
        private final float basePx;
        private final float baseOpticalHeight;
        private final float maxWordWidthPx;
        private final Paint leadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint restPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect leadBounds = new Rect();
        private final Rect wordBounds = new Rect();
        private float wordAdvance;
        private float opticalHeight;
        private final ValueAnimator pulse = ValueAnimator.ofFloat(0f, 1f);
        private final ValueAnimator colorAnim = ValueAnimator.ofFloat(0f, 1f);
        private final ValueAnimator sheenWave = ValueAnimator.ofFloat(0f, 1f);
        private final android.animation.ArgbEvaluator argb = new android.animation.ArgbEvaluator();
        private final Matrix sheenMatrix = new Matrix();
        private android.graphics.LinearGradient wordSheenGradient;
        private float lastWordSpan;

        private State state = State.IDLE;
        private int currentLeadColor = Ui.PRIMARY;
        private int fromLeadColor = Ui.PRIMARY;
        private int targetLeadColor = Ui.PRIMARY;
        private android.graphics.LinearGradient sheenGradient;
        private int lastShaderColor;
        private float lastSpan;

        BrandWordmarkView(android.content.Context ctx, String text, float sizeDp) {
            super(ctx);
            this.full = text;
            this.lead = text.substring(0, 1);

            float density = ctx.getResources().getDisplayMetrics().density;
            this.basePx = sizeDp * density;
            this.maxWordWidthPx = 104f * density;
            font = loadFont(ctx, R.font.alexis_laser);

            // Keep the single approved wordmark inside the compact top-bar width.
            restPaint.setTypeface(font);
            restPaint.setTextSize(basePx);
            restPaint.setTextScaleX(1.0f);
            restPaint.getTextBounds(full, 0, full.length(), wordBounds);
            this.baseOpticalHeight = Math.max(1f, wordBounds.height());

            applyFont();

            pulse.setRepeatCount(ValueAnimator.INFINITE);
            pulse.setInterpolator(new LinearInterpolator());
            pulse.addUpdateListener(a -> invalidate());

            colorAnim.setDuration(260L);
            colorAnim.addUpdateListener(a -> {
                currentLeadColor = (int) argb.evaluate((float) a.getAnimatedValue(), fromLeadColor, targetLeadColor);
                invalidate();
            });
            sheenWave.setDuration(680L);
            sheenWave.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            sheenWave.addUpdateListener(a -> invalidate());
            sheenWave.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    restPaint.setShader(null);
                    invalidate();
                }
            });
            applyStateVisuals(false);
        }

        private static Typeface loadFont(android.content.Context ctx, int resId) {
            try {
                return ctx.getResources().getFont(resId);
            } catch (Throwable ignored) {
                return Ui.uiSemiBold(ctx);
            }
        }

        private void applyFont() {
            float scaleX = 1.0f;
            float px = basePx;

            restPaint.setTypeface(font);
            restPaint.setTextSize(basePx);
            restPaint.setTextScaleX(scaleX);
            restPaint.getTextBounds(full, 0, full.length(), wordBounds);
            float rawHeight = Math.max(1f, wordBounds.height());
            float rawWidth = Math.max(1f, restPaint.measureText(full));
            float scale = Math.min(baseOpticalHeight / rawHeight, maxWordWidthPx / rawWidth);
            px = basePx * scale;
            restPaint.setTextSize(px);

            leadPaint.setTypeface(font);
            leadPaint.setTextSize(px);
            leadPaint.setTextScaleX(scaleX);

            leadPaint.getTextBounds(lead, 0, lead.length(), leadBounds);
            restPaint.getTextBounds(full, 0, full.length(), wordBounds);
            wordAdvance = restPaint.measureText(full);
            opticalHeight = Math.max(1f, wordBounds.height());

            sheenGradient = null;
            requestLayout();
            invalidate();
        }

        void setState(State next) {
            if (next == null || next == state) return;
            state = next;
            applyStateVisuals(true);
        }

        void resume() {
            if (isAttachedToWindow() && !pulse.isRunning()) startAnimatorForState();
        }

        void playSheenWave() {
            if (!ValueAnimator.areAnimatorsEnabled()) return;
            if (sheenWave.isRunning()) sheenWave.cancel();
            wordSheenGradient = null;
            sheenWave.start();
        }

        void stop() {
            if (pulse.isRunning()) pulse.cancel();
            if (colorAnim.isRunning()) colorAnim.cancel();
            if (sheenWave.isRunning()) sheenWave.cancel();
            leadPaint.setShader(null);
            restPaint.setShader(null);
        }

        private int colorFor(State s) {
            switch (s) {
                case LIVE: return Ui.POSITIVE;
                case STALE: return Ui.WARNING;
                case RECORDING: return Ui.ERROR;
                case SEARCHING:
                case IDLE:
                default: return Ui.PRIMARY;
            }
        }

        private void applyStateVisuals(boolean animateColor) {
            int nextColor = colorFor(state);
            if (colorAnim.isRunning()) colorAnim.cancel();
            if (animateColor && nextColor != currentLeadColor && ValueAnimator.areAnimatorsEnabled()) {
                fromLeadColor = currentLeadColor;
                targetLeadColor = nextColor;
                colorAnim.start();
            } else {
                currentLeadColor = nextColor;
                targetLeadColor = nextColor;
            }

            pulse.cancel();
            leadPaint.setShader(null);
            sheenGradient = null;

            if (ValueAnimator.areAnimatorsEnabled() && isAttachedToWindow()) {
                startAnimatorForState();
            }
            invalidate();
        }

        private void startAnimatorForState() {
            if (!ValueAnimator.areAnimatorsEnabled()) return;
            if (state == State.SEARCHING) {
                pulse.setDuration(1400L);
                pulse.setRepeatMode(ValueAnimator.RESTART);
                pulse.start();
            } else if (state == State.STALE) {
                pulse.setDuration(1800L);
                pulse.setRepeatMode(ValueAnimator.REVERSE);
                pulse.start();
            } else if (state == State.RECORDING) {
                pulse.setDuration(900L);
                pulse.setRepeatMode(ValueAnimator.REVERSE);
                pulse.start();
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!pulse.isRunning()) startAnimatorForState();
        }

        @Override
        protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = (int) Math.ceil(wordAdvance) + 12 + getPaddingLeft() + getPaddingRight();
            int h = (int) Math.ceil(opticalHeight) + 6 + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float wordLeft = (getWidth() - wordAdvance) * 0.5f;
            float baseline = (getHeight() - opticalHeight) * 0.5f - wordBounds.top;
            restPaint.setColor(Ui.TEXT);
            restPaint.setAlpha(255);
            restPaint.setShader(null);

            float phase = pulse.isRunning() ? (float) pulse.getAnimatedValue() : 0f;
            if (state == State.SEARCHING && pulse.isRunning()) {
                float sLeft = leadBounds.left;
                float sRight = leadBounds.right;
                float span = Math.max(1f, sRight - sLeft);
                float sweepW = span * 0.75f;
                float center = (sLeft - sweepW) + (span + sweepW * 2f) * phase;
                int base = currentLeadColor;
                int sheen = Ui.isDarkTheme() ? 0xFFFFFFFF : 0xFF7DD3FC;
                if (sheenGradient == null || lastShaderColor != base || lastSpan != span) {
                    lastShaderColor = base;
                    lastSpan = span;
                    sheenGradient = new android.graphics.LinearGradient(
                            -sweepW * 0.5f, 0f,
                            sweepW * 0.5f, 0f,
                            new int[]{base, sheen, base},
                            new float[]{0f, 0.5f, 1f},
                            android.graphics.Shader.TileMode.CLAMP);
                }
                sheenMatrix.setTranslate(center, 0f);
                sheenGradient.setLocalMatrix(sheenMatrix);
                leadPaint.setShader(sheenGradient);
                leadPaint.setAlpha(255);
            } else {
                leadPaint.setShader(null);
                leadPaint.setColor(currentLeadColor);
                if ((state == State.STALE || state == State.RECORDING) && pulse.isRunning()) {
                    float smooth = 0.5f - 0.5f * (float) Math.cos(phase * Math.PI);
                    int minAlpha = state == State.RECORDING ? 115 : 145;
                    leadPaint.setAlpha(Math.round(minAlpha + (255 - minAlpha) * smooth));
                } else {
                    leadPaint.setAlpha(255);
                }
            }

            // Draw the word as one native-proportion run so the typeface's spacing and baseline
            // remain intact. Repainting the leading glyph provides the live-state accent without
            // stretching individual letters to an artificial common height.
            if (sheenWave.isRunning()) {
                float p = (float) sheenWave.getAnimatedValue();
                float span = Math.max(1f, wordAdvance);
                float sweepW = span * 0.42f;
                float center = (wordLeft - sweepW) + (span + sweepW * 2f) * p;
                int base = Ui.TEXT;
                int sheen = currentLeadColor;
                if (wordSheenGradient == null || Math.abs(lastWordSpan - span) > 1f) {
                    lastWordSpan = span;
                    wordSheenGradient = new android.graphics.LinearGradient(
                            -sweepW * 0.5f, 0f,
                            sweepW * 0.5f, 0f,
                            new int[]{base, sheen, Ui.isDarkTheme() ? 0xFFFFFFFF : 0xFF7DD3FC, sheen, base},
                            new float[]{0f, 0.35f, 0.5f, 0.65f, 1f},
                            android.graphics.Shader.TileMode.CLAMP);
                }
                sheenMatrix.setTranslate(center, 0f);
                wordSheenGradient.setLocalMatrix(sheenMatrix);
                restPaint.setShader(wordSheenGradient);
                canvas.drawText(full, wordLeft, baseline, restPaint);
                restPaint.setShader(null);
            } else {
                canvas.drawText(full, wordLeft, baseline, restPaint);
                canvas.drawText(lead, wordLeft, baseline, leadPaint);
            }
        }
    }
}
