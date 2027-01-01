package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Короткие помощники для чтения и записи JSON. */
public final class Json {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private Json() {}

    public static JsonElement parse(String text) throws IOException {
        try {
            return JsonParser.parseString(text);
        } catch (JsonParseException e) {
            throw new IOException(t("Повреждённый JSON: {0}", e.getMessage()), e);
        }
    }

    public static JsonObject read(Path file) throws IOException {
        JsonElement e = parse(Files.readString(file, StandardCharsets.UTF_8));
        if (!e.isJsonObject()) throw new IOException(t("Файл {0} пустой или повреждён", file.getFileName()));
        return e.getAsJsonObject();
    }

    /** Пишет через временный файл и ждёт, пока он окажется на диске: иначе после сбоя питания JSON был бы пустым. */
    public static void write(Path file, Object value) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        ByteBuffer text = StandardCharsets.UTF_8.encode(GSON.toJson(value));
        try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            while (text.hasRemaining()) out.write(text);
            out.force(true);
        }
        FileUtil.moveOver(tmp, file);
    }

    public static String str(JsonObject o, String key) {
        return str(o, key, null);
    }

    public static String str(JsonObject o, String key, String def) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : def;
    }

    public static long num(JsonObject o, String key, long def) {
        JsonElement e = o == null ? null : o.get(key);
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsLong() : def;
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    public static boolean bool(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsBoolean();
    }

    public static JsonObject obj(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    public static JsonArray arr(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }
}
