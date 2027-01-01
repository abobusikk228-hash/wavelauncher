package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Вход через Ely.by: своя учётная запись со скином вместо лицензии.
 * Игру к нему подключает {@link Injector}.
 */
public final class ElyBy {
    public static final String REGISTER = "https://account.ely.by/register";
    /** Страница, где загружают скин: другого способа у Ely.by нет. */
    public static final String UPLOAD = "https://ely.by/skins/add";
    // Адреса можно подменить свойствами: так вход проверяется на локальном сервере
    private static final String AUTH = System.getProperty("wave.ely.auth", "https://authserver.ely.by");
    private static final String API = System.getProperty("wave.ely.api", "https://account.ely.by/api/authlib-injector");
    private static final String SKINS = System.getProperty("wave.ely.skins", "https://skinsystem.ely.by");

    private ElyBy() {}

    /** Пароль верный, но нужен ещё код двухфакторной защиты. */
    public static final class NeedsCode extends IOException {
        NeedsCode() {
            super(t("Введи код двухфакторной защиты."));
        }
    }

    /** Вход по нику или почте. code равен null, если его ещё не спрашивали. Пароль нигде не сохраняется. */
    public static Account login(String login, String password, String code) throws IOException {
        String client = UUID.randomUUID().toString();
        JsonObject r;
        try {
            r = Net.postJson(AUTH + "/auth/authenticate", Map.of("username", login, "clientToken", client,
                    "password", code == null ? password : password + ":" + code), Map.of()).getAsJsonObject();
        } catch (Net.HttpError e) {
            String why = message(e);
            if (why.contains("two factor")) throw new NeedsCode();
            if (why.startsWith("Invalid credentials"))
                throw new IOException(code == null ? t("Ely.by не узнал ник или пароль.") : t("Код не подошёл. Введи новый из приложения."), e);
            if (why.contains("suspended")) throw new IOException(t("Эта учётная запись на Ely.by заблокирована."), e);
            throw e;
        }
        Account a = new Account();
        a.type = "ely";
        a.clientToken = client;
        accept(a, r);
        try {
            meta(); // чтобы первый запуск уже мог пройти без интернета
        } catch (IOException ignored) {
            // запросим при запуске
        }
        return a;
    }

    /** Обновляет ключ, если он скоро истечёт. Без сети оставляет прежний: одиночная игра с ним работает. */
    static void refresh(Account a, Job job) throws IOException {
        if (System.currentTimeMillis() < a.expires - 10 * 60_000) return;
        job.stage(t("Проверяю вход в Ely.by"));
        try {
            accept(a, Net.postJson(AUTH + "/auth/refresh", Map.of("accessToken", a.accessToken, "clientToken", a.clientToken), Map.of()).getAsJsonObject());
            Account.save();
        } catch (Net.HttpError e) {
            if (e.code >= 500 || e.code == 429) return;
            throw new IOException(t("Вход в {0} на Ely.by устарел. Войди в профиль заново.", a.name), e);
        } catch (java.net.UnknownHostException | java.net.ConnectException | java.net.SocketTimeoutException e) {
            // Нет сети: игра запустится, но на серверы не пустит
        }
    }

    private static void accept(Account a, JsonObject r) throws IOException {
        JsonObject profile = Json.obj(r, "selectedProfile");
        String token = Json.str(r, "accessToken"), name = Json.str(profile, "name"), id = Json.str(profile, "id");
        if (token == null || name == null || id == null) throw new IOException(t("Ely.by ответил не так, как ожидалось."));
        a.accessToken = token;
        a.name = name;
        a.uuid = id.replace("-", "");
        a.expires = expiry(token);
        a.skinUrl = skin(name);
    }

    /** Срок действия записан внутри ключа. Если его не прочесть, ключ обновится при следующем запуске. */
    static long expiry(String token) {
        try {
            String body = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
            return Json.num(Json.parse(body).getAsJsonObject(), "exp", 0) * 1000;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    private static String skin(String name) {
        try {
            String text = Net.text(SKINS + "/textures/" + Modrinth.enc(name));
            // Без скина ответ пустой
            String url = text.isBlank() ? null : Json.str(Json.obj(Json.parse(text).getAsJsonObject(), "SKIN"), "url");
            return url == null ? null : url.replaceFirst("^http://", "https://");
        } catch (IOException | RuntimeException e) {
            return null; // лицо в списке нарисуем сами
        }
    }

    private static String message(Net.HttpError e) {
        try {
            return Json.str(Json.parse(e.body).getAsJsonObject(), "errorMessage", "");
        } catch (IOException | RuntimeException x) {
            return "";
        }
    }

    private static String meta() throws IOException {
        return Net.cached(API, "ely.json", 24 * 3600_000L);
    }

    /** Параметры Java, с которыми игра обращается к Ely.by вместо Mojang. */
    static List<String> agent() throws IOException {
        String meta;
        try {
            meta = meta();
        } catch (IOException e) {
            // Связи нет и раньше не было: играть одному можно и так, а с агентом игра бы не открылась
            return List.of();
        }
        return Injector.args(API, meta);
    }
}
