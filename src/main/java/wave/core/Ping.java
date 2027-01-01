package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import javax.naming.NamingException;
import javax.naming.directory.InitialDirContext;

/** Спрашивает сервер Minecraft, кто на нём сейчас. Это тот же вопрос, который задаёт сама игра в списке серверов. */
public final class Ping {
    /** text это приветствие сервера, icon его картинка или null, names ники тех, кто играет (сервер называет не всех), ms время ответа. */
    public record Status(int online, int max, String text, String version, int protocol, byte[] icon, List<String> names, int ms) {}

    private static final int WAIT = 5_000, MAX = 1 << 21;
    private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{2,16}");

    record Place(String host, int port) {}

    private Ping() {}

    public static Status of(String address) throws IOException {
        Place p = place(address);
        try {
            return modern(p);
        } catch (SocketTimeoutException | ConnectException | UnknownHostException | NoRouteToHostException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // Серверы до 1.7 такого вопроса не понимают и просто закрывают соединение
            try {
                return old(p);
            } catch (IOException | RuntimeException x) {
                throw e instanceof IOException i ? i : new IOException(t("Сервер ответил непонятно"), e);
            }
        }
    }

    /** Куда подключаться. Если порта в адресе нет, его может подсказать запись SRV, как и в самой игре. */
    static Place place(String address) throws IOException {
        String s = Servers.clean(address);
        if (s.isEmpty()) throw new UnknownHostException(address);
        String host = s, port = null;
        if (s.startsWith("[")) {
            int end = s.indexOf(']');
            if (end < 0) throw new UnknownHostException(address);
            host = s.substring(1, end);
            if (s.startsWith(":", end + 1)) port = s.substring(end + 2);
        } else if (s.indexOf(':') >= 0 && s.indexOf(':') == s.lastIndexOf(':')) {
            port = s.substring(s.indexOf(':') + 1);
            host = s.substring(0, s.indexOf(':'));
        }
        try {
            if (host.indexOf(':') < 0) host = IDN.toASCII(host);
            if (port != null) {
                int n = Integer.parseInt(port);
                if (n < 1 || n > 65535) throw new UnknownHostException(address);
                return new Place(host, n);
            }
        } catch (IllegalArgumentException e) {
            throw new UnknownHostException(address);
        }
        Place srv = host.indexOf(':') >= 0 || host.matches("[0-9.]+") ? null : srv(host);
        return srv != null ? srv : new Place(host, 25565);
    }

    private static Place srv(String host) {
        Hashtable<String, String> env = new Hashtable<>();
        env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
        env.put("java.naming.provider.url", "dns:");
        env.put("com.sun.jndi.dns.timeout.initial", "1500");
        env.put("com.sun.jndi.dns.timeout.retries", "1");
        try {
            InitialDirContext dns = new InitialDirContext(env);
            try {
                var a = dns.getAttributes("_minecraft._tcp." + host, new String[]{"SRV"}).get("srv");
                String[] r = a == null ? new String[0] : a.get().toString().split(" ");
                return r.length == 4 ? new Place(r[3].replaceFirst("\\.$", ""), Integer.parseInt(r[2])) : null;
            } finally {
                dns.close();
            }
        } catch (NamingException | RuntimeException e) {
            return null; // такой записи нет почти ни у кого
        }
    }

    private static Status modern(Place p) throws IOException {
        try (Socket s = new Socket()) {
            s.setTcpNoDelay(true);
            s.setSoTimeout(WAIT);
            s.connect(new InetSocketAddress(p.host, p.port), WAIT);
            OutputStream out = s.getOutputStream();
            InputStream in = new BufferedInputStream(s.getInputStream());
            // Номер версии -1 значит «играть не собираюсь, расскажи о себе»
            Packet.write(out, new Packet.Hello(-1, p.host, p.port, 1).packet());
            long asked = System.nanoTime();
            Packet.write(out, new byte[]{0});
            ByteArrayInputStream r = new ByteArrayInputStream(Packet.read(in, MAX));
            long took = System.nanoTime() - asked;
            if (Packet.number(r) != 0) throw new IOException(t("Сервер ответил непонятно"));
            JsonElement e = Json.parse(Packet.text(r, MAX));
            if (!e.isJsonObject()) throw new IOException(t("Сервер ответил непонятно"));
            try {
                // Рассказ сервер мог собирать долго, поэтому время меряем отдельным пустым вопросом
                s.setSoTimeout(1_500);
                asked = System.nanoTime();
                Packet.write(out, new byte[]{1, 0, 0, 0, 0, 0, 0, 0, 7});
                Packet.read(in, 64);
                took = System.nanoTime() - asked;
            } catch (IOException x) {
                // не все серверы на него отвечают
            }
            return read(e.getAsJsonObject(), ms(took));
        }
    }

    private static int ms(long nanos) {
        return (int) Math.max(1, nanos / 1_000_000);
    }

    static Status read(JsonObject o, int ms) {
        JsonObject players = Json.obj(o, "players"), version = Json.obj(o, "version");
        List<String> names = new ArrayList<>();
        // Вместо ников многие серверы пишут сюда рекламу
        for (JsonElement e : Json.arr(players, "sample")) if (e.isJsonObject() && names.size() < 20) {
            String n = Json.str(e.getAsJsonObject(), "name", "");
            if (NICK.matcher(n).matches()) names.add(n);
        }
        byte[] icon = null;
        String f = Json.str(o, "favicon", "");
        if (f.startsWith("data:image/png;base64,") && f.length() < 200_000) try {
            icon = Base64.getMimeDecoder().decode(f.substring(22));
        } catch (IllegalArgumentException e) {
            // без картинки
        }
        return new Status((int) Math.max(0, Json.num(players, "online", 0)), (int) Math.max(0, Json.num(players, "max", 0)), plain(words(o.get("description"), 0)),
                plain(Json.str(version, "name", "")), (int) Json.num(version, "protocol", -1), icon, names, ms);
    }

    /** Текст, который сервер прислал кусками с цветами, одной строкой. */
    private static String words(JsonElement e, int depth) {
        if (e == null || e.isJsonNull() || depth > 20) return "";
        if (e.isJsonPrimitive()) return e.getAsString();
        StringBuilder b = new StringBuilder();
        if (e.isJsonArray()) e.getAsJsonArray().forEach(x -> b.append(words(x, depth + 1)));
        else {
            JsonObject o = e.getAsJsonObject();
            b.append(Json.str(o, "text", Json.str(o, "translate", "")));
            for (JsonElement x : Json.arr(o, "extra")) b.append(words(x, depth + 1));
        }
        return b.toString();
    }

    /** Одна строка без цветов и значков, которых нет в шрифте лаунчера. */
    static String plain(String s) {
        String r = s.replaceAll("(?s)§.", "").replaceAll("[\\p{Cf}\\p{So}\\p{Sk}\\p{Co}\\p{Cn}\\x{FE00}-\\x{FE0F}]", "").replaceAll("[\\s\\p{Cntrl}\\p{Z}]+", " ").strip();
        return r.length() > 300 ? r.substring(0, 300) : r;
    }

    /** Вопрос из версий до 1.7. */
    private static Status old(Place p) throws IOException {
        try (Socket s = new Socket()) {
            s.setSoTimeout(WAIT);
            s.connect(new InetSocketAddress(p.host, p.port), WAIT);
            long asked = System.nanoTime();
            s.getOutputStream().write(new byte[]{(byte) 0xfe, 1});
            DataInputStream in = new DataInputStream(s.getInputStream());
            if (in.readUnsignedByte() != 0xff) throw new IOException(t("Сервер ответил непонятно"));
            byte[] b = new byte[Math.min(2048, in.readUnsignedShort() * 2)];
            in.readFully(b);
            return old(new String(b, StandardCharsets.UTF_16BE), ms(System.nanoTime() - asked));
        }
    }

    static Status old(String answer, int ms) {
        boolean full = answer.startsWith("§1\0");
        String[] a = answer.split(full ? "\0" : "§");
        int n = a.length;
        return new Status(Integer.parseInt(a[n - 2]), Integer.parseInt(a[n - 1]), plain(full ? a[3] : String.join("", Arrays.copyOf(a, n - 2))), full ? plain(a[2]) : "", -1, null, List.of(), ms);
    }
}
