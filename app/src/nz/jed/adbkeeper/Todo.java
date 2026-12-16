package nz.jed.adbkeeper;

import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** The whole to-do list: add, tick, untick. */
public class Todo extends Screen {
    String draft = "";
    /** Opened from the widget's plus: keyboard straight up, enter adds it and closes. */
    boolean adding;
    EditText in;
    TextView state;
    /** Views above the list, which stay put so the keyboard does too. */
    int top;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (b != null) draft = b.getString("draft", "");
        build();
        mode();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        mode();
        if (hasWindowFocus()) keyboard();
    }

    void mode() {
        adding = "add".equals(getIntent().getAction());
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | (adding
            ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN));
        if (adding) in.requestFocus();
        else box.requestFocus();
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) keyboard();
    }

    void keyboard() {
        if (!adding) return;
        in.requestFocus();
        WindowInsetsController ic = in.getWindowInsetsController();
        if (ic != null) ic.show(WindowInsets.Type.ime());
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("draft", draft);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fill();
        sync();
    }

    /** Carries on after the screen has closed. */
    void sync() {
        final Context c = getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                Widget.draw(c);
                Notes.sync(c);
                Widget.draw(c);
                runOnUiThread(new Runnable() {
                    public void run() { if (!isDestroyed()) fill(); }
                });
            }
        }).start();
    }

    void build() {
        begin("To do");
        box.setFocusableInTouchMode(true);
        in = new EditText(this);
        in.setHint("Add a to-do");
        in.setText(draft);
        in.setSelection(draft.length());
        in.setTextSize(18);
        in.setTextColor(cText);
        in.setHintTextColor(cSub);
        in.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES | EditorInfo.TYPE_TEXT_FLAG_AUTO_CORRECT);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setPadding(dp(20), dp(18), dp(20), dp(18));
        in.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable e) { draft = e.toString(); }
        });
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
                boolean blank = draft.trim().isEmpty();
                if (!blank) {
                    Notes.add(Todo.this, draft);
                    in.setText("");
                    sync();
                }
                if (adding) finishAndRemoveTask();
                else if (blank) return false;
                else fill();
                return true;
            }
        });
        section("New");
        state = (TextView) box.getChildAt(box.getChildCount() - 2);
        group.addView(in, row());
        show();
        top = box.getChildCount();
    }

    /** Redraws the list only. */
    void fill() {
        box.removeViews(top, box.getChildCount() - top);
        state.setText(Notes.failed(this) ? "Offline: changes send when you're back on" : "New");
        List<Notes.Item> all = Notes.items(this);
        int open = 0;
        for (Notes.Item i : all) if (!i.done) open++;
        section(open == 0 ? (Notes.loaded(this) ? "All done" : "Loading...") : open + (open == 1 ? " thing to do" : " things to do"));
        for (Notes.Item i : all) if (!i.done) add(i);
        if (open < all.size()) {
            section("Done");
            for (int k = all.size() - 1; k >= 0; k--) if (all.get(k).done) add(all.get(k));
        }
        close();
    }

    LinearLayout.LayoutParams row() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (group.getChildCount() > 0) lp.topMargin = dp(2);
        return lp;
    }

    void add(final Notes.Item i) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(20), dp(14), dp(16), dp(14));
        r.setMinimumHeight(dp(56));
        ImageView tick = new ImageView(this);
        tick.setImageResource(i.done ? R.drawable.w_done : R.drawable.w_open);
        tick.setColorFilter(cHead);
        r.addView(tick, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView t = new TextView(this);
        t.setText(i.label());
        t.setTextSize(18);
        t.setTextColor(i.done ? cSub : cText);
        if (i.done) t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        t.setPadding(dp(16), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.setContentDescription(i.label() + (i.done ? ", done" : ", not done"));
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Notes.set(Todo.this, i.raw, !i.done);
                fill();
                sync();
            }
        });
        group.addView(r, row());
    }
}
