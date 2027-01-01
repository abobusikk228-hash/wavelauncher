package wave.ui;

import static wave.core.Lang.*;

import net.miginfocom.swing.MigLayout;
import wave.core.*;
import wave.core.Skin.Part;
import wave.core.Skin.Spot;
import wave.core.Wardrobe.*;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;
import java.util.List;
import java.util.function.*;

/** Мастерская скина: слева человечек, справа вещи или кисти. */
final class SkinEditor extends JPanel implements SkinCanvas.Hand {
    private enum Tool {
        PENCIL("pencil", key("Карандаш"), 'B'), ERASER("eraser", key("Ластик"), 'E'), FILL("bucket", key("Заливка"), 'G'), PICK("pipette", key("Пипетка"), 'I'), LIGHTER("lighter", key("Светлее"), 'L'), DARKER("darker", key("Темнее"), 'D');

        final String icon, title;
        final char key;

        Tool(String icon, String title, char key) {
            this.icon = icon;
            this.title = title;
            this.key = key;
        }
    }

    private static final int SIDE = 316;
    private static final int[] PALETTE = {0xFFFFFF, 0xC4C9CE, 0x868E96, 0x4B5259, 0x1B1A1E, 0xF2C9A1, 0xC98E5E, 0x7F4F2E, 0x3B2419, 0xE9CB7F,
            0xC23B3B, 0xE5793A, 0xEBC04A, 0x7DB04B, 0x2F7D57, 0x3FB0B5, 0x3B7BC4, 0x2B3F73, 0x7C52A8, 0xDE7FA8};

    private final MainWindow win;
    private final Costume skin;
    private final SkinCanvas canvas = new SkinCanvas(this);
    private final JTextField name;
    private final Ui.Btn undo, redo, dice;
    private final Deque<Costume.State> before = new ArrayDeque<>(), after = new ArrayDeque<>();
    private final Ui.Column side = new Ui.Column("insets 0 0 16 4, wrap, gap 0");
    private final Ui.Segments<Boolean> arms;
    private Costume.State start, saved;
    private String savedName;
    private int[] plain, pixels;

    private boolean drawing, over, mirror = true, alive = true;
    private Tool tool = Tool.PENCIL;
    private Slot slot = Slot.HAIR;
    private int color = 0x3FB0B5;
    private final List<Integer> recent = new ArrayList<>();
    private final Set<Integer> stroke = new HashSet<>();
    private boolean fresh;

    /** fresh: скин ещё ни разу не сохраняли. */
    SkinEditor(MainWindow win, Costume skin, boolean fresh, boolean draw) {
        super(new MigLayout("insets 30 16 16 16, gap 0", "[grow,fill]14[" + (SIDE + 34) + "!,fill]", "[]14[grow,fill]"));
        this.win = win;
        this.skin = skin;
        this.fresh = fresh;
        setOpaque(false);
        saved = skin.state();
        savedName = skin.name;
        drawing = draw;
        // На чужой картинке сразу полезнее примерить вещь, чем искать, где кожа
        if (skin.opened()) slot = Slot.HAT;
        refresh();

        JPanel head = new Ui.Shade("insets 0", "[]8[grow,fill]12[]4[]12[]8[]", "[]");
        head.add(Ui.button("", "back", this::done).tip(t("К списку скинов")));
        name = Ui.field(skin.name, t("Название"));
        name.setFont(Theme.bold(15f));
        head.add(name, "h 36!, wmin 80, wmax 320");
        undo = Ui.button("", "undo", this::undo).tip(t("Отменить"));
        redo = Ui.button("", "redo", this::redo).tip(t("Повторить"));
        head.add(undo);
        head.add(redo);
        head.add(Ui.button(t("Готово"), null, this::done));
        head.add(Ui.main(t("Надеть"), "shirt", () -> {
            if (store()) SkinsPage.wear(win, skin);
        }));
        add(head, "spanx 2, wrap");

        Ui.Glass left = new Ui.Glass("insets 10, gap 0, wrap", "[grow,fill]", "[grow,fill]10[]");
        left.snowy = true;
        left.add(canvas, "grow, wmin 200, hmin 200");
        JPanel foot = Ui.panel("insets 0", "[]push[]0[]0[]", "[]");
        arms = new Ui.Segments<>(v -> {
            change(() -> skin.arms(v));
            panel();
        });
        arms.option(false, t("Обычные руки")).option(true, t("Узкие")).set(skin.slim, false);
        foot.add(arms);
        boolean[] walking = {false};
        Ui.Btn[] walk = new Ui.Btn[1];
        walk[0] = Ui.iconButton("play", t("Пройтись"), () -> {
            walking[0] = !walking[0];
            canvas.walk(walking[0]);
            walk[0].setIcon(Theme.icon(walking[0] ? "stop" : "play", 18, Theme.text));
        });
        foot.add(walk[0]);
        boolean[] map = {false};
        Ui.Btn[] net = new Ui.Btn[1];
        Ui.Btn turn = Ui.iconButton("turn", t("Вернуть вид"), canvas::reset);
        net[0] = Ui.iconButton("net", t("Развёртка"), () -> {
            map[0] = !map[0];
            canvas.flat(map[0]);
            net[0].setIcon(Theme.icon(map[0] ? "cube" : "net", 18, Theme.text));
            net[0].setToolTipText(map[0] ? t("Фигура") : t("Развёртка"));
            net[0].getAccessibleContext().setAccessibleName(net[0].getToolTipText());
            walk[0].setEnabled(!map[0]);
            turn.setEnabled(!map[0]);
        });
        foot.add(net[0]);
        foot.add(turn);
        left.add(foot);
        add(left);

        Ui.Glass right = new Ui.Glass("insets 12 14 0 2, gap 0, wrap", "[grow,fill]", "[]12[grow,fill]");
        right.snowy = true;
        Ui.Segments<Boolean> mode = new Ui.Segments<>(d -> {
            drawing = d;
            panel();
        });
        mode.option(false, t("Собрать")).option(true, t("Нарисовать")).set(drawing, false);
        JPanel top = Ui.panel("insets 0", "[]push[]", "[]");
        top.add(mode);
        dice = Ui.iconButton("dice", t("Случайный скин"), () -> {
            change(() -> {
                skin.picks.clear();
                skin.picks.putAll(Wardrobe.random(new Random()));
            });
            panel();
        });
        top.add(dice);
        right.add(top, "wmax " + SIDE);
        right.add(Ui.scroll(side), "wmin 0");
        add(right);
        keys();
        panel();
        history();
    }

    private void keys() {
        int menu = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bind(KeyEvent.VK_Z, menu, this::undo);
        bind(KeyEvent.VK_Z, menu | InputEvent.SHIFT_DOWN_MASK, this::redo);
        bind(KeyEvent.VK_Y, menu, this::redo);
        bind(KeyEvent.VK_S, menu, () -> {
            if (store()) win.toast(t("«{0}» сохранён", skin.name), false);
        });
        for (Tool x : Tool.values()) bind(x.key, 0, () -> {
            if (drawing) tool(x);
        });
    }

    private void bind(int code, int with, Runnable action) {
        KeyStroke k = KeyStroke.getKeyStroke(code, with);
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(k, k);
        getActionMap().put(k, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                // В поле ввода буквы остаются буквами, а Ctrl+Z отменяет набранное
                if (alive && !(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() instanceof javax.swing.text.JTextComponent)) action.run();
            }
        });
    }

    // ---------- Скин и отмена ----------

    private void refresh() {
        plain = skin.plain();
        pixels = skin.pixels();
        canvas.changed();
    }

    /** Одно действие, которое можно отменить. */
    private void change(Runnable r) {
        Costume.State was = skin.state();
        r.run();
        remember(was);
        refresh();
    }

    private void remember(Costume.State was) {
        if (was.equals(skin.state())) return;
        before.push(was);
        while (before.size() > 200) before.removeLast();
        after.clear();
        history();
    }

    private void undo() {
        step(before, after);
    }

    private void redo() {
        step(after, before);
    }

    private void step(Deque<Costume.State> from, Deque<Costume.State> to) {
        if (from.isEmpty() || start != null) return;
        to.push(skin.state());
        skin.restore(from.pop());
        arms.set(skin.slim, false);
        refresh();
        history();
        panel();
    }

    private void history() {
        undo.setEnabled(!before.isEmpty());
        redo.setEnabled(!after.isEmpty());
    }

    private boolean dirty() {
        return !skin.state().equals(saved) || !title().equals(savedName);
    }

    private String title() {
        String n = name.getText().strip();
        return n.isEmpty() ? savedName : n;
    }

    /** Сохраняет; false, если не вышло. */
    private boolean store() {
        skin.name = title();
        try {
            if (fresh || dirty()) skin.save();
        } catch (IOException e) {
            win.toast(t("Не сохранилось. {0}", Ui.reason(e)), true);
            return false;
        }
        fresh = false;
        saved = skin.state();
        savedName = skin.name;
        win.shelfChanged();
        return true;
    }

    private void done() {
        if (!store()) return;
        win.openSkins();
    }

    /** Уходим со страницы без кнопки «Готово»: сделанное не должно пропасть. False, если надо остаться. */
    boolean leave() {
        if (dirty()) {
            if (store()) SwingUtilities.invokeLater(() -> win.toast(t("«{0}» сохранён", skin.name), false));
            else if (!Ui.confirm(win.frame, t("Скин не сохранился"), t("Если уйти сейчас, всё, что изменено, пропадёт."), t("Уйти"))) return false;
        }
        alive = false;
        return true;
    }

    // ---------- Рука художника ----------

    @Override public int[] pixels() {
        return pixels;
    }

    @Override public boolean slim() {
        return skin.slim;
    }

    @Override public boolean drawing() {
        return drawing;
    }

    @Override public boolean over() {
        return over;
    }

    @Override public boolean mirror() {
        return mirror && tool != Tool.PICK;
    }

    @Override public void down(Spot s) {
        if (tool == Tool.PICK) {
            int c = pixels[s.index()];
            if (c >>> 24 == 0) return;
            color = c & 0xFFFFFF;
            tool(Tool.PENCIL);
            return;
        }
        start = skin.state();
        stroke.clear();
        if (tool == Tool.FILL) {
            // Заливка срабатывает один раз за нажатие
            fill(s);
            if (mirror) {
                Spot m = Skin.spot(Skin.mirror(s.index(), skin.slim), skin.slim);
                if (!stroke.contains(m.index())) fill(m);
            }
            done(stroke);
        } else move(s);
        if (tool != Tool.ERASER && tool != Tool.LIGHTER && tool != Tool.DARKER) used();
    }

    @Override public void move(Spot s) {
        if (start == null || tool == Tool.FILL) return;
        Set<Integer> now = new HashSet<>();
        for (int i : mirror ? new int[]{s.index(), Skin.mirror(s.index(), skin.slim)} : new int[]{s.index()}) {
            if (!stroke.add(i)) continue;
            int c = pixels[i];
            switch (tool) {
                case PENCIL -> skin.paint(i, 0xFF000000 | paint(i));
                case ERASER -> skin.erase(i, plain);
                case LIGHTER, DARKER -> {
                    if (c >>> 24 == 0) continue;
                    skin.paint(i, 0xFF000000 | Wardrobe.tone(c & 0xFFFFFF, tool == Tool.LIGHTER ? .09 : -.09));
                }
                default -> { }
            }
            now.add(i);
        }
        if (!now.isEmpty()) done(now);
    }

    private int paint(int i) {
        return Settings.get().roughBrush ? Wardrobe.rough(color, i) : color;
    }

    private void done(Set<Integer> points) {
        pixels = skin.pixels();
        canvas.changed();
    }

    /** Красит похожие точки, которые касаются этой, в пределах одной грани. */
    private void fill(Spot s) {
        int from = pixels[s.index()];
        Deque<Spot> todo = new ArrayDeque<>(List.of(s));
        Set<Spot> seen = new HashSet<>(todo);
        while (!todo.isEmpty()) {
            Spot p = todo.pop();
            skin.paint(p.index(), 0xFF000000 | paint(p.index()));
            stroke.add(p.index());
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = p.x() + d[0], y = p.y() + d[1];
                if (x < 0 || y < 0 || x >= p.box().width(p.side()) || y >= p.box().height(p.side())) continue;
                Spot q = new Spot(p.box(), p.side(), x, y);
                if (alike(from, pixels[q.index()]) && seen.add(q)) todo.push(q);
            }
        }
    }

    private static boolean alike(int a, int b) {
        if (a >>> 24 == 0 || b >>> 24 == 0) return a >>> 24 == b >>> 24;
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)) < 75;
    }

    @Override public void up() {
        if (start == null) return;
        Costume.State was = start;
        start = null;
        remember(was);
        if (clean != null) clean.setVisible(skin.painted());
    }

    // ---------- Правая сторона ----------

    private void panel() {
        // Пока рисуют по телу, верхний слой не мешает
        canvas.look.over = !drawing || over;
        if (!drawing) canvas.look.hidden.clear();
        clean = null;
        dice.setVisible(!drawing && !skin.opened());
        // Кто работает с клавиатуры, остаётся на той же кнопке
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        String at = focus instanceof AbstractButton && SwingUtilities.isDescendingFrom(focus, side) ? focus.getAccessibleContext().getAccessibleName() : null;
        side.removeAll();
        if (drawing) brushes();
        else wardrobe();
        if (at != null) focus(side, at);
        side.revalidate();
        side.repaint();
        canvas.repaint();
    }

    private static boolean focus(Container c, String name) {
        for (Component x : c.getComponents()) {
            if (x instanceof AbstractButton && name.equals(x.getAccessibleContext().getAccessibleName())) return x.requestFocusInWindow();
            if (x instanceof Container k && focus(k, name)) return true;
        }
        return false;
    }

    // Собрать

    private int request;
    /** Прошлые картинки: пока рисуются новые, плитки не мигают. */
    private final Map<Style, BufferedImage> seen = new HashMap<>();

    private void wardrobe() {
        side.add(new Chips(), "wmin 0");
        Pick now = skin.picks.get(slot);
        JLabel chosen = Ui.title("");
        side.add(chosen, "gaptop 14, gapbottom 8, wmin 0");
        boolean face = slot.ordinal() <= Slot.HAIR.ordinal() || slot == Slot.HAT || slot == Slot.GLASSES;
        int w = (SIDE - 3 * 6) / 4, h = face ? w : 104;
        JPanel grid = new JPanel(new MigLayout("insets 0, gap 6, wrap 4", "[" + w + "!][" + w + "!][" + w + "!][" + w + "!]", ""));
        grid.setOpaque(false);
        List<Style> styles = new ArrayList<>(slot.styles());
        if (!slot.needed() || skin.opened()) styles.add(0, null);
        List<Tile> tiles = new ArrayList<>();
        for (Style s : styles) {
            Tile x = new Tile(s, s == null ? now == null : now != null && now.style == s);
            x.image = seen.get(s);
            tiles.add(x);
            grid.add(x, "h " + h + "!, growx");
        }
        String title = now == null ? none() : t(now.style.title);
        // В немецком существительные всегда с большой буквы
        chosen.setText(t(slot.title) + ": " + (Lang.now() == Lang.DE ? title : title.toLowerCase(Lang.now().locale())));
        side.add(grid);
        if (now != null && now.style.colors > 0) {
            colors(now.style.colors > 1 ? t("Главный цвет") : t("Цвет"), true, now);
            if (now.style.colors > 1) colors(slot == Slot.HAIR ? t("Кончики") : t("Второй цвет"), false, now);
        }
        thumbs(tiles, face, w, h);
    }

    private String none() {
        return skin.opened() ? t("Как было") : t("Нет");
    }

    /** Картинки вещей рисуются в фоне: каждая показывает этого же человечка в другой вещи. */
    private void thumbs(List<Tile> tiles, boolean face, int w, int h) {
        int mine = ++request;
        double k = getGraphicsConfiguration() == null ? 1 : getGraphicsConfiguration().getDefaultTransform().getScaleX();
        Map<Slot, Pick> picks = new EnumMap<>(Slot.class);
        picks.putAll(skin.picks);
        Slot at = slot;
        Costume.State now = skin.state();
        List<Style> styles = tiles.stream().map(x -> x.style).toList();
        Ui.bg(() -> {
            List<BufferedImage> r = new ArrayList<>();
            for (Style s : styles) {
                Map<Slot, Pick> m = new EnumMap<>(Slot.class);
                m.putAll(picks);
                if (s == null) m.remove(at);
                else m.put(at, m.containsKey(at) ? m.get(at).with(s) : new Pick(s));
                // Шапка и маска закрывают то, что выбирают под ними
                if (at.ordinal() <= Slot.HAIR.ordinal()) m.remove(Slot.HAT);
                if (at.ordinal() <= Slot.BEARD.ordinal()) m.remove(Slot.GLASSES);
                if (at == Slot.BROWS || at == Slot.EYES) m.computeIfPresent(Slot.HAIR, (q, p) -> p.style == Style.CURTAINS || p.style == Style.LONG ? new Pick(Style.BUZZ, p.first, p.second) : p);
                Figure.Look l = new Figure.Look();
                if (face) l.at(28, 3.05);
                if (at.ordinal() < Slot.HAIR.ordinal()) l.yaw = -14;
                if (at == Slot.BACK) l.yaw = 152;
                if (at == Slot.TOP || at == Slot.NECK || at == Slot.BACK) l.at(18.5, 1.45);
                if (at == Slot.BOTTOM || at == Slot.SHOES) l.at(7, 1.75);
                if (at == Slot.HANDS) l.at(15, 1.6).yaw(-50);
                r.add(Figure.render(skin.with(m, now.slim()), now.slim(), l, (int) Math.round(w * k), (int) Math.round(h * k)));
            }
            return r;
        }, r -> {
            if (mine != request) return;
            seen.clear();
            for (int i = 0; i < tiles.size(); i++) {
                seen.put(tiles.get(i).style, r.get(i));
                tiles.get(i).show(r.get(i));
            }
        }, Throwable::printStackTrace);
    }

    private void recolor(boolean main, int c) {
        Pick p = skin.picks.get(slot);
        // Одноцветные волосы остаются одноцветными, пока кончики не покрасили отдельно
        boolean whole = slot == Slot.HAIR && p.first == p.second;
        skin.picks.put(slot, main ? new Pick(p.style, c, whole ? c : p.second) : new Pick(p.style, p.first, c));
    }

    private void colors(String title, boolean main, Pick pick) {
        int now = main ? pick.first : pick.second;
        side.add(Ui.muted(title), "gaptop 14, gapbottom 4");
        JPanel p = Ui.panel("insets 0, gap 3, wrap 11", "", "");
        boolean own = true;
        for (int c : pick.style.palette()) {
            own &= c != now;
            p.add(new ColorBox.Swatch(c, c == now, () -> {
                change(() -> recolor(main, c));
                panel();
            }));
        }
        // Пока цвет подбирают в окошке, панель не пересобираем: окошко бы закрылось. И отмена вернёт всё одним шагом
        Costume.State was = skin.state();
        boolean[] first = {true};
        p.add(ColorBox.any(now, own, c -> {
            recolor(main, c);
            if (first[0]) remember(was);
            first[0] = false;
            refresh();
        }, this::panel));
        side.add(p, "growx 0");
    }

    /** Разделы гардероба: кнопки переносятся по строкам. */
    private final class Chips extends JPanel {
        Chips() {
            setOpaque(false);
            setLayout(null);
            for (Slot s : Slot.values()) {
                // На чужой картинке кожа закрасила бы всё остальное
                if (s == Slot.SKIN && skin.opened()) continue;
                JToggleButton b = new Chip(t(s.title), s == slot);
                b.addActionListener(e -> {
                    slot = s;
                    seen.clear();
                    panel();
                });
                add(b);
            }
        }

        private int flow(boolean place) {
            int x = 0, y = 0, row = 28;
            for (Component c : getComponents()) {
                int w = c.getPreferredSize().width;
                if (x > 0 && x + w > SIDE) {
                    x = 0;
                    y += row + 4;
                }
                if (place) c.setBounds(x, y, w, row);
                x += w + 4;
            }
            return y + row;
        }

        @Override public void doLayout() {
            flow(true);
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(SIDE, flow(false));
        }

        @Override public Dimension getMinimumSize() {
            return getPreferredSize();
        }
    }

    private static class Chip extends JToggleButton {
        Chip(String text, boolean on) {
            super(text, on);
            setFont(Theme.bold(12.5f));
            setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setForeground(on ? Theme.text : Theme.muted);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            boolean on = isSelected(), hot = getModel().isRollover();
            g2.setColor(on ? Theme.mix(Theme.surface, Theme.accent, .3) : hot ? Ui.lift(.11) : Ui.sink());
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            if (Ui.ring(this)) {
                g2.setColor(Theme.accent);
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 13, 13);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Вещь в гардеробе. style равен null у варианта «ничего». */
    private final class Tile extends JButton {
        final Style style;
        private final boolean on;
        private BufferedImage image;

        Tile(Style style, boolean on) {
            this.style = style;
            this.on = on;
            setBorder(null);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String title = style == null ? none() : t(style.title);
            setToolTipText(title);
            getAccessibleContext().setAccessibleName(title);
            addActionListener(e -> {
                change(() -> {
                    Pick p = skin.picks.get(slot);
                    if (style == null) skin.picks.remove(slot);
                    else skin.picks.put(slot, p == null ? new Pick(style) : p.with(style));
                });
                panel();
            });
        }

        void show(BufferedImage i) {
            image = i;
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            g2.setColor(getModel().isRollover() ? Ui.lift(.19) : on ? Ui.lift(.14) : Ui.sink());
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            if (image != null) {
                Shape was = g2.getClip();
                g2.clip(new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 14, 14));
                g2.drawImage(image, 0, 0, getWidth(), getHeight(), null);
                g2.setClip(was);
            }
            if (on || Ui.ring(this)) {
                g2.setColor(Theme.accent);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 13, 13);
            }
            g2.dispose();
        }
    }

    // Нарисовать

    private final Map<Tool, JToggleButton> tools = new EnumMap<>(Tool.class);
    private ColorBox box;
    private JPanel used;
    private JComponent clean;

    private void brushes() {
        JPanel line = Ui.panel("insets 0, gap 4", "", "[]");
        tools.clear();
        for (Tool x : Tool.values()) {
            JToggleButton b = new Chip("", x == tool);
            b.setIcon(Theme.icon(x.icon, 20, Theme.text));
            b.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            String tip = t(x.title) + " (" + x.key + ")";
            b.setToolTipText(tip);
            b.getAccessibleContext().setAccessibleName(t(x.title));
            b.addActionListener(e -> tool(x));
            tools.put(x, b);
            line.add(b, "w 40!, h 38!");
        }
        side.add(line, "growx 0");

        side.add(Ui.muted(t("Где рисуем")), "gaptop 14, gapbottom 4");
        Ui.Segments<Boolean> layer = new Ui.Segments<>(v -> {
            over = v;
            panel();
        });
        layer.option(false, t("На теле")).option(true, t("Поверх")).set(over, false);
        side.add(layer, "growx 0");
        JTextArea about = Ui.text(over ? t("Верхний слой чуть больше тела: на нём рисуют причёску, капюшон, куртку.") : t("Верхний слой с причёской и курткой пока спрятан."), Theme.muted);
        about.setFont(Theme.body(12f));
        about.setSize(SIDE, Short.MAX_VALUE);
        side.add(about, "wmin 0, gaptop 6, h " + about.getPreferredSize().height + "!");

        side.add(Fields.onOff(mirror, t("Обе половины сразу"), on -> {
            mirror = on;
            canvas.repaint();
        }), "gaptop 10");
        side.add(Fields.onOff(Settings.get().roughBrush, t("Живой цвет, с лёгкой неровностью"), on -> {
            Settings.get().roughBrush = on;
            Settings.get().save();
        }), "gaptop 2");

        side.add(Ui.muted(t("Цвет")), "gaptop 14, gapbottom 6");
        box = new ColorBox(120, c -> {
            color = c;
            if (tool == Tool.ERASER) tool(Tool.PENCIL);
        });
        box.set(color);
        side.add(box, "wmax " + SIDE);
        used = Ui.panel("insets 0, gap 3, wrap 10", "", "");
        side.add(used, "gaptop 8, growx 0");
        swatches();

        side.add(Ui.muted(t("Спрятать часть тела")), "gaptop 14, gapbottom 4");
        side.add(new Dummy(), "growx 0");
        Ui.Btn wipe = Ui.button(t("Стереть всё нарисованное"), "trash", () -> {
            change(skin::unpaint);
            panel();
        });
        clean = wipe;
        wipe.setVisible(skin.painted());
        side.add(wipe, "gaptop 16, growx 0, hidemode 3");
    }

    private void tool(Tool x) {
        tool = x;
        tools.forEach((k, b) -> {
            b.setSelected(k == x);
            b.repaint();
        });
        if (box != null) box.set(color);
        canvas.repaint();
    }

    /** Последние цвета стоят перед палитрой. */
    private void used() {
        recent.remove((Integer) color);
        recent.add(0, color);
        while (recent.size() > 10) recent.remove(10);
        if (used != null) swatches();
    }

    private void swatches() {
        used.removeAll();
        List<Integer> all = new ArrayList<>(recent);
        int row = all.size();
        for (int i = 0; i < all.size(); i++) swatch(all.get(i), i == row - 1 ? "wrap" : "");
        for (int c : PALETTE) swatch(c, "");
        used.revalidate();
        used.repaint();
    }

    private void swatch(int c, String more) {
        used.add(new ColorBox.Swatch(c, false, () -> {
            color = c;
            box.set(c);
            if (tool == Tool.ERASER) tool(Tool.PENCIL);
        }), more);
    }

    /** Маленький человечек: щелчок по части прячет её, чтобы дотянуться до закрытых мест. */
    private final class Dummy extends Ui.Drawn {
        private final Map<Part, Rectangle> parts = new EnumMap<>(Part.class);

        Dummy() {
            setPreferredSize(new Dimension(76, 104));
            parts.put(Part.HEAD, new Rectangle(25, 2, 26, 26));
            parts.put(Part.BODY, new Rectangle(25, 30, 26, 38));
            parts.put(Part.ARM_R, new Rectangle(10, 30, 13, 38));
            parts.put(Part.ARM_L, new Rectangle(53, 30, 13, 38));
            parts.put(Part.LEG_R, new Rectangle(25, 70, 12, 32));
            parts.put(Part.LEG_L, new Rectangle(39, 70, 12, 32));
            getAccessibleContext().setAccessibleName(t("Спрятать часть тела"));
            setToolTipText("");
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    Part p = at(e.getPoint());
                    if (p == null) return;
                    if (!canvas.look.hidden.remove(p)) canvas.look.hidden.add(p);
                    canvas.repaint();
                    repaint();
                }

                @Override public void mouseMoved(MouseEvent e) {
                    setCursor(Cursor.getPredefinedCursor(at(e.getPoint()) == null ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        private Part at(Point p) {
            for (var e : parts.entrySet()) if (e.getValue().contains(p)) return e.getKey();
            return null;
        }

        @Override public String getToolTipText(MouseEvent e) {
            Part p = at(e.getPoint());
            return p == null ? null : SkinCanvas.title(p);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            parts.forEach((p, r) -> {
                boolean off = canvas.look.hidden.contains(p);
                g2.setColor(off ? Theme.surface : Theme.mix(Theme.raised, Theme.text, .22));
                g2.fillRoundRect(r.x, r.y, r.width, r.height, 4, 4);
                if (off) {
                    g2.setColor(Theme.muted);
                    g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 4, 4);
                }
            });
            g2.dispose();
        }
    }
}
