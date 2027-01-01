package wave.ui;

import static wave.core.Lang.*;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** Позвать друга: код, по которому у него появится такая же сборка и игра сразу зайдёт к тебе в мир или на сервер. */
final class InviteDialog extends JDialog {
    private final MainWindow win;
    private final Instance in;
    private final JPanel root = Ui.panel("insets 20, wrap, gap 0, hidemode 3", "[560!,fill]", "");
    private final Ui.Segments<Boolean> where = new Ui.Segments<>(w -> update());
    private final JPanel server = Ui.panel("insets 0, wrap, gap 0", "[grow,fill]", ""), world = Ui.panel("insets 0, wrap, gap 0, hidemode 3", "[grow,fill]", "");
    private final JTextField address;
    private final JTextArea about = Ui.text("", Theme.muted), hint = Ui.text("", Theme.muted), open = Ui.text("", Theme.text), state = Ui.text("", Theme.muted), code = new JTextArea(4, 10);
    private final JPanel rest = Ui.panel("insets 0, wrap, gap 0", "[grow,fill]", "");
    private final Ui.Btn all = Ui.main(t("Скопировать приглашение"), "copy", () -> copy(true)), only = Ui.button(t("Только код"), null, () -> copy(false));
    private Invite invite;
    /** В мир этой версии через узел не зайти. */
    private boolean old;
    /** Идёт разговор с узлом. */
    private boolean asking;

    InviteDialog(MainWindow win, Instance in) {
        super(win.frame, t("Позвать друга в «{0}»", in.name), true);
        this.win = win;
        this.in = in;
        List<Servers.Server> known = Servers.list(in).stream().filter(s -> !s.address().equalsIgnoreCase(in.friendServer)).toList();
        String last = Servers.clean(in.inviteServer), now = last.isEmpty() ? Servers.clean(in.server) : last;
        address = Ui.field(!now.isEmpty() ? now : known.isEmpty() ? "" : known.get(0).address(), t("Например, play.example.com"));
        where.option(true, t("Ко мне в мир")).option(false, t("На сервер"));
        where.set(win.session(in).tunnel != null || now.isEmpty(), false);
        root.add(where, "growx 0, gapbottom 14");
        root.add(about, "wmin 0, gapbottom 14");

        server.add(Ui.label(t("Адрес сервера"), Theme.bold(13f), Theme.text), "gapbottom 6");
        JPanel line = Ui.panel("insets 0", known.isEmpty() ? "[grow,fill]" : "[grow,fill]8[]", "");
        address.getAccessibleContext().setAccessibleName(t("Адрес сервера"));
        line.add(address, "h 34!, wmin 0");
        if (!known.isEmpty()) {
            Ui.Btn[] list = new Ui.Btn[1];
            list[0] = Ui.button(t("Из игры"), "down", () -> {
                JPopupMenu m = new JPopupMenu();
                for (Servers.Server s : known) {
                    JMenuItem i = new JMenuItem(s.name().equals(s.address()) ? s.name() : s.name() + ", " + s.address());
                    i.addActionListener(e -> address.setText(s.address()));
                    m.add(i);
                }
                m.show(list[0], 0, list[0].getHeight() + 2);
            });
            line.add(list[0]);
        }
        server.add(line);
        server.add(hint, "wmin 0, gaptop 6");
        code.setEditable(false);
        code.setLineWrap(true);
        code.setFont(Theme.mono(12f));
        code.setForeground(Theme.text);
        code.setBackground(Theme.field);
        code.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        code.getAccessibleContext().setAccessibleName(t("Код приглашения"));
        JScrollPane box = new JScrollPane(code);
        box.setBorder(null);
        server.add(box, "gaptop 14, h 104!");
        root.add(server);

        JPanel steps = Ui.panel("insets 0, wrap 2, gapy 10", "[26!]12[grow,fill]", "");
        step(steps, 1, Ui.text(t("Скопируй приглашение и отправь другу. У него появится такая же сборка, и игра сама зайдёт к тебе."), Theme.text));
        step(steps, 2, Ui.text(t("Нажми «Играть»."), Theme.text));
        step(steps, 3, open);
        world.add(steps);
        world.add(state, "wmin 0, gaptop 12");
        root.add(world);

        JPanel foot = Ui.panel("insets 0", "[]8[]push[]", "");
        foot.add(all);
        foot.add(only);
        foot.add(Ui.button(t("Закрыть"), null, this::dispose));
        root.add(rest, "gaptop 14");
        root.add(foot, "gaptop 16");
        setContentPane(SetupTab.wrap(root));
        Ui.onEscape(this);
        Ui.typed(address, 150, this::update);
        getRootPane().setDefaultButton(all);
        words(new GameWords.Steps(List.of("…", "…"), false));
        read();
        Ui.bg(() -> GameWords.openWorld(in), this::words, Throwable::printStackTrace);
        Ui.bg(() -> !Tunnel.able(in.mc), x -> {
            old = x;
            update();
        }, Throwable::printStackTrace);
        setResizable(false);
        setLocationRelativeTo(win.frame);
    }

    private static void step(JPanel to, int number, JTextArea text) {
        JLabel n = new JLabel(String.valueOf(number), SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                Theme.smooth(g2);
                g2.setColor(Theme.mix(Theme.raised, Theme.accent, .3));
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        n.setFont(Theme.bold(13f));
        n.setForeground(Theme.text);
        to.add(n, "w 26!, h 26!, top");
        to.add(text, "wmin 0, aligny center");
    }

    private void words(GameWords.Steps s) {
        open.setText(ShareBar.steps(s));
        Ui.fit(this);
    }

    private void read() {
        rest.removeAll();
        invite = null;
        update();
        code.setText(t("Ищу моды на Modrinth"));
        Ui.bg(() -> Invite.of(in, new Job()), i -> {
            invite = i;
            contents();
            update();
            // Окно стало выше: на небольшом экране кнопки могли уйти за край
            setLocationRelativeTo(win.frame);
        }, e -> {
            code.setText("");
            rest.add(Ui.text(t("Код не получился: лаунчер не узнал, какие моды есть на Modrinth. {0}", Ui.reason(e)), Theme.danger), "wmin 0, gapbottom 8");
            rest.add(Ui.button(t("Попробовать ещё раз"), "refresh", this::read), "growx 0");
            Ui.fit(this);
        });
    }

    /** Что войдёт в код, а что друг должен получить отдельно. */
    private void contents() {
        StringBuilder what = new StringBuilder(invite.versionTitle());
        for (Content.Kind k : Content.Kind.values()) {
            int n = invite.count(k);
            if (n > 0) what.append(", ").append(switch (k) {
                case MODS -> plural(n, "мод|мода|модов");
                case RESOURCE_PACKS -> plural(n, "ресурспак|ресурспака|ресурспаков");
                case SHADERS -> plural(n, "шейдер|шейдера|шейдеров");
            });
        }
        rest.add(Ui.text(t("В коде: {0}. Настройки модов и миры остаются у тебя.", what), Theme.muted), "wmin 0");
        if (invite.missing.isEmpty()) return;
        Ui.Card c = new Ui.Card("insets 12 14 12 14, wrap, gap 0", "[grow,fill]", "[]");
        c.fill = Theme.mix(Theme.raised, Theme.warn, .14);
        c.add(Ui.text(t("Этих файлов нет на Modrinth, поэтому в код они не вошли. Отправь их другу сам, он перетащит их в окно лаунчера:"), Theme.text), "wmin 0, gapbottom 8");
        int show = Math.min(6, invite.missing.size());
        for (String n : invite.missing.subList(0, show)) c.add(Ui.label(n, Theme.mono(12f), Theme.text), "wmin 0");
        if (invite.missing.size() > show) c.add(Ui.muted(t("и ещё {0}", invite.missing.size() - show)));
        c.add(Ui.button(t("Открыть папку сборки"), "folder", () -> Ui.open(in.game())), "growx 0, gaptop 10");
        rest.add(c, "wmin 0, gaptop 12");
    }

    private void update() {
        boolean mine = where.value();
        server.setVisible(!mine);
        world.setVisible(mine);
        about.setText(mine ? t("Друг зайдёт прямо в твой мир, как на сервер. Ни хостинг, ни Radmin VPN для этого не нужны: связь идёт через бесплатную службу e4mc.")
                : t("Друг вставит приглашение в Wavelauncher, и у него появится такая же сборка: версия игры, загрузчик и моды. Потом игра сама зайдёт на твой сервер."));
        String typed = address.getText().strip(), good = Servers.clean(typed);
        boolean wrong = !typed.isEmpty() && good.isEmpty(), home = Servers.home(good);
        if (mine) {
            if (!asking && state.getForeground() != Theme.danger) state.setText(old ? t("В мир на Minecraft {0} так не зайти: это работает с версии 1.7.6. Для старых версий нужен сервер.", in.mc)
                    : t("Код работает, пока у тебя открыт лаунчер. Зайти сможет любой, у кого он есть, поэтому отправляй его только друзьям."));
        } else {
            hint.setText(wrong ? t("Это не похоже на адрес сервера.")
                    : home ? t("Это адрес домашней сети. Друг зайдёт, только если он в той же сети, что и ты, например через Radmin VPN.")
                    : good.isEmpty() ? t("Без адреса у друга появится только сборка. Сервер он впишет сам.") : t("Сюда игра друга зайдёт сразу после запуска."));
            hint.setForeground(wrong || home ? Theme.warn : Theme.muted);
            if (invite != null) {
                invite = invite.to(good);
                code.setText(invite.code());
                code.setCaretPosition(0);
            }
        }
        boolean can = invite != null && !asking && (mine ? !old : !wrong);
        all.setEnabled(can);
        only.setEnabled(can);
        where.setEnabled(!asking);
        Ui.fit(this);
    }

    /** Сообщение целиком: его можно вставить в лаунчер как есть. */
    static String message(Invite i) {
        return t("Заходи ко мне в Minecraft! Скачай Wavelauncher: {0}\nНажми там «Зайти к другу по коду» и вставь это сообщение целиком.\n\n{1}", "https://github.com/" + App.REPOSITORY + "/releases/latest", i.code());
    }

    private void copy(boolean message) {
        if (where.value()) {
            copyWorld(message);
            return;
        }
        Ui.copy(message ? message(invite) : invite.code());
        in.inviteServer = invite.server.isEmpty() ? null : invite.server;
        try {
            in.save();
        } catch (java.io.IOException e) {
            // в следующий раз адрес придётся вписать снова
        }
        done(message);
    }

    /** Сначала адрес у узла, потом код с ним. */
    private void copyWorld(boolean message) {
        boolean first = win.session(in).tunnel == null;
        Tunnel tunnel = win.share(in);
        asking = true;
        state.setForeground(Theme.muted);
        state.setText(t("Получаю адрес для друга…"));
        update();
        Ui.bg(() -> tunnel.await(new Job(), 25), at -> {
            asking = false;
            if (!isDisplayable()) {
                // Окно закрыли, не дождавшись кода: звать передумали
                if (first) win.unshare(in);
                return;
            }
            Invite to = invite.to(at, true);
            Ui.copy(message ? message(to) : to.code());
            tunnel.sent();
            done(message);
        }, e -> {
            asking = false;
            if (first) win.unshare(in);
            state.setForeground(Theme.danger);
            state.setText(Ui.reason(e));
            update();
        });
    }

    private void done(boolean message) {
        dispose();
        win.toast(message ? t("Приглашение скопировано. Отправь его другу") : t("Код скопирован. Отправь его другу"), false);
    }
}
