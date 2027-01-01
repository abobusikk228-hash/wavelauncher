package wave.core;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import wave.core.ModCheck.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.*;

import static org.junit.jupiter.api.Assertions.*;

/** Проверка модов и подбор версий: моды собираются на ходу, Modrinth заменяет местный сервер. */
class ModsTest {
    private static final FakeServer SERVER;

    static {
        try {
            SERVER = new FakeServer();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        System.setProperty("wave.modrinth", SERVER.url);
    }

    /** Всё, что «лежит на Modrinth»: по проекту и по хешу файла. */
    private final Map<String, List<String>> pages = new LinkedHashMap<>();
    private final Map<String, String> hashes = new LinkedHashMap<>();
    private Instance in;
    private int made;

    @AfterAll
    static void stop() {
        SERVER.close();
    }

    @BeforeEach
    void clean() throws IOException {
        SERVER.reply("/version_files", "200|{}");
    }

    private void instance(Loader loader, String mc, String version) throws IOException {
        in = Instance.create("Проверка " + System.nanoTime(), mc, loader, version, "grass");
    }

    private static byte[] jar(Map<String, byte[]> files) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var z = new ZipOutputStream(out)) {
            for (var e : files.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
            }
        }
        return out.toByteArray();
    }

    /** relations: например, "depends":{"sodium":"0.6.x"}. */
    private static byte[] fabric(String id, String version, String relations) throws IOException {
        String json = "{\"schemaVersion\":1,\"id\":\"" + id + "\",\"version\":\"" + version + "\",\"name\":\"" + Character.toUpperCase(id.charAt(0)) + id.substring(1) + "\"" + (relations.isEmpty() ? "" : "," + relations) + "}";
        return jar(Map.of("fabric.mod.json", json.getBytes(StandardCharsets.UTF_8), "demo/" + id + "/Main.class", new byte[]{1}));
    }

    private static byte[] forge(String id, String version, String dependencies) throws IOException {
        String toml = "modLoader=\"javafml\"\nloaderVersion=\"[47,)\"\nlicense=\"MIT\"\n[[mods]]\nmodId=\"" + id + "\"\nversion=\"" + version + "\"\ndisplayName=\"" + id + "\"\n" + dependencies;
        return jar(Map.of("META-INF/mods.toml", toml.getBytes(StandardCharsets.UTF_8)));
    }

    private Path put(String name, byte[] body) throws IOException {
        return Files.write(Files.createDirectories(in.game().resolve("mods")).resolve(name), body);
    }

    private Set<String> mods() throws IOException {
        try (var s = Files.list(in.game().resolve("mods"))) {
            return s.map(p -> p.getFileName().toString()).collect(Collectors.toCollection(TreeSet::new));
        }
    }

    /** Выкладывает файл на поддельный Modrinth; новые версии нужно выкладывать раньше старых, как в настоящем ответе. */
    private void publish(String slug, String version, byte[] body, String mc, String loader, boolean spoiled) throws IOException {
        String file = slug + "-" + version + ".jar", sha = java.util.HexFormat.of().formatHex(sha1(body)), id = "P" + slug;
        String v = "{\"id\":\"v" + ++made + "\",\"project_id\":\"" + id + "\",\"version_number\":\"" + version + "\",\"version_type\":\"release\",\"date_published\":\"2026-01-01T00:00:00Z\",\"dependencies\":[],"
                + "\"game_versions\":[\"" + mc + "\"],\"loaders\":[\"" + loader + "\"],\"files\":[{\"primary\":true,\"filename\":\"" + file + "\",\"url\":\"" + SERVER.url + "/files/" + file + "\",\"size\":" + body.length + ",\"hashes\":{\"sha1\":\"" + sha + "\"}}]}";
        SERVER.file("/files/" + file, spoiled ? new byte[body.length] : body);
        hashes.put(sha, v);
        SERVER.reply("/version_files", "200|{" + hashes.entrySet().stream().map(e -> "\"" + e.getKey() + "\":" + e.getValue()).collect(Collectors.joining(",")) + "}");
        List<String> page = pages.computeIfAbsent(id, k -> new ArrayList<>());
        if (mc.equals(in.mc) && loader.equals(in.loader)) page.add(v);
        for (String name : List.of(slug, id)) {
            SERVER.reply("/project/" + name, "200|{\"id\":\"" + id + "\",\"title\":\"" + slug + "\",\"project_type\":\"mod\"}");
            SERVER.reply("/project/" + name + "/version", "200|[" + String.join(",", page) + "]");
        }
    }

    private static byte[] sha1(byte[] b) {
        try {
            return java.security.MessageDigest.getInstance("SHA-1").digest(b);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private ModFixer.Plan fix(ModCrash.Result r) throws IOException {
        ModFixer.Plan p = ModFixer.plan(in, r.problems(), r.learned(), new Job());
        ModFixer.apply(in, p, new Job());
        return p;
    }

    private ModFixer.Plan fix() throws IOException {
        return fix(new ModCrash.Result(ModCheck.problems(in), Map.of()));
    }

    private static List<String> text(ModFixer.Plan p) {
        return p.changes().stream().map(ModFixer.Change::text).toList();
    }

    // ---------- Условия на версии ----------

    @ParameterizedTest
    @CsvSource({"0.6.x,0.6.5,true", "0.6.x,0.7.0,false", ">=1.21,1.21.1,true", ">=1.21 <1.21.2,1.21.4,false", "~1.2.3,1.2.9,true", "~1.2.3,1.3.0,false", "^1.2.3,1.9.0,true", "^1.2.3,2.0.0,false", "*,что угодно,true", ">=0.6.0,0.6.0-beta.1,false"})
    void fabricRules(String rule, String version, boolean fits) {
        assertEquals(fits, VersionRule.fabric(new com.google.gson.JsonPrimitive(rule)).test(version));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"[1.20,1.21);1.20.1;true", "[1.20,1.21);1.21;false", "[47,);47.4.32;true", "[1.0];1.0.0;true", "[1.0];1.1;false", "(,2.0];2.0;true", "1.5;1.4;true"})
    void forgeRules(String rule, String version, boolean fits) {
        assertEquals(fits, VersionRule.maven(rule).test(version));
    }

    // ---------- Проверка ----------

    @Test
    void goodModsRaiseNoAlarm() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        put("a.jar", fabric("iris", "1.8.0", "\"depends\":{\"sodium\":\"0.6.x\",\"minecraft\":\"1.21.x\",\"fabricloader\":\">=0.16\",\"java\":\">=21\"},\"suggests\":{\"absent\":\"*\"}"));
        put("b.jar", fabric("sodium", "0.6.5+mc1.21.1", "\"provides\":[\"indium\"]"));
        put("c.jar", fabric("addon", "1.0", "\"depends\":{\"indium\":\"*\"}"));
        assertEquals(List.of(), ModCheck.problems(in));
    }

    @Test
    void conflictsAreNamed() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        put("a.jar", fabric("iris", "1.8.0", "\"depends\":{\"sodium\":\"0.6.x\"}"));
        put("b.jar", fabric("sodium", "0.5.1", ""));
        put("c.jar", fabric("late", "1.0", "\"depends\":{\"minecraft\":\">=1.21.4\"}"));
        put("d.jar", fabric("lonely", "1.0", "\"depends\":{\"library\":\"*\"}"));
        put("e.jar", new byte[]{1, 2, 3});
        put("f.jar", forge("alien", "1.0", ""));
        Map<String, Kind> r = new TreeMap<>();
        for (Problem p : ModCheck.problems(in)) r.put(p.mod().file.getFileName().toString(), p.kind());
        assertEquals(Map.of("a.jar", Kind.VERSION, "c.jar", Kind.VERSION, "d.jar", Kind.MISSING, "e.jar", Kind.BROKEN, "f.jar", Kind.LOADER), r);
        assertTrue(ModCheck.problems(in).stream().map(Problem::text).anyMatch("Нужен Sodium 0.6.x, а стоит 0.5.1."::equals));
    }

    @Test
    void switchedOffModsAreIgnored() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        put("late.jar.disabled", fabric("late", "1.0", "\"depends\":{\"minecraft\":\">=1.21.4\"}"));
        assertEquals(List.of(), ModCheck.problems(in));
    }

    @Test
    void forgeRequirementsAreRead() throws IOException {
        instance(Loader.FORGE, "1.20.1", "47.4.0");
        put("a.jar", forge("rails", "1.0", "[[dependencies.rails]]\nmodId=\"create\"\nmandatory=true\nversionRange=\"[0.5.1,)\"\nordering=\"NONE\"\nside=\"BOTH\"\n"
                + "[[dependencies.rails]]\nmodId=\"jei\"\nmandatory=false\nversionRange=\"[1,)\"\nordering=\"NONE\"\nside=\"BOTH\"\n"));
        List<Problem> r = ModCheck.problems(in);
        assertEquals(1, r.size());
        assertEquals(Kind.MISSING, r.get(0).kind());
        assertEquals("create", r.get(0).need().id());
    }

    @Test
    void oldForgeRequirementsAreReadFromClasses() throws IOException {
        instance(Loader.FORGE, "1.12.2", "14.23.5.2860");
        byte[] type;
        try (var s = ModsTest.class.getResourceAsStream("/wave/old/OldMod.class")) {
            type = s.readAllBytes();
        }
        put("quark.jar", jar(Map.of("wave/old/OldMod.class", type)));
        List<Problem> r = ModCheck.problems(in);
        assertEquals(1, r.size());
        assertEquals("autoreglib", r.get(0).need().id());
        assertEquals("Quark", r.get(0).mod().name);
    }

    // ---------- Подбор ----------

    @Test
    void theOtherModIsReplacedAndCanBeReturned() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        byte[] old = fabric("sodium", "0.5.1", ""), iris = fabric("iris", "1.8.0", "\"depends\":{\"sodium\":\"0.6.x\"}");
        publish("sodium", "0.8.0", fabric("sodium", "0.8.0", ""), "1.21.1", "fabric", false);
        publish("sodium", "0.6.5", fabric("sodium", "0.6.5", ""), "1.21.1", "fabric", false);
        publish("sodium", "0.5.1", old, "1.21.1", "fabric", false);
        publish("iris", "1.8.0", iris, "1.21.1", "fabric", false);
        put("iris.jar", iris);
        put("sodium-old.jar", old);
        assertEquals(List.of("Sodium: 0.5.1 → 0.6.5"), text(fix()));
        assertEquals(Set.of("iris.jar", "sodium-0.6.5.jar"), mods());
        assertEquals(List.of(), ModCheck.problems(in));
        assertTrue(ModFixer.canUndo(in));
        ModFixer.undo(in);
        assertEquals(Set.of("iris.jar", "sodium-old.jar"), mods());
        assertArrayEquals(old, Files.readAllBytes(in.game().resolve("mods/sodium-old.jar")));
        assertFalse(ModFixer.canUndo(in));
    }

    @Test
    void pageLiesAboutVersionButFileDoesNot() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        byte[] late = fabric("late", "2.0", "\"depends\":{\"minecraft\":\">=1.21.4\"}");
        publish("late", "2.1", fabric("late", "2.1", "\"depends\":{\"minecraft\":\">=1.21.4\"}"), "1.21.1", "fabric", false);
        publish("late", "1.9", fabric("late", "1.9", "\"depends\":{\"minecraft\":\"1.21.x\"}"), "1.21.1", "fabric", false);
        publish("late", "2.0", late, "1.21.4", "fabric", false);
        put("late.jar", late);
        assertEquals(List.of("Late: 2.0 → 1.9"), text(fix()));
    }

    @Test
    void missingLibraryIsAdded() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        publish("library", "3.0", fabric("library", "3.0", "\"depends\":{\"core-lib\":\"*\"}"), "1.21.1", "fabric", false);
        publish("core-lib", "1.0", fabric("core-lib", "1.0", ""), "1.21.1", "fabric", false);
        put("lonely.jar", fabric("lonely", "1.0", "\"depends\":{\"library\":\">=2\"}"));
        fix();
        assertEquals(Set.of("lonely.jar", "library-3.0.jar", "core-lib-1.0.jar"), mods());
        assertEquals(List.of(), ModCheck.problems(in));
    }

    @Test
    void hopelessModIsOnlySwitchedOff() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        put("good.jar", fabric("good", "1.0", ""));
        put("home-made.jar", fabric("homemade", "1.0", "\"depends\":{\"minecraft\":\"1.20.1\"}"));
        put("torn.jar", new byte[]{1, 2, 3});
        ModFixer.Plan p = fix();
        assertEquals(Set.of("good.jar", "home-made.jar.disabled", "torn.jar.disabled"), mods());
        assertTrue(p.changes().stream().allMatch(c -> c.act() == ModFixer.Act.DISABLE && !c.why().isEmpty()));
        ModFixer.undo(in);
        assertEquals(Set.of("good.jar", "home-made.jar", "torn.jar"), mods());
    }

    @Test
    void severalFixesAreUndoneOneByOne() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        put("a.jar", new byte[]{1});
        fix();
        put("b.jar", new byte[]{2});
        fix();
        assertEquals(Set.of("a.jar.disabled", "b.jar.disabled"), mods());
        ModFixer.undo(in);
        assertEquals(Set.of("a.jar.disabled", "b.jar"), mods());
        ModFixer.undo(in);
        assertEquals(Set.of("a.jar", "b.jar"), mods());
        assertThrows(IOException.class, () -> ModFixer.undo(in));
    }

    @Test
    void spoiledDownloadChangesNothing() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        put("lonely.jar", fabric("lonely", "1.0", "\"depends\":{\"spoiled\":\"*\"}"));
        publish("spoiled", "1.0", fabric("spoiled", "1.0", ""), "1.21.1", "fabric", true);
        assertThrows(IOException.class, this::fix);
        assertEquals(Set.of("lonely.jar"), mods());
        assertFalse(ModFixer.canUndo(in));
    }

    @Test
    void failedReplacementIsRolledBackWithoutTouchingEarlierFix() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        put("a.jar", new byte[]{1});
        fix();
        Path b = put("b.jar", new byte[]{2}), c = put("c.jar", new byte[]{3});
        ModFixer.Plan p = ModFixer.plan(in, ModCheck.problems(in), Map.of(), new Job());
        Files.delete(p.changes().get(1).file());
        assertThrows(IOException.class, () -> ModFixer.apply(in, p, new Job()));
        assertTrue(Files.exists(b) || Files.exists(c));
        assertEquals(2, mods().size());
        assertTrue(mods().contains("a.jar.disabled"));
        ModFixer.undo(in);
        assertTrue(mods().contains("a.jar"));
    }

    // ---------- Падение ----------

    @Test
    void crashedModIsReplacedByVersionForThisGame() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        byte[] bad = fabric("leaves", "1.15", "");
        publish("leaves", "1.17", fabric("leaves", "1.17", ""), "1.21.1", "fabric", false);
        publish("leaves", "1.15", bad, "1.20.1", "fabric", false);
        put("leaves.jar", bad);
        put("good.jar", fabric("good", "1.0", ""));
        assertEquals(List.of(), ModCheck.problems(in));
        String log = """
                net.fabricmc.loader.impl.FormattedException: java.lang.RuntimeException: Mixin transformation of net.minecraft.class_310 failed
                Caused by: org.spongepowered.asm.mixin.throwables.MixinApplyError: Mixin [leaves.mixins.json:ClientMixin from mod leaves] from phase [DEFAULT] in config [leaves.mixins.json] FAILED during APPLY
                """;
        ModCrash.Result r = ModCrash.read(in, log, null);
        assertEquals(List.of("leaves"), r.problems().stream().map(p -> p.mod().id()).toList());
        assertEquals(List.of("Leaves: 1.15 → 1.17"), text(fix(r)));
        assertEquals(Set.of("good.jar", "leaves-1.17.jar"), mods());
        // Файл, на котором игра упала, второй раз не предлагаем
        assertEquals(1, in.crashed.size());
    }

    @Test
    void quietLogBlamesNobody() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        put("good.jar", fabric("good", "1.0", ""));
        assertEquals(List.of(), ModCrash.read(in, "java.lang.OutOfMemoryError: Java heap space\n\tat java.base/java.util.Arrays.copyOf(Arrays.java:1)\n", null).problems());
        assertFalse(ModCrash.refused("[main/INFO]: Loading 2 mods\nStopping!"));
    }
}
