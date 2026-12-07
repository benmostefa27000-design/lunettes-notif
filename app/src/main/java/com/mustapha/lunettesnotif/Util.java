package com.mustapha.lunettesnotif;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Util {
    private Util() {}

    /** Noms des sorties audio Bluetooth actuellement connectees. */
    static List<String> btOutputs(Context c) {
        List<String> names = new ArrayList<>();
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            AudioDeviceInfo[] outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            for (AudioDeviceInfo d : outs) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        || t == AudioDeviceInfo.TYPE_HEARING_AID
                        || t == 26 /* TYPE_BLE_HEADSET (API 31) */) {
                    CharSequence n = d.getProductName();
                    String name = n == null ? "" : n.toString().trim();
                    if (!names.contains(name)) names.add(name);
                }
            }
        } catch (Throwable ignored) {
        }
        return names;
    }

    /** Nom de l'appareil audio Bluetooth qui correspond aux mots-cles, ou null. */
    static String glassesName(Context c) {
        List<String> names = btOutputs(c);
        if (names.isEmpty()) return null;
        String kw = Prefs.keywords(c).trim();
        if (kw.isEmpty()) return names.get(0).isEmpty() ? "Bluetooth" : names.get(0);
        for (String name : names) {
            String low = name.toLowerCase(Locale.ROOT);
            for (String k : kw.split(",")) {
                k = k.trim().toLowerCase(Locale.ROOT);
                if (!k.isEmpty() && low.contains(k)) return name;
            }
        }
        return null;
    }

    /** Les lunettes sont-elles disponibles comme sortie audio ? */
    static boolean glassesActive(Context c) {
        return glassesName(c) != null;
    }

    /** La sortie audio des lunettes (pour forcer le son dessus, meme si la voiture est aussi connectee). */
    static AudioDeviceInfo glassesDevice(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            String kw = Prefs.keywords(c).trim().toLowerCase(Locale.ROOT);
            AudioDeviceInfo any = null;
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP && t != AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        && t != 26) continue;
                CharSequence n = d.getProductName();
                String low = n == null ? "" : n.toString().toLowerCase(Locale.ROOT);
                if (kw.isEmpty()) return d;
                for (String k : kw.split(",")) {
                    k = k.trim();
                    if (!k.isEmpty() && low.contains(k)) {
                        if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return d;
                        any = d;
                    }
                }
            }
            return any;
        } catch (Throwable t) {
            return null;
        }
    }

    static String fmtTime(int minutes) {
        return String.format(Locale.getDefault(), "%02d:%02d", minutes / 60, minutes % 60);
    }
}
