package nz.jed.adbkeeper;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.SizeF;
import android.widget.RemoteViews;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CalSettings extends Plain {
    String which() { return Look.CAL; }

    String name() { return "Calendar widget"; }

    RemoteViews widget(SizeF size) { return Widget.views(this, size); }

    void redraw(Context c) { Widget.draw(c); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Cal.allowed(this)) requestPermissions(new String[] { Manifest.permission.READ_CALENDAR }, 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        changed();
    }

    void fill() {
        heading("Appearance");
        theme();
        List<Cal.Source> all = Cal.calendars(this);
        if (!all.isEmpty()) heading("Calendars");
        final Set<String> off = Look.prefs(this).getStringSet("c_off", new HashSet<String>());
        for (final Cal.Source s : all) toggle(s.colour, s.name, null, !off.contains(s.id), new Runnable() {
            public void run() {
                Set<String> now = new HashSet<String>(off);
                if (!now.remove(s.id)) now.add(s.id);
                Look.prefs(CalSettings.this).edit().putStringSet("c_off", now).apply();
            }
        });
        heading("Events");
        choose("Look ahead", "c_days", 7, new int[] { 3, 7, 14 }, new String[] { "3 days", "7 days", "14 days" });
        toggle("Show location", null, "c_place", true);
        toggle("Show notes line", "Extra detail under today's events", "c_notes", true);
        heading("To-dos");
        toggle("Show to-dos", null, "c_todos", true);
        value("List", "Inbox", new Runnable() {
            public void run() { startActivity(new Intent(CalSettings.this, Todo.class)); }
        });
        toggle("Hide ticked off", null, "c_hide", true);
    }
}
