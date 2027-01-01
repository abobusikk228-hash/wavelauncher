package wave.ui;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.concurrent.Callable;

/** Карточки со скинами: одной ширины, сколько поместится в строку. */
final class SkinCards extends JPanel {
    static final int CARD = 168, FIGURE_W = CARD - 20, FIGURE_H = 176;

    SkinCards() {
        super(new Wrap());
        setOpaque(false);
    }

    static String figureSize() {
        return "w " + FIGURE_W + "!, h " + FIGURE_H + "!";
    }

    /** Кнопка с человечком: картинка читается и рисуется в фоне, а пока её нет, на её месте футболка. */
    static JButton figure(MainWindow win, Callable<Skin.Picture> skin, String tip, String name, Runnable action) {
        BufferedImage[] image = new BufferedImage[1];
        JButton b = new JButton() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                Theme.smooth(g2);
                if (getModel().isRollover() || Ui.ring(this)) {
                    g2.setColor(Theme.mix(Theme.surface, Theme.text, .08));
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                }
                if (image[0] != null) g2.drawImage(image[0], 0, 0, getWidth(), getHeight(), null);
                else {
                    Icon i = Theme.icon("shirt", 44, Theme.mix(Theme.surface, Theme.text, .16));
                    i.paintIcon(this, g2, (getWidth() - i.getIconWidth()) / 2, (getHeight() - i.getIconHeight()) / 2);
                }
                g2.dispose();
            }
        };
        b.setBorder(null);
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setToolTipText(tip);
        b.getAccessibleContext().setAccessibleName(name);
        b.addActionListener(e -> action.run());
        double k = win.frame.getGraphicsConfiguration() == null ? 1 : win.frame.getGraphicsConfiguration().getDefaultTransform().getScaleX();
        Images.queue(() -> {
            Skin.Picture p = skin.call();
            return Figure.render(p.pixels(), p.slim(), new Figure.Look(), (int) (FIGURE_W * k), (int) (FIGURE_H * k));
        }, i -> {
            image[0] = i;
            b.repaint();
        });
        return b;
    }

    private static final class Wrap implements LayoutManager {
        private static final int GAP = 12;

        private int columns(Container c) {
            int w = c.getWidth() > 0 ? c.getWidth() : c.getParent() != null && c.getParent().getWidth() > 0 ? c.getParent().getWidth() - 52 : 600;
            return Math.max(1, (w + GAP) / (CARD + GAP));
        }

        private int height(Container c) {
            int h = 0;
            for (Component x : c.getComponents()) h = Math.max(h, x.getPreferredSize().height);
            return h;
        }

        @Override public Dimension preferredLayoutSize(Container c) {
            int n = c.getComponentCount(), k = columns(c), rows = (n + k - 1) / k;
            return new Dimension(CARD, rows == 0 ? 0 : rows * (height(c) + GAP) - GAP);
        }

        @Override public Dimension minimumLayoutSize(Container c) {
            return new Dimension(CARD, preferredLayoutSize(c).height);
        }

        @Override public void layoutContainer(Container c) {
            int k = columns(c), h = height(c);
            for (int i = 0; i < c.getComponentCount(); i++) c.getComponent(i).setBounds(i % k * (CARD + GAP), i / k * (h + GAP), CARD, h);
            // Высота зависит от ширины: если строк стало больше, просим место заново
            if (c.getHeight() != preferredLayoutSize(c).height) SwingUtilities.invokeLater(c::revalidate);
        }

        @Override public void addLayoutComponent(String n, Component c) {}

        @Override public void removeLayoutComponent(Component c) {}
    }
}
