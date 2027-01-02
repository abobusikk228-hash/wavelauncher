package wave.core;

import com.google.gson.*;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/** Система, на которой запущен лаунчер, и проверка правил (rules) из описаний версий. */
public enum Os {
    WINDOWS("windows"), MACOS("osx"), LINUX("linux");

    public final String mojang;

    Os(String mojang) {
        this.mojang = mojang;
    }

    public static final Os CURRENT = detect();
    /** x64, x86, arm64 или то, что назвала система. */
    public static final String ARCH = arch();

    private static Os detect() {
        String n = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        return n.contains("win") ? WINDOWS : n.contains("mac") || n.contains("darwin") ? MACOS : LINUX;
    }

    private static String arch() {
        String a = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        return switch (a) {
            case "amd64", "x86_64" -> "x64";
            case "x86", "i386", "i486", "i586", "i686" -> "x86";
            case "aarch64", "arm64" -> "arm64";
            default -> a;
        };
    }

    /** Полный путь к файлу самой Windows: по одному имени он сначала ищется в папке, откуда открыли лаунчер, а туда могли подложить чужой. */
    static Path system(String file) {
        String root = System.getenv("SystemRoot");
        return Path.of(root == null ? "C:\\Windows" : root, "System32", file);
    }

    /** Правила Mojang: действует последнее подошедшее, без правил разрешено. */
    public static boolean allowed(JsonArray rules, Map<String, Boolean> features) {
        if (rules == null || rules.isEmpty()) return true;
        boolean allow = false;
        for (JsonElement e : rules) {
            JsonObject r = e.getAsJsonObject();
            if (matches(r, features)) allow = "allow".equals(Json.str(r, "action"));
        }
        return allow;
    }

    private static boolean matches(JsonObject rule, Map<String, Boolean> features) {
        JsonObject os = Json.obj(rule, "os");
        if (os != null) {
            String name = Json.str(os, "name");
            if (name != null && !name.equals(CURRENT.mojang)) return false;
            String arch = Json.str(os, "arch");
            if (arch != null && !arch.equals(ARCH)) return false;
            String version = Json.str(os, "version");
            if (version != null && !java.util.regex.Pattern.compile(version).matcher(System.getProperty("os.version")).find()) return false;
            JsonObject range = Json.obj(os, "versionRange");
            if (range != null && !inRange(windowsBuild(), Json.str(range, "min"), Json.str(range, "max"))) return false;
        }
        JsonObject f = Json.obj(rule, "features");
        if (f != null) for (var entry : f.entrySet())
            if (entry.getValue().getAsBoolean() != features.getOrDefault(entry.getKey(), false)) return false;
        return true;
    }

    static boolean inRange(String version, String min, String max) {
        return (min == null || VersionOrder.compare(version, min) >= 0) && (max == null || VersionOrder.compare(version, max) < 0);
    }

    /** Java сообщает Windows как «10.0» без номера сборки, а правила сравнивают именно её. */
    private static String windowsBuild() {
        String v = System.getProperty("os.version");
        if (CURRENT != WINDOWS || v.split("\\.").length > 2) return v;
        String build = Memory.windowsBuild();
        return build == null ? v + ".99999" : v + "." + build;
    }
}
