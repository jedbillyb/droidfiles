package nz.jed.adbkeeper;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Home screen widget: every Sharesies portfolio added up, with the total, the changes and the three biggest. */
public class SharesWidget extends AppWidgetProvider {
    static final String SHOW = "nz.jed.SHOW", HIDE = "nz.jed.HIDE";
    private static final long SHOWN = 60000;

    @Override
    public void onReceive(Context c, Intent i) {
        if (SHOW.equals(i.getAction())) {
            long until = System.currentTimeMillis() + SHOWN;
            Look.prefs(c).edit().putLong("s_until", until).apply();
            draw(c);
            c.getSystemService(AlarmManager.class).set(AlarmManager.RTC, until + 500, send(c, HIDE, 12));
        } else if (HIDE.equals(i.getAction())) draw(c);
        else super.onReceive(c, i);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Sync.schedule(c);
        draw(c);
        Shares.refresh(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        draw(c);
    }

    static void pin(Context c) {
        AppWidgetManager.getInstance(c).requestPinAppWidget(new ComponentName(c, SharesWidget.class), null, null);
    }

    private static PendingIntent send(Context c, String action, int code) {
        return PendingIntent.getBroadcast(c, code, new Intent(c, SharesWidget.class).setAction(action), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** The sizes the launcher shows this widget at (one per orientation). */
    static List<SizeF> sizes(AppWidgetManager m, int id) {
        List<SizeF> l = m.getAppWidgetOptions(id).getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
        return l == null || l.isEmpty() ? Collections.singletonList(new SizeF(407, 222)) : l;
    }

    static synchronized void draw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        Shares.roll(c);
        for (int id : m.getAppWidgetIds(new ComponentName(c, SharesWidget.class))) {
            Map<SizeF, RemoteViews> all = new HashMap<SizeF, RemoteViews>();
            for (SizeF s : sizes(m, id)) all.put(s, views(c, s));
            m.updateAppWidget(id, all.size() == 1 ? all.values().iterator().next() : new RemoteViews(all));
        }
    }

    static RemoteViews views(Context c, SizeF size) {
        Look k = new Look(c, Look.SHARES);
        List<Shares.Row> rows = new ArrayList<Shares.Row>();
        List<Folio.Item> items = new ArrayList<Folio.Item>();
        boolean any = false;
        for (Shares.Row r : Shares.rows(c)) {
            any = true;
            if (!r.sum.counted) continue;
            rows.add(r);
            items.add(r.sum);
        }
        Folio.Total t = Folio.total(items);
        boolean hide = Look.on(c, "s_hide", false) && System.currentTimeMillis() >= Look.prefs(c).getLong("s_until", 0);
        boolean narrow = size.getWidth() < 350;

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.shares);
        k.back(v, android.R.id.background, k.bg);
        Bitmap logo = Logo.get(c, 16);
        v.setViewVisibility(R.id.logo, logo == null ? View.GONE : View.VISIBLE);
        if (logo != null) {
            v.setImageViewBitmap(R.id.logo, logo);
            k.image(v, R.id.logo, Look.PINK);
        }
        k.text(v, R.id.brand, "Sharesies", Look.PINK);
        k.text(v, R.id.updated, !any ? "Tap to set up" : t.any ? updated(rows) : "Loading", k.muted);

        String total = t.any ? Folio.money(t.value) : "--";
        int dot = total.indexOf('.');
        k.text(v, R.id.total, !t.any ? total : hide ? "$••••" : dot < 0 ? total : total.substring(0, dot), k.text);
        k.text(v, R.id.cents, !t.any || hide || dot < 0 ? null : total.substring(dot), k.muted);
        k.text(v, R.id.currency, t.any && size.getWidth() >= 250 ? "NZD" : null, k.muted);

        boolean today = t.any && !Double.isNaN(t.today) && Look.on(c, "s_today", true);
        boolean all = t.any && !Double.isNaN(t.gain) && Look.on(c, "s_all", true);
        k.text(v, R.id.today, today ? change(t.today, t.todayRate, hide || narrow) : null, colour(k, t.today));
        k.text(v, R.id.today_label, today ? " today" : null, k.muted);
        k.text(v, R.id.all, all ? change(t.gain, t.rate, hide || narrow) : null, colour(k, t.gain));
        k.text(v, R.id.all_label, all ? " all time" : null, k.muted);
        v.setViewVisibility(R.id.change_row, today || all ? View.VISIBLE : View.GONE);

        boolean middle = t.any && size.getHeight() >= 120;
        double[][] points = middle && !narrow && !Double.isNaN(t.gain) ? Trend.points(c, rows) : new double[0][];
        v.setViewVisibility(R.id.chart, points.length >= 3 ? View.VISIBLE : View.GONE);
        if (points.length >= 3) {
            double cost = t.value - t.gain;
            v.setIcon(R.id.chart, "setImageIcon",
                Icon.createWithBitmap(Trend.draw(c, points, cost, k.light(Look.PINK), k.light(Look.BASE))),
                Icon.createWithBitmap(Trend.draw(c, points, cost, k.dark(Look.PINK), k.dark(Look.BASE))));
            v.setContentDescription(R.id.chart, "Value over the last 30 days");
        }

        List<Shares.Row> top = new ArrayList<Shares.Row>();
        for (Shares.Row r : rows) if (r.sum.value > 0) top.add(r);
        Collections.sort(top, new Comparator<Shares.Row>() {
            public int compare(Shares.Row a, Shares.Row b) { return Double.compare(b.sum.value, a.sum.value); }
        });

        boolean bar = middle && top.size() > 1 && Look.on(c, "s_bar", true);
        v.setViewVisibility(R.id.bar, bar ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.bar_gap, bar ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.change_gap, bar ? View.VISIBLE : View.GONE);
        v.setViewLayoutMargin(R.id.change_row, RemoteViews.MARGIN_TOP, bar ? 0 : 2, TypedValue.COMPLEX_UNIT_DIP);
        v.removeAllViews(R.id.bar);
        if (bar) {
            // Three colours: anything past the second portfolio shares the last one
            double sum = 0, rest = 0;
            for (Shares.Row r : top) sum += r.sum.value;
            int n = Math.min(3, top.size());
            float room = size.getWidth() - 40 - 3 * (n - 1);
            for (int i = 0; i < n; i++) {
                double part = i < 2 ? top.get(i).sum.value : sum - rest;
                rest += part;
                RemoteViews s = new RemoteViews(c.getPackageName(), R.layout.w_split);
                k.back(s, R.id.split, Look.SPLIT[i]);
                s.setViewLayoutWidth(R.id.split, Math.max(3, (float) (room * part / sum)), TypedValue.COMPLEX_UNIT_DIP);
                if (i > 0) s.setViewLayoutMargin(R.id.split, RemoteViews.MARGIN_START, 3, TypedValue.COMPLEX_UNIT_DIP);
                v.addView(R.id.bar, s);
            }
        }

        boolean list = t.any && size.getHeight() >= 180 && Look.on(c, "s_holdings", true);
        v.setViewVisibility(R.id.holdings, list ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.holdings_gap, list ? View.VISIBLE : View.GONE);
        v.removeAllViews(R.id.holdings);
        for (int i = 0; list && i < Math.min(3, top.size()); i++) {
            Shares.Row r = top.get(i);
            RemoteViews h = new RemoteViews(c.getPackageName(), R.layout.w_holding);
            k.back(h, R.id.square, Look.SPLIT[i]);
            k.text(h, R.id.name, r.name.replaceAll("(?i) portfolio$", ""), k.text);
            k.text(h, R.id.value, hide ? "$••••" : Folio.money(r.sum.value), k.text);
            boolean known = !Double.isNaN(r.sum.gain);
            k.text(h, R.id.change, hide || narrow ? null : known ? Folio.signed(r.sum.gain) : "", colour(k, r.sum.gain));
            k.text(h, R.id.rate, known ? Folio.percent(r.sum.gain / (r.sum.value - r.sum.gain)) : "", colour(k, r.sum.gain));
            v.addView(R.id.holdings, h);
        }

        PendingIntent tap;
        if (t.any && hide) tap = send(c, SHOW, 11);
        else {
            Intent open = !any || Look.prefs(c).getInt("s_open", 0) == 1 ? null : c.getPackageManager().getLaunchIntentForPackage(Shares.PKG);
            if (open == null) open = new Intent(c, SharesSetup.class);
            tap = PendingIntent.getActivity(c, 10, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        }
        v.setOnClickPendingIntent(android.R.id.background, tap);
        return v;
    }

    private static int[] colour(Look k, double d) {
        return Double.isNaN(d) || Folio.cents(d) == 0 ? k.muted : d > 0 ? Look.GAIN : Look.LOSS;
    }

    private static String change(double money, double rate, boolean percentOnly) {
        if (Double.isNaN(rate)) return percentOnly ? null : Folio.signed(money);
        return percentOnly ? Folio.percent(rate) : Folio.signed(money) + " · " + Folio.percent(rate);
    }

    /** When the oldest of the numbers shown was read: "5:43pm", "Tue 5:43pm" or "5:43pm · offline". */
    private static String updated(List<Shares.Row> rows) {
        long at = Long.MAX_VALUE;
        boolean error = false;
        for (Shares.Row r : rows) {
            if (r.at > 0) at = Math.min(at, r.at);
            error |= r.message != null;
        }
        if (at == Long.MAX_VALUE) return error ? "Offline" : "Loading";
        ZonedDateTime t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault());
        String s = t.format(DateTimeFormatter.ofPattern("h:mma", Locale.ENGLISH)).toLowerCase(Locale.ROOT);
        if (!t.toLocalDate().equals(LocalDate.now())) s = t.format(DateTimeFormatter.ofPattern("EEE ", Locale.ENGLISH)) + s;
        return error ? s + " · offline" : s;
    }
}
