package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.CancellationException;
import javax.swing.Timer;

/** Показывает, что отнимает кадры у этой сборки, и убирает выбранное одной кнопкой. */
final class BoostDialog extends JDialog {
    /** soft и hard: что станет с картинкой, словами. */
    private record Found(Boost.Plan plan, String soft, String hard) {}

    private static final int WIDTH = 600, TEXT = WIDTH - 40 - 32 - 52;
    private final MainWindow win;
    private final Instance in;
    private final JPanel rows = Ui.panel("insets 0, gap 8, wrap", "[grow,fill]", "");
    private final JPanel state = Ui.panel("insets 0, hidemode 3", "[grow,fill]12[]", "[]");
    private final JTextArea intro = lines("", Theme.muted, WIDTH - 40);
    private final Ui.Btn go;
    private final Set<Boost.Step> chosen = EnumSet.noneOf(Boost.Step.class);
    private Boost.Look look = Boost.Look.SOFT;
    private Boost.Plan plan;
    private Job job;
    private Timer timer;

    BoostDialog(MainWindow win, Instance in) {
        super(win.frame, t("Ускорить игру"), true);
        this.win = win;
        this.in = in;
        JPanel p = Ui.panel("insets 20 20 18 8, wrap, gap 0, hidemode 3", "[" + (WIDTH - 40) + "!,fill]", "[]6[]");
        p.add(Ui.label(t("Ускорить «{0}»", in.name), Theme.bold(17f), Theme.text), "wmin 0");
        intro.setText(t("Вот что отнимает у игры кадры. Лаунчер уберёт то, что ты оставишь включённым. Потом всё можно вернуть."));
        intro.setVisible(false);
        p.add(intro, "w " + (WIDTH - 40) + "!");
        p.add(rows, "gaptop 14");
        p.add(state, "gaptop 12");
        JPanel foot = Ui.panel("insets 0", "", "[]");
        if (Boost.canUndo(in)) foot.add(Ui.button(t("Вернуть как было"), "refresh", this::undo));
        foot.add(new JLabel(), "pushx");
        foot.add(Ui.button(t("Закрыть"), null, this::dispose));
        go = Ui.main(t("Ускорить"), "bolt", this::apply);
        foot.add(go);
        p.add(foot, "gaptop 16");
        // На низком экране строки прокручиваются
        setContentPane(SetupTab.wrap(Ui.scroll(p)));
        setResizable(false);
        Ui.onEscape(this);
        getRootPane().setDefaultButton(go);
        look();
        Ui.fit(this);
        setLocationRelativeTo(win.frame);
    }

    @Override public void dispose() {
        if (job != null) job.cancel();
        if (timer != null) timer.stop();
        super.dispose();
    }

    private static JTextArea lines(String s, Color color, int width) {
        JTextArea t = Ui.text(s, color);
        t.setSize(width, Short.MAX_VALUE);
        return t;
    }

    // ---------- Что мешает ----------

    private void look() {
        job = new Job();
        Job mine = job;
        busy(t("Смотрю, что мешает игре"));
        Ui.bg(() -> new Found(Boost.plan(in, mine), Boost.words(in, Boost.Look.SOFT), Boost.words(in, Boost.Look.HARD)), f -> {
            if (mine.isCancelled()) return;
            quiet();
            show(f);
        }, t -> failed(t, t("Посмотреть сборку не вышло. {0}", Ui.reason(t)), this::look));
    }

    private void show(Found f) {
        plan = f.plan;
        rows.removeAll();
        chosen.clear();
        boolean vanilla = in.loader() == Loader.VANILLA;
        if (!plan.picks().isEmpty()) row(Boost.Step.MODS, t("Моды ускорения"), String.join(", ", plan.mods()) + ". " + t("Мир выглядит так же, но рисуется быстрее.")
                + (plan.loader() != null ? " " + t("Вместе с ними встанет {0}, миры и настройки останутся.", plan.loader().title) : ""), null);
        else if (plan.trouble() != null) note("x", t("Моды ускорения сейчас не поставить. {0}", plan.trouble()), Theme.danger);
        else if (!plan.have().isEmpty()) note("check", t("Моды ускорения уже стоят: {0}", String.join(", ", plan.have())), Theme.accent);
        else note("more", vanilla || !plan.have().isEmpty() ? t("Модов ускорения для Minecraft {0} нет, помогут только настройки.", in.mc) : t("Модов ускорения для Minecraft {0} и {1} нет, помогут только настройки.", in.mc, in.loader().title), Theme.muted);
        if (plan.shaders() != null) row(Boost.Step.SHADERS, t("Выключить шейдеры"), t("Сейчас включены {0}. Они забирают больше кадров, чем всё остальное.", plan.shaders()), null);
        if (f.soft != null || f.hard != null) {
            JTextArea words = lines("", Theme.muted, TEXT);
            Ui.Segments<Boost.Look> kind = new Ui.Segments<>(l -> {
                look = l;
                say(words, l == Boost.Look.SOFT ? f.soft : f.hard);
            });
            for (Boost.Look l : Boost.Look.values()) if ((l == Boost.Look.SOFT ? f.soft : f.hard) != null) kind.option(l, t(l.title));
            look = f.soft != null ? Boost.Look.SOFT : Boost.Look.HARD;
            kind.set(look, false);
            // Место сразу под самый длинный текст: окно не прыгает при переключении
            say(words, f.hard != null && (f.soft == null || f.hard.length() > f.soft.length()) ? f.hard : f.soft);
            int height = words.getPreferredSize().height;
            say(words, look == Boost.Look.SOFT ? f.soft : f.hard);
            JPanel more = Ui.panel("insets 0, wrap, gap 0", "[grow,fill]", "[]8[]");
            more.add(words, "w " + TEXT + "!, h " + height + "!");
            more.add(kind, "growx 0");
            row(Boost.Step.LOOK, t("Картинка проще"), null, more);
        }
        if (plan.limit() != null) row(Boost.Step.LIMIT, t("Кадры без ограничения"), plan.limit(), null);
        if (plan.memory() > 0) row(Boost.Step.MEMORY, plan.memory() > in.memoryMb() ? t("Больше памяти") : t("Меньше памяти"), plan.memory() > in.memoryMb()
                ? t("Сейчас у игры {0}, а ей нужно {1}: иначе она то и дело замирает.", Fields.gb(in.memoryMb()), Fields.gb(plan.memory()))
                : t("Сейчас игре отдано {0}, и компьютеру почти ничего не осталось. Ей хватит {1}.", Fields.gb(in.memoryMb()), Fields.gb(plan.memory())), null);
        if (plan.card()) row(Boost.Step.CARD, t("Мощная видеокарта"), t("В этом компьютере их две, и Windows часто берёт для игры слабую. Лаунчер попросит её о мощной."), null);
        if (chosen.isEmpty()) note("check", t("Настройки уже лучшие для скорости."), Theme.accent);
        intro.setVisible(!chosen.isEmpty());
        enough();
        Ui.fit(this);
        setLocationRelativeTo(win.frame);
    }

    private static void say(JTextArea a, String what) {
        a.setText(what.substring(0, 1).toUpperCase(Locale.ROOT) + what.substring(1) + ".");
    }

    private void row(Boost.Step step, String title, String text, JComponent more) {
        chosen.add(step);
        Ui.Card c = new Ui.Card("insets 12 16 12 16, gap 0, wrap", "[40!]12[grow,fill]", "[]3[]");
        c.fill = Theme.raised;
        Ui.Switch s = new Ui.Switch(true, title);
        s.addActionListener(e -> {
            if (s.isSelected()) chosen.add(step);
            else chosen.remove(step);
            enough();
        });
        c.add(s, "spany 2, aligny top");
        c.add(Ui.label(title, Theme.bold(14f), Theme.text), "wmin 0");
        c.add(more != null ? more : lines(text, Theme.muted, TEXT), "w " + TEXT + "!");
        rows.add(c);
    }

    private void note(String icon, String text, Color color) {
        JPanel c = Ui.panel("insets 4 16 4 16, gap 0", "[40!,center]12[grow,fill]", "[]");
        c.add(new JLabel(Theme.icon(icon, 18, color)), "aligny top");
        c.add(lines(text, Theme.text, TEXT), "w " + TEXT + "!");
        rows.add(c);
    }

    private void enough() {
        go.setEnabled(plan != null && !chosen.isEmpty());
    }

    // ---------- Работа ----------

    private void busy(String text) {
        job.stage = text;
        state.removeAll();
        state.setVisible(true);
        JLabel l = Ui.muted(text);
        Ui.Bar bar = new Ui.Bar();
        state.add(l, "wmin 0");
        state.add(bar, "w 200!");
        go.setEnabled(false);
        if (timer != null) timer.stop();
        Job mine = job;
        timer = new Timer(120, e -> {
            l.setText(MainWindow.progress(mine));
            long t = mine.total.get();
            bar.set(t > 0 ? (double) mine.done.get() / t : -1);
        });
        timer.start();
        if (isShowing()) Ui.fit(this);
    }

    private void quiet() {
        timer.stop();
        state.removeAll();
        state.setVisible(false);
    }

    private void failed(Throwable t, String text, Runnable again) {
        quiet();
        enough();
        if (!(t instanceof CancellationException)) {
            t.printStackTrace();
            state.setVisible(true);
            state.add(lines(text, Theme.danger, WIDTH - 180), "w " + (WIDTH - 180) + "!");
            state.add(Ui.button(t("Повторить"), "refresh", again));
        }
        if (isDisplayable()) Ui.fit(this);
    }

    private void apply() {
        job = new Job();
        job.judge = GuardDialog.judge(this);
        Job mine = job;
        busy(t("Ускоряю"));
        Set<Boost.Step> steps = EnumSet.copyOf(chosen);
        Ui.bg(() -> Boost.apply(in, plan, steps, look, mine), r -> {
            dispose();
            win.select(in);
            String left = r.left().isEmpty() ? "" : " " + t("С твоими модами не ужились: {0}.", String.join(", ", r.left()));
            win.toast(t("Готово. В игре нажми F3: кадры в секунду написаны слева вверху.") + left, false);
        }, t -> failed(t, t("Всё осталось прежним. {0}", Ui.reason(t)), this::apply));
    }

    private void undo() {
        dispose();
        win.task(t("Возвращаю как было"), job -> {
            Boost.undo(in);
            return null;
        }, x -> {
            win.select(in);
            win.toast(t("Всё как было до ускорения"), false);
        });
    }
}
