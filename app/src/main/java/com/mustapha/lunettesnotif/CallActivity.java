package com.mustapha.lunettesnotif;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Appel a la voix: "Qui appelle-t-on ?" -> nom -> "telephone ou WhatsApp ?" -> lance l'appel.
 * Se lance via l'assistant du telephone: "Ok Google, ouvre Appel Lunettes".
 */
public class CallActivity extends Activity {
    private static final int REQ_PERMS = 7;
    private static final String WA_CALL_MIME = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call";

    private interface Heard { void on(List<String> alternatives); }

    private static final class Cand {
        long id;
        String name;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private Speaker speaker;
    private SpeechRecognizer recognizer;
    private TextView status;
    private boolean started = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status = new TextView(this);
        status.setTextSize(22);
        status.setGravity(Gravity.CENTER);
        status.setPadding(48, 48, 48, 48);
        setContentView(status);
        setStatus("Appel vocal…");

        speaker = new Speaker(this);

        List<String> missing = new ArrayList<>();
        String[] need = {Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE};
        for (String p : need) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        }
        if (missing.isEmpty()) start();
        else requestPermissions(missing.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        boolean ok = res.length > 0;
        for (int r : res) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
        if (ok) start();
        else {
            setStatus("Autorisations refusées (micro, contacts, téléphone).");
            speaker.speakThen("J'ai besoin du micro, des contacts et du téléphone.", new Runnable() {
                @Override public void run() { finish(); }
            }, 20);
        }
    }

    private void start() {
        if (started) return;
        started = true;
        ask("Qui veux-tu appeler ?", 1, new Heard() {
            @Override public void on(List<String> alt) { onName(alt); }
        });
    }

    // ---------- dialogue ----------

    private void setStatus(String s) { status.setText(s); }

    private void say(String text) {
        setStatus(text);
        speaker.speakThen(text, new Runnable() { @Override public void run() { } }, 20);
    }

    private void bye(String text) {
        setStatus(text);
        speaker.speakThen(text, new Runnable() {
            @Override public void run() { finish(); }
        }, 20);
    }

    /** Dit la question, puis ecoute la reponse. */
    private void ask(final String prompt, final int retries, final Heard cb) {
        setStatus(prompt);
        speaker.speakThen(prompt, new Runnable() {
            @Override public void run() { listen(retries, cb); }
        }, 20);
    }

    private void listen(final int retries, final Heard cb) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            bye("La reconnaissance vocale n'est pas disponible sur ce téléphone.");
            return;
        }
        setStatus("🎤 J'écoute…");
        if (recognizer != null) recognizer.destroy();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onResults(Bundle results) {
                ArrayList<String> l = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (l == null || l.isEmpty()) retryOrQuit(retries, cb);
                else cb.on(l);
            }
            @Override public void onError(int error) { retryOrQuit(retries, cb); }
            @Override public void onReadyForSpeech(Bundle p) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float v) {}
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onPartialResults(Bundle b) {}
            @Override public void onEvent(int t, Bundle b) {}
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        recognizer.startListening(i);
    }

    private void retryOrQuit(int retries, Heard cb) {
        if (retries > 0) ask("Je n'ai pas compris. Répète ?", retries - 1, cb);
        else bye("Je n'ai pas compris. Annulé.");
    }

    // ---------- contacts ----------

    private void onName(List<String> heard) {
        List<Cand> found = findContacts(heard);
        if (found.isEmpty()) {
            bye("Je ne trouve personne qui s'appelle " + heard.get(0) + ".");
        } else if (found.size() == 1) {
            onContact(found.get(0));
        } else {
            final List<Cand> cands = found.size() > 3 ? found.subList(0, 3) : found;
            StringBuilder sb = new StringBuilder("J'ai trouvé ");
            for (int i = 0; i < cands.size(); i++) {
                if (i > 0) sb.append(i == cands.size() - 1 ? " et " : ", ");
                sb.append(cands.get(i).name);
            }
            sb.append(". Lequel ?");
            ask(sb.toString(), 1, new Heard() {
                @Override public void on(List<String> alt) {
                    Cand c = pickCandidate(cands, alt);
                    if (c == null) bye("Je n'ai pas reconnu. Annulé.");
                    else onContact(c);
                }
            });
        }
    }

    private static Cand pickCandidate(List<Cand> cands, List<String> heard) {
        for (String h : heard) {
            String low = h.toLowerCase(Locale.ROOT);
            if (low.contains("premier") || low.equals("un") || low.equals("1")) return cands.get(0);
            if (cands.size() > 1 && (low.contains("deuxième") || low.contains("deux") || low.equals("2"))) return cands.get(1);
            if (cands.size() > 2 && (low.contains("troisième") || low.contains("trois") || low.equals("3"))) return cands.get(2);
        }
        Cand best = null;
        int bestScore = 0;
        for (Cand c : cands) {
            int score = 0;
            for (String tok : c.name.toLowerCase(Locale.ROOT).split("\\s+")) {
                if (tok.length() < 3) continue;
                for (String h : heard) {
                    if (h.toLowerCase(Locale.ROOT).contains(tok)) { score++; break; }
                }
            }
            if (score > bestScore) { bestScore = score; best = c; }
        }
        return best;
    }

    private List<Cand> findContacts(List<String> heard) {
        List<Cand> out = new ArrayList<>();
        ContentResolver cr = getContentResolver();
        for (String h : heard) {
            String q = h.trim().replaceFirst(
                    "(?i)^(appelle|appeler|appel|téléphone à|telephone a|contacte|contacter|passe un appel à|j'appelle)\\s+(à\\s+|a\\s+)?", "").trim();
            if (q.isEmpty()) continue;
            Cursor c = null;
            try {
                c = cr.query(ContactsContract.Contacts.CONTENT_URI,
                        new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME},
                        ContactsContract.Contacts.DISPLAY_NAME + " LIKE ?",
                        new String[]{"%" + q + "%"},
                        ContactsContract.Contacts.DISPLAY_NAME);
                while (c != null && c.moveToNext() && out.size() < 5) {
                    long id = c.getLong(0);
                    boolean dup = false;
                    for (Cand x : out) if (x.id == id) dup = true;
                    if (dup) continue;
                    Cand cand = new Cand();
                    cand.id = id;
                    cand.name = c.getString(1);
                    out.add(cand);
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.close();
            }
            if (!out.isEmpty()) break; // la 1ere variante qui donne un resultat suffit
        }
        return out;
    }

    private String phoneNumber(long contactId) {
        Cursor c = null;
        String first = null;
        try {
            c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.TYPE},
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
                    new String[]{String.valueOf(contactId)}, null);
            while (c != null && c.moveToNext()) {
                String num = c.getString(0);
                if (first == null) first = num;
                if (c.getInt(1) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE) return num;
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        return first;
    }

    /** Ligne de donnees WhatsApp "appel vocal" du contact, ou -1. */
    private long whatsappDataId(long contactId) {
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                    new String[]{ContactsContract.Data._ID},
                    ContactsContract.Data.CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                    new String[]{String.valueOf(contactId), WA_CALL_MIME}, null);
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        return -1;
    }

    // ---------- choix telephone / WhatsApp ----------

    private void onContact(final Cand cand) {
        final String number = phoneNumber(cand.id);
        final long waId = whatsappDataId(cand.id);
        if (number == null && waId < 0) {
            bye("Je n'ai pas de numéro pour " + cand.name + ".");
            return;
        }
        if (waId < 0) { // pas de WhatsApp: telephone direct
            launchPhone(cand, number);
            return;
        }
        if (number == null) { // que WhatsApp
            launchWhatsapp(cand, waId);
            return;
        }
        ask(cand.name + " : téléphone ou WhatsApp ?", 1, new Heard() {
            @Override public void on(List<String> alt) {
                int ch = parseChoice(alt);
                if (ch == 1) launchPhone(cand, number);
                else if (ch == 2) launchWhatsapp(cand, waId);
                else bye("Je n'ai pas compris. Annulé.");
            }
        });
    }

    /** 1 = telephone, 2 = WhatsApp, 0 = rien compris. */
    private static int parseChoice(List<String> heard) {
        for (String h : heard) {
            String low = h.toLowerCase(Locale.ROOT);
            if (low.contains("whats") || low.contains("watsap") || low.contains("ouatsap")
                    || low.contains("what's") || low.contains("wa ") || low.equals("wa")
                    || low.contains("deux") || low.equals("2")) return 2;
        }
        for (String h : heard) {
            String low = h.toLowerCase(Locale.ROOT);
            if (low.contains("tél") || low.contains("tel") || low.contains("phone")
                    || low.contains("normal") || low.contains("classique") || low.contains("mobile")
                    || low.contains("gsm") || low.contains("un") || low.equals("1")) return 1;
        }
        return 0;
    }

    private void launchPhone(final Cand cand, final String number) {
        final Intent i = new Intent(
                checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                        ? Intent.ACTION_CALL : Intent.ACTION_DIAL,
                Uri.parse("tel:" + Uri.encode(number)));
        setStatus("J'appelle " + cand.name);
        speaker.speakThen("J'appelle " + cand.name, new Runnable() {
            @Override public void run() {
                try { startActivity(i); } catch (Throwable t) { setStatus("Impossible de lancer l'appel."); }
                finish();
            }
        }, 20);
    }

    private void launchWhatsapp(final Cand cand, final long dataId) {
        final Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse("content://com.android.contacts/data/" + dataId), WA_CALL_MIME);
        i.setPackage("com.whatsapp");
        setStatus("J'appelle " + cand.name + " sur WhatsApp");
        speaker.speakThen("J'appelle " + cand.name + " sur WhatsApp", new Runnable() {
            @Override public void run() {
                try { startActivity(i); } catch (Throwable t) { setStatus("Impossible de lancer WhatsApp."); }
                finish();
            }
        }, 20);
    }

    @Override
    protected void onDestroy() {
        if (recognizer != null) recognizer.destroy();
        if (speaker != null) speaker.shutdown();
        super.onDestroy();
    }
}
