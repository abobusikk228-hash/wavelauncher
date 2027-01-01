package wave.core;

import com.google.gson.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.*;
import java.util.zip.*;

/** Что мод рассказывает о себе загрузчику: кто он, что ему нужно и с чем он не уживается. */
public final class ModInfo {
    /**
     * Требование к моду id. breaks переворачивает его: такой версии рядом быть не должно. optional: только если мод стоит.
     * part: класс, который обязан быть в моде; так выглядит требование, о котором стало известно из падения игры.
     */
    public record Need(String id, VersionRule rule, boolean breaks, boolean optional, String part) {
        Need(String id, VersionRule rule, boolean breaks, boolean optional) {
            this(id, rule, breaks, optional, null);
        }
    }

    /** Мод внутри файла: в одном файле их бывает несколько. version равна null, если узнать её нельзя. */
    public static final class Unit {
        public final String id, version;
        /** Другие имена, под которыми мод выступает. */
        public final Set<String> also;
        final List<Need> needs = new ArrayList<>();
        /** В какой мод вложен; null, если лежит в файле сам по себе. */
        Unit parent;

        Unit(String id, String version, Set<String> also) {
            this.id = id;
            this.version = version;
            this.also = also;
        }

        boolean is(String x) {
            return id.equals(x) || also.contains(x);
        }
    }

    public final Path file;
    /** Как мод называется, а если он о себе ничего не пишет, имя файла. */
    public String name;
    /** Моды самого файла, первый главный. Пусто, если для этой сборки он не описан. */
    public final List<Unit> units = new ArrayList<>();
    /** Моды, вложенные в файл. */
    public final List<Unit> nested = new ArrayList<>();
    /** Для каких загрузчиков в файле есть описание. */
    public final Set<Loader> loaders = EnumSet.noneOf(Loader.class);
    /** Имена, которые мод, возможно, тоже занимает: наверняка это знает только он сам. */
    final Set<String> maybe = new HashSet<>();
    /** Мод только для сервера: в игре он не включается. */
    public boolean serverOnly;
    public boolean broken;

    private ModInfo(Path file) {
        this.file = file;
        String n = file.getFileName().toString();
        name = n.replaceFirst("(?i)\\.(jar|zip)(\\.disabled)?$", "");
    }

    /** Требования всех модов файла, без вложенных. */
    public List<Need> needs() {
        return units.stream().flatMap(u -> u.needs.stream()).toList();
    }

    public String id() {
        return units.isEmpty() ? null : units.get(0).id;
    }

    public String version() {
        return units.isEmpty() ? null : units.get(0).version;
    }

    /** Версия для показа, без хвоста вроде +mc1.21.1. */
    public String shortVersion() {
        return version() == null ? "" : version().replaceFirst("\\+.*", "");
    }

    @Override public String toString() {
        return (name + " " + shortVersion()).strip();
    }

    private interface Zip {
        byte[] get(String name) throws IOException;

        /** Все файлы с таким окончанием. */
        List<String> names(String end);

        default String text(String name) throws IOException {
            byte[] b = get(name);
            return b == null ? null : new String(b, StandardCharsets.UTF_8);
        }
    }

    private static final Map<String, ModInfo> CACHE = new ConcurrentHashMap<>();

    /** Моды из папки сборки; off выбирает выключенные вместо включённых. */
    public static List<ModInfo> list(Instance in, boolean off) throws IOException {
        Path dir = Content.Kind.MODS.dir(in);
        boolean old = in.loader() == Loader.FORGE && legacy(in.mc);
        List<Path> files = new ArrayList<>();
        // Старый Forge заглядывает и в папку с номером версии, и в архивы zip
        for (Path d : old ? List.of(dir, dir.resolve(in.mc)) : List.of(dir)) if (Files.isDirectory(d)) try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
            for (Path p : ds) if (p.toString().toLowerCase(Locale.ROOT).matches((old ? ".*\\.(jar|zip)" : ".*\\.jar") + (off ? "\\.disabled" : "")) && Files.isRegularFile(p)) files.add(p);
        }
        List<ModInfo> r;
        try {
            r = new ArrayList<>(files.parallelStream().map(p -> {
                try {
                    return read(p, in.loader(), in.mc);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).toList());
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        r.sort(Comparator.comparing(m -> m.name.toLowerCase(Locale.ROOT)));
        return r;
    }

    public static ModInfo read(Path file, Loader loader, String mc) throws IOException {
        String key = file + "|" + Files.size(file) + "|" + Files.getLastModifiedTime(file).toMillis() + "|" + loader + "|" + mc;
        ModInfo known = CACHE.get(key);
        if (known != null) return known;
        ModInfo m = new ModInfo(file);
        try (ZipFile z = new ZipFile(file.toFile())) {
            m.parse(new Zip() {
                @Override public byte[] get(String name) throws IOException {
                    ZipEntry e = z.getEntry(name);
                    if (e == null) return null;
                    try (InputStream s = z.getInputStream(e)) {
                        return s.readAllBytes();
                    }
                }

                @Override public List<String> names(String end) {
                    return z.stream().map(ZipEntry::getName).filter(n -> n.endsWith(end)).toList();
                }
            }, loader, mc, 0);
        } catch (ZipException e) {
            m.broken = true;
        } catch (IOException | RuntimeException e) {
            // Описание с ошибкой: загрузчик, возможно, разберёт его сам, поэтому молчим
            m.units.clear();
            m.nested.clear();
            m.loaders.clear();
        }
        CACHE.put(key, m);
        return m;
    }

    private void parse(Zip z, Loader loader, String mc, int depth) throws IOException {
        String fabric = z.text("fabric.mod.json"), quilt = z.text("quilt.mod.json"), neo = z.text("META-INF/neoforge.mods.toml"), forge = z.text("META-INF/mods.toml");
        byte[] old = z.get("mcmod.info");
        if (fabric != null) loaders.add(Loader.FABRIC);
        if (quilt != null) loaders.add(Loader.QUILT);
        if (neo != null) loaders.add(Loader.NEOFORGE);
        if (forge != null || old != null) loaders.add(Loader.FORGE);
        switch (loader) {
            case FABRIC -> {
                if (fabric != null) fabric(z, fabric, loader, mc, depth);
            }
            case QUILT -> {
                if (quilt != null) quilt(z, quilt, loader, mc, depth);
                else if (fabric != null) fabric(z, fabric, loader, mc, depth);
            }
            // Своё имя файла описания NeoForge завёл в 1.20.5, до этого у него было общее с Forge
            case NEOFORGE -> {
                String t = neo != null ? neo : VersionOrder.compare(mc, "1.20.5") < 0 ? forge : null;
                if (t != null) toml(z, t, loader);
                jarJar(z, loader, mc, depth);
            }
            case FORGE -> {
                if (legacy(mc)) {
                    if (old != null) try {
                        mcmod(new String(old, StandardCharsets.UTF_8));
                    } catch (IOException | RuntimeException e) {
                        units.clear();
                    }
                    annotations(z);
                    nested(z, z.names(".jar").stream().filter(n -> n.startsWith("META-INF/libraries/")).toList(), loader, mc, depth);
                } else {
                    if (forge != null) toml(z, forge, loader);
                    jarJar(z, loader, mc, depth);
                }
            }
            default -> { }
        }
        // Чужой мод хотя бы назовём по-человечески
        if (units.isEmpty() && depth == 0) foreign(fabric, quilt, neo != null ? neo : forge, old);
    }

    /** До 1.13 Forge был другим: описание в mcmod.info, а требования спрятаны в коде мода. */
    static boolean legacy(String mc) {
        return VersionOrder.compare(mc, "1.13") < 0;
    }

    // ---------- Fabric и Quilt ----------

    private void fabric(Zip z, String text, Loader loader, String mc, int depth) throws IOException {
        JsonObject o = Json.parse(text).getAsJsonObject();
        String id = Json.str(o, "id");
        if (id == null) return;
        if (depth == 0) name = Json.str(o, "name", id);
        serverOnly = "server".equals(Json.str(o, "environment"));
        Set<String> also = new HashSet<>();
        for (JsonElement e : Json.arr(o, "provides")) also.add(e.getAsString());
        Unit unit = new Unit(id, Json.str(o, "version"), also);
        units.add(unit);
        for (String kind : new String[]{"depends", "breaks"}) {
            JsonObject d = Json.obj(o, kind);
            if (d != null) for (var e : d.entrySet()) unit.needs.add(new Need(e.getKey(), VersionRule.fabric(e.getValue()), kind.equals("breaks"), false));
        }
        List<String> jars = new ArrayList<>();
        for (JsonElement e : Json.arr(o, "jars")) jars.add(Json.str(e.getAsJsonObject(), "file"));
        nested(z, jars, loader, mc, depth);
    }

    private void quilt(Zip z, String text, Loader loader, String mc, int depth) throws IOException {
        JsonObject q = Json.obj(Json.parse(text).getAsJsonObject(), "quilt_loader");
        String id = Json.str(q, "id");
        if (id == null) return;
        if (depth == 0) name = Json.str(Json.obj(q, "metadata"), "name", id);
        serverOnly = "dedicated_server".equals(Json.str(Json.obj(Json.parse(text).getAsJsonObject(), "minecraft"), "environment"));
        Set<String> also = new HashSet<>();
        for (JsonElement e : Json.arr(q, "provides")) also.add(e.isJsonPrimitive() ? e.getAsString() : Json.str(e.getAsJsonObject(), "id"));
        Unit unit = new Unit(id, Json.str(q, "version"), also);
        units.add(unit);
        for (String kind : new String[]{"depends", "breaks"})
            for (JsonElement e : Json.arr(q, kind)) {
                JsonObject d = e.isJsonObject() ? e.getAsJsonObject() : null;
                String dep = d == null ? e.isJsonPrimitive() ? e.getAsString() : null : Json.str(d, "id");
                // Сложные условия (или-или, unless) оставляем самому Quilt
                if (dep == null || d != null && (d.has("unless") || Json.bool(d, "optional"))) continue;
                JsonElement v = d == null ? null : d.get("versions");
                boolean plain = v == null || v.isJsonPrimitive() && v.getAsString().matches("[<>=~^*].*");
                if (!plain && kind.equals("breaks")) continue;
                unit.needs.add(new Need(dep.substring(dep.indexOf(':') + 1), plain ? VersionRule.fabric(v) : VersionRule.ANY, kind.equals("breaks"), false));
            }
        List<String> jars = new ArrayList<>();
        for (JsonElement e : Json.arr(q, "jars")) jars.add(e.getAsString());
        nested(z, jars, loader, mc, depth);
    }

    private void nested(Zip z, List<String> jars, Loader loader, String mc, int depth) throws IOException {
        if (depth > 3) return;
        List<Unit> wrapped = new ArrayList<>();
        for (String path : jars) {
            byte[] jar = path == null ? null : z.get(path);
            if (jar == null) continue;
            // Вложенный файл читается только подряд, поэтому сразу берём из него всё, что может пригодиться
            Map<String, byte[]> files = new HashMap<>();
            try (ZipInputStream s = new ZipInputStream(new ByteArrayInputStream(jar))) {
                for (ZipEntry e; (e = s.getNextEntry()) != null; ) {
                    String n = e.getName();
                    if (loader == Loader.FORGE && legacy(mc) && n.endsWith(".class") || n.equals("mcmod.info") || n.endsWith(".mod.json") || n.endsWith(".toml") || n.endsWith(".jar") || n.equals("META-INF/MANIFEST.MF") || n.equals("META-INF/jarjar/metadata.json")) files.put(n, s.readAllBytes());
                }
            }
            ModInfo m = new ModInfo(Path.of("nested.jar"));
            try {
                m.parse(new Zip() {
                    @Override public byte[] get(String name) {
                        return files.get(name);
                    }

                    @Override public List<String> names(String end) {
                        return files.keySet().stream().filter(n -> n.endsWith(end)).toList();
                    }
                }, loader, mc, depth + 1);
                maybe.addAll(m.maybe);
            } catch (IOException | RuntimeException e) {
                continue;
            }
            if (loader == Loader.FORGE || loader == Loader.NEOFORGE) {
                // Файл без своего описания служит упаковкой: мод лежит внутри него
                if (units.isEmpty() && !m.units.isEmpty()) name = m.name;
                (units.isEmpty() ? wrapped : nested).addAll(m.units);
            } else {
                for (Unit u : m.units) u.parent = units.get(0);
                nested.addAll(m.units);
            }
            nested.addAll(m.nested);
        }
        units.addAll(wrapped);
    }

    // ---------- Forge и NeoForge ----------

    private record Section(String name, Map<String, String> values) {}

    /** Разделы TOML с простыми значениями: списки и таблицы в одну строку описаниям модов не нужны. */
    private static List<Section> sections(String text) {
        List<Section> r = new ArrayList<>();
        Section now = new Section("", new HashMap<>());
        r.add(now);
        Matcher m = Pattern.compile("(?m)^[ \\t]*(?:\\[\\[?[ \\t]*([^\\]\\r\\n]+?)[ \\t]*\\]\\]?|([\\w.-]+)[ \\t]*=[ \\t]*(?:'''([\\s\\S]*?)'''|\"\"\"([\\s\\S]*?)\"\"\"|\"((?:\\\\.|[^\"\\\\\\n])*)\"|'([^'\\n]*)'|([^\\s#]+)))").matcher(text);
        while (m.find()) {
            if (m.group(1) != null) {
                r.add(now = new Section(m.group(1).replaceAll("[\"'\\s]", ""), new HashMap<>()));
                continue;
            }
            for (int i = 3; i <= 7; i++) if (m.group(i) != null) now.values.putIfAbsent(m.group(2), m.group(i).replace("\\\"", "\""));
        }
        return r;
    }

    private void toml(Zip z, String text, Loader loader) throws IOException {
        List<Section> all = sections(text);
        for (Section s : all) {
            if (!s.name.equals("mods") || s.values.get("modId") == null) continue;
            String v = s.values.get("version");
            if (v == null || v.contains("${")) v = manifest(z);
            if (units.isEmpty()) name = s.values.getOrDefault("displayName", s.values.get("modId")).replaceAll("§.", "");
            units.add(new Unit(s.values.get("modId"), v, Set.of()));
        }
        for (Section s : all) {
            String id = s.values.get("modId"), side = s.values.getOrDefault("side", "BOTH"), type = s.values.get("type");
            if (id == null || !s.name.startsWith("dependencies.") || side.equalsIgnoreCase("SERVER")) continue;
            String owner = s.name.substring(13);
            Unit unit = units.stream().filter(u -> u.id.equals(owner)).findFirst().orElse(null);
            if (unit == null) continue;
            if (type == null || loader == Loader.FORGE) type = "false".equals(s.values.get("mandatory")) ? "optional" : "required";
            type = type.toLowerCase(Locale.ROOT);
            if (type.equals("discouraged")) continue;
            unit.needs.add(new Need(id, VersionRule.maven(s.values.get("versionRange")), type.equals("incompatible"), type.equals("optional")));
        }
    }

    private void jarJar(Zip z, Loader loader, String mc, int depth) throws IOException {
        String jj = z.text("META-INF/jarjar/metadata.json");
        List<String> jars = new ArrayList<>();
        if (jj != null) for (JsonElement e : Json.arr(Json.parse(jj).getAsJsonObject(), "jars")) jars.add(Json.str(e.getAsJsonObject(), "path"));
        nested(z, jars, loader, mc, depth);
    }

    private void annotations(Zip z) throws IOException {
        OldForge found = new OldForge();
        for (String n : z.names(".class")) try {
            found.read(z.get(n));
        } catch (IOException | RuntimeException e) {
            // Класс новее или испорчен: для требований мода он не важен
        }
        maybe.addAll(found.maybe);
        for (Map<String, String> v : found.mods) {
            String id = v.get("modid"), version = v.get("version");
            Unit info = units.stream().filter(u -> u.id.equals(id)).findFirst().orElse(null);
            if (units.isEmpty() && v.get("name") != null && !v.get("name").isBlank()) name = v.get("name");
            if (version == null || version.isBlank() || version.matches(".*[@$%].*")) version = info == null ? null : info.version;
            Unit u = new Unit(id, version, Set.of());
            u.needs.addAll(OldForge.needs(v.get("dependencies")));
            String game = v.get("acceptedMinecraftVersions");
            // Моды для 1.12 и 1.12.1 Forge 1.12.2 принимает тоже
            if (game != null && game.matches("\\[1\\.12(\\.1)?(,1\\.12\\.1)?]")) game = "[1.12,1.12.2]";
            if (game != null) u.needs.add(new Need("minecraft", VersionRule.maven(game), false, false));
            if (info != null) units.set(units.indexOf(info), u);
            else units.add(u);
            if ("1".equals(v.get("serverSideOnly")) && found.mods.size() == 1) serverOnly = true;
        }
    }

    /** Есть ли в файле этот класс; через решётку можно указать имя поля или метода. */
    boolean has(String part) {
        String[] p = part.split("#");
        try (ZipFile z = new ZipFile(file.toFile())) {
            ZipEntry e = z.getEntry(p[0]);
            if (e != null) try (InputStream s = z.getInputStream(e)) {
                return p.length == 1 || new String(s.readAllBytes(), StandardCharsets.ISO_8859_1).contains(p[1]);
            }
            for (ZipEntry j : Collections.list(z.entries())) if (j.getName().endsWith(".jar")) try (ZipInputStream s = new ZipInputStream(z.getInputStream(j))) {
                for (ZipEntry x; (x = s.getNextEntry()) != null; )
                    if (x.getName().equals(p[0])) return p.length == 1 || new String(s.readAllBytes(), StandardCharsets.ISO_8859_1).contains(p[1]);
            }
        } catch (IOException e) {
            // Не прочитать: пусть решает загрузчик
        }
        return false;
    }

    private static String manifest(Zip z) throws IOException {
        String m = z.text("META-INF/MANIFEST.MF");
        Matcher x = Pattern.compile("(?m)^Implementation-Version: (.+)$").matcher(m == null ? "" : m);
        return x.find() ? x.group(1).strip() : null;
    }

    private void mcmod(String text) throws IOException {
        JsonElement e = Json.parse(text);
        for (JsonElement x : e.isJsonArray() ? e.getAsJsonArray() : Json.arr(e.getAsJsonObject(), "modList")) {
            JsonObject o = x.getAsJsonObject();
            String id = Json.str(o, "modid"), v = Json.str(o, "version");
            if (id == null) continue;
            if (units.isEmpty()) name = Json.str(o, "name", id);
            units.add(new Unit(id, v == null || v.contains("$") || v.contains("@") ? null : v, Set.of()));
        }
    }

    private void foreign(String fabric, String quilt, String toml, byte[] old) throws IOException {
        if (fabric != null) name = Json.str(Json.parse(fabric).getAsJsonObject(), "name", name);
        else if (quilt != null) name = Json.str(Json.obj(Json.obj(Json.parse(quilt).getAsJsonObject(), "quilt_loader"), "metadata"), "name", name);
        else if (toml != null) for (Section s : sections(toml)) {
            if (s.name.equals("mods") && s.values.containsKey("displayName")) name = s.values.get("displayName");
        } else if (old != null) {
            mcmod(new String(old, StandardCharsets.UTF_8));
            units.clear();
        }
    }
}
