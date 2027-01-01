package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;
import java.util.zip.*;

/**
 * Приглашение: вся сборка в одной строке текста. Моды с Modrinth записаны номерами, поэтому строка короткая,
 * и ни сайт, ни сервер для неё не нужны. Строка приходит от другого человека, так что ничему в ней не верим на слово.
 */
public final class Invite {
    private static final String OFF = ".disabled";
    private static final int FORMAT = 2, MAX_TEXT = 1 << 18, MAX_FILES = 1000;
    private static final Pattern WHOLE = Pattern.compile("WAVE-([A-Za-z0-9+/\\s]+)-WAVE"), VERSION = Pattern.compile("[0-9A-Za-z][0-9A-Za-z._+ -]{0,63}"),
            MARK = Pattern.compile("[0-9A-Za-z]{1,16}(~[0-9a-f]{10})?"), ID = Pattern.compile("[0-9a-z]{4,16}");

    public final String id, name, mc, loaderVersion, icon, server;
    public final Loader loader;
    /** Зовут не на сервер, а в мир на компьютере друга: server тогда временный адрес, который живёт, пока открыт его лаунчер. */
    public final boolean world;
    private final Map<Content.Kind, List<String>> marks;
    /** Имена файлов, которых нет на Modrinth: их друг должен передать сам. */
    public final List<String> missing;

    private Invite(String id, String name, String mc, Loader loader, String loaderVersion, String icon, String server, boolean world, Map<Content.Kind, List<String>> marks, List<String> missing) {
        this.id = id;
        this.name = name;
        this.mc = mc;
        this.loader = loader;
        this.loaderVersion = loaderVersion;
        this.icon = icon;
        this.server = server;
        this.world = world && !server.isEmpty();
        this.marks = marks;
        this.missing = missing;
    }

    public int count(Content.Kind k) {
        return marks.getOrDefault(k, List.of()).size();
    }

    public String versionTitle() {
        return loader == Loader.VANILLA ? "Minecraft " + mc : "Minecraft " + mc + ", " + loader.title;
    }

    // ---------- Тот, кто зовёт ----------

    /** Собирает приглашение в сборку: что из неё есть на Modrinth, а что нет. */
    public static Invite of(Instance in, Job job) throws IOException {
        job.stage(t("Ищу моды на Modrinth"));
        if (in.invite == null) {
            in.invite = new SecureRandom().ints(8, 0, 36).mapToObj(i -> Integer.toString(i, 36)).collect(Collectors.joining());
            in.save();
        }
        Map<Content.Kind, List<String>> marks = new EnumMap<>(Content.Kind.class);
        List<String> missing = new ArrayList<>();
        for (Content.Kind k : Content.Kind.values()) {
            List<Content.Item> items = Content.list(in, k).stream().filter(Content.Item::enabled).toList();
            Map<Path, String> known = new HashMap<>();
            for (Modrinth.Known x : Modrinth.identify(items)) known.put(x.file(), Modrinth.mark(x));
            List<String> own = new ArrayList<>();
            for (Content.Item i : items) {
                String m = known.get(i.file());
                if (m == null) missing.add(i.file().getFileName().toString());
                else if (!own.contains(m)) own.add(m);
            }
            marks.put(k, own);
        }
        return new Invite(in.invite, in.name, in.mc, in.loader(), in.loaderVersion, in.icon, "", false, marks, missing);
    }

    /** То же приглашение на другой сервер; пустой адрес значит «без сервера». */
    public Invite to(String address) {
        return to(address, false);
    }

    public Invite to(String address, boolean world) {
        return new Invite(id, name, mc, loader, loaderVersion, icon, Servers.clean(address), world, marks, missing);
    }

    public String code() {
        JsonObject o = new JsonObject();
        // Лаунчеры до 1.10 в чужой мир без лицензии не зайдут, поэтому такой код они должны не понять и попросить обновиться
        o.addProperty("v", world ? 2 : 1);
        o.addProperty("id", id);
        o.addProperty("name", name);
        o.addProperty("mc", mc);
        if (loader != Loader.VANILLA) {
            o.addProperty("loader", loader.id);
            o.addProperty("with", loaderVersion);
        }
        o.addProperty("icon", icon);
        if (!server.isEmpty()) o.addProperty("server", server);
        if (world) o.addProperty("world", true);
        marks.forEach((k, l) -> {
            if (!l.isEmpty()) o.addProperty(k.modrinth, String.join(" ", l));
        });
        if (!missing.isEmpty()) {
            JsonArray a = new JsonArray();
            missing.stream().limit(50).forEach(a::add);
            o.add("ask", a);
        }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (OutputStream z = new DeflaterOutputStream(b, new Deflater(Deflater.BEST_COMPRESSION))) {
            z.write(new Gson().toJson(o).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // Обычный base64, а не для адресов: подчёркивания мессенджеры принимают за курсив и съедают
        return "WAVE-" + Base64.getEncoder().withoutPadding().encodeToString(b.toByteArray()) + "-WAVE";
    }

    // ---------- Тот, кого позвали ----------

    /** Есть ли в тексте что-то похожее на приглашение. */
    public static boolean in(String text) {
        return text != null && text.length() <= MAX_TEXT && WHOLE.matcher(text).find();
    }

    /** Находит приглашение в тексте, даже если скопировали всё сообщение. */
    public static Invite read(String text) throws IOException {
        String s = text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text;
        s = s.replaceAll("\\p{Cf}", "");
        Matcher m = WHOLE.matcher(s);
        if (!m.find()) throw new IOException(s.contains("WAVE-") || s.contains("-WAVE") ? t("Код скопирован не целиком. Он начинается с WAVE- и заканчивается на -WAVE") : t("В этом тексте нет кода. Он начинается с WAVE- и заканчивается на -WAVE"));
        JsonObject o;
        // В конце сжатых данных лежит контрольная сумма: код с опечаткой не прочитается
        try (InputStream z = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(m.group(1).replaceAll("\\s", ""))))) {
            byte[] b = z.readNBytes(MAX_TEXT);
            if (z.read() >= 0) throw new IOException(t("Код повреждён. Попроси друга прислать его ещё раз"));
            o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (ZipException | EOFException | JsonParseException | IllegalArgumentException | IllegalStateException e) {
            throw new IOException(t("Код повреждён. Попроси друга прислать его ещё раз"), e);
        }
        try {
            return read(o);
        } catch (RuntimeException e) {
            throw new IOException(t("Код повреждён. Попроси друга прислать его ещё раз"), e);
        }
    }

    private static Invite read(JsonObject o) throws IOException {
        if (Json.num(o, "v", 0) > FORMAT) throw new IOException(t("Этот код из более новой версии Wavelauncher. Обнови лаунчер и вставь его снова"));
        String id = checked(ID, Json.str(o, "id")), mc = checked(VERSION, Json.str(o, "mc")), with = null;
        Loader loader = Loader.VANILLA;
        String l = Json.str(o, "loader");
        if (l != null) {
            loader = Loader.of(l);
            if (loader == Loader.VANILLA) throw new IllegalArgumentException(l);
            with = checked(VERSION, Json.str(o, "with"));
        }
        Map<Content.Kind, List<String>> marks = new EnumMap<>(Content.Kind.class);
        for (Content.Kind k : Content.Kind.values()) {
            List<String> own = new ArrayList<>(new LinkedHashSet<>(List.of(Json.str(o, k.modrinth, "").split(" "))));
            own.removeIf(String::isEmpty);
            if (own.size() > MAX_FILES) throw new IllegalArgumentException();
            for (String x : own) checked(MARK, x);
            marks.put(k, own);
        }
        List<String> ask = new ArrayList<>();
        for (JsonElement e : Json.arr(o, "ask")) if (ask.size() < 50) ask.add(shown(e.getAsString(), 200));
        String name = shown(Json.str(o, "name", ""), 60), icon = Json.str(o, "icon", "");
        return new Invite(id, name.isEmpty() ? mc : name, mc, loader, with, icon.matches("[a-z_]{1,24}") ? icon : "grass", Servers.clean(Json.str(o, "server", "")), Json.bool(o, "world"), marks, ask);
    }

    private static String checked(Pattern p, String s) {
        if (s == null || !p.matcher(s).matches() || s.contains("..")) throw new IllegalArgumentException(s);
        return s;
    }

    /** Чужой текст, который увидит человек: одна строка разумной длины. */
    private static String shown(String s, int max) {
        String r = s.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").strip();
        return r.length() > max ? r.substring(0, max).strip() : r;
    }

    /** fresh: сборка появилась только что. lost: скольких версий на Modrinth уже нет. */
    public record Joined(Instance instance, boolean fresh, int lost) {}

    /**
     * Ставит сборку друга. old: сборка, которая уже появилась по приглашению от него; тогда она становится такой же,
     * как у друга сейчас, а миры, настройки и добавленное самим человеком остаются.
     */
    public Joined join(Instance old, Job job) throws IOException {
        job.stage(t("Ищу моды на Modrinth"));
        Map<String, Modrinth.Release> found = Modrinth.versions(marks.values().stream().flatMap(List::stream).toList());
        Instance in = old != null ? old : Instance.create(name, mc, loader, loaderVersion, icon);
        List<Path> added = new ArrayList<>();
        try {
            Map<Path, Modrinth.Release> files = new LinkedHashMap<>();
            List<Net.File> need = new ArrayList<>();
            int lost = 0;
            List<Modrinth.Known> have = old == null ? List.of() : have(in);
            for (Content.Kind k : Content.Kind.values()) for (String m : marks.get(k)) {
                Modrinth.Release r = found.get(m);
                if (r == null) {
                    lost++;
                    continue;
                }
                Net.File f = Modrinth.file(in, k, r);
                if (files.put(f.path(), r) != null) continue;
                // Выключенное человеком так и останется выключенным
                List<Path> same = have.stream().filter(x -> x.release().project().equals(r.project())).map(Modrinth.Known::file).toList();
                Path to = !same.isEmpty() && same.stream().allMatch(p -> p.toString().endsWith(OFF)) ? off(f.path()) : f.path();
                need.add(new Net.File(f.url(), to, f.sha1(), f.size()));
                if (!Files.exists(to)) added.add(to);
            }
            Set<Path> extra = extra(in, have, files);
            job.stage(t("Скачиваю моды сборки"));
            Guard.fetch(in, need, job);
            added.clear();
            for (Path p : extra) Files.deleteIfExists(p);
            in.mc = mc;
            in.loader = loader.id;
            in.loaderVersion = loaderVersion;
            in.joined = id;
            in.joinedFiles = files.keySet().stream().map(p -> in.game().relativize(p).toString().replace('\\', '/')).collect(Collectors.toCollection(TreeSet::new));
            if (!server.isEmpty()) {
                if (!world) in.server = server;
                try {
                    if (world) Servers.friend(in, server);
                    else Servers.add(in, name, server);
                } catch (IOException | RuntimeException e) {
                    // В меню игры сервера не будет, но зайдёт она на него и так
                    System.err.println(e.getMessage());
                }
            }
            in.ask(missing);
            in.save();
            return new Joined(in, old == null, lost);
        } catch (IOException | RuntimeException e) {
            // Недокачанное обновление оставило бы два экземпляра одного мода
            for (Path p : added) Files.deleteIfExists(p);
            if (old == null) FileUtil.deleteTree(in.dir());
            throw e;
        }
    }

    private static Path off(Path p) {
        return p.resolveSibling(p.getFileName() + OFF);
    }

    private static List<Modrinth.Known> have(Instance in) throws IOException {
        List<Modrinth.Known> r = new ArrayList<>();
        for (Content.Kind k : Content.Kind.values()) r.addAll(Modrinth.identify(Content.list(in, k)));
        return r;
    }

    /** Чего в сборке друга больше нет, и другие версии тех же модов: с ними игра не запустится. */
    private static Set<Path> extra(Instance in, List<Modrinth.Known> have, Map<Path, Modrinth.Release> now) throws IOException {
        Set<Path> r = new LinkedHashSet<>();
        for (String s : in.joinedFiles == null ? Set.<String>of() : in.joinedFiles) {
            Path p = FileUtil.inside(in.game(), s);
            r.add(p);
            r.add(off(p));
        }
        Set<String> projects = now.values().stream().map(Modrinth.Release::project).collect(Collectors.toSet());
        for (Modrinth.Known x : have) if (projects.contains(x.release().project())) r.add(x.file());
        for (Path p : now.keySet()) {
            r.remove(p);
            r.remove(off(p));
        }
        return r;
    }
}
