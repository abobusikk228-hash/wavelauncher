package wave.core;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

import static org.junit.jupiter.api.Assertions.*;

class BasicsTest {
    @TempDir
    Path tmp;

    @Test
    void versionsAreOrderedAsNumbers() {
        assertTrue(VersionOrder.compare("1.10", "1.9") > 0);
        assertTrue(VersionOrder.compare("26.1", "1.21.11") > 0);
        assertTrue(VersionOrder.compare("1.21", "1.21.1") < 0);
        assertEquals(0, VersionOrder.compare("1.20.1", "1.20.1"));
    }

    @Test
    void mavenNamesBecomePaths() throws IOException {
        assertEquals("org/ow2/asm/asm/9.7/asm-9.7.jar", Libraries.mavenPath("org.ow2.asm:asm:9.7"));
        assertEquals("a/b/c/1/c-1-natives.zip", Libraries.mavenPath("a.b:c:1:natives@zip"));
        assertThrows(IOException.class, () -> Libraries.mavenPath("broken"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../x.jar", "mods/../../x", "/etc/passwd", "C:\\x", "..\\x", "mods\\..\\..\\x"})
    void pathsCannotLeaveTheFolder(String evil) {
        assertThrows(IOException.class, () -> FileUtil.inside(tmp, evil));
    }

    @Test
    void normalPathsStayInside() throws IOException {
        assertEquals(tmp.resolve("mods").resolve("a.jar"), FileUtil.inside(tmp, "mods/a.jar"));
    }

    @Test
    void archiveWithEvilNameIsRefused() throws IOException {
        Path zip = tmp.resolve("evil.zip"), to = Files.createDirectories(tmp.resolve("out/in"));
        try (var z = new ZipOutputStream(Files.newOutputStream(zip))) {
            z.putNextEntry(new ZipEntry("overrides/../../evil.txt"));
            z.write(1);
        }
        assertThrows(IOException.class, () -> FileUtil.unzip(zip, "overrides/", to, n -> true));
        assertFalse(Files.exists(tmp.resolve("out/evil.txt")));
        assertFalse(Files.exists(tmp.resolve("evil.txt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CON", "a/b:c*?", "...", "  ", "Моя сборка", "nul.txt", "x."})
    void folderNamesSuitWindows(String name) {
        String s = FileUtil.safeName(name);
        assertFalse(s.isBlank());
        assertTrue(s.matches("[^\\\\/:*?\"<>|]+"), s);
        assertFalse(s.endsWith(".") || s.endsWith(" "), s);
        assertFalse(s.matches("(?i)(con|nul|prn|aux|com\\d|lpt\\d)(\\..*)?"), s);
    }

    @Test
    void instanceFoldersAreLatin() {
        assertEquals("Vyzhivanie s druzyami", FileUtil.folderName("Выживание с друзьями"));
        assertEquals("Shchuka_ i eshche", FileUtil.folderName("Щука: и ещё"));
        assertEquals("Creme 1.21", FileUtil.folderName("Crème 1.21"));
        assertEquals("instance", FileUtil.folderName("生存"));
        assertEquals("instance", FileUtil.folderName("🌊"));
        assertEquals("_CON", FileUtil.folderName("CON"));
    }

    @Test
    void gameStartsInTheLauncherLanguage() throws IOException {
        Dirs.create();
        Instance in = Instance.create("lang", "1.21.1", Loader.VANILLA, null, "grass");
        Path options = in.game().resolve("options.txt");
        try {
            Lang.use(Lang.EN);
            GameLauncher.chooseLanguage(in, "2024-08-08");
            assertFalse(Files.exists(options));
            Lang.use(Lang.RU);
            GameLauncher.chooseLanguage(in, "2024-08-08");
            assertEquals("lang:ru_ru\n", Files.readString(options));
            Files.writeString(options, "lang:en_us\n");
            GameLauncher.chooseLanguage(in, "2024-08-08");
            assertEquals("lang:en_us\n", Files.readString(options), "выбор человека не трогаем");
            Files.delete(options);
            GameLauncher.chooseLanguage(in, "2014-05-14");
            assertEquals("lang:ru_RU\n", Files.readString(options));
        } finally {
            Lang.use(Lang.RU);
            FileUtil.deleteTree(in.dir());
        }
    }

    @Test
    void offlineIdMatchesTheServerOne() {
        // Так считает сам сервер: UUID.nameUUIDFromBytes("OfflinePlayer:Notch")
        assertEquals("b50ad385829d3141a2167e7d7539ba7f", Account.offline("Notch").uuid);
        assertTrue(Account.validName("Wave_1"));
        assertFalse(Account.validName("Волна"));
        assertFalse(Account.validName("ab"));
    }

    @Test
    void loaderDescriptionIsMergedOverVanilla() throws IOException {
        JsonObject base = Json.parse("""
                {"id":"1.20.1","mainClass":"net.minecraft.client.main.Main","libraries":[{"name":"org.ow2.asm:asm:9.3"},{"name":"a:b:1"}],
                 "arguments":{"game":["--a"],"jvm":["-x"]}}""").getAsJsonObject();
        JsonObject patch = Json.parse("""
                {"id":"fabric","mainClass":"knot","libraries":[{"name":"org.ow2.asm:asm:9.7"}],"arguments":{"game":["--b"],"jvm":["-y"]}}""").getAsJsonObject();
        JsonObject r = Versions.merge(base, patch);
        assertEquals("knot", Json.str(r, "mainClass"));
        assertEquals(List.of("--a", "--b"), Json.arr(Json.obj(r, "arguments"), "game").asList().stream().map(e -> e.getAsString()).toList());
        List<String> libs = Json.arr(r, "libraries").asList().stream().map(e -> Json.str(e.getAsJsonObject(), "name")).toList();
        assertTrue(libs.indexOf("org.ow2.asm:asm:9.7") >= 0 && libs.contains("a:b:1"), libs.toString());
    }

    @Test
    void modInfoIsReadFromToml() {
        String t = """
                modLoader="javafml"
                [[mods]]
                modId="x"
                displayName='Мод "Икс"'
                version="1.0"
                description='''
                две
                строки'''
                [[dependencies.x]]
                version="9"
                """;
        assertEquals("Мод \"Икс\"", Content.toml(t, "displayName", ""));
        assertEquals("1.0", Content.toml(t, "version", ""));
        assertEquals("две\nстроки", Content.toml(t, "description", "").strip());
        assertEquals("нет", Content.toml(t, "logoFile", "нет"));
    }

    @Test
    void commonCrashesAreExplained() {
        assertNotNull(Diagnosis.explain("java.lang.OutOfMemoryError: Java heap space"));
        assertNull(Diagnosis.explain("[Render thread/INFO]: Stopping!"));
    }

    @Test
    void worldBackupKeepsFilesButNotTheLock() throws IOException {
        Dirs.create();
        Instance in = Instance.create("Мир: проверка?", "1.21.1", Loader.VANILLA, null, "grass");
        Path w = Files.createDirectories(in.game().resolve("saves/New World/region"));
        Files.writeString(w.resolve("r.0.0.mca"), "данные");
        Files.writeString(w.resolveSibling("session.lock"), "x");
        Files.writeString(w.resolveSibling("level.dat"), "сломан");
        List<Worlds.World> worlds = Worlds.list(in);
        assertEquals(1, worlds.size());
        assertEquals("New World", worlds.get(0).title());
        Path zip = Worlds.backup(in, worlds.get(0), new Job());
        Path back = tmp.resolve("back");
        FileUtil.unzip(zip, "", back, n -> true);
        assertEquals("данные", Files.readString(back.resolve("New World/region/r.0.0.mca")));
        assertFalse(Files.exists(back.resolve("New World/session.lock")));

        Instance copy = in.copy("Копия", new Job());
        assertEquals("данные", Files.readString(copy.game().resolve("saves/New World/region/r.0.0.mca")));
        assertEquals(Set.of("Мир: проверка?", "Копия"), new HashSet<>(Instance.all().stream().map(i -> i.name).toList()));
        FileUtil.deleteTree(copy.dir());
        FileUtil.deleteTree(in.dir());
        assertTrue(Instance.all().isEmpty());
    }

    @Test
    void deletingDoesNotFollowLinks() throws IOException {
        Path outside = Files.createDirectories(tmp.resolve("important")), dir = Files.createDirectories(tmp.resolve("inst"));
        Files.writeString(outside.resolve("keep.txt"), "1");
        try {
            Files.createSymbolicLink(dir.resolve("saves"), outside);
        } catch (IOException | UnsupportedOperationException e) {
            return; // Windows без прав на ссылки
        }
        FileUtil.deleteTree(dir);
        assertFalse(Files.exists(dir));
        assertTrue(Files.exists(outside.resolve("keep.txt")));
    }
}
