package wave.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.UnaryOperator;

/**
 * Настройки самой игры, файл options.txt. Меняет только те строки, о которых просят, остальные остаются байт в байт.
 * Названия настроек и вид значений менялись от версии к версии, поэтому у каждой записано, с какой версии по какую она была.
 */
final class Options {
    /** Насколько упрощать картинку: почти незаметно или ради каждого кадра. */
    enum Look {SOFT, HARD}

    /** since включительно, until не включая; null значит «с самого начала» и «до сих пор». def: что выбирает сама игра. Кавычки у значений не пишутся. */
    private record Knob(String key, String since, String until, String def, UnaryOperator<String> soft, UnaryOperator<String> hard) {
        boolean in(String mc) {
            return (since == null || VersionOrder.compare(mc, since) >= 0) && (until == null || VersionOrder.compare(mc, until) < 0);
        }
    }

    private static final List<Knob> LOOK = List.of(
            // Раньше дальность была номером: 0 далеко, 1 обычно, 2 близко, 3 рядом
            new Knob("viewDistance", null, "1.7", "0", least(1), least(2)),
            new Knob("renderDistance", "1.7", null, "12", most(10), most(6)),
            new Knob("simulationDistance", "1.18", null, "12", most(6), most(5)),
            new Knob("fancyGraphics", null, "1.16", "true", v -> v, v -> "false"),
            new Knob("graphicsMode", "1.16", "1.21.11", "1", most(1), v -> "0"),
            // Набор «свой»: с другим названием игра показывала бы не то, что выбрано на самом деле
            new Knob("graphicsPreset", "1.21.11", null, "fancy", v -> "custom", v -> "custom"),
            new Knob("cutoutLeaves", "1.21.11", null, "true", v -> v, v -> "false"),
            new Knob("improvedTransparency", "1.21.11", null, "false", v -> "false", v -> "false"),
            new Knob("weatherRadius", "1.21.11", null, "10", most(5), most(5)),
            new Knob("clouds", null, "1.8", "true", v -> v, v -> "false"),
            new Knob("renderClouds", "1.8", null, "true", v -> v.equals("true") ? "fast" : v, v -> "false"),
            new Knob("cloudRange", "1.21.6", null, "128", most(64), most(32)),
            new Knob("particles", null, null, "0", least(1), least(2)),
            new Knob("entityShadows", "1.8", null, "true", v -> "false", v -> "false"),
            new Knob("entityDistanceScaling", "1.16", null, "1.0", most(1), most(.75)),
            new Knob("biomeBlendRadius", "1.13", null, "2", most(1), most(0)),
            // С 1.9 включено и так
            new Knob("useVbo", "1.8", "1.9", "false", v -> "true", v -> "true"));

    private static final List<Knob> LIMIT = List.of(
            new Knob("fpsLimit", null, "1.7", "1", v -> "0", v -> "0"),
            // 260 на ползунке значит «без ограничения»
            new Knob("maxFps", "1.7", null, "120", v -> "260", v -> "260"),
            new Knob("enableVsync", "1.3", null, "true", v -> "false", v -> "false"));

    private static UnaryOperator<String> most(double max) {
        return v -> number(v) <= max ? v : whole(v, max);
    }

    private static UnaryOperator<String> least(double min) {
        return v -> number(v) >= min ? v : whole(v, min);
    }

    private static String whole(String like, double v) {
        return like.contains(".") ? String.valueOf(v) : String.valueOf((int) v);
    }

    private static double number(String v) {
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            // Не число: такую строку не трогаем
            return Double.NaN;
        }
    }

    private final Path file;
    private final String mc, end;
    private final List<String> lines = new ArrayList<>();

    private Options(Path file, String mc) throws IOException {
        this.file = file;
        this.mc = mc;
        // Имена ресурспаков старые версии писали в кодировке системы. Так все байты вернутся в файл теми же
        String text = Files.isRegularFile(file) ? new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1) : "";
        end = text.contains("\r\n") ? "\r\n" : "\n";
        for (String l : text.split("\r?\n")) if (!l.isEmpty()) lines.add(l);
    }

    static Options of(Instance in) throws IOException {
        return new Options(in.game().resolve("options.txt"), in.mc);
    }

    /** Игру ещё не запускали, и файла нет. */
    boolean fresh() {
        return !Files.isRegularFile(file);
    }

    /** Значение как в файле, вместе с кавычками; null, если строки нет. */
    String get(String key) {
        for (String l : lines) if (l.startsWith(key + ":")) return l.substring(key.length() + 1);
        return null;
    }

    /** null убирает строку, и игра возьмёт своё обычное значение. */
    void set(String key, String value) {
        for (int i = 0; i < lines.size(); i++) if (lines.get(i).startsWith(key + ":")) {
            if (value == null) lines.remove(i);
            else lines.set(i, key + ":" + value);
            return;
        }
        if (value != null) lines.add(key + ":" + value);
    }

    void save() throws IOException {
        Files.createDirectories(file.getParent());
        Path part = file.resolveSibling("options.txt.part");
        Files.write(part, (String.join(end, lines) + end).getBytes(StandardCharsets.ISO_8859_1));
        FileUtil.moveOver(part, file);
    }

    /** Одна строка настроек: была такой, станет другой. from равно null, если в файле её не было. */
    record Change(String key, String from, String to, String shown, String wanted) {}

    /** Что надо поменять, чтобы картинка стала проще. Пусто, если проще уже некуда. */
    List<Change> look(Look l) {
        List<Change> r = changes(LOOK, l);
        // Одно название набора ничего не ускоряет
        return r.stream().allMatch(c -> c.key.equals("graphicsPreset")) ? List.of() : r;
    }

    /** Что надо поменять, чтобы игра не ограничивала число кадров сама. */
    List<Change> limit() {
        return changes(LIMIT, Look.SOFT);
    }

    private List<Change> changes(List<Knob> knobs, Look l) {
        List<Change> r = new ArrayList<>();
        for (Knob k : knobs) {
            String raw = get(k.key);
            if (raw == null && !k.in(mc)) continue;
            // С 1.19 слова пишутся в кавычках
            boolean quoted = raw != null ? raw.startsWith("\"") : (k.key.equals("renderClouds") || k.key.equals("graphicsPreset")) && VersionOrder.compare(mc, "1.19") >= 0;
            String now = raw == null ? k.def : raw.replace("\"", "").strip(), to = (l == Look.SOFT ? k.soft : k.hard).apply(now);
            if (!to.equals(now)) r.add(new Change(k.key, raw, quoted ? "\"" + to + "\"" : to, now, to));
        }
        return r;
    }
}
