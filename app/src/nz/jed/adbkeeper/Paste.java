package nz.jed.adbkeeper;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.text.InputType;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Types a fresh code into the focused code box (once, within 3 minutes).
 *  Also passes the volume buttons to Quiet. */
public class Paste extends AccessibilityService {
    static Paste inst;
    static final Pattern OTP_FIELD = Pattern.compile("(?i)(code|otp|verif|pin|digit|token|2fa|one[- ]?time|security|passcode)");

    @Override protected void onServiceConnected() { inst = this; }
    @Override public boolean onUnbind(android.content.Intent i) { inst = null; return super.onUnbind(i); }
    @Override public void onInterrupt() { }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (Code.fresh()) fill();
    }

    @Override
    protected boolean onKeyEvent(android.view.KeyEvent e) { return Quiet.key(this, e); }

    static void tryNow() {
        if (inst != null) inst.fill();
    }

    void fill() {
        if (!Code.fresh() || !getSharedPreferences("j", 0).getBoolean("paste", true)) return;
        AccessibilityNodeInfo f = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (f == null || !f.isEditable()) return;
        CharSequence pk = f.getPackageName();
        if (pk != null && (pk.toString().equals("com.android.systemui") || pk.toString().contains("launcher"))) return;
        String code = Code.code;
        // Split boxes: one editable per digit.
        AccessibilityNodeInfo p = f.getParent();
        if (p != null) {
            List<AccessibilityNodeInfo> boxes = new ArrayList<AccessibilityNodeInfo>();
            for (int i = 0; i < p.getChildCount(); i++) {
                AccessibilityNodeInfo ch = p.getChild(i);
                if (ch != null && ch.isEditable()) boxes.add(ch);
            }
            if (boxes.size() >= 4 && boxes.size() == code.length()) {
                for (int i = 0; i < boxes.size(); i++) set(boxes.get(i), code.substring(i, i + 1));
                Code.pasted = true;
                return;
            }
        }
        if (!looksOtp(f)) return;
        CharSequence cur = f.getText();
        if (cur != null && cur.length() > 0 && !f.isShowingHintText()) return; // don't overwrite
        set(f, code);
        Code.pasted = true;
    }

    static boolean looksOtp(AccessibilityNodeInfo f) {
        int it = f.getInputType();
        if ((it & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_NUMBER) return true;
        int max = f.getMaxTextLength();
        if (max >= 4 && max <= 8) return true;
        StringBuilder sb = new StringBuilder();
        if (f.getHintText() != null) sb.append(f.getHintText()).append(' ');
        if (f.getViewIdResourceName() != null) sb.append(f.getViewIdResourceName()).append(' ');
        if (f.getContentDescription() != null) sb.append(f.getContentDescription()).append(' ');
        if (f.isShowingHintText() && f.getText() != null) sb.append(f.getText());
        return OTP_FIELD.matcher(sb).find();
    }

    static void set(AccessibilityNodeInfo n, String s) {
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s);
        n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }
}
