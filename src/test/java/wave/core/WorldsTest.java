package wave.core;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.zip.*;

import static org.junit.jupiter.api.Assertions.*;

/** Миры: копии до и после игры, возврат из копии, сложность и читы, создание без игры. */
class WorldsTest {
    private Instance in;
    private int clock;

    @BeforeEach
    void instance() throws IOException {
        in = Instance.create("Миры " + System.nanoTime(), "1.21.1", Loader.VANILLA, null, "grass");
    }

    private Path world(String folder) throws IOException {
        Path w = Files.createDirectories(Worlds.saves(in).resolve(folder));
        Files.createDirectories(w.resolve("region"));
        Files.write(w.resolve("region/r.0.0.mca"), new byte[]{1, 2, 3});
        Files.write(w.resolve("session.lock"), new byte[]{0});
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("LevelName", "Дом " + folder);
        d.put("GameType", 0);
        d.put("Difficulty", (byte) 2);
        d.put("allowCommands", (byte) 0);
        d.put("Player", new LinkedHashMap<>(Map.of("Health", 20f, "UUID", new int[]{1, 2, 3, 4})));
        Nbt.write(w.resolve("level.dat"), new LinkedHashMap<>(Map.of("Data", d)));
        return w;
    }

    /** Как после игры: мир изменился, и level.dat стал новее. */
    private void played(Path w, int block) throws IOException {
        Files.write(w.resolve("region/r.0.0.mca"), new byte[]{(byte) block});
        Files.setLastModifiedTime(w.resolve("level.dat"), FileTime.fromMillis(System.currentTimeMillis() + ++clock * 1000L));
    }

    private Worlds.World only() throws IOException {
        List<Worlds.World> l = Worlds.list(in);
        assertEquals(1, l.size());
        return l.get(0);
    }

    private void care(String folder, boolean before, boolean after, int keep) throws IOException {
        Worlds.Care c = new Worlds.Care();
        c.before = before;
        c.after = after;
        c.keep = keep;
        in.setCare(folder, c);
    }

    private List<Path> auto(String folder) throws IOException {
        Path d = Worlds.auto(in, folder);
        if (!Files.isDirectory(d)) return List.of();
        try (var s = Files.list(d)) {
            return s.sorted().toList();
        }
    }

    // ---------- Копии ----------

    @Test void nothingIsCopiedUntilAsked() throws IOException {
        world("a");
        Worlds.before(in, "a", new Job());
        Worlds.before(in, null, new Job());
        assertEquals(List.of(), auto("a"));
        assertFalse(Worlds.wantsAfter(in));
    }

    @Test void copyBeforeGameSkipsUnchangedWorld() throws IOException {
        Path w = world("Мой мир");
        care("Мой мир", true, false, 5);
        Worlds.before(in, "Мой мир", new Job());
        assertEquals(1, auto("Мой мир").size());
        Worlds.before(in, "Мой мир", new Job());
        assertEquals(1, auto("Мой мир").size(), "мир не менялся");
        played(w, 9);
        Worlds.before(in, null, new Job());
        assertEquals(2, auto("Мой мир").size(), "мир изменился");
        try (ZipFile z = new ZipFile(auto("Мой мир").get(0).toFile())) {
            assertNotNull(z.getEntry("Мой мир/level.dat"));
            assertNotNull(z.getEntry("Мой мир/region/r.0.0.mca"));
            assertNull(z.getEntry("Мой мир/session.lock"));
        }
        Instance again = Instance.all().stream().filter(i -> i.dir().equals(in.dir())).findFirst().orElseThrow();
        assertTrue(again.care("Мой мир").copied > 0, "отметка о копии переживает перезапуск");
    }

    @Test void freshWorldIsNotCopied() throws IOException {
        made("1.21.1", "2024-08-08", 3955, spec(0, false, WorldMaker.Type.NORMAL));
        care("new", true, true, 5);
        Worlds.before(in, "new", new Job());
        assertEquals(0, Worlds.after(in, 0, new Job()));
        assertEquals(List.of(), auto("new"));
    }

    @Test void deletedCopyIsMadeAgain() throws IOException {
        world("a");
        care("a", true, false, 5);
        Worlds.before(in, "a", new Job());
        Files.delete(auto("a").get(0));
        Worlds.before(in, "a", new Job());
        assertEquals(1, auto("a").size());
    }

    @Test void onlyOldAutomaticCopiesAreRemoved() throws IOException {
        Path w = world("a");
        Path mine = Worlds.backup(in, only(), new Job());
        care("a", true, false, 2);
        for (int i = 1; i <= 4; i++) {
            played(w, i);
            Worlds.before(in, "a", new Job());
        }
        Set<Integer> left = new TreeSet<>();
        for (Path p : auto("a")) try (ZipFile z = new ZipFile(p.toFile()); InputStream f = z.getInputStream(z.getEntry("a/region/r.0.0.mca"))) {
            left.add(f.read());
        }
        assertEquals(Set.of(3, 4), left);
        assertTrue(Files.exists(mine), "копию по кнопке не трогаем");
        assertEquals(3, Worlds.copies(in, "a").size());
    }

    @Test void ageOfACopyIsInItsName() throws IOException {
        world("a");
        care("a", true, false, 2);
        Path dir = Files.createDirectories(Worlds.auto(in, "a"));
        for (String n : new String[]{"2026-01-02_10-00-00", "2026-01-01_10-00-00", "2026-01-03_10-00-00", "2026-99-99_10-00-00"}) {
            Path p = Files.write(dir.resolve(n + ".zip"), new byte[1]);
            // Так бывает после переноса сборки: время файлов ничего не значит
            Files.setLastModifiedTime(p, FileTime.fromMillis(n.contains("99") ? 0 : 1_900_000_000_000L));
        }
        Worlds.before(in, "a", new Job());
        List<String> left = auto("a").stream().map(p -> p.getFileName().toString()).toList();
        assertEquals(2, left.size());
        assertTrue(left.contains("2026-01-03_10-00-00.zip"), left.toString());
    }

    @Test void zeroKeepsEveryCopy() throws IOException {
        Path w = world("a");
        care("a", true, false, 0);
        for (int i = 0; i < 7; i++) {
            played(w, i);
            Worlds.before(in, "a", new Job());
        }
        assertEquals(7, auto("a").size());
    }

    @Test void copyAfterGameOnlyForPlayedWorlds() throws IOException {
        Path a = world("a");
        Path b = world("b");
        care("a", false, true, 5);
        care("b", false, true, 5);
        long start = System.currentTimeMillis();
        Files.setLastModifiedTime(b.resolve("level.dat"), FileTime.fromMillis(start - 3_600_000));
        played(a, 5);
        assertTrue(Worlds.wantsAfter(in));
        Worlds.before(in, null, new Job());
        assertEquals(0, auto("a").size());
        assertEquals(1, Worlds.after(in, start, new Job()));
        assertEquals(1, auto("a").size());
        assertEquals(0, auto("b").size());
    }

    @Test void failedCopyStopsTheGame() throws IOException {
        world("a");
        care("a", true, false, 5);
        Files.createDirectories(Worlds.auto(in, "a").getParent());
        Files.writeString(Worlds.auto(in, "a"), "здесь должна быть папка");
        String why = assertThrows(IOException.class, () -> Worlds.before(in, "a", new Job())).getMessage();
        assertTrue(why.startsWith("Игра не запущена: копия мира «a» не сохранилась."), why);
    }

    @Test void cancelledCopyLeavesNothing() throws IOException {
        world("a");
        care("a", true, false, 5);
        Job job = new Job();
        job.cancel();
        assertThrows(Exception.class, () -> Worlds.before(in, "a", job));
        assertEquals(List.of(), auto("a"));
    }

    @Test void abandonedPartIsCleaned() throws IOException {
        world("a");
        care("a", true, false, 5);
        Path dir = Files.createDirectories(Worlds.auto(in, "a"));
        Path old = Files.writeString(dir.resolve("old.part"), "x"), now = Files.writeString(dir.resolve("now.part"), "x");
        Files.setLastModifiedTime(old, FileTime.fromMillis(System.currentTimeMillis() - 3_600_000));
        Worlds.before(in, "a", new Job());
        assertFalse(Files.exists(old));
        assertTrue(Files.exists(now));
    }

    @Test void deletedWorldDoesNotStopTheGame() throws IOException {
        care("gone", true, true, 5);
        Worlds.before(in, null, new Job());
        assertEquals(0, Worlds.after(in, 0, new Job()));
    }

    @Test void copiesOfNeighbourWorldAreNotMixed() throws IOException {
        world("Мир");
        world("Мир (2)");
        for (Worlds.World w : Worlds.list(in)) {
            Worlds.backup(in, w, new Job());
            Worlds.backup(in, w, new Job());
        }
        assertEquals(2, Worlds.copies(in, "Мир").size());
        assertEquals(2, Worlds.copies(in, "Мир (2)").size());
    }

    // ---------- Возврат ----------

    @Test void restoreBringsTheWorldBackAndKeepsTheCurrentOne() throws IOException {
        Path w = world("a");
        care("a", true, false, 5);
        Worlds.backup(in, only(), new Job());
        Files.writeString(w.resolve("extra.txt"), "появился позже");
        played(w, 7);
        Worlds.restore(in, only(), Worlds.copies(in, "a").get(0), new Job());
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(w.resolve("region/r.0.0.mca")));
        assertFalse(Files.exists(w.resolve("extra.txt")));
        assertEquals(1, auto("a").size(), "прежнее состояние ушло в копию");
        Worlds.before(in, "a", new Job());
        assertEquals(1, auto("a").size(), "вернувшийся мир ещё не менялся");
        assertEquals(1, Worlds.list(in).size());
        try (var s = Files.list(Worlds.saves(in))) {
            assertEquals(List.of(w), s.toList(), "лишних папок не осталось");
        }
        Worlds.restore(in, only(), new Worlds.Copy(auto("a").get(0), 0, 0), new Job());
        assertArrayEquals(new byte[]{7}, Files.readAllBytes(w.resolve("region/r.0.0.mca")));
        assertTrue(Files.exists(w.resolve("extra.txt")));
    }

    @Test void brokenCopyLeavesTheWorldAlone() throws IOException {
        Path w = world("a");
        byte[] was = Files.readAllBytes(w.resolve("level.dat"));
        Path zip = Files.createDirectories(Worlds.backups(in)).resolve("x.zip");
        try (var z = new ZipOutputStream(Files.newOutputStream(zip))) {
            z.putNextEntry(new ZipEntry("a/level.dat"));
            z.write("мусор".getBytes(StandardCharsets.UTF_8));
        }
        assertThrows(IOException.class, () -> Worlds.restore(in, only(), new Worlds.Copy(zip, 0, 0), new Job()));
        assertArrayEquals(was, Files.readAllBytes(w.resolve("level.dat")));
        try (var z = new ZipOutputStream(Files.newOutputStream(zip))) {
            z.putNextEntry(new ZipEntry("readme.txt"));
        }
        assertEquals("В этом архиве нет мира.", assertThrows(IOException.class, () -> Worlds.restore(in, only(), new Worlds.Copy(zip, 0, 0), new Job())).getMessage());
        try (var s = Files.list(Worlds.saves(in))) {
            assertEquals(List.of(w), s.toList());
        }
    }

    // ---------- Настройки мира ----------

    @Test void difficultyAndCheats() throws IOException {
        Path w = world("a");
        FileTime was = Files.getLastModifiedTime(w.resolve("level.dat"));
        Worlds.World old = only();
        assertEquals(2, old.difficulty());
        assertEquals(false, old.cheats());
        assertEquals("Выживание", old.mode());
        Worlds.change(old, 3, true);
        assertEquals(3, only().difficulty());
        assertEquals(true, only().cheats());
        assertEquals(was, Files.getLastModifiedTime(w.resolve("level.dat")));
        assertEquals(2, Worlds.read(w).title().split(" ").length);
        Map<String, Object> player = Nbt.map(Nbt.map(Nbt.read(w.resolve("level.dat")), "Data"), "Player");
        assertEquals(20f, player.get("Health"));
        assertArrayEquals(new int[]{1, 2, 3, 4}, (int[]) player.get("UUID"));
        assertEquals((byte) 2, Nbt.map(Nbt.read(w.resolve("level.dat_old")), "Data").get("Difficulty"));
        Worlds.change(only(), null, false);
        assertEquals(3, only().difficulty());
        assertEquals(false, only().cheats());
    }

    @Test void newVersionsKeepDifficultyApart() throws IOException {
        Path w = world("a");
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("LevelName", "x");
        d.put("difficulty_settings", new LinkedHashMap<>(Map.of("difficulty", "easy", "hardcore", (byte) 0, "locked", (byte) 0)));
        Nbt.write(w.resolve("level.dat"), new LinkedHashMap<>(Map.of("Data", d)));
        assertEquals(1, only().difficulty());
        Worlds.change(only(), 0, null);
        assertEquals(0, only().difficulty());
        assertFalse(Nbt.map(Nbt.read(w.resolve("level.dat")), "Data").containsKey("Difficulty"));
    }

    @Test void unreadableWorldIsStillListed() throws IOException {
        Files.writeString(world("a").resolve("level.dat"), "мусор");
        assertEquals("level.dat не читается", only().mode());
        assertThrows(IOException.class, () -> Worlds.change(only(), 1, null));
    }

    @Test void nbtSurvivesRewriting() throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("b", (byte) -1);
        m.put("s", (short) 300);
        m.put("i", 70000);
        m.put("l", Long.MIN_VALUE);
        m.put("f", 1.5f);
        m.put("d", Math.PI);
        m.put("bytes", new byte[]{1, 2});
        m.put("text", "Мир \u0000 \uD83C\uDF0A");
        m.put("ints", new int[]{1, -2});
        m.put("longs", new long[]{3, Long.MAX_VALUE});
        m.put("empty", new Nbt.Items(0));
        Nbt.Items list = new Nbt.Items(10);
        list.add(new LinkedHashMap<>(Map.of("x", 1)));
        m.put("list", list);
        Path f = in.dir().resolve("t.dat");
        Nbt.write(f, m);
        assertTrue(Nbt.same(m, Nbt.read(f)));
        m.put("i", 70001);
        assertFalse(Nbt.same(m, Nbt.read(f)));
    }

    // ---------- Создание ----------

    @ParameterizedTest
    @CsvSource({"42,42", "-7,-7", "wave,3642105", "' 15 ',15", "99999999999999999999,1260560192"})
    void seed(String text, long seed) {
        assertEquals(seed, WorldMaker.seed(text));
    }

    @Test void emptySeedIsRandom() {
        assertNotEquals(WorldMaker.seed(""), WorldMaker.seed(" "));
    }

    private static final String PRESET = "{\"dimensions\":{\"minecraft:overworld\":{\"type\":\"minecraft:overworld\",\"generator\":{\"type\":\"minecraft:noise\",\"settings\":\"minecraft:overworld\"}}}}";

    private Map<String, Object> made(String mc, String day, Integer version, WorldMaker.Spec s) throws IOException {
        Path jar = in.dir().resolve("game.jar"), dir = Worlds.saves(in).resolve("new");
        if (Files.exists(dir)) FileUtil.deleteTree(dir);
        try (var z = new ZipOutputStream(Files.newOutputStream(jar))) {
            z.putNextEntry(new ZipEntry("x"));
            if (version != null) {
                z.putNextEntry(new ZipEntry("version.json"));
                z.write(("{\"world_version\":" + version + "}").getBytes(StandardCharsets.UTF_8));
            }
            if (version != null && version >= 3105) for (var t : WorldMaker.Type.values()) {
                z.putNextEntry(new ZipEntry("data/minecraft/worldgen/world_preset/" + t.preset + ".json"));
                z.write(PRESET.getBytes(StandardCharsets.UTF_8));
            }
        }
        WorldMaker.write(dir, mc, day, jar, s, 42);
        return Nbt.map(Nbt.read(dir.resolve("level.dat")), "Data");
    }

    private static WorldMaker.Spec spec(int mode, boolean hard, WorldMaker.Type type) {
        return new WorldMaker.Spec("Море", mode, hard, 3, "42", type, true, true, false);
    }

    @Test void oldWorld() throws IOException {
        Map<String, Object> d = made("1.8.9", "2015-12-03T09:24:39+00:00", null, spec(1, false, WorldMaker.Type.FLAT));
        assertEquals("Море", d.get("LevelName"));
        assertEquals("flat", d.get("generatorName"));
        assertEquals(42L, d.get("RandomSeed"));
        assertEquals(1, d.get("GameType"));
        assertEquals((byte) 1, d.get("allowCommands"));
        assertEquals((byte) 0, d.get("MapFeatures"));
        assertFalse(d.containsKey("DataVersion"));
        Worlds.World w = only();
        assertEquals("Творчество", w.mode());
        assertEquals(3, w.difficulty());
    }

    @Test void middleWorld() throws IOException {
        Map<String, Object> d = made("1.18.2", "2022-02-28T10:42:45+00:00", 2975, spec(0, true, WorldMaker.Type.AMPLIFIED)), g = Nbt.map(d, "WorldGenSettings");
        assertEquals(2975, d.get("DataVersion"));
        assertEquals(42L, g.get("seed"));
        assertEquals(Set.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"), Nbt.map(g, "dimensions").keySet());
        assertEquals("minecraft:amplified", Nbt.map(Nbt.map(Nbt.map(g, "dimensions"), "minecraft:overworld"), "generator").get("settings"));
        assertEquals((byte) 1, d.get("hardcore"));
        assertEquals((byte) 0, d.get("allowCommands"), "в хардкоре читов нет");
    }

    @Test void newWorld() throws IOException {
        Map<String, Object> d = made("26.4.1", "2026-12-20T10:00:00+00:00", 5000, spec(0, false, WorldMaker.Type.NORMAL));
        assertFalse(d.containsKey("WorldGenSettings"));
        assertEquals("hard", Nbt.map(d, "difficulty_settings").get("difficulty"));
        Path f = Worlds.saves(in).resolve("new/data/minecraft/world_gen_settings.dat");
        assertEquals(42L, Nbt.map(Nbt.read(f), "data").get("seed"));
        assertEquals(3, only().difficulty());
        assertEquals("Выживание", only().mode());
    }

    @Test void tooOldVersionRefuses() {
        assertThrows(IOException.class, () -> made("b1.7.3", "2011-07-07T22:00:00+00:00", null, spec(0, false, WorldMaker.Type.NORMAL)));
        assertFalse(WorldMaker.can("1.7.10", "2014-05-14").difficulty());
        assertTrue(WorldMaker.can("1.8", "2014-09-02").difficulty());
        assertTrue(WorldMaker.can("1.7.2", "2013-10-22").amplified());
        assertFalse(WorldMaker.can("1.6.4", "2013-09-19").amplified());
    }
}
