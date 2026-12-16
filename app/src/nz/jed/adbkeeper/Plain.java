package nz.jed.adbkeeper;

import android.app.Activity;
import android.app.Dialog;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.ScrollView;
import android.widget.TextView;

/** A widget's settings screen: the widget itself at the top, plain rows under it. Every change is saved and shown at once. */
abstract class Plain extends Activity {
    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    Look k;
    private LinearLayout rows;
    private ScrollView scroll;
    private boolean first; // the next row is the first under its heading

    abstract String which();
    abstract String name();
    abstract RemoteViews widget(SizeF size);
    abstract void fill();
    abstract void redraw(Context c);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // The launcher only keeps a newly added widget once this says OK
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)));
        build();
    }

    /** After a change: the widgets on the home screen and this screen both follow. */
    void changed() {
        final Context c = getApplicationContext();
        new Thread(new Runnable() {
            public void run() { redraw(c); }
        }).start();
        build();
    }

    int dp(float d) { return Math.round(d * getResources().getDisplayMetrics().density); }

    int now(int[] pair) { return k.now(this, pair); }

    void build() {
        final int at = scroll == null ? 0 : scroll.getScrollY();
        k = new Look(this, which());
        LinearLayout page = column();
        page.setBackgroundColor(now(k.bg));
        page.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                android.graphics.Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(s.left, s.top, s.right, s.bottom);
                return WindowInsets.CONSUMED;
            }
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), 0, dp(8), 0);
        View back = new Glyph(this, "back", now(k.text), 24);
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = text(name(), 22, 28, k.text, true);
        title.setPadding(dp(4), 0, 0, 0);
        title.setAccessibilityHeading(true);
        bar.addView(title);
        page.addView(bar, new LinearLayout.LayoutParams(FILL, dp(64)));

        page.addView(preview());

        rows = column();
        rows.setPadding(dp(20), 0, dp(20), dp(28));
        fill();
        TextView done = text("Done", 16, 20, k.bg, true);
        done.setGravity(Gravity.CENTER);
        done.setBackground(round(now(k.accent), 16));
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, dp(52));
        lp.topMargin = dp(32);
        rows.addView(done, lp);
        scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(rows);
        page.addView(scroll, new LinearLayout.LayoutParams(FILL, 0, 1));
        setContentView(page);
        final ScrollView s = scroll;
        s.post(new Runnable() {
            public void run() { s.scrollTo(0, at); }
        });

        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(k.isDark(this) ? 0 : light, light);
    }

    private View preview() {
        FrameLayout box = new FrameLayout(this) {
            @Override
            public boolean onInterceptTouchEvent(MotionEvent e) { return true; } // only for looking at
            @Override
            public boolean onTouchEvent(MotionEvent e) { return true; }
        };
        box.setBackground(round(now(k.preview), 28));
        box.setClipToOutline(true);
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        AppWidgetHostView host = new AppWidgetHostView(this);
        host.setPadding(0, 0, 0, 0);
        host.addView(widget(new SizeF(407, 222)).apply(this, host));
        host.setScaleX(0.88f);
        host.setScaleY(0.88f);
        box.addView(host, new FrameLayout.LayoutParams(dp(407), dp(222), Gravity.CENTER));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, dp(236));
        lp.setMargins(dp(16), dp(4), dp(16), 0);
        box.setLayoutParams(lp);
        return box;
    }

    void heading(String s) {
        TextView t = text(s, 14, 20, k.muted, true);
        t.setPadding(0, dp(28), 0, dp(6));
        t.setAccessibilityHeading(true);
        rows.addView(t);
        first = true;
    }

    void theme() {
        TextView l = text("Theme", 16, 22, k.text, false);
        l.setPadding(0, dp(12), 0, 0);
        rows.addView(l);
        LinearLayout track = new LinearLayout(this);
        track.setBackground(round(now(k.track), 13));
        track.setPadding(dp(3), dp(3), dp(3), dp(3));
        String[] names = { "System", "Light", "Dark" };
        for (int i = 0; i < 3; i++) {
            final int pick = i;
            boolean on = k.theme == i;
            TextView t = text(names[i], 14, 18, on ? k.bg : k.text, on);
            t.setGravity(Gravity.CENTER);
            t.setSelected(on);
            if (on) t.setBackground(round(now(k.text), 10));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Look.prefs(Plain.this).edit().putInt(which() + "theme", pick).apply();
                    changed();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1);
            if (i > 0) lp.leftMargin = dp(2);
            track.addView(t, lp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, WRAP);
        lp.setMargins(0, dp(6), 0, dp(10));
        rows.addView(track, lp);
        first = false;
    }

    /** A row with a switch. colour is a calendar's own colour, or 0 for none. */
    void toggle(int colour, String label, String sub, final boolean on, final Runnable flip) {
        LinearLayout r = row(label, sub, colour);
        r.addView(new Knob(this, on), new LinearLayout.LayoutParams(dp(52), dp(32)));
        r.setStateDescription(on ? "On" : "Off");
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                flip.run();
                changed();
            }
        });
    }

    void toggle(String label, String sub, final String key, boolean normal) {
        final boolean on = Look.on(this, key, normal);
        toggle(0, label, sub, on, new Runnable() {
            public void run() { Look.prefs(Plain.this).edit().putBoolean(key, !on).apply(); }
        });
    }

    void value(String label, String value, final Runnable tap) {
        LinearLayout r = row(label, null, 0);
        LinearLayout end = new LinearLayout(this);
        end.setGravity(Gravity.CENTER_VERTICAL);
        end.addView(text(value, 15, 20, k.muted, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(18), dp(18));
        lp.leftMargin = dp(4);
        end.addView(new Glyph(this, "next", now(k.muted), 18), lp);
        r.addView(end);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { tap.run(); }
        });
    }

    /** A value row that asks between a few numbers. */
    void choose(final String label, final String key, int normal, final int[] values, final String[] names) {
        final int now = Look.prefs(this).getInt(key, normal);
        String shown = names[0];
        for (int i = 0; i < values.length; i++) if (values[i] == now) shown = names[i];
        value(label, shown, new Runnable() {
            public void run() { sheet(label, key, now, values, names); }
        });
    }

    private void sheet(String label, final String key, int now, final int[] values, String[] names) {
        final Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout box = column();
        box.setPadding(dp(20), dp(20), dp(20), dp(12));
        GradientDrawable g = round(now(k.bg), 28);
        g.setCornerRadii(new float[] { dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0 });
        TextView t = text(label, 14, 20, k.muted, true);
        t.setPadding(0, 0, 0, dp(6));
        box.addView(t);
        for (int i = 0; i < values.length; i++) {
            final int pick = values[i];
            TextView o = text(names[i], 16, 22, k.text, pick == now);
            o.setGravity(Gravity.CENTER_VERTICAL);
            o.setSelected(pick == now);
            o.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Look.prefs(Plain.this).edit().putInt(key, pick).apply();
                    d.dismiss();
                    changed();
                }
            });
            if (i > 0) box.addView(line());
            box.addView(o, new LinearLayout.LayoutParams(FILL, dp(56)));
        }
        d.setContentView(box);
        d.getWindow().setBackgroundDrawable(g);
        d.getWindow().setGravity(Gravity.BOTTOM);
        d.getWindow().setLayout(FILL, WRAP);
        d.getWindow().setWindowAnimations(0);
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        d.show();
    }

    private LinearLayout row(String label, String sub, int colour) {
        if (!first) rows.addView(line());
        first = false;
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(56));
        r.setPadding(0, dp(8), 0, dp(8));
        if (colour != 0) {
            View s = new View(this);
            s.setBackground(round(colour, 3));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(12), dp(12));
            lp.rightMargin = dp(14);
            r.addView(s, lp);
        }
        LinearLayout words = column();
        TextView l = text(label, 16, 22, k.text, false);
        l.setMaxLines(1);
        l.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(l);
        if (sub != null) words.addView(text(sub, 13, 18, k.muted, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1);
        lp.rightMargin = dp(14);
        r.addView(words, lp);
        rows.addView(r, new LinearLayout.LayoutParams(FILL, WRAP));
        return r;
    }

    private View line() {
        View d = new View(this);
        d.setBackgroundColor(now(k.divider));
        d.setLayoutParams(new LinearLayout.LayoutParams(FILL, dp(1)));
        return d;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView text(String s, int size, int line, int[] colour, boolean medium) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        t.setLineHeight(dp(line));
        t.setIncludeFontPadding(false);
        t.setTextColor(now(colour));
        t.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return t;
    }

    GradientDrawable round(int colour, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(colour);
        g.setCornerRadius(dp(radius));
        return g;
    }

    /** The two line icons on these screens, drawn on a 24 grid. */
    static class Glyph extends View {
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;

        Glyph(Context c, String which, int colour, int size) {
            super(c);
            this.size = size;
            if (which.equals("back")) {
                path.moveTo(19, 12);
                path.lineTo(5, 12);
                path.moveTo(11, 6);
                path.lineTo(5, 12);
                path.lineTo(11, 18);
            } else {
                path.moveTo(9, 6);
                path.lineTo(15, 12);
                path.lineTo(9, 18);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(colour);
        }

        @Override
        protected void onDraw(Canvas g) {
            float s = size * getResources().getDisplayMetrics().density;
            g.translate((getWidth() - s) / 2, (getHeight() - s) / 2);
            g.scale(s / 24, s / 24);
            g.drawPath(path, paint);
        }
    }

    /** 52 x 32dp switch. */
    class Knob extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean on;

        Knob(Context c, boolean on) {
            super(c);
            this.on = on;
        }

        @Override
        protected void onDraw(Canvas g) {
            float s = getWidth() / 52f;
            g.scale(s, s);
            paint.setColor(now(on ? k.accent : k.off));
            g.drawRoundRect(0, 0, 52, 32, 16, 16, paint);
            if (on) {
                paint.setColor(now(k.bg));
                g.drawCircle(36, 16, 12, paint);
            } else {
                paint.setColor(now(k.track));
                g.drawRoundRect(2, 2, 50, 30, 14, 14, paint);
                paint.setColor(now(k.off));
                g.drawCircle(16, 16, 8, paint);
            }
        }
    }
}
