package wave.core;

import static wave.core.Lang.t;

import com.google.gson.JsonParseException;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Сборка: своя версия игры, свои моды, миры и настройки в отдельной папке. */
public final class Instance {
    public String name, mc, loader = "vanilla", loaderVersion, icon = "grass";
    public long created, lastPlayed, playedSeconds;
    /** null значит «как в общих настройках». */
    public Integer memory;
    public String java, jvmArgs, server;
    /** Отпечаток проблем с модами, с которыми человек решил играть как есть. */
    public String acceptedProblems;
    /** Файлы модов, на которых игра уже падала: «имя мода sha1». При подборе их больше не предлагаем. */
    public Set<String> crashed;
    /** Номер этой сборки в приглашениях: по нему у друга обновится та же сборка, а не появится вторая. */
    public String invite;
    /** Куда звали друзей в прошлый раз: это бывает не тот адрес, по которому заходит сам хозяин. */
    public String inviteServer;
    /** Адрес мира друга, на который звали в последний раз. Каждый раз он другой, поэтому прежний убираем из списка игры. */
    public String friendServer;
    /** Номер сервера из каталога, ради которого поставлена эта сборка. */
    public String catalogServer;
    /** Версия модов этого сервера, с которой сборка поставлена. */
    public String catalogPack;
    /** Номер сборки друга, с которой сделана эта, и файлы, поставленные по его приглашению. */
    public String joined;
    public Set<String> joinedFiles;
    /** Файлы, которых в приглашении не было: их друг передаёт сам. */
    private List<String> asked;
    /** Настройки копий по папкам миров. Мира здесь нет, пока его не открыли из лаунчера. */
    private Map<String, Worlds.Care> worlds;

    private transient Path dir;

    public Path dir() {
        return dir;
    }

    public Path game() {
        return dir.resolve("minecraft");
    }

    public Loader loader() {
        return Loader.of(loader);
    }

    public int memoryMb() {
        return memory != null ? memory : Settings.get().memory;
    }

    public Map<String, Worlds.Care> worlds() {
        return worlds == null ? Map.of() : worlds;
    }

    public Worlds.Care care(String world) {
        return worlds().getOrDefault(world, new Worlds.Care());
    }

    public void setCare(String world, Worlds.Care c) throws IOException {
        if (worlds == null) worlds = new TreeMap<>();
        if (c == null) worlds.remove(world);
        else worlds.put(world, c);
        save();
    }

    void ask(List<String> files) {
        asked = files.isEmpty() ? null : List.copyOf(files);
    }

    /** Какие файлы ещё просить у друга: того, что уже положили в сборку, здесь нет. */
    public List<String> asked() {
        if (asked == null) return List.of();
        Set<String> have = new HashSet<>();
        for (Content.Kind k : Content.Kind.values()) {
            String[] names = k.dir(this).toFile().list();
            if (names != null) for (String n : names) have.add(n.endsWith(".disabled") ? n.substring(0, n.length() - 9) : n);
        }
        return asked.stream().filter(n -> n != null && !have.contains(n)).toList();
    }

    public String versionTitle() {
        return loader() == Loader.VANILLA ? "Minecraft " + mc : "Minecraft " + mc + ", " + loader().title + " " + loaderVersion;
    }

    public void save() throws IOException {
        Json.write(dir.resolve("instance.json"), this);
    }

    public static List<Instance> all() {
        List<Instance> r = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(Dirs.INSTANCES, Files::isDirectory)) {
            for (Path p : ds) {
                Path f = p.resolve("instance.json");
                if (!Files.isRegularFile(f)) continue;
                try {
                    Instance i = Json.GSON.fromJson(Json.read(f), Instance.class);
                    if (i.name == null || i.mc == null) continue;
                    i.dir = p;
                    r.add(i);
                } catch (IOException | JsonParseException e) {
                    System.err.println(t("Пропускаю сборку {0}: {1}", p.getFileName(), e.getMessage()));
                }
            }
        } catch (IOException e) {
            System.err.println(t("Не читается папка сборок: {0}", e.getMessage()));
        }
        r.sort(Comparator.comparingLong((Instance i) -> Math.max(i.lastPlayed, i.created)).reversed());
        return r;
    }

    public static Instance create(String name, String mc, Loader loader, String loaderVersion, String icon) throws IOException {
        Instance i = new Instance();
        i.name = name.strip();
        i.mc = mc;
        i.loader = loader.id;
        i.loaderVersion = loaderVersion;
        i.icon = icon;
        i.created = System.currentTimeMillis();
        i.dir = FileUtil.free(Dirs.INSTANCES, FileUtil.folderName(name), "");
        Files.createDirectories(i.game().resolve("mods"));
        i.save();
        return i;
    }

    public Instance copy(String newName, Job job) throws IOException {
        job.stage(t("Копирую сборку"));
        job.total.set(FileUtil.treeSize(dir));
        Path to = FileUtil.free(Dirs.INSTANCES, FileUtil.folderName(newName), "");
        try {
            FileUtil.copyTree(dir, to, job);
            Instance i = Json.GSON.fromJson(Json.read(to.resolve("instance.json")), Instance.class);
            i.dir = to;
            i.name = newName;
            i.created = System.currentTimeMillis();
            i.lastPlayed = i.playedSeconds = 0;
            i.invite = i.inviteServer = i.joined = null;
            i.joinedFiles = null;
            i.asked = null;
            i.save();
            return i;
        } catch (IOException | RuntimeException e) {
            FileUtil.deleteTree(to);
            throw e;
        }
    }

    /** Эта же сборка, какой она была бы с другим загрузчиком: примерить на неё моды. Сохранять её нельзя. */
    Instance with(Loader l, String version) {
        Instance i = new Instance();
        i.name = name;
        i.mc = mc;
        i.loader = l.id;
        i.loaderVersion = version;
        i.memory = memory;
        i.java = java;
        i.dir = dir;
        return i;
    }

    /** Убирает сборку в корзину, а где корзины нет, удаляет. */
    public void delete() throws IOException {
        if (!trash(dir)) FileUtil.deleteTree(dir);
    }

    public static boolean trash(Path p) {
        try {
            var d = Desktop.getDesktop();
            return d.isSupported(Desktop.Action.MOVE_TO_TRASH) && d.moveToTrash(p.toFile());
        } catch (RuntimeException e) {
            return false;
        }
    }
}
