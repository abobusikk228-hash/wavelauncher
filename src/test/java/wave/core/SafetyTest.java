package wave.core;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

import static org.junit.jupiter.api.Assertions.*;

/** То, чем лаунчер защищается от чужих файлов, серверов и страниц. */
class SafetyTest {
    @TempDir Path tmp;

    /** Запускает игру, чей журнал по слову ${jndi:…} пошёл бы за программой, вместе с нашим дополнением и без него. */
    @Test void journalDoesNotObeyTheChat() throws Exception {
        Path src = Files.createDirectories(tmp.resolve("org/apache/logging/log4j/core/lookup"));
        Files.writeString(src.resolve("JndiLookup.java"), "package org.apache.logging.log4j.core.lookup; public class JndiLookup { public String lookup(Object e, String key) { return \"ПОШЛА \" + key; } public String lookup(String key) { return lookup(null, key); } }");
        Files.writeString(tmp.resolve("M.java"), "public class M { public static void main(String[] a) throws Exception { var l = new org.apache.logging.log4j.core.lookup.JndiLookup(); System.out.print(l.lookup(null, \"x\") + \" \" + l.lookup(\"y\")); } }");
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-encoding", "UTF-8", "-d", tmp.toString(), src.resolve("JndiLookup.java").toString(), tmp.resolve("M.java").toString()));
        assertEquals("ПОШЛА x ПОШЛА y", run(List.of()));
        Path weak = tmp.resolve("log4j-core-2.14.1.jar");
        List<String> args = GameLauncher.guarded(List.of(), List.of(weak), Account.offline("Me"));
        assertEquals("null null", run(args));
    }

    private String run(List<String> args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of(ProcessHandle.current().info().command().orElse("java"), "-Dstdout.encoding=UTF-8", "-Dfile.encoding=UTF-8"));
        cmd.addAll(args);
        cmd.addAll(List.of("-cp", tmp.toString(), "M"));
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        return new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }

    @Test void onlyWeakJournalsAreGuarded() throws IOException {
        Account me = Account.offline("Me");
        for (String v : new String[]{"2.0-beta9", "2.8.1", "2.11.2", "2.14.1", "2.15.0"}) {
            List<String> r = GameLauncher.guarded(List.of(), List.of(Path.of("log4j-core-" + v + ".jar")), me);
            assertTrue(r.contains("-Dlog4j2.formatMsgNoLookups=true") && r.stream().anyMatch(a -> a.contains("wave-skins.jar=")), v);
        }
        for (String v : new String[]{"2.17.0", "2.17.1", "2.24.1", "3.0.0"})
            assertEquals(List.of(), GameLauncher.guarded(List.of(), List.of(Path.of("log4j-core-" + v + ".jar"), Path.of("log4j-api-2.8.1.jar")), me), v);
        List<String> mine = List.of("-javaagent:/x/wave-skins.jar=-,abc,guest");
        assertEquals(2, GameLauncher.guarded(mine, List.of(Path.of("log4j-core-2.8.1.jar")), me).size(), "второе такое же дополнение ни к чему");
    }

    @Test void archiveBombStops() throws IOException {
        Path bomb = tmp.resolve("bomb.zip");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(bomb))) {
            z.putNextEntry(new ZipEntry("mods/a.txt"));
            z.write(new byte[3 << 20]);
            z.closeEntry();
        }
        String e = assertThrows(IOException.class, () -> FileUtil.unzip(bomb, "", tmp.resolve("out"), n -> true, 1 << 20)).getMessage();
        assertTrue(e.startsWith("Архив bomb.zip"), e);
        FileUtil.unzip(bomb, "", tmp.resolve("fine"), n -> true);
        assertEquals(3 << 20, Files.size(tmp.resolve("fine/mods/a.txt")));
    }

    @Test void packCannotNameAnythingButAVersion() throws IOException {
        for (String v : new String[]{"1.21.1", "0.16.9", "14.23.5.2860", "1.20.1-47.3.0", "26.1-snapshot-3", "1.14 Pre-Release 2"}) assertTrue(Versions.plain(v), v);
        for (String v : new String[]{"../../x", "1/2", "1\\2", "", ".", "1..2", "-Dx", "1:2", "a\nb", "x".repeat(65)}) assertFalse(Versions.plain(v), v);
        Path pack = tmp.resolve("p.mrpack");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(pack))) {
            z.putNextEntry(new ZipEntry("modrinth.index.json"));
            z.write("{\"formatVersion\":1,\"game\":\"minecraft\",\"name\":\"x\",\"files\":[],\"dependencies\":{\"minecraft\":\"1.21.1\",\"fabric-loader\":\"../../../evil\"}}".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        int before = Instance.all().size();
        assertThrows(IOException.class, () -> Modrinth.importPack(pack, null, new Job()));
        assertEquals(before, Instance.all().size());
    }

    @Test void secretsGoOnlyWhereTheyWereSent() throws Exception {
        try (FakeServer other = new FakeServer()) {
            other.reply("/got", "200|ok");
            var hop = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            hop.createContext("/", x -> {
                x.getRequestBody().readAllBytes();
                // «localhost» и «127.0.0.1» для лаунчера разные серверы
                x.getResponseHeaders().add("Location", x.getRequestURI().getPath().equals("/same") ? "/other" : other.url.replace("127.0.0.1", "localhost") + "/got");
                x.sendResponseHeaders(307, -1);
                x.close();
            });
            hop.start();
            String at = "http://127.0.0.1:" + hop.getAddress().getPort();
            try {
                assertEquals("ok", Net.text(at + "/open"), "без секретов перенаправление обычное");
                other.seen.clear();
                for (String path : new String[]{"/away", "/same"}) {
                    String e = assertThrows(IOException.class, () -> Net.request(at + path, "POST", "{\"password\":\"x\"}", Map.of())).getMessage();
                    assertTrue(e.contains("localhost"), e);
                }
                assertThrows(IOException.class, () -> Net.request(at + "/away", "GET", null, Map.of("Authorization", "Bearer x")));
                assertEquals(List.of(), other.seen);
            } finally {
                hop.stop(0);
            }
        }
    }

    /** Страница в браузере может навести своё имя на 127.0.0.1, но назвать себя адресом службы не может. */
    @Test void skinServiceAnswersOnlyTheGame() throws Exception {
        String url = GameLauncher.agent(Account.offline("Me"), "1.21.1", "2024-08-08").stream().filter(a -> a.contains("http://127.0.0.1:")).findFirst().orElseThrow().replaceFirst(".*?(http://127\\.0\\.0\\.1:\\d+).*", "$1");
        int port = URI.create(url).getPort();
        assertEquals("", ask(port, "GET / HTTP/1.1\r\nHost: evil.example:" + port + "\r\n\r\n"));
        assertEquals("", ask(port, "GET http://192.168.0.1/ HTTP/1.1\r\nHost: 192.168.0.1\r\n\r\n"), "служба не посредник для чужих");
        assertTrue(ask(port, "GET / HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nConnection: close\r\n\r\n").startsWith("HTTP/1.1 "));
    }

    private static String ask(int port, String request) throws IOException {
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.setSoTimeout(5000);
            s.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            return new String(s.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    @Test void onlyRealDigestsAndAddressesAreTrusted() {
        assertTrue(Updater.trusted("https://github.com/" + App.REPOSITORY + "/releases/download/v1/Wavelauncher.jar", "sha256:" + "a".repeat(64)));
        for (String url : new String[]{"https://github.com/other/wavelauncher/releases/download/v1/Wavelauncher.jar", "https://github.com.evil.example/" + App.REPOSITORY + "/releases/download/v1/Wavelauncher.jar", "http://github.com/" + App.REPOSITORY + "/releases/download/v1/Wavelauncher.jar", ""})
            assertFalse(Updater.trusted(url, "sha256:" + "a".repeat(64)), url);
        for (String d : new String[]{"sha256:", "sha1:" + "a".repeat(40), "a".repeat(64), "sha256:" + "z".repeat(64)}) assertFalse(Updater.trusted("https://github.com/" + App.REPOSITORY + "/releases/download/v1/Wavelauncher.jar", d), d);
    }

    /** Строку в журнал пишет и чужой сервер, а описание мода его автор. Раньше такие строки подвешивали лаунчер на часы. */
    @Test void trickyTextIsReadQuickly() throws Exception {
        int n = 200_000;
        Instance in = Instance.create("Tricky", "1.20.1", Loader.FORGE, "47.4.32", "grass");
        Files.createDirectories(Content.Kind.MODS.dir(in));
        Files.move(mod("[[mods]]\nmodId=\"good\"\nversion=\"1\"\n"), Content.Kind.MODS.dir(in).resolve("good.jar"));
        List<String> lines = new ArrayList<>();
        for (String[] l : new String[][]{{"", "Mod '&' (() "}, {"Mod 'a' (b) ", "requires of x "}, {"Error", "-"}, {"", "Error"}, {"", "Error-"}, {"NoSuchMethodError: '", "$"}, {"NoSuchMethodError: '", "a."},
                {"", "MissingModsException: Mod ! ("}, {"", "Caught exception from ("}, {"\tat ", "a."}}) {
            lines.add(l[0] + l[1].repeat(n / l[1].length()));
            // И много строк покороче
            lines.addAll(Collections.nCopies(200, l[0] + l[1].repeat(1900 / l[1].length())));
        }
        String log = String.join("\n", lines);
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(20), () -> {
            Diagnosis.explain(log);
            ModCrash.read(in, log, log);
            assertEquals(0, GameProcess.lan("[1] [Z/A] [" + ".".repeat(n)));
            assertEquals("", Servers.clean("x" + "/".repeat(n) + "x"));
            for (String start : new String[]{"[" + "\t".repeat(n), "[a" + " ".repeat(n), "a=\"" + "x".repeat(n), "a=\"" + "\\\"".repeat(n), "a=\"" + "x".repeat(n) + "\""})
                assertEquals("good", ModInfo.read(mod(start + "\n[[mods]]\nmodId=\"good\"\nversion=\"1\"\n"), Loader.FORGE, "1.20.1").id(), start.substring(0, 5));
        });
    }

    private Path mod(String toml) throws IOException {
        Path p = Files.createTempFile(tmp, "m", ".jar");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(p))) {
            z.putNextEntry(new ZipEntry("META-INF/mods.toml"));
            z.write(toml.getBytes(StandardCharsets.UTF_8));
        }
        return p;
    }

    /** Ответы на обычные строки от этого не поменялись. */
    @Test void plainTextIsStillUnderstood() {
        assertTrue(Diagnosis.explain("x\n - Mod 'Sodium Extra' (sodium-extra) 0.5 requires any version of mod 'sodium', which is missing!\n").contains("sodium"));
        assertEquals(54321, GameProcess.lan("[12:00:00] [Render thread/INFO] [net.minecraft.client.Minecraft/]: Started serving on 54321"));
        assertEquals("play.example.net:25566", Servers.clean(" https://play.example.net:25566// "));
    }
}
