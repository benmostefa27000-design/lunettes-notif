package com.mustapha.lunettesnotif;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Filtres a la MacroDroid, une regle par ligne:
 *   mot                -> n'importe quelle appli, si le titre/texte contient "mot"
 *   Appli > mot        -> seulement cette appli (nom ou paquet contient "Appli")
 *   Appli >            -> toute l'appli
 */
final class Rules {
    private Rules() {}

    private static String[] split(String line) {
        int i = line.indexOf('>');
        if (i < 0) return new String[]{"", line.trim()};
        return new String[]{line.substring(0, i).trim(), line.substring(i + 1).trim()};
    }

    private static boolean appMatches(String appPart, String app, String pkg) {
        if (appPart.isEmpty()) return true;
        String a = appPart.toLowerCase(Locale.ROOT);
        return app.toLowerCase(Locale.ROOT).contains(a) || pkg.toLowerCase(Locale.ROOT).contains(a);
    }

    private static boolean lineMatches(String line, String app, String pkg, String title, String text) {
        String t = line.trim();
        if (t.isEmpty() || t.startsWith("#")) return false;
        String[] p = split(t);
        if (!appMatches(p[0], app, pkg)) return false;
        if (p[1].isEmpty()) return !p[0].isEmpty(); // "Appli >" = toute l'appli
        String hay = (title + " " + text).toLowerCase(Locale.ROOT);
        return hay.contains(p[1].toLowerCase(Locale.ROOT));
    }

    /** true = la notif est bloquee par une regle "Ignorer", ou ne passe pas les regles "Lire seulement". */
    static boolean blocked(Context c, String app, String pkg, String title, String text) {
        for (String line : Prefs.rulesIgnore(c).split("\n")) {
            if (lineMatches(line, app, pkg, title, text)) return true;
        }
        boolean restricted = false;
        boolean ok = false;
        for (String line : Prefs.rulesOnly(c).split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#") || t.indexOf('>') < 0) continue;
            String[] p = split(t);
            if (p[0].isEmpty() || !appMatches(p[0], app, pkg)) continue;
            restricted = true;
            if (p[1].isEmpty() || (title + " " + text).toLowerCase(Locale.ROOT).contains(p[1].toLowerCase(Locale.ROOT))) {
                ok = true;
            }
        }
        return restricted && !ok;
    }

    // ---------- historique des notifs lues ----------

    static void log(Context c, String app, String title, String text) {
        String entry = app + "\t" + title + "\t" + text;
        List<String> l = history(c);
        l.add(0, entry);
        while (l.size() > 30) l.remove(l.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(s);
        }
        Prefs.sp(c).edit().putString("history", sb.toString()).apply();
    }

    static List<String> history(Context c) {
        List<String> out = new ArrayList<>();
        String h = Prefs.sp(c).getString("history", "");
        if (h.isEmpty()) return out;
        for (String s : h.split("\n")) if (!s.isEmpty()) out.add(s);
        return out;
    }

    static void appendIgnore(Context c, String line) {
        String cur = Prefs.rulesIgnore(c).trim();
        Prefs.sp(c).edit().putString("rulesIgnore", cur.isEmpty() ? line : cur + "\n" + line).apply();
    }
}
