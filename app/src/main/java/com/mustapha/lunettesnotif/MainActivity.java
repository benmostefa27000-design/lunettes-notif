package com.mustapha.lunettesnotif;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;

public class MainActivity extends Activity {
    private TextView statusAccess;
    private TextView statusGlasses;
    private TextView statusTap;
    private TextView heroStatus;
    private TextView speedLabel;
    private Button quietStartBtn;
    private Button quietEndBtn;
    private Speaker testSpeaker;

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private TextView label(String t, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(t);
        if (bold) {
            tv.setTag("hdr");
            tv.setTextSize(18);
            tv.setTextColor(Ui.TEXT);
            tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        } else {
            tv.setTextSize(13);
            tv.setTextColor(Ui.MUTED);
            tv.setPadding(0, dp(6), 0, dp(4));
        }
        return tv;
    }

    private Button button(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setOnClickListener(l);
        return b;
    }

    private Switch toggle(String t, boolean checked, final String key) {
        Switch s = new Switch(this);
        s.setText(t);
        s.setChecked(checked);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                Prefs.sp(MainActivity.this).edit().putBoolean(key, on).apply();
                refresh();
            }
        });
        return s;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Prefs.agendaRemind(this) && checkSelfPermission(android.Manifest.permission.READ_CALENDAR)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, 12);
        }
        setTitle("Lunettes Notif");

        if (getActionBar() != null) getActionBar().hide();
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        LinearLayout root = new Ui.CardRoot(this);
        root.setPadding(dp(14), dp(10), dp(14), dp(28));
        sv.addView(root);
        setContentView(sv);

        final Context c = this;
        SharedPreferences sp = Prefs.sp(this);

        // --- Bandeau ---
        LinearLayout hero = new LinearLayout(this);
        hero.setTag("free");
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(Ui.grad(this, 0xFF5B3DF5, 0xFF00A3D9, 26));
        hero.setPadding(dp(20), dp(24), dp(20), dp(16));
        TextView ht = new TextView(this);
        ht.setText("Lunettes Notif");
        ht.setTextColor(0xFFFFFFFF);
        ht.setTextSize(30);
        ht.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        hero.addView(ht);
        TextView hs = new TextView(this);
        hs.setText("Tes notifications, directement dans tes oreilles.");
        hs.setTextColor(0xCCFFFFFF);
        hs.setTextSize(14);
        hs.setPadding(0, dp(2), 0, dp(10));
        hero.addView(hs);
        heroStatus = new TextView(this);
        heroStatus.setTextColor(0xFFFFFFFF);
        heroStatus.setTextSize(13);
        heroStatus.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        heroStatus.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hp.setMargins(0, 0, 0, dp(14));
        hero.addView(heroStatus, hp);
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMargins(dp(3), 0, dp(3), 0);
        tiles.addView(Ui.tile(this, "🔊", "Tester", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (testSpeaker == null) testSpeaker = new Speaker(MainActivity.this, true);
                testSpeaker.speak("Test. Les notifications de ton téléphone seront lues dans tes lunettes.");
            }
        }), tp);
        tiles.addView(Ui.tile(this, "📞", "Appeler", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, CallActivity.class)); }
        }), tp);
        tiles.addView(Ui.tile(this, "🗓️", "Agenda", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, AgendaActivity.class)); }
        }), tp);
        tiles.addView(Ui.tile(this, "🎵", "Sons", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, AppCfgActivity.class)); }
        }), tp);
        hero.addView(tiles);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hl.setMargins(0, 0, 0, dp(14));
        root.addView(hero, hl);

        // --- Etat ---
        root.addView(label("État", true));
        statusAccess = label("", false);
        statusGlasses = label("", false);
        statusTap = label("", false);
        statusAccess.setTextColor(Ui.TEXT); statusGlasses.setTextColor(Ui.TEXT); statusTap.setTextColor(Ui.TEXT);
        statusAccess.setTextSize(14); statusGlasses.setTextSize(14); statusTap.setTextSize(14);
        root.addView(statusAccess);
        root.addView(statusGlasses);
        root.addView(button("1. Autoriser l'accès aux notifications", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            }
        }));
        root.addView(button("2. Ne pas mettre l'appli en veille (batterie)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Throwable t) {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }
        }));
        root.addView(statusTap);
        root.addView(button("Autoriser « toucher l'écran = arrêter »", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Throwable t) {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            }
        }));
        root.addView(button("Tester l'arrêt (phrase longue)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (testSpeaker == null) testSpeaker = new Speaker(MainActivity.this, true);
                testSpeaker.speak("Test. Appuie maintenant sur un bouton de volume du téléphone pour arrêter cette phrase. "
                        + "Je continue de parler pour te laisser le temps. Un, deux, trois, quatre, cinq, six, sept, huit, neuf, dix. "
                        + "Si tu m'entends encore, l'arrêt n'a pas fonctionné.");
            }
        }));
        root.addView(button("Tester dans les lunettes", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (testSpeaker == null) testSpeaker = new Speaker(MainActivity.this, true);
                testSpeaker.speak("Test. Les notifications de ton téléphone seront lues dans tes lunettes.");
            }
        }));

        
        // --- Lecture ---
        root.addView(label("Lecture", true));
                        root.addView(toggle("Lecture des notifications activée", Prefs.enabled(c), "enabled"));
        root.addView(toggle("Seulement dans les lunettes (rien dans la voiture)", Prefs.onlyGlasses(c), "onlyGlasses"));
        root.addView(toggle("Seulement quand l'écran est éteint", Prefs.onlyScreenOff(c), "onlyScreenOff"));
        root.addView(toggle("Volume, power ou écran touché = arrêter la lecture", Prefs.tapStop(c), "tapStop"));
        root.addView(toggle("Résumer quand plusieurs notifications arrivent d'un coup", Prefs.group(c), "group"));

        root.addView(label("Ce qui est lu :", false));
        RadioGroup rg = new RadioGroup(this);
        String[] modes = {"Appli + titre + message", "Appli + titre (sans le message)", "Juste le nom de l'appli"};
        for (int i = 0; i < modes.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(modes[i]);
            rb.setId(1000 + i);
            rg.addView(rb);
        }
        rg.check(1000 + Prefs.mode(c));
        rg.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(RadioGroup g, int id) {
                Prefs.sp(MainActivity.this).edit().putInt("mode", id - 1000).apply();
            }
        });
        root.addView(rg);

        speedLabel = label("", false);
        root.addView(speedLabel);
        SeekBar sb = new SeekBar(this);
        sb.setMax(120); // 60% .. 180%
        sb.setProgress(Prefs.speed(c) - 60);
        speedLabel.setText("Vitesse de lecture : " + Prefs.speed(c) + " %");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                int v = p + 60;
                speedLabel.setText("Vitesse de lecture : " + v + " %");
                if (user) Prefs.sp(MainActivity.this).edit().putInt("speed", v).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(sb);

        root.addView(label("Volume minimum (anti-oubli)", true));
        root.addView(toggle("Empêcher le volume de descendre trop bas (lunettes connectées)", Prefs.sp(c).getBoolean("minVolOn", true), "minVolOn"));
        final TextView mvLabel = label("", false);
        mvLabel.setText("Volume minimum : " + Prefs.sp(c).getInt("minVol", 35) + " %");
        root.addView(mvLabel);
        SeekBar mv = new SeekBar(this);
        mv.setMax(80);
        mv.setProgress(Prefs.sp(c).getInt("minVol", 35));
        mv.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                mvLabel.setText("Volume minimum : " + p + " %");
                if (user) Prefs.sp(MainActivity.this).edit().putInt("minVol", p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(mv);

        root.addView(toggle("Mettre les médias en pause pendant la notification (recommandé)", Prefs.sp(c).getBoolean("pauseMedia", true), "pauseMedia"));
        root.addView(toggle("Baisse précise des médias (toutes applis, expérimental)", Prefs.sp(c).getBoolean("preciseDuck", false), "preciseDuck"));
        final TextView dkLabel = label("", false);
        dkLabel.setText("Médias pendant une notification : " + Prefs.sp(c).getInt("duckPct", 15) + " % de leur volume");
        root.addView(dkLabel);
        SeekBar dk = new SeekBar(this);
        dk.setMax(60);
        dk.setProgress(Prefs.sp(c).getInt("duckPct", 15));
        dk.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                dkLabel.setText("Médias pendant une notification : " + p + " % de leur volume");
                if (user) Prefs.sp(MainActivity.this).edit().putInt("duckPct", p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(dk);

        final TextView nvLabel = label("", false);
        nvLabel.setText("Volume des notifications (0 = ne pas toucher) : " + Prefs.sp(c).getInt("notifVol", 55) + " %");
        root.addView(nvLabel);
        SeekBar nvb = new SeekBar(this);
        nvb.setMax(100);
        nvb.setProgress(Prefs.sp(c).getInt("notifVol", 55));
        nvb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                nvLabel.setText("Volume des notifications (0 = ne pas toucher) : " + p + " %");
                if (user) Prefs.sp(MainActivity.this).edit().putInt("notifVol", p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(nvb);

        final TextView svLabel = label("", false);
        svLabel.setText("Renfort de la voix des notifs : +" + Prefs.sp(c).getInt("voiceGain", 8) + " dB");
        root.addView(svLabel);
        SeekBar spv = new SeekBar(this);
        spv.setMax(20);
        spv.setProgress(Prefs.sp(c).getInt("voiceGain", 8));
        spv.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                svLabel.setText("Renfort de la voix des notifs : +" + p + " dB");
                if (user) Prefs.sp(MainActivity.this).edit().putInt("voiceGain", p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(spv);

        // --- Voix ---
        root.addView(label("Voix", true));
        root.addView(label("Par défaut, la meilleure voix française installée est utilisée. Pour une voix plus naturelle, télécharge une voix Google « haute qualité » dans les réglages vocaux.", false));
        root.addView(button("Choisir la voix", new View.OnClickListener() {
            @Override public void onClick(View v) { chooseVoice(); }
        }));
        root.addView(button("Réglages voix du téléphone (installer d'autres voix)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
                } catch (Throwable t) {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            }
        }));

        // --- Applis ---
        root.addView(label("Applis", true));
        root.addView(button("🕌 Mawaqit : réglage simple", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, MawaqitActivity.class));
            }
        }));
        root.addView(button("Choisir les applis lues", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AppsActivity.class));
            }
        }));

        // --- Resume IA ---
        root.addView(label("Résumé par IA (gratuit)", true));
        root.addView(label("Les messages longs sont résumés en une phrase avant lecture. Le texte de la notification est envoyé à Groq ou Google selon la clé saisie. Sans clé, ou en cas d'échec, lecture normale.", false));
        root.addView(toggle("Résumer les messages longs avec l'IA", Prefs.ai(c), "ai"));
        root.addView(toggle("Rappel auto des rendez-vous (10 min avant)", Prefs.agendaRemind(c), "agendaRemind"));
        root.addView(toggle("Priorité intelligente (urgent lu tout de suite, pubs ignorées)", Prefs.priority(c), "priority"));
        root.addView(toggle("Voix Gemini (plus naturelle) pour les rappels de prière", Prefs.sp(c).getBoolean("geminiVoice", true), "geminiVoice"));
        root.addView(label("Clé API Groq (console.groq.com) :", false));
        root.addView(textBox("groqKey", Prefs.sp(c).getString("groqKey", ""), "gsk_...", true));
        root.addView(label("Clé API Gemini (aistudio.google.com) :", false));
        root.addView(textBox("geminiKey", Prefs.sp(c).getString("geminiKey", ""), "AIza...", true));
        root.addView(label("Autres IA gratuites (secours si Groq et Gemini sont pleins) :", false));
        root.addView(label("Clé Mistral (console.mistral.ai) :", false));
        root.addView(textBox("mistralKey", Prefs.sp(c).getString("mistralKey", ""), "clé Mistral", true));
        root.addView(label("Clé Cerebras (cloud.cerebras.ai) :", false));
        root.addView(textBox("cerebrasKey", Prefs.sp(c).getString("cerebrasKey", ""), "csk-...", true));
        root.addView(label("Clé OpenRouter (openrouter.ai/keys) :", false));
        root.addView(textBox("openrouterKey", Prefs.sp(c).getString("openrouterKey", ""), "sk-or-...", true));
        root.addView(label("Modèles (à changer seulement si le test échoue) :", false));
        root.addView(textBox("groqModel", Prefs.sp(c).getString("groqModel", ""), Prefs.groqModel(c), false));
        root.addView(textBox("geminiModel", Prefs.sp(c).getString("geminiModel", ""), Prefs.geminiModel(c), false));
        root.addView(button("Tester l'IA", new View.OnClickListener() {
            @Override public void onClick(View v) { testAi(); }
        }));

        // --- Filtres ---
        root.addView(label("Filtres (comme MacroDroid)", true));
        root.addView(label("Une règle par ligne.  « mot » = toutes applis.  « Appli > mot » = seulement cette appli.  « Appli > » = toute l'appli.", false));
        root.addView(label("Ne jamais lire si ça contient :", false));
        root.addView(ruleBox("rulesIgnore", Prefs.rulesIgnore(c), "Annulé\nCalendar > rappel"));
        root.addView(label("Pour une appli, lire seulement si ça contient (ex. Gmail > facture) :", false));
        root.addView(ruleBox("rulesOnly", Prefs.rulesOnly(c), "Gmail > urgent"));
        root.addView(button("Historique : bloquer une notif déjà lue", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, HistoryActivity.class));
            }
        }));

        root.addView(button("🔍 Journal : notifs reçues et ignorées", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, HistoryActivity.class);
                i.putExtra("drops", true);
                startActivity(i);
            }
        }));

        // --- Heures calmes ---
        root.addView(label("Heures calmes", true));
        root.addView(toggle("Ne rien lire pendant cette plage", Prefs.quiet(c), "quiet"));
        LinearLayout qrow = new LinearLayout(this);
        qrow.setOrientation(LinearLayout.HORIZONTAL);
        quietStartBtn = button("", new View.OnClickListener() {
            @Override public void onClick(View v) { pickTime("quietStart", Prefs.quietStart(c)); }
        });
        quietEndBtn = button("", new View.OnClickListener() {
            @Override public void onClick(View v) { pickTime("quietEnd", Prefs.quietEnd(c)); }
        });
        qrow.addView(quietStartBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        qrow.addView(quietEndBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(qrow);

        // --- Detection des lunettes ---
        root.addView(label("Détection des lunettes", true));
        root.addView(label("Mots-clés du nom Bluetooth (séparés par des virgules). Vide = n'importe quel casque Bluetooth.", false));
        EditText kw = new EditText(this);
        kw.setText(Prefs.keywords(c));
        kw.setSingleLine(true);
        kw.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void afterTextChanged(Editable e) {
                Prefs.sp(MainActivity.this).edit().putString("keywords", e.toString()).apply();
                refresh();
            }
        });
        root.addView(kw);
        root.addView(button("Voir les appareils audio Bluetooth connectés", new View.OnClickListener() {
            @Override public void onClick(View v) {
                List<String> names = Util.btOutputs(MainActivity.this);
                String msg = names.isEmpty()
                        ? "Aucun appareil audio Bluetooth connecté.\nVérifie que les lunettes sont bien connectées au téléphone."
                        : TextUtilsJoin(names);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Appareils audio Bluetooth")
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .show();
            }
        }));

        Ui.skin(root);
        refresh();

        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
        }
    }

    private EditText textBox(final String key, String value, String hint, boolean secret) {
        EditText et = new EditText(this);
        et.setText(value);
        et.setHint(hint);
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | (secret ? android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void afterTextChanged(Editable e) {
                Prefs.sp(MainActivity.this).edit().putString(key, e.toString().trim()).apply();
            }
        });
        return et;
    }

    private void testAi() {
        if (!Ai.available(this)) {
            new AlertDialog.Builder(this).setTitle("Test IA")
                    .setMessage("Colle d'abord une clé API (Groq ou Gemini).")
                    .setPositiveButton("OK", null).show();
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                final String chk = Ai.check(MainActivity.this);
                final StringBuilder err = new StringBuilder();
                final String r = Ai.summarize(MainActivity.this, "WhatsApp", "Marie",
                        "Salut Mustapha, je voulais te dire que la réunion de demain est déplacée à 15h "
                                + "au lieu de 10h, et peux-tu m'envoyer le plan modifié avant ce soir ? Merci !",
                        err);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        new AlertDialog.Builder(MainActivity.this).setTitle("Test IA")
                                .setMessage(chk + "\n" + (r != null ? "Résumé : " + r : "Aucun résumé obtenu."))
                                .setPositiveButton("OK", null).show();
                        if (r != null) {
                            if (testSpeaker == null) testSpeaker = new Speaker(MainActivity.this, true);
                            testSpeaker.speak("Marie sur WhatsApp, " + r);
                        }
                    }
                });
            }
        }).start();
    }

    private EditText ruleBox(final String key, String value, String hint) {
        EditText et = new EditText(this);
        et.setText(value);
        et.setHint(hint);
        et.setMinLines(3);
        et.setGravity(android.view.Gravity.TOP);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c2) {}
            @Override public void afterTextChanged(Editable e) {
                Prefs.sp(MainActivity.this).edit().putString(key, e.toString()).apply();
            }
        });
        return et;
    }

    private void chooseVoice() {
        if (testSpeaker == null) testSpeaker = new Speaker(this, true);
        final List<String[]> choices = testSpeaker.voiceChoices();
        if (choices.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Voix")
                    .setMessage("Le moteur vocal démarre ou aucune voix n'est installée. Réessaie dans quelques secondes.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        final String[] labels = new String[choices.size() + 1];
        labels[0] = "Automatique (meilleure voix)";
        for (int i = 0; i < choices.size(); i++) labels[i + 1] = choices.get(i)[0];
        new AlertDialog.Builder(this)
                .setTitle("Choisis une voix")
                .setItems(labels, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        String name = which == 0 ? "" : choices.get(which - 1)[1];
                        Prefs.sp(MainActivity.this).edit().putString("voice", name).apply();
                        testSpeaker.speak("Marie sur WhatsApp, salut, ça va ? Tu viens ce soir ?");
                    }
                })
                .show();
    }

    private static String TextUtilsJoin(List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (String n : names) {
            if (sb.length() > 0) sb.append("\n");
            sb.append("• ").append(n.isEmpty() ? "(sans nom)" : n);
        }
        return sb.toString();
    }

    private void pickTime(final String key, int current) {
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override public void onTimeSet(android.widget.TimePicker p, int h, int m) {
                Prefs.sp(MainActivity.this).edit().putInt(key, h * 60 + m).apply();
                refresh();
            }
        }, current / 60, current % 60, true).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        if (testSpeaker != null) testSpeaker.shutdown();
        super.onDestroy();
    }

    private void refresh() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean access = enabled != null && enabled.contains(getPackageName());
        statusAccess.setText(access
                ? "✅ Accès aux notifications : accordé"
                : "❌ Accès aux notifications : à autoriser (bouton 1)");

        String g = Util.glassesName(this);
        List<String> bt = Util.btOutputs(this);
        if (g != null) statusGlasses.setText("✅ Lunettes connectées : " + (g.isEmpty() ? "Bluetooth" : g));
        else if (!bt.isEmpty()) statusGlasses.setText("⚠️ Bluetooth audio connecté, mais le nom ne correspond pas aux mots-clés");
        else statusGlasses.setText("⚠️ Lunettes non détectées (aucun audio Bluetooth connecté)");

        String lk = Prefs.sp(this).getString("lastKey", "");
        String ov = Settings.canDrawOverlays(this) ? "" : "  (toucher l'écran : autorisation manquante)";
        statusTap.setText(lk.isEmpty()
                ? "👆 Arrêt : aucun appui reçu pour l'instant" + ov
                : "👆 Dernier appui reçu : " + lk + ov);
        boolean ok = access && g != null;
        heroStatus.setText(ok ? "●  Actif · lunettes connectées"
                : (!access ? "●  Accès aux notifications à autoriser" : "●  Lunettes non détectées"));
        heroStatus.setBackground(Ui.rect(this, ok ? 0x6639D98A : 0x66FFB84D, 20, 0));
        quietStartBtn.setText("De " + Util.fmtTime(Prefs.quietStart(this)));
        quietEndBtn.setText("À " + Util.fmtTime(Prefs.quietEnd(this)));
    }
}
