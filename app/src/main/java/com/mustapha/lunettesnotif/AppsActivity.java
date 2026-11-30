package com.mustapha.lunettesnotif;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Liste des applis: coche = ses notifications sont lues dans les lunettes. */
public class AppsActivity extends Activity {
    private final List<String> pkgs = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private ListView list;
    private Set<String> excluded;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Applis lues dans les lunettes");
        excluded = Prefs.excluded(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        Button all = new Button(this);
        all.setText("Tout cocher");
        Button none = new Button(this);
        none.setText("Tout décocher");
        bar.addView(all, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(none, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        list = new ListView(this);
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        loadApps();

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_list_item_multiple_choice, labels);
        list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        list.setAdapter(adapter);
        refreshChecks();

        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                String pkg = pkgs.get(pos);
                if (list.isItemChecked(pos)) excluded.remove(pkg); else excluded.add(pkg);
                Prefs.saveExcluded(AppsActivity.this, excluded);
            }
        });
        all.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                excluded.removeAll(new HashSet<>(pkgs));
                Prefs.saveExcluded(AppsActivity.this, excluded);
                refreshChecks();
            }
        });
        none.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                excluded.addAll(pkgs);
                Prefs.saveExcluded(AppsActivity.this, excluded);
                refreshChecks();
            }
        });
    }

    private void refreshChecks() {
        for (int i = 0; i < pkgs.size(); i++) {
            list.setItemChecked(i, !excluded.contains(pkgs.get(i)));
        }
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);

        final List<String[]> rows = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : infos) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            rows.add(new String[]{ri.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(rows, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                return a[0].compareToIgnoreCase(b[0]);
            }
        });
        for (String[] r : rows) {
            labels.add(r[0]);
            pkgs.add(r[1]);
        }
    }
}
