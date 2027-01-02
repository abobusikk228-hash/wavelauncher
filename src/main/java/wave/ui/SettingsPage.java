package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;

/** Общие настройки. */
final class SettingsPage extends Ui.Page {
    SettingsPage(MainWindow win) {
        super(t("Настройки"), new Ui.Glass("insets 8 0 8 3", "[grow,fill]", "[grow,fill]"));
        Settings s = Settings.get();
        Ui.Column c = new Ui.Column("insets 8 16 8 2, wrap, gap 0");

        JPanel game = Fields.section(t("Игра"));
        Fields.row(game, t("Память"), t("Для всех сборок, у которых нет своей"), Fields.memory(s.memory, mb -> {
            s.memory = mb;
            s.save();
        }), "wmax 520");
        JPanel size = Ui.panel("insets 0", "[90!,fill]8[]8[90!,fill][grow]", "");
        JSpinner w = number(s.width, 320, 7680), h = number(s.height, 240, 4320);
        w.addChangeListener(e -> {
            s.width = (int) w.getValue();
            s.save();
        });
        h.addChangeListener(e -> {
            s.height = (int) h.getValue();
            s.save();
        });
        w.setEnabled(!s.fullscreen);
        h.setEnabled(!s.fullscreen);
        size.add(w);
        size.add(Ui.muted("×"));
        size.add(h, "wrap");
        size.add(Fields.onOff(s.fullscreen, t("На весь экран"), on -> {
            s.fullscreen = on;
            w.setEnabled(!on);
            h.setEnabled(!on);
            s.save();
        }), "spanx, gaptop 6");
        Fields.row(game, t("Окно игры"), null, size, "growx 0");
        Fields.row(game, t("Пока идёт игра"), null, Fields.onOff(s.whilePlaying.equals("hide"), t("Прятать лаунчер"), on -> {
            s.whilePlaying = on ? "hide" : "stay";
            s.save();
        }), "");
        if (Os.CURRENT == Os.WINDOWS) Fields.row(game, t("Видеокарта"), t("В ноутбуках их часто две, и Windows берёт для игры слабую. Это запись в настройках Windows, выключатель её убирает"), Fields.onOff(s.strongCard, t("Просить Windows о мощной"), on -> Ui.bg(() -> {
            s.strongCard(on);
            return null;
        }, x -> { }, Throwable::printStackTrace)), "");
        c.add(game);

        JPanel look = Fields.section(t("Вид"));
        JComboBox<String> language = new JComboBox<>();
        for (Lang l : Lang.values()) language.addItem(l.title);
        language.setSelectedIndex(Lang.now().ordinal());
        language.addActionListener(e -> {
            Lang l = Lang.values()[language.getSelectedIndex()];
            if (l == Lang.now()) return;
            MainWindow.speak(l);
            SwingUtilities.invokeLater(win::retheme);
        });
        Fields.row(look, t("Язык"), t("Новые сборки начинают на нём же"), language, "h 34!, w 220!, growx 0");
        Ui.Segments<Boolean> theme = new Ui.Segments<>(d -> {
            s.dark = d;
            s.save();
            SwingUtilities.invokeLater(win::retheme);
        });
        theme.option(true, t("Тёмная")).option(false, t("Светлая")).set(s.dark, false);
        Fields.row(look, t("Тема"), null, theme, "growx 0");
        Ui.Segments<String> scene = new Ui.Segments<>(v -> {
            s.scene = v;
            s.save();
            SwingUtilities.invokeLater(win::retheme);
        });
        scene.option("forest", t("Зимний лес")).option("waves", t("Волны")).set(Backdrop.on() ? "forest" : "waves", false);
        Fields.row(look, t("Фон"), null, scene, "growx 0");
        if (!Backdrop.on()) Fields.row(look, t("Волны"), null, Fields.onOff(s.waves, t("Двигаются во время загрузки"), on -> {
            s.waves = on;
            s.save();
        }), "");
        Ui.Segments<String> holiday = new Ui.Segments<>(v -> {
            s.holiday = v;
            s.save();
            SwingUtilities.invokeLater(win::retheme);
        });
        holiday.option("auto", t("По календарю")).option("on", t("Всегда")).option("off", t("Выключено"));
        holiday.set("on".equals(s.holiday) || "off".equals(s.holiday) ? s.holiday : "auto", false);
        Fields.row(look, t("Рождественское оформление"), t("Само включается с 1 декабря по 14 января"), holiday, "growx 0");
        var falls = Fields.onOff(s.snow, t("Снег падает, огоньки мигают"), on -> {
            s.snow = on;
            s.save();
            SwingUtilities.invokeLater(win::retheme);
        });
        // Без леса и праздника падать и мигать нечему
        if (Backdrop.on() || !"off".equals(s.holiday)) Fields.row(look, t("Снег"), null, falls, "");
        c.add(look, "gaptop 10");

        JPanel safe = Fields.section(t("Безопасность"));
        Fields.row(safe, t("Проверка на вирусы"), t("Смотрит моды, ресурспаки и шейдеры до установки и перед запуском игры"), Fields.onOff(s.guard, t("Проверять всё, что попадает в сборки"), on -> {
            s.guard = on;
            s.save();
        }), "");
        c.add(safe, "gaptop 10");

        JPanel skins = Fields.section(t("Скины игроков"));
        JPanel where = Ui.panel("insets 0, wrap, gap 0, hidemode 3", "[]", "");
        JPanel first = Ui.panel("insets 0, wrap, gap 0", "[]", "");
        first.add(Ui.muted(t("Если ник есть в нескольких местах, брать сначала из:")), "gapbottom 6");
        Ui.Segments<PlayerSkins.Source> order = new Ui.Segments<>(v -> {
            s.skinsFirst = v.name();
            s.save();
        });
        for (PlayerSkins.Source v : PlayerSkins.Source.values()) order.option(v, v == PlayerSkins.Source.MOJANG ? t("Лицензия") : v.title);
        order.set(PlayerSkins.Source.of(s.skinsFirst), false);
        first.add(order);
        first.setVisible(s.playerSkins);
        where.add(Fields.onOff(s.playerSkins, t("Показывать скины из других лаунчеров"), on -> {
            s.playerSkins = on;
            s.save();
            first.setVisible(on);
        }));
        where.add(first, "gaptop 8");
        Fields.row(skins, t("На серверах без лицензии"), t("Лаунчер ищет скины по никам игроков. Действует со следующего запуска игры"), where, "growx 0");
        c.add(skins, "gaptop 10");

        JPanel login = Fields.section(t("Вход через Microsoft"));
        JTextField id = Ui.field(s.clientId, App.CLIENT_ID.isEmpty() ? t("Не задан") : t("Встроенный"));
        Ui.typed(id, 500, () -> {
            s.clientId = id.getText().strip();
            s.save();
        });
        Fields.row(login, t("ID приложения"), t("Номер лаунчера в Azure. Как получить, написано в окне входа"), id, "h 34!, wmax 420");
        c.add(login, "gaptop 10");

        if (Updater.known()) {
            JPanel fresh = Fields.section(t("Обновления лаунчера"));
            JPanel now = Ui.panel("insets 0", "[]16[]", "");
            now.add(Ui.body(App.VERSION));
            now.add(Ui.button(t("Проверить обновления"), "refresh", win::checkUpdate));
            Fields.row(fresh, t("Установлена версия"), null, now, "growx 0");
            Fields.row(fresh, t("При запуске"), null, Fields.onOff(s.updates, t("Проверять, не вышла ли новая версия"), on -> {
                s.updates = on;
                s.save();
            }), "");
            c.add(fresh, "gaptop 10");
        }

        JPanel files = Fields.section(t("Файлы"));
        JPanel dir = Ui.panel("insets 0", "[grow,fill]12[]", "");
        JTextArea path = Ui.text(Dirs.ROOT.toString(), Theme.text);
        path.setFocusable(true);
        path.setLineWrap(true);
        path.setWrapStyleWord(false);
        dir.add(path, "wmin 0");
        dir.add(Ui.button(t("Открыть"), "folder", () -> Ui.open(Dirs.ROOT)));
        Fields.row(files, t("Папка лаунчера"), t("Здесь лежат сборки, версии и Java"), dir, "wmax 620");
        c.add(files, "gaptop 10");

        c.add(Ui.text(t("Wavelauncher {0}. Не связан с Mojang, Microsoft, Ely.by и TLauncher и не одобрен ими.", App.VERSION), Theme.muted), "gaptop 18, wmin 0");
        sheet.add(Ui.scroll(c), "hmin 0");
    }

    private static JSpinner number(int v, int min, int max) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(Math.min(max, Math.max(min, v)), min, max, 10));
        s.setEditor(new JSpinner.NumberEditor(s, "0"));
        return s;
    }
}
