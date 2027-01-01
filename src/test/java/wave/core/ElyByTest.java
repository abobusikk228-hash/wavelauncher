package wave.core;

import org.junit.jupiter.api.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Вход через Ely.by; тексты отказов взяты из документации и ответов настоящего сервера. */
class ElyByTest {
    private static final String WRONG = "401|{\"error\":\"ForbiddenOperationException\",\"errorMessage\":\"Invalid credentials. Invalid username or password.\"}";
    private static FakeServer server;

    @BeforeAll
    static void start() throws IOException {
        server = new FakeServer();
        System.setProperty("wave.ely.auth", server.url);
        System.setProperty("wave.ely.api", server.url + "/api");
        System.setProperty("wave.ely.skins", server.url);
        Dirs.create();
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    private static String token(long exp) {
        return "h." + Base64.getUrlEncoder().withoutPadding().encodeToString(("{\"exp\":" + exp + "}").getBytes(StandardCharsets.UTF_8)) + ".s";
    }

    private static String session(String token, String name) {
        return "200|{\"accessToken\":\"" + token + "\",\"selectedProfile\":{\"id\":\"ffc8fdc95824509e8a57c99b940fb996\",\"name\":\"" + name + "\"}}";
    }

    @BeforeEach
    void good() throws IOException {
        Files.deleteIfExists(Dirs.CACHE.resolve("ely.json"));
        server.seen.clear();
        server.reply("/auth/authenticate", session(token(4_000_000_000L), "Wave"));
        server.reply("/textures/Wave", "200|{\"SKIN\":{\"url\":\"http://ely.by/storage/skins/1.png\"}}");
        server.reply("/api", "200|{\"meta\":{\"serverName\":\"Ely.by\"}}");
    }

    @Test
    void login() throws IOException {
        Account a = ElyBy.login("wave@example.org", "p:\"Тайна", null);
        assertEquals("Wave", a.name);
        assertEquals("ffc8fdc95824509e8a57c99b940fb996", a.uuid);
        assertEquals("https://ely.by/storage/skins/1.png", a.skinUrl);
        assertEquals(4_000_000_000_000L, a.expires);
        assertTrue(a.ely() && !a.microsoft());
        assertTrue(server.seen.get(0).contains(a.clientToken) && server.seen.get(0).contains("p:\\\"Тайна"), server.seen.toString());
        Account.put(a);
        assertFalse(Files.readString(Dirs.ROOT.resolve("accounts.json")).contains("Тайна"), "пароль не должен попасть на диск");
        Account.remove(a);
    }

    @Test
    void secondFactorIsAskedAndSent() throws IOException {
        server.reply("/auth/authenticate", "401|{\"error\":\"ForbiddenOperationException\",\"errorMessage\":\"Account protected with two factor auth.\"}", WRONG, session(token(4_000_000_000L), "Wave"));
        assertThrows(ElyBy.NeedsCode.class, () -> ElyBy.login("Wave", "pass", null));
        assertTrue(assertThrows(IOException.class, () -> ElyBy.login("Wave", "pass", "000000")).getMessage().contains("Код не подошёл"));
        assertEquals("Wave", ElyBy.login("Wave", "pass", "123456").name);
        assertTrue(server.seen.stream().anyMatch(s -> s.contains("\"pass:123456\"")), server.seen.toString());
    }

    @Test
    void refusalsAreExplained() {
        server.reply("/auth/authenticate", WRONG);
        assertEquals("Ely.by не узнал ник или пароль.", assertThrows(IOException.class, () -> ElyBy.login("Wave", "x", null)).getMessage());
        server.reply("/auth/authenticate", "401|{\"errorMessage\":\"This account has been suspended.\"}");
        assertTrue(assertThrows(IOException.class, () -> ElyBy.login("Wave", "x", null)).getMessage().contains("заблокирована"));
        server.reply("/auth/authenticate", "200|{}");
        assertThrows(IOException.class, () -> ElyBy.login("Wave", "x", null));
    }

    @Test
    void playerWithoutSkin() throws IOException {
        server.reply("/textures/Wave", "204|");
        assertNull(ElyBy.login("Wave", "x", null).skinUrl);
    }

    @Test
    void expiredKeyIsRefreshed() throws IOException {
        Account a = ElyBy.login("Wave", "x", null);
        Account.put(a);
        int before = server.seen.size();
        a.refresh(new Job());
        assertEquals(before, server.seen.size(), "свежий ключ обновлять незачем");
        a.expires = 0;
        server.reply("/auth/refresh", session(token(4_100_000_000L), "Renamed"));
        a.refresh(new Job());
        assertEquals("Renamed", a.name);
        assertEquals(4_100_000_000_000L, a.expires);
        String kept = a.accessToken;
        a.expires = 0;
        server.reply("/auth/refresh", "503|");
        a.refresh(new Job());
        assertEquals(kept, a.accessToken, "сбой на Ely.by не мешает играть одному");
        server.reply("/auth/refresh", "401|{\"errorMessage\":\"Invalid token.\"}");
        assertTrue(assertThrows(IOException.class, () -> a.refresh(new Job())).getMessage().contains("Войди в профиль заново"));
        Account.remove(a);
    }

    @Test
    void gameIsPointedAtElyBy() throws IOException {
        List<String> args = ElyBy.agent();
        String agent = args.get(0);
        assertTrue(agent.startsWith("-javaagent:") && agent.endsWith("=" + server.url + "/api"), agent);
        assertTrue(Files.size(Path.of(agent.substring(11, agent.length() - server.url.length() - 5))) > 300_000);
        String sent = args.get(args.size() - 1);
        assertTrue(new String(Base64.getDecoder().decode(sent.substring(sent.indexOf('=') + 1)), StandardCharsets.UTF_8).contains("Ely.by"));
        server.reply("/api", "503|");
        assertEquals(args, ElyBy.agent(), "без сети хватает сохранённого описания");
        Files.delete(Dirs.CACHE.resolve("ely.json"));
        assertEquals(List.of(), ElyBy.agent());
    }

    @Test
    void unreadableKeyIsTreatedAsExpired() {
        for (String t : new String[]{"", "abc", "a.b.c", "a.e30.c"}) assertEquals(0, ElyBy.expiry(t));
    }
}
