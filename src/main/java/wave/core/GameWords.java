package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Как открыть мир для друзей: названия кнопок берутся из самой игры, на том языке, который в ней выбран. */
public final class GameWords {
    private GameWords() {}

    /** Кнопки по порядку, начиная с меню паузы. toggle: вторая из трёх это выключатель, который надо включить. */
    public record Steps(List<String> buttons, boolean toggle) {}

    public static Steps openWorld(Instance in) {
        Map<String, String> words = new HashMap<>();
        // С 26.2 кнопки «Открыть для сети» в меню паузы нет, она переехала в настройки мира
        boolean moved = VersionOrder.compare(in.mc, "26.2") >= 0;
        try {
            words.putAll(english(in.mc));
            // Судим только по английскому: перевод у Mojang один на много версий, и в нём есть слова, которых в этой версии ещё нет
            if (!words.isEmpty()) moved = words.containsKey("menu.multiplayerOptions.applyChanges");
            words.putAll(chosen(in));
        } catch (IOException | RuntimeException e) {
            // Игра ещё не скачана: назовём кнопки так, как они называются на языке лаунчера
        }
        return moved ? new Steps(List.of(word(words, "options.worldOptions.button", t("Настройки мира")), word(words, "menu.multiplayerOptions.lan", t("Локальная сеть")), word(words, "menu.multiplayerOptions.applyChanges", t("Применить"))), true)
                : new Steps(List.of(word(words, "menu.shareToLan", t("Открыть для сети")), word(words, "lanServer.start", t("Открыть мир для сети"))), false);
    }

    private static String word(Map<String, String> words, String key, String other) {
        String s = words.getOrDefault(key, "").replaceAll("§.", "").replaceFirst("(\\.{3}|…)$", "").strip();
        return s.isEmpty() ? other : s;
    }

    private static Map<String, String> english(String mc) throws IOException {
        Path jar = Versions.jar(mc);
        if (!Files.isRegularFile(jar)) return Map.of();
        try (ZipFile z = new ZipFile(jar.toFile())) {
            for (String n : List.of("assets/minecraft/lang/en_us.json", "assets/minecraft/lang/en_us.lang", "assets/minecraft/lang/en_US.lang", "lang/en_US.lang")) {
                ZipEntry e = z.getEntry(n);
                if (e != null) try (var s = z.getInputStream(e)) {
                    return read(n, s.readAllBytes());
                }
            }
        }
        return Map.of();
    }

    /** Переводы лежат среди ресурсов игры; если выбран английский или ресурсы не скачаны, ответ пустой. */
    private static Map<String, String> chosen(Instance in) throws IOException {
        Path options = in.game().resolve("options.txt"), version = FileUtil.inside(Dirs.VERSIONS, in.mc + "/" + in.mc + ".json");
        if (!Files.isRegularFile(version)) return Map.of();
        // Новой сборке лаунчер при первом запуске поставит свой язык
        String lang = !Files.isRegularFile(options) ? Objects.requireNonNullElse(Lang.now().game, "").toLowerCase(Locale.ROOT) : new String(Files.readAllBytes(options), StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("lang:")).map(l -> l.substring(5).strip().toLowerCase(Locale.ROOT)).findFirst().orElse("");
        if (lang.isEmpty() || lang.equals("en_us")) return Map.of();
        JsonObject files = Json.obj(Json.read(FileUtil.inside(Dirs.ASSETS, "indexes/" + Json.str(Json.obj(Json.read(version), "assetIndex"), "id") + ".json")), "objects");
        for (var e : files.entrySet()) {
            String n = e.getKey().toLowerCase(Locale.ROOT);
            if (!n.endsWith("lang/" + lang + ".json") && !n.endsWith("lang/" + lang + ".lang") || n.startsWith("realms")) continue;
            String hash = Json.str(e.getValue().getAsJsonObject(), "hash");
            return read(n, Files.readAllBytes(FileUtil.inside(Dirs.ASSETS, "objects/" + hash.substring(0, 2) + "/" + hash)));
        }
        return Map.of();
    }

    private static Map<String, String> read(String name, byte[] data) {
        Map<String, String> r = new HashMap<>();
        String s = new String(data, StandardCharsets.UTF_8);
        if (name.endsWith(".json")) JsonParser.parseString(s).getAsJsonObject().entrySet().forEach(e -> r.put(e.getKey(), e.getValue().getAsString()));
        else s.lines().filter(l -> l.indexOf('=') > 0).forEach(l -> r.put(l.substring(0, l.indexOf('=')), l.substring(l.indexOf('=') + 1)));
        return r;
    }
}
