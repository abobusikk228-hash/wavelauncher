package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;
import wave.core.ModCheck.Problem;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.CancellationException;
import javax.swing.Timer;

/** Говорит, что моды конфликтуют, и сразу подбирает версии, которые уживутся. Меняет что-то только по кнопке. */
final class ModsDialog extends JDialog {
    /** Перед запуском, после падения, по просьбе с вкладки «Моды». */
    enum Mode {LAUNCH, CRASH, CHECK}

    private record Found(List<Problem> problems, ModFixer.Plan plan) {}

    private static final int WIDTH = 640;
    private final MainWindow win;
    private final Instance in;
    private final Mode mode;
    private final ModCrash.Result known;
    /** Запускает игру; null, если играть не собирались. */
    private final Runnable play;
    private final JLabel title = Ui.label("", Theme.bold(17f), Theme.text);
    private final JTextArea about = lines("", Theme.muted, WIDTH - 40);
    private final Ui.Column rows = new Ui.Column("insets 0 20 4 9, gap 6, wrap") {
        @Override public Dimension getPreferredScrollableViewportSize() {
            Dimension d = getPreferredSize();
            return new Dimension(d.width, Math.min(d.height, 420));
        }
    };
    private final JPanel state = Ui.panel("insets 0 20 0 20, hidemode 3", "[grow,fill]12[]", "[]");
    private final Ui.Btn fix;
    private JLabel changes;
    private Map<Path, Content.Item> items = Map.of();
    private List<Problem> problems;
    private ModFixer.Plan plan;
    private Job job;
    private Timer timer;
    /** Окно уже на экране, и его размер можно менять. */
    private boolean opened;

    ModsDialog(MainWindow win, Instance in, Mode mode, ModCrash.Result known, Runnable play) {
        super(win.frame, t("Моды сборки «{0}»", in.name), true);
        this.win = win;
        this.in = in;
        this.mode = mode;
        this.known = known;
        this.play = play;
        problems = known.problems();
        JPanel p = Ui.panel("insets 20 0 18 0, wrap, gap 0", "[" + WIDTH + ",grow,fill]", "[]6[]14[grow,fill]12[]16[]");
        p.add(title, "gapx 20 20");
        p.add(about, "w " + (WIDTH - 40) + "!, gapx 20 20");
        p.add(Ui.scroll(rows, Theme.surface), "w 10, hmin 60");
        p.add(state);
        JPanel foot = Ui.panel("insets 0 20 0 20", "", "[]");
        foot.add(new JLabel(), "pushx");
        foot.add(Ui.button(mode == Mode.LAUNCH ? t("Отмена") : t("Закрыть"), null, this::dispose));
        if (mode == Mode.LAUNCH) foot.add(Ui.button(t("Играть как есть"), null, this::asIs));
        fix = Ui.main(play == null ? t("Исправить") : t("Исправить и играть"), null, this::apply);
        foot.add(fix);
        p.add(foot);
        setContentPane(SetupTab.wrap(p));
        Ui.onEscape(this);
        getRootPane().setDefaultButton(fix);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent e) {
                Timer t = new Timer(200, x -> {
                    opened = true;
                    fit();
                });
                t.setRepeats(false);
                t.start();
            }
        });
        show(problems, null);
        search();
        Ui.bg(() -> {
            Map<Path, Content.Item> m = new HashMap<>();
            for (Content.Item i : Content.list(in, Content.Kind.MODS)) m.put(i.file(), i);
            return m;
        }, m -> {
            items = m;
            show(problems, plan);
        }, t -> { });
    }

    @Override public void dispose() {
        if (job != null) job.cancel();
        if (timer != null) timer.stop();
        super.dispose();
    }

    // ---------- Содержимое ----------

    private void show(List<Problem> list, ModFixer.Plan p) {
        problems = list;
        plan = p;
        boolean harmless = !list.isEmpty() && list.stream().allMatch(Problem::harmless);
        title.setText(mode == Mode.CRASH ? list.isEmpty() ? t("Ищу мод, из-за которого упала игра") : t("Игра упала из-за модов") : harmless ? t("Не все моды подходят сборке") : t("Моды конфликтуют"));
        about.setText(mode == Mode.CRASH ? t("Лаунчер попробует взять другие версии этих же модов.")
                : harmless ? t("Игра запустится, но эти моды работать не будут. Лаунчер поищет те же моды для этой сборки.")
                : t("С ними игра не запустится. Лаунчер подберёт версии этих же модов, которые уживаются."));
        rows.removeAll();
        changes = null;
        Map<Path, List<Problem>> byMod = new LinkedHashMap<>();
        for (Problem x : list) byMod.computeIfAbsent(x.mod().file, k -> new ArrayList<>()).add(x);
        byMod.forEach((file, l) -> rows.add(problem(l)));
        if (p != null) {
            rows.add(changes = Ui.label(t("Что изменится"), Theme.bold(14f), Theme.text), "gapy 12 2");
            for (ModFixer.Change c : p.changes()) rows.add(change(c));
        }
        fix.setEnabled(p != null && !p.changes().isEmpty());
        fit();
    }

    /** Абзац известной ширины: только так его высота верна с первой же раскладки. */
    private static JTextArea lines(String s, Color color, int width) {
        JTextArea t = Ui.text(s, color);
        t.setSize(width, Short.MAX_VALUE);
        return t;
    }

    private void fit() {
        rows.revalidate();
        // В Linux оконный менеджер, пока открывает окно, возвращает ему прежний размер: дождёмся, пока закончит
        if (isDisplayable() && !opened) return;
        Point was = isShowing() ? getLocation() : null;
        int middle = was == null ? 0 : was.y + getHeight() / 2;
        Ui.forget(getContentPane());
        pack();
        if (was == null) setLocationRelativeTo(win.frame);
        else setLocation(was.x, Math.max(0, middle - getHeight() / 2));
        // Список бывает длинным, а важнее всего то, что собираемся менять
        SwingUtilities.invokeLater(() -> rows.scrollRectToVisible(new Rectangle(0, changes == null ? 0 : changes.getY(), 1, changes == null ? 1 : 420)));
        repaint();
    }

    private JComponent problem(List<Problem> l) {
        ModInfo m = l.get(0).mod();
        Ui.Card c = new Ui.Card("insets 10 12 10 12, gap 0, wrap", "[36!]12[grow,fill]", "[]3[]");
        c.fill = Theme.raised;
        c.add(icon(m.file), "spany " + (l.size() + 1) + ", aligny top");
        JPanel head = Ui.panel("insets 0, gap 8", "[shrink 0][]", "");
        head.add(Ui.label(m.name, Theme.bold(13.5f), Theme.text), "wmin 0, wmax 420");
        head.add(Ui.muted(m.shortVersion()), "wmin 0");
        c.add(head, "wmin 0");
        for (Problem p : l) c.add(lines(p.text(), Theme.warn, 520), "w 520!");
        return c;
    }

    private JComponent change(ModFixer.Change x) {
        JPanel c = Ui.panel("insets 2 12 2 12, gap 0", "[16!]12[grow,fill]", "[]");
        boolean off = x.act() == ModFixer.Act.DISABLE;
        String icon = switch (x.act()) {
            case ADD -> "plus";
            case DISABLE, REMOVE -> "x";
            case ENABLE -> "check";
            default -> "refresh";
        };
        c.add(new JLabel(Theme.icon(icon, 16, off ? Theme.danger : Theme.accent)), "aligny top, gapy 1");
        c.add(lines(x.text(), Theme.text, 540), "w 540!");
        return c;
    }

    private JComponent icon(Path file) {
        Images.Thumb t = new Images.Thumb(36, 36, 8, Theme.icon("file", 18, Theme.muted));
        Content.Item i = items.get(file);
        if (i != null && i.icon() != null) Images.load(i.file() + "#" + i.size(), 88, 88, i::icon, t::set);
        return t;
    }

    // ---------- Подбор ----------

    private void search() {
        job = new Job();
        busy(t("Подбираю версии"));
        Job mine = job;
        List<Problem> start = problems;
        Ui.bg(() -> {
            List<Problem> all = new ArrayList<>(start);
            if (mode == Mode.CRASH) {
                mine.stage(t("Сверяю моды с Modrinth"));
                for (Problem s : ModFixer.suspects(in, !start.isEmpty())) if (start.stream().noneMatch(x -> x.mod().file.equals(s.mod().file))) all.add(s);
            }
            return new Found(all, all.isEmpty() ? null : ModFixer.plan(in, all, known.learned(), mine));
        }, f -> {
            timer.stop();
            state.removeAll();
            if (f.plan == null || f.plan.changes().isEmpty()) {
                show(f.problems, null);
                title.setText(t("Виноватый мод не нашёлся"));
                about.setText(t("По описаниям моды подходят друг другу и этой версии игры, а журнал никого не называет. Выключи половину модов и запусти игру: если она заработала, виноватый среди выключенных."));
                fit();
            } else show(f.problems, f.plan);
        }, t -> {
            timer.stop();
            if (t instanceof CancellationException || mine.isCancelled()) return;
            t.printStackTrace();
            state.removeAll();
            state.add(lines(t("Подобрать версии не вышло. {0}", Ui.reason(t)), Theme.danger, 440), "w 440!");
            state.add(Ui.button(t("Повторить"), "refresh", this::search));
            fit();
        });
    }

    private void busy(String text) {
        job.stage = text;
        state.removeAll();
        JLabel l = Ui.muted(text);
        JProgressBar bar = new JProgressBar(0, 1000);
        bar.setIndeterminate(true);
        state.add(l, "wmin 0");
        state.add(bar, "w 200!");
        fix.setEnabled(false);
        if (timer != null) timer.stop();
        Job mine = job;
        timer = new Timer(120, e -> {
            l.setText(MainWindow.progress(mine));
            long t = mine.total.get();
            bar.setIndeterminate(t == 0);
            if (t > 0) bar.setValue((int) (1000 * Math.min(1, (double) mine.done.get() / t)));
        });
        timer.start();
        if (isShowing()) fit();
    }

    private void apply() {
        job = new Job();
        job.judge = GuardDialog.judge(this);
        busy(t("Меняю моды"));
        ModFixer.Plan chosen = plan;
        Ui.bg(() -> {
            ModFixer.apply(in, chosen, job);
            return null;
        }, x -> {
            dispose();
            win.select(in);
            win.toast(t("Моды исправлены. Прежние можно вернуть в меню сборки"), false);
            if (play != null) play.run();
        }, t -> {
            timer.stop();
            if (t instanceof CancellationException) {
                state.removeAll();
                fix.setEnabled(true);
                fit();
                return;
            }
            t.printStackTrace();
            state.removeAll();
            state.add(lines(t("Моды остались прежними. {0}", Ui.reason(t)), Theme.danger, WIDTH - 40), "w " + (WIDTH - 40) + "!");
            fix.setEnabled(true);
            fit();
        });
    }

    private void asIs() {
        in.acceptedProblems = ModCheck.signature(problems);
        try {
            in.save();
        } catch (java.io.IOException e) {
            // не запомнится, и в следующий раз спросим снова
        }
        dispose();
        play.run();
    }
}
