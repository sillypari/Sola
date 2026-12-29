package dev.sola;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;

/**
 * Lightweight, zero-lag SoundPool feedback cues for SOLA events.
 * Uses approved synthesized WAV chimes in res/raw; gated by the Sound Feedback
 * toggle in SOLA Settings ("app_sounds").
 */
public final class SolaSounds {

    private static final long COOLDOWN_MS = 450L;

    private static SoundPool pool;
    private static boolean enabled = true;
    private static int idConnected;
    private static int idDisconnected;
    private static int idSuccess;
    private static int idWarning;
    private static int idError;
    private static int idRecStart;
    private static int idRecStop;

    private static final long[] lastPlayed = new long[8];

    private SolaSounds() {}

    public static synchronized void init(Context context) {
        if (pool != null || context == null) return;
        Context app = context.getApplicationContext();
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder()
                .setMaxStreams(3)
                .setAudioAttributes(attrs)
                .build();
        idConnected = pool.load(app, R.raw.sola_connected, 1);
        idDisconnected = pool.load(app, R.raw.sola_disconnected, 1);
        idSuccess = pool.load(app, R.raw.sola_success, 1);
        idWarning = pool.load(app, R.raw.sola_warning, 1);
        idError = pool.load(app, R.raw.sola_error, 1);
        idRecStart = pool.load(app, R.raw.sola_rec_start, 1);
        idRecStop = pool.load(app, R.raw.sola_rec_stop, 1);
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void connected() { play(0, idConnected); }
    public static void disconnected() { play(1, idDisconnected); }
    public static void success() { play(2, idSuccess); }
    public static void warning() { play(3, idWarning); }
    public static void error() { play(4, idError); }
    public static void recStart() { play(5, idRecStart); }
    public static void recStop() { play(6, idRecStop); }

    private static void play(int slot, int soundId) {
        if (!enabled || soundId == 0) return;
        SoundPool p = pool;
        if (p == null) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastPlayed[slot] < COOLDOWN_MS) return;
        lastPlayed[slot] = now;
        try {
            p.play(soundId, 1f, 1f, 1, 0, 1f);
        } catch (Throwable ignored) {}
    }

    public static synchronized void release() {
        if (pool != null) {
            try {
                pool.release();
            } catch (Throwable ignored) {}
            pool = null;
            idConnected = idDisconnected = idSuccess = idWarning = 0;
            idError = idRecStart = idRecStop = 0;
        }
    }
}
