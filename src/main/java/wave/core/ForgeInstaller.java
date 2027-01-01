package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.regex.*;
import java.util.zip.*;

/** Делает то же, что установщик Forge и NeoForge, но без его окна. */
final class ForgeInstaller {
    private final Path installer;
    private final String mc, title;
    private final Job job;

    ForgeInstaller(Path installer, String mc, String title, Job job) {
        this.installer = installer;
        this.mc = mc;
        this.title = title;
        this.job = job;
    }

    JsonObject install() throws IOException {
        JsonObject profile = Json.parse(entry("install_profile.json")).getAsJsonObject();
        return profile.has("versionInfo") ? old(profile) : modern(profile);
    }

    private String entry(String name) throws IOException {
        try (ZipFile z = new ZipFile(installer.toFile())) {
            ZipEntry e = z.getEntry(name.startsWith("/") ? name.substring(1) : name);
            if (e == null) throw new IOException(t("В установщике {0} нет файла {1}", title, name));
            try (InputStream in = z.getInputStream(e)) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
    }

    /** Forge до 1.12.2: сам Forge лежит в установщике одним файлом. */
    private JsonObject old(JsonObject profile) throws IOException {
        JsonObject install = Json.obj(profile, "install");
        Path target = Libraries.local(Json.str(install, "path"));
        Files.createDirectories(target.getParent());
        try (ZipFile z = new ZipFile(installer.toFile())) {
            ZipEntry e = z.getEntry(Json.str(install, "filePath"));
            if (e == null) throw new IOException(t("В установщике нет файла Forge"));
            try (InputStream in = z.getInputStream(e)) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        JsonObject version = Json.obj(profile, "versionInfo");
        for (JsonElement e : Json.arr(version, "libraries")) {
            JsonObject lib = e.getAsJsonObject();
            if (!Json.str(install, "path").equals(Json.str(lib, "name"))) continue;
            // Уже лежит на месте, скачивать не нужно
            JsonObject artifact = new JsonObject(), downloads = new JsonObject();
            artifact.addProperty("url", "");
            artifact.addProperty("path", Libraries.mavenPath(Json.str(lib, "name")));
            downloads.add("artifact", artifact);
            lib.add("downloads", downloads);
        }
        Matcher build = Pattern.compile("\\.(\\d{3,4})(-|$)").matcher(Json.str(install, "path"));
        if (VersionOrder.compare(mc, "1.6.4") >= 0 && build.find() && Integer.parseInt(build.group(1)) < 1345) version.addProperty(GameLauncher.JAVA_FIX, true);
        return version;
    }

    private JsonObject modern(JsonObject profile) throws IOException {
        JsonObject version = Json.parse(entry(Json.str(profile, "json", "/version.json"))).getAsJsonObject();
        FileUtil.unzip(installer, "maven/", Dirs.LIBRARIES, n -> true);

        JsonObject game = Versions.describe(mc);
        Path jar = GameLauncher.clientJar(game, mc, job, false);
        List<Net.File> files = new ArrayList<>(Libraries.of(Json.arr(profile, "libraries")).files);
        files.addAll(Libraries.of(Json.arr(version, "libraries")).files);
        job.stage(t("Скачиваю части {0}", title));
        Net.downloadAll(files, job, false);

        JsonArray processors = Json.arr(profile, "processors");
        if (processors.isEmpty()) return version;
        Path java = JavaRuntimes.forVersion(game, job, false);
        Path work = Files.createTempDirectory(Dirs.CACHE, "forge");
        try {
            Map<String, String> data = data(profile, jar, work);
            int n = 0;
            for (JsonElement e : processors) {
                n++;
                JsonObject p = e.getAsJsonObject();
                JsonArray sides = Json.arr(p, "sides");
                if (p.has("sides") && !sides.contains(new JsonPrimitive("client"))) continue;
                job.stage(t("Собираю {0}: шаг {1} из {2}", title, n, processors.size()));
                run(p, data, java, work);
            }
        } finally {
            FileUtil.deleteTree(work);
        }
        return version;
    }

    private Map<String, String> data(JsonObject profile, Path jar, Path work) throws IOException {
        Map<String, String> r = new HashMap<>();
        JsonObject data = Json.obj(profile, "data");
        if (data != null) for (var e : data.entrySet()) {
            String v = Json.str(e.getValue().getAsJsonObject(), "client", "");
            if (v.startsWith("[")) v = Libraries.local(v.substring(1, v.length() - 1)).toString();
            else if (v.startsWith("'")) v = v.substring(1, v.length() - 1);
            else if (v.startsWith("/")) {
                Path out = FileUtil.inside(work, v.substring(1));
                Files.createDirectories(out.getParent());
                try (ZipFile z = new ZipFile(installer.toFile())) {
                    ZipEntry ze = z.getEntry(v.substring(1));
                    if (ze == null) throw new IOException(t("В установщике {0} нет файла {1}", title, v));
                    try (InputStream in = z.getInputStream(ze)) {
                        Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                v = out.toString();
            }
            r.put(e.getKey(), v);
        }
        r.put("SIDE", "client");
        r.put("MINECRAFT_JAR", jar.toString());
        r.put("MINECRAFT_VERSION", mc);
        r.put("ROOT", Dirs.ROOT.toString());
        r.put("INSTALLER", installer.toString());
        r.put("LIBRARY_DIR", Dirs.LIBRARIES.toString());
        return r;
    }

    private static String fill(String arg, Map<String, String> data) throws IOException {
        if (arg.startsWith("[") && arg.endsWith("]")) return Libraries.local(arg.substring(1, arg.length() - 1)).toString();
        for (var e : data.entrySet()) arg = arg.replace("{" + e.getKey() + "}", e.getValue());
        return arg.length() > 1 && arg.startsWith("'") && arg.endsWith("'") ? arg.substring(1, arg.length() - 1) : arg;
    }

    private static boolean outputsReady(JsonObject p, Map<String, String> data) throws IOException {
        JsonObject outputs = Json.obj(p, "outputs");
        if (outputs == null || outputs.size() == 0) return false;
        for (var e : outputs.entrySet()) {
            Path f = Path.of(fill(e.getKey(), data));
            if (!Files.isRegularFile(f) || !FileUtil.sha1(f).equalsIgnoreCase(fill(e.getValue().getAsString(), data))) return false;
        }
        return true;
    }

    /** Таблицу имён установщик качает сам и без повторов. Берём её по адресу из описания версии, с проверкой. */
    private boolean mappings(List<String> args) throws IOException {
        int out = args.indexOf("--output");
        if (!args.contains("DOWNLOAD_MOJMAPS") || out < 0 || args.contains("--sanitize")) return false;
        JsonObject m = Json.obj(Json.obj(Versions.describe(mc), "downloads"), "client_mappings");
        if (m == null) return false;
        Net.downloadAll(List.of(new Net.File(Json.str(m, "url"), Path.of(args.get(out + 1)), Json.str(m, "sha1"), Json.num(m, "size", 0))), job, true);
        return true;
    }

    private void run(JsonObject p, Map<String, String> data, Path java, Path work) throws IOException {
        if (outputsReady(p, data)) return;
        List<String> args = new ArrayList<>();
        for (JsonElement a : Json.arr(p, "args")) args.add(fill(a.getAsString(), data));
        if (mappings(args)) return;
        Path main = Libraries.local(Json.str(p, "jar"));
        List<String> cp = new ArrayList<>(List.of(main.toString()));
        for (JsonElement c : Json.arr(p, "classpath")) cp.add(Libraries.local(c.getAsString()).toString());
        String mainClass;
        try (JarFile j = new JarFile(main.toFile())) {
            mainClass = j.getManifest().getMainAttributes().getValue("Main-Class");
        }
        List<String> cmd = new ArrayList<>(List.of(java.toString(), "-cp", String.join(File.pathSeparator, cp), mainClass));
        cmd.addAll(args);

        Path log = work.resolve("processor.log");
        Process proc = new ProcessBuilder(cmd).directory(work.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            while (!proc.waitFor(200, TimeUnit.MILLISECONDS)) job.check();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException(t("прервано"));
        } finally {
            proc.destroy();
        }
        if (proc.exitValue() != 0) {
            String text = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
            List<String> lines = text.lines().toList();
            throw new IOException(t("Установка {0} не удалась на шаге {1}:\n{2}", title, main.getFileName(), String.join("\n", lines.subList(Math.max(0, lines.size() - 12), lines.size()))));
        }
        JsonObject outputs = Json.obj(p, "outputs");
        if (outputs != null && outputs.size() > 0 && !outputsReady(p, data))
            throw new IOException(t("Установка {0}: шаг {1} дал неверный результат", title, main.getFileName()));
    }
}
