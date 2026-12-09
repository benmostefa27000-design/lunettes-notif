package com.mustapha.lunettesnotif;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Resume d'un message par une API gratuite: Groq d'abord, Gemini en secours. */
final class Ai {
    private Ai() {}

    static boolean available(Context c) {
        if (!Prefs.groqKey(c).isEmpty() || !Prefs.geminiKey(c).isEmpty()) return true;
        for (String[] p : EXTRA) if (!Prefs.sp(c).getString(p[1], "").trim().isEmpty()) return true;
        return false;
    }

    /** IA gratuites de secours compatibles OpenAI: nom, cle (prefs), adresse, modele par defaut. */
    static final String[][] EXTRA = {
        {"Mistral", "mistralKey", "https://api.mistral.ai/v1", "mistral-small-latest"},
        {"Cerebras", "cerebrasKey", "https://api.cerebras.ai/v1", "llama3.1-8b"},
        {"OpenRouter", "openrouterKey", "https://openrouter.ai/api/v1", "meta-llama/llama-3.3-70b-instruct:free"},
    };

    private static final java.util.Map<String, String> goodModel = new java.util.HashMap<>();

    private static String oaOnce(String base, String key, String model, String prompt) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", prompt)));
        body.put("max_tokens", 120);
        body.put("temperature", 0.3);
        String res = post(base + "/chat/completions", "Authorization", "Bearer " + key, body.toString());
        return new JSONObject(res).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content");
    }

    private static String oa(String name, String base, String key, String defModel, String prompt) throws Exception {
        String model = goodModel.containsKey(name) ? goodModel.get(name) : defModel;
        try {
            String r = oaOnce(base, key, model, prompt);
            goodModel.put(name, model);
            return r;
        } catch (IOException e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (!m.contains("HTTP 404") && !m.contains("HTTP 400") && !m.contains("model")) throw e;
            String alt = pickOaModel(base, key, model, name.equals("OpenRouter"));
            if (alt == null) throw e;
            String r = oaOnce(base, key, alt, prompt);
            goodModel.put(name, alt);
            return r;
        }
    }

    private static String pickOaModel(String base, String key, String not, boolean freeOnly) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(base + "/models").openConnection();
        String res;
        try {
            con.setConnectTimeout(5000);
            con.setReadTimeout(8000);
            con.setRequestProperty("Authorization", "Bearer " + key);
            if (con.getResponseCode() >= 400) return null;
            res = read(con.getInputStream());
        } finally {
            con.disconnect();
        }
        JSONArray data = new JSONObject(res).getJSONArray("data");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            String id = data.getJSONObject(i).optString("id", "");
            String low = id.toLowerCase(Locale.ROOT);
            if (id.isEmpty() || id.equals(not)) continue;
            if (freeOnly && !low.endsWith(":free")) continue;
            if (low.contains("embed") || low.contains("whisper") || low.contains("tts") || low.contains("guard")
                    || low.contains("vision") || low.contains("moderation") || low.contains("ocr")
                    || low.contains("code") || low.contains("image")) continue;
            ids.add(id);
        }
        String[] prefer = {"small", "instruct", "8b", "llama", "mini", "flash", "70b"};
        for (String k : prefer) for (String id : ids) if (id.toLowerCase(Locale.ROOT).contains(k)) return id;
        return ids.isEmpty() ? null : ids.get(0);
    }

    /** Resume d'une notification, ou null (les raisons de l'echec sont ajoutees a err). */
    static String summarize(Context c, String app, String sender, String text, StringBuilder err) {
        if (text.length() > 1500) text = text.substring(0, 1500);
        String prompt = "Je porte des lunettes connectées et tu me lis une notification à voix haute. "
                + "Reformule-la de façon naturelle et humaine, en une seule phrase courte en français "
                + "(20 mots maximum), comme un ami qui me la rapporte. Va droit à l'essentiel. "
                + "Pas de guillemets, pas d'introduction. Si c'est déjà court, garde-le presque tel quel. "
                + "Si c'est une question ou une demande, dis-le.\n\n"
                + "Appli : " + app + "\nExpéditeur : " + sender + "\nMessage : " + text;
        return run(c, prompt, err);
    }

    /** Un seul resume oral pour plusieurs notifications arrivees d'un coup. */
    static String summarizeMany(Context c, int n, String lines, StringBuilder err) {
        if (lines.length() > 3000) lines = lines.substring(0, 3000);
        String prompt = "Je porte des lunettes connectées. Voici " + n + " notifications reçues à l'instant. "
                + "Fais-en un seul résumé oral, naturel et humain, en français, 35 mots maximum, "
                + "qui regroupe par personne ou par sujet et met l'important en premier. "
                + "Pas de liste, pas de guillemets, pas d'introduction.\n\n" + lines;
        return run(c, prompt, err);
    }

    /** Classe une notif: "URGENT", "PUB" ou "NORMAL" (null si l'IA est indisponible). */
    static String classify(Context c, String app, String title, String text) {
        if (text.length() > 600) text = text.substring(0, 600);
        String prompt = "Classe cette notification de téléphone en UN seul mot parmi : URGENT, NORMAL, PUB.\n"
                + "URGENT = quelqu'un me demande ou m'attend, appel manqué d'un proche, message personnel pressé, "
                + "rdv ou réunion imminente, alerte sécurité, code de validation, livraison qui arrive maintenant.\n"
                + "PUB = promo, soldes, réduction, newsletter, recommandation, jeu, 'découvrez', rappel d'appli sans intérêt.\n"
                + "NORMAL = tout le reste.\nRéponds uniquement par le mot.\n\n"
                + "Appli : " + app + "\nTitre : " + title + "\nTexte : " + text;
        String r = run(c, prompt, new StringBuilder());
        if (r == null) return null;
        r = r.toUpperCase();
        if (r.contains("URGENT")) return "URGENT";
        if (r.contains("PUB")) return "PUB";
        return "NORMAL";
    }

    /** Phrase de rappel de priere ecrite par l'IA (humaine, differente a chaque fois), ou null. */
    static String prayerSentence(Context c, String prayer, String when) {
        String prompt = "Je porte des lunettes connectées et tu me rappelles à voix haute que la prière "
                + prayer + " arrive " + when + ". Écris UNE seule phrase en français, chaleureuse, humaine et motivante, "
                + "comme un ami proche qui m'encourage (25 mots maximum). Mentionne le nom de la prière et le délai. "
                + "Varie le style, pas de formule toute faite, pas de guillemets, pas d'emoji, aucune introduction.";
        String r = run(c, prompt, new StringBuilder());
        if (r == null) return null;
        r = r.trim().replace("\"", "");
        return r.isEmpty() || r.length() > 260 ? null : r;
    }

    static volatile String lastTtsError = "";

    /** Voix Gemini (plus naturelle): renvoie un fichier WAV (24 kHz mono) ou null. */
    static byte[] geminiVoice(Context c, String text) {
        if (Prefs.sp(c).getBoolean("googleFirst", false)) {
            byte[] g0 = googleVoice(text);
            if (g0 != null) { lastTtsError = ""; return g0; }
        }
        String custom = Prefs.sp(c).getString("geminiTtsModel", "").trim();
        String[] models = custom.isEmpty()
                ? new String[]{"gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts", "gemini-2.5-flash-preview-tts"}
                : new String[]{custom, "gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts"};
        byte[] w = null;
        String err = "";
        for (String m : models) {
            w = geminiVoiceModel(c, text, m);
            if (w != null) return w;
            err = lastTtsError;
            if (err.contains("clé") || err.contains("429")) break; // quota: inutile d'insister
        }
        byte[] g = googleVoice(text);
        if (g != null) { lastTtsError = err.isEmpty() ? "" : "Gemini: quota atteint"; return g; }
        lastTtsError = err;
        return null;
    }

    /** Voix de secours gratuite (Google Traduction), sans clé. Renvoie du MP3 ou null. */
    static byte[] googleVoice(String text) {
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            String rest = text.trim();
            while (!rest.isEmpty()) {
                String part = rest;
                if (part.length() > 180) {
                    int cut = Math.max(part.lastIndexOf(". ", 180), Math.max(part.lastIndexOf(", ", 180), part.lastIndexOf(' ', 180)));
                    part = rest.substring(0, cut > 40 ? cut + 1 : 180);
                }
                rest = rest.substring(part.length()).trim();
                java.net.HttpURLConnection con = (java.net.HttpURLConnection) new java.net.URL(
                        "https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=fr&q="
                                + java.net.URLEncoder.encode(part.trim(), "UTF-8")).openConnection();
                con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
                con.setConnectTimeout(8000);
                con.setReadTimeout(15000);
                if (con.getResponseCode() != 200) return null;
                java.io.InputStream in = con.getInputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
            }
            byte[] r = out.toByteArray();
            return r.length < 1500 ? null : r;
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] geminiVoiceModel(Context c, String text, String model) {
        lastTtsError = "";
        String key = Prefs.geminiKey(c);
        if (key.isEmpty()) { lastTtsError = "pas de clé Gemini"; return null; }
        String voice = Prefs.sp(c).getString("geminiVoiceName", "").trim();
        if (voice.isEmpty()) voice = "Kore";
        try {
            JSONObject body = new JSONObject();
            body.put("contents", new JSONArray().put(new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text", "Dis ceci avec chaleur et naturel, en français : " + text)))));
            body.put("generationConfig", new JSONObject()
                    .put("responseModalities", new JSONArray().put("AUDIO"))
                    .put("speechConfig", new JSONObject().put("voiceConfig", new JSONObject()
                            .put("prebuiltVoiceConfig", new JSONObject().put("voiceName", voice)))));
            String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";
            String res;
            try {
                res = post(url, "x-goog-api-key", key, body.toString(), 40000);
            } catch (java.net.SocketTimeoutException te) {
                res = post(url, "x-goog-api-key", key, body.toString(), 40000); // 2e essai
            }
            JSONObject part = new JSONObject(res).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0);
            byte[] pcm = android.util.Base64.decode(part.getJSONObject("inlineData").getString("data"), android.util.Base64.DEFAULT);
            if (pcm.length < 2000) { lastTtsError = "audio vide"; return null; }
            int rate = 24000;
            String mime = part.getJSONObject("inlineData").optString("mimeType", "");
            int i = mime.indexOf("rate=");
            if (i >= 0) { try { rate = Integer.parseInt(mime.substring(i + 5).replaceAll("[^0-9].*", "")); } catch (Throwable ignored) {} }
            return wav(pcm, rate);
        } catch (Throwable t) {
            String m = String.valueOf(t.getMessage());
            lastTtsError = m.length() > 140 ? m.substring(0, 140) : m;
            return null;
        }
    }

    private static byte[] wav(byte[] pcm, int rate) {
        int n = pcm.length;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + n).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n).put("WAVE".getBytes()).put("fmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
                .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n).put(pcm);
        return b.array();
    }

    private static String run(Context c, String prompt, StringBuilder err) {
        String out = null;
        String gk = Prefs.groqKey(c);
        if (!gk.isEmpty()) {
            try {
                out = groq(gk, Prefs.groqModel(c), prompt);
            } catch (Exception e) {
                err.append("Groq : ").append(e.getMessage()).append("\n");
            }
        }
        String mk = Prefs.geminiKey(c);
        if ((out == null || out.trim().isEmpty()) && !mk.isEmpty()) {
            try {
                out = gemini(mk, Prefs.geminiModel(c), prompt);
            } catch (Exception e) {
                err.append("Gemini : ").append(e.getMessage()).append("\n");
            }
        }
        for (String[] p : EXTRA) {
            if (out != null && !out.trim().isEmpty()) break;
            String k = Prefs.sp(c).getString(p[1], "").trim();
            if (k.isEmpty()) continue;
            try {
                out = oa(p[0], p[2], k, p[3], prompt);
            } catch (Exception e) {
                err.append(p[0]).append(" : ").append(e.getMessage()).append("\n");
            }
        }
        if (out == null) return null;
        out = out.replaceAll("[\"«»\\n\\r]+", " ").replaceAll("\\s+", " ").trim();
        if (out.length() > 260) out = out.substring(0, 260);
        return out.isEmpty() ? null : out;
    }

    /** Teste chaque cle separement et dit laquelle marche. */
    static String check(Context c) {
        String p = "Réponds uniquement : ok";
        StringBuilder sb = new StringBuilder();
        String gk = Prefs.groqKey(c);
        if (gk.isEmpty()) sb.append("Groq : pas de clé\n");
        else {
            try {
                groq(gk, Prefs.groqModel(c), p);
                sb.append("Groq : ✅ OK (modèle ").append(lastGroqModel).append(")\n");
            } catch (Exception e) {
                sb.append("Groq : ❌ ").append(e.getMessage()).append("\n");
            }
        }
        String mk = Prefs.geminiKey(c);
        if (mk.isEmpty()) sb.append("Gemini : pas de clé\n");
        else {
            try {
                gemini(mk, Prefs.geminiModel(c), p);
                sb.append("Gemini : ✅ OK\n");
            } catch (Exception e) {
                sb.append("Gemini : ❌ ").append(e.getMessage()).append("\n");
            }
        }
        return sb.toString();
    }

    private static String groqOnce(String key, String model, String prompt) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", model);
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "user").put("content", prompt));
        body.put("messages", msgs);
        body.put("max_tokens", 120);
        body.put("temperature", 0.2);
        String res = post("https://api.groq.com/openai/v1/chat/completions",
                "Authorization", "Bearer " + key, body.toString());
        return new JSONObject(res).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content");
    }

    static volatile String lastGroqModel = "";

    /** Essaie le modele reglé; si Groq dit qu'il n'existe pas, choisit un modele dispo dans la liste de Groq. */
    private static String groq(String key, String model, String prompt) throws Exception {
        try {
            String r = groqOnce(key, model, prompt);
            lastGroqModel = model;
            return r;
        } catch (IOException e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (!m.contains("HTTP 404") && !m.contains("model_not_found") && !m.contains("HTTP 400")) throw e;
            String alt = pickGroqModel(key, model);
            if (alt == null) throw e;
            String r = groqOnce(key, alt, prompt);
            lastGroqModel = alt;
            return r;
        }
    }

    private static String pickGroqModel(String key, String not) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL("https://api.groq.com/openai/v1/models").openConnection();
        String res;
        try {
            con.setConnectTimeout(5000);
            con.setReadTimeout(8000);
            con.setRequestProperty("Authorization", "Bearer " + key);
            if (con.getResponseCode() >= 400) return null;
            res = read(con.getInputStream());
        } finally {
            con.disconnect();
        }
        JSONArray data = new JSONObject(res).getJSONArray("data");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.getJSONObject(i);
            String id = o.optString("id", "");
            String low = id.toLowerCase(Locale.ROOT);
            if (id.isEmpty() || id.equals(not) || !o.optBoolean("active", true)) continue;
            if (low.contains("whisper") || low.contains("tts") || low.contains("guard")
                    || low.contains("orpheus") || low.contains("playai") || low.contains("embed")
                    || low.contains("compound") || low.contains("safeguard")) continue;
            ids.add(id);
        }
        String[] prefer = {"instant", "20b", "8b", "scout", "gemma", "mini", "qwen", "70b", "120b"};
        for (String k : prefer) {
            for (String id : ids) if (id.toLowerCase(Locale.ROOT).contains(k)) return id;
        }
        return ids.isEmpty() ? null : ids.get(0);
    }

    private static String gemini(String key, String model, String prompt) throws Exception {
        JSONObject body = new JSONObject();
        JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
        body.put("contents", new JSONArray().put(new JSONObject().put("parts", parts)));
        body.put("generationConfig", new JSONObject().put("maxOutputTokens", 160).put("temperature", 0.2));
        String res = post("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent",
                "x-goog-api-key", key, body.toString());
        return new JSONObject(res).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
    }

    private static String post(String url, String hName, String hValue, String json) throws IOException {
        return post(url, hName, hValue, json, 8000);
    }

    private static String post(String url, String hName, String hValue, String json, int readMs) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(5000);
            con.setReadTimeout(readMs);
            con.setRequestMethod("POST");
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json");
            con.setRequestProperty(hName, hValue);
            OutputStream os = con.getOutputStream();
            os.write(json.getBytes(StandardCharsets.UTF_8));
            os.close();
            int code = con.getResponseCode();
            InputStream is = code >= 400 ? con.getErrorStream() : con.getInputStream();
            String body = read(is);
            if (code >= 400) {
                throw new IOException("HTTP " + code + " " + (body.length() > 160 ? body.substring(0, 160) : body));
            }
            return body;
        } finally {
            con.disconnect();
        }
    }

    private static String read(InputStream is) throws IOException {
        if (is == null) return "";
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }
}
