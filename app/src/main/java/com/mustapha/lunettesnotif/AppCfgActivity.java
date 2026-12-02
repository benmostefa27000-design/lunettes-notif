package com.mustapha.lunettesnotif;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Phrase et son personnalises pour chaque appli. */
public class AppCfgActivity extends Activity {
    private final List<String> pkgs = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private String editPkg;
    private AppCfg editCfg;
    private TextView soundLabel;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Phrase / son par appli");
        load();
        ListView list = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<String>());
        list.setAdapter(adapter);
        setContentView(list);
        refresh();
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                edit(pos);
            }
        });
    }

    private void refresh() {
        adapter.clear();
        for (int i = 0; i < pkgs.size(); i++) {
            AppCfg c = AppCfg.get(this, pkgs.get(i));
            adapter.add((c.empty() ? "" : "✅ ") + labels.get(i));
        }
        adapter.notifyDataSetChanged();
    }

    private void edit(int pos) {
        editPkg = pkgs.get(pos);
        editCfg = AppCfg.get(this, editPkg);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 20, 40, 0);
        TextView hint = new TextView(this);
        hint.setText("Phrase dite à la place de la lecture normale. Tu peux utiliser {titre} (expéditeur), "
                + "{texte} (message) et {appli}. Exemple : « Amina t'écrit : {texte} ».\n"
                + "Vide + un son = le son seul, sans parole. Tout vide = lecture normale.");
        box.addView(hint);
        final EditText phrase = new EditText(this);
        phrase.setHint("Phrase perso");
        phrase.setText(editCfg.phrase);
        box.addView(phrase);
        final android.widget.CheckBox real = new android.widget.CheckBox(this);
        real.setText("Lire aussi la vraie notification (après la phrase / le son)");
        real.setChecked(editCfg.real);
        box.addView(real);
        soundLabel = new TextView(this);
        box.addView(soundLabel);
        showSound();
        Button pick = new Button(this);
        pick.setText("Choisir un son");
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                editCfg.phrase = phrase.getText().toString();
                editCfg.real = real.isChecked();
                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Son pour cette appli");
                if (!editCfg.sound.isEmpty())
                    i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(editCfg.sound));
                startActivityForResult(i, 21);
            }
        });
        box.addView(pick);
        Button test = new Button(this);
        test.setText("Tester le son");
        test.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { AppCfg.play(AppCfgActivity.this, editCfg.sound, null, null); }
        });
        box.addView(test);
        Button rm = new Button(this);
        rm.setText("Retirer le son");
        rm.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { editCfg.sound = ""; showSound(); }
        });
        box.addView(rm);
        new AlertDialog.Builder(this).setTitle(labels.get(pos)).setView(box)
                .setPositiveButton("Enregistrer", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        editCfg.phrase = phrase.getText().toString();
                        editCfg.real = real.isChecked();
                        AppCfg.save(AppCfgActivity.this, editPkg, editCfg);
                        refresh();
                    }
                })
                .setNeutralButton("Tout effacer", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        AppCfg.save(AppCfgActivity.this, editPkg, new AppCfg());
                        refresh();
                    }
                })
                .setNegativeButton("Annuler", null).show();
    }

    private void showSound() {
        if (soundLabel != null) soundLabel.setText("Son : " + (editCfg.sound.isEmpty() ? "aucun" : "choisi ✔"));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 21 && res == RESULT_OK && data != null && editCfg != null) {
            Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            editCfg.sound = u == null ? "" : u.toString();
            // le dialogue s'est ferme: on l'enregistre direct et on rouvre
            AppCfg.save(this, editPkg, editCfg);
            refresh();
            edit(pkgs.indexOf(editPkg));
        }
    }

    private void load() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        final List<String[]> rows = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            rows.add(new String[]{ri.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(rows, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) { return a[0].compareToIgnoreCase(b[0]); }
        });
        for (String[] r : rows) { labels.add(r[0]); pkgs.add(r[1]); }
    }
}
