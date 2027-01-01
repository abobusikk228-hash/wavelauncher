package wave.core;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {
    private static final Path FILE = Dirs.ROOT.resolve("settings.json");

    /** Всё, что лаунчер знает сразу после запуска: ни настройки, ни язык ещё не прочитаны. */
    @BeforeEach
    void freshStart() throws ReflectiveOperationException {
        for (var f : new java.lang.reflect.Field[]{Settings.class.getDeclaredField("current"), Lang.class.getDeclaredField("now")}) {
            f.setAccessible(true);
            f.set(null, null);
        }
    }

    @AfterAll
    static void back() {
        Lang.use(Lang.RU);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\0\0\0\0\0\0\0\0", "{\"language\": \"de\", \"dark\": fal", "[1]", "null", "{\"width\": \"wide\"}"})
    void damagedFileDoesNotStopTheLauncher(String text) throws Exception {
        Files.writeString(FILE, text);
        Settings s = Settings.get();
        assertNull(s.language);
        assertTrue(s.dark);
        assertEquals(1280, s.width);
        s.language = "es";
        s.save();
        freshStart();
        assertSame(Lang.ES, Lang.now());
    }

    @Test
    void languageAskedFirstIsReadFromTheFile() throws Exception {
        Files.writeString(FILE, "{\"language\": \"de\", \"dark\": false}");
        assertSame(Lang.DE, Lang.now());
        assertFalse(Settings.get().dark);
    }

    @Test
    void savedFileIsShorterThanTheOldOne() throws Exception {
        Path f = Dirs.ROOT.resolve("x.json");
        Json.write(f, java.util.Map.of("long", "ж".repeat(5000)));
        Json.write(f, java.util.Map.of("a", "ё"));
        assertEquals("ё", Json.str(Json.read(f), "a"));
        assertFalse(Files.exists(Dirs.ROOT.resolve("x.json.tmp")));
    }

    @Test
    void damagedLoaderIsInstalledAgain() throws Exception {
        Path f = Dirs.VERSIONS.resolve("fabric-0.0-1.0/profile.json");
        Files.createDirectories(f.getParent());
        Files.writeString(f, "{\"id\": \"kept\"}");
        assertEquals("kept", Json.str(Loader.FABRIC.profile("0.0", "1.0", new Job()), "id"));
        Files.writeString(f, "");
        Job job = new Job();
        // Версии 0.0 не бывает, поэтому дальше похода за новым описанием дело не идёт
        Exception e = assertThrows(java.io.IOException.class, () -> Loader.FABRIC.profile("0.0", "1.0", job));
        assertFalse(e.getMessage().contains("profile.json"), e.getMessage());
    }
}
