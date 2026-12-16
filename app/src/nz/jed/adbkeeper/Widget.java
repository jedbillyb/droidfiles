package nz.jed.adbkeeper;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.provider.CalendarContract;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/** Home screen widget: calendar on top, the shared to-do list underneath. */
public class Widget extends AppWidgetProvider {
    static final String TICK = "nz.jed.TICK", REDRAW = "nz.jed.REDRAW";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (TICK.equals(a)) {
            String raw = i.getStringExtra("raw");
            if (raw == null) return;
            Notes.set(c, raw, i.getBooleanExtra("done", true));
            refresh(c, goAsync());
        } else if (REDRAW.equals(a)) {
            draw(c);
        } else {
            super.onReceive(c, i);
        }
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Sync.schedule(c);
        refresh(c, goAsync());
    }

    /** Draws what we have now, then syncs the list and draws again. */
    static void refresh(final Context c, final BroadcastReceiver.PendingResult done) {
        draw(c);
        new Thread(new Runnable() {
            public void run() {
                try {
                    Notes.sync(c);
                    draw(c);
                } finally {
                    if (done != null) done.finish();
                }
            }
        }).start();
    }

    static void pin(Context c) {
        c.getSystemService(AppWidgetManager.class).requestPinAppWidget(new ComponentName(c, Widget.class), null, null);
    }

    static synchronized void draw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        ComponentName me = new ComponentName(c, Widget.class);
        if (m.getAppWidgetIds(me).length > 0) m.updateAppWidget(me, views(c));
    }

    static RemoteViews views(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        List<Notes.Item> todos = Notes.items(c);
        LocalDate today = LocalDate.now();
        long next = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();

        tint(c, v, android.R.id.background, android.R.color.system_surface_container_light, android.R.color.system_surface_container_dark);
        tint(c, v, R.id.add, android.R.color.system_primary_container_light, android.R.color.system_primary_container_dark);
        colour(c, v, R.id.add, "setColorFilter", android.R.color.system_on_primary_container_light, android.R.color.system_on_primary_container_dark);
        text(c, v, R.id.date);
        head(c, v, R.id.todo_head);
        v.setTextViewText(R.id.date, today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMM", java.util.Locale.ENGLISH)));

        // Calendar
        RemoteViews.RemoteCollectionItems.Builder cal = new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(2);
        int n = 0;
        if (!Cal.allowed(c)) {
            cal.addItem(n++, line(c, "Needs calendar permission"));
        } else {
            List<Cal.Event> events = Cal.upcoming(c, todos);
            LocalDate day = null;
            if (events.isEmpty() || !events.get(0).day.equals(today)) {
                cal.addItem(n++, line(c, "Nothing left today"));
            }
            for (Cal.Event e : events) {
                if (!e.day.equals(day)) {
                    day = e.day;
                    RemoteViews h = new RemoteViews(c.getPackageName(), R.layout.w_day);
                    h.setTextViewText(R.id.text, Cal.dayName(day));
                    head(c, h, R.id.text);
                    cal.addItem(n++, h);
                }
                RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_event);
                r.setTextViewText(R.id.text, e.title);
                r.setTextViewText(R.id.sub, e.sub());
                text(c, r, R.id.text);
                sub(c, r, R.id.sub);
                r.setInt(R.id.bar, "setColorFilter", e.colour);
                r.setOnClickFillInIntent(R.id.row, new Intent()
                    .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end));
                cal.addItem(n++, r);
                if (!e.allDay) next = Math.min(next, e.end);
            }
        }
        v.setRemoteAdapter(R.id.cal, cal.build());
        v.setPendingIntentTemplate(R.id.cal, PendingIntent.getActivity(c, 1,
            new Intent(Intent.ACTION_VIEW).setPackage("com.google.android.calendar"),
            PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        // To-do list
        RemoteViews.RemoteCollectionItems.Builder list = new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(2);
        int open = 0;
        n = 0;
        for (Notes.Item t : todos) {
            long at = t.done ? Notes.ticked(c, t.raw) : 0;
            if (t.done && at == 0) continue;
            if (t.done) next = Math.min(next, at + Notes.KEEP); else open++;
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_todo);
            r.setTextViewText(R.id.text, t.label());
            r.setImageViewResource(R.id.tick, t.done ? R.drawable.w_done : R.drawable.w_open);
            colour(c, r, R.id.tick, "setColorFilter", android.R.color.system_primary_light, android.R.color.system_primary_dark);
            if (t.done) sub(c, r, R.id.text); else text(c, r, R.id.text);
            r.setInt(R.id.text, "setPaintFlags", Paint.ANTI_ALIAS_FLAG | (t.done ? Paint.STRIKE_THRU_TEXT_FLAG : 0));
            r.setContentDescription(R.id.tick, t.done ? "Done" : "Not done");
            r.setOnClickFillInIntent(R.id.row, new Intent().putExtra("raw", t.raw).putExtra("done", !t.done));
            list.addItem(n++, r);
        }
        if (n == 0) list.addItem(n++, line(c, Notes.loaded(c) ? "All done" : "Loading..."));
        v.setTextViewText(R.id.todo_head, "To do" + (open > 0 ? " (" + open + ")" : "") + (Notes.failed(c) ? " · offline" : ""));
        v.setRemoteAdapter(R.id.todo, list.build());
        v.setPendingIntentTemplate(R.id.todo, PendingIntent.getBroadcast(c, 2,
            new Intent(c, Widget.class).setAction(TICK), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        int fixed = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        v.setOnClickPendingIntent(R.id.todo_head, PendingIntent.getActivity(c, 3, new Intent(c, Todo.class), fixed));
        v.setOnClickPendingIntent(R.id.add, PendingIntent.getActivity(c, 4, new Intent(c, Todo.class).setAction("add"), fixed));
        Intent app = c.getPackageManager().getLaunchIntentForPackage("com.google.android.calendar");
        if (app != null) v.setOnClickPendingIntent(R.id.date, PendingIntent.getActivity(c, 5, app, fixed));

        // Redraw when something ends, a ticked item expires, or the day changes
        c.getSystemService(AlarmManager.class).set(AlarmManager.RTC, Math.max(next, System.currentTimeMillis()) + 1000,
            PendingIntent.getBroadcast(c, 6, new Intent(c, Widget.class).setAction(REDRAW), fixed));
        return v;
    }

    private static RemoteViews line(Context c, String s) {
        RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_day);
        r.setTextViewText(R.id.text, s);
        sub(c, r, R.id.text);
        return r;
    }

    private static void text(Context c, RemoteViews v, int id) {
        colour(c, v, id, "setTextColor", android.R.color.system_on_surface_light, android.R.color.system_on_surface_dark);
    }

    private static void sub(Context c, RemoteViews v, int id) {
        colour(c, v, id, "setTextColor", android.R.color.system_on_surface_variant_light, android.R.color.system_on_surface_variant_dark);
    }

    private static void head(Context c, RemoteViews v, int id) {
        colour(c, v, id, "setTextColor", android.R.color.system_primary_light, android.R.color.system_primary_dark);
    }

    private static void colour(Context c, RemoteViews v, int id, String method, int light, int dark) {
        v.setColorInt(id, method, c.getColor(light), c.getColor(dark));
    }

    private static void tint(Context c, RemoteViews v, int id, int light, int dark) {
        v.setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(c.getColor(light)), ColorStateList.valueOf(c.getColor(dark)));
    }
}
