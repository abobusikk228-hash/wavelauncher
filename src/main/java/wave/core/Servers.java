package wave.core;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Список серверов из самой игры, servers.dat. */
public final class Servers {
    public record Server(String name, String address) {}

    private Servers() {}

    private static Path file(Instance in) {
        return in.game().resolve("servers.dat");
    }

    /** Сначала серверы из списка в меню, потом те, на которые заходили прямым подключением: игра хранит их скрытыми. */
    public static List<Server> list(Instance in) {
        List<Server> r = read(in, false);
        r.addAll(read(in, true));
        return r;
    }

    private static List<Server> read(Instance in, boolean hidden) {
        List<Server> r = new ArrayList<>();
        try {
            for (Map<String, Object> s : groups(Nbt.plain(file(in))))
                if (s.get("ip") instanceof String ip && !clean(ip).isEmpty() && hidden == (Nbt.num(s, "hidden", 0) != 0))
                    r.add(new Server(!hidden && s.get("name") instanceof String n && !n.isBlank() ? n.replaceAll("§.", "") : clean(ip), clean(ip)));
        } catch (IOException | RuntimeException e) {
            // Списка ещё нет или он не читается: адрес впишут руками
        }
        return r;
    }

    private static List<Map<String, Object>> groups(Map<String, Object> root) {
        List<Map<String, Object>> r = new ArrayList<>();
        if (root.get("servers") instanceof List<?> l) for (Object o : l) {
            Map<String, Object> m = Nbt.map(Map.of("x", o), "x");
            if (m != null) r.add(m);
        }
        return r;
    }

    /** Дописывает сервер в список игры, чтобы его было видно в меню. Чужих записей не трогает. */
    static void add(Instance in, String name, String address) throws IOException {
        if (read(in, false).stream().anyMatch(s -> s.address.equalsIgnoreCase(address))) return;
        Map<String, Object> root = Files.isRegularFile(file(in)) ? new LinkedHashMap<>(Nbt.plain(file(in))) : new LinkedHashMap<>();
        Nbt.Items all = new Nbt.Items(10);
        all.addAll(groups(root));
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("name", name);
        s.put("ip", address);
        all.add(s);
        root.put("servers", all);
        Path tmp = in.game().resolve("servers.dat.part");
        try {
            Nbt.writePlain(tmp, root);
            FileUtil.moveOver(tmp, file(in));
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Адрес без пробелов и лишнего; пустая строка, если это не адрес. */
    public static String clean(String address) {
        String s = address == null ? "" : address.replaceAll("[\\s\\p{Cf}]", "").replaceFirst("(?i)^(https?|minecraft)://", "").replaceFirst("/+$", "");
        return s.length() <= 255 && s.matches("[\\p{L}\\p{N}\\[:][\\p{L}\\p{N}._:\\[\\]-]*") && s.matches(".*[\\p{L}\\p{N}].*") ? s : "";
    }

    /** Адрес домашней сети: с другого конца города на него не зайти. */
    public static boolean home(String address) {
        String s = address.toLowerCase(Locale.ROOT).replaceFirst("^\\[(.*)](:\\d+)?$", "$1");
        return s.matches("(localhost|127\\.\\d+\\.\\d+\\.\\d+|0\\.0\\.0\\.0|10\\.\\d+\\.\\d+\\.\\d+|192\\.168\\.\\d+\\.\\d+|169\\.254\\.\\d+\\.\\d+|172\\.(1[6-9]|2\\d|3[01])\\.\\d+\\.\\d+)(:\\d+)?|::1|f[cde][0-9a-f]{2}:.*");
    }
}
