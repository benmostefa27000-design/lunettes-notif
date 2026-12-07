package com.mustapha.lunettesnotif;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Habillage de l'appli: theme sombre, cartes arrondies, degrades. */
final class Ui {
    private Ui() {}

    static final int BG = 0xFF0B1020, CARD = 0xFF151B30, STROKE = 0xFF262F52, FIELD = 0xFF0E1428,
            TEXT = 0xFFF2F4FF, MUTED = 0xFF9AA3C7, ACCENT = 0xFF7C6CFF, ACCENT2 = 0xFF00D1FF,
            TONAL = 0xFF222B4A, GOOD = 0xFF39D98A, WARN = 0xFFFFB84D;

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static GradientDrawable rect(Context c, int color, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radius));
        if (stroke != 0) g.setStroke(dp(c, 1), stroke);
        return g;
    }

    static GradientDrawable grad(Context c, int a, int b, int radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{a, b});
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    private static String emojiFor(String t) {
        String s = t.toLowerCase();
        if (s.startsWith("état") || s.startsWith("etat")) return "📡  ";
        if (s.startsWith("lecture")) return "🔊  ";
        if (s.startsWith("voix")) return "🎙️  ";
        if (s.startsWith("applis")) return "📱  ";
        if (s.startsWith("résumé") || s.startsWith("resume")) return "✨  ";
        if (s.startsWith("filtres")) return "🧹  ";
        if (s.startsWith("heures")) return "🌙  ";
        if (s.startsWith("détection") || s.startsWith("detection")) return "🕶️  ";
        return "";
    }

    /** Colonne qui range automatiquement chaque section (titre en gras) dans une carte. */
    static final class CardRoot extends LinearLayout {
        private LinearLayout card;
        CardRoot(Context c) { super(c); setOrientation(VERTICAL); }

        @Override public void addView(View child) {
            Object tag = child.getTag();
            Context c = getContext();
            if ("free".equals(tag)) { card = null; super.addView(child); return; }
            if ("hdr".equals(tag)) {
                card = new LinearLayout(c);
                card.setOrientation(VERTICAL);
                card.setBackground(rect(c, CARD, 22, STROKE));
                card.setPadding(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
                LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, 0, dp(c, 14));
                super.addView(card, lp);
                TextView h = (TextView) child;
                h.setText(emojiFor(h.getText().toString()) + h.getText());
                h.setPadding(0, 0, 0, dp(c, 6));
            }
            if (card == null) super.addView(child); else card.addView(child);
        }
    }

    /** Applique le style a toute la hierarchie (boutons, champs, interrupteurs...). */
    static void skin(View v) {
        Context c = v.getContext();
        if (v instanceof Switch) {
            Switch s = (Switch) v;
            s.setTextColor(TEXT);
            s.setTextSize(15);
            s.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{ACCENT2, 0xFF8A93B8}));
            s.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{0x887C6CFF, 0xFF2A3355}));
        } else if (v instanceof CompoundButton) { // radio, case a cocher
            CompoundButton b = (CompoundButton) v;
            b.setTextColor(TEXT);
            b.setButtonTintList(ColorStateList.valueOf(ACCENT2));
        } else if (v instanceof Button) {
            Button b = (Button) v;
            CharSequence t = b.getText();
            boolean primary = t != null && (t.toString().startsWith("1.") || t.toString().startsWith("2."));
            b.setAllCaps(false);
            b.setTextColor(Color.WHITE);
            b.setTextSize(14);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setMinHeight(dp(c, 46));
            b.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
            GradientDrawable bg = primary ? grad(c, ACCENT, ACCENT2, 14) : rect(c, TONAL, 14, 0);
            b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), bg, null));
            b.setStateListAnimator(null);
            ViewGroup.LayoutParams lp = b.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) lp).setMargins(dp(c, 2), dp(c, 6), dp(c, 2), dp(c, 2));
            }
        } else if (v instanceof EditText) {
            EditText e = (EditText) v;
            e.setTextColor(TEXT);
            e.setHintTextColor(0xFF5E6890);
            e.setTextSize(14);
            e.setBackground(rect(c, FIELD, 12, STROKE));
            e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        } else if (v instanceof SeekBar) {
            SeekBar s = (SeekBar) v;
            s.setProgressTintList(ColorStateList.valueOf(ACCENT2));
            s.setThumbTintList(ColorStateList.valueOf(ACCENT2));
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) skin(g.getChildAt(i));
        }
    }

    static LinearLayout tile(Context c, String emoji, String label, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 4), dp(c, 12), dp(c, 4), dp(c, 12));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), rect(c, 0x33FFFFFF, 18, 0), null));
        TextView e = new TextView(c);
        e.setText(emoji);
        e.setTextSize(24);
        e.setGravity(Gravity.CENTER);
        TextView x = new TextView(c);
        x.setText(label);
        x.setTextColor(Color.WHITE);
        x.setTextSize(12);
        x.setTypeface(Typeface.DEFAULT_BOLD);
        x.setGravity(Gravity.CENTER);
        t.addView(e);
        t.addView(x);
        t.setOnClickListener(l);
        return t;
    }
}
