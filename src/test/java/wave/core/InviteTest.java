package wave.core;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import java.util.zip.*;

import static org.junit.jupiter.api.Assertions.*;

/** Приглашение: один человек собирает код, другой получает по нему такую же сборку. Modrinth заменяет местный сервер. */
class InviteTest {
    private static final FakeServer SERVER;

    static {
        try {
            SERVER = new FakeServer();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        System.setProperty("wave.modrinth", SERVER.url);
    }

    private final Map<String, String> byHash = new LinkedHashMap<>(), byId = new LinkedHashMap<>();
    private Instance host;
    /** Такого файла на Modrinth нет, и имя у него длинное. */
    private static final String OWN = "own-mod-" + "x".repeat(80) + "+1.21.1.jar";

    @AfterAll static void stop() {
        SERVER.close();
    }

    @BeforeEach void start() throws IOException {
        SERVER.reply("/version_files", "200|{}");
        SERVER.reply("/versions", "200|[]");
        host = Instance.create("Наш сервер", "1.21.1", Loader.FABRIC, "0.16.9", "water");
    }

    private static byte[] body(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String sha(byte[] b) {
        var md = FileUtil.sha1();
        md.update(b);
        return FileUtil.hex(md);
    }

    /** Выкладывает версию на поддельный Modrinth; первый файл главный. */
    private void publish(String id, String project, String... files) {
        List<String> f = new ArrayList<>();
        for (String n : files) {
            byte[] b = body(n);
            SERVER.file("/files/" + n, b);
            f.add("{\"primary\":" + f.isEmpty() + ",\"filename\":\"" + n + "\",\"url\":\"" + SERVER.url + "/files/" + n + "\",\"size\":" + b.length + ",\"hashes\":{\"sha1\":\"" + sha(b) + "\"}}");
        }
        String v = "{\"id\":\"" + id + "\",\"project_id\":\"" + project + "\",\"version_number\":\"1\",\"files\":[" + String.join(",", f) + "]}";
        for (String n : files) byHash.put(sha(body(n)), v);
        byId.put(id, v);
        SERVER.reply("/version_files", "200|{" + byHash.entrySet().stream().map(e -> "\"" + e.getKey() + "\":" + e.getValue()).collect(Collectors.joining(",")) + "}");
        SERVER.reply("/versions", "200|[" + String.join(",", byId.values()) + "]");
    }

    private static Path put(Instance in, Content.Kind k, String name) throws IOException {
        return Files.write(Files.createDirectories(k.dir(in)).resolve(name), body(name.replace(".disabled", "")));
    }

    private static Set<String> files(Instance in, Content.Kind k) throws IOException {
        if (!Files.isDirectory(k.dir(in))) return Set.of();
        try (var s = Files.list(k.dir(in))) {
            return s.map(p -> p.getFileName().toString()).collect(Collectors.toCollection(TreeSet::new));
        }
    }

    private Invite invite(String server) throws IOException {
        return Invite.of(host, new Job()).to(server);
    }

    @Test void friendGetsTheSameInstance() throws IOException {
        publish("AAAAAAAA", "sodium", "sodium.jar");
        publish("BBBBBBBB", "iris", "iris.jar");
        publish("CCCCCCCC", "fresh", "fresh.zip");
        put(host, Content.Kind.MODS, "sodium.jar");
        put(host, Content.Kind.MODS, "iris.jar.disabled");
        put(host, Content.Kind.MODS, OWN);
        put(host, Content.Kind.RESOURCE_PACKS, "fresh.zip");
        Invite sent = invite("play.example.com:25570");
        assertEquals(List.of(OWN), sent.missing);

        Invite got = Invite.read(sent.code());
        assertEquals("Наш сервер", got.name);
        assertEquals("play.example.com:25570", got.server);
        assertEquals(1, got.count(Content.Kind.MODS));
        Invite.Joined j = got.join(null, new Job());
        assertTrue(j.fresh());
        assertEquals(0, j.lost());
        Instance in = j.instance();
        assertEquals(List.of(OWN), Instance.all().stream().filter(i -> got.id.equals(i.joined)).findFirst().orElseThrow().asked());
        assertNotEquals(host.dir(), in.dir());
        assertEquals("1.21.1 fabric 0.16.9 water", in.mc + " " + in.loader + " " + in.loaderVersion + " " + in.icon);
        assertEquals("play.example.com:25570", in.server);
        assertEquals(Set.of("sodium.jar"), files(in, Content.Kind.MODS));
        assertEquals(Set.of("fresh.zip"), files(in, Content.Kind.RESOURCE_PACKS));
        assertEquals(List.of(new Servers.Server("Наш сервер", "play.example.com:25570")), Servers.list(in));
        put(in, Content.Kind.MODS, OWN);
        assertEquals(List.of(), in.asked());
        // В приглашении нет ничего лишнего: ни папок, ни параметров запуска
        assertNull(in.java);
        assertNull(in.jvmArgs);
    }

    @Test void secondInviteUpdatesTheSameInstance() throws IOException {
        publish("AAAAAAAA", "sodium", "sodium-1.jar");
        publish("BBBBBBBB", "iris", "iris-1.jar");
        publish("CCCCCCCC", "lithium", "lithium-1.jar");
        publish("DDDDDDDD", "zoom", "zoom-1.jar");
        for (String n : List.of("sodium-1.jar", "iris-1.jar", "lithium-1.jar", "zoom-1.jar")) put(host, Content.Kind.MODS, n);
        Instance in = Invite.read(invite("a.example.com").code()).join(null, new Job()).instance();
        assertEquals(4, files(in, Content.Kind.MODS).size());
        // Друг добавил своё, выключил один мод и обновил другой
        put(in, Content.Kind.MODS, "mine.jar");
        Files.writeString(in.game().resolve("options.txt"), "fov:1");
        Files.move(in.game().resolve("mods/zoom-1.jar"), in.game().resolve("mods/zoom-1.jar.disabled"));
        publish("EEEEEEEE", "lithium", "lithium-9.jar");
        Files.delete(in.game().resolve("mods/lithium-1.jar"));
        put(in, Content.Kind.MODS, "lithium-9.jar");

        publish("FFFFFFFF", "sodium", "sodium-2.jar");
        publish("GGGGGGGG", "zoom", "zoom-2.jar");
        for (String n : List.of("sodium-1.jar", "iris-1.jar", "zoom-1.jar")) Files.delete(host.game().resolve("mods").resolve(n));
        put(host, Content.Kind.MODS, "sodium-2.jar");
        put(host, Content.Kind.MODS, "zoom-2.jar");
        host.loaderVersion = "0.17.0";
        Invite again = Invite.read(invite("b.example.com").code());
        assertEquals(in.joined, again.id);
        Invite.Joined j = again.join(in, new Job());
        assertFalse(j.fresh());
        assertSame(in, j.instance());
        assertEquals(new TreeSet<>(List.of("lithium-1.jar", "mine.jar", "sodium-2.jar", "zoom-2.jar.disabled")), files(in, Content.Kind.MODS));
        assertEquals("0.17.0", in.loaderVersion);
        assertEquals("b.example.com", in.server);
        assertEquals("fov:1", Files.readString(in.game().resolve("options.txt")));
        assertEquals(List.of("a.example.com", "b.example.com"), Servers.list(in).stream().map(Servers.Server::address).toList());
    }

    @Test void brokenUpdateLeavesTheInstanceAsItWas() throws IOException {
        publish("AAAAAAAA", "sodium", "sodium-1.jar");
        put(host, Content.Kind.MODS, "sodium-1.jar");
        Instance in = Invite.read(invite("").code()).join(null, new Job()).instance();
        publish("BBBBBBBB", "sodium", "sodium-2.jar");
        publish("CCCCCCCC", "iris", "iris-1.jar");
        Files.delete(host.game().resolve("mods/sodium-1.jar"));
        put(host, Content.Kind.MODS, "sodium-2.jar");
        put(host, Content.Kind.MODS, "iris-1.jar");
        Invite v = invite("");
        SERVER.file("/files/iris-1.jar", body("iris-X.jar"));
        assertThrows(IOException.class, () -> v.join(in, new Job()));
        assertEquals(Set.of("sodium-1.jar"), files(in, Content.Kind.MODS));
        int before = Instance.all().size();
        assertThrows(IOException.class, () -> v.join(null, new Job()));
        assertEquals(before, Instance.all().size());
    }

    @Test void exactFileOfTheVersionIsSent() throws IOException {
        publish("AAAAAAAA", "maps", "maps-main.jar", "maps-lite.jar");
        put(host, Content.Kind.MODS, "maps-lite.jar");
        Instance in = Invite.read(invite("").code()).join(null, new Job()).instance();
        assertEquals(Set.of("maps-lite.jar"), files(in, Content.Kind.MODS));
        Path pack = Dirs.ROOT.resolve("x.mrpack");
        Modrinth.exportPack(host, pack, new Job());
        try (ZipFile z = new ZipFile(pack.toFile())) {
            String index = new String(z.getInputStream(z.getEntry("modrinth.index.json")).readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(index.contains("/files/maps-lite.jar") && !index.contains("maps-main.jar"), index);
        }
    }

    @Test void versionsGoneFromModrinthAreCounted() throws IOException {
        publish("AAAAAAAA", "sodium", "sodium.jar");
        publish("BBBBBBBB", "gone", "gone.jar");
        put(host, Content.Kind.MODS, "sodium.jar");
        put(host, Content.Kind.MODS, "gone.jar");
        String code = invite("").code();
        SERVER.reply("/versions", "200|[" + byId.get("AAAAAAAA") + "]");
        Invite.Joined j = Invite.read(code).join(null, new Job());
        assertEquals(1, j.lost());
        assertNull(j.instance().server);
        assertEquals(List.of(), Servers.list(j.instance()));
    }

    @Test void codeSurvivesMessengers() throws IOException {
        String code = invite("play.example.com").code();
        assertTrue(code.matches("WAVE-[A-Za-z0-9+/]+-WAVE"), code);
        String split = code.replaceAll("(.{20})", "$1\n");
        for (String s : List.of(code, "Заходи ко мне! Wavelauncher: https://example.com/x\n\n" + code + "\nжду", "«" + code + "»", "`" + split + "`", "\u200b" + code.substring(0, 30) + "\u200b" + code.substring(30))) {
            assertEquals("play.example.com", Invite.read(s).server, s);
            assertTrue(s.contains("\u200b") || Invite.in(s));
        }
        assertFalse(Invite.in(null));
        assertFalse(Invite.in("привет"));
        assertTrue(assertThrows(IOException.class, () -> Invite.read(code.substring(0, code.length() - 9))).getMessage().contains("не целиком"));
        assertTrue(assertThrows(IOException.class, () -> Invite.read("привет")).getMessage().contains("нет кода"));
        char c = code.charAt(40);
        String typo = code.substring(0, 40) + (c == 'A' ? 'B' : 'A') + code.substring(41);
        assertTrue(assertThrows(IOException.class, () -> Invite.read(typo)).getMessage().contains("повреждён"));
    }

    @Test void fiftyModsFitIntoOneMessage() throws IOException {
        Random r = new Random(1);
        String letters = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
        for (int i = 0; i < 50; i++) {
            publish(r.ints(8, 0, 62).mapToObj(x -> "" + letters.charAt(x)).collect(Collectors.joining()), "p" + i, "m" + i + ".jar");
            put(host, Content.Kind.MODS, "m" + i + ".jar");
        }
        String code = invite("play.example.com:25565").code();
        assertTrue(code.length() < 800, code.length() + "");
        assertEquals(50, Invite.read(code).count(Content.Kind.MODS));
    }

    private static byte[] unpack(String code) throws IOException {
        try (var z = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(code.replaceAll("^WAVE-|-WAVE$", ""))))) {
            return z.readAllBytes();
        }
    }

    private static String code(String json) throws IOException {
        var b = new ByteArrayOutputStream();
        try (var z = new DeflaterOutputStream(b)) {
            z.write(body(json));
        }
        return "WAVE-" + Base64.getEncoder().withoutPadding().encodeToString(b.toByteArray()) + "-WAVE";
    }

    @ParameterizedTest @ValueSource(strings = {
            "[]", "null", "{}", "{\"v\":1,\"id\":\"abcd1234\"}", "{\"v\":1,\"id\":\"../../x\",\"mc\":\"1.21\"}",
            "{\"v\":1,\"id\":\"abcd1234\",\"mc\":\"../../../etc\"}", "{\"v\":1,\"id\":\"abcd1234\",\"mc\":\"1..2\"}",
            "{\"v\":1,\"id\":\"abcd1234\",\"mc\":\"1.21\",\"loader\":\"evil\",\"with\":\"1\"}", "{\"v\":1,\"id\":\"abcd1234\",\"mc\":\"1.21\",\"loader\":\"fabric\"}",
            "{\"v\":1,\"id\":\"abcd1234\",\"mc\":\"1.21\",\"loader\":\"fabric\",\"with\":\"1/../2\"}", "{\"v\":1,\"id\":\"abcd1234\",\"mc\":\"1.21\",\"mod\":\"AAAA ../x\"}",
            "{\"v\":1,\"id\":\"abcd1234\",\"mc\":\"1.21\",\"ask\":[{}]}"})
    void badCodesAreRefused(String json) throws IOException {
        String c = code(json);
        assertTrue(assertThrows(IOException.class, () -> Invite.read(c)).getMessage().contains("повреждён"));
    }

    @Test void strangeFieldsAreCleaned() throws IOException {
        Invite v = Invite.read(code("{\"v\":1,\"id\":\"abcd1234\",\"mc\":\"1.21\",\"name\":\"  a\\nb\\u202e" + "x".repeat(200) + "\",\"icon\":\"../x\",\"server\":\"--gameDir /\",\"ask\":[\"a\\nb\"]}"));
        assertTrue(v.name.startsWith("a b") && v.name.length() <= 60);
        assertEquals("grass", v.icon);
        assertEquals("", v.server);
        assertEquals(List.of("a b"), v.missing);
        assertTrue(assertThrows(IOException.class, () -> Invite.read(code("{\"v\":3}"))).getMessage().contains("новой версии"));
        assertTrue(assertThrows(IOException.class, () -> Invite.read(code("{\"x\":\"" + " ".repeat(1 << 19) + "\"}"))).getMessage().contains("повреждён"));
    }

    @Test void inviteToTheWorld() throws IOException {
        String a = Json.parse(new String(unpack(Invite.of(host, new Job()).to("one.eu.e4mc.link", true).code()), StandardCharsets.UTF_8)).toString();
        assertTrue(a.contains("\"v\":2") && a.contains("\"world\":true"), "старый лаунчер должен попросить обновиться: " + a);
        assertFalse(new String(unpack(invite("play.example.com").code()), StandardCharsets.UTF_8).contains("world"), "обычный код понимают и старые лаунчеры");
        Invite one = Invite.read(Invite.of(host, new Job()).to("one.eu.e4mc.link", true).code());
        assertTrue(one.world);
        Instance in = one.join(null, new Job()).instance();
        assertNull(in.server, "адрес мира временный, и кнопка «Играть» потом не должна на него вести");
        assertEquals("one.eu.e4mc.link", in.friendServer);
        Servers.add(in, "Свой", "play.example.com");
        // В следующий раз адрес другой, и старый из списка игры пропадает
        Instance again = Invite.read(Invite.of(host, new Job()).to("two.eu.e4mc.link", true).code()).join(in, new Job()).instance();
        assertEquals(in.dir(), again.dir());
        assertEquals(List.of(new Servers.Server("Мир друга", "two.eu.e4mc.link"), new Servers.Server("Свой", "play.example.com")), Servers.list(again));
        assertFalse(Invite.read(code("{\"v\":2,\"id\":\"abcd1234\",\"mc\":\"1.21\",\"world\":true}")).world, "без адреса звать некуда");
    }

    @Test void addresses() {
        assertEquals("play.example.com:25565", Servers.clean(" https://play.example.com:25565/ "));
        assertEquals("сервер.рф", Servers.clean("сервер.рф"));
        assertEquals("[2001:db8::1]:25565", Servers.clean("[2001:db8::1]:25565"));
        for (String s : new String[]{null, "", "  ", "-x", "a;b", "--server", "a/b", "::", "%appdata%"}) assertEquals("", Servers.clean(s), s);
        for (String s : List.of("localhost", "127.0.0.1:25565", "192.168.0.5", "10.0.0.1", "172.20.1.1:1", "[fe80::1]:25565", "::1")) assertTrue(Servers.home(s), s);
        for (String s : List.of("26.12.1.1", "play.example.com", "172.32.0.1", "8.8.8.8:25565", "[2001:db8::1]", "")) assertFalse(Servers.home(s), s);
    }

    @Test void gameServerListIsKept() throws IOException {
        Path f = host.game().resolve("servers.dat");
        Map<String, Object> first = new LinkedHashMap<>(Map.of("name", "§aДом", "ip", "home.example.com", "icon", "abc")), secret = new LinkedHashMap<>(Map.of("name", "x", "ip", "hidden.example.com", "hidden", (byte) 1));
        Nbt.Items l = new Nbt.Items(10);
        l.addAll(List.of(first, secret));
        Nbt.writePlain(f, new LinkedHashMap<>(Map.of("servers", l)));
        assertEquals(List.of(new Servers.Server("Дом", "home.example.com"), new Servers.Server("hidden.example.com", "hidden.example.com")), Servers.list(host));
        Servers.add(host, "Друг", "friend.example.com");
        Servers.add(host, "Друг", "Friend.example.com");
        Servers.add(host, "Скрытый", "hidden.example.com");
        List<?> now = (List<?>) Nbt.plain(f).get("servers");
        assertEquals(4, now.size());
        assertEquals(first, now.get(0));
        assertEquals(secret, now.get(1));
        Files.writeString(f, "мусор");
        assertEquals(List.of(), Servers.list(host));
    }

    @Test void copyIsAnotherInstance() throws IOException {
        String id = invite("").id;
        assertEquals(id, invite("x.example.com").id);
        Instance copy = host.copy("Вторая", new Job());
        assertNull(copy.invite);
        assertNotEquals(id, Invite.of(copy, new Job()).id);
    }
}
