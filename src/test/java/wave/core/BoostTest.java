package wave.core;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import wave.core.Boost.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static wave.core.FakeModrinth.*;

/** Ускорение игры: что оно меняет и возвращает ли всё назад. */
class BoostTest {
    private static final FakeModrinth SITE = new FakeModrinth();
    private static final Set<Step> ALL = EnumSet.allOf(Step.class), MODS = EnumSet.of(Step.MODS);
    private Instance in;

    @AfterAll
    static void stop() {
        SITE.close();
    }

    @BeforeEach
    void clean() {
        SITE.clear();
    }

    private void instance(Loader loader, String mc, String version) throws IOException {
        in = Instance.create("Проверка " + System.nanoTime(), mc, loader, version, "grass");
    }

    private void publish(String slug, String version, byte[] body, String... needs) {
        SITE.publish(slug, version, body, in.mc, in.loader().id, false, in, needs);
    }

    private Path file(String name, String text) throws IOException {
        Path f = in.game().resolve(name);
        Files.createDirectories(f.getParent());
        return Files.writeString(f, text, StandardCharsets.UTF_8);
    }

    private String text(String name) throws IOException {
        return Files.readString(in.game().resolve(name), StandardCharsets.UTF_8);
    }

    private void mod(String name, byte[] body) throws IOException {
        Files.write(Files.createDirectories(in.game().resolve("mods")).resolve(name), body);
    }

    private Set<String> mods() throws IOException {
        Path d = in.game().resolve("mods");
        if (!Files.isDirectory(d)) return Set.of();
        try (var s = Files.list(d)) {
            return s.map(p -> p.getFileName().toString()).collect(Collectors.toCollection(TreeSet::new));
        }
    }

    private Result boost(Set<Step> steps, Look look) throws IOException {
        return Boost.apply(in, Boost.plan(in, new Job()), steps, look, new Job());
    }

    // ---------- Настройки игры ----------

    /** Разные версии пишут одно и то же по-разному. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "1.5.2;viewDistance:0/fpsLimit:1/clouds:true/fancyGraphics:true/particles:0/enableVsync:true;viewDistance:2/fpsLimit:0/clouds:false/fancyGraphics:false/particles:2/enableVsync:false",
            "1.7.10;renderDistance:16/maxFps:120/clouds:true/fancyGraphics:true/particles:0/enableVsync:true;renderDistance:6/maxFps:260/clouds:false/fancyGraphics:false/particles:2/enableVsync:false",
            "1.18.2;renderDistance:12/simulationDistance:12/maxFps:60/renderClouds:true/graphicsMode:1/particles:0/entityShadows:true/entityDistanceScaling:1.0/biomeBlendRadius:2/enableVsync:false;renderDistance:6/simulationDistance:5/maxFps:260/renderClouds:false/graphicsMode:0/particles:2/entityShadows:false/entityDistanceScaling:0.75/biomeBlendRadius:0/enableVsync:false",
            "1.20.1;renderDistance:5/simulationDistance:5/maxFps:260/renderClouds:\"fast\"/graphicsMode:0/particles:2/entityShadows:false/entityDistanceScaling:0.5/biomeBlendRadius:0/enableVsync:false;renderDistance:5/simulationDistance:5/maxFps:260/renderClouds:\"false\"/graphicsMode:0/particles:2/entityShadows:false/entityDistanceScaling:0.5/biomeBlendRadius:0/enableVsync:false"})
    void optionsOfEveryAge(String mc, String before, String after) throws IOException {
        instance(Loader.VANILLA, mc, null);
        file("options.txt", before.replace('/', '\n') + "\n");
        Options o = Options.of(in);
        for (Options.Change c : o.look(Options.Look.HARD)) o.set(c.key(), c.to());
        for (Options.Change c : o.limit()) o.set(c.key(), c.to());
        o.save();
        assertEquals(after.replace('/', '\n') + "\n", text("options.txt").replaceAll("(?m)^useVbo:.*\n", ""));
    }

    @Test
    void newGamesGetTheirOwnPreset() throws IOException {
        instance(Loader.VANILLA, "1.21.11", null);
        file("options.txt", "graphicsPreset:\"fancy\"\ncutoutLeaves:true\nrenderDistance:16\n");
        Options o = Options.of(in);
        for (Options.Change c : o.look(Options.Look.HARD)) o.set(c.key(), c.to());
        assertEquals("\"custom\"", o.get("graphicsPreset"));
        assertEquals("false", o.get("cutoutLeaves"));
        assertEquals("\"false\"", o.get("renderClouds"));
    }

    @Test
    void firstStartOfNewGameKeepsFastGraphics() throws IOException {
        instance(Loader.VANILLA, "26.1.2", null);
        boost(EnumSet.of(Step.LOOK), Look.HARD);
        assertTrue(text("options.txt").contains("graphicsMode:0\n"));
        instance(Loader.VANILLA, "1.21.1", null);
        boost(EnumSet.of(Step.LOOK), Look.HARD);
        assertTrue(text("options.txt").contains("graphicsMode:0\n"));
        instance(Loader.VANILLA, "26.1.2", null);
        boost(EnumSet.of(Step.LOOK), Look.SOFT);
        assertFalse(text("options.txt").contains("graphicsMode"));
    }

    @Test
    void foreignLinesStayByteForByte() throws IOException {
        instance(Loader.VANILLA, "1.7.10", null);
        byte[] odd = "resourcePacks:[\"\u00cf\u00e0\u00ea.zip\"]\r\nkey_key.attack:-100\r\nmaxFps:30\r\n".getBytes(StandardCharsets.ISO_8859_1);
        Files.write(Files.createDirectories(in.game()).resolve("options.txt"), odd);
        boost(EnumSet.of(Step.LIMIT), Look.SOFT);
        String now = new String(Files.readAllBytes(in.game().resolve("options.txt")), StandardCharsets.ISO_8859_1);
        assertTrue(now.startsWith("resourcePacks:[\"\u00cf\u00e0\u00ea.zip\"]\r\nkey_key.attack:-100\r\nmaxFps:260\r\n"), now);
        Boost.undo(in);
        assertArrayEquals(odd, Files.readAllBytes(in.game().resolve("options.txt")));
    }

    @Test
    void secondBoostRemembersTheFirstState() throws IOException {
        instance(Loader.VANILLA, "1.8.9", null);
        file("options.txt", "renderDistance:16\nparticles:0\n");
        boost(EnumSet.of(Step.LOOK), Look.SOFT);
        assertTrue(text("options.txt").contains("renderDistance:10\n"));
        boost(EnumSet.of(Step.LOOK), Look.HARD);
        assertTrue(text("options.txt").contains("renderDistance:6\n"));
        Boost.undo(in);
        assertEquals("renderDistance:16\nparticles:0\n", text("options.txt"));
        assertFalse(Boost.canUndo(in));
    }

    @Test
    void ownChangesSurviveUndo() throws IOException {
        instance(Loader.VANILLA, "1.8.9", null);
        file("options.txt", "renderDistance:16\nparticles:0\n");
        boost(EnumSet.of(Step.LOOK), Look.SOFT);
        file("options.txt", text("options.txt").replace("renderDistance:10", "renderDistance:8"));
        Boost.undo(in);
        assertEquals("renderDistance:8\nparticles:0\n", text("options.txt"));
    }

    @Test
    void wordsTellWhatChanges() throws IOException {
        instance(Loader.VANILLA, "1.20.1", null);
        file("options.txt", "renderDistance:16\nsimulationDistance:5\nrenderClouds:\"true\"\nparticles:2\nentityShadows:false\nbiomeBlendRadius:0\ngraphicsMode:0\n");
        assertEquals("дальность 10 вместо 16, облака плоские", Boost.words(in, Look.SOFT));
        file("options.txt", "renderDistance:6\nsimulationDistance:5\nrenderClouds:\"false\"\nparticles:2\nentityShadows:false\nbiomeBlendRadius:0\ngraphicsMode:0\nentityDistanceScaling:0.5\n");
        assertNull(Boost.words(in, Look.HARD));
    }

    // ---------- Моды ----------

    @Test
    void speedModsComeWithWhatTheyNeedAndLeaveTogether() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        mod("own.jar", fabric("own", "1.0", ""));
        publish("sodium", "0.8.0", fabric("sodium", "0.8.0", ""));
        publish("entityculling", "1.9", fabric("entityculling", "1.9", "\"depends\":{\"fabric-api\":\"*\"}"), "fabric-api");
        publish("fabric-api", "0.116", fabric("fabric-api", "0.116", ""));
        Plan p = Boost.plan(in, new Job());
        assertEquals(List.of("Sodium", "EntityCulling"), p.mods());
        assertNull(p.loader());
        Result r = Boost.apply(in, p, MODS, Look.SOFT, new Job());
        assertEquals(List.of(), r.left());
        assertEquals(Set.of("own.jar", "sodium-0.8.0.jar", "entityculling-1.9.jar", "fabric-api-0.116.jar"), mods());
        assertEquals(List.of("Entityculling", "Sodium"), Boost.plan(in, new Job()).have().stream().sorted().toList());
        Boost.undo(in);
        assertEquals(Set.of("own.jar"), mods());
    }

    @Test
    void libraryNeededByAnotherModStays() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        publish("entityculling", "1.9", fabric("entityculling", "1.9", "\"depends\":{\"fabric-api\":\"*\"}"), "fabric-api");
        publish("fabric-api", "0.116", fabric("fabric-api", "0.116", ""));
        boost(MODS, Look.SOFT);
        mod("later.jar", fabric("later", "1.0", "\"depends\":{\"fabric-api\":\"*\"}"));
        Boost.undo(in);
        assertEquals(Set.of("later.jar", "fabric-api-0.116.jar"), mods());
    }

    @Test
    void conflictTakesAnOlderRelease() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        mod("iris.jar", fabric("iris", "1.8.0", "\"depends\":{\"sodium\":\"0.6.x\"}"));
        publish("sodium", "0.8.0", fabric("sodium", "0.8.0", ""));
        publish("sodium", "0.6.5", fabric("sodium", "0.6.5", ""));
        assertEquals(List.of("Sodium"), boost(MODS, Look.SOFT).added());
        assertEquals(Set.of("iris.jar", "sodium-0.6.5.jar"), mods());
    }

    @Test
    void modThatNeverFitsIsLeftOut() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        mod("own.jar", fabric("own", "1.0", "\"breaks\":{\"lithium\":\"*\"}"));
        publish("lithium", "0.15", fabric("lithium", "0.15", ""));
        publish("sodium", "0.8.0", fabric("sodium", "0.8.0", ""));
        Result r = boost(MODS, Look.SOFT);
        assertEquals(List.of("Sodium"), r.added());
        assertEquals(List.of("Lithium"), r.left());
        assertEquals(Set.of("own.jar", "sodium-0.8.0.jar"), mods());
    }

    @Test
    void spoiledDownloadLeavesEverythingAsItWas() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        file("options.txt", "renderDistance:16\n");
        mod("own.jar", fabric("own", "1.0", ""));
        SITE.publish("sodium", "0.8.0", fabric("sodium", "0.8.0", ""), "1.21.1", "fabric", true, in);
        publish("lithium", "0.15", fabric("lithium", "0.15", ""));
        assertThrows(IOException.class, () -> boost(ALL, Look.HARD));
        assertEquals(Set.of("own.jar"), mods());
        assertEquals("renderDistance:16\n", text("options.txt"));
        assertFalse(Boost.canUndo(in));
    }

    @Test
    void switchedOffSpeedModIsSwitchedOn() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        mod("my-sodium.jar.disabled", fabric("sodium", "0.6.5", ""));
        assertEquals(List.of("Sodium"), boost(MODS, Look.SOFT).added());
        assertEquals(Set.of("my-sodium.jar"), mods());
        Boost.undo(in);
        assertEquals(Set.of("my-sodium.jar.disabled"), mods());
    }

    @Test
    void optifineIsNotJoinedBySodium() throws IOException {
        instance(Loader.FORGE, "1.20.1", "47.4.0");
        mod("OptiFine_1.20.1_HD_U_I6.jar", jar(Map.of("optifine/Installer.class", new byte[]{1})));
        publish("embeddium", "0.3", forge("embeddium", "0.3", ""));
        publish("ferrite-core", "6.0", forge("ferritecore", "6.0", ""));
        Plan p = Boost.plan(in, new Job());
        assertEquals(List.of("FerriteCore"), p.mods());
        assertEquals(List.of("OptiFine"), p.have());
    }

    @Test
    void plainGameGetsFabricAndGivesItBack() throws IOException {
        instance(Loader.VANILLA, "1.21.1", null);
        Path list = Dirs.CACHE.resolve("loader/meta.fabricmc.net-1.21.1.json");
        Files.createDirectories(list.getParent());
        Files.writeString(list, "[{\"loader\":{\"version\":\"0.20.1\",\"stable\":true}}]");
        Instance fabric = in.with(Loader.FABRIC, "0.20.1");
        // Ради одного мелкого мода загрузчик не ставим
        SITE.publish("lithium", "0.15", fabric("lithium", "0.15", ""), "1.21.1", "fabric", false, fabric);
        assertNull(Boost.plan(in, new Job()).loader());
        SITE.publish("sodium", "0.8.0", fabric("sodium", "0.8.0", ""), "1.21.1", "fabric", false, fabric);
        Plan p = Boost.plan(in, new Job());
        assertEquals(Loader.FABRIC, p.loader());
        Boost.apply(in, p, MODS, Look.SOFT, new Job());
        assertEquals("fabric 0.20.1", in.loader + " " + in.loaderVersion);
        assertEquals(Set.of("lithium-0.15.jar", "sodium-0.8.0.jar"), mods());
        Boost.undo(in);
        assertEquals(Loader.VANILLA, in.loader());
        assertEquals(Set.of(), mods());
    }

    @Test
    void loaderStaysWhenOwnModsAppeared() throws IOException {
        instance(Loader.VANILLA, "1.21.1", null);
        Path list = Dirs.CACHE.resolve("loader/meta.fabricmc.net-1.21.1.json");
        Files.createDirectories(list.getParent());
        Files.writeString(list, "[{\"loader\":{\"version\":\"0.20.1\",\"stable\":true}}]");
        SITE.publish("sodium", "0.8.0", fabric("sodium", "0.8.0", ""), "1.21.1", "fabric", false, in.with(Loader.FABRIC, "0.20.1"));
        boost(MODS, Look.SOFT);
        mod("own.jar", fabric("own", "1.0", ""));
        Boost.undo(in);
        assertEquals(Loader.FABRIC, in.loader());
        assertEquals(Set.of("own.jar"), mods());
    }

    // ---------- Шейдеры и память ----------

    @Test
    void shadersGoOffAndComeBack() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        mod("iris.jar", fabric("iris", "1.8.0", ""));
        String was = "#Iris\ncolorSpace=SRGB\nenableShaders=true\nshaderPack=Complementary \u0448.zip\n";
        file("config/iris.properties", was);
        assertEquals("Complementary \u0448", Boost.plan(in, new Job()).shaders());
        boost(EnumSet.of(Step.SHADERS), Look.SOFT);
        assertEquals(was.replace("=true", "=false"), text("config/iris.properties"));
        assertNull(Boost.plan(in, new Job()).shaders());
        // Iris дописал своё, пока шейдеры были выключены: это не теряется
        file("config/iris.properties", text("config/iris.properties") + "maxShadowRenderDistance=32\n");
        Boost.undo(in);
        assertEquals(was + "maxShadowRenderDistance=32\n", text("config/iris.properties"));
    }

    @Test
    void shadersChosenAfterwardsStay() throws IOException {
        instance(Loader.FORGE, "1.12.2", "14.23.5.2864");
        mod("OptiFine_1.12.2_HD_U_G5.jar", jar(Map.of("optifine/Installer.class", new byte[]{1})));
        file("optionsshaders.txt", "antialiasingLevel=0\nshaderPack=SEUS.zip\n");
        assertEquals("SEUS", Boost.plan(in, new Job()).shaders());
        boost(EnumSet.of(Step.SHADERS), Look.SOFT);
        assertEquals("antialiasingLevel=0\nshaderPack=OFF\n", text("optionsshaders.txt"));
        file("optionsshaders.txt", "antialiasingLevel=0\nshaderPack=BSL.zip\n");
        Boost.undo(in);
        assertEquals("antialiasingLevel=0\nshaderPack=BSL.zip\n", text("optionsshaders.txt"));
    }

    @Test
    void emptyShaderPackIsNotShaders() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        mod("iris.jar", fabric("iris", "1.8.0", ""));
        file("config/iris.properties", "shaderPack=\nenableShaders=true\n");
        assertNull(Boost.plan(in, new Job()).shaders());
    }

    @Test
    void tooLittleMemoryIsRaised() throws IOException {
        instance(Loader.FABRIC, "1.21.1", "0.16.9");
        in.memory = 512;
        int need = Boost.plan(in, new Job()).memory();
        assertTrue(need >= 1024 && need <= Memory.TOTAL_MB, need + " MB");
        boost(EnumSet.of(Step.MEMORY), Look.SOFT);
        assertEquals(need, in.memory);
        assertEquals(0, Boost.plan(in, new Job()).memory());
        Boost.undo(in);
        assertEquals(512, in.memory);
    }

    @Test
    void nothingToDoLeavesNoTrace() throws IOException {
        instance(Loader.VANILLA, "1.8.9", null);
        boost(EnumSet.noneOf(Step.class), Look.SOFT);
        assertFalse(Boost.canUndo(in));
        assertFalse(Files.exists(in.game().resolve("options.txt")));
    }
}
