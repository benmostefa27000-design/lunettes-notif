package com.mustapha.lunettesnotif;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Reglage ultra simple de Mawaqit: que faire au rappel, que faire a l'heure de la priere. */
public class MawaqitActivity extends Activity {
    static final String REMINDER_WORDS = Prayer.REM;
    private static final int ADHAN = 0, READ = 1, NOTHING = 2, MOTIV = 3;

    private String pkg;
    private String adhan = "";
    private RadioGroup gReminder, gTime;
    private TextView soundInfo;
    private Speaker demoSpeaker;

    @Override
    protected void onDestroy() {
        if (demoSpeaker != null) demoSpeaker.shutdown();
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Mawaqit");
        pkg = findPkg();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = new Ui.CardRoot(this);
        root.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 28));
        sv.addView(root);
        setContentView(sv);

        TextView title = new TextView(this);
        title.setTag("free");
        title.setText("🕌  Mawaqit");
        title.setTextColor(Ui.TEXT);
        title.setTextSize(26);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, Ui.dp(this, 12));
        root.addView(title);

        if (pkg == null) {
            root.addView(hdr("Mawaqit introuvable"));
            root.addView(note("L'appli Mawaqit n'est pas détectée sur ce téléphone. Installe-la puis reviens ici."));
            Ui.skin(root);
            return;
        }

        List<AppCfg> rules = AppCfg.rules(this, pkg);
        int curRem = MOTIV, curTime = ADHAN;
        for (AppCfg r : rules) {
            boolean isRem = !r.match.trim().isEmpty();
            int v = r.ignore ? NOTHING : (r.phrase.trim().equals(Prayer.MARK) ? MOTIV : (!r.sound.isEmpty() ? ADHAN : READ));
            if (!r.sound.isEmpty()) adhan = r.sound;
            if (isRem) curRem = v; else curTime = v;
        }

        root.addView(hdr("🔔  Rappel avant la prière"));
        root.addView(note("La notification « Dhuhr dans 10 minutes ». Le délai (5, 10 min…) se règle dans Mawaqit."));
        gReminder = group(root, curRem, true);

        root.addView(hdr("🕌  À l'heure de la prière"));
        root.addView(note("La notification qui arrive au moment de l'adhan."));
        gTime = group(root, curTime, false);

        root.addView(hdr("🎵  Son de l'adhan"));
        soundInfo = note("");
        root.addView(soundInfo);
        showSound();
        Button pick = new Button(this);
        pick.setText("Choisir le son");
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Son de l'adhan");
                if (!adhan.isEmpty()) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(adhan));
                startActivityForResult(i, 31);
            }
        });
        root.addView(pick);
        Button test = new Button(this);
        test.setText("Écouter");
        test.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { AppCfg.play(MawaqitActivity.this, adhan, null, null); }
        });
        root.addView(test);

        Button demo = new Button(this);
        demo.setText("Écouter un rappel (phrase IA + voix Gemini)");
        demo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (demoSpeaker == null) demoSpeaker = new Speaker(MawaqitActivity.this, true);
                Toast.makeText(MawaqitActivity.this, "Génération par l'IA…", Toast.LENGTH_SHORT).show();
                final String[] ps = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};
                final String p = ps[new java.util.Random().nextInt(5)];
                new Thread(new Runnable() {
                    @Override public void run() {
                        String sentence = Prefs.ai(MawaqitActivity.this) && Ai.available(MawaqitActivity.this)
                                ? Ai.prayerSentence(MawaqitActivity.this, p, "dans 10 minutes") : null;
                        final boolean aiOk = sentence != null;
                        if (sentence == null) sentence = Prayer.reminder(p, "dans 10 minutes");
                        byte[] wav = Prefs.sp(MawaqitActivity.this).getBoolean("geminiVoice", true)
                                ? Ai.geminiVoice(MawaqitActivity.this, sentence) : null;
                        final byte[] w = wav;
                        final String s = sentence;
                        final String err = Ai.lastTtsError;
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(MawaqitActivity.this, "Phrase IA : " + (aiOk ? "✅" : "❌ (phrase de secours)")
                                        + "\nVoix IA : " + (w != null ? (err.isEmpty() ? "✅" : "✅ (voix de secours)") : "❌ " + err), Toast.LENGTH_LONG).show();
                                if (w != null) demoSpeaker.speakWav(w); else demoSpeaker.speak(s);
                            }
                        });
                    }
                }).start();
            }
        });
        root.addView(demo);

        Button gtest = new Button(this);
        gtest.setText("Tester la voix Google seule (rapide)");
        gtest.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (demoSpeaker == null) demoSpeaker = new Speaker(MawaqitActivity.this, true);
                Toast.makeText(MawaqitActivity.this, "Génération…", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String p = new String[]{"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"}[new java.util.Random().nextInt(5)];
                        String sentence = Prefs.ai(MawaqitActivity.this) && Ai.available(MawaqitActivity.this)
                                ? Ai.prayerSentence(MawaqitActivity.this, p, "dans 10 minutes") : null;
                        if (sentence == null) sentence = Prayer.reminder(p, "dans 10 minutes");
                        long t0 = System.currentTimeMillis();
                        final byte[] g = Ai.googleVoice(sentence);
                        final long ms = System.currentTimeMillis() - t0;
                        final String s = sentence;
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(MawaqitActivity.this, g != null ? "Voix Google ✅ en " + (ms / 1000.0) + " s" : "Voix Google ❌", Toast.LENGTH_LONG).show();
                                if (g != null) demoSpeaker.speakWav(g); else demoSpeaker.speak(s);
                            }
                        });
                    }
                }).start();
            }
        });
        root.addView(gtest);

        final android.widget.Switch gfirst = new android.widget.Switch(this);
        gfirst.setText("Voix Google en priorité (sinon Gemini d'abord)");
        gfirst.setChecked(Prefs.sp(this).getBoolean("googleFirst", false));
        gfirst.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                Prefs.sp(MawaqitActivity.this).edit().putBoolean("googleFirst", on).apply();
            }
        });
        root.addView(gfirst);

        final TextView spLabel = new TextView(this);
        final int cur = Prefs.sp(this).getInt("googleSpeed", 130);
        spLabel.setText("Vitesse de la voix Google : " + cur + " %");
        spLabel.setTextColor(0xFFB8C0E0);
        root.addView(spLabel);
        android.widget.SeekBar spBar = new android.widget.SeekBar(this);
        spBar.setMax(80); // 100 % .. 180 %
        spBar.setProgress(cur - 100);
        spBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar b, int p, boolean u) {
                spLabel.setText("Vitesse de la voix Google : " + (100 + p) + " %");
                Prefs.sp(MawaqitActivity.this).edit().putInt("googleSpeed", 100 + p).apply();
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar b) { }
            @Override public void onStopTrackingTouch(android.widget.SeekBar b) { }
        });
        root.addView(spBar);

        Button save = new Button(this);
        save.setText("1. Enregistrer");
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 6), 0, 0);
        save.setTag("free");
        root.addView(save, lp);
        Ui.skin(root);
    }

    private TextView hdr(String t) {
        TextView h = new TextView(this);
        h.setTag("hdr");
        h.setText(t);
        h.setTextColor(Ui.TEXT);
        h.setTextSize(17);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return h;
    }

    private TextView note(String t) {
        TextView n = new TextView(this);
        n.setText(t);
        n.setTextColor(Ui.MUTED);
        n.setTextSize(13);
        n.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        return n;
    }

    private RadioGroup group(LinearLayout root, int sel, boolean withMotiv) {
        RadioGroup g = new RadioGroup(this);
        String[] names = {"🔊 Jouer l'adhan (le son)", "🗣️ Lire la notification", "🔇 Ne rien dire",
                "💬 Phrase motivante (différente pour chaque prière)"};
        for (int i = 0; i < (withMotiv ? names.length : 3); i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(100 + i);
            rb.setText(names[i]);
            rb.setTextSize(15);
            rb.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            g.addView(rb);
        }
        g.check(100 + sel);
        root.addView(g);
        return g;
    }

    private void showSound() {
        soundInfo.setText(adhan.isEmpty() ? "Aucun son choisi : choisis-en un pour pouvoir jouer l'adhan."
                : "Son choisi ✔");
    }

    private void save() {
        int rem = gReminder.getCheckedRadioButtonId() - 100;
        int tm = gTime.getCheckedRadioButtonId() - 100;
        if ((rem == ADHAN || tm == ADHAN) && adhan.isEmpty()) {
            Toast.makeText(this, "Choisis d'abord un son pour l'adhan", Toast.LENGTH_LONG).show();
            return;
        }
        List<AppCfg> list = new ArrayList<>();
        AppCfg r = make(rem);
        r.match = REMINDER_WORDS;
        list.add(r);
        list.add(make(tm)); // regle par defaut (sans mot-cle)
        AppCfg.saveRules(this, pkg, list);
        Toast.makeText(this, "Enregistré ✅", Toast.LENGTH_SHORT).show();
        finish();
    }

    private AppCfg make(int v) {
        AppCfg c = new AppCfg();
        if (v == MOTIV) c.phrase = Prayer.MARK;
        else if (v == ADHAN) c.sound = adhan;
        else if (v == READ) c.real = true;
        else c.ignore = true;
        return c;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 31 && res == RESULT_OK && data != null) {
            Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            adhan = u == null ? "" : u.toString();
            showSound();
        }
    }

    private String findPkg() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String p = ri.activityInfo.packageName;
            String s = (p + " " + ri.loadLabel(pm)).toLowerCase();
            if (s.contains("mawaqit") || s.contains("mawaquit") || s.contains("mawaki")) return p;
        }
        return null;
    }
}
