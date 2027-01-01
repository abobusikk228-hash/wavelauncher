package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/** Вход по лицензии: код на сайте Microsoft, затем Xbox Live и службы Minecraft. */
public final class Microsoft {
    // Адреса можно подменить свойствами: так вход проверяется на локальном сервере
    private static final String LOGIN = System.getProperty("wave.ms.login", "https://login.microsoftonline.com/consumers/oauth2/v2.0");
    private static final String XBL = System.getProperty("wave.ms.xbl", "https://user.auth.xboxlive.com");
    private static final String XSTS = System.getProperty("wave.ms.xsts", "https://xsts.auth.xboxlive.com");
    private static final String MC = System.getProperty("wave.ms.mc", "https://api.minecraftservices.com");
    private static final Map<String, String> FORM = Map.of("Content-Type", "application/x-www-form-urlencoded", "Accept", "application/json");

    public record Code(String clientId, String userCode, String url, String deviceCode, int interval, long until) {}

    private Microsoft() {}

    private static String form(Map<String, String> m) {
        return m.entrySet().stream().map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    }

    private static JsonObject post(String path, Map<String, String> fields) throws IOException {
        return Json.parse(Net.request(LOGIN + path, "POST", form(fields), FORM)).getAsJsonObject();
    }

    public static Code begin(String clientId) throws IOException {
        try {
            JsonObject r = post("/devicecode", Map.of("client_id", clientId, "scope", "XboxLive.signin offline_access"));
            return new Code(clientId, Json.str(r, "user_code"), Json.str(r, "verification_uri"), Json.str(r, "device_code"),
                    (int) Json.num(r, "interval", 5), System.currentTimeMillis() + Json.num(r, "expires_in", 900) * 1000);
        } catch (Net.HttpError e) {
            throw new IOException(t("Microsoft не принял ID приложения. Проверь его в настройках: приложение должно быть для личных учётных записей, и в нём должны быть разрешены общедоступные потоки клиента."), e);
        }
    }

    /** Ждёт, пока человек введёт код на сайте, и завершает вход. */
    public static Account finish(Code code, Job job) throws IOException, InterruptedException {
        int wait = Math.max(1, code.interval);
        while (true) {
            for (int i = 0; i < wait * 10; i++) {
                job.check();
                Thread.sleep(100);
            }
            if (System.currentTimeMillis() > code.until) throw new IOException(t("Код устарел. Начни вход заново."));
            try {
                JsonObject token = post("/token", Map.of("client_id", code.clientId,
                        "grant_type", "urn:ietf:params:oauth:grant-type:device_code", "device_code", code.deviceCode));
                return login(token, code.clientId);
            } catch (Net.HttpError e) {
                switch (error(e)) {
                    case "authorization_pending" -> { }
                    case "slow_down" -> wait += 5;
                    case "authorization_declined" -> throw new IOException(t("Вход отклонён на сайте Microsoft."));
                    case "expired_token" -> throw new IOException(t("Код устарел. Начни вход заново."));
                    default -> throw e;
                }
            }
        }
    }

    private static String error(Net.HttpError e) {
        try {
            return Json.str(Json.parse(e.body).getAsJsonObject(), "error", "");
        } catch (IOException | RuntimeException x) {
            return "";
        }
    }

    /** Обновляет ключ, если он скоро истечёт. Без сети оставляет прежний: одиночная игра с ним работает. */
    public static void refresh(Account a, Job job) throws IOException {
        if (!a.microsoft() || System.currentTimeMillis() < a.expires - 10 * 60_000) return;
        job.stage(t("Проверяю вход"));
        try {
            JsonObject token = post("/token", Map.of("client_id", a.clientId, "grant_type", "refresh_token",
                    "refresh_token", a.refreshToken, "scope", "XboxLive.signin offline_access"));
            Account fresh = login(token, a.clientId);
            a.accessToken = fresh.accessToken;
            a.refreshToken = fresh.refreshToken;
            a.expires = fresh.expires;
            a.name = fresh.name;
            a.xuid = fresh.xuid;
            a.skinUrl = fresh.skinUrl;
            Account.save();
        } catch (Net.HttpError e) {
            if (e.code >= 500 || e.code == 429) return;
            if (error(e).equals("invalid_grant")) throw new IOException(t("Вход в {0} устарел. Войди в профиль заново.", a.name), e);
            throw e;
        } catch (java.net.UnknownHostException | java.net.ConnectException | java.net.SocketTimeoutException e) {
            // Нет сети: игра запустится, но на серверы не пустит
        }
    }

    /** Ставит скин на учётную запись Minecraft. */
    public static void wear(Account a, byte[] png, boolean slim, Job job) throws IOException {
        refresh(a, job);
        job.check();
        String edge = "wave" + Long.toHexString(new Random().nextLong());
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        b.writeBytes(("--" + edge + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic")
                + "\r\n--" + edge + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        b.writeBytes(png);
        b.writeBytes(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        try {
            skin(a, Json.parse(Net.send(MC + "/minecraft/profile/skins", b.toByteArray(),
                    Map.of("Authorization", "Bearer " + a.accessToken, "Content-Type", "multipart/form-data; boundary=" + edge))).getAsJsonObject());
        } catch (Net.HttpError e) {
            if (e.code == 401) throw new IOException(t("Вход в {0} устарел. Войди в профиль заново.", a.name), e);
            if (e.code == 429) throw new IOException(t("Скин меняли слишком часто. Попробуй через несколько минут."), e);
            throw e;
        }
        Account.save();
    }

    private static void skin(Account a, JsonObject profile) {
        for (JsonElement s : Json.arr(profile, "skins"))
            if ("ACTIVE".equals(Json.str(s.getAsJsonObject(), "state"))) a.skinUrl = Json.str(s.getAsJsonObject(), "url", "").replaceFirst("^http:", "https:");
    }

    private static Account login(JsonObject token, String clientId) throws IOException {
        JsonObject xbl = Net.postJson(XBL + "/user/authenticate", Map.of(
                "Properties", Map.of("AuthMethod", "RPS", "SiteName", "user.auth.xboxlive.com", "RpsTicket", "d=" + Json.str(token, "access_token")),
                "RelyingParty", "http://auth.xboxlive.com", "TokenType", "JWT"), Map.of()).getAsJsonObject();
        JsonObject xsts;
        try {
            xsts = Net.postJson(XSTS + "/xsts/authorize", Map.of(
                    "Properties", Map.of("SandboxId", "RETAIL", "UserTokens", List.of(Json.str(xbl, "Token"))),
                    "RelyingParty", "rp://api.minecraftservices.com/", "TokenType", "JWT"), Map.of()).getAsJsonObject();
        } catch (Net.HttpError e) {
            throw new IOException(xboxError(e), e);
        }
        String hash = Json.str(Json.arr(Json.obj(xsts, "DisplayClaims"), "xui").get(0).getAsJsonObject(), "uhs");
        JsonObject mc;
        try {
            mc = Net.postJson(MC + "/authentication/login_with_xbox",
                    Map.of("identityToken", "XBL3.0 x=" + hash + ";" + Json.str(xsts, "Token")), Map.of()).getAsJsonObject();
        } catch (Net.HttpError e) {
            if (e.code == 403) throw new IOException(t("Mojang ещё не одобрил этот ID приложения для входа в Minecraft. Заявка подаётся на aka.ms/mce-reviewappid."), e);
            throw e;
        }
        String access = Json.str(mc, "access_token");
        JsonObject profile;
        try {
            profile = Json.parse(Net.request(MC + "/minecraft/profile", "GET", null, Map.of("Authorization", "Bearer " + access))).getAsJsonObject();
        } catch (Net.HttpError e) {
            if (e.code == 404) throw new IOException(t("На этой учётной записи нет купленной Minecraft: Java Edition или ещё не выбран ник."), e);
            throw e;
        }
        Account a = new Account();
        a.type = "msa";
        a.clientId = clientId;
        a.accessToken = access;
        a.refreshToken = Json.str(token, "refresh_token");
        a.expires = System.currentTimeMillis() + Json.num(mc, "expires_in", 86400) * 1000;
        a.name = Json.str(profile, "name");
        a.uuid = Json.str(profile, "id");
        a.xuid = "";
        skin(a, profile);
        return a;
    }

    private static String xboxError(Net.HttpError e) {
        long code = 0;
        try {
            code = Json.num(Json.parse(e.body).getAsJsonObject(), "XErr", 0);
        } catch (IOException | RuntimeException ignored) {
            // ответ без кода
        }
        return switch ((int) (code - 2148916200L)) {
            case 33 -> t("У этой учётной записи нет профиля Xbox. Заведи его на xbox.com и войди снова.");
            case 35 -> t("Xbox Live недоступен в стране этой учётной записи.");
            case 36, 37 -> t("Нужно подтвердить возраст на сайте Xbox.");
            case 38 -> t("Это детская учётная запись: взрослый должен добавить её в семейную группу Microsoft.");
            default -> t("Xbox Live не пустил в эту учётную запись (код {0}).", code);
        };
    }
}
