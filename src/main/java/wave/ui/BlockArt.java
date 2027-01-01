package wave.ui;

import static wave.core.Lang.key;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

/** Значки сборок: кубики, чьи текстуры 16×16 рисует код. Ничего из файлов игры здесь нет. */
public enum BlockArt {
    WATER(key("Волна"), 0x3FA9C9), GRASS(key("Дёрн"), 0x6FB04A), STONE(key("Камень"), 0x93A0A6), PLANKS(key("Доски"), 0xC99A5B),
    COPPER(key("Медь"), 0x55B79A), AMETHYST(key("Аметист"), 0xA583DB), ICE(key("Лёд"), 0x8FC3EE), MAGMA(key("Магма"), 0xEE7B30),
    DIAMOND(key("Алмазы"), 0x5AD3D1), SAND(key("Песок"), 0xDCC98C), HONEY(key("Соты"), 0xEFAE34), BRICKS(key("Кирпич"), 0xC9705A),
    BENCH(key("Верстак"), 0xBC8248), PUMPKIN(key("Тыква"), 0xE58A2B), OBSIDIAN(key("Обсидиан"), 0x7E67B0), CHERRY(key("Сакура"), 0xEFA3BF);

    public final String title;
    /** Цвет, в который красятся кнопка и волна в шапке этой сборки. */
    public final Color accent;
    private BufferedImage top, left, right;
    private BufferedImage[] snowy;
    private final Map<Integer, BufferedImage> cache = new HashMap<>();

    BlockArt(String title, int accent) {
        this.title = title;
        this.accent = new Color(accent);
    }

    public static BlockArt of(String name) {
        for (BlockArt b : values()) if (b.name().equalsIgnoreCase(name)) return b;
        return GRASS;
    }

    public static BlockArt random() {
        List<BlockArt> l = List.of(values());
        return l.get(new Random().nextInt(l.size()));
    }

    // ---------- Текстуры ----------

    private interface Pixel {
        int at(int x, int y);
    }

    private static BufferedImage paint(Pixel p) {
        BufferedImage i = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) i.setRGB(x, y, p.at(x, y));
        return i;
    }

    /** Повторяемый «шум» 0..1 для точки. */
    static double noise(int x, int y, int seed) {
        long h = x * 374761393L + y * 668265263L + seed * 2147483647L;
        h = (h ^ (h >>> 13)) * 1274126177L;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0;
    }

    /** Шум пятнами 2×2 вперемешку с мелким: так зерно выглядит нарисованным, а не случайным. */
    private static double patches(int x, int y, int seed) {
        return noise((x + 1) / 2, y / 2, seed) * .6 + noise(x, y, seed + 7) * .4;
    }

    private static int pick(double t, int... shades) {
        return shades[Math.min(shades.length - 1, Math.max(0, (int) (t * shades.length)))];
    }

    private static final Pixel DIRT = (x, y) -> pick(patches(x, y, 3), 0x5E4230, 0x6F5039, 0x7F5D43, 0x8C6A4E);
    private static final Pixel ROCK = (x, y) -> pick(patches(x, y, 11), 0x6D777B, 0x7B868A, 0x879296, 0x949FA3);

    private static int plank(int x, int y, int a, int b, int c, int seam) {
        int row = y / 4;
        if (y % 4 == 3 || x == (row % 2 == 0 ? 11 : 4)) return seam;
        return pick(noise(x / 3, y, row + 20), a, b, c);
    }

    private void draw() {
        if (top != null) return;
        switch (this) {
            case WATER -> {
                Pixel side = (x, y) -> {
                    int crest = 2 + new int[]{0, 0, 1, 2, 2, 3, 2, 1}[(x + 2) % 8];
                    int second = crest + 6;
                    if (y < crest) return pick(noise(x, y, 5), 0xE8FAFA, 0xCFF1F3);
                    if (y == crest || y == crest + 1 && x % 3 != 0) return 0xA3E1E8;
                    if (y == second) return 0x57BCD3;
                    return y < second ? pick(noise(x / 2, y, 9), 0x3FA9C9, 0x379CBF) : pick(noise(x / 2, y, 9), 0x277FA8, 0x1F6F98);
                };
                top = paint((x, y) -> {
                    int w = (x + y + new int[]{0, 1, 1, 0}[(x / 2) % 4]) % 8;
                    return w == 0 ? 0xF0FCFC : w == 1 ? 0xBEEBEF : pick(noise(x, y, 2), 0x74CCDC, 0x66C2D5);
                });
                left = paint(side);
                right = paint(side);
            }
            case GRASS -> {
                Pixel green = (x, y) -> pick(patches(x, y, 1), 0x5C9A3C, 0x69A945, 0x77B84F, 0x86C45C);
                Pixel side = (x, y) -> y < 3 + (int) (noise(x, 0, 4) * 3) ? green.at(x, y + 5) : DIRT.at(x, y);
                top = paint(green);
                left = paint(side);
                right = paint((x, y) -> side.at((x + 6) % 16, y));
            }
            case STONE -> {
                top = paint(ROCK);
                left = paint((x, y) -> ROCK.at(x + 5, y));
                right = paint((x, y) -> ROCK.at(x + 9, y + 3));
            }
            case PLANKS -> {
                Pixel p = (x, y) -> plank(x, y, 0xC09055, 0xCB9D61, 0xB5854B, 0x8A6236);
                top = left = right = paint(p);
            }
            case COPPER -> {
                Pixel p = (x, y) -> {
                    if (x % 8 == 7 || y % 8 == 7) return 0x2F7A6A;
                    double n = patches(x, y, 31);
                    return n > .74 ? pick(noise(x, y, 8), 0xC8764F, 0xD98A60) : pick(n / .74, 0x429A84, 0x4FAE94, 0x60BFA4);
                };
                top = left = right = paint(p);
            }
            case AMETHYST -> {
                Pixel p = (x, y) -> {
                    int d = (x + 2 * y) % 11, e = (3 * x - y + 32) % 13;
                    return d == 0 ? 0xE5D3FF : e == 0 ? 0xC6A8F0 : pick(((x + 2 * y) / 11 + (3 * x - y + 32) / 13) % 4 / 4.0 + noise(x, y, 2) * .1, 0x7B58B5, 0x8D69C8, 0x9E7AD8, 0x6B49A3);
                };
                top = left = right = paint(p);
            }
            case ICE -> {
                Pixel p = (x, y) -> {
                    int d = (x + y) % 16;
                    return d == 4 || d == 5 && y > 5 || d == 13 && x > 7 ? 0xE9F6FF : pick(patches(x, y, 6), 0x86B8EA, 0x93C3EF, 0x9FCCF3);
                };
                top = left = right = paint(p);
            }
            case MAGMA -> {
                Pixel p = (x, y) -> {
                    double v = Math.abs(Math.sin(x * .55 + noise(x / 3, y / 3, 2) * 2.4) + Math.cos(y * .6 + noise(x / 4, y / 4, 9) * 2.2));
                    return v < .2 ? 0xFFC94D : v < .42 ? 0xF0852B : v < .6 ? 0xA9421A : pick(noise(x, y, 3), 0x3B1E1B, 0x4A2722, 0x331817);
                };
                top = left = right = paint(p);
            }
            case DIAMOND -> {
                int[][] gems = {{3, 3}, {10, 2}, {7, 7}, {12, 9}, {3, 11}, {9, 13}};
                Pixel p = (x, y) -> {
                    for (int[] g : gems) {
                        int dx = x - g[0], dy = y - g[1];
                        if (dx == 0 && dy == 0) return 0xE6FFFC;
                        if (Math.abs(dx) + Math.abs(dy) == 1) return dx + dy < 0 ? 0x8DF0EA : 0x4CC9C8;
                        if (dx == 1 && dy == 1) return 0x2E8F94;
                    }
                    return ROCK.at(x, y);
                };
                top = left = right = paint(p);
            }
            case SAND -> {
                top = paint((x, y) -> pick(patches(x, y, 14), 0xD6C487, 0xDFCE94, 0xE7D8A3));
                left = paint((x, y) -> y % 5 == 4 && noise(x / 3, y, 3) > .3 ? 0xC9B577 : pick(patches(x, y, 15), 0xD6C487, 0xDFCE94, 0xE7D8A3));
                right = left;
            }
            case HONEY -> {
                Pixel p = (x, y) -> {
                    int row = y / 4, sx = (x + row % 2 * 3) % 6, sy = y % 4;
                    return sy == 3 || sx == 5 ? 0xB06F16 : sy == 0 && sx < 3 ? 0xFFDD7A : pick(noise(x / 6, row, 5), 0xE79C22, 0xF2B23A, 0xD98A18);
                };
                top = left = right = paint(p);
            }
            case BRICKS -> {
                Pixel p = (x, y) -> {
                    int row = y / 4;
                    if (y % 4 == 3 || (x + row % 2 * 4) % 8 == 7) return 0xC4B7AC;
                    return pick(noise((x + row % 2 * 4) / 8, row, 8) * .6 + noise(x, y, 2) * .4, 0xA24E3D, 0xB25A47, 0xBF6852);
                };
                top = left = right = paint(p);
            }
            case BENCH -> {
                Pixel wood = (x, y) -> plank(x, y, 0xA9743C, 0xB88247, 0x9C6933, 0x6F4822);
                top = paint((x, y) -> {
                    if (x == 0 || y == 0 || x == 15 || y == 15) return 0x6F4822;
                    boolean cell = (x - 2) % 4 < 3 && (y - 2) % 4 < 3 && x > 1 && x < 14 && y > 1 && y < 14;
                    return cell ? pick(noise(x, y, 4), 0xD9AE74, 0xE2BA82) : 0x8A5D2E;
                });
                left = paint((x, y) -> {
                    if (y < 3) return 0x8A5D2E;
                    if (x == 4 && y > 5 && y < 13) return 0x5B3A1B;           // рукоять
                    if (y > 4 && y < 8 && x > 1 && x < 8) return y == 5 ? 0xC9D2D4 : 0x9AA6A9; // молоток
                    return wood.at(x, y);
                });
                right = paint((x, y) -> {
                    if (y < 3) return 0x7B5228;
                    if (x > 3 && x < 12 && y > 5 && y < 10) return y == 9 && x % 2 == 0 ? wood.at(x, y) : y == 6 ? 0xD3DBDD : 0xA5B0B3; // пила
                    return wood.at(x, y);
                });
            }
            case PUMPKIN -> {
                Pixel side = (x, y) -> x % 5 == 4 ? 0xB8621A : pick(patches(x, y, 4), 0xDB7E22, 0xE58C2E, 0xEE9B3F);
                top = paint((x, y) -> Math.abs(x - 7.5) < 2 && Math.abs(y - 7.5) < 2 ? 0x6E8B3A : (x + y) % 5 == 4 ? 0xB8621A : side.at(x == 4 ? 5 : x % 5 == 4 ? x - 1 : x, y));
                right = paint(side);
                String[] face = {"", "", "", "", "..XX......XX..", ".XXXX....XXXX.", "", "", "......XX......", "", ".X.XX.XX.XX.X.", ".XXXXXXXXXXXX.", "..XX.XXXX.XX.."};
                left = paint((x, y) -> y < face.length && x > 0 && x - 1 < face[y].length() && face[y].charAt(x - 1) == 'X' ? pick(noise(x, y, 3), 0x3A1D08, 0x552B0B) : side.at(x, y));
            }
            case OBSIDIAN -> {
                Pixel p = (x, y) -> {
                    double n = patches(x, y, 41);
                    return n > .82 ? 0x7A62AA : pick(n / .82, 0x17112A, 0x221A3B, 0x2D234C, 0x3B2F60);
                };
                top = left = right = paint(p);
            }
            case CHERRY -> {
                Pixel p = (x, y) -> pick(patches(x, y, 23), 0xC9718F, 0xE08FAC, 0xEFA9C2, 0xF8C6D7, 0xFFE3EC);
                top = paint(p);
                left = paint((x, y) -> p.at(x + 4, y + 2));
                right = paint((x, y) -> p.at(x + 9, y + 5));
            }
        }
    }

    private static final Pixel SNOW = (x, y) -> pick(patches(x, y, 52), 0xE3EFF4, 0xEEF7FA, 0xF7FCFD, 0xFFFFFF);

    /** Боковая грань со снегом, который свисает сверху. */
    private static BufferedImage drip(BufferedImage side, int shift) {
        return paint((x, y) -> {
            int deep = 2 + (int) (noise((x + shift) / 2, 1, 53) * 3);
            return y < deep ? SNOW.at(x + shift, y) : y == deep ? 0xBDD3DC : side.getRGB(x, y) & 0xFFFFFF;
        });
    }

    // ---------- Куб ----------

    private static BufferedImage shade(BufferedImage src, double k) {
        BufferedImage r = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            Color c = new Color(src.getRGB(x, y));
            r.setRGB(x, y, new Color((int) (c.getRed() * k), (int) (c.getGreen() * k), (int) (c.getBlue() * k)).getRGB());
        }
        return r;
    }

    /** Картинка куба size×size точек экрана. */
    public BufferedImage render(int size) {
        return render(size, false);
    }

    /** snow кладёт снег на верхнюю грань, как в снежном биоме. */
    synchronized BufferedImage render(int size, boolean snow) {
        return cache.computeIfAbsent(snow ? -size : size, key -> {
            int s = size;
            draw();
            BufferedImage top = this.top, left = this.left, right = this.right;
            if (snow) {
                if (snowy == null) snowy = new BufferedImage[]{paint(SNOW), drip(left, 0), drip(right, 7)};
                top = snowy[0];
                left = snowy[1];
                right = snowy[2];
            }
            int k = 4, n = s * k;
            BufferedImage big = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = big.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            double w = n * .455, q = w / 2, h = n - 2 * q - n * .02, cx = n / 2.0, y0 = n * .01;
            face(g, top, cx, y0, w, q, -w, q);
            face(g, shade(left, .82), cx - w, y0 + q, w, q, 0, h);
            face(g, shade(right, .62), cx, y0 + 2 * q, w, -q, 0, h);
            g.dispose();
            // Сглаживаем уменьшением вдвое и ещё раз вдвое
            for (int m = n / 2; m >= s; m /= 2) {
                BufferedImage half = new BufferedImage(m, m, BufferedImage.TYPE_INT_ARGB);
                Graphics2D h2 = half.createGraphics();
                h2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                h2.drawImage(big, 0, 0, m, m, null);
                h2.dispose();
                big = half;
            }
            return big;
        });
    }

    private static void face(Graphics2D g, BufferedImage t, double x, double y, double ux, double uy, double vx, double vy) {
        g.drawImage(t, new AffineTransform(ux / 16, uy / 16, vx / 16, vy / 16, x, y), null);
    }

    public Icon icon(int size) {
        return icon(size, false);
    }

    /** Значок, на котором в праздники лежит снег. */
    Icon festive(int size) {
        return icon(size, true);
    }

    private Icon icon(int size, boolean festive) {
        return new Icon() {
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                double k = g2.getTransform().getScaleX();
                BufferedImage i = render((int) Math.round(size * k), festive && Holiday.on());
                g2.translate(x, y);
                g2.scale(1 / k, 1 / k);
                g2.drawImage(i, 0, 0, null);
                g2.dispose();
            }

            @Override public int getIconWidth() {
                return size;
            }

            @Override public int getIconHeight() {
                return size;
            }
        };
    }
}
