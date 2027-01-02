package wave.core;

import static wave.core.Lang.t;

import com.google.gson.JsonElement;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Сеть: запросы, кэш описаний и параллельная загрузка файлов с проверкой SHA-1. */
public final class Net {
    private static final int CONNECT_MS = 15_000, READ_MS = 30_000, THREADS = 12;
    /** Столько текста не присылает ни одна служба: самый большой список, все версии Forge, в сто раз меньше. */
    private static final int TEXT = 64 << 20;

    private Net() {}

    public static final class HttpError extends IOException {
        public final int code;
        public final String body;

        HttpError(int code, String url, String body) {
            super(t("Сервер {0} ответил ошибкой {1}", host(url), code));
            this.code = code;
            this.body = body;
        }
    }

    /** Что скачать. sha1 и size могут быть неизвестны (null и 0). */
    public record File(String url, Path path, String sha1, long size) {}

    static String host(String url) {
        try {
            return new URL(url).getHost();
        } catch (MalformedURLException e) {
            return url;
        }
    }

    /** Старые адреса Mojang из описаний прежних версий: на новых лежат те же файлы. */
    private static String modern(String url) {
        return url.replaceFirst("^https?://launcher\\.mojang\\.com/", "https://piston-data.mojang.com/")
                .replaceFirst("^https?://launchermeta\\.mojang\\.com/", "https://piston-meta.mojang.com/");
    }

    private static HttpURLConnection open(String url, String method, byte[] body, Map<String, String> headers) throws IOException {
        return open(url, method, body, headers, CONNECT_MS, READ_MS);
    }

    private static HttpURLConnection open(String url, String method, byte[] body, Map<String, String> headers, int connect, int read) throws IOException {
        String at = modern(url);
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(at).openConnection();
            c.setConnectTimeout(connect);
            c.setReadTimeout(read);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "Wavelauncher/" + App.VERSION);
            headers.forEach(c::setRequestProperty);
            c.setRequestMethod(method);
            if (body != null) {
                c.setDoOutput(true);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body);
                }
            }
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                String next = new URL(new URL(at), c.getHeaderField("Location")).toString();
                if (at.startsWith("https:") && !next.startsWith("https:"))
                    throw new IOException(t("Сервер {0} перенаправил на незащищённый адрес", host(at)));
                c.disconnect();
                // Пароль и ключ входа предназначены одному серверу: куда бы он ни отправил, дальше они не идут
                if ((body != null || headers.containsKey("Authorization")) && !host(next).equalsIgnoreCase(host(at)))
                    throw new IOException(t("Сервер {0} просит отправить данные другому серверу: {1}", host(at), host(next)));
                at = next;
                continue;
            }
            if (code >= 400) {
                String text = "";
                try (InputStream err = c.getErrorStream()) {
                    if (err != null) text = new String(err.readNBytes(1 << 16), StandardCharsets.UTF_8);
                } catch (IOException ignored) {
                    // тело ошибки не обязательно
                }
                throw new HttpError(code, at, text);
            }
            return c;
        }
        throw new IOException(t("Слишком много перенаправлений: {0}", host(url)));
    }

    private static String words(InputStream in, String url) throws IOException {
        byte[] b = in.readNBytes(TEXT + 1);
        if (b.length > TEXT) throw new IOException(t("{0} ответил не так, как ожидалось.", host(url)));
        return new String(b, StandardCharsets.UTF_8);
    }

    /** Отправляет байты методом POST и возвращает ответ. */
    static String send(String url, byte[] body, Map<String, String> headers) throws IOException {
        try (InputStream in = open(url, "POST", body, headers).getInputStream()) {
            return words(in, url);
        }
    }

    /** Один быстрый запрос без повторов: когда ответа ждёт идущая игра. Больше max байт не читает. */
    static byte[] quick(String url, int max) throws IOException {
        try (InputStream in = open(url, "GET", null, Map.of(), 4_000, 6_000).getInputStream()) {
            byte[] b = in.readNBytes(max + 1);
            if (b.length > max) throw new IOException(t("{0} ответил не так, как ожидалось.", host(url)));
            return b;
        }
    }

    /** Страница и один её заголовок; null, если такого нет. */
    record Page(String text, String header) {}

    static Page page(String url, String header) throws IOException {
        HttpURLConnection c = open(url, "GET", null, Map.of("Accept", "application/json"));
        try (InputStream in = c.getInputStream()) {
            return new Page(new String(in.readNBytes(1 << 20), StandardCharsets.UTF_8), c.getHeaderField(header));
        }
    }

    public static String request(String url, String method, String body, Map<String, String> headers) throws IOException {
        HttpURLConnection c = open(url, method, body == null ? null : body.getBytes(StandardCharsets.UTF_8), headers);
        try (InputStream in = c.getInputStream()) {
            return words(in, url);
        }
    }

    public static String text(String url) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                return request(url, "GET", null, Map.of());
            } catch (HttpError e) {
                if (attempt >= 2 || e.code < 500 && e.code != 429) throw e;
            } catch (IOException e) {
                if (attempt >= 2) throw e;
            }
            pause(400L << attempt);
        }
    }

    public static JsonElement json(String url) throws IOException {
        return Json.parse(text(url));
    }

    public static JsonElement postJson(String url, Object body, Map<String, String> headers) throws IOException {
        Map<String, String> h = new HashMap<>(headers);
        h.putIfAbsent("Content-Type", "application/json");
        h.putIfAbsent("Accept", "application/json");
        return Json.parse(request(url, "POST", Json.GSON.toJson(body), h));
    }

    /** Текст из кэша, если он не старше maxAgeMs; без сети отдаёт последнюю сохранённую копию. */
    public static String cached(String url, String name, long maxAgeMs) throws IOException {
        Path file = Dirs.CACHE.resolve(name);
        boolean have = Files.isRegularFile(file);
        if (have && System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() < maxAgeMs)
            return Files.readString(file);
        try {
            String text = text(url);
            Files.createDirectories(file.getParent());
            Path tmp = Files.createTempFile(file.getParent(), "dl", ".tmp");
            Files.writeString(tmp, text);
            FileUtil.moveOver(tmp, file);
            return text;
        } catch (HttpError e) {
            if (e.code < 500 && e.code != 429 || !have) throw e;
            return Files.readString(file);
        } catch (IOException e) {
            if (have) return Files.readString(file);
            throw e;
        }
    }

    /** Файл уже на месте? При deep сверяется и содержимое, иначе хватает размера. */
    public static boolean ready(File f, boolean deep) throws IOException {
        if (!Files.isRegularFile(f.path)) return false;
        long size = Files.size(f.path);
        if (f.size > 0 && f.size != size || size == 0 && f.size != 0) return false;
        return !(deep || f.size <= 0) || f.sha1 == null || f.sha1.equalsIgnoreCase(FileUtil.sha1(f.path));
    }

    public static void download(File f, Job job) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            job.check();
            long[] counted = {0};
            try {
                once(f, job, counted);
                return;
            } catch (HttpError e) {
                last = e;
                if (e.code < 500 && e.code != 429) break;
            } catch (IOException e) {
                last = e;
            }
            job.done.addAndGet(-counted[0]);
            pause(500L << attempt);
        }
        throw new IOException(t("Не удалось скачать {0}. {1}", f.path.getFileName(), explain(last)), last);
    }

    private static void once(File f, Job job, long[] counted) throws IOException {
        Files.createDirectories(f.path.getParent());
        Path tmp = Files.createTempFile(f.path.getParent(), ".dl", ".part");
        try {
            MessageDigest md = FileUtil.sha1();
            HttpURLConnection c = open(f.url, "GET", null, Map.of());
            long size = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(tmp)) {
                byte[] buf = new byte[1 << 15];
                for (int n; (n = in.read(buf)) > 0; ) {
                    job.check();
                    out.write(buf, 0, n);
                    md.update(buf, 0, n);
                    size += n;
                    counted[0] += n;
                    job.done.addAndGet(n);
                }
            }
            if (f.size > 0 && size != f.size) throw new IOException(t("файл пришёл не полностью"));
            if (f.sha1 != null && !f.sha1.equalsIgnoreCase(FileUtil.hex(md))) throw new IOException(t("файл пришёл повреждённым"));
            FileUtil.moveOver(tmp, f.path);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Скачивает всё, чего не хватает. Первая же неустранимая ошибка останавливает остальные загрузки. */
    public static void downloadAll(Collection<File> files, Job job, boolean deep) throws IOException {
        // Один и тот же файл может требоваться дважды (в индексе ресурсов таких много)
        Map<Path, File> missing = new LinkedHashMap<>();
        for (File f : files) {
            job.check();
            if (!missing.containsKey(f.path) && !ready(f, deep)) missing.put(f.path, f);
        }
        if (missing.isEmpty()) return;
        job.done.set(0);
        job.total.set(missing.values().stream().allMatch(f -> f.size > 0) ? missing.values().stream().mapToLong(File::size).sum() : 0);

        ExecutorService pool = Executors.newFixedThreadPool(Math.min(THREADS, missing.size()), r -> {
            Thread t = new Thread(r, "download");
            t.setDaemon(true);
            return t;
        });
        AtomicReference<Throwable> failed = new AtomicReference<>();
        for (File f : missing.values()) pool.execute(() -> {
            if (failed.get() != null || job.isCancelled()) return;
            try {
                download(f, job);
            } catch (Throwable t) {
                failed.compareAndSet(null, t);
            }
        });
        pool.shutdown();
        try {
            while (!pool.awaitTermination(200, TimeUnit.MILLISECONDS)) {
                if (failed.get() != null || job.isCancelled()) pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            pool.shutdownNow();
            job.cancel();
        }
        job.check();
        Throwable t = failed.get();
        if (t instanceof IOException e) throw e;
        if (t != null) throw new IOException(t.toString(), t);
    }

    static void pause(long ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException(t("прервано"));
        }
    }

    /** Человеческое объяснение сетевой ошибки. */
    public static String explain(Throwable t) {
        if (t instanceof HttpError e) return e.getMessage() + ".";
        if (t instanceof UnknownHostException) return t("Нет интернета или адрес {0} недоступен.", t.getMessage());
        if (t instanceof SocketTimeoutException) return t("Сервер не отвечает.");
        if (t instanceof ConnectException || t instanceof NoRouteToHostException) return t("Нет связи с сервером.");
        if (t instanceof javax.net.ssl.SSLException) return t("Не удалось установить защищённое соединение: {0}.", t.getMessage());
        String m = t == null ? null : t.getMessage();
        if (m == null) return t == null ? t("Неизвестная ошибка.") : t.getClass().getSimpleName() + ".";
        return m.endsWith(".") ? m : m + ".";
    }
}
