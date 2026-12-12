package nz.jed.adbkeeper;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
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
        if ("hostname".equals(m)) return "on";
        return onVpn(c) ? "on via the VPN" : "Automatic on this network (it blocks AdGuard)";
    }

    static void setWanted(Context c, boolean on) {
        c.getSharedPreferences("j", 0).edit().putBoolean("adblock", on).apply();
        apply(c, on && !onVpn(c));
        if (on) checkAll(c.getApplicationContext());
    }

    /** Re-test the current default network (VPN included) in the background. */
    static void checkAll(final Context c) {
        new Thread(new Runnable() {
            public void run() { check(c); }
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
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build();
        Intent i = new Intent(c, Dns.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        try { cm.unregisterNetworkCallback(pi); } catch (Exception ignored) { }
        cm.registerNetworkCallback(req, pi);
    }

    @Override
    public void onReceive(final Context c, Intent intent) {
        if (!wanted(c)) return;
        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            public void run() {
                try { check(c); } finally { pr.finish(); }
            }
        }).start();
    }

    /** Try adblock DNS, keep it only if the network apps actually use (the VPN
     *  when it's up) validates with it. Otherwise fall back to automatic. */
    static synchronized void check(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        if (onVpn(c)) {
            // Amnezia's DNS is AdGuard already; strict private DNS breaks on the VPN.
            Log.i(TAG, "on VPN, AdGuard comes from the VPN DNS");
            apply(c, false);
            return;
        }
        apply(c, true);
        for (int s = 0; s < 20; s++) {
            sleep(1000);
            Network net = cm.getActiveNetwork();
            if (net == null) continue;
            NetworkCapabilities nc = cm.getNetworkCapabilities(net);
            LinkProperties lp = cm.getLinkProperties(net);
            if (nc == null || lp == null) continue;
            if (nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    && lp.isPrivateDnsActive() && lp.getPrivateDnsServerName() != null && s >= 4) {
                Log.i(TAG, "default network validated with adblock DNS");
                return;
            }
            if (nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) break;
        }
        Log.i(TAG, "default network not working with adblock DNS, switching to automatic");
        apply(c, false);
    }

    static boolean onVpn(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        Network n = cm.getActiveNetwork();
        NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
        return nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }

    static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }
}
