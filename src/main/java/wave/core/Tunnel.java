package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;
import tech.kwik.core.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntSupplier;

/**
 * Дорога для друга в мир на этом компьютере. Лаунчер сам подключается к узлу службы e4mc и получает адрес вида
 * слово-слово.узел.e4mc.link. Друг заходит на него обычной игрой, а узел передаёт всё сюда по уже открытой связи,
 * поэтому ни сервер, ни открытый порт не нужны. Разговор с узлом описан в его открытом коде: github.com/vgskye/e4mc-quiclime
 */
public final class Tunnel implements AutoCloseable {
    private static final String BROKER = System.getProperty("wave.relay", "https://broker.e4mc.link/getBestRelay");
    /** Сколько человек сразу может заходить и играть. */
    private static final int PLACES = 64;

    private record Relay(String host, int port) {}

    private final IntSupplier world;
    private final Runnable changed;
    private final KeyStore trust;
    private final Map<Integer, String> guests = new ConcurrentSkipListMap<>();
    private final Thread thread;
    private volatile QuicClientConnection link;
    private volatile String address, problem, notice;
    private volatile boolean moved, closed;
    private volatile long knocked;

    /** world даёт порт, на котором игра открыла мир, и 0, пока он закрыт. changed зовут из чужого потока, когда здесь что-то поменялось. */
    public Tunnel(IntSupplier world, Runnable changed) {
        this(world, changed, null);
    }

    /** trust: каким сертификатам верить вместо обычных; нужен проверкам. */
    Tunnel(IntSupplier world, Runnable changed, KeyStore trust) {
        this.world = world;
        this.changed = changed;
        this.trust = trust;
        thread = new Thread(this::run, "tunnel");
        thread.setDaemon(true);
        thread.start();
    }

    /** Адрес, на который зайдёт друг; null, пока связи с узлом нет. */
    public String address() {
        return address;
    }

    /** Почему связи нет; null, если она есть или ещё устанавливается в первый раз. */
    public String problem() {
        return problem;
    }

    /** Связь пропадала, и адрес теперь другой: прежнее приглашение не работает. */
    public boolean moved() {
        return moved;
    }

    /** Новый адрес другу уже отправили. */
    public void sent() {
        moved = false;
    }

    /** Объявление от тех, кто держит узел; обычно его нет. */
    public String notice() {
        return notice;
    }

    /** Ники тех, кто сейчас в мире или заходит в него. */
    public List<String> guests() {
        return new ArrayList<>(new LinkedHashSet<>(guests.values()));
    }

    /** Кто-то только что пробовал зайти, а мир ещё закрыт. */
    public boolean knocked() {
        return knocked != 0 && System.nanoTime() - knocked < TimeUnit.SECONDS.toNanos(20);
    }

    /** Ждёт адреса; если узел не отвечает, говорит почему. */
    public String await(Job job, int seconds) throws IOException {
        for (int i = 0; i < seconds * 10; i++) {
            job.check();
            if (address != null) return address;
            if (problem != null) throw new IOException(problem);
            Net.pause(100);
        }
        throw new IOException(t("Служба e4mc не отвечает."));
    }

    @Override public void close() {
        closed = true;
        thread.interrupt();
        QuicClientConnection c = link;
        if (c != null) try {
            c.close();
        } catch (RuntimeException e) {
            // связь уже оборвалась
        }
    }

    private void run() {
        int fails = 0;
        while (!closed) {
            boolean had = false;
            try {
                listen(connect());
            } catch (IOException | RuntimeException e) {
                if (!closed) problem = address == null ? t("Не получилось связаться со службой e4mc. {0}", Net.explain(e)) : t("Связь со службой e4mc пропала.");
            } finally {
                had = address != null;
                address = null;
                QuicClientConnection c = link;
                link = null;
                if (c != null) try {
                    c.close();
                } catch (RuntimeException e) {
                    // закрывать уже нечего
                }
            }
            if (closed) break;
            if (had) {
                fails = 0;
                moved = true;
            }
            changed.run();
            try {
                Thread.sleep(Math.min(60_000, 2_000L << Math.min(5, fails++)));
            } catch (InterruptedException e) {
                // закрывают
            }
        }
    }

    private InputStream connect() throws IOException {
        JsonObject best = Net.json(BROKER) instanceof JsonObject o ? o : new JsonObject();
        Relay r = new Relay(Json.str(best, "host", ""), (int) Json.num(best, "port", 0));
        if (r.host.isEmpty() || r.port < 1 || r.port > 65535) throw new IOException(t("{0} ответил не так, как ожидалось.", Net.host(BROKER)));
        QuicClientConnection.Builder b = QuicClientConnection.newBuilder().host(r.host).port(r.port).applicationProtocol("quiclime")
                .connectTimeout(Duration.ofSeconds(10)).maxIdleTimeout(Duration.ofSeconds(30))
                .maxOpenPeerInitiatedBidirectionalStreams(PLACES).maxOpenPeerInitiatedUnidirectionalStreams(0)
                .defaultStreamReceiveBufferSize(1_000_000L);
        if (trust != null) b.customTrustStore(trust);
        QuicClientConnection c = b.build();
        link = c;
        c.setPeerInitiatedStreamCallback(s -> {
            Thread t = new Thread(() -> serve(s), "guest-" + s.getStreamId());
            t.setDaemon(true);
            t.start();
        });
        if (closed) throw new IOException();
        c.connect();
        // Узел и сам подаёт голос каждые пять секунд, но от этого зависеть не будем
        c.keepAlive(Integer.MAX_VALUE);
        QuicStream control = c.createStream(true);
        byte[] ask = "{\"kind\":\"request_domain_assignment\"}".getBytes(StandardCharsets.UTF_8);
        Packet.write(control.getOutputStream(), ask);
        return control.getInputStream();
    }

    /** Слушает узел, пока связь жива. */
    private void listen(InputStream in) throws IOException {
        while (true) {
            int n = in.read();
            if (n < 0) throw new EOFException();
            byte[] b = in.readNBytes(n);
            if (b.length < n) throw new EOFException();
            JsonObject o;
            try {
                o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (JsonParseException | IllegalStateException e) {
                continue;
            }
            switch (Json.str(o, "kind", "")) {
                case "domain_assignment_complete" -> {
                    String d = Servers.clean(Json.str(o, "domain", ""));
                    if (d.isEmpty()) throw new IOException(t("{0} ответил не так, как ожидалось.", "e4mc"));
                    address = d;
                    problem = null;
                    changed.run();
                }
                case "request_message_broadcast" -> {
                    String s = Json.str(o, "message", "").replaceAll("[\\p{Cntrl}\\p{Cf}]+", " ").strip();
                    notice = s.isEmpty() ? null : s;
                    changed.run();
                }
                default -> { }
            }
        }
    }

    // ---------- Гости ----------

    /** Один человек: его игра на одном конце, мир на этом компьютере на другом. */
    private void serve(QuicStream s) {
        InputStream in = s.getInputStream();
        OutputStream out = s.getOutputStream();
        Socket game = null;
        // Тот, кто подключился и молчит, место не занимает
        ScheduledFuture<?> silent = TIMER.schedule(() -> drop(s), 15, TimeUnit.SECONDS);
        try {
            byte[] first = Packet.read(in, 2048);
            Packet.Hello hello = Packet.Hello.of(first);
            byte[] second = Packet.read(in, 1 << 16);
            silent.cancel(false);
            game = open();
            if (game == null) {
                refuse(hello, in, out);
                return;
            }
            if (hello.next() != 1) {
                guests.put(s.getStreamId(), nick(second));
                changed.run();
            }
            OutputStream to = game.getOutputStream();
            Packet.write(to, first);
            Packet.write(to, second);
            Socket g = game;
            Thread back = new Thread(() -> {
                try {
                    pour(g.getInputStream(), out);
                } catch (IOException e) {
                    // гость ушёл
                }
                // Мир попрощался: всё уже отправлено, осталось закрыть поток
                end(out);
                s.abortReading(0);
            }, "guest-back-" + s.getStreamId());
            back.setDaemon(true);
            back.start();
            pour(in, to);
        } catch (IOException | RuntimeException e) {
            // гость ушёл или прислал не то
        } finally {
            silent.cancel(false);
            if (game != null) try {
                game.close();
            } catch (IOException e) {
                // уже закрыт
            }
            end(out);
            if (guests.remove(s.getStreamId()) != null) changed.run();
        }
    }

    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "tunnel-timer");
        t.setDaemon(true);
        return t;
    });

    private static void drop(QuicStream s) {
        s.abortReading(0);
        end(s.getOutputStream());
    }

    private static void end(OutputStream out) {
        try {
            out.close();
        } catch (IOException | RuntimeException e) {
            // уже закрыт
        }
    }

    private static void pour(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[1 << 15];
        for (int n; (n = in.read(b)) >= 0; ) {
            out.write(b, 0, n);
            out.flush();
        }
    }

    private Socket open() {
        int port = world.getAsInt();
        if (port <= 0) return null;
        Socket s = new Socket();
        try {
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 3_000);
            return s;
        } catch (IOException e) {
            return null; // мир только что закрыли
        }
    }

    /** Вежливый ответ вместо мира, который ещё не открыт. */
    private void refuse(Packet.Hello hello, InputStream in, OutputStream out) throws IOException {
        JsonObject text = new JsonObject();
        text.addProperty("text", t("Мир друга ещё не открыт. Подожди немного и зайди снова."));
        if (hello.next() != 1) {
            knocked = System.nanoTime();
            changed.run();
            Packet.write(out, Packet.words(text.toString()));
            return;
        }
        JsonObject o = new JsonObject(), version = new JsonObject(), players = new JsonObject();
        version.addProperty("name", App.NAME);
        version.addProperty("protocol", hello.protocol());
        players.addProperty("max", 0);
        players.addProperty("online", 0);
        o.add("version", version);
        o.add("players", players);
        o.add("description", text);
        Packet.write(out, Packet.words(o.toString()));
        Packet.write(out, Packet.read(in, 64));
    }

    /** Ник из второго пакета; он может быть любым, поэтому лишнее убираем. */
    private static String nick(byte[] login) throws IOException {
        ByteArrayInputStream in = new ByteArrayInputStream(login);
        if (Packet.number(in) != 0) throw new IOException("login");
        String s = Packet.text(in, 1024).replaceAll("[^\\p{L}\\p{N}_ .-]", "");
        return s.isEmpty() ? "?" : s.length() > 16 ? s.substring(0, 16) : s;
    }

    // ---------- Друг ----------

    /** Умеет ли игра этой версии заходить через узел: он понимает игру с 1.7.2, а без лицензии в чужой мир пускает с 1.7.6. */
    public static boolean able(String mc) {
        try {
            for (Versions.Version v : Versions.all()) if (v.id().equals(mc)) return !v.released().isBefore(java.time.OffsetDateTime.parse("2014-04-09T00:00:00Z"));
        } catch (IOException e) {
            // списка версий нет: судим по номеру
        }
        return mc.matches("\\d.*") && VersionOrder.compare(mc, "1.7.6") >= 0;
    }

    /** Что с миром, в который позвали: OPEN открыт, CLOSED хозяин ещё не открыл его, GONE по этому адресу никого нет. */
    public enum World { OPEN, CLOSED, GONE }

    /** Спрашивает узел о мире друга. */
    public static World look(String address) throws IOException {
        return look(Ping.of(address));
    }

    public static World look(Ping.Status s) {
        // За закрытый мир отвечает лаунчер хозяина, а за тех, кого узел не знает, он сам
        return s.version().equals(App.NAME) && s.max() == 0 ? World.CLOSED : s.version().equals("e4mc") && s.max() == 0 ? World.GONE : World.OPEN;
    }
}
