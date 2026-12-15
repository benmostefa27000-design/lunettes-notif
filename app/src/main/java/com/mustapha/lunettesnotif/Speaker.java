package com.mustapha.lunettesnotif;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.graphics.PixelFormat;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.os.PowerManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.KeyEvent;

import java.text.SimpleDateFormat;
import java.util.Date;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lit du texte a voix haute; le son part vers les lunettes si elles sont l'appareil audio actif. */
final class Speaker {
    private static final String GOOGLE_TTS = "com.google.android.tts";

    private final Context ctx;
    private final AudioManager am;
    private final Handler main = new Handler(Looper.getMainLooper());
    static volatile boolean DUCKING = false;

    static boolean precise(Context c) {
        return c.getSharedPreferences("lunettes", Context.MODE_PRIVATE).getBoolean("preciseDuck", false);
    }

    /** Mode précis: la voix passe sur le flux « alarme » (volume à part), les médias sont baissés à la main. */
    static AudioAttributes speechAttrs(Context c) {
        // USAGE_MEDIA: même volume que la musique/vidéo, qui sort normalement dans les lunettes
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
    }

    private TextToSpeech tts;
    private boolean ready = false;
    private final List<String> waiting = new ArrayList<>();
    private int pending = 0;
    private int counter = 0;
    private AudioFocusRequest focusReq;
    private String appliedVoice = null;
    private final boolean tapStop;
    private MediaSession session;
    private volatile Runnable onStopped;
    private BroadcastReceiver hwReceiver;
    private boolean screenOnAtStart = false;
    private long startAt = 0;
    private View overlay;
    private final Map<String, Runnable> callbacks = new HashMap<>();

    Speaker(Context c) { this(c, false); }

    /** tapStop = true: un appui play/pause (tap sur la branche des lunettes) coupe la lecture en cours. */
    Speaker(Context c, boolean tapStop) {
        this.tapStop = tapStop;
        ctx = c.getApplicationContext();
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        main.post(new Runnable() {
            @Override public void run() {
                init(GOOGLE_TTS);
                if (Speaker.this.tapStop) createSession();
            }
        });
    }

    /** engine = null pour le moteur par defaut du telephone. On essaie d'abord Google (voix plus naturelles). */
    private void init(final String engine) {
        TextToSpeech.OnInitListener l = new TextToSpeech.OnInitListener() {
            @Override public void onInit(int status) {
                synchronized (Speaker.this) {
                    if (status != TextToSpeech.SUCCESS || tts == null) {
                        if (engine != null) {
                            final TextToSpeech old = tts;
                            tts = null;
                            main.post(new Runnable() {
                                @Override public void run() {
                                    try { if (old != null) old.shutdown(); } catch (Throwable ignored) {}
                                    init(null);
                                }
                            });
                        }
                        return;
                    }
                    tts.setAudioAttributes(speechAttrs(ctx));
                    int r = tts.setLanguage(Locale.getDefault());
                    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts.setLanguage(Locale.FRENCH);
                    }
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override public void onStart(String id) {}
                        @Override public void onDone(String id) {
                            if (isFileId(id)) { queuePlay(id); return; }
                            finished(); fire(id);
                        }
                        @Override public void onError(String id) {
                            if (isFileId(id)) { dropFile(id); }
                            finished(); fire(id);
                        }
                    });
                    applyVoice();
                    ready = true;
                    for (String s : waiting) doSpeak(s);
                    waiting.clear();
                }
            }
        };
        tts = (engine == null) ? new TextToSpeech(ctx, l) : new TextToSpeech(ctx, l, engine);
    }

    void setOnStopped(Runnable r) { onStopped = r; }

    private volatile Runnable extraStop;

    /** Pendant un son joue hors synthese vocale: volume / power / ecran touche l'arretent aussi. */
    private volatile boolean holding = false, focusActive = false;

    /** Son perso (adhan...): mêmes règles que la voix (pause des médias, volume, arrêt par bouton). */
    void hold(Runnable stopper) {
        extraStop = stopper;
        holding = true;
        main.post(new Runnable() { @Override public void run() { requestFocus(); } });
    }

    void release() {
        extraStop = null;
        holding = false;
        main.post(new Runnable() { @Override public void run() { if (pending == 0) abandonFocus(); } });
    }

    private void createSession() {
        try {
            session = new MediaSession(ctx, "LunettesNotif");
            try {
                session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                        | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            } catch (Throwable ignored) {
            }
            session.setCallback(new MediaSession.Callback() {
                @Override public boolean onMediaButtonEvent(Intent intent) {
                    try {
                        KeyEvent ke = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                        if (ke != null) {
                            String when = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
                            Prefs.sp(ctx).edit().putString("lastKey", KeyEvent.keyCodeToString(ke.getKeyCode())
                                    + (ke.getAction() == KeyEvent.ACTION_DOWN ? " (appui)" : " (relâché)")
                                    + " à " + when).apply();
                            if (ke.getAction() == KeyEvent.ACTION_DOWN) stopAll();
                            return true;
                        }
                    } catch (Throwable ignored) {
                    }
                    return super.onMediaButtonEvent(intent);
                }
                @Override public void onPlay() { stopAll(); }
                @Override public void onPause() { stopAll(); }
                @Override public void onStop() { stopAll(); }
                @Override public void onSkipToNext() { stopAll(); }
                @Override public void onSkipToPrevious() { stopAll(); }
            }, main);
        } catch (Throwable ignored) {
        }
    }

    private void logKey(String what) {
        try {
            String when = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
            Prefs.sp(ctx).edit().putString("lastKey", what + " à " + when).apply();
        } catch (Throwable ignored) {
        }
    }

    /** Pendant la lecture: volume (telephone ou lunettes) ou bouton power = on coupe. */
    private synchronized void registerHw() {
        if (hwReceiver != null || !tapStop || !Prefs.tapStop(ctx)) return;
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            screenOnAtStart = pm != null && pm.isInteractive();
        } catch (Throwable ignored) {
        }
        startAt = System.currentTimeMillis();
        addOverlay();
        hwReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                String what = null;
                if ("android.media.VOLUME_CHANGED_ACTION".equals(a)) {
                    if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) == AudioManager.STREAM_MUSIC) {
                        what = "Volume";
                    }
                } else if (Intent.ACTION_SCREEN_ON.equals(a) && !screenOnAtStart) {
                    what = "Bouton power (écran allumé)";
                } else if (Intent.ACTION_SCREEN_OFF.equals(a) && screenOnAtStart
                        && System.currentTimeMillis() - startAt < 8000) {
                    // ecran qui s'eteint peu apres le debut de la lecture = appui sur power (pas la mise en veille auto)
                    what = "Bouton power";
                }
                if (what != null) {
                    logKey(what);
                    stopAll();
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction("android.media.VOLUME_CHANGED_ACTION");
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        try {
            ctx.registerReceiver(hwReceiver, f, Context.RECEIVER_EXPORTED);
        } catch (Throwable t) {
            hwReceiver = null;
        }
    }

    /** Fenetre invisible de 1 pixel qui recoit un evenement "touche ailleurs" a chaque toucher de l'ecran. */
    private void addOverlay() {
        try {
            if (overlay != null || !Settings.canDrawOverlays(ctx)) return;
            main.post(new Runnable() {
                @Override public void run() {
                    try {
                        if (overlay != null) return;
                        View v = new View(ctx);
                        v.setOnTouchListener(new View.OnTouchListener() {
                            @Override public boolean onTouch(View view, MotionEvent ev) {
                                int a = ev.getAction();
                                if (a == MotionEvent.ACTION_OUTSIDE || a == MotionEvent.ACTION_DOWN) {
                                    logKey("Toucher l'écran");
                                    stopAll();
                                }
                                return false;
                            }
                        });
                        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1,
                                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                                PixelFormat.TRANSLUCENT);
                        lp.gravity = Gravity.TOP | Gravity.START;
                        ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).addView(v, lp);
                        overlay = v;
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void removeOverlay() {
        main.post(new Runnable() {
            @Override public void run() {
                try {
                    if (overlay != null) {
                        ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).removeView(overlay);
                        overlay = null;
                    }
                } catch (Throwable ignored) {
                    overlay = null;
                }
            }
        });
    }

    private synchronized void unregisterHw() {
        removeOverlay();
        if (hwReceiver == null) return;
        try {
            ctx.unregisterReceiver(hwReceiver);
        } catch (Throwable ignored) {
        }
        hwReceiver = null;
    }

    private void activateSession() {
        registerHw();
        try {
            if (session == null || !Prefs.tapStop(ctx)) return;
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP
                            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                    .build());
            session.setActive(true);
        } catch (Throwable ignored) {
        }
    }

    private void deactivateSession() {
        unregisterHw();
        try {
            if (session == null) return;
            session.setPlaybackState(new PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, 0, 1f).build());
            session.setActive(false);
        } catch (Throwable ignored) {
        }
    }

    /** Coupe tout: lecture en cours, file d'attente, resumes en attente. */
    void stopAll() {
        Runnable r;
        Runnable x = extraStop;
        extraStop = null;
        if (x != null) { try { x.run(); } catch (Throwable ignored) {} }
        synchronized (this) {
            waiting.clear();
            pending = 0;
            synchronized (callbacks) { callbacks.clear(); }
            try { if (tts != null) tts.stop(); } catch (Throwable ignored) {}
            stopFiles();
            holding = false;
        abandonFocus();
            r = onStopped;
        }
        if (r != null) main.post(r);
    }

    private static boolean isInstalled(Voice v) {
        return v.getFeatures() == null || !v.getFeatures().contains("notInstalled");
    }

    private List<Voice> candidateVoices() {
        List<Voice> out = new ArrayList<>();
        try {
            Set<Voice> all = tts.getVoices();
            if (all == null) return out;
            String lang = Locale.getDefault().getLanguage();
            for (Voice v : all) {
                if (v.getLocale() != null && lang.equals(v.getLocale().getLanguage()) && isInstalled(v)) {
                    out.add(v);
                }
            }
            final String country = Locale.getDefault().getCountry();
            Collections.sort(out, new Comparator<Voice>() {
                @Override public int compare(Voice a, Voice b) {
                    return score(b, country) - score(a, country);
                }
            });
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static int score(Voice v, String country) {
        int s = v.getQuality() * 10;
        if (v.getLocale() != null && country.equals(v.getLocale().getCountry())) s += 5;
        return s;
    }

    /** Applique la voix choisie, sinon la meilleure voix disponible dans la langue du telephone. */
    private void applyVoice() {
        try {
            String wanted = Prefs.voice(ctx);
            if (wanted.equals(appliedVoice)) return;
            List<Voice> vs = candidateVoices();
            Voice pick = null;
            for (Voice v : vs) {
                if (!wanted.isEmpty() && v.getName().equals(wanted)) { pick = v; break; }
            }
            if (pick == null && !vs.isEmpty()) pick = vs.get(0);
            if (pick != null) tts.setVoice(pick);
            appliedVoice = wanted;
        } catch (Throwable ignored) {
        }
    }

    /** Voix proposees a l'utilisateur: "libelle" avec le nom technique apres |. Vide tant que le moteur n'est pas pret. */
    synchronized List<String[]> voiceChoices() {
        List<String[]> out = new ArrayList<>();
        if (!ready) return out;
        int i = 1;
        for (Voice v : candidateVoices()) {
            String q = v.getQuality() >= Voice.QUALITY_VERY_HIGH ? "très haute"
                    : v.getQuality() >= Voice.QUALITY_HIGH ? "haute" : "normale";
            String label = "Voix " + (i++) + " (" + v.getLocale().getCountry() + ", qualité " + q
                    + (v.isNetworkConnectionRequired() ? ", internet" : "") + ")";
            out.add(new String[]{label, v.getName()});
        }
        return out;
    }

    synchronized boolean isReady() { return ready; }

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
        doSpeakWith(text, null);
    }

    private void doSpeakWith(String text, Runnable after) {
        applyVoice();
        if (pending == 0) requestFocus();
        pending++;
        tts.setSpeechRate(Prefs.speed(ctx) / 100f);
        String id = "n" + (counter++);
        if (after != null) {
            synchronized (callbacks) { callbacks.put(id, after); }
        }
        int r;
        android.media.AudioDeviceInfo dev = (android.os.Build.VERSION.SDK_INT >= 28 && Prefs.onlyGlasses(ctx))
                ? Util.glassesDevice(ctx) : null;
        if (dev != null) {
            // le son est envoye explicitement aux lunettes (pas a la voiture)
            synchronized (fileIds) { fileIds.add(id); }
            r = tts.synthesizeToFile(text, null, fileFor(id), id);
            if (r != TextToSpeech.SUCCESS) { synchronized (fileIds) { fileIds.remove(id); } }
        } else {
            r = tts.speak(text, TextToSpeech.QUEUE_ADD, null, id);
        }
        if (r != TextToSpeech.SUCCESS) {
            finished();
            fire(id);
        }
    }

    /** Joue un WAV deja pret (voix Gemini) avec la meme file / les memes arrets que la voix normale. */
    void speakWav(final byte[] wav) {
        synchronized (this) {
            if (pending == 0) main.post(new Runnable() { @Override public void run() { requestFocus(); } });
            pending++;
        }
        String id = (wav.length > 4 && wav[0] == 'R' ? "g" : "m") + (counter++);
        try {
            java.io.FileOutputStream o = new java.io.FileOutputStream(fileFor(id));
            o.write(wav);
            o.close();
        } catch (Throwable t) {
            finished();
            return;
        }
        queuePlay(id);
    }

    // ---- lecture dirigee vers les lunettes ----
    private final Set<String> fileIds = new java.util.HashSet<>();
    private final java.util.ArrayDeque<String> playQ = new java.util.ArrayDeque<>();
    private android.media.MediaPlayer curMp;
    private boolean playingFile;

    private java.io.File fileFor(String id) { return new java.io.File(ctx.getCacheDir(), "tts_" + id + ".wav"); }

    private boolean isFileId(String id) { synchronized (fileIds) { return fileIds.remove(id); } }

    private void dropFile(String id) { try { fileFor(id).delete(); } catch (Throwable ignored) {} }

    private void queuePlay(final String id) {
        main.post(new Runnable() {
            @Override public void run() {
                playQ.add(id);
                playNext();
            }
        });
    }

    private void playNext() {
        if (playingFile || playQ.isEmpty()) return;
        final String id = playQ.poll();
        playingFile = true;
        final java.io.File f = fileFor(id);
        try {
            final android.media.MediaPlayer mp = new android.media.MediaPlayer();
            curMp = mp;
            mp.setAudioAttributes(speechAttrs(ctx));
            boost(ctx, mp);
            mp.setDataSource(f.getAbsolutePath());
            android.media.AudioDeviceInfo dev = Util.glassesDevice(ctx);
            if (dev != null && android.os.Build.VERSION.SDK_INT >= 28) mp.setPreferredDevice(dev);
            final Runnable done = new Runnable() {
                @Override public void run() {
                    try { mp.release(); } catch (Throwable ignored) {}
                    if (curMp == mp) curMp = null;
                    f.delete();
                    playingFile = false;
                    finished();
                    fire(id);
                    playNext();
                }
            };
            mp.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(android.media.MediaPlayer m) { done.run(); }
            });
            mp.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
                @Override public boolean onError(android.media.MediaPlayer m, int w, int e) { done.run(); return true; }
            });
            mp.prepare();
            if (id.startsWith("m") && android.os.Build.VERSION.SDK_INT >= 23) {
                try {
                    float sp = ctx.getSharedPreferences("lunettes", Context.MODE_PRIVATE).getInt("googleSpeed", 130) / 100f;
                    mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(sp));
                } catch (Throwable ignored) { }
            }
            mp.start();
        } catch (Throwable t) {
            f.delete();
            playingFile = false;
            finished();
            fire(id);
            playNext();
        }
    }

    private void stopFiles() {
        main.post(new Runnable() {
            @Override public void run() {
                playQ.clear();
                synchronized (fileIds) { fileIds.clear(); }
                playingFile = false;
                android.media.MediaPlayer m = curMp;
                curMp = null;
                if (m != null) {
                    try { m.stop(); } catch (Throwable ignored) {}
                    try { m.release(); } catch (Throwable ignored) {}
                }
            }
        });
    }

    private void fire(String id) {
        Runnable r;
        synchronized (callbacks) { r = callbacks.remove(id); }
        if (r != null) main.post(r);
    }

    /** Lit le texte puis lance 'after' (sur le thread principal). Attend que le moteur soit pret. */
    void speakThen(final String text, final Runnable after, final int tries) {
        synchronized (this) {
            if (ready) {
                doSpeakWith(text, after);
                return;
            }
        }
        if (tries <= 0) {
            main.post(after);
            return;
        }
        main.postDelayed(new Runnable() {
            @Override public void run() { speakThen(text, after, tries - 1); }
        }, 250);
    }

    private synchronized void finished() {
        if (pending > 0) pending--;
        if (pending == 0) abandonFocus();
    }

    /** Renforce la voix (gain en dB) pour qu'elle reste audible quand les médias sont baissés. */
    static volatile float DUCK_RATIO = 1f;

    static void boost(Context c, android.media.MediaPlayer mp) {
        try {
            android.content.SharedPreferences p = c.getSharedPreferences("lunettes", Context.MODE_PRIVATE);
            double db = p.getInt("voiceGain", 8);
            if (precise(c) && !pauseMode(c)) db += 20 * Math.log10(Math.max(1f, DUCK_RATIO));
            db = Math.min(db, 24);
            if (db <= 0) return;
            android.media.audiofx.LoudnessEnhancer le = new android.media.audiofx.LoudnessEnhancer(mp.getAudioSessionId());
            le.setTargetGain((int) (db * 100));
            le.setEnabled(true);
            Journal.add(c, "Voix", "", "ℹ️ renfort appliqué : +" + Math.round(db) + " dB");
        } catch (Throwable t) {
            Journal.add(c, "Voix", "", "⚠ renfort impossible : " + t);
        }
    }

    private int musicBefore = -1, musicDucked = -1, alarmBefore = -1, alarmSet = -1;

    /** Mode précis: médias à D % de leur niveau, voix sur le flux alarme à P % (valeurs réglables). */
    private void duckAll() {
        try {
            android.content.SharedPreferences p = ctx.getSharedPreferences("lunettes", Context.MODE_PRIVATE);
            int d = p.getInt("duckPct", 15);
            int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            musicBefore = cur;
            musicDucked = Math.max(1, Math.round(cur * d / 100f));
            if (musicDucked < cur) am.setStreamVolume(AudioManager.STREAM_MUSIC, musicDucked, 0); else musicDucked = cur;
            DUCK_RATIO = cur / (float) Math.max(1, musicDucked);
            DUCKING = true;
        } catch (Throwable ignored) { }
    }

    private void restoreVolumes() {
        try {
            if (musicBefore >= 0 && am.getStreamVolume(AudioManager.STREAM_MUSIC) == musicDucked) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, musicBefore, 0);
            }
        } catch (Throwable ignored) { }
        musicBefore = musicDucked = alarmBefore = alarmSet = -1;
        DUCKING = false;
        DUCK_RATIO = 1f;
    }

    private int lvlBefore = -1, lvlSet = -1;

    /** Pendant la lecture, le volume monte au niveau choisi pour les notifications (s'il est plus bas). */
    private void raiseLevel() {
        try {
            int pct = ctx.getSharedPreferences("lunettes", Context.MODE_PRIVATE).getInt("notifVol", 55);
            if (pct <= 0) return;
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int want = (int) Math.ceil(max * pct / 100.0);
            int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (cur < want) {
                lvlBefore = cur;
                lvlSet = want;
                am.setStreamVolume(AudioManager.STREAM_MUSIC, want, 0);
            }
        } catch (Throwable ignored) { }
    }

    private void lowerLevel() {
        try {
            if (lvlBefore >= 0 && am.getStreamVolume(AudioManager.STREAM_MUSIC) == lvlSet) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, lvlBefore, 0);
            }
        } catch (Throwable ignored) { }
        lvlBefore = lvlSet = -1;
    }

    private volatile boolean keyPausedFlag = false;
    private final java.util.List<android.media.session.MediaController> pausedByUs = new java.util.ArrayList<>();

    static boolean pauseMode(Context c) {
        return c.getSharedPreferences("lunettes", Context.MODE_PRIVATE).getBoolean("pauseMedia", true);
    }

    /** Met en pause les médias en lecture (autres applis); ils repartent à la fin de la notification. */
    private void pauseMedia() {
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            java.util.List<android.media.session.MediaController> cs =
                    msm.getActiveSessions(new android.content.ComponentName(ctx, NotifService.class));
            StringBuilder dbg = new StringBuilder();
            synchronized (pausedByUs) {
                pausedByUs.clear();
                for (android.media.session.MediaController mc : cs) {
                    android.media.session.PlaybackState ps0 = mc.getPlaybackState();
                    dbg.append(mc.getPackageName()).append(':').append(ps0 == null ? "?" : ps0.getState()).append(' ');
                    android.media.session.PlaybackState ps = mc.getPlaybackState();
                    if (!mc.getPackageName().equals(ctx.getPackageName()) && ps != null
                            && ps.getState() == android.media.session.PlaybackState.STATE_PLAYING) {
                        mc.getTransportControls().pause();
                        pausedByUs.add(mc);
                    }
                }
            }
            boolean keyPaused = false;
            if (pausedByUs.isEmpty() && am.isMusicActive()) {
                // l'appli n'expose pas de session exploitable: touche « pause » média universelle
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE));
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE));
                keyPaused = true;
                keyPausedFlag = true;
            }
            int mv = am.getStreamVolume(AudioManager.STREAM_MUSIC), mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            Journal.add(ctx, "Voix", "", "ℹ️ volume média " + mv + "/" + mx + " · pause de " + pausedByUs.size()
                    + " média(s)" + (keyPaused ? " + touche pause" : "") + " · sessions : " + (dbg.length() == 0 ? "aucune" : dbg.toString().trim()));
        } catch (Throwable t) {
            Journal.add(ctx, "Voix", "", "⚠ pause impossible : " + t);
        }
    }

    private void resumeMedia() {
        final java.util.List<android.media.session.MediaController> list;
        if (keyPausedFlag) {
            keyPausedFlag = false;
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY));
                }
            }, 350);
        }
        synchronized (pausedByUs) {
            if (pausedByUs.isEmpty()) return;
            list = new java.util.ArrayList<>(pausedByUs);
            pausedByUs.clear();
        }
        main.postDelayed(new Runnable() {
            @Override public void run() {
                for (android.media.session.MediaController mc : list) {
                    try { mc.getTransportControls().play(); } catch (Throwable ignored) { }
                }
            }
        }, 350);
    }

    private void requestFocus() {
        if (focusActive) return;
        focusActive = true;
        if (pauseMode(ctx)) {
            pauseMedia();
            raiseLevel();
            try {
                // les applis qui gèrent le focus audio (Lumo, etc.) se mettent en pause toutes seules, puis reprennent
                focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(speechAttrs(ctx))
                        .build();
                am.requestAudioFocus(focusReq);
            } catch (Throwable ignored) { }
            activateSession();
            return;
        }
        if (precise(ctx)) { duckAll(); activateSession(); return; }
        try {
            focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(speechAttrs(ctx))
                    .build();
            am.requestAudioFocus(focusReq);
        } catch (Throwable ignored) {
        }
        activateSession();
    }

    private void abandonFocus() {
        if (!focusActive || holding) return;
        focusActive = false;
        lowerLevel();
        resumeMedia();
        restoreVolumes();
        try {
            if (focusReq != null) am.abandonAudioFocusRequest(focusReq);
        } catch (Throwable ignored) {
        }
        deactivateSession();
    }

    synchronized void shutdown() {
        ready = false;
        unregisterHw();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        holding = false;
        abandonFocus();
        try {
            if (session != null) { session.release(); session = null; }
        } catch (Throwable ignored) {
        }
    }
}
