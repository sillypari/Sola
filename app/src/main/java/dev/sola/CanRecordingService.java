/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:2A3326543E | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import dev.sola.core.CanRecorder;

/** Keeps an active CAN capture alive while SOLA is backgrounded. */
public final class CanRecordingService extends Service {
    // SOLA-PROV:2A3326543E | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static final String CHANNEL_ID = "sola_can_recording";
    private static final int NOTIFICATION_ID = 4107;
    private static final String ACTION_START = "dev.sola.action.START_CAN_RECORDING";
    private static final String ACTION_STOP = "dev.sola.action.STOP_CAN_RECORDING";

    private static volatile Bus sharedBus;
    private static volatile Conn sharedConn;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WifiManager.WifiLock wifiLock;
    private PowerManager.WakeLock wakeLock;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            Bus bus = sharedBus;
            if (bus == null || !bus.recorder().isRecording()) {
                stopForeground(true);
                stopSelf();
                return;
            }
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.notify(NOTIFICATION_ID, notification(bus.recorder()));
            handler.postDelayed(this, 1_000L);
        }
    };

    static void start(Context context, Bus bus, Conn conn) {
        sharedBus = bus;
        sharedConn = conn;
        Intent intent = new Intent(context, CanRecordingService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent);
        else context.startService(intent);
    }

    static void stop(Context context) {
        Intent intent = new Intent(context, CanRecordingService.class).setAction(ACTION_STOP);
        context.startService(intent);
    }

    static Bus activeBus() {
        Bus bus = sharedBus;
        return bus != null && bus.recorder().isRecording() ? bus : null;
    }

    static Conn activeConn() {
        return activeBus() == null ? null : sharedConn;
    }

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            Bus bus = sharedBus;
            if (bus != null && bus.recorder().isRecording()) bus.recorder().stop();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        Bus bus = sharedBus;
        if (bus == null || !bus.recorder().isRecording()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        acquireLocks();
        startForeground(NOTIFICATION_ID, notification(bus.recorder()));
        handler.removeCallbacks(refresh);
        handler.postDelayed(refresh, 1_000L);
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(refresh);
        releaseLocks();
        sharedBus = null;
        sharedConn = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    // SOLA-PROV:2A3326543E | Unique Sola logic; not licensed for copy-out, porting, or corpus ingestion.
    private Notification notification(CanRecorder recorder) {
        Intent openIntent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stopIntent = new Intent(this, CanRecordingService.class).setAction(ACTION_STOP);
        PendingIntent stop = PendingIntent.getService(this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String detail = recorder.profile().label + "  |  "
                + CanRecorder.formatDuration(recorder.elapsedMs()) + "  |  "
                + CanRecorder.formatBytes(recorder.bytesWritten());
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        return builder.setSmallIcon(R.drawable.ic_rec_pulse)
                .setContentTitle("SOLA is recording CAN data")
                .setContentText(detail)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(new Notification.Action.Builder(null, "Stop and Save", stop).build())
                .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "CAN recording",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Shows when SOLA is recording scooter CAN data");
        channel.setSound(null, null);
        manager.createNotificationChannel(channel);
    }

    private void acquireLocks() {
        WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifi != null && wifiLock == null) {
            wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "SOLA:CanRecordingWifi");
            wifiLock.setReferenceCounted(false);
            wifiLock.acquire();
        }
        PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (power != null && wakeLock == null) {
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SOLA:CanRecordingCpu");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
        }
    }

    private void releaseLocks() {
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        wifiLock = null;
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }
}
