package dev.sola;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.sola.core.Msg;

/**
 * Vehicle Operation Mode & Network Security Panel.
 * Controls MoveOS Vehicle Operation Mode (SetVehicleOperationMode gRPC)
 * and synchronizes network security mode (persist.ola.security.scootermode).
 * Zero emojis, clean typography hierarchy, Material 3 rounded cards.
 */
public final class ModeTab implements Tab {

    public interface ModeListener {
        void onModeChanged(String networkMode, String vehicleMode);
    }

    private final MainActivity activity;
    private final Conn conn;
    private final LinearLayout body;

    // IPv4 Safety Guard
    private final LinearLayout ipv4AlertBox;
    private final TextView tvIpv4Title;
    private final TextView tvIpv4Warning;

    // Vehicle Operation Mode Card (Primary)
    private final TextView tvVehPin;
    private final TextView tvVehState;
    private final TextView tvVehMeta;
    private final TextView tvVehDetail;
    private final Button btnCustomer;
    private final Button btnService;
    private final Button btnMfg;

    // Network Mode Card (Secondary / Status)
    private final TextView tvNetPin;
    private final TextView tvNetDetail;

    // Feedback & Console Output
    private final TextView tvResult;
    private final Button btnRefresh;

    private ModeListener listener;

    public ModeTab(MainActivity activity, Conn conn) {
        this.activity = activity;
        this.conn = conn;
        this.body = Ui.column(activity);

        // 1. IPv4 Safety Guard Callout (shown only when connected via IPv4)
        ipv4AlertBox = Ui.column(activity);
        ipv4AlertBox.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x18), 10, Ui.alpha(Ui.WARNING, 0x44)));
        ipv4AlertBox.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 10), Ui.dp(activity, 14), Ui.dp(activity, 10));
        ipv4AlertBox.setVisibility(View.GONE);

        tvIpv4Title = Ui.text(activity, "IPv4 CONNECTION GUARD ACTIVE", 9.5f, Ui.WARNING);
        tvIpv4Title.setTypeface(Typeface.DEFAULT_BOLD);
        tvIpv4Title.setLetterSpacing(0.08f);
        ipv4AlertBox.addView(tvIpv4Title);

        tvIpv4Warning = Ui.text(activity,
                "You are connected over IPv4. Switching to Customer mode closes IPv4 ports (50005/5555) and will drop this session immediately. Reconnect via IPv6 to switch modes.",
                11.5f, Ui.TEXT);
        tvIpv4Warning.setLineSpacing(0, 1.25f);
        tvIpv4Warning.setPadding(0, Ui.dp(activity, 4), 0, 0);
        ipv4AlertBox.addView(tvIpv4Warning);

        body.addView(ipv4AlertBox);
        addSpace(body, 10);

        // 2. MoveOS Vehicle Operation Mode Card (Primary Controller)
        LinearLayout vehCard = Ui.card(activity);
        tvVehPin = Ui.pin(activity, "Checking", Ui.MUTED);
        vehCard.addView(Ui.cardHeader(activity, R.drawable.ic_operation_mode, "Vehicle operation mode", tvVehPin));

        tvVehState = Ui.text(activity, "Checking current mode", 16, Ui.TEXT);
        tvVehState.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvVehState.setPadding(0, 0, 0, Ui.dp(activity, 2));
        vehCard.addView(tvVehState);

        tvVehMeta = Ui.text(activity, "MoveOS lifecycle state", 11, Ui.MUTED);
        vehCard.addView(tvVehMeta);

        tvVehDetail = Ui.note(activity, "Choose the operating profile used by MoveOS and diagnostic access.");
        tvVehDetail.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 10));
        vehCard.addView(tvVehDetail);

        // Vehicle Mode Action Buttons: Customer (2), Service (3), MFG (1)
        LinearLayout btnRow = Ui.row(activity);

        btnCustomer = Ui.button(activity, "Customer", v -> confirm(Msg.OpMode.CUSTOMER, "cust"));
        btnCustomer.setTypeface(Typeface.DEFAULT_BOLD);

        btnService = Ui.button(activity, "Service", v -> confirm(Msg.OpMode.SERVICE, "serv"));
        btnService.setTypeface(Typeface.DEFAULT_BOLD);

        btnMfg = Ui.button(activity, "MFG", v -> confirm(Msg.OpMode.MFG, "mfg"));
        btnMfg.setTypeface(Typeface.DEFAULT_BOLD);

        btnRow.addView(btnCustomer, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));

        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        spLp.leftMargin = Ui.dp(activity, 6);
        btnRow.addView(btnService, spLp);

        LinearLayout.LayoutParams mfgLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        mfgLp.leftMargin = Ui.dp(activity, 6);
        btnRow.addView(btnMfg, mfgLp);

        vehCard.addView(btnRow);
        body.addView(vehCard);

        addSpace(body, 10);

        // 3. Network Firewall & Scooter Security Mode Card (Status & Sync)
        LinearLayout netCard = Ui.card(activity);
        tvNetPin = Ui.pin(activity, "Checking", Ui.MUTED);
        netCard.addView(Ui.cardHeader(activity, R.drawable.ic_shield, "Network access", tvNetPin));

        tvNetDetail = Ui.text(activity,
                "Customer restricts IPv4 diagnostics; Service and MFG enable workshop access.",
                11.5f, Ui.MUTED);
        tvNetDetail.setLineSpacing(0, 1.25f);
        tvNetDetail.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 2));
        netCard.addView(tvNetDetail);

        body.addView(netCard);

        addSpace(body, 10);

        // 4. Output Status Banner
        tvResult = Ui.text(activity, "", 11, Ui.DIM);
        tvResult.setTypeface(Typeface.MONOSPACE);
        tvResult.setPadding(Ui.dp(activity, 2), 0, Ui.dp(activity, 2), Ui.dp(activity, 6));
        tvResult.setVisibility(View.GONE);
        body.addView(tvResult);

        // 5. Refresh State Control
        btnRefresh = Ui.button(activity, "Refresh mode state", v -> refresh());
        btnRefresh.setTextSize(12);
        btnRefresh.setTypeface(Typeface.DEFAULT_BOLD);
        body.addView(btnRefresh, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44)));
    }

    public void setModeListener(ModeListener listener) {
        this.listener = listener;
    }

    private void addSpace(LinearLayout parent, int dp) {
        View spacer = new View(activity);
        parent.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, dp)));
    }

    @Override
    public View view() {
        return body;
    }

    @Override
    public void onShow() {
        refresh();
    }

    @Override
    public void onHide() {
    }

    public void refresh() {
        if (!conn.ready()) {
            tvNetPin.setText("DISCONNECTED");
            tvNetPin.setTextColor(Ui.DIM);
            tvNetPin.setBackground(Ui.round(activity, Ui.alpha(Ui.MUTED, 0x22), 12, 0));
            tvNetDetail.setText("Connect to scooter to inspect firewall status and vehicle operation mode.");
            tvVehState.setText("Scooter disconnected");
            tvVehPin.setText("OFFLINE");
            tvVehPin.setTextColor(Ui.DIM);
            tvVehPin.setBackground(Ui.round(activity, Ui.alpha(Ui.MUTED, 0x22), 12, 0));
            btnCustomer.setEnabled(false);
            btnService.setEnabled(false);
            btnMfg.setEnabled(false);
            btnCustomer.setAlpha(0.4f);
            btnService.setAlpha(0.4f);
            btnMfg.setAlpha(0.4f);
            ipv4AlertBox.setVisibility(View.GONE);
            return;
        }

        boolean ipv6 = conn.ipv6();
        btnCustomer.setEnabled(ipv6);
        btnService.setEnabled(true);
        btnMfg.setEnabled(true);
        btnCustomer.setAlpha(ipv6 ? 1f : 0.4f);
        btnService.setAlpha(1f);
        btnMfg.setAlpha(1f);

        if (!ipv6) {
            ipv4AlertBox.setVisibility(View.VISIBLE);
            ipv4AlertBox.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x18), 10, Ui.alpha(Ui.WARNING, 0x44)));
            tvIpv4Title.setText("IPv4 CONNECTION GUARD ACTIVE");
            tvIpv4Title.setTextColor(Ui.WARNING);
            tvIpv4Warning.setText("Customer mode closes this IPv4 diagnostic link. Reconnect over IPv6 before switching.");
        } else {
            ipv4AlertBox.setVisibility(View.VISIBLE);
            ipv4AlertBox.setBackground(Ui.round(activity, Ui.alpha(Ui.POSITIVE, 0x18), 10, Ui.alpha(Ui.POSITIVE, 0x44)));
            tvIpv4Title.setText("SAFE SWITCHING ACTIVE • IPv6 LINK");
            tvIpv4Title.setTextColor(Ui.POSITIVE);
            tvIpv4Warning.setText("IPv6 diagnostic link remains available when switching operation modes.");
        }

        conn.run(rpc -> {
            String netMode = rpc.networkMode();
            Msg.OpMode opMode;
            try {
                opMode = rpc.vehicleOperationMode();
            } catch (Exception e) {
                opMode = null;
            }
            return new Object[]{netMode, opMode};
        }, (value, error) -> {
            if (error != null) {
                tvNetPin.setText("RPC ERROR");
                tvNetPin.setTextColor(Ui.BAD);
                tvNetPin.setBackground(Ui.round(activity, Ui.alpha(Ui.BAD, 0x22), 12, 0));
                tvVehPin.setText("RPC ERROR");
                tvVehPin.setTextColor(Ui.BAD);
                tvVehPin.setBackground(Ui.round(activity, Ui.alpha(Ui.BAD, 0x22), 12, 0));
                tvResult.setText("RPC error: " + error.getMessage());
                tvResult.setTextColor(Ui.BAD);
                tvResult.setVisibility(View.VISIBLE);
                return;
            }
            String net = (String) value[0];
            Msg.OpMode op = (Msg.OpMode) value[1];
            updateUi(net, op);

            if (listener != null) {
                listener.onModeChanged(net != null ? net.trim() : null,
                        op != null ? op.modeName() : null);
            }
        });
    }

    private void updateUi(String netRaw, Msg.OpMode op) {
        String netMode = netRaw == null ? "" : netRaw.trim();

        // 1. Reset default button states
        btnCustomer.setText("Customer");
        Ui.styleChoice(btnCustomer, false);

        btnService.setText("Service");
        Ui.styleChoice(btnService, false);

        btnMfg.setText("MFG");
        Ui.styleChoice(btnMfg, false);

        // 2. Vehicle Operation Mode card updates
        if (op != null) {
            String vName = op.modeName().toUpperCase();
            tvVehPin.setText(vName);
            tvVehState.setText(vName.substring(0, 1) + vName.substring(1).toLowerCase());
            String meta = (!TextUtils.isEmpty(op.modifiedBy) ? "Set By: " + op.modifiedBy : "")
                    + (!TextUtils.isEmpty(op.modifiedTsStr) ? "  ·  " + op.modifiedTsStr : "");
            tvVehMeta.setText(meta.isEmpty() ? "MoveOS lifecycle state" : meta);

            switch (op.mode) {
                case Msg.OpMode.CUSTOMER:
                    tvVehPin.setTextColor(Ui.POSITIVE);
                    tvVehPin.setBackground(Ui.round(activity, Ui.alpha(Ui.POSITIVE, 0x22), 12, 0));
                    Ui.styleChoice(btnCustomer, true);
                    break;
                case Msg.OpMode.SERVICE:
                    tvVehPin.setTextColor(Ui.WARNING);
                    tvVehPin.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x22), 12, 0));
                    Ui.styleChoice(btnService, true);
                    break;
                case Msg.OpMode.MFG:
                    tvVehPin.setTextColor(Ui.WARNING);
                    tvVehPin.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x22), 12, 0));
                    Ui.styleChoice(btnMfg, true);
                    break;
                default:
                    tvVehPin.setTextColor(Ui.MUTED);
                    tvVehPin.setBackground(Ui.round(activity, Ui.alpha(Ui.MUTED, 0x22), 12, 0));
                    break;
            }
        } else {
            tvVehPin.setText("UNAVAILABLE");
            tvVehPin.setTextColor(Ui.DIM);
            tvVehPin.setBackground(Ui.round(activity, Ui.alpha(Ui.MUTED, 0x22), 12, 0));
            tvVehState.setText("Mode unavailable");
            tvVehMeta.setText("MoveOS lifecycle state");
        }

        // 3. Network Firewall & Scooter Security card updates
        if ("cust".equals(netMode)) {
            tvNetPin.setText("CUSTOMER (LOCKED)");
            tvNetPin.setTextColor(Ui.POSITIVE);
            tvNetPin.setBackground(Ui.round(activity, Ui.alpha(Ui.POSITIVE, 0x22), 12, 0));
            tvNetDetail.setText("IPv4 diagnostics and untrusted ADB keys are blocked.");
        } else if ("serv".equals(netMode)) {
            tvNetPin.setText("SERVICE (ADB UNLOCKED)");
            tvNetPin.setTextColor(Ui.WARNING);
            tvNetPin.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x22), 12, 0));
            tvNetDetail.setText("Workshop diagnostics and authorized ADB access are enabled.");
        } else if ("mfg".equals(netMode)) {
            tvNetPin.setText("MFG (OPEN ENGINEERING)");
            tvNetPin.setTextColor(Ui.WARNING);
            tvNetPin.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x22), 12, 0));
            tvNetDetail.setText("Factory engineering diagnostics and ADB access are enabled.");
        } else if (netMode.isEmpty()) {
            tvNetPin.setText("NOT SET");
            tvNetPin.setTextColor(Ui.DIM);
            tvNetPin.setBackground(Ui.round(activity, Ui.alpha(Ui.MUTED, 0x22), 12, 0));
            tvNetDetail.setText("Android property persist.ola.security.scootermode is not set.");
        } else {
            tvNetPin.setText(netMode.toUpperCase());
            tvNetPin.setTextColor(Ui.TEXT);
            tvNetPin.setBackground(Ui.round(activity, Ui.alpha(Ui.MUTED, 0x22), 12, 0));
            tvNetDetail.setText("Android property persist.ola.security.scootermode = " + netMode);
        }
    }

    private void confirm(int targetMode, String netMode) {
        String title;
        String message;
        if (targetMode == Msg.OpMode.CUSTOMER) {
            title = "Switch to Customer Mode?";
            message = "This sets Vehicle Operation Mode to CUSTOMER (Mode 2) via gRPC SetVehicleOperationMode and synchronizes persist.ola.security.scootermode=cust.\n\n"
                    + "• Vehicle VCU Lifecycle: CUSTOMER\n"
                    + "• TCP 50005 and 5555 closed over IPv4 (iptables)\n"
                    + "• adbd stops trusting unauthorized keys\n"
                    + "• Active IPv6 session remains connected without dropping\n\n"
                    + "Production road riding and customer operation mode.";
        } else if (targetMode == Msg.OpMode.SERVICE) {
            title = "Switch to Service Mode?";
            message = "This sets Vehicle Operation Mode to SERVICE (Mode 3) via gRPC SetVehicleOperationMode and synchronizes persist.ola.security.scootermode=serv.\n\n"
                    + "• Vehicle VCU Lifecycle: SERVICE\n"
                    + "• TCP 50005 and 5555 open over IPv4\n"
                    + "• adbd restarts and accepts diagnostic keys\n"
                    + "• Active IPv6 session remains connected without dropping\n\n"
                    + "Recommended during active service center diagnostics.";
        } else {
            targetMode = Msg.OpMode.MFG;
            netMode = "mfg";
            title = "Switch to Manufacturing (MFG) Mode?";
            message = "This sets Vehicle Operation Mode to MANUFACTURING (Mode 1) via gRPC SetVehicleOperationMode and synchronizes persist.ola.security.scootermode=mfg.\n\n"
                    + "• Vehicle VCU Lifecycle: MANUFACTURING\n"
                    + "• TCP 50005 and 5555 open over IPv4\n"
                    + "• adbd runs in open engineering mode (no key prompt)\n"
                    + "• Active IPv6 session remains connected without dropping\n\n"
                    + "Factory provisioning and open engineering diagnostics.";
        }

        final int modeToApply = targetMode;
        final String netToApply = netMode;
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Switch", (d, w) -> apply(modeToApply, netToApply))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void apply(int targetMode, String netMode) {
        tvResult.setVisibility(View.VISIBLE);
        tvResult.setText("Switching Vehicle Operation Mode to " + modeName(targetMode).toUpperCase() + " via gRPC...");
        tvResult.setTextColor(Ui.DIM);
        conn.run(rpc -> {
            // 1. Send gRPC SetVehicleOperationMode
            Msg.Response vehResp = rpc.setVehicleOperationMode(targetMode, "mfg", 20_000);
            // 2. Synchronize Android network security mode property
            Msg.Response netResp = rpc.setNetworkMode(netMode, 20_000);
            Thread.sleep(700);

            // 3. Query updated states
            String currentNet = rpc.networkMode();
            Msg.OpMode currentOp;
            try {
                currentOp = rpc.vehicleOperationMode();
            } catch (Exception e) {
                currentOp = null;
            }
            return new Object[]{vehResp, netResp, currentNet, currentOp};
        }, (value, error) -> {
            if (error != null) {
                tvResult.setText("Failed: " + error.getMessage());
                tvResult.setTextColor(Ui.BAD);
                return;
            }
            Msg.Response vehResp = (Msg.Response) value[0];
            String currentNet = (String) value[2];
            Msg.OpMode currentOp = (Msg.OpMode) value[3];

            updateUi(currentNet, currentOp);

            boolean success = vehResp != null && vehResp.ok();
            String name = currentOp != null ? currentOp.modeName().toUpperCase() : modeName(targetMode).toUpperCase();
            tvResult.setText(success
                    ? "Success: Vehicle Operation Mode is now " + name + " (scootermode=" + (currentNet != null ? currentNet.trim() : "") + ")."
                    : "Vehicle mode update response: " + (vehResp != null ? vehResp.message : "unknown"));
            tvResult.setTextColor(success ? Ui.POSITIVE : Ui.WARN);

            if (listener != null) {
                listener.onModeChanged(currentNet != null ? currentNet.trim() : null,
                        currentOp != null ? currentOp.modeName() : null);
            }
        });
    }

    private static String modeName(int mode) {
        switch (mode) {
            case Msg.OpMode.MFG:
                return "manufacturing";
            case Msg.OpMode.CUSTOMER:
                return "customer";
            case Msg.OpMode.SERVICE:
                return "service";
            case Msg.OpMode.DECOMMISSIONED:
                return "decommissioned";
            default:
                return "none";
        }
    }
}
