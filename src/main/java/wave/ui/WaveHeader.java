package wave.ui;

import net.miginfocom.swing.MigLayout;
import wave.core.Settings;

import javax.swing.*;
import java.awt.*;

/** Шапка с водой из крупных пикселей. Уровень воды показывает ход загрузки. */
class WaveHeader extends JPanel {
    private static final int CELL = 6;
    static final double IDLE = .24;
    private Color accent = Theme.accent;
    private double level = IDLE, target = IDLE, phase = 1.2;
    private boolean moving;
    private JLabel hat;
    private final Timer timer = new Timer(50, e -> step());

    WaveHeader(String layout, String cols, String rows) {
        super(new MigLayout(layout, cols, rows));
        setOpaque(false);
    }

    /** Большой кубик над волнами. В праздники на нём шапка, а по сторонам ёлка и снеговик. */
    void setHero(BlockArt art, String more) {
        hat = new JLabel(art.icon(120));
        add(hat, more);
    }

    void setAccent(Color c) {
        accent = c;
        repaint();
    }

    /** level 0..1; moving включает движение волны. */
    void set(double level, boolean moving) {
        target = Math.max(0, Math.min(1, level));
        this.moving = moving;
        if (!Settings.get().waves) {
            this.level = target;
            repaint();
        } else if (!timer.isRunning() && isDisplayable()) timer.start();
    }

    private void step() {
        if (hat != null && Holiday.on()) {
            // Сугробы стоят, а снег двигает Holiday
            level = target;
            timer.stop();
            repaint();
            return;
        }
        level += (target - level) * .16;
        if (moving) phase += .09;
        if (!isShowing() || !moving && Math.abs(target - level) < .004) {
            if (!moving) level = target;
            if (!isShowing() || !moving) timer.stop();
        }
        repaint();
    }

    @Override public void addNotify() {
        super.addNotify();
        Holiday.watch(this);
        if (hat == null) Backdrop.shade(this, true);
        if (moving) timer.start();
    }

    @Override public void removeNotify() {
        timer.stop();
        Holiday.leave(this);
        Backdrop.shade(this, false);
        super.removeNotify();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        int w = getWidth(), h = getHeight();
        if (Backdrop.behind(this) != null) {
            g2.dispose();
            return;
        }
        g2.setColor(Theme.surface);
        g2.fillRect(0, 0, w, h);
        boolean festive = Holiday.on();
        if (festive) Holiday.snow(g2, w, h, 0, Theme.surface);
        // Когда вода поднимается к надписям, снег на волнах тает: белый край мешал бы их читать
        double snow = festive ? hat != null ? 1 : Math.max(0, Math.min(1, (.32 - level) / .06)) : 0;
        layer(g2, w, h, level + .10, .14, 2.1, .7, .3 * snow);
        if (festive && hat != null) scene(g2, w, h);
        layer(g2, w, h, level, .27, 0, 1, .85 * snow);
        if (festive) Holiday.garland(g2, w, hat == null ? 3 : 4);
        g2.dispose();
    }

    @Override protected void paintChildren(Graphics g) {
        super.paintChildren(g);
        if (hat != null) Holiday.hat(g, hat.getX() + (hat.getWidth() - 120) / 2, hat.getY(), 120);
    }

    /** Ёлка с подарками слева от середины и снеговик справа, если поля достаточно широкие. */
    private void scene(Graphics2D g, int w, int h) {
        int side = (w - 440) / 2, dot = side >= 190 ? 6 : side >= 90 ? 4 : 0;
        if (dot == 0) return;
        stand(g, Holiday.TREE, side / 2 - 8 * dot, w, h, dot);
        if (side >= 190) stand(g, Holiday.GIFT, side / 2 + 8 * dot, w, h, 4);
        stand(g, Holiday.SNOWMAN, w - side / 2 - 5 * dot, w, h, dot);
        if (side >= 190) stand(g, Holiday.SMALL_GIFT, w - side / 2 - 12 * dot, w, h, 4);
    }

    private void stand(Graphics2D g, String[] s, int x, int w, int h, int dot) {
        Holiday.sprite(g, s, x, crest(x + Holiday.width(s, dot) / 2, h, level, 0, 1) - Holiday.height(s, dot) + 2 * dot, dot);
    }

    /** Высота, на которой в этом месте кончается вода. */
    private int crest(int x, int h, double lvl, double shift, double speed) {
        // Сугробы с ёлкой стоят на месте
        double i = Math.floorDiv(x, CELL), t = (hat != null && Holiday.on() ? 1.2 : phase) * speed + shift;
        double y = lvl * (h + 12) + 8 * Math.sin(i * .17 + t) + 5 * Math.sin(i * .071 - t * .6);
        return h - (int) Math.round(y / CELL) * CELL;
    }

    private void layer(Graphics2D g, int w, int h, double lvl, double alpha, double shift, double speed, double snow) {
        Color fill = Theme.mix(Theme.surface, accent, alpha), foam = Theme.mix(Theme.surface, accent, Math.min(1, alpha * 2));
        Color white = Theme.mix(foam, Theme.dark ? new Color(0xF7FCFD) : Color.WHITE, snow);
        for (int x = 0; x < w; x += CELL) {
            int top = crest(x, h, lvl, shift, speed);
            if (top >= h) continue;
            g.setColor(fill);
            g.fillRect(x, Math.max(0, top), CELL, h - Math.max(0, top));
            if (top >= 0) {
                g.setColor(white);
                g.fillRect(x, top, CELL, snow > 0 ? CELL * (1 + (int) (BlockArt.noise(x / CELL / 2, (int) (shift * 10), 61) * 2.4)) : CELL);
            }
        }
    }
}
