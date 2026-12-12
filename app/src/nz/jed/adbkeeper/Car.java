package nz.jed.adbkeeper;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;

/** When the car's Roidmi Bluetooth adapter connects, start Spotify. */
public class Car extends BroadcastReceiver {
    static final String SPOTIFY = "com.spotify.music";
    static final String TAG = "JedTools";

    static boolean wanted(Context c) {
        return c.getSharedPreferences("j", 0).getBoolean("car", true);
    }

    @Override
    public void onReceive(final Context c, Intent i) {
        if (!wanted(c)) return;
        BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        String name = null;
        try { name = d == null ? null : d.getName(); } catch (SecurityException ignored) { }
        Log.i(TAG, "BT connected: " + name);
        if (name == null || !name.toLowerCase().contains("roidmi")) return;
        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            public void run() {
                waitForA2dp(c);
                Dns.sleep(1500);
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    public void run() { play(c, pr); }
                });
            }
        }).start();
    }

    static void waitForA2dp(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        for (int s = 0; s < 20; s++) {
            for (AudioDeviceInfo a : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
                if (a.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return;
            Dns.sleep(1000);
        }
    }

    /** Must run on the main thread. pr may be null. */
    static void play(final Context c, final PendingResult pr) {
        // 1. Spotify already has a session: just press play on it.
        try {
            MediaSessionManager msm = c.getSystemService(MediaSessionManager.class);
            for (MediaController mc : msm.getActiveSessions(new ComponentName(c, Otp.class))) {
                if (SPOTIFY.equals(mc.getPackageName())) {
                    mc.getTransportControls().play();
                    Log.i(TAG, "played via active session");
                    if (pr != null) pr.finish();
                    return;
                }
            }
        } catch (Exception e) { Log.w(TAG, "sessions", e); }
        // 2. Wake Spotify through its media browser service.
        final MediaBrowser[] mb = new MediaBrowser[1];
        final Handler h = new Handler(Looper.getMainLooper());
        mb[0] = new MediaBrowser(c, new ComponentName(SPOTIFY,
                "com.spotify.mediabrowserservice.mediabrowserservice.SpotifyMediaBrowserService"),
            new MediaBrowser.ConnectionCallback() {
                @Override public void onConnected() {
                    try {
                        new MediaController(c, mb[0].getSessionToken()).getTransportControls().play();
                        Log.i(TAG, "played via media browser");
                    } catch (Exception e) { button(c); }
                    h.postDelayed(new Runnable() { public void run() {
                        mb[0].disconnect();
                        if (pr != null) pr.finish();
                    } }, 5000);
                }
                @Override public void onConnectionFailed() {
                    button(c);
                    if (pr != null) pr.finish();
                }
            }, null);
        mb[0].connect();
    }

    /** 3. Last resort: a play key straight to Spotify's media button receiver. */
    static void button(Context c) {
        Log.i(TAG, "played via media button");
        long t = SystemClock.uptimeMillis();
        for (int a : new int[] { KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP }) {
            Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
            i.setComponent(new ComponentName(SPOTIFY, "com.spotify.mediasession.mediasession.receiver.MediaButtonReceiver"));
            i.putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(t, t, a, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
            c.sendBroadcast(i);
        }
    }
}
