package nz.jed.adbkeeper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;

/** The mark from the installed Sharesies app's own icon, cropped, for the widget to tint. */
class Logo {
    private static final int PROBE = 216;
    private static Bitmap mark;

    /** The mark at the given height in dp, or null if the app is missing or its icon has no separate mark. */
    static synchronized Bitmap get(Context c, int dp) {
        if (mark != null) return mark;
        try {
            Drawable icon = c.getPackageManager().getApplicationIcon(Shares.PKG);
            if (!(icon instanceof AdaptiveIconDrawable)) return null;
            Drawable d = ((AdaptiveIconDrawable) icon).getMonochrome();
            if (d == null) d = ((AdaptiveIconDrawable) icon).getForeground();
            if (d == null) return null;
            d = d.mutate();

            Bitmap probe = Bitmap.createBitmap(PROBE, PROBE, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, PROBE, PROBE);
            d.draw(new Canvas(probe));
            int[] px = new int[PROBE * PROBE];
            probe.getPixels(px, 0, PROBE, 0, 0, PROBE, PROBE);
            int l = PROBE, t = PROBE, r = -1, b = -1;
            for (int i = 0; i < px.length; i++) {
                if (px[i] >>> 24 < 16) continue;
                int x = i % PROBE, y = i / PROBE;
                l = Math.min(l, x);
                r = Math.max(r, x);
                t = Math.min(t, y);
                b = Math.max(b, y);
            }
            if (r < 0) return null;

            // Draw it again at its final size, so the edges stay sharp.
            float h = dp * c.getResources().getDisplayMetrics().density, scale = h / (b - t + 1);
            Bitmap out = Bitmap.createBitmap(Math.max(1, (int) Math.ceil((r - l + 1) * scale)), Math.max(1, (int) Math.ceil(h)), Bitmap.Config.ARGB_8888);
            Canvas k = new Canvas(out);
            k.translate(-l * scale, -t * scale);
            int full = Math.round(PROBE * scale);
            d.setBounds(0, 0, full, full);
            d.draw(k);
            return mark = out;
        } catch (Exception e) {
            Log.w("JedTools", "no Sharesies logo: " + e);
            return null;
        }
    }
}
