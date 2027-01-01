package wave.ui;

import wave.core.Settings;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.InputStream;
import java.util.*;
import java.util.List;

/** Фон окна: зимний лес, снятый в самой игре, и снег над ним. Ночь для тёмной темы, утро для светлой. */
final class Backdrop extends JPanel {
    /** Панели, закрывающие лес: за ними снег не виден, и рисовать его там незачем. */
    private static final Set<Ui.Glass> panes = Collections.newSetFromMap(new WeakHashMap<>());

    private BufferedImage sharp, soft;
    private int wide, high;
    private boolean dark;
    private double scale;
    /** Пока окно тянут за край, годится и прежняя картинка: новая готовится, когда размер устоялся. */
    private final javax.swing.Timer settle = new javax.swing.Timer(140, e -> {
        sharp = null;
        repaint();
    });

    Backdrop(LayoutManager l) {
        super(l);
        setBackground(Theme.bg);
        settle.setRepeats(false);
    }

    /** Выбран ли лес: в настройках можно вернуть прежние волны. */
    static boolean on() {
        return !"waves".equals(Settings.get().scene);
    }

    static void pane(Ui.Glass g, boolean shown) {
        if (shown) panes.add(g);
        else panes.remove(g);
    }

    /** Лес позади этого элемента; null, если его там нет: в диалогах или когда выбраны волны. */
    static Backdrop behind(Component c) {
        return on() ? (Backdrop) SwingUtilities.getAncestorOfClass(Backdrop.class, c) : null;
    }

    private static final Set<JComponent> shaded = Collections.newSetFromMap(new WeakHashMap<>());

    /** Под этим элементом надписи лежат прямо на лесу, и его надо притенить. */
    static void shade(JComponent c, boolean shown) {
        if (shown) shaded.add(c);
        else shaded.remove(c);
    }

    private static BufferedImage photo;
    private static boolean night;

    private static synchronized BufferedImage photo(boolean dark) {
        if (photo != null && night == dark) return photo;
        try (InputStream in = Backdrop.class.getResourceAsStream("/scenes/" + (dark ? "night" : "day") + ".jpg")) {
            photo = ImageIO.read(in);
            night = dark;
        } catch (Exception e) {
            e.printStackTrace();
            photo = null;
        }
        return photo;
    }

    // ---------- Картинка ----------

    /** Готовит лес под размер окна: чёткий и размытый, который виден сквозь панели. */
    private void fit(Graphics2D g) {
        double s = g.getTransform().getScaleX();
        int w = (int) Math.ceil(getWidth() * s), h = (int) Math.ceil(getHeight() * s);
        if (sharp != null && dark == Theme.dark && scale == s) {
            if (w == wide && h == high) return;
            wide = w;
            high = h;
            settle.restart();
            return;
        }
        wide = w;
        high = h;
        BufferedImage p = photo(Theme.dark);
        if (p == null) return;
        dark = Theme.dark;
        scale = s;
        double k = Math.max((double) w / p.getWidth(), (double) h / p.getHeight());
        // Небо с верхушками леса важнее низа: там панели
        int pw = (int) Math.round(w / k), ph = (int) Math.round(h / k), px = (p.getWidth() - pw) / 2, py = (int) ((p.getHeight() - ph) * .2);
        BufferedImage cut = p.getSubimage(px, py, Math.min(pw, p.getWidth() - px), Math.min(ph, p.getHeight() - py));
        sharp = resize(cut, w, h, getGraphicsConfiguration());
        BufferedImage small = resize(cut, Math.max(8, getWidth() / 9), Math.max(8, getHeight() / 9), null);
        for (int i = 0; i < 3; i++) small = blur(small);
        // Размытому хватит половины точек
        soft = tint(resize(small, (w + 1) / 2, (h + 1) / 2, null), Theme.surface, Theme.dark ? .66 : .74);
    }

    private static BufferedImage resize(BufferedImage p, int w, int h, GraphicsConfiguration c) {
        return draw(p.getWidth() > w && p.getHeight() > h ? shrink(p, w, h) : p, w, h, c);
    }

    /** Уменьшает, усредняя все точки: Java берёт только соседние, и хвоя на снимке рябит. */
    private static BufferedImage shrink(BufferedImage p, int w, int h) {
        int pw = p.getWidth(), ph = p.getHeight();
        int[] a = p.getRGB(0, 0, pw, ph, null, 0, pw), b = new int[w * ph], r = new int[w * h];
        average(a, b, pw, w, ph, 1, pw, 1, w);
        average(b, r, ph, h, w, w, 1, w, 1);
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        o.setRGB(0, 0, w, h, r, 0, w);
        return o;
    }

    /** Сжимает каждую из rows строк с n точек до m; шаги задают, что считать строкой. */
    private static void average(int[] from, int[] to, int n, int m, int rows, int step, int next, int step2, int next2) {
        double k = (double) n / m;
        for (int x = 0; x < m; x++) {
            double l = x * k, e = Math.min(n, l + k);
            int first = (int) l, last = Math.min(n - 1, (int) Math.ceil(e) - 1);
            int[] part = new int[last - first + 1];
            for (int i = first; i <= last; i++) part[i - first] = (int) Math.round((Math.min(e, i + 1) - Math.max(l, i)) / (e - l) * 65536);
            for (int y = 0; y < rows; y++) {
                int r = 32768, g = 32768, b = 32768, at = y * next + first * step;
                for (int q : part) {
                    int c = from[at];
                    r += (c >> 16 & 255) * q;
                    g += (c >> 8 & 255) * q;
                    b += (c & 255) * q;
                    at += step;
                }
                to[y * next2 + x * step2] = Math.min(255, r >> 16) << 16 | Math.min(255, g >> 16) << 8 | Math.min(255, b >> 16);
            }
        }
    }

    private static BufferedImage draw(BufferedImage p, int w, int h, GraphicsConfiguration c) {
        BufferedImage r = c == null ? new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB) : c.createCompatibleImage(w, h);
        // На экране с масштабом 200 % система отдала бы картинку вдвое больше
        if (r.getWidth() != w || r.getHeight() != h) r = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = r.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(p, 0, 0, w, h, null);
        g.dispose();
        return r;
    }

    private static BufferedImage blur(BufferedImage p) {
        int w = p.getWidth(), h = p.getHeight();
        int[] a = p.getRGB(0, 0, w, h, null, 0, w), b = new int[a.length];
        line(a, b, w, h, 1, w);
        line(b, a, h, w, w, 1);
        BufferedImage r = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        r.setRGB(0, 0, w, h, a, 0, w);
        return r;
    }

    /** Среднее по пяти соседям вдоль строк; шаги задают, что считать строкой. */
    private static void line(int[] from, int[] to, int n, int rows, int step, int next) {
        for (int y = 0; y < rows; y++) for (int x = 0; x < n; x++) {
            int r = 0, g = 0, b = 0;
            for (int d = -2; d <= 2; d++) {
                int c = from[y * next + Math.max(0, Math.min(n - 1, x + d)) * step];
                r += c >> 16 & 255;
                g += c >> 8 & 255;
                b += c & 255;
            }
            to[y * next + x * step] = r / 5 << 16 | g / 5 << 8 | b / 5;
        }
    }

    private static BufferedImage tint(BufferedImage p, Color c, double t) {
        int w = p.getWidth(), h = p.getHeight();
        int[] a = p.getRGB(0, 0, w, h, null, 0, w);
        Random n = new Random(1);
        for (int i = 0; i < a.length; i++) {
            // Едва заметный шум прячет ступеньки на плавных переходах
            double d = n.nextDouble() - .5;
            int r = mix(a[i] >> 16 & 255, c.getRed(), t, d), g = mix(a[i] >> 8 & 255, c.getGreen(), t, d), b = mix(a[i] & 255, c.getBlue(), t, d);
            a[i] = r << 16 | g << 8 | b;
        }
        p.setRGB(0, 0, w, h, a, 0, w);
        return p;
    }

    private static int mix(int a, int b, double t, double noise) {
        return Math.max(0, Math.min(255, (int) Math.round(a + (b - a) * t + noise)));
    }

    // ---------- Рисование ----------

    @Override protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (!on()) return;
        Graphics2D g2 = (Graphics2D) g.create();
        fit(g2);
        if (sharp != null) g2.drawImage(sharp, 0, 0, getWidth(), getHeight(), null);
        if (Settings.get().snow) for (Rectangle r : open()) if (g2.hitClip(r.x, r.y, r.width, r.height)) {
            Graphics2D s = (Graphics2D) g2.create();
            s.clipRect(r.x, r.y, r.width, r.height);
            snow(s, r);
            s.dispose();
        }
        for (JComponent c : shaded) if (c.isShowing() && SwingUtilities.isDescendingFrom(c, this)) shade(g2, SwingUtilities.convertRectangle(c.getParent(), c.getBounds(), this));
        if (Holiday.on()) Holiday.garland(g2, getWidth(), 3);
        g2.dispose();
    }

    /** Тень без видимого края: гуще всего у начала надписей. */
    private static void shade(Graphics2D g, Rectangle r) {
        Color c = Theme.dark ? new Color(0x060B12) : new Color(0xF6F9FC);
        double w = Math.min(r.width, 820), rx = w * .82, ry = Math.max(110, r.height * .95), cx = r.x + w * .3, cy = r.y + r.height * .42;
        int k = Theme.dark ? 96 : 190;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), 1, new Point2D.Double(0, 0), new float[]{0, .45f, .75f, 1}, new Color[]{see(c, k), see(c, k * .78), see(c, k * .26), see(c, 0)},
                MultipleGradientPaint.CycleMethod.NO_CYCLE, MultipleGradientPaint.ColorSpaceType.SRGB, new AffineTransform(rx, 0, 0, ry, cx, cy)));
        g.fill(new Rectangle2D.Double(cx - rx, cy - ry, rx * 2, ry * 2));
    }

    private static Color see(Color c, double alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) alpha);
    }

    /** Заливает фигуру матовым стеклом: за ней виден размытый лес. */
    void glass(Graphics2D g, Component c, Shape s) {
        if (soft == null) {
            g.setColor(Theme.surface);
            g.fill(s);
            return;
        }
        Point at = SwingUtilities.convertPoint(c, 0, 0, this);
        g.setPaint(new TexturePaint(soft, new Rectangle(-at.x, -at.y, getWidth(), getHeight())));
        g.fill(s);
    }

    // ---------- Снег ----------

    /** Части окна, не закрытые панелями. */
    private List<Rectangle> open() {
        List<Rectangle> r = new ArrayList<>(List.of(new Rectangle(0, 0, getWidth(), getHeight())));
        for (Ui.Glass p : panes) {
            if (!p.isShowing() || !SwingUtilities.isDescendingFrom(p, this)) continue;
            Rectangle hole = SwingUtilities.convertRectangle(p.getParent(), p.getBounds(), this);
            List<Rectangle> next = new ArrayList<>();
            for (Rectangle a : r) {
                Rectangle x = a.intersection(hole);
                if (x.isEmpty()) {
                    next.add(a);
                    continue;
                }
                if (x.y > a.y) next.add(new Rectangle(a.x, a.y, a.width, x.y - a.y));
                if (x.y + x.height < a.y + a.height) next.add(new Rectangle(a.x, x.y + x.height, a.width, a.y + a.height - x.y - x.height));
                if (x.x > a.x) next.add(new Rectangle(a.x, x.y, x.x - a.x, x.height));
                if (x.x + x.width < a.x + a.width) next.add(new Rectangle(x.x + x.width, x.y, a.x + a.width - x.x - x.width, x.height));
            }
            r = next;
        }
        return r;
    }

    /** Следующий кадр снега. Участки рисуются по отдельности: одним запросом Java перерисовала бы всё окно. */
    void drift() {
        for (Rectangle r : open()) paintImmediately(r);
    }

    private void snow(Graphics2D g, Rectangle area) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight(), n = Math.min(520, w * h / 2400);
        double time = Holiday.time;
        for (int i = 0; i < n; i++) {
            double a = BlockArt.noise(i, 1, 77), b = BlockArt.noise(i, 2, 78), d = BlockArt.noise(i, 3, 79);
            // Чем ближе снежинка, тем она крупнее, ярче и быстрее
            double near = d * d * d, size = 1.6 + 4 * near, speed = 18 + 52 * near + 14 * b;
            double y = (b * (h + 24) + time * speed) % (h + 24) - 12;
            double x = (a * (w + 60) + time * (4 + 12 * near) + Math.sin(time * (.4 + a * .6) + a * 20) * (6 + 12 * near)) % (w + 60) - 30;
            if (x + size < area.x || x > area.x + area.width || y + size < area.y || y > area.y + area.height) continue;
            g.setColor(new Color(255, 255, 255, (int) (Theme.dark ? 70 + 150 * near + 30 * b : 150 + 100 * near)));
            g.fill(new Rectangle2D.Double(x, y, size, size));
        }
    }

    @Override public void addNotify() {
        super.addNotify();
        Holiday.watch(this);
    }

    @Override public void removeNotify() {
        Holiday.leave(this);
        super.removeNotify();
    }
}
