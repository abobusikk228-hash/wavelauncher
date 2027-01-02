package wave.core;

import com.google.gson.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Служба скинов. Живёт внутри лаунчера и видна только этому компьютеру: игра спрашивает у неё скин по нику
 * и получает картинку. На своём нике это скин из лаунчера, на остальных тот, что нашёл {@link PlayerSkins}.
 */
final class SkinServer {
    /** Картинка и ширина рук. */
    private record Look(byte[] png, boolean slim, String hash) {
        static Look of(byte[] png, boolean slim) {
            MessageDigest md = FileUtil.sha1();
            md.update(png);
            return new Look(png, slim, FileUtil.hex(md));
        }
    }

    /**
     * Одна запущенная игра. own это скин её игрока, он может быть null; first говорит, где искать чужие,
     * и null, если их не показываем; old просит картинку для версий до 1.8.
     */
    private record Game(String number, String id, String name, Look own, PlayerSkins.Source first, PlayerSkins.Source mine, boolean old, Map<String, String> names) {}

    private static SkinServer started;
    /** У каждой запущенной игры свой адрес: скин в ней не меняется, даже если рядом открыли другую. */
    private final Map<String, Game> games = new ConcurrentHashMap<>();
    /** Чужие картинки, которые уже отдали игре, по их хэшу. */
    private final Map<String, Look> looks = new ConcurrentHashMap<>();
    private final ServerSocket socket;
    private final KeyPair keys;
    private volatile boolean forwards;

    private SkinServer() throws IOException {
        socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            keys = g.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        Thread t = new Thread(this::accept, "skins");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Параметры Java, с которыми игра покажет скины. mine это свой скин игрока или null,
     * first говорит, где сначала искать чужие, и null, если показываем только свой.
     */
    static synchronized List<String> args(Account who, Skin.Picture skin, PlayerSkins.Source first, String mc, String released) throws IOException {
        if (started == null) started = new SkinServer();
        boolean old = Skin.old(mc, released);
        Look own = skin == null ? null : Look.of(old ? Skin.old(skin.pixels(), skin.slim()) : Skin.png(skin.pixels()), skin.slim() && !old);
        PlayerSkins.Source mine = who.microsoft() ? PlayerSkins.Source.MOJANG : who.ely() ? PlayerSkins.Source.ELY : who.tlauncher() ? PlayerSkins.Source.TLAUNCHER : first;
        String number = Integer.toString(started.games.size() + 1);
        started.games.put(number, new Game(number, who.uuid, who.name, own, first, mine, old, new ConcurrentHashMap<>()));
        PlayerSkins.forget(who.name);
        // С 1.7.6 (9 апреля 2014) скин берётся из профиля игрока
        if (released.compareTo("2014-04-09") >= 0) return List.of(Injector.skins(started.url(number), who.uuid, !who.online()));
        // Раньше игра просила картинку по нику с серверов, которых давно нет. С 1.3.2 (15 августа 2012) их адреса меняет authlib-injector
        if (released.compareTo("2012-08-01") >= 0) return Injector.args(started.url(number), started.meta());
        // А ещё раньше служба становится посредником: на запрос скина отвечает сама, остальное передаёт дальше
        started.forwards = true;
        return List.of("-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=" + started.socket.getLocalPort());
    }

    private String url(String game) {
        return "http://127.0.0.1:" + socket.getLocalPort() + "/" + game;
    }

    /** Скин игрока с этим ником; null, если его нет. */
    private Look look(Game g, String nick) throws IOException {
        boolean me = g.name.equalsIgnoreCase(nick);
        if (me && g.own != null) return g.own;
        PlayerSkins.Source from = me ? g.mine : g.first;
        PlayerSkins.Found f = from == null ? null : PlayerSkins.find(nick, from);
        if (f == null) return null;
        Look l = g.old ? Look.of(Skin.old(Skin.read(f.png()).pixels(), f.slim()), false) : Look.of(f.png(), f.slim());
        looks.putIfAbsent(l.hash, l);
        return l;
    }

    private String meta() {
        String key = Base64.getMimeEncoder(76, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(keys.getPublic().getEncoded());
        return Json.GSON.toJson(Map.of("meta", Map.of("serverName", App.NAME, "implementationName", App.NAME, "implementationVersion", App.VERSION),
                "skinDomains", List.of("127.0.0.1"), "signaturePublickey", "-----BEGIN PUBLIC KEY-----\n" + key + "\n-----END PUBLIC KEY-----\n"));
    }

    private void accept() {
        while (true) {
            try {
                Socket s = socket.accept();
                Thread t = new Thread(() -> serve(s), "skin");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket s) {
        try (s) {
            s.setSoTimeout(10_000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            String[] first = line(in).split(" ");
            if (first.length < 2) return;
            int length = 0;
            Map<String, String> headers = new LinkedHashMap<>();
            for (String h; !(h = line(in)).isEmpty(); ) {
                int colon = h.indexOf(':');
                if (colon > 0 && headers.size() < 100) headers.put(h.substring(0, colon).toLowerCase(Locale.ROOT), h.substring(colon + 1).strip());
            }
            if (headers.containsKey("content-length")) length = Integer.parseInt(headers.get("content-length"));
            if (length < 0 || length > 1 << 20) return;
            byte[] sent = in.readNBytes(length);
            String body = new String(sent, StandardCharsets.UTF_8);
            URI at = new URI(first[1]);
            if (at.getHost() != null) {
                // Посредник нужен только играм до августа 2012
                if (!forwards) return;
                forward(first[0], at, headers, sent, s.getOutputStream());
                return;
            }
            // Сайт в браузере тоже может постучаться на этот порт, назвав его своим адресом. Игра называет настоящий
            if (!("127.0.0.1:" + socket.getLocalPort()).equals(headers.get("host"))) return;
            String[] path = at.getPath().split("/", 3);
            Game g = path.length > 1 ? games.get(path[1]) : null;
            String rest = path.length > 2 ? path[2] : "";
            Look l = g == null || !rest.startsWith("textures/") ? null : g.own != null && rest.endsWith("/" + g.own.hash) ? g.own : looks.get(rest.substring(9));
            byte[] png = l == null ? null : l.png;
            String text = png == null && g != null ? answer(g, first[0], rest, body) : null;
            byte[] out = png != null ? png : text == null ? new byte[0] : text.getBytes(StandardCharsets.UTF_8);
            int code = png != null || text != null && !text.isEmpty() ? 200 : text == null ? 404 : 204;
            reply(s.getOutputStream(), code, png != null ? "image/png" : "application/json; charset=utf-8", first[0].equals("HEAD") ? new byte[0] : out);
        } catch (IOException | URISyntaxException | RuntimeException e) {
            // Кривой запрос или закрытая игра: отвечать некому
        }
    }

    private static void reply(OutputStream to, int code, String type, byte[] body) throws IOException {
        String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : code == 204 ? " No Content" : code == 404 ? " Not Found" : " Answer") + "\r\nContent-Type: " + type
                + (code == 204 ? "" : "\r\nContent-Length: " + body.length) + "\r\nConnection: close\r\n\r\n";
        to.write(head.getBytes(StandardCharsets.ISO_8859_1));
        to.write(body);
        to.flush();
    }

    private static final java.util.regex.Pattern OLD = java.util.regex.Pattern.compile("/(MinecraftSkins|skin)/([A-Za-z0-9_]+)\\.png");
    private static final Set<String> OLD_HOSTS = Set.of("s3.amazonaws.com", "www.minecraft.net", "skins.minecraft.net");

    /** Запрос старой игры к чужому адресу. */
    private void forward(String method, URI at, Map<String, String> headers, byte[] body, OutputStream to) throws IOException {
        var m = OLD.matcher(at.getPath() == null ? "" : at.getPath());
        if (OLD_HOSTS.contains(at.getHost().toLowerCase(Locale.ROOT)) && m.matches()) {
            // Какая из игр спросила, тут не видно. Почти всегда это та, что открыта последней
            byte[] png = null;
            for (int i = games.size(); i > 0 && png == null; i--) {
                Game g = games.get(Integer.toString(i));
                Look l = g == null || !g.old ? null : look(g, m.group(2));
                if (l != null) png = l.png;
            }
            reply(to, png == null ? 404 : 200, "image/png", png == null ? new byte[0] : png);
            return;
        }
        if (!"http".equalsIgnoreCase(at.getScheme())) {
            reply(to, 404, "text/plain", new byte[0]);
            return;
        }
        HttpURLConnection c = (HttpURLConnection) at.toURL().openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(20_000);
        c.setInstanceFollowRedirects(false);
        c.setRequestMethod(method);
        headers.forEach((k, v) -> {
            if (!Set.of("host", "connection", "proxy-connection", "content-length", "transfer-encoding").contains(k)) c.setRequestProperty(k, v);
        });
        if (body.length > 0) {
            c.setDoOutput(true);
            c.getOutputStream().write(body);
        }
        int code = c.getResponseCode();
        StringBuilder head = new StringBuilder("HTTP/1.1 " + code + " Answer\r\n");
        c.getHeaderFields().forEach((k, all) -> {
            if (k != null && !Set.of("connection", "keep-alive", "transfer-encoding").contains(k.toLowerCase(Locale.ROOT))) for (String v : all) head.append(k).append(": ").append(v).append("\r\n");
        });
        to.write(head.append("Connection: close\r\n\r\n").toString().getBytes(StandardCharsets.ISO_8859_1));
        try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
            if (in != null) in.transferTo(to);
        }
        to.flush();
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; (c = in.read()) >= 0 && c != '\n'; ) {
            if (b.size() > 16_384) throw new IOException();
            if (c != '\r') b.write(c);
        }
        return b.toString(StandardCharsets.UTF_8);
    }

    /** null значит «нет такого», пустая строка «ответить нечего, но всё хорошо». */
    private String answer(Game g, String method, String path, String body) throws IOException {
        if (path.isEmpty()) return meta();
        if (path.startsWith("look/")) {
            Look l = look(g, path.substring(5));
            return l == null ? "" : url(g.number) + "/textures/" + l.hash + "\n" + (l.slim ? "slim" : "wide") + "\n";
        }
        String profile = "sessionserver/session/minecraft/profile/";
        if (path.startsWith(profile)) {
            String id = path.substring(profile.length()).replace("-", "");
            String name = id.equalsIgnoreCase(g.id) ? g.name : g.names.get(id);
            Look l = name == null ? null : look(g, name);
            return l == null ? "" : profile(g, id, name, l);
        }
        if (path.equals("sessionserver/session/minecraft/join")) return "";
        if (path.equals("api/profiles/minecraft") && method.equals("POST")) {
            JsonArray r = new JsonArray();
            for (JsonElement n : Json.parse(body).getAsJsonArray()) {
                String name = n.getAsString();
                boolean me = g.name.equalsIgnoreCase(name);
                if (look(g, name) == null) continue;
                String id = me ? g.id : Account.offline(name).uuid;
                g.names.put(id, name);
                JsonObject o = new JsonObject();
                o.addProperty("id", id);
                o.addProperty("name", me ? g.name : name);
                r.add(o);
            }
            return r.toString();
        }
        return null;
    }

    private String profile(Game g, String id, String name, Look l) throws IOException {
        Map<String, Object> skin = new LinkedHashMap<>();
        skin.put("url", url(g.number) + "/textures/" + l.hash);
        if (l.slim) skin.put("metadata", Map.of("model", "slim"));
        Map<String, Object> textures = new LinkedHashMap<>();
        textures.put("timestamp", System.currentTimeMillis());
        textures.put("profileId", id);
        textures.put("profileName", name);
        textures.put("textures", Map.of("SKIN", skin));
        String value = Base64.getEncoder().encodeToString(new Gson().toJson(textures).getBytes(StandardCharsets.UTF_8));
        return new Gson().toJson(Map.of("id", id, "name", name, "properties", List.of(Map.of("name", "textures", "value", value, "signature", sign(value)))));
    }

    private String sign(String value) throws IOException {
        try {
            Signature s = Signature.getInstance("SHA1withRSA");
            s.initSign(keys.getPrivate());
            s.update(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(s.sign());
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }
}
