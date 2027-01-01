package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.nio.file.Path;
import java.util.List;

/** Миры сборки. */
final class WorldsTab extends JPanel {
    private final MainWindow win;
    private final Instance in;
    private final Ui.Column rows = new Ui.Column("insets 10 24 24 13, gap 6, wrap");
    private final JPanel bar = Ui.panel("insets 6 24 0 24, hidemode 3", "[][grow][]", "[]");
    private final Ui.Btn create;
    private boolean direct;
    private WorldMaker.Can can;

    private record Read(List<Worlds.World> worlds, WorldMaker.Can can, boolean direct) {}

    WorldsTab(MainWindow win, Instance in) {
        super(new java.awt.BorderLayout());
        this.win = win;
        this.in = in;
        setOpaque(false);
        create = Ui.main(t("Создать мир"), "plus", this::create);
        bar.add(create);
        bar.add(new JLabel());
        bar.add(Ui.button(t("Папка копий"), "folder", () -> Ui.open(Worlds.backups(in))));
        bar.setVisible(false);
        add(bar, java.awt.BorderLayout.NORTH);
        add(Ui.scroll(rows));
        load();
    }

    void load() {
        Ui.bg(() -> {
            boolean d = false;
            WorldMaker.Can c = null;
            try {
                d = Versions.hasFeature(Versions.describe(in.mc), "is_quick_play_singleplayer");
                c = WorldMaker.can(in.mc);
            } catch (java.io.IOException e) {
                // без сети список миров всё равно полезен
            }
            return new Read(Worlds.list(in), c, d);
        }, r -> {
            can = r.can;
            direct = r.direct;
            fill(r.worlds);
        }, t -> win.toast(Ui.reason(t), true));
    }

    private boolean creates() {
        return can != null && can.create();
    }

    static String about(Worlds.World w) {
        return (w.mode().isEmpty() ? "" : w.mode() + ", ") + t("открыт {0}, {1}", Ui.when(w.lastPlayed()), FileUtil.size(w.size()));
    }

    private void fill(List<Worlds.World> list) {
        rows.removeAll();
        for (Worlds.World w : list) {
            Ui.Card c = new Ui.Card("insets 10 12 10 12, gap 0", "[56!]14[grow,fill]14[]4[]2[]2[]2[]", "[]2[]");
            Images.Thumb icon = new Images.Thumb(56, 56, 10, Theme.icon("image", 22, Theme.muted));
            if (w.icon() != null) Images.load(w.dir() + "#" + w.lastPlayed(), 112, 112, w::icon, icon::set);
            c.add(icon, "spany 2, aligny center");
            c.add(Ui.label(w.title(), Theme.bold(14f), Theme.text), "wmin 0");
            c.add(Ui.button(t("Играть"), "play", () -> open(w, false)), "spany 2");
            c.add(Ui.iconButton("sliders", t("Настройки мира"), () -> open(w, true)), "spany 2");
            c.add(Ui.iconButton("export", t("Сохранить копию мира в архив"), () -> backup(w)), "spany 2");
            c.add(Ui.iconButton("folder", t("Открыть папку мира"), () -> Ui.open(w.dir())), "spany 2");
            c.add(Ui.iconButton("trash", t("Удалить мир"), () -> delete(w)), "spany 2, wrap");
            c.add(Ui.muted(about(w)), "wmin 0");
            rows.add(c);
        }
        bar.setVisible(!list.isEmpty());
        create.setVisible(creates());
        if (list.isEmpty()) rows.add(creates()
                ? ContentTab.empty(t("Миров пока нет"), t("Создай первый прямо здесь или в самой игре. Готовый мир можно положить в папку saves."), t("Создать мир"), this::create)
                : ContentTab.empty(t("Миров пока нет"), t("Они появятся здесь, когда ты создашь первый в игре. Готовый мир можно положить в папку saves."), t("Открыть папку"), () -> Ui.open(in.game().resolve("saves"))));
        revalidate();
        repaint();
    }

    private boolean taken() {
        Session s = win.session(in);
        if (s.job == null && !s.running()) return false;
        win.toast(t("Сначала закрой игру: мир может быть открыт"), true);
        return true;
    }

    private void create() {
        if (!taken()) new NewWorldDialog(win, in, can, direct, this::play, this::load).setVisible(true);
    }

    /** Окно настроек, а если его просили больше не показывать, сразу игра. */
    private void open(Worlds.World w, boolean settings) {
        if (taken()) return;
        if (!settings && in.care(w.folder()).quiet) play(w.folder());
        else new WorldDialog(win, in, w, direct, () -> play(w.folder()), this::load).setVisible(true);
    }

    private void play(String folder) {
        win.play(in, new GameLauncher.Target(folder, null), false);
    }

    private void backup(Worlds.World w) {
        win.task(t("Сохраняю копию мира"), job -> Worlds.backup(in, w, job), (Path p) -> win.toast(t("Копия мира сохранена: backups/{0}", p.getFileName()), false));
    }

    private void delete(Worlds.World w) {
        if (taken()) return;
        if (!Ui.confirm(win.frame, t("Удалить мир «{0}»?", w.title()), t("Вернуть его можно будет только из корзины системы, если она есть, или из сохранённой копии."), t("Удалить мир"))) return;
        Ui.bg(() -> {
            Content.delete(w.dir());
            in.setCare(w.folder(), null);
            return null;
        }, x -> load(), t -> win.toast(Ui.reason(t), true));
    }
}
