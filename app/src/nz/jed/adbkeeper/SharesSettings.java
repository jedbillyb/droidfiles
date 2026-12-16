package nz.jed.adbkeeper;

import android.content.Context;
import android.util.SizeF;
import android.widget.RemoteViews;

public class SharesSettings extends Plain {
    String which() { return Look.SHARES; }

    String name() { return "Portfolio widget"; }

    RemoteViews widget(SizeF size) { return SharesWidget.views(this, size); }

    void redraw(Context c) { SharesWidget.draw(c); }

    void fill() {
        heading("Appearance");
        theme();
        heading("Show");
        toggle("Today's change", null, "s_today", true);
        toggle("All-time change", null, "s_all", true);
        toggle("Split bar", "One bar showing where your money sits", "s_bar", true);
        toggle("Holdings", "Top 3 by value", "s_holdings", true);
        toggle("Hide balance", "Shows •••• until you tap the widget", "s_hide", false);
        heading("Data");
        choose("Refresh", "s_every", 30, new int[] { 15, 30, 60, 120 }, new String[] { "Every 15 min", "Every 30 min", "Every hour", "Every 2 hours" });
        choose("Tapping opens", "s_open", 0, new int[] { 0, 1 }, new String[] { "Sharesies", "Portfolio list" });
    }
}
