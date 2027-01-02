package wave.core;

import static wave.core.Lang.key;
import static wave.core.Lang.t;

import com.google.gson.JsonParseException;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.*;

/**
 * Ускоряет игру: ставит моды, которые рисуют тот же мир быстрее, упрощает картинку, снимает ограничение кадров.
 * Что было до этого, записывает в папку сборки, и всё можно вернуть.
 */
public final class Boost {
    public enum Step {MODS, LOOK, LIMIT, SHADERS, MEMORY, CARD}

    /** Насколько упростить картинку. */
    public enum Look {
        SOFT(key("Почти как сейчас")), HARD(key("Больше кадров"));

        public final String title;

        Look(String title) {
            this.title = title;
        }
    }

    /**
     * Зачем нужен мод. slugs: его имена на Modrinth, лучшее впереди: для разных загрузчиков и версий это делают разные моды.
     * ids: с чем из этого списка мод уже не нужен.
     */
    private enum Role {
        // Angelica для 1.7.10 здесь нет нарочно: при запуске игры она сама качает файлы мимо проверки на вирусы
        DRAW(List.of("sodium", "embeddium", "rubidium", "nothirium"), Set.of("sodium", "embeddium", "rubidium", "magnesium", "nothirium", "angelica", "vulkanmod", "canvas", "optifabric", "celeritas", "vintagium", "beddium")),
        THINK(List.of("lithium", "radium", "canary"), Set.of("lithium", "radium", "canary", "roadrunner")),
        SAVE(List.of("ferrite-core"), Set.of("ferritecore")),
        BATCH(List.of("immediatelyfast"), Set.of("immediatelyfast")),
        HIDE(List.of("entityculling"), Set.of("entityculling")),
        LOAD(List.of("modernfix"), Set.of("modernfix")),
        // Старому Sodium без него не даются моды со сложными блоками
        HELP(List.of("indium"), Set.of("indium"));

        final List<String> slugs;
        final Set<String> ids;

        Role(List<String> slugs, Set<String> ids) {
            this.slugs = slugs;
            this.ids = ids;
        }
    }

    private static final Map<String, String> NAMES = Map.ofEntries(Map.entry("sodium", "Sodium"), Map.entry("embeddium", "Embeddium"), Map.entry("rubidium", "Rubidium"), Map.entry("nothirium", "Nothirium"),
            Map.entry("lithium", "Lithium"), Map.entry("radium", "Radium"), Map.entry("canary", "Canary"), Map.entry("ferrite-core", "FerriteCore"),
            Map.entry("immediatelyfast", "ImmediatelyFast"), Map.entry("entityculling", "EntityCulling"), Map.entry("modernfix", "ModernFix"), Map.entry("indium", "Indium"));

    /** Мод, которого не хватает. releases: что пробовать, лучшее впереди. off: такой уже лежит в сборке выключенным. */
    public record Pick(Role role, String title, List<Modrinth.Release> releases, Path off) {}

    /**
     * Что мешает игре.
     * loader: загрузчик, который придётся поставить, или null. have: моды ускорения, которые уже стоят. trouble: почему не вышло узнать про моды.
     * limit: что ограничивает кадры, словами, или null. shaders: имя включённых шейдеров или null. memory: сколько МБ дать игре или 0.
     * card: видеокарт две, и Windows стоит попросить о мощной.
     */
    public record Plan(Loader loader, String loaderVersion, List<Pick> picks, List<String> have, String trouble, String limit, String shaders, int memory, boolean card) {
        public List<String> mods() {
            return picks.stream().map(Pick::title).toList();
        }
    }

    /** added: какие моды встали. left: какие не ужились с остальными и остались в стороне. */
    public record Result(List<String> added, List<String> left) {}

    /** Что было до ускорения. Записывается в boost.json. */
    private static final class Before {
        String loader, loaderVersion;
        /** Моды, которые поставил лаунчер, по их собственным именам; helpers: то, без чего они не работают. */
        Set<String> mods = new TreeSet<>(), helpers = new TreeSet<>();
        /** Моды, которые были выключены. */
        Set<String> off = new TreeSet<>();
        /** Строки options.txt: какими были (без строки значит, что её не было) и какими стали. */
        Map<String, String> was = new LinkedHashMap<>(), now = new LinkedHashMap<>();
        /** Настройки шейдеров: файл и то, что стояло в нём раньше: имя шейдеров или true. */
        Map<String, String> shaders = new LinkedHashMap<>();
        boolean memoryChanged, card;
        Integer memory;
        int memoryNow;

        boolean empty() {
            return loader == null && mods.isEmpty() && off.isEmpty() && now.isEmpty() && shaders.isEmpty() && !memoryChanged && !card;
        }
    }

    private Boost() {}

    // ---------- Что мешает ----------

    public static Plan plan(Instance in, Job job) throws IOException {
        job.stage(t("Смотрю, что мешает игре"));
        List<ModInfo> on = ModInfo.list(in, false), off = ModInfo.list(in, true);
        Options o = Options.of(in);
        String shaders = shaders(in, on);
        Loader loader = null;
        String version = null, trouble = null;
        List<Pick> picks = List.of();
        try {
            Instance as = in;
            if (in.loader() == Loader.VANILLA) {
                loader = Loader.suggest(in.mc);
                if (loader != Loader.VANILLA) as = in.with(loader, version = loader.versions(in.mc).get(0));
            }
            if (as.loader() != Loader.VANILLA) picks = picks(as, on, off, job);
            // Ради мелочей чистую игру на моды не переводим: нужен тот, который рисует мир
            if (in.loader() == Loader.VANILLA && picks.stream().noneMatch(p -> p.role == Role.DRAW)) {
                loader = null;
                version = null;
                picks = List.of();
            }
        } catch (IOException e) {
            trouble = Net.explain(e);
            loader = null;
            version = null;
        }
        if (in.loader() != Loader.VANILLA) loader = null;
        List<String> have = new ArrayList<>();
        for (Role r : Role.values()) for (ModInfo m : on) if (r != Role.HELP && is(m, r)) have.add(m.name);
        if (optifine(on)) have.add("OptiFine");
        return new Plan(loader, version, picks, have.stream().distinct().toList(), trouble, limit(o), shaders, memory(in, on.size() + picks.size()), Cards.worth());
    }

    private static boolean is(ModInfo m, Role r) {
        return m.units.stream().anyMatch(u -> r.ids.contains(u.id) || u.also.stream().anyMatch(r.ids::contains));
    }

    private static boolean optifine(List<ModInfo> mods) {
        return mods.stream().anyMatch(m -> m.file.getFileName().toString().toLowerCase(Locale.ROOT).matches("(preview_)?optifine.*"));
    }

    private static List<Pick> picks(Instance as, List<ModInfo> on, List<ModInfo> off, Job job) throws IOException {
        List<Role> roles = new ArrayList<>();
        for (Role r : Role.values()) {
            if (r == Role.HELP || on.stream().anyMatch(m -> is(m, r))) continue;
            // OptiFine рисует мир сам, и вместе с этими двумя игра не запустится
            if ((r == Role.DRAW || r == Role.BATCH) && optifine(on)) continue;
            roles.add(r);
        }
        List<Pick> found;
        try {
            found = new ArrayList<>(roles.parallelStream().map(r -> {
                try {
                    job.check();
                    return pick(as, r, off);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).filter(Objects::nonNull).toList());
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        boolean old = found.stream().anyMatch(p -> p.role == Role.DRAW && p.title.equals("Sodium") && p.off == null && OLD_SODIUM.matcher(p.releases.get(0).number()).find());
        if (old && on.stream().noneMatch(m -> is(m, Role.HELP))) {
            Pick p = pick(as, Role.HELP, off);
            if (p != null) found.add(p);
        }
        return found;
    }

    /** До 0.6 Sodium не понимал сложные блоки из Fabric API. */
    private static final Pattern OLD_SODIUM = Pattern.compile("(?:^|-)0\\.[0-5]\\.");

    private static Pick pick(Instance as, Role r, List<ModInfo> off) throws IOException {
        for (ModInfo m : off) if (is(m, r)) return new Pick(r, m.name, List.of(), m.file);
        for (String slug : r.slugs) {
            List<Modrinth.Release> all;
            try {
                all = Modrinth.versions(as, Content.Kind.MODS, slug);
            } catch (Net.HttpError e) {
                // Страницу убрали с сайта: попробуем следующий мод
                if (e.code == 404) continue;
                throw e;
            }
            // Сырой мод ставим, только когда другого способа рисовать быстрее нет
            List<Modrinth.Release> good = all.stream().filter(x -> x.type().equals("release") || r == Role.DRAW && x.type().equals("beta")).limit(4).toList();
            if (!good.isEmpty()) return new Pick(r, NAMES.get(slug), good, null);
        }
        return null;
    }

    private static String limit(Options o) {
        List<Options.Change> l = o.limit();
        if (l.isEmpty()) return null;
        for (Options.Change c : l) if (c.key().equals("maxFps") && c.from() != null) return t("Сейчас игра рисует не больше {0} кадров в секунду.", c.shown());
        return t("Сейчас игра подстраивает кадры под монитор, и на обычном их не больше 60.");
    }

    /** Что станет с картинкой, через запятую; null, если проще уже некуда. */
    public static String words(Instance in, Look look) throws IOException {
        List<String> r = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Options.Change c : Options.of(in).look(Options.Look.valueOf(look.name()))) {
            String s = switch (c.key()) {
                case "renderDistance" -> t("дальность {0} вместо {1}", c.wanted(), c.shown());
                case "viewDistance" -> t("дальность меньше");
                case "clouds", "renderClouds" -> c.wanted().equals("false") ? t("без облаков") : t("облака плоские");
                case "entityShadows" -> t("без кругов тени под мобами");
                case "particles" -> t("частиц меньше");
                case "fancyGraphics", "graphicsMode", "cutoutLeaves" -> t("листва без просветов");
                case "entityDistanceScaling" -> t("мобов видно не так далеко");
                default -> null;
            };
            if (s != null && seen.add(s)) r.add(s);
            else if (s == null) seen.add("");
        }
        return r.isEmpty() ? seen.isEmpty() ? null : t("мелочи, которых не видно") : String.join(", ", r);
    }

    private static int memory(Instance in, int mods) {
        int now = in.memoryMb(), need = mods > 120 ? 6144 : mods > 50 ? 4096 : Math.min(3072, Memory.recommended());
        // Половина памяти компьютера остаётся системе и видеокарте
        need = Math.min(need, Math.max(1024, Memory.TOTAL_MB / 2 / 512 * 512));
        if (Os.ARCH.equals("x86")) need = Math.min(need, 1024);
        if (now < need) return need;
        // Когда игре отдано почти всё, система начинает держать память на диске
        return now > Memory.TOTAL_MB * 3L / 4 && now > need ? need : 0;
    }

    // ---------- Шейдеры ----------

    private static final Pattern PACK = Pattern.compile("(?m)^[ \\t]*shaderPack[ \\t]*[=:][ \\t]*(\\S.*?)[ \\t\\r]*$"), ENABLED = Pattern.compile("(?m)^([ \\t]*enableShaders[ \\t]*[=:][ \\t]*)(\\w+)[ \\t\\r]*$");

    private static List<Path> shaderFiles(Instance in) {
        return Stream.of("config/iris.properties", "config/oculus.properties", "optionsshaders.txt").map(in.game()::resolve).filter(Files::isRegularFile).toList();
    }

    private static String shaders(Instance in, List<ModInfo> on) throws IOException {
        Set<String> ids = on.stream().flatMap(m -> m.units.stream()).map(u -> u.id).collect(Collectors.toSet());
        for (Path f : shaderFiles(in)) {
            String text = Files.readString(f, StandardCharsets.ISO_8859_1), n = f.getFileName().toString();
            if (n.equals("optionsshaders.txt") ? !optifine(on) : !ids.contains(n.substring(0, n.indexOf('.')))) continue;
            var pack = PACK.matcher(text);
            var enabled = ENABLED.matcher(text);
            if (!pack.find() || Set.of("OFF", "(internal)").contains(pack.group(1)) || enabled.find() && !enabled.group(2).equals("true")) continue;
            return new String(pack.group(1).getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8).replaceFirst("(?i)\\.zip$", "");
        }
        return null;
    }

    /** Меняет в настройках шейдеров значение на другое и отдаёт прежнее; null, если там и так не from. */
    private static String swap(Path f, Predicate<String> from, String to) throws IOException {
        String text = Files.readString(f, StandardCharsets.ISO_8859_1);
        boolean optifine = f.getFileName().toString().equals("optionsshaders.txt");
        var m = (optifine ? PACK : ENABLED).matcher(text);
        int at = optifine ? 1 : 2;
        if (!m.find() || !from.test(m.group(at))) return null;
        String was = m.group(at);
        Files.writeString(f, text.substring(0, m.start(at)) + to + text.substring(m.end(at)), StandardCharsets.ISO_8859_1);
        return was;
    }

    private static String off(Path f) {
        return f.getFileName().toString().equals("optionsshaders.txt") ? "OFF" : "false";
    }

    // ---------- Ускорение ----------

    /** Делает выбранное. Если моды поставить не вышло, сборка остаётся прежней целиком. */
    public static Result apply(Instance in, Plan p, Set<Step> steps, Look look, Job job) throws IOException {
        Before b = read(in);
        List<String> added = List.of(), left = List.of();
        if (steps.contains(Step.MODS) && !p.picks.isEmpty()) {
            Instance as = p.loader == null ? in : in.with(p.loader, p.loaderVersion);
            Installer i = new Installer(as, job);
            try {
                i.run(p.picks);
            } catch (IOException | RuntimeException e) {
                i.rollback();
                throw e;
            }
            added = i.titles();
            left = p.picks.stream().map(Pick::title).filter(x -> !i.titles().contains(x)).toList();
            i.write(b);
            if (p.loader != null && !i.titles().isEmpty()) {
                b.loader = in.loader;
                b.loaderVersion = in.loaderVersion;
                in.loader = p.loader.id;
                in.loaderVersion = p.loaderVersion;
            }
        }
        job.stage(t("Меняю настройки игры"));
        Options o = Options.of(in);
        List<Options.Change> changes = new ArrayList<>();
        if (steps.contains(Step.LOOK)) changes.addAll(o.look(Options.Look.valueOf(look.name())));
        if (steps.contains(Step.LIMIT)) changes.addAll(o.limit());
        for (Options.Change c : changes) {
            // После второго ускорения возвращать надо то, что было до первого
            if (!b.now.containsKey(c.key()) && c.from() != null) b.was.put(c.key(), c.from());
            b.now.put(c.key(), c.to());
            o.set(c.key(), c.to());
        }
        if (steps.contains(Step.SHADERS) && p.shaders != null) for (Path f : shaderFiles(in)) {
            String was = swap(f, v -> !v.equals(off(f)), off(f));
            if (was != null) b.shaders.put(f.getFileName().toString(), was);
        }
        if (steps.contains(Step.MEMORY) && p.memory > 0) {
            if (!b.memoryChanged) b.memory = in.memory;
            b.memoryChanged = true;
            in.memory = b.memoryNow = p.memory;
        }
        if (steps.contains(Step.CARD) && p.card) {
            Settings.get().strongCard(true);
            b.card = true;
        }
        if (b.empty()) return new Result(added, left);
        Json.write(file(in), b);
        in.save();
        if (!changes.isEmpty()) {
            if (o.fresh()) first(o, in, steps.contains(Step.LOOK) && look == Look.HARD);
            o.save();
        }
        return new Result(added, left);
    }

    /** Чего не хватает в файле, который игра увидит впервые. */
    private static void first(Options o, Instance in, boolean fast) {
        // Без номера версии игра считает файл старым и сама раскладывает прежнюю настройку графики на новые, поверх наших
        if (fast && VersionOrder.compare(in.mc, "1.21.11") >= 0) o.set("graphicsMode", "0");
        // Язык перед первым запуском лаунчер записывает, только пока файла настроек нет
        String lang = Lang.now().game;
        if (lang != null) o.set("lang", VersionOrder.compare(in.mc, "1.11") < 0 ? lang : lang.toLowerCase(Locale.ROOT));
    }

    /** Ставит моды по одному замыслу: какие не уживаются с остальными, берёт в другой версии, а если не вышло, убирает. */
    private static final class Installer {
        private static final class Mod {
            final Pick pick;
            /** Какую из версий пробуем. */
            int at = -1;
            /** Сам мод и то, без чего он не работает. */
            Map<String, Modrinth.Release> set = Map.of();
            boolean done;

            Mod(Pick pick) {
                this.pick = pick;
            }

            String file() {
                return pick.off != null ? pick.off.getFileName().toString().replaceFirst("\\.disabled$", "") : pick.releases.get(at).fileName();
            }
        }

        private final Instance in;
        private final Job job;
        private final Path dir;
        private final Set<String> files = new HashSet<>(), known;
        private final List<Mod> mods = new ArrayList<>();
        /** Файлы, которые мы положили, и к какому проекту каждый относится. */
        private final Map<String, String> put = new LinkedHashMap<>();
        private final Map<String, Modrinth.Release> answers = new HashMap<>();
        private final Set<String> projects = new HashSet<>(), enabled = new LinkedHashSet<>();

        Installer(Instance in, Job job) throws IOException {
            this.in = in;
            this.job = job;
            dir = Content.Kind.MODS.dir(in);
            Files.createDirectories(dir);
            try (var s = Files.list(dir)) {
                s.forEach(p -> files.add(p.getFileName().toString()));
            }
            known = marks(ModCheck.problems(in));
            if (!files.isEmpty()) for (Modrinth.Known k : Modrinth.identify(Content.list(in, Content.Kind.MODS))) if (!k.file().toString().endsWith(".disabled")) projects.add(k.release().project());
        }

        private static Set<String> marks(List<ModCheck.Problem> l) {
            return l.stream().map(Installer::mark).collect(Collectors.toSet());
        }

        private static String mark(ModCheck.Problem p) {
            return p.kind() + " " + p.mod().file.getFileName() + " " + (p.need() == null ? "" : p.need().id());
        }

        void run(List<Pick> picks) throws IOException {
            job.stage(t("Подбираю моды ускорения"));
            for (Pick p : picks) {
                Mod m = new Mod(p);
                if (next(m)) mods.add(m);
            }
            // Каждый круг хотя бы один мод берёт следующую версию или уходит, так что кругов не больше, чем версий
            while (true) {
                sync();
                List<ModCheck.Problem> bad = ModCheck.problems(in).stream().filter(p -> !known.contains(mark(p))).toList();
                if (bad.isEmpty()) break;
                List<Mod> guilty = mods.stream().filter(m -> bad.stream().anyMatch(p -> about(p, m))).toList();
                // Кто виноват, непонятно: надёжнее вернуть всё как было
                if (guilty.isEmpty()) guilty = List.copyOf(mods);
                // Помощник подстраивается под главный мод, а не наоборот
                List<Mod> helpers = guilty.stream().filter(m -> m.pick.role == Role.HELP).toList();
                for (Mod m : helpers.isEmpty() ? guilty : helpers) if (!next(m)) mods.remove(m);
            }
        }

        private boolean about(ModCheck.Problem p, Mod m) {
            Set<String> mine = new HashSet<>(Set.of(m.file()));
            for (Modrinth.Release r : m.set.values()) if (put.containsKey(r.fileName())) mine.add(r.fileName());
            List<ModInfo> who = new ArrayList<>(p.others());
            if (p.rivals() != null) who.addAll(p.rivals());
            who.add(p.mod());
            if (who.stream().anyMatch(x -> mine.contains(x.file.getFileName().toString()))) return true;
            return p.need() != null && m.pick.role.ids.contains(p.need().id());
        }

        /** Берёт следующую версию мода. */
        private boolean next(Mod m) throws IOException {
            if (m.pick.off != null) return m.at++ < 0;
            while (++m.at < m.pick.releases.size()) try {
                m.set = Modrinth.needed(in, Content.Kind.MODS, m.pick.releases.get(m.at), projects, answers, job);
                return true;
            } catch (Modrinth.Missing e) {
                // Нужного ему мода для этой версии игры нет: попробуем выпуск постарше
            }
            return false;
        }

        /** Приводит папку к тому, что выбрано: лишнее убирает, недостающее скачивает. */
        private void sync() throws IOException {
            Map<String, Modrinth.Release> want = new LinkedHashMap<>();
            for (Mod m : mods) want.putAll(m.set);
            Map<String, String> names = new HashMap<>();
            want.forEach((project, r) -> names.put(r.fileName(), project));
            for (String n : List.copyOf(put.keySet())) if (!names.containsKey(n)) {
                Files.deleteIfExists(dir.resolve(n));
                put.remove(n);
            }
            Set<String> on = mods.stream().filter(m -> m.pick.off != null).map(Mod::file).collect(Collectors.toSet());
            for (String n : List.copyOf(enabled)) if (!on.contains(n)) disable(n);
            for (String n : on) if (enabled.add(n)) Files.move(dir.resolve(n + ".disabled"), dir.resolve(n));
            List<Net.File> need = new ArrayList<>();
            for (Modrinth.Release r : want.values()) if (!files.contains(r.fileName()) && !put.containsKey(r.fileName())) need.add(Modrinth.file(in, Content.Kind.MODS, r));
            if (need.isEmpty()) return;
            job.stage(t("Скачиваю {0}", need.size() == 1 ? need.get(0).path().getFileName() : t("файлов: {0}", need.size())));
            for (Net.File f : need) put.put(f.path().getFileName().toString(), names.get(f.path().getFileName().toString()));
            Guard.fetch(in, need, job);
        }

        private void disable(String n) throws IOException {
            if (enabled.remove(n)) Files.move(dir.resolve(n), dir.resolve(n + ".disabled"));
        }

        void rollback() {
            try {
                for (String n : put.keySet()) Files.deleteIfExists(dir.resolve(n));
                for (String n : List.copyOf(enabled)) disable(n);
            } catch (IOException e) {
                System.err.println(e);
            }
        }

        List<String> titles() {
            return mods.stream().map(m -> m.pick.title).toList();
        }

        /** Запоминает моды по их собственным именам: после обновления файл будет называться иначе. */
        void write(Before b) throws IOException {
            Set<String> main = mods.stream().map(Mod::file).collect(Collectors.toSet());
            for (String n : put.keySet()) {
                String id = ModInfo.read(dir.resolve(n), in.loader(), in.mc).id();
                (main.contains(n) ? b.mods : b.helpers).add(id == null ? n : id);
            }
            for (String n : enabled) {
                String id = ModInfo.read(dir.resolve(n), in.loader(), in.mc).id();
                b.off.add(id == null ? n : id);
            }
        }
    }

    // ---------- Как было ----------

    private static Path file(Instance in) {
        return in.dir().resolve("boost.json");
    }

    private static Before read(Instance in) {
        Path f = file(in);
        if (Files.isRegularFile(f)) try {
            Before b = Json.GSON.fromJson(Json.read(f), Before.class);
            if (b != null && b.mods != null && b.helpers != null && b.off != null && b.was != null && b.now != null && b.shaders != null) return b;
        } catch (IOException | JsonParseException e) {
            System.err.println(f + ": " + e.getMessage());
        }
        return new Before();
    }

    public static boolean canUndo(Instance in) {
        return Files.isRegularFile(file(in)) && !read(in).empty();
    }

    /** Возвращает всё, что поменяло ускорение. То, что человек с тех пор изменил сам, остаётся. */
    public static void undo(Instance in) throws IOException {
        Before b = read(in);
        Path dir = Content.Kind.MODS.dir(in);
        List<ModInfo> on = ModInfo.list(in, false), all = new ArrayList<>(on);
        all.addAll(ModInfo.list(in, true));
        for (ModInfo m : all) if (is(m, b.mods)) Files.deleteIfExists(m.file);
        for (ModInfo m : on) if (is(m, b.off)) {
            Path to = dir.resolve(m.file.getFileName() + ".disabled");
            if (!Files.exists(to)) Files.move(m.file, to);
        }
        List<ModInfo> rest = all.stream().filter(m -> !is(m, b.mods) && !is(m, b.helpers)).toList();
        // Библиотека могла понадобиться моду, который поставили уже потом. Пока что-то убирается, её могли держать только наши же
        List<ModInfo> keep = new ArrayList<>(rest), helpers = new ArrayList<>(all.stream().filter(m -> is(m, b.helpers)).toList());
        for (boolean more = true; more; ) {
            more = false;
            for (ModInfo h : List.copyOf(helpers)) if (keep.stream().flatMap(m -> m.needs().stream()).anyMatch(n -> !n.breaks() && Stream.concat(h.units.stream(), h.nested.stream()).anyMatch(u -> u.is(n.id())))) {
                helpers.remove(h);
                keep.add(h);
                more = true;
            }
        }
        for (ModInfo h : helpers) Files.deleteIfExists(h.file);
        if (b.loader != null && keep.isEmpty()) {
            in.loader = b.loader;
            in.loaderVersion = b.loaderVersion;
        }
        if (b.memoryChanged && in.memory != null && in.memory == b.memoryNow) in.memory = b.memory;
        in.save();
        Options o = Options.of(in);
        boolean changed = false;
        for (var e : b.now.entrySet()) if (e.getValue().equals(o.get(e.getKey()))) {
            o.set(e.getKey(), b.was.get(e.getKey()));
            changed = true;
        }
        if (changed) o.save();
        for (Path f : shaderFiles(in)) {
            String was = b.shaders.get(f.getFileName().toString());
            if (was != null) swap(f, off(f)::equals, was);
        }
        if (b.card && Settings.get().strongCard) Settings.get().strongCard(false);
        Files.deleteIfExists(file(in));
    }

    private static boolean is(ModInfo m, Set<String> ids) {
        String id = m.id();
        return ids.contains(id == null ? m.file.getFileName().toString() : id);
    }
}
