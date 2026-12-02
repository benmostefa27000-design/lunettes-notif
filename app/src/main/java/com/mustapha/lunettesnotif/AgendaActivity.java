package com.mustapha.lunettesnotif;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.view.Gravity;
import android.widget.TextView;

import java.util.Calendar;

/** Dit l'heure et les prochains rendez-vous dans les lunettes. "Ok Google, ouvre Heure Agenda". */
public class AgendaActivity extends Activity {
    private Speaker speaker;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView tv = new TextView(this);
        tv.setText("Heure et agenda…");
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(20);
        setContentView(tv);
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 11);
            return;
        }
        go();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) go();
        else finish();
    }

    private static String hm(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
        return m == 0 ? h + " heures" : h + " heures " + (m < 10 ? "0" : "") + m;
    }

    private static String dans(long ms) {
        long min = Math.max(0, ms / 60000);
        if (min < 1) return "maintenant";
        if (min < 60) return "dans " + min + " minutes";
        long h = min / 60, m = min % 60;
        return "dans " + h + " heure" + (h > 1 ? "s" : "") + (m > 0 ? " " + m : "");
    }

    private void go() {
        long now = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder("Il est " + hm(now) + ". ");
        Calendar end = Calendar.getInstance();
        end.set(Calendar.HOUR_OF_DAY, 23);
        end.set(Calendar.MINUTE, 59);
        int n = 0;
        try {
            android.net.Uri.Builder bu = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(bu, now);
            ContentUris.appendId(bu, end.getTimeInMillis());
            Cursor cur = getContentResolver().query(bu.build(),
                    new String[]{CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.STATUS},
                    null, null, CalendarContract.Instances.BEGIN + " ASC");
            if (cur != null) {
                try {
                    while (cur.moveToNext() && n < 3) {
                        String t = cur.getString(0);
                        long begin = cur.getLong(1);
                        if (cur.getInt(2) == 1 || cur.getInt(3) == CalendarContract.Events.STATUS_CANCELED) continue;
                        if (begin < now - 5 * 60000L) continue;
                        if (t == null || t.trim().isEmpty()) t = "un rendez-vous";
                        if (n == 0) sb.append("Prochain rendez-vous : ");
                        else sb.append("Puis ");
                        sb.append(t.trim()).append(" à ").append(hm(begin));
                        if (n == 0) sb.append(", ").append(dans(begin - now));
                        sb.append(". ");
                        n++;
                    }
                } finally { cur.close(); }
            }
        } catch (Throwable t) {
            sb.append("Je n'arrive pas à lire l'agenda. ");
        }
        if (n == 0) sb.append("Plus rien au programme aujourd'hui.");
        speaker = new Speaker(this);
        speaker.speakThen(sb.toString(), new Runnable() {
            @Override public void run() { finish(); }
        }, 20);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (speaker != null) speaker.shutdown();
    }
}
