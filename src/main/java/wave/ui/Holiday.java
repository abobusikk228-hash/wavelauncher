package wave.ui;

import wave.core.Settings;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.util.*;

/** Рождественский наряд лаунчера: снег, гирлянда, сугробы, ёлка. Всё рисует код крупными точками, как и волны. */
final class Holiday {
    /** Точка, из которых сложены снег и фигуры. */
    static final int DOT = 3;
    private static final Color[] LIGHTS = {new Color(0xF0525A), new Color(0xFFC857), new Color(0x5BC8F5), new Color(0x7BD66B)};
    private static final Color RED = new Color(0xD23B44), DARK_RED = new Color(0x9E2832), WHITE = new Color(0xF7FCFD), SHADE = new Color(0xC3D8E0);

    private static final Set<JComponent> watching = Collections.newSetFromMap(new WeakHashMap<>());
    private static final javax.swing.Timer timer = new javax.swing.Timer(66, e -> tick());
    private static long last;
    /** Время праздника в секундах. Стоит, пока лаунчер не на виду: игре рядом нужен процессор. */
    static double time = 40;

    private Holiday() {}

    static boolean on() {
        return Settings.get().festive(LocalDate.now());
    }

    // ---------- Движение ----------

    /** Перерисовывает компонент, пока он показан и праздник идёт. Вызывать из addNotify. */
    static void watch(JComponent c) {
        watching.add(c);
        if (on() && Settings.get().snow && !timer.isRunning()) {
            last = System.nanoTime();
            timer.start();
        }
    }

    static void leave(JComponent c) {
        watching.remove(c);
        if (watching.isEmpty()) timer.stop();
    }

    private static void tick() {
        if (!on() || !Settings.get().snow) {
            timer.stop();
            return;
        }
        long now = System.nanoTime();
        double passed = Math.min(.15, (now - last) / 1e9);
        last = now;
        // Активного окна у Java нет, значит смотрят не на лаунчер
        if (KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow() == null) return;
        time += passed;
        for (JComponent c : new ArrayList<>(watching)) if (c.isShowing()) c.repaint();
    }

    // ---------- Снег ----------

    /** Цвет снега поверх этого фона: на светлой теме белое не видно, поэтому хлопья голубоватые. */
    static Color snow(Color back, double strength) {
        return Theme.dark ? Theme.mix(back, WHITE, strength) : Theme.mix(back, new Color(0x6FA9C4), strength * .75);
    }

    private static int snap(double v, int dot) {
        return (int) Math.floor(v / dot) * dot;
    }

    /** Падающий снег. Место каждой снежинки считается от времени, помнить ничего не нужно. Выше quiet он бледный: там надписи. */
    static void snow(Graphics2D g, int w, int h, int quiet, Color back) {
        Color far = snow(back, .2), middle = snow(back, .38), near = snow(back, .62);
        for (int i = 0, n = w * h / 3600; i < n; i++) {
            double a = BlockArt.noise(i, 1, 77), b = BlockArt.noise(i, 2, 78), d = BlockArt.noise(i, 3, 79);
            // Чем ближе снежинка, тем она крупнее, ярче и быстрее
            boolean big = d > .86;
            double y = (b * (h + 24) + time * (big ? 32 : 12 + d * 16)) % (h + 24) - 12;
            double x = a * w + Math.sin(time * (.35 + d * .5) + a * 20) * (big ? 16 : 9);
            g.setColor(y < quiet ? far : big ? near : d > .5 ? middle : far);
            g.fillRect(snap(x, DOT), snap(y, DOT), big ? 2 * DOT : DOT, big ? 2 * DOT : DOT);
        }
    }

    /** Снег, который лежит на верхнем крае: от одной до трёх точек толщиной. */
    static void cap(Graphics2D g, int x, int y, int w, int dot, int seed) {
        for (int i = 0, n = w / dot; i < n; i++) {
            int deep = 1 + (int) (BlockArt.noise(i / 3, seed, 5) * 1.6 + BlockArt.noise(i, seed, 6) * .9);
            if (i == 0 || i == n - 1) deep = 1;
            g.setColor(WHITE);
            g.fillRect(x + i * dot, y, dot, deep * dot);
            g.setColor(SHADE);
            g.fillRect(x + i * dot, y + deep * dot - Math.max(1, dot / 3), dot, Math.max(1, dot / 3));
        }
    }

    // ---------- Гирлянда ----------

    private static boolean lit(int i) {
        return !Settings.get().snow || (int) (time / 1.1 + i * .5) % 2 == 0;
    }

    /** Еловая гирлянда с лампочками вдоль верхнего края. */
    static void garland(Graphics2D g, int w, int dot) {
        Color wire = Theme.dark ? new Color(0x2F7D50) : new Color(0x2C7A4C), needle = Theme.dark ? new Color(0x4AA56C) : new Color(0x4FA872);
        int swags = Math.max(1, Math.round(w / (44f * dot)));
        double len = (double) w / swags, deep = 3.2 * dot;
        for (int x = 0, i = 0; x < w; x += dot, i++) {
            int y = sag(x, len, deep, dot);
            double n = BlockArt.noise(i, 0, 91);
            g.setColor(n > .5 ? needle : wire);
            g.fillRect(x, y, dot, dot);
            g.setColor(n > .5 ? wire : needle);
            if (i % 2 == 0) g.fillRect(x, y - dot, dot, dot);
            else g.fillRect(x, y + dot, dot, dot);
        }
        int each = 5;
        for (int i = 0; i < swags * each; i++) {
            int x = snap((i + .5) * len / each, dot), y = sag(x, len, deep, dot) + 2 * dot;
            light(g, x, y, dot, LIGHTS[i % LIGHTS.length], lit(i));
        }
    }

    private static int sag(int x, double len, double deep, int dot) {
        double u = x % len / len;
        return snap(deep * 4 * u * (1 - u), dot);
    }

    private static void light(Graphics2D g, int x, int y, int dot, Color c, boolean lit) {
        if (lit) {
            // Свечение ступеньками: круглое сияние выбивалось бы из точек
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Theme.dark ? 46 : 60));
            g.fillRect(x - dot, y - dot, 4 * dot, 5 * dot);
            g.fillRect(x - 2 * dot, y, 6 * dot, 3 * dot);
        }
        g.setColor(lit ? c : Theme.mix(c, Theme.surface, .55));
        g.fillRect(x, y, 2 * dot, 3 * dot);
        if (lit) {
            g.setColor(Theme.mix(c, Color.WHITE, .7));
            g.fillRect(x, y, dot, dot);
        }
    }

    // ---------- Фигуры ----------

    static final String[] TREE = {
            "........Y........",
            ".......YYY.......",
            "........Y........",
            ".......WGW.......",
            "......WGGGW......",
            "......GG2GG......",
            ".....G1GGGGG.....",
            "....WWGGGgGWW....",
            "......GGG4G......",
            ".....W3GgGGW.....",
            "....GGGGGG1GG....",
            "...G2GGgGGGGGG...",
            "..WWGGG4GGGgGWW..",
            "....GGgGGG3GG....",
            "...WG1GGGGGGGW...",
            "..GGGGGG2GGG4GG..",
            ".GG3GGGGGGgGGGGG.",
            "WWWGGG4GGG1GG2WWW",
            "..ggGggGggGggGg..",
            ".......TTT.......",
            ".......TtT......."};
    static final String[] SNOWMAN = {
            "...KKKKK...",
            "...KKKKK...",
            "...KRRRK...",
            ".KKKKKKKKK.",
            "...WWWWs...",
            "..WKWWKWs..",
            "..WWOOWWs..",
            "..WWWWWss..",
            "..RRRRRRr..",
            "..WWWRRWs..",
            ".WWWWRWWWs.",
            "WWWWKWWWWWs",
            "WWWWWWWWWss",
            "WWWWKWWWWss",
            ".WWWWWWsss."};
    static final String[] GIFT = {
            "..Y...Y..",
            "...YyY...",
            "RRRRYRRRR",
            "rrrrYrrrr",
            ".RRRYRRR.",
            ".RRRYRRR.",
            ".YYYyYYY.",
            ".RRRYRRR.",
            ".rrryrrr."};
    static final String[] SMALL_GIFT = {
            "..W.W..",
            "BBBWBBB",
            "bbbWbbb",
            ".BBWBB.",
            ".BBWBB.",
            ".bbWbb."};
    static final String[] HAT = {
            ".......RRRR...",
            ".....RRRRRRR..",
            "....RRRRRRRrr.",
            "...RRRRRRRr.r.",
            "...RRRRRRRr.r.",
            "..RRRRRRRrr.WW",
            "..RRRRRRRr.WWW",
            ".RRRRRRRrr.WWs",
            "WWWWWWWWWWW...",
            "WWWWWWWWWWWs..",
            "WWWWWWWWWWss..",
            ".sssssssss...."};
    static final String[] SMALL_HAT = {
            "...RRRR..",
            "..RRRRRr.",
            ".RRRRRr.r",
            ".RRRRRrWW",
            "WWWWWWWWs",
            "WWWWWWWs.",
            ".ssssss.."};

    private static Color color(char ch, int x, int y) {
        return switch (ch) {
            case 'W' -> WHITE;
            case 's' -> SHADE;
            case 'G' -> BlockArt.noise(x, y, 12) > .5 ? new Color(0x2E8B57) : new Color(0x267A4B);
            case 'g' -> new Color(0x1C6040);
            case 'Y' -> new Color(0xFFD25E);
            case 'y' -> new Color(0xD79A2B);
            case 'T' -> new Color(0x7A5232);
            case 't' -> new Color(0x5E3E26);
            case 'K' -> new Color(0x2A3338);
            case 'O' -> new Color(0xF08A35);
            case 'R' -> RED;
            case 'r' -> DARK_RED;
            case 'B' -> new Color(0x3F8FD6);
            case 'b' -> new Color(0x2C6BA8);
            default -> null;
        };
    }

    /** Рисует фигуру; x, y задают левый верхний угол. */
    static void sprite(Graphics2D g, String[] rows, int x, int y, int dot) {
        for (int r = 0; r < rows.length; r++) for (int c = 0; c < rows[r].length(); c++) {
            char ch = rows[r].charAt(c);
            if (ch == '.') continue;
            int px = x + c * dot, py = y + r * dot;
            if (ch >= '1' && ch <= '4') {
                Color l = LIGHTS[ch - '1'];
                boolean lit = lit(ch - '1' + r);
                if (lit) {
                    g.setColor(new Color(l.getRed(), l.getGreen(), l.getBlue(), 80));
                    g.fillRect(px - dot, py, 3 * dot, dot);
                    g.fillRect(px, py - dot, dot, 3 * dot);
                }
                g.setColor(lit ? Theme.mix(l, Color.WHITE, .25) : Theme.mix(l, new Color(0x1C6040), .55));
            } else g.setColor(color(ch, c, r));
            g.fillRect(px, py, dot, dot);
        }
    }

    static int width(String[] s, int dot) {
        return s[0].length() * dot;
    }

    static int height(String[] s, int dot) {
        return s.length * dot;
    }

    /** Надевает шапку на кубик с этой картинкой: x, y и size задают место кубика. */
    static void hat(Graphics g, int x, int y, int size) {
        if (!on()) return;
        Graphics2D g2 = (Graphics2D) g.create();
        String[] s = size < 60 ? SMALL_HAT : HAT;
        int dot = size < 60 ? 2 : Math.max(3, Math.round(size / 24f));
        // Опушка лежит посередине верхней грани
        sprite(g2, s, x + size / 2 - (size < 60 ? 9 : 6 * dot), y + Math.round(size * .3f) - height(s, dot), dot);
        g2.dispose();
    }

    // ---------- Сугроб на полке ----------

    private static int drift(int x) {
        return snap(4 * Math.sin(x * .031 + 1) + 3 * Math.sin(x * .083), DOT);
    }

    /** Низ полки: сугроб на этой высоте, а на нём, если есть место, снеговик, подарки и ёлка. Выше сугроба свободно free точек. */
    static void yard(Graphics2D g, int w, int ground, int free) {
        if (free >= height(TREE, DOT) + 14) {
            stand(g, TREE, w - 38 - width(TREE, DOT), ground);
            stand(g, GIFT, w - 38 - width(TREE, DOT) - 24, ground);
            stand(g, SMALL_GIFT, w - 38 - width(TREE, DOT) - 50, ground);
            stand(g, SNOWMAN, 28, ground);
        }
        Color top = Theme.dark ? Theme.mix(Theme.bg, WHITE, .85) : Color.WHITE, under = Theme.mix(Theme.bg, top, Theme.dark ? .3 : .55);
        for (int x = 0; x < w; x += DOT) {
            // К правому краю сугроб сходит на нет, чтобы не обрываться стеной
            int left = (w - x) / DOT, y = ground, deep = 1 + (int) (BlockArt.noise(x / DOT / 3, 4, 8) * 2);
            // Когда сборок много, остаётся ровная полоска, чтобы не закрывать последнюю из них
            if (free >= 12) {
                y += drift(x);
                deep++;
            }
            deep = Math.min(left / 3, deep);
            g.setColor(top);
            g.fillRect(x, y, DOT, deep * DOT);
            g.setColor(under);
            g.fillRect(x, y + deep * DOT, DOT, DOT);
        }
    }

    private static void stand(Graphics2D g, String[] s, int x, int ground) {
        sprite(g, s, x, ground + drift(x + width(s, DOT) / 2) - height(s, DOT) + 2 * DOT, DOT);
    }
}
