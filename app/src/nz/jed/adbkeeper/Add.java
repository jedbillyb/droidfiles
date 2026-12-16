package nz.jed.adbkeeper;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The widget's plus: one field and an Add button over the home screen. Enter adds it and closes. */
public class Add extends Activity {
    private EditText input;

    private int dp(int d) { return Math.round(d * getResources().getDisplayMetrics().density); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Look k = new Look(this, Look.CAL);
        getWindow().setDecorFitsSystemWindows(false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x66000000);
        root.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        final LinearLayout sheet = new LinearLayout(this);
        sheet.setGravity(Gravity.CENTER_VERTICAL);
        sheet.setClickable(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(k.now(this, k.bg));
        g.setCornerRadii(new float[] { dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0 });
        sheet.setBackground(g);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                int under = i.getInsets(WindowInsets.Type.ime() | WindowInsets.Type.systemBars()).bottom;
                sheet.setPadding(dp(16), dp(16), dp(16), dp(16) + under);
                return WindowInsets.CONSUMED;
            }
        });

        input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setHint("Add a to-do");
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        input.setTextColor(k.now(this, k.text));
        input.setHintTextColor(k.now(this, k.muted));
        input.setBackground(box(k.now(this, k.panel)));
        input.setPadding(dp(16), 0, dp(16), 0);
        input.getTextCursorDrawable().setTintList(ColorStateList.valueOf(k.now(this, k.text)));
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) add();
                return true;
            }
        });
        sheet.addView(input, new LinearLayout.LayoutParams(0, dp(52), 1));

        TextView add = new TextView(this);
        add.setText("Add");
        add.setGravity(Gravity.CENTER);
        add.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        add.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        add.setTextColor(k.now(this, k.bg));
        add.setBackground(box(k.now(this, k.text)));
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { add(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(52));
        lp.leftMargin = dp(8);
        sheet.addView(add, lp);
        root.addView(sheet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        input.requestFocus();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) input.getWindowInsetsController().show(WindowInsets.Type.ime());
    }

    private GradientDrawable box(int colour) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(colour);
        g.setCornerRadius(dp(16));
        return g;
    }

    private void add() {
        String s = input.getText().toString().trim();
        if (!s.isEmpty()) {
            final Context c = getApplicationContext();
            Notes.add(c, s);
            new Thread(new Runnable() {
                public void run() {
                    Widget.draw(c);
                    Notes.sync(c);
                    Widget.draw(c);
                }
            }).start();
        }
        finish();
    }
}
