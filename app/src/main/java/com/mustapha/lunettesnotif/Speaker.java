package com.mustapha.lunettesnotif;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lit du texte a voix haute; le son part vers les lunettes si elles sont l'appareil audio actif. */
final class Speaker {
    private final Context ctx;
    private final AudioManager am;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();

    private TextToSpeech tts;
    private boolean ready = false;
    private final List<String> waiting = new ArrayList<>();
    private int pending = 0;
    private int counter = 0;
    private AudioFocusRequest focusReq;

    Speaker(Context c) {
        ctx = c.getApplicationContext();
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        main.post(new Runnable() {
            @Override public void run() { init(); }
        });
    }

    private void init() {
        tts = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
            @Override public void onInit(int status) {
                synchronized (Speaker.this) {
                    if (status != TextToSpeech.SUCCESS || tts == null) return;
                    tts.setAudioAttributes(attrs);
                    int r = tts.setLanguage(Locale.getDefault());
                    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts.setLanguage(Locale.FRENCH);
                    }
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override public void onStart(String id) {}
                        @Override public void onDone(String id) { finished(); }
                        @Override public void onError(String id) { finished(); }
                    });
                    ready = true;
                    for (String s : waiting) doSpeak(s);
                    waiting.clear();
                }
            }
        });
    }

    synchronized void speak(String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (!ready) {
            if (waiting.size() < 5) waiting.add(text);
            return;
        }
        doSpeak(text);
    }

    private void doSpeak(String text) {
        if (pending >= 6) return; // evite l'embouteillage si beaucoup de notifs d'un coup
        if (pending == 0) requestFocus();
        pending++;
        tts.setSpeechRate(Prefs.speed(ctx) / 100f);
        int r = tts.speak(text, TextToSpeech.QUEUE_ADD, null, "n" + (counter++));
        if (r != TextToSpeech.SUCCESS) finished();
    }

    private synchronized void finished() {
        if (pending > 0) pending--;
        if (pending == 0) abandonFocus();
    }

    private void requestFocus() {
        try {
            focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build();
            am.requestAudioFocus(focusReq);
        } catch (Throwable ignored) {
        }
    }

    private void abandonFocus() {
        try {
            if (focusReq != null) am.abandonAudioFocusRequest(focusReq);
        } catch (Throwable ignored) {
        }
    }

    synchronized void shutdown() {
        ready = false;
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        abandonFocus();
    }
}
