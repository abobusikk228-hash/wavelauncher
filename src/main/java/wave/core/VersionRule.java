package wave.core;

import static wave.core.Lang.t;

import com.google.gson.JsonElement;

import java.math.BigInteger;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Условие на версию мода. Fabric и Quilt пишут его как «>=0.6 <0.7», Forge и NeoForge как «[0.6,0.7)»,
 * и сравнивают версии они тоже по-разному. Здесь повторены оба способа: иначе лаунчер
 * ругался бы на моды, с которыми игра запускается, или молчал о тех, с которыми нет.
 */
public final class VersionRule {
    public static final VersionRule ANY = new VersionRule(List.of(List.of()), false);

    private record Bound(String op, String version) {}

    /** Подходит, если выполнены все условия хотя бы одной из групп. */
    private final List<List<Bound>> groups;
    private final boolean maven;

    private VersionRule(List<List<Bound>> groups, boolean maven) {
        this.groups = groups;
        this.maven = maven;
    }

    /** Запись Fabric: строка или список строк, из которых хватает одной. */
    static VersionRule fabric(JsonElement e) {
        List<String> parts = new ArrayList<>();
        if (e != null && e.isJsonPrimitive()) parts.add(e.getAsString());
        else if (e != null && e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) if (x.isJsonPrimitive()) parts.add(x.getAsString());
        return fabric(parts);
    }

    static VersionRule fabric(List<String> any) {
        List<List<Bound>> groups = new ArrayList<>();
        for (String s : any) {
            List<Bound> g = new ArrayList<>();
            for (String part : s.strip().split("\\s+")) {
                if (part.isEmpty() || part.equals("*")) continue;
                String op = "=";
                for (String o : new String[]{">=", "<=", ">", "<", "=", "~", "^"}) if (part.startsWith(o)) {
                    op = o;
                    part = part.substring(o.length());
                    break;
                }
                if (!term(op, part, g)) return ANY;
            }
            if (g.isEmpty()) return ANY;
            groups.add(g);
        }
        return groups.isEmpty() ? ANY : new VersionRule(groups, false);
    }

    /** Раскладывает ~1.2, ^1.2 и 1.2.x на обычные границы. false, если запись не понять. */
    private static boolean term(String op, String v, List<Bound> out) {
        String[] p = v.replaceFirst("\\+.*", "").split("\\.");
        int wild = 0;
        while (wild < p.length && !p[wild].matches("[xX*]")) wild++;
        if (wild < p.length) {
            if (!op.equals("=") || wild == 0) return false;
            String[] base = Arrays.copyOf(p, wild);
            out.add(new Bound(">=", String.join(".", base) + "-"));
            return next(base, wild - 1, out);
        }
        Sem s = Sem.of(v);
        if (s == null) {
            if (op.equals("<") || op.equals(">")) return false;
            out.add(new Bound("=", v));
            return true;
        }
        if (op.equals("~") || op.equals("^")) {
            out.add(new Bound(">=", v));
            return next(new String[]{"" + s.part(0), "" + s.part(1)}, op.equals("~") ? 1 : 0, out);
        }
        out.add(new Bound(op, v));
        return true;
    }

    private static boolean next(String[] base, int at, List<Bound> out) {
        String[] n = Arrays.copyOf(base, at + 1);
        try {
            n[at] = String.valueOf(Integer.parseInt(n[at]) + 1);
        } catch (NumberFormatException e) {
            return false;
        }
        out.add(new Bound("<", String.join(".", n) + "-"));
        return true;
    }

    /** Запись Forge и NeoForge: «[1.0,2.0)», «[1.2]», «[1,2),[3,)». Просто «1.0» у них лишь пожелание. */
    static VersionRule maven(String spec) {
        String s = spec == null ? "" : spec.strip();
        List<List<Bound>> groups = new ArrayList<>();
        while (s.startsWith("[") || s.startsWith("(")) {
            int a = s.indexOf(']'), b = s.indexOf(')'), end = a < 0 ? b : b < 0 ? a : Math.min(a, b);
            if (end < 0) return ANY;
            String in = s.substring(1, end).strip();
            boolean low = s.charAt(0) == '[', high = s.charAt(end) == ']';
            int comma = in.indexOf(',');
            List<Bound> g = new ArrayList<>();
            if (comma < 0) {
                if (in.isEmpty()) return ANY;
                g.add(new Bound("=", in));
            } else {
                String from = in.substring(0, comma).strip(), to = in.substring(comma + 1).strip();
                if (!from.isEmpty()) g.add(new Bound(low ? ">=" : ">", from));
                if (!to.isEmpty()) g.add(new Bound(high ? "<=" : "<", to));
            }
            if (g.isEmpty()) return ANY;
            groups.add(g);
            s = s.substring(end + 1).strip();
            if (s.startsWith(",")) s = s.substring(1).strip();
        }
        return groups.isEmpty() || !s.isEmpty() ? ANY : new VersionRule(groups, true);
    }

    /** null значит «версия неизвестна»: такую не браним. */
    public boolean test(String version) {
        if (version == null) return true;
        for (List<Bound> g : groups) {
            boolean ok = true;
            for (Bound b : g) ok &= holds(b, version);
            if (ok) return true;
        }
        return false;
    }

    public boolean any() {
        return groups.size() == 1 && groups.get(0).isEmpty();
    }

    private boolean holds(Bound b, String version) {
        int c;
        if (maven) c = Maven.compare(version, b.version);
        else {
            Sem x = Sem.of(version), y = Sem.of(b.version);
            if (x == null || y == null) return b.op.contains("=") && version.equals(b.version);
            c = x.compareTo(y);
        }
        return switch (b.op) {
            case ">=" -> c >= 0;
            case "<=" -> c <= 0;
            case ">" -> c > 0;
            case "<" -> c < 0;
            default -> c == 0;
        };
    }

    /** Какая из версий новее, по правилам загрузчика. */
    static int compare(Loader loader, String a, String b) {
        if (loader == Loader.FORGE || loader == Loader.NEOFORGE) return Maven.compare(a, b);
        Sem x = Sem.of(a), y = Sem.of(b);
        return x == null || y == null ? VersionOrder.compare(a, b) : x.compareTo(y);
    }

    /** Условие словами: «0.6 или новее», «от 0.5 до 0.6», «1.21.x». Пустая строка, если подходит любая. */
    public String text() {
        if (any()) return "";
        LinkedHashSet<String> r = new LinkedHashSet<>();
        for (List<Bound> g : groups) {
            String from = null, to = null;
            StringBuilder b = new StringBuilder();
            for (Bound x : g) if (x.op.startsWith(">")) from = x.version;
            else if (x.op.startsWith("<")) to = x.version;
            else b.append(b.isEmpty() ? "" : t(" и ")).append(clean(x.version));
            boolean over = g.stream().anyMatch(x -> x.op.equals(">")), upTo = g.stream().anyMatch(x -> x.op.equals("<="));
            if (from != null && to != null) {
                String wild = wildcard(from, to);
                b.append(wild != null ? wild : t("от {0} до {1}{2}", clean(from), clean(to), upTo ? t(" включительно") : ""));
            } else if (from != null) b.append(over ? t("новее {0}", clean(from)) : t("{0} или новее", clean(from)));
            else if (to != null) b.append(upTo ? t("{0} или ниже", clean(to)) : t("ниже {0}", clean(to)));
            r.add(b.toString());
        }
        return String.join(t(" или "), r);
    }

    /** 1.21- и 1.22- вместе значат «любая 1.21.x». */
    private static String wildcard(String from, String to) {
        String a = clean(from);
        List<Bound> t = new ArrayList<>();
        String[] p = a.split("\\.");
        return to.endsWith("-") && from.endsWith("-") && next(p, p.length - 1, t) && t.get(0).version.equals(to) ? a + ".x" : null;
    }

    private static String clean(String v) {
        String s = v.replaceFirst("\\+.*", "");
        return s.replaceFirst("-0?$", "");
    }

    // ---------- Сравнение Fabric ----------

    private static final class Sem implements Comparable<Sem> {
        private static final Pattern PRE = Pattern.compile("|[-0-9A-Za-z]+(\\.[-0-9A-Za-z]+)*"), NUMBER = Pattern.compile("0|[1-9][0-9]*");
        private final int[] parts;
        private final String pre;

        private Sem(int[] parts, String pre) {
            this.parts = parts;
            this.pre = pre;
        }

        /** null, если это не числа через точку: такие версии Fabric сравнивает только целиком. */
        static Sem of(String s) {
            int plus = s.indexOf('+');
            if (plus >= 0) s = s.substring(0, plus);
            int dash = s.indexOf('-');
            String pre = dash < 0 ? null : s.substring(dash + 1);
            if (dash >= 0) s = s.substring(0, dash);
            if (pre != null && !PRE.matcher(pre).matches() || !s.matches("\\d{1,9}(\\.\\d{1,9})*")) return null;
            return new Sem(Arrays.stream(s.split("\\.")).mapToInt(Integer::parseInt).toArray(), pre);
        }

        int part(int i) {
            return i < parts.length ? parts[i] : 0;
        }

        @Override public int compareTo(Sem o) {
            for (int i = 0; i < Math.max(parts.length, o.parts.length); i++) {
                int c = Integer.compare(part(i), o.part(i));
                if (c != 0) return c;
            }
            if (pre == null || o.pre == null) return pre == o.pre ? 0 : pre == null ? 1 : -1;
            StringTokenizer a = new StringTokenizer(pre, "."), b = new StringTokenizer(o.pre, ".");
            while (a.hasMoreTokens()) {
                if (!b.hasMoreTokens()) return 1;
                String x = a.nextToken(), y = b.nextToken();
                boolean nx = NUMBER.matcher(x).matches(), ny = NUMBER.matcher(y).matches();
                if (nx != ny) return nx ? -1 : 1;
                int c = nx && x.length() != y.length() ? Integer.compare(x.length(), y.length()) : x.compareTo(y);
                if (c != 0) return c;
            }
            return b.hasMoreTokens() ? -1 : 0;
        }
    }

    // ---------- Сравнение Forge: правила Maven ----------

    private static final class Maven {
        private static final List<String> WORDS = List.of("alpha", "beta", "milestone", "rc", "snapshot", "", "sp");

        static int compare(String a, String b) {
            return compare(parse(a), parse(b));
        }

        /** Список из чисел, слов и вложенных списков: новый список начинается с дефиса и на стыке цифр с буквами. */
        private static List<Object> parse(String version) {
            String v = version.toLowerCase(Locale.ENGLISH);
            List<Object> top = new ArrayList<>(), list = top;
            List<List<Object>> all = new ArrayList<>(List.of(top));
            boolean digit = false;
            int from = 0;
            for (int i = 0; i < v.length(); i++) {
                char c = v.charAt(i);
                boolean split = false;
                if (c == '.' || c == '-') {
                    list.add(i == from ? BigInteger.ZERO : item(digit, v.substring(from, i), false));
                    from = i + 1;
                    split = c == '-';
                } else if (Character.isDigit(c) != digit) {
                    if (i > from) {
                        list.add(item(digit, v.substring(from, i), !digit));
                        from = i;
                        split = true;
                    }
                    digit = !digit;
                }
                if (split) {
                    List<Object> inner = new ArrayList<>();
                    list.add(inner);
                    all.add(list = inner);
                }
            }
            if (v.length() > from) list.add(item(digit, v.substring(from), false));
            for (int i = all.size() - 1; i >= 0; i--) trim(all.get(i));
            return top;
        }

        private static Object item(boolean digit, String s, boolean beforeDigit) {
            if (digit) return new BigInteger(s);
            if (beforeDigit && s.length() == 1) s = s.equals("a") ? "alpha" : s.equals("b") ? "beta" : s.equals("m") ? "milestone" : s;
            return s.equals("ga") || s.equals("final") || s.equals("release") ? "" : s.equals("cr") ? "rc" : s;
        }

        /** Нули и пустые хвосты ничего не значат. */
        private static void trim(List<Object> l) {
            for (int i = l.size() - 1; i >= 0; i--) {
                Object o = l.get(i);
                if (o.equals(BigInteger.ZERO) || o.equals("") || o instanceof List<?> x && x.isEmpty()) l.remove(i);
                else if (!(o instanceof List)) break;
            }
        }

        private static String rank(String s) {
            int i = WORDS.indexOf(s);
            return i >= 0 ? String.valueOf(i) : WORDS.size() + "-" + s;
        }

        private static int kind(Object o) {
            return o instanceof BigInteger ? 2 : o instanceof List ? 1 : 0;
        }

        private static int compare(Object a, Object b) {
            if (a == null) return b == null ? 0 : -compare(b, null);
            if (b == null) {
                if (a instanceof BigInteger n) return n.signum();
                if (a instanceof String s) return rank(s).compareTo(rank(""));
                for (Object x : (List<?>) a) {
                    int c = compare(x, null);
                    if (c != 0) return c;
                }
                return 0;
            }
            if (kind(a) != kind(b)) return Integer.compare(kind(a), kind(b));
            if (a instanceof BigInteger n) return n.compareTo((BigInteger) b);
            if (a instanceof String s) return rank(s).compareTo(rank((String) b));
            List<?> x = (List<?>) a, y = (List<?>) b;
            for (int i = 0; i < Math.max(x.size(), y.size()); i++) {
                int c = compare(i < x.size() ? x.get(i) : null, i < y.size() ? y.get(i) : null);
                if (c != 0) return c;
            }
            return 0;
        }
    }
}
