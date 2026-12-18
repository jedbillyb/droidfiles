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

/** Home screen widget: the whole portfolio as a price chart, from an imported Sharesies transaction report. */
public class Chart extends AppWidgetProvider {
    static final String RANGE = "nz.jed.RANGE";
    static final String[] TABS = { "1W", "1M", "3M", "1Y", "All" };
    private static final int[] DAYS = { 7, 30, 91, 365, Integer.MAX_VALUE };
    private static final String[] SAID = { " past week", " past month", " past 3 months", " past year", " all time" };
    private static final int[] TAB_IDS = { R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4 };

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
        k.text(v, R.id.brand, "Portfolio", k.text);
        String when = Holdings.when(s.at);
        k.text(v, R.id.updated, !any ? "Tap to import" : when == null ? "Loading" : when, k.muted);
        v.setOnClickPendingIntent(android.R.id.background,
            PendingIntent.getActivity(c, 30, new Intent(c, ChartSettings.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        if (!ready) {
            k.text(v, R.id.total, null, k.text);
            k.text(v, R.id.currency, null, k.muted);
            k.text(v, R.id.change, null, k.text);
            k.text(v, R.id.range, !any ? "Import a Sharesies transaction report" : "Getting prices", k.muted);
            v.setViewVisibility(R.id.chart, View.INVISIBLE);
            v.setViewVisibility(R.id.tabs, View.GONE);
            v.setViewVisibility(R.id.holdings, View.GONE);
            return v;
        }

        int n = s.day.length, end = n - 1, start = 0;
        if (DAYS[range] != Integer.MAX_VALUE) {
            int from = s.day[end] - DAYS[range];
            start = Arrays.binarySearch(s.day, from);
            if (start < 0) start = Math.max(0, -start - 2);
        }
        if (end - start < 1) start = Math.max(0, end - 1);
        double now = s.value[end];
        double added = s.put[end] - s.put[start], gain = now - s.value[start] - added;
        double base = s.value[start] + Math.max(0, added), rate = base > 0 ? gain / base : 0;
        int[] tone = gain >= 0 ? Look.GAIN : Look.LOSS;

        k.text(v, R.id.total, Folio.money(now), k.text);
        k.text(v, R.id.currency, size.getWidth() >= 260 ? "NZD" : null, k.muted);
        k.text(v, R.id.change, Folio.signed(gain) + "  " + Folio.percent(rate), tone);
        k.text(v, R.id.range, SAID[range], k.muted);

        // Tabs
        v.setViewVisibility(R.id.tabs, View.VISIBLE);
        for (int i = 0; i < 5; i++) {
            boolean on = i == range;
            k.back(v, TAB_IDS[i], on ? k.text : k.bg);
            k.text(v, TAB_IDS[i], TABS[i], on ? k.bg : k.muted);
            v.setOnClickPendingIntent(TAB_IDS[i], PendingIntent.getBroadcast(c, 20 + i,
                new Intent(c, Chart.class).setAction(RANGE).putExtra("i", i), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        }

        // Holdings rows only while the chart keeps a useful height
        float w = size.getWidth() - 36, fixed = 30 + 16 + 38 + 20 + 6 + 30;
        int rows = 0;
        if (Look.on(c, "t_rows", true)) rows = (int) Math.max(0, Math.min(Math.min(5, s.pos.size()), Math.floor((size.getHeight() - fixed - 100 - 6) / 26)));
        float h = size.getHeight() - fixed - (rows > 0 ? 6 + 26 * rows : 0);
        h = Math.max(40, h);

        v.setViewVisibility(R.id.chart, View.VISIBLE);
        v.setViewLayoutHeight(R.id.chart, h, TypedValue.COMPLEX_UNIT_DIP);
        boolean cost = Look.on(c, "t_cost", true);
        v.setIcon(R.id.chart, "setImageIcon",
            Icon.createWithBitmap(plot(c, s, start, end, w, h, cost, k.light(tone), k.light(k.muted), k.light(k.divider), k.light(k.bg))),
            Icon.createWithBitmap(plot(c, s, start, end, w, h, cost, k.dark(tone), k.dark(k.muted), k.dark(k.divider), k.dark(k.bg))));
        v.setContentDescription(R.id.chart, "Portfolio value," + SAID[range]);

        v.removeAllViews(R.id.holdings);
        v.setViewVisibility(R.id.holdings, rows > 0 ? View.VISIBLE : View.GONE);
        int from = s.day[start], to = s.day[end];
        for (int i = 0; i < rows; i++) {
            Holdings.Pos p = s.pos.get(i);
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_ticker);
            k.text(r, R.id.name, p.code, k.text);
            k.text(r, R.id.value, Folio.money(p.value).replaceAll("\\.\\d\\d$", ""), k.muted);
            int a = index(p.day, from), b = index(p.day, to);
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

    /** The big chart: value line with a soft fill, what was put in dashed, a price grid on the right and dates below. */
    private static Bitmap plot(Context c, Holdings.Series s, int a, int b, float w, float h, boolean cost, int line, int muted, int grid, int bg) {
        Canvas[] cv = new Canvas[1];
        Bitmap bm = canvas(c, w, h, cv);
        Canvas g = cv[0];
        float gutter = 40, bottom = 14, top = 4, right = w - gutter, plotH = h - bottom - top;

        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (int i = a; i <= b; i++) {
            low = Math.min(low, s.value[i]);
            high = Math.max(high, s.value[i]);
            if (cost) {
                low = Math.min(low, s.put[i]);
                high = Math.max(high, s.put[i]);
            }
        }
        double pad = Math.max((high - low) * 0.08, Math.max(1, high * 0.002));
        low -= pad;
        high += pad;
        double span = high - low;
        int d0 = s.day[a], d1 = s.day[b];
        float days = Math.max(1, d1 - d0);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTextSize(9.5f);
        text.setColor(muted);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setFontFeatureSettings("tnum");

        // Grid: three dashed lines, labelled on the right
        Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        gp.setStyle(Paint.Style.STROKE);
        gp.setStrokeWidth(0.8f);
        gp.setColor(grid);
        gp.setPathEffect(new DashPathEffect(new float[] { 2, 3 }, 0));
        for (int i = 0; i < 3; i++) {
            double val = low + span * (0.15 + 0.35 * i);
            float y = (float) (top + plotH - plotH * (val - low) / span);
            Path p = new Path();
            p.moveTo(0, y);
            p.lineTo(right, y);
            g.drawPath(p, gp);
            g.drawText(compact(val), right + 6, y + 3.5f, text);
        }

        // What was put in
        if (cost) {
            Paint cp = new Paint(Paint.ANTI_ALIAS_FLAG);
            cp.setStyle(Paint.Style.STROKE);
            cp.setStrokeWidth(1);
            cp.setColor(muted);
            cp.setAlpha(150);
            cp.setPathEffect(new DashPathEffect(new float[] { 3, 3 }, 0));
            Path p = new Path();
            for (int i = a; i <= b; i++) {
                float x = right * (s.day[i] - d0) / days, y = (float) (top + plotH - plotH * (s.put[i] - low) / span);
                if (i == a) p.moveTo(x, y);
                else {
                    // steps, since money goes in on a day
                    float py = (float) (top + plotH - plotH * (s.put[i - 1] - low) / span);
                    p.lineTo(x, py);
                    p.lineTo(x, y);
                }
            }
            g.drawPath(p, cp);
        }

        // Value
        Path path = new Path();
        float lx = 0, ly = 0;
        for (int i = a; i <= b; i++) {
            lx = right * (s.day[i] - d0) / days;
            ly = (float) (top + plotH - plotH * (s.value[i] - low) / span);
            if (i == a) path.moveTo(lx, ly);
            else path.lineTo(lx, ly);
        }
        Path fill = new Path(path);
        fill.lineTo(lx, top + plotH);
        fill.lineTo(0, top + plotH);
        fill.close();
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        fp.setShader(new LinearGradient(0, top, 0, top + plotH, (line & 0x00FFFFFF) | 0x38000000, line & 0x00FFFFFF, Shader.TileMode.CLAMP));
        g.drawPath(fill, fp);
        Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
        lp.setStyle(Paint.Style.STROKE);
        lp.setStrokeWidth(1.6f);
        lp.setStrokeJoin(Paint.Join.ROUND);
        lp.setStrokeCap(Paint.Cap.ROUND);
        lp.setColor(line);
        g.drawPath(path, lp);

        // Last value: a dot, a dotted guide and a tag in the gutter
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(line);
        Path guide = new Path();
        guide.moveTo(lx, ly);
        guide.lineTo(right, ly);
        Paint gl = new Paint(lp);
        gl.setStrokeWidth(0.8f);
        gl.setPathEffect(new DashPathEffect(new float[] { 1.5f, 2 }, 0));
        g.drawPath(guide, gl);
        g.drawCircle(lx, ly, 2.6f, dot);
        String tag = compact(s.value[b]);
        Paint tp = new Paint(text);
        tp.setColor(bg);
        tp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        float tw = tp.measureText(tag), ty = Math.max(top + 6, Math.min(top + plotH - 6, ly));
        g.drawRoundRect(new RectF(right + 2, ty - 7, Math.min(w, right + 8 + tw), ty + 7), 3, 3, dot);
        g.drawText(tag, right + 5, ty + 3.5f, tp);

        // Dates
        DateTimeFormatter f = DateTimeFormatter.ofPattern(days > 200 ? "MMM yy" : "d MMM", Locale.ENGLISH);
        String first = LocalDate.ofEpochDay(d0).format(f), mid = LocalDate.ofEpochDay(d0 + (d1 - d0) / 2).format(f), last = LocalDate.ofEpochDay(d1).format(f);
        float base = h - 2;
        g.drawText(first, 0, base, text);
        g.drawText(last, right - text.measureText(last), base, text);
        if (right > 180) g.drawText(mid, right / 2 - text.measureText(mid) / 2, base, text);
        return bm;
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

    /** $12.4k, $1.20m, $940 */
    static String compact(double v) {
        double a = Math.abs(v);
        String s = a >= 1e6 ? String.format(Locale.ENGLISH, "%.2fm", a / 1e6)
            : a >= 1e4 ? String.format(Locale.ENGLISH, "%.1fk", a / 1e3)
            : a >= 1e3 ? String.format(Locale.ENGLISH, "%.2fk", a / 1e3)
            : String.format(Locale.ENGLISH, "%.0f", a);
        return (v < 0 ? "−$" : "$") + s;
    }
}
