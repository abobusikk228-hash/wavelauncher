package wave.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.*;

/** Местный сервер вместо Modrinth и моды, собранные на ходу. */
final class FakeModrinth implements AutoCloseable {
    final FakeServer server;
    /** Всё, что «лежит на сайте»: по проекту и по хешу файла. */
    private final Map<String, List<String>> pages = new LinkedHashMap<>();
    private final Map<String, String> hashes = new LinkedHashMap<>();
    private int made;

    FakeModrinth() {
        try {
            server = new FakeServer();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        System.setProperty("wave.modrinth", server.url);
        clear();
    }

    void clear() {
        for (String id : pages.keySet()) for (String name : List.of(id.substring(1), id)) {
            server.reply("/project/" + name, "404|{}");
            server.reply("/project/" + name + "/version", "404|{}");
        }
        pages.clear();
        hashes.clear();
        server.reply("/version_files", "200|{}");
    }

    /**
     * Выкладывает файл; новые версии нужно выкладывать раньше старых, как в настоящем ответе.
     * needs: имена проектов, без которых мод не работает.
     */
    void publish(String slug, String version, byte[] body, String mc, String loader, boolean spoiled, Instance in, String... needs) {
        String file = slug + "-" + version + ".jar", sha = HexFormat.of().formatHex(sha1(body)), id = "P" + slug;
        String v = "{\"id\":\"v" + ++made + "\",\"project_id\":\"" + id + "\",\"version_number\":\"" + version + "\",\"version_type\":\"release\",\"date_published\":\"2026-01-01T00:00:00Z\",\"dependencies\":["
                + Arrays.stream(needs).map(n -> "{\"project_id\":\"P" + n + "\",\"dependency_type\":\"required\"}").collect(Collectors.joining(",")) + "],"
                + "\"game_versions\":[\"" + mc + "\"],\"loaders\":[\"" + loader + "\"],\"files\":[{\"primary\":true,\"filename\":\"" + file + "\",\"url\":\"" + server.url + "/files/" + file + "\",\"size\":" + body.length + ",\"hashes\":{\"sha1\":\"" + sha + "\"}}]}";
        server.file("/files/" + file, spoiled ? new byte[body.length] : body);
        hashes.put(sha, v);
        server.reply("/version_files", "200|{" + hashes.entrySet().stream().map(e -> "\"" + e.getKey() + "\":" + e.getValue()).collect(Collectors.joining(",")) + "}");
        List<String> page = pages.computeIfAbsent(id, k -> new ArrayList<>());
        if (mc.equals(in.mc) && loader.equals(in.loader().id)) page.add(v);
        for (String name : List.of(slug, id)) {
            server.reply("/project/" + name, "200|{\"id\":\"" + id + "\",\"title\":\"" + slug + "\",\"project_type\":\"mod\"}");
            server.reply("/project/" + name + "/version", "200|[" + String.join(",", page) + "]");
        }
    }

    static byte[] jar(Map<String, byte[]> files) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var z = new ZipOutputStream(out)) {
            for (var e : files.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
            }
        }
        return out.toByteArray();
    }

    /** relations: например, "depends":{"sodium":"0.6.x"}. */
    static byte[] fabric(String id, String version, String relations) throws IOException {
        String json = "{\"schemaVersion\":1,\"id\":\"" + id + "\",\"version\":\"" + version + "\",\"name\":\"" + Character.toUpperCase(id.charAt(0)) + id.substring(1) + "\"" + (relations.isEmpty() ? "" : "," + relations) + "}";
        return jar(Map.of("fabric.mod.json", json.getBytes(StandardCharsets.UTF_8), "demo/" + id + "/Main.class", new byte[]{1}));
    }

    static byte[] forge(String id, String version, String dependencies) throws IOException {
        String toml = "modLoader=\"javafml\"\nloaderVersion=\"[47,)\"\nlicense=\"MIT\"\n[[mods]]\nmodId=\"" + id + "\"\nversion=\"" + version + "\"\ndisplayName=\"" + id + "\"\n" + dependencies;
        return jar(Map.of("META-INF/mods.toml", toml.getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] sha1(byte[] b) {
        try {
            return java.security.MessageDigest.getInstance("SHA-1").digest(b);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    @Override public void close() {
        server.close();
    }
}
