package nz.jed.adbkeeper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/** Wallet check: when the phone leaves home wifi, look for the wallet's Tile over
 *  Bluetooth. If it isn't with you, a loud notification says so. */
public class Wallet extends Service {
    static final String TAG = "JedTools";
    static final String HOME = "2142-WiFi";
    static final String CH_FG = "wallet_fg", CH_ALERT = "wallet_alert";
    // Tile's Bluetooth service UUIDs (old and new Tiles)
    static final ParcelUuid[] TILE = {
        ParcelUuid.fromString("0000feed-0000-1000-8000-00805f9b34fb"),
        ParcelUuid.fromString("0000feec-0000-1000-8000-00805f9b34fb") };
    static final long SETTLE = 20000, SCAN = 25000;

    interface Done { void found(ScanResult best); }

    final Handler h = new Handler(Looper.getMainLooper());
    ConnectivityManager.NetworkCallback cb;
    Network homeNet;

    static boolean wanted(Context c) {
        return c.getSharedPreferences("j", 0).getBoolean("wallet", false);
    }

    static void setWanted(Context c, boolean on) {
        c.getSharedPreferences("j", 0).edit().putBoolean("wallet", on).apply();
        sync(c);
    }

    static void sync(Context c) {
        Intent i = new Intent(c, Wallet.class);
        try {
            if (wanted(c)) c.startForegroundService(i); else c.stopService(i);
        } catch (Exception e) { Log.w(TAG, "wallet service", e); }
    }

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel fg = new NotificationChannel(CH_FG, "Wallet check running", NotificationManager.IMPORTANCE_MIN);
        fg.setShowBadge(false);
        nm.createNotificationChannel(fg);
        NotificationChannel a = new NotificationChannel(CH_ALERT, "Wallet left behind", NotificationManager.IMPORTANCE_HIGH);
        a.enableVibration(true);
        a.setVibrationPattern(new long[] { 0, 600, 300, 600, 300, 600 });
        a.setBypassDnd(true);
        nm.createNotificationChannel(a);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        channels(this);
        Notification n = new Notification.Builder(this, CH_FG)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Wallet check on")
            .setContentText("Looks for your Tile when you leave " + HOME)
            .build();
        startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        cb = new ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            @Override public void onCapabilitiesChanged(Network net, NetworkCapabilities nc) {
                if (HOME.equals(ssid(nc)) && !net.equals(homeNet)) {
                    Log.i(TAG, "wallet: on home wifi");
                    homeNet = net;
                }
            }
            @Override public void onLost(final Network net) {
                if (!net.equals(homeNet)) return;
                homeNet = null;
                Log.i(TAG, "wallet: left home wifi, checking in " + SETTLE / 1000 + "s");
                h.postDelayed(new Runnable() { public void run() { leftHome(); } }, SETTLE);
            }
        };
        cm.registerNetworkCallback(new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), cb, h);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "check".equals(i.getAction())) leftHome();
        if (i != null && "pods".equals(i.getAction())) pods(this, 15000);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { getSystemService(ConnectivityManager.class).unregisterNetworkCallback(cb); } catch (Exception ignored) { }
        super.onDestroy();
    }

    void leftHome() {
        if (homeNet != null) { Log.i(TAG, "wallet: back on home wifi, skip"); return; }
        final Context c = this;
        scan(c, SCAN, new Done() {
            public void found(ScanResult best) {
                if (homeNet != null) return;
                if (best != null) Log.i(TAG, "wallet: Tile is with you " + best.getRssi() + " dBm");
                else alert(c);
            }
        });
    }

    static String ssid(NetworkCapabilities nc) {
        if (nc == null || !(nc.getTransportInfo() instanceof WifiInfo)) return null;
        String s = ((WifiInfo) nc.getTransportInfo()).getSSID();
        return s == null ? null : s.replace("\"", "");
    }

    /** The paired wallet Tile, matched by Bluetooth address or Tile ID. No pairing = any Tile. */
    static boolean mine(Context c, ScanResult r) {
        android.content.SharedPreferences p = c.getSharedPreferences("j", 0);
        String mac = p.getString("tile_mac", null), tid = p.getString("tile_id", null);
        if (mac == null && tid == null) return true;
        return r.getDevice().getAddress().equals(mac) || (tid != null && tid.length() > 0 && tid.equals(id(r)));
    }

    static void pair(Context c, ScanResult r) {
        c.getSharedPreferences("j", 0).edit()
            .putString("tile_mac", r.getDevice().getAddress()).putString("tile_id", id(r)).apply();
        Log.i(TAG, "wallet: paired " + r.getDevice().getAddress() + " " + id(r));
    }

    static String paired(Context c) {
        return c.getSharedPreferences("j", 0).getString("tile_mac", null);
    }

    /** Hex of the Tile's service data (holds its ID) so a scan can tell Tiles apart. */
    static String id(ScanResult r) {
        if (r.getScanRecord() == null) return "";
        StringBuilder b = new StringBuilder();
        for (ParcelUuid u : TILE) {
            byte[] d = r.getScanRecord().getServiceData(u);
            if (d == null) continue;
            b.append(u.toString().substring(4, 8)).append(':');
            for (byte x : d) b.append(String.format("%02x", x));
        }
        return b.toString();
    }

    /** Logs AirPods battery from Apple's proximity broadcast (case open or buds out). */
    static void pods(Context c, long ms) {
        BluetoothAdapter ad = c.getSystemService(BluetoothManager.class).getAdapter();
        final BluetoothLeScanner sc = ad == null ? null : ad.getBluetoothLeScanner();
        if (sc == null) return;
        List<ScanFilter> fs = new ArrayList<ScanFilter>();
        fs.add(new ScanFilter.Builder().setManufacturerData(0x004C, new byte[0]).build());
        final ScanCallback cb = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult r) {
                byte[] d = r.getScanRecord() == null ? null : r.getScanRecord().getManufacturerSpecificData(0x004C);
                if (d == null || d.length < 8 || d[0] != 7) { if (d != null && d.length > 0) Log.i(TAG, "pods: apple type " + d[0]); return; }
                StringBuilder b = new StringBuilder();
                for (byte x : d) b.append(String.format("%02x", x));
                boolean flip = ((d[5] >> 4) & 0x2) == 0;
                int hi = (d[6] >> 4) & 0xf, lo = d[6] & 0xf, cs = d[7] & 0xf;
                Log.i(TAG, "pods: " + r.getRssi() + " dBm L=" + pct(flip ? hi : lo) + " R=" + pct(flip ? lo : hi)
                    + " case=" + pct(cs) + " chg=" + ((d[7] >> 4) & 0xf) + " raw=" + b);
            }
        };
        sc.startScan(fs, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            public void run() { try { sc.stopScan(cb); } catch (Exception ignored) { } }
        }, ms);
    }

    static String pct(int n) { return n == 15 ? "?" : n > 10 ? "n" + n : (n * 10) + "%"; }

    static void alert(Context c) {
        Log.i(TAG, "wallet: Tile not found, alerting");
        channels(c);
        Notification n = new Notification.Builder(c, CH_ALERT)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("Wallet left at home?")
            .setContentText("Your Tile isn't with you.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setAutoCancel(true)
            .build();
        c.getSystemService(NotificationManager.class).notify(8, n);
    }

    /** Scan for ms, calls back on the main thread with the strongest Tile, or null. */
    static void scan(final Context c, long ms, final Done done) { scan(c, ms, false, done); }

    /** any = true ignores the paired Tile and returns the strongest one (used for pairing). */
    static void scan(final Context c, long ms, final boolean any, final Done done) {
        final Handler h = new Handler(Looper.getMainLooper());
        BluetoothAdapter ad = c.getSystemService(BluetoothManager.class).getAdapter();
        final BluetoothLeScanner sc = ad == null || !ad.isEnabled() ? null : ad.getBluetoothLeScanner();
        if (sc == null) {
            Log.w(TAG, "wallet: Bluetooth off, can't check");
            h.post(new Runnable() { public void run() { done.found(null); } });
            return;
        }
        List<ScanFilter> fs = new ArrayList<ScanFilter>();
        for (ParcelUuid u : TILE) {
            fs.add(new ScanFilter.Builder().setServiceUuid(u).build());
            fs.add(new ScanFilter.Builder().setServiceData(u, new byte[0]).build());
        }
        final ScanResult[] best = new ScanResult[1];
        final ScanCallback cb = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult r) {
                Log.i(TAG, "wallet: Tile " + r.getDevice().getAddress() + " " + r.getRssi() + " dBm " + id(r));
                if (!any && !mine(c, r)) return;
                if (best[0] == null || r.getRssi() > best[0].getRssi()) best[0] = r;
            }
            @Override public void onScanFailed(int code) { Log.w(TAG, "wallet: scan failed " + code); }
        };
        try {
            sc.startScan(fs, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);
        } catch (SecurityException e) {
            Log.w(TAG, "wallet: no scan permission", e);
            h.post(new Runnable() { public void run() { done.found(null); } });
            return;
        }
        h.postDelayed(new Runnable() {
            public void run() {
                try { sc.stopScan(cb); } catch (Exception ignored) { }
                done.found(best[0]);
            }
        }, ms);
    }
}
