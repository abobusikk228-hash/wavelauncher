package wave.core;

import com.google.gson.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Служба скинов для офлайн-ников. Живёт внутри лаунчера и видна только этому компьютеру:
 * игра спрашивает у неё профиль и получает картинку, подписанную так же, как это делает Mojang.
 */
final class SkinServer {
    private record Player(String id, String name, byte[] png, boolean slim, String hash) {}

    private static SkinServer started;
    /** У каждой запущенной игры свой адрес: скин в ней не меняется, даже если рядом открыли другую. */
    private final Map<String, Player> games = new ConcurrentHashMap<>();
    private final ServerSocket socket;
    private final KeyPair keys;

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

    /** Параметры Java, с которыми игра увидит этот скин на игроке. */
    static synchronized List<String> agent(Account who, byte[] png, boolean slim) throws IOException {
        if (started == null) started = new SkinServer();
        return Injector.args(started.add(who, png, slim), started.meta());
    }

    /**
     * До 1.3 игра брала скин по нику с серверов, которых давно нет, и подпись ей не нужна.
     * Поэтому служба становится для неё посредником: на запрос скина отвечает сама, остальное передаёт дальше.
     */
    static synchronized List<String> proxy(Account who, byte[] png) throws IOException {
        if (started == null) started = new SkinServer();
        started.add(who, png, false);
        return List.of("-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=" + started.socket.getLocalPort());
    }

    private String url(String game) {
        return "http://127.0.0.1:" + socket.getLocalPort() + "/" + game;
    }

    private String add(Account who, byte[] png, boolean slim) {
        MessageDigest md = FileUtil.sha1();
        md.update(png);
        String hash = FileUtil.hex(md);
        String game = Integer.toString(games.size() + 1);
        games.put(game, new Player(who.uuid, who.name, png, slim, hash));
        return url(game);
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
                forward(first[0], at, headers, sent, s.getOutputStream());
                return;
            }
            String[] path = at.getPath().split("/", 3);
            Player p = path.length > 1 ? games.get(path[1]) : null;
            String rest = path.length > 2 ? path[2] : "";
            byte[] png = p != null && rest.equals("textures/" + p.hash) ? p.png : null;
            String text = png == null && p != null ? answer(p, path[1], first[0], rest, body) : null;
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
            byte[] png = null;
            for (int i = games.size(); i > 0 && png == null; i--) {
                Player p = games.get(Integer.toString(i));
                if (p != null && p.name.equalsIgnoreCase(m.group(2))) png = p.png;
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
    private String answer(Player p, String game, String method, String path, String body) throws IOException {
        if (path.isEmpty()) return meta();
        String profile = "sessionserver/session/minecraft/profile/";
        if (path.startsWith(profile)) return path.substring(profile.length()).replace("-", "").equalsIgnoreCase(p.id) ? profile(game, p) : "";
        if (path.equals("sessionserver/session/minecraft/join")) return "";
        if (path.equals("api/profiles/minecraft") && method.equals("POST")) {
            JsonArray r = new JsonArray();
            for (JsonElement n : Json.parse(body).getAsJsonArray()) if (p.name.equalsIgnoreCase(n.getAsString())) {
                JsonObject o = new JsonObject();
                o.addProperty("id", p.id);
                o.addProperty("name", p.name);
                r.add(o);
            }
            return r.toString();
        }
        return null;
    }

    private String profile(String game, Player p) throws IOException {
        Map<String, Object> skin = new LinkedHashMap<>();
        skin.put("url", url(game) + "/textures/" + p.hash);
        if (p.slim) skin.put("metadata", Map.of("model", "slim"));
        Map<String, Object> textures = new LinkedHashMap<>();
        textures.put("timestamp", System.currentTimeMillis());
        textures.put("profileId", p.id);
        textures.put("profileName", p.name);
        textures.put("textures", Map.of("SKIN", skin));
        String value = Base64.getEncoder().encodeToString(new Gson().toJson(textures).getBytes(StandardCharsets.UTF_8));
        return new Gson().toJson(Map.of("id", p.id, "name", p.name, "properties", List.of(Map.of("name", "textures", "value", value, "signature", sign(value)))));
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
