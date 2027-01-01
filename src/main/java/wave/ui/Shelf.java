package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** Полка: сборки, профиль и настройки. */
final class Shelf extends JPanel {
    private final MainWindow win;
    private final Ui.Column list = new Ui.Column("insets 2 10 10 0, gap 2, wrap");
    private final JPanel foot = Ui.panel("insets 8 10 10 10, gap 4", "[grow,fill][]0[]", "[]");

    Shelf(MainWindow win) {
        super(new MigLayout("insets 0, gap 0, wrap", "[264!,fill]", "[][grow,fill][]"));
        this.win = win;
        setOpaque(true);
        setBackground(Theme.bg);
        JLabel logo = new JLabel(BlockArt.WATER.icon(30));
        JPanel head = new JPanel(new MigLayout("insets 14 16 12 12", "[]10[grow][]", "[]")) {
            @Override protected void paintChildren(Graphics g) {
                super.paintChildren(g);
                Holiday.hat(g, logo.getX(), logo.getY(), 30);
            }
        };
        head.setOpaque(false);
        head.add(logo);
        head.add(Ui.label(App.NAME, Theme.display(18.5f), Theme.text));
        head.add(Ui.iconButton("plus", t("Новая сборка"), () -> win.openNew(false)));
        add(head);
        add(Ui.scroll(list));
        add(foot);
    }

    @Override public void addNotify() {
        super.addNotify();
        Holiday.watch(this);
    }

    @Override public void removeNotify() {
        Holiday.leave(this);
        super.removeNotify();
    }

    @Override protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (!Holiday.on()) return;
        Graphics2D g2 = (Graphics2D) g.create();
        int ground = foot.getY() - 6, rows = getComponent(0).getHeight() + list.getPreferredSize().height;
        Holiday.snow(g2, getWidth(), ground - 6, rows, Theme.bg);
        Holiday.yard(g2, getWidth(), ground - rows < 12 ? foot.getY() : ground, ground - rows);
        g2.dispose();
    }

    void rebuild() {
        list.removeAll();
        List<Instance> all = win.instances();
        Instance now = win.selected();
        for (Instance i : all) list.add(new Row(i, i == now));
        if (all.isEmpty()) list.add(Ui.text(t("Сборок пока нет. Каждая живёт в своей папке: свои моды, миры и настройки."), Theme.muted), "gapx 6, gapy 6, wmin 0");
        foot.removeAll();
        foot.add(new Profile(Account.active()), "wmin 0");
        foot.add(Ui.iconButton("shirt", t("Скины"), win::openSkins));
        foot.add(Ui.iconButton("sliders", t("Настройки лаунчера"), win::openSettings));
        revalidate();
        repaint();
    }

    private abstract static class Tile extends JButton {
        private final boolean on;

        Tile(boolean on, String cols) {
            this.on = on;
            setLayout(new MigLayout("insets 7 8 7 8, gap 0", cols, "[]0[]"));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setBorder(null);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override public Dimension getPreferredSize() {
            return getLayout().preferredLayoutSize(this);
        }

        @Override public Dimension getMinimumSize() {
            return new Dimension(0, getPreferredSize().height);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            boolean hot = getModel().isRollover();
            if (on || hot) {
                g2.setColor(on ? Theme.raised : Theme.surface);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            }
            if (Ui.ring(this)) {
                g2.setColor(Theme.accent);
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 15, 15);
            }
            g2.dispose();
        }
    }

    private final class Row extends Tile {
        Row(Instance i, boolean on) {
            super(on, "[36!]10[grow,fill]");
            BlockArt art = BlockArt.of(i.icon);
            Session s = win.session(i);
            add(new JLabel(art.festive(36)), "spany 2, aligny center");
            add(Ui.label(i.name, Theme.bold(13.5f), Theme.text), "wmin 0, wrap");
            String sub = s.running() ? t("Идёт игра") : i.mc + (i.loader() == Loader.VANILLA ? "" : " " + i.loader().title);
            add(Ui.label(sub, Theme.body(12f), s.running() ? Theme.accent : Theme.muted), "wmin 0");
            getAccessibleContext().setAccessibleName(i.name + ", " + sub);
            addActionListener(e -> win.select(i));
        }
    }

    private final class Profile extends Tile {
        Profile(Account a) {
            super(false, "[32!]10[grow,fill]");
            add(Images.face(a, 32), "spany 2, aligny center");
            add(Ui.label(a == null ? t("Нет профиля") : a.name, Theme.bold(13.5f), Theme.text), "wmin 0, wrap");
            add(Ui.muted(a == null ? t("Добавить") : a.kind()), "wmin 0");
            getAccessibleContext().setAccessibleName(t("Профиль: {0}", a == null ? t("не выбран") : a.name));
            addActionListener(e -> win.openAccounts());
        }
    }
}
