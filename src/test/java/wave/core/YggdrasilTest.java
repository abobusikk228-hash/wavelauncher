package wave.core;

import org.junit.jupiter.api.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Вход через LittleSkin и другие серверы с authlib-injector; ответы как у настоящего LittleSkin. */
class YggdrasilTest {
    private static final String ID = "ffc8fdc95824509e8a57c99b940fb996", ID2 = "0123456789abcdef0123456789abcdef";
    private static final String META = "200|{\"meta\":{\"serverName\":\"LittleSkin\",\"implementationName\":\"Yggdrasil API for Blessing Skin\",\"links\":{\"homepage\":\"https://littleskin.cn\",\"register\":\"https://littleskin.cn/auth/register\"},"
            + "\"feature.non_email_login\":true},\"skinDomains\":[\"littleskin.cn\"],\"signaturePublickey\":\"k\"}";
    private static FakeServer web;
    private static String api;

    @BeforeAll static void start() throws IOException {
        web = new FakeServer();
        api = web.url + "/api/yggdrasil";
        System.setProperty("wave.little.auth", api);
        Dirs.create();
    }

    @AfterAll static void stop() {
        web.close();
    }

    private static String person(String id, String name) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\"}";
    }

    private static String session(String token, String chosen, String... all) {
        return "200|{\"accessToken\":\"" + token + "\",\"clientToken\":\"c\"," + (chosen == null ? "" : "\"selectedProfile\":" + chosen + ",") + "\"availableProfiles\":[" + String.join(",", all) + "]}";
    }

    private static void skin(String id, String url, boolean slim) {
        String t = "{\"textures\":{\"SKIN\":{\"url\":\"" + url + "\"" + (slim ? ",\"metadata\":{\"model\":\"slim\"}" : "") + "}}}";
        web.reply("/api/yggdrasil/sessionserver/session/minecraft/profile/" + id, "200|{\"id\":\"" + id + "\",\"name\":\"x\",\"properties\":[{\"name\":\"textures\",\"value\":\""
                + Base64.getEncoder().encodeToString(t.getBytes(StandardCharsets.UTF_8)) + "\"}]}");
    }

    @BeforeEach void good() {
        web.seen.clear();
        web.reply("/api/yggdrasil", META);
        web.reply("/api/yggdrasil/authserver/authenticate", session("t1", person(ID, "Wave"), person(ID, "Wave")));
        web.reply("/api/yggdrasil/authserver/validate", "204|");
        skin(ID, web.url + "/skin.png", true);
    }

    @Test void addressOfTheSiteIsEnough() throws Exception {
        Yggdrasil.Server s = Yggdrasil.find(api);
        assertEquals(new Yggdrasil.Server(api, "LittleSkin", "https://littleskin.cn", "https://littleskin.cn/auth/register", true), s);
        assertEquals(api, Yggdrasil.find(api + "/").api());
        var site = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        site.createContext("/", x -> {
            x.getResponseHeaders().add("X-Authlib-Injector-API-Location", api);
            byte[] b = "<html>сайт</html>".getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        site.start();
        try {
            assertEquals(api, Yggdrasil.find("http://127.0.0.1:" + site.getAddress().getPort()).api());
        } finally {
            site.stop(0);
        }
        web.reply("/page", "200|<html>просто сайт</html>");
        web.reply("/list", "200|[1]");
        web.reply("/json", "200|{\"ok\":true}");
        for (String p : new String[]{"/page", "/list", "/json"}) assertTrue(assertThrows(IOException.class, () -> Yggdrasil.find(web.url + p)).getMessage().contains("нет сервера входа"), p);
    }

    @Test void passwordStaysOffTheDisk() throws IOException {
        Account a = Yggdrasil.login(Yggdrasil.find(api), "wave@example.org", "p:\"Тайна").account();
        assertEquals("Wave", a.name);
        assertEquals(ID, a.uuid);
        assertEquals("LittleSkin", a.kind());
        assertTrue(a.online() && a.yggdrasil() && !a.ely() && !a.microsoft());
        assertEquals(web.url + "/skin.png", a.skinUrl);
        assertTrue(web.seen.stream().anyMatch(s -> s.contains("p:\\\"Тайна") && s.contains(a.clientToken)), web.seen.toString());
        Account.put(a);
        assertFalse(Files.readString(Dirs.ROOT.resolve("accounts.json")).contains("Тайна"));
        Account.remove(a);
    }

    @Test void oneOfSeveralPersonsIsChosen() throws IOException {
        web.reply("/api/yggdrasil/authserver/authenticate", session("t1", null, person(ID, "Wave"), person(ID2, "Second"), person("../evil", "Bad"), person(ID2, "a b")));
        web.reply("/api/yggdrasil/authserver/refresh", session("t2", person(ID2, "Second")));
        Yggdrasil.Session s = Yggdrasil.login(Yggdrasil.find(api), "wave@example.org", "x");
        assertTrue(s.needsChoice());
        assertEquals(List.of("Wave", "Second"), s.profiles.stream().map(Yggdrasil.Profile::name).toList(), "чужие знаки в номере и нике попали бы в команду запуска");
        Account a = s.account(s.profiles.get(1));
        assertEquals("Second", a.name);
        assertEquals("t2", a.accessToken);
        assertNull(a.skinUrl, "профиля со скином нет, но войти можно");

        web.reply("/api/yggdrasil/authserver/authenticate", session("t1", null));
        assertTrue(assertThrows(IOException.class, () -> Yggdrasil.login(Yggdrasil.find(api), "w", "x")).getMessage().contains("нет персонажа"));
    }

    @Test void refusalsAreExplained() throws IOException {
        Yggdrasil.Server s = Yggdrasil.find(api);
        web.reply("/api/yggdrasil/authserver/authenticate", "403|{\"error\":\"ForbiddenOperationException\",\"errorMessage\":\"输入的邮箱与密码不匹配 Invalid credentials. Invalid username or password.\"}");
        assertEquals("LittleSkin не узнал логин или пароль.", assertThrows(IOException.class, () -> Yggdrasil.login(s, "w", "x")).getMessage());
        web.reply("/api/yggdrasil/authserver/authenticate", "403|{\"errorMessage\":\"You are banned.\"}");
        assertEquals("LittleSkin не пустил: You are banned.", assertThrows(IOException.class, () -> Yggdrasil.login(s, "w", "x")).getMessage());
        for (String odd : new String[]{"200|{}", "200|[]", "200|текст", "500|"}) {
            web.reply("/api/yggdrasil/authserver/authenticate", odd);
            assertThrows(IOException.class, () -> Yggdrasil.login(s, "w", "x"), odd);
        }
    }

    @Test void keyIsCheckedBeforeTheGame() throws IOException {
        Account a = Yggdrasil.login(Yggdrasil.find(api), "w", "x").account();
        Account.put(a);
        a.refresh(new Job());
        assertEquals("t1", a.accessToken);
        web.reply("/api/yggdrasil/authserver/validate", "403|{}");
        web.reply("/api/yggdrasil/authserver/refresh", session("t3", person(ID, "Renamed")));
        a.refresh(new Job());
        assertEquals("t3", a.accessToken);
        assertEquals("Renamed", a.name);
        web.reply("/api/yggdrasil/authserver/validate", "503|");
        a.refresh(new Job());
        web.reply("/api/yggdrasil/authserver/validate", "403|{}");
        web.reply("/api/yggdrasil/authserver/refresh", "403|{\"errorMessage\":\"Invalid token.\"}");
        assertTrue(assertThrows(IOException.class, () -> a.refresh(new Job())).getMessage().contains("Войди в профиль заново"));
        web.reply("/api/yggdrasil/authserver/refresh", session("t4", person(ID2, "Other")));
        assertThrows(IOException.class, () -> a.refresh(new Job()), "ключ другого персонажа");
        a.accessToken = null;
        assertTrue(assertThrows(IOException.class, () -> a.refresh(new Job())).getMessage().contains("Войди в профиль заново"));
        Account.remove(a);
    }

    @Test void gameIsPointedAtTheServer() throws IOException {
        Account a = Yggdrasil.login(Yggdrasil.find(api), "w", "x").account();
        web.file("/skin.png", Skin.png(new int[Skin.SIZE * Skin.SIZE]));
        List<String> args = GameLauncher.agent(a, "1.21.1", "2024-08-08");
        assertTrue(args.stream().anyMatch(s -> s.startsWith("-javaagent:") && s.endsWith("authlib-injector-1.2.8.jar=" + api)), args.toString());
        assertTrue(args.stream().anyMatch(s -> s.contains("wave-skins.jar=http://127.0.0.1:") && !s.endsWith(",guest")), "свой скин показывает лаунчер: " + args);
        // Без сети хватает сохранённого описания
        web.reply("/api/yggdrasil", "503|");
        assertTrue(Yggdrasil.agent(a).get(0).endsWith("=" + api));
        a.api = web.url + "/other";
        assertEquals(List.of(), Yggdrasil.agent(a), "описания нет и не было");
    }

    @Test void sameIdOnAnotherServerIsAnotherProfile() throws IOException {
        Account a = Yggdrasil.login(Yggdrasil.find(api), "w", "x").account(), b = Yggdrasil.login(Yggdrasil.find(api), "w", "x").account();
        b.api = "https://other.example";
        b.server = "Other";
        Account.put(a);
        Account.put(b);
        assertEquals(2, Account.all().size());
        Account.put(Yggdrasil.login(Yggdrasil.find(api), "w", "x").account());
        assertEquals(2, Account.all().size());
        for (Account x : List.copyOf(Account.all())) Account.remove(x);
    }
}
