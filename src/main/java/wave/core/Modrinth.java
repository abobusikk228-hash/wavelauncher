package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Каталог Modrinth: поиск, установка с зависимостями и обновления. */
public final class Modrinth {
    private static final String API = System.getProperty("wave.modrinth", "https://api.modrinth.com/v2");

    public record Project(String id, String title, String description, String author, String iconUrl, long downloads) {}

    public record Page(List<Project> items, int total) {}

    public record Dependency(String project, String version, String type) {}

    /** main: взят главный файл версии, а не приложенный к ней. type: release, beta или alpha; date в виде 2026-12-08T16:07:21Z, поэтому даты можно сравнивать как строки. */
    public record Release(String id, String project, String number, String type, String date, String fileName, String url, String sha1, long size, List<Dependency> dependencies,
                          Set<String> games, Set<String> loaders, boolean main) {}

    /** Файл в сборке, известный Modrinth. */
    public record Known(Path file, Release release) {}

    /** Мод не поставить: того, без чего он не работает, для этой версии игры нет. */
    static final class Missing extends IOException {
        Missing(String text) {
            super(text);
        }
    }

    private static final Map<String, String> HASHES = new ConcurrentHashMap<>();

    private Modrinth() {}

    static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** Загрузчики, чьи моды подходят сборке: Quilt запускает и моды Fabric. */
    private static List<String> loaders(Instance in, Content.Kind kind) {
        if (kind != Content.Kind.MODS) return List.of();
        return switch (in.loader()) {
            case QUILT -> List.of("quilt", "fabric");
            // Для 1.20.1 NeoForge ещё был совместим с Forge
            case NEOFORGE -> in.mc.equals("1.20.1") ? List.of("neoforge", "forge") : List.of("neoforge");
            default -> List.of(in.loader);
        };
    }

    public static Page search(Instance in, Content.Kind kind, String query, String sort, int offset) throws IOException {
        List<List<String>> facets = new ArrayList<>();
        facets.add(List.of("project_type:" + kind.modrinth));
        facets.add(List.of("versions:" + in.mc));
        List<String> l = loaders(in, kind);
        if (!l.isEmpty()) facets.add(l.stream().map(x -> "categories:" + x).toList());
        if (kind == Content.Kind.MODS) facets.add(List.of("client_side:required", "client_side:optional"));
        JsonObject r = Net.json(API + "/search?limit=20&offset=" + offset + "&index=" + sort + "&query=" + enc(query) + "&facets=" + enc(new Gson().toJson(facets))).getAsJsonObject();
        List<Project> items = new ArrayList<>();
        for (JsonElement e : Json.arr(r, "hits")) {
            JsonObject h = e.getAsJsonObject();
            items.add(new Project(Json.str(h, "project_id"), Json.str(h, "title"), Json.str(h, "description", ""), Json.str(h, "author", ""), Json.str(h, "icon_url"), Json.num(h, "downloads", 0)));
        }
        return new Page(items, (int) Json.num(r, "total_hits", items.size()));
    }

    private static Release release(JsonObject v) {
        return release(v, null);
    }

    /** sha1, целый или его начало, выбирает один из файлов версии: главный не всегда тот, что стоит в сборке. */
    private static Release release(JsonObject v, String sha1) {
        JsonObject file = null;
        for (JsonElement e : Json.arr(v, "files")) if (file == null || Json.bool(e.getAsJsonObject(), "primary")) file = e.getAsJsonObject();
        JsonObject main = file;
        if (sha1 != null) for (JsonElement e : Json.arr(v, "files")) if (Json.str(Json.obj(e.getAsJsonObject(), "hashes"), "sha1", "").startsWith(sha1)) file = e.getAsJsonObject();
        if (file == null) return null;
        List<Dependency> deps = new ArrayList<>();
        for (JsonElement e : Json.arr(v, "dependencies")) {
            JsonObject d = e.getAsJsonObject();
            deps.add(new Dependency(Json.str(d, "project_id"), Json.str(d, "version_id"), Json.str(d, "dependency_type")));
        }
        return new Release(Json.str(v, "id"), Json.str(v, "project_id"), Json.str(v, "version_number"),
                Json.str(v, "version_type", ""), Json.str(v, "date_published", ""), Json.str(file, "filename"),
                Json.str(file, "url"), Json.str(Json.obj(file, "hashes"), "sha1"), Json.num(file, "size", 0), deps,
                strings(v, "game_versions"), strings(v, "loaders"), file == main);
    }

    private static Set<String> strings(JsonObject o, String key) {
        Set<String> r = new LinkedHashSet<>();
        for (JsonElement e : Json.arr(o, key)) r.add(e.getAsString());
        return r;
    }

    /** Лучшая версия проекта для сборки: свежий выпуск, а если его нет, свежая бета. */
    private static Release best(Instance in, Content.Kind kind, String project) throws IOException {
        List<Release> all = versions(in, kind, project);
        return all.isEmpty() ? null : all.get(0);
    }

    /** Все версии проекта для этой сборки: сначала выпуски, потом беты и альфы, внутри них новые впереди. */
    static List<Release> versions(Instance in, Content.Kind kind, String project) throws IOException {
        List<String> l = loaders(in, kind);
        String url = API + "/project/" + enc(project) + "/version?game_versions=" + enc(new Gson().toJson(List.of(in.mc)))
                + (l.isEmpty() ? "" : "&loaders=" + enc(new Gson().toJson(l)));
        List<Release> r = new ArrayList<>();
        for (JsonElement e : Net.json(url).getAsJsonArray()) {
            Release x = release(e.getAsJsonObject());
            if (x != null) r.add(x);
        }
        r.sort(Comparator.comparingInt((Release x) -> x.type.equals("release") ? 0 : x.type.equals("beta") ? 1 : 2));
        return r;
    }

    /** Мод по короткому имени из адреса страницы; null, если такого нет. */
    static Project mod(String slug) throws IOException {
        try {
            JsonObject o = Net.json(API + "/project/" + enc(slug)).getAsJsonObject();
            // Датапаки и плагины могут носить то же имя
            return "mod".equals(Json.str(o, "project_type")) ? new Project(Json.str(o, "id"), Json.str(o, "title", slug), "", "", null, 0) : null;
        } catch (Net.HttpError e) {
            if (e.code == 404) return null;
            throw e;
        }
    }

    /** Подходит ли выпуск сборке по словам его страницы. */
    static boolean listed(Instance in, Release r) {
        return r.games.contains(in.mc) && loaders(in, Content.Kind.MODS).stream().anyMatch(r.loaders::contains);
    }

    static Map<Path, Release> releases(Collection<Path> files) throws IOException {
        Map<String, Path> h = new LinkedHashMap<>();
        for (Path p : files) h.put(hash(p), p);
        Map<Path, Release> r = new HashMap<>();
        for (Known k : ask(h, "/version_files", Map.of())) r.put(k.file, k.release);
        return r;
    }

    /** Ставит проект и всё, что ему обязательно нужно. Возвращает имена скачанных файлов. */
    public static List<String> install(Instance in, Content.Kind kind, String project, Set<String> have, Job job) throws IOException {
        job.stage(t("Ищу подходящую версию"));
        Release first = best(in, kind, project);
        if (first == null) throw new IOException(t("Нет файла для Minecraft {0}{1}", in.mc, kind == Content.Kind.MODS ? t(" и {0}", in.loader().title) : ""));
        Map<String, Release> plan = needed(in, kind, first, have, new HashMap<>(), job);
        job.stage(t("Скачиваю {0}", plan.size() == 1 ? first.fileName : t("файлов: {0}", plan.size())));
        List<Net.File> files = new ArrayList<>();
        for (Release r : plan.values()) files.add(file(in, kind, r));
        Guard.fetch(in, files, job);
        return plan.values().stream().map(Release::fileName).toList();
    }

    /** Выпуск и всё, что ему обязательно нужно, по номерам проектов; сам он первый. have: что в сборке уже есть. known запоминает ответы между вызовами. */
    static Map<String, Release> needed(Instance in, Content.Kind kind, Release first, Set<String> have, Map<String, Release> known, Job job) throws IOException {
        Map<String, Release> plan = new LinkedHashMap<>();
        plan.put(first.project, first);
        Deque<Release> queue = new ArrayDeque<>(List.of(first));
        while (!queue.isEmpty()) for (Dependency d : queue.poll().dependencies) {
            if (!"required".equals(d.type)) continue;
            job.check();
            String need = d.project;
            if (need == null && d.version != null) need = Json.str(Net.json(API + "/version/" + enc(d.version)).getAsJsonObject(), "project_id");
            if (need == null || plan.containsKey(need) || have.contains(need)) continue;
            Release r = known.get(need);
            if (r == null) r = best(in, kind, need);
            // Мод для Quilt часто просит Fabric API, а в сборке уже может стоять его замена
            if (r == null) throw new Missing(t("Нужный этому моду мод {0} не выпущен для Minecraft {1}", title(need), in.mc));
            known.put(need, r);
            plan.put(need, r);
            queue.add(r);
        }
        return plan;
    }

    static Net.File file(Instance in, Content.Kind kind, Release r) throws IOException {
        if (r.fileName.contains("/") || r.fileName.contains("\\")) throw new IOException(t("Недопустимое имя файла: {0}", r.fileName));
        return new Net.File(r.url, FileUtil.inside(kind.dir(in), r.fileName), r.sha1, r.size);
    }

    private static String title(String project) {
        try {
            return "«" + Json.str(Net.json(API + "/project/" + enc(project)).getAsJsonObject(), "title", project) + "»";
        } catch (IOException e) {
            return project;
        }
    }

    private static Map<String, Path> hashes(Collection<Content.Item> items) throws IOException {
        Map<String, Path> r = new LinkedHashMap<>();
        for (Content.Item i : items) {
            if (!Files.isRegularFile(i.file())) continue;
            r.put(hash(i.file()), i.file());
        }
        return r;
    }

    static String hash(Path p) throws IOException {
        String key = p + "|" + Files.size(p) + "|" + Files.getLastModifiedTime(p).toMillis(), h = HASHES.get(key);
        if (h == null) HASHES.put(key, h = FileUtil.sha1(p));
        return h;
    }

    private static List<Known> ask(Map<String, Path> hashes, String path, Map<String, Object> more) throws IOException {
        if (hashes.isEmpty()) return List.of();
        Map<String, Object> body = new HashMap<>(more);
        body.put("hashes", hashes.keySet());
        body.put("algorithm", "sha1");
        List<Known> r = new ArrayList<>();
        for (var e : Net.postJson(API + path, body, Map.of()).getAsJsonObject().entrySet()) {
            Release rel = release(e.getValue().getAsJsonObject(), e.getKey());
            Path p = hashes.get(e.getKey());
            if (rel != null && p != null) r.add(new Known(p, rel));
        }
        return r;
    }

    /** Какие из файлов есть на Modrinth. */
    public static List<Known> identify(Collection<Content.Item> items) throws IOException {
        return ask(hashes(items), "/version_files", Map.of());
    }

    /** Версии по номерам. К номеру через «~» может быть приписано начало SHA-1 нужного файла. Пропавших с сайта в ответе нет. */
    static Map<String, Release> versions(Collection<String> marks) throws IOException {
        Map<String, Release> r = new HashMap<>();
        List<String> all = List.copyOf(marks);
        for (int i = 0; i < all.size(); i += 100) {
            List<String> part = all.subList(i, Math.min(all.size(), i + 100));
            Map<String, JsonObject> found = new HashMap<>();
            for (JsonElement e : Net.json(API + "/versions?ids=" + enc(new Gson().toJson(part.stream().map(m -> m.split("~")[0]).toList()))).getAsJsonArray())
                found.put(Json.str(e.getAsJsonObject(), "id"), e.getAsJsonObject());
            for (String m : part) {
                String[] p = m.split("~");
                Release x = found.containsKey(p[0]) ? release(found.get(p[0]), p.length > 1 ? p[1] : null) : null;
                if (x != null) r.put(m, x);
            }
        }
        return r;
    }

    /** Номер версии, по которому versions найдёт ровно этот файл. */
    static String mark(Known k) throws IOException {
        return k.release.main ? k.release.id : k.release.id + "~" + k.release.sha1.substring(0, 10);
    }

    /** Файлы, для которых вышла версия новее. */
    public static List<Known> updates(Instance in, Content.Kind kind, Collection<Content.Item> items) throws IOException {
        Map<String, Path> h = hashes(items);
        Map<String, Object> more = new HashMap<>(Map.of("game_versions", List.of(in.mc)));
        List<String> l = loaders(in, kind);
        more.put("loaders", l.isEmpty() ? kind == Content.Kind.SHADERS ? List.of("iris", "optifine", "canvas", "vanilla") : List.of("minecraft") : l);
        Map<Path, Release> now = new HashMap<>();
        for (Known k : ask(h, "/version_files", Map.of())) now.put(k.file, k.release);
        Map<Path, Known> found = new LinkedHashMap<>();
        // Стабильной версии предлагаем только стабильную, а бете ещё и более свежую бету
        more.put("version_types", List.of("release"));
        for (Known k : ask(h, "/version_files/update", more)) if (newer(k, now)) found.put(k.file, k);
        h.values().removeIf(p -> found.containsKey(p) || now.get(p) == null || now.get(p).type.equals("release"));
        more.remove("version_types");
        for (Known k : ask(h, "/version_files/update", more)) if (newer(k, now)) found.put(k.file, k);
        return List.copyOf(found.values());
    }

    private static boolean newer(Known k, Map<Path, Release> now) {
        Release old = now.get(k.file);
        return old != null && !old.id.equals(k.release.id) && k.release.date.compareTo(old.date) > 0;
    }

    public static void update(Instance in, Content.Kind kind, List<Known> list, Job job) throws IOException {
        job.stage(t("Обновляю"));
        Map<Path, Net.File> targets = new LinkedHashMap<>();
        for (Known k : list) {
            Net.File f = file(in, kind, k.release);
            Path to = k.file.toString().endsWith(".disabled") ? f.path().resolveSibling(k.release.fileName + ".disabled") : f.path();
            targets.put(to, new Net.File(f.url(), to, f.sha1(), f.size()));
        }
        Guard.fetch(in, targets.values(), job);
        for (Known k : list) if (!targets.containsKey(k.file)) Files.deleteIfExists(k.file);
    }

    // ---------- Готовые сборки ----------

    /** Описание самой большой сборки занимает пару мегабайт. */
    private static final int INDEX = 32 << 20;
    private static final Set<String> PACK_HOSTS = Set.of("cdn.modrinth.com", "github.com", "raw.githubusercontent.com", "gitlab.com");

    public static Page searchPacks(String query, int offset) throws IOException {
        JsonObject r = Net.json(API + "/search?limit=20&offset=" + offset + "&index=" + (query.isBlank() ? "downloads" : "relevance") + "&query=" + enc(query) + "&facets=" + enc("[[\"project_type:modpack\"]]")).getAsJsonObject();
        List<Project> items = new ArrayList<>();
        for (JsonElement e : Json.arr(r, "hits")) {
            JsonObject h = e.getAsJsonObject();
            items.add(new Project(Json.str(h, "project_id"), Json.str(h, "title"), Json.str(h, "description", ""), Json.str(h, "author", ""), Json.str(h, "icon_url"), Json.num(h, "downloads", 0)));
        }
        return new Page(items, (int) Json.num(r, "total_hits", items.size()));
    }

    // ---------- Серверы ----------

    /** Сервер из каталога. pack: номер версии сборки, с которой на него заходят, или null, если хватает обычной игры. offline: пускает без лицензии. */
    public record Server(String id, String name, String about, String iconUrl, String address, boolean offline, String pack, List<String> games, String best, int online, int max) {}

    public record ServerPage(List<Server> items, int total) {}

    public enum Order { PLAYERS("minecraft_java_server.ping.data.players_online"), PLAYED("minecraft_java_server.verified_plays_2w");
        final String index;

        Order(String index) {
            this.index = index;
        }
    }

    /** offline: только те, куда пускают без лицензии; lang: только на этом языке; packs: true с модами, false без них. Всё три могут быть «неважно»: false и null. */
    public static ServerPage servers(String query, boolean offline, String lang, Boolean packs, Order order, int offset) throws IOException {
        List<List<String>> facets = new ArrayList<>();
        facets.add(List.of("project_types:minecraft_java_server"));
        if (offline) facets.add(List.of("categories:offline-mode"));
        if (lang != null) facets.add(List.of("minecraft_server.languages:" + lang));
        if (packs != null) facets.add(List.of("minecraft_java_server.content.kind:" + (packs ? "modpack" : "vanilla")));
        JsonObject r = Net.json(API.replaceFirst("/v2$", "/v3") + "/search?limit=20&offset=" + offset + "&index=" + order.index + "&query=" + enc(query) + "&facets=" + enc(new Gson().toJson(facets))).getAsJsonObject();
        List<Server> items = new ArrayList<>();
        for (JsonElement e : Json.arr(r, "hits")) {
            JsonObject h = e.getAsJsonObject(), java = Json.obj(h, "minecraft_java_server"), content = Json.obj(java, "content"), now = Json.obj(Json.obj(java, "ping"), "data");
            String address = Servers.clean(Json.str(java, "address", "")), id = Json.str(h, "project_id"), kind = Json.str(content, "kind", "");
            if (address.isEmpty() || id == null) continue;
            String pack = kind.equals("modpack") ? Json.str(content, "version_id") : null;
            List<String> games = new ArrayList<>(strings(content, "supported_game_versions"));
            // Куда заходят с модами, но сборка не названа, или без единой версии игры: человек не узнает, с чем туда идти
            if (pack == null && games.isEmpty()) continue;
            String best = Json.str(content, "recommended_game_version"), name = Ping.plain(Json.str(h, "name", ""));
            items.add(new Server(id, name.isEmpty() ? address : name, Ping.plain(Json.str(h, "summary", "")), Json.str(h, "icon_url"), address, strings(h, "categories").contains("offline-mode"), pack,
                    games, best != null && games.contains(best) ? best : games.isEmpty() ? null : games.get(0), (int) Math.max(0, Json.num(now, "players_online", 0)), (int) Math.max(0, Json.num(now, "players_max", 0))));
        }
        return new ServerPage(items, (int) Json.num(r, "total_hits", items.size()));
    }

    /** Ставит сборку, с которой заходят на этот сервер. */
    public static Instance installServer(Server s, Job job) throws IOException {
        job.stage(t("Ищу последнюю версию"));
        Release r = release(Net.json(API + "/version/" + enc(s.pack)).getAsJsonObject());
        if (r == null || !r.fileName.endsWith(".mrpack")) throw new IOException(t("У этой сборки нет файла для установки"));
        return install(r, s.name, job);
    }

    /** Скачивает последнюю версию готовой сборки и ставит её. */
    public static Instance installPack(Project p, Job job) throws IOException {
        job.stage(t("Ищу последнюю версию"));
        Release latest = null;
        for (JsonElement e : Net.json(API + "/project/" + enc(p.id) + "/version").getAsJsonArray()) {
            Release r = release(e.getAsJsonObject());
            if (r == null || !r.fileName.endsWith(".mrpack")) continue;
            if (latest == null) latest = r;
            if (r.type.equals("release")) {
                latest = r;
                break;
            }
        }
        if (latest == null) throw new IOException(t("У этой сборки нет файла для установки"));
        return install(latest, p.title, job);
    }

    private static Instance install(Release r, String name, Job job) throws IOException {
        Path tmp = Files.createTempFile(Dirs.CACHE, "pack", ".mrpack");
        try {
            job.stage(t("Скачиваю описание сборки"));
            Net.download(new Net.File(r.url, tmp, r.sha1, r.size), job);
            return importPack(tmp, name, job);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Ставит сборку из файла .mrpack. */
    public static Instance importPack(Path pack, String name, Job job) throws IOException {
        JsonObject index;
        try (var z = new java.util.zip.ZipFile(pack.toFile())) {
            var e = z.getEntry("modrinth.index.json");
            if (e == null) throw new IOException(t("Это не сборка .mrpack: внутри нет modrinth.index.json"));
            try (var in = z.getInputStream(e)) {
                byte[] text = in.readNBytes(INDEX + 1);
                if (text.length > INDEX) throw new IOException(t("Файл сборки повреждён"));
                index = Json.parse(new String(text, StandardCharsets.UTF_8)).getAsJsonObject();
            }
        } catch (java.util.zip.ZipException e) {
            throw new IOException(t("Файл сборки повреждён"), e);
        }
        JsonObject deps = Json.obj(index, "dependencies");
        // Номера версий станут частью путей и адресов
        for (String k : deps == null ? Set.<String>of() : deps.keySet())
            if (!Versions.plain(Json.str(deps, k, ""))) throw new IOException(t("Файл сборки повреждён"));
        String mc = Json.str(deps, "minecraft");
        if (mc == null) throw new IOException(t("В сборке не указана версия Minecraft"));
        Loader loader = Loader.VANILLA;
        String version = null;
        for (var pair : Map.of("fabric-loader", Loader.FABRIC, "quilt-loader", Loader.QUILT, "forge", Loader.FORGE, "neoforge", Loader.NEOFORGE).entrySet()) {
            String v = Json.str(deps, pair.getKey());
            if (v != null) {
                loader = pair.getValue();
                version = v;
            }
        }
        Instance in = Instance.create(name != null ? name : Json.str(index, "name", t("Сборка")), mc, loader, version, "amethyst");
        try {
            List<Net.File> files = new ArrayList<>();
            for (JsonElement e : Json.arr(index, "files")) {
                JsonObject f = e.getAsJsonObject();
                if ("unsupported".equals(Json.str(Json.obj(f, "env"), "client"))) continue;
                String url = null;
                for (JsonElement d : Json.arr(f, "downloads")) {
                    String u = d.getAsString();
                    if (u.startsWith("https://") && PACK_HOSTS.contains(Net.host(u)) || System.getProperty("wave.modrinth") != null) {
                        url = u;
                        break;
                    }
                }
                if (url == null) throw new IOException(t("Сборка просит файл с неизвестного сайта: {0}", Json.str(f, "path")));
                files.add(new Net.File(url, FileUtil.inside(in.game(), Json.str(f, "path")), Json.str(Json.obj(f, "hashes"), "sha1"), Json.num(f, "fileSize", 0)));
            }
            job.stage(t("Скачиваю моды сборки"));
            Net.downloadAll(files, job, true);
            job.stage(t("Раскладываю настройки сборки"));
            FileUtil.unzip(pack, "overrides/", in.game(), n -> true);
            FileUtil.unzip(pack, "client-overrides/", in.game(), n -> true);
            try (var all = Files.walk(in.game())) {
                Guard.check(in.game(), all.filter(Files::isRegularFile).toList(), job);
            }
            return in;
        } catch (IOException | RuntimeException e) {
            FileUtil.deleteTree(in.dir());
            throw e;
        }
    }

    /** Сохраняет сборку в .mrpack: моды с Modrinth ссылками, остальное файлами. */
    public static void exportPack(Instance in, Path to, Job job) throws IOException {
        job.stage(t("Ищу моды на Modrinth"));
        JsonArray files = new JsonArray();
        Set<Path> linked = new HashSet<>();
        for (Content.Kind kind : Content.Kind.values()) {
            List<Content.Item> items = Content.list(in, kind).stream().filter(Content.Item::enabled).toList();
            List<Known> known;
            try {
                known = identify(items);
            } catch (IOException e) {
                // Без сети просто положим файлы внутрь
                known = List.of();
            }
            for (Known k : known) {
                JsonObject f = new JsonObject(), h = new JsonObject();
                f.addProperty("path", in.game().relativize(k.file).toString().replace('\\', '/'));
                h.addProperty("sha1", k.release.sha1);
                h.addProperty("sha512", sha512(k.file));
                f.add("hashes", h);
                JsonArray d = new JsonArray();
                d.add(k.release.url);
                f.add("downloads", d);
                f.addProperty("fileSize", Files.size(k.file));
                files.add(f);
                linked.add(k.file);
            }
        }
        JsonObject index = new JsonObject(), deps = new JsonObject();
        index.addProperty("formatVersion", 1);
        index.addProperty("game", "minecraft");
        index.addProperty("versionId", "1.0.0");
        index.addProperty("name", in.name);
        index.add("files", files);
        deps.addProperty("minecraft", in.mc);
        switch (in.loader()) {
            case FABRIC, QUILT -> deps.addProperty(in.loader + "-loader", in.loaderVersion);
            case FORGE, NEOFORGE -> deps.addProperty(in.loader, in.loaderVersion);
            default -> { }
        }
        index.add("dependencies", deps);
        job.stage(t("Собираю файл"));
        Path tmp = to.resolveSibling(to.getFileName() + ".part");
        try {
            try (var out = new java.util.zip.ZipOutputStream(Files.newOutputStream(tmp))) {
                out.putNextEntry(new java.util.zip.ZipEntry("modrinth.index.json"));
                out.write(Json.GSON.toJson(index).getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
                for (String d : new String[]{"mods", "resourcepacks", "shaderpacks", "config", "kubejs", "defaultconfigs"})
                    FileUtil.zipTree(in.game().resolve(d), "overrides/" + d + "/", out, p -> {
                        job.check();
                        return !linked.contains(p) && !p.toString().endsWith(".disabled");
                    });
                Path options = in.game().resolve("options.txt");
                if (Files.isRegularFile(options)) {
                    out.putNextEntry(new java.util.zip.ZipEntry("overrides/options.txt"));
                    Files.copy(options, out);
                    out.closeEntry();
                }
            }
            FileUtil.moveOver(tmp, to);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static String sha512(Path p) throws IOException {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-512").digest(Files.readAllBytes(p)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
