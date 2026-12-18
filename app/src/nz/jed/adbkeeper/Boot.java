package nz.jed.adbkeeper;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

public class Boot extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        enable(c);
        Dns.register(c);
        Wallet.sync(c);
        Sync.schedule(c);
        Widget.draw(c);
        SharesWidget.draw(c);
        Chart.draw(c);
    }

    static boolean enable(Context c) {
        try {
            ContentResolver cr = c.getContentResolver();
            Settings.Global.putInt(cr, "adb_wifi_enabled", 1);
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }
}
