package wave.core;

import static wave.core.Lang.t;

import wave.core.Wardrobe.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Сохранённый скин: из каких вещей собран, какая картинка под ними и что дорисовано от руки. */
public final class Costume {
    private static final Path DIR = Dirs.ROOT.resolve("skins");
    private static final int N = Skin.SIZE * Skin.SIZE;

    public String id, name;
    public boolean slim;
    public long changed;
    /** Откуда скин взят, если не сделан здесь: так из каталога он не сохраняется дважды. */
    public String origin;
    public Map<Slot, Pick> picks = new EnumMap<>(Slot.class);
    /** Открытая из файла картинка; null, если человечек собран с нуля. */
    private String picture;
    private boolean pictureSlim;
    private String paint;
    private transient int[] under, drawn = new int[N];
    private transient boolean[] touched = new boolean[N];

    private Costume() {}

    public Costume(String name, Map<Slot, Pick> picks) {
        id = Long.toString(System.currentTimeMillis(), 36) + Integer.toString(new Random().nextInt(36 * 36), 36);
        this.name = name;
        this.picks.putAll(picks);
    }

    public static Costume of(String name, byte[] png) throws IOException {
        return of(name, Skin.read(png, false));
    }

    public static Costume of(String name, Skin.Picture p) throws IOException {
        Costume c = new Costume(name, Map.of());
        c.picture = Base64.getEncoder().encodeToString(Skin.png(p.pixels()));
        c.slim = c.pictureSlim = p.slim();
        c.under = p.pixels();
        return c;
    }

    /** Человечек стоит на чужой картинке, а не собран с кожи. */
    public boolean opened() {
        return picture != null;
    }

    // ---------- Рисунок ----------

    /** Скин без ручных правок. */
    public int[] plain() {
        return plain(picks, slim);
    }

    private int[] plain(Map<Slot, Pick> picks, boolean slim) {
        int[] base = under;
        if (base != null && slim != pictureSlim) {
            int[] from = Skin.arms(slim), wide = base;
            base = new int[N];
            for (int i = 0; i < N; i++) base[i] = from[i] < 0 ? 0 : wide[from[i]];
        }
        return Skin.clean(Wardrobe.draw(base, picks, slim), slim);
    }

    public int[] pixels() {
        return painted(plain());
    }

    /** Тот же скин с другими вещами: для примерки. */
    public int[] with(Map<Slot, Pick> others, boolean slim) {
        return painted(plain(others, slim));
    }

    private int[] painted(int[] p) {
        for (int i = 0; i < N; i++) if (touched[i]) p[i] = drawn[i];
        return Skin.clean(p, slim);
    }

    public void paint(int index, int argb) {
        touched[index] = true;
        drawn[index] = argb;
    }

    /** Ластик: на теле возвращает то, что было до рисования, на верхнем слое стирает. */
    public void erase(int index, int[] plain) {
        Skin.Spot s = Skin.spot(index, slim);
        boolean hole = s != null && s.box().over() && plain[index] >>> 24 != 0;
        touched[index] = hole;
        drawn[index] = 0;
    }

    public boolean painted() {
        for (boolean b : touched) if (b) return true;
        return false;
    }

    public void unpaint() {
        touched = new boolean[N];
        drawn = new int[N];
    }

    /** Меняет ширину рук вместе с тем, что на них нарисовано. */
    public void arms(boolean toSlim) {
        if (slim == toSlim) return;
        int[] from = Skin.arms(toSlim), d = new int[N];
        boolean[] t = new boolean[N];
        for (int i = 0; i < N; i++) if (from[i] >= 0) {
            d[i] = drawn[from[i]];
            t[i] = touched[from[i]];
        }
        drawn = d;
        touched = t;
        slim = toSlim;
    }

    /** Всё, что меняет редактор: для отмены. */
    public record State(boolean slim, Map<Slot, Pick> picks, int[] drawn, boolean[] touched) {
        @Override public boolean equals(Object o) {
            return o instanceof State s && slim == s.slim && picks.equals(s.picks) && Arrays.equals(drawn, s.drawn) && Arrays.equals(touched, s.touched);
        }

        @Override public int hashCode() {
            return picks.hashCode();
        }
    }

    public State state() {
        return new State(slim, new HashMap<>(picks), drawn.clone(), touched.clone());
    }

    public void restore(State s) {
        slim = s.slim;
        picks = new EnumMap<>(Slot.class);
        picks.putAll(s.picks);
        drawn = s.drawn.clone();
        touched = s.touched.clone();
    }

    // ---------- Файлы ----------

    public Path png() {
        return DIR.resolve(id + ".png");
    }

    private static Path file(String id) {
        return DIR.resolve(id + ".json");
    }

    public void save() throws IOException {
        changed = System.currentTimeMillis();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(b))) {
            for (int i = 0; i < N; i++) {
                out.writeBoolean(touched[i]);
                if (touched[i]) out.writeInt(drawn[i]);
            }
        }
        paint = painted() ? Base64.getEncoder().encodeToString(b.toByteArray()) : null;
        Files.createDirectories(DIR);
        Path tmp = Files.createTempFile(DIR, ".skin", ".part");
        try {
            Files.write(tmp, Skin.png(pixels()));
            FileUtil.moveOver(tmp, png());
        } finally {
            Files.deleteIfExists(tmp);
        }
        Json.write(file(id), this);
    }

    public static Costume load(String id) throws IOException {
        Costume c;
        try {
            c = Json.GSON.fromJson(Json.read(file(id)), Costume.class);
            if (c.paint != null) try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(c.paint))))) {
                for (int i = 0; i < N; i++) if (c.touched[i] = in.readBoolean()) c.drawn[i] = in.readInt();
            }
            if (c.picture != null) {
                Skin.Picture p = Skin.read(Base64.getDecoder().decode(c.picture));
                c.under = p.pixels();
            }
        } catch (RuntimeException e) {
            throw new IOException(t("Файл {0} пустой или повреждён", file(id).getFileName()), e);
        }
        c.id = id;
        if (c.name == null) c.name = id;
        // Вещи из более новой версии лаунчера здесь неизвестны
        Map<Slot, Pick> known = new EnumMap<>(Slot.class);
        if (c.picks != null) c.picks.forEach((s, p) -> {
            if (s != null && p != null && p.style != null && p.style.slot == s) known.put(s, p);
        });
        if (c.under == null) for (var e : Wardrobe.basic().entrySet()) if (e.getKey().needed()) known.putIfAbsent(e.getKey(), e.getValue());
        c.picks = known;
        return c;
    }

    /** Все скины, свежие первыми. Повреждённые пропускаются. */
    public static List<Costume> all() {
        List<Costume> r = new ArrayList<>();
        if (!Files.isDirectory(DIR)) return r;
        try (var s = Files.list(DIR)) {
            for (Path p : s.filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                String n = p.getFileName().toString();
                try {
                    r.add(load(n.substring(0, n.length() - 5)));
                } catch (IOException e) {
                    System.err.println(e.getMessage());
                }
            }
        } catch (IOException e) {
            System.err.println(e.getMessage());
        }
        r.sort(Comparator.comparingLong((Costume c) -> c.changed).reversed());
        return r;
    }

    public Costume copy(String name) throws IOException {
        Costume c = new Costume(name, picks);
        c.picture = picture;
        c.pictureSlim = pictureSlim;
        c.under = under;
        c.restore(state());
        c.save();
        return c;
    }

    /** Сохраняет готовый скин к своим; если он там уже есть, отдаёт сохранённый. */
    public static Costume keep(String origin, String name, Skin.Picture p) throws IOException {
        for (Costume c : all()) if (origin.equals(c.origin)) return c;
        Costume c = of(name, p);
        c.origin = origin;
        c.save();
        return c;
    }

    public void delete() throws IOException {
        Files.deleteIfExists(file(id));
        Files.deleteIfExists(png());
    }

    /** Картинка скина, который надет на офлайн-профиль; null, если его нет. */
    public static Path worn(Account a) {
        if (a == null || a.skin == null || a.microsoft() || a.ely()) return null;
        Path p = DIR.resolve(a.skin + ".png");
        return Files.isRegularFile(p) ? p : null;
    }
}
