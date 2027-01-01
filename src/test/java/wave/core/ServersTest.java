package wave.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Список серверов и вопрос «кто сейчас играет». */
class ServersTest {
    private interface Talk {
        void with(Socket s) throws IOException;
    }

    private final List<ServerSocket> doors = new ArrayList<>();

    @AfterEach void stop() throws IOException {
        for (ServerSocket s : doors) s.close();
    }

    /** Поддельный сервер; отдаёт его адрес. */
    private String server(Talk talk) throws IOException {
        ServerSocket d = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
        doors.add(d);
        Thread t = new Thread(() -> {
            while (!d.isClosed()) try (Socket s = d.accept()) {
                talk.with(s);
            } catch (IOException e) {
                // гость ушёл
            }
        });
        t.setDaemon(true);
        t.start();
        return "127.0.0.1:" + d.getLocalPort();
    }

    private String modern(String json, AtomicReference<Packet.Hello> asked) throws IOException {
        return server(s -> {
            asked.set(Packet.Hello.of(Packet.read(s.getInputStream(), 1024)));
            Packet.read(s.getInputStream(), 16);
            Packet.write(s.getOutputStream(), Packet.words(json));
            Packet.write(s.getOutputStream(), Packet.read(s.getInputStream(), 64));
        });
    }

    @Test void whoIsPlaying() throws IOException {
        AtomicReference<Packet.Hello> asked = new AtomicReference<>();
        String png = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3});
        String at = modern("{\"version\":{\"name\":\"§aPaper 1.21.1\",\"protocol\":767},\"players\":{\"online\":7,\"max\":40,\"sample\":[{\"name\":\"Kotleta\"},{\"name\":\"§cНаш сайт\"},{\"name\":\"buy vip now!\"}]},"
                + "\"description\":{\"text\":\"§lДобро \",\"extra\":[\"по\",{\"text\":\"жаловать\\n\",\"color\":\"red\",\"extra\":[{\"text\":\"★ зима\"}]}]},\"favicon\":\"data:image/png;base64," + png + "\"}", asked);
        Ping.Status s = Ping.of(at);
        assertEquals("7 40 Paper 1.21.1 767", s.online() + " " + s.max() + " " + s.version() + " " + s.protocol());
        assertEquals("Добро пожаловать зима", s.text());
        assertEquals(List.of("Kotleta"), s.names(), "реклама вместо ников не нужна");
        assertArrayEquals(new byte[]{1, 2, 3}, s.icon());
        assertTrue(s.ms() >= 1);
        assertEquals(1, asked.get().next());
        assertEquals("127.0.0.1", asked.get().host());
    }

    @Test void oddAnswers() throws IOException {
        AtomicReference<Packet.Hello> asked = new AtomicReference<>();
        Ping.Status s = Ping.of(modern("{\"description\":\"Просто текст\",\"players\":{\"online\":-5,\"max\":-1},\"favicon\":\"data:image/png;base64,%%%\"}", asked));
        assertEquals("0 0 Просто текст", s.online() + " " + s.max() + " " + s.text());
        assertEquals(List.of(), s.names());
        assertThrows(IOException.class, () -> Ping.of(modern("[]", asked)));
        assertThrows(IOException.class, () -> Ping.of(modern("не json", asked)));
        assertThrows(IOException.class, () -> Ping.of(server(x -> x.getOutputStream().write(new byte[]{-1, -1, -1, -1, 127}))), "пакет на два гигабайта не читаем");
        String gone = server(x -> { });
        doors.get(doors.size() - 1).close();
        assertThrows(ConnectException.class, () -> Ping.of(gone));
        assertThrows(UnknownHostException.class, () -> Ping.of("--server"));
        assertThrows(UnknownHostException.class, () -> Ping.of("play.example.com:99999"));
    }

    @Test void serversBefore17() throws IOException {
        String at = server(s -> {
            if (s.getInputStream().read() != 0xfe) return; // нового вопроса старый сервер не понимает
            byte[] b = "§1\0" .concat("78\0001.6.4\0§aСтарый сервер\0003\00020").getBytes(StandardCharsets.UTF_16BE);
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeByte(0xff);
            out.writeShort(b.length / 2);
            out.write(b);
        });
        Ping.Status s = Ping.of(at);
        assertEquals("3 20 1.6.4 Старый сервер", s.online() + " " + s.max() + " " + s.version() + " " + s.text());
        Ping.Status older = Ping.old("Мой сервер§1§8", 5);
        assertEquals("1 8 Мой сервер", older.online() + " " + older.max() + " " + older.text());
    }

    @Test void whereToConnect() throws IOException {
        assertEquals(new Ping.Place("127.0.0.1", 25565), Ping.place("127.0.0.1"));
        assertEquals(new Ping.Place("play.example.com", 25570), Ping.place("play.example.com:25570"));
        assertEquals(new Ping.Place("2001:db8::1", 25570), Ping.place("[2001:db8::1]:25570"));
        assertEquals(new Ping.Place("2001:db8::1", 25565), Ping.place("2001:db8::1"));
        assertEquals(new Ping.Place("xn--d1abbgf6aiiy.xn--p1ai", 25570), Ping.place("президент.рф:25570"));
    }

    @Test void worldOfAFriend() {
        // За закрытый мир отвечает лаунчер хозяина, на каком бы языке он ни был
        assertEquals(Tunnel.World.CLOSED, Tunnel.look(new Ping.Status(0, 0, "Die Welt ist noch nicht offen", App.NAME, 767, null, List.of(), 5)));
        assertEquals(Tunnel.World.GONE, Tunnel.look(new Ping.Status(0, 0, "Unknown server. Check address and try again.", "e4mc", -1, null, List.of(), 5)));
        assertEquals(Tunnel.World.OPEN, Tunnel.look(new Ping.Status(1, 8, "Steve - Мир", "1.21.1", 767, null, List.of(), 5)));
        assertTrue(Tunnel.able("1.7.10") && Tunnel.able("1.21.1") && Tunnel.able("26.4.1"));
        assertFalse(Tunnel.able("1.7.2") || Tunnel.able("1.6.4") || Tunnel.able("b1.7.3"));
    }

    @Test void oneListForAllInstances() throws IOException {
        Instance a = Instance.create("А", "1.21.1", Loader.VANILLA, null, "grass"), b = Instance.create("Б", "1.20.1", Loader.VANILLA, null, "grass");
        a.lastPlayed = 1000;
        b.lastPlayed = Long.MAX_VALUE / 2;
        Servers.add(a, "Общий", "play.example.com");
        Servers.add(b, "Он же", "Play.Example.com:25565");
        Servers.add(a, "§aТолько А ★", "a.example.com:25570");
        b.server = "b.example.com";
        List<Servers.Mine> all = Servers.mine(List.of(a, b));
        assertEquals(List.of("Он же", "b.example.com", "Только А"), all.stream().map(m -> Servers.title(m.server())).toList());
        assertEquals(List.of(b, a), all.get(0).where(), "первой идёт сборка, в которую играли последней");
        Servers.remove(a, "PLAY.example.com");
        assertEquals(List.of("a.example.com:25570"), Servers.list(a).stream().map(Servers.Server::address).toList());
        assertEquals(1, Servers.list(b).size(), "в другой сборке сервер остаётся");
    }
}
