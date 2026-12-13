package nz.jed.adbkeeper;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.net.InetSocketAddress;
import java.net.Socket;

/** ADB Centre: one screen, styled like Pixel Settings, light and dark. */
public class Main extends Activity {
    final Handler h = new Handler(Looper.getMainLooper());
    LinearLayout box, group;
    Switch snap;
    TextView snapStatus, adbStatus;
    static String snapLastState;
    static Boolean adbLast;
    boolean dark;
    int cBg, cItem, cText, cSub, cHead, cRipple;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Boot.enable(this);
        Dns.register(this);
        Wallet.sync(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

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

    void build() {
        final Context c = this;
        colours();
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), 0, dp(16), dp(32));
        TextView title = new TextView(this);
        title.setText("ADB Centre");
        title.setTextSize(40);
        title.setTextColor(cText);
        title.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        title.setPadding(dp(12), dp(56), 0, dp(20));
        box.addView(title);

        section("Network");
        item("Adblock DNS", Dns.wanted(c) ? "AdGuard DNS: " + Dns.mode(c) : "Off (Automatic private DNS)",
            "Every time you connect to a network it tries AdGuard first. If that network won't work with it, it switches to Automatic until you connect to a different one.",
            Dns.wanted(c), new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton v, boolean on) { Dns.setWanted(c, on); later(); }
            }, null);

        adbStatus = (TextView) item("ADB over network", adbText(adbLast),
            "The adb mode Iris uses (port 5555). It's separate from the Wireless debugging toggle in Developer options, so that one can stay off.",
            null, null, null).findViewWithTag("status");
        adbRefresh();

        section("Privacy");
        View sr = item("Hide location from Snapchat", snapText(snapLastState),
            "Iris flips Snapchat's location permission over adb. Needs the VPN on.",
            "hidden".equals(snapLastState), null, null);
        snap = (Switch) sr.findViewWithTag("switch");
        snapStatus = (TextView) sr.findViewWithTag("status");
        snap.setEnabled(false);
        snapRefresh("");

        section("Car");
        item("Spotify autoplay", Car.wanted(c) ? "On for Roidmi Music Blue C" : "Off",
            "Starts Spotify when the car Bluetooth connects.",
            Car.wanted(c), pref("car"), null);
        item("Play Spotify now", "Test", "Does exactly what the car does, right now.",
            null, null, new View.OnClickListener() {
                public void onClick(View v) { Car.play(c, null); }
            });

        section("Wallet");
        item("Wallet check", Wallet.wanted(c) ? "On: checks when you leave " + Wallet.HOME : "Off",
            "When you leave home wifi, looks for your wallet's Tile and buzzes if it isn't with you.",
            Wallet.wanted(c), new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton v, boolean on) { Wallet.setWanted(c, on); later(); }
            }, null);
        String pt = Wallet.paired(c);
        View pr = item("Pair wallet Tile", pt == null ? "Not paired: any Tile counts" : "Paired: " + pt,
            "Hold your wallet against the phone and tap. Saves the closest Tile as your wallet.",
            null, null, null);
        final TextView pStatus = (TextView) pr.findViewWithTag("status");
        pr.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pStatus.setText("Scanning...");
                Wallet.scan(c, 8000, true, new Wallet.Done() {
                    public void found(android.bluetooth.le.ScanResult r) {
                        if (r == null) { pStatus.setText("No Tile found, is Bluetooth on?"); return; }
                        Wallet.pair(c, r);
                        pStatus.setText("Paired: " + r.getDevice().getAddress() + " (" + r.getRssi() + " dBm)");
                    }
                });
            }
        });
        View wr = item("Check now", "Tap to scan", "Looks for your wallet's Tile for 10 seconds.",
            null, null, null);
        final TextView wStatus = (TextView) wr.findViewWithTag("status");
        wr.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                wStatus.setText("Scanning...");
                Wallet.scan(c, 10000, new Wallet.Done() {
                    public void found(android.bluetooth.le.ScanResult r) {
                        wStatus.setText(r == null ? "Wallet Tile not found"
                            : "Wallet is here (" + r.getRssi() + " dBm)");
                    }
                });
            }
        });

        section("Codes");
        boolean listener = getSystemService(NotificationManager.class)
            .isNotificationListenerAccessGranted(new ComponentName(c, Otp.class));
        item("Copy codes", listener ? (on("copy") ? "On" : "Off") : "Needs notification access",
            "Copies 2FA codes from texts, email, WhatsApp and any other app." +
            (Code.code != null ? " Last: " + Code.code : ""),
            on("copy"), pref("copy"), null);
        String acc = Settings.Secure.getString(getContentResolver(), "enabled_accessibility_services");
        boolean paste = acc != null && acc.contains(getPackageName() + "/");
        item("Auto-fill codes", paste ? (on("paste") ? "On" : "Off") : "Needs accessibility access",
            "Types a new code into the code box you're on, once, within 3 minutes.",
            on("paste"), pref("paste"), null);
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

    boolean on(String k) { return getSharedPreferences("j", 0).getBoolean(k, true); }

    CompoundButton.OnCheckedChangeListener pref(final String k) {
        return new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton v, boolean on) {
                getSharedPreferences("j", 0).edit().putBoolean(k, on).apply();
                later();
            }
        };
    }

    void later() {
        h.postDelayed(new Runnable() { public void run() { build(); } }, 300);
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

    void adbRefresh() {
        new Thread(new Runnable() {
            public void run() {
                boolean up;
                try {
                    Socket s = new Socket();
                    s.connect(new InetSocketAddress("127.0.0.1", 5555), 1500);
                    s.close();
                    up = true;
                } catch (Exception e) { up = false; }
                final boolean r = up;
                h.post(new Runnable() {
                    public void run() {
                        adbLast = r;
                        if (adbStatus != null) adbStatus.setText(adbText(r));
                    }
                });
            }
        }).start();
    }

    static String adbText(Boolean up) {
        if (up == null) return "Checking...";
        return up ? "On: Iris can connect" : "Off: Iris fixes this within 2 min after a reboot";
    }

    void snapRefresh(final String q) {
        new Thread(new Runnable() {
            public void run() {
                final String r = Snap.call(q);
                h.post(new Runnable() {
                    public void run() {
                        snapLastState = r;
                        if (snap == null) return;
                        final TextView st = snapStatus;
                        snap.setOnCheckedChangeListener(null);
                        st.setText(snapText(r));
                        if (r.equals("error")) {
                            snap.setEnabled(false);
                            return;
                        }
                        snap.setChecked(r.equals("hidden"));
                        snap.setEnabled(true);
                        snap.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                            public void onCheckedChanged(CompoundButton v, boolean on) {
                                snap.setEnabled(false);
                                st.setText("Working...");
                                snapRefresh(on ? "hide" : "show");
                            }
                        });
                    }
                });
            }
        }).start();
    }

    static String snapText(String r) {
        if (r == null) return "Checking...";
        if (r.equals("hidden")) return "Hidden: Snapchat gets no location";
        if (r.equals("visible")) return "Visible: Snapchat can see location";
        return "Can't reach Iris (VPN off?)";
    }
}
