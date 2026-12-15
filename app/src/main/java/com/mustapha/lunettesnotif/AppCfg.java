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

    String match = "", phrase = "", sound = "";
    boolean real = false, ignore = false;

    static JSONObject all(Context c) {
        try { return new JSONObject(Prefs.sp(c).getString("appcfg", "{}")); }
        catch (Throwable t) { return new JSONObject(); }
    }

    private static AppCfg fromJson(JSONObject o) {
        AppCfg r = new AppCfg();
        r.match = o.optString("m", ""); r.phrase = o.optString("p", ""); r.sound = o.optString("s", "");
        r.real = o.optBoolean("r", false); r.ignore = o.optBoolean("i", false);
        if (r.match.equals("min,mn,dans,avant,before,minute")) r.match = Prayer.REM; // ancien reglage Mawaqit
        return r;
    }

    /** Toutes les regles d'une appli (ancien format: un seul objet = regle par defaut). */
    static java.util.List<AppCfg> rules(Context c, String pkg) {
        java.util.List<AppCfg> out = new java.util.ArrayList<>();
        JSONObject root = all(c);
        org.json.JSONArray arr = root.optJSONArray(pkg);
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(fromJson(o));
            }
        } else {
            JSONObject o = root.optJSONObject(pkg);
            if (o != null) out.add(fromJson(o));
        }
        return out;
    }

    static void saveRules(Context c, String pkg, java.util.List<AppCfg> list) {
        try {
            JSONObject a = all(c);
            if (list.isEmpty()) a.remove(pkg);
            else {
                org.json.JSONArray arr = new org.json.JSONArray();
                for (AppCfg v : list) {
                    arr.put(new JSONObject().put("m", v.match.trim()).put("p", v.phrase.trim())
                            .put("s", v.sound).put("r", v.real).put("i", v.ignore));
                }
                a.put(pkg, arr);
            }
            Prefs.sp(c).edit().putString("appcfg", a.toString()).apply();
        } catch (Throwable ignored) { }
    }

    boolean matches(String title, String text) {
        String m = match.trim();
        if (m.isEmpty()) return true;
        if (m.equals(Prayer.REM)) return text.contains(Prayer.REM);
        String hay = (title + " " + text).toLowerCase();
        for (String k : m.toLowerCase().split(",")) {
            k = k.trim();
            if (!k.isEmpty() && hay.contains(k)) return true;
        }
        return false;
    }

    /** Premiere regle a mot-cle qui correspond, sinon la regle par defaut (sans mot-cle), sinon null. */
    static AppCfg find(Context c, String pkg, String title, String text) {
        AppCfg def = null;
        for (AppCfg r : rules(c, pkg)) {
            if (r.match.trim().isEmpty()) { if (def == null) def = r; }
            else if (r.matches(title, text)) return r;
        }
        return def;
    }

    boolean empty() { return phrase.trim().isEmpty() && sound.isEmpty() && !real; }

    String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append(match.trim().isEmpty() ? "Toutes les notifs" : "Contient « " + match.trim() + " »").append(" → ");
        if (ignore) return sb.append("ne rien lire").toString();
        boolean any = false;
        if (!sound.isEmpty()) { sb.append("son"); any = true; }
        if (!phrase.trim().isEmpty()) { sb.append(any ? " + " : "").append("phrase"); any = true; }
        if (real) { sb.append(any ? " + " : "").append("notif lue"); any = true; }
        if (!any) sb.append("lecture normale");
        return sb.toString();
    }

    String expand(String app, String title, String text) {
        if (phrase.trim().equals(Prayer.MARK)) return Prayer.reminder(title, text);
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
                    .setUsage(Speaker.precise(c) ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_MEDIA)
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
