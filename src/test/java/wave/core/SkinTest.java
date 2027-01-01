package wave.core;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.*;
import wave.core.Skin.*;
import wave.core.Wardrobe.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Раскладка скина, гардероб, рисование, хранение и местная служба скинов. */
class SkinTest {
    private static final int N = Skin.SIZE * Skin.SIZE;

    private static byte[] png(int w, int h, java.util.function.IntBinaryOperator color) throws IOException {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) i.setRGB(x, y, color.applyAsInt(x, y));
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(i, "png", b);
        return b.toByteArray();
    }

    // ---------- Раскладка ----------

    @Test
    void partsDoNotOverlapAndMirrorBack() {
        for (boolean slim : new boolean[]{false, true}) {
            Set<Integer> seen = new HashSet<>();
            for (Box b : Skin.boxes(slim)) for (Side s : Side.values()) for (int y = 0; y < b.height(s); y++) for (int x = 0; x < b.width(s); x++) {
                int i = b.at(s, x, y);
                assertTrue(i >= 0 && i < N && seen.add(i), b + " " + s);
                assertEquals(i, Skin.spot(i, slim).index());
                int m = Skin.mirror(i, slim);
                assertEquals(i, Skin.mirror(m, slim));
                assertEquals(b.over(), Skin.spot(m, slim).box().over());
                assertEquals(b.part().mirror(), Skin.spot(m, slim).box().part());
            }
            assertEquals(slim ? 3264 - 4 * (12 * 2 + 4 * 2) : 3264, seen.size());
        }
        // Правый глаз отражается в левый, правая рука в левую
        assertEquals(12 * 64 + 13, Skin.mirror(12 * 64 + 10, false));
        assertEquals(Part.ARM_L, Skin.spot(Skin.mirror(20 * 64 + 44, false), false).box().part());
    }

    @Test
    void readsNewOldAndSlimPictures() throws IOException {
        assertFalse(Skin.read(png(64, 64, (x, y) -> 0xFF112233)).slim());
        assertTrue(Skin.read(png(64, 64, (x, y) -> y >= 20 && y < 32 && x >= 54 && x < 56 ? 0 : 0xFF112233)).slim());
        // Старый формат: левая нога это отражённая правая, а сплошь залитая шапка не считается
        Picture old = Skin.read(png(64, 32, (x, y) -> 0xFF000000 | x << 8 | y));
        assertFalse(old.slim());
        int right = Skin.box(Part.LEG_R, false, false).at(Side.FRONT, 0, 5), left = Skin.box(Part.LEG_L, false, false).at(Side.FRONT, 3, 5);
        assertEquals(old.pixels()[right], old.pixels()[left]);
        assertEquals(0, old.pixels()[Skin.box(Part.HEAD, true, false).at(Side.FRONT, 3, 3)]);
        assertTrue(assertThrows(IOException.class, () -> Skin.read(png(128, 128, (x, y) -> -1))).getMessage().contains("128×128"));
        assertThrows(IOException.class, () -> Skin.read("не картинка".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void picturesSurviveSaving() throws IOException {
        int[] p = Skin.clean(Wardrobe.draw(null, Wardrobe.random(new Random(5)), false), false);
        assertArrayEquals(p, Skin.read(Skin.png(p)).pixels());
    }

    // ---------- Гардероб ----------

    @Test
    void everyThingDrawsInsideTheBody() {
        for (Style s : Style.values()) for (boolean slim : new boolean[]{false, true}) {
            Map<Slot, Pick> m = Wardrobe.basic();
            int[] without = Wardrobe.draw(null, m, slim);
            m.put(s.slot, new Pick(s));
            int[] p = Wardrobe.draw(null, m, slim);
            for (int i = 0; i < N; i++) {
                Spot at = Skin.spot(i, slim);
                if (at == null) assertEquals(0, p[i], s + " рисует мимо тела в точке " + i % 64 + "," + i / 64);
                else if (!at.box().over()) assertEquals(255, p[i] >>> 24, s + " оставляет дыру в теле");
            }
            if (Wardrobe.basic().get(s.slot) == null) assertFalse(Arrays.equals(without, p), s + " ничего не меняет");
            assertEquals(s.slot, new Pick(s).style.slot);
        }
        assertTrue(Style.values().length > 80);
    }

    @Test
    void randomLooksAreComplete() {
        for (int seed = 0; seed < 300; seed++) {
            Map<Slot, Pick> m = Wardrobe.random(new Random(seed));
            for (Slot s : Slot.values()) if (s.needed()) assertNotNull(m.get(s), seed + " " + s);
            m.forEach((s, p) -> assertEquals(s, p.style.slot));
        }
    }

    @Test
    void ownColorsStayWhenTheThingChanges() {
        Pick own = new Pick(Style.TSHIRT, 0x123456, 0x654321).with(Style.HOODIE);
        assertEquals(new Pick(Style.HOODIE, 0x123456, 0x654321), own);
        assertEquals(new Pick(Style.HOODIE), new Pick(Style.TSHIRT).with(Style.HOODIE));
    }

    // ---------- Рисование и хранение ----------

    @Test
    void drawingStaysOverNewClothesAndErases() {
        Costume c = new Costume("Проба", Wardrobe.basic());
        int chest = Skin.box(Part.BODY, false, false).at(Side.FRONT, 3, 5), jacket = Skin.box(Part.BODY, true, false).at(Side.FRONT, 3, 5);
        Costume.State clean = c.state();
        c.paint(chest, 0xFFFF0000);
        c.paint(jacket, 0xFF00FF00);
        c.picks.put(Slot.TOP, new Pick(Style.HOODIE));
        assertEquals(0xFFFF0000, c.pixels()[chest]);
        assertEquals(0xFF00FF00, c.pixels()[jacket]);
        int[] plain = c.plain();
        c.erase(chest, plain);
        c.erase(jacket, plain);
        assertEquals(plain[chest], c.pixels()[chest], "на теле ластик возвращает вещь");
        assertEquals(0, c.pixels()[jacket], "поверх тела ластик делает дыру");
        c.restore(clean);
        assertFalse(c.painted());
        assertEquals(clean, c.state());
    }

    @Test
    void armsChangeWidthWithTheirDrawing() {
        Costume c = new Costume("Руки", Wardrobe.basic());
        Box wide = Skin.box(Part.ARM_L, false, false), thin = Skin.box(Part.ARM_L, false, true);
        for (int y = 0; y < 12; y++) for (int x = 0; x < 4; x++) c.paint(wide.at(Side.FRONT, x, y), 0xFF000000 | y);
        c.arms(true);
        for (int y = 0; y < 12; y++) for (int x = 0; x < 3; x++) assertEquals(0xFF000000 | y, c.pixels()[thin.at(Side.FRONT, x, y)]);
        c.arms(false);
        for (int y = 0; y < 12; y++) for (int x = 0; x < 4; x++) assertEquals(0xFF000000 | y, c.pixels()[wide.at(Side.FRONT, x, y)]);
    }

    @Test
    void savedSkinComesBack() throws IOException {
        Costume c = new Costume("Рыцарь \"1\"", Wardrobe.random(new Random(3)));
        c.arms(true);
        int at = Skin.box(Part.HEAD, true, true).at(Side.FRONT, 1, 1);
        c.paint(at, 0xFFABCDEF);
        c.save();
        Costume d = Costume.load(c.id);
        assertEquals(c.name, d.name);
        assertEquals(c.state(), d.state());
        assertArrayEquals(c.pixels(), d.pixels());
        assertArrayEquals(c.pixels(), Skin.read(Files.readAllBytes(c.png())).pixels());

        Costume opened = Costume.of("Чужой", png(64, 64, (x, y) -> 0xFF000000 | x * 4 << 16 | y * 4));
        opened.picks.put(Slot.HAT, new Pick(Style.CAP));
        opened.save();
        Costume copy = opened.copy("Чужой 2");
        assertNotEquals(opened.id, copy.id);
        assertTrue(Costume.load(copy.id).opened());
        assertArrayEquals(opened.pixels(), Costume.load(copy.id).pixels());
        copy.arms(true);
        copy.arms(false);
        assertArrayEquals(opened.pixels(), copy.pixels(), "открытая картинка не портится от смены рук");
        assertEquals(3, Costume.all().size());

        // Неизвестная вещь из новой версии и повреждённый файл не мешают остальным
        Path json = c.png().resolveSibling(c.id + ".json");
        Files.writeString(json, Files.readString(json).replaceFirst("\"style\": \"[A-Z_]+\"", "\"style\": \"JETPACK\""));
        assertDoesNotThrow(() -> Costume.load(c.id).pixels());
        Files.writeString(json, "{");
        assertThrows(IOException.class, () -> Costume.load(c.id));
        assertEquals(2, Costume.all().size());

        for (Costume x : Costume.all()) x.delete();
        assertTrue(Costume.all().isEmpty());
    }

    @Test
    void oldVersionsGetTheOldFormat() throws IOException {
        assertTrue(Skin.old("1.7.10", "2014-05-14T17:29:23+00:00") && Skin.old("b1.7.3", "2011-07-07T22:00:00+00:00") && Skin.old("1.3.1", "2012"));
        assertFalse(Skin.old("1.8", "2014-09-02") || Skin.old("1.21.1", "2024") || Skin.old("26.4.1", "2026") || Skin.old("24w14a", "2024-04-03"));
        Map<Slot, Pick> m = Wardrobe.basic();
        m.put(Slot.TOP, new Pick(Style.JACKET));
        int[] p = Skin.clean(Wardrobe.draw(null, m, true), true);
        BufferedImage i = javax.imageio.ImageIO.read(new ByteArrayInputStream(Skin.old(p, true)));
        assertEquals(64, i.getWidth());
        assertEquals(32, i.getHeight());
        // Куртка с верхнего слоя перешла на тело, а рука закрашена на все четыре столбца
        Box over = Skin.box(Part.BODY, true, true), body = Skin.box(Part.BODY, false, false), arm = Skin.box(Part.ARM_R, false, false);
        int seen = 0;
        for (int y = 0; y < 12; y++) for (int x = 0; x < 8; x++) {
            int c = p[over.at(Side.BACK, x, y)];
            if (c >>> 24 == 0) continue;
            seen++;
            int at = body.at(Side.BACK, x, y);
            assertEquals(c, i.getRGB(at % 64, at / 64));
        }
        assertTrue(seen > 20);
        for (Side s : Side.values()) for (int y = 0; y < arm.height(s); y++) for (int x = 0; x < arm.width(s); x++) {
            int at = arm.at(s, x, y);
            assertEquals(255, i.getRGB(at % 64, at / 64) >>> 24);
        }
    }

    // ---------- Скин в игре ----------

    private static HttpResponse<byte[]> get(String url) throws Exception {
        return HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build().send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test
    void gameGetsTheSkinOfAnOfflinePlayer() throws Exception {
        // Чужие скины проверяет PlayerSkinsTest
        Settings.get().playerSkins = false;
        Account who = Account.offline("Painter");
        List<String> plain = GameLauncher.agent(who, "1.21.1", "2024-08-08");
        assertEquals(1, plain.size());
        assertTrue(plain.get(0).endsWith("=-," + who.uuid + ",guest"), "без скина остаётся только вход в мир друга: " + plain.get(0));
        assertEquals(List.of(), GameLauncher.agent(who, "1.7.2", "2013-10-25"), "а в версии, где в мир друга не зайти, игра запускается как раньше");
        Costume c = new Costume("В игру", Wardrobe.basic());
        c.arms(true);
        c.save();
        Account.put(who);
        Account.wear(who, c.id);
        assertEquals(c.id, Account.byNick("Painter").skin);
        assertNull(Account.byNick("Other").skin);

        List<String> modern = GameLauncher.agent(who, "1.21.1", "2024-08-08");
        assertEquals(1, modern.size());
        assertTrue(modern.get(0).endsWith("," + who.uuid + ",guest"), modern.get(0));
        String service = modern.get(0).replaceFirst("^.*?\\.jar=", "").replaceFirst(",.*", "");
        assertTrue(service.startsWith("http://127.0.0.1:"), "служба не должна быть видна другим компьютерам");
        String[] look = new String(get(service + "/look/painter").body(), StandardCharsets.UTF_8).split("\n");
        assertEquals("slim", look[1]);
        assertArrayEquals(Files.readAllBytes(c.png()), get(look[0]).body());
        assertEquals(204, get(service + "/look/Other").statusCode());
        assertEquals(404, get(service + "/accounts.json").statusCode());

        // До 1.7.6 игра просит скин по нику, и отвечает ей authlib-injector
        List<String> args = GameLauncher.agent(who, "1.6.4", "2013-09-19");
        String api = args.get(0).substring(args.get(0).indexOf(".jar=") + 5);
        String meta = new String(Base64.getDecoder().decode(args.get(args.size() - 1).replaceFirst(".*?=", "")), StandardCharsets.UTF_8);
        String key = Json.str(Json.parse(meta).getAsJsonObject(), "signaturePublickey").replaceAll("-----.*?-----|\\s", "");
        JsonObject profile = Json.parse(new String(get(api + "/sessionserver/session/minecraft/profile/" + who.uuid + "?unsigned=false").body(), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("Painter", Json.str(profile, "name"));
        JsonObject textures = Json.arr(profile, "properties").get(0).getAsJsonObject();
        Signature s = Signature.getInstance("SHA1withRSA");
        s.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(key))));
        s.update(Json.str(textures, "value").getBytes(StandardCharsets.UTF_8));
        assertTrue(s.verify(Base64.getDecoder().decode(Json.str(textures, "signature"))), "игра принимает только подписанный скин");
        JsonObject skin = Json.parse(new String(Base64.getDecoder().decode(Json.str(textures, "value")), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("textures").getAsJsonObject("SKIN");
        assertNull(skin.get("metadata"), "до 1.8 узких рук не было");
        assertEquals(32, javax.imageio.ImageIO.read(new ByteArrayInputStream(get(Json.str(skin, "url")).body())).getHeight());
        assertEquals(204, get(api + "/sessionserver/session/minecraft/profile/00000000000000000000000000000000").statusCode());
        assertEquals(404, get(api + "/accounts.json").statusCode());
        // Вторая игра рядом получает свой адрес и не меняет скин в первой
        assertNotEquals(modern.get(0), GameLauncher.agent(who, "1.21.1", "2024-08-08").get(0));
        assertArrayEquals(Files.readAllBytes(c.png()), get(look[0]).body());

        // Бета спрашивает скин по нику у давно умершего адреса: отвечает служба, а чужие запросы идут дальше
        List<String> beta = GameLauncher.agent(who, "b1.7.3", "2011-07-07");
        Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", Integer.parseInt(beta.get(1).replaceFirst(".*=", ""))));
        for (String url : List.of("http://s3.amazonaws.com/MinecraftSkins/Painter.png", "http://www.minecraft.net/skin/Painter.png"))
            assertEquals(32, javax.imageio.ImageIO.read(URI.create(url).toURL().openConnection(proxy).getInputStream()).getHeight());
        assertEquals(404, ((HttpURLConnection) URI.create("http://s3.amazonaws.com/MinecraftSkins/Notch.png").toURL().openConnection(proxy)).getResponseCode());
        try (FakeServer other = new FakeServer()) {
            other.reply("/version", "200|1.2.3");
            HttpURLConnection x = (HttpURLConnection) URI.create(other.url + "/version").toURL().openConnection(proxy);
            x.setDoOutput(true);
            x.getOutputStream().write("привет".getBytes(StandardCharsets.UTF_8));
            assertEquals("1.2.3", new String(x.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            assertTrue(other.seen.get(0).startsWith("/version привет"), other.seen.toString());
            assertEquals(404, ((HttpURLConnection) URI.create(other.url + "/no").toURL().openConnection(proxy)).getResponseCode());
        }

        // Удалённый скин не мешает запуску
        c.delete();
        assertEquals(plain, GameLauncher.agent(who, "1.21.1", "2024-08-08"));
        Account.remove(who);
    }
}
