package nz.jed.adbkeeper;

import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Pick which Sharesies portfolios go in the combined widget. */
public class SharesSetup extends Screen implements SharedPreferences.OnSharedPreferenceChangeListener {
    static final int BIND = 1, CONFIGURE = 2;
    int pending = 0;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (b != null) pending = b.getInt("pending");
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("pending", pending);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Shares.prefs(this).registerOnSharedPreferenceChangeListener(this);
        Shares.refresh(this);
        build();
    }

    @Override
    protected void onPause() {
        Shares.prefs(this).unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String k) { build(); }

    void build() {
        begin("Sharesies");
        List<Shares.Row> rows = Shares.rows(this);
        if (!rows.isEmpty()) section("Portfolios");
        for (final Shares.Row r : rows) {
            String s = (r.message != null ? r.message + "  " : "") + (r.value == null ? "" : r.value) + (r.value != null && r.change != null ? "  " : "") + (r.change == null ? "" : r.change)
                + (r.sum.counted ? "" : "  (hidden)");
            String when = r.updated != null ? r.updated + "." : r.at == 0 ? "Nothing read yet."
                : "Last changed " + new SimpleDateFormat("EEE d MMM, h:mma", Locale.ENGLISH).format(new Date(r.at)) + ".";
            item(r.name, s, when + " Tap to rename, change or remove.", null, null, new View.OnClickListener() {
                public void onClick(View v) { edit(r); }
            });
        }
        section("Set up");
        item("Add a portfolio", "Tap, then pick one on the Sharesies screen",
            "Do this once for each portfolio. Android asks for permission the first time.", null, null, new View.OnClickListener() {
                public void onClick(View v) { add(); }
            });
        item("Put the widget on the home screen", "Tap to add it", "The total, up or down, today, and the portfolios above.", null, null, new View.OnClickListener() {
            public void onClick(View v) { SharesWidget.pin(SharesSetup.this); }
        });
        show();
    }

    void add() {
        pending = Shares.host(this).allocateAppWidgetId();
        try {
            if (AppWidgetManager.getInstance(this).bindAppWidgetIdIfAllowed(pending, Shares.LARGE, Shares.size())) {
                configure(pending);
            } else {
                startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, Shares.LARGE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, Shares.size()), BIND);
            }
        } catch (RuntimeException e) {
            fail("Couldn't reach the Sharesies widget: " + e.getMessage());
        }
    }

    void configure(int id) {
        pending = id;
        AppWidgetProviderInfo p = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
        if (p == null) { fail("Sharesies widget not found"); return; }
        if (p.configure == null) { done(); return; }
        try {
            Shares.host(this).startAppWidgetConfigureActivityForResult(this, id, 0, CONFIGURE, null);
        } catch (RuntimeException e) {
            fail("Couldn't open the Sharesies screen: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent d) {
        if (pending == 0) return;
        if (req == BIND) {
            if (res == RESULT_OK) configure(pending);
            else fail("Not allowed");
        } else if (req == CONFIGURE) {
            if (res == RESULT_OK) done();
            else fail("Nothing picked");
        }
    }

    void done() {
        Shares.add(this, pending);
        pending = 0;
        build();
    }

    void fail(String s) {
        // Changing one that is already saved and backing out must not delete it
        if (pending != 0 && !Shares.ids(this).contains(pending)) Shares.host(this).deleteAppWidgetId(pending);
        pending = 0;
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    void edit(final Shares.Row r) {
        new AlertDialog.Builder(this).setTitle(r.name)
            .setItems(new String[] { "Rename", "Change portfolio", r.sum.counted ? "Hide from the widget" : "Show on the widget", "Remove" }, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int i) {
                    if (i == 0) rename(r);
                    else if (i == 1) configure(r.id);
                    else if (i == 2) { Shares.count(SharesSetup.this, r.id, !r.sum.counted); build(); }
                    else { Shares.remove(SharesSetup.this, r.id); build(); }
                }
            }).show();
    }

    void rename(final Shares.Row r) {
        final EditText e = new EditText(this);
        e.setSingleLine();
        e.setText(r.name);
        e.selectAll();
        new AlertDialog.Builder(this).setTitle("Rename").setView(e).setNegativeButton("Cancel", null)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int i) {
                    String n = e.getText().toString().trim();
                    SharedPreferences.Editor p = Shares.prefs(SharesSetup.this).edit();
                    if (n.isEmpty()) p.remove("name" + r.id); else p.putString("name" + r.id, n);
                    p.apply();
                    SharesWidget.draw(SharesSetup.this);
                }
            }).show();
    }
}
