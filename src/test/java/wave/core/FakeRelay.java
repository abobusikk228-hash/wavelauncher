package wave.core;

import com.google.gson.*;
import tech.kwik.core.*;
import tech.kwik.core.server.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;

/** Местный узел e4mc: ведёт себя как настоящий, github.com/vgskye/e4mc-quiclime, src/main.rs. */
final class FakeRelay implements AutoCloseable {
    final KeyStore trust;
    final int quic, tcp;
    /** Кому какой адрес достался. */
    private final java.util.concurrent.atomic.AtomicInteger number = new java.util.concurrent.atomic.AtomicInteger();
    final Map<String, QuicConnection> hosts = new ConcurrentHashMap<>();
    private final Map<String, OutputStream> controls = new ConcurrentHashMap<>();
    private final ServerConnector connector;
    private final ServerSocket door;
    private final String base;

    FakeRelay(Path dir, String base, int tcpPort) throws Exception {
        this.base = base;
        Path store = dir.resolve("relay.p12");
        Files.createDirectories(dir);
        Files.deleteIfExists(store);
        Process p = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(), "-genkeypair", "-alias", "relay", "-keyalg", "EC", "-groupname", "secp256r1",
                "-dname", "CN=localhost", "-ext", "san=dns:localhost,ip:127.0.0.1", "-validity", "30", "-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", "secret").redirectErrorStream(true).start();
        String said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (p.waitFor() != 0) throw new IOException(said);
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(store)) {
            keys.load(in, "secret".toCharArray());
        }
        trust = KeyStore.getInstance("PKCS12");
        trust.load(null, null);
        trust.setCertificateEntry("relay", keys.getCertificate("relay"));
        try (OutputStream out = Files.newOutputStream(dir.resolve("trust.p12"))) {
            trust.store(out, "secret".toCharArray());
        }
        DatagramSocket udp = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
        quic = udp.getLocalPort();
        connector = ServerConnector.builder().withLogger(new tech.kwik.core.log.NullLogger()).withSocket(udp).withKeyStore(keys, "relay", "secret".toCharArray())
                .withConfiguration(ServerConnectionConfig.builder().maxOpenPeerInitiatedBidirectionalStreams(1).maxOpenPeerInitiatedUnidirectionalStreams(0).maxIdleTimeout(30_000).build()).build();
        connector.registerApplicationProtocol("quiclime", new ApplicationProtocolConnectionFactory() {
            @Override public ApplicationProtocolConnection createConnection(String protocol, QuicConnection c) {
                return new ApplicationProtocolConnection() {
                    @Override public void acceptPeerInitiatedStream(QuicStream s) {
                        run(() -> control(c, s));
                    }
                };
            }

            @Override public int maxConcurrentPeerInitiatedUnidirectionalStreams() {
                return 0;
            }

            @Override public int maxConcurrentPeerInitiatedBidirectionalStreams() {
                return 1;
            }
        });
        connector.start();
        door = new ServerSocket(tcpPort, 50, InetAddress.getByName("127.0.0.1"));
        tcp = door.getLocalPort();
        run(() -> {
            while (true) {
                Socket s = door.accept();
                run(() -> player(s));
            }
        });
    }

    String best() {
        return "{\"id\":\"test\",\"host\":\"localhost\",\"port\":" + quic + "}";
    }

    private interface Body {
        void run() throws Exception;
    }

    private static void run(Body b) {
        Thread t = new Thread(() -> {
            try {
                b.run();
            } catch (Exception e) {
                // соединение закрылось
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private static void say(OutputStream out, String json) throws IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        out.write(b.length);
        out.write(b);
        out.flush();
    }

    private void control(QuicConnection c, QuicStream s) throws IOException {
        InputStream in = s.getInputStream();
        String domain = null;
        try {
            while (true) {
                JsonObject o = JsonParser.parseString(new String(Packet.read(in, 8192), StandardCharsets.UTF_8)).getAsJsonObject();
                if (!"request_domain_assignment".equals(Json.str(o, "kind"))) {
                    say(s.getOutputStream(), "{\"kind\":\"unknown_message\"}");
                    continue;
                }
                domain = "word-" + number.incrementAndGet() + "." + base;
                controls.put(domain, s.getOutputStream());
                hosts.put(domain, c);
                say(s.getOutputStream(), "{\"kind\":\"domain_assignment_complete\",\"domain\":\"" + domain + "\"}");
            }
        } finally {
            if (domain != null) {
                hosts.remove(domain, c);
                controls.remove(domain);
            }
        }
    }

    void broadcast(String message) {
        for (String at : hosts.keySet()) try {
            say(controls.get(at), "{\"kind\":\"request_message_broadcast\",\"message\":\"" + message + "\"}");
        } catch (IOException e) {
            // хозяин из прошлой проверки только что ушёл
        }
    }

    /** Связь с хозяином рвётся, как при перезапуске узла. */
    void restart() {
        hosts.values().forEach(QuicConnection::close);
        hosts.clear();
    }

    private void player(Socket s) throws IOException {
        try (s) {
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            byte[] first = Packet.read(in, 512);
            Packet.Hello hello = Packet.Hello.of(first);
            QuicConnection host = hosts.get(hello.host().replaceFirst("\0.*", "").toLowerCase(Locale.ROOT));
            if (host == null) {
                String no = "{\"text\":\"Unknown server. Check address and try again.\"}";
                if (hello.next() == 1) {
                    Packet.read(in, 16);
                    Packet.write(out, Packet.words("{\"version\":{\"name\":\"e4mc\",\"protocol\":-1},\"players\":{\"max\":0,\"online\":0},\"description\":" + no + "}"));
                    Packet.write(out, Packet.read(in, 16));
                } else {
                    Packet.read(in, 512);
                    Packet.write(out, Packet.words(no));
                }
                return;
            }
            QuicStream q = host.createStream(true);
            Packet.write(q.getOutputStream(), first);
            CountDownLatch over = new CountDownLatch(1);
            run(() -> copy(in, q.getOutputStream(), over));
            run(() -> copy(q.getInputStream(), out, over));
            try {
                over.await();
            } catch (InterruptedException e) {
                // закрываемся
            }
            s.shutdownOutput();
            q.getOutputStream().close();
            q.abortReading(0);
        }
    }

    private static void copy(InputStream in, OutputStream out, CountDownLatch over) throws IOException {
        try {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) >= 0; ) {
                out.write(b, 0, n);
                out.flush();
            }
        } finally {
            over.countDown();
        }
    }

    @Override public void close() throws IOException {
        door.close();
        connector.close();
    }

    /** Отдельной программой, чтобы проверить настоящую игру. Аргументы: папка, окончание адреса, порт для игры, порт для лаунчера. */
    public static void main(String[] a) throws Exception {
        FakeRelay r = new FakeRelay(Path.of(a[0]), a[1], Integer.parseInt(a[2]));
        var web = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(a[3])), 0);
        web.createContext("/", x -> {
            byte[] b = r.best().getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        web.start();
        System.out.println("ready " + r.best());
        Thread.sleep(Long.MAX_VALUE);
    }
}
