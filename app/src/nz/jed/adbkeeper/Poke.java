package nz.jed.adbkeeper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Sent over adb by the server when the list changes, so the widget updates straight away. */
public class Poke extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Shares.refresh(c);
        Chart.draw(c);
        Widget.refresh(c, goAsync());
    }
}
