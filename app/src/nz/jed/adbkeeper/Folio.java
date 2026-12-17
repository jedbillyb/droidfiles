package nz.jed.adbkeeper;

import java.util.List;
import java.util.Locale;

/** The sums behind the Sharesies widget. No Android in here, so it can be tested on its own. */
class Folio {
    /** One portfolio. NaN means not known. */
    static class Item {
        boolean counted = true;
        double value = Double.NaN;
        /** Simple return as a fraction, and how far off its rounding can be. */
        double rate = Double.NaN, slack;
        /** Up or down in dollars, worked out from the return. */
        double gain = Double.NaN;
        /** Change since the start of the day, and the value it started from. */
        double today = Double.NaN, start = Double.NaN;
    }

    static class Total {
        double value, gain = Double.NaN, rate = Double.NaN, today = Double.NaN, todayRate = Double.NaN;
        boolean any;
    }

    /** "$1,234.50" or "-5.2%" as a number, NaN if there isn't one. */
    static double number(String s) {
        if (s == null) return Double.NaN;
        String d = s.replaceAll("[^0-9.]", "");
        try {
            double n = Double.parseDouble(d);
            return s.matches("(?s)[^0-9]*[-\u2212\u2013(][^0-9]*[0-9].*") ? -n : n;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    static Item item(String value, String change) {
        Item i = new Item();
        i.value = number(value);
        double pc = number(change);
        if (Double.isNaN(pc) || Double.isNaN(i.value) || pc <= -100) return i;
        i.rate = pc / 100;
        String d = change.replaceAll("[^0-9.]", "");
        int places = d.indexOf('.') < 0 ? 0 : d.length() - d.indexOf('.') - 1;
        i.slack = Math.pow(10, -places) / 100;
        i.gain = i.value * i.rate / (1 + i.rate);
        return i;
    }

    /**
     * Today's change against the first reading of the day. Money put in or taken out moves the value
     * but not the gain, so when the two disagree by more than rounding the gain is the one to trust.
     */
    static void since(Item i, double value, double gain) {
        if (Double.isNaN(i.gain) || Double.isNaN(value) || Double.isNaN(gain)) return;
        double dv = i.value - value, dg = i.gain - gain;
        i.today = Math.abs(dv - dg) <= Math.max(i.value, value) * i.slack * 1.1 + 0.02 ? dv : dg;
        i.start = i.value - i.today;
    }

    static Total total(List<Item> l) {
        Total t = new Total();
        double cost = 0, gain = 0, today = 0, start = 0;
        boolean g = false, d = false;
        for (Item i : l) {
            if (!i.counted || Double.isNaN(i.value)) continue;
            t.any = true;
            t.value += i.value;
            if (!Double.isNaN(i.gain)) { g = true; gain += i.gain; cost += i.value - i.gain; }
            if (!Double.isNaN(i.today)) { d = true; today += i.today; start += i.start; }
        }
        if (g) { t.gain = gain; t.rate = cost > 0 ? gain / cost : 0; }
        if (d) { t.today = today; t.todayRate = start > 0 ? today / start : 0; }
        return t;
    }

    static String money(double v) { return (cents(v) < 0 ? "\u2212" : "") + String.format(Locale.ENGLISH, "$%,.2f", Math.abs(v)); }

    static String signed(double v) { return (cents(v) > 0 ? "+" : "") + money(v); }

    static String percent(double r) {
        long n = Math.round(r * 10000);
        return (n > 0 ? "+" : n < 0 ? "\u2212" : "") + String.format(Locale.ENGLISH, "%.2f%%", Math.abs(r * 100));
    }

    /** The same to one decimal, for where room is short. */
    static String percentShort(double r) {
        long n = Math.round(r * 1000);
        return (n > 0 ? "+" : n < 0 ? "\u2212" : "") + String.format(Locale.ENGLISH, "%.1f%%", Math.abs(n) / 10.0);
    }

    static long cents(double v) { return Math.round(v * 100); }
}
