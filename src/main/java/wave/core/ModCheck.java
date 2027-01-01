package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

/** Находит моды, с которыми игра не запустится: сверяет их требования так же, как это сделает загрузчик. */
public final class ModCheck {
    public enum Kind {BROKEN, LOADER, MISSING, VERSION, BREAKS, DUPLICATE, CRASHED, FOREIGN}

    /**
     * Одна проблема мода. have: что стоит сейчас (может быть null).
     * others: файлы, с которыми он не сходится, а у лишних копий остальные копии.
     * rivals: моды, которым нужна другая версия того же самого.
     */
    public record Problem(Kind kind, ModInfo mod, ModInfo.Need need, String have, List<ModInfo> others, List<ModInfo> rivals, String text) {
        Problem(Kind kind, ModInfo mod, ModInfo.Need need, String have, List<ModInfo> others, String text) {
            this(kind, mod, need, have, others, List.of(), text);
        }

        /** Игра с такой проблемой запускается, просто мод не работает. */
        public boolean harmless() {
            return kind == Kind.LOADER;
        }
    }

    /** Сборка глазами модов: что в ней есть кроме них самих. */
    static final class Setup {
        final Loader loader;
        final String mc;
        final String loaderVersion;
        /** Встроенное: сама игра, загрузчик, Java. null вместо версии значит «есть, но версия неизвестна». */
        final Map<String, String> builtin = new HashMap<>();
        /** Версии, которые загрузчик по собственному списку приравнивает к стоящим: NeoForge 1.21.1 принимает и моды для 1.21. */
        private final Map<String, String> same = new HashMap<>();
        /** Моды, чьи требования человек поправил сам в настройках Fabric. */
        final Set<String> trusted = new HashSet<>();
        /** Требования, о которых стало известно из журнала игры. */
        final Map<String, List<ModInfo.Need>> learned;

        Setup(Loader loader, String mc, String loaderVersion, String java, Set<String> trusted, Map<String, List<ModInfo.Need>> learned) {
            this.loader = loader;
            this.mc = mc;
            this.loaderVersion = loaderVersion;
            this.trusted.addAll(trusted);
            this.learned = learned;
            // Номера снимков загрузчики переводят в свои, поэтому сверяем только обычные версии
            builtin.put("minecraft", mc.matches("\\d+(\\.\\d+)+") ? mc : null);
            switch (loader) {
                case FABRIC, QUILT -> {
                    builtin.put("java", java);
                    builtin.put("fabricloader", loader == Loader.FABRIC ? loaderVersion : null);
                    builtin.put("mixinextras", null);
                    if (loader == Loader.QUILT) {
                        builtin.put("quilt_loader", loaderVersion);
                        builtin.put("quilt_base", null);
                    }
                }
                case FORGE -> {
                    // У старых сборок номер бывает с хвостом: 10.13.4.1614-1.7.10
                    String v = loaderVersion == null ? null : loaderVersion.replaceFirst("-.*", "");
                    builtin.put("forge", v);
                    builtin.put("Forge", v);
                    for (String s : new String[]{"fml", "mcp", "FML", "mod_MinecraftForge"}) builtin.put(s, null);
                }
                case NEOFORGE -> {
                    builtin.put("neoforge", loaderVersion);
                    if (mc.equals("1.20.1")) builtin.put("forge", loaderVersion);
                }
                default -> { }
            }
            if (loader == Loader.NEOFORGE) switch (mc) {
                case "1.21.1" -> same.putAll(Map.of("minecraft", "1.21", "neoforge", "21.0.166"));
                case "1.21.8" -> same.putAll(Map.of("minecraft", "1.21.7", "neoforge", "21.7.26-beta"));
                default -> { }
            }
            if (loader == Loader.FORGE) switch (mc) {
                case "1.19.2" -> same.putAll(Map.of("minecraft", "1.19.1", "forge", "42.0.9"));
                case "1.20.1" -> same.put("forge", "47.1.79");
                case "1.21.1" -> same.putAll(Map.of("minecraft", "1.21", "forge", "51.0.33"));
                default -> { }
            }
        }

        /** Выполнено ли требование к самой игре, загрузчику или Java. */
        boolean meets(ModInfo.Need n) {
            String have = builtin.get(n.id()), twin = same.get(n.id());
            return have == null || (n.rule().test(have) || twin != null && n.rule().test(twin)) != n.breaks();
        }

        Setup withLoader(String v) {
            Setup s = new Setup(loader, mc, v, builtin.get("java"), trusted, learned);
            return s;
        }

        boolean isLoader(String id) {
            return id.equals("fabricloader") || id.equals("quilt_loader") || id.equals("neoforge") || id.equalsIgnoreCase("forge");
        }

        static Setup of(Instance in, Map<String, List<ModInfo.Need>> learned) {
            String java = null;
            if (in.java == null || in.java.isBlank()) try {
                long major = Json.num(Json.obj(Versions.describe(in.mc), "javaVersion"), "majorVersion", 0);
                if (major > 0) java = String.valueOf(major);
            } catch (IOException e) {
                // описания версии ещё нет: про Java промолчим
            }
            Set<String> trusted = new HashSet<>();
            Path f = in.game().resolve("config/fabric_loader_dependencies.json");
            if (Files.isRegularFile(f)) try {
                JsonObject o = Json.obj(Json.read(f), "overrides");
                if (o != null) trusted.addAll(o.keySet());
            } catch (IOException e) {
                // с испорченным файлом Fabric разберётся сам
            }
            return new Setup(in.loader(), in.mc, in.loaderVersion, java, trusted, learned);
        }
    }

    private static final Map<String, String> NAMES = Map.ofEntries(Map.entry("fabric-api", "Fabric API"), Map.entry("fabric", "Fabric API"), Map.entry("sodium", "Sodium"),
            Map.entry("quilted_fabric_api", "Quilted Fabric API"), Map.entry("fabric-language-kotlin", "Fabric Language Kotlin"), Map.entry("kotlinforforge", "Kotlin for Forge"),
            Map.entry("cloth-config", "Cloth Config"), Map.entry("cloth-config2", "Cloth Config"), Map.entry("cloth_config", "Cloth Config"), Map.entry("architectury", "Architectury API"),
            Map.entry("geckolib", "GeckoLib"), Map.entry("geckolib3", "GeckoLib"), Map.entry("yet_another_config_lib_v3", "YetAnotherConfigLib"), Map.entry("modmenu", "Mod Menu"), Map.entry("curios", "Curios API"));

    private ModCheck() {}

    static String title(String id) {
        return NAMES.getOrDefault(id, id.startsWith("fabric-") && id.matches(".*-v\\d+") ? "Fabric API" : id);
    }

    /** Проблемы включённых модов сборки. Интернет для этого не нужен. */
    public static List<Problem> problems(Instance in) throws IOException {
        return problems(in, Map.of());
    }

    /** То же вместе с требованиями, о которых стало известно из журнала падения. */
    public static List<Problem> problems(Instance in, Map<String, List<ModInfo.Need>> learned) throws IOException {
        if (in.loader() == Loader.VANILLA) return List.of();
        return find(Setup.of(in, learned), ModInfo.list(in, false));
    }

    static List<Problem> find(Setup s, List<ModInfo> files) {
        List<Problem> r = new ArrayList<>();
        // Sinytra Connector запускает моды Fabric на Forge и NeoForge
        boolean connector = files.stream().anyMatch(m -> m.units.stream().anyMatch(u -> u.id.equals("connector") || u.id.equals("connectormod")));
        List<ModInfo> live = new ArrayList<>();
        for (ModInfo m : files) {
            if (m.broken) r.add(new Problem(Kind.BROKEN, m, null, null, List.of(), t("Файл повреждён.")));
            else if (!m.units.isEmpty()) {
                if (!m.serverOnly) live.add(m);
            } else if (!m.loaders.isEmpty() && !(connector && m.loaders.contains(Loader.FABRIC))) {
                boolean old = m.loaders.contains(s.loader);
                r.add(new Problem(Kind.LOADER, m, null, null, List.of(), old ? t("Сделан для другой версии игры, в сборке он не включится.")
                        : t("Сделан для {0}, а в сборке {1}: работать не будет.", m.loaders.stream().map(l -> l.title).collect(Collectors.joining(t(" и "))), s.loader.title)));
            }
        }
        if (s.loader == Loader.FORGE && ModInfo.legacy(s.mc)) {
            // Старый Forge с двумя копиями не запускается, остальные загрузчики молча берут одну
            Map<String, List<ModInfo>> same = new LinkedHashMap<>();
            for (ModInfo m : live) same.computeIfAbsent(m.id(), k -> new ArrayList<>()).add(m);
            for (List<ModInfo> l : same.values()) {
                if (l.size() < 2) continue;
                l.sort((a, b) -> newer(s.loader, a.version(), b.version()));
                live.removeAll(l.subList(1, l.size()));
                r.add(new Problem(Kind.DUPLICATE, l.get(0), null, null, List.copyOf(l.subList(1, l.size())), t("Лежит в нескольких копиях: {0}.", l.stream().map(m -> m.file.getFileName().toString()).collect(Collectors.joining(", ")))));
            }
        }
        new Choice(s, live, files.stream().filter(m -> m.serverOnly).toList()).problems(r);
        return r;
    }

    /** Порядок «новые впереди»; неизвестная версия идёт последней. */
    private static int newer(Loader l, String x, String y) {
        return x == null || y == null ? Boolean.compare(x == null, y == null) : VersionRule.compare(l, y, x);
    }

    /** Мод, который загрузчик может взять: лежащий отдельным файлом или вложенный в другой мод. */
    private static final class Candidate {
        final ModInfo file;
        final ModInfo.Unit unit;
        final boolean root;
        Candidate parent;

        Candidate(ModInfo file, ModInfo.Unit unit) {
            this.file = file;
            this.unit = unit;
            root = unit.parent == null;
        }

        Set<String> names() {
            if (unit.also.isEmpty()) return Set.of(unit.id);
            Set<String> r = new LinkedHashSet<>(Set.of(unit.id));
            r.addAll(unit.also);
            return r;
        }
    }

    private record Demand(Candidate from, ModInfo.Need need) {}

    /** Повторяет выбор загрузчика: одно имя достаётся одному моду, даже если их несколько в разных файлах. */
    private static final class Choice {
        private final Setup s;
        private final List<ModInfo> off;
        private final boolean fabric;
        private final Map<String, List<Candidate>> all = new LinkedHashMap<>();
        private Map<String, Candidate> pick = new LinkedHashMap<>();
        private final Map<String, List<Demand>> demands = new HashMap<>();

        Choice(Setup s, List<ModInfo> live, List<ModInfo> off) {
            this.s = s;
            this.off = off;
            fabric = s.loader == Loader.FABRIC || s.loader == Loader.QUILT;
            for (ModInfo m : live) {
                Map<ModInfo.Unit, Candidate> byUnit = new IdentityHashMap<>();
                for (List<ModInfo.Unit> l : List.of(m.units, m.nested)) for (ModInfo.Unit u : l) {
                    Candidate c = new Candidate(m, u);
                    byUnit.put(u, c);
                    for (String x : c.names()) all.computeIfAbsent(x, k -> new ArrayList<>()).add(c);
                }
                for (Candidate c : byUnit.values()) c.parent = byUnit.get(c.unit.parent);
            }
            // Fabric ценит отдельные файлы выше вложенных, Forge смотрит только на версию
            all.values().forEach(l -> l.sort((a, b) -> fabric && a.root != b.root ? a.root ? -1 : 1 : newer(s.loader, a.unit.version, b.unit.version)));
            // Выбор одного мода меняет требования к другим, поэтому повторяем, пока всё не уляжется
            for (int i = 0; i < 8; i++) {
                Map<String, Candidate> next = choose();
                demands.clear();
                for (Candidate c : new LinkedHashSet<>(next.values())) for (ModInfo.Need n : needs(c)) demands.computeIfAbsent(n.id(), k -> new ArrayList<>()).add(new Demand(c, n));
                boolean same = next.equals(pick);
                pick = next;
                if (same) break;
            }
        }

        private List<ModInfo.Need> needs(Candidate c) {
            if (s.trusted.contains(c.unit.id)) return List.of();
            List<ModInfo.Need> more = s.learned.get(c.unit.id);
            if (more == null || !c.root) return c.unit.needs;
            List<ModInfo.Need> r = new ArrayList<>(c.unit.needs);
            r.addAll(more);
            return r;
        }

        private Map<String, Candidate> choose() {
            Map<String, Candidate> r = new LinkedHashMap<>();
            // Мод, лежащий отдельным файлом, загрузчик обязан взять, если его не заменяет другой такой же
            all.forEach((id, l) -> {
                if (l.stream().noneMatch(c -> c.root && c.unit.id.equals(id))) return;
                if (r.values().stream().noneMatch(c -> c.root && c.unit.also.contains(id))) r.put(id, best(id, l));
            });
            for (Candidate c : List.copyOf(r.values())) for (String x : c.unit.also) {
                Candidate old = r.get(x);
                if (r.get(c.unit.id) == c && (old == null || !old.unit.also.contains(c.unit.id))) r.put(x, c);
            }
            // Вложенные Fabric берёт, только когда они кому-то нужны, а Forge всегда
            all.forEach((id, l) -> {
                if (r.containsKey(id) || fabric && demands.getOrDefault(id, List.of()).stream().allMatch(d -> d.need.breaks())) return;
                r.put(id, best(id, l));
            });
            return r;
        }

        private Candidate best(String id, List<Candidate> l) {
            if (!fabric || l.size() == 1) return l.get(0);
            Candidate top = null;
            int least = Integer.MAX_VALUE;
            for (Candidate c : l) {
                int bad = 0;
                for (Demand d : demands.getOrDefault(id, List.of())) if (!ok(d, c)) bad++;
                for (ModInfo.Need n : needs(c)) if (!s.meets(n)) bad++;
                if (bad < least) {
                    least = bad;
                    top = c;
                }
            }
            return top;
        }

        private static boolean ok(Demand d, Candidate c) {
            if (!d.need.breaks()) return d.need.rule().test(c.unit.version) && (d.need.part() == null || c.file.has(d.need.part()));
            return c.unit.version == null || !d.need.rule().test(c.unit.version);
        }

        void problems(List<Problem> out) {
            Search exact = fabric ? new Search() : null;
            if (exact != null && exact.run()) return;
            int before = out.size();
            Set<String> told = new HashSet<>();
            for (Candidate c : new LinkedHashSet<>(pick.values())) for (ModInfo.Need n : needs(c)) {
                Problem p = problem(c, n, pick.get(n.id()));
                if (p != null && told.add(p.mod.file + p.text)) out.add(p);
            }
            if (exact != null && !exact.tired && out.size() == before && exact.reason != null) out.add(exact.reason);
        }

        /** Требование к моду, которого нет на этой стороне игры, Fabric прощает. */
        private boolean forgiven(ModInfo.Need n) {
            for (ModInfo o : off) for (ModInfo.Unit u : o.units) if (u.id.equals(n.id()) && n.rule().test(u.version)) return true;
            return false;
        }

        /** Полный перебор: есть ли хоть один набор, который загрузчик примет. */
        private final class Search {
            private final Map<String, Candidate> taken = new HashMap<>();
            private final Map<String, List<Demand>> asked = new HashMap<>();
            private final Set<Candidate> chosen = new HashSet<>();
            /** Из каждого списка нужно взять хотя бы одного. */
            private final List<List<Candidate>> goals = new ArrayList<>();
            private int steps, deepest = -1;
            boolean tired;
            Problem reason;

            boolean run() {
                all.forEach((id, l) -> {
                    if (l.stream().anyMatch(c -> c.root)) goals.add(l);
                });
                return solve();
            }

            private boolean solve() {
                if (tired || ++steps > 20_000) {
                    tired = true;
                    return false;
                }
                List<Candidate> best = null;
                for (List<Candidate> g : goals) {
                    if (g.stream().anyMatch(chosen::contains)) continue;
                    List<Candidate> can = new ArrayList<>();
                    for (Candidate c : g) if (fits(c)) can.add(c);
                    if (can.isEmpty()) {
                        if (chosen.size() > deepest) {
                            deepest = chosen.size();
                            reason = why(g);
                        }
                        return false;
                    }
                    if (best == null || can.size() < best.size()) best = can;
                    if (best.size() == 1) break;
                }
                if (best == null) return true;
                for (Candidate c : best) {
                    int was = goals.size();
                    chosen.add(c);
                    for (String x : c.names()) taken.put(x, c);
                    for (ModInfo.Need n : needs(c)) if (!s.builtin.containsKey(n.id())) {
                        asked.computeIfAbsent(n.id(), k -> new ArrayList<>()).add(new Demand(c, n));
                        if (!n.breaks() && !n.optional() && all.containsKey(n.id())) goals.add(all.get(n.id()));
                    }
                    if (c.parent != null) goals.add(List.of(c.parent));
                    if (solve()) return true;
                    goals.subList(was, goals.size()).clear();
                    for (ModInfo.Need n : needs(c)) if (!s.builtin.containsKey(n.id())) asked.get(n.id()).removeIf(d -> d.from == c);
                    for (String x : c.names()) taken.remove(x);
                    chosen.remove(c);
                }
                return false;
            }

            private boolean fits(Candidate c) {
                for (String x : c.names()) {
                    if (taken.containsKey(x)) return false;
                    for (Demand d : asked.getOrDefault(x, List.of())) if (!ok(d, c)) return false;
                }
                for (ModInfo.Need n : needs(c)) if (problem(c, n, target(c, n)) != null) return false;
                return true;
            }

            /** Кто сейчас отвечает требованию; если ещё не выбран, годится любой, кто мог бы. */
            private Candidate target(Candidate c, ModInfo.Need n) {
                if (c.names().contains(n.id())) return c;
                Candidate x = taken.get(n.id());
                if (x != null || n.breaks()) return x;
                List<Candidate> l = all.getOrDefault(n.id(), List.of());
                return l.stream().filter(k -> ok(new Demand(c, n), k)).findFirst().orElse(l.isEmpty() ? null : l.get(0));
            }

            private Problem why(List<Candidate> goal) {
                for (Candidate c : goal) {
                    for (ModInfo.Need n : needs(c)) {
                        Problem p = problem(c, n, target(c, n));
                        if (p != null) return p;
                    }
                    for (String x : c.names()) for (Demand d : asked.getOrDefault(x, List.of())) if (!ok(d, c)) return problem(d.from, d.need, c);
                }
                for (Candidate c : goal) for (String x : c.names()) {
                    Candidate o = taken.get(x);
                    if (o != null && o.file != c.file) return new Problem(Kind.DUPLICATE, c.file, null, null, List.of(o.file), t("Выполняет ту же роль, что и {0}: вместе они не работают.", o.file.name));
                }
                return null;
            }
        }

        private Problem problem(Candidate c, ModInfo.Need n, Candidate x) {
            String rule = n.rule().text();
            ModInfo m = c.file;
            // Требование вложенного мода относится к файлу, но сказать об этом нужно честно
            String inside = c.root ? "" : t("Внутри лежит {0}: ", c.unit.id);
            if (s.builtin.containsKey(n.id())) {
                String have = s.builtin.get(n.id());
                if (s.meets(n)) return null;
                return new Problem(Kind.VERSION, m, n, have, List.of(), inside + switch (n.id()) {
                    case "minecraft" -> n.breaks() ? t("Не работает на Minecraft {0}.", have) : t("Сделан для Minecraft {0}, а в сборке {1}.", rule, have);
                    case "java" -> t("Нужна Java {0}, а у этой версии игры Java {1}.", rule, have);
                    default -> n.breaks() ? t("Не работает с {0} {1}.", s.loader.title, have) : t("Нужен {0} {1}, а стоит {2}.", s.loader.title, rule, have);
                });
            }
            String title = x == null || !x.root || !x.unit.id.equals(n.id()) ? title(n.id()) : x.file.name;
            if (x == null) {
                if (n.breaks() || n.optional() || forgiven(n) || all.values().stream().flatMap(List::stream).anyMatch(o -> o.file.maybe.contains(n.id()))) return null;
                return new Problem(Kind.MISSING, m, n, null, List.of(), inside + (title.equals(n.id()) ? t("Нужен мод {0}, а его нет.", (title + " " + rule).strip()) : t("Нужен {0}, а его нет.", (title + " " + rule).strip())));
            }
            if (ok(new Demand(c, n), x)) return null;
            List<Candidate> l = all.get(n.id());
            List<ModInfo> files = l.stream().map(c1 -> c1.file).distinct().toList();
            List<ModInfo> rivals = l.size() < 2 ? List.of() : demands.getOrDefault(n.id(), List.of()).stream().map(d -> d.from.file).filter(f -> f != m && !files.contains(f)).distinct().toList();
            if (n.part() != null) return new Problem(Kind.VERSION, m, n, x.unit.version, files, rivals, t("Не подходит к этой версии {0}: игра с ними падает.", title));
            String have = x.unit.version, shown = have == null ? "" : " " + have.replaceFirst("\\+.*", "");
            return new Problem(n.breaks() ? Kind.BREAKS : Kind.VERSION, m, n, have, files, rivals, inside + (n.breaks() ? t("Не уживается с {0}{1}.", title, shown) : have == null ? t("Нужен {0} {1}, а стоит другая версия.", title, rule) : t("Нужен {0} {1}, а стоит {2}.", title, rule, shown.strip())));
        }
    }

    /** Отпечаток набора проблем: по нему видно, что человек уже решил играть именно с ними. */
    public static String signature(List<Problem> list) {
        var md = FileUtil.sha1();
        list.stream().map(p -> p.mod.file.getFileName() + "|" + p.text).sorted().forEach(x -> md.update(x.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return FileUtil.hex(md);
    }
}
