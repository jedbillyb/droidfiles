package nz.jed.adbkeeper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The portfolio widget's 30-day line. The last numbers of each day are kept on the phone, per portfolio. */
class Trend {
    static final int DAYS = 30;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("trend", Context.MODE_PRIVATE);
    }

    /** Remembers today's numbers as "id:value:put in" per portfolio, and forgets days older than the chart. */
    static synchronized void log(Context c, List<Shares.Row> rows) {
        StringBuilder b = new StringBuilder();
        for (Shares.Row r : rows) {
            if (Double.isNaN(r.sum.value) || Double.isNaN(r.sum.gain)) continue;
            b.append(b.length() > 0 ? ";" : "").append(r.id).append(':').append(r.sum.value).append(':').append(r.sum.value - r.sum.gain);
        }
        if (b.length() == 0) return;
        LocalDate today = LocalDate.now();
        SharedPreferences.Editor e = prefs(c).edit().putString(today.toString(), b.toString());
        String oldest = today.minusDays(DAYS).toString();
        for (String k : prefs(c).getAll().keySet()) if (k.compareTo(oldest) < 0) e.remove(k);
        e.apply();
    }

    /** {day, value} for each day that has every portfolio in it, oldest first. */
    static double[][] points(Context c, List<Shares.Row> rows) {
        double[][] out = new double[DAYS + 1][];
        int n = 0;
        LocalDate first = LocalDate.now().minusDays(DAYS);
        for (int d = 0; d <= DAYS; d++) {
            String s = prefs(c).getString(first.plusDays(d).toString(), null);
            if (s == null) continue;
            Map<String, Double> day = new HashMap<String, Double>();
            for (String p : s.split(";")) day.put(p.split(":")[0], Double.parseDouble(p.split(":")[1]));
            double sum = 0;
            for (Shares.Row r : rows) sum += day.containsKey("" + r.id) ? day.get("" + r.id) : Double.NaN;
            if (!Double.isNaN(sum)) out[n++] = new double[] { d, sum };
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /** 120 x 40dp at the screen's own density. The dotted line is what was put in. */
    static Bitmap draw(Context c, double[][] points, double cost, int line, int base) {
        float dp = c.getResources().getDisplayMetrics().density;
        Bitmap b = Bitmap.createBitmap(Math.round(120 * dp), Math.round(40 * dp), Bitmap.Config.ARGB_8888);
        b.setDensity(c.getResources().getDisplayMetrics().densityDpi);
        Canvas g = new Canvas(b);
        g.scale(dp, dp);
        double low = cost, high = cost;
        for (double[] p : points) {
            low = Math.min(low, p[1]);
            high = Math.max(high, p[1]);
        }
        double span = Math.max(high - low, 0.01), start = points[0][0], days = points[points.length - 1][0] - start;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(base);
        p.setStrokeWidth(1);
        p.setPathEffect(new DashPathEffect(new float[] { 2, 3 }, 0));
        float y = (float) (36 - 32 * (cost - low) / span);
        Path dots = new Path();
        dots.moveTo(2, y);
        dots.lineTo(118, y);
        g.drawPath(dots, p);
        Path path = new Path();
        float x = 0;
        for (int i = 0; i < points.length; i++) {
            x = (float) (2 + 115 * (points[i][0] - start) / days);
            y = (float) (36 - 32 * (points[i][1] - low) / span);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        p.setPathEffect(null);
        p.setColor(line);
        p.setStrokeWidth(2);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        g.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        g.drawCircle(x, y, 3, p);
        return b;
    }
}
