package nz.jed.adbkeeper;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class AdTile extends TileService {
    @Override
    public void onStartListening() { refresh(); }

    @Override
    public void onClick() {
        Dns.setWanted(this, !Dns.wanted(this));
        refresh();
    }

    void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = Dns.wanted(this);
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Adblock");
        t.setSubtitle(on ? Dns.mode(this) : "off");
        t.updateTile();
    }
}
