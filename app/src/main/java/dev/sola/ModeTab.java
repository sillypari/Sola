/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:1795B053F9 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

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

    // SOLA-PROV:1795B053F9 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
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
    private final TextView tvVehState;
    private final TextView tvVehMeta;
    private final TextView tvVehDetail;
    private final Button btnCustomer;
    private final Button btnService;
    private final Button btnMfg;

    // Feedback & Console Output
    private final TextView tvResult;
    private final Button btnRefresh;

    private ModeListener listener;

    public ModeTab(MainActivity activity, Conn conn) {
        this.activity = activity;
        this.conn = conn;
        this.body = Ui.column(activity);

        // 1. Connection Safety Callout (borderless soft tint)
        ipv4AlertBox = Ui.column(activity);
        ipv4AlertBox.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x1A), 14, 0));
        ipv4AlertBox.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 12), Ui.dp(activity, 14), Ui.dp(activity, 12));
        ipv4AlertBox.setVisibility(View.GONE);

        tvIpv4Title = Ui.text(activity, "IPv4 CONNECTION GUARD ACTIVE", 9.5f, Ui.WARNING);
        tvIpv4Title.setTypeface(Ui.uiSemiBold(tvIpv4Title.getContext()));
        tvIpv4Title.setLetterSpacing(0f);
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
        vehCard.addView(Ui.cardHeader(activity, R.drawable.ic_operation_mode, "Vehicle Operation Mode", null));

        tvVehState = Ui.text(activity, "Checking Current Mode", 16, Ui.TEXT);
        tvVehState.setTypeface(Ui.uiMedium(tvVehState.getContext()));
        tvVehState.setPadding(0, 0, 0, Ui.dp(activity, 2));
        vehCard.addView(tvVehState);

        tvVehMeta = Ui.text(activity, "MoveOS Lifecycle State", 11, Ui.MUTED);
        vehCard.addView(tvVehMeta);

        tvVehDetail = Ui.note(activity, "");
        tvVehDetail.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 10));
        vehCard.addView(tvVehDetail);

        // Vehicle Mode Action Buttons: Customer (2), Service (3), MFG (1)
        LinearLayout btnRow = Ui.segmentedContainer(activity);

        btnCustomer = Ui.segmentButton(activity, "Customer", v -> confirm(Msg.OpMode.CUSTOMER, "cust"));
        btnService = Ui.segmentButton(activity, "Service", v -> confirm(Msg.OpMode.SERVICE, "serv"));
        btnMfg = Ui.segmentButton(activity, "MFG", v -> confirm(Msg.OpMode.MFG, "mfg"));

        btnRow.addView(btnCustomer, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f));
        btnRow.addView(btnService, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f));
        btnRow.addView(btnMfg, new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f));

        vehCard.addView(btnRow);
        body.addView(vehCard);

        addSpace(body, 10);

        // 3. Output Status Banner
        tvResult = Ui.text(activity, "", 11, Ui.DIM);
        tvResult.setTypeface(Ui.monoRegular(activity));
        tvResult.setPadding(Ui.dp(activity, 2), 0, Ui.dp(activity, 2), Ui.dp(activity, 6));
        tvResult.setVisibility(View.GONE);
        body.addView(tvResult);

        // 5. Refresh State Control (crisp surface button so it stands out from page bg)
        btnRefresh = Ui.button(activity, "Refresh", v -> refresh());
        btnRefresh.setBackground(Ui.rippleRound(activity, Ui.isDarkTheme() ? Ui.SURFACE_HIGH : Ui.SURFACE, 12, Ui.alpha(Ui.TEXT, 0x10)));
        btnRefresh.setTextSize(13);
        btnRefresh.setTypeface(Ui.uiSemiBold(btnRefresh.getContext()));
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
            tvVehState.setText("Scooter disconnected");
            tvVehMeta.setText("MoveOS Lifecycle State");
            Ui.setButtonEnabled(btnCustomer, false);
            Ui.setButtonEnabled(btnService, false);
            Ui.setButtonEnabled(btnMfg, false);
            ipv4AlertBox.setVisibility(View.GONE);
            return;
        }

        boolean ipv6 = conn.ipv6();
        Ui.setButtonEnabled(btnCustomer, ipv6);
        Ui.setButtonEnabled(btnService, true);
        Ui.setButtonEnabled(btnMfg, true);

        if (!ipv6) {
            ipv4AlertBox.setVisibility(View.VISIBLE);
            ipv4AlertBox.setBackground(Ui.round(activity, Ui.alpha(Ui.WARNING, 0x1A), 14, 0));
            tvIpv4Title.setText("IPv4 CONNECTION GUARD ACTIVE");
            tvIpv4Title.setTextColor(Ui.WARNING);
            tvIpv4Warning.setText("Customer mode closes IPv4 — use IPv6 first.");
        } else {
            ipv4AlertBox.setVisibility(View.GONE);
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
        Ui.styleSegment(btnCustomer, false);

        btnService.setText("Service");
        Ui.styleSegment(btnService, false);

        btnMfg.setText("MFG");
        Ui.styleSegment(btnMfg, false);

        // 2. Vehicle Operation Mode card updates
        if (op != null) {
            String vName = op.modeName().toUpperCase();
            tvVehState.setText(vName.substring(0, 1) + vName.substring(1).toLowerCase());
            String meta = (!TextUtils.isEmpty(op.modifiedBy) ? "Set By: " + op.modifiedBy : "")
                    + (!TextUtils.isEmpty(op.modifiedTsStr) ? "  ·  " + op.modifiedTsStr : "");
            tvVehMeta.setText(meta.isEmpty() ? "MoveOS Lifecycle State" : meta);

            switch (op.mode) {
                case Msg.OpMode.CUSTOMER:
                    Ui.styleSegment(btnCustomer, true);
                    break;
                case Msg.OpMode.SERVICE:
                    Ui.styleSegment(btnService, true);
                    break;
                case Msg.OpMode.MFG:
                    Ui.styleSegment(btnMfg, true);
                    break;
                default:
                    break;
            }
        } else {
            tvVehState.setText("Mode Unavailable");
            tvVehMeta.setText("MoveOS Lifecycle State");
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
        Ui.confirmDialog(activity, title, message,
                "Cancel", "Switch", false, () -> apply(modeToApply, netToApply));
    }

    private void apply(int targetMode, String netMode) {
        tvResult.setVisibility(View.VISIBLE);
        tvResult.setText("Switching Vehicle Operation Mode to " + modeName(targetMode).toUpperCase() + " via gRPC…");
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
