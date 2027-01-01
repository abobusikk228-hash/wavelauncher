package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** Моды, ресурспаки и шейдеры, лежащие в сборке. */
public final class Content {
    public enum Kind {
        MODS("mods", "mod", ".jar"), RESOURCE_PACKS("resourcepacks", "resourcepack", ".zip"), SHADERS("shaderpacks", "shader", ".zip");

        public final String folder, modrinth, ext;

        Kind(String folder, String modrinth, String ext) {
            this.folder = folder;
            this.modrinth = modrinth;
            this.ext = ext;
        }

        public Path dir(Instance in) {
            return in.game().resolve(folder);
        }
    }

    private static final String OFF = ".disabled";

    /** Один файл: что удалось узнать из него самого. icon может быть null. */
    public record Item(Path file, String title, String version, String description, byte[] icon, boolean enabled, long size) {}

    private Content() {}

    public static List<Item> list(Instance in, Kind kind) throws IOException {
        List<Item> r = new ArrayList<>();
        Path dir = kind.dir(in);
        if (!Files.isDirectory(dir)) return r;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
            for (Path p : ds) {
                String n = p.getFileName().toString();
                boolean on = !n.endsWith(OFF);
                String plain = on ? n : n.substring(0, n.length() - OFF.length());
                if (Files.isDirectory(p) ? kind != Kind.MODS && !n.startsWith(".") : plain.toLowerCase(Locale.ROOT).endsWith(kind.ext)) r.add(inspect(p, plain, on, kind));
            }
        }
        r.sort(Comparator.comparing(i -> i.title.toLowerCase(Locale.ROOT)));
        return r;
    }

    private static Item inspect(Path p, String plain, boolean on, Kind kind) throws IOException {
        String title = plain.toLowerCase(Locale.ROOT).endsWith(kind.ext) ? plain.substring(0, plain.length() - kind.ext.length()) : plain;
        String version = "", about = "";
        byte[] icon = null;
        if (Files.isDirectory(p)) return new Item(p, title, version, about, null, on, FileUtil.treeSize(p));
        try (ZipFile z = new ZipFile(p.toFile())) {
            String iconPath = null;
            if (kind == Kind.MODS) {
                String text;
                if ((text = entry(z, "fabric.mod.json")) != null) {
                    JsonObject o = Json.parse(text).getAsJsonObject();
                    title = Json.str(o, "name", Json.str(o, "id", title));
                    version = Json.str(o, "version", "");
                    about = Json.str(o, "description", "");
                    iconPath = icon(o);
                } else if ((text = entry(z, "quilt.mod.json")) != null) {
                    JsonObject l = Json.obj(Json.parse(text).getAsJsonObject(), "quilt_loader"), o = Json.obj(l, "metadata");
                    title = Json.str(o, "name", Json.str(l, "id", title));
                    version = Json.str(l, "version", "");
                    about = Json.str(o, "description", "");
                    iconPath = o == null ? null : icon(o);
                } else if ((text = entry(z, "META-INF/neoforge.mods.toml")) != null || (text = entry(z, "META-INF/mods.toml")) != null) {
                    title = toml(text, "displayName", title);
                    version = toml(text, "version", "");
                    if (version.startsWith("${")) version = manifestVersion(z);
                    about = toml(text, "description", "");
                    iconPath = toml(text, "logoFile", null);
                } else if ((text = entry(z, "mcmod.info")) != null) {
                    JsonElement e = Json.parse(text);
                    JsonArray a = e.isJsonArray() ? e.getAsJsonArray() : Json.arr(e.getAsJsonObject(), "modList");
                    if (!a.isEmpty()) {
                        JsonObject o = a.get(0).getAsJsonObject();
                        title = Json.str(o, "name", title);
                        version = Json.str(o, "version", "");
                        about = Json.str(o, "description", "");
                        iconPath = Json.str(o, "logoFile");
                    }
                }
            } else if (kind == Kind.RESOURCE_PACKS) {
                String text = entry(z, "pack.mcmeta");
                if (text != null) {
                    JsonElement d = Json.obj(Json.parse(text).getAsJsonObject(), "pack").get("description");
                    about = d == null ? "" : plainText(d);
                }
                iconPath = "pack.png";
            }
            if (iconPath != null && !iconPath.isBlank()) {
                ZipEntry e = z.getEntry(iconPath.replaceFirst("^(\\./|/)", ""));
                if (e != null) try (InputStream s = z.getInputStream(e)) {
                    icon = s.readNBytes(4 << 20);
                }
            }
        } catch (IOException | RuntimeException e) {
            about = t("Файл не читается: он повреждён или это не {0}", kind == Kind.MODS ? t("мод") : t("архив"));
        }
        return new Item(p, title.replaceAll("§.", ""), version, about.replaceAll("§.", "").replaceAll("\\s+", " ").strip(), icon, on, Files.size(p));
    }

    private static String icon(JsonObject o) {
        JsonElement i = o.get("icon");
        if (i == null) return null;
        if (i.isJsonPrimitive()) return i.getAsString();
        // Несколько размеров: берём самый крупный
        return i.getAsJsonObject().entrySet().stream().max(Comparator.comparingInt(e -> Integer.parseInt(e.getKey()))).map(e -> e.getValue().getAsString()).orElse(null);
    }

    /** Текст из описания в формате чата: строка, объект или список. */
    static String plainText(JsonElement e) {
        if (e.isJsonPrimitive()) return e.getAsString();
        StringBuilder b = new StringBuilder();
        if (e.isJsonArray()) e.getAsJsonArray().forEach(x -> b.append(plainText(x)));
        else if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            b.append(Json.str(o, "text", Json.str(o, "fallback", "")));
            if (o.has("extra")) b.append(plainText(o.get("extra")));
        }
        return b.toString();
    }

    private static String entry(ZipFile z, String name) throws IOException {
        ZipEntry e = z.getEntry(name);
        if (e == null) return null;
        try (InputStream in = z.getInputStream(e)) {
            return new String(in.readNBytes(1 << 20), StandardCharsets.UTF_8);
        }
    }

    private static String manifestVersion(ZipFile z) throws IOException {
        String m = entry(z, "META-INF/MANIFEST.MF");
        Matcher x = Pattern.compile("(?m)^Implementation-Version: (.+)$").matcher(m == null ? "" : m);
        return x.find() ? x.group(1).strip() : "";
    }

    /** Значение ключа из раздела [[mods]]; полный разбор TOML здесь не нужен. */
    static String toml(String text, String key, String def) {
        int from = text.indexOf("[[mods]]");
        String part = from < 0 ? text : text.substring(from + 8);
        Matcher next = Pattern.compile("(?m)^\\s*\\[").matcher(part);
        if (next.find()) part = part.substring(0, next.start());
        Matcher m = Pattern.compile("(?m)^\\s*" + key + "\\s*=\\s*(?:'''([\\s\\S]*?)'''|\"\"\"([\\s\\S]*?)\"\"\"|\"((?:\\\\.|[^\"\\\\])*)\"|'([^']*)')").matcher(part);
        if (!m.find()) return def;
        for (int i = 1; i <= 4; i++) if (m.group(i) != null) return i == 3 ? m.group(i).replace("\\\"", "\"").replace("\\n", "\n").replace("\\\\", "\\") : m.group(i);
        return def;
    }

    public static Path toggle(Item i) throws IOException {
        String n = i.file.getFileName().toString();
        Path to = i.file.resolveSibling(i.enabled ? n + OFF : n.substring(0, n.length() - OFF.length()));
        if (Files.exists(to)) throw new IOException(t("Рядом уже есть файл {0}", to.getFileName()));
        return Files.move(i.file, to);
    }

    /** Кладёт выбранные файлы в сборку, возвращает число добавленных. */
    public static int add(Instance in, Map<Kind, List<File>> files, Job job) throws IOException {
        Map<Path, Path> r = new LinkedHashMap<>();
        for (var e : files.entrySet()) for (File f : e.getValue()) {
            Path to = e.getKey().dir(in).resolve(f.getName());
            if (!f.isFile() || !f.getName().toLowerCase(Locale.ROOT).endsWith(e.getKey().ext) || Files.exists(to) && Files.isSameFile(f.toPath(), to)) continue;
            r.put(f.toPath(), to);
        }
        if (!r.isEmpty()) Guard.copy(in, r, job);
        return r.size();
    }

    public static void delete(Path p) throws IOException {
        if (!Instance.trash(p)) FileUtil.deleteTree(p);
    }
}
