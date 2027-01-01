package wave.core;

import static wave.core.Lang.*;

import com.google.gson.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.zip.*;

/**
 * Создаёт мир без игры: пишет level.dat в том виде, какой понимает нужная версия, а местность
 * и точку появления игра делает сама при первом входе.
 */
public final class WorldMaker {
    public enum Type {
        NORMAL("normal", "default", key("Обычный")), FLAT("flat", "flat", key("Плоский")),
        LARGE_BIOMES("large_biomes", "largeBiomes", key("Большие биомы")), AMPLIFIED("amplified", "amplified", key("Расширенный"));

        /** Имя в файлах новых версий и в level.dat старых. */
        final String preset, old;
        public final String title;

        Type(String preset, String old, String title) {
            this.preset = preset;
            this.old = old;
            this.title = title;
        }
    }

    /** mode: 0 выживание, 1 творчество, 2 приключение. */
    public record Spec(String name, int mode, boolean hardcore, int difficulty, String seed, Type type, boolean cheats, boolean chest, boolean structures) {}

    /** Что умеет версия игры. */
    public record Can(boolean create, boolean difficulty, boolean chest, boolean amplified) {}

    /** С этой версии данных игра хранит настройки местности отдельным файлом (26.1). */
    private static final int SPLIT = 4772;
    private static final String VANILLA = "minecraft:";

    private WorldMaker() {}

    public static Can can(String mc) throws IOException {
        String day = Json.str(Versions.describe(mc), "releaseTime", "");
        return can(mc, day);
    }

    static Can can(String mc, String day) {
        // Последние 1.6.x и 1.7.x вышли позже снимков следующей версии, в которых появилось новое
        return new Can(day.compareTo("2012-07-25") >= 0,
                day.compareTo("2014-01-09") >= 0 && !mc.startsWith("1.7"),
                day.compareTo("2020-06-10") >= 0,
                day.compareTo("2013-09-05") >= 0 && !mc.startsWith("1.6"));
    }

    /** Возвращает имя папки нового мира. */
    public static String create(Instance in, Spec s, Job job) throws IOException {
        JsonObject version = Versions.describe(in.mc);
        Path jar = GameLauncher.clientJar(version, in.mc, job, false);
        job.stage(t("Создаю мир"));
        String base = FileUtil.folderName(s.name).replaceFirst("^instance$", "World"), folder = base;
        // Папка с копиями может остаться от удалённого мира: чужие копии новому не нужны
        for (int i = 2; Files.exists(Worlds.saves(in).resolve(folder)) || Files.exists(Worlds.auto(in, folder)); i++) folder = base + " (" + i + ")";
        Path dir = FileUtil.inside(Worlds.saves(in), folder);
        try {
            write(dir, in.mc, Json.str(version, "releaseTime", ""), jar, s, seed(s.seed));
        } catch (IOException | RuntimeException e) {
            if (Files.exists(dir)) FileUtil.deleteTree(dir);
            throw e;
        }
        return folder;
    }

    /** Как в игре: число берётся как есть, слово превращается в число, пусто значит случайный мир. */
    static long seed(String s) {
        String v = s == null ? "" : s.strip();
        if (v.isEmpty()) return new SecureRandom().nextLong();
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return v.hashCode();
        }
    }

    static void write(Path dir, String mc, String day, Path jar, Spec s, long seed) throws IOException {
        Can can = can(mc, day);
        if (!can.create) throw new IOException(t("Для Minecraft {0} мир можно создать только в самой игре.", mc));
        // До 1.14 игра не писала номер своих данных в файле, а мир с чужим номером откроет только после вопроса
        int version = switch (mc) {
            case "1.12.2" -> 1343;
            case "1.13" -> 1519;
            case "1.13.1" -> 1628;
            case "1.13.2" -> 1631;
            default -> 0;
        };
        Map<String, Object> dimensions = null;
        try (ZipFile z = new ZipFile(jar.toFile())) {
            JsonObject about = json(z, "version.json"), preset = json(z, "data/minecraft/worldgen/world_preset/" + s.type.preset + ".json");
            if (about != null) version = (int) Json.num(about, "world_version", version);
            if (preset != null) dimensions = object(Nbt.of(Json.obj(preset, "dimensions")));
        }
        // В 1.18 местность стала выше, а готовых описаний в игре ещё не было
        if (dimensions == null && day.compareTo("2021-09-15") >= 0) dimensions = caves(s.type, seed, day.compareTo("2022-02-10") >= 0);

        boolean split = version >= SPLIT;
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("LevelName", s.name);
        d.put("GameType", s.mode);
        d.put("allowCommands", flag(s.cheats && !s.hardcore));
        d.put("initialized", flag(false));
        d.put("version", 19133);
        d.put("LastPlayed", System.currentTimeMillis());
        d.put("Time", 0L);
        d.put("DayTime", 0L);
        for (String k : new String[]{"SpawnX", "SpawnZ"}) d.put(k, 0);
        d.put("SpawnY", 64);
        int difficulty = s.hardcore ? 3 : s.difficulty;
        if (split) d.put("difficulty_settings", new LinkedHashMap<>(Map.of("difficulty", List.of("peaceful", "easy", "normal", "hard").get(difficulty), "hardcore", flag(s.hardcore), "locked", flag(false))));
        else {
            d.put("hardcore", flag(s.hardcore));
            if (can.difficulty) d.put("Difficulty", (byte) difficulty);
        }

        Map<String, Object> generation = new LinkedHashMap<>();
        if (dimensions != null) {
            generation.put("seed", seed);
            // Со временем игра переименовала это поле, лишнее она пропустит
            generation.put("generate_features", flag(s.structures));
            generation.put("generate_structures", flag(s.structures));
            generation.put("bonus_chest", flag(s.chest && !s.hardcore));
            generation.put("dimensions", dimensions);
            if (!split) d.put("WorldGenSettings", generation);
        } else {
            d.put("RandomSeed", seed);
            d.put("generatorName", s.type.old);
            d.put("generatorVersion", s.type == Type.NORMAL ? 1 : 0);
            d.put("generatorOptions", "");
            d.put("MapFeatures", flag(s.structures));
            d.put("BonusChest", flag(s.chest && !s.hardcore));
            // Так миры писала 1.12.2, и более новые версии сами переводят эту запись в свою
            if (day.compareTo("2017-09-18") >= 0) {
                d.put("DataVersion", 1343);
            }
        }
        if (dimensions != null) d.put("DataVersion", version);
        if (version > 0) d.put("Version", new LinkedHashMap<>(Map.of("Id", version, "Name", mc, "Series", "main", "Snapshot", flag(!mc.matches("[\\d.]+")))));
        Nbt.write(dir.resolve("level.dat"), new LinkedHashMap<>(Map.of("Data", d)));
        if (split) {
            Map<String, Object> file = new LinkedHashMap<>();
            file.put("data", generation);
            file.put("DataVersion", version);
            Nbt.write(dir.resolve("data/minecraft/world_gen_settings.dat"), file);
        }
    }

    /** Измерения для 1.18 … 1.18.2. */
    private static Map<String, Object> caves(Type type, long seed, boolean sets) throws IOException {
        JsonObject flat = Json.parse("""
                {"type":"minecraft:flat","settings":{"biome":"minecraft:plains","features":false,"lakes":false,
                 "layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],
                 "structures":{"stronghold":{"count":128,"distance":32,"spread":3},"structures":{"minecraft:village":{"spacing":34,"separation":8,"salt":10387312}}}}}""").getAsJsonObject();
        if (sets) {
            JsonArray a = new JsonArray();
            a.add("minecraft:strongholds");
            a.add("minecraft:villages");
            Json.obj(flat, "settings").add("structure_overrides", a);
        }
        JsonObject r = new JsonObject();
        r.add("minecraft:overworld", dimension("overworld", type == Type.FLAT ? flat : noise(type == Type.NORMAL ? "overworld" : type.preset, "multi_noise", "overworld", seed)));
        r.add("minecraft:the_nether", dimension("the_nether", noise("nether", "multi_noise", "nether", seed)));
        r.add("minecraft:the_end", dimension("the_end", noise("end", "the_end", null, seed)));
        return object(Nbt.of(r));
    }

    private static JsonObject dimension(String type, JsonObject generator) {
        JsonObject r = new JsonObject();
        r.addProperty("type", VANILLA + type);
        r.add("generator", generator);
        return r;
    }

    private static JsonObject noise(String settings, String source, String preset, long seed) {
        JsonObject b = new JsonObject(), r = new JsonObject();
        b.addProperty("type", VANILLA + source);
        if (preset != null) b.addProperty("preset", VANILLA + preset);
        else b.addProperty("seed", seed);
        r.addProperty("type", "minecraft:noise");
        r.addProperty("seed", seed);
        r.addProperty("settings", VANILLA + settings);
        r.add("biome_source", b);
        return r;
    }

    private static JsonObject json(ZipFile z, String name) throws IOException {
        ZipEntry e = z.getEntry(name);
        if (e == null) return null;
        try (InputStream in = z.getInputStream(e)) {
            return Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object o) {
        return (Map<String, Object>) o;
    }

    private static byte flag(boolean on) {
        return (byte) (on ? 1 : 0);
    }
}
