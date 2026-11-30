package com.mustapha.lunettesnotif;

import android.app.Notification;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.PowerManager;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public class NotifService extends NotificationListenerService {
    private static final String TAG = "LunettesNotif";

    private Speaker speaker;
    private final Map<String, Long> recent = new HashMap<>();

    @Override
    public void onCreate() {
        super.onCreate();
        speaker = new Speaker(this);
    }

    @Override
    public void onDestroy() {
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
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        if ((n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) return;

        String cat = n.category;
        if (Notification.CATEGORY_PROGRESS.equals(cat)
                || Notification.CATEGORY_TRANSPORT.equals(cat)
                || Notification.CATEGORY_SERVICE.equals(cat)
                || Notification.CATEGORY_SYSTEM.equals(cat)
                || Notification.CATEGORY_STATUS.equals(cat)) return;

        if (Prefs.excluded(c).contains(pkg)) return;
        if (inQuietHours(c)) return;

        if (Prefs.onlyScreenOff(c)) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && pm.isInteractive()) return;
        }

        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        int mode = am.getMode();
        if (mode == AudioManager.MODE_IN_CALL
                || mode == AudioManager.MODE_IN_COMMUNICATION
                || mode == AudioManager.MODE_RINGTONE) return; // pas pendant un appel

        if (Prefs.onlyGlasses(c) && Util.glassesName(c) == null) return;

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
        String say = compose(c, app, clean(title), clean(text));
        if (say.isEmpty()) return;

        int max = Prefs.maxChars(c);
        if (say.length() > max) say = say.substring(0, max);

        if (isDuplicate(pkg + "|" + title + "|" + text)) return;

        speaker.speak(say);
    }

    private String compose(Context c, String app, String title, String text) {
        int mode = Prefs.mode(c);
        StringBuilder sb = new StringBuilder();
        add(sb, app);
        if (mode == 2) {
            return sb.length() == 0 ? "Notification" : "Notification " + sb;
        }
        if (!title.equalsIgnoreCase(app)) add(sb, title);
        if (mode == 0) add(sb, text);
        return sb.toString();
    }

    private static void add(StringBuilder sb, String part) {
        if (part == null || part.isEmpty()) return;
        if (sb.length() > 0) sb.append(". ");
        sb.append(part);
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
