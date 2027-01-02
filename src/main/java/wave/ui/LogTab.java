package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import javax.swing.text.*;
import java.awt.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.Timer;

/** Журнал игры: идёт вживую, а до запуска показывает прошлый. */
final class LogTab extends JPanel {
    private static final int LIMIT = 8000;
    private final MainWindow win;
    private final Instance in;
    private final JPanel note = Ui.panel("insets 0 16 12 13, wrap", "[grow,fill]", "[]");
    private final JTextPane pane = new JTextPane() {
        @Override public boolean getScrollableTracksViewportWidth() {
            // Длинные строки не переносим: журнал читают столбцами
            return getUI().getPreferredSize(this).width <= getParent().getSize().width;
        }
    };
    private final JScrollPane scroll = new JScrollPane(pane);
    private final JCheckBox trouble = new JCheckBox(t("Только ошибки и предупреждения"));
    private final Map<String, SimpleAttributeSet> styles = new HashMap<>();
    private final Timer timer = new Timer(150, e -> pull());
    private GameProcess source;
    private long at;
    private List<GameProcess.Line> old = List.of();

    LogTab(MainWindow win, Instance in) {
        super(new MigLayout("insets 6 0 0 0, gap 0, wrap, hidemode 3", "[grow,fill]", "[]10[]0[]"));
        this.win = win;
        this.in = in;
        setOpaque(false);
        style("INFO", Theme.text);
        style("WARN", Theme.warn);
        style("ERROR", Theme.danger);
        style("LAUNCHER", Theme.accent);
        pane.setEditable(false);
        pane.setFont(Theme.mono(12f));
        pane.setOpaque(false);
        pane.setBackground(new Color(0, true));
        pane.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        Ui.clear(scroll);
        scroll.getVerticalScrollBar().setUnitIncrement(32);
        trouble.setOpaque(false);
        trouble.addActionListener(e -> redraw());

        JPanel bar = Ui.panel("insets 0 16 0 13", "[grow][][]", "[]");
        bar.add(trouble);
        bar.add(Ui.button(t("Скопировать"), "copy", () -> {
            Ui.copy(pane.getText());
            win.toast(t("Журнал скопирован"), false);
        }));
        bar.add(Ui.button(t("Папка журналов"), "folder", () -> Ui.open(in.game().resolve("logs"))));
        add(bar);
        add(note);
        JPanel well = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                Theme.smooth(g2);
                g2.setColor(Ui.sink());
                g2.fill(Ui.round(this, 14));
                g2.dispose();
            }
        };
        well.setOpaque(false);
        well.add(scroll);
        add(well, "grow, push, gapx 16 13, gapbottom 8, hmin 0");
        sync();
    }

    private void style(String level, Color c) {
        SimpleAttributeSet a = new SimpleAttributeSet();
        StyleConstants.setForeground(a, c);
        styles.put(level, a);
    }

    void sync() {
        Session s = win.session(in);
        note.removeAll();
        if (s.problem != null) {
            Ui.Card c = new Ui.Card("insets 14 16 14 16, wrap", "[grow,fill]", "[]8[]");
            c.fill = Theme.mix(Theme.surface, Theme.danger, .16);
            c.add(Ui.label(s.game != null ? t("Игра упала") : t("Игра не запустилась"), Theme.bold(14f), Theme.text));
            c.add(Ui.text(s.problem, Theme.text), "wmin 0");
            JPanel acts = Ui.panel("insets 4 0 0 0, gap 8", "", "[]");
            if (s.mods != null) acts.add(Ui.main(t("Подобрать версии модов"), "refresh", () -> win.fixMods(in)));
            if (ModFixer.canUndo(in)) acts.add(Ui.button(t("Вернуть прежние моды"), null, () -> win.undoMods(in)));
            if (s.crashReport != null) acts.add(Ui.button(t("Открыть отчёт о падении"), "file", () -> Ui.open(s.crashReport)));
            if (acts.getComponentCount() > 0) c.add(acts);
            note.add(c);
        }
        note.setVisible(s.problem != null);
        if (s.game != source) {
            source = s.game;
            redraw();
        }
        if (source == null && old.isEmpty()) loadOld();
        if (isShowing() && source != null) timer.start();
        revalidate();
    }

    private void loadOld() {
        Path f = in.game().resolve("logs/latest.log");
        Ui.bg(() -> {
            if (!Files.isRegularFile(f)) return List.<GameProcess.Line>of();
            // Старые версии писали журнал в кодировке системы: читаем без строгой проверки
            String text = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
            List<GameProcess.Line> l = new ArrayList<>();
            l.add(new GameProcess.Line("LAUNCHER", t("Журнал прошлого запуска, {0}", Ui.when(Files.getLastModifiedTime(f).toMillis()))));
            String level = "INFO";
            for (String s : text.split("\r?\n")) {
                if (s.contains("/ERROR]") || s.contains("/FATAL]")) level = "ERROR";
                else if (s.contains("/WARN]")) level = "WARN";
                else if (s.startsWith("[")) level = "INFO";
                l.add(new GameProcess.Line(level, s));
            }
            return l.size() > LIMIT ? l.subList(l.size() - LIMIT, l.size()) : l;
        }, l -> {
            old = l.isEmpty() ? List.of(new GameProcess.Line("LAUNCHER", t("Здесь появится журнал, когда ты запустишь игру."))) : l;
            if (source == null) redraw();
        }, t -> { });
    }

    private void redraw() {
        pane.setText("");
        at = 0;
        if (source == null) append(old);
        else pull();
    }

    private void pull() {
        if (source == null) return;
        // Смотрят не на лаунчер, а в игру: ей процессор нужнее
        timer.setDelay(KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow() == null ? 1000 : 150);
        List<GameProcess.Line> fresh = new ArrayList<>();
        at = source.since(at, fresh);
        append(fresh);
        if (source.exit.isDone() && fresh.isEmpty()) timer.stop();
    }

    private void append(List<GameProcess.Line> lines) {
        if (lines.isEmpty()) return;
        JScrollBar bar = scroll.getVerticalScrollBar();
        boolean bottom = bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 40;
        StyledDocument d = pane.getStyledDocument();
        try {
            // Соседние строки одного уровня вставляем разом: так гораздо быстрее
            StringBuilder b = new StringBuilder();
            String level = null;
            for (GameProcess.Line l : lines) {
                if (trouble.isSelected() && l.level().equals("INFO")) continue;
                if (level != null && !level.equals(l.level())) {
                    d.insertString(d.getLength(), b.toString(), styles.get(level));
                    b.setLength(0);
                }
                level = l.level();
                b.append(l.text()).append('\n');
            }
            if (level != null) d.insertString(d.getLength(), b.toString(), styles.get(level));
            Element root = d.getDefaultRootElement();
            int extra = root.getElementCount() - LIMIT;
            if (extra > 0) d.remove(0, root.getElement(extra - 1).getEndOffset());
        } catch (BadLocationException e) {
            throw new IllegalStateException(e);
        }
        if (bottom) SwingUtilities.invokeLater(() -> {
            bar.setValue(bar.getMaximum());
            scroll.getHorizontalScrollBar().setValue(0);
        });
    }

    @Override public void addNotify() {
        super.addNotify();
        if (source != null) timer.start();
    }

    @Override public void removeNotify() {
        timer.stop();
        super.removeNotify();
    }
}
