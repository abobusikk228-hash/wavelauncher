package wave.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import wave.core.PlayerSkins.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Поиск скинов других игроков и то, как их получает игра. */
class PlayerSkinsTest {
    private static FakeServer web;

    @BeforeAll
    static void services() throws Exception {
        web = new FakeServer();
        System.setProperty("wave.ely.skins", web.url + "/ely");
        System.setProperty("wave.tlauncher.skins", web.url + "/tl");
        System.setProperty("wave.mojang.ids", web.url + "/ids");
        System.setProperty("wave.mojang.profiles", web.url + "/profiles");
        web.file("/img/red.png", png(64, 64, 0xFFFF0000));
        web.file("/img/green.png", png(128, 128, 0xFF00FF00));
        web.file("/img/blue.png", png(64, 32, 0xFF0000FF));
        web.file("/img/odd.png", png(100, 50, 0xFF0000FF));
    }

    @AfterAll
    static void stop() {
        web.close();
    }

    @BeforeEach
    void forget() {
        for (String n : List.of("Ann", "Both", "Bob", "Lic", "Nobody", "Me")) PlayerSkins.forget(n);
        web.seen.clear();
        for (String n : List.of("Ann", "Both", "Bob", "Lic", "Nobody", "Me")) {
            web.reply("/ely/textures/" + n, "204|");
            web.reply("/tl/" + n, "200|{}");
            web.reply("/ids/" + n, "404|{}");
        }
        skin("/ely/textures/Ann", "red", false);
        skin("/ely/textures/Both", "red", false);
        skin("/tl/Both", "green", false);
        skin("/tl/Bob", "green", true);
        web.reply("/ids/Lic", "200|{\"id\":\"77\",\"name\":\"Lic\"}");
        String textures = "{\"textures\":{\"SKIN\":{\"url\":\"" + web.url + "/img/blue.png\"}}}";
        web.reply("/profiles/77", "200|{\"id\":\"77\",\"properties\":[{\"name\":\"textures\",\"value\":\"" + Base64.getEncoder().encodeToString(textures.getBytes(StandardCharsets.UTF_8)) + "\"}]}");
    }

    private static void skin(String path, String image, boolean slim) {
        web.reply(path, "200|{\"SKIN\":{\"url\":\"" + web.url + "/img/" + image + ".png\"" + (slim ? ",\"metadata\":{\"model\":\"slim\"}" : "") + "}}");
    }

    private static byte[] png(int w, int h, int color) throws IOException {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) i.setRGB(x, y, color);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(i, "png", out);
        return out.toByteArray();
    }

    private static BufferedImage image(byte[] png) throws IOException {
        return javax.imageio.ImageIO.read(new ByteArrayInputStream(png));
    }

    private static HttpResponse<byte[]> get(String url) throws Exception {
        return HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build().send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test
    void skinIsFoundWhereverItLies() throws IOException {
        assertEquals(Source.ELY, PlayerSkins.find("Ann", Source.TLAUNCHER).from());
        assertEquals(Source.ELY, PlayerSkins.find("Both", Source.ELY).from());
        assertEquals(Source.TLAUNCHER, PlayerSkins.find("Both", Source.TLAUNCHER).from());
        Found bob = PlayerSkins.find("Bob", Source.ELY), lic = PlayerSkins.find("Lic", Source.ELY);
        assertTrue(bob.slim());
        assertEquals(64, image(bob.png()).getHeight(), "крупный скин игра не показала бы совсем");
        assertEquals(0xFF00FF00, image(bob.png()).getRGB(10, 10));
        assertEquals(Source.MOJANG, lic.from());
        assertEquals(32, image(lic.png()).getHeight());
        assertNull(PlayerSkins.find("Nobody", Source.ELY));
        assertNull(PlayerSkins.find("../x", Source.ELY));
        assertNull(PlayerSkins.find("Магазин", Source.ELY));
    }

    @Test
    void answersAreRememberedAndCanBeRefreshed() throws IOException {
        PlayerSkins.find("Ann", Source.ELY);
        int asked = web.seen.size();
        PlayerSkins.find("ann", Source.ELY);
        assertEquals(asked, web.seen.size(), "про одного игрока служба спрашивается один раз");
        web.reply("/ely/textures/Ann", "204|");
        assertNotNull(PlayerSkins.find("Ann", Source.ELY));
        assertNull(PlayerSkins.look(Source.ELY, "Ann"));
        assertNull(PlayerSkins.find("Ann", Source.ELY));
    }

    @Test
    void brokenServiceDoesNotStopTheSearch() throws IOException {
        web.reply("/ely/textures/Both", "500|ой");
        assertEquals(Source.TLAUNCHER, PlayerSkins.find("Both", Source.ELY).from());
        assertThrows(IOException.class, () -> PlayerSkins.look(Source.ELY, "Both"));
        web.seen.clear();
        assertEquals(Source.TLAUNCHER, PlayerSkins.find("Bob", Source.ELY).from());
        assertTrue(web.seen.stream().noneMatch(s -> s.startsWith("/ely")), "служба, которая не ответила, отдыхает: " + web.seen);
        assertNotNull(PlayerSkins.look(Source.ELY, "Ann"));
        assertNotNull(PlayerSkins.find("Ann", Source.ELY));

        web.reply("/tl/Bob", "200|{\"SKIN\":{\"url\":\"https://example.com/a.png\"}}");
        assertThrows(IOException.class, () -> PlayerSkins.look(Source.TLAUNCHER, "Bob"), "картинку с чужого адреса не берём");
        skin("/tl/Bob", "odd", false);
        assertNull(PlayerSkins.look(Source.TLAUNCHER, "Bob"));
        skin("/tl/Bob", "none", false);
        assertNull(PlayerSkins.look(Source.TLAUNCHER, "Bob"));
    }

    @Test
    void passingErrorIsTriedAgain() throws IOException {
        // Так бывает у настоящего Ely.by: ошибка на один запрос из многих
        web.reply("/ely/textures/Both", "500|ой", "200|{\"SKIN\":{\"url\":\"" + web.url + "/img/red.png\"}}");
        assertEquals(Source.ELY, PlayerSkins.find("Both", Source.ELY).from());
        web.seen.clear();
        web.reply("/tl/Bob", "404|{}");
        assertNull(PlayerSkins.look(Source.TLAUNCHER, "Bob"));
        assertEquals(1, web.seen.size(), "на ясный ответ «нет» повторять незачем");
    }

    @Test
    void gameShowsSkinsOfEveryone() throws Exception {
        Account me = Account.offline("Me"), ann = Account.offline("Ann"), nobody = Account.offline("Nobody");
        Costume c = new Costume("Мой", Wardrobe.basic());
        c.arms(true);
        c.save();
        me.skin = c.id;
        List<String> seen = play(me, me.uuid + ",Me", ann.uuid + ",Ann", nobody.uuid + ",Nobody", "online,Ann", ann.uuid + ",Ann,http://server/skin", ann.uuid + ",§cShop");
        assertEquals(12, seen.size(), seen.toString());
        for (int i : new int[]{0, 1}) {
            String[] mine = seen.get(i).split(" ");
            assertArrayEquals(java.nio.file.Files.readAllBytes(c.png()), get(mine[2]).body(), "свой скин виден и на сервере, который его не знает");
            assertEquals("{model=slim}", mine[3]);
            assertEquals(0xFFFF0000, image(get(seen.get(2 + i).split(" ")[2]).body()).getRGB(0, 0));
            assertEquals("-", seen.get(4 + i).split(" ")[2], "игрок без скина остаётся обычным");
            assertEquals("-", seen.get(6 + i).split(" ")[2], "номер от настоящей лицензии: сервер сказал бы о скине сам");
            assertEquals("http://server/skin", seen.get(8 + i).split(" ")[2], "скин от сервера важнее");
            assertEquals("-", seen.get(10 + i).split(" ")[2]);
        }
        assertTrue(seen.get(1).endsWith("SIGNED") && seen.get(3).endsWith("SIGNED"), "неподписанный чужой скин новая игра не покажет");

        Settings.get().playerSkins = false;
        try {
            web.seen.clear();
            seen = play(me, me.uuid + ",Me", ann.uuid + ",Ann");
            assertTrue(seen.get(0).contains("http") && seen.get(1).contains("http"));
            assertEquals("-", seen.get(2).split(" ")[2]);
            assertEquals("-", seen.get(3).split(" ")[2]);
            assertEquals(List.of(), web.seen, "выключено значит никуда не ходим");
            // Игре без лицензии остаётся только право зайти в мир друга
            List<String> only = GameLauncher.agent(ann, "1.21.1", "2024-08-08");
            assertEquals(1, only.size());
            assertTrue(only.get(0).endsWith("=-," + ann.uuid + ",guest"), only.get(0));
        } finally {
            Settings.get().playerSkins = true;
            c.delete();
        }
    }

    @Test
    void nicknameFromTLauncherKeepsItsSkin() throws Exception {
        Account both = Account.tlauncher("Both"), nobody = Account.tlauncher("Nobody");
        assertEquals(List.of("TLauncher", false, Account.offline("Both").uuid), List.of(both.kind(), both.online(), both.uuid));
        assertEquals(web.url + "/img/green.png", both.skinUrl);
        assertNull(nobody.skinUrl, "без скина тоже можно войти");
        Settings.get().playerSkins = false;
        try {
            List<String> seen = play(both, both.uuid + ",Both", Account.offline("Ann").uuid + ",Ann");
            assertEquals(0xFF00FF00, image(get(seen.get(0).split(" ")[2]).body()).getRGB(10, 10), "свой скин нужен, даже когда чужие выключены, и берётся из TLauncher, хотя на Ely.by есть другой");
            assertEquals("-", seen.get(2).split(" ")[2]);
        } finally {
            Settings.get().playerSkins = true;
        }
        // Тот же ник просто офлайн и из TLauncher это один игрок с одними мирами
        Account.put(Account.offline("Both"));
        Account.put(both);
        assertEquals(List.of("TLauncher"), Account.all().stream().map(Account::kind).toList());
        Account.remove(both);
        web.reply("/tl/Both", "500|ой");
        assertThrows(IOException.class, () -> Account.tlauncher("Both"));
    }

    /** Запускает «игру» с теми же параметрами, что и настоящую. */
    private static List<String> play(Account who, String... players) throws Exception {
        List<String> cmd = new ArrayList<>(List.of(ProcessHandle.current().info().command().orElse("java")));
        cmd.addAll(GameLauncher.agent(who, "1.21.1", "2024-08-08"));
        cmd.addAll(List.of("-Dfile.encoding=UTF-8", "-cp", System.getProperty("java.class.path"), "wave.core.Game"));
        cmd.addAll(List.of(players));
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        List<String> out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("old ") || l.startsWith("new ")).toList();
        assertEquals(0, p.waitFor());
        return out;
    }

    @Test
    void oldGamesAskByNickname() throws Exception {
        Account me = Account.offline("Me");
        List<String> beta = GameLauncher.agent(me, "b1.7.3", "2011-07-07");
        Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", Integer.parseInt(beta.get(1).replaceFirst(".*=", ""))));
        BufferedImage ann = javax.imageio.ImageIO.read(URI.create("http://s3.amazonaws.com/MinecraftSkins/Ann.png").toURL().openConnection(proxy).getInputStream());
        assertEquals(32, ann.getHeight(), "до 1.8 картинка вдвое ниже");
        assertEquals(0xFFFF0000, ann.getRGB(10, 10));
        assertEquals(404, ((HttpURLConnection) URI.create("http://s3.amazonaws.com/MinecraftSkins/Nobody.png").toURL().openConnection(proxy)).getResponseCode());

        List<String> args = GameLauncher.agent(me, "1.6.4", "2013-09-19");
        String api = args.get(0).substring(args.get(0).indexOf(".jar=") + 5);
        HttpResponse<String> ids = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build().send(HttpRequest.newBuilder(URI.create(api + "/api/profiles/minecraft"))
                .POST(HttpRequest.BodyPublishers.ofString("[\"Ann\",\"Nobody\"]")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals("[{\"id\":\"" + Account.offline("Ann").uuid + "\",\"name\":\"Ann\"}]", ids.body());
        assertEquals("Ann", Json.str(Json.parse(new String(get(api + "/sessionserver/session/minecraft/profile/" + Account.offline("Ann").uuid).body(), StandardCharsets.UTF_8)).getAsJsonObject(), "name"));
    }
}
