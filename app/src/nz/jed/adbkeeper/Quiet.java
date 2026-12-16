package nz.jed.adbkeeper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.audiofx.DynamicsProcessing;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;

/** Extra quiet steps under the lowest media volume. Android has 25 fixed steps, so at step 1 the
 *  volume buttons move a gain effect on the whole output instead: down makes it quieter until the
 *  last quiet step, then it really is off. With the screen on the accessibility service hands over
 *  the button before the volume moves (key). Otherwise the volume change is undone after the fact,
 *  which leaves a short gap in the sound (onReceive). Lives as long as the app's process, which the
 *  notification listener and accessibility service keep running. */
public class Quiet extends BroadcastReceiver {
    static final String TAG = "JedTools";
    static final int STEPS = 6;
    static final float DB = 4f;
    static final int MUSIC = AudioManager.STREAM_MUSIC;
    static DynamicsProcessing fx;
    static int level;

    static SharedPreferences p(Context c) { return c.getSharedPreferences("j", 0); }
    static boolean wanted(Context c) { return p(c).getBoolean("quiet", true); }

    static void start(Context c) {
        IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        f.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY - 1);
        c.registerReceiver(new Quiet(), f, Context.RECEIVER_EXPORTED);
        int v = c.getSystemService(AudioManager.class).getStreamVolume(MUSIC);
        if (wanted(c) && v <= 1) set(c, p(c).getInt("quiet_level", 0));
    }

    static void setWanted(Context c, boolean on) {
        p(c).edit().putBoolean("quiet", on).apply();
        if (!on) set(c, 0);
    }

    /** 0 is normal, STEPS is the quietest. */
    static void set(Context c, int n) {
        level = Math.max(0, Math.min(STEPS, n));
        p(c).edit().putInt("quiet_level", level).apply();
        try {
            if (level == 0) {
                if (fx != null) { fx.release(); fx = null; }
                return;
            }
            if (fx != null && !fx.hasControl()) { fx.release(); fx = null; }
            if (fx == null) {
                // every stage off: only the input gain is used
                fx = new DynamicsProcessing(1000, 0, new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION, 2, false, 0, false, 0, false, 0, false).build());
            }
            fx.setInputGainAllChannelsTo(-DB * level);
            fx.setEnabled(true);
            Log.i(TAG, "quiet: step " + level + " gain " + fx.getInputGainByChannelIndex(0) + " on " + fx.getEnabled());
        } catch (Exception e) {
            Log.w(TAG, "quiet: effect failed", e);
            fx = null;
            level = 0;
        }
    }

    static final Handler H = new Handler(Looper.getMainLooper());
    static Runnable held;
    static int heldKey;

    /** One quiet step for this button, or false if the phone should handle it. */
    static boolean step(Context c, int code) {
        AudioManager am = c.getSystemService(AudioManager.class);
        if (!wanted(c) || am.getMode() != AudioManager.MODE_NORMAL || !am.isMusicActive()
            || am.getStreamVolume(MUSIC) != 1) return false;
        boolean down = code == KeyEvent.KEYCODE_VOLUME_DOWN;
        if (down ? level >= STEPS : level <= 0) return false;
        set(c, level + (down ? 1 : -1));
        return true;
    }

    /** A volume button from the accessibility service. True means it was used here. */
    static boolean key(final Context c, KeyEvent e) {
        final int code = e.getKeyCode();
        if (code != KeyEvent.KEYCODE_VOLUME_DOWN && code != KeyEvent.KEYCODE_VOLUME_UP) return false;
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (held == null || heldKey != code) return false;
            H.removeCallbacks(held);
            held = null;
            return true;
        }
        if (held != null && heldKey == code) return true;
        if (held != null) { H.removeCallbacks(held); held = null; }
        if (!step(c, code)) return false;
        heldKey = code;
        held = new Runnable() {
            public void run() { if (step(c, heldKey)) H.postDelayed(this, 250); }
        };
        H.postDelayed(held, 500);
        return true;
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != MUSIC || !wanted(c)) return;
        int now = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1);
        int was = i.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1);
        if (now == was) return;
        AudioManager am = c.getSystemService(AudioManager.class);
        if (was == 1 && now == 0 && level < STEPS) {
            set(c, level + 1);
            if (level > 0) am.setStreamVolume(MUSIC, 1, 0);
        } else if (was == 1 && now == 2 && level > 0) {
            am.setStreamVolume(MUSIC, 1, 0);
            set(c, level - 1);
        } else if (now > 1 && level > 0) {
            set(c, 0);
        }
    }
}
