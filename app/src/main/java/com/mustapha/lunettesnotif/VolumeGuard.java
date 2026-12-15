package com.mustapha.lunettesnotif;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

/** Plancher de volume: le volume média ne descend jamais sous le minimum choisi (quand les lunettes sont connectées). */
final class VolumeGuard {
    private final Context c;
    private final AudioManager am;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean running;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            check();
            if (running) h.postDelayed(this, 2000);
        }
    };
    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context ctx, Intent i) { check(); }
    };

    VolumeGuard(Context c) {
        this.c = c.getApplicationContext();
        this.am = (AudioManager) this.c.getSystemService(Context.AUDIO_SERVICE);
    }

    void start() {
        if (running) return;
        running = true;
        try { c.registerReceiver(rx, new IntentFilter("android.media.VOLUME_CHANGED_ACTION")); } catch (Throwable ignored) { }
        h.post(poll);
    }

    void stop() {
        running = false;
        h.removeCallbacks(poll);
        try { c.unregisterReceiver(rx); } catch (Throwable ignored) { }
    }

    private void check() {
        try {
            if (!Prefs.sp(c).getBoolean("minVolOn", true)) return;
            if (Speaker.DUCKING || !Util.glassesActive(c)) return;
            int pct = Prefs.sp(c).getInt("minVol", 35);
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int min = (int) Math.ceil(max * pct / 100.0);
            if (min < 1) min = 1;
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) < min) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, min, 0);
            }
        } catch (Throwable ignored) { }
    }
}
