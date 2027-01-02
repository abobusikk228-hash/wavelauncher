package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Обновление самого лаунчера из выпусков на GitHub.
 * Wavelauncher.exe открывает новый jar из папки launcher вместо вшитого, а отдельный jar заменяет сам себя.
 */
public final class Updater {
    private static final String API = System.getProperty("wave.updates",
            App.REPOSITORY.isEmpty() ? "" : "https://api.github.com/repos/" + App.REPOSITORY + "/releases/latest");
    private static final String FILES = System.getProperty("wave.updates") == null ? "https://github.com/" + App.REPOSITORY + "/releases/download/" : "http://127.0.0.1:";
    private static final String JAR = "Wavelauncher.jar";
    private static final Path DIR = Dirs.ROOT.resolve("launcher");
    /** Программа, которая открыла лаунчер; null, если это сделала сама Java. */
    static String exe = env("WAVE_EXE");
    static Path self = self();

    public record Release(String version, String page, String url, String sha256, long size) {}

    private Updater() {}

    private static Path self() {
        try {
            Path p = Path.of(Updater.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
            return Files.isRegularFile(p) ? p : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Знает ли эта сборка программы, где искать свои выпуски. */
    public static boolean known() {
        return !API.isEmpty();
    }

    /** Может ли лаунчер обновиться сам. Если нет, остаётся страница выпуска. */
    public static boolean able() {
        // Открытый jar Windows заменить не даст
        return exe != null || Os.CURRENT != Os.WINDOWS && self != null && Files.isWritable(self.getParent());
    }

    /** Версия, которая только что не открылась, из-за чего программа вернулась к прежней; иначе null. */
    public static String failed() {
        return env("WAVE_FAILED");
    }

    private static String env(String name) {
        String v = System.getenv(name);
        return v == null || v.isEmpty() ? null : v;
    }

    /** Убирает обновление, которое не открылось, чтобы программа не пробовала его каждый раз. */
    public static void forget() throws IOException {
        Files.deleteIfExists(DIR.resolve("update.json"));
    }

    /** Выпуск новее этого лаунчера или null. now: спросить GitHub сейчас, даже если недавно уже спрашивали. */
    public static Release find(boolean now) throws IOException {
        if (!known()) return null;
        String text;
        try {
            text = now ? Net.text(API) : Net.cached(API, "launcher.json", 3_600_000);
        } catch (Net.HttpError e) {
            if (e.code == 404) return null;
            throw e;
        }
        if (!(Json.parse(text) instanceof JsonObject r)) return null;
        String tag = Json.str(r, "tag_name", "");
        // Номер станет частью имени файла
        if (!tag.matches("v\\d{1,6}(\\.\\d{1,6}){1,3}") || VersionOrder.compare(tag.substring(1), App.VERSION) <= 0) return null;
        for (JsonElement e : Json.arr(r, "assets")) {
            JsonObject a = e.getAsJsonObject();
            String digest = Json.str(a, "digest", "");
            // Файлы появляются у выпуска через несколько минут после публикации
            String url = Json.str(a, "browser_download_url", "");
            if (JAR.equals(Json.str(a, "name")) && "uploaded".equals(Json.str(a, "state")) && trusted(url, digest))
                return new Release(tag.substring(1), Json.str(r, "html_url"), url, digest.substring(7), Json.num(a, "size", 0));
        }
        return null;
    }

    /** Обновление берём только из своих выпусков, что бы ни пришло в ответе. */
    static boolean trusted(String url, String digest) {
        return url.startsWith(FILES) && digest.matches("sha256:[0-9a-fA-F]{64}");
    }

    /** Скачивает выпуск и проверяет его. Откроется он при следующем запуске лаунчера. */
    public static void install(Release r, Job job) throws IOException {
        job.stage(t("Скачиваю версию {0}", r.version));
        Path file = DIR.resolve("Wavelauncher-" + r.version + ".jar");
        if (!Files.isRegularFile(file) || !r.sha256.equalsIgnoreCase(FileUtil.sha256(file))) {
            job.total.set(r.size);
            Net.download(new Net.File(r.url, file, null, r.size), job);
        }
        try {
            if (!r.sha256.equalsIgnoreCase(FileUtil.sha256(file))) throw new IOException(t("Файл новой версии пришёл повреждённым. Попробуй ещё раз."));
            job.stage(t("Проверяю версию {0}", r.version));
            if (!starts(file, job)) throw new IOException(t("Версия {0} не запускается с Java {1}. Скачай её со страницы выпуска.", r.version, Runtime.version().feature()));
            job.check();
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(file);
            throw e;
        }
        if (exe != null) {
            Json.write(DIR.resolve("update.json"), Map.of("version", r.version, "file", file.getFileName().toString(), "sha256", r.sha256));
            return;
        }
        Path next = self.resolveSibling(self.getFileName() + ".new");
        try {
            Files.copy(file, next, StandardCopyOption.REPLACE_EXISTING);
            // Без права на запуск файл перестал бы открываться двойным щелчком
            Files.setPosixFilePermissions(next, Files.getPosixFilePermissions(self));
            FileUtil.moveOver(next, self);
        } finally {
            Files.deleteIfExists(next);
            Files.deleteIfExists(file);
        }
    }

    /** Запускает новую версию без окна: подходит ли ей эта Java. */
    private static boolean starts(Path jar, Job job) throws IOException {
        Process p = new ProcessBuilder(java(), "-Djava.awt.headless=true", "-Dwave.home=" + Dirs.ROOT, "-jar", jar.toString(), "--help")
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            for (int i = 0; i < 600 && !job.isCancelled(); i++)
                if (p.waitFor(100, TimeUnit.MILLISECONDS)) return p.exitValue() == 0;
            return job.isCancelled();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            p.destroyForcibly();
        }
    }

    private static String java() {
        return Path.of(System.getProperty("java.home"), "bin", Os.CURRENT == Os.WINDOWS ? "java.exe" : "java").toString();
    }

    /** Открывает лаунчер заново. Этот после вызова должен закрыться. */
    public static void restart() throws IOException {
        List<String> c = new ArrayList<>();
        if (exe != null) c.add(exe);
        else {
            c.add(java());
            c.addAll(ManagementFactory.getRuntimeMXBean().getInputArguments());
            c.addAll(List.of("-jar", self.toString()));
        }
        ProcessBuilder b = new ProcessBuilder(c).redirectInput(ProcessBuilder.Redirect.from(Path.of(Os.CURRENT == Os.WINDOWS ? "NUL" : "/dev/null").toFile()));
        if (exe != null) b.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
        else b.redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT);
        b.start();
    }
}
