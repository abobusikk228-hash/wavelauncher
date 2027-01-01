package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.util.concurrent.CancellationException;

/** Профили: выбор, офлайн-ник, вход через Microsoft и Ely.by. */
final class AccountsDialog extends JDialog {
    private final MainWindow win;
    private final JPanel root = Ui.panel("insets 20, wrap, gap 0, hidemode 3", "[440!,fill]", "");
    private Job login;

    AccountsDialog(MainWindow win) {
        super(win.frame, t("Профили"), true);
        this.win = win;
        setContentPane(SetupTab.wrap(root));
        Ui.onEscape(this);
        fill();
        setLocationRelativeTo(win.frame);
        setResizable(false);
    }

    @Override public void dispose() {
        if (login != null) login.cancel();
        super.dispose();
    }

    private void fill() {
        root.removeAll();
        Account active = Account.active();
        for (Account a : Account.all()) {
            Ui.Card c = new Ui.Card("insets 9 12 9 8, gap 0", "[34!]12[grow,fill]10[][]", "[]1[]");
            c.fill = Theme.raised;
            c.add(Images.face(a, 34), "spany 2");
            c.add(Ui.label(a.name, Theme.bold(14f), Theme.text), "wmin 0");
            if (a == active) c.add(Ui.label(t("Выбран"), Theme.bold(12.5f), Theme.accent), "spany 2, gapright 6");
            else c.add(Ui.button(t("Выбрать"), null, () -> change(() -> Account.select(a))), "spany 2");
            c.add(Ui.iconButton("trash", t("Убрать профиль {0}", a.name), () -> {
                if (Ui.confirm(this, t("Убрать профиль {0}?", a.name), t("Миры и сборки останутся."), t("Убрать"))) change(() -> Account.remove(a));
            }), "spany 2, wrap");
            c.add(Ui.muted(a.kind()));
            root.add(c, "gapbottom 6");
        }

        root.add(Ui.title(t("Лицензия")), "gaptop " + (active == null ? 0 : 14));
        root.add(Ui.text(t("Нужна для серверов с проверкой. Твой скин видят все."), Theme.muted), "wmin 0, gaptop 4, gapbottom 10");
        // Главная кнопка та, что сработает сразу: без ID приложения Microsoft не пустит
        boolean ready = !Settings.get().microsoftClientId().isEmpty();
        String ms = t("Войти через Microsoft"), ely = t("Войти через Ely.by");
        root.add(ready ? Ui.main(ms, null, this::microsoft) : Ui.button(ms, null, this::microsoft), "growx 0");

        root.add(Ui.title("Ely.by"), "gaptop 22");
        root.add(Ui.text(t("Вход без лицензии на серверы, которые проверяют игроков через Ely.by. На них видно и твой скин."), Theme.muted), "wmin 0, gaptop 4, gapbottom 10");
        root.add(ready ? Ui.button(ely, null, this::ely) : Ui.main(ely, null, this::ely), "growx 0");

        root.add(Ui.title(t("Офлайн")), "gaptop 22");
        root.add(Ui.text(t("Для одиночной игры и серверов без проверки лицензии. Скин из лаунчера виден тебе, а как показать его другим, написано на странице скинов."), Theme.muted), "wmin 0, gaptop 4, gapbottom 10");
        JPanel line = Ui.panel("insets 0", "[grow,fill]8[]", "");
        JTextField nick = Ui.field("", t("Ник латиницей"));
        Runnable add = () -> {
            String n = nick.getText().strip();
            if (!Account.validName(n)) {
                error(t("В нике может быть от 3 до 16 знаков: латинские буквы, цифры и подчёркивание."));
                return;
            }
            change(() -> Account.put(Account.offline(n)));
        };
        nick.addActionListener(e -> add.run());
        line.add(nick, "h 34!");
        line.add(Ui.button(t("Добавить"), "plus", add));
        root.add(line);
        resize();
    }

    private void resize() {
        root.revalidate();
        pack();
        // Высота абзацев известна только после первой раскладки, а посчитанная до неё запомнилась
        Ui.forget(root);
        pack();
        repaint();
    }

    private interface Change {
        void run() throws IOException;
    }

    private void change(Change c) {
        try {
            c.run();
        } catch (IOException e) {
            error(t("Не сохранилось. {0}", Ui.reason(e)));
        }
        fill();
    }

    private void error(String s) {
        JTextArea t = Ui.text(s, Theme.text);
        t.setColumns(32);
        t.setSize(new Dimension(400, 10));
        JOptionPane.showMessageDialog(this, t, t("Профили"), JOptionPane.PLAIN_MESSAGE);
    }

    private void microsoft() {
        String id = Settings.get().microsoftClientId();
        if (id.isEmpty()) {
            needClientId();
            return;
        }
        Job job = login = new Job();
        waiting(t("Спрашиваю код у Microsoft…"));
        Ui.bg(() -> Microsoft.begin(id), code -> {
            if (job.isCancelled()) return;
            code(code, job);
        }, t -> {
            if (job.isCancelled()) return;
            fill();
            error(Ui.reason(t));
        });
    }

    private void waiting(String s) {
        root.removeAll();
        root.add(Ui.text(s, Theme.text), "wmin 0, gapbottom 14");
        root.add(Ui.button(t("Отмена"), null, this::back), "growx 0");
        resize();
    }

    private void back() {
        if (login != null) login.cancel();
        fill();
    }

    private void code(Microsoft.Code c, Job job) {
        root.removeAll();
        root.add(Ui.title(t("Введи этот код на сайте Microsoft")));
        JTextField f = new JTextField(c.userCode());
        f.setEditable(false);
        f.setHorizontalAlignment(SwingConstants.CENTER);
        f.setFont(Theme.mono(26f));
        root.add(f, "gaptop 14, h 60!");
        JPanel b = Ui.panel("insets 0", "[][][grow]", "");
        b.add(Ui.main(t("Скопировать и открыть сайт"), "external", () -> {
            Ui.copy(c.userCode());
            Ui.browse(c.url());
        }));
        b.add(Ui.button(t("Отмена"), null, this::back));
        root.add(b, "gaptop 14");
        root.add(Ui.text(t("{0}\nОкно само закроется, когда вход завершится.", c.url()), Theme.muted), "wmin 0, gaptop 12");
        resize();
        Ui.bg(() -> Microsoft.finish(c, job), a -> {
            if (job.isCancelled()) return;
            change(() -> Account.put(a));
            win.toast(t("Вход выполнен: {0}", a.name), false);
        }, t -> {
            if (t instanceof CancellationException || job.isCancelled()) return;
            fill();
            error(Ui.reason(t));
        });
    }

    private void ely() {
        root.removeAll();
        root.add(Ui.title(t("Вход через Ely.by")));
        root.add(Ui.text(t("Пароль уходит только на Ely.by, лаунчер его не сохраняет."), Theme.muted), "wmin 0, gaptop 4, gapbottom 14");
        JTextField name = Ui.field("", t("Ник или почта"));
        JPasswordField password = new JPasswordField();
        password.putClientProperty("JTextField.placeholderText", t("Пароль"));
        password.putClientProperty("FlatLaf.style", "showRevealButton: true");
        JTextField code = Ui.field("", t("Код из приложения двухфакторной защиты"));
        code.setVisible(false);
        JTextArea wrong = Ui.text(" ", Theme.danger);
        wrong.setVisible(false);
        root.add(name, "h 36!");
        root.add(password, "h 36!, gaptop 8");
        root.add(code, "h 36!, gaptop 8, hidemode 3");
        root.add(wrong, "wmin 0, gaptop 8, hidemode 3");

        Ui.Btn enter = Ui.main(t("Войти"), null, null);
        Runnable send = () -> {
            String user = name.getText().strip(), secret = new String(password.getPassword()), key = code.isVisible() ? code.getText().replaceAll("\\s", "") : null;
            JComponent empty = user.isEmpty() ? name : secret.isEmpty() ? password : key != null && key.isEmpty() ? code : null;
            if (empty != null) {
                empty.requestFocusInWindow();
                return;
            }
            Job job = login = new Job();
            lock(true, enter, name, password, code);
            Ui.bg(() -> ElyBy.login(user, secret, key), a -> {
                if (job.isCancelled()) return;
                change(() -> Account.put(a));
                win.toast(t("Вход выполнен: {0}", a.name), false);
            }, t -> {
                if (job.isCancelled()) return;
                lock(false, enter, name, password, code);
                boolean ask = t instanceof ElyBy.NeedsCode;
                if (ask) code.setVisible(true);
                wrong.setText(Ui.reason(t));
                wrong.setForeground(ask ? Theme.text : Theme.danger);
                wrong.setVisible(true);
                resize();
                JTextField again = code.isVisible() ? code : password;
                again.selectAll();
                again.requestFocusInWindow();
            });
        };
        for (JTextField f : new JTextField[]{name, password, code}) f.addActionListener(e -> send.run());
        enter.addActionListener(e -> send.run());
        // Для другой учётной записи код может быть не нужен
        for (JTextField f : new JTextField[]{name, password}) Ui.typed(f, 1, () -> {
            if (!code.isVisible()) return;
            code.setVisible(false);
            code.setText("");
            wrong.setVisible(false);
            resize();
        });
        JPanel b = Ui.panel("insets 0", "[][]push[]", "");
        b.add(enter);
        b.add(Ui.button(t("Назад"), null, this::back));
        b.add(Ui.button(t("Создать аккаунт"), "external", () -> Ui.browse(ElyBy.REGISTER)));
        root.add(b, "gaptop 14");
        resize();
        name.requestFocusInWindow();
    }

    private static void lock(boolean busy, Ui.Btn enter, JComponent... fields) {
        enter.setText(busy ? t("Вхожу…") : t("Войти"));
        enter.setEnabled(!busy);
        for (JComponent f : fields) f.setEnabled(!busy);
    }

    private void needClientId() {
        root.removeAll();
        root.add(Ui.title(t("Нужен ID приложения Microsoft")));
        root.add(Ui.text(t("Каждый лаунчер входит в учётную запись под своим номером. У Wavelauncher его пока нет: номер бесплатно получает автор лаунчера, а потом Mojang его одобряет.\n\n1. Зарегистрируй приложение на portal.azure.com для личных учётных записей и разреши общедоступные потоки клиента.\n2. Подай заявку в Mojang на aka.ms/mce-reviewappid.\n3. Вставь ID приложения сюда или в настройках."), Theme.muted), "wmin 0, gaptop 8, gapbottom 14");
        JTextField f = Ui.field("", "00000000-0000-0000-0000-000000000000");
        root.add(f, "h 34!");
        JPanel b = Ui.panel("insets 0", "[][][grow]", "");
        b.add(Ui.main(t("Сохранить и войти"), null, () -> {
            String id = f.getText().strip();
            if (!id.matches("[0-9a-fA-F-]{36}")) {
                error(t("ID приложения выглядит так: 8-4-4-4-12 знаков через дефис."));
                return;
            }
            Settings.get().clientId = id;
            Settings.get().save();
            microsoft();
        }));
        b.add(Ui.button(t("Назад"), null, this::back));
        root.add(b, "gaptop 14");
        resize();
    }
}
