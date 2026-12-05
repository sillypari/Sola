package dev.sola;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import dev.sola.core.Addr;
import dev.sola.core.Live;
import dev.sola.core.VehicleInfo;

/** Connection status, guided discovery and manual address together. */
final class ConnectionPanel {
    private final MainActivity activity;
    private final Conn conn;
    private AlertDialog dialog;
    private TextView status;
    private TextView detail;
    private TextView addressLabel;
    private EditText address;
    private View connect;
    private View discover;
    private Button disconnect;
    private Button cancel;
    private LinearLayout primaryActions;
    private ProgressBar progress;
    private volatile int scanToken;
    private boolean scanning;
    private boolean automaticStarted;
    private String note = "";

    ConnectionPanel(MainActivity activity, Conn conn) {
        this.activity = activity;
        this.conn = conn;
    }

    void show() {
        if (dialog != null && dialog.isShowing()) return;
        ScrollView scroll = new ScrollView(activity);
        LinearLayout body = Ui.card(activity, 20);
        scroll.addView(body);
        LinearLayout header = Ui.row(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(Ui.sectionIcon(activity, R.drawable.ic_sola_link, Ui.SURFACE_HIGH));
        TextView title = Ui.text(activity, "Scooter connection", 20, Ui.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        ImageView closeBtn = new ImageView(activity);
        closeBtn.setImageResource(R.drawable.ic_close);
        closeBtn.setColorFilter(Ui.MUTED);
        closeBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int cPad = Ui.dp(activity, 7);
        closeBtn.setPadding(cPad, cPad, cPad, cPad);
        closeBtn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0x22)),
                Ui.round(activity, Ui.SURFACE_HIGH, 10, 0),
                null));
        closeBtn.setContentDescription("Close");
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeBtn.setOnClickListener(v -> {
            if (dialog != null) dialog.dismiss();
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Ui.dp(activity, 32), Ui.dp(activity, 32));
        cp.setMarginStart(Ui.dp(activity, 8));
        header.addView(closeBtn, cp);
        body.addView(header);
        body.addView(Ui.space(activity, 14));

        LinearLayout statusBox = Ui.column(activity);
        statusBox.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 12), Ui.dp(activity, 14), Ui.dp(activity, 12));
        statusBox.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, 0));
        status = Ui.text(activity, "", 15, Ui.TEXT);
        status.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        statusBox.addView(status);
        detail = Ui.text(activity, "", 12.5f, Ui.MUTED);
        detail.setLineSpacing(0, 1.25f);
        detail.setPadding(0, Ui.dp(activity, 4), 0, 0);
        statusBox.addView(detail);
        progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(Ui.PRIMARY));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 3));
        progressParams.topMargin = Ui.dp(activity, 10);
        statusBox.addView(progress, progressParams);
        body.addView(statusBox);

        body.addView(Ui.space(activity, 16));
        addressLabel = Ui.text(activity, "Scooter address", 11.5f, Ui.MUTED);
        addressLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        addressLabel.setPadding(Ui.dp(activity, 2), 0, 0, Ui.dp(activity, 6));
        body.addView(addressLabel);
        address = new EditText(activity);
        address.setSingleLine(true);
        address.setGravity(Gravity.CENTER_VERTICAL);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("IPv4, IPv6 or MAC address");
        address.setTextColor(Ui.TEXT);
        address.setHintTextColor(Ui.MUTED);
        address.setTextSize(14);
        address.setTypeface(Typeface.MONOSPACE);
        address.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 11), Ui.dp(activity, 14), Ui.dp(activity, 11));
        address.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 12, Ui.LINE));
        address.setMinimumHeight(Ui.dp(activity, 46));
        address.setText(activity.savedAddress());
        address.setId(View.generateViewId());
        addressLabel.setLabelFor(address.getId());
        body.addView(address);
        body.setFocusableInTouchMode(true);
        body.requestFocus();

        body.addView(Ui.space(activity, 16));
        connect = iconButton(Ui.PRIMARY, Ui.ACCENT_TEXT, R.drawable.ic_connect_plug, "Connect", v -> connect());

        int findBg = Ui.isDarkTheme() ? 0x33FBBF24 : 0xFFFEF3C7;
        int findFg = Ui.isDarkTheme() ? 0xFFFCD34D : 0xFF92400E;
        discover = iconButton(findBg, findFg, R.drawable.ic_find_scooter, "Find scooter", v -> beginScan());

        disconnect = Ui.button(activity, "Disconnect", v -> {
            activity.disconnectScooter();
            note = "";
            refresh();
        });
        cancel = Ui.button(activity, "Cancel", v -> {
            stopScan();
            activity.cancelConnect();
            note = "Connection cancelled";
            refresh();
        });
        for (Button button : new Button[]{cancel, disconnect}) {
            button.setMinimumHeight(Ui.dp(activity, 44));
        }
        primaryActions = Ui.row(activity);
        primaryActions.addView(connect, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1));
        LinearLayout.LayoutParams findAction = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1);
        findAction.setMarginStart(Ui.dp(activity, 8));
        primaryActions.addView(discover, findAction);
        body.addView(primaryActions);

        LinearLayout.LayoutParams secondaryLp = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44));
        secondaryLp.topMargin = Ui.dp(activity, 10);
        body.addView(cancel, secondaryLp);
        body.addView(disconnect, new LinearLayout.LayoutParams(secondaryLp));
        dialog = Ui.dialog(activity).setView(scroll).create();
        dialog.setOnDismissListener(d -> {
            if (scanning) stopScan();
            dialog = null;
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        refresh();
    }

    void close() {
        stopScan();
        if (dialog != null) dialog.dismiss();
    }

    void refresh() {
        if (dialog == null || !dialog.isShowing()) return;
        boolean connecting = activity.isConnecting();
        boolean busy = scanning || connecting;
        boolean ready = conn.ready();
        Live.Snapshot data = activity.telemetrySnapshot();
        boolean live = ready && data != null && data.frames > 0
                && !data.vehicleStale(System.currentTimeMillis(), 6000);
        String stage = connecting && !scanning ? "Connecting to scooter" : scanning ? "Finding your scooter"
                : live ? "Vehicle data received" : ready
                ? data != null && data.frames > 0 ? "Restoring live data" : "Waiting for vehicle data"
                : "Scooter disconnected";
        Ui.set(status, stage);
        String message = note;
        if (message.isEmpty() && ready) {
            VehicleInfo vehicle = activity.vehicleInfo();
            String name = vehicle == null ? "" : vehicle.vinIdentity != null ? vehicle.vinIdentity.model : vehicle.model;
            message = (name.isEmpty() ? "" : name + " · ") + conn.target() + (conn.ipv6() ? " · IPv6" : " · IPv4");
        }
        if (message.isEmpty()) {
            message = "SOLA checks the saved scooter and current network automatically.";
        }
        Ui.set(detail, message);
        connect.setEnabled(!busy && !ready);
        connect.setVisibility(ready ? View.GONE : View.VISIBLE);
        discover.setVisibility(ready || busy ? View.GONE : View.VISIBLE);
        primaryActions.setVisibility(ready ? View.GONE : View.VISIBLE);
        address.setEnabled(!busy && !ready);
        address.setVisibility(ready ? View.GONE : View.VISIBLE);
        addressLabel.setVisibility(ready ? View.GONE : View.VISIBLE);
        disconnect.setVisibility(ready && !connecting ? View.VISIBLE : View.GONE);
        cancel.setVisibility(busy ? View.VISIBLE : View.GONE);
        Ui.set(cancel, scanning ? "Stop search" : "Cancel connection");
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private LinearLayout iconButton(int bg, int fg, int iconRes, String labelText, View.OnClickListener click) {
        LinearLayout btn = Ui.row(activity);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(Ui.dp(activity, 44));
        btn.setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0);
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(click);
        btn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(fg, 0x22)),
                Ui.round(activity, bg, 10, 0),
                null));

        ImageView icon = new ImageView(activity);
        icon.setImageResource(iconRes);
        icon.setColorFilter(fg);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(activity, 16), Ui.dp(activity, 16));
        ip.setMarginEnd(Ui.dp(activity, 7));
        btn.addView(icon, ip);

        TextView tv = Ui.text(activity, labelText, 12.5f, fg);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setIncludeFontPadding(false);
        tv.setSingleLine(true);
        btn.addView(tv);
        return btn;
    }

    private void connect() {
        String typed = address.getText().toString().trim();
        if (!Addr.isIpv4(typed) && !Addr.isMac(typed) && !typed.contains(":")) {
            address.setError("Enter a scooter IP address or MAC address");
            return;
        }
        note = "";
        activity.connectScooter(typed);
        refresh();
    }

    void showOutcome(String message) {
        note = message;
        refresh();
    }

    private void stopScan() {
        boolean changed = scanning;
        scanToken++;
        scanning = false;
        if (changed) activity.connectionSearchChanged();
    }

    private void beginScan() {
        startScan(true);
    }

    void startAutomaticConnection() {
        if (automaticStarted || conn.ready() || activity.isConnecting()) return;
        automaticStarted = true;
        startScan(false);
    }

    boolean isSearching() {
        return scanning;
    }

    private void startScan(boolean requestWifiPermission) {
        if (scanning) return;
        scanning = true;
        final int attempt = ++scanToken;
        note = "Checking the saved scooter and current network.";
        activity.connectionSearchChanged();
        refresh();
        Runnable search = () -> {
            if (scanToken != attempt) return;
            activity.tryKnownScooter(() -> scanToken == attempt, () -> scanLocalNetwork(attempt));
        };
        if (requestWifiPermission) activity.withWifiLookupPermission(search);
        else search.run();
    }

    void discoveryConnected() {
        stopScan();
        note = "";
    }

    private void scanLocalNetwork(int attempt) {
        note = "Searching IPv6 and IPv4. Keep the scooter awake.";
        refresh();
        ScooterDiscovery.discover(activity.getApplicationContext(), new ScooterDiscovery.Callback() {
            @Override public void onFound(String candidate) {
                activity.runOnUiThread(() -> {
                    if (scanToken != attempt) return;
                    if (address != null) address.setText(candidate);
                    scanning = false;
                    note = "Scooter found. Verifying its identity.";
                    activity.connectionSearchChanged();
                    activity.connectFoundScooter(candidate);
                    refresh();
                });
            }

            @Override public void onComplete(boolean found) {
                activity.runOnUiThread(() -> {
                    if (scanToken != attempt || found) return;
                    scanning = false;
                    note = "No scooter found. Wake it, check the network, or enter its address.";
                    activity.connectionSearchChanged();
                    refresh();
                });
            }
        }, () -> scanToken != attempt);
    }
}
