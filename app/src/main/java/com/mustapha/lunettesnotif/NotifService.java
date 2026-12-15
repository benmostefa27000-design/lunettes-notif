package com.mustapha.lunettesnotif;

import android.app.Notification;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.PowerManager;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public class NotifService extends NotificationListenerService {
    private static final String TAG = "LunettesNotif";

    private static final long QUIET_MS = 1200;  // on attend 1,2 s sans nouvelle notif avant de lire (regroupe les rafales)
    private static final long MAX_MS = 3000;    // ...mais jamais plus de 3 s au total

    /** Rappel de priere: phrase ecrite par l'IA + voix Gemini, avec repli sur les phrases et la voix du telephone. */
    private void speakPrayer(final Context c, final String title, final String text) {
        final String fallback = Prayer.reminder(title, text);
        if (!Prefs.ai(c) || !Ai.available(c)) { speaker.speak(fallback); return; }
        final String when = Prayer.when(title, text);
        final String name = Prayer.name(title, text);
        try {
            prayerPool.execute(new Runnable() {
                @Override public void run() {
                    String sentence = Ai.prayerSentence(c, name, when);
                    if (sentence == null) sentence = fallback;
                    if (Prefs.sp(c).getBoolean("geminiVoice", true)) {
                        byte[] wav = Ai.geminiVoice(c, sentence);
                        if (wav != null) { speaker.speakWav(wav); return; }
                    }
                    speaker.speak(sentence);
                }
            });
        } catch (Throwable t) {
            speaker.speak(fallback);
        }
    }

    private static final int OTHER = 0, MSG = 1, MAIL = 2;

    private static final class Item {
        final String app, title, text, say;
        final int kind;
        Item(String app, String title, String text, String say, int kind) {
            this.app = app; this.title = title; this.text = text; this.say = say; this.kind = kind;
        }
    }

    private Speaker speaker;
    private final Map<String, Long> recent = new HashMap<>();
    private final Map<String, String> seen = new HashMap<>();        // cle de notif -> contenu deja lu
    private final Map<String, Long> recentTitles = new HashMap<>();  // appli|titre -> derniere lecture
    private final ExecutorService aiPool = Executors.newSingleThreadExecutor();
    private final ExecutorService prayerPool = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Item> buffer = new ArrayList<>();
    private long firstAt = 0;
    private final Runnable flushRunnable = new Runnable() {
        @Override public void run() { flush(); }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        speaker = new Speaker(this, true);
        speaker.setOnStopped(new Runnable() {
            @Override public void run() {
                synchronized (buffer) { buffer.clear(); }
                handler.removeCallbacks(flushRunnable);
            }
        });
    }

    private static final long LEAD_MS = 10 * 60000L;
    private final java.util.Set<String> reminded = new java.util.HashSet<>();
    private final Runnable agendaTick = new Runnable() {
        @Override public void run() {
            try { agendaCheck(); } catch (Throwable t) { Log.e(TAG, "agenda", t); }
            handler.postDelayed(this, 60000);
        }
    };

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        // Android a coupé la connexion aux notifications (économie de batterie...): on la redemande tout de suite
        try {
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                requestRebind(new android.content.ComponentName(this, NotifService.class));
            }
        } catch (Throwable ignored) { }
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        handler.removeCallbacks(agendaTick);
        handler.postDelayed(agendaTick, 15000);
        if (volumeGuard == null) volumeGuard = new VolumeGuard(this);
        volumeGuard.start();
    }

    private VolumeGuard volumeGuard;

    /** Rappel automatique: un rendez-vous commence dans ~10 minutes. */
    private void agendaCheck() {
        Context c = this;
        if (!Prefs.enabled(c) || !Prefs.agendaRemind(c) || inQuietHours(c)) return;
        if (checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return;
        long now = System.currentTimeMillis();
        android.net.Uri.Builder bu = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
        android.content.ContentUris.appendId(bu, now);
        android.content.ContentUris.appendId(bu, now + LEAD_MS);
        android.database.Cursor cur = getContentResolver().query(bu.build(),
                new String[]{android.provider.CalendarContract.Instances.TITLE,
                        android.provider.CalendarContract.Instances.BEGIN,
                        android.provider.CalendarContract.Instances.ALL_DAY,
                        android.provider.CalendarContract.Instances.STATUS},
                null, null, android.provider.CalendarContract.Instances.BEGIN + " ASC");
        if (cur == null) return;
        String say = null;
        try {
            while (cur.moveToNext()) {
                String t = cur.getString(0);
                long begin = cur.getLong(1);
                if (cur.getInt(2) == 1 || cur.getInt(3) == android.provider.CalendarContract.Events.STATUS_CANCELED) continue;
                if (begin <= now) continue;
                String key = begin + "|" + t;
                if (reminded.contains(key)) continue;
                if (reminded.size() > 100) reminded.clear();
                reminded.add(key);
                long min = Math.max(1, (begin - now + 30000) / 60000);
                say = "Rappel : " + (t == null || t.trim().isEmpty() ? "un rendez-vous" : t.trim())
                        + " dans " + min + " minutes.";
                break;
            }
        } finally { cur.close(); }
        if (say == null) return;
        if (Prefs.onlyGlasses(c) && !Util.glassesActive(c)) { Journal.add(c, "Agenda", "", "lunettes non connectées"); return; }
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        int mode = am.getMode();
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
                || mode == AudioManager.MODE_RINGTONE) return;
        speaker.speak(say);
    }

    @Override
    public void onDestroy() {
        if (volumeGuard != null) volumeGuard.stop();
        handler.removeCallbacks(agendaTick);
        handler.removeCallbacks(flushRunnable);
        aiPool.shutdownNow();
        prayerPool.shutdownNow();
        if (speaker != null) speaker.shutdown();
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            handle(sbn);
        } catch (Throwable t) {
            Log.e(TAG, "erreur", t);
        }
    }

    private void handle(StatusBarNotification sbn) {
        Context c = this;
        if (sbn == null || !Prefs.enabled(c)) return;

        String pkg = sbn.getPackageName();
        if (pkg == null || pkg.equals(getPackageName())) return;

        Notification n = sbn.getNotification();
        if (n == null) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) { Journal.add(c, appLabel(pkg), "", "résumé de groupe (les messages détaillés sont lus à part)"); return; }
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        if ((n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) return;

        String cat = n.category;
        if (Notification.CATEGORY_PROGRESS.equals(cat)
                || Notification.CATEGORY_TRANSPORT.equals(cat)
                || Notification.CATEGORY_SERVICE.equals(cat)
                || Notification.CATEGORY_SYSTEM.equals(cat)
                || Notification.CATEGORY_STATUS.equals(cat)) return;

        if (Prefs.excluded(c).contains(pkg)) { Journal.add(c, appLabel(pkg), "", "appli exclue dans « Choisir les applis lues »"); return; }
        if (inQuietHours(c)) { Journal.add(c, appLabel(pkg), "", "heures calmes"); return; }

        if (Prefs.onlyScreenOff(c)) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && pm.isInteractive()) { Journal.add(c, appLabel(pkg), "", "écran allumé (réglage « seulement écran éteint »)"); return; }
        }

        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        int mode = am.getMode();
        if (mode == AudioManager.MODE_IN_CALL
                || mode == AudioManager.MODE_IN_COMMUNICATION
                || mode == AudioManager.MODE_RINGTONE) { Journal.add(c, appLabel(pkg), "", "appel en cours"); return; }

        if (Prefs.onlyGlasses(c) && !Util.glassesActive(c)) return;

        Bundle e = n.extras;
        if (e == null) return;
        String title = str(e.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(e.getCharSequence(Notification.EXTRA_BIG_TEXT));
        if (text.isEmpty()) text = str(e.getCharSequence(Notification.EXTRA_TEXT));

        // Conversations (WhatsApp, Messenger, SMS...): on lit le dernier message
        try {
            Parcelable[] msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
                Bundle last = (Bundle) msgs[msgs.length - 1];
                String m = str(last.getCharSequence("text"));
                if (!m.isEmpty()) text = m;
            }
        } catch (Throwable ignored) {
        }

        String app = appLabel(pkg);
        String ct = clean(title);
        String cx = clean(text);
        int kind = kindOf(pkg, n.category, e);

        // 1. Filtres de l'utilisateur
        if (Rules.blocked(c, app, pkg, ct, cx)) { Journal.add(c, app, ct, "bloquée par un de tes filtres"); return; }

        // 2. Mises a jour d'une meme notif (agenda, minuteurs...): lues une seule fois.
        //    Seules les conversations (WhatsApp, SMS...) sont relues quand un nouveau message arrive.
        String sig = ct + "|" + cx;
        final boolean custom = !AppCfg.rules(c, pkg).isEmpty();
        synchronized (seen) {
            String prev = seen.get(sbn.getKey());
            if (prev != null && ((kind != MSG && kind != MAIL && !custom) || prev.equals(sig))) { Journal.add(c, app, ct, "déjà lue (même notification mise à jour)"); return; }
            if (seen.size() > 300) seen.clear();
            seen.put(sbn.getKey(), sig);
        }
        // 3. Meme appli + meme titre deja lu il y a moins de 30 min (hors conversations)
        if (kind != MSG && kind != MAIL && !custom) {
            long now = System.currentTimeMillis();
            String tk = pkg + "|" + ct;
            synchronized (recentTitles) {
                Long last = recentTitles.get(tk);
                if (last != null && now - last < 30 * 60 * 1000L) { Journal.add(c, app, ct, "même titre déjà lu il y a moins de 30 min"); return; }
                if (recentTitles.size() > 300) recentTitles.clear();
                recentTitles.put(tk, now);
            }
        }

        String say = compose(c, app, clean(title), clean(text));
        if (say.isEmpty()) { Journal.add(c, app, ct, "notification vide (pas de titre ni de texte)"); return; }

        int max = Prefs.maxChars(c);
        if (say.length() > max) say = say.substring(0, max);

        if (isDuplicate(pkg + "|" + title + "|" + text)) { Journal.add(c, app, ct, "doublon (même texte il y a moins de 20 s)"); return; }

        Rules.log(c, app, ct, cx);
        Item it = new Item(app, ct, cx, say, kind);
        String matchText = cx;
        final boolean isMwq = Prayer.isMawaqit(pkg, app);
        boolean rem = false;
        if (isMwq) { rem = Prayer.isReminder(ct, cx); if (custom && rem) matchText = cx + " " + Prayer.REM; }
        final AppCfg cfg = AppCfg.find(c, pkg, ct, matchText);
        if (isMwq) Journal.add(c, app, ct + " | " + cx, "ℹ️ Mawaqit lue : " + (rem ? "RAPPEL" : "HEURE") + ", réglages Mawaqit " + (custom ? "présents" : "ABSENTS") + ", règle : " + (cfg == null ? "aucune" : cfg.empty() ? "vide" : cfg.phrase.trim().equals(Prayer.MARK) ? "phrase IA" : cfg.sound != null && !cfg.sound.isEmpty() ? "son/adhan" : "texte réel"));
        if (cfg != null && cfg.ignore) { Journal.add(c, app, ct, "règle « ne rien lire » de cette appli"); return; }
        if (cfg != null && !cfg.empty() && cfg.phrase.trim().equals(Prayer.MARK)) {
            speakPrayer(c, ct, cx);
            return;
        }
        if (cfg != null && !cfg.empty()) {
            String ph = cfg.expand(app, ct, cx);
            if (cfg.real) ph = (ph.isEmpty() ? "" : ph + ". ") + say;
            final String phrase = ph;
            AppCfg.play(c, cfg.sound, speaker, new Runnable() {
                @Override public void run() {
                    if (!phrase.isEmpty()) speaker.speak(phrase);
                }
            });
            return;
        }
        if (!Prefs.group(c)) {
            speaker.speak(say);
            return;
        }
        Journal.add(c, app, ct, "✅ reçue → lecture");
        if (kind != MSG && kind != MAIL && Prefs.priority(c) && Prefs.ai(c) && Ai.available(c)) {
            prioritize(it);
            return;
        }
        enqueue(it);
    }


    /** Priorite intelligente: l'IA trie. Urgent = lu tout de suite, pub = ignore, le reste = regroupe. */
    private void prioritize(final Item it) {
        final boolean[] decided = {false};
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (decided[0]) return;
                decided[0] = true;
                enqueue(it); // l'IA est trop lente: on lit quand même
            }
        }, 3000);
        try {
            aiPool.execute(new Runnable() {
                @Override public void run() {
                    String cls = null;
                    try { cls = Ai.classify(NotifService.this, it.app, it.title, it.text); } catch (Throwable t) { }
                    final String k = cls == null ? "NORMAL" : cls;
                    handler.post(new Runnable() {
                        @Override public void run() {
                            if (decided[0]) return;
                            decided[0] = true;
                            if (k.equals("PUB") && !it.app.toLowerCase().contains("mail")) { Journal.add(NotifService.this, it.app, it.title, "classée pub par la priorité intelligente"); return; }
                            if (k.equals("URGENT")) {
                                speakOne(it, true);
                                return;
                            }
                            enqueue(it);
                        }
                    });
                }
            });
        } catch (Throwable t) {
            enqueue(it);
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) return;
        synchronized (seen) { seen.remove(sbn.getKey()); }
    }

    private static int kindOf(String pkg, String cat, Bundle e) {
        String p = pkg.toLowerCase();
        if (Notification.CATEGORY_EMAIL.equals(cat) || p.contains("mail") || p.contains("outlook")) return MAIL;
        if (Notification.CATEGORY_MESSAGE.equals(cat) || e.containsKey(Notification.EXTRA_MESSAGES)
                || p.contains("whatsapp") || p.contains("telegram") || p.contains("messag")
                || p.contains("sms") || p.contains("mms") || p.contains("signal")) return MSG;
        return OTHER;
    }

    private void enqueue(Item it) {
        long now = System.currentTimeMillis();
        synchronized (buffer) {
            if (buffer.isEmpty()) firstAt = now;
            buffer.add(it);
            handler.removeCallbacks(flushRunnable);
            long wait = Math.min(QUIET_MS, Math.max(0, firstAt + MAX_MS - now));
            handler.postDelayed(flushRunnable, wait);
        }
    }

    private void flush() {
        List<Item> items;
        synchronized (buffer) {
            items = new ArrayList<>(buffer);
            buffer.clear();
        }
        if (items.isEmpty()) return;
        if (items.size() == 1) speakOne(items.get(0));
        else speakMany(items);
    }

    /** Plusieurs notifs d'un coup: un resume IA si possible, sinon le regroupement simple. */
    private void speakMany(final List<Item> items) {
        final Context c = this;
        if (!Prefs.ai(c) || !Ai.available(c)) {
            speaker.speak(summarize(items));
            return;
        }
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size() && i < 15; i++) {
            Item it = items.get(i);
            String body = it.text.isEmpty() ? it.title : it.text;
            if (body.length() > 200) body = body.substring(0, 200);
            sb.append("- ").append(it.app);
            if (!it.title.isEmpty() && !it.text.isEmpty()) sb.append(" / ").append(it.title);
            sb.append(" : ").append(body).append("\n");
        }
        try {
            aiPool.execute(new Runnable() {
                @Override public void run() {
                    String r = Ai.summarizeMany(c, items.size(), sb.toString(), new StringBuilder());
                    speaker.speak(r != null ? r : summarize(items));
                }
            });
        } catch (Throwable t) {
            speaker.speak(summarize(items));
        }
    }

    /** Une seule notif: si le message est long et qu'une cle IA est reglee, on lit un resume. */
    private void speakOne(final Item it) { speakOne(it, false); }

    private void speakOne(final Item it, final boolean urgent) {
        final Context c = this;
        final String pre = urgent ? "Urgent. " : "";
        if (!Prefs.ai(c) || !Ai.available(c) || (it.text.length() < Prefs.aiMin(c) && !it.text.isEmpty())) {
            speaker.speak(pre + it.say);
            return;
        }
        try {
            aiPool.execute(new Runnable() {
                @Override public void run() {
                    String r = Ai.summarize(c, it.app, it.title.isEmpty() ? it.app : it.title,
                            it.text.isEmpty() ? it.title : it.text, new StringBuilder());
                    if (r == null) {
                        speaker.speak(pre + it.say); // pas de resume dispo: lecture normale
                        return;
                    }
                    String who = it.kind == MAIL
                            ? "Mail de " + (it.title.isEmpty() ? it.app : it.title)
                            : (it.title.isEmpty() ? it.app : it.title + " sur " + it.app);
                    speaker.speak(pre + who + ", " + r);
                }
            });
        } catch (Throwable t) {
            speaker.speak(pre + it.say);
        }
    }

    /** Resume court sans IA: regroupe par personne / appli. */
    private String summarize(List<Item> items) {
        Map<String, List<Item>> groups = new LinkedHashMap<>();
        for (Item it : items) {
            String key = it.kind + "|" + it.app + "|" + (it.kind == MSG ? it.title : "");
            List<Item> l = groups.get(key);
            if (l == null) { l = new ArrayList<>(); groups.put(key, l); }
            l.add(it);
        }
        List<String> parts = new ArrayList<>();
        for (List<Item> g : groups.values()) {
            Item f = g.get(0);
            int n = g.size();
            if (f.kind == MSG) {
                String who = f.title.isEmpty() ? f.app : f.title + " sur " + f.app;
                if (n == 1) parts.add(who + (f.text.isEmpty() ? "" : ", " + cut(f.text, 70)));
                else parts.add(n + " messages de " + who);
            } else if (f.kind == MAIL) {
                if (n == 1) {
                    parts.add("un mail de " + (f.title.isEmpty() ? f.app : f.title)
                            + (f.text.isEmpty() ? "" : " : " + cut(f.text, 60)));
                } else {
                    List<String> names = new ArrayList<>();
                    for (Item x : g) {
                        String nm = x.title.isEmpty() ? x.app : cut(x.title, 25);
                        if (!names.contains(nm)) names.add(nm);
                    }
                    parts.add(n + " mails, de " + joinNames(names));
                }
            } else {
                String first = f.title.isEmpty() ? f.text : f.title;
                if (n == 1) parts.add(f.app + (first.isEmpty() ? "" : ", " + cut(first, 50)));
                else parts.add(n + " notifications " + f.app);
            }
        }
        if (parts.size() > 5) {
            int rest = parts.size() - 4;
            parts = new ArrayList<>(parts.subList(0, 4));
            parts.add("et " + rest + " autres");
        }
        StringBuilder sb = new StringBuilder(items.size() + " nouvelles notifications. ");
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(". ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    private static String joinNames(List<String> names) {
        if (names.size() > 3) names = new ArrayList<>(names.subList(0, 3));
        if (names.size() == 1) return names.get(0);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) sb.append(i == names.size() - 1 ? " et " : ", ");
            sb.append(names.get(i));
        }
        return sb.toString();
    }

    private static String cut(String s, int max) {
        if (s.length() <= max) return s;
        int sp = s.lastIndexOf(' ', max);
        return s.substring(0, sp > max / 2 ? sp : max);
    }

    /** Phrase naturelle: "Marie sur WhatsApp, salut ca va". */
    private String compose(Context c, String app, String title, String text) {
        int mode = Prefs.mode(c);
        if (mode == 2) return "Notification " + app;
        boolean hasTitle = !title.isEmpty() && !title.equalsIgnoreCase(app);
        StringBuilder sb = new StringBuilder();
        if (hasTitle) sb.append(title).append(" sur ").append(app);
        else sb.append(app);
        if (mode == 0 && !text.isEmpty()) sb.append(", ").append(text);
        return sb.toString();
    }

    private boolean isDuplicate(String key) {
        long now = System.currentTimeMillis();
        synchronized (recent) {
            Iterator<Map.Entry<String, Long>> it = recent.entrySet().iterator();
            while (it.hasNext()) {
                if (now - it.next().getValue() > 20000) it.remove();
            }
            if (recent.containsKey(key)) return true;
            recent.put(key, now);
            return false;
        }
    }

    private boolean inQuietHours(Context c) {
        if (!Prefs.quiet(c)) return false;
        Calendar cal = Calendar.getInstance();
        int now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int s = Prefs.quietStart(c);
        int e = Prefs.quietEnd(c);
        if (s == e) return false;
        if (s < e) return now >= s && now < e;
        return now >= s || now < e; // plage qui passe minuit
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Throwable t) {
            return pkg;
        }
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    private static String clean(String s) {
        if (s == null) return "";
        try {
            s = s.replaceAll("https?://\\S+", " lien ");
            s = s.replaceAll("[\\p{So}\\p{Cs}\\uFE0F\\u200D]", "");
        } catch (Throwable ignored) {
        }
        return s.replaceAll("\\s+", " ").trim();
    }
}
