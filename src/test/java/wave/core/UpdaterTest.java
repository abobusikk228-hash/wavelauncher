package wave.core;

import org.junit.jupiter.api.*;

import javax.tools.ToolProvider;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.jar.*;

import static org.junit.jupiter.api.Assertions.*;

/** Обновление лаунчера с местного сервера, который отвечает так же, как GitHub. */
class UpdaterTest {
    private static FakeServer server;
    private static byte[] good, broken;
    private Path self;

    @BeforeAll static void start() throws Exception {
        server = new FakeServer();
        System.setProperty("wave.updates", server.url + "/latest");
        good = program(0);
        broken = program(1);
    }

    @AfterAll static void stop() {
        server.close();
    }

    @BeforeEach void place() throws IOException {
        self = Files.write(Files.createDirectories(Dirs.ROOT.resolve("app")).resolve("Мой лаунчер.jar"), new byte[]{1});
        Updater.self = self;
        Updater.exe = null;
    }

    /** Программа, которая сразу закрывается с этим кодом. */
    private static byte[] program(int code) throws Exception {
        Path dir = Files.createDirectories(Dirs.ROOT.resolve("program" + code));
        Path source = Files.writeString(dir.resolve("M.java"), "public class M { public static void main(String[] a) { System.exit(a[0].equals(\"--help\") ? " + code + " : 9); } }");
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17", source.toString()));
        Manifest m = new Manifest();
        m.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        m.getMainAttributes().put(Attributes.Name.MAIN_CLASS, "M");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JarOutputStream j = new JarOutputStream(out, m)) {
            j.putNextEntry(new JarEntry("M.class"));
            j.write(Files.readAllBytes(dir.resolve("M.class")));
        }
        return out.toByteArray();
    }

    private static String sum(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    private static void release(String tag, String file, String state, byte[] body, String sha) {
        server.file("/new.jar", body);
        server.reply("/latest", "200|{\"tag_name\":\"" + tag + "\",\"html_url\":\"https://example.org/page\",\"assets\":[{\"name\":\"Wavelauncher.exe\",\"state\":\"uploaded\"},"
                + "{\"name\":\"" + file + "\",\"state\":\"" + state + "\",\"size\":" + body.length + ",\"digest\":\"sha256:" + sha + "\",\"browser_download_url\":\"" + server.url + "/new.jar\"}]}");
    }

    private static Updater.Release next(byte[] body) throws Exception {
        release("v99.10.0", "Wavelauncher.jar", "uploaded", body, sum(body));
        return Updater.find(true);
    }

    @Test void onlyNewerAndCompleteReleasesCount() throws Exception {
        Updater.Release r = next(good);
        assertEquals("99.10.0", r.version());
        assertEquals("https://example.org/page", r.page());
        for (String tag : new String[]{"v" + App.VERSION, "v0.9", "99.0.0", "v99.0/../../x", "v99.0.0-beta", ""}) {
            release(tag, "Wavelauncher.jar", "uploaded", good, sum(good));
            assertNull(Updater.find(true), tag);
        }
        release("v99.0.0", "Other.jar", "uploaded", good, sum(good));
        assertNull(Updater.find(true), "файлов ещё нет");
        release("v99.0.0", "Wavelauncher.jar", "starter", good, sum(good));
        assertNull(Updater.find(true), "файл ещё загружается");
        server.reply("/latest", "404|{}");
        assertNull(Updater.find(true), "выпусков нет");
        server.reply("/latest", "403|{}");
        assertThrows(Net.HttpError.class, () -> Updater.find(true));
    }

    @Test void gitHubIsAskedOncePerHour() throws Exception {
        next(good);
        assertNotNull(Updater.find(false));
        int asked = server.seen.size();
        assertNotNull(Updater.find(false));
        assertEquals(asked, server.seen.size());
    }

    @Test void jarReplacesItself() throws Exception {
        Files.setPosixFilePermissions(self, PosixFilePermissions.fromString("rwxr-xr-x"));
        assertTrue(Updater.able());
        Updater.install(next(good), new Job());
        assertArrayEquals(good, Files.readAllBytes(self));
        assertEquals("rwxr-xr-x", PosixFilePermissions.toString(Files.getPosixFilePermissions(self)));
        clean();
    }

    @Test void badFilesAreNotInstalled() throws Exception {
        Updater.Release r = next(broken);
        assertTrue(assertThrows(IOException.class, () -> Updater.install(r, new Job())).getMessage().contains("не запускается"));
        release("v99.10.0", "Wavelauncher.jar", "uploaded", good, sum(broken));
        Updater.Release other = Updater.find(true);
        assertTrue(assertThrows(IOException.class, () -> Updater.install(other, new Job())).getMessage().contains("повреждённым"));
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(self));
        clean();
    }

    /** После обновления и после ошибки лишних файлов не остаётся. */
    private void clean() throws IOException {
        for (Path d : new Path[]{self.getParent(), Dirs.ROOT.resolve("launcher")})
            try (var s = Files.list(d)) {
                assertEquals(d.equals(self.getParent()) ? 1 : 0, s.count(), d.toString());
            }
    }

    @Test void programGetsNewJarNextToData() throws Exception {
        Updater.exe = "Wavelauncher.exe";
        Updater.install(next(good), new Job());
        Path dir = Dirs.ROOT.resolve("launcher");
        var u = Json.read(dir.resolve("update.json"));
        assertEquals("99.10.0", Json.str(u, "version"));
        assertEquals(sum(good), Json.str(u, "sha256"));
        assertArrayEquals(good, Files.readAllBytes(dir.resolve(Json.str(u, "file"))));
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(self));
        // Скачанное второй раз не качается
        int asked = server.seen.size();
        Updater.install(new Updater.Release("99.10.0", null, server.url + "/new.jar", sum(good), good.length), new Job());
        assertEquals(asked, server.seen.size());
        Updater.forget();
        assertFalse(Files.exists(dir.resolve("update.json")));
        FileUtil.deleteTree(dir);
    }
}
