package nz.jed.adbkeeper;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Home screen widget: the Sharesies total, up or down, today, and each portfolio. */
public class SharesWidget extends AppWidgetProvider {
    static final long DAY = 24 * 3600000L;
    static final int[] UP = { 0xFF137333, 0xFF81C995, 0xFFDDF1E2, 0xFF1C3626 };
    static final int[] DOWN = { 0xFFB3261E, 0xFFF28B82, 0xFFFBE0DE, 0xFF45211F };
    static final int[] FLAT = { 0xFF5F6368, 0xFFBDC1C6, 0xFFE8EAED, 0xFF35373A };
    static final int[] LATE = { 0xFF9A5B00, 0xFFFFB951 };

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        draw(c);
        Shares.refresh(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle b) { draw(c); }

    static void pin(Context c) {
        c.getSystemService(AppWidgetManager.class).requestPinAppWidget(new ComponentName(c, SharesWidget.class), null, null);
    }

    static synchronized void draw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        Shares.roll(c);
        List<Shares.Row> rows = new ArrayList<Shares.Row>();
        List<Folio.Item> items = new ArrayList<Folio.Item>();
        for (Shares.Row r : Shares.rows(c)) if (r.sum.counted) { rows.add(r); items.add(r.sum); }
        Folio.Total t = Folio.total(items);
        for (int id : m.getAppWidgetIds(new ComponentName(c, SharesWidget.class))) {
            boolean wide = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 380) >= 330;
            // Android shows the biggest of these that fits
            Map<SizeF, RemoteViews> sizes = new HashMap<SizeF, RemoteViews>();
            sizes.put(new SizeF(100, 60), views(c, false, wide, rows, t));
            sizes.put(new SizeF(100, 142 + 22 * Math.max(1, rows.size())), views(c, true, wide, rows, t));
            m.updateAppWidget(id, new RemoteViews(sizes));
        }
    }

    private static RemoteViews views(Context c, boolean list, boolean wide, List<Shares.Row> rows, Folio.Total t) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.shares);
        Widget.tint(c, v, android.R.id.background, android.R.color.system_surface_container_light, android.R.color.system_surface_container_dark);
        Widget.sub(c, v, R.id.label);
        Widget.text(c, v, R.id.total);
        v.setTextViewText(R.id.total, t.any ? Folio.money(t.value) : rows.isEmpty() ? "Add portfolios" : "No numbers yet");
        updated(c, v, rows);
        tile(v, R.id.all, R.id.all_label, R.id.all_rate, R.id.all_money, t.gain, t.rate);
        tile(v, R.id.day, R.id.day_label, R.id.day_rate, R.id.day_money, t.today, t.todayRate);
        v.setViewVisibility(R.id.tiles, Double.isNaN(t.gain) && Double.isNaN(t.today) ? View.GONE : View.VISIBLE);
        v.removeAllViews(R.id.rows);
        v.setViewVisibility(R.id.rows, list ? View.VISIBLE : View.GONE);
        if (list) for (Shares.Row r : rows) v.addView(R.id.rows, row(c, r, wide));

        Intent open = rows.isEmpty() ? null : c.getPackageManager().getLaunchIntentForPackage(Shares.PKG);
        if (open == null) open = new Intent(c, SharesSetup.class);
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 10, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return v;
    }

    /** When the numbers were last fresh, going by the portfolio that is furthest behind. */
    private static void updated(Context c, RemoteViews v, List<Shares.Row> rows) {
        long at = Long.MAX_VALUE, now = System.currentTimeMillis();
        boolean error = false;
        for (Shares.Row r : rows) {
            if (r.at > 0) at = Math.min(at, r.at);
            error |= r.message != null;
        }
        boolean none = at == Long.MAX_VALUE;
        boolean today = !none && new SimpleDateFormat("yyyyMMdd", Locale.ENGLISH).format(new Date(at)).equals(new SimpleDateFormat("yyyyMMdd", Locale.ENGLISH).format(new Date(now)));
        String when = none ? "" : new SimpleDateFormat(today ? "h:mma" : "EEE h:mma", Locale.ENGLISH).format(new Date(at)).replace("AM", "am").replace("PM", "pm");
        v.setTextViewText(R.id.updated, none ? "" : (error ? "Stuck since " : "Updated ") + when);
        if (!none && (error || now - at > DAY)) v.setColorInt(R.id.updated, "setTextColor", LATE[0], LATE[1]);
        else Widget.sub(c, v, R.id.updated);
    }

    /** Hidden until there is something to show: today's change needs a reading from the day before. */
    private static void tile(RemoteViews v, int box, int label, int rate, int money, double amount, double r) {
        v.setViewVisibility(box, Double.isNaN(amount) ? View.GONE : View.VISIBLE);
        if (Double.isNaN(amount)) return;
        int[] k = sign(amount);
        if (k == null) k = FLAT;
        v.setTextViewText(money, Folio.signed(amount));
        v.setTextViewText(rate, Folio.percent(r));
        v.setColorStateList(box, "setBackgroundTintList", ColorStateList.valueOf(k[2]), ColorStateList.valueOf(k[3]));
        for (int id : new int[] { label, rate, money }) v.setColorInt(id, "setTextColor", k[0], k[1]);
    }

    /** Green, red, or null for no change. */
    private static int[] sign(double v) { return Folio.cents(v) > 0 ? UP : Folio.cents(v) < 0 ? DOWN : null; }

    private static RemoteViews row(Context c, Shares.Row p, boolean wide) {
        RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_share);
        boolean gain = !Double.isNaN(p.sum.gain);
        r.setTextViewText(R.id.text, p.name);
        r.setTextViewText(R.id.value, Double.isNaN(p.sum.value) ? "" : Folio.money(p.sum.value));
        r.setTextViewText(R.id.gain, gain ? Folio.signed(p.sum.gain) : "");
        r.setViewVisibility(R.id.gain, wide ? View.VISIBLE : View.GONE);
        Widget.text(c, r, R.id.text);
        Widget.text(c, r, R.id.value);
        int[] k = gain ? sign(p.sum.gain) : null;
        if (k == null) Widget.sub(c, r, R.id.gain); else r.setColorInt(R.id.gain, "setTextColor", k[0], k[1]);
        return r;
    }
}
