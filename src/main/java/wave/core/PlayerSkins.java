package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/**
 * Скины игроков по нику. Сама игра передаёт скин только через сервер с проверкой лицензии, а остальные лаунчеры
 * хранят его каждый у себя. Поэтому спрашиваем по очереди везде, где скин может лежать.
 */
public final class PlayerSkins {
    public enum Source {
        // Адреса можно подменить свойствами: так поиск проверяется на местном сервере
        ELY("Ely.by", "ely.by", System.getProperty("wave.ely.skins", "https://skinsystem.ely.by")),
        TLAUNCHER("TLauncher", "tlauncher.org", System.getProperty("wave.tlauncher.skins", "https://auth.tlauncher.org/skin/profile/texture/login")),
        MOJANG("Minecraft", "textures.minecraft.net", System.getProperty("wave.mojang.ids", "https://api.mojang.com/users/profiles/minecraft"));

        public final String title;
        private final String images, api;

        Source(String title, String images, String api) {
            this.title = title;
            this.images = images;
            this.api = api;
        }

        /** Адрес картинки; null, если она лежит не у самой службы: чужим адресам из ответа не верим. */
        private String image(String url) {
            if (api.startsWith("https:")) url = url.replaceFirst("^http://", "https://");
            String host = Net.host(url).toLowerCase(Locale.ROOT);
            boolean own = host.equals(images) || host.endsWith("." + images) || host.equals(Net.host(api));
            return own && url.startsWith(api.substring(0, api.indexOf(':') + 3)) ? url : null;
        }

        public static Source of(String name) {
            for (Source s : values()) if (s.name().equals(name)) return s;
            return ELY;
        }
    }

    /** Картинка уже в том размере, который понимает игра. url: где она лежит. */
    public record Found(Source from, byte[] png, boolean slim, String url) {
        /** Точки картинки, чтобы нарисовать человечка. */
        public int[] picture() throws IOException {
            return Skin.read(png).pixels();
        }
    }

    private record Key(Source from, String nick) {}

    private record Entry(Found found, long at) {}

    private static final String PROFILES = System.getProperty("wave.mojang.profiles", "https://sessionserver.mojang.com/session/minecraft/profile");
    private static final long KEEP = TimeUnit.MINUTES.toMillis(10), REST = TimeUnit.MINUTES.toMillis(2), PAUSE = TimeUnit.SECONDS.toMillis(15);
    private static final Map<Key, CompletableFuture<Entry>> KNOWN = new ConcurrentHashMap<>();
    /** До какого времени не трогать службу, которая не отвечает: иначе каждый новый игрок ждал бы её заново. */
    private static final Map<Source, Long> RESTING = new ConcurrentHashMap<>();
    private static final Semaphore ROOM = new Semaphore(8);

    private PlayerSkins() {}

    static boolean valid(String nick) {
        return nick.matches("[A-Za-z0-9_]{2,16}");
    }

    /** Скин для игры: первый, который нашёлся. null, если его нигде нет. */
    static Found find(String nick, Source first) {
        if (!valid(nick)) return null;
        List<Source> order = new ArrayList<>(List.of(Source.values()));
        order.remove(first);
        order.add(0, first);
        for (Source s : order) {
            if (RESTING.getOrDefault(s, 0L) > System.currentTimeMillis()) continue;
            try {
                Found f = ask(s, nick, KEEP);
                if (f != null) return f;
            } catch (IOException e) {
                // Не ответила эта служба, ответит следующая
                RESTING.put(s, System.currentTimeMillis() + (e instanceof Net.HttpError ? PAUSE : REST));
            }
        }
        return null;
    }

    /** Забыть, что нашлось раньше: перед игрой свой скин могли сменить. */
    static void forget(String nick) {
        for (Source s : Source.values()) KNOWN.remove(new Key(s, nick.toLowerCase(Locale.ROOT)));
    }

    /** Свежий ответ одной службы, чтобы показать человеку, что в ней лежит. null, если скина там нет. */
    public static Found look(Source from, String nick) throws IOException {
        Found f = ask(from, nick, 0);
        RESTING.remove(from);
        return f;
    }

    private static Found ask(Source from, String nick, long keep) throws IOException {
        Key key = new Key(from, nick.toLowerCase(Locale.ROOT));
        CompletableFuture<Entry> mine = new CompletableFuture<>();
        CompletableFuture<Entry> f = KNOWN.compute(key, (k, old) ->
                old == null || old.isDone() && (old.isCompletedExceptionally() || System.currentTimeMillis() - old.join().at >= keep) ? mine : old);
        if (f == mine) {
            try {
                ROOM.acquire();
                try {
                    mine.complete(new Entry(patiently(from, nick), System.currentTimeMillis()));
                } finally {
                    ROOM.release();
                }
            } catch (IOException | RuntimeException e) {
                mine.completeExceptionally(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                mine.completeExceptionally(e);
            }
        }
        try {
            return f.get().found;
        } catch (ExecutionException e) {
            throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    /** Связь иногда рвётся на ровном месте, а Ely.by изредка отвечает ошибкой 500. Если это случилось быстро, пробуем ещё. */
    private static Found patiently(Source from, String nick) throws IOException, InterruptedException {
        long start = System.nanoTime();
        for (int attempt = 1; ; attempt++) {
            try {
                return load(from, nick);
            } catch (IOException e) {
                boolean passing = !(e instanceof Net.HttpError h) || h.code >= 500;
                if (!passing || attempt == 3 || System.nanoTime() - start > TimeUnit.SECONDS.toNanos(3)) throw e;
            }
            Thread.sleep(250L * attempt);
        }
    }

    private static Found load(Source from, String nick) throws IOException {
        JsonObject textures = switch (from) {
            case ELY -> json(from.api + "/textures/" + nick);
            case TLAUNCHER -> json(from.api + "/" + nick);
            case MOJANG -> mojang(json(from.api + "/" + nick));
        };
        JsonObject skin = Json.obj(textures, "SKIN");
        String said = Json.str(skin, "url");
        if (said == null || said.isBlank()) return null;
        String url = from.image(said);
        if (url == null) throw odd(from.title);
        byte[] png = bytes(url, 2 << 20);
        try {
            return png == null ? null : new Found(from, Skin.fit(png), "slim".equals(Json.str(Json.obj(skin, "metadata"), "model")), url);
        } catch (IOException e) {
            // Картинка есть, но игра её не поймёт: всё равно что нет
            return null;
        }
    }

    /** У Mojang по нику узнают номер игрока, а по номеру его профиль. */
    private static JsonObject mojang(JsonObject who) throws IOException {
        String id = Json.str(who, "id");
        JsonObject profile = id == null ? null : json(PROFILES + "/" + id);
        for (JsonElement p : Json.arr(profile, "properties")) if (p instanceof JsonObject o && "textures".equals(Json.str(o, "name"))) try {
            return Json.parse(new String(Base64.getDecoder().decode(Json.str(o, "value", "")), StandardCharsets.UTF_8)) instanceof JsonObject t ? Json.obj(t, "textures") : null;
        } catch (IllegalArgumentException e) {
            throw odd("Minecraft");
        }
        return null;
    }

    private static IOException odd(String who) {
        return new IOException(t("{0} ответил не так, как ожидалось.", who));
    }

    /** null, если такого у службы нет. */
    private static byte[] bytes(String url, int max) throws IOException {
        try {
            return Net.quick(url, max);
        } catch (Net.HttpError e) {
            if (e.code == 404 || e.code == 400 || e.code == 410) return null;
            throw e;
        }
    }

    private static JsonObject json(String url) throws IOException {
        byte[] b = bytes(url, 1 << 18);
        String text = b == null ? "" : new String(b, StandardCharsets.UTF_8);
        return text.isBlank() ? null : Json.parse(text) instanceof JsonObject o ? o : null;
    }
}
