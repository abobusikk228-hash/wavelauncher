package wave.ui;

import static wave.core.Lang.*;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/** Все скины: собрать, нарисовать, открыть из файла и надеть. */
final class SkinsPage extends JPanel {
    private static final int CARD = 168;
    private final MainWindow win;
    private final Ui.Column list = new Ui.Column("insets 22 28 28 24, wrap, gap 0");

    SkinsPage(MainWindow win) {
        super(new BorderLayout());
        this.win = win;
        setOpaque(false);
        add(Ui.scroll(list));
        fill();
    }

    private void fill() {
        list.removeAll();
        list.add(Ui.label(t("Скины"), Theme.display(26f), Theme.text), "gapbottom 6");
        Account who = Account.active();
        String about = who == null ? t("Собери человечка из готовых вещей или нарисуй сам. Надеть его можно будет, когда появится профиль.")
                : who.microsoft() ? t("Скин уходит в твою учётную запись Minecraft, и его видят все игроки.")
                : who.ely() ? t("Скины Ely.by хранятся на их сайте: лаунчер сохранит картинку и откроет страницу загрузки.")
                : t("Скин офлайн-профиля «{0}» видишь ты: и в одиночной игре, и на серверах. Чтобы его видели другие, положи его туда, где его ищут их лаунчеры.", who.name);
        list.add(Ui.text(about, Theme.muted), "wmin 0, wmax 640, gapbottom 16");
        JPanel bar = Ui.panel("insets 0, gap 8", "", "[]");
        bar.add(Ui.main(t("Собрать скин"), "shirt", () -> edit(new Costume(name(), Wardrobe.random(new Random())), true, false)));
        bar.add(Ui.button(t("Нарисовать"), "pencil", () -> edit(new Costume(name(), Wardrobe.basic()), true, true)));
        bar.add(Ui.button(t("Открыть картинку"), "folder", () -> {
            File f = Ui.chooseFile(this, t("Скин"), t("Картинка PNG"), "png");
            if (f != null) open(f.toPath());
        }));
        bar.add(Ui.button(t("Кто видит мой скин"), "search", () -> new WhoSeesDialog(win).setVisible(true)));
        list.add(bar, "gapbottom 20");
        JPanel cards = new JPanel(new Wrap());
        cards.setOpaque(false);
        list.add(cards, "wmin 0");
        Ui.bg(Costume::all, all -> {
            for (Costume c : all) cards.add(card(c, who));
            if (all.isEmpty()) {
                list.add(Ui.muted(t("Или возьми готового и переделай под себя:")), "wmin 0, gapbottom 10");
                JPanel ready = new JPanel(new Wrap());
                ready.setOpaque(false);
                Random r = new Random();
                for (int i = 0; i < 6; i++) ready.add(starter(Wardrobe.random(r)));
                list.add(ready, "wmin 0");
            }
            list.revalidate();
            list.repaint();
        }, t -> win.toast(Ui.reason(t), true));
        list.revalidate();
        list.repaint();
    }

    private static String name() {
        Set<String> used = new HashSet<>();
        for (Costume c : Costume.all()) used.add(c.name);
        for (int i = 1; ; i++) {
            String n = t("Скин {0}", i);
            if (!used.contains(n)) return n;
        }
    }

    private void edit(Costume c, boolean fresh, boolean draw) {
        win.openSkin(c, fresh, draw);
    }

    void open(Path file) {
        Ui.bg(() -> Costume.of(file.getFileName().toString().replaceFirst("(?i)\\.png$", ""), Files.readAllBytes(file)), c -> edit(c, true, false), t -> win.toast(Ui.reason(t), true));
    }

    private JComponent card(Costume c, Account who) {
        boolean on = who != null && !who.ely() && c.id.equals(who.skin);
        Ui.Card p = new Ui.Card("insets 6 10 10 10, wrap, gap 0", "[grow,fill]", "[]") {
            @Override protected void paintChildren(Graphics g) {
                super.paintChildren(g);
                if (!on) return;
                Graphics2D g2 = (Graphics2D) g.create();
                Theme.smooth(g2);
                g2.setColor(Theme.accent);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 15, 15);
                g2.dispose();
            }
        };
        p.add(figure(c, t("Изменить"), t("Изменить скин «{0}»", c.name), () -> edit(c, false, false)), "w " + (CARD - 20) + "!, h 176!");
        JLabel n = Ui.label(c.name, Theme.bold(13.5f), Theme.text);
        n.setHorizontalAlignment(SwingConstants.CENTER);
        p.add(n, "wmin 0, gaptop 6, gapbottom 8");
        JPanel foot = Ui.panel("insets 0", "[grow,fill]4[]", "[]");
        // Снять можно только свой, офлайновый: на лицензии скин есть всегда
        foot.add(on && !who.microsoft() ? Ui.button(t("Снять"), null, () -> takeOff(who)) : Ui.button(t("Надеть"), null, () -> wear(win, c)), "wmin 0");
        Ui.Btn[] more = new Ui.Btn[1];
        more[0] = Ui.iconButton("more", t("Ещё"), () -> menu(c, on).show(more[0], 0, more[0].getHeight() + 2));
        foot.add(more[0]);
        p.add(foot);
        return p;
    }

    private JComponent starter(Map<Wardrobe.Slot, Wardrobe.Pick> picks) {
        Costume c = new Costume("", picks);
        Ui.Card p = new Ui.Card("insets 6 10 6 10", "[grow,fill]", "[]");
        p.add(figure(c, t("Взять этого"), t("Взять этого"), () -> edit(new Costume(name(), picks), true, false)), "w " + (CARD - 20) + "!, h 176!");
        return p;
    }

    /** Кнопка с человечком: картинка рисуется в фоне. */
    private JButton figure(Costume c, String tip, String name, Runnable action) {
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
        Ui.bg(() -> Figure.render(c.pixels(), c.slim, new Figure.Look(), (int) ((CARD - 20) * k), (int) (176 * k)), i -> {
            image[0] = i;
            b.repaint();
        }, Throwable::printStackTrace);
        return b;
    }

    private JPopupMenu menu(Costume c, boolean on) {
        JPopupMenu m = new JPopupMenu();
        item(m, t("Изменить"), "pencil", () -> edit(c, false, false));
        item(m, t("Сделать копию"), "copy", () -> attempt(() -> c.copy(t("{0} (копия)", c.name))));
        item(m, t("Сохранить картинкой"), "download", () -> export(this, c));
        m.addSeparator();
        item(m, t("Удалить"), "trash", () -> {
            if (!Ui.confirm(this, t("Удалить скин?"), on ? t("«{0}» сейчас надет: в игре снова будет обычный скин. Вернуть его не получится.", c.name) : t("Вернуть «{0}» не получится.", c.name), t("Удалить"))) return;
            attempt(() -> {
                c.delete();
                Account a = Account.active();
                if (on && a != null) Account.wear(a, null);
            });
        });
        return m;
    }

    private static void item(JPopupMenu m, String text, String icon, Runnable a) {
        JMenuItem i = new JMenuItem(text, Theme.icon(icon, 16, Theme.text));
        i.addActionListener(e -> a.run());
        m.add(i);
    }

    private interface Try {
        void run() throws IOException;
    }

    private void attempt(Try r) {
        try {
            r.run();
        } catch (IOException e) {
            win.toast(Ui.reason(e), true);
        }
        win.shelfChanged();
        fill();
    }

    private void takeOff(Account who) {
        attempt(() -> Account.wear(who, null));
        win.toast(t("Скин снят. В следующей игре будет обычный"), false);
    }

    /** Сохраняет картинку туда, куда покажет человек; null, если передумал. */
    static Path export(Component parent, Costume c) {
        JFileChooser f = Ui.files();
        f.setDialogTitle(t("Сохранить картинкой"));
        f.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(t("Картинка PNG"), "png"));
        f.setSelectedFile(new File(FileUtil.safeName(c.name) + ".png"));
        if (f.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return null;
        Path p = f.getSelectedFile().toPath();
        if (!p.toString().toLowerCase(Locale.ROOT).endsWith(".png")) p = p.resolveSibling(p.getFileName() + ".png");
        if (Files.exists(p) && !Ui.confirm(parent, t("Такой файл уже есть"), t("Заменить {0}?", p.getFileName()), t("Заменить"))) return null;
        try {
            Files.write(p, Skin.png(c.pixels()));
            MainWindow.get().toast(t("Картинка сохранена: {0}", p), false);
            return p;
        } catch (IOException e) {
            MainWindow.get().toast(Ui.reason(e), true);
            return null;
        }
    }

    /** Надевает сохранённый скин на текущий профиль. */
    static void wear(MainWindow win, Costume c) {
        Account a = Account.active();
        if (a == null) {
            win.openAccounts();
            a = Account.active();
            if (a == null) return;
        }
        Account who = a;
        if (who.ely()) {
            if (!Ui.ask(win.frame, t("Скин для Ely.by"), t("Сначала сохрани картинку на компьютер. Потом откроется ely.by: загрузи там этот файл и поставь его себе. В игре скин появится после перезапуска."), t("Сохранить и открыть сайт"), true)) return;
            if (export(win.frame, c) != null) Ui.browse(ElyBy.UPLOAD);
            return;
        }
        if (who.microsoft()) {
            win.task(t("Отправляю скин"), job -> {
                Microsoft.wear(who, Skin.png(c.pixels()), c.slim, job);
                Account.wear(who, c.id);
                return null;
            }, x -> worn(win, t("«{0}» надет на {1}", c.name, who.name)));
            return;
        }
        try {
            Account.wear(who, c.id);
        } catch (IOException e) {
            win.toast(t("Не сохранилось. {0}", Ui.reason(e)), true);
            return;
        }
        worn(win, t("«{0}» надет на {1}. Если игра открыта, перезапусти её", c.name, who.name));
    }

    private static void worn(MainWindow win, String text) {
        win.shelfChanged();
        win.skinsChanged();
        win.toast(text, false);
    }

    void refresh() {
        fill();
    }

    /** Карточки одной ширины, сколько поместится в строку. */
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
