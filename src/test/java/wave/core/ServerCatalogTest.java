package wave.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Каталог серверов на Modrinth. */
class ServerCatalogTest {
    private static FakeServer web;

    @BeforeAll static void start() throws IOException {
        web = new FakeServer();
        System.setProperty("wave.modrinth", web.url + "/v2");
    }

    @AfterAll static void stop() {
        web.close();
    }

    private static String hit(String id, String name, String address, String categories, String content, int online) {
        return "{\"project_id\":\"" + id + "\",\"name\":\"" + name + "\",\"summary\":\"О сервере\",\"icon_url\":null,\"categories\":[" + categories + "],\"minecraft_java_server\":{\"address\":\"" + address + "\",\"content\":" + content
                + ",\"ping\":{\"data\":{\"players_online\":" + online + ",\"players_max\":100}}}}";
    }

    @Test void onlyServersThatCanBeEntered() throws IOException {
        web.reply("/v3/search", "200|{\"total_hits\":50,\"hits\":["
                + hit("aaaaaaaa", "★ Обычный", "play.example.com", "\"offline-mode\",\"pvp\"", "{\"kind\":\"vanilla\",\"supported_game_versions\":[\"1.20.1\",\"1.21.1\"],\"recommended_game_version\":\"1.21.1\"}", 12) + ","
                + hit("bbbbbbbb", "С модами", "mods.example.com:25570", "", "{\"kind\":\"modpack\",\"version_id\":\"PPPPPPPP\"}", 3) + ","
                + hit("cccccccc", "Без адреса", "", "", "{\"kind\":\"vanilla\",\"supported_game_versions\":[\"1.21.1\"]}", 3) + ","
                + hit("dddddddd", "Непонятно с чем", "d.example.com", "", "{\"kind\":\"modpack\"}", 3) + ","
                + "{\"project_id\":\"eeeeeeee\",\"name\":\"Молчит\",\"minecraft_java_server\":{\"address\":\"e.example.com\",\"content\":{\"kind\":\"vanilla\",\"supported_game_versions\":[\"1.8.9\"],\"recommended_game_version\":\"9.9\"}}}]}");
        Modrinth.ServerPage p = Modrinth.servers("зима", true, "ru", false, Modrinth.Order.PLAYERS, 20);
        assertEquals(50, p.total());
        assertEquals(List.of("Обычный", "С модами", "Молчит"), p.items().stream().map(Modrinth.Server::name).toList());
        Modrinth.Server a = p.items().get(0), b = p.items().get(1), c = p.items().get(2);
        assertTrue(a.offline() && !b.offline());
        assertEquals("1.21.1 12 100", a.best() + " " + a.online() + " " + a.max());
        assertNull(a.pack());
        assertEquals("PPPPPPPP", b.pack());
        assertEquals("1.8.9 0", c.best() + " " + c.online(), "совет про версию, которой нет в списке, не годится");
    }

    @Test void serverWithItsOwnMods() throws IOException {
        ByteArrayOutputStream pack = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(pack)) {
            z.putNextEntry(new ZipEntry("modrinth.index.json"));
            z.write("{\"formatVersion\":1,\"game\":\"minecraft\",\"versionId\":\"1\",\"name\":\"Чужое имя\",\"files\":[],\"dependencies\":{\"minecraft\":\"1.21.1\",\"fabric-loader\":\"0.16.9\"}}".getBytes(StandardCharsets.UTF_8));
            z.putNextEntry(new ZipEntry("overrides/config/a.txt"));
            z.write(65);
        }
        byte[] b = pack.toByteArray();
        var md = FileUtil.sha1();
        md.update(b);
        web.file("/files/a.mrpack", b);
        web.reply("/v2/version/PPPPPPPP", "200|{\"id\":\"PPPPPPPP\",\"project_id\":\"bbbbbbbb\",\"version_number\":\"1\",\"files\":[{\"primary\":true,\"filename\":\"a.mrpack\",\"url\":\"" + web.url + "/files/a.mrpack\",\"size\":" + b.length + ",\"hashes\":{\"sha1\":\"" + FileUtil.hex(md) + "\"}}]}");
        Modrinth.Server s = new Modrinth.Server("bbbbbbbb", "С модами", "", null, "mods.example.com", false, "PPPPPPPP", List.of(), null, 3, 10);
        Instance in = Modrinth.installServer(s, new Job());
        assertEquals("С модами 1.21.1 fabric", in.name + " " + in.mc + " " + in.loader);
        assertTrue(java.nio.file.Files.exists(in.game().resolve("config/a.txt")));
        web.reply("/v2/version/PPPPPPPP", "404|{}");
        assertThrows(IOException.class, () -> Modrinth.installServer(s, new Job()));
    }
}
