package nz.jed.adbkeeper;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Hosts one official Sharesies widget per portfolio, out of sight, the way a home screen would,
 * and reads the text off them. No login and no Sharesies API: only what those widgets show.
 */
class Shares {
    static final String PKG = "nz.sharesies.app";
    static final ComponentName LARGE = new ComponentName(PKG, "nz.sharesies.feature.widget.SharesiesLargeWidgetReceiver");
    private static final int SIZE = 180; // dp, roughly 2x2

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final List<View> live = new ArrayList<View>();
    private static AppWidgetHost host;

    /** One portfolio as last read. value and change are the last numbers seen, message is any error since. */
    static class Row {
        int id;
        String name, value, change, message, updated;
        long at;
        Folio.Item sum;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("shares", 0); }

    static AppWidgetHost host(Context c) {
        if (host == null) {
            host = new AppWidgetHost(c.getApplicationContext(), 7) {
                @Override
                protected AppWidgetHostView onCreateView(Context x, int id, AppWidgetProviderInfo p) { return new Hidden(x); }
            };
        }
        return host;
    }

    static Bundle size() {
        Bundle b = new Bundle();
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, SIZE);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, SIZE);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, SIZE);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, SIZE);
        return b;
    }

    static List<Integer> ids(Context c) {
        List<Integer> l = new ArrayList<Integer>();
        for (String s : prefs(c).getString("ids", "").split(",")) if (!s.isEmpty()) l.add(Integer.parseInt(s));
        return l;
    }

    static void add(Context c, int id) {
        List<Integer> l = ids(c);
        if (!l.contains(id)) l.add(id);
        save(c, l);
        refresh(c);
    }

    /** Whether a portfolio is on the widget and in its total. */
    static void count(Context c, int id, boolean yes) {
        prefs(c).edit().putBoolean("skip" + id, !yes).apply();
        SharesWidget.draw(c);
    }

    static void remove(Context c, int id) {
        List<Integer> l = ids(c);
        l.remove(Integer.valueOf(id));
        save(c, l);
        SharedPreferences.Editor e = prefs(c).edit();
        for (String k : new String[] { "text", "error", "name", "seen", "at", "skip", "day", "first", "base", "gain" }) e.remove(k + id);
        e.apply();
        host(c).deleteAppWidgetId(id);
        SharesWidget.draw(c);
    }

    private static void save(Context c, List<Integer> l) {
        StringBuilder s = new StringBuilder();
        for (int i : l) s.append(s.length() > 0 ? "," : "").append(i);
        prefs(c).edit().putString("ids", s.toString()).apply();
    }

    /** Listens for updates and reads whatever the widgets show right now. Any thread. */
    static void refresh(final Context any) {
        final Context c = any.getApplicationContext() == null ? any : any.getApplicationContext();
        main.post(new Runnable() {
            public void run() {
                List<Integer> ids = ids(c);
                if (ids.isEmpty()) return;
                prefs(c).edit().putLong("asked", System.currentTimeMillis()).apply();
                try {
                    AppWidgetHost h = host(c);
                    h.startListening();
                    live.clear();
                    for (int id : ids) {
                        AppWidgetProviderInfo p = AppWidgetManager.getInstance(c).getAppWidgetInfo(id);
                        if (p == null) { Log.i("JedTools", "shares: widget " + id + " not bound"); continue; }
                        live.add(h.createView(c, id, p));
                    }
                } catch (RuntimeException e) {
                    Log.w("JedTools", "shares: " + e);
                }
            }
        });
    }

    /** Never attached to a window. Reads itself each time Sharesies sends an update. */
    private static class Hidden extends AppWidgetHostView {
        boolean broken;
        final Runnable read = new Runnable() { public void run() { read(); } };

        Hidden(Context c) { super(c); }

        @Override
        protected View getErrorView() {
            broken = true;
            return new View(getContext());
        }

        @Override
        public void updateAppWidget(RemoteViews v) {
            broken = false;
            super.updateAppWidget(v);
            main.removeCallbacks(read);
            main.postDelayed(read, 300);
        }

        void read() {
            Context c = getContext();
            int id = getAppWidgetId();
            if (!ids(c).contains(id)) return;
            int px = (int) (SIZE * getResources().getDisplayMetrics().density);
            List<String> l = new ArrayList<String>();
            try {
                int m = MeasureSpec.makeMeasureSpec(px, MeasureSpec.EXACTLY);
                measure(m, m);
                layout(0, 0, px, px);
                text(this, l);
            } catch (RuntimeException e) {
                Log.w("JedTools", "shares: read " + e);
            }
            StringBuilder s = new StringBuilder();
            for (String t : l) s.append(s.length() > 0 ? "\n" : "").append(t);
            // Shape and update time only: amounts never go in the log
            Log.i("JedTools", "shares " + id + (broken ? " broken" : "") + ": " + s.toString().replaceAll("(?m)^(?!Updated)(.*)$", "$1\u0000").replaceAll("\\d+(?=[^\n]*\u0000)", "9").replace("\u0000", "").replace("\n", " | "));
            if (broken || l.isEmpty()) return;
            store(c, id, s.toString());
            Trend.log(c, rows(c));
            SharesWidget.draw(c);
        }
    }

    /** Whether the refresh time picked in the widget's settings has passed (checked every 15 minutes). */
    static boolean due(Context c) {
        return System.currentTimeMillis() - prefs(c).getLong("asked", 0) > (Look.prefs(c).getInt("s_every", 30) - 3) * 60000L;
    }

    private static synchronized void store(Context c, int id, String text) {
        SharedPreferences p = prefs(c);
        Row now = parse(text);
        if (now.message != null) {
            // Keep the last numbers and say what is wrong
            p.edit().putString("error" + id, now.message).apply();
            return;
        }
        SharedPreferences.Editor e = p.edit().remove("error" + id);
        if (!text.equals(p.getString("text" + id, null))) {
            roll(c);
            String seen = p.getString("seen" + id, null);
            if (seen != null && now.name != null && !seen.equals(now.name)) // now a different portfolio
                e.remove("day" + id).remove("first" + id).remove("base" + id).remove("gain" + id);
            e.putString("text" + id, text).putLong("at" + id, System.currentTimeMillis());
            if (now.name != null) e.putString("seen" + id, now.name);
        }
        e.apply();
        roll(c);
    }

    /** On the first look of each day, remembers where every portfolio stood. */
    static synchronized void roll(Context c) {
        SharedPreferences p = prefs(c);
        String today = LocalDate.now().toString();
        SharedPreferences.Editor e = p.edit();
        for (int id : ids(c)) {
            if (today.equals(p.getString("day" + id, null))) continue;
            Row r = parse(p.getString("text" + id, ""));
            Folio.Item i = Folio.item(r.value, r.change);
            if (Double.isNaN(i.value)) continue;
            e.putString("day" + id, today).putString("base" + id, "" + i.value).putString("gain" + id, "" + i.gain);
        }
        e.apply();
    }

    private static void text(View v, List<String> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        CharSequence t = v instanceof TextView ? ((TextView) v).getText()
            : v instanceof ImageView && v.getContentDescription() != null ? "[" + v.getContentDescription() + "]" : null;
        if (t != null && t.toString().trim().length() > 0) out.add(t.toString().trim().replace('\n', ' '));
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) text(g.getChildAt(i), out);
        }
    }

    static List<Row> rows(Context c) {
        List<Row> l = new ArrayList<Row>();
        SharedPreferences p = prefs(c);
        String today = LocalDate.now().toString();
        for (int id : ids(c)) {
            String text = p.getString("text" + id, "");
            Row r = parse(text);
            r.id = id;
            r.message = p.getString("error" + id, r.message);
            r.sum = Folio.item(r.value, r.change);
            // Spend is a plain balance, not an investment, so it starts hidden
            r.sum.counted = !p.getBoolean("skip" + id, text.contains("\nBalance\n"));
            // Counted from the day's first reading, so the day a portfolio is added starts near zero
            if (today.equals(p.getString("day" + id, null)))
                Folio.since(r.sum, Double.parseDouble(p.getString("base" + id, "NaN")), Double.parseDouble(p.getString("gain" + id, "NaN")));
            r.at = p.getLong("at" + id, 0);
            // A name typed in, then the one on the widget, then the last one seen there
            r.name = p.getString("name" + id, r.name != null ? r.name : p.getString("seen" + id, "Portfolio " + (l.size() + 1)));
            l.add(r);
        }
        return l;
    }

    /**
     * The widget reads: profile, portfolio, "Estimated value", $, "Simple return", %, "Updated 5:20".
     * Without numbers it is an error, and the longest text is the one that explains it.
     */
    static Row parse(String text) {
        Row r = new Row();
        List<String> before = new ArrayList<String>();
        String longest = "";
        for (String s : text.split("\n")) {
            if (s.isEmpty() || s.startsWith("[")) continue;
            boolean digit = s.matches(".*\\d.*");
            if (digit && s.contains("%")) { if (r.change == null) r.change = s; }
            else if (digit && s.contains("$")) { if (r.value == null) r.value = s; }
            else if (digit && s.startsWith("Updated")) r.updated = s;
            else if (r.value == null && r.change == null) {
                before.add(s);
                if (s.length() > longest.length()) longest = s;
            }
        }
        if (r.value == null && r.change == null) r.message = longest.isEmpty() ? "Waiting for Sharesies" : longest;
        else if (before.size() > 1) r.name = before.get(before.size() > 2 ? 1 : 0);
        return r;
    }
}
