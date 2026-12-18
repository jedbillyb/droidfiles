package nz.jed.adbkeeper;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The chart widget's data: trades from a Sharesies transaction report, daily closes from Yahoo, and from
 * those the whole portfolio's value in NZD for every trading day since the first trade.
 */
class Holdings {
    private static final long STALE = 2 * 3600000L;

    static class Trade {
        int day; // epoch day
        String code, sym, cur, name = "", port = "";
        double qty, price, cash; // qty signed; cash is new money in, in the trade's currency
    }

    static class Pos {
        String code, sym, cur, name;
        double qty, value; // value in NZD now
        int[] day;
        double[] close; // its own price, its own currency
    }

    static class Series {
        int[] day = new int[0];
        double[] value = new double[0], put = new double[0];
        List<Pos> pos = new ArrayList<Pos>();
        long at;
    }

    private static File trades(Context c) { return new File(c.getFilesDir(), "trades.csv"); }

    private static File prices(Context c) { return new File(c.getFilesDir(), "prices.json"); }

    static boolean any(Context c) { return trades(c).exists(); }

    static long fetched(Context c) { return Look.prefs(c).getLong("t_at", 0); }

    static boolean due(Context c) { return any(c) && (System.currentTimeMillis() - fetched(c) > STALE || !logo(c, "BTC").exists()); }

    // ---- CSV ----

    /** Saves a report if it has trades in it; returns how many. */
    static int save(Context c, String csv) throws Exception {
        int n = parse(csv).size();
        if (n == 0) return 0;
        write(trades(c), csv);
        synchronized (Holdings.class) { cache[0] = cache[1] = null; }
        return n;
    }

    static int count(Context c) {
        try {
            return any(c) ? parse(read(trades(c))).size() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    static List<Trade> parse(String csv) {
        List<List<String>> rows = cells(csv);
        List<Trade> out = new ArrayList<Trade>();
        if (rows.isEmpty()) return out;
        List<String> head = rows.get(0);
        int date = col(head, "trade date", "date"), code = col(head, "instrument code", "code", "symbol", "ticker"),
            market = col(head, "market code", "market", "exchange"), qty = col(head, "quantity", "shares", "units"),
            price = col(head, "price"), type = col(head, "transaction type", "type"), amount = col(head, "amount"),
            cur = col(head, "currency"), name = col(head, "instrument name", "investment name"), port = col(head, "portfolio");
        if (col(head, "ending shareholding") >= 0) return report(rows);
        if (date < 0 || code < 0 || qty < 0) return out;
        for (List<String> r : rows.subList(1, rows.size())) {
            try {
                String t = get(r, type).toLowerCase(Locale.ROOT);
                double q = Math.abs(Folio.number(get(r, qty)));
                if (Double.isNaN(q) || q == 0) continue;
                int sign;
                boolean money;
                if (type < 0) {
                    sign = Folio.number(get(r, qty)) < 0 ? -1 : 1;
                    money = true;
                } else if (t.contains("sell")) {
                    sign = -1;
                    money = true;
                } else if (t.contains("buy")) {
                    sign = 1;
                    money = true;
                } else if (t.contains("drp") || t.contains("reinvest") || t.contains("transfer in") || t.contains("bonus")) {
                    sign = 1;
                    money = false;
                } else if (t.contains("transfer out")) {
                    sign = -1;
                    money = false;
                } else continue;
                Trade x = new Trade();
                x.day = (int) day(get(r, date)).toEpochDay();
                x.code = get(r, code).trim().toUpperCase(Locale.ROOT);
                String m = get(r, market).trim().toUpperCase(Locale.ROOT);
                x.sym = yahoo(x.code, m);
                x.cur = get(r, cur).trim().toUpperCase(Locale.ROOT);
                if (x.cur.length() != 3) x.cur = m.equals("ASX") ? "AUD" : x.sym.endsWith(".NZ") || m.isEmpty() ? "NZD" : "USD";
                x.name = get(r, name).trim();
                x.port = get(r, port).trim();
                x.qty = sign * q;
                x.price = Folio.number(get(r, price));
                double a = Math.abs(Folio.number(get(r, amount)));
                if (Double.isNaN(x.price) || x.price <= 0) x.price = Double.isNaN(a) ? 0 : a / q;
                x.cash = !money ? 0 : sign * (Double.isNaN(a) || a == 0 ? q * x.price : a);
                if (x.code.isEmpty()) continue;
                out.add(x);
            } catch (Exception e) {
                // a line we don't understand
            }
        }
        Collections.sort(out, new Comparator<Trade>() {
            public int compare(Trade a, Trade b) { return a.day - b.day; }
        });
        return out;
    }

    /** A Sharesies holdings report has no trade dates: chart what is held now, as if held for the past year. */
    private static List<Trade> report(List<List<String>> rows) {
        List<String> head = rows.get(0);
        int code = col(head, "investment ticker symbol", "ticker"), market = col(head, "exchange"), cur = col(head, "currency"),
            qty = col(head, "ending shareholding"), end = col(head, "ending share price"), worth = col(head, "ending investment dollar value"),
            in = col(head, "dollar value of shares purchased"), out = col(head, "dollar value of shares sold"),
            name = col(head, "investment name"), port = col(head, "portfolio");
        Map<String, Trade> by = new LinkedHashMap<String, Trade>();
        int day = (int) LocalDate.now().minusDays(400).toEpochDay();
        for (List<String> r : rows.subList(1, rows.size())) {
            double q = Folio.number(get(r, qty));
            String c = get(r, code).trim().toUpperCase(Locale.ROOT);
            if (Double.isNaN(q) || q <= 0 || c.isEmpty()) continue;
            String m = get(r, market).trim().toUpperCase(Locale.ROOT);
            String pf = get(r, port).trim();
            Trade x = by.get(c + "|" + m + "|" + pf);
            if (x == null) {
                x = new Trade();
                x.day = day;
                x.code = c;
                x.name = get(r, name).trim();
                x.port = pf;
                x.sym = yahoo(c, m);
                x.cur = get(r, cur).trim().toUpperCase(Locale.ROOT);
                if (x.cur.length() != 3) x.cur = x.sym != null && x.sym.endsWith(".NZ") ? "NZD" : "USD";
                by.put(c + "|" + m + "|" + pf, x);
            }
            double put = Folio.number(get(r, in)) - Folio.number(get(r, out));
            x.qty += q;
            x.cash += Double.isNaN(put) ? 0 : Math.max(0, put);
            double p = Folio.number(get(r, end));
            x.price = !Double.isNaN(p) && p > 0 ? p : Folio.number(get(r, worth)) / q;
        }
        return new ArrayList<Trade>(by.values());
    }

    private static String yahoo(String code, String market) {
        if (market.equals("NZX")) return code + ".NZ";
        if (market.equals("ASX")) return code + ".AX";
        if (market.isEmpty() || market.contains("FUND")) return null;
        return code.replace('.', '-');
    }

    private static LocalDate day(String s) {
        s = s.trim();
        if (s.matches("\\d{4}-\\d{2}-\\d{2}.*")) return LocalDate.parse(s.substring(0, 10));
        String[] p = s.split("[/ .]");
        int y = Integer.parseInt(p[2]);
        return LocalDate.of(y < 100 ? 2000 + y : y, Integer.parseInt(p[1]), Integer.parseInt(p[0]));
    }

    private static int col(List<String> head, String... names) {
        for (String n : names)
            for (int i = 0; i < head.size(); i++) if (head.get(i).trim().toLowerCase(Locale.ROOT).equals(n)) return i;
        for (String n : names)
            for (int i = 0; i < head.size(); i++) if (head.get(i).toLowerCase(Locale.ROOT).contains(n)) return i;
        return -1;
    }

    private static String get(List<String> r, int i) { return i < 0 || i >= r.size() ? "" : r.get(i); }

    private static List<List<String>> cells(String csv) {
        List<List<String>> rows = new ArrayList<List<String>>();
        List<String> row = new ArrayList<String>();
        StringBuilder b = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < csv.length(); i++) {
            char ch = csv.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
                    b.append('"');
                    i++;
                } else if (ch == '"') quoted = false;
                else b.append(ch);
            } else if (ch == '"') quoted = true;
            else if (ch == ',') {
                row.add(b.toString());
                b.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
                row.add(b.toString());
                b.setLength(0);
                if (row.size() > 1) rows.add(row);
                row = new ArrayList<String>();
            } else if (ch != '﻿') b.append(ch);
        }
        row.add(b.toString());
        if (row.size() > 1) rows.add(row);
        return rows;
    }

    // ---- Prices ----

    /** Daily closes for every share ever held, and the exchange rates to NZD. Returns false if offline. */
    static synchronized boolean fetch(Context c) {
        List<Trade> list;
        try {
            list = parse(read(trades(c)));
        } catch (Exception e) {
            return false;
        }
        if (list.isEmpty()) return false;
        long from = (list.get(0).day - 10) * 86400L, to = System.currentTimeMillis() / 1000 + 86400;
        Map<String, Boolean> want = new LinkedHashMap<String, Boolean>();
        for (Trade t : list) {
            if (t.sym != null) want.put(t.sym, true);
            if (!t.cur.equals("NZD")) want.put(t.cur + "NZD=X", true);
        }
        want.put(BTC, true);
        JSONObject all = new JSONObject();
        try {
            if (prices(c).exists()) all = new JSONObject(read(prices(c)));
        } catch (Exception e) {
            // start again
        }
        boolean ok = false;
        for (String s : want.keySet()) {
            try {
                JSONObject r = new JSONObject(get("https://query1.finance.yahoo.com/v8/finance/chart/" + URLEncoder.encode(s, "UTF-8")
                    + "?interval=1d&period1=" + from + "&period2=" + to))
                    .getJSONObject("chart").getJSONArray("result").getJSONObject(0);
                JSONObject meta = r.getJSONObject("meta");
                long off = meta.optLong("gmtoffset", 0);
                JSONArray ts = r.getJSONArray("timestamp"), cl = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0).getJSONArray("close");
                JSONArray d = new JSONArray(), v = new JSONArray();
                int last = Integer.MIN_VALUE;
                for (int i = 0; i < ts.length(); i++) {
                    if (cl.isNull(i)) continue;
                    int day = (int) Math.floorDiv(ts.getLong(i) + off, 86400L);
                    double p = cl.getDouble(i);
                    if (meta.optString("currency").equals("GBp")) p /= 100;
                    if (day == last) v.put(v.length() - 1, p);
                    else {
                        d.put(day);
                        v.put(p);
                    }
                    last = day;
                }
                String cur = meta.optString("currency", "").toUpperCase(Locale.ROOT);
                all.put(s, new JSONObject().put("cur", cur).put("d", d).put("c", v)
                    .put("name", meta.optString("shortName", meta.optString("longName", "")).trim()));
                ok = true;
            } catch (Exception e) {
                // unknown to Yahoo (a managed fund) or offline: the trade prices fill in
            }
        }
        if (!ok) return false;
        logos(c, list);
        try {
            write(prices(c), all.toString());
        } catch (Exception e) {
            return false;
        }
        Look.prefs(c).edit().putLong("t_at", System.currentTimeMillis()).apply();
        synchronized (Holdings.class) { cache[0] = cache[1] = null; }
        return true;
    }

    /** Company logos for US listings, once each. Others get a letter. */
    private static void logos(Context c, List<Trade> list) {
        list = new ArrayList<Trade>(list);
        Trade btc = new Trade();
        btc.code = "BTC";
        btc.sym = "BTCUSD";
        list.add(btc);
        for (Trade t : list) {
            if (t.sym == null || t.sym.contains(".")) continue;
            File f = logo(c, t.code);
            if (f.exists()) continue;
            try {
                f.getParentFile().mkdirs();
                HttpURLConnection con = (HttpURLConnection) new URL("https://financialmodelingprep.com/image-stock/"
                    + URLEncoder.encode(t.sym, "UTF-8") + ".png").openConnection();
                try {
                    con.setConnectTimeout(8000);
                    con.setReadTimeout(15000);
                    con.setRequestProperty("User-Agent", "Mozilla/5.0");
                    if (con.getResponseCode() != 200) continue;
                    android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeStream(con.getInputStream());
                    if (b == null) continue;
                    android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(b, 96, 96, true);
                    FileOutputStream o = new FileOutputStream(f);
                    try {
                        s.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
                    } finally {
                        o.close();
                    }
                } finally {
                    con.disconnect();
                }
            } catch (Exception e) {
                // a letter will do
            }
        }
    }

    private static String get(String u) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        try {
            con.setConnectTimeout(8000);
            con.setReadTimeout(15000);
            con.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            return slurp(con.getInputStream());
        } finally {
            con.disconnect();
        }
    }

    // ---- The series ----

    private static final Series[] cache = new Series[2];
    private static final long[] cacheAt = new long[2];

    /** The portfolios named in the report, in order. */
    static List<String> portfolios(Context c) {
        List<String> out = new ArrayList<String>();
        try {
            if (any(c)) for (Trade t : parse(read(trades(c)))) if (!t.port.isEmpty() && !out.contains(t.port)) out.add(t.port);
        } catch (Exception e) {
            // none
        }
        return out;
    }

    static String portKey(String port) { return "t_port_" + port.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_"); }

    /** High-growth is left off unless turned on: it has its own Sharesies widget. */
    static boolean shown(Context c, String port) {
        return port.isEmpty() || Look.prefs(c).getBoolean(portKey(port), !port.toLowerCase(Locale.ROOT).contains("high-growth"));
    }

    static final String BTC = "BTC-NZD";

    /** A holding that isn't in the report, valued from elsewhere, with its price history from Yahoo. */
    static Pos extra(Context c, String code, String name, String sym, double value) {
        Pos p = new Pos();
        p.code = code;
        p.name = name;
        p.sym = sym;
        p.cur = "NZD";
        p.value = value;
        p.day = new int[0];
        p.close = new double[0];
        try {
            JSONObject o = new JSONObject(read(prices(c))).optJSONObject(sym);
            if (o != null) {
                Line l = new Line(o);
                p.day = l.d;
                p.close = l.c;
            }
        } catch (Exception e) {
            // no history, no move
        }
        return p;
    }

    static File logo(Context c, String code) { return new File(new File(c.getFilesDir(), "logos"), code.replaceAll("[^A-Za-z0-9.-]", "") + ".png"); }

    static synchronized void forget() { cache[0] = cache[1] = null; }

    static Series build(Context c) { return build(c, true); }

    /** Filtered leaves off the portfolios turned off in the widget settings. */
    static synchronized Series build(Context c, boolean filtered) {
        File tf = trades(c), pf = prices(c);
        StringBuilder on = new StringBuilder();
        if (filtered) for (Map.Entry<String, ?> e : new java.util.TreeMap<String, Object>(Look.prefs(c).getAll()).entrySet())
            if (e.getKey().startsWith("t_port_")) on.append(e.getKey()).append(e.getValue());
        long stamp = tf.lastModified() * 31 + pf.lastModified() + on.toString().hashCode() * 7L + (filtered ? 1 : 0);
        int slot = filtered ? 1 : 0;
        if (cache[slot] != null && cacheAt[slot] == stamp) return cache[slot];
        Series out = new Series();
        try {
            List<Trade> all = new ArrayList<Trade>();
            if (tf.exists()) for (Trade t : parse(read(tf))) if (!filtered || shown(c, t.port)) all.add(t);
            if (tf.exists()) out = build(all, pf.exists() ? new JSONObject(read(pf)) : new JSONObject());
        } catch (Exception e) {
            out = new Series();
        }
        out.at = fetched(c);
        cache[slot] = out;
        cacheAt[slot] = stamp;
        return out;
    }

    private static class Line {
        int[] d;
        double[] c;
        String cur, name;

        Line(JSONObject o) {
            JSONArray a = o.optJSONArray("d"), b = o.optJSONArray("c");
            int n = Math.min(a.length(), b.length());
            d = new int[n];
            c = new double[n];
            for (int i = 0; i < n; i++) {
                d[i] = a.optInt(i);
                c[i] = b.optDouble(i);
            }
            cur = o.optString("cur", "");
            name = o.optString("name", "");
        }

        /** The last close on or before this day, or NaN. */
        double at(int day) {
            int i = Arrays.binarySearch(d, day);
            if (i < 0) i = -i - 2;
            return i < 0 ? Double.NaN : c[i];
        }
    }

    private static Series build(List<Trade> trades, JSONObject p) {
        Series out = new Series();
        if (trades.isEmpty()) return out;
        Map<String, Line> lines = new LinkedHashMap<String, Line>();
        java.util.Iterator<String> keys = p.keys();
        while (keys.hasNext()) {
            String s = keys.next();
            JSONObject o = p.optJSONObject(s);
            if (o != null) lines.put(s, new Line(o));
        }
        // Each share by its code, with its trades in order
        Map<String, List<Trade>> by = new LinkedHashMap<String, List<Trade>>();
        for (Trade t : trades) {
            List<Trade> l = by.get(t.code);
            if (l == null) by.put(t.code, l = new ArrayList<Trade>());
            l.add(t);
        }
        int first = trades.get(0).day, today = (int) LocalDate.now().toEpochDay();
        TreeSet<Integer> days = new TreeSet<Integer>();
        for (Trade t : trades) days.add(t.day);
        for (List<Trade> l : by.values()) {
            Line ln = l.get(0).sym == null ? null : lines.get(l.get(0).sym);
            if (ln != null) for (int d : ln.d) if (d >= first && d <= today) days.add(d);
        }
        int n = days.size();
        out.day = new int[n];
        out.value = new double[n];
        out.put = new double[n];
        int i = 0;
        for (int d : days) out.day[i++] = d;

        for (List<Trade> l : by.values()) {
            Trade t0 = l.get(0);
            Line ln = t0.sym == null ? null : lines.get(t0.sym);
            String cur = ln != null && ln.cur.length() == 3 ? ln.cur : t0.cur;
            Line fx = cur.equals("NZD") ? null : lines.get(cur + "NZD=X");
            double qty = 0, lastTrade = 0;
            int k = 0;
            for (i = 0; i < n; i++) {
                int d = out.day[i];
                for (; k < l.size() && l.get(k).day <= d; k++) {
                    Trade t = l.get(k);
                    qty += t.qty;
                    if (t.price > 0) lastTrade = t.price;
                    double r = fx == null ? 1 : rate(fx, t.day);
                    out.put[i] += t.cash * r;
                }
                if (Math.abs(qty) < 1e-9) continue;
                double price = ln == null ? Double.NaN : ln.at(d);
                if (Double.isNaN(price)) price = lastTrade;
                out.value[i] += qty * price * (fx == null ? 1 : rate(fx, d));
            }
            if (qty > 1e-6) {
                Pos ps = new Pos();
                ps.code = t0.code;
                ps.name = !t0.name.isEmpty() ? t0.name : ln != null ? ln.name : "";
                ps.sym = t0.sym;
                ps.cur = cur;
                ps.qty = qty;
                ps.value = n == 0 ? 0 : qty * (ln == null || Double.isNaN(ln.at(today)) ? lastTrade : ln.at(today)) * (fx == null ? 1 : rate(fx, today));
                if (ln != null) {
                    ps.day = ln.d;
                    ps.close = ln.c;
                } else {
                    ps.day = new int[0];
                    ps.close = new double[0];
                }
                out.pos.add(ps);
            }
        }
        for (i = 1; i < n; i++) out.put[i] += out.put[i - 1];
        Collections.sort(out.pos, new Comparator<Pos>() {
            public int compare(Pos a, Pos b) { return Double.compare(b.value, a.value); }
        });
        return out;
    }

    private static double rate(Line fx, int day) {
        double r = fx.at(day);
        if (Double.isNaN(r) && fx.c.length > 0) r = fx.c[0];
        return Double.isNaN(r) ? 1 : r;
    }

    // ---- Files ----

    static String read(File f) throws Exception {
        return slurp(new FileInputStream(f));
    }

    static String slurp(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int r; (r = in.read(buf)) > 0; ) o.write(buf, 0, r);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }

    private static void write(File f, String s) throws Exception {
        File tmp = new File(f.getPath() + ".new");
        FileOutputStream o = new FileOutputStream(tmp);
        try {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        } finally {
            o.close();
        }
        if (!tmp.renameTo(f)) throw new Exception("rename");
    }

    static String when(long at) {
        if (at <= 0) return null;
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault());
        String s = t.format(DateTimeFormatter.ofPattern("h:mma", Locale.ENGLISH)).toLowerCase(Locale.ROOT);
        if (!t.toLocalDate().equals(LocalDate.now())) s = t.format(DateTimeFormatter.ofPattern("EEE ", Locale.ENGLISH)) + s;
        return s;
    }
}
