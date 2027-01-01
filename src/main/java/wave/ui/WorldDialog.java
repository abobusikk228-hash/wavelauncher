package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.util.List;

/** Настройки мира перед игрой: копии, сложность, читы. */
final class WorldDialog extends JDialog {
    private static final int WIDTH = 690;
    private final MainWindow win;
    private final Instance in;
    private final Worlds.World world;
    private final Worlds.Care care;
    private final Runnable changed;
    private Integer difficulty;
    private Boolean cheats;

    /** play: войти в мир; changed: перечитать список миров. direct: версия сама умеет открыть мир. */
    WorldDialog(MainWindow win, Instance in, Worlds.World w, boolean direct, Runnable play, Runnable changed) {
        super(win.frame, w.title(), true);
        this.win = win;
        this.in = in;
        this.world = w;
        this.changed = changed;
        care = copy(in.care(w.folder()));

        JPanel head = Ui.panel("insets 0, gap 0", "[56!]14[grow,fill]", "[]2[]");
        Images.Thumb icon = new Images.Thumb(56, 56, 10, Theme.icon("image", 22, Theme.muted));
        if (w.icon() != null) Images.load(w.dir() + "#" + w.lastPlayed(), 112, 112, w::icon, icon::set);
        head.add(icon, "spany 2");
        head.add(Ui.label(w.title(), Theme.bold(17f), Theme.text), "wmin 0, wrap, aligny bottom");
        head.add(Ui.muted(WorldsTab.about(w)), "wmin 0, aligny top");

        JPanel keep = Fields.section(t("Резервные копии"));
        copies(keep, care);
        JPanel back = Ui.panel("insets 0", "[]12[grow]", "");
        JLabel have = Ui.muted("");
        Ui.Btn restore = Ui.button(t("Вернуть из копии"), "refresh", null);
        restore.setEnabled(false);
        back.add(restore);
        back.add(have, "wmin 0");
        Fields.row(keep, t("Копии мира"), null, back, "");
        Ui.bg(() -> Worlds.copies(in, w.folder()), l -> {
            have.setText(l.isEmpty() ? t("пока ни одной") : t("{0}, новая: {1}", Lang.plural(l.size(), "копия|копии|копий"), Ui.when(l.get(0).time())));
            restore.setEnabled(!l.isEmpty());
            restore.addActionListener(e -> choose(restore, l));
        }, t -> have.setText(Ui.reason(t)));

        JPanel rules = Fields.section(t("Мир"));
        if (w.difficulty() >= 0) {
            Ui.Segments<Integer> d = difficulties(v -> difficulty = v);
            d.set(w.hardcore() ? 3 : w.difficulty(), false);
            d.setEnabled(!w.hardcore());
            Fields.row(rules, t("Сложность"), w.hardcore() ? t("В хардкоре всегда сложная") : null, d, "growx 0");
        }
        if (w.cheats() != null) Fields.row(rules, t("Читы"), null, Fields.onOff(w.cheats(), t("Разрешить команды, например /gamemode"), on -> cheats = on), "");
        Fields.row(rules, t("Это окно"), null, Fields.onOff(care.quiet, t("Не показывать перед игрой в этом мире"), on -> care.quiet = on), "");

        JPanel foot = Ui.panel("insets 0", "", "[]");
        foot.add(new JLabel(), "pushx");
        foot.add(Ui.button(t("Отмена"), null, this::dispose));
        foot.add(Ui.button(t("Сохранить"), null, () -> {
            if (save()) dispose();
        }));
        Ui.Btn go = Ui.main(t("Играть"), "play", () -> {
            if (!save()) return;
            dispose();
            play.run();
        });
        foot.add(go);
        layout(this, win, WIDTH, head, List.of(keep, rules), direct ? null : t("Эта версия не умеет сама открывать мир. Когда игра запустится, выбери его в меню «Одиночная игра»."), foot);
        getRootPane().setDefaultButton(go);
        SwingUtilities.invokeLater(go::requestFocusInWindow);
    }

    /** Общая раскладка окон про мир: шапка, прокручиваемые разделы, кнопки. */
    static void layout(JDialog d, MainWindow win, int width, JComponent head, List<JPanel> sections, String note, JComponent foot) {
        int max = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds().height - 240;
        Ui.Column body = new Ui.Column("insets 0 24 0 13, wrap, gap 0") {
            @Override public Dimension getPreferredScrollableViewportSize() {
                Dimension s = getPreferredSize();
                return new Dimension(s.width, Math.min(s.height, max));
            }
        };
        for (JPanel s : sections) body.add(s, "gapbottom 8");
        if (note != null) {
            JTextArea n = Ui.text(note, Theme.muted);
            n.setSize(width - 60, Short.MAX_VALUE);
            // Высота по известной ширине: иначе окно посчитает её по самой узкой
            body.add(n, "wmin 0, gapbottom 8, h " + n.getPreferredSize().height + "!");
        }
        JPanel p = Ui.panel("insets 22 0 18 0, wrap, gap 0", "[" + width + "!,fill]", "[]18[grow,fill]12[]");
        p.add(head, "gapx 24 24");
        p.add(Ui.scroll(body, Theme.surface), "w 10");
        p.add(foot, "gapx 24 24");
        d.setContentPane(SetupTab.wrap(p));
        Ui.onEscape(d);
        d.pack();
        d.setMinimumSize(new Dimension(d.getWidth(), 360));
        d.setLocationRelativeTo(win.frame);
    }

    /** Строки «когда копировать и сколько хранить», общие с окном создания мира. */
    static void copies(JPanel p, Worlds.Care c) {
        Fields.row(p, t("Перед игрой"), null, Fields.onOff(c.before, t("Сохранять копию мира"), on -> c.before = on), "");
        Fields.row(p, t("После игры"), null, Fields.onOff(c.after, t("Сохранять копию мира"), on -> c.after = on), "");
        Ui.Segments<Integer> n = new Ui.Segments<>(v -> c.keep = v);
        for (int v : new int[]{3, 5, 10}) n.option(v, String.valueOf(v));
        n.option(0, t("Все")).set(c.keep, false);
        Fields.row(p, t("Сколько хранить"), t("Старые автоматические копии удаляются сами"), n, "growx 0");
    }

    static Ui.Segments<Integer> difficulties(java.util.function.Consumer<Integer> changed) {
        return new Ui.Segments<>(changed).option(0, t("Мирная")).option(1, t("Лёгкая")).option(2, t("Обычная")).option(3, t("Сложная"));
    }

    private static Worlds.Care copy(Worlds.Care c) {
        Worlds.Care r = new Worlds.Care();
        r.before = c.before;
        r.after = c.after;
        r.keep = c.keep;
        r.quiet = c.quiet;
        r.copied = c.copied;
        return r;
    }

    private boolean save() {
        try {
            in.setCare(world.folder(), care);
            boolean d = difficulty != null && difficulty != world.difficulty(), c = cheats != null && !cheats.equals(world.cheats());
            if (d || c) {
                Worlds.change(world, d ? difficulty : null, c ? cheats : null);
                changed.run();
            }
            return true;
        } catch (IOException | RuntimeException e) {
            win.toast(t("Не сохранилось. {0}", Ui.reason(e)), true);
            return false;
        }
    }

    private void choose(JComponent at, List<Worlds.Copy> list) {
        JPopupMenu m = new JPopupMenu();
        for (Worlds.Copy c : list.subList(0, Math.min(15, list.size()))) {
            JMenuItem i = new JMenuItem(Ui.when(c.time()) + ", " + FileUtil.size(c.size()));
            i.addActionListener(e -> {
                if (!Ui.confirm(this, t("Вернуть мир из копии?"), t("Мир «{0}» станет таким, каким был {1}. То, что в нём сейчас, сохранится отдельной копией.", world.title(), Ui.when(c.time())), t("Вернуть"))) return;
                dispose();
                win.busy(in, t("Возвращаю мир из копии"), job -> {
                    Worlds.restore(in, world, c, job);
                    return null;
                }, x -> {
                    win.toast(t("Мир «{0}» возвращён из копии", world.title()), false);
                    changed.run();
                });
            });
            m.add(i);
        }
        m.show(at, 0, at.getHeight() + 2);
    }
}
