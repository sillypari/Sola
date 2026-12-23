/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:E871958DD0 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.flyfishxu.kadb.stream.AdbStream;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Locale;

import dev.sola.core.Addr;
import dev.sola.core.Rpc;

/**
 * Scooter screencast tool combining one-shot PNG display capture and live scrcpy
 * screen mirroring with touch/key control, live frame capture, and MP4 recording.
 */
final class ScreenshotTab implements Tab {
    static final int SAVE_REQUEST = 73;
    // SOLA-PROV:E871958DD0 | Provenance marker for audit tracing; Sola keeps all rights under LicenseRef-Sola-Proprietary.
    private static final int MAX_ENCODED_BYTES = 12 * 1024 * 1024;
    private static final String REMOTE_SERVER_PATH = "/data/local/tmp/scrcpy-server.jar";
    private static final String ASSET_SERVER_PATH = "adb/scrcpy-server";
    private static final int MAX_LOG_LINES = 150;

    private final Activity activity;
    private final Conn conn;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final LinearLayout root;
    private final Button tabScreenshot;
    private final Button tabMirror;

    // --- Mode 1: Simple screenshot ---
    private final LinearLayout screenshotCard;
    private final TextView captureStatus;
    private final LinearLayout captureEmptyState;
    private final ImageView capturePreview;
    private final Button captureBtn;
    private final Button saveCaptureBtn;
    private byte[] png;
    private boolean capturing;

    // Pending SAF save target (PNG bytes or temporary MP4 file)
    private byte[] pendingSaveBytes;
    private File pendingSaveFile;
    private String pendingSaveMime;

    // --- Mode 2: Live mirror ---
    private final LinearLayout mirrorPane;
    private final TextView mirrorStatus;
    private final TextView resBadge;
    private final TextView recBadge;
    private final FrameLayout viewportBox;
    private final TextureView mirrorTexture;
    private final LinearLayout mirrorPlaceholder;
    private final Button snapMirrorBtn;
    private final Button recordMirrorBtn;
    private final Button volDownBtn;
    private final Button volUpBtn;
    private final Button homeBtn;
    private final Button backBtn;
    private final Button rotateBtn;
    private final Button muteBtn;
    private final Button streamActionBtn;

    private final LinearLayout snapshotCard;
    private final TextView snapshotNote;
    private final ImageView snapshotPreview;
    private byte[] lastMirrorSnapPng;

    private final ImageView logToggleBtn;
    private final TextView logText;
    private final Deque<String> logLines = new ArrayDeque<>();
    private boolean logsExpanded;

    private final AdbBridge adbBridge = new AdbBridge();
    private final ScrcpyVideoPlayer videoPlayer = new ScrcpyVideoPlayer();
    private final ScrcpyAudioPlayer audioPlayer = new ScrcpyAudioPlayer();
    private final ScrcpyController controller = new ScrcpyController();
    private final Object setupLock = new Object();

    private volatile Surface mirrorSurface;
    private volatile AdbStream videoStream;
    private volatile AdbStream audioStream;
    private volatile AdbStream controlStream;
    private volatile int sessionGen;
    private volatile boolean connectingMirror;
    private volatile boolean mirroringActive;
    private volatile boolean serverAssetReady;
    private volatile boolean prewarming;

    private boolean mirrorMode;
    private boolean isRotated;
    private int videoWidth = 800;
    private int videoHeight = 480;
    private long recordingStartMs;

    private final Runnable recordingTicker = new Runnable() {
        @Override
        public void run() {
            if (!videoPlayer.isRecording() || !mirroringActive) {
                recBadge.setVisibility(View.GONE);
                return;
            }
            long elapsedSec = Math.max(0L, (System.currentTimeMillis() - recordingStartMs) / 1000L);
            long mins = elapsedSec / 60L;
            long secs = elapsedSec % 60L;
            Ui.pill(recBadge, String.format(Locale.US, "REC %02d:%02d", mins, secs), Ui.ERROR);
            recBadge.setVisibility(View.VISIBLE);
            mainHandler.postDelayed(this, 500L);
        }
    };

    ScreenshotTab(Activity activity, Conn conn) {
        this.activity = activity;
        this.conn = conn;

        root = Ui.column(activity);

        // Uniform recessed segmented mode switcher
        LinearLayout modeRow = Ui.segmentedContainer(activity);
        tabScreenshot = Ui.segmentButton(activity, "Screenshot", v -> switchMode(false));
        tabMirror = Ui.segmentButton(activity, "Live Mirror", v -> switchMode(true));
        LinearLayout.LayoutParams leftP = new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f);
        LinearLayout.LayoutParams rightP = new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f);
        modeRow.addView(tabScreenshot, leftP);
        modeRow.addView(tabMirror, rightP);
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(-1, -2);
        switchParams.bottomMargin = Ui.dp(activity, 12);
        root.addView(modeRow, switchParams);

        // ============================================================ Mode 1: Simple screenshot
        screenshotCard = Ui.card(activity);
        screenshotCard.addView(Ui.cardHeader(activity, R.drawable.ic_hd_display, "Screenshot"));

        captureStatus = Ui.note(activity, "");
        screenshotCard.addView(captureStatus);
        captureEmptyState = Ui.emptyState(activity, R.drawable.ic_connect_plug,
                "Scooter Not Connected", "Connect to capture the head-unit display.");
        screenshotCard.addView(captureEmptyState);

        capturePreview = new ImageView(activity);
        capturePreview.setAdjustViewBounds(true);
        capturePreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        capturePreview.setContentDescription("Captured scooter display");
        capturePreview.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 10, 0));
        capturePreview.setVisibility(View.GONE);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 200));
        previewParams.topMargin = Ui.dp(activity, 12);
        screenshotCard.addView(capturePreview, previewParams);

        LinearLayout screenshotActions = Ui.row(activity);
        captureBtn = Ui.accent(activity, "Capture Display", v -> capture());
        saveCaptureBtn = Ui.button(activity, "Save PNG", v -> saveSimpleScreenshotWithPicker());
        saveCaptureBtn.setVisibility(View.GONE);
        screenshotActions.addView(captureBtn, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        saveParams.setMarginStart(Ui.dp(activity, 8));
        screenshotActions.addView(saveCaptureBtn, saveParams);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, -2);
        actionParams.topMargin = Ui.dp(activity, 12);
        screenshotCard.addView(screenshotActions, actionParams);
        root.addView(screenshotCard);

        // ============================================================ Mode 2: Live mirror
        mirrorPane = Ui.column(activity);
        mirrorPane.setVisibility(View.GONE);

        LinearLayout mirrorCard = Ui.card(activity);
        LinearLayout badgesRow = Ui.row(activity);
        resBadge = Ui.text(activity, "800 × 480", 11f, Ui.MUTED);
        resBadge.setTypeface(Typeface.MONOSPACE);
        resBadge.setVisibility(View.GONE);
        recBadge = Ui.pill(activity, "REC 00:00", Ui.ERROR);
        recBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams recP = new LinearLayout.LayoutParams(-2, -2);
        recP.setMarginStart(Ui.dp(activity, 6));
        badgesRow.addView(resBadge);
        badgesRow.addView(recBadge, recP);
        mirrorCard.addView(Ui.cardHeader(activity, R.drawable.ic_screen_share, "Live Mirror", badgesRow));

        mirrorStatus = Ui.note(activity, "Ready to start live scooter mirror.");
        mirrorCard.addView(mirrorStatus);

        viewportBox = new FrameLayout(activity);
        viewportBox.setBackground(Ui.round(activity, Ui.isDarkTheme() ? Ui.BG : Ui.TEXT, 14, 0));
        viewportBox.setClipToPadding(false);
        viewportBox.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol)) {
                updateTextureLayout();
            }
        });

        mirrorTexture = new TextureView(activity);
        mirrorTexture.setOpaque(false);
        mirrorTexture.setAlpha(0f);
        mirrorTexture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
                releaseSurface();
                mirrorSurface = new Surface(st);
                applyRotationTransform();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
                applyRotationTransform();
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                releaseSurface();
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {
            }
        });
        mirrorTexture.setOnTouchListener((v, event) -> {
            if (!mirroringActive || connectingMirror) {
                return false;
            }
            if (v.getParent() != null) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            int actionMasked = event.getActionMasked();
            int scrcpyAction;
            int pointerIndex;
            switch (actionMasked) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN:
                    scrcpyAction = 0;
                    pointerIndex = event.getActionIndex();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_CANCEL:
                    scrcpyAction = 1;
                    pointerIndex = event.getActionIndex();
                    break;
                case MotionEvent.ACTION_MOVE:
                    scrcpyAction = 2;
                    pointerIndex = 0;
                    break;
                default:
                    return true;
            }
            long pointerId = event.getPointerId(pointerIndex);
            controller.sendTouchEvent(
                    scrcpyAction,
                    pointerId,
                    event.getX(pointerIndex),
                    event.getY(pointerIndex),
                    v.getWidth(),
                    v.getHeight(),
                    videoPlayer.videoWidth(),
                    videoPlayer.videoHeight(),
                    event.getPressure(pointerIndex),
                    isRotated
            );
            return true;
        });

        FrameLayout.LayoutParams texParams = new FrameLayout.LayoutParams(-1, Ui.dp(activity, 210), Gravity.CENTER);
        viewportBox.addView(mirrorTexture, texParams);

        mirrorPlaceholder = Ui.column(activity);
        mirrorPlaceholder.setBackground(Ui.round(activity, Ui.isDarkTheme() ? Ui.BG : Ui.TEXT, 14, 0));
        mirrorPlaceholder.setGravity(Gravity.CENTER);
        mirrorPlaceholder.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 24), Ui.dp(activity, 16), Ui.dp(activity, 24));
        ImageView emptyIcon = new ImageView(activity);
        emptyIcon.setImageResource(R.drawable.ic_display_monitor);
        emptyIcon.setColorFilter(Ui.MUTED);
        LinearLayout.LayoutParams iconP = new LinearLayout.LayoutParams(Ui.dp(activity, 34), Ui.dp(activity, 34));
        iconP.bottomMargin = Ui.dp(activity, 8);
        mirrorPlaceholder.addView(emptyIcon, iconP);
        TextView emptyLabel = Ui.note(activity, "Tap Start live mirror to stream display & touch");
        emptyLabel.setGravity(Gravity.CENTER);
        mirrorPlaceholder.addView(emptyLabel);
        viewportBox.addView(mirrorPlaceholder, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        LinearLayout.LayoutParams vpParams = new LinearLayout.LayoutParams(-1, -2);
        vpParams.topMargin = Ui.dp(activity, 12);
        mirrorCard.addView(viewportBox, vpParams);

        // Live Capture PNG & Record MP4 row
        LinearLayout mediaRow = Ui.row(activity);
        snapMirrorBtn = Ui.button(activity, "Capture PNG", v -> captureMirrorFrame());
        recordMirrorBtn = Ui.button(activity, "Record MP4", v -> toggleRecording());
        mediaRow.addView(snapMirrorBtn, new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f));
        LinearLayout.LayoutParams recBtnP = new LinearLayout.LayoutParams(0, Ui.dp(activity, 44), 1f);
        recBtnP.setMarginStart(Ui.dp(activity, 8));
        mediaRow.addView(recordMirrorBtn, recBtnP);
        LinearLayout.LayoutParams mediaRowP = new LinearLayout.LayoutParams(-1, -2);
        mediaRowP.topMargin = Ui.dp(activity, 10);
        mirrorCard.addView(mediaRow, mediaRowP);

        // Navigation & Audio controls (2 neat 3-button rows so labels fit comfortably on small screens)
        LinearLayout navRow1 = Ui.row(activity);
        volDownBtn = smallCtrlBtn("Vol -", v -> adjustScooterVolume(false));
        volUpBtn = smallCtrlBtn("Vol +", v -> adjustScooterVolume(true));
        homeBtn = smallCtrlBtn("Home", v -> controller.sendKeycode(KeyEvent.KEYCODE_HOME));
        addEqualRowItem(navRow1, volDownBtn, false);
        addEqualRowItem(navRow1, volUpBtn, true);
        addEqualRowItem(navRow1, homeBtn, true);
        LinearLayout.LayoutParams nav1P = new LinearLayout.LayoutParams(-1, -2);
        nav1P.topMargin = Ui.dp(activity, 8);
        mirrorCard.addView(navRow1, nav1P);

        LinearLayout navRow2 = Ui.row(activity);
        backBtn = smallCtrlBtn("Back", v -> controller.sendKeycode(KeyEvent.KEYCODE_BACK));
        rotateBtn = smallCtrlBtn("Rotate", v -> toggleRotation());
        muteBtn = smallCtrlBtn("Audio On", v -> toggleMute());
        addEqualRowItem(navRow2, backBtn, false);
        addEqualRowItem(navRow2, rotateBtn, true);
        addEqualRowItem(navRow2, muteBtn, true);
        LinearLayout.LayoutParams nav2P = new LinearLayout.LayoutParams(-1, -2);
        nav2P.topMargin = Ui.dp(activity, 6);
        mirrorCard.addView(navRow2, nav2P);

        // Main stream start / cancel / stop button
        streamActionBtn = Ui.accent(activity, "Start Live Mirror", v -> {
            if (connectingMirror || mirroringActive) {
                stopMirroring();
            } else {
                startMirroring();
            }
        });
        LinearLayout.LayoutParams streamBtnP = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 44));
        streamBtnP.topMargin = Ui.dp(activity, 12);
        mirrorCard.addView(streamActionBtn, streamBtnP);

        mirrorPane.addView(mirrorCard);

        // Latest mirrored snapshot strip card
        snapshotCard = Ui.card(activity, 16);
        snapshotCard.addView(Ui.cardHeader(activity, R.drawable.ic_capture_image, "Captured Frame",
                Ui.button(activity, "Save Copy", v -> saveSnapshotCopyWithPicker())));
        snapshotNote = Ui.note(activity, "");
        snapshotCard.addView(snapshotNote);
        snapshotPreview = new ImageView(activity);
        snapshotPreview.setAdjustViewBounds(true);
        snapshotPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        snapshotPreview.setBackground(Ui.round(activity, Ui.SURFACE_HIGH, 10, 0));
        LinearLayout.LayoutParams spP = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 160));
        spP.topMargin = Ui.dp(activity, 8);
        snapshotCard.addView(snapshotPreview, spP);
        snapshotCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams snapCardP = new LinearLayout.LayoutParams(-1, -2);
        snapCardP.topMargin = Ui.dp(activity, 12);
        mirrorPane.addView(snapshotCard, snapCardP);

        // Collapsible diagnostics log card
        LinearLayout logCard = Ui.card(activity, 16);
        logToggleBtn = new ImageView(activity);
        logToggleBtn.setImageResource(R.drawable.arrow_drop_down_circle_24);
        logToggleBtn.setColorFilter(Ui.MUTED);
        logToggleBtn.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20)));
        LinearLayout logHeader = Ui.cardHeader(activity, R.drawable.ic_terminal, "Mirror Logs", logToggleBtn);
        logHeader.setOnClickListener(v -> toggleLogs());
        logCard.addView(logHeader);

        logText = Ui.terminalBox(activity, "No stream events yet.", 0);
        android.widget.ScrollView logScroll = Ui.terminalViewport(activity, logText, 240);
        logScroll.setVisibility(View.GONE);
        LinearLayout.LayoutParams logBodyP = new LinearLayout.LayoutParams(-1, -2);
        logBodyP.topMargin = Ui.dp(activity, 8);
        logCard.addView(logScroll, logBodyP);

        LinearLayout.LayoutParams logCardP = new LinearLayout.LayoutParams(-1, -2);
        logCardP.topMargin = Ui.dp(activity, 12);
        mirrorPane.addView(logCard, logCardP);

        root.addView(mirrorPane);

        switchMode(false);
        refreshMirrorControls();
    }

    private Button smallCtrlBtn(String label, View.OnClickListener listener) {
        Button b = Ui.button(activity, label, listener);
        b.setTextSize(12);
        b.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6));
        return b;
    }

    private void addEqualRowItem(LinearLayout row, View child, boolean startMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 36), 1f);
        if (startMargin) lp.setMarginStart(Ui.dp(activity, 6));
        row.addView(child, lp);
    }

    private void switchMode(boolean toMirror) {
        if (!toMirror && (connectingMirror || mirroringActive)) {
            stopMirroring();
        }
        this.mirrorMode = toMirror;
        Ui.styleSegment(tabScreenshot, !toMirror);
        Ui.styleSegment(tabMirror, toMirror);
        screenshotCard.setVisibility(toMirror ? View.GONE : View.VISIBLE);
        mirrorPane.setVisibility(toMirror ? View.VISIBLE : View.GONE);
        if (toMirror) {
            updateTextureLayout();
            refreshMirrorControls();
        } else {
            refreshScreenshotUi();
        }
    }

    @Override
    public View view() {
        return root;
    }

    @Override
    public void onShow() {
        refreshScreenshotUi();
        refreshMirrorControls();
        prewarmMirrorAsync();
    }

    private void prewarmMirrorAsync() {
        Rpc rpc = conn.rpc();
        Addr.Target target = conn.target();
        if (rpc == null || target == null || prewarming || mirroringActive || connectingMirror) {
            return;
        }
        prewarming = true;
        Thread warmThread = new Thread(() -> {
            try {
                ensureServerPrepared(rpc, target, false);
            } catch (Exception ignored) {
            } finally {
                prewarming = false;
            }
        }, "sola-scrcpy-warm");
        warmThread.setDaemon(true);
        warmThread.start();
    }

    private File ensureServerPrepared(Rpc rpc, Addr.Target target, boolean logProgress) throws Exception {
        synchronized (setupLock) {
            File serverFile = extractServerAsset();
            if (logProgress) {
                mainHandler.post(() -> Ui.set(mirrorStatus, "Connecting ADB…"));
            }
            adbBridge.ensureConnected(activity, rpc, target, logProgress ? this::appendLog : null);

            String remoteSize = adbBridge.shell("stat -c %s " + REMOTE_SERVER_PATH + " 2>/dev/null");
            if (Long.toString(serverFile.length()).equals(remoteSize.trim())) {
                if (logProgress) {
                    appendLog("scrcpy-server cached on scooter (" + serverFile.length() + " bytes)");
                }
            } else {
                if (logProgress) {
                    mainHandler.post(() -> Ui.set(mirrorStatus, "Pushing scrcpy server…"));
                    appendLog("Pushing scrcpy-server (" + serverFile.length() + " bytes)");
                }
                adbBridge.pushFile(serverFile, REMOTE_SERVER_PATH);
            }
            return serverFile;
        }
    }

    @Override
    public void onHide() {
        if (connectingMirror || mirroringActive) {
            stopMirroring();
        }
    }

    @Override
    public boolean onBack() {
        if (mirrorMode) {
            switchMode(false);
            return true;
        }
        return false;
    }

    private void refreshScreenshotUi() {
        boolean ready = conn.ready();
        Ui.setButtonEnabled(captureBtn, ready && !capturing);
        captureEmptyState.setVisibility(!ready && !capturing && png == null
                ? View.VISIBLE : View.GONE);
        captureStatus.setVisibility(ready || capturing || png != null ? View.VISIBLE : View.GONE);
        if (!capturing && png == null) {
            if (ready) Ui.set(captureStatus, "Ready to capture");
        }
    }

    // ------------------------------------------------------------------ Simple screenshot

    private void capture() {
        Rpc target = conn.rpc();
        if (capturing || target == null) {
            if (target == null) refreshScreenshotUi();
            return;
        }
        capturing = true;
        Ui.setButtonEnabled(captureBtn, false);
        Ui.set(captureStatus, "Capturing display…");
        conn.run(rpc -> readCapture(rpc, target), (image, error) -> {
            if (activity.isDestroyed()) return;
            capturing = false;
            Ui.setButtonEnabled(captureBtn, conn.ready());
            if (error != null || conn.rpc() != target || image == null) {
                Ui.set(captureStatus, error == null ? "Scooter connection changed."
                        : "Capture failed. " + error.getMessage());
                return;
            }
            png = image.png;
            capturePreview.setImageBitmap(image.preview);
            capturePreview.setVisibility(View.VISIBLE);
            saveCaptureBtn.setVisibility(View.VISIBLE);
            Ui.set(captureStatus, image.width + " × " + image.height + " px");
        });
    }

    private static Capture readCapture(Rpc rpc, Rpc target) {
        if (rpc != target) throw new IllegalStateException("Scooter connection changed.");
        String encoded = rpc.shell("screencap -p | base64", 15000);
        if (encoded.length() > MAX_ENCODED_BYTES) {
            throw new IllegalStateException("Screenshot is too large.");
        }
        byte[] image = Base64.decode(encoded, Base64.DEFAULT);
        if (image.length < 8 || (image[0] & 0xFF) != 0x89
                || image[1] != 'P' || image[2] != 'N' || image[3] != 'G') {
            throw new IllegalStateException("Scooter did not return a PNG.");
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(image, 0, image.length, options);
        int width = options.outWidth;
        int height = options.outHeight;
        if (width < 1 || height < 1 || width > 8192 || height > 8192) {
            throw new IllegalStateException("Screenshot dimensions are invalid.");
        }

        options.inJustDecodeBounds = false;
        int longest = Math.max(width, height);
        options.inSampleSize = longest <= 1280 ? 1 : Integer.highestOneBit(longest / 1280);
        Bitmap bitmap = BitmapFactory.decodeByteArray(image, 0, image.length, options);
        if (bitmap == null) throw new IllegalStateException("Screenshot preview could not be decoded.");
        return new Capture(image, bitmap, width, height);
    }

    private void saveSimpleScreenshotWithPicker() {
        if (png == null) return;
        launchSavePicker(png, null, "image/png", "SOLA-display-" + timestamp() + ".png");
    }

    private void saveSnapshotCopyWithPicker() {
        if (lastMirrorSnapPng == null) return;
        launchSavePicker(lastMirrorSnapPng, null, "image/png", "SOLA-mirror-" + timestamp() + ".png");
    }

    private void launchSavePicker(byte[] bytes, File file, String mime, String fileName) {
        pendingSaveBytes = bytes;
        pendingSaveFile = file;
        pendingSaveMime = mime;
        Intent destination = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        destination.addCategory(Intent.CATEGORY_OPENABLE);
        destination.setType(mime);
        destination.putExtra(Intent.EXTRA_TITLE, fileName);
        activity.startActivityForResult(destination, SAVE_REQUEST);
    }

    void saveResult(boolean confirmed, Uri destination) {
        byte[] bytes = pendingSaveBytes;
        File file = pendingSaveFile;
        String mime = pendingSaveMime;
        pendingSaveBytes = null;
        pendingSaveFile = null;
        pendingSaveMime = null;
        if (!confirmed || destination == null || (bytes == null && file == null)) {
            if (file != null && file.exists()) {
                file.delete();
            }
            return;
        }
        new Thread(() -> {
            boolean isVideo = "video/mp4".equals(mime);
            String outcome;
            try (OutputStream out = activity.getContentResolver().openOutputStream(destination, "w")) {
                if (out == null) throw new IllegalStateException("Destination unavailable");
                if (bytes != null) {
                    out.write(bytes);
                } else {
                    copyFileToStream(file, out);
                }
                outcome = isVideo ? "MP4 recording saved." : "PNG saved.";
            } catch (Exception e) {
                outcome = isVideo ? "Recording could not be saved." : "PNG could not be saved.";
            } finally {
                if (file != null && file.exists()) {
                    file.delete();
                }
            }
            String text = outcome;
            activity.runOnUiThread(() -> {
                Ui.set(mirrorMode ? mirrorStatus : captureStatus, text);
                if (mirrorMode) appendLog(text);
            });
        }, "sola-save-media").start();
    }

    // ------------------------------------------------------------------ Live mirror

    private void startMirroring() {
        Rpc rpc = conn.rpc();
        Addr.Target target = conn.target();
        if (rpc == null || target == null) {
            Ui.set(mirrorStatus, "Connect to a scooter first.");
            return;
        }
        if (connectingMirror || mirroringActive) return;

        final int gen = ++sessionGen;
        connectingMirror = true;
        mirroringActive = false;
        isRotated = false;
        videoWidth = 800;
        videoHeight = 480;
        refreshMirrorControls();
        updateTextureLayout();
        final long tStart = System.currentTimeMillis();
        Ui.set(mirrorStatus, "Starting live mirror…");
        appendLog("Starting mirror session against " + target.host);

        new Thread(() -> {
            try {
                ensureServerPrepared(rpc, target, true);
                checkSessionActive(gen);

                mainHandler.post(() -> Ui.set(mirrorStatus, "Launching scrcpy server…"));
                appendLog("Launching scrcpy server via gRPC (+" + (System.currentTimeMillis() - tStart) + "ms)");
                rpc.shell("pkill -f com.genymobile.scrcpy.Server 2>/dev/null || true; "
                        + "CLASSPATH=" + REMOTE_SERVER_PATH
                        + " app_process / com.genymobile.scrcpy.Server 5.0.1"
                        + " tunnel_forward=true audio=true control=true log_level=error"
                        + " </dev/null >/data/local/tmp/scrcpy-server.log 2>&1 &", 10_000);
                checkSessionActive(gen);

                mainHandler.post(() -> Ui.set(mirrorStatus, "Connecting to video stream…"));
                AdbStream vStream = null;
                for (int attempt = 0; attempt < 80; attempt++) {
                    checkSessionActive(gen);
                    try {
                        vStream = adbBridge.openStream("localabstract:scrcpy");
                        break;
                    } catch (Exception e) {
                        if (attempt == 79) {
                            String diag = adbBridge.shell(
                                    "ls -l " + REMOTE_SERVER_PATH
                                            + "; cat /data/local/tmp/scrcpy-server.log 2>/dev/null");
                            if (!diag.isEmpty()) {
                                appendLog("Server diag: " + diag);
                            }
                            throw new IllegalStateException("Mirror socket timed out: " + e.getMessage());
                        }
                        Thread.sleep(50);
                    }
                }
                if (vStream == null) throw new IllegalStateException("Video stream unavailable");
                this.videoStream = vStream;
                appendLog("Video stream opened (+" + (System.currentTimeMillis() - tStart) + "ms)");

                AdbStream aStream = null;
                try {
                    aStream = adbBridge.openStream("localabstract:scrcpy");
                    this.audioStream = aStream;
                } catch (Exception e) {
                    appendLog("Audio stream unavailable: " + e.getMessage());
                }

                AdbStream cStream = null;
                try {
                    cStream = adbBridge.openStream("localabstract:scrcpy");
                    this.controlStream = cStream;
                    controller.attach(cStream);
                } catch (Exception e) {
                    appendLog("Control stream unavailable: " + e.getMessage());
                }

                Surface surface = waitForMirrorSurface(gen);
                if (surface == null) {
                    throw new IllegalStateException("Mirror surface not ready");
                }

                checkSessionActive(gen);
                connectingMirror = false;
                mirroringActive = true;
                mainHandler.post(() -> {
                    Ui.set(mirrorStatus, "Streaming video (" + videoWidth + " × " + videoHeight + ")");
                    mirrorPlaceholder.setVisibility(View.GONE);
                    mirrorTexture.setAlpha(1f);
                    resBadge.setVisibility(View.VISIBLE);
                    resBadge.setText(videoWidth + " × " + videoHeight);
        resBadge.setTextColor(Ui.MUTED);
        resBadge.setBackground(null);
                    refreshMirrorControls();
                });

                if (aStream != null) {
                    final AdbStream audioIn = aStream;
                    Thread audioThread = new Thread(() -> {
                        try {
                            audioPlayer.decodeLoop(audioIn);
                        } finally {
                            closeQuietly(audioIn);
                        }
                    }, "sola-scrcpy-audio");
                    audioThread.setDaemon(true);
                    audioThread.start();
                }

                final AdbStream videoIn = vStream;
                Thread videoThread = new Thread(() -> {
                    try {
                        videoPlayer.decodeLoop(videoIn, surface, new ScrcpyVideoPlayer.Listener() {
                            @Override
                            public void onVideoSizeChanged(int width, int height) {
                                mainHandler.post(() -> {
                                    if (gen != sessionGen) return;
                                    videoWidth = width;
                                    videoHeight = height;
                                    mirrorPlaceholder.setVisibility(View.GONE);
                                    mirrorTexture.setAlpha(1f);
                                    resBadge.setText(width + " × " + height);
        resBadge.setTextColor(Ui.MUTED);
        resBadge.setBackground(null);
                                    updateTextureLayout();
                                });
                            }

                            @Override
                            public void onStatus(String message) {
                                appendLog(message);
                                mainHandler.post(() -> {
                                    if (gen == sessionGen) Ui.set(mirrorStatus, message);
                                });
                            }

                            @Override
                            public void onStreamEnded(String reason) {
                                appendLog(reason);
                                mainHandler.post(() -> {
                                    if (gen == sessionGen) {
                                        stopMirroringWithReason(reason, false);
                                    }
                                });
                            }
                        });
                    } finally {
                        closeQuietly(videoIn);
                    }
                }, "sola-scrcpy-video");
                videoThread.setDaemon(true);
                videoThread.start();
            } catch (SessionCancelledException cancelled) {
                cleanupTransportOnly();
            } catch (Exception e) {
                appendLog("Mirror error: " + e.getMessage());
                cleanupTransportOnly();
                mainHandler.post(() -> {
                    if (gen != sessionGen) return;
                    connectingMirror = false;
                    mirroringActive = false;
                    mirrorTexture.setAlpha(0f);
                    mirrorPlaceholder.setVisibility(View.VISIBLE);
                    resBadge.setVisibility(View.GONE);
                    recBadge.setVisibility(View.GONE);
                    Ui.set(mirrorStatus, "Mirror failed: " + e.getMessage());
                    refreshMirrorControls();
                });
            }
        }, "sola-scrcpy-connect").start();
    }

    private void checkSessionActive(int gen) {
        if (gen != sessionGen || activity.isDestroyed()) {
            throw new SessionCancelledException();
        }
    }

    private Surface waitForMirrorSurface(int gen) throws InterruptedException {
        for (int i = 0; i < 40; i++) {
            checkSessionActive(gen);
            Surface s = mirrorSurface;
            if (s != null && s.isValid()) return s;
            SurfaceTexture st = mirrorTexture.getSurfaceTexture();
            if (st != null) {
                Surface created = new Surface(st);
                mirrorSurface = created;
                return created;
            }
            Thread.sleep(50);
        }
        return null;
    }

    void stopMirroring() {
        stopMirroringWithReason("Mirror stopped.", false);
    }

    void destroyMirroring() {
        stopMirroringWithReason("Mirror stopped.", true);
    }

    private void stopMirroringWithReason(String statusText, boolean releaseAdb) {
        sessionGen++;
        boolean wasActive = mirroringActive || connectingMirror;
        connectingMirror = false;
        mirroringActive = false;
        mainHandler.removeCallbacks(recordingTicker);

        File pendingMp4 = videoPlayer.isRecording() ? videoPlayer.stopRecording() : null;
        cleanupTransportOnly(releaseAdb);

        if (wasActive) {
            Rpc rpc = conn.rpc();
            if (rpc != null) {
                Thread killThread = new Thread(() -> {
                    try {
                        rpc.shell("pkill -f com.genymobile.scrcpy.Server || true", 3000);
                    } catch (Exception ignored) {
                    }
                }, "sola-scrcpy-kill");
                killThread.setDaemon(true);
                killThread.start();
            }
            appendLog(statusText);
        }

        mirrorTexture.setAlpha(0f);
        mirrorPlaceholder.setVisibility(View.VISIBLE);
        resBadge.setVisibility(View.GONE);
        recBadge.setVisibility(View.GONE);
        Ui.set(mirrorStatus, statusText);
        refreshMirrorControls();

        if (pendingMp4 != null) {
            exportRecordedMp4(pendingMp4);
        }
    }

    private void cleanupTransportOnly() {
        cleanupTransportOnly(false);
    }

    private void cleanupTransportOnly(boolean releaseAdb) {
        videoPlayer.stop();
        audioPlayer.stop();
        controller.close();
        closeQuietly(videoStream);
        videoStream = null;
        closeQuietly(audioStream);
        audioStream = null;
        closeQuietly(controlStream);
        controlStream = null;
        if (releaseAdb) {
            adbBridge.disconnect();
        }
    }

    private void captureMirrorFrame() {
        if (!mirroringActive) {
            Ui.set(mirrorStatus, "Start live mirror before capturing a frame.");
            return;
        }
        int vw = Math.max(1, videoPlayer.videoWidth());
        int vh = Math.max(1, videoPlayer.videoHeight());
        Bitmap frame = !isRotated
                ? mirrorTexture.getBitmap(vw, vh)
                : mirrorTexture.getBitmap();
        if (frame == null) {
            Ui.set(mirrorStatus, "No video frame rendered yet.");
            return;
        }
        int capW = frame.getWidth();
        int capH = frame.getHeight();
        Ui.setButtonEnabled(snapMirrorBtn, false);
        Ui.set(mirrorStatus, "Saving " + capW + " × " + capH + " PNG…");
        new Thread(() -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                if (!frame.compress(Bitmap.CompressFormat.PNG, 100, baos)) {
                    throw new IllegalStateException("PNG encode failed");
                }
                byte[] bytes = baos.toByteArray();
                String name = "SOLA-mirror-" + timestamp() + ".png";
                boolean autoSaved = savePngToMediaStore(bytes, name);

                mainHandler.post(() -> {
                    if (activity.isDestroyed()) {
                        frame.recycle();
                        return;
                    }
                    lastMirrorSnapPng = bytes;
                    snapshotPreview.setImageBitmap(frame);
                    snapshotCard.setVisibility(View.VISIBLE);
                    Ui.setButtonEnabled(snapMirrorBtn, mirroringActive);
                    if (autoSaved) {
                        String msg = "Snapshot saved (" + capW + " × " + capH + ") to Pictures/Sola/" + name;
                        Ui.set(snapshotNote, msg);
                        Ui.set(mirrorStatus, msg);
                        appendLog(msg);
                    } else {
                        Ui.set(snapshotNote, "Choose destination to save captured frame (" + capW + " × " + capH + ").");
                        launchSavePicker(bytes, null, "image/png", name);
                    }
                });
            } catch (Exception e) {
                frame.recycle();
                mainHandler.post(() -> {
                    Ui.setButtonEnabled(snapMirrorBtn, mirroringActive);
                    Ui.set(mirrorStatus, "Snapshot failed: " + e.getMessage());
                    appendLog("Snapshot failed: " + e.getMessage());
                });
            }
        }, "sola-mirror-snap").start();
    }

    private void toggleRecording() {
        if (!mirroringActive) {
            Ui.set(mirrorStatus, "Start live mirror before recording.");
            return;
        }
        if (videoPlayer.isRecording()) {
            mainHandler.removeCallbacks(recordingTicker);
            File mp4 = videoPlayer.stopRecording();
            recBadge.setVisibility(View.GONE);
            refreshMirrorControls();
            if (mp4 == null) {
                Ui.set(mirrorStatus, "Recording too short — no frames captured.");
                appendLog("Recording stopped with 0 frames.");
                return;
            }
            exportRecordedMp4(mp4);
        } else {
            try {
                File dir = new File(activity.getCacheDir(), "recordings");
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new IllegalStateException("Cannot prepare recording cache");
                }
                File out = new File(dir, "SOLA-rec-" + timestamp() + ".mp4");
                videoPlayer.startRecording(out);
                recordingStartMs = System.currentTimeMillis();
                mainHandler.post(recordingTicker);
                Ui.set(mirrorStatus, "Recording MP4 stream…");
                appendLog("Recording started → " + out.getName());
                refreshMirrorControls();
            } catch (Exception e) {
                Ui.set(mirrorStatus, "Record start failed: " + e.getMessage());
                appendLog("Record start failed: " + e.getMessage());
            }
        }
    }

    private void exportRecordedMp4(File tempMp4) {
        String name = "SOLA-rec-" + timestamp() + ".mp4";
        Ui.set(mirrorStatus, "Finalizing MP4 recording…");
        new Thread(() -> {
            boolean saved = saveMp4ToMediaStore(tempMp4, name);
            if (saved) {
                tempMp4.delete();
                mainHandler.post(() -> {
                    String msg = "Recording saved to Movies/Sola/" + name;
                    Ui.set(mirrorStatus, msg);
                    appendLog(msg);
                });
            } else {
                mainHandler.post(() -> {
                    Ui.set(mirrorStatus, "Choose destination to save MP4 recording.");
                    launchSavePicker(null, tempMp4, "video/mp4", name);
                });
            }
        }, "sola-save-mp4").start();
    }

    private boolean savePngToMediaStore(byte[] bytes, String displayName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        ContentResolver resolver = activity.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Sola");
        values.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = null;
        try {
            uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return false;
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("Stream null");
                out.write(bytes);
            }
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
            return true;
        } catch (Exception e) {
            if (uri != null) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Exception ignored) {
                }
            }
            return false;
        }
    }

    private boolean saveMp4ToMediaStore(File source, String displayName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || source == null || !source.exists()) {
            return false;
        }
        ContentResolver resolver = activity.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Sola");
        values.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = null;
        try {
            uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return false;
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("Stream null");
                copyFileToStream(source, out);
            }
            values.clear();
            values.put(MediaStore.Video.Media.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
            return true;
        } catch (Exception e) {
            if (uri != null) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Exception ignored) {
                }
            }
            return false;
        }
    }

    private static void copyFileToStream(File file, OutputStream out) throws Exception {
        byte[] buf = new byte[16 * 1024];
        try (InputStream in = new FileInputStream(file)) {
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) out.write(buf, 0, n);
            }
        }
    }

    private void adjustScooterVolume(boolean increase) {
        Rpc rpc = conn.rpc();
        if (rpc == null) return;
        String dir = increase ? "raise" : "lower";
        new Thread(() -> {
            try {
                rpc.shell("cmd media_session volume --stream 3 --adj " + dir, 4000);
            } catch (Exception ignored) {
            }
        }, "sola-scrcpy-vol").start();
    }

    private void toggleRotation() {
        isRotated = !isRotated;
        updateTextureLayout();
        refreshMirrorControls();
    }

    private void toggleMute() {
        audioPlayer.setMuted(!audioPlayer.isMuted());
        refreshMirrorControls();
    }

    private void toggleLogs() {
        logsExpanded = !logsExpanded;
        if (logText.getParent() != null && logText.getParent().getParent() instanceof android.view.View) {
            ((android.view.View) logText.getParent().getParent()).setVisibility(logsExpanded ? View.VISIBLE : View.GONE);
        }
        logToggleBtn.animate().rotation(logsExpanded ? 180f : 0f).setDuration(160L).start();
    }

    private void updateTextureLayout() {
        int availW = viewportBox.getWidth();
        if (availW <= 0) return;

        int vw = Math.max(1, videoWidth);
        int vh = Math.max(1, videoHeight);
        int targetW;
        int targetH;
        if (!isRotated) {
            targetW = availW;
            targetH = Math.max(Ui.dp(activity, 160), (availW * vh) / vw);
        } else {
            int maxH = Math.max(Ui.dp(activity, 260),
                    (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.56f));
            int naturalH = (availW * vw) / vh;
            targetH = Math.min(naturalH, maxH);
            targetW = Math.max(Ui.dp(activity, 140), (targetH * vh) / vw);
        }

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mirrorTexture.getLayoutParams();
        if (lp.width != targetW || lp.height != targetH) {
            lp.width = targetW;
            lp.height = targetH;
            lp.gravity = Gravity.CENTER;
            mirrorTexture.setLayoutParams(lp);
        }
        mirrorTexture.post(this::applyRotationTransform);
    }

    private void applyRotationTransform() {
        int w = mirrorTexture.getWidth();
        int h = mirrorTexture.getHeight();
        if (w <= 0 || h <= 0) return;
        Matrix matrix = new Matrix();
        if (isRotated) {
            float cx = w / 2f;
            float cy = h / 2f;
            matrix.postRotate(90f, cx, cy);
            matrix.postScale((float) w / (float) h, (float) h / (float) w, cx, cy);
        }
        mirrorTexture.setTransform(matrix);
    }

    private void refreshMirrorControls() {
        boolean ready = conn.ready();
        boolean active = mirroringActive;
        boolean busy = connectingMirror;
        boolean rec = active && videoPlayer.isRecording();

        Ui.setButtonEnabled(snapMirrorBtn, active);
        Ui.setButtonEnabled(recordMirrorBtn, active);
        if (rec) {
            Ui.set(recordMirrorBtn, "Stop rec");
            recordMirrorBtn.setTextColor(Ui.ERROR);
            recordMirrorBtn.setBackground(Ui.round(activity, Ui.alpha(Ui.ERROR, 0x1E), 10, 0));
        } else {
            Ui.set(recordMirrorBtn, "Record MP4");
            recordMirrorBtn.setTextColor(active ? Ui.TEXT : Ui.DIM);
            recordMirrorBtn.setBackground(Ui.round(activity, Ui.SURFACE_MID, 10, 0));
        }

        snapMirrorBtn.setTextColor(active ? Ui.TEXT : Ui.DIM);
        Ui.setButtonEnabled(volDownBtn, active && ready);
        Ui.setButtonEnabled(volUpBtn, active && ready);
        Ui.setButtonEnabled(homeBtn, active);
        Ui.setButtonEnabled(backBtn, active);
        Ui.setButtonEnabled(rotateBtn, active);
        Ui.setButtonEnabled(muteBtn, active);

        Ui.styleChoice(rotateBtn, isRotated && active);
        Ui.set(muteBtn, audioPlayer.isMuted() ? "Muted" : "Audio On");
        Ui.styleChoice(muteBtn, active && !audioPlayer.isMuted());

        if (busy) {
            Ui.set(streamActionBtn, "Cancel Connection");
            streamActionBtn.setTextColor(Ui.ERROR);
            streamActionBtn.setBackground(Ui.round(activity, Ui.alpha(Ui.ERROR, 0x1E), 10, 0));
            Ui.setButtonEnabled(streamActionBtn, true);
        } else if (active) {
            Ui.set(streamActionBtn, "Stop Mirror");
            streamActionBtn.setTextColor(Ui.ERROR);
            streamActionBtn.setBackground(Ui.round(activity, Ui.alpha(Ui.ERROR, 0x1E), 10, 0));
            Ui.setButtonEnabled(streamActionBtn, true);
        } else {
            Ui.set(streamActionBtn, "Start Live Mirror");
            streamActionBtn.setTextColor(Ui.ACCENT_TEXT);
            streamActionBtn.setBackground(Ui.round(activity, Ui.PRIMARY, 10, 0));
            Ui.setButtonEnabled(streamActionBtn, ready);
        }
    }

    private File extractServerAsset() throws Exception {
        File out = new File(activity.getCacheDir(), "scrcpy-server.jar");
        if (serverAssetReady && out.exists() && out.length() > 0) {
            return out;
        }
        try (InputStream in = activity.getAssets().open(ASSET_SERVER_PATH);
             OutputStream fos = new FileOutputStream(out)) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) fos.write(buf, 0, n);
            }
        }
        serverAssetReady = true;
        return out;
    }

    private void appendLog(String line) {
        if (line == null || line.isEmpty()) return;
        String stamp = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String entry = stamp + "  " + line;
        mainHandler.post(() -> {
            if (activity.isDestroyed()) return;
            while (logLines.size() >= MAX_LOG_LINES) {
                logLines.pollFirst();
            }
            logLines.addLast(entry);
            StringBuilder sb = new StringBuilder();
            for (String s : logLines) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(s);
            }
            logText.setTextColor(Ui.TEXT);
            logText.setText(Ui.formatLogText(sb.toString()));
            if (logText.getParent() != null && logText.getParent().getParent() instanceof android.widget.ScrollView) {
                android.widget.ScrollView sv = (android.widget.ScrollView) logText.getParent().getParent();
                sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
            }
        });
    }

    private void releaseSurface() {
        Surface s = this.mirrorSurface;
        this.mirrorSurface = null;
        if (s != null) {
            try {
                s.release();
            } catch (Exception ignored) {
            }
        }
    }

    private static void closeQuietly(AdbStream s) {
        if (s != null) {
            try {
                s.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static String timestamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
    }

    private static final class SessionCancelledException extends RuntimeException {
    }

    private static final class Capture {
        final byte[] png;
        final Bitmap preview;
        final int width;
        final int height;

        Capture(byte[] png, Bitmap preview, int width, int height) {
            this.png = png;
            this.preview = preview;
            this.width = width;
            this.height = height;
        }
    }
}
