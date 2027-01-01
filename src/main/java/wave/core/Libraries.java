package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Библиотеки игры: какие нужны этой системе, откуда их брать и что распаковать. */
public final class Libraries {
    static final String MOJANG = "https://libraries.minecraft.net/";

    /** Архив с системными библиотеками, который старые версии ждут распакованным. */
    public record Native(Path jar, List<String> exclude) {}

    public final List<Path> classpath = new ArrayList<>();
    public final List<Native> natives = new ArrayList<>();
    public final List<Net.File> files = new ArrayList<>();

    /** Путь в хранилище для группа:имя:версия[:классификатор][@расширение]. */
    public static String mavenPath(String name) throws IOException {
        String ext = "jar";
        int at = name.indexOf('@');
        if (at >= 0) {
            ext = name.substring(at + 1);
            name = name.substring(0, at);
        }
        String[] p = name.split(":");
        if (p.length < 3) throw new IOException(t("Непонятное имя библиотеки: {0}", name));
        return p[0].replace('.', '/') + "/" + p[1] + "/" + p[2] + "/" + p[1] + "-" + p[2] + (p.length > 3 ? "-" + p[3] : "") + "." + ext;
    }

    public static Path local(String name) throws IOException {
        return FileUtil.inside(Dirs.LIBRARIES, mavenPath(name));
    }

    /** Имя без версии: по нему видно, что это одна и та же библиотека. */
    static String identity(String name) {
        String[] p = name.split("@")[0].split(":");
        return p.length < 3 ? name : p[0] + ":" + p[1] + (p.length > 3 ? ":" + p[3] : "");
    }

    public static Libraries of(JsonArray list) throws IOException {
        Libraries r = new Libraries();
        Set<Path> seen = new HashSet<>();
        for (JsonElement e : list) {
            JsonObject lib = e.getAsJsonObject();
            if (!Os.allowed(lib.getAsJsonArray("rules"), Map.of())) continue;
            if (lib.has("clientreq") && !Json.bool(lib, "clientreq")) continue;
            String name = Json.str(lib, "name");
            JsonObject downloads = Json.obj(lib, "downloads");
            JsonObject natives = Json.obj(lib, "natives");
            if (natives != null) {
                String classifier = Json.str(natives, Os.CURRENT.mojang);
                if (classifier == null) continue;
                classifier = classifier.replace("${arch}", Os.ARCH.equals("x86") ? "32" : "64");
                Net.File f = file(name + ":" + classifier, lib, Json.obj(Json.obj(downloads, "classifiers"), classifier));
                List<String> exclude = new ArrayList<>(List.of("META-INF/"));
                Json.arr(Json.obj(lib, "extract"), "exclude").forEach(x -> exclude.add(x.getAsString()));
                r.natives.add(new Native(f.path(), exclude));
                if (seen.add(f.path())) r.files.add(f);
                // Сама библиотека без классификатора, если она есть, описана отдельной записью
                continue;
            }
            Net.File f = file(name, lib, Json.obj(downloads, "artifact"));
            if (!seen.add(f.path())) continue;
            r.classpath.add(f.path());
            if (!f.url().isEmpty()) r.files.add(f);
        }
        return r;
    }

    private static Net.File file(String name, JsonObject lib, JsonObject artifact) throws IOException {
        if (artifact != null) {
            String path = Json.str(artifact, "path", mavenPath(name));
            // Пустой адрес бывает у Forge: такой файл собирает его установщик
            return new Net.File(Json.str(artifact, "url", ""), FileUtil.inside(Dirs.LIBRARIES, path), Json.str(artifact, "sha1"), Json.num(artifact, "size", 0));
        }
        String base = Json.str(lib, "url", MOJANG);
        base = base.replaceFirst("^http://files\\.minecraftforge\\.net/maven", "https://maven.minecraftforge.net").replaceFirst("^http:", "https:");
        if (!base.endsWith("/")) base += "/";
        String path = mavenPath(name);
        return new Net.File(base + path, FileUtil.inside(Dirs.LIBRARIES, path), Json.str(lib, "sha1"), Json.num(lib, "size", 0));
    }

    /** Распаковывает системные библиотеки для старых версий. */
    public void extractNatives(Path to) throws IOException {
        FileUtil.deleteTree(to);
        // Новые версии ждут каждую группу библиотек в своей папке
        for (String d : new String[]{"java", "jna", "lwjgl", "netty"}) Files.createDirectories(to.resolve(d));
        for (Native n : natives)
            FileUtil.unzip(n.jar, "", to, name -> n.exclude.stream().noneMatch(name::startsWith));
    }
}
