package wave.ui;

import static wave.core.Lang.*;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.io.IOException;

/** Зайти к другу: код превращается в такую же сборку, как у него. */
final class JoinDialog extends JDialog {
    private final MainWindow win;
    private final JPanel root = Ui.panel("insets 20, wrap, gap 0, hidemode 3", "[520!,fill]", "");
    private final JTextArea code = new JTextArea(4, 10);
    private final JPanel found = Ui.panel("insets 0, wrap, gap 0", "[grow,fill]", "");
    private final Ui.Btn go = Ui.main(t("Поставить"), "download", this::join);
    private Invite invite;
    /** Сборка, которая уже появилась по приглашению от этого друга. */
    private Instance old;
    /** Что с миром друга; null, пока неизвестно. */
    private Tunnel.World world;
    private int request;

    JoinDialog(MainWindow win) {
        super(win.frame, t("Зайти к другу"), true);
        this.win = win;
        root.add(Ui.text(t("Вставь сюда приглашение от друга, можно всё сообщение целиком."), Theme.muted), "wmin 0, gapbottom 10");
        code.setLineWrap(true);
        code.setFont(Theme.mono(12f));
        code.setForeground(Theme.text);
        code.setBackground(Theme.field);
        code.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        code.getAccessibleContext().setAccessibleName(t("Код приглашения"));
        JScrollPane box = new JScrollPane(code);
        box.setBorder(null);
        root.add(box, "h 104!");
        root.add(found, "gaptop 12");
        JPanel foot = Ui.panel("insets 0", "[]push[]8[]", "");
        foot.add(Ui.button(t("Вставить"), "copy", () -> {
            String s = clipboard();
            if (s != null) paste(s);
        }));
        foot.add(Ui.button(t("Отмена"), null, this::dispose));
        foot.add(go);
        root.add(foot, "gaptop 16");
        setContentPane(SetupTab.wrap(root));
        Ui.onEscape(this);
        String s = clipboard();
        if (Invite.in(s)) {
            paste(s);
            // Приглашение уже на месте: остаётся нажать Enter
            addWindowListener(new java.awt.event.WindowAdapter() {
                @Override public void windowOpened(java.awt.event.WindowEvent e) {
                    go.requestFocusInWindow();
                }
            });
        }
        code.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void changed() {
                SwingUtilities.invokeLater(JoinDialog.this::read);
            }

            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }
        });
        getRootPane().setDefaultButton(go);
        read();
        setResizable(false);
        setLocationRelativeTo(win.frame);
    }

    private void paste(String s) {
        code.setText(s);
        code.setCaretPosition(0);
    }

    private static String clipboard() {
        try {
            return (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
        } catch (Exception e) {
            return null; // в буфере не текст или его занял кто-то другой
        }
    }

    private void read() {
        found.removeAll();
        invite = null;
        old = null;
        world = null;
        request++;
        if (!code.getText().isBlank()) try {
            invite = Invite.read(code.getText());
            old = win.instances().stream().filter(i -> invite.id.equals(i.joined)).findFirst().orElse(null);
            found.add(card(), "wmin 0");
            if (invite.world) look();
        } catch (IOException e) {
            found.add(Ui.text(Ui.reason(e), Theme.danger), "wmin 0");
        }
        label();
        Ui.fit(this);
    }

    private void label() {
        go.setEnabled(invite != null && world != Tunnel.World.GONE);
        go.setText(old != null ? t("Обновить и играть") : invite != null && !now() ? t("Поставить") : t("Поставить и играть"));
    }

    /** Открыт ли мир прямо сейчас. */
    private void look() {
        int mine = request;
        Ui.bg(() -> Tunnel.look(invite.server), w -> {
            if (mine != request) return;
            // Друг может открыть или закрыть мир в любую минуту, поэтому, пока окно открыто, спрашиваем снова
            if (w != Tunnel.World.GONE) {
                Timer again = new Timer(4_000, x -> {
                    if (mine == request && isShowing()) look();
                });
                again.setRepeats(false);
                again.start();
            }
            if (w == world) return;
            world = w;
            found.removeAll();
            found.add(card(), "wmin 0");
            label();
            Ui.fit(this);
        }, e -> {
            // Узнать не вышло, но зайти может и получиться
        });
    }

    /** Можно ли запускать игру сразу: без файлов, которых нет в коде, на сервер всё равно не пустят. */
    private boolean now() {
        return invite.missing.isEmpty();
    }

    private JComponent card() {
        Ui.Card c = new Ui.Card("insets 12 14 12 14, gap 0", "[48!]14[grow,fill]", "");
        c.fill = Theme.raised;
        c.add(new JLabel(BlockArt.of(invite.icon).icon(48)), "spany 3, top");
        c.add(Ui.label(invite.name, Theme.bold(15f), Theme.text), "wmin 0, wrap");
        int mods = invite.count(Content.Kind.MODS);
        c.add(Ui.muted(invite.versionTitle() + (mods > 0 ? ", " + plural(mods, "мод|мода|модов") : "")), "wmin 0, wrap");
        c.add(Ui.muted(invite.world ? t("Зовёт к себе в мир") : invite.server.isEmpty() ? t("Сервер в коде не указан") : t("Сервер: {0}", invite.server)), "wmin 0, wrap");
        if (world != null) c.add(Ui.text(switch (world) {
            case OPEN -> t("Мир уже открыт, можно заходить.");
            case CLOSED -> t("Друг ещё не открыл мир. Ставь сборку, он как раз успеет.");
            case GONE -> t("Этот код уже не работает: он живёт, пока у друга открыт лаунчер. Попроси у него новый.");
        }, world == Tunnel.World.GONE ? Theme.danger : Theme.text), "skip, wmin 0, gaptop 8, wrap");
        if (old != null) c.add(Ui.text(t("У тебя уже есть «{0}» от этого друга. Моды станут такими же, как у него сейчас, миры и настройки останутся.", old.name), Theme.text), "skip, wmin 0, gaptop 8, wrap");
        if (!invite.missing.isEmpty()) c.add(Ui.text(t("Попроси у друга файлы, которых нет на Modrinth: {0}", names(invite.missing)), Theme.warn), "skip, wmin 0, gaptop 8, wrap");
        return c;
    }

    static String names(java.util.List<String> l) {
        int n = Math.min(5, l.size());
        return String.join(", ", l.subList(0, n)) + (l.size() > n ? " " + t("и ещё {0}", l.size() - n) : "");
    }

    private void join() {
        if (invite == null) return;
        Invite v = invite;
        Instance was = old;
        if (was != null && (win.session(was).job != null || win.session(was).running())) {
            win.toast(t("Сначала закрой игру этой сборки"), true);
            dispose();
            return;
        }
        dispose();
        java.util.function.Consumer<Invite.Joined> done = j -> {
            win.reload(j.instance());
            java.util.List<String> ask = j.instance().asked();
            if (!ask.isEmpty()) {
                win.toast(t("Сборка готова. Осталось получить от друга: {0}", names(ask)), false);
                return;
            }
            if (j.lost() > 0) win.toast(t("Части модов на Modrinth уже нет: {0}. Без них сервер может не пустить", j.lost()), true);
            if (v.world) enter(j.instance(), v.server);
            else win.play(j.instance(), GameLauncher.Target.MENU, false);
        };
        if (was != null) win.busy(was, t("Обновляю сборку друга"), false, job -> v.join(was, job), done);
        else win.task(t("Ставлю «{0}»", v.name), job -> v.join(null, job), done);
    }

    /** Пока ставились моды, друг мог закрыть лаунчер: тогда запускать игру незачем. */
    private void enter(Instance in, String server) {
        Ui.bg(() -> Tunnel.look(server), w -> {
            if (w == Tunnel.World.GONE) win.toast(t("Сборка готова, но друг уже закрыл лаунчер. Попроси у него новый код"), true);
            else {
                if (w == Tunnel.World.CLOSED) win.toast(t("Друг ещё не открыл мир. Если игра не пустит, зайди через «Сетевую игру»: там есть «Мир друга»"), false);
                win.play(in, new GameLauncher.Target(null, server), false);
            }
        }, e -> win.play(in, new GameLauncher.Target(null, server), false));
    }
}
