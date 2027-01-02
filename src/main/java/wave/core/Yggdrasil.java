package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Вход через любой сервер, который понимает authlib-injector: LittleSkin, им пользуются HMCL и PCL, и те, что игроки
 * поднимают сами. Игру к нему подключает {@link Injector}.
 */
public final class Yggdrasil {
    public static final String LITTLE = System.getProperty("wave.little.auth", "https://littleskin.cn/api/yggdrasil");
    /** Так вход проверяется на местном сервере; в жизни пароль по незащищённой связи не отправляем. */
    private static final boolean TEST = System.getProperty("wave.little.auth") != null;

    /** home: страница сервера, register: где завести учётную запись; обеих может не быть. nicks: входят ли туда по нику. */
    public record Server(String api, String name, String home, String register, boolean nicks) {}

    public record Profile(String id, String name) {}

    /** Пароль подошёл. Если персонажей несколько, одного надо выбрать. */
    public static final class Session {
        private final Server server;
        private final String client;
        private String token;
        public final List<Profile> profiles = new ArrayList<>();
        private Profile chosen;

        private Session(Server server, String client) {
            this.server = server;
            this.client = client;
        }

        public boolean needsChoice() {
            return chosen == null;
        }

        public Account account() throws IOException {
            return account(chosen);
        }

        private void choose(Profile p) throws IOException {
            if (!p.equals(chosen)) take(post(server.api, "refresh", Map.of("accessToken", token, "clientToken", client, "selectedProfile", Map.of("id", p.id, "name", p.name))));
            if (!p.equals(chosen)) throw odd(server.name);
        }

        /** Профиль с этим персонажем. */
        public Account account(Profile p) throws IOException {
            choose(p);
            Account a = new Account();
            a.type = "yggdrasil";
            a.api = server.api;
            a.server = server.name;
            a.uuid = p.id;
            a.name = p.name;
            a.accessToken = token;
            a.clientToken = client;
            try {
                picture(a);
            } catch (IOException | RuntimeException e) {
                // лицо в списке нарисуем сами
            }
            return a;
        }

        private void take(JsonObject r) throws IOException {
            token = Json.str(r, "accessToken");
            if (token == null) throw odd(server.name);
            chosen = profile(Json.obj(r, "selectedProfile"));
        }
    }

    private Yggdrasil() {}

    private static IOException odd(String server) {
        return new IOException(t("{0} ответил не так, как ожидалось.", server));
    }

    private static Profile profile(JsonObject o) {
        String id = Json.str(o, "id", "").replace("-", ""), name = Json.str(o, "name", "");
        // Номер и ник уйдут в команду запуска игры
        return id.matches("[0-9a-fA-F]{32}") && name.matches("[^\\s\\p{Cntrl}\"]{1,40}") ? new Profile(id, name) : null;
    }

    /** Находит сервер входа по адресу. Годится и адрес сайта: он сам говорит, где у него вход. */
    public static Server find(String address) throws IOException {
        String at = address.strip();
        if (!at.contains("://")) at = "https://" + at;
        at = bare(checked(at));
        Net.Page page;
        try {
            page = Net.page(at, "X-Authlib-Injector-API-Location");
            if (page.header() != null) {
                String api = bare(checked(new URL(new URL(at + "/"), page.header()).toString()));
                if (!api.equals(at)) page = Net.page(at = api, "X-Authlib-Injector-API-Location");
            }
        } catch (MalformedURLException e) {
            throw new IOException(t("Это не похоже на адрес сайта: {0}", address), e);
        }
        JsonObject o;
        try {
            o = Json.parse(page.text()) instanceof JsonObject x ? x : null;
        } catch (IOException e) {
            o = null;
        }
        if (o == null || !o.has("skinDomains") && !o.has("signaturePublickey")) throw new IOException(t("По этому адресу нет сервера входа. Спроси точный адрес у того, кто дал тебе аккаунт."));
        JsonObject meta = Json.obj(o, "meta"), links = Json.obj(meta, "links");
        String name = Json.str(meta, "serverName", "").replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        if (name.isEmpty() || name.length() > 40) name = Net.host(at);
        return new Server(at, name, page(links, "homepage"), page(links, "register"), Json.bool(meta, "feature.non_email_login"));
    }

    private static String bare(String url) {
        return url.replaceFirst("/+$", "");
    }

    private static String page(JsonObject links, String name) {
        String u = Json.str(links, name, "");
        return u.startsWith("https://") ? u : null;
    }

    private static String checked(String url) throws IOException {
        if (!url.startsWith("https://") && !TEST) throw new IOException(t("Адрес должен начинаться с https://, иначе пароль могут подсмотреть по дороге."));
        return url;
    }

    private static JsonObject post(String api, String what, Object body) throws IOException {
        return Json.parse(Net.request(api + "/authserver/" + what, "POST", Json.GSON.toJson(body), Map.of("Content-Type", "application/json", "Accept", "application/json"))) instanceof JsonObject o ? o : new JsonObject();
    }

    /** Вход по почте или нику. Пароль нигде не сохраняется. */
    public static Session login(Server server, String login, String password) throws IOException {
        Session s = new Session(server, UUID.randomUUID().toString().replace("-", ""));
        try {
            JsonObject r = post(server.api, "authenticate", Map.of("username", login, "password", password, "clientToken", s.client, "requestUser", false,
                    "agent", Map.of("name", "Minecraft", "version", 1)));
            s.take(r);
            for (JsonElement e : Json.arr(r, "availableProfiles")) if (e instanceof JsonObject o && profile(o) != null) s.profiles.add(profile(o));
        } catch (Net.HttpError e) {
            if (e.code >= 500 || e.code == 404) throw e;
            String why = message(e);
            throw new IOException(why.isEmpty() || why.matches("(?is).*(credential|password).*") ? t("{0} не узнал логин или пароль.", server.name) : t("{0} не пустил: {1}", server.name, why), e);
        }
        if (s.chosen == null && s.profiles.size() == 1) s.choose(s.profiles.get(0));
        if (s.chosen == null && s.profiles.isEmpty()) throw new IOException(t("В этом аккаунте ещё нет персонажа. Создай его на сайте {0} и войди снова.", server.name));
        return s;
    }

    private static String message(Net.HttpError e) {
        try {
            String s = Json.str(Json.parse(e.body).getAsJsonObject(), "errorMessage", "").strip();
            return s.length() > 200 ? s.substring(0, 200) : s;
        } catch (IOException | RuntimeException x) {
            return "";
        }
    }

    /** Проверяет ключ и, если он устарел, берёт новый. Без сети оставляет прежний: одиночная игра с ним работает. */
    static void refresh(Account a, Job job) throws IOException {
        job.stage(t("Проверяю вход в {0}", a.server));
        Map<String, String> key = Map.of("accessToken", a.accessToken, "clientToken", a.clientToken);
        try {
            try {
                Net.request(a.api + "/authserver/validate", "POST", Json.GSON.toJson(key), Map.of("Content-Type", "application/json"));
            } catch (Net.HttpError e) {
                if (e.code >= 500 || e.code == 429) return;
                JsonObject r = post(a.api, "refresh", key);
                Profile p = profile(Json.obj(r, "selectedProfile"));
                if (Json.str(r, "accessToken") == null || p == null || !p.id.equalsIgnoreCase(a.uuid)) throw a.stale();
                a.accessToken = Json.str(r, "accessToken");
                a.name = p.name;
                Account.save();
            }
        } catch (Net.HttpError e) {
            if (e.code >= 500 || e.code == 429) return;
            throw a.stale();
        } catch (UnknownHostException | ConnectException | SocketTimeoutException e) {
            // Нет сети: игра запустится, но на серверы не пустит
        }
    }

    /** Узнаёт, какой скин у персонажа. Возвращает, узкие ли у него руки. */
    private static boolean picture(Account a) throws IOException {
        JsonObject profile = Json.parse(Net.text(a.api + "/sessionserver/session/minecraft/profile/" + a.uuid)) instanceof JsonObject o ? o : null;
        for (JsonElement e : Json.arr(profile, "properties")) if (e instanceof JsonObject p && "textures".equals(Json.str(p, "name"))) {
            JsonElement t = Json.parse(new String(Base64.getDecoder().decode(Json.str(p, "value", "")), StandardCharsets.UTF_8));
            JsonObject skin = Json.obj(Json.obj(t instanceof JsonObject x ? x : null, "textures"), "SKIN");
            String url = Json.str(skin, "url");
            a.skinUrl = url == null ? null : TEST ? url : url.replaceFirst("^http://", "https://");
            return "slim".equals(Json.str(Json.obj(skin, "metadata"), "model"));
        }
        a.skinUrl = null;
        return false;
    }

    /** Скин персонажа. Другие серверы о нём не знают, поэтому игре его показывает лаунчер. null, если скина нет или связи тоже. */
    static Skin.Picture skin(Account a) {
        try {
            boolean slim = picture(a);
            return a.skinUrl == null || !a.skinUrl.startsWith(TEST ? "http" : "https://") ? null : Skin.read(Net.quick(a.skinUrl, 2 << 20), slim);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Параметры Java, с которыми игра обращается к этому серверу вместо Mojang. */
    static List<String> agent(Account a) throws IOException {
        String meta;
        try {
            var md = FileUtil.sha1();
            md.update(a.api.getBytes(StandardCharsets.UTF_8));
            meta = Net.cached(a.api, "login-" + FileUtil.hex(md).substring(0, 16) + ".json", 24 * 3600_000L);
        } catch (IOException e) {
            // Связи нет и раньше не было: играть одному можно и так, а с агентом игра бы не открылась
            return List.of();
        }
        return Injector.args(a.api, meta);
    }
}
