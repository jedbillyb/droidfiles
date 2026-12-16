package nz.jed.adbkeeper;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shared Pixel Settings look: big title, section headings, rounded groups. */
abstract class Screen extends Activity {
    LinearLayout box, group;
    boolean dark;
    int cBg, cItem, cText, cSub, cHead, cRipple;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    int col(int light, int night) { return getColor(dark ? night : light); }

    void colours() {
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        cBg = col(android.R.color.system_surface_container_light, android.R.color.system_surface_container_dark);
        cItem = col(android.R.color.system_surface_bright_light, android.R.color.system_surface_bright_dark);
        cText = col(android.R.color.system_on_surface_light, android.R.color.system_on_surface_dark);
        cSub = col(android.R.color.system_on_surface_variant_light, android.R.color.system_on_surface_variant_dark);
        cHead = col(android.R.color.system_primary_light, android.R.color.system_primary_dark);
        cRipple = dark ? 0x33FFFFFF : 0x1F000000;
        getWindow().getDecorView().setBackgroundColor(cBg);
        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) {
            int m = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ic.setSystemBarsAppearance(dark ? 0 : m, m);
        }
    }

    void begin(String name) {
        colours();
        group = null;
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), 0, dp(16), dp(32));
        TextView title = new TextView(this);
        title.setText(name);
        title.setTextSize(40);
        title.setTextColor(cText);
        title.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        title.setPadding(dp(12), dp(56), 0, dp(20));
        box.addView(title);
    }

    void show() {
        close();
        final ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.setBackgroundColor(cBg);
        sv.addView(box);
        sv.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
        });
        setContentView(sv);
    }

    void section(String name) {
        close();
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(14);
        t.setTextColor(cHead);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(dp(16), dp(box.getChildCount() > 1 ? 20 : 4), 0, dp(10));
        box.addView(t);
        group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        box.addView(group);
    }

    /** Round the outer corners of the group: big at the ends, small between items. */
    void close() {
        if (group == null) return;
        int n = group.getChildCount();
        for (int i = 0; i < n; i++) {
            float t = dp(i == 0 ? 24 : 4), b = dp(i == n - 1 ? 24 : 4);
            float[] radii = new float[] { t, t, t, t, b, b, b, b };
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(cItem);
            bg.setCornerRadii(radii);
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(0xFFFFFFFF);
            mask.setCornerRadii(radii);
            group.getChildAt(i).setBackground(new RippleDrawable(ColorStateList.valueOf(cRipple), bg, mask));
        }
        group = null;
    }
}
