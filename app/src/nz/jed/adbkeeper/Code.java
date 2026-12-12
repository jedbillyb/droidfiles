package nz.jed.adbkeeper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds one-time codes in text and remembers the latest one. */
class Code {
    static volatile String code;
    static volatile long at;
    static volatile boolean pasted;

    static final Pattern KEYWORD = Pattern.compile(
        "(?i)(code|otp|verif|passcode|\\bpin\\b|one[- ]?time|2fa|two[- ]factor|log ?in|sign[- ]?in|security|authenticat|confirm|token|kode)");
    static final Pattern NUM = Pattern.compile("(?<![\\d$£€.,/:#])(\\d{3}[ -]\\d{3}|\\d{4,8})(?![\\d%.,:/]|\\s?(?:am|pm|kg|km|mb|gb)\\b)");

    static String find(String text) {
        if (text == null || !KEYWORD.matcher(text).find()) return null;
        Matcher m = NUM.matcher(text);
        String best = null;
        int bestScore = -1;
        while (m.find()) {
            String d = m.group(1).replaceAll("\\D", "");
            int score = d.length() == 6 ? 3 : (d.length() >= 5 ? 2 : 1);
            if (d.length() == 4 && d.matches("(19|20)\\d\\d")) score = 0;
            if (score > bestScore) { best = d; bestScore = score; }
        }
        return best;
    }

    static boolean fresh() {
        return code != null && !pasted && System.currentTimeMillis() - at < 180000;
    }
}
