package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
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

    /** Тот же текст строками не длиннее width знаков: подсказки сами его не переносят. */
    static String wrap(String s, int width) {
        StringBuilder r = new StringBuilder();
        int line = 0;
        for (String w : s.strip().split("\\s+")) {
            if (line > 0 && line + w.length() >= width) {
                r.append('\n');
                line = 0;
            } else if (line > 0) r.append(' ');
            r.append(w);
            line += w.length() + 1;
        }
        return r.toString();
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

    /** Место под полосу занято всегда: так содержимое не прыгает, когда она появляется. */
    static JScrollPane scroll(JComponent c) {
        JScrollPane s = new JScrollPane(c, ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER) {
            /** Новые строки меняют и высоту листа, на котором лежит прокрутка. */
            @Override public boolean isValidateRoot() {
                return false;
            }
        };
        clear(s);
        s.getVerticalScrollBar().setUnitIncrement(24);
        return s;
    }

    /** Делает прокрутку прозрачной: под ней лес или панель. */
    static void clear(JScrollPane s) {
        s.setBorder(null);
        s.setOpaque(false);
        s.getViewport().setOpaque(false);
        for (JScrollBar b : new JScrollBar[]{s.getVerticalScrollBar(), s.getHorizontalScrollBar()}) {
            b.setOpaque(false);
            b.putClientProperty("FlatLaf.style", "track: #00000000; hoverTrackColor: #00000000");
        }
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

    // ---------- Поверхности ----------

    private static Color alpha(Color c, double a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(255 * Math.max(0, Math.min(1, a))));
    }

    /** Светлый налёт, которым детали приподнимаются над фоном, каким бы он ни был. */
    static Color lift(double a) {
        return Theme.dark ? alpha(Color.WHITE, a) : alpha(Color.WHITE, Math.min(1, .45 + a * 3.4));
    }

    /** Углубление: дорожки переключателей и полос. */
    static Color sink() {
        return Theme.dark ? alpha(Color.BLACK, .28) : alpha(Theme.text, .08);
    }

    static RoundRectangle2D round(Component c, double arc) {
        return new RoundRectangle2D.Double(0, 0, c.getWidth(), c.getHeight(), arc, arc);
    }

    /** Тонкий край: сверху на него падает свет. */
    static void edge(Graphics2D g, Component c, double arc, double strength) {
        Color top = Theme.dark ? alpha(Color.WHITE, .17 * strength) : alpha(Theme.text, .10 * strength), low = Theme.dark ? alpha(Color.WHITE, .05 * strength) : alpha(Theme.text, .17 * strength);
        g.setPaint(new GradientPaint(0, 0, top, 0, Math.max(1, Math.min(c.getHeight(), 60)), low));
        g.setStroke(new BasicStroke(1));
        g.draw(new RoundRectangle2D.Double(.5, .5, c.getWidth() - 1, c.getHeight() - 1, arc - 1, arc - 1));
    }

    private static boolean onGlass(Component c) {
        return SwingUtilities.getAncestorOfClass(Glass.class, c) != null;
    }

    /** Стекло под деталью, которая лежит прямо на лесу. */
    static void under(Graphics2D g, Component c, double arc) {
        Backdrop b = Backdrop.behind(c);
        if (b != null && !onGlass(c)) b.glass(g, c, round(c, arc));
    }

    /** Заливка плашки. На стекле это светлый налёт, прямо на лесу своё стекло, в диалоге ровный цвет. */
    static void plate(Graphics2D g, Component c, Color fill, double arc, boolean hot) {
        Shape s = round(c, arc);
        Backdrop b = Backdrop.behind(c);
        boolean plain = fill == Theme.surface;
        if (onGlass(c)) {
            g.setColor(plain ? lift(hot ? .11 : .06) : alpha(fill, .72));
            g.fill(s);
        } else if (b != null) {
            b.glass(g, c, s);
            if (!plain || hot) {
                g.setColor(plain ? lift(.07) : alpha(fill, .6));
                g.fill(s);
            }
        } else {
            g.setColor(hot ? Theme.mix(fill, Theme.text, .05) : fill);
            g.fill(s);
        }
        edge(g, c, arc, plain || onGlass(c) ? .7 : 1);
    }

    /** Панель из матового стекла поверх леса. Всё, что на ней, рисуется уже по ней. */
    static class Glass extends JPanel {
        static final int ARC = 20;
        /** На верхнем краю лежит снег. */
        boolean snowy;

        Glass(String layout, String cols, String rows) {
            super(new MigLayout(layout, cols, rows));
            setOpaque(false);
        }

        @Override public void addNotify() {
            super.addNotify();
            Backdrop.pane(this, true);
        }

        @Override public void removeNotify() {
            Backdrop.pane(this, false);
            super.removeNotify();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            Shape s = round(this, ARC);
            Backdrop b = Backdrop.behind(this);
            if (b != null) b.glass(g2, this, s);
            else {
                g2.setColor(Theme.surface);
                g2.fill(s);
            }
            edge(g2, this, ARC, 1);
            g2.dispose();
        }

        @Override protected void paintChildren(Graphics g) {
            super.paintChildren(g);
            if (!snowy || !Holiday.winter()) return;
            Graphics2D g2 = (Graphics2D) g.create();
            Holiday.cap(g2, 9, 0, getWidth() - 18, 3, getWidth());
            g2.dispose();
        }
    }

    /** Место для надписей прямо на лесу: лес под ним притенён. */
    static class Shade extends JPanel {
        Shade(String layout, String cols, String rows) {
            super(new MigLayout(layout, cols, rows));
            setOpaque(false);
        }

        @Override public void addNotify() {
            super.addNotify();
            Backdrop.shade(this, true);
        }

        @Override public void removeNotify() {
            Backdrop.shade(this, false);
            super.removeNotify();
        }
    }

    /** Раздел лаунчера: название на лесу, остальное на стеклянном листе. */
    static class Page extends JPanel {
        final Shade head = new Shade("insets 34 24 16 18, hidemode 3", "[grow,fill]8[]8[]", "[36!,center]");
        final Glass sheet;

        Page(String title, Glass sheet) {
            super(new MigLayout("insets 0, gap 0, wrap", "[grow,fill]", "[][shrink 100]0:push"));
            this.sheet = sheet;
            setOpaque(false);
            head.add(label(title, Theme.display(27f), Theme.text), "wmin 0");
            sheet.snowy = true;
            add(head);
            add(sheet, "gapx 16 16, gapbottom 16, wmin 0, hmin 160");
        }

        /** Лист во всё окно или по содержимому: тогда под ним виден лес. */
        void tall(boolean all) {
            ((MigLayout) getLayout()).setRowConstraints(all ? "[][grow,fill]" : "[][shrink 100]0:push");
            revalidate();
            repaint();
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
            plate(g2, this, fill, 16, false);
            g2.dispose();
        }
    }

    /** Полоса загрузки из делений, как полоса опыта в игре. */
    static final class Bar extends Drawn {
        private double level = -1;

        Bar() {
            setPreferredSize(new Dimension(182, 12));
            setMinimumSize(new Dimension(60, 12));
        }

        /** От 0 до 1; меньше нуля, когда неизвестно, сколько осталось. */
        void set(double v) {
            level = v;
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            int w = getWidth(), h = getHeight(), cell = Math.max(10, Math.round(w / 18f));
            double now = System.currentTimeMillis() / 1000.0;
            g2.setColor(new Color(0, 0, 0, Theme.dark ? 150 : 110));
            g2.fillRect(2, 0, w - 4, h);
            g2.fillRect(0, 2, w, h - 4);
            int run = (int) (now * 90 % (w + w / 3.0)) - w / 3, from = level < 0 ? Math.max(2, run) : 2, to = level < 0 ? Math.min(w - 2, run + w / 3) : 2 + (int) Math.round((w - 4) * Math.min(1, level));
            if (to > from) {
                g2.setColor(new Color(0x6FBF2B));
                g2.fillRect(from, 2, to - from, h - 4);
                g2.setColor(new Color(0xB4F36B));
                g2.fillRect(from, 2, to - from, 2);
                g2.setColor(new Color(0x3F7F16));
                g2.fillRect(from, h - 4, to - from, 2);
            }
            g2.setColor(new Color(0, 0, 0, 90));
            for (int x = cell; x < w - 4; x += cell) g2.fillRect(x, 2, 2, h - 4);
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
            int w = getWidth(), h = getHeight(), lip = 3;
            switch (kind) {
                case MAIN -> {
                    if (!isEnabled()) {
                        g2.setColor(lift(.07));
                        g2.fill(round(this, 14));
                        break;
                    }
                    // Нижняя грань, как у блока: при нажатии кнопка на неё садится
                    Color top = Theme.mix(accent, Color.WHITE, hot ? .34 : .2), low = Theme.mix(accent, Color.WHITE, hot ? .14 : 0);
                    g2.setColor(Theme.mix(accent, Color.BLACK, .42));
                    g2.fill(new RoundRectangle2D.Double(0, lip, w, h - lip, 14, 14));
                    g2.setPaint(new GradientPaint(0, 0, top, 0, h, low));
                    g2.fill(new RoundRectangle2D.Double(0, down ? lip - 1 : 0, w, h - lip, 14, 14));
                }
                case PLAIN, DANGER -> {
                    under(g2, this, 14);
                    g2.setColor(lift(!isEnabled() ? .04 : down ? .06 : hot ? .19 : .11));
                    g2.fill(round(this, 14));
                    if (kind == Kind.DANGER && hot) {
                        g2.setColor(alpha(Theme.danger, .16));
                        g2.fill(round(this, 14));
                    }
                    edge(g2, this, 14, hot ? 1.5 : 1);
                }
                case GHOST -> {
                    if (hot || down) {
                        g2.setColor(Theme.dark ? alpha(Color.WHITE, down ? .08 : .14) : alpha(Theme.text, down ? .12 : .07));
                        g2.fill(round(this, 14));
                    }
                }
            }
            if (ring(this)) {
                g2.setColor(kind == Kind.MAIN ? Theme.text : Theme.accent);
                g2.setStroke(new BasicStroke(1.6f));
                g2.drawRoundRect(1, 1, w - 3, h - 3, 13, 13);
            }
            g2.dispose();
            Graphics t = g.create();
            if (kind == Kind.MAIN) t.translate(0, down ? 0 : -1);
            super.paintComponent(t);
            t.dispose();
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

    /** Маленькая кнопка-подсказка; on: она сейчас включена. */
    static JComponent chip(String text, boolean on, Runnable action) {
        JButton b = new JButton(text) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                Theme.smooth(g2);
                under(g2, this, getHeight());
                g2.setColor(on ? alpha(Theme.accent, .32) : lift(getModel().isRollover() ? .17 : .09));
                g2.fill(round(this, getHeight()));
                edge(g2, this, getHeight(), 1);
                if (ring(this)) {
                    g2.setColor(Theme.accent);
                    g2.setStroke(new BasicStroke(1.5f));
                    g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, getHeight() - 2, getHeight() - 2);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setFont(Theme.body(12.5f));
        b.setForeground(Theme.text);
        b.setBorder(new EmptyBorder(5, 12, 5, 12));
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.getAccessibleContext().setAccessibleDescription(on ? t("Включено") : null);
        b.addActionListener(e -> action.run());
        return b;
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
            if (on) g2.setPaint(new GradientPaint(0, 2, Theme.mix(Theme.accent, Color.WHITE, .16), 0, 22, Theme.accent));
            else g2.setColor(Theme.dark ? alpha(Color.WHITE, .17) : alpha(Theme.text, .24));
            g2.fillRoundRect(1, 1, 38, 22, 22, 22);
            g2.setColor(new Color(0, 0, 0, 60));
            g2.fillOval(on ? 20 : 4, 5, 16, 16);
            g2.setColor(Color.WHITE);
            g2.fillOval(on ? 20 : 4, 4, 16, 16);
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
                        g2.setColor(isSelected() ? lift(.19) : Theme.dark ? alpha(Color.WHITE, .06) : alpha(Color.WHITE, .4));
                        g2.fill(round(this, 10));
                        if (isSelected()) edge(g2, this, 10, 1);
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
            under(g2, this, 14);
            g2.setColor(sink());
            g2.fill(round(this, 14));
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
        // Часть ссылок приходит с сайтов. Система открыла бы и file:, и программу, поэтому годятся только страницы
        if (!url.startsWith("https://")) {
            MainWindow.get().toast(t("Ссылка ведёт не на сайт: {0}", url), true);
            return;
        }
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
        if (d.isShowing()) place(d);
        else d.pack();
        d.repaint();
        // Пока окно открывается, менеджер может вернуть ему прежний размер
        Timer late = new Timer(300, e -> {
            if (d.isShowing()) place(d);
        });
        late.setRepeats(false);
        late.start();
    }

    /** Размер по содержимому, но не больше экрана и не за его краем. Что не поместилось, прокручивается, если есть чем. */
    private static void place(JDialog d) {
        GraphicsConfiguration g = d.getGraphicsConfiguration();
        Rectangle s = g.getBounds();
        Insets i = d.getToolkit().getScreenInsets(g);
        Dimension want = d.getPreferredSize();
        int room = s.height - i.top - i.bottom;
        for (Component x : d.getContentPane().getComponents()) if (x instanceof JScrollPane p && want.height > room) {
            want = new Dimension(want.width + p.getVerticalScrollBar().getPreferredSize().width, room);
            break;
        }
        int x = Math.max(s.x + i.left, Math.min(d.getX(), s.x + s.width - i.right - want.width)), y = Math.max(s.y + i.top, Math.min(d.getY(), s.y + s.height - i.bottom - want.height));
        if (x != d.getX() || y != d.getY()) d.setBounds(x, y, want.width, want.height);
        else if (!d.getSize().equals(want)) d.setSize(want);
        d.validate();
    }

    private static void layout(Container c) {
        c.doLayout();
        for (Component x : c.getComponents()) if (x instanceof Container inner) layout(inner);
    }

    static void onEscape(JDialog d) {
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
    }
}
