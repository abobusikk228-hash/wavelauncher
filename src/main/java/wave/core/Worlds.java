package wave.core;

import static wave.core.Lang.t;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;
import java.util.stream.Stream;
import java.util.zip.*;

/** Миры сборки: список, копии и возврат к ним, сложность и читы. */
public final class Worlds {
    /** difficulty: 0 мирная … 3 сложная, -1 если эта версия хранит её не в мире. cheats: null, если в мире об этом ни слова. */
    public record World(Path dir, String title, long lastPlayed, String mode, boolean hardcore, int difficulty, Boolean cheats, long size, byte[] icon) {
        public String folder() {
            return dir.getFileName().toString();
        }
    }

    /** Что делать с копиями мира. Хранится в instance.json под именем папки мира. */
    public static final class Care {
        public boolean before = true, after;
        /** Сколько последних копий хранить; 0 значит все. */
        public int keep = 5;
        /** Не показывать окно настроек перед игрой. */
        public boolean quiet;
        /** Время level.dat, с которого снята последняя копия: пока оно то же, новая копия не нужна. */
        public long copied;
    }

    public record Copy(Path file, long time, long size) {}

    private static final List<String> DIFFICULTY = List.of("peaceful", "easy", "normal", "hard");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private Worlds() {}

    static Path saves(Instance in) {
        return in.game().resolve("saves");
    }

    public static Path backups(Instance in) {
        return in.game().resolve("backups");
    }

    static Path auto(Instance in, String folder) {
        return backups(in).resolve("auto").resolve(folder);
    }

    public static List<World> list(Instance in) throws IOException {
        List<World> r = new ArrayList<>();
        Path saves = saves(in);
        if (!Files.isDirectory(saves)) return r;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(saves, Files::isDirectory)) {
            for (Path p : ds) if (Files.isRegularFile(p.resolve("level.dat")) && !p.getFileName().toString().startsWith(".")) r.add(read(p));
        }
        r.sort(Comparator.comparingLong(World::lastPlayed).reversed());
        return r;
    }

    static World read(Path p) throws IOException {
        Path level = p.resolve("level.dat"), icon = p.resolve("icon.png");
        String title = p.getFileName().toString(), mode = "";
        long last = Files.getLastModifiedTime(level).toMillis();
        boolean hard = false;
        int difficulty = -1;
        Boolean cheats = null;
        try {
            Map<String, Object> root = Nbt.read(level), data = Nbt.map(root, "Data"), next;
            if (data == null) data = root;
            if (data.get("LevelName") instanceof String s && !s.isBlank()) title = s;
            if (Nbt.num(data, "LastPlayed", 0) > 0) last = Nbt.num(data, "LastPlayed", 0);
            if ((next = Nbt.map(data, "difficulty_settings")) != null) {
                difficulty = DIFFICULTY.indexOf(String.valueOf(next.get("difficulty")));
                hard = Nbt.num(next, "hardcore", 0) != 0;
            } else {
                difficulty = (int) Nbt.num(data, "Difficulty", -1);
                hard = Nbt.num(data, "hardcore", 0) != 0;
            }
            if (data.containsKey("allowCommands")) cheats = Nbt.num(data, "allowCommands", 0) != 0;
            mode = hard ? t("Хардкор") : switch ((int) Nbt.num(data, "GameType", -1)) {
                case 0 -> t("Выживание");
                case 1 -> t("Творчество");
                case 2 -> t("Приключение");
                case 3 -> t("Наблюдение");
                default -> "";
            };
        } catch (IOException | RuntimeException e) {
            mode = t("level.dat не читается");
        }
        return new World(p, title.replaceAll("§.", ""), last, mode, hard, difficulty, cheats, FileUtil.treeSize(p), Files.isRegularFile(icon) ? Files.readAllBytes(icon) : null);
    }

    // ---------- Копии ----------

    /** Архив мира по кнопке: лежит в папке backups, там же, куда их складывает сама игра. */
    public static Path backup(Instance in, World w, Job job) throws IOException {
        return zip(w.dir, w.title, backups(in), LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm")) + "_" + w.folder(), job);
    }

    private static Path zip(Path world, String title, Path dir, String base, Job job) throws IOException {
        job.stage(t("Сохраняю копию мира «{0}»", title));
        // Мир бывает ссылкой на папку в другом месте
        Path real = world.toRealPath();
        long size = FileUtil.treeSize(real), free = Files.getFileStore(real).getUsableSpace();
        job.total.set(size);
        Files.createDirectories(dir);
        // Меньше половины мира архив почти не занимает
        if (free > 0 && free < size / 2) throw new IOException(t("Для копии мира не хватает места на диске: нужно около {0}, свободно {1}.", FileUtil.size(size), FileUtil.size(free)));
        String name = world.getFileName().toString();
        leftovers(dir);
        Path part = dir.resolve(base + ".part");
        try {
            try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(part), 1 << 16))) {
                // Куски мира уже сжаты игрой, поэтому сильное сжатие только тратит время
                z.setLevel(Deflater.BEST_SPEED);
                FileUtil.zipTree(real, name + "/", z, p -> {
                    job.check();
                    job.done.addAndGet(p.toFile().length());
                    return !p.getFileName().toString().equals("session.lock");
                });
            }
            try (ZipFile z = new ZipFile(part.toFile())) {
                if (z.getEntry(name + "/level.dat") == null) throw new IOException(t("В копии нет level.dat, она бесполезна."));
            }
            Path out = FileUtil.free(dir, base, ".zip");
            Files.move(part, out);
            return out;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(part);
            throw e;
        }
    }

    /** Недописанные архивы: остаются, если лаунчер закрыли посреди копирования. Свежие не трогаем, их ещё может писать второе окно. */
    private static void leftovers(Path dir) throws IOException {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.part")) {
            for (Path p : ds) if (Files.getLastModifiedTime(p).toMillis() < System.currentTimeMillis() - 600_000) Files.deleteIfExists(p);
        }
    }

    /** Все копии мира, новые сверху: и наши, и те, что сделаны кнопкой или самой игрой. */
    public static List<Copy> copies(Instance in, String folder) throws IOException {
        List<Copy> r = new ArrayList<>();
        Pattern own = Pattern.compile("\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d(-\\d\\d)?_" + Pattern.quote(folder) + "( \\(\\d+\\))?\\.zip");
        r.addAll(archives(auto(in, folder), null));
        for (Copy c : archives(backups(in), own)) if (inside(c.file, folder)) r.add(c);
        r.sort(Comparator.comparingLong(Copy::time).reversed());
        return r;
    }

    /** Имя «Мир (2)» бывает и у второй копии мира «Мир», и у другого мира, поэтому заглядываем внутрь. */
    private static boolean inside(Path zip, String folder) {
        try (ZipFile z = new ZipFile(zip.toFile())) {
            return z.stream().limit(1).anyMatch(e -> e.getName().replace('\\', '/').startsWith(folder + "/"));
        } catch (IOException e) {
            return false;
        }
    }

    private static List<Copy> archives(Path dir, Pattern name) throws IOException {
        List<Copy> r = new ArrayList<>();
        if (!Files.isDirectory(dir)) return r;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.toList()) {
                String n = p.getFileName().toString();
                if (n.endsWith(".zip") && (name == null || name.matcher(n).matches()) && Files.isRegularFile(p))
                    r.add(new Copy(p, made(p), Files.size(p)));
            }
        }
        r.sort(Comparator.comparingLong(Copy::time).thenComparingLong(c -> c.file.toFile().lastModified()).reversed());
        return r;
    }

    /** Время копии из её имени: время самого файла меняется, когда сборку переносят на другой диск. */
    private static long made(Path zip) throws IOException {
        Matcher m = Pattern.compile("(\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d)(-\\d\\d)?.*").matcher(zip.getFileName().toString());
        if (m.matches()) try {
            return LocalDateTime.parse(m.group(1) + (m.group(2) == null ? "-00" : m.group(2)), STAMP).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (DateTimeException e) {
            // Похоже на дату, но не она
        }
        return Files.getLastModifiedTime(zip).toMillis();
    }

    /** Копия без просьбы: пропускает неизменившийся мир и убирает лишние старые копии. Возвращает, понадобилась ли она. */
    static boolean keep(Instance in, String folder, Job job) throws IOException {
        Path dir = FileUtil.inside(saves(in), folder), level = dir.resolve("level.dat");
        if (!Files.isRegularFile(level)) return false;
        Care c = in.care(folder);
        long now = Files.getLastModifiedTime(level).toMillis();
        if (now == c.copied && !archives(auto(in, folder), null).isEmpty()) return false;
        if (empty(level)) return false;
        zip(dir, read(dir).title, auto(in, folder), LocalDateTime.now().format(STAMP), job);
        c.copied = now;
        in.setCare(folder, c);
        List<Copy> all = archives(auto(in, folder), null);
        for (int i = c.keep; c.keep > 0 && i < all.size(); i++) Files.delete(all.get(i).file);
        return true;
    }

    /** Мир создан лаунчером, но игра его ещё не открывала: копировать нечего. */
    private static boolean empty(Path level) {
        try {
            Map<String, Object> d = Nbt.map(Nbt.read(level), "Data");
            return d != null && Nbt.num(d, "initialized", 1) == 0;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Копии перед игрой. world: мир, который сейчас откроется; null, если его выберут в самой игре. */
    static void before(Instance in, String world, Job job) throws IOException {
        for (String w : world != null ? List.of(world) : List.copyOf(in.worlds().keySet())) {
            if (!in.worlds().containsKey(w) || !in.care(w).before) continue;
            try {
                keep(in, w, job);
            } catch (IOException e) {
                throw new IOException(t("Игра не запущена: копия мира «{0}» не сохранилась. {1} Копии можно выключить в настройках мира.", w, Net.explain(e)), e);
            }
        }
    }

    /** Копии после игры: только тех миров, в которые за это время заходили. Возвращает, сколько их вышло. */
    public static int after(Instance in, long started, Job job) throws IOException {
        int n = 0;
        for (String w : List.copyOf(in.worlds().keySet())) {
            Path level = FileUtil.inside(saves(in), w).resolve("level.dat");
            if (in.care(w).after && Files.isRegularFile(level) && Files.getLastModifiedTime(level).toMillis() >= started - 2000 && keep(in, w, job)) n++;
        }
        return n;
    }

    public static boolean wantsAfter(Instance in) {
        return in.worlds().values().stream().anyMatch(c -> c.after);
    }

    /** Возвращает мир к копии. То, что в нём сейчас, сначала само уходит в копию. */
    public static void restore(Instance in, World w, Copy copy, Job job) throws IOException {
        String prefix = null;
        long size = 0;
        try (ZipFile z = new ZipFile(copy.file.toFile())) {
            for (var it = z.entries(); it.hasMoreElements(); ) {
                ZipEntry e = it.nextElement();
                size += Math.max(0, e.getSize());
                String n = e.getName();
                if ((n.equals("level.dat") || n.endsWith("/level.dat")) && (prefix == null || n.length() < prefix.length() + 9)) prefix = n.substring(0, n.length() - 9);
            }
        }
        if (prefix == null) throw new IOException(t("В этом архиве нет мира."));
        Path real = w.dir.toRealPath();
        zip(w.dir, w.title, auto(in, w.folder()), LocalDateTime.now().format(STAMP), job);
        job.stage(t("Возвращаю мир из копии"));
        job.total.set(size);
        Path fresh = real.resolveSibling(".restore-" + real.getFileName()), old = real.resolveSibling(".old-" + real.getFileName());
        if (Files.exists(fresh)) FileUtil.deleteTree(fresh);
        if (Files.exists(old)) FileUtil.deleteTree(old);
        try {
            FileUtil.unzip(copy.file, prefix, fresh, n -> {
                job.check();
                return true;
            });
            Nbt.read(fresh.resolve("level.dat"));
            job.check();
            Files.move(real, old);
            try {
                Files.move(fresh, real);
            } catch (IOException e) {
                Files.move(old, real);
                throw e;
            }
        } finally {
            if (Files.exists(fresh)) FileUtil.deleteTree(fresh);
        }
        FileUtil.deleteTree(old);
        if (in.worlds().containsKey(w.folder())) {
            Care c = in.care(w.folder());
            // Мир сейчас такой же, как в копии, из которой он вернулся
            c.copied = Files.getLastModifiedTime(real.resolve("level.dat")).toMillis();
            in.setCare(w.folder(), c);
        }
    }

    // ---------- Настройки мира ----------

    /** Меняет сложность (0…3) и читы; null оставляет как есть. Прежний level.dat остаётся рядом, как это делает сама игра. */
    public static void change(World w, Integer difficulty, Boolean cheats) throws IOException {
        Path level = w.dir.resolve("level.dat"), fresh = w.dir.resolve("level.dat.wave");
        Map<String, Object> root = Nbt.read(level), data = Nbt.map(root, "Data"), next;
        if (data == null) throw new IOException(t("не NBT"));
        if (difficulty != null) {
            if ((next = Nbt.map(data, "difficulty_settings")) != null) next.put("difficulty", DIFFICULTY.get(difficulty));
            else data.put("Difficulty", (byte) (int) difficulty);
        }
        if (cheats != null) data.put("allowCommands", (byte) (cheats ? 1 : 0));
        try {
            Nbt.write(fresh, root);
            if (!Nbt.same(root, Nbt.read(fresh))) throw new IOException(t("level.dat не записался."));
            FileTime was = Files.getLastModifiedTime(level);
            Files.copy(level, w.dir.resolve("level.dat_old"), StandardCopyOption.REPLACE_EXISTING);
            FileUtil.moveOver(fresh, level);
            // Мир от этого новее не стал: лишней копии не нужно
            Files.setLastModifiedTime(level, was);
        } finally {
            Files.deleteIfExists(fresh);
        }
    }
}
