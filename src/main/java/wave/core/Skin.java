package wave.core;

import static wave.core.Lang.t;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

/** Картинка скина 64×64 и её раскладка: какая точка на какой части тела лежит. */
public final class Skin {
    public static final int SIZE = 64;

    public enum Part {
        HEAD, BODY, ARM_R, ARM_L, LEG_R, LEG_L;

        public Part mirror() {
            return switch (this) {
                case ARM_R -> ARM_L;
                case ARM_L -> ARM_R;
                case LEG_R -> LEG_L;
                case LEG_L -> LEG_R;
                default -> this;
            };
        }
    }

    /** Стороны коробки. Право и лево тут у самого человечка, а не у того, кто на него смотрит. */
    public enum Side {
        RIGHT, FRONT, LEFT, BACK, TOP, BOTTOM;

        public Side mirror() {
            return this == RIGHT ? LEFT : this == LEFT ? RIGHT : this;
        }
    }

    /** Часть тела: u и v задают угол её развёртки, w, h, d размеры в точках. over отмечает верхний слой. */
    public record Box(Part part, boolean over, int u, int v, int w, int h, int d) {
        public int width(Side s) {
            return s == Side.RIGHT || s == Side.LEFT ? d : w;
        }

        public int height(Side s) {
            return s == Side.TOP || s == Side.BOTTOM ? d : h;
        }

        public int x(Side s) {
            return u + switch (s) {
                case RIGHT -> 0;
                case FRONT, TOP -> d;
                case LEFT, BOTTOM -> d + w;
                case BACK -> 2 * d + w;
            };
        }

        public int y(Side s) {
            return s == Side.TOP || s == Side.BOTTOM ? v : v + d;
        }

        /** Номер точки в картинке. */
        public int at(Side s, int x, int y) {
            return (y(s) + y) * SIZE + x(s) + x;
        }
    }

    /** Точка на теле. */
    public record Spot(Box box, Side side, int x, int y) {
        public int index() {
            return box.at(side, x, y);
        }
    }

    private static final List<Box> CLASSIC = boxes(4), SLIM = boxes(3);
    private static final Spot[] CLASSIC_SPOTS = spots(CLASSIC), SLIM_SPOTS = spots(SLIM);

    private Skin() {}

    private static List<Box> boxes(int arm) {
        return List.of(new Box(Part.HEAD, false, 0, 0, 8, 8, 8), new Box(Part.BODY, false, 16, 16, 8, 12, 4),
                new Box(Part.ARM_R, false, 40, 16, arm, 12, 4), new Box(Part.ARM_L, false, 32, 48, arm, 12, 4),
                new Box(Part.LEG_R, false, 0, 16, 4, 12, 4), new Box(Part.LEG_L, false, 16, 48, 4, 12, 4),
                new Box(Part.HEAD, true, 32, 0, 8, 8, 8), new Box(Part.BODY, true, 16, 32, 8, 12, 4),
                new Box(Part.ARM_R, true, 40, 32, arm, 12, 4), new Box(Part.ARM_L, true, 48, 48, arm, 12, 4),
                new Box(Part.LEG_R, true, 0, 32, 4, 12, 4), new Box(Part.LEG_L, true, 0, 48, 4, 12, 4));
    }

    private static Spot[] spots(List<Box> boxes) {
        Spot[] r = new Spot[SIZE * SIZE];
        for (Box b : boxes) for (Side s : Side.values())
            for (int y = 0; y < b.height(s); y++) for (int x = 0; x < b.width(s); x++) r[b.at(s, x, y)] = new Spot(b, s, x, y);
        return r;
    }

    public static List<Box> boxes(boolean slim) {
        return slim ? SLIM : CLASSIC;
    }

    public static Box box(Part p, boolean over, boolean slim) {
        for (Box b : boxes(slim)) if (b.part == p && b.over == over) return b;
        throw new IllegalArgumentException(p.toString());
    }

    /** Что лежит в точке картинки; null, если она ни к чему не относится. */
    public static Spot spot(int index, boolean slim) {
        return (slim ? SLIM_SPOTS : CLASSIC_SPOTS)[index];
    }

    /** Та же точка на другой половине тела. */
    public static int mirror(int index, boolean slim) {
        Spot s = spot(index, slim);
        if (s == null) return index;
        Side side = s.side.mirror();
        return box(s.box.part.mirror(), s.box.over, slim).at(side, s.box.width(s.side) - 1 - s.x, s.y);
    }

    /** Откуда брать каждую точку, когда ширина рук меняется; -1 там, где пусто. */
    public static int[] arms(boolean toSlim) {
        int[] r = new int[SIZE * SIZE];
        int[] columns = toSlim ? new int[]{0, 1, 3} : new int[]{0, 1, 1, 2};
        for (int i = 0; i < r.length; i++) {
            Spot s = spot(i, toSlim);
            if (s == null) r[i] = -1;
            else if (s.box.part != Part.ARM_L && s.box.part != Part.ARM_R) r[i] = i;
            else r[i] = box(s.box.part, s.box.over, !toSlim).at(s.side, s.side == Side.LEFT || s.side == Side.RIGHT ? s.x : columns[s.x], s.y);
        }
        return r;
    }

    /** Прочитанная картинка: уже 64×64, даже если была старой, 64×32. */
    public record Picture(int[] pixels, boolean slim) {}

    public static Picture read(byte[] png) throws IOException {
        BufferedImage i;
        try {
            i = ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException | RuntimeException e) {
            i = null;
        }
        if (i == null) throw new IOException(t("Это не картинка или файл повреждён."));
        int w = i.getWidth(), h = i.getHeight();
        if (w != SIZE || h != SIZE && h != SIZE / 2)
            throw new IOException(t("Скин должен быть картинкой 64×64 или 64×32 точки, а эта {0}×{1}.", w, h));
        int[] p = new int[SIZE * SIZE];
        i.getRGB(0, 0, w, h, p, 0, w);
        if (h == SIZE / 2) {
            // В старых скинах левые рука и нога были отражением правых
            for (Box b : CLASSIC) if (!b.over && (b.part == Part.ARM_L || b.part == Part.LEG_L))
                for (Side s : Side.values()) for (int y = 0; y < b.height(s); y++) for (int x = 0; x < b.width(s); x++)
                    p[b.at(s, x, y)] = p[mirror(b.at(s, x, y), false)];
            // А там, где прозрачного слоя не бывало, он залит целиком: тогда его не показывает и сама игра
            boolean solid = true;
            Box hat = box(Part.HEAD, true, false);
            for (Side s : Side.values()) for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) solid &= p[hat.at(s, x, y)] >>> 24 == 255;
            if (solid) for (Side s : Side.values()) for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) p[hat.at(s, x, y)] = 0;
            return new Picture(clean(p, false), false);
        }
        // У тонких рук последние столбцы развёртки пустые
        boolean slim = true;
        for (int y = 20; y < 32; y++) slim &= p[y * SIZE + 54] >>> 24 == 0 && p[y * SIZE + 55] >>> 24 == 0;
        return new Picture(clean(p, slim), slim);
    }

    /** Чужая картинка любого размера. slim: о тонких руках сказано отдельно, по самой картинке их видно не всегда. */
    public static Picture read(byte[] png, boolean slim) throws IOException {
        Picture p = read(fit(png));
        return slim && !p.slim ? new Picture(clean(p.pixels, true), true) : p;
    }

    /** Чужая картинка в размере, который понимает игра: крупные скины уменьшаются. */
    static byte[] fit(byte[] png) throws IOException {
        BufferedImage i;
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(png))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException(t("Это не картинка или файл повреждён."));
            var r = readers.next();
            try {
                r.setInput(in, true, true);
                // Размер узнаём до чтения: маленький файл может оказаться огромной картинкой
                int w = r.getWidth(0), h = r.getHeight(0);
                if (w < SIZE || w > 1024 || w % SIZE != 0 || h != w && h != w / 2)
                    throw new IOException(t("Скин должен быть картинкой 64×64 или 64×32 точки, а эта {0}×{1}.", w, h));
                i = r.read(0);
            } catch (RuntimeException e) {
                throw new IOException(t("Это не картинка или файл повреждён."), e);
            } finally {
                r.dispose();
            }
        }
        int k = i.getWidth() / SIZE, height = i.getHeight() / k;
        int[] p = new int[SIZE * SIZE];
        for (int y = 0; y < height; y++) for (int x = 0; x < SIZE; x++) {
            int a = 0, r = 0, g = 0, b = 0;
            for (int c : i.getRGB(x * k, y * k, k, k, null, 0, k)) {
                int alpha = c >>> 24;
                a += alpha;
                r += (c >> 16 & 255) * alpha;
                g += (c >> 8 & 255) * alpha;
                b += (c & 255) * alpha;
            }
            if (a * 2 >= 255 * k * k || k == 1 && a > 0) p[y * SIZE + x] = a / (k * k) << 24 | r / a << 16 | g / a << 8 | b / a;
        }
        return png(p, height);
    }

    /** Тело не бывает прозрачным, а точки вне развёртки игре не нужны. */
    static int[] clean(int[] p, boolean slim) {
        for (int i = 0; i < p.length; i++) {
            Spot s = spot(i, slim);
            if (s == null) p[i] = 0;
            else if (!s.box.over) p[i] |= 0xFF000000;
        }
        return p;
    }

    /** До 1.8 скин был вдвое ниже: без тонких рук и без верхнего слоя на теле. */
    static boolean old(String mc, String released) {
        var m = java.util.regex.Pattern.compile("1\\.(\\d+)(\\D.*)?").matcher(mc);
        return m.matches() ? Integer.parseInt(m.group(1)) < 8 : released.compareTo("2014-01-16") < 0;
    }

    /** Картинка 64×32 для старых версий: куртка и рукава с верхнего слоя переходят на само тело. */
    static byte[] old(int[] pixels, boolean slim) {
        int[] p = new int[SIZE * SIZE], from = slim ? arms(false) : null;
        for (int i = 0; i < p.length; i++) p[i] = from == null ? pixels[i] : from[i] < 0 ? 0 : pixels[from[i]];
        for (Box b : CLASSIC) if (b.over && b.part != Part.HEAD) {
            Box under = box(b.part, false, false);
            for (Side s : Side.values()) for (int y = 0; y < b.height(s); y++) for (int x = 0; x < b.width(s); x++) {
                int c = p[b.at(s, x, y)];
                if (c >>> 24 > 127) p[under.at(s, x, y)] = c | 0xFF000000;
            }
        }
        return png(p, SIZE / 2);
    }

    public static BufferedImage image(int[] pixels) {
        BufferedImage i = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        i.setRGB(0, 0, SIZE, SIZE, pixels, 0, SIZE);
        return i;
    }

    public static byte[] png(int[] pixels) {
        return png(pixels, SIZE);
    }

    private static byte[] png(int[] pixels, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image(pixels).getSubimage(0, 0, SIZE, height), "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }
}
