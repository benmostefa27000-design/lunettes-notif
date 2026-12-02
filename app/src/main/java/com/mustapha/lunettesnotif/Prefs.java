package com.mustapha.lunettesnotif;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

final class Prefs {
    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("lunettes", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) { return sp(c).getBoolean("enabled", true); }
    static boolean onlyGlasses(Context c) { return sp(c).getBoolean("onlyGlasses", true); }
    static String keywords(Context c) { return sp(c).getString("keywords", "meta,ray-ban"); }
    /** 0 = appli + titre + texte, 1 = appli + titre, 2 = nom de l'appli seulement */
    static int mode(Context c) { return sp(c).getInt("mode", 0); }
    static boolean quiet(Context c) { return sp(c).getBoolean("quiet", false); }
    static int quietStart(Context c) { return sp(c).getInt("quietStart", 22 * 60); }
    static int quietEnd(Context c) { return sp(c).getInt("quietEnd", 7 * 60); }
    /** Vitesse de lecture en pourcent (60 a 180). */
    static int speed(Context c) { return sp(c).getInt("speed", 100); }
    static boolean onlyScreenOff(Context c) { return sp(c).getBoolean("onlyScreenOff", false); }
    /** Nom de la voix TTS choisie ("" = meilleure voix auto). */
    static String voice(Context c) { return sp(c).getString("voice", ""); }
    static boolean group(Context c) { return sp(c).getBoolean("group", true); }
    static boolean tapStop(Context c) { return sp(c).getBoolean("tapStop", true); }
    static String rulesIgnore(Context c) { return sp(c).getString("rulesIgnore", ""); }
    static String rulesOnly(Context c) { return sp(c).getString("rulesOnly", ""); }
    static boolean agendaRemind(Context c) { return sp(c).getBoolean("agendaRemind", true); }
    static boolean priority(Context c) { return sp(c).getBoolean("priority", true); }
    static boolean ai(Context c) { return sp(c).getBoolean("ai", true); }
    static int aiMin(Context c) { return sp(c).getInt("aiMin", 0); }
    static String groqKey(Context c) { return sp(c).getString("groqKey", "").trim(); }
    static String geminiKey(Context c) { return sp(c).getString("geminiKey", "").trim(); }
    static String groqModel(Context c) {
        String m = sp(c).getString("groqModel", "").trim();
        return m.isEmpty() ? "llama-3.1-8b-instant" : m;
    }
    static String geminiModel(Context c) {
        String m = sp(c).getString("geminiModel", "").trim();
        return m.isEmpty() ? "gemini-flash-lite-latest" : m;
    }
    static int maxChars(Context c) { return sp(c).getInt("maxChars", 220); }

    static Set<String> excluded(Context c) {
        Set<String> def = new HashSet<>(Arrays.asList("android", "com.android.systemui"));
        return new HashSet<>(sp(c).getStringSet("excluded", def));
    }

    static void saveExcluded(Context c, Set<String> s) {
        sp(c).edit().putStringSet("excluded", new HashSet<>(s)).apply();
    }
}
