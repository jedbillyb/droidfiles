package nz.jed.adbkeeper;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Home screen widget: every holding with its move and a sparkline, from an imported Sharesies report. */
public class Chart extends AppWidgetProvider {
    static final String RANGE = "nz.jed.RANGE";
    static final String[] TABS = { "1W", "1M", "3M", "1Y", "All" };
    private static final int[] DAYS = { 7, 30, 91, 365, Integer.MAX_VALUE };
    private static final String[] SAID = { " past week", " past month", " past 3 months", " past year", " all time" };

    @Override
    public void onReceive(final Context c, Intent i) {
        if (RANGE.equals(i.getAction())) {
            Look.prefs(c).edit().putInt("t_range", i.getIntExtra("i", 2)).apply();
            final PendingResult r = goAsync();
            new Thread() {
                public void run() {
                    try {
                        draw(c);
                    } finally {
                        r.finish();
                    }
                }
            }.start();
        } else super.onReceive(c, i);
    }

    @Override
    public void onUpdate(final Context c, AppWidgetManager m, int[] ids) {
        Sync.schedule(c);
        draw(c);
        refresh(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        draw(c);
    }

    /** New prices in the background if the last ones are a couple of hours old. */
    static void refresh(final Context c) {
        if (!Holdings.due(c)) return;
        new Thread() {
            public void run() {
                if (Holdings.fetch(c)) draw(c);
            }
        }.start();
    }

    static void pin(Context c) {
        AppWidgetManager.getInstance(c).requestPinAppWidget(new ComponentName(c, Chart.class), null, null);
    }

    static synchronized void draw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : m.getAppWidgetIds(new ComponentName(c, Chart.class))) {
            Map<SizeF, RemoteViews> all = new HashMap<SizeF, RemoteViews>();
            for (SizeF s : SharesWidget.sizes(m, id)) all.put(s, views(c, s));
            m.updateAppWidget(id, all.size() == 1 ? all.values().iterator().next() : new RemoteViews(all));
        }
    }

    static RemoteViews views(Context c, SizeF size) {
        Look k = new Look(c, "t_");
        Holdings.Series s = Holdings.build(c);
        int range = Math.max(0, Math.min(4, Look.prefs(c).getInt("t_range", 2)));
        boolean any = Holdings.any(c), ready = s.day.length >= 2;

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.chart);
        k.back(v, android.R.id.background, k.bg);
        k.text(v, R.id.brand, "Holdings", k.text);
        v.setOnClickPendingIntent(android.R.id.background,
            PendingIntent.getActivity(c, 30, new Intent(c, ChartSettings.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        v.removeAllViews(R.id.holdings);

        if (!ready) {
            k.text(v, R.id.range, null, k.muted);
            k.text(v, R.id.empty, !any ? "Tap to import a Sharesies report" : "Getting prices", k.muted);
            return v;
        }
        k.text(v, R.id.empty, null, k.muted);

        // Tap the range to step through 1W, 1M, 3M, 1Y, All
        k.back(v, R.id.range, k.divider);
        k.text(v, R.id.range, TABS[range], k.text);
        v.setOnClickPendingIntent(R.id.range, PendingIntent.getBroadcast(c, 20,
            new Intent(c, Chart.class).setAction(RANGE).putExtra("i", (range + 1) % TABS.length), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        v.setContentDescription(R.id.range, "Change over" + SAID[range] + ". Tap to change.");

        int end = s.day.length - 1, to = s.day[end];
        int from = DAYS[range] == Integer.MAX_VALUE ? Integer.MIN_VALUE : to - DAYS[range];
        int fit = (int) Math.max(1, Math.floor((size.getHeight() - 50) / 28));
        int rows = Math.min(fit, s.pos.size());
        for (int i = 0; i < rows; i++) {
            Holdings.Pos p = s.pos.get(i);
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_ticker);
            k.text(r, R.id.name, p.code, k.text);
            k.text(r, R.id.value, Folio.money(p.value).replaceAll("\\.\\d\\d$", ""), k.muted);
            int a = p.day.length == 0 ? -1 : Math.max(0, index(p.day, from)), b = index(p.day, to);
            if (a >= 0 && b > a && p.close[a] > 0) {
                double rr = p.close[b] / p.close[a] - 1;
                int[] t = rr >= 0 ? Look.GAIN : Look.LOSS;
                k.text(r, R.id.rate, Folio.percentShort(rr), t);
                r.setViewVisibility(R.id.spark, View.VISIBLE);
                r.setIcon(R.id.spark, "setImageIcon", Icon.createWithBitmap(spark(c, p.close, a, b, k.light(t))),
                    Icon.createWithBitmap(spark(c, p.close, a, b, k.dark(t))));
            } else {
                k.text(r, R.id.rate, "", k.muted);
                r.setViewVisibility(R.id.spark, View.INVISIBLE);
            }
            v.addView(R.id.holdings, r);
        }
        return v;
    }

    /** The last index on or before this day, or -1. */
    private static int index(int[] days, int day) {
        int i = Arrays.binarySearch(days, day);
        return i >= 0 ? i : -i - 2;
    }

    private static Bitmap canvas(Context c, float w, float h, Canvas[] out) {
        float dp = Math.min(2.5f, c.getResources().getDisplayMetrics().density);
        Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(w * dp)), Math.max(1, Math.round(h * dp)), Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(b);
        g.scale(dp, dp);
        out[0] = g;
        return b;
    }

    private static Bitmap spark(Context c, double[] close, int a, int b, int line) {
        Canvas[] cv = new Canvas[1];
        Bitmap bm = canvas(c, 48, 16, cv);
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (int i = a; i <= b; i++) {
            low = Math.min(low, close[i]);
            high = Math.max(high, close[i]);
        }
        double span = Math.max(high - low, 1e-9);
        Path p = new Path();
        for (int i = a; i <= b; i++) {
            float x = 1 + 46f * (i - a) / Math.max(1, b - a), y = (float) (14 - 12 * (close[i] - low) / span);
            if (i == a) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
        lp.setStyle(Paint.Style.STROKE);
        lp.setStrokeWidth(1.2f);
        lp.setStrokeJoin(Paint.Join.ROUND);
        lp.setColor(line);
        cv[0].drawPath(p, lp);
        return bm;
    }

}
