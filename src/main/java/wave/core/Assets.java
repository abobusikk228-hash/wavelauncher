package wave.core;

import com.google.gson.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Звуки, языки и прочие ресурсы игры. */
public final class Assets {
    private static final String BASE = "https://resources.download.minecraft.net/";

    private Assets() {}

    /** Скачивает ресурсы и возвращает папку, которую старые версии ждут в --assetsDir. */
    public static Path prepare(JsonObject version, Path gameDir, Job job, boolean deep) throws IOException {
        JsonObject ref = Json.obj(version, "assetIndex");
        if (ref == null) return Dirs.ASSETS;
        String id = Json.str(ref, "id");
        Path indexFile = FileUtil.inside(Dirs.ASSETS, "indexes/" + id + ".json");
        Net.File index = new Net.File(Json.str(ref, "url"), indexFile, Json.str(ref, "sha1"), Json.num(ref, "size", 0));
        if (!Net.ready(index, true)) Net.download(index, job);

        JsonObject json = Json.read(indexFile);
        JsonObject objects = Json.obj(json, "objects");
        List<Net.File> files = new ArrayList<>();
        Map<String, Path> byName = new LinkedHashMap<>();
        for (var e : objects.entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            String hash = Json.str(o, "hash");
            String path = hash.substring(0, 2) + "/" + hash;
            Path file = FileUtil.inside(Dirs.ASSETS, "objects/" + path);
            files.add(new Net.File(BASE + path, file, hash, Json.num(o, "size", 0)));
            byName.put(e.getKey(), file);
        }
        Net.downloadAll(files, job, deep);

        // До 1.7.3 игра читала ресурсы по обычным именам, а не по хешам
        Path plain = null;
        if (Json.bool(json, "map_to_resources")) plain = gameDir.resolve("resources");
        else if (Json.bool(json, "virtual")) plain = FileUtil.inside(Dirs.ASSETS, "virtual/" + id);
        if (plain == null) return Dirs.ASSETS;
        for (var e : byName.entrySet()) {
            job.check();
            Path out = FileUtil.inside(plain, e.getKey());
            if (Files.isRegularFile(out) && Files.size(out) == Files.size(e.getValue())) continue;
            Files.createDirectories(out.getParent());
            Files.copy(e.getValue(), out, StandardCopyOption.REPLACE_EXISTING);
        }
        return plain;
    }
}
