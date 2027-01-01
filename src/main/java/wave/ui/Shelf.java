package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** Полка: сборки сверху, разделы и профиль снизу. Между ними виден лес. */
final class Shelf extends JPanel {
    private final MainWindow win;
    private final Ui.Column list = new Ui.Column("insets 2 8 10 0, gap 3, wrap");
    private final Ui.Glass top = new Ui.Glass("insets 0, gap 0, wrap", "[grow,fill]", "[][grow,fill]");
    private final Ui.Glass foot = new Ui.Glass("insets 8, gap 4 6, wrap 3", "[grow,fill]", "[][]");

    Shelf(MainWindow win) {
        super(new MigLayout("insets " + (Holiday.on() ? 30 : 16) + " 16 16 0, gap 0, wrap", "[262!,fill]", "[shrink 100]push[shrink 0]"));
        this.win = win;
        setOpaque(false);
        JLabel logo = new JLabel(BlockArt.WATER.icon(32));
        JPanel head = new JPanel(new MigLayout("insets 14 14 10 10", "[]10[grow][]", "[]")) {
            @Override protected void paintChildren(Graphics g) {
                super.paintChildren(g);
                Holiday.hat(g, logo.getX(), logo.getY(), 32);
            }
        };
        head.setOpaque(false);
        head.add(logo);
        head.add(Ui.label(App.NAME, Theme.display(18.5f), Theme.text));
        head.add(Ui.button("", "plus", () -> win.openNew(false)).tip(t("Новая сборка")));
        top.snowy = foot.snowy = true;
        top.add(head);
        top.add(Ui.scroll(list), "hmin 0");
        add(top, "hmin 120, gapbottom 14");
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
        Holiday.yard(g2, foot.getX() + 8, foot.getWidth() - 16, foot.getY(), foot.getY() - top.getY() - top.getHeight());
        g2.dispose();
    }

    void rebuild() {
        list.removeAll();
        List<Instance> all = win.instances();
        Instance now = win.selected();
        for (Instance i : all) list.add(new Row(i, i == now));
        if (all.isEmpty()) list.add(Ui.text(t("Сборок пока нет. Каждая живёт в своей папке: свои моды, миры и настройки."), Theme.muted), "gapx 6, gapy 6, wmin 0");
        foot.removeAll();
        MainWindow.Section open = win.section();
        foot.add(new Nav(t("Серверы"), "server", open == MainWindow.Section.SERVERS, win::openServers), "wmin 0");
        foot.add(new Nav(t("Скины"), "shirt", open == MainWindow.Section.SKINS, win::openSkins), "wmin 0");
        foot.add(new Nav(t("Настройки"), "sliders", open == MainWindow.Section.SETTINGS, win::openSettings), "wmin 0");
        foot.add(new Profile(Account.active()), "spanx 3, wmin 0");
        revalidate();
        repaint();
    }

    private abstract static class Tile extends JButton {
        private final boolean on;

        Tile(boolean on, String cols) {
            this(on, cols, "insets 7 8 7 8, gap 0");
        }

        Tile(boolean on, String cols, String layout) {
            this.on = on;
            setLayout(new MigLayout(layout, cols, "[]0[]"));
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
                g2.setColor(Ui.lift(on ? .14 : .07));
                g2.fill(Ui.round(this, 14));
                if (on) Ui.edge(g2, this, 14, 1);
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

    /** Раздел лаунчера: значок и подпись под ним. */
    private static final class Nav extends Tile {
        Nav(String title, String icon, boolean on, Runnable open) {
            super(on, "[grow,center]", "insets 9 4 8 4, gap 0, wrap");
            add(new JLabel(Theme.icon(icon, 20, on ? Theme.accent : Theme.text)), "gapbottom 4");
            add(Ui.label(title, Theme.bold(11.5f), on ? Theme.text : Theme.muted), "wmin 0");
            getAccessibleContext().setAccessibleName(title);
            addActionListener(e -> open.run());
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
