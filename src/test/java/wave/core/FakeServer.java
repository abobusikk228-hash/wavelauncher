package wave.core;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Местный сервер с заготовленными ответами вместо чужих служб. */
final class FakeServer implements AutoCloseable {
    final String url;
    /** Запросы по порядку: путь, тело и заголовок Authorization через пробел. */
    final List<String> seen = Collections.synchronizedList(new ArrayList<>());
    /** Последнее тело запроса по каждому пути, байт в байт. */
    final Map<String, byte[]> sent = new ConcurrentHashMap<>();
    private final Map<String, Deque<String>> replies = new ConcurrentHashMap<>();
    private final Map<String, byte[]> files = new ConcurrentHashMap<>();
    private final HttpServer server;

    FakeServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            byte[] body = x.getRequestBody().readAllBytes();
            sent.put(path, body);
            seen.add(path + " " + new String(body, StandardCharsets.UTF_8) + " " + x.getRequestHeaders().getFirst("Authorization"));
            byte[] f = files.get(path);
            if (f != null) {
                x.sendResponseHeaders(200, f.length);
                x.getResponseBody().write(f);
                x.close();
                return;
            }
            Deque<String> q = replies.get(path);
            String[] r = (q == null ? "404|{}" : q.size() > 1 ? q.poll() : q.peek()).split("\\|", 2);
            byte[] b = r[1].getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(Integer.parseInt(r[0]), b.length == 0 ? -1 : b.length);
            if (b.length > 0) x.getResponseBody().write(b);
            x.close();
        });
        server.start();
        url = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** Ответы вида «код|тело»; последний повторяется. */
    void reply(String path, String... answers) {
        replies.put(path, new ArrayDeque<>(List.of(answers)));
    }

    void file(String path, byte[] body) {
        files.put(path, body);
    }

    @Override public void close() {
        server.stop(0);
    }
}
