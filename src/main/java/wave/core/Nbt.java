package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Чтение и запись NBT без потерь. Группа это Map, список это Items, остальное обычные типы Java:
 * Byte, Short, Integer, Long, Float, Double, String, byte[], int[], long[].
 */
final class Nbt {
    /** Список помнит тип, потому что у пустого его иначе не узнать. */
    static final class Items extends ArrayList<Object> {
        final int type;

        Items(int type) {
            this.type = type;
        }
    }

    private Nbt() {}

    static Map<String, Object> read(Path file) throws IOException {
        return read(new GZIPInputStream(Files.newInputStream(file)));
    }

    /** Несжатый файл: так игра хранит список серверов. */
    static Map<String, Object> plain(Path file) throws IOException {
        return read(Files.newInputStream(file));
    }

    private static Map<String, Object> read(InputStream from) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(from))) {
            if (in.readByte() != 10) throw new IOException(t("не NBT"));
            text(in);
            return map(in, 0);
        }
    }

    static void write(Path file, Map<String, Object> root) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        write(new GZIPOutputStream(Files.newOutputStream(file)), root);
    }

    static void writePlain(Path file, Map<String, Object> root) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        write(Files.newOutputStream(file), root);
    }

    private static void write(OutputStream to, Map<String, Object> root) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(to))) {
            out.writeByte(10);
            out.writeUTF("");
            value(out, root);
        }
    }

    /** Группа внутри группы; null, если её нет. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Map<String, Object> m, String key) {
        return m.get(key) instanceof Map<?, ?> r ? (Map<String, Object>) r : null;
    }

    static long num(Map<String, Object> m, String key, long or) {
        return m.get(key) instanceof Number n ? n.longValue() : or;
    }

    static boolean same(Object a, Object b) {
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y)
            return x.keySet().equals(y.keySet()) && x.entrySet().stream().allMatch(e -> same(e.getValue(), y.get(e.getKey())));
        if (a instanceof Items x && b instanceof Items y) {
            if (x.size() != y.size() || x.type != y.type) return false;
            for (int i = 0; i < x.size(); i++) if (!same(x.get(i), y.get(i))) return false;
            return true;
        }
        return Objects.deepEquals(a, b);
    }

    /** Так сама игра переводит в NBT настройки из своих файлов JSON. */
    static Object of(JsonElement e) {
        if (e.isJsonObject()) {
            Map<String, Object> m = new LinkedHashMap<>();
            for (var x : e.getAsJsonObject().entrySet()) m.put(x.getKey(), of(x.getValue()));
            return m;
        }
        if (e.isJsonArray()) {
            List<Object> l = new ArrayList<>();
            for (JsonElement x : e.getAsJsonArray()) l.add(of(x));
            Items r = new Items(l.isEmpty() ? 0 : type(l.get(0)));
            r.addAll(l);
            return r;
        }
        JsonPrimitive p = e.getAsJsonPrimitive();
        if (p.isBoolean()) return (byte) (p.getAsBoolean() ? 1 : 0);
        if (p.isString()) return p.getAsString();
        double d = p.getAsDouble();
        if (d != Math.rint(d) || p.getAsString().contains(".")) return d;
        long n = p.getAsLong();
        return n == (int) n ? (Object) (int) n : (Object) n;
    }

    private static int type(Object v) {
        return v instanceof Byte ? 1 : v instanceof Short ? 2 : v instanceof Integer ? 3 : v instanceof Long ? 4 : v instanceof Float ? 5 : v instanceof Double ? 6
                : v instanceof byte[] ? 7 : v instanceof String ? 8 : v instanceof Items ? 9 : v instanceof Map ? 10 : v instanceof int[] ? 11 : 12;
    }

    private static Map<String, Object> map(DataInputStream in, int depth) throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int t; (t = in.readByte()) != 0; ) {
            String k = text(in);
            m.put(k, value(in, t, depth + 1));
        }
        return m;
    }

    private static Object value(DataInputStream in, int type, int depth) throws IOException {
        if (depth > 512) throw new IOException(t("слишком глубокая вложенность"));
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: return bytes(in, in.readInt());
            case 8: return text(in);
            case 9: {
                int t = in.readByte(), n = in.readInt();
                if (t == 0 && n > 0) throw new IOException(t("неизвестный тип {0}", t));
                Items l = new Items(t);
                for (int i = 0; i < n; i++) l.add(value(in, t, depth + 1));
                return l;
            }
            case 10: return map(in, depth);
            case 11: {
                int[] a = new int[size(in.readInt(), 4)];
                for (int i = 0; i < a.length; i++) a[i] = in.readInt();
                return a;
            }
            case 12: {
                long[] a = new long[size(in.readInt(), 8)];
                for (int i = 0; i < a.length; i++) a[i] = in.readLong();
                return a;
            }
            default: throw new IOException(t("неизвестный тип {0}", type));
        }
    }

    private static int size(int n, int each) throws IOException {
        if (n < 0 || (long) n * each > 256L << 20) throw new IOException(t("не NBT"));
        return n;
    }

    private static byte[] bytes(DataInputStream in, int n) throws IOException {
        byte[] b = new byte[size(n, 1)];
        in.readFully(b);
        return b;
    }

    private static String text(DataInputStream in) throws IOException {
        byte[] b = new byte[in.readUnsignedShort()];
        in.readFully(b);
        // Java пишет редкие символы своей кодировкой, а чужие программы обычным UTF-8
        byte[] whole = new byte[b.length + 2];
        whole[0] = (byte) (b.length >> 8);
        whole[1] = (byte) b.length;
        System.arraycopy(b, 0, whole, 2, b.length);
        try {
            return new DataInputStream(new ByteArrayInputStream(whole)).readUTF();
        } catch (UTFDataFormatException e) {
            return new String(b, StandardCharsets.UTF_8);
        }
    }

    private static void value(DataOutputStream out, Object v) throws IOException {
        if (v instanceof Byte x) out.writeByte(x);
        else if (v instanceof Short x) out.writeShort(x);
        else if (v instanceof Integer x) out.writeInt(x);
        else if (v instanceof Long x) out.writeLong(x);
        else if (v instanceof Float x) out.writeFloat(x);
        else if (v instanceof Double x) out.writeDouble(x);
        else if (v instanceof String x) out.writeUTF(x);
        else if (v instanceof byte[] a) {
            out.writeInt(a.length);
            out.write(a);
        } else if (v instanceof int[] a) {
            out.writeInt(a.length);
            for (int x : a) out.writeInt(x);
        } else if (v instanceof long[] a) {
            out.writeInt(a.length);
            for (long x : a) out.writeLong(x);
        } else if (v instanceof Items l) {
            out.writeByte(l.type);
            out.writeInt(l.size());
            for (Object x : l) value(out, x);
        } else {
            for (var e : ((Map<?, ?>) v).entrySet()) {
                out.writeByte(type(e.getValue()));
                out.writeUTF((String) e.getKey());
                value(out, e.getValue());
            }
            out.writeByte(0);
        }
    }
}
