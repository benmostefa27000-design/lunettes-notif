package com.mustapha.lunettesnotif;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/** Journal des notifications ignorees, avec la raison (pour comprendre pourquoi on n'entend rien). */
final class Journal {
    private Journal() {}

    static synchronized void add(Context c, String app, String title, String why) {
        try {
            String line = (app + "\t" + title + "\t" + why).replace("\n", " ");
            List<String> all = list(c);
            if (!all.isEmpty() && all.get(0).equals(line)) return;
            all.add(0, new java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE).format(new java.util.Date())
                    + "\t" + line);
            while (all.size() > 80) all.remove(all.size() - 1);
            Prefs.sp(c).edit().putString("drops", android.text.TextUtils.join("\n", all)).apply();
        } catch (Throwable ignored) { }
    }

    /** Lignes: heure \t appli \t titre \t raison */
    static List<String> list(Context c) {
        List<String> out = new ArrayList<>();
        String s = Prefs.sp(c).getString("drops", "");
        if (s.isEmpty()) return out;
        for (String l : s.split("\n")) if (!l.isEmpty()) out.add(l);
        return out;
    }
}
