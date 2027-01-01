package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;

/** Настройки одной сборки. Сохраняются сразу. */
final class SetupTab extends JPanel {
    private final MainWindow win;
    private final Instance in;

    SetupTab(MainWindow win, Instance in) {
        super(new BorderLayout());
        this.win = win;
        this.in = in;
        setOpaque(false);
        Ui.Column c = new Ui.Column("insets 16 28 28 24, wrap, gap 0");

        JPanel look = Fields.section(t("Вид"));
        JTextField name = Ui.field(in.name, t("Название"));
        Ui.typed(name, 400, () -> {
            String n = name.getText().strip();
            if (n.isEmpty() || n.equals(in.name)) return;
            in.name = n;
            save();
            win.shelfChanged();
        });
        Fields.row(look, t("Название"), null, name, "h 34!, wmax 420");
        Fields.row(look, t("Блок"), t("От него зависит цвет шапки"), Fields.iconPicker(in.icon, 52, a -> {
            in.icon = a.name().toLowerCase(java.util.Locale.ROOT);
            save();
            win.select(in);
        }), "growx 0");
        c.add(look);

        JPanel game = Fields.section(t("Версия"));
        JPanel current = Ui.panel("insets 0", "[grow]12[]", "");
        current.add(Ui.body(in.versionTitle()), "wmin 0");
        current.add(Ui.button(t("Сменить"), null, this::changeVersion));
        Fields.row(game, t("Стоит сейчас"), null, current, "wmax 520");
        JTextField server = Ui.field(in.server, t("Например, play.example.com"));
        Ui.typed(server, 400, () -> {
            in.server = server.getText().strip().replaceAll("\\s", "");
            save();
        });
        Fields.row(game, t("Сразу на сервер"), t("Пусто: открывается главное меню"), server, "h 34!, wmax 420");
        c.add(game, "gaptop 14");

        JPanel java = Fields.section(t("Память и Java"));
        JPanel memory = Ui.panel("insets 0, wrap, hidemode 3", "[grow,fill]", "");
        JPanel slider = Fields.memory(in.memoryMb(), mb -> {
            in.memory = mb;
            save();
        });
        slider.setVisible(in.memory != null);
        memory.add(Fields.onOff(in.memory != null, t("Своя, а не общая ({0})", Fields.gb(Settings.get().memory)), on -> {
            in.memory = on ? in.memoryMb() : null;
            slider.setVisible(on);
            save();
            revalidate();
        }));
        memory.add(slider);
        Fields.row(java, t("Память"), null, memory, "wmax 520");
        JPanel path = Ui.panel("insets 0", "[grow,fill]8[]", "");
        JTextField javaPath = Ui.field(in.java, t("Подбирается сама"));
        Ui.typed(javaPath, 500, () -> {
            in.java = javaPath.getText().isBlank() ? null : javaPath.getText().strip();
            save();
        });
        path.add(javaPath, "h 34!, wmin 0");
        path.add(Ui.button(t("Выбрать"), null, () -> {
            java.io.File f = Ui.chooseFile(win.frame, t("Файл java"), null);
            if (f == null) return;
            Path p = f.toPath();
            Ui.bg(() -> JavaRuntimes.major(p), v -> {
                if (v < 0) win.toast(t("Это не Java: {0}", p), true);
                else {
                    javaPath.setText(p.toString());
                    win.toast(t("Это Java {0}", v), false);
                }
            }, t -> win.toast(Ui.reason(t), true));
        }));
        Fields.row(java, t("Своя Java"), t("Лаунчер сам ставит ту, что нужна версии"), path, "wmax 520");
        JTextField args = Ui.field(in.jvmArgs, t("Например, -XX:+UseZGC"));
        Ui.typed(args, 500, () -> {
            in.jvmArgs = args.getText().isBlank() ? null : args.getText().strip();
            save();
        });
        Fields.row(java, t("Параметры Java"), t("Заменяют стандартную настройку сборщика мусора"), args, "h 34!, wmax 520");
        c.add(java, "gaptop 14");

        JPanel more = Fields.section(t("Действия"));
        JPanel buttons = Ui.panel("insets 0, gap 8", "", "");
        buttons.add(Ui.button(t("Проверить файлы и запустить"), "shield", () -> win.play(in, GameLauncher.Target.MENU, true)));
        buttons.add(Ui.button(t("Копия"), "copy", () -> InstancePage.copy(win, in)));
        buttons.add(Ui.button(t("В .mrpack"), "export", () -> InstancePage.export(win, in)));
        buttons.add(new Ui.Btn(t("Удалить"), "trash", Ui.Kind.DANGER, () -> InstancePage.delete(win, in)));
        more.add(buttons, "spanx 2");
        c.add(more, "gaptop 14");
        add(Ui.scroll(c));
    }

    private void save() {
        try {
            in.save();
        } catch (java.io.IOException e) {
            win.toast(t("Не сохранилось. {0}", Ui.reason(e)), true);
        }
    }

    private void changeVersion() {
        JDialog d = new JDialog(win.frame, t("Версия для «{0}»", in.name), true);
        JPanel p = Ui.panel("insets 20, wrap", "[560!,fill]", "[320!,fill]14[]14[]");
        String[] mc = {in.mc};
        Fields.LoaderPicker[] loader = new Fields.LoaderPicker[1];
        Ui.Btn ok = Ui.main(t("Сменить"), null, () -> {
            boolean older = VersionOrder.compare(mc[0], in.mc) < 0;
            if (older && !Ui.confirm(d, t("Версия старее"), t("Миры, открытые в более новой версии, в старой могут не загрузиться или испортиться. Сначала сохрани их копию на вкладке «Миры»."), t("Всё равно сменить"))) return;
            in.mc = mc[0];
            in.loader = loader[0].loader().id;
            in.loaderVersion = loader[0].version();
            save();
            d.dispose();
            win.select(in);
        });
        loader[0] = new Fields.LoaderPicker(() -> ok.setEnabled(loader[0] != null && loader[0].ready()));
        loader[0].init(in.mc, in.loader(), in.loaderVersion);
        p.add(new VersionList(in.mc, v -> {
            mc[0] = v;
            loader[0].game(v);
        }));
        p.add(loader[0]);
        JPanel foot = Ui.panel("insets 0", "[grow][][]", "");
        foot.add(Ui.muted(t("Моды останутся, но им может понадобиться обновление")), "wmin 0");
        foot.add(Ui.button(t("Отмена"), null, d::dispose));
        foot.add(ok);
        p.add(foot);
        d.setContentPane(wrap(p));
        Ui.onEscape(d);
        d.pack();
        d.setLocationRelativeTo(win.frame);
        d.setVisible(true);
    }

    static JPanel wrap(JComponent c) {
        JPanel r = new JPanel(new BorderLayout());
        r.setBackground(Theme.surface);
        r.add(c);
        return r;
    }
}
