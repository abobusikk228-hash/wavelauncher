package wave.core;

import java.io.IOException;
import java.nio.file.*;

/** Где лежат данные лаунчера. */
public final class Dirs {
    public static final Path ROOT = findRoot();
    public static final Path INSTANCES = ROOT.resolve("instances");
    public static final Path LIBRARIES = ROOT.resolve("libraries");
    public static final Path ASSETS = ROOT.resolve("assets");
    public static final Path VERSIONS = ROOT.resolve("versions");
    public static final Path JAVA = ROOT.resolve("java");
    public static final Path CACHE = ROOT.resolve("cache");

    private Dirs() {}

    private static Path findRoot() {
        String forced = System.getProperty("wave.home");
        if (forced != null && !forced.isBlank()) return Path.of(forced).toAbsolutePath();
        // Переносной режим: папка wavelauncher-data рядом с программой
        try {
            Path self = Path.of(Dirs.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path portable = self.toAbsolutePath().getParent().resolve("wavelauncher-data");
            if (Files.isDirectory(portable)) return portable;
        } catch (Exception ignored) {
            // запуск не из файла: переносной режим не нужен
        }
        String home = System.getProperty("user.home");
        switch (Os.CURRENT) {
            case WINDOWS -> {
                String appData = System.getenv("APPDATA");
                return (appData != null ? Path.of(appData) : Path.of(home, "AppData", "Roaming")).resolve("Wavelauncher");
            }
            case MACOS -> {
                return Path.of(home, "Library", "Application Support", "Wavelauncher");
            }
            default -> {
                String xdg = System.getenv("XDG_DATA_HOME");
                return (xdg != null && xdg.startsWith("/") ? Path.of(xdg) : Path.of(home, ".local", "share")).resolve("wavelauncher");
            }
        }
    }

    public static void create() throws IOException {
        for (Path p : new Path[]{INSTANCES, LIBRARIES, ASSETS, VERSIONS, JAVA, CACHE}) Files.createDirectories(p);
    }
}
