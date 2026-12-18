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

/** Home screen widget: every holding with its logo, value and move, from an imported Sharesies report. */
public class Chart extends AppWidgetProvider {
    static final String RANGE = "nz.jed.RANGE";
    static final String[] TABS = { "1D", "1W", "1M", "3M", "1Y", "All" };
    private static final int[] DAYS = { 1, 7, 30, 91, 365, Integer.MAX_VALUE };
    private static final String[] SAID = { " today", " past week", " past month", " past 3 months", " past year", " all time" };

    @Override
    public void onReceive(final Context c, Intent i) {
        if (RANGE.equals(i.getAction())) {
            Look.prefs(c).edit().putInt("t_span", i.getIntExtra("i", 0)).apply();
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

    static int range(Context c) { return Math.max(0, Math.min(TABS.length - 1, Look.prefs(c).getInt("t_span", 0))); }

    static RemoteViews views(Context c, SizeF size) {
        Look k = new Look(c, "t_");
        Holdings.Series s = Holdings.build(c);
        int range = range(c);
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

        // Tap the range to step through 1D, 1W, 1M, 3M, 1Y, All
        k.back(v, R.id.range, k.divider);
        k.text(v, R.id.range, TABS[range], k.text);
        v.setOnClickPendingIntent(R.id.range, PendingIntent.getBroadcast(c, 20,
            new Intent(c, Chart.class).setAction(RANGE).putExtra("i", (range + 1) % TABS.length), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        v.setContentDescription(R.id.range, "Change over" + SAID[range] + ". Tap to change.");

        int end = s.day.length - 1, to = s.day[end];
        int from = DAYS[range] == Integer.MAX_VALUE ? Integer.MIN_VALUE : to - DAYS[range];
        int fit = (int) Math.max(1, Math.floor((size.getHeight() - 44) / 48));
        java.util.List<Holdings.Pos> list = withCrypto(c, s.pos);
        int rows = Math.min(fit, list.size());
        for (int i = 0; i < rows; i++) {
            Holdings.Pos p = list.get(i);
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_ticker);
            if (i == 0) r.setViewVisibility(R.id.line, View.GONE);
            else k.back(r, R.id.line, k.divider);
            r.setImageViewBitmap(R.id.logo, logo(c, p.code));
            k.text(r, R.id.name, p.code, k.text);
            k.text(r, R.id.full, p.name == null || p.name.isEmpty() ? p.code : p.name, k.muted);
            k.text(r, R.id.value, Folio.money(p.value), k.text);
            int b = p.day.length == 0 ? -1 : p.day.length - 1;
            int a = b < 0 ? -1 : range == 0 ? b - 1 : Math.max(0, index(p.day, from));
            if (a >= 0 && b > a && p.close[a] > 0) {
                double rr = p.close[b] / p.close[a] - 1, cash = p.value - p.value / (1 + rr);
                k.text(r, R.id.rate, Folio.signed(cash) + "  " + Folio.percentShort(rr), rr >= 0 ? Look.GAIN : Look.LOSS);
            } else {
                k.text(r, R.id.rate, "", k.muted);
            }
            v.addView(R.id.holdings, r);
        }
        return v;
    }

    /** Bitcoin isn't in the report, so its value comes off the Sharesies crypto widget. */
    private static java.util.List<Holdings.Pos> withCrypto(Context c, java.util.List<Holdings.Pos> pos) {
        java.util.List<Holdings.Pos> out = new java.util.ArrayList<Holdings.Pos>(pos);
        for (Shares.Row r : Shares.rows(c)) {
            String n = r.name == null ? "" : r.name.toLowerCase(Locale.ROOT);
            if (!(n.contains("crypto") || n.contains("bitcoin") || n.contains("btc")) || Double.isNaN(r.sum.value)) continue;
            Holdings.Pos b = Holdings.extra(c, "BTC", "Bitcoin", Holdings.BTC, r.sum.value);
            int at = 0;
            while (at < out.size() && out.get(at).value >= b.value) at++;
            out.add(at, b);
            break;
        }
        return out;
    }

    /** The company logo in a circle, or its first letter on a colour picked from the code. */
    private static Bitmap logo(Context c, String code) {
        int px = 84;
        Bitmap out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        java.io.File f = Holdings.logo(c, code);
        Bitmap src = f.exists() ? android.graphics.BitmapFactory.decodeFile(f.getPath()) : null;
        if (src != null) {
            p.setColor(0xFFFFFFFF);
            g.drawCircle(px / 2f, px / 2f, px / 2f, p);
            p.setShader(new android.graphics.BitmapShader(Bitmap.createScaledBitmap(src, px, px, true), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            g.drawCircle(px / 2f, px / 2f, px / 2f, p);
            return out;
        }
        int[] hues = { 0xFF2962FF, 0xFF00897B, 0xFF8E24AA, 0xFFEF6C00, 0xFF5E35B1, 0xFF00838F, 0xFFC62828, 0xFF2E7D32 };
        p.setColor(hues[Math.abs(code.hashCode()) % hues.length]);
        g.drawCircle(px / 2f, px / 2f, px / 2f, p);
        p.setColor(0xFFFFFFFF);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setTextSize(px * 0.42f);
        p.setTextAlign(Paint.Align.CENTER);
        String t = code.isEmpty() ? "?" : code.substring(0, 1).toUpperCase(Locale.ROOT);
        Paint.FontMetrics m = p.getFontMetrics();
        g.drawText(t, px / 2f, px / 2f - (m.ascent + m.descent) / 2, p);
        return out;
    }

    /** The last index on or before this day, or -1. */
    private static int index(int[] days, int day) {
        int i = Arrays.binarySearch(days, day);
        return i >= 0 ? i : -i - 2;
    }
}
