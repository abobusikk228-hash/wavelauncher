package wave.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** Друг заходит в мир на этом компьютере через узел. */
class TunnelTest {
    private static FakeServer broker;
    private static FakeRelay relay;
    private final AtomicInteger port = new AtomicInteger();
    private Tunnel tunnel;

    @BeforeAll static void start() throws Exception {
        broker = new FakeServer();
        System.setProperty("wave.relay", broker.url + "/getBestRelay");
        relay = new FakeRelay(Dirs.CACHE.resolve("relay"), "relay.test", 0);
        broker.reply("/getBestRelay", "200|" + relay.best());
    }

    @AfterAll static void stop() throws Exception {
        relay.close();
        broker.close();
    }

    @AfterEach void leave() {
        if (tunnel != null) tunnel.close();
    }

    private static void until(BooleanSupplier ready) throws InterruptedException {
        for (int i = 0; i < 150 && !ready.getAsBoolean(); i++) Thread.sleep(100);
        assertTrue(ready.getAsBoolean());
    }

    /** Соединение игры друга: первый пакет уже отправлен. */
    private Socket knock(String address, int next) throws IOException {
        Socket s = new Socket("127.0.0.1", relay.tcp);
        s.setSoTimeout(10_000);
        Packet.write(s.getOutputStream(), new Packet.Hello(767, address, 25565, next).packet());
        return s;
    }

    private static byte[] login(String nick) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0);
        Packet.text(b, nick);
        b.write(new byte[16]);
        return b.toByteArray();
    }

    /** Мир: принимает первые два пакета, потом повторяет всё, что ему скажут. */
    private static ServerSocket world() throws IOException {
        ServerSocket w = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread t = new Thread(() -> {
            while (!w.isClosed()) try {
                Socket s = w.accept();
                Thread x = new Thread(() -> {
                    try (s) {
                        InputStream in = s.getInputStream();
                        assertEquals(767, Packet.Hello.of(Packet.read(in, 512)).protocol());
                        Packet.read(in, 512);
                        in.transferTo(s.getOutputStream());
                    } catch (IOException e) {
                        // гость ушёл
                    }
                });
                x.setDaemon(true);
                x.start();
            } catch (IOException e) {
                return;
            }
        });
        t.setDaemon(true);
        t.start();
        return w;
    }

    @Test void friendPlaysInTheWorld() throws Exception {
        try (ServerSocket world = world()) {
            port.set(world.getLocalPort());
            tunnel = new Tunnel(port::get, () -> { }, relay.trust);
            String at = tunnel.await(new Job(), 15);
            assertTrue(at.matches("word-\\d+\\.relay\\.test"), at);
            try (Socket friend = knock(at, 2)) {
                Packet.write(friend.getOutputStream(), login("Steve"));
                byte[] sent = new byte[3_000_000], got;
                new Random(1).nextBytes(sent);
                Thread t = new Thread(() -> {
                    try {
                        friend.getOutputStream().write(sent);
                    } catch (IOException e) {
                        // покажет сравнение
                    }
                });
                t.start();
                got = friend.getInputStream().readNBytes(sent.length);
                assertArrayEquals(sent, got);
                assertEquals(List.of("Steve"), tunnel.guests());
            }
            until(() -> tunnel.guests().isEmpty());
        }
    }

    @Test void manyFriendsOneAfterAnother() throws Exception {
        try (ServerSocket world = world()) {
            port.set(world.getLocalPort());
            tunnel = new Tunnel(port::get, () -> { }, relay.trust);
            String at = tunnel.await(new Job(), 15);
            // Больше, чем мест сразу: ушедшие должны их освобождать
            for (int i = 0; i < 100; i++) try (Socket friend = knock(at, 2)) {
                Packet.write(friend.getOutputStream(), login("Friend" + i));
                friend.getOutputStream().write(i);
                assertEquals(i, friend.getInputStream().read());
            }
        }
    }

    @Test void closedWorldAnswersPolitely() throws Exception {
        tunnel = new Tunnel(port::get, () -> { }, relay.trust);
        String at = tunnel.await(new Job(), 15);
        assertFalse(tunnel.knocked());
        try (Socket friend = knock(at, 2)) {
            Packet.write(friend.getOutputStream(), login("Steve"));
            String said = new String(Packet.read(friend.getInputStream(), 4096), StandardCharsets.UTF_8);
            assertTrue(said.contains("Мир друга ещё не открыт"), said);
            assertEquals(-1, friend.getInputStream().read());
        }
        assertTrue(tunnel.knocked());
        assertTrue(tunnel.guests().isEmpty());
    }

    @Test void junkDoesNotBreakTheRoad() throws Exception {
        tunnel = new Tunnel(port::get, () -> { }, relay.trust);
        String at = tunnel.await(new Job(), 15);
        try (Socket s = knock(at, 2)) {
            s.getOutputStream().write(new byte[]{(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 1});
            assertEquals(-1, s.getInputStream().read());
        }
        try (ServerSocket world = world(); Socket friend = knock(at, 2)) {
            port.set(world.getLocalPort());
            Packet.write(friend.getOutputStream(), login("<b>$Steve\n"));
            friend.getOutputStream().write(7);
            assertEquals(7, friend.getInputStream().read());
            assertEquals(List.of("bSteve"), tunnel.guests());
        }
    }

    @Test void newAddressAfterTheRelayRestarts() throws Exception {
        tunnel = new Tunnel(port::get, () -> { }, relay.trust);
        String at = tunnel.await(new Job(), 15);
        relay.broadcast("Restarting soon");
        until(() -> "Restarting soon".equals(tunnel.notice()));
        assertFalse(tunnel.moved());
        relay.restart();
        until(() -> tunnel.address() == null);
        until(() -> tunnel.address() != null);
        assertTrue(tunnel.moved());
        tunnel.sent();
        assertFalse(tunnel.moved());
    }

    @Test void saysWhyThereIsNoAddress() throws Exception {
        broker.reply("/getBestRelay", "503|{}", "503|{}", "503|{}", "200|" + relay.best());
        try {
            tunnel = new Tunnel(port::get, () -> { }, relay.trust);
            IOException e = assertThrows(IOException.class, () -> tunnel.await(new Job(), 15));
            assertTrue(e.getMessage().startsWith("Не получилось связаться со службой e4mc."), e.getMessage());
            // Сам пробует дальше
            until(() -> tunnel.address() != null);
            assertNull(tunnel.problem());
            assertFalse(tunnel.moved());
        } finally {
            broker.reply("/getBestRelay", "200|" + relay.best());
        }
    }

    @Test void foreignCertificateIsRefused() {
        tunnel = new Tunnel(port::get, () -> { });
        IOException e = assertThrows(IOException.class, () -> tunnel.await(new Job(), 15));
        assertTrue(e.getMessage().startsWith("Не получилось связаться со службой e4mc."), e.getMessage());
        assertTrue(relay.hosts.isEmpty());
    }

    @Test void portFromTheLog() {
        assertEquals(54321, GameProcess.lan("[12:00:00] [Server thread/INFO] Started serving on 54321"));
        assertEquals(54321, GameProcess.lan("[12:00:00] [Server thread/INFO]: Started on 54321"));
        assertEquals(51234, GameProcess.lan("[12:00:00] [Render thread/INFO] [minecraft/IntegratedServer]: Started serving on 51234"));
        assertEquals(51234, GameProcess.lan("[12:00:00] [Client thread/INFO] [net.minecraft.server.integrated.IntegratedServer]: Started on 51234"));
        assertEquals(39225, GameProcess.lan("[12:00:00] [Render thread/INFO] Published LAN server on port 39225"));
        assertEquals(-1, GameProcess.lan("[12:00:00] [Server thread/INFO] Stopping server"));
        assertEquals(-1, GameProcess.lan("[12:00:00] [Server thread/INFO]: Stopping singleplayer server as player logged out"));
        assertEquals(-1, GameProcess.lan("[12:00:00] [Render thread/INFO] Unpublishing integrated server (was on port 39225)"));
        assertEquals(0, GameProcess.lan("[12:00:00] [Server thread/INFO] Started 4 worker threads"));
        // В чате можно написать что угодно
        assertEquals(0, GameProcess.lan("[12:00:00] [Render thread/INFO] [CHAT] Started serving on 22"));
        assertEquals(0, GameProcess.lan("[12:00:00] [Render thread/INFO]: [System] [CHAT] <bob> [x] Started serving on 22"));
        assertEquals(0, GameProcess.lan("[12:00:00] [Server thread/INFO]: <bob> Started serving on 22"));
        assertEquals(0, GameProcess.lan("[12:00:00] [Server thread/INFO]: [Not Secure] <bob> Started serving on 22"));
        // А командой /say гость мог бы показать на чужой сервер рядом или закрыть друзьям дверь
        for (String who : List.of("[Kotleta]", "[KOTLETA]", "[Not Secure] [Kotleta]", "[Server]", "[@]")) for (String end : List.of("", ":")) {
            assertEquals(0, GameProcess.lan("[12:00:00] [Server thread/INFO]" + end + " " + who + " Started serving on 25565"), who);
            assertEquals(0, GameProcess.lan("[12:00:00] [Server thread/INFO]" + end + " " + who + " Stopping server"), who);
        }
        // Так пишет Forge
        assertEquals(51234, GameProcess.lan("[02Jan2027 12:00:00.123] [Render thread/INFO] [net.minecraft.client.server.IntegratedServer/]: Started serving on 51234"));
    }
}
