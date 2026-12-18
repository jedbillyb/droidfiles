package nz.jed.adbkeeper;

import android.content.Context;
import android.content.Intent;
import android.util.SizeF;
import android.widget.RemoteViews;
import android.widget.Toast;

public class ChartSettings extends Plain {
    private static final int PICK = 7;

    String which() { return "t_"; }

    String name() { return "Chart widget"; }

    RemoteViews widget(SizeF size) { return Chart.views(this, size); }

    void redraw(Context c) { Chart.draw(c); }

    void fill() {
        heading("Data");
        int n = Holdings.count(this);
        value("Import Sharesies CSV", n == 0 ? "None yet" : n + " trades", new Runnable() {
            public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "text/csv", "text/comma-separated-values", "text/plain", "application/csv", "application/vnd.ms-excel" });
                startActivityForResult(i, PICK);
            }
        });
        String when = Holdings.when(Holdings.fetched(this));
        value("Refresh prices", when == null ? "Never" : when, new Runnable() {
            public void run() { fetch(); }
        });
        java.util.List<String> ports = Holdings.portfolios(this);
        if (ports.size() > 1) {
            heading("Portfolios");
            for (String pf : ports) toggle(pf, null, Holdings.portKey(pf), !pf.toLowerCase(java.util.Locale.ROOT).contains("high-growth"));
        }
        heading("Appearance");
        theme();
        heading("Home screen");
        value("Add to home screen", "", new Runnable() {
            public void run() { Chart.pin(ChartSettings.this); }
        });
    }

    private void fetch() {
        Toast.makeText(this, "Getting prices", Toast.LENGTH_SHORT).show();
        final Context c = getApplicationContext();
        new Thread() {
            public void run() {
                final boolean ok = Holdings.fetch(c);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!ok) Toast.makeText(c, "Couldn't get prices, try again later", Toast.LENGTH_LONG).show();
                        changed();
                    }
                });
            }
        }.start();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        int n;
        try {
            n = Holdings.save(this, Holdings.slurp(getContentResolver().openInputStream(data.getData())));
        } catch (Exception e) {
            n = 0;
        }
        if (n == 0) {
            Toast.makeText(this, "Nothing found in that file. Use a Sharesies holdings report or transaction report (CSV)", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, n + " trades imported", Toast.LENGTH_SHORT).show();
        changed();
        fetch();
    }
}
