package wave.ui;

import static wave.core.Lang.*;

import wave.core.Skin;
import wave.core.Skin.Part;
import wave.core.Skin.Side;
import wave.core.Skin.Spot;

import javax.swing.*;
import javax.swing.Timer;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

/** Место, где скин видно и где по нему рисуют: фигура или развёртка. */
final class SkinCanvas extends Ui.Drawn {
    /** Кто рисует. Точки приходят по одной, от нажатия до отпускания. */
    interface Hand {
        int[] pixels();

        boolean slim();

        /** Рисуют ли сейчас: иначе мышь только вертит фигуру. */
        boolean drawing();

        /** Рисуют ли по верхнему слою. */
        boolean over();

        boolean mirror();

        void down(Spot s);

        void move(Spot s);

        void up();
    }

    final Figure.Look look = new Figure.Look();
    private final Hand hand;
    private boolean flat, turning, painting;
    private Point last;
    private Spot hover;
    private BufferedImage shown;
    private int version;
    private String shownFor = "";
    private Timer walk;

    SkinCanvas(Hand hand) {
        this.hand = hand;
        setFocusable(true);
        getAccessibleContext().setAccessibleName(t("Скин"));
        MouseAdapter m = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                last = e.getPoint();
                Spot s = hand.drawing() && SwingUtilities.isLeftMouseButton(e) ? at(e.getX(), e.getY()) : null;
                painting = s != null;
                turning = s == null && !flat;
                if (painting) hand.down(s);
            }

            @Override public void mouseDragged(MouseEvent e) {
                if (last == null) return;
                int dx = e.getX() - last.x, dy = e.getY() - last.y;
                if (painting) {
                    // Быстрое движение приходит редкими точками: проходим весь путь между ними
                    int n = Math.max(1, (int) (Math.hypot(dx, dy) / 2));
                    for (int i = 1; i <= n; i++) {
                        Spot s = at(last.x + dx * i / (double) n, last.y + dy * i / (double) n);
                        if (s != null) hand.move(s);
                    }
                    hover = at(e.getX(), e.getY());
                } else if (turning) {
                    look.yaw += dx * .55;
                    look.pitch = Math.max(-80, Math.min(80, look.pitch + dy * .45));
                    hover = null;
                }
                last = e.getPoint();
                repaint();
            }

            @Override public void mouseReleased(MouseEvent e) {
                if (painting) hand.up();
                painting = turning = false;
                last = null;
                mouseMoved(e);
            }

            @Override public void mouseMoved(MouseEvent e) {
                Spot s = at(e.getX(), e.getY());
                setCursor(Cursor.getPredefinedCursor(hand.drawing() && s != null ? Cursor.CROSSHAIR_CURSOR : flat ? Cursor.DEFAULT_CURSOR : Cursor.MOVE_CURSOR));
                if (Objects.equals(s, hover)) return;
                hover = s;
                repaint();
            }

            @Override public void mouseExited(MouseEvent e) {
                if (hover == null || painting) return;
                hover = null;
                repaint();
            }

            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                if (flat) return;
                zoom(Math.pow(1.12, -e.getPreciseWheelRotation()), e.getY());
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        // Повернуть фигуру можно и стрелками
        for (int[] k : new int[][]{{KeyEvent.VK_LEFT, -15, 0}, {KeyEvent.VK_RIGHT, 15, 0}, {KeyEvent.VK_UP, 0, -10}, {KeyEvent.VK_DOWN, 0, 10}})
            registerKeyboardAction(e -> {
                look.yaw += k[1];
                look.pitch = Math.max(-80, Math.min(80, look.pitch + k[2]));
                repaint();
            }, KeyStroke.getKeyStroke(k[0], 0), WHEN_FOCUSED);
    }

    private void zoom(double by, int y) {
        double was = look.zoom, now = Math.max(1, Math.min(6, was * by));
        // Приближаемся к тому месту, на которое показывает мышь
        double shift = (getHeight() / 2.0 - y) / getHeight() * 38 * (1 / was - 1 / now);
        look.height = now == 1 ? 16 : Math.max(0, Math.min(32, look.height + shift));
        look.zoom = now;
        hover = null;
        repaint();
    }

    void reset() {
        look.yaw = -28;
        look.pitch = 12;
        look.zoom = 1;
        look.height = 16;
        repaint();
    }

    void flat(boolean on) {
        flat = on;
        hover = null;
        repaint();
    }

    void walk(boolean on) {
        if (walk != null) walk.stop();
        walk = null;
        look.walk = 0;
        if (on) {
            long start = System.currentTimeMillis();
            walk = new Timer(40, e -> {
                look.walk = .65 * Math.sin((System.currentTimeMillis() - start) / 190.0);
                if (!flat) repaint();
            });
            walk.start();
        }
        repaint();
    }

    @Override public void removeNotify() {
        if (walk != null) walk.stop();
        super.removeNotify();
    }

    /** Скин изменился. */
    void changed() {
        version++;
        repaint();
    }

    private Spot at(double x, double y) {
        if (flat) {
            for (Net n : nets()) {
                double a = (x - n.x) / n.k, b = (y - n.y) / n.k;
                for (Side s : Side.values()) {
                    double u = a - (n.box.x(s) - n.box.u()), w = b - (n.box.y(s) - n.box.v());
                    if (u >= 0 && w >= 0 && u < n.box.width(s) && w < n.box.height(s) && !look.hidden.contains(n.box.part())) return new Spot(n.box, s, (int) u, (int) w);
                }
            }
            return null;
        }
        return Figure.pick(hand.pixels(), hand.slim(), look, getWidth(), getHeight(), x, y, hand.drawing() && hand.over());
    }

    // ---------- Развёртка ----------

    /** Развёртка одной части на экране: k размер точки. */
    private record Net(Skin.Box box, double x, double y, double k) {}

    private List<Net> nets() {
        boolean wide = getWidth() > getHeight() * 1.15;
        // Голова, тело, руки и ноги: столбиком или в два ряда. Над каждой место для подписи
        int[][] at = wide ? new int[][]{{0, 0}, {36, 0}, {0, 20}, {17, 20}, {36, 20}, {53, 20}} : new int[][]{{0, 0}, {4, 19}, {0, 38}, {17, 38}, {0, 57}, {17, 57}};
        double w = wide ? 69 : 33, h = wide ? 36 : 73, k = Math.min((getWidth() - 24) / w, (getHeight() - 60) / h);
        k = Math.max(2, Math.floor(k * 2) / 2);
        double x0 = (getWidth() - w * k) / 2, y0 = (getHeight() - h * k) / 2 + 12;
        List<Net> r = new ArrayList<>();
        Part[] order = {Part.HEAD, Part.BODY, Part.ARM_R, Part.ARM_L, Part.LEG_R, Part.LEG_L};
        for (int i = 0; i < order.length; i++) r.add(new Net(Skin.box(order[i], hand.over(), hand.slim()), x0 + at[i][0] * k, y0 + at[i][1] * k, k));
        return r;
    }

    static String title(Part p) {
        return switch (p) {
            case HEAD -> t("Голова");
            case BODY -> t("Тело");
            case ARM_R -> t("Правая рука");
            case ARM_L -> t("Левая рука");
            case LEG_R -> t("Правая нога");
            case LEG_L -> t("Левая нога");
        };
    }

    private static String title(Side s) {
        return switch (s) {
            case FRONT -> t("спереди");
            case BACK -> t("сзади");
            case RIGHT -> t("справа");
            case LEFT -> t("слева");
            case TOP -> t("сверху");
            case BOTTOM -> t("снизу");
        };
    }

    // ---------- Картинка ----------

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        Theme.smooth(g2);
        int w = getWidth(), h = getHeight();
        g2.setColor(Theme.surface);
        g2.fillRoundRect(0, 0, w, h, 16, 16);
        if (flat) net(g2);
        else figure(g2, w, h);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setFont(Theme.body(12f));
        g2.setColor(Theme.muted);
        if (hover != null && hand.drawing()) g2.drawString(title(hover.box().part()) + ", " + title(hover.side()), 14, 22);
        g2.dispose();
    }

    private void figure(Graphics2D g, int w, int h) {
        double[] s = Figure.ground(look, w, h);
        if (look.pitch > 2 && s[3] > 1) {
            g.setPaint(new RadialGradientPaint(new Rectangle2D.Double(s[0] - s[2], s[1] - s[3], 2 * s[2], 2 * s[3]), new float[]{0, .55f, 1},
                    new Color[]{new Color(0, 0, 0, Theme.dark ? 110 : 60), new Color(0, 0, 0, Theme.dark ? 60 : 32), new Color(0, 0, 0, 0)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
            g.fill(new Ellipse2D.Double(s[0] - s[2], s[1] - s[3], 2 * s[2], 2 * s[3]));
        }
        double k = g.getTransform().getScaleX();
        int pw = (int) Math.round(w * k), ph = (int) Math.round(h * k);
        String key = version + " " + pw + "x" + ph + " " + look.yaw + " " + look.pitch + " " + look.zoom + " " + look.height + " " + look.walk + " " + look.hidden + look.base + look.over;
        if (!key.equals(shownFor)) {
            shown = Figure.render(hand.pixels(), hand.slim(), look, pw, ph);
            shownFor = key;
        }
        g.drawImage(shown, 0, 0, w, h, null);
        if (hover == null || !hand.drawing()) return;
        mark(g, Figure.outline(hover, hand.slim(), look, w, h));
        if (hand.mirror()) {
            Spot m = Skin.spot(Skin.mirror(hover.index(), hand.slim()), hand.slim());
            if (!m.equals(hover)) mark(g, Figure.outline(m, hand.slim(), look, w, h));
        }
    }

    private static void mark(Graphics2D g, double[][] q) {
        if (q == null) return;
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 4; i++) {
            if (i == 0) p.moveTo(q[i][0], q[i][1]);
            else p.lineTo(q[i][0], q[i][1]);
        }
        p.closePath();
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0, 0, 0, 120));
        g.draw(p);
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(Color.WHITE);
        g.draw(p);
    }

    private void net(Graphics2D g) {
        int[] p = hand.pixels();
        Object smooth = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        for (Net n : nets()) {
            boolean off = look.hidden.contains(n.box.part());
            g.setFont(Theme.body(11.5f));
            g.setColor(Theme.muted);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.drawString(title(n.box.part()), (float) (n.x + n.box.d() * n.k), (float) n.y - 5);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            for (Side s : Side.values()) {
                double x0 = n.x + (n.box.x(s) - n.box.u()) * n.k, y0 = n.y + (n.box.y(s) - n.box.v()) * n.k;
                for (int y = 0; y < n.box.height(s); y++) for (int x = 0; x < n.box.width(s); x++) {
                    int c = p[n.box.at(s, x, y)];
                    int ax = (int) Math.round(x0 + x * n.k), ay = (int) Math.round(y0 + y * n.k), bx = (int) Math.round(x0 + (x + 1) * n.k), by = (int) Math.round(y0 + (y + 1) * n.k);
                    if (c >>> 24 < 26 || off) {
                        // Прозрачное место: клетка из четырёх квадратиков
                        g.setColor(Theme.mix(Theme.surface, Theme.text, .05));
                        g.fillRect(ax, ay, bx - ax, by - ay);
                        g.setColor(Theme.mix(Theme.surface, Theme.text, .12));
                        int mx = (ax + bx) / 2, my = (ay + by) / 2;
                        g.fillRect(ax, ay, mx - ax, my - ay);
                        g.fillRect(mx, my, bx - mx, by - my);
                    } else {
                        g.setColor(new Color(c));
                        g.fillRect(ax, ay, bx - ax, by - ay);
                    }
                }
            }
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, smooth);
            g.setStroke(new BasicStroke(1.4f));
            g.setColor(Theme.mix(Theme.surface, Theme.text, .5));
            for (Side s : Side.values())
                g.draw(new Rectangle2D.Double(n.x + (n.box.x(s) - n.box.u()) * n.k, n.y + (n.box.y(s) - n.box.v()) * n.k, n.box.width(s) * n.k, n.box.height(s) * n.k));
        }
        if (hover == null || !hand.drawing()) return;
        cell(g, hover);
        if (hand.mirror()) cell(g, Skin.spot(Skin.mirror(hover.index(), hand.slim()), hand.slim()));
    }

    private void cell(Graphics2D g, Spot s) {
        for (Net n : nets()) if (n.box.equals(s.box())) {
            double x = n.x + (n.box.x(s.side()) - n.box.u() + s.x()) * n.k, y = n.y + (n.box.y(s.side()) - n.box.v() + s.y()) * n.k;
            mark(g, new double[][]{{x, y}, {x + n.k, y}, {x + n.k, y + n.k}, {x, y + n.k}});
        }
    }
}
