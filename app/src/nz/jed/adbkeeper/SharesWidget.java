package nz.jed.adbkeeper;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import java.util.List;

/** Home screen widget: every Sharesies portfolio in one place. */
public class SharesWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        draw(c);
        Shares.refresh(c);
    }

    static void pin(Context c) {
        c.getSystemService(AppWidgetManager.class).requestPinAppWidget(new ComponentName(c, SharesWidget.class), null, null);
    }

    static void draw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        ComponentName me = new ComponentName(c, SharesWidget.class);
        if (m.getAppWidgetIds(me).length == 0) return;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.shares);
        Widget.tint(c, v, android.R.id.background, android.R.color.system_surface_container_light, android.R.color.system_surface_container_dark);
        v.removeAllViews(R.id.rows);
        List<Shares.Row> rows = Shares.rows(c);
        for (Shares.Row r : rows) {
            boolean msg = r.message != null;
            v.addView(R.id.rows, row(c, r.name, msg ? r.message : r.value, msg ? null : r.change));
        }
        if (rows.isEmpty()) v.addView(R.id.rows, row(c, "Tap to add portfolios", null, null));
        Intent open = rows.isEmpty() ? null : c.getPackageManager().getLaunchIntentForPackage(Shares.PKG);
        if (open == null) open = new Intent(c, SharesSetup.class);
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 10, open,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        m.updateAppWidget(me, v);
    }

    private static RemoteViews row(Context c, String name, String value, String change) {
        RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_share);
        r.setTextViewText(R.id.text, name);
        r.setTextViewText(R.id.value, value == null ? "" : value);
        r.setTextViewText(R.id.sub, change == null ? "" : change);
        Widget.text(c, r, R.id.text);
        Widget.text(c, r, R.id.value);
        Widget.sub(c, r, R.id.sub);
        return r;
    }
}
