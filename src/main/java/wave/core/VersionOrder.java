package wave.core;

import java.util.regex.*;

/** Сравнение номеров версий: 47.10 больше 47.9, 21.1.5-beta меньше 21.1.5. */
public final class VersionOrder {
    private static final Pattern PART = Pattern.compile("\\d+|[A-Za-z]+");

    private VersionOrder() {}

    public static int compare(String a, String b) {
        Matcher x = PART.matcher(a), y = PART.matcher(b);
        while (true) {
            boolean hasX = x.find(), hasY = y.find();
            if (!hasX && !hasY) return 0;
            if (!hasX) return tail(y.group(), y);
            if (!hasY) return -tail(x.group(), x);
            String p = x.group(), q = y.group();
            boolean dp = Character.isDigit(p.charAt(0)), dq = Character.isDigit(q.charAt(0));
            int c = dp && dq ? new java.math.BigInteger(p).compareTo(new java.math.BigInteger(q))
                    : dp ? 1 : dq ? -1 : p.compareToIgnoreCase(q);
            if (c != 0) return c;
        }
    }

    /** Знак сравнения «ничего» с оставшимся хвостом: слова (beta, rc) идут раньше выпуска, нули не считаются. */
    private static int tail(String first, Matcher rest) {
        String p = first;
        while (true) {
            if (!Character.isDigit(p.charAt(0))) return 1;
            if (!p.matches("0+")) return -1;
            if (!rest.find()) return 0;
            p = rest.group();
        }
    }
}
