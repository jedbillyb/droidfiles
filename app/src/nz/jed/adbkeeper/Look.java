package nz.jed.adbkeeper;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.view.View;
import android.widget.RemoteViews;

/**
 * The widgets' own palette and settings. Every colour is a {light, dark} pair; a forced theme uses the
 * same one for both, otherwise the launcher picks by the phone's dark mode.
 */
class Look {
    // Settings keys: "s_" portfolio widget, "c_" calendar widget
    static final String SHARES = "s_", CAL = "c_";

    final int theme; // 0 system, 1 light, 2 dark
    final int[] bg, panel, text, muted, accent, preview, track, divider, off;

    // Portfolio widget only
    static final int[] PINK = { 0xFFE50072, 0xFFFF4FA0 }, GAIN = { 0xFF1A7F4B, 0xFF5FD08F }, LOSS = { 0xFFC2410C, 0xFFFF8A5C },
        BASE = { 0xFFD9C6D0, 0xFF4A3A4D };
    static final int[][] SPLIT = { PINK, { 0xFFF07AB0, 0xFFA63A72 }, { 0xFFF8C7DC, 0xFF5C2645 } };
    // Calendar widget only
    static final int[] RING = { 0xFF7C7F84, 0xFF8C8F94 };

    Look(Context c, String which) {
        theme = prefs(c).getInt(which + "theme", 0);
        if (which.equals(SHARES)) {
            bg = two(0xFFFFF6F9, 0xFF1A1020);
            text = two(0xFF1F1023, 0xFFF7EEF3);
            muted = two(0xFF6E5F70, 0xFFB3A3B4);
            accent = PINK;
            preview = panel = two(0xFFF7E4EC, 0xFF24172B);
            track = two(0xFFF6E6ED, 0xFF2B1E31);
            divider = two(0xFFF0DDE6, 0xFF33243A);
            off = two(0xFF9A8A9B, 0xFF8E7D90);
        } else {
            bg = two(0xFFF6F5F1, 0xFF141517);
            panel = two(0xFFEDEBE5, 0xFF212327);
            text = two(0xFF16181B, 0xFFECEBE6);
            muted = two(0xFF686B70, 0xFF9C9EA3);
            accent = text;
            preview = two(0xFFECEAE4, 0xFF1C1D20);
            track = two(0xFFEAE8E2, 0xFF25272B);
            divider = two(0xFFE2E0DA, 0xFF2C2E32);
            off = RING;
        }
    }

    private static int[] two(int light, int dark) {
        return new int[] { light, dark };
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("look", Context.MODE_PRIVATE);
    }

    static boolean on(Context c, String key, boolean normal) {
        return prefs(c).getBoolean(key, normal);
    }

    int light(int[] p) { return p[theme == 2 ? 1 : 0]; }

    int dark(int[] p) { return p[theme == 1 ? 0 : 1]; }

    boolean isDark(Context c) {
        if (theme != 0) return theme == 2;
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** The colour to use right now, for this app's own screens. */
    int now(Context c, int[] p) { return p[isDark(c) ? 1 : 0]; }

    void text(RemoteViews v, int id, CharSequence s, int[] colour) {
        v.setViewVisibility(id, s == null ? View.GONE : View.VISIBLE);
        if (s == null) return;
        v.setTextViewText(id, s);
        v.setColorInt(id, "setTextColor", light(colour), dark(colour));
    }

    void back(RemoteViews v, int id, int[] colour) {
        v.setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(light(colour)), ColorStateList.valueOf(dark(colour)));
    }

    void image(RemoteViews v, int id, int[] colour) {
        v.setColorInt(id, "setColorFilter", light(colour), dark(colour));
    }
}
