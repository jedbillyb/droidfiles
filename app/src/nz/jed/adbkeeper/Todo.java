package nz.jed.adbkeeper;

import android.content.Intent;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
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
    boolean typing;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        typing = "add".equals(getIntent().getAction());
        if (b != null) draft = b.getString("draft", "");
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        typing = "add".equals(i.getAction());
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("draft", draft);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
        sync();
    }

    void sync() {
        Widget.draw(this);
        new Thread(new Runnable() {
            public void run() {
                Notes.sync(Todo.this);
                Widget.draw(Todo.this);
                runOnUiThread(new Runnable() {
                    public void run() { if (!isDestroyed()) build(); }
                });
            }
        }).start();
    }

    void build() {
        begin("To do");
        List<Notes.Item> all = Notes.items(this);
        final EditText in = new EditText(this);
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
        in.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean f) { if (v.isAttachedToWindow()) typing = f; }
        });
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
                if (draft.trim().isEmpty()) return false;
                Notes.add(Todo.this, draft);
                draft = "";
                typing = true;
                build();
                sync();
                return true;
            }
        });
        section(Notes.failed(this) ? "Offline: changes send when you're back on" : "New");
        group.addView(in, row());

        int open = 0;
        for (Notes.Item i : all) if (!i.done) open++;
        section(open == 0 ? (Notes.loaded(this) ? "All done" : "Loading...") : open + (open == 1 ? " thing to do" : " things to do"));
        for (Notes.Item i : all) if (!i.done) add(i);
        if (open < all.size()) {
            section("Done");
            for (int k = all.size() - 1; k >= 0; k--) if (all.get(k).done) add(all.get(k));
        }
        show();
        if (typing) {
            in.requestFocus();
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            in.post(new Runnable() {
                public void run() {
                    android.view.WindowInsetsController ic = in.getWindowInsetsController();
                    if (ic != null) ic.show(android.view.WindowInsets.Type.ime());
                }
            });
        }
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
                build();
                sync();
            }
        });
        group.addView(r, row());
    }
}
