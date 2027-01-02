package wave.core;

import static wave.core.Lang.t;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Список серверов из самой игры, servers.dat. */
public final class Servers {
    public record Server(String name, String address) {}

    private Servers() {}

    /** Сервер и сборки, в которых он записан: первой идёт та, в которую играли последней. */
    public record Mine(Server server, List<Instance> where) {}

    /** Серверы всех сборок; один и тот же в нескольких сборках показываем один раз. */
    public static List<Mine> mine(List<Instance> instances) {
        Map<String, Mine> r = new LinkedHashMap<>();
        for (Instance in : instances.stream().sorted(Comparator.comparingLong((Instance i) -> Math.max(i.lastPlayed, i.created)).reversed()).toList()) {
            List<Server> own = new ArrayList<>(list(in));
            String start = clean(in.server);
            if (!start.isEmpty()) own.add(new Server(start, start));
            for (Server s : own) {
                List<Instance> where = r.computeIfAbsent(s.address.toLowerCase(Locale.ROOT).replaceFirst(":25565$", ""), k -> new Mine(s, new ArrayList<>())).where;
                if (!where.contains(in)) where.add(in);
            }
        }
        return new ArrayList<>(r.values());
    }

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

    /** Название для людей: без значков, которых нет в шрифте лаунчера. */
    public static String title(Server s) {
        String r = Ping.plain(s.name);
        return r.isEmpty() ? s.address : r;
    }

    /** Дописывает сервер в список игры, чтобы его было видно в меню. Чужих записей не трогает. */
    public static void add(Instance in, String name, String address) throws IOException {
        if (read(in, false).stream().anyMatch(s -> s.address.equalsIgnoreCase(address))) return;
        change(in, all -> all.add(entry(name, address)));
    }

    /** Убирает сервер из списка игры; скрытую запись о прямом подключении тоже. */
    public static void remove(Instance in, String address) throws IOException {
        if (list(in).stream().noneMatch(s -> s.address.equalsIgnoreCase(address))) return;
        change(in, all -> all.removeIf(s -> at(s, address)));
    }

    /** Мир друга в списке всегда один: прежний его адрес уже не работает. */
    static void friend(Instance in, String address) throws IOException {
        String before = in.friendServer;
        in.friendServer = address;
        change(in, all -> {
            all.removeIf(s -> at(s, address) || before != null && at(s, before));
            all.add(0, entry(t("Мир друга"), address));
        });
    }

    private static boolean at(Map<String, Object> s, String address) {
        return s.get("ip") instanceof String ip && clean(ip).equalsIgnoreCase(address);
    }

    private static Map<String, Object> entry(String name, String address) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("name", name);
        s.put("ip", address);
        return s;
    }

    private static void change(Instance in, Consumer<List<Map<String, Object>>> how) throws IOException {
        Map<String, Object> root = Files.isRegularFile(file(in)) ? new LinkedHashMap<>(Nbt.plain(file(in))) : new LinkedHashMap<>();
        List<Map<String, Object>> list = groups(root);
        how.accept(list);
        Nbt.Items all = new Nbt.Items(10);
        all.addAll(list);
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
        String s = address == null || address.length() > 1000 ? "" : address.replaceAll("[\\s\\p{Cf}]", "").replaceFirst("(?i)^(https?|minecraft)://", "").replaceFirst("/+$", "");
        return s.length() <= 255 && s.matches("[\\p{L}\\p{N}\\[:][\\p{L}\\p{N}._:\\[\\]-]*") && s.matches(".*[\\p{L}\\p{N}].*") ? s : "";
    }

    /** Адрес домашней сети: с другого конца города на него не зайти. */
    public static boolean home(String address) {
        String s = address.toLowerCase(Locale.ROOT).replaceFirst("^\\[(.*)](:\\d+)?$", "$1");
        return s.matches("(localhost|127\\.\\d+\\.\\d+\\.\\d+|0\\.0\\.0\\.0|10\\.\\d+\\.\\d+\\.\\d+|192\\.168\\.\\d+\\.\\d+|169\\.254\\.\\d+\\.\\d+|172\\.(1[6-9]|2\\d|3[01])\\.\\d+\\.\\d+)(:\\d+)?|::1|f[cde][0-9a-f]{2}:.*");
    }
}
