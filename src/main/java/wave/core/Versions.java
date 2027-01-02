package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.file.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Список версий Minecraft и их описания. */
public final class Versions {
    private static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static volatile List<Version> loaded;
    private static volatile String latestRelease;

    /** type: release, snapshot, old_beta, old_alpha. */
    public record Version(String id, String type, String url, String sha1, OffsetDateTime released) {
        public String typeTitle() {
            return switch (type) {
                case "release" -> t("Релиз");
                case "snapshot" -> t("Снапшот");
                case "old_beta" -> t("Бета");
                case "old_alpha" -> t("Альфа");
                default -> type;
            };
        }
    }

    private Versions() {}

    private static final java.util.regex.Pattern PLAIN = java.util.regex.Pattern.compile("[0-9A-Za-z][0-9A-Za-z._+ -]{0,63}");

    /** Похоже ли это на номер версии. Чужим данным тут верить нельзя: из номера получается путь к файлу. */
    static boolean plain(String version) {
        return PLAIN.matcher(version).matches() && !version.contains("..");
    }

    public static List<Version> all() throws IOException {
        List<Version> have = loaded;
        if (have != null) return have;
        JsonObject m = Json.parse(Net.cached(MANIFEST, "versions.json", 10 * 60_000)).getAsJsonObject();
        List<Version> list = new ArrayList<>();
        for (JsonElement e : Json.arr(m, "versions")) {
            JsonObject v = e.getAsJsonObject();
            list.add(new Version(Json.str(v, "id"), Json.str(v, "type"), Json.str(v, "url"), Json.str(v, "sha1"),
                    OffsetDateTime.parse(Json.str(v, "releaseTime"))));
        }
        latestRelease = Json.str(Json.obj(m, "latest"), "release");
        return loaded = List.copyOf(list);
    }

    public static String latestRelease() throws IOException {
        all();
        return latestRelease;
    }

    public static Path jar(String id) throws IOException {
        return FileUtil.inside(Dirs.VERSIONS, id + "/" + id + ".jar");
    }

    /** Описание версии от Mojang; если сети нет, берётся сохранённое. */
    public static JsonObject describe(String id) throws IOException {
        Path file = FileUtil.inside(Dirs.VERSIONS, id + "/" + id + ".json");
        Version v = null;
        IOException offline = null;
        try {
            v = all().stream().filter(x -> x.id.equals(id)).findFirst().orElse(null);
        } catch (IOException e) {
            offline = e;
        }
        if (v == null) {
            if (Files.isRegularFile(file)) return Json.read(file);
            throw offline != null ? offline : new IOException(t("Версии {0} нет в списке Mojang", id));
        }
        Net.File f = new Net.File(v.url, file, v.sha1, 0);
        if (!Net.ready(f, true)) {
            boolean had = Files.isRegularFile(file);
            try {
                Net.download(f, new Job());
            } catch (IOException e) {
                if (!had) throw e;
            }
        }
        return Json.read(file);
    }

    /** Накладывает описание загрузчика модов поверх описания игры. */
    public static JsonObject merge(JsonObject base, JsonObject patch) {
        JsonObject r = base.deepCopy();
        for (var e : patch.entrySet()) {
            switch (e.getKey()) {
                // Имя версии остаётся от игры: Forge ищет по нему файл <версия>.jar
                case "id", "inheritsFrom", "time", "releaseTime", "libraries", "arguments", "type", "jar" -> { }
                default -> r.add(e.getKey(), e.getValue().deepCopy());
            }
        }
        JsonArray libs = new JsonArray();
        Set<String> taken = new HashSet<>();
        for (JsonElement e : Json.arr(patch, "libraries")) {
            JsonObject lib = e.getAsJsonObject();
            if (!lib.has("natives")) taken.add(Libraries.identity(Json.str(lib, "name")));
            libs.add(lib.deepCopy());
        }
        for (JsonElement e : Json.arr(base, "libraries")) {
            JsonObject lib = e.getAsJsonObject();
            // Свою версию той же библиотеки загрузчик привозит вместо версии из игры
            if (lib.has("natives") || !taken.contains(Libraries.identity(Json.str(lib, "name")))) libs.add(lib.deepCopy());
        }
        r.add("libraries", libs);
        JsonObject add = Json.obj(patch, "arguments");
        if (add != null) {
            JsonObject args = Json.obj(r, "arguments");
            if (args == null) args = new JsonObject();
            for (String kind : new String[]{"game", "jvm"}) {
                JsonArray joined = new JsonArray();
                joined.addAll(Json.arr(args, kind));
                joined.addAll(Json.arr(add, kind));
                args.add(kind, joined);
            }
            r.add("arguments", args);
        }
        return r;
    }

    /** Умеет ли эта версия сразу открывать мир или сервер (появилось в 1.20). */
    public static boolean hasFeature(JsonObject version, String feature) {
        for (JsonElement e : Json.arr(Json.obj(version, "arguments"), "game")) {
            if (!e.isJsonObject()) continue;
            for (JsonElement r : Json.arr(e.getAsJsonObject(), "rules")) {
                JsonObject f = Json.obj(r.getAsJsonObject(), "features");
                if (f != null && f.has(feature)) return true;
            }
        }
        return false;
    }
}
