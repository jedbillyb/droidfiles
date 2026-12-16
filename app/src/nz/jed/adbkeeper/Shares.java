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

    /** One portfolio as last read. value and change are null if its widget had no numbers on it. */
    static class Row {
        int id;
        String name, value, change, message, updated;
        long at;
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

    static void remove(Context c, int id) {
        List<Integer> l = ids(c);
        l.remove(Integer.valueOf(id));
        save(c, l);
        prefs(c).edit().remove("text" + id).remove("name" + id).remove("seen" + id).remove("at" + id).apply();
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
            // Shape only: amounts never go in the log
            Log.i("JedTools", "shares " + id + (broken ? " broken" : "") + ": " + s.toString().replaceAll("\\d+", "9").replace("\n", " | "));
            if (broken || l.isEmpty()) return;
            SharedPreferences p = prefs(c);
            if (s.toString().equals(p.getString("text" + id, null))) return;
            SharedPreferences.Editor e = p.edit().putString("text" + id, s.toString()).putLong("at" + id, System.currentTimeMillis());
            String name = parse(s.toString()).name;
            if (name != null) e.putString("seen" + id, name);
            e.apply();
            SharesWidget.draw(c);
        }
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
        for (int id : ids(c)) {
            Row r = parse(p.getString("text" + id, ""));
            r.id = id;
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
