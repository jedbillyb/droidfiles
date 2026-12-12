package nz.jed.adbkeeper;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.provider.Settings;
import android.util.Log;

/** Adblock private DNS with automatic fallback when a network won't validate with it. */
public class Dns extends BroadcastReceiver {
    static final String HOST = "dns.adguard-dns.com";
    static final String TAG = "JedTools";

    static boolean wanted(Context c) {
        return c.getSharedPreferences("j", 0).getBoolean("adblock", false);
    }

    static String mode(Context c) {
        String m = Settings.Global.getString(c.getContentResolver(), "private_dns_mode");
        return "hostname".equals(m) ? "on" : "Automatic on this network (it blocks AdGuard)";
    }

    static void setWanted(Context c, boolean on) {
        c.getSharedPreferences("j", 0).edit().putBoolean("adblock", on).apply();
        apply(c, on);
        if (on) checkAll(c.getApplicationContext());
    }

    /** Re-test every current (non-VPN) network in the background. */
    static void checkAll(final Context c) {
        new Thread(new Runnable() {
            public void run() {
                ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
                for (Network n : cm.getAllNetworks()) {
                    NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                    if (nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                        check(c, n);
                        return;
                    }
                }
            }
        }).start();
    }

    static void apply(Context c, boolean adblock) {
        try {
            if (adblock) Settings.Global.putString(c.getContentResolver(), "private_dns_specifier", HOST);
            Settings.Global.putString(c.getContentResolver(), "private_dns_mode", adblock ? "hostname" : "opportunistic");
        } catch (SecurityException e) {
            Log.w(TAG, "no WRITE_SECURE_SETTINGS", e);
        }
    }

    static void register(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        NetworkRequest req = new NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build();
        Intent i = new Intent(c, Dns.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        try { cm.unregisterNetworkCallback(pi); } catch (Exception ignored) { }
        cm.registerNetworkCallback(req, pi);
    }

    @Override
    public void onReceive(final Context c, Intent intent) {
        if (!wanted(c)) return;
        final Network net = intent.getParcelableExtra(ConnectivityManager.EXTRA_NETWORK);
        if (net == null) return;
        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            public void run() {
                try { check(c, net); } finally { pr.finish(); }
            }
        }).start();
    }

    static void check(Context c, Network net) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        // New network: always try adblock first.
        apply(c, true);
        for (int s = 0; s < 20; s++) {
            sleep(1000);
            NetworkCapabilities nc = cm.getNetworkCapabilities(net);
            if (nc == null) return; // network gone
            if (nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                Log.i(TAG, "validated with adblock DNS");
                return;
            }
            if (nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) break;
        }
        Log.i(TAG, "network not validating with adblock DNS, switching to automatic");
        apply(c, false);
    }

    static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }
}
