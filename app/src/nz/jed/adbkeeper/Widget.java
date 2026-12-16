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
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Home screen widget: calendar on top, the shared to-do list underneath. */
public class Widget extends AppWidgetProvider {
    static final String TICK = "nz.jed.TICK", REDRAW = "nz.jed.REDRAW";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (TICK.equals(a)) {
            if (i.getBooleanExtra("open", false)) {
                c.startActivity(new Intent(c, Todo.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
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

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        draw(c);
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
        int[] ids = m.getAppWidgetIds(new ComponentName(c, Widget.class));
        if (ids.length == 0) return;
        for (int id : ids) {
            Map<SizeF, RemoteViews> all = new HashMap<SizeF, RemoteViews>();
            boolean narrow = false;
            for (SizeF s : SharesWidget.sizes(m, id)) narrow |= s.getWidth() < 300;
            // One copy does for every size unless the to-do panel comes and goes
            if (narrow) for (SizeF s : SharesWidget.sizes(m, id)) all.put(s, views(c, s));
            m.updateAppWidget(id, all.size() > 1 ? new RemoteViews(all) : narrow ? all.values().iterator().next() : views(c, new SizeF(407, 222)));
        }
        // Redraw when something ends or the day changes
        c.getSystemService(AlarmManager.class).set(AlarmManager.RTC, Math.max(next, System.currentTimeMillis()) + 1000,
            PendingIntent.getBroadcast(c, 6, new Intent(c, Widget.class).setAction(REDRAW), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static long next;

    static RemoteViews views(Context c, SizeF size) {
        Look k = new Look(c, Look.CAL);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        List<Notes.Item> todos = Notes.items(c);
        LocalDate today = LocalDate.now();
        next = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();

        k.back(v, android.R.id.background, k.bg);
        k.back(v, R.id.add, k.panel);
        k.image(v, R.id.plus, k.text);
        k.back(v, R.id.events_panel, k.panel);
        k.back(v, R.id.todo_panel, k.panel);
        k.text(v, R.id.date, today.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)), k.text);
        k.text(v, R.id.date_rest, today.format(DateTimeFormatter.ofPattern(" d MMM", Locale.ENGLISH)), k.muted);

        // Calendar
        RemoteViews.RemoteCollectionItems.Builder cal = new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1);
        boolean place = Look.on(c, "c_place", true), notes = Look.on(c, "c_notes", true);
        List<Cal.Event> events = Cal.allowed(c) ? Cal.upcoming(c, todos) : new ArrayList<Cal.Event>();
        String note = !Cal.allowed(c) ? "Needs calendar permission" : events.isEmpty() ? "Nothing on this week" : null;
        Paint title = paint("sans-serif-medium", 14), sub = paint("sans-serif", 12);
        float wide = note == null ? 0 : sub.measureText(note);
        int n = 0;
        for (Cal.Event e : events) {
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_event);
            String when = e.when(place), detail = notes ? e.detail() : null;
            k.text(r, R.id.title, e.title, k.text);
            k.text(r, R.id.line1, when, k.muted);
            k.text(r, R.id.line2, detail, k.muted);
            r.setColorStateList(R.id.colour, "setBackgroundTintList", ColorStateList.valueOf(e.colour | 0xFF000000));
            r.setOnClickFillInIntent(R.id.row, new Intent()
                .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end));
            cal.addItem(n++, r);
            wide = Math.max(wide, Math.max(title.measureText(e.title), Math.max(sub.measureText(when), detail == null ? 0 : sub.measureText(detail))));
            if (!e.allDay) next = Math.min(next, e.end);
        }
        k.text(v, R.id.events_note, note, k.muted);
        v.setRemoteAdapter(R.id.events, cal.build());
        v.setPendingIntentTemplate(R.id.events, PendingIntent.getActivity(c, 1,
            new Intent(Intent.ACTION_VIEW).setPackage("com.google.android.calendar"),
            PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        // The events panel is as wide as its longest line (padding 24, colour bar 3, gap 10), the to-dos get the rest
        boolean list = size.getWidth() >= 300 && Look.on(c, "c_todos", true);
        v.setViewVisibility(R.id.todo_panel, list ? View.VISIBLE : View.GONE);
        if (list) v.setViewLayoutWidth(R.id.events_panel, Math.max(180, Math.min(240, (float) Math.ceil(wide) + 38)), TypedValue.COMPLEX_UNIT_DIP);
        else v.setViewLayoutWidth(R.id.events_panel, ViewGroup.LayoutParams.MATCH_PARENT, TypedValue.COMPLEX_UNIT_PX);

        // To-do list, with ticked ones at the bottom if they are wanted
        RemoteViews.RemoteCollectionItems.Builder rows = new RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1);
        n = 0;
        for (int pass = 0; pass < (Look.on(c, "c_hide", true) ? 1 : 2); pass++) for (Notes.Item t : todos) {
            if (t.done != (pass == 1)) continue;
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_todo);
            k.text(r, R.id.label, t.label(), t.done ? k.muted : k.text);
            r.setImageViewResource(R.id.ring, t.done ? R.drawable.w_dot : R.drawable.w_ring);
            k.image(r, R.id.ring, Look.RING);
            r.setContentDescription(R.id.tick, t.done ? "Done" : "Not done");
            r.setOnClickFillInIntent(R.id.tick, new Intent().putExtra("raw", t.raw).putExtra("done", !t.done));
            r.setOnClickFillInIntent(R.id.label, new Intent().putExtra("open", true));
            rows.addItem(n++, r);
        }
        k.text(v, R.id.todo_title, "To do", k.muted);
        k.text(v, R.id.todo_note, n > 0 ? null : Notes.loaded(c) ? "All done" : "Loading", k.muted);
        v.setRemoteAdapter(R.id.todos, rows.build());
        v.setPendingIntentTemplate(R.id.todos, PendingIntent.getBroadcast(c, 2,
            new Intent(c, Widget.class).setAction(TICK), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        int fixed = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        // Anywhere that isn't an event, a to-do, the date or the plus
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 3, new Intent(c, Todo.class), fixed));
        v.setOnClickPendingIntent(R.id.add, PendingIntent.getActivity(c, 4, new Intent(c, Add.class), fixed));
        Intent app = c.getPackageManager().getLaunchIntentForPackage("com.google.android.calendar");
        if (app != null) v.setOnClickPendingIntent(R.id.date_tap, PendingIntent.getActivity(c, 5, app, fixed));
        return v;
    }

    /** Sizes in dp, so what it measures is dp too. */
    private static Paint paint(String font, int size) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(Typeface.create(font, Typeface.NORMAL));
        p.setTextSize(size);
        p.setFontFeatureSettings("tnum");
        return p;
    }
}
