package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.net.URI;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Общие детали интерфейса. */
final class Ui {
    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "work");
        t.setDaemon(true);
        return t;
    });

    /** Рамку фокуса показываем только тем, кто ходит по окну с клавиатуры. */
    private static boolean keyboard;

    private Ui() {}

    static void watchKeyboard() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getKeyCode() == KeyEvent.VK_TAB) keyboard = true;
            return false;
        });
        Toolkit.getDefaultToolkit().addAWTEventListener(e -> {
            if (e.getID() == MouseEvent.MOUSE_PRESSED && keyboard) keyboard = false;
        }, AWTEvent.MOUSE_EVENT_MASK);
    }

    static boolean ring(Component c) {
        return keyboard && c.isFocusOwner();
    }

    /** Работа вне потока интерфейса; ответ и ошибка приходят обратно в него. */
    static <T> void bg(Callable<T> work, Consumer<T> done, Consumer<Throwable> failed) {
        POOL.execute(() -> {
            try {
                T r = work.call();
                SwingUtilities.invokeLater(() -> done.accept(r));
            } catch (Throwable t) {
                SwingUtilities.invokeLater(() -> failed.accept(t));
            }
        });
    }

    static JLabel label(String text, Font font, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(color);
        // Чужие названия вида <html>… должны показываться текстом
        l.putClientProperty("html.disable", true);
        return l;
    }

    static JLabel body(String text) {
        return label(text, Theme.body(13.5f), Theme.text);
    }

    static JLabel muted(String text) {
        return label(text, Theme.body(12.5f), Theme.muted);
    }

    static JLabel title(String text) {
        return label(text, Theme.bold(15f), Theme.text);
    }

    /** Абзац с переносом строк; текст можно выделить и скопировать. */
    static JTextArea text(String s, Color color) {
        JTextArea t = new JTextArea();
        // Невидимый курсор иначе прокручивает страницу к своему абзацу
        ((javax.swing.text.DefaultCaret) t.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        t.setText(s);
        t.setFont(Theme.body(13.5f));
        t.setForeground(color);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setEditable(false);
        t.setOpaque(false);
        t.setBackground(new Color(0, true));
        t.setBorder(null);
        t.setFocusable(false);
        return t;
    }

    static JPanel panel(String layout, String cols, String rows) {
        JPanel p = new JPanel(new MigLayout(layout, cols, rows));
        p.setOpaque(false);
        return p;
    }

    static JTextField field(String value, String hint) {
        JTextField f = new JTextField(value == null ? "" : value);
        f.putClientProperty("JTextField.placeholderText", hint);
        return f;
    }

    static JTextField search(String hint) {
        JTextField f = field("", hint);
        f.putClientProperty("JTextField.leadingIcon", Theme.icon("search", 16, Theme.muted));
        f.putClientProperty("JTextField.showClearButton", true);
        return f;
    }

    static JScrollPane scroll(JComponent c) {
        return scroll(c, Theme.bg);
    }

    /** Место под полосу занято всегда: так содержимое не прыгает, когда она появляется. */
    static JScrollPane scroll(JComponent c, Color track) {
        JScrollPane s = new JScrollPane(c, ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(null);
        s.setOpaque(false);
        s.getViewport().setOpaque(false);
        s.getVerticalScrollBar().setUnitIncrement(24);
        s.getVerticalScrollBar().putClientProperty("FlatLaf.style", "track: " + Theme.hex(track) + "; hoverTrackColor: " + Theme.hex(track));
        return s;
    }

    /** Столбец, который тянется по ширине прокрутки, а не вылезает за неё. */
    static class Column extends JPanel implements Scrollable {
        Column(String layout) {
            super(new MigLayout(layout, "[grow,fill]", ""));
            setOpaque(false);
        }

        @Override public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 24;
        }

        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return r.height - 40;
        }

        @Override public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** Свой рисованный элемент: у простого JComponent нет имени для программ чтения с экрана. */
    abstract static class Drawn extends JComponent {
        @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() {
                    return javax.accessibility.AccessibleRole.CANVAS;
                }
            };
            return accessibleContext;
        }
    }

    /** Плашка со скруглёнными углами. */
    static class Card extends JPanel {
        Color fill;

        Card(String layout, String cols, String rows) {
            super(new MigLayout(layout, cols, rows));
            setOpaque(false);
            fill = Theme.surface;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            g2.dispose();
        }
    }

    enum Kind {MAIN, PLAIN, GHOST, DANGER}

    static class Btn extends JButton {
        private final Kind kind;
        Color accent = Theme.accent;

        Btn(String text, String icon, Kind kind, Runnable action) {
            super(text);
            this.kind = kind;
            setFont(Theme.bold(13f));
            setForeground(kind == Kind.MAIN ? Theme.onAccent : kind == Kind.DANGER ? Theme.danger : Theme.text);
            if (icon != null) {
                setIcon(Theme.icon(icon, 18, getForeground()));
                setDisabledIcon(Theme.icon(icon, 18, Theme.mix(Theme.surface, Theme.muted, .6)));
            }
            setIconTextGap(7);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            boolean onlyIcon = text == null || text.isEmpty();
            setBorder(new EmptyBorder(8, onlyIcon ? 8 : 14, 8, onlyIcon ? 8 : 14));
            if (action != null) addActionListener(e -> action.run());
        }

        Btn tip(String s) {
            setToolTipText(s);
            getAccessibleContext().setAccessibleName(s);
            return this;
        }

        @Override public void updateUI() {
            super.updateUI();
            setContentAreaFilled(false);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            boolean hot = getModel().isRollover() && isEnabled(), down = getModel().isArmed() && getModel().isPressed();
            Color fill = switch (kind) {
                case MAIN -> isEnabled() ? Theme.mix(accent, down ? Color.BLACK : Color.WHITE, down ? .12 : hot ? .14 : 0) : Theme.raised;
                case PLAIN, DANGER -> Theme.mix(Theme.raised, Theme.text, (Theme.dark ? 0 : .07) + (down ? .16 : hot ? .09 : 0));
                case GHOST -> hot || down ? Theme.mix(Theme.raised, Theme.text, down ? .12 : .02) : null;
            };
            if (fill != null) {
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            }
            if (ring(this)) {
                g2.setColor(kind == Kind.MAIN ? Theme.text : Theme.accent);
                g2.setStroke(new BasicStroke(1.6f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 13, 13);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    static Btn button(String text, String icon, Runnable a) {
        return new Btn(text, icon, Kind.PLAIN, a);
    }

    static Btn main(String text, String icon, Runnable a) {
        return new Btn(text, icon, Kind.MAIN, a);
    }

    static Btn iconButton(String icon, String tip, Runnable a) {
        return new Btn("", icon, Kind.GHOST, a).tip(tip);
    }

    /** Выключатель. */
    static class Switch extends JToggleButton {
        Switch(boolean on, String name) {
            setSelected(on);
            setPreferredSize(new Dimension(40, 24));
            setMinimumSize(getPreferredSize());
            setMaximumSize(getPreferredSize());
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleName(name);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            if (!isEnabled()) g2.setComposite(AlphaComposite.SrcOver.derive(.4f));
            boolean on = isSelected();
            g2.setColor(on ? Theme.accent : Theme.mix(Theme.raised, Theme.text, .22));
            g2.fillRoundRect(2, 2, 36, 20, 20, 20);
            g2.setColor(on ? Theme.onAccent : Theme.surface);
            g2.fillOval(on ? 21 : 5, 5, 14, 14);
            if (ring(this)) {
                g2.setColor(Theme.text);
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(1, 1, 37, 21, 21, 21);
            }
            g2.dispose();
        }
    }

    /** Ряд переключателей, из которых выбран один. */
    static class Segments<T> extends JPanel {
        private T value;
        private final java.util.Map<T, JToggleButton> buttons = new java.util.LinkedHashMap<>();
        private final Consumer<T> changed;

        Segments(Consumer<T> changed) {
            super(new MigLayout("insets 3, gap 2", "", "[]"));
            this.changed = changed;
            setOpaque(false);
        }

        Segments<T> option(T v, String title) {
            JToggleButton b = new JToggleButton(title) {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    Theme.smooth(g2);
                    if (isSelected() || getModel().isRollover()) {
                        g2.setColor(isSelected() ? Theme.mix(Theme.raised, Theme.text, .14) : Theme.mix(Theme.surface, Theme.text, .06));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                    }
                    if (ring(this)) {
                        g2.setColor(Theme.accent);
                        g2.setStroke(new BasicStroke(1.5f));
                        g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 9, 9);
                    }
                    g2.setFont(getFont());
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(isSelected() ? Theme.text : Theme.muted);
                    FontMetrics f = g2.getFontMetrics();
                    g2.drawString(getText(), (getWidth() - f.stringWidth(getText())) / 2, (getHeight() + f.getAscent() - f.getDescent()) / 2);
                    g2.dispose();
                }
            };
            b.setFont(Theme.bold(12.5f));
            b.setBorder(new EmptyBorder(6, 12, 6, 12));
            b.setContentAreaFilled(false);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.addActionListener(e -> set(v, true));
            buttons.put(v, b);
            add(b);
            return this;
        }

        @Override public void setEnabled(boolean on) {
            super.setEnabled(on);
            buttons.values().forEach(b -> b.setEnabled(on));
        }

        @Override public void paint(Graphics g) {
            if (isEnabled()) {
                super.paint(g);
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setComposite(AlphaComposite.SrcOver.derive(.45f));
            super.paint(g2);
            g2.dispose();
        }

        void rename(T v, String title) {
            buttons.get(v).setText(title);
        }

        T value() {
            return value;
        }

        void set(T v, boolean tell) {
            boolean same = java.util.Objects.equals(v, value);
            value = v;
            buttons.forEach((k, b) -> b.setSelected(k.equals(v)));
            if (tell && !same) changed.accept(v);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            g2.setColor(Theme.surface);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            g2.dispose();
        }
    }

    /** Кнопки друг за другом с переносом на новую строку. */
    static final class Flow implements LayoutManager {
        private final int gap;

        Flow(int gap) {
            this.gap = gap;
        }

        /** Расставляет всё по ширине w и возвращает высоту; move: не только посчитать. */
        private int place(Container c, int w, boolean move) {
            int x = 0, y = 0, line = 0;
            for (Component k : c.getComponents()) {
                if (!k.isVisible()) continue;
                Dimension d = k.getPreferredSize();
                if (x > 0 && x + d.width > w) {
                    x = 0;
                    y += line + gap;
                    line = 0;
                }
                if (move) k.setBounds(x, y, Math.min(d.width, w), d.height);
                x += d.width + gap;
                line = Math.max(line, d.height);
            }
            return y + line;
        }

        @Override public Dimension preferredLayoutSize(Container c) {
            int w = c.getWidth();
            return new Dimension(100, place(c, w > 0 ? w : Integer.MAX_VALUE, false));
        }

        @Override public Dimension minimumLayoutSize(Container c) {
            return preferredLayoutSize(c);
        }

        @Override public void layoutContainer(Container c) {
            if (place(c, c.getWidth(), true) != c.getHeight()) SwingUtilities.invokeLater(c::revalidate);
        }

        @Override public void addLayoutComponent(String n, Component c) {}

        @Override public void removeLayoutComponent(Component c) {}
    }

    /** Вызывает действие, когда человек перестал печатать. */
    static void typed(JTextField f, int delay, Runnable action) {
        Timer t = new Timer(delay, e -> action.run());
        t.setRepeats(false);
        f.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) {
                t.restart();
            }

            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) {
                t.restart();
            }

            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) {
                t.restart();
            }
        });
    }

    static void copy(String s) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(s), null);
    }

    /** Открывает папку или файл средствами системы. */
    static void open(Path p) {
        POOL.execute(() -> {
            try {
                if (!Files.exists(p)) Files.createDirectories(p);
                Desktop.getDesktop().open(p.toFile());
            } catch (Exception | Error e) {
                SwingUtilities.invokeLater(() -> MainWindow.get().toast(t("Не открылось. Путь скопирован: {0}", p), true));
                copy(p.toString());
            }
        });
    }

    static void browse(String url) {
        POOL.execute(() -> {
            try {
                Desktop.getDesktop().browse(URI.create(url));
            } catch (Exception | Error e) {
                SwingUtilities.invokeLater(() -> MainWindow.get().toast(t("Браузер не открылся. Ссылка скопирована: {0}", url), true));
                copy(url);
            }
        });
    }

    static File chooseFile(Component parent, String title, String about, String... ext) {
        JFileChooser c = files();
        c.setDialogTitle(title);
        if (ext.length > 0) c.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(about, ext));
        return c.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION ? c.getSelectedFile() : null;
    }

    /** Окно выбора файла на языке лаунчера: у самой Java нет русского. */
    static JFileChooser files() {
        String[] words = {"openButtonText", t("Открыть"), "saveButtonText", t("Сохранить"), "cancelButtonText", t("Отмена"), "lookInLabelText", t("Папка:"), "saveInLabelText", t("Папка:"),
                "fileNameLabelText", t("Имя файла:"), "folderNameLabelText", t("Имя папки:"), "filesOfTypeLabelText", t("Тип файлов:"), "acceptAllFileFilterText", t("Все файлы"),
                "upFolderToolTipText", t("На папку выше"), "homeFolderToolTipText", t("Домашняя папка"), "newFolderToolTipText", t("Новая папка"),
                "listViewButtonToolTipText", t("Списком"), "detailsViewButtonToolTipText", t("Подробно")};
        for (int i = 0; i < words.length; i += 2) {
            UIManager.put("FileChooser." + words[i], words[i + 1]);
            if (words[i].endsWith("ButtonText")) UIManager.put("FileChooser." + words[i].replace("ButtonText", "ButtonToolTipText"), words[i + 1]);
        }
        return new JFileChooser();
    }

    /** Спрашивает перед тем, чего не вернуть: Enter отменяет. */
    static boolean confirm(Component parent, String title, String question, String action) {
        return ask(parent, title, question, action, false);
    }

    /** go: Enter соглашается. Для вопросов, после которых ничего не пропадёт. */
    static boolean ask(Component parent, String title, String question, String action, boolean go) {
        JTextArea t = text(question, Theme.text);
        t.setColumns(34);
        t.setSize(new Dimension(420, 10));
        Object[] options = {action, t("Отмена")};
        return JOptionPane.showOptionDialog(parent, t, title, JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[go ? 0 : 1]) == 0;
    }

    /** Понятный текст ошибки без технических приставок. */
    static String reason(Throwable t) {
        while (t instanceof ExecutionException || t instanceof CompletionException) t = t.getCause();
        if (t instanceof NoSuchFileException e) return t("Нет файла {0}.", e.getFile());
        if (t instanceof AccessDeniedException e) return t("Нет доступа к {0}. Возможно, файл занят игрой.", e.getFile());
        if (t instanceof java.nio.file.FileSystemException e && e.getReason() != null) return e.getFile() + ": " + e.getReason() + ".";
        return Net.explain(t);
    }


    static String played(long seconds) {
        long h = seconds / 3600, m = seconds % 3600 / 60;
        return h > 0 ? t("{0} ч {1} мин", h, m) : m > 0 ? t("{0} мин", m) : t("меньше минуты");
    }

    static String when(long ms) {
        var day = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault());
        long ago = java.time.temporal.ChronoUnit.DAYS.between(day.toLocalDate(), java.time.LocalDate.now());
        String time = day.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        return ago == 0 ? t("сегодня в {0}", time) : ago == 1 ? t("вчера в {0}", time)
                : day.format(java.time.format.DateTimeFormatter.ofPattern(ago < 300 ? "d MMMM" : "d MMMM yyyy", Lang.now().locale()));
    }

    /** Заставляет пересчитать размеры всего содержимого: высота абзацев меняется вместе с шириной. */
    static void forget(Container c) {
        for (Component x : c.getComponents()) {
            if (x instanceof Container inner) forget(inner);
            x.invalidate();
        }
    }

    /** Окно по размеру содержимого. Размер меняется один раз: два подряд оконный менеджер Linux иногда применяет не в том порядке. */
    static void fit(JDialog d) {
        Container c = d.getContentPane();
        // Высота абзацев известна только после раскладки, а вложенных панелей ещё и после второй
        for (int i = 0; i < 2; i++) {
            forget(c);
            c.invalidate();
            c.setSize(c.getPreferredSize());
            layout(c);
        }
        forget(c);
        c.invalidate();
        d.pack();
        d.repaint();
        // Пока окно открывается, менеджер может вернуть ему прежний размер
        Timer late = new Timer(300, e -> {
            if (d.isShowing() && !d.getSize().equals(d.getPreferredSize())) d.pack();
        });
        late.setRepeats(false);
        late.start();
    }

    private static void layout(Container c) {
        c.doLayout();
        for (Component x : c.getComponents()) if (x instanceof Container inner) layout(inner);
    }

    static void onEscape(JDialog d) {
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
    }
}
