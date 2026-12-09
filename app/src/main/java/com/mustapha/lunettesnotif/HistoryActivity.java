package com.mustapha.lunettesnotif;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Dernieres notifications lues: un tap permet de les bloquer. */
public class HistoryActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().getBooleanExtra("drops", false)) {
            setTitle("Notifs ignorées (et pourquoi)");
            List<String> rows2 = new ArrayList<>();
            for (String s : Journal.list(this)) {
                String[] p = s.split("\t", -1);
                if (p.length < 4) continue;
                rows2.add(p[0] + "  " + p[1] + (p[2].isEmpty() ? "" : " — " + p[2]) + "\n→ " + p[3]);
            }
            if (rows2.isEmpty()) rows2.add("Rien d'ignoré pour l'instant.");
            ListView l2 = new ListView(this);
            l2.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, rows2));
            setContentView(l2);
            return;
        }
        setTitle("Dernières notifs lues (tape pour bloquer)");
        final List<String[]> rows = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (String s : Rules.history(this)) {
            String[] p = s.split("\t", -1);
            if (p.length < 3) continue;
            rows.add(p);
            labels.add(p[0] + " — " + p[1] + (p[2].isEmpty() ? "" : " : " + p[2]));
        }
        if (labels.isEmpty()) labels.add("Rien de lu pour l'instant.");
        ListView list = new ListView(this);
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels));
        setContentView(list);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= rows.size()) return;
                final String[] r = rows.get(pos);
                final String shortTitle = r[1].length() > 40 ? r[1].substring(0, 40) : r[1];
                new AlertDialog.Builder(HistoryActivity.this)
                        .setTitle(r[0] + " — " + r[1])
                        .setItems(new String[]{
                                "Ignorer toute l'appli « " + r[0] + " »",
                                "Ignorer ce titre dans cette appli",
                                "Ignorer ce titre (toutes applis)"},
                                new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        String line = which == 0 ? r[0] + " >"
                                                : which == 1 ? r[0] + " > " + shortTitle : shortTitle;
                                        Rules.appendIgnore(HistoryActivity.this, line);
                                        Toast.makeText(HistoryActivity.this, "Règle ajoutée : " + line,
                                                Toast.LENGTH_LONG).show();
                                    }
                                })
                        .setNegativeButton("Annuler", null)
                        .show();
            }
        });
    }
}
