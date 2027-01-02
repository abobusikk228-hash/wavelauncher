package wave.core;

import static wave.core.Lang.t;

import wave.core.ModCheck.*;

import java.io.IOException;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * Находит по журналу моды, из-за которых игра упала. Описания модов иногда врут: мод обещает,
 * что уживётся с соседом, а на деле ищет в нём то, чего там уже нет.
 */
public final class ModCrash {
    /** learned: требования, которых нет в описаниях; ключ это имя мода. */
    public record Result(List<Problem> problems, Map<String, List<ModInfo.Need>> learned) {}

    private static final Pattern FRAME = Pattern.compile("\\n[^\\n]*?\\bat (?:TRANSFORMER/([\\w-]+)@[^/\\s]*/|[^\\s(]*/)?([\\w.$]+)\\.([\\w$<>]+)\\(");
    private static final Pattern MIXED = Pattern.compile("^(?:handler|redirect|modify\\w*|wrap\\w*|localvar|constant|args?|md\\w*)\\$\\w+\\$([a-z][\\w-]*)\\$");
    private static final Pattern NO_CLASS = Pattern.compile("NoClassDefFoundError: (?!Could not init)L?([\\w/.$]+)"),
            NO_METHOD = Pattern.compile("NoSuchMethodError: (?:'[^'\\n]*?(?<![\\w.$])([\\w.$]+)\\.([\\w$<>]+)\\(|(?:[^\\s(]*/)?([\\w.$]+)\\.([\\w$<>]+)\\()"),
            NO_FIELD = Pattern.compile("NoSuchFieldError: Class ([\\w.$]+) does not have member field '\\S+ ([\\w$]+)'");
    /**
     * Места, где загрузчик сам называет виноватого, от самых верных к менее верным. Начало строки и первое подходящее
     * слово ищутся один раз, без возвратов: строку мог написать и недруг, чтобы лаунчер над ней завис.
     */
    private static final Pattern[] BLAME = {
            Pattern.compile("Mixin apply for mod ([\\w-]+) failed"),
            Pattern.compile("(?m)^(?>[^\\n]*?(?:Exception|Error|failed|FAILED))[^\\n]* from mod ([\\w-]+)"),
            Pattern.compile("due to errors, provided by '([\\w-]+)'"),
            Pattern.compile("(?m)^(?>[^\\n]*?Failure message: )[^\\n]*\\(([\\w-]+)\\) (?:has failed|encountered)"),
            Pattern.compile("Failed to create mod instance\\. ModID: ([\\w-]+)"),
            Pattern.compile("(?m)^(?>[^\\n]*?Caught exception from )[^\\n]*\\(([\\w-]+)\\)"),
            Pattern.compile("Mod(?:File| File)?: [^\\n]*\\n\\s*Failure message: [^\\n]*\\n\\s*Mod(?:ID| ID)?: ([\\w-]+)")};
    private static final Pattern CONFIG = Pattern.compile("(?m)^(?>[^\\n]*?(?:Exception|Error|failed|FAILED))[^\\n]*?(?<![\\w./-])([\\w./-]+\\.json):");

    private final List<ModInfo> mods;
    private final Map<ModInfo, Set<String>> entries = new HashMap<>();
    private final Map<ModInfo, Problem> problems = new LinkedHashMap<>();
    private final Map<String, List<ModInfo.Need>> learned = new HashMap<>();

    private ModCrash(List<ModInfo> mods) {
        this.mods = mods;
    }

    /** Игра открылась, но вместо меню показала, что моды не подошли. */
    public static boolean refused(String log) {
        return log.contains("Missing or unsupported mandatory dependencies") || log.contains("MissingModsException") || log.contains("WrongMinecraftVersionException")
                || log.contains("DuplicateModsFoundException") || log.contains("Incompatible mods found") || log.contains("Error during pre-loading phase");
    }

    /** report: отчёт о падении, если игра его написала; он точнее журнала. */
    public static Result read(Instance in, String log, String report) throws IOException {
        if (in.loader() == Loader.VANILLA) return new Result(List.of(), Map.of());
        log = Diagnosis.cut(log);
        if (report != null) report = Diagnosis.cut(report);
        ModCrash c = new ModCrash(ModInfo.list(in, false));
        c.needs(log);
        String main = report == null ? log : report;
        if (c.learned.isEmpty() && !c.links(main) && !(report != null && c.links(log)) && !c.blame(main) && !(report != null && c.blame(log))) c.stack(main);
        List<Problem> all = new ArrayList<>(c.problems.values());
        // Своих слов у выученных требований нет: пусть проблему сформулирует обычная проверка
        if (!c.learned.isEmpty()) all.addAll(ModCheck.find(Setup.of(in, c.learned), c.mods));
        return new Result(all, c.learned);
    }

    private ModInfo byId(String id) {
        for (int i = 0; i < 2; i++) for (ModInfo m : mods) for (ModInfo.Unit u : i == 0 ? m.units : m.nested) if (u.is(id)) return m;
        return null;
    }

    private void guilty(ModInfo m, String text) {
        problems.putIfAbsent(m, new Problem(Kind.CRASHED, m, null, null, List.of(), text));
    }

    /** Forge перечисляет невыполненные требования в журнале, даже те, что записаны только в коде модов. */
    private void needs(String log) {
        Matcher m = Pattern.compile("Mod ID: '([^']+)', Requested by: '([^']+)', Expected range: '([^']*)'").matcher(log);
        while (m.find()) learn(m.group(2), new ModInfo.Need(m.group(1), VersionRule.maven(m.group(3)), false, false));
        m = Pattern.compile("(?m)^(?>[^\\n]*?MissingModsException: )Mod (\\S+) \\([^\\n]*?\\) requires \\[(.+)]").matcher(log);
        while (m.find()) for (String s : m.group(2).split(", (?=[A-Za-z])")) {
            int at = s.indexOf('@');
            learn(m.group(1), new ModInfo.Need(at < 0 ? s : s.substring(0, at), at < 0 ? VersionRule.ANY : VersionRule.maven(s.substring(at + 1)), false, false));
        }
    }

    private void learn(String id, ModInfo.Need n) {
        List<ModInfo.Need> l = learned.computeIfAbsent(id, k -> new ArrayList<>());
        if (l.stream().noneMatch(x -> x.id().equals(n.id()))) l.add(n);
    }

    /** Мод ищет в игре или в соседе класс или метод, которого там нет. */
    private boolean links(String text) {
        for (Pattern p : List.of(NO_CLASS, NO_METHOD, NO_FIELD)) {
            Matcher m = p.matcher(text);
            while (m.find()) {
                String type = m.group(1) != null ? m.group(1) : m.group(3);
                String member = p == NO_CLASS ? null : p == NO_FIELD ? m.group(2) : m.group(1) != null ? m.group(2) : m.group(4);
                String path = type.replace('.', '/');
                ModInfo caller = frame(text, m.end());
                if (caller == null) continue;
                ModInfo owner = home(path);
                String part = path + ".class" + (member == null ? "" : "#" + member);
                if (owner == null || owner == caller) guilty(caller, t("Ищет то, чего в этой сборке нет, и игра падает. Скорее всего, он для другой версии."));
                else if (!owner.has(part)) learn(caller.id(), new ModInfo.Need(owner.id(), VersionRule.ANY, false, true, part));
                else guilty(caller, t("Из-за него игра упала."));
                return true;
            }
        }
        return false;
    }

    private boolean blame(String text) {
        for (Pattern p : BLAME) {
            Matcher m = p.matcher(text);
            // Последнее упоминание ближе всего к самому падению
            ModInfo last = null;
            while (m.find()) {
                ModInfo x = byId(m.group(1));
                if (x != null) last = x;
            }
            if (last != null) {
                guilty(last, p == BLAME[0] || p == BLAME[1] ? t("Не смог встроиться в игру, и она упала.") : t("Из-за него игра упала."));
                return true;
            }
        }
        Matcher m = CONFIG.matcher(text);
        while (m.find()) for (ModInfo x : mods) if (entries(x).contains(m.group(1))) {
            guilty(x, t("Не смог встроиться в игру, и она упала."));
            return true;
        }
        return false;
    }

    /** Когда виноватого никто не назвал, смотрим, чей код выполнялся в момент падения. */
    private void stack(String text) {
        int from = text.indexOf("\nDescription: ");
        if (from < 0) from = text.lastIndexOf("Exception in thread \"");
        if (from < 0) return;
        ModInfo m = frame(text, from);
        if (m != null) guilty(m, t("Игра упала, когда выполнялся его код."));
    }

    /** Первый мод в цепочке вызовов после этого места. */
    private ModInfo frame(String text, int from) {
        Matcher m = FRAME.matcher(text);
        for (int i = 0, at = from; i < 60 && m.find(at); i++, at = m.end() - 1) {
            if (m.group(1) != null && byId(m.group(1)) != null) return byId(m.group(1));
            Matcher x = MIXED.matcher(m.group(3));
            if (x.find() && byId(x.group(1)) != null) return byId(x.group(1));
            String path = m.group(2).replace('.', '/') + ".class";
            for (ModInfo o : mods) if (!o.units.isEmpty() && entries(o).contains(path)) return o;
        }
        return null;
    }

    /** Мод, которому класс принадлежит по имени пакета: сам класс мог и пропасть. */
    private ModInfo home(String path) {
        if (path.matches("(net/minecraft|com/mojang|java|net/minecraftforge|net/neoforged|net/fabricmc|org/spongepowered)/.*")) return null;
        String[] p = path.split("/");
        for (int n = p.length - 1; n >= 2; n--) {
            String pack = String.join("/", Arrays.copyOf(p, n)) + "/";
            for (ModInfo m : mods) if (!m.units.isEmpty() && entries(m).stream().anyMatch(e -> e.startsWith(pack))) return m;
        }
        return null;
    }

    private Set<String> entries(ModInfo m) {
        return entries.computeIfAbsent(m, k -> {
            Set<String> r = new HashSet<>();
            try (ZipFile z = new ZipFile(m.file.toFile())) {
                z.stream().forEach(e -> r.add(e.getName()));
            } catch (IOException e) {
                // повреждённый файл обвинит обычная проверка
            }
            return r;
        });
    }
}
