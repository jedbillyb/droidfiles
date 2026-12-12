package nz.jed.adbkeeper;

import android.app.Notification;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

/** Copies one-time codes from any app's notification (texts, email, WhatsApp...). */
public class Otp extends NotificationListenerService {
    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (!getSharedPreferences("j", 0).getBoolean("copy", true)) return;
        String pkg = sbn.getPackageName();
        if (pkg.equals(getPackageName()) || pkg.equals("android") || pkg.equals("com.android.systemui")) return;
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        String c = Code.find(text(n.extras));
        if (c == null) return;
        if (c.equals(Code.code) && System.currentTimeMillis() - Code.at < 120000) return;
        Code.code = c;
        Code.at = System.currentTimeMillis();
        Code.pasted = false;
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        cm.setPrimaryClip(ClipData.newPlainText("Code", c));
        Log.i("JedTools", "copied code from " + pkg);
        Paste.tryNow();
    }

    static String text(Bundle e) {
        if (e == null) return null;
        StringBuilder sb = new StringBuilder();
        add(sb, e.getCharSequence(Notification.EXTRA_TITLE));
        Parcelable[] msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            // Chat apps: only the newest message, so old codes aren't re-copied.
            add(sb, ((Bundle) msgs[msgs.length - 1]).getCharSequence("text"));
        } else {
            add(sb, e.getCharSequence(Notification.EXTRA_TEXT));
            add(sb, e.getCharSequence(Notification.EXTRA_BIG_TEXT));
            add(sb, e.getCharSequence(Notification.EXTRA_SUB_TEXT));
        }
        return sb.toString();
    }

    static void add(StringBuilder sb, CharSequence cs) {
        if (cs != null) sb.append(cs).append('\n');
    }
}
