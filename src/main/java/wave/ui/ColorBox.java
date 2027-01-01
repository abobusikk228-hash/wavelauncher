package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.util.function.IntConsumer;

/** Выбор любого цвета: поле яркости и насыщенности, полоса оттенков и код. */
final class ColorBox extends JPanel {
    private final IntConsumer changed;
    private final JTextField hex = Ui.field("", "#3FB0B5");
    private float h, s, b;
    private boolean typing;

    ColorBox(int height, IntConsumer changed) {
        super(new MigLayout("insets 0, gap 8, wrap 2", "[grow,fill][18!,fill]", "[" + height + "!,fill][30!]"));
        this.changed = changed;
        setOpaque(false);
        Area field = new Area(t("Яркость и насыщенность")) {
            @Override void pick(float x, float y) {
                s = x;
                b = 1 - y;
            }

            @Override void draw(Graphics2D g, int w, int h1) {
                BufferedImage i = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) i.setRGB(x, y, Color.HSBtoRGB(h, x / 63f, 1 - y / 63f));
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(i, 0, 0, w, h1, null);
                int x = Math.round(s * (w - 1)), y = Math.round((1 - b) * (h1 - 1));
                g.setStroke(new BasicStroke(3.5f));
                g.setColor(new Color(0, 0, 0, 130));
                g.drawOval(x - 6, y - 6, 12, 12);
                g.setStroke(new BasicStroke(1.8f));
                g.setColor(Color.WHITE);
                g.drawOval(x - 6, y - 6, 12, 12);
            }
        };
        Area hue = new Area(t("Оттенок")) {
            @Override void pick(float x, float y) {
                h = Math.min(.9999f, y);
            }

            @Override void draw(Graphics2D g, int w, int h1) {
                for (int y = 0; y < h1; y++) {
                    g.setColor(new Color(Color.HSBtoRGB((float) y / h1, .85f, .95f)));
                    g.fillRect(0, y, w, 1);
                }
                int y = Math.round(h * (h1 - 1));
                g.setColor(new Color(0, 0, 0, 150));
                g.fillRect(0, y - 3, w, 7);
                g.setColor(Color.WHITE);
                g.fillRect(0, y - 1, w, 3);
            }
        };
        add(field);
        add(hue);
        hex.setFont(Theme.mono(12.5f));
        hex.getAccessibleContext().setAccessibleName(t("Код цвета"));
        Ui.typed(hex, 1, () -> {
            String c = hex.getText().strip().replaceFirst("^#", "");
            if (!hex.isFocusOwner() || !c.matches("[0-9a-fA-F]{6}")) return;
            typing = true;
            set(Integer.parseInt(c, 16));
            typing = false;
            changed.accept(color());
        });
        add(hex, "spanx, growx");
    }

    int color() {
        return Color.HSBtoRGB(h, s, b) & 0xFFFFFF;
    }

    void set(int rgb) {
        if (rgb != color()) {
            float[] v = Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
            // У серого оттенка нет: оставляем прежний, чтобы полоса не прыгала
            if (v[1] > 0 && v[2] > 0) h = v[0];
            s = v[1];
            b = v[2];
        }
        if (!typing) hex.setText(String.format("#%06X", rgb));
        repaint();
    }

    private abstract class Area extends Ui.Drawn {
        Area(String name) {
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
            getAccessibleContext().setAccessibleName(name);
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    pick(Math.max(0, Math.min(1, e.getX() / (float) Math.max(1, getWidth() - 1))), Math.max(0, Math.min(1, e.getY() / (float) Math.max(1, getHeight() - 1))));
                    hex.setText(String.format("#%06X", color()));
                    ColorBox.this.repaint();
                    changed.accept(color());
                }

                @Override public void mouseDragged(MouseEvent e) {
                    mousePressed(e);
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        abstract void pick(float x, float y);

        abstract void draw(Graphics2D g, int w, int h);

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            g2.clip(new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 10, 10));
            draw(g2, getWidth(), getHeight());
            g2.dispose();
        }
    }

    /** Квадратик цвета; выбранный обведён. */
    static final class Swatch extends JButton {
        private final int color;
        private final boolean on;

        Swatch(int color, boolean on, Runnable action) {
            this.color = color;
            this.on = on;
            setPreferredSize(new Dimension(26, 26));
            setBorder(null);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String name = String.format("#%06X", color);
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(name);
            addActionListener(e -> action.run());
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            boolean ring = on || Ui.ring(this), hot = getModel().isRollover();
            if (ring || hot) {
                g2.setColor(ring ? Theme.text : Theme.muted);
                g2.setStroke(new BasicStroke(ring ? 2f : 1.4f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 10, 10);
            }
            g2.setColor(new Color(color));
            g2.fillRoundRect(4, 4, getWidth() - 8, getHeight() - 8, 6, 6);
            g2.setColor(new Color(128, 128, 128, 70));
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(4, 4, getWidth() - 9, getHeight() - 9, 6, 6);
            g2.dispose();
        }
    }

    /** Кнопка «любой цвет» с окошком выбора. */
    static JComponent any(int now, boolean own, IntConsumer changed, Runnable closed) {
        JButton b = new JButton() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                Theme.smooth(g2);
                if (own || Ui.ring(this) || getModel().isRollover()) {
                    g2.setColor(own || Ui.ring(this) ? Theme.text : Theme.muted);
                    g2.setStroke(new BasicStroke(own ? 2f : 1.4f));
                    g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 10, 10);
                }
                int n = 12;
                g2.clip(new java.awt.geom.RoundRectangle2D.Float(4, 4, getWidth() - 8, getHeight() - 8, 6, 6));
                for (int i = 0; i < n; i++) {
                    g2.setColor(new Color(Color.HSBtoRGB((float) i / n, .7f, .95f)));
                    g2.fillArc(-10, -10, getWidth() + 20, getHeight() + 20, i * 360 / n, 360 / n + 1);
                }
                if (own) {
                    g2.setColor(new Color(now));
                    g2.fillRoundRect(8, 8, getWidth() - 16, getHeight() - 16, 5, 5);
                }
                g2.dispose();
            }
        };
        b.setPreferredSize(new Dimension(26, 26));
        b.setBorder(null);
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setToolTipText(t("Любой цвет"));
        b.getAccessibleContext().setAccessibleName(t("Любой цвет"));
        b.addActionListener(e -> {
            JPopupMenu m = new JPopupMenu();
            boolean[] used = {false};
            ColorBox box = new ColorBox(130, c -> {
                used[0] = true;
                changed.accept(c);
            });
            m.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
                @Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent x) {
                    if (used[0]) SwingUtilities.invokeLater(closed);
                }

                @Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent x) {}

                @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent x) {}
            });
            box.set(now);
            JPanel p = Ui.panel("insets 10", "[210!,fill]", "");
            p.add(box);
            m.add(p);
            // Окошко не должно вылезать за край лаунчера
            JRootPane root = b.getRootPane();
            Point at = SwingUtilities.convertPoint(b, 0, b.getHeight() + 2, root);
            Dimension d = m.getPreferredSize();
            int x = Math.min(at.x, root.getWidth() - d.width - 8), y = at.y + d.height > root.getHeight() - 8 ? at.y - b.getHeight() - 4 - d.height : at.y;
            m.show(root, x, Math.max(8, y));
        });
        return b;
    }
}
