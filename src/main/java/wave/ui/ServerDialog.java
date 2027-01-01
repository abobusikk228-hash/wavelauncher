package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.util.*;
import java.util.List;

/** Сервер из каталога: в какой сборке на него зайти. */
final class ServerDialog extends JDialog {
    /** in: null значит «поставить новую». */
    private record Choice(Instance in, String title) {
        @Override public String toString() {
            return title;
        }
    }

    ServerDialog(MainWindow win, Modrinth.Server s) {
        super(win.frame, s.name(), true);
        JPanel root = Ui.panel("insets 20, wrap, gap 0", "[480!,fill]", "");
        Ui.Card c = new Ui.Card("insets 12 14 12 14, gap 0", "[56!]14[grow,fill]", "");
        c.fill = Theme.raised;
        Images.Thumb icon = new Images.Thumb(56, 56, 10, Theme.icon("server", 24, Theme.muted));
        Images.loadUrl(s.iconUrl(), 112, icon::set);
        c.add(icon, "spany 3, top");
        c.add(Ui.label(s.name(), Theme.bold(15f), Theme.text), "wmin 0, wrap");
        c.add(Ui.label(s.address(), Theme.mono(12f), Theme.muted), "wmin 0, wrap");
        c.add(Ui.label(t("Играют: {0}", s.online()), Theme.bold(12.5f), s.online() > 0 ? Theme.accent : Theme.muted), "wmin 0, wrap");
        if (!s.about().isEmpty()) c.add(Ui.text(s.about(), Theme.text), "spanx 2, growx, wmin 0, gaptop 10");
        root.add(c, "wmin 0, gapbottom 14");

        // Сборка, которую уже ставили ради этого сервера. Если он с тех пор сменил моды, с прежними не пустят
        List<Instance> own = win.instances().stream().filter(i -> s.id().equals(i.catalogServer)).toList();
        boolean stale = s.pack() != null && !own.isEmpty() && own.stream().noneMatch(i -> s.pack().equals(i.catalogPack));
        List<Choice> all = new ArrayList<>();
        Choice fresh = new Choice(null, s.pack() != null ? t("Новая сборка с модами сервера") : t("Новая сборка, Minecraft {0}", s.best()));
        List<Instance> fit = new ArrayList<>(own);
        if (s.pack() == null) for (Instance i : win.instances()) if (!fit.contains(i) && s.games().contains(i.mc)) fit.add(i);
        for (Instance i : fit) all.add(new Choice(i, i.name + ", " + i.versionTitle()));
        all.add(stale ? 0 : all.size(), fresh);
        JComboBox<Choice> where = new JComboBox<>(all.toArray(Choice[]::new));
        where.setMaximumRowCount(12);
        where.getAccessibleContext().setAccessibleName(t("В какой сборке"));
        root.add(Ui.label(t("В какой сборке"), Theme.bold(13f), Theme.text), "gapbottom 6");
        root.add(where, "h 34!, wmin 0");
        if (stale) root.add(Ui.text(t("С прошлого раза сервер сменил моды, поэтому нужна новая сборка."), Theme.muted), "wmin 0, gaptop 8");
        else if (s.pack() != null && own.isEmpty()) root.add(Ui.text(t("На этот сервер заходят с его модами. Лаунчер скачает их и проверит на вирусы."), Theme.muted), "wmin 0, gaptop 8");
        Account a = Account.active();
        if (!s.offline() && (a == null || !a.microsoft())) root.add(Ui.text(t("В каталоге не сказано, что сюда пускают без лицензии Minecraft. У тебя профиль без неё, поэтому сервер может не пустить."), Theme.warn), "wmin 0, gaptop 8");

        JPanel foot = Ui.panel("insets 0", "push[]8[]", "");
        foot.add(Ui.button(t("Отмена"), null, this::dispose));
        Ui.Btn go = Ui.main(t("Играть"), "play", () -> {
            Instance in = ((Choice) where.getSelectedItem()).in;
            dispose();
            if (in != null) ServersPage.enter(win, in, s.name(), s.address());
            else win.task(t("Ставлю «{0}»", s.name()), job -> install(s, job), i -> {
                win.reload(i);
                win.play(i, new GameLauncher.Target(null, s.address()), false);
            });
        });
        foot.add(go);
        root.add(foot, "gaptop 18");
        setContentPane(SetupTab.wrap(root));
        getRootPane().setDefaultButton(go);
        Ui.onEscape(this);
        setResizable(false);
        Ui.fit(this);
        setLocationRelativeTo(win.frame);
    }

    private static Instance install(Modrinth.Server s, Job job) throws java.io.IOException {
        Instance i = s.pack() != null ? Modrinth.installServer(s, job) : Instance.create(s.name(), s.best(), Loader.VANILLA, null, "grass");
        i.server = s.address();
        i.catalogServer = s.id();
        i.catalogPack = s.pack();
        i.save();
        Servers.add(i, s.name(), s.address());
        return i;
    }
}
