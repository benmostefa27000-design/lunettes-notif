package com.mustapha.lunettesnotif;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Phrases humaines et motivantes pour le rappel avant chaque priere (le delai se regle dans Mawaqit). */
final class Prayer {
    private Prayer() {}

    static final String MARK = "@mawaqit";
    static final String REM = "[rappel]";
    private static final Random RND = new Random();

    private static final String[][] PHRASES = {
        // 0 Fajr
        {"Fajr {t}. Debout champion, ce moment de calme est un cadeau pour bien démarrer ta journée.",
         "Fajr {t}. Lève-toi doucement, Allah t'attend, et ta journée sera plus belle.",
         "Fajr {t}. Le monde dort encore, toi tu commences la journée avec la meilleure des lumières."},
        // 1 Dhuhr
        {"Dhuhr {t}. Fais une vraie pause, souffle un coup et recentre-toi, le travail peut attendre.",
         "Dhuhr {t}. Profite de ce moment pour te ressourcer, tu avanceras mieux après.",
         "Dhuhr {t}. Quelques minutes pour toi et pour Allah, c'est le meilleur des carburants."},
        // 2 Asr
        {"Asr {t}. Tiens bon, la journée n'est pas finie ! Une petite prière et tu repars avec de l'énergie.",
         "Asr {t}. Ne la laisse pas filer, prends cinq minutes pour toi et pour Allah.",
         "Asr {t}. Tu as déjà fait beaucoup aujourd'hui, pose-toi un instant, tu le mérites."},
        // 3 Maghrib
        {"Maghrib {t}. Le soleil se couche, remercie pour cette journée et prépare-toi à prier.",
         "Maghrib {t}. Belle journée accomplie, viens te poser et prier en paix.",
         "Maghrib {t}. C'est l'heure de souffler, le plus dur est derrière toi."},
        // 4 Isha
        {"Isha {t}. Dernière prière du jour, termine-la en douceur, tu l'as bien mérité.",
         "Isha {t}. Pose tout, remercie Allah pour cette journée et ferme-la en paix.",
         "Isha {t}. Une dernière pause pour clôturer la journée, ensuite tu pourras te reposer l'esprit tranquille."},
    };
    private static final String[] GENERIC = {
        "Prière {t}. Prépare-toi, c'est un bon moment pour faire une pause et te recentrer.",
        "La prière arrive {t}. Respire, tu as le temps de te préparer sereinement."
    };

    private static String norm(String s) {
        String n = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT);
    }

    /** 0..4 (Fajr..Isha) ou -1 si on ne reconnait pas la priere. */
    static int which(String hay) {
        String s = norm(hay);
        if (s.contains("fajr") || s.contains("fadjr") || s.contains("sobh") || s.contains("subh")
                || s.contains("sob7") || s.contains("صبح") || s.contains("فجر")) return 0;
        if (s.contains("dhuhr") || s.contains("dohr") || s.contains("zuhr") || s.contains("duhr")
                || s.contains("dhor") || s.contains("zohr") || s.contains("ظهر")) return 1;
        if (s.contains("asr") || s.contains("assr") || s.contains("عصر")) return 2;
        if (s.contains("maghrib") || s.contains("maghreb") || s.contains("magrib") || s.contains("مغرب")) return 3;
        if (s.contains("isha") || s.contains("ichaa") || s.contains("icha") || s.contains("عشاء")) return 4;
        return -1;
    }

    private static final java.util.Map<Integer, Long> LAST = new java.util.HashMap<>();

    static boolean isMawaqit(String pkg, String app) {
        String s = ((pkg == null ? "" : pkg) + " " + (app == null ? "" : app)).toLowerCase(Locale.ROOT);
        return s.contains("mawaqit") || s.contains("mawaquit");
    }

    /**
     * Rappel avant la priere ou notification de l'heure ? Sans dependre du texte exact:
     * 1) un delai en minutes dans le texte = rappel; 2) une heure dans le texte (12:45) encore a venir = rappel,
     * deja arrivee = heure de la priere; 3) sinon: premiere notification de cette priere = rappel, la suivante = heure.
     */
    static synchronized boolean isReminder(String title, String text) {
        String hay = (title == null ? "" : title) + " " + (text == null ? "" : text);
        String n = norm(hay);
        long now = System.currentTimeMillis();
        int p = which(hay);
        Long prev = LAST.get(p);
        LAST.put(p, now);
        if (Pattern.compile("\\d{1,3}\\s*(min|mn|minute)").matcher(n).find()) return true;
        Matcher tm = Pattern.compile("(\\d{1,2})\\s*[:h]\\s*(\\d{2})").matcher(n);
        if (tm.find()) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            int cur = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
            int target = Integer.parseInt(tm.group(1)) * 60 + Integer.parseInt(tm.group(2));
            int diff = target - cur;
            if (diff < -720) diff += 1440;
            if (diff > 2) return true;
            if (diff >= -30) return false;
        }
        return prev == null || now - prev > 25 * 60000L;
    }

    static String name(String title, String text) {
        int p = which((title == null ? "" : title) + " " + (text == null ? "" : text));
        return p < 0 ? "du moment" : new String[]{"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"}[p];
    }

    static String when(String title, String text) {
        Matcher m = Pattern.compile("(\\d{1,3})\\s*(min|mn|minute)").matcher(norm((title == null ? "" : title) + " " + (text == null ? "" : text)));
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            return "dans " + n + (n > 1 ? " minutes" : " minute");
        }
        return "bientôt";
    }

    static String reminder(String title, String text) {
        String hay = (title == null ? "" : title) + " " + (text == null ? "" : text);
        String t = "bientôt";
        Matcher m = Pattern.compile("(\\d{1,3})\\s*(min|mn|minute)").matcher(norm(hay));
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            t = "dans " + n + (n > 1 ? " minutes" : " minute");
        }
        int p = which(hay);
        String[] pool = p >= 0 ? PHRASES[p] : GENERIC;
        return pool[RND.nextInt(pool.length)].replace("{t}", t);
    }
}
