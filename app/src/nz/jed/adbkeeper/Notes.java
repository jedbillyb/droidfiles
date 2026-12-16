package nz.jed.adbkeeper;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The shared to-do list (noted). Keeps a copy on the phone plus a queue of changes made here,
 * so ticking and adding work offline and get sent on the next sync.
 */
class Notes {
    static final String API = "https://server.jedbillyb.com/notes/api/";
    private static final Pattern LINE = Pattern.compile("^(\\s*[-*] \\[)([ xX])(\\] )(.*?)\\s*$");
    private static final Object NET = new Object(), DATA = new Object();

    static class Item {
        String raw;
        boolean done;
        /** Markdown links shown as just their text. */
        String label() { return raw.replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1"); }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("notes", 0); }

    static List<Item> items(Context c) {
        String text;
        JSONArray ops;
        synchronized (DATA) {
            text = prefs(c).getString("text", "");
            ops = array(prefs(c).getString("ops", "[]"));
        }
        for (int i = 0; i < ops.length(); i++) text = apply(text, ops.optJSONObject(i));
        List<Item> out = new ArrayList<Item>();
        for (String l : text.split("\n")) {
            Matcher m = LINE.matcher(l);
            if (!m.matches() || m.group(4).isEmpty()) continue;
            Item it = new Item();
            it.raw = m.group(4);
            it.done = !m.group(2).equals(" ");
            out.add(it);
        }
        return out;
    }

    static boolean loaded(Context c) { return prefs(c).contains("text"); }
    static boolean failed(Context c) { return prefs(c).getBoolean("failed", false); }

    static void add(Context c, String text) {
        text = text.replaceAll("\\s+", " ").trim();
        if (!text.isEmpty()) queue(c, "add", text);
    }

    static void set(Context c, String raw, boolean done) {
        queue(c, done ? "tick" : "untick", raw);
    }

    private static void queue(Context c, String op, String text) {
        synchronized (DATA) {
            JSONArray ops = array(prefs(c).getString("ops", "[]"));
            try {
                ops.put(new JSONObject().put("op", op).put("text", text));
            } catch (JSONException ignored) { }
            prefs(c).edit().putString("ops", ops.toString()).commit();
        }
    }

    private static JSONArray array(String s) {
        try { return new JSONArray(s); } catch (JSONException e) { return new JSONArray(); }
    }

    /** One change on the note text. Only ever touches the matching line. */
    static String apply(String text, JSONObject o) {
        String op = o.optString("op"), want = o.optString("text");
        if (op.equals("add")) {
            if (find(text, want, false) >= 0) return text;
            return text + (text.isEmpty() || text.endsWith("\n") ? "" : "\n") + "- [ ] " + want + "\n";
        }
        boolean done = op.equals("tick");
        int i = find(text, want, !done);
        if (i < 0) return text;
        String[] lines = text.split("\n", -1);
        Matcher m = LINE.matcher(lines[i]);
        m.matches();
        lines[i] = m.group(1) + (done ? "x" : " ") + m.group(3) + m.group(4);
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < lines.length; k++) b.append(k > 0 ? "\n" : "").append(lines[k]);
        return b.toString();
    }

    private static int find(String text, String raw, boolean done) {
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            Matcher m = LINE.matcher(lines[i]);
            if (m.matches() && m.group(4).equals(raw) && m.group(2).equals(" ") != done) return i;
        }
        return -1;
    }

    /** Sends queued changes, then fetches the list. Blocking. */
    static boolean sync(Context c) {
        synchronized (NET) {
            try {
                String text = call("GET", "note", null);
                while (true) {
                    JSONObject o;
                    synchronized (DATA) { o = array(prefs(c).getString("ops", "[]")).optJSONObject(0); }
                    if (o == null) break;
                    String next = apply(text, o);
                    if (!next.equals(text)) {
                        text = o.optString("op").equals("add")
                            ? call("POST", "append", "- [ ] " + o.optString("text"))
                            : call("PUT", "note", next);
                    }
                    synchronized (DATA) {
                        JSONArray ops = array(prefs(c).getString("ops", "[]"));
                        ops.remove(0);
                        prefs(c).edit().putString("text", text).putString("ops", ops.toString()).commit();
                    }
                }
                prefs(c).edit().putString("text", text).putBoolean("failed", false).commit();
                return true;
            } catch (Exception e) {
                android.util.Log.w("JedTools", "notes sync: " + e);
                prefs(c).edit().putBoolean("failed", true).commit();
                return false;
            }
        }
    }

    private static String call(String method, String path, String text) throws IOException, JSONException {
        HttpURLConnection con = (HttpURLConnection) new URL(API + path).openConnection();
        try {
            con.setConnectTimeout(5000);
            con.setReadTimeout(8000);
            con.setRequestMethod(method);
            con.setRequestProperty("Authorization", "Bearer " + Secret.NOTED);
            if (text != null) {
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", "application/json");
                con.getOutputStream().write(new JSONObject().put("text", text).toString().getBytes("UTF-8"));
            }
            if (con.getResponseCode() != 200) throw new IOException("HTTP " + con.getResponseCode());
            InputStream in = con.getInputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return new JSONObject(b.toString("UTF-8")).getString("text");
        } finally {
            con.disconnect();
        }
    }
}
