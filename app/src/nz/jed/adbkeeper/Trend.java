package nz.jed.adbkeeper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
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

    /**
     * {day, value} for the last 30 days. Uses the imported holdings' daily prices when there are any,
     * scaled so the last point is today's live total; otherwise the days logged on the phone.
     */
    static double[][] points(Context c, List<Shares.Row> rows, double live) {
        try {
            if (Holdings.any(c)) {
                Holdings.Series h = Holdings.build(c, false);
                int n = h.day.length;
                if (n >= 3 && h.value[n - 1] > 0 && !Double.isNaN(live)) {
                    int to = h.day[n - 1], a = n - 1;
                    while (a > 0 && h.day[a - 1] >= to - DAYS) a--;
                    if (n - a >= 3) {
                        double k = live / h.value[n - 1];
                        double[][] out = new double[n - a][];
                        for (int i = a; i < n; i++) out[i - a] = new double[] { h.day[i] - (to - DAYS), h.value[i] * k };
                        return out;
                    }
                }
            }
        } catch (Exception e) {
            // fall back to the phone's own log
        }
        return logged(c, rows);
    }

    /** {day, value} for each day that has every portfolio in it, oldest first. */
    static double[][] logged(Context c, List<Shares.Row> rows) {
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

    /**
     * 120 x 40dp at the screen's own density: a smooth line with a soft fill under it, scaled to its own
     * highs and lows so moves show. The dotted line is what was put in, when it falls inside that range.
     */
    static Bitmap draw(Context c, double[][] points, double cost, int line, int base) {
        float dp = c.getResources().getDisplayMetrics().density;
        Bitmap b = Bitmap.createBitmap(Math.round(120 * dp), Math.round(40 * dp), Bitmap.Config.ARGB_8888);
        b.setDensity(c.getResources().getDisplayMetrics().densityDpi);
        Canvas g = new Canvas(b);
        g.scale(dp, dp);
        double low = points[0][1], high = low;
        for (double[] p : points) {
            low = Math.min(low, p[1]);
            high = Math.max(high, p[1]);
        }
        double pad = Math.max((high - low) * 0.12, Math.abs(high) * 0.002 + 0.01);
        low -= pad;
        high += pad;
        double span = high - low, start = points[0][0], days = Math.max(1, points[points.length - 1][0] - start);
        final float top = 4, bottom = 37, left = 1, right = 115;
        int n = points.length;
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) {
            xs[i] = (float) (left + (right - left) * (points[i][0] - start) / days);
            ys[i] = (float) (bottom - (bottom - top) * (points[i][1] - low) / span);
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (cost > low && cost < high) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(base);
            p.setStrokeWidth(1);
            p.setPathEffect(new DashPathEffect(new float[] { 2, 3 }, 0));
            float y = (float) (bottom - (bottom - top) * (cost - low) / span);
            Path dots = new Path();
            dots.moveTo(0, y);
            dots.lineTo(120, y);
            g.drawPath(dots, p);
            p.setPathEffect(null);
        }
        // Smooth curve through the points (Catmull-Rom as cubic Beziers)
        Path path = new Path();
        path.moveTo(xs[0], ys[0]);
        for (int i = 0; i < n - 1; i++) {
            int i0 = Math.max(0, i - 1), i2 = i + 1, i3 = Math.min(n - 1, i + 2);
            float c1x = xs[i] + (xs[i2] - xs[i0]) / 6, c1y = ys[i] + (ys[i2] - ys[i0]) / 6;
            float c2x = xs[i2] - (xs[i3] - xs[i]) / 6, c2y = ys[i2] - (ys[i3] - ys[i]) / 6;
            c1y = Math.max(top - 2, Math.min(bottom + 2, c1y));
            c2y = Math.max(top - 2, Math.min(bottom + 2, c2y));
            path.cubicTo(c1x, c1y, c2x, c2y, xs[i2], ys[i2]);
        }
        Path fill = new Path(path);
        fill.lineTo(xs[n - 1], 40);
        fill.lineTo(xs[0], 40);
        fill.close();
        p.setStyle(Paint.Style.FILL);
        int clear = line & 0x00FFFFFF;
        p.setShader(new LinearGradient(0, top, 0, 40, (0x40 << 24) | clear, clear, Shader.TileMode.CLAMP));
        g.drawPath(fill, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(line);
        p.setStrokeWidth(1.6f);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        g.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor((0x38 << 24) | clear);
        g.drawCircle(xs[n - 1], ys[n - 1], 4.5f, p);
        p.setColor(line);
        g.drawCircle(xs[n - 1], ys[n - 1], 2.4f, p);
        return b;
    }
}
