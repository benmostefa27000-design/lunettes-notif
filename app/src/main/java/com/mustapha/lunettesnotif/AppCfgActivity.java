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
    private String editPkg, editLabel;
    private int editIdx;
    private java.util.List<AppCfg> editRules;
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
            int n = AppCfg.rules(this, pkgs.get(i)).size();
            adapter.add((n == 0 ? "" : "✅ ") + labels.get(i) + (n > 1 ? "  (" + n + " règles)" : ""));
        }
        adapter.notifyDataSetChanged();
    }

    /** Liste des regles de l'appli + ajout. */
    private void edit(int pos) {
        editPkg = pkgs.get(pos);
        editLabel = labels.get(pos);
        showRules();
    }

    private void showRules() {
        editRules = AppCfg.rules(this, editPkg);
        final String[] items = new String[editRules.size() + 1];
        for (int i = 0; i < editRules.size(); i++) items[i] = editRules.get(i).summary();
        items[editRules.size()] = "➕ Ajouter une règle";
        new AlertDialog.Builder(this).setTitle(editLabel).setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                editIdx = which < editRules.size() ? which : -1;
                editCfg = editIdx >= 0 ? editRules.get(editIdx) : new AppCfg();
                showRule();
            }
        }).setNegativeButton("Fermer", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { refresh(); }
        }).setOnCancelListener(new DialogInterface.OnCancelListener() {
            @Override public void onCancel(DialogInterface d) { refresh(); }
        }).show();
    }

    private void showRule() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 20, 40, 0);
        TextView hint = new TextView(this);
        hint.setText("Mot-clé : la règle s'applique si la notif contient un de ces mots (séparés par une virgule). "
                + "Vide = toutes les notifs de l'appli (règle par défaut).\n"
                + "Phrase : tu peux utiliser {titre}, {texte}, {appli}.");
        box.addView(hint);
        final EditText match = new EditText(this);
        match.setHint("Mot-clé (ex: dans, minutes)");
        match.setText(editCfg.match);
        box.addView(match);
        Button seen = new Button(this);
        seen.setText("Voir les dernières notifs de cette appli");
        seen.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final List<String> rows = new ArrayList<>();
                for (String h : Rules.history(AppCfgActivity.this)) {
                    String[] p = h.split("\t", -1);
                    if (p.length >= 3 && p[0].equals(editLabel)) rows.add((p[1] + " — " + p[2]).trim());
                }
                if (rows.isEmpty()) rows.add("(aucune lue pour l'instant)");
                new AlertDialog.Builder(AppCfgActivity.this).setTitle("Touche pour copier comme mot-clé")
                        .setItems(rows.toArray(new String[0]), new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                if (!rows.get(w).startsWith("(")) match.setText(rows.get(w));
                            }
                        }).setPositiveButton("OK", null).show();
            }
        });
        box.addView(seen);
        final EditText phrase = new EditText(this);
        phrase.setHint("Phrase perso");
        phrase.setText(editCfg.phrase);
        box.addView(phrase);
        final android.widget.CheckBox real = new android.widget.CheckBox(this);
        real.setText("Lire aussi la vraie notification (après la phrase / le son)");
        real.setChecked(editCfg.real);
        box.addView(real);
        final android.widget.CheckBox ign = new android.widget.CheckBox(this);
        ign.setText("Ne rien lire pour ces notifs");
        ign.setChecked(editCfg.ignore);
        box.addView(ign);
        soundLabel = new TextView(this);
        box.addView(soundLabel);
        showSound();
        Button pick = new Button(this);
        pick.setText("Choisir un son");
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                editCfg.match = match.getText().toString();
                editCfg.phrase = phrase.getText().toString();
                editCfg.real = real.isChecked();
                editCfg.ignore = ign.isChecked();
                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Son pour cette règle");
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
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle(editLabel).setView(sv)
                .setPositiveButton("Enregistrer", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        editCfg.match = match.getText().toString();
                        editCfg.phrase = phrase.getText().toString();
                        editCfg.real = real.isChecked();
                        editCfg.ignore = ign.isChecked();
                        if (editIdx >= 0) editRules.set(editIdx, editCfg); else editRules.add(editCfg);
                        AppCfg.saveRules(AppCfgActivity.this, editPkg, editRules);
                        showRules();
                    }
                })
                .setNeutralButton("Supprimer la règle", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (editIdx >= 0) editRules.remove(editIdx);
                        AppCfg.saveRules(AppCfgActivity.this, editPkg, editRules);
                        showRules();
                    }
                })
                .setNegativeButton("Annuler", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { showRules(); }
                }).show();
    }

    private void showSound() {
        if (soundLabel != null) soundLabel.setText("Son : " + (editCfg.sound.isEmpty() ? "aucun" : "choisi ✔"));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 21 && editCfg != null) {
            if (res == RESULT_OK && data != null) {
                Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                editCfg.sound = u == null ? "" : u.toString();
            }
            showRule(); // non enregistre tant qu'on n'a pas touche Enregistrer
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
