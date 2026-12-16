package nz.jed.adbkeeper;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Instances;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Upcoming events from every calendar that's visible in Google Calendar. */
class Cal {
    static final int DAYS = 14;

    static class Event {
        long id, begin, end;
        String title, place;
        boolean allDay;
        int colour;
        LocalDate day;
        List<String> breaks = new ArrayList<String>();

        String sub() {
            if (allDay) return "All day";
            String s = time(begin) + " to " + time(end);
            if (place != null && !place.trim().isEmpty()) s += " · " + place.split("[,\n]")[0].trim();
            if (!breaks.isEmpty()) s += "\nBreaks " + join(breaks);
            return s;
        }
    }

    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    static List<Event> upcoming(Context c, List<Notes.Item> todos) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone), last = today.plusDays(DAYS);
        long now = System.currentTimeMillis();
        Uri.Builder u = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(u, today.atStartOfDay(zone).toInstant().toEpochMilli());
        ContentUris.appendId(u, last.atStartOfDay(zone).toInstant().toEpochMilli());
        List<Event> all = new ArrayList<Event>();
        Set<String> seen = new HashSet<String>();
        Cursor q = c.getContentResolver().query(u.build(), new String[] {
            Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE, Instances.EVENT_LOCATION,
            Instances.ALL_DAY, Instances.DISPLAY_COLOR, Instances.SELF_ATTENDEE_STATUS },
            Instances.VISIBLE + "=1", null, Instances.BEGIN);
        if (q == null) return all;
        try {
            while (q.moveToNext()) {
                if (q.getInt(7) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue;
                Event e = new Event();
                e.id = q.getLong(0);
                e.begin = q.getLong(1);
                e.end = q.getLong(2);
                e.title = q.getString(3) == null || q.getString(3).isEmpty() ? "(No title)" : q.getString(3);
                e.place = q.getString(4);
                e.allDay = q.getInt(5) == 1;
                e.colour = q.getInt(6) | 0xFF000000;
                // All-day events are stored as UTC midnights
                ZoneId z = e.allDay ? ZoneOffset.UTC : zone;
                e.day = Instant.ofEpochMilli(e.begin).atZone(z).toLocalDate();
                LocalDate until = Instant.ofEpochMilli(Math.max(e.begin, e.end - 1)).atZone(z).toLocalDate();
                if (until.isBefore(today) || !e.day.isBefore(last)) continue;
                if (e.day.isBefore(today)) e.day = today;
                if (!seen.add(e.title + e.begin + "/" + e.end)) continue;
                if (onList(e.title, todos)) continue;
                all.add(e);
            }
        } finally {
            q.close();
        }
        List<Event> out = new ArrayList<Event>();
        for (Event e : all) {
            Event w = shift(e, all);
            if (w != null) w.breaks.add(time(e.begin));
            else if (e.allDay || e.end > now) out.add(e);
        }
        Collections.sort(out, new Comparator<Event>() {
            public int compare(Event a, Event b) {
                int d = a.day.compareTo(b.day);
                if (d != 0) return d;
                if (a.allDay != b.allDay) return a.allDay ? -1 : 1;
                return Long.compare(a.begin, b.begin);
            }
        });
        return out;
    }

    /** The work shift a break belongs to, so breaks show on the shift's row instead of their own. */
    private static Event shift(Event b, List<Event> all) {
        if (b.allDay || b.end - b.begin > 3600000 || !b.title.toLowerCase(Locale.ROOT).trim().endsWith("break")) return null;
        for (Event w : all)
            if (!w.allDay && w.title.trim().equalsIgnoreCase("work") && w.begin <= b.begin && w.end >= b.end) return w;
        return null;
    }

    /** Dated to-dos are in the calendar too ("To do: X"). Skip those already on the list. */
    private static boolean onList(String title, List<Notes.Item> todos) {
        String t = title.toLowerCase(Locale.ROOT).trim();
        if (!t.startsWith("to do:")) return false;
        t = t.substring(6).trim();
        if (t.isEmpty()) return false;
        for (Notes.Item i : todos) {
            String n = i.label().toLowerCase(Locale.ROOT);
            if (n.equals(t) || n.startsWith(t + " (")) return true;
        }
        return false;
    }

    static String dayName(LocalDate d) {
        LocalDate t = LocalDate.now();
        String s = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH));
        return d.equals(t) ? "Today" : d.equals(t.plusDays(1)) ? "Tomorrow, " + s : s;
    }

    static String time(long ms) {
        ZonedDateTime t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
        return t.format(DateTimeFormatter.ofPattern(t.getMinute() == 0 ? "ha" : "h:mma", Locale.ENGLISH)).toLowerCase(Locale.ROOT);
    }

    static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(b.length() > 0 ? ", " : "").append(s);
        return b.toString();
    }
}
