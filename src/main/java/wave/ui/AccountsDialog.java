package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

/** Профили: выбор и вход, в том числе с аккаунтом из другого лаунчера. */
final class AccountsDialog extends JDialog {
    private final MainWindow win;
    private final JPanel root = Ui.panel("insets 20, wrap, gap 0, hidemode 3", "[440!,fill]", "");
    private Job login;

    AccountsDialog(MainWindow win) {
        super(win.frame, t("Профили"), true);
        this.win = win;
        JScrollPane all = new JScrollPane(root, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        Ui.clear(all);
        all.getVerticalScrollBar().setUnitIncrement(24);
        setContentPane(SetupTab.wrap(all));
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
        if (active == null) {
            choose();
            return;
        }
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
            c.add(Ui.muted(a.kind()), "wmin 0");
            root.add(c, "gapbottom 6");
        }
        root.add(Ui.main(t("Войти в другой аккаунт"), "plus", this::choose), "growx 0, gaptop 10");
        resize();
    }

    // ---------- Откуда аккаунт ----------

    private void choose() {
        root.removeAll();
        root.add(Ui.title(t("Откуда твой аккаунт?")), "gapbottom 10");
        way(BlockArt.GRASS, "Microsoft", t("Купленная игра, как в Prism и CurseForge"), this::microsoft);
        way(BlockArt.DIAMOND, "TLauncher", t("Твой ник и скин оттуда, пароль не нужен"), this::tlauncher);
        way(BlockArt.PUMPKIN, "Legacy Launcher", t("Через Ely.by, Microsoft или просто по нику"), this::legacy);
        way(BlockArt.COPPER, "Ely.by", t("Свой скин и вход на серверы с Ely.by"), this::ely);
        way(BlockArt.CHERRY, "LittleSkin", t("Аккаунт из HMCL, PCL и похожих лаунчеров"), () -> server(Yggdrasil.LITTLE));
        way(BlockArt.OBSIDIAN, t("Другой сервер входа"), t("Если тебе дали его адрес"), this::address);

        root.add(Ui.title(t("Или просто ник")), "gaptop 14");
        root.add(Ui.text(t("Для одиночной игры и серверов без проверки лицензии. Подойдёт ник из любого лаунчера, где входят без пароля."), Theme.muted), "wmin 0, gaptop 4, gapbottom 10");
        nick(false);
        if (Account.active() != null) root.add(Ui.button(t("Назад"), "back", this::fill), "growx 0, gaptop 14");
        resize();
    }

    private void way(BlockArt art, String title, String about, Runnable open) {
        root.add(new Way(art, title, about, open), "gapbottom 6");
    }

    /** Строка, на которую можно нажать: откуда аккаунт и что он даёт. */
    private static final class Way extends JButton {
        Way(BlockArt art, String title, String about, Runnable open) {
            setLayout(new net.miginfocom.swing.MigLayout("insets 8 12 8 10, gap 0", "[32!]12[grow,fill]8[16!]", "[]1[]"));
            setContentAreaFilled(false);
            setBorder(null);
            setOpaque(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            add(new JLabel(art.icon(32)), "spany 2");
            add(Ui.label(title, Theme.bold(14f), Theme.text), "wmin 0");
            add(new JLabel(Theme.icon("next", 16, Theme.muted)), "spany 2, wrap");
            add(Ui.muted(about), "wmin 0");
            setToolTipText(null);
            getAccessibleContext().setAccessibleName(title + ". " + about);
            addActionListener(e -> open.run());
        }

        @Override public Dimension getPreferredSize() {
            return getLayout().preferredLayoutSize(this);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            Ui.plate(g2, this, Theme.raised, 14, getModel().isRollover());
            if (Ui.ring(this)) {
                g2.setColor(Theme.accent);
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 15, 15);
            }
            g2.dispose();
        }
    }

    /** Поле для ника и кнопка рядом. tlauncher: за скином сходить в TLauncher. */
    private void nick(boolean tlauncher) {
        JPanel line = Ui.panel("insets 0", "[grow,fill]8[]", "");
        JTextField nick = Ui.field("", t("Ник латиницей"));
        Ui.Btn go = tlauncher ? Ui.main(t("Войти"), null, null) : Ui.button(t("Добавить"), "plus", null);
        Runnable add = () -> {
            String n = nick.getText().strip();
            if (!Account.validName(n)) {
                error(t("В нике может быть от 3 до 16 знаков: латинские буквы, цифры и подчёркивание."));
                return;
            }
            if (!tlauncher) {
                welcome(Account.offline(n), t("Профиль {0} добавлен", n));
                return;
            }
            Job job = login = new Job();
            lock(true, go, nick);
            Ui.bg(() -> Account.tlauncher(n), a -> {
                if (job.isCancelled()) return;
                Images.forget(a.skinUrl);
                welcome(a, a.skinUrl == null ? t("{0} добавлен. Скина с этим ником в TLauncher нет, его можно надеть здесь", a.name) : t("Вход выполнен: {0}", a.name));
            }, t -> {
                if (job.isCancelled()) return;
                lock(false, go, nick);
                error(t("TLauncher сейчас не отвечает. {0}", Ui.reason(t)));
            });
        };
        nick.addActionListener(e -> add.run());
        go.addActionListener(e -> add.run());
        line.add(nick, "h 34!");
        line.add(go);
        root.add(line);
        if (tlauncher) SwingUtilities.invokeLater(nick::requestFocusInWindow);
    }

    private void tlauncher() {
        root.removeAll();
        root.add(Ui.title(t("Вход через {0}", "TLauncher")));
        root.add(Ui.text(t("В игре аккаунт TLauncher даёт ник и скин, а они и так видны всем. Поэтому пароль лаунчер не спрашивает: впиши свой ник, и скин найдётся сам."), Theme.muted), "wmin 0, gaptop 4, gapbottom 14");
        nick(true);
        root.add(Ui.button(t("Назад"), "back", this::cancel), "growx 0, gaptop 14");
        resize();
    }

    private void legacy() {
        root.removeAll();
        root.add(Ui.title(t("Вход через {0}", "Legacy Launcher")));
        root.add(Ui.text(t("В Legacy Launcher входят одним из трёх способов. Выбери свой: логин и пароль те же."), Theme.muted), "wmin 0, gaptop 4, gapbottom 12");
        way(BlockArt.COPPER, "Ely.by", t("Ник или почта и пароль"), this::ely);
        way(BlockArt.GRASS, "Microsoft", t("Купленная игра"), this::microsoft);
        root.add(Ui.title(t("Или просто ник")), "gaptop 14, gapbottom 8");
        nick(false);
        root.add(Ui.button(t("Назад"), "back", this::choose), "growx 0, gaptop 14");
        resize();
    }

    /** Прерывает то, что сейчас идёт, и возвращает к выбору. */
    private void cancel() {
        if (login != null) login.cancel();
        choose();
    }

    // ---------- Сервер входа ----------

    private void address() {
        root.removeAll();
        root.add(Ui.title(t("Другой сервер входа")));
        root.add(Ui.text(t("Некоторые серверы и лаунчеры держат свои аккаунты. Впиши адрес, который тебе дали: подойдёт и просто адрес сайта."), Theme.muted), "wmin 0, gaptop 4, gapbottom 14");
        JPanel line = Ui.panel("insets 0", "[grow,fill]8[]", "");
        JTextField at = Ui.field("", "auth.example.com");
        Ui.Btn find = Ui.main(t("Найти"), null, null);
        Runnable go = () -> {
            if (!at.getText().isBlank()) server(at.getText());
        };
        at.addActionListener(e -> go.run());
        find.addActionListener(e -> go.run());
        line.add(at, "h 34!");
        line.add(find);
        root.add(line);
        root.add(Ui.button(t("Назад"), "back", this::choose), "growx 0, gaptop 14");
        resize();
        at.requestFocusInWindow();
    }

    private void server(String address) {
        Job job = login = new Job();
        waiting(t("Ищу сервер входа…"));
        Ui.bg(() -> Yggdrasil.find(address), s -> {
            if (job.isCancelled()) return;
            String host = java.net.URI.create(s.api()).getHost();
            // Сайт Ely.by тоже называет себя таким сервером, но у своего входа через него есть код из приложения
            if (host.equals("ely.by") || host.endsWith(".ely.by")) {
                ely();
                return;
            }
            this.<Yggdrasil.Session>form(s.name(), t("Пароль уходит только на {0}, лаунчер его не сохраняет.", host), s.nicks() ? t("Ник или почта") : t("Почта"), s.register(),
                    (user, secret, key) -> Yggdrasil.login(s, user, secret), x -> {
                        if (x.needsChoice()) persons(s, x);
                        else enter(x, null);
                    });
        }, t -> {
            if (job.isCancelled()) return;
            if (address.equals(Yggdrasil.LITTLE)) choose();
            else address();
            error(Ui.reason(t));
        });
    }

    private void persons(Yggdrasil.Server s, Yggdrasil.Session x) {
        root.removeAll();
        root.add(Ui.title(t("Кем играть?")));
        root.add(Ui.text(t("В этом аккаунте {0} несколько персонажей.", s.name()), Theme.muted), "wmin 0, gaptop 4, gapbottom 12");
        JPanel all = Ui.panel("insets 0, wrap, gap 0", "[grow,fill]", "");
        for (Yggdrasil.Profile p : x.profiles) all.add(Ui.button(p.name(), null, () -> enter(x, p)), "gapbottom 6");
        root.add(x.profiles.size() > 6 ? Ui.scroll(all) : all, x.profiles.size() > 6 ? "h 260!" : "");
        root.add(Ui.button(t("Назад"), "back", this::choose), "growx 0, gaptop 8");
        resize();
    }

    private void enter(Yggdrasil.Session x, Yggdrasil.Profile p) {
        Job job = login = new Job();
        waiting(t("Вхожу…"));
        Ui.bg(() -> p == null ? x.account() : x.account(p), a -> {
            if (!job.isCancelled()) welcome(a);
        }, t -> {
            if (job.isCancelled()) return;
            choose();
            error(Ui.reason(t));
        });
    }

    private void welcome(Account a) {
        welcome(a, t("Вход выполнен: {0}", a.name));
    }

    /** Запоминает профиль и закрывает окно: больше в нём делать нечего. */
    private void welcome(Account a, String text) {
        try {
            Account.put(a);
        } catch (IOException e) {
            error(t("Не сохранилось. {0}", Ui.reason(e)));
            fill();
            return;
        }
        dispose();
        win.toast(text, false);
    }

    private void resize() {
        Ui.fit(this);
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
            choose();
            error(Ui.reason(t));
        });
    }

    private void waiting(String s) {
        root.removeAll();
        root.add(Ui.text(s, Theme.text), "wmin 0, gapbottom 14");
        root.add(Ui.button(t("Отмена"), null, this::cancel), "growx 0");
        resize();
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
        b.add(Ui.button(t("Отмена"), null, this::cancel));
        root.add(b, "gaptop 14");
        root.add(Ui.text(t("{0}\nОкно само закроется, когда вход завершится.", c.url()), Theme.muted), "wmin 0, gaptop 12");
        resize();
        Ui.bg(() -> Microsoft.finish(c, job), a -> {
            if (!job.isCancelled()) welcome(a);
        }, t -> {
            if (t instanceof CancellationException || job.isCancelled()) return;
            choose();
            error(Ui.reason(t));
        });
    }

    private void ely() {
        form("Ely.by", t("Пароль уходит только на {0}, лаунчер его не сохраняет.", "Ely.by"), t("Ник или почта"), ElyBy.REGISTER, ElyBy::login, this::welcome);
    }

    /** Один вход с паролем. code равен null, пока его не спросили. */
    private interface Login<T> {
        T go(String user, String password, String code) throws Exception;
    }

    private <T> void form(String place, String about, String who, String register, Login<T> way, Consumer<T> done) {
        root.removeAll();
        root.add(Ui.title(t("Вход через {0}", place)), "wmin 0");
        root.add(Ui.text(about, Theme.muted), "wmin 0, gaptop 4, gapbottom 14");
        JTextField name = Ui.field("", who);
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
            Ui.bg(() -> way.go(user, secret, key), r -> {
                if (!job.isCancelled()) done.accept(r);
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
        b.add(Ui.button(t("Назад"), null, this::cancel));
        if (register != null) b.add(Ui.button(t("Создать аккаунт"), "external", () -> Ui.browse(register)));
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
        b.add(Ui.button(t("Назад"), null, this::cancel));
        root.add(b, "gaptop 14");
        resize();
    }
}
