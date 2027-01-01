package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;

/** Java для игры: нужную версию лаунчер ставит сам, из официальных сборок Mojang. */
public final class JavaRuntimes {
    private static final String ALL = "https://piston-meta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";

    private JavaRuntimes() {}

    /** Java, которую просит описание версии. */
    public static Path forVersion(JsonObject version, Job job, boolean deep) throws IOException {
        JsonObject want = Json.obj(version, "javaVersion");
        String component = Json.str(want, "component", "jre-legacy");
        int major = (int) Json.num(want, "majorVersion", 8);
        Path java = install(component, job, deep);
        if (java != null) return java;
        java = system(major);
        if (java != null) return java;
        throw new IOException(t("Для этой системы Mojang не выпускает Java {0}. Установи её сам и укажи путь в настройках сборки.", major));
    }

    private static List<String> platforms() {
        String a = Os.ARCH;
        return switch (Os.CURRENT) {
            case WINDOWS -> a.equals("arm64") ? List.of("windows-arm64", "windows-x64") : a.equals("x86") ? List.of("windows-x86") : List.of("windows-x64");
            case MACOS -> a.equals("arm64") ? List.of("mac-os-arm64", "mac-os") : List.of("mac-os");
            case LINUX -> a.equals("x64") ? List.of("linux") : a.equals("x86") ? List.of("linux-i386") : List.of();
        };
    }

    static Path executable(Path home) {
        return switch (Os.CURRENT) {
            case WINDOWS -> home.resolve("bin/javaw.exe");
            case MACOS -> home.resolve("jre.bundle/Contents/Home/bin/java");
            case LINUX -> home.resolve("bin/java");
        };
    }

    /** Ставит сборку Java; null, если для этой системы её нет. */
    static synchronized Path install(String component, Job job, boolean deep) throws IOException {
        Path home = FileUtil.inside(Dirs.JAVA, component), exe = executable(home), mark = home.resolve(".installed");
        JsonObject found = null;
        try {
            JsonObject all = Json.parse(Net.cached(ALL, "java.json", 24 * 3600_000L)).getAsJsonObject();
            for (String p : platforms()) {
                JsonArray list = Json.arr(Json.obj(all, p), component);
                if (!list.isEmpty()) {
                    found = list.get(0).getAsJsonObject();
                    break;
                }
            }
        } catch (IOException e) {
            if (Files.exists(mark) && Files.exists(exe)) return exe;
            throw e;
        }
        if (found == null) return null;
        String version = Json.str(Json.obj(found, "version"), "name", "?");
        if (!deep && Files.exists(exe) && Files.exists(mark) && Files.readString(mark).equals(version)) return exe;

        job.stage(t("Ставлю Java {0}", version));
        JsonObject files = Json.obj(Net.json(Json.str(Json.obj(found, "manifest"), "url")).getAsJsonObject(), "files");
        List<Net.File> downloads = new ArrayList<>();
        List<Path> executables = new ArrayList<>();
        Map<Path, String> links = new LinkedHashMap<>();
        for (var e : files.entrySet()) {
            JsonObject f = e.getValue().getAsJsonObject();
            Path p = FileUtil.inside(home, e.getKey());
            switch (Json.str(f, "type", "")) {
                case "directory" -> Files.createDirectories(p);
                case "link" -> links.put(p, Json.str(f, "target"));
                case "file" -> {
                    JsonObject raw = Json.obj(Json.obj(f, "downloads"), "raw");
                    downloads.add(new Net.File(Json.str(raw, "url"), p, Json.str(raw, "sha1"), Json.num(raw, "size", 0)));
                    if (Json.bool(f, "executable")) executables.add(p);
                }
                default -> { }
            }
        }
        Net.downloadAll(downloads, job, true);
        if (Os.CURRENT != Os.WINDOWS) {
            for (Path p : executables) Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwxr-xr-x"));
            for (var l : links.entrySet()) {
                Path target = l.getKey().getParent().resolve(l.getValue()).normalize();
                if (!target.startsWith(home)) throw new IOException(t("Недопустимая ссылка в сборке Java"));
                Files.createDirectories(l.getKey().getParent());
                Files.deleteIfExists(l.getKey());
                Files.createSymbolicLink(l.getKey(), Path.of(l.getValue()));
            }
        }
        Files.writeString(mark, version);
        return exe;
    }

    private static Path system(int major) {
        List<Path> places = new ArrayList<>();
        String exe = Os.CURRENT == Os.WINDOWS ? "java.exe" : "java";
        String home = System.getenv("JAVA_HOME");
        if (home != null) places.add(Path.of(home, "bin", exe));
        places.add(Path.of(System.getProperty("java.home"), "bin", exe));
        for (String d : System.getenv().getOrDefault("PATH", "").split(java.io.File.pathSeparator))
            if (!d.isBlank()) places.add(Path.of(d, exe));
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(Path.of("/usr/lib/jvm"))) {
            for (Path p : ds) places.add(p.resolve("bin").resolve(exe));
        } catch (IOException ignored) {
            // папки нет
        }
        for (Path p : new LinkedHashSet<>(places)) if (Files.isExecutable(p) && major(p) == major) return p;
        return null;
    }

    /** Основной номер версии Java по пути к программе или -1, если это не Java. */
    public static int major(Path java) {
        try {
            Process p = new ProcessBuilder(java.toString(), "-XshowSettings:properties", "-version").redirectErrorStream(true).start();
            p.getOutputStream().close();
            var reader = CompletableFuture.supplyAsync(() -> {
                try {
                    return new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    return "";
                }
            });
            if (!p.waitFor(15, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return -1;
            }
            var m = Pattern.compile("java\\.specification\\.version = (?:1\\.)?(\\d+)").matcher(reader.join());
            return m.find() ? Integer.parseInt(m.group(1)) : -1;
        } catch (IOException e) {
            return -1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }
    }
}
