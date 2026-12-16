package nz.jed.adbkeeper;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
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

    /** One Settings-style item. checked == null means no switch. */
    View item(String name, String status, String help, Boolean checked,
              CompoundButton.OnCheckedChangeListener l, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(20), dp(16), dp(16), dp(16));
        r.setMinimumHeight(dp(72));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView nm = new TextView(this);
        nm.setText(name);
        nm.setTextSize(20);
        nm.setTextColor(cText);
        txt.addView(nm);
        TextView st = new TextView(this);
        st.setText(status);
        st.setTextSize(14);
        st.setTextColor(cSub);
        st.setTag("status");
        st.setPadding(0, dp(2), 0, 0);
        txt.addView(st);
        TextView hp = new TextView(this);
        hp.setText(help);
        hp.setTextSize(13);
        hp.setTextColor(cSub);
        hp.setAlpha(0.75f);
        hp.setPadding(0, dp(4), 0, 0);
        txt.addView(hp);
        r.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (checked != null) {
            final Switch s = new Switch(this);
            s.setChecked(checked);
            s.setOnCheckedChangeListener(l);
            s.setTag("switch");
            s.setPadding(dp(16), 0, 0, 0);
            r.addView(s);
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { if (s.isEnabled()) s.toggle(); }
            });
        } else if (click != null) {
            r.setOnClickListener(click);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (group.getChildCount() > 0) lp.topMargin = dp(2);
        group.addView(r, lp);
        return r;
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
