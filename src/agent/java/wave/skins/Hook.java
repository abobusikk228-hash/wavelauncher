package wave.skins;

import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BinaryOperator;
import java.util.regex.Pattern;

/** Дополняет ответы игры о скинах. Классы игры видны только через отражение: версий много, а код один. */
public final class Hook {
    private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{2,16}");
    /** Дольше ответ не ждём: пусть лучше будет обычный скин. */
    private static final long WAIT = 25, KEEP = TimeUnit.MINUTES.toNanos(1);
    private static final Map<String, Answer> ANSWERS = new ConcurrentHashMap<>();
    /** Ники по записям, которые мы сами положили в профили. */
    private static final Map<String, String> ASKED = new ConcurrentHashMap<>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(8, r -> {
        Thread t = new Thread(r, "Wavelauncher skins");
        t.setDaemon(true);
        return t;
    });
    private static volatile String service;
    private static volatile UUID me;
    private static volatile boolean complained;

    private static final class Skin {
        final String url;
        final boolean slim;

        Skin(String url, boolean slim) {
            this.url = url;
            this.slim = slim;
        }
    }

    private static final class Answer {
        final CompletableFuture<Skin> skin = new CompletableFuture<>();
        final long at = System.nanoTime();
    }

    private Hook() {}

    static void start(String address, String id) {
        service = address;
        me = new UUID(Long.parseUnsignedLong(id.substring(0, 16), 16), Long.parseUnsignedLong(id.substring(16), 16));
    }

    static void failed(Throwable t) {
        if (complained) return;
        complained = true;
        System.err.println("[Wavelauncher] skins: " + t);
    }

    /** До 1.20.2: игра спрашивает картинки профиля. Ответ это таблица, и она пустая, если сервер скина не прислал. */
    public static final class Textures implements BinaryOperator<Object> {
        @Override public Object apply(Object found, Object profile) {
            try {
                if (!(found instanceof Map) || !((Map<?, ?>) found).isEmpty()) return found;
                String nick = nick(profile);
                if (nick == null) return found;
                // Головы в мире игра рисует прямо из главного потока, а ему ждать нельзя
                String thread = Thread.currentThread().getName();
                Skin s = get(nick, !thread.equals("Render thread") && !thread.equals("Client thread"));
                if (s == null) return found;
                ClassLoader game = profile.getClass().getClassLoader();
                Map<Object, Object> r = new HashMap<>();
                r.put(constant(Class.forName("com.mojang.authlib.minecraft.MinecraftProfileTexture$Type", true, game), "SKIN"),
                        texture(Class.forName("com.mojang.authlib.minecraft.MinecraftProfileTexture", true, game), s));
                return r;
            } catch (Throwable t) {
                failed(t);
                return found;
            }
        }
    }

    /** С 1.20.2 игра сначала берёт из профиля запись о скине. Здесь ждать нельзя, поэтому кладём в неё только ник. */
    public static final class Packed implements BinaryOperator<Object> {
        @Override public Object apply(Object found, Object profile) {
            try {
                String nick = found == null ? nick(profile) : null;
                if (nick == null) return found;
                String value = Base64.getEncoder().encodeToString(("{\"timestamp\":0,\"profileName\":\"" + nick + "\",\"textures\":{}}").getBytes(StandardCharsets.UTF_8));
                ASKED.put(value, nick);
                get(nick, false);
                return Class.forName("com.mojang.authlib.properties.Property", true, profile.getClass().getClassLoader())
                        .getConstructor(String.class, String.class).newInstance("textures", value);
            } catch (Throwable t) {
                failed(t);
                return found;
            }
        }
    }

    /** А потом в фоне разбирает эту запись: тут и подставляем скин. */
    public static final class Unpacked implements BinaryOperator<Object> {
        @Override public Object apply(Object found, Object property) {
            try {
                String nick = ASKED.get(String.valueOf(read(property, "value", "getValue")));
                Skin s = nick == null || found == null ? null : get(nick, true);
                if (s == null) return found;
                for (Constructor<?> c : found.getClass().getConstructors()) {
                    Class<?>[] p = c.getParameterTypes();
                    // Скин, плащ, крылья и подпись: чужой скин без подписи игра не покажет
                    if (p.length == 4) return c.newInstance(texture(p[0], s), null, null, constant(p[3], "SIGNED"));
                }
                return found;
            } catch (Throwable t) {
                failed(t);
                return found;
            }
        }
    }

    /** Ник, по которому искать скин; null, если это не игрок сервера без проверки лицензии. */
    private static String nick(Object profile) throws ReflectiveOperationException {
        if (profile == null) return null;
        Object id = read(profile, "id", "getId"), name = read(profile, "name", "getName");
        // Номера третьего вида сервер считает из ника сам, когда лицензию не проверяет
        boolean ours = id instanceof UUID && (((UUID) id).version() == 3 || id.equals(me));
        return ours && name instanceof String && NICK.matcher((String) name).matches() ? (String) name : null;
    }

    private static Object read(Object from, String... names) throws ReflectiveOperationException {
        for (String n : names) try {
            return from.getClass().getMethod(n).invoke(from);
        } catch (NoSuchMethodException e) {
            // В другой версии метод называется иначе
        }
        throw new NoSuchMethodException(from.getClass() + "." + names[0]);
    }

    private static Object constant(Class<?> type, String name) {
        for (Object o : type.getEnumConstants()) if (((Enum<?>) o).name().equals(name)) return o;
        throw new IllegalArgumentException(type + "." + name);
    }

    private static Object texture(Class<?> type, Skin s) throws ReflectiveOperationException {
        try {
            return type.getConstructor(String.class, Map.class).newInstance(s.url, s.slim ? Collections.singletonMap("model", "slim") : null);
        } catch (NoSuchMethodException e) {
            // До 1.8 узких рук не было
            return type.getConstructor(String.class).newInstance(s.url);
        }
    }

    private static Skin get(String nick, boolean wait) throws Exception {
        Answer a = ANSWERS.compute(nick, (n, old) -> {
            if (old != null && System.nanoTime() - old.at < KEEP) return old;
            Answer fresh = new Answer();
            POOL.execute(() -> {
                Skin s = null;
                try {
                    s = ask(n);
                } catch (Throwable t) {
                    // Лаунчер закрыли: скины, которые уже загрузились, останутся
                }
                fresh.skin.complete(s);
            });
            return fresh;
        });
        if (!wait) return a.skin.getNow(null);
        try {
            return a.skin.get(WAIT, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            return null;
        }
    }

    private static Skin ask(String nick) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(service + "/look/" + nick).openConnection(java.net.Proxy.NO_PROXY);
        c.setConnectTimeout(3_000);
        c.setReadTimeout((int) TimeUnit.SECONDS.toMillis(WAIT));
        if (c.getResponseCode() != 200) return null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.US_ASCII))) {
            return new Skin(r.readLine(), "slim".equals(r.readLine()));
        }
    }
}
