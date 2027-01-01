package wave.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** До 1.13 моды Forge писали свои требования в аннотации @Mod прямо в коде. Достаёт их из файла класса, не запуская его. */
final class OldForge {
    /** То, что нашлось в классах мода: сами моды и имена, которые он, возможно, тоже даёт. */
    final List<Map<String, String>> mods = new ArrayList<>();
    final Set<String> maybe = new HashSet<>();

    void read(byte[] c) throws IOException {
        // Почти все классы отсеиваются здесь, без разбора
        String raw = new String(c, StandardCharsets.ISO_8859_1);
        boolean mod = raw.contains("/fml/common/Mod;"), api = raw.contains("/fml/common/API;"), container = raw.contains("ModContainer");
        if (!mod && !api && !container) return;
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(c));
        in.readInt();
        in.readInt();
        Object[] pool = new Object[in.readUnsignedShort()];
        for (int i = 1; i < pool.length; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> pool[i] = in.readUTF();
                case 3 -> pool[i] = in.readInt();
                case 4 -> in.readInt();
                case 5, 6 -> {
                    in.readLong();
                    i++;
                }
                case 7, 8, 16, 19, 20 -> in.readUnsignedShort();
                case 15 -> in.skipBytes(3);
                case 9, 10, 11, 12, 17, 18 -> in.readInt();
                default -> throw new IOException("unknown class constant");
            }
        }
        // Моды-ядра называют себя сами, уже во время работы: запоминаем все строки такого класса
        if (container) for (Object o : pool) if (o instanceof String s && s.length() < 65 && !s.contains("/")) maybe.add(s);
        in.skipBytes(6);
        in.skipBytes(2 * in.readUnsignedShort());
        for (int part = 0; part < 2; part++) for (int n = in.readUnsignedShort(); n > 0; n--) {
            in.skipBytes(6);
            for (int a = in.readUnsignedShort(); a > 0; a--) {
                in.skipBytes(2);
                in.skipBytes(in.readInt());
            }
        }
        for (int a = in.readUnsignedShort(); a > 0; a--) {
            Object name = pool[in.readUnsignedShort()];
            int size = in.readInt();
            if (!"RuntimeVisibleAnnotations".equals(name)) {
                in.skipBytes(size);
                continue;
            }
            for (int n = in.readUnsignedShort(); n > 0; n--) {
                String type = (String) pool[in.readUnsignedShort()];
                Map<String, String> v = pairs(in, pool);
                if (type.endsWith("/fml/common/Mod;") && v.get("modid") != null) mods.add(v);
                if (type.endsWith("/fml/common/API;") && v.get("provides") != null) maybe.add(v.get("provides"));
            }
        }
    }

    private static Map<String, String> pairs(DataInputStream in, Object[] pool) throws IOException {
        Map<String, String> r = new HashMap<>();
        for (int n = in.readUnsignedShort(); n > 0; n--) r.put((String) pool[in.readUnsignedShort()], value(in, pool));
        return r;
    }

    private static String value(DataInputStream in, Object[] pool) throws IOException {
        int tag = in.readUnsignedByte();
        switch (tag) {
            case 'e' -> in.readInt();
            case 'c' -> in.readUnsignedShort();
            case '@' -> {
                in.readUnsignedShort();
                pairs(in, pool);
            }
            case '[' -> {
                for (int n = in.readUnsignedShort(); n > 0; n--) value(in, pool);
            }
            default -> {
                Object o = pool[in.readUnsignedShort()];
                return o == null ? null : o.toString();
            }
        }
        return null;
    }

    /** «required-after:jei@[4.7,);after:ctm» в требования. */
    static List<ModInfo.Need> needs(String text) {
        List<ModInfo.Need> r = new ArrayList<>();
        for (String d : text == null ? new String[0] : text.split(";")) {
            String[] p = d.strip().split(":", 2);
            if (p.length < 2 || p[1].startsWith("*") || p[1].isBlank()) continue;
            List<String> how = List.of(p[0].split("-"));
            if (how.contains("server")) continue;
            int at = p[1].indexOf('@');
            r.add(new ModInfo.Need((at < 0 ? p[1] : p[1].substring(0, at)).strip(), at < 0 ? VersionRule.ANY : VersionRule.maven(p[1].substring(at + 1)), false, !how.contains("required")));
        }
        return r;
    }
}
