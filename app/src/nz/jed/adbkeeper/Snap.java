package nz.jed.adbkeeper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** Talks to Iris on the server, which flips Snapchat's location appops over adb. Blocking. */
class Snap {
    /** q: "" for status, "show" or "hide". Returns "hidden", "visible" or "error". */
    static String call(String q) {
        try {
            String u = "http://10.0.2.1:8765/snap?t=" + Secret.TOKEN + (q.isEmpty() ? "" : "&set=" + q);
            HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
            con.setConnectTimeout(5000);
            con.setReadTimeout(25000);
            BufferedReader br = new BufferedReader(new InputStreamReader(con.getInputStream()));
            String r = br.readLine();
            br.close();
            if ("hidden".equals(r) || "visible".equals(r)) return r;
        } catch (Exception ignored) { }
        return "error";
    }
}
