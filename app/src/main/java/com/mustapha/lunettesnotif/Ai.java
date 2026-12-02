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

/** Resume d'un message par une API gratuite: Groq d'abord, Gemini en secours. */
final class Ai {
    private Ai() {}

    static boolean available(Context c) {
        return !Prefs.groqKey(c).isEmpty() || !Prefs.geminiKey(c).isEmpty();
    }

    /** Retourne le resume, ou null (les raisons de l'echec sont ajoutees a err). */
    static String summarize(Context c, String app, String sender, String text, StringBuilder err) {
        if (text.length() > 1500) text = text.substring(0, 1500);
        String prompt = "Résume en une seule phrase très courte en français (20 mots maximum), "
                + "à lire à voix haute, le message suivant. Va droit à l'essentiel, sans guillemets, "
                + "sans introduction. Si c'est une question ou une demande, dis-le.\n\n"
                + "Appli : " + app + "\nExpéditeur : " + sender + "\nMessage : " + text;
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
        if (out == null) return null;
        out = out.replaceAll("[\"«»\\n\\r]+", " ").replaceAll("\\s+", " ").trim();
        if (out.length() > 220) out = out.substring(0, 220);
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
                sb.append("Groq : ✅ OK\n");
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

    private static String groq(String key, String model, String prompt) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", model);
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "user").put("content", prompt));
        body.put("messages", msgs);
        body.put("max_tokens", 90);
        body.put("temperature", 0.2);
        String res = post("https://api.groq.com/openai/v1/chat/completions",
                "Authorization", "Bearer " + key, body.toString());
        return new JSONObject(res).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content");
    }

    private static String gemini(String key, String model, String prompt) throws Exception {
        JSONObject body = new JSONObject();
        JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
        body.put("contents", new JSONArray().put(new JSONObject().put("parts", parts)));
        body.put("generationConfig", new JSONObject().put("maxOutputTokens", 120).put("temperature", 0.2));
        String res = post("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent",
                "x-goog-api-key", key, body.toString());
        return new JSONObject(res).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
    }

    private static String post(String url, String hName, String hValue, String json) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(5000);
            con.setReadTimeout(8000);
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
