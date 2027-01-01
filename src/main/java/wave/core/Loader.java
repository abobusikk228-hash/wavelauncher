package wave.core;

import static wave.core.Lang.key;
import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Загрузчики модов: какие версии есть для игры и как их поставить. */
public enum Loader {
    VANILLA("vanilla", key("Без модов")), FABRIC("fabric", "Fabric"), QUILT("quilt", "Quilt"),
    NEOFORGE("neoforge", "NeoForge"), FORGE("forge", "Forge");

    private static final String FORGE_MAVEN = "https://maven.minecraftforge.net/net/minecraftforge/forge/";
    private static final String NEO_MAVEN = "https://maven.neoforged.net/releases/net/neoforged/";
    private static final String NEO_API = "https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/";
    private static final long HOUR = 3600_000L;

    public final String id, title;

    Loader(String id, String title) {
        this.id = id;
        this.title = title;
    }

    public static Loader of(String id) {
        for (Loader l : values()) if (l.id.equals(id)) return l;
        return VANILLA;
    }

    /** Версии загрузчика для этой игры, новые сверху. Пустой список значит «не поддерживается». */
    public List<String> versions(String mc) throws IOException {
        return switch (this) {
            case VANILLA -> List.of();
            case FABRIC -> meta("https://meta.fabricmc.net/v2/versions/loader/", mc);
            case QUILT -> meta("https://meta.quiltmc.org/v3/versions/loader/", mc);
            case FORGE -> {
                List<String> r = new ArrayList<>();
                // Раньше установщика не было, а Forge для 1.5.2 качает свои части с давно закрытого сайта
                if (VersionOrder.compare(mc, "1.6") < 0) yield r;
                Matcher m = Pattern.compile("<version>([^<]+)</version>").matcher(Net.cached(FORGE_MAVEN + "maven-metadata.xml", "forge.xml", HOUR));
                while (m.find()) if (m.group(1).startsWith(mc + "-")) r.add(m.group(1).substring(mc.length() + 1));
                r.sort((a, b) -> VersionOrder.compare(b, a));
                yield r;
            }
            case NEOFORGE -> {
                boolean first = mc.equals("1.20.1");
                String project = first ? "forge" : "neoforge";
                List<String> r = new ArrayList<>();
                for (JsonElement e : Json.arr(Json.parse(Net.cached(NEO_API + project, project + "-neo.json", HOUR)).getAsJsonObject(), "versions")) {
                    String v = e.getAsString();
                    if (first ? v.startsWith("1.20.1-") : mc.equals(neoGame(v))) r.add(first ? v.substring(7) : v);
                }
                r.sort((a, b) -> VersionOrder.compare(b, a));
                yield r;
            }
        };
    }

    /** Что предложить сборке без модов: Fabric, для старых версий Forge, а если нет ни того ни другого, VANILLA. */
    public static Loader suggest(String mc) throws IOException {
        for (Loader l : List.of(FABRIC, FORGE)) if (!l.versions(mc).isEmpty()) return l;
        return VANILLA;
    }

    /** Для какой игры выпущен NeoForge: 21.1.77 для 1.21.1, 26.1.0.5 для 26.1. */
    static String neoGame(String v) {
        if (v.contains("+") || v.startsWith("0.")) return null;
        String[] p = v.split("[.-]");
        try {
            int a = Integer.parseInt(p[0]);
            if (a >= 26) return a + "." + p[1] + (p[2].equals("0") ? "" : "." + p[2]);
            return "1." + a + (p[1].equals("0") ? "" : "." + p[1]);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static List<String> meta(String api, String mc) throws IOException {
        String text;
        try {
            text = Net.cached(api + Modrinth.enc(mc), "loader/" + Net.host(api) + "-" + FileUtil.safeName(mc) + ".json", HOUR);
        } catch (Net.HttpError e) {
            if (e.code == 400 || e.code == 404) return List.of();
            throw e;
        }
        List<String> stable = new ArrayList<>(), rest = new ArrayList<>();
        for (JsonElement e : Json.parse(text).getAsJsonArray()) {
            JsonObject l = Json.obj(e.getAsJsonObject(), "loader");
            String v = Json.str(l, "version");
            boolean ok = l.has("stable") ? Json.bool(l, "stable") : !v.contains("-");
            (ok ? stable : rest).add(v);
        }
        stable.addAll(rest);
        return stable;
    }

    /** Описание, которое накладывается на описание игры. Forge и NeoForge при первом вызове устанавливаются. */
    public JsonObject profile(String mc, String version, Job job) throws IOException {
        if (this == VANILLA) return new JsonObject();
        Path file = FileUtil.inside(Dirs.VERSIONS, id + "-" + mc + "-" + version + "/profile.json");
        if (Files.isRegularFile(file)) try {
            return Json.read(file);
        } catch (IOException e) {
            System.err.println(file + ": " + e.getMessage()); // повреждён: ставим загрузчик заново
        }
        job.stage(t("Ставлю {0} {1}", title, version));
        JsonObject profile = switch (this) {
            case FABRIC -> Net.json("https://meta.fabricmc.net/v2/versions/loader/" + Modrinth.enc(mc) + "/" + Modrinth.enc(version) + "/profile/json").getAsJsonObject();
            case QUILT -> Net.json("https://meta.quiltmc.org/v3/versions/loader/" + Modrinth.enc(mc) + "/" + Modrinth.enc(version) + "/profile/json").getAsJsonObject();
            case FORGE -> forge(FORGE_MAVEN + mc + "-" + version + "/forge-" + mc + "-" + version + "-installer.jar", mc, version, job);
            case NEOFORGE -> forge(mc.equals("1.20.1")
                    ? NEO_MAVEN + "forge/1.20.1-" + version + "/forge-1.20.1-" + version + "-installer.jar"
                    : NEO_MAVEN + "neoforge/" + version + "/neoforge-" + version + "-installer.jar", mc, version, job);
            default -> throw new IllegalStateException();
        };
        Json.write(file, profile);
        return profile;
    }

    /** Forge и NeoForge одной версии игры собирают общие файлы, поэтому ставим их по очереди. */
    private static final java.util.concurrent.locks.ReentrantLock INSTALLING = new java.util.concurrent.locks.ReentrantLock();

    private JsonObject forge(String url, String mc, String version, Job job) throws IOException {
        try {
            while (!INSTALLING.tryLock(200, java.util.concurrent.TimeUnit.MILLISECONDS)) job.check();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException(t("прервано"));
        }
        try {
            return installForge(url, mc, version, job);
        } finally {
            INSTALLING.unlock();
        }
    }

    private JsonObject installForge(String url, String mc, String version, Job job) throws IOException {
        Path installer = FileUtil.inside(Dirs.CACHE, id + "-" + mc + "-" + version + "-installer.jar");
        try {
            Net.download(new Net.File(url, installer, null, 0), job);
        } catch (IOException e) {
            if (e.getCause() instanceof Net.HttpError h && h.code == 404)
                throw new IOException(t("У {0} {1} нет установщика. Для таких старых версий его не выпускали.", title, version), e);
            throw e;
        }
        try {
            return new ForgeInstaller(installer, mc, title, job).install();
        } finally {
            Files.deleteIfExists(installer);
        }
    }
}
