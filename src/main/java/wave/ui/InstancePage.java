package wave.ui;

import static wave.core.Lang.key;
import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.*;

/** Страница сборки: шапка с кнопкой «Играть» и вкладки. */
final class InstancePage extends JPanel {
    enum Tab {
        MODS(key("Моды")), PACKS(key("Ресурспаки")), SHADERS(key("Шейдеры")), WORLDS(key("Миры")), SHOTS(key("Скриншоты")), LOG(key("Журнал")), SETUP(key("Настройки"));

        final String title;

        Tab(String title) {
            this.title = title;
        }
    }

    final Instance instance;
    private final MainWindow win;
    private final WaveHeader head = new WaveHeader("insets 24 28 20 28, gap 0, hidemode 3", "[104!]22[grow,fill]18[]", "[]4[]10[]push[]");
    private final JLabel icon = new JLabel(), name = Ui.label("", Theme.display(29f), Theme.text), meta = Ui.label("", Theme.body(14f), Theme.muted), status = Ui.label("", Theme.bold(13f), Theme.text);
    private final PlayButton play;
    private final JPanel body = new JPanel(new BorderLayout());
    private final Map<Tab, TabButton> tabs = new EnumMap<>(Tab.class);
    private final javax.swing.Timer timer = new javax.swing.Timer(120, e -> tick());
    private Tab current;
    private static Tab remembered = Tab.MODS;

    InstancePage(MainWindow win, Instance instance) {
        super(new MigLayout("insets 0, gap 0, wrap", "[grow,fill]", "[190!,fill][][grow,fill]"));
        this.win = win;
        this.instance = instance;
        setOpaque(false);
        play = new PlayButton(() -> {
            if (win.session(instance).job != null || win.session(instance).running()) win.stop(instance);
            else win.play(instance, GameLauncher.Target.MENU, false);
        });
        head.add(icon, "spany 4, aligny center");
        head.add(name, "wmin 0");
        JPanel tools = Ui.panel("insets 0, gap 2", "", "");
        tools.add(Ui.button(t("Позвать друга"), "friends", () -> new InviteDialog(win, instance).setVisible(true)), "gapright 6");
        tools.add(Ui.iconButton("folder", t("Открыть папку сборки"), () -> Ui.open(instance.game())));
        Ui.Btn more = Ui.iconButton("more", t("Ещё"), null);
        more.addActionListener(e -> menu().show(more, more.getWidth() - 220, more.getHeight() + 4));
        tools.add(more);
        head.add(tools, "right, top, wrap");
        head.add(meta, "wmin 0, spanx 2, wrap");
        head.add(status, "wmin 0, spanx 2, wrap");
        head.add(new JLabel(), "");
        head.add(play, "right, bottom");
        add(head);

        JPanel bar = new JPanel(new MigLayout("insets 0 20 0 20, gap 0", "", "[44!,fill]"));
        bar.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        for (Tab t : Tab.values()) {
            TabButton b = new TabButton(t);
            tabs.put(t, b);
            group.add(b);
            bar.add(b);
        }
        add(bar);
        body.setOpaque(false);
        add(body, "wmin 0");
        sync();
        show(remembered);
    }

    private final class TabButton extends JToggleButton {
        TabButton(Tab t) {
            super(t(t.title));
            setFont(Theme.bold(13.5f));
            setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            setContentAreaFilled(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> InstancePage.this.show(t));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean on = isSelected();
            g2.setFont(getFont());
            g2.setColor(on || getModel().isRollover() ? Theme.text : Theme.muted);
            FontMetrics f = g2.getFontMetrics();
            int w = f.stringWidth(getText()), x = (getWidth() - w) / 2;
            g2.drawString(getText(), x, (getHeight() + f.getAscent() - f.getDescent()) / 2 - 1);
            if (on) {
                g2.setColor(BlockArt.of(instance.icon).accent);
                g2.fillRect(x, getHeight() - 6, w, 3);
            }
            if (Ui.ring(this)) {
                Theme.smooth(g2);
                g2.setColor(Theme.accent);
                g2.drawRoundRect(4, 6, getWidth() - 9, getHeight() - 14, 10, 10);
            }
            g2.dispose();
        }
    }

    void show(Tab t) {
        current = remembered = t;
        tabs.get(t).setSelected(true);
        body.removeAll();
        body.add(switch (t) {
            case MODS -> new ContentTab(win, instance, Content.Kind.MODS);
            case PACKS -> new ContentTab(win, instance, Content.Kind.RESOURCE_PACKS);
            case SHADERS -> new ContentTab(win, instance, Content.Kind.SHADERS);
            case WORLDS -> new WorldsTab(win, instance);
            case SHOTS -> new ShotsTab(win, instance);
            case LOG -> new LogTab(win, instance);
            case SETUP -> new SetupTab(win, instance);
        }, BorderLayout.CENTER);
        body.revalidate();
        body.repaint();
        repaint();
    }

    void showLog() {
        show(Tab.LOG);
    }

    void showContent(Content.Kind k) {
        show(k == Content.Kind.MODS ? Tab.MODS : k == Content.Kind.SHADERS ? Tab.SHADERS : Tab.PACKS);
    }

    /** Приводит шапку в соответствие с тем, что сейчас со сборкой. */
    void sync() {
        BlockArt art = BlockArt.of(instance.icon);
        icon.setIcon(art.festive(104));
        name.setText(instance.name);
        name.setToolTipText(instance.name.length() > 28 ? instance.name : null);
        meta.setText(instance.versionTitle() + (instance.playedSeconds > 0 ? t(", наиграно {0}", Ui.played(instance.playedSeconds)) : ""));
        head.setAccent(art.accent);
        Session s = win.session(instance);
        play.show(s.job != null ? PlayButton.State.CANCEL : s.running() ? PlayButton.State.STOP : PlayButton.State.PLAY, art.accent);
        tick();
        boolean busy = s.job != null || s.running();
        if (busy && !timer.isRunning()) timer.start();
        else if (!busy) timer.stop();
        if (current == Tab.LOG && body.getComponentCount() > 0 && body.getComponent(0) instanceof LogTab l) l.sync();
    }

    /** После игры миры и скриншоты уже другие. */
    void reread() {
        if (body.getComponentCount() == 0) return;
        if (body.getComponent(0) instanceof WorldsTab w) w.load();
        else if (body.getComponent(0) instanceof ShotsTab s) s.load();
    }

    private void tick() {
        Session s = win.session(instance);
        Color c = Theme.text;
        String text = "";
        double level = WaveHeader.IDLE;
        boolean moving = false;
        if (s.job != null) {
            text = s.job.isCancelled() ? t("Останавливаюсь…") : MainWindow.progress(s.job);
            long t = s.job.total.get();
            level = t > 0 ? .06 + .94 * Math.min(1, (double) s.job.done.get() / t) : .1;
            moving = true;
        } else if (s.running()) {
            text = t("Игра идёт {0}", Ui.played((System.currentTimeMillis() - s.game.started) / 1000));
            moving = true;
        } else if (s.problem != null) {
            text = s.game != null ? t("Игра упала, причина в журнале") : s.problem.lines().findFirst().orElse("");
            c = Theme.danger;
        }
        status.setText(text);
        status.setToolTipText(s.problem != null && s.game == null ? s.problem : null);
        status.setForeground(c);
        head.set(level, moving);
    }

    @Override public void addNotify() {
        super.addNotify();
        sync();
    }

    @Override public void removeNotify() {
        timer.stop();
        super.removeNotify();
    }

    private JPopupMenu menu() {
        JPopupMenu m = new JPopupMenu();
        m.setPreferredSize(null);
        item(m, t("Сделать копию"), "copy", () -> copy(win, instance));
        item(m, t("Сохранить в .mrpack"), "export", () -> export(win, instance));
        item(m, t("Проверить файлы и запустить"), "shield", () -> win.play(instance, GameLauncher.Target.MENU, true));
        item(m, t("Проверить на вирусы"), "search", () -> win.checkViruses(instance));
        if (ModFixer.canUndo(instance)) item(m, t("Вернуть прежние моды"), "refresh", () -> win.undoMods(instance));
        m.addSeparator();
        item(m, t("Удалить сборку"), "trash", () -> delete(win, instance));
        return m;
    }

    private static void item(JPopupMenu m, String text, String icon, Runnable a) {
        JMenuItem i = new JMenuItem(text, Theme.icon(icon, 16, Theme.text));
        i.addActionListener(e -> a.run());
        m.add(i);
    }

    static void copy(MainWindow win, Instance in) {
        if (busy(win, in)) return;
        win.task(t("Копирую сборку"), job -> in.copy(t("{0} (копия)", in.name), job), i -> {
            win.reload(i);
            win.toast(t("Копия готова"), false);
        });
    }

    static void export(MainWindow win, Instance in) {
        JFileChooser c = Ui.files();
        c.setDialogTitle(t("Куда сохранить сборку"));
        c.setSelectedFile(new java.io.File(FileUtil.safeName(in.name) + ".mrpack"));
        if (c.showSaveDialog(win.frame) != JFileChooser.APPROVE_OPTION) return;
        java.nio.file.Path chosen = c.getSelectedFile().toPath();
        java.nio.file.Path to = chosen.toString().endsWith(".mrpack") ? chosen : chosen.resolveSibling(chosen.getFileName() + ".mrpack");
        if (java.nio.file.Files.exists(to) && !Ui.confirm(win.frame, t("Файл уже есть"), t("Заменить {0}?", to.getFileName()), t("Заменить"))) return;
        win.task(t("Сохраняю сборку"), job -> {
            Modrinth.exportPack(in, to, job);
            return to;
        }, p -> win.toast(t("Сборка сохранена: {0}", p), false));
    }

    static void delete(MainWindow win, Instance in) {
        if (busy(win, in)) return;
        if (!Ui.confirm(win.frame, t("Удалить «{0}»?", in.name), t("Вместе со сборкой уйдут её миры, моды и скриншоты. Если в системе есть корзина, папка попадёт туда."), t("Удалить"))) return;
        win.task(t("Удаляю «{0}»", in.name), job -> {
            in.delete();
            return null;
        }, x -> win.reload(null));
    }

    private static boolean busy(MainWindow win, Instance in) {
        Session s = win.session(in);
        if (s.job == null && !s.running()) return false;
        win.toast(t("Сначала закрой игру этой сборки"), true);
        return true;
    }
}
