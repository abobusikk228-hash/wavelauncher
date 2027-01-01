package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.*;

/**
 * Не пускает вирусы в сборки. Новые файлы сначала лежат в стороне, и на свои места встают, только когда проверены все.
 * Файлы, которые человек положил в папку сам, проверяются перед запуском игры.
 */
public final class Guard {
    /** Что не так с файлом. name: имя, под которым он известен человеку. sha1 пуст, если файл не прочитать. */
    public record Report(Path file, String name, String sha1, List<Scanner.Finding> findings) {
        public boolean virus() {
            return findings.stream().anyMatch(f -> f.level() == Scanner.Level.VIRUS);
        }
    }

    /** Итог проверки. antivirus: смотрел ли ещё и антивирус Windows. */
    public record Result(int files, boolean antivirus, List<Report> bad) {}

    /** Меняется вместе с приметами: после этого всё проверяется заново. */
    private static final int RULES = 1;
    private static final Path SEEN = Dirs.CACHE.resolve("checked.json");
    private static Set<String> seen;

    private Guard() {}

    public static boolean on() {
        return Settings.get().guard;
    }

    // ---------- Новые файлы ----------

    /** Скачивает файлы в сборку: либо все, либо ни одного. */
    static void fetch(Instance in, Collection<Net.File> files, Job job) throws IOException {
        Map<Path, Net.File> missing = new LinkedHashMap<>();
        for (Net.File f : files) {
            job.check();
            if (!missing.containsKey(f.path()) && !Net.ready(f, true)) missing.put(f.path(), f);
        }
        if (missing.isEmpty()) return;
        List<Net.File> need = List.copyOf(missing.values());
        put(in, need.stream().map(Net.File::path).toList(), job, side -> {
            List<Net.File> aside = new ArrayList<>();
            for (int i = 0; i < need.size(); i++) aside.add(new Net.File(need.get(i).url(), side.get(i), need.get(i).sha1(), need.get(i).size()));
            Net.downloadAll(aside, job, true);
        });
    }

    /** Кладёт в сборку файлы с компьютера. */
    static void copy(Instance in, Map<Path, Path> files, Job job) throws IOException {
        List<Path> from = List.copyOf(files.keySet());
        put(in, from.stream().map(files::get).toList(), job, side -> {
            for (int i = 0; i < side.size(); i++) Files.copy(from.get(i), side.get(i));
        });
    }

    private interface Filler {
        void fill(List<Path> side) throws IOException;
    }

    private static void put(Instance in, List<Path> places, Job job, Filler filler) throws IOException {
        // Остатки проверок, которые оборвало вместе с лаунчером
        try (var old = Files.newDirectoryStream(in.dir(), ".new*")) {
            for (Path p : old) if (Files.getLastModifiedTime(p).toMillis() < System.currentTimeMillis() - 86_400_000L) FileUtil.deleteTree(p);
        }
        // Рядом со сборкой, а не в общей временной папке: оттуда файлы встанут на место одним переименованием
        Path box = Files.createTempDirectory(in.dir(), ".new");
        try {
            List<Path> side = new ArrayList<>();
            for (int i = 0; i < places.size(); i++) side.add(Files.createDirectory(box.resolve(String.valueOf(i))).resolve(places.get(i).getFileName().toString()));
            filler.fill(side);
            check(box, side, job);
            for (int i = 0; i < places.size(); i++) {
                Files.createDirectories(places.get(i).getParent());
                FileUtil.moveOver(side.get(i), places.get(i));
            }
            if (on()) remember(places);
        } finally {
            FileUtil.deleteTree(box);
        }
    }

    /** Проверяет файлы из папки folder. Если они опасны и человек им не доверяет, бросает исключение. */
    static void check(Path folder, Collection<Path> files, Job job) throws IOException {
        check(folder, named(files), job);
    }

    /** names: файлы и их имена, понятные человеку. */
    static void check(Path folder, Map<Path, String> names, Job job) throws IOException {
        if (!on() || names.isEmpty()) return;
        List<Report> bad = look(folder, names, true, job).bad;
        if (bad.isEmpty()) return;
        if (job.judge == null) throw new IOException(bad.stream().map(r -> t("{0} не поставлен. {1}", r.name, r.findings.get(0).text())).collect(Collectors.joining("\n")));
        if (!job.judge.test(bad)) throw new CancellationException(t("Отменено"));
        trust(bad);
    }

    // ---------- Сборка целиком ----------

    /** Перед запуском игры: только то, чего проверка ещё не видела. Антивирус при этом не ждём, свежие файлы он смотрит и сам. */
    public static Result fresh(Instance in, Job job) throws IOException {
        if (!on()) return new Result(0, false, List.of());
        List<Path> files = new ArrayList<>();
        for (Path p : files(in)) if (!p.toString().endsWith(".disabled") && !seen(p)) files.add(p);
        return look(in.game(), named(files), false, job);
    }

    /** Всё, что лежит в сборке, включая выключенное. */
    public static Result all(Instance in, Job job) throws IOException {
        return look(in.game(), named(files(in)), true, job);
    }

    private static Map<Path, String> named(Collection<Path> files) {
        Map<Path, String> r = new LinkedHashMap<>();
        for (Path p : files) r.put(p, name(p));
        return r;
    }

    private static String name(Path p) {
        return p.getFileName().toString().replaceFirst("\\.disabled$", "");
    }

    private static List<Path> files(Instance in) throws IOException {
        List<Path> r = new ArrayList<>();
        for (Content.Kind k : Content.Kind.values()) {
            Path dir = k.dir(in);
            if (!Files.isDirectory(dir)) continue;
            // Старый Forge берёт моды и из вложенных папок
            try (var s = Files.walk(dir, 3, FileVisitOption.FOLLOW_LINKS)) {
                s.filter(Files::isRegularFile).filter(p -> p.toString().toLowerCase(Locale.ROOT).replaceFirst("\\.disabled$", "").matches(".*\\.(jar|zip|litemod)")).forEach(r::add);
            } catch (UncheckedIOException e) {
                throw e.getCause();
            }
        }
        return r;
    }

    private static Result look(Path folder, Map<Path, String> names, boolean antivirus, Job job) throws IOException {
        Collection<Path> files = names.keySet();
        if (files.isEmpty()) return new Result(0, false, List.of());
        job.stage(t("Проверяю на вирусы"));
        Map<Path, List<Scanner.Finding>> found = new ConcurrentHashMap<>();
        Set<Path> closed = ConcurrentHashMap.newKeySet();
        long total = 0;
        for (Path p : files) total += size(p);
        job.total.set(total);
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1)), r -> {
            Thread t = new Thread(r, "guard");
            t.setDaemon(true);
            return t;
        });
        try {
            List<Future<?>> all = new ArrayList<>();
            for (Path p : files) all.add(pool.submit(() -> {
                job.check();
                try {
                    List<Scanner.Finding> l = Scanner.scan(p);
                    if (!l.isEmpty()) found.put(p, new ArrayList<>(l));
                } catch (IOException e) {
                    // Такой файл не откроет и игра, а остальные всё равно надо проверить
                    closed.add(p);
                    if (Os.CURRENT == Os.WINDOWS) found.put(p, new ArrayList<>(List.of(new Scanner.Finding(Scanner.Level.VIRUS, t("Windows не даёт открыть этот файл. Обычно так антивирус останавливает вирусы."), ""))));
                }
                job.done.addAndGet(size(p));
                return null;
            }));
            for (Future<?> f : all) f.get();
        } catch (InterruptedException e) {
            throw new InterruptedIOException(t("прервано"));
        } catch (ExecutionException e) {
            if (e.getCause() instanceof CancellationException x) throw x;
            throw new IOException(e.getCause().toString(), e.getCause());
        } finally {
            pool.shutdownNow();
        }
        Map<Path, String> threats = null;
        if (antivirus) {
            job.stage(t("Проверяю на вирусы"));
            threats = Antivirus.scan(folder, files, job);
            if (threats != null) threats.forEach((p, name) -> found.computeIfAbsent(p, k -> new ArrayList<>()).add(0, new Scanner.Finding(Scanner.Level.VIRUS, t("Антивирус Windows нашёл в нём {0}.", name), "")));
        }
        List<Report> bad = new ArrayList<>();
        Set<String> trusted = Settings.get().trusted;
        for (Path p : files) {
            List<Scanner.Finding> l = found.get(p);
            if (l == null) continue;
            Report r = new Report(p, names.get(p), closed.contains(p) ? "" : sum(p), l);
            if (r.virus() || !trusted.contains(r.sha1)) bad.add(r);
        }
        Set<Path> wrong = bad.stream().map(Report::file).collect(Collectors.toSet());
        wrong.addAll(closed);
        remember(files.stream().filter(p -> !wrong.contains(p)).toList());
        return new Result(files.size(), threats != null, bad);
    }

    private static long size(Path p) {
        try {
            return Files.size(p);
        } catch (IOException e) {
            return 0;
        }
    }

    /** Пусто, если антивирус успел убрать файл. */
    private static String sum(Path p) {
        try {
            return FileUtil.sha1(p);
        } catch (IOException e) {
            return "";
        }
    }

    // ---------- Память ----------

    /** Человек посмотрел на эти файлы и оставил их. Найденному вирусу доверять нельзя. */
    public static void trust(List<Report> files) {
        Settings s = Settings.get();
        for (Report r : files) if (!r.virus()) s.trusted.add(r.sha1);
        s.save();
    }

    private static String key(Path p) throws IOException {
        return p.toAbsolutePath() + "|" + Files.size(p) + "|" + Files.getLastModifiedTime(p).toMillis();
    }

    private static synchronized boolean seen(Path p) throws IOException {
        return load().contains(key(p));
    }

    private static Set<String> load() {
        if (seen != null) return seen;
        seen = new LinkedHashSet<>();
        if (Files.exists(SEEN)) try {
            JsonObject o = Json.read(SEEN);
            if (Json.num(o, "rules", 0) == RULES) for (JsonElement e : Json.arr(o, "files")) seen.add(e.getAsString());
        } catch (IOException | RuntimeException e) {
            // проверим заново
        }
        return seen;
    }

    private static synchronized void remember(Collection<Path> files) throws IOException {
        if (files.isEmpty()) return;
        Set<String> seen = load();
        for (Path p : files) if (p.toString().matches("(?i).*\\.(jar|zip|litemod)") && Files.exists(p)) seen.add(key(p));
        // Удалённые и заменённые файлы помнить незачем
        for (Iterator<String> it = seen.iterator(); seen.size() > 20_000; it.remove()) it.next();
        try {
            Files.createDirectories(SEEN.getParent());
            Json.write(SEEN, Map.of("rules", RULES, "files", seen));
        } catch (IOException e) {
            System.err.println(e.getMessage());
        }
    }
}
