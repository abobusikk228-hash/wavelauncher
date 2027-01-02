package wave.core;

import static wave.core.Lang.t;

import wave.core.ModCheck.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Подбирает версии модов, которые уживаются друг с другом. Берёт те же моды с Modrinth, скачивает кандидатов
 * и сверяет их собственные описания: номеру на странице верить нельзя. Мод выключает, только если подходящей версии нет.
 */
public final class ModFixer {
    public enum Act {REPLACE, ADD, ENABLE, DISABLE, REMOVE, LOADER}

    /** Одно изменение. from и to: версии, why: почему мод придётся выключить. */
    public record Change(Act act, String name, String from, String to, String why, Path file, Modrinth.Release release) {
        public String text() {
            return switch (act) {
                case REPLACE -> name + ": " + (from.isEmpty() || from.equals(to) ? t("взять {0} для этой сборки", to) : from + " → " + to);
                case LOADER -> name + ": " + from + " → " + to;
                case ADD -> t("{0} {1}: добавить", name, to);
                case ENABLE -> t("{0} {1}: включить", name, to);
                case REMOVE -> t("{0}: убрать лишнюю копию", (name + " " + from).strip());
                case DISABLE -> t("{0}: выключить. {1}", (name + " " + from).strip(), why);
            };
        }
    }

    /** crashed: файлы, на которых игра упала; второй раз их не предлагаем. */
    public record Plan(List<Change> changes, Set<String> crashed) {}

    private static final String LOADER = "@loader";
    /** Сколько вариантов пробуем для одной проблемы и сколько всего. */
    private static final int WIDTH = 10, NODES = 400;

    private static final class State {
        final Map<String, ModInfo> mods;
        final String loader;

        State(Map<String, ModInfo> mods, String loader) {
            this.mods = mods;
            this.loader = loader;
        }

        State with(String key, ModInfo m) {
            Map<String, ModInfo> n = new LinkedHashMap<>(mods);
            if (m == null) n.remove(key);
            else n.put(key, m);
            return new State(n, loader);
        }

        /** Два одинаковых набора дают одну и ту же строку. */
        String signature() {
            StringBuilder b = new StringBuilder(String.valueOf(loader));
            mods.forEach((k, v) -> b.append('\n').append(k).append('=').append(v.file));
            return b.toString();
        }
    }

    /** Решение или, если его нет, моды, которые в этом виноваты, и проблема, на которой всё встало. */
    private record Outcome(State ok, Set<String> core, Problem cause) {}

    private interface Take {
        State get() throws IOException;
    }

    /** Возможный ход: меняет одно место. get даёт null, если вариант не годится. */
    private record Move(String key, Take take) {}

    private final Instance in;
    private final Job job;
    private final Map<String, List<ModInfo.Need>> learned;
    /** Файлы, которые нужно заменить, хотя по описанию с ними всё хорошо. */
    private final Map<Path, Problem> guilty = new HashMap<>();
    private final Map<ModInfo, String> keys = new IdentityHashMap<>();
    private final Map<ModInfo, Modrinth.Release> releases = new IdentityHashMap<>();
    private final Map<String, String> projects = new HashMap<>();
    private final Map<String, List<Modrinth.Release>> versions = new HashMap<>();
    private final Map<String, ModInfo> loaded = new HashMap<>();
    private final Map<String, List<Modrinth.Project>> found = new HashMap<>();
    private final Map<String, Set<String>> failed = new HashMap<>();
    private final Map<String, ModInfo> before = new LinkedHashMap<>();
    private final List<ModInfo> off;
    private List<String> loaderVersions;
    private Setup setup;
    private int nodes;

    private ModFixer(Instance in, List<Problem> known, Map<String, List<ModInfo.Need>> learned, Job job) throws IOException {
        this.in = in;
        this.job = job;
        this.learned = learned;
        this.off = ModInfo.list(in, true);
        for (Problem p : known) if (p.kind() == Kind.CRASHED || p.kind() == Kind.FOREIGN) guilty.putIfAbsent(p.mod().file, p);
    }

    /** known: проблемы, которые человек видит; среди них могут быть найденные по журналу падения. */
    public static Plan plan(Instance in, List<Problem> known, Map<String, List<ModInfo.Need>> learned, Job job) throws IOException {
        return new ModFixer(in, known, learned, job).plan();
    }

    /**
     * Моды, чьи страницы на Modrinth не обещают работу с этой версией игры: первые подозреваемые, когда журнал молчит.
     * sure оставляет только явно чужие: 1.20 вместо 1.21, а не 1.21 вместо 1.21.1.
     */
    public static List<Problem> suspects(Instance in, boolean sure) throws IOException {
        String line = in.mc.replaceFirst("^(\\d+\\.\\d+).*", "$1");
        List<ModInfo> files = ModInfo.list(in, false);
        List<Problem> r = new ArrayList<>();
        var known = Modrinth.releases(files.stream().map(m -> m.file).toList());
        for (ModInfo m : files) {
            Modrinth.Release x = known.get(m.file);
            if (x == null || m.units.isEmpty() || Modrinth.listed(in, x)) continue;
            List<String> games = List.copyOf(x.games());
            if (sure && games.stream().anyMatch(g -> g.equals(line) || g.startsWith(line + "."))) continue;
            r.add(new Problem(Kind.FOREIGN, m, null, null, List.of(), games.contains(in.mc) ? t("По данным Modrinth этот файл не для {0}.", in.loader().title)
                    : t("По данным Modrinth этот файл для Minecraft {0}, а в сборке {1}.", games.size() > 3 ? t("{0} и ещё {1}", games.get(0), games.size() - 1) : String.join(", ", games), in.mc)));
        }
        return r;
    }

    private static Path cache() {
        return Dirs.CACHE.resolve("mods");
    }

    private Plan plan() throws IOException {
        job.stage(t("Ищу моды на Modrinth"));
        setup = Setup.of(in, learned);
        List<ModInfo> files = ModInfo.list(in, false);
        for (ModInfo m : files) {
            String key = m.file.getFileName().toString();
            before.put(key, m);
            keys.put(m, key);
        }
        var known = Modrinth.releases(files.stream().map(m -> m.file).toList());
        for (ModInfo m : files) {
            Modrinth.Release r = known.get(m.file);
            if (r == null) continue;
            releases.put(m, r);
            projects.put(keys.get(m), r.project());
        }
        State start = new State(new LinkedHashMap<>(before), in.loaderVersion);
        Map<String, String> why = new LinkedHashMap<>();
        start = dropCopies(start);
        State end;
        while (true) {
            nodes = 0;
            failed.clear();
            Outcome o = solve(start, 0);
            if (o.ok != null) {
                end = o.ok;
                break;
            }
            if (o.cause.kind() == Kind.FOREIGN) {
                // Подозрение не доказано, а замены нет: выключать такой мод не за что
                guilty.remove(o.cause.mod().file);
                continue;
            }
            String victim = victim(o, start);
            why.put(victim, o.cause.text());
            start = start.with(victim, null);
        }
        end = simplify(end, start, why);
        Set<String> crashed = new HashSet<>();
        for (Problem p : guilty.values()) if (p.kind() == Kind.CRASHED && p.mod().id() != null) crashed.add(p.mod().id() + " " + Modrinth.hash(p.mod().file));
        return new Plan(changes(end, why), crashed);
    }

    /** Раз уж меняем состав, заодно убираем лишние копии: их видно в списке, но загрузчик берёт одну. */
    private State dropCopies(State s) {
        Map<String, String> best = new HashMap<>();
        State r = s;
        for (var e : s.mods.entrySet()) {
            String id = e.getValue().id();
            if (id == null) continue;
            String old = best.get(id);
            if (old == null) {
                best.put(id, e.getKey());
                continue;
            }
            String a = s.mods.get(old).version(), b = e.getValue().version();
            boolean newer = b != null && (a == null || VersionRule.compare(in.loader(), b, a) > 0);
            r = r.with(newer ? old : e.getKey(), null);
            if (newer) best.put(id, e.getKey());
        }
        return r;
    }

    private List<Problem> check(State s) {
        List<Problem> r = new ArrayList<>();
        for (ModInfo m : s.mods.values()) {
            Problem p = guilty.get(m.file);
            if (p != null) r.add(p);
        }
        r.addAll(ModCheck.find(s.loader == null || s.loader.equals(setup.loaderVersion) ? setup : setup.withLoader(s.loader), List.copyOf(s.mods.values())));
        // Сначала то, что исправляется заменой самого мода: остальное после этого может решиться само
        r.sort(Comparator.comparingInt(p -> switch (p.kind()) {
            case BROKEN, LOADER, CRASHED, FOREIGN, DUPLICATE -> 0;
            default -> setup.builtin.containsKey(p.need().id()) && !setup.isLoader(p.need().id()) ? 1 : setup.builtin.containsKey(p.need().id()) ? 4 : p.kind() == Kind.MISSING ? 3 : 2;
        }));
        return r;
    }

    private String key(ModInfo m) {
        return keys.get(m);
    }

    private Outcome solve(State s, int depth) throws IOException {
        job.check();
        List<Problem> all = check(s);
        if (all.isEmpty()) return new Outcome(s, null, null);
        Problem p = all.get(0);
        Set<String> core = new HashSet<>();
        core.add(key(p.mod()));
        for (ModInfo o : p.others()) core.add(key(o));
        for (ModInfo o : p.rivals()) core.add(key(o));
        if (p.need() != null && setup.isLoader(p.need().id())) core.add(LOADER);
        if (++nodes > NODES || depth > 80) return new Outcome(null, core, p);
        for (Move m : moves(p, s)) {
            State t = m.take.get();
            if (t == null) continue;
            String sign = t.signature();
            Set<String> old = failed.get(sign);
            if (old == null) {
                Outcome o = solve(t, depth + 1);
                if (o.ok != null) return o;
                failed.put(sign, o.core);
                // Дальше споткнулись о другое: перебирать здешние варианты бесполезно
                if (!o.core.contains(m.key)) return o;
                old = o.core;
            }
            core.addAll(old);
        }
        return new Outcome(null, core, p);
    }

    // ---------- Ходы ----------

    private List<Move> moves(Problem p, State s) throws IOException {
        List<Move> r = new ArrayList<>();
        ModInfo.Need n = p.need();
        switch (p.kind()) {
            case BROKEN, LOADER, CRASHED, FOREIGN -> other(r, s, p.mod(), null, null);
            case DUPLICATE -> {
                for (ModInfo o : p.others()) r.add(new Move(key(o), () -> s.with(key(o), null)));
            }
            case MISSING -> {
                for (ModInfo m : off) if (has(m, n) && fits(m)) {
                    String k = m.file.getFileName().toString();
                    keys.put(m, k);
                    r.add(new Move(k, () -> s.mods.containsKey(k) ? null : s.with(k, m)));
                }
                install(r, s, p);
                other(r, s, p.mod(), null, null);
            }
            case VERSION, BREAKS -> {
                if (setup.isLoader(n.id()) && setup.builtin.containsKey(n.id())) {
                    if (loaderVersions == null) loaderVersions = in.loader().versions(in.mc);
                    for (String v : loaderVersions) if (n.rule().test(v) != n.breaks() && !v.equals(s.loader)) {
                        r.add(new Move(LOADER, () -> new State(s.mods, v)));
                        if (r.size() >= 3) break;
                    }
                    other(r, s, p.mod(), null, null);
                } else if (setup.builtin.containsKey(n.id())) other(r, s, p.mod(), null, null);
                else {
                    for (ModInfo o : p.others()) {
                        if (o.units.stream().noneMatch(u -> u.is(n.id())) && !n.breaks()) install(r, s, p);
                        if (o != p.mod()) other(r, s, o, n, p.mod());
                    }
                    other(r, s, p.mod(), null, null);
                    for (ModInfo o : p.rivals()) other(r, s, o, null, null);
                }
            }
        }
        return r;
    }

    private static boolean has(ModInfo m, ModInfo.Need n) {
        for (List<ModInfo.Unit> l : List.of(m.units, m.nested)) for (ModInfo.Unit u : l) if (u.is(n.id())) return n.rule().test(u.version) && (n.part() == null || m.has(n.part()));
        return false;
    }

    /** Подходит ли сам по себе: загрузчику, игре и Java. */
    private boolean fits(ModInfo m) {
        if (m.broken || m.units.isEmpty() || m.serverOnly) return false;
        for (ModInfo.Need n : m.needs()) if (!setup.isLoader(n.id()) && !setup.meets(n)) return false;
        return true;
    }

    /** Другие версии того же мода. want: какой должна стать версия (или, при breaks, какой быть не должна). */
    private void other(List<Move> out, State s, ModInfo m, ModInfo.Need want, ModInfo by) throws IOException {
        String key = key(m), project = project(m);
        if (project == null) return;
        ModInfo original = before.getOrDefault(key, m);
        long falls = in.crashed == null || original.id() == null ? 0 : in.crashed.stream().filter(x -> x.startsWith(original.id() + " ")).count();
        // Третий раз менять версию упавшего мода смысла нет: дело не в ней
        if (guilty.containsKey(m.file) && guilty.get(m.file).kind() == Kind.CRASHED && falls >= 2) return;
        // Кто бы ни жаловался, проверенную вместе с ним версию пробуем первой
        for (Modrinth.Release r : pinned(ranked(versions(project), want), project, by == null ? null : releases.get(by))) {
            Modrinth.Release now = releases.get(m);
            if (now != null && now.id().equals(r.id()) || in.crashed != null && in.crashed.contains(original.id() + " " + r.sha1())) continue;
            out.add(new Move(key, () -> {
                ModInfo x = load(key, r);
                if (x == null || !fits(x)) return null;
                // Имя может смениться только вместе с загрузчиком
                if (!original.units.isEmpty() && x.units.stream().noneMatch(u -> u.is(original.id())) && original.units.stream().noneMatch(u -> u.is(x.id()))) return null;
                if (want != null) for (ModInfo.Unit u : x.units) if (u.is(want.id()) && (want.rule().test(u.version) == want.breaks() || want.part() != null && !x.has(want.part()))) return null;
                return s.with(key, x);
            }));
        }
    }

    private void install(List<Move> out, State s, Problem p) throws IOException {
        for (Modrinth.Project pr : search(p)) {
            String key = "+" + pr.id();
            if (s.mods.containsKey(key) || s.mods.keySet().stream().anyMatch(k -> pr.id().equals(projects.get(k)))) continue;
            projects.put(key, pr.id());
            int tries = 0;
            for (Modrinth.Release r : pinned(ranked(versions(pr.id()), p.need()), pr.id(), releases.get(p.mod()))) {
                out.add(new Move(key, () -> {
                    ModInfo x = load(key, r);
                    return x != null && fits(x) && has(x, p.need()) ? s.with(key, x) : null;
                }));
                if (++tries >= WIDTH) break;
            }
        }
    }

    // ---------- Каталог ----------

    private List<Modrinth.Release> versions(String project) throws IOException {
        List<Modrinth.Release> l = versions.get(project);
        if (l == null) {
            try {
                l = Modrinth.versions(in, Content.Kind.MODS, project);
            } catch (Net.HttpError e) {
                if (e.code != 404) throw e;
                l = List.of();
            }
            versions.put(project, l);
        }
        return l;
    }

    /** Впереди версии, которые, судя по номеру, подойдут: так меньше скачивать. Решает всё равно описание внутри файла. */
    private List<Modrinth.Release> ranked(List<Modrinth.Release> list, ModInfo.Need want) {
        if (want == null) return list.subList(0, Math.min(WIDTH, list.size()));
        List<Modrinth.Release> yes = new ArrayList<>(), maybe = new ArrayList<>();
        for (Modrinth.Release r : list) (want.rule().test(guess(r.number())) != want.breaks() ? yes : maybe).add(r);
        List<Modrinth.Release> all = new ArrayList<>(yes.subList(0, Math.min(WIDTH, yes.size())));
        all.addAll(maybe.subList(0, Math.min(3, maybe.size())));
        return all;
    }

    /** Номер мода без приписок: из mc1.21.1-0.6.0-fabric получается 0.6.0. */
    String guess(String number) {
        if (number.length() > 200) return number;
        String s = number.replaceAll("(?i)[+_-]?(mc|minecraft)[-_]?\\d+(\\.(\\d+|x))*", " ").replaceAll("(?i)(neo)?forge|fabric|quilt", " ")
                .replaceAll("(?<![\\d.])" + java.util.regex.Pattern.quote(in.mc) + "(?![\\d.])", " ").replaceAll("^[\\s+_-]*v?|[\\s+_-]+$", "").replaceFirst("\\s.*", "");
        s = s.replaceFirst("[+_-]+$", "");
        return s.isEmpty() ? number : s;
    }

    /** Авторы иногда указывают на странице точную версию соседа, с которой мод собран. */
    private List<Modrinth.Release> pinned(List<Modrinth.Release> list, String project, Modrinth.Release by) {
        if (by == null) return list;
        List<Modrinth.Release> r = new ArrayList<>(list);
        for (Modrinth.Dependency d : by.dependencies()) if (project.equals(d.project()) && d.version() != null)
            versions.getOrDefault(project, List.of()).stream().filter(x -> x.id().equals(d.version())).findFirst().ifPresent(x -> {
                r.remove(x);
                r.add(0, x);
            });
        return r;
    }

    private String project(ModInfo m) throws IOException {
        String key = key(m);
        if (projects.containsKey(key)) return projects.get(key);
        // Файла нет на Modrinth (его могли скачать с другого сайта), но сам мод там может быть
        String found = null;
        // У испорченного файла осталось только имя: sodium-fabric-0.6.jar значит sodium
        String id = m.id() != null ? m.id() : m.file.getFileName().toString().replaceFirst("(?i)([-_+ .](mc|fabric|neoforge|forge|quilt)\\b|[-_+ .]?v?\\d|\\.jar$).*", "").toLowerCase(Locale.ROOT);
        for (String slug : slugs(id, m.name)) {
            Modrinth.Project p = Modrinth.mod(slug);
            if (p == null) continue;
            for (Modrinth.Release r : versions(p.id()).stream().limit(1).toList()) {
                ModInfo x = load(key, r);
                if (x != null && (m.id() == null || x.units.stream().anyMatch(u -> u.is(m.id())))) found = p.id();
            }
            if (found != null) break;
        }
        projects.put(key, found);
        return found;
    }

    private static Set<String> slugs(String id, String name) {
        Set<String> r = new LinkedHashSet<>();
        r.add(id);
        r.add(id.replace('_', '-'));
        if (name != null) r.add(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", ""));
        r.removeIf(s -> !s.matches("[\\w!@$()`.+,\"\\-']{3,64}"));
        return r;
    }

    private static final Map<String, String> ALIASES = Map.of("fabric", "fabric-api", "quilted_fabric_api", "qsl", "cloth-config2", "cloth-config", "yet_another_config_lib_v3", "yacl",
            "yet-another-config-lib", "yacl", "kotlinforforge", "kotlin-for-forge", "geckolib3", "geckolib", "architectury", "architectury-api");

    /** Где взять недостающий мод: по его имени и по зависимостям, которые автор указал на странице. */
    private List<Modrinth.Project> search(Problem p) throws IOException {
        String id = p.need().id();
        List<Modrinth.Project> known = found.get(id);
        if (known != null) return known;
        Map<String, Modrinth.Project> r = new LinkedHashMap<>();
        Set<String> slugs = new LinkedHashSet<>();
        if (ALIASES.containsKey(id)) slugs.add(ALIASES.get(id));
        else if (id.startsWith("fabric-") && id.matches(".*-v\\d+")) slugs.add("fabric-api");
        slugs.addAll(slugs(id, null));
        for (String s : slugs) {
            Modrinth.Project x = Modrinth.mod(s);
            if (x != null) r.putIfAbsent(x.id(), x);
        }
        Modrinth.Release of = releases.get(p.mod());
        if (of != null) for (Modrinth.Dependency d : of.dependencies())
            if ("required".equals(d.type()) && d.project() != null && !projects.containsValue(d.project()) && !r.containsKey(d.project())) {
                Modrinth.Project x = Modrinth.mod(d.project());
                if (x != null) r.put(x.id(), x);
            }
        List<Modrinth.Project> l = List.copyOf(r.values());
        found.put(id, l);
        return l;
    }

    /** Скачивает кандидата и читает его описание. */
    private ModInfo load(String key, Modrinth.Release r) throws IOException {
        String id = key + "|" + r.id();
        if (loaded.containsKey(id)) return loaded.get(id);
        ModInfo m = null;
        if (r.fileName().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            Path file = cache().resolve(r.sha1() + ".jar");
            if (!Files.isRegularFile(file)) {
                job.stage(t("Примеряю {0}", r.fileName()));
                job.total.set(r.size());
                Net.download(new Net.File(r.url(), file, r.sha1(), r.size()), job);
            }
            m = ModInfo.read(file, in.loader(), in.mc);
            // Один файл может пригодиться дважды, а ключ у каждого места свой
            if (keys.containsKey(m) && !keys.get(m).equals(key)) m = null;
            else {
                keys.put(m, key);
                releases.put(m, r);
            }
        }
        loaded.put(id, m);
        return m;
    }

    // ---------- Когда подходящего нет ----------

    /** Кого выключить: того, чьё требование не выполнить, а в ссоре двоих того, кто меньше нужен остальным. */
    private String victim(Outcome o, State start) {
        Problem p = o.cause;
        String a = key(p.mod());
        if (p.others().size() == 1 && (p.kind() == Kind.BREAKS || p.kind() == Kind.VERSION)) {
            String b = key(p.others().get(0));
            if (start.mods.containsKey(b) && (!start.mods.containsKey(a) || p.kind() == Kind.BREAKS && dependents(b, start) <= dependents(a, start))) return b;
        }
        if (start.mods.containsKey(a)) return a;
        // Встали на моде, который сами же и добавили: виноват тот, кому он понадобился
        return o.core.stream().filter(start.mods::containsKey).min(Comparator.comparingInt((String k) -> dependents(k, start)).thenComparing(k -> k))
                .orElseGet(() -> key(check(start).get(0).mod()));
    }

    private static int dependents(String key, State s) {
        ModInfo m = s.mods.get(key);
        int n = 0;
        for (ModInfo x : s.mods.values()) if (x != m) for (ModInfo.Need d : x.needs()) if (!d.breaks() && !d.optional() && m.units.stream().anyMatch(u -> u.is(d.id()))) n++;
        return n;
    }

    /** Убирает из решения всё, без чего можно обойтись: поиск мог поменять лишнее. */
    private State simplify(State end, State start, Map<String, String> why) {
        for (String k : List.copyOf(end.mods.keySet())) {
            ModInfo was = start.mods.get(k);
            if (end.mods.get(k) == was) continue;
            State t = end.with(k, was);
            if (check(t).isEmpty()) end = t;
        }
        // Выключенный раньше мод мог подойти к тому, что получилось в конце
        for (String k : List.copyOf(why.keySet())) {
            State t = end.with(k, before.get(k));
            if (check(t).isEmpty()) {
                end = t;
                why.remove(k);
            }
        }
        State t = new State(end.mods, in.loaderVersion);
        return Objects.equals(end.loader, t.loader) || !check(t).isEmpty() ? end : t;
    }

    private List<Change> changes(State end, Map<String, String> why) {
        List<Change> r = new ArrayList<>();
        if (!Objects.equals(end.loader, in.loaderVersion)) r.add(new Change(Act.LOADER, in.loader().title, in.loaderVersion, end.loader, null, null, null));
        before.forEach((k, m) -> {
            ModInfo now = end.mods.get(k);
            if (now == m) return;
            if (now != null) r.add(new Change(Act.REPLACE, now.name, m.shortVersion(), now.shortVersion(), null, m.file, releases.get(now)));
            else if (why.containsKey(k)) r.add(new Change(Act.DISABLE, m.name, m.shortVersion(), null, why.get(k), m.file, null));
            else if (end.mods.values().stream().anyMatch(o -> Objects.equals(o.id(), m.id()))) r.add(new Change(Act.REMOVE, m.name, m.shortVersion(), null, null, m.file, null));
            else r.add(new Change(Act.DISABLE, m.name, m.shortVersion(), null, t("Его роль выполняет другой мод."), m.file, null));
        });
        end.mods.forEach((k, m) -> {
            if (before.containsKey(k)) return;
            boolean there = !k.startsWith("+");
            r.add(new Change(there ? Act.ENABLE : Act.ADD, m.name, null, m.shortVersion(), null, there ? m.file : null, there ? null : releases.get(m)));
        });
        r.sort(Comparator.comparing(c -> c.act == Act.DISABLE));
        return r;
    }

    // ---------- Применение и отмена ----------

    /** Запись о последнем подборе: по ней всё можно вернуть. */
    private static final class Undo {
        String loaderVersion;
        List<String> added = new ArrayList<>(), saved = new ArrayList<>();
        /** Новое имя файла и прежнее. */
        Map<String, String> renamed = new LinkedHashMap<>();
        Set<String> crashed;
    }

    /** Сколько последних подборов можно отменить. */
    private static final int STEPS = 5;

    /** Папки с прежними модами, от старого подбора к новому: mods-before-fix/1, 2 и так далее. */
    private static List<Path> steps(Instance in) {
        Path dir = in.dir().resolve("mods-before-fix");
        if (!Files.isDirectory(dir)) return new ArrayList<>();
        try (var s = Files.list(dir)) {
            return s.filter(p -> p.getFileName().toString().matches("\\d{1,9}") && Files.isRegularFile(p.resolve("undo.json")))
                    .sorted(Comparator.comparingInt(p -> Integer.parseInt(p.getFileName().toString()))).collect(Collectors.toCollection(ArrayList::new));
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    public static boolean canUndo(Instance in) {
        return !steps(in).isEmpty();
    }

    /** Меняет моды по плану. Прежние файлы остаются в папке сборки: несколько последних подборов можно отменить. */
    public static void apply(Instance in, Plan plan, Job job) throws IOException {
        job.stage(t("Меняю моды"));
        List<Path> steps = steps(in);
        Path mods = Content.Kind.MODS.dir(in);
        Path keep = in.dir().resolve("mods-before-fix").resolve(String.valueOf(steps.isEmpty() ? 1 : Integer.parseInt(steps.get(steps.size() - 1).getFileName().toString()) + 1));
        // Файлы уже скачаны при подборе; если кэш успели почистить, скачаем ещё раз
        for (Change c : plan.changes) if (c.release != null) Net.download(new Net.File(c.release.url(), cache().resolve(c.release.sha1() + ".jar"), c.release.sha1(), c.release.size()), job);
        Map<Path, String> fresh = new LinkedHashMap<>();
        for (Change c : plan.changes) if (c.release != null) fresh.put(cache().resolve(c.release.sha1() + ".jar"), c.release.fileName());
        Guard.check(cache(), fresh, job);
        FileUtil.deleteTree(keep);
        Files.createDirectories(keep);
        Undo u = new Undo();
        u.loaderVersion = in.loaderVersion;
        u.crashed = in.crashed;
        try {
            for (Change c : plan.changes) {
                String name = c.file == null ? null : mods.relativize(c.file).toString();
                switch (c.act) {
                    case REPLACE, REMOVE -> {
                        u.saved.add(name);
                        Json.write(keep.resolve("undo.json"), u);
                        Files.createDirectories(keep.resolve(name).getParent());
                        Files.move(c.file, keep.resolve(name));
                    }
                    case DISABLE, ENABLE -> {
                        String to = c.act == Act.DISABLE ? name + ".disabled" : name.substring(0, name.length() - 9);
                        if (Files.exists(mods.resolve(to))) throw new IOException(t("Рядом уже есть файл {0}", to));
                        u.renamed.put(to, name);
                        Json.write(keep.resolve("undo.json"), u);
                        Files.move(c.file, mods.resolve(to));
                    }
                    default -> { }
                }
            }
            for (Change c : plan.changes) if (c.release != null) {
                String name = c.release.fileName();
                Path to = FileUtil.inside(mods, name);
                if (Files.exists(to)) to = FileUtil.free(mods, name.replaceFirst("(?i)\\.jar$", ""), ".jar");
                u.added.add(to.getFileName().toString());
                Json.write(keep.resolve("undo.json"), u);
                Files.copy(cache().resolve(c.release.sha1() + ".jar"), to);
            }
            for (Change c : plan.changes) if (c.act == Act.LOADER) in.loaderVersion = c.to;
            Json.write(keep.resolve("undo.json"), u);
            if (!plan.crashed.isEmpty()) {
                in.crashed = new TreeSet<>(in.crashed == null ? Set.of() : in.crashed);
                in.crashed.addAll(plan.crashed);
            }
            in.save();
        } catch (IOException | RuntimeException e) {
            if (Files.exists(keep.resolve("undo.json"))) undo(in, keep);
            throw e;
        }
        try {
            for (int i = 0; i <= steps.size() - STEPS; i++) FileUtil.deleteTree(steps.get(i));
            FileUtil.deleteTree(cache());
        } catch (IOException e) {
            // лишние файлы не мешают
        }
    }

    /** Возвращает моды такими, какими они были до последнего подбора. */
    public static void undo(Instance in) throws IOException {
        List<Path> steps = steps(in);
        if (steps.isEmpty()) throw new IOException(t("Прежние моды не сохранились"));
        undo(in, steps.get(steps.size() - 1));
    }

    private static void undo(Instance in, Path keep) throws IOException {
        Path mods = Content.Kind.MODS.dir(in);
        Undo u = Json.GSON.fromJson(Json.read(keep.resolve("undo.json")), Undo.class);
        for (String n : u.added) Files.deleteIfExists(FileUtil.inside(mods, n));
        for (var e : u.renamed.entrySet()) {
            Path from = FileUtil.inside(mods, e.getKey()), to = FileUtil.inside(mods, e.getValue());
            if (Files.exists(from) && !Files.exists(to)) Files.move(from, to);
        }
        for (String n : u.saved) {
            Path from = FileUtil.inside(keep, n), to = FileUtil.inside(mods, n);
            if (!Files.exists(from)) continue;
            Files.createDirectories(to.getParent());
            // Место занял файл, который положили уже после подбора: оставляем оба, прежний выключенным
            if (Files.exists(to) && Files.mismatch(from, to) >= 0) to = FileUtil.free(mods, n.replaceFirst("(?i)\\.jar$", ""), ".jar.disabled");
            if (!Files.exists(to)) Files.move(from, to);
        }
        in.loaderVersion = u.loaderVersion;
        in.crashed = u.crashed;
        in.save();
        FileUtil.deleteTree(keep);
    }
}
