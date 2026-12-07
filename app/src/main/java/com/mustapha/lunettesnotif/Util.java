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

    /**
     * Vrai si le son des medias sortirait bien vers les lunettes (et pas vers la voiture ou autre).
     * Android 13+: on demande au systeme la vraie sortie active. Avant: simple detection des lunettes.
     */
    static boolean glassesActive(Context c) {
        String name = glassesName(c);
        if (name == null) return false;
        if (android.os.Build.VERSION.SDK_INT < 33) return true;
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            android.media.AudioAttributes attrs = new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build();
            List<android.media.AudioDeviceAttributes> routed = am.getAudioDevicesForAttributes(attrs);
            if (routed == null || routed.isEmpty()) return true;
            String kw = Prefs.keywords(c).trim().toLowerCase(Locale.ROOT);
            // adresses des sorties Bluetooth dont le nom correspond aux lunettes
            List<String> addrs = new ArrayList<>();
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                CharSequence n = d.getProductName();
                String low = n == null ? "" : n.toString().toLowerCase(Locale.ROOT);
                boolean match = kw.isEmpty();
                for (String k : kw.split(",")) {
                    k = k.trim();
                    if (!k.isEmpty() && low.contains(k)) match = true;
                }
                if (match) addrs.add(d.getAddress());
            }
            for (android.media.AudioDeviceAttributes r : routed) {
                if (addrs.contains(r.getAddress())) return true;
            }
            return false;
        } catch (Throwable t) {
            return true;
        }
    }

    static String fmtTime(int minutes) {
        return String.format(Locale.getDefault(), "%02d:%02d", minutes / 60, minutes % 60);
    }
}
