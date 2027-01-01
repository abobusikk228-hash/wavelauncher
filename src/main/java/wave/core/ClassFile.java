package wave.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Что класс упоминает: строки, чужие классы и методы. Сам класс не загружается и не выполняется. */
final class ClassFile {
    final Set<String> strings = new LinkedHashSet<>();
    final Set<String> classes = new HashSet<>();
    /** Вида java/lang/Runtime.exec. */
    final Set<String> methods = new HashSet<>();
    /** Строки, собранные побайтно. */
    List<String> built = List.of();
    String name = "", parent = "";

    private ClassFile() {}

    static boolean is(byte[] b) {
        return b.length > 10 && (b[0] & 255) == 0xCA && (b[1] & 255) == 0xFE && (b[2] & 255) == 0xBA && (b[3] & 255) == 0xBE && u2(b, 6) >= 45;
    }

    /** null, если это не класс или он устроен неправильно: такой не откроет и Java. */
    static ClassFile read(byte[] b) {
        if (!is(b)) return null;
        ClassFile c = new ClassFile();
        try {
            int n = u2(b, 8), at = 10;
            int[] where = new int[n];
            for (int i = 1; i < n; i++) {
                where[i] = at;
                switch (b[at]) {
                    case 1 -> at += 3 + u2(b, at + 1);
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> at += 5;
                    case 5, 6 -> {
                        at += 9;
                        i++;
                    }
                    case 7, 8, 16, 19, 20 -> at += 3;
                    case 15 -> at += 4;
                    default -> {
                        return null;
                    }
                }
            }
            for (int i = 1; i < n; i++) {
                int p = where[i];
                if (p == 0) continue;
                switch (b[p]) {
                    case 7 -> c.classes.add(utf(b, where[u2(b, p + 1)]));
                    case 8 -> c.strings.add(utf(b, where[u2(b, p + 1)]));
                    case 10, 11 -> c.methods.add(utf(b, where[u2(b, where[u2(b, p + 1)] + 1)]) + "." + utf(b, where[u2(b, where[u2(b, p + 3)] + 1)]));
                    // Склейка строк хранит их куски в описании самой склейки
                    case 1 -> {
                        if (u2(b, p + 1) > 1 && has(b, p + 3, u2(b, p + 1))) c.strings.add(utf(b, p).replace('\1', ' ').strip());
                    }
                    default -> { }
                }
            }
            c.name = utf(b, where[u2(b, where[u2(b, at + 2)] + 1)]);
            int up = u2(b, at + 4);
            if (up != 0) c.parent = utf(b, where[u2(b, where[up] + 1)]);
            if (c.methods.contains("java/lang/String.<init>")) c.built = built(b);
            return c;
        } catch (IndexOutOfBoundsException e) {
            return null;
        }
    }

    boolean calls(String... names) {
        return Arrays.stream(names).anyMatch(methods::contains);
    }

    /** Обычный текст латиницей, а не случайные байты. */
    static boolean printable(byte[] b) {
        if (b.length < 6) return false;
        for (byte x : b) if ((x < 32 || x > 126) && x != '\n' && x != '\r' && x != '\t') return false;
        return true;
    }

    private static boolean has(byte[] b, int from, int len) {
        for (int i = from; i < from + len; i++) if (b[i] == 1) return true;
        return false;
    }

    /** Строки, которые класс собирает побайтно, чтобы их не было видно: new byte[]{104, 116, 116, 112}. */
    private static List<String> built(byte[] b) {
        List<String> r = new ArrayList<>();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i + 4 < b.length; ) {
            // dup, номер ячейки, значение, bastore
            int a = b[i] == 0x59 ? push(b, i + 1) : 0, v = a == 0 ? 0 : push(b, i + 1 + a), end = i + 1 + a + v;
            if (a == 0 || v == 0 || end >= b.length || b[end] != 0x54) {
                keep(r, s);
                i++;
                continue;
            }
            if (value(b, i + 1) != s.length()) keep(r, s);
            s.append((char) (value(b, i + 1 + a) & 255));
            i = end + 1;
        }
        keep(r, s);
        return r;
    }

    private static void keep(List<String> r, StringBuilder s) {
        if (s.length() > 5 && printable(s.toString().getBytes(StandardCharsets.ISO_8859_1))) r.add(s.toString());
        s.setLength(0);
    }

    /** Длина команды, которая кладёт в стек небольшое число; 0, если это другая команда. */
    private static int push(byte[] b, int i) {
        if (i >= b.length) return 0;
        return b[i] >= 2 && b[i] <= 8 ? 1 : b[i] == 0x10 ? 2 : b[i] == 0x11 ? 3 : 0;
    }

    private static int value(byte[] b, int i) {
        if (i + 2 >= b.length) return -1;
        return b[i] <= 8 ? b[i] - 3 : b[i] == 0x10 ? b[i + 1] : (short) u2(b, i + 1);
    }

    private static int u2(byte[] b, int i) {
        return (b[i] & 255) << 8 | b[i + 1] & 255;
    }

    private static String utf(byte[] b, int p) {
        if (b[p] != 1) throw new IndexOutOfBoundsException();
        int len = u2(b, p + 1);
        for (int i = p + 3; i < p + 3 + len; i++) if (b[i] < 0) {
            try {
                return new DataInputStream(new ByteArrayInputStream(b, p + 1, len + 2)).readUTF();
            } catch (IOException e) {
                break;
            }
        }
        return new String(b, p + 3, len, StandardCharsets.ISO_8859_1);
    }
}
