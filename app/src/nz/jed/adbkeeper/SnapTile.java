package nz.jed.adbkeeper;

import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class SnapTile extends TileService {
    final Handler h = new Handler(Looper.getMainLooper());

    @Override
    public void onStartListening() { call(""); }

    @Override
    public void onClick() {
        Tile t = getQsTile();
        boolean hidden = t != null && t.getState() == Tile.STATE_ACTIVE;
        show(null, "...");
        call(hidden ? "show" : "hide");
    }

    void call(final String q) {
        new Thread(new Runnable() {
            public void run() {
                final String r = Snap.call(q);
                h.post(new Runnable() {
                    public void run() {
                        if (r.equals("hidden")) show(Boolean.TRUE, "hidden");
                        else if (r.equals("visible")) show(Boolean.FALSE, "visible");
                        else show(null, "no VPN/server");
                    }
                });
            }
        }).start();
    }

    void show(Boolean hidden, String sub) {
        Tile t = getQsTile();
        if (t == null) return;
        t.setLabel("Snap location");
        t.setSubtitle(sub);
        if (hidden != null) t.setState(hidden ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }
}
