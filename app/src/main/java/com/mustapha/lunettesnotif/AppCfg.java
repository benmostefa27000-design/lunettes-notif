package com.mustapha.lunettesnotif;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

/** Reglages perso par appli: une phrase ({appli} {titre} {texte}) et/ou un son. */
final class AppCfg {
    AppCfg() {}

    String phrase = "", sound = "";
    boolean real = false;

    static JSONObject all(Context c) {
        try { return new JSONObject(Prefs.sp(c).getString("appcfg", "{}")); }
        catch (Throwable t) { return new JSONObject(); }
    }

    static AppCfg get(Context c, String pkg) {
        AppCfg r = new AppCfg();
        JSONObject o = all(c).optJSONObject(pkg);
        if (o != null) { r.phrase = o.optString("p", ""); r.sound = o.optString("s", ""); r.real = o.optBoolean("r", false); }
        return r;
    }

    boolean empty() { return phrase.trim().isEmpty() && sound.isEmpty() && !real; }

    static void save(Context c, String pkg, AppCfg v) {
        try {
            JSONObject a = all(c);
            if (v.empty()) a.remove(pkg);
            else a.put(pkg, new JSONObject().put("p", v.phrase.trim()).put("s", v.sound).put("r", v.real));
            Prefs.sp(c).edit().putString("appcfg", a.toString()).apply();
        } catch (Throwable ignored) { }
    }

    String expand(String app, String title, String text) {
        return phrase.replace("{appli}", app).replace("{titre}", title).replace("{texte}", text).trim();
    }

    /** Joue le son (sortie media = lunettes Bluetooth), puis lance after. */
    static void play(Context c, String uri, final Speaker sp, final Runnable after) {
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] done = {false};
        final boolean[] cancelled = {false};
        final boolean[] started = {false};
        final MediaPlayer[] holder = {null};
        final Runnable once = new Runnable() {
            @Override public void run() {
                if (done[0]) return;
                done[0] = true;
                if (sp != null) sp.release();
                if (!cancelled[0] && after != null) after.run();
            }
        };
        if (uri == null || uri.isEmpty()) { once.run(); return; }
        try {
            final MediaPlayer mp = new MediaPlayer();
            holder[0] = mp;
            if (sp != null) sp.hold(new Runnable() {
                @Override public void run() {
                    cancelled[0] = true;
                    try { mp.stop(); } catch (Throwable ignored) {}
                    try { mp.release(); } catch (Throwable ignored) {}
                    once.run();
                }
            });
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            mp.setDataSource(c, Uri.parse(uri));
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) { m.release(); once.run(); }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer m, int w, int e) { m.release(); once.run(); return true; }
            });
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer m) { started[0] = true; m.start(); }
            });
            mp.prepareAsync();
            h.postDelayed(new Runnable() {
                @Override public void run() { if (!started[0]) once.run(); } // securite si le son ne demarre pas
            }, 6000);
        } catch (Throwable t) {
            once.run();
        }
    }
}
