package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.Consumer;

/** Создание мира прямо из лаунчера. */
final class NewWorldDialog extends JDialog {
    private static final int WIDTH = 680;
    private int mode, difficulty = 2;
    private boolean hardcore, cheats, chest, structures = true;
    private WorldMaker.Type type = WorldMaker.Type.NORMAL;

    /** play получает папку готового мира. */
    NewWorldDialog(MainWindow win, Instance in, WorldMaker.Can can, boolean direct, Consumer<String> play, Runnable changed) {
        super(win.frame, t("Новый мир"), true);
        Worlds.Care care = new Worlds.Care();
        JTextField name = Ui.field(t("Новый мир"), t("Название мира"));
        name.setFont(Theme.bold(15f));
        JPanel head = Ui.panel("insets 0", "[grow,fill]", "[]");
        head.add(name, "h 40!");

        JPanel world = Fields.section(t("Мир"));
        Ui.Segments<Integer> difficulties = WorldDialog.difficulties(v -> difficulty = v);
        difficulties.set(difficulty, false);
        JPanel commands = Fields.onOff(cheats, t("Читы: команды вроде /gamemode"), on -> cheats = on);
        JPanel bonus = Fields.onOff(chest, t("Сундук с припасами у места появления"), on -> chest = on);
        boolean[] touched = {false};
        Ui.Segments<Integer> modes = new Ui.Segments<>(v -> {
            hardcore = v == 3;
            mode = hardcore ? 0 : v;
            difficulties.setEnabled(!hardcore);
            difficulties.set(hardcore ? 3 : difficulty, false);
            Fields.enable(commands, !hardcore);
            Fields.enable(bonus, !hardcore);
            // В творчестве игра сама разрешает команды, пока человек не решил иначе
            if (!touched[0]) Fields.turn(commands, cheats = mode == 1);
        });
        for (Component c : commands.getComponents()) if (c instanceof Ui.Switch s) s.addActionListener(e -> touched[0] = true);
        modes.option(0, t("Выживание")).option(1, t("Творчество")).option(3, t("Хардкор")).set(0, false);
        Fields.row(world, t("Режим"), null, modes, "growx 0");
        if (can.difficulty()) Fields.row(world, t("Сложность"), null, difficulties, "growx 0");
        Ui.Segments<WorldMaker.Type> types = new Ui.Segments<>(v -> type = v);
        for (WorldMaker.Type x : WorldMaker.Type.values()) if (x != WorldMaker.Type.AMPLIFIED || can.amplified()) types.option(x, t(x.title));
        types.set(type, false);
        Fields.row(world, t("Местность"), null, types, "growx 0");
        JTextField seed = Ui.field("", t("Пусто: случайный мир"));
        Fields.row(world, t("Ключ генератора"), t("Одинаковый ключ даёт одинаковый мир"), seed, "h 34!, wmax 320");
        JPanel more = Ui.panel("insets 0, wrap, gap 0 6", "[grow,fill]", "");
        more.add(commands);
        if (can.chest()) more.add(bonus);
        more.add(Fields.onOff(structures, t("Деревни, крепости и другие постройки"), on -> structures = on));
        Fields.row(world, t("Дополнительно"), null, more, "");

        JPanel keep = Fields.section(t("Резервные копии"));
        WorldDialog.copies(keep, care);

        JPanel foot = Ui.panel("insets 0", "", "[]");
        foot.add(new JLabel(), "pushx");
        foot.add(Ui.button(t("Отмена"), null, this::dispose));
        Consumer<Boolean> make = now -> {
            WorldMaker.Spec s = new WorldMaker.Spec(name.getText().isBlank() ? t("Новый мир") : name.getText().strip(), mode, hardcore, difficulty, seed.getText(), type, cheats, chest, structures);
            dispose();
            win.busy(in, t("Создаю мир"), job -> {
                String folder = WorldMaker.create(in, s, job);
                in.setCare(folder, care);
                return folder;
            }, folder -> {
                changed.run();
                if (now) play.accept(folder);
                else win.toast(t("Мир «{0}» создан", s.name()), false);
            });
        };
        foot.add(Ui.button(t("Создать"), null, () -> make.accept(false)));
        Ui.Btn go = Ui.main(t("Создать и играть"), "play", () -> make.accept(true));
        foot.add(go);
        WorldDialog.layout(this, win, WIDTH, head, List.of(world, keep), direct ? null : t("Эта версия не умеет сама открывать мир. Когда игра запустится, выбери его в меню «Одиночная игра»."), foot);
        getRootPane().setDefaultButton(go);
        SwingUtilities.invokeLater(() -> {
            name.requestFocusInWindow();
            name.selectAll();
        });
    }
}
