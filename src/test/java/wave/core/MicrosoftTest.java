package wave.core;

import org.junit.jupiter.api.*;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Весь путь входа на местном сервере, который отвечает как службы Microsoft, Xbox и Mojang. */
class MicrosoftTest {
    private static FakeServer server;

    @BeforeAll
    static void start() throws IOException {
        server = new FakeServer();
        for (String s : List.of("login", "xbl", "xsts", "mc")) System.setProperty("wave.ms." + s, server.url + "/" + s);
        Dirs.create();
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    private static void reply(String path, String... answers) {
        server.reply(path, answers);
    }

    @BeforeEach
    void good() {
        server.seen.clear();
        reply("/login/devicecode", "200|{\"user_code\":\"ABCD-EFGH\",\"device_code\":\"dev\",\"verification_uri\":\"https://microsoft.com/link\",\"interval\":1,\"expires_in\":900}");
        reply("/login/token", "400|{\"error\":\"authorization_pending\"}", "200|{\"access_token\":\"ms\",\"refresh_token\":\"r1\"}");
        reply("/xbl/user/authenticate", "200|{\"Token\":\"xbl\"}");
        reply("/xsts/xsts/authorize", "200|{\"Token\":\"xsts\",\"DisplayClaims\":{\"xui\":[{\"uhs\":\"hash\"}]}}");
        reply("/mc/authentication/login_with_xbox", "200|{\"access_token\":\"game\",\"expires_in\":86400}");
        reply("/mc/minecraft/profile", "200|{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\",\"skins\":[{\"state\":\"ACTIVE\",\"url\":\"http://textures.minecraft.net/texture/1\"}]}");
    }

    private static Account login() throws Exception {
        return Microsoft.finish(Microsoft.begin("client"), new Job());
    }

    @Test
    void fullLogin() throws Exception {
        Account a = login();
        assertEquals("Notch", a.name);
        assertEquals("069a79f444e94726a5befca90e38aaf5", a.uuid);
        assertEquals("game", a.accessToken);
        assertEquals("r1", a.refreshToken);
        assertEquals("https://textures.minecraft.net/texture/1", a.skinUrl);
        assertTrue(a.microsoft() && a.expires > System.currentTimeMillis());
        assertTrue(server.seen.stream().anyMatch(s -> s.contains("\"RpsTicket\": \"d=ms\"") || s.contains("\"RpsTicket\":\"d=ms\"")), server.seen.toString());
        assertTrue(server.seen.stream().anyMatch(s -> s.contains("XBL3.0 x=hash;xsts")), server.seen.toString());
        assertTrue(server.seen.stream().anyMatch(s -> s.startsWith("/mc/minecraft/profile") && s.endsWith("Bearer game")), server.seen.toString());
    }

    @Test
    void skinIsSentToTheAccount() throws Exception {
        Account a = login();
        byte[] png = Skin.png(Wardrobe.draw(null, Wardrobe.basic(), true));
        reply("/mc/minecraft/profile/skins", "200|{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"skins\":[{\"state\":\"INACTIVE\",\"url\":\"http://t/1\"},{\"state\":\"ACTIVE\",\"url\":\"http://t/2\"}]}");
        Microsoft.wear(a, png, true, new Job());
        assertEquals("https://t/2", a.skinUrl);
        assertTrue(server.seen.stream().anyMatch(s -> s.startsWith("/mc/minecraft/profile/skins") && s.endsWith("Bearer game")));
        String body = new String(server.sent.get("/mc/minecraft/profile/skins"), java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue(body.contains("name=\"variant\"\r\n\r\nslim\r\n") && body.contains("name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n"), body.substring(0, 200));
        assertTrue(body.contains(new String(png, java.nio.charset.StandardCharsets.ISO_8859_1)), "картинка должна дойти байт в байт");
        reply("/mc/minecraft/profile/skins", "429|{}");
        assertTrue(assertThrows(IOException.class, () -> Microsoft.wear(a, png, false, new Job())).getMessage().contains("слишком часто"));
        reply("/mc/minecraft/profile/skins", "401|{}");
        assertTrue(assertThrows(IOException.class, () -> Microsoft.wear(a, png, false, new Job())).getMessage().contains("Войди в профиль заново"));
        Account.remove(a);
    }

    private static String failure() {
        return assertThrows(IOException.class, MicrosoftTest::login).getMessage();
    }

    @Test
    void refusalsAreExplained() {
        reply("/xsts/xsts/authorize", "401|{\"XErr\":2148916233}");
        assertTrue(failure().contains("нет профиля Xbox"));
        reply("/login/token", "200|{\"access_token\":\"ms\",\"refresh_token\":\"r1\"}");
        reply("/xsts/xsts/authorize", "401|{\"XErr\":2148916238}");
        assertTrue(failure().contains("детская"));
        good();
        reply("/mc/authentication/login_with_xbox", "403|{}");
        assertTrue(failure().contains("aka.ms/mce-reviewappid"));
        good();
        reply("/mc/minecraft/profile", "404|{}");
        assertTrue(failure().contains("нет купленной"));
        good();
        reply("/login/token", "400|{\"error\":\"authorization_declined\"}");
        assertTrue(failure().contains("отклонён"));
        reply("/login/devicecode", "400|{\"error\":\"unauthorized_client\"}");
        assertTrue(failure().contains("ID приложения"));
    }

    @Test
    void expiredKeyIsRefreshed() throws Exception {
        Account a = login();
        Account.put(a);
        int before = server.seen.size();
        Microsoft.refresh(a, new Job());
        assertEquals(before, server.seen.size(), "свежий ключ обновлять незачем");
        a.expires = 0;
        reply("/login/token", "200|{\"access_token\":\"ms2\",\"refresh_token\":\"r2\"}");
        reply("/mc/authentication/login_with_xbox", "200|{\"access_token\":\"game2\",\"expires_in\":86400}");
        Microsoft.refresh(a, new Job());
        assertEquals("game2", a.accessToken);
        assertEquals("r2", a.refreshToken);
        a.expires = 0;
        reply("/login/token", "503|");
        Microsoft.refresh(a, new Job()); // сбой у Microsoft не мешает играть одному
        reply("/login/token", "400|{\"error\":\"invalid_grant\"}");
        assertTrue(assertThrows(IOException.class, () -> Microsoft.refresh(a, new Job())).getMessage().contains("Войди в профиль заново"));
        Account.remove(a);
    }
}
