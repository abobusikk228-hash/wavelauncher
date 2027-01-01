package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/** Проверка на вирусы что-то нашла: человек видит, что именно, и решает. */
final class GuardDialog extends JDialog {
    /** NEW: файл ещё не в сборке. PLAY: перед запуском игры. CHECK: человек сам попросил проверить. */
    enum When {NEW, PLAY, CHECK}

    enum Answer {NO, TRUST, REMOVE}

    private static final int WIDTH = 560;
    private Answer answer = Answer.NO;

    private GuardDialog(Window owner, When when, List<Guard.Report> bad) {
        super(owner, t("Проверка на вирусы"), ModalityType.APPLICATION_MODAL);
        boolean virus = bad.stream().anyMatch(Guard.Report::virus), one = bad.size() == 1;
        JPanel p = Ui.panel("insets 20 0 18 0, wrap, gap 0", "[" + WIDTH + "!,fill]", "");
        p.add(Ui.label(virus ? t("Похоже на вирус") : one ? t("Этот файл подозрительный") : t("Эти файлы подозрительные"), Theme.bold(17f), virus ? Theme.danger : Theme.text), "gapx 20 20");
        p.add(text(virus ? when == When.NEW ? t("Лаунчер ничего не поставил и не запускал.")
                        : t("Если игра с этим уже запускалась, проверь компьютер антивирусом и смени пароли от почты, Discord и Minecraft.")
                : t("Честные файлы тоже бывают такими. Доверяй, только если знаешь автора."), Theme.muted, WIDTH - 40), "gapx 20 20, gaptop 6, gapbottom 14");
        Ui.Column rows = new Ui.Column("insets 0 20 4 9, gap 6, wrap") {
            @Override public Dimension getPreferredScrollableViewportSize() {
                Dimension d = getPreferredSize();
                return new Dimension(d.width, Math.min(d.height, 380));
            }
        };
        for (Guard.Report r : bad) rows.add(row(r));
        p.add(Ui.scroll(rows, Theme.surface), "w 10, hmin 60");

        JPanel foot = Ui.panel("insets 0 20 0 20", "push[]8[]8[]", "");
        if (when != When.NEW) foot.add(Ui.button(when == When.PLAY ? t("Отмена") : t("Закрыть"), null, this::dispose));
        // С найденным вирусом выбор один
        if (!virus) foot.add(Ui.button(when == When.NEW ? t("Всё равно поставить") : when == When.PLAY ? t("Оставить и играть") : t("Оставить"), null, () -> close(Answer.TRUST)));
        Ui.Btn main = when == When.NEW ? Ui.main(virus ? t("Понятно") : t("Не ставить"), null, this::dispose)
                : Ui.main(when == When.PLAY ? t("Удалить и играть") : t("Удалить"), "trash", () -> close(Answer.REMOVE));
        foot.add(main);
        p.add(foot, "gaptop 16");
        setContentPane(SetupTab.wrap(p));
        getRootPane().setDefaultButton(main);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent e) {
                main.requestFocusInWindow();
            }
        });
        Ui.onEscape(this);
        setResizable(false);
        Ui.fit(this);
        setLocationRelativeTo(owner);
    }

    private void close(Answer a) {
        answer = a;
        dispose();
    }

    private static JComponent row(Guard.Report r) {
        int width = WIDTH - 82;
        Ui.Card c = new Ui.Card("insets 12 14 12 14, gap 0, wrap", "[grow,fill]", "");
        c.fill = Theme.mix(Theme.surface, r.virus() ? Theme.danger : Theme.warn, .14);
        c.add(text(r.name(), Theme.text, width), "w " + width + "!");
        for (Scanner.Finding f : r.findings()) {
            c.add(text(f.text(), f.level() == Scanner.Level.VIRUS ? Theme.danger : Theme.warn, width), "w " + width + "!, gaptop 6");
            if (!f.where().isEmpty()) c.add(text(t("Видно по {0}", shorter(f.where())), Theme.muted, width), "w " + width + "!, gaptop 1");
        }
        if (!r.sha1().isEmpty()) c.add(Ui.button(t("Что скажут другие антивирусы"), "external", () -> Ui.browse("https://www.virustotal.com/gui/file/" + r.sha1())), "growx 0, gaptop 10");
        return c;
    }

    private static String shorter(String s) {
        return s.length() > 110 ? "…" + s.substring(s.length() - 108) : s;
    }

    private static JTextArea text(String s, Color color, int width) {
        JTextArea t = Ui.text(s, color);
        t.setSize(width, Short.MAX_VALUE);
        return t;
    }

    static Answer ask(Window owner, When when, List<Guard.Report> bad) {
        GuardDialog d = new GuardDialog(owner, when, bad);
        d.setVisible(true);
        return d.answer;
    }

    /** Вопрос из фоновой работы: она ждёт, пока человек ответит. */
    static Predicate<List<Guard.Report>> judge(Window owner) {
        return bad -> {
            AtomicReference<Answer> r = new AtomicReference<>(Answer.NO);
            try {
                SwingUtilities.invokeAndWait(() -> r.set(ask(owner, When.NEW, bad)));
            } catch (InterruptedException | java.lang.reflect.InvocationTargetException e) {
                return false;
            }
            return r.get() == Answer.TRUST;
        };
    }
}
