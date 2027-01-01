package wave.ui;

import static wave.core.Lang.key;
import static wave.core.Lang.t;

import javax.swing.*;
import java.awt.*;

/** Главная кнопка: углы срезаны ступенькой, цвет берётся от блока сборки. */
final class PlayButton extends JButton {
    enum State {
        PLAY(key("Играть"), "play"), CANCEL(key("Отмена"), "x"), STOP(key("Остановить"), "stop");

        final String text, icon;

        State(String text, String icon) {
            this.text = text;
            this.icon = icon;
        }
    }

    private Color accent = Theme.accent;
    private State state;

    PlayButton(Runnable action) {
        setFont(Theme.display(21f));
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setIconTextGap(10);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setPreferredSize(new Dimension(226, 66));
        setMinimumSize(getPreferredSize());
        addActionListener(e -> action.run());
        show(State.PLAY, Theme.accent);
    }

    void show(State s, Color accent) {
        if (state == s && this.accent.equals(accent)) return;
        state = s;
        this.accent = accent;
        Color fg = s == State.PLAY ? ink(accent) : Theme.text;
        setForeground(fg);
        setText(t(s.text));
        setIcon(Theme.icon(s.icon, 24, fg));
        repaint();
    }

    State state() {
        return state;
    }

    /** Тёмный или светлый текст: тот, что лучше читается на этом цвете. */
    static Color ink(Color c) {
        double l = lum(c), dark = (l + .05) / (lum(new Color(0x0B1A20)) + .05), light = 1.05 / (l + .05);
        return dark >= light ? new Color(0x0B1A20) : Color.WHITE;
    }

    private static double lum(Color c) {
        double[] v = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) v[i] = v[i] <= .03928 ? v[i] / 12.92 : Math.pow((v[i] + .055) / 1.055, 2.4);
        return .2126 * v[0] + .7152 * v[1] + .0722 * v[2];
    }

    private static Polygon stepped(int x, int y, int w, int h) {
        int s = 4, r = x + w, b = y + h;
        return new Polygon(
                new int[]{x + 2 * s, r - 2 * s, r - 2 * s, r - s, r - s, r, r, r - s, r - s, r - 2 * s, r - 2 * s, x + 2 * s, x + 2 * s, x + s, x + s, x, x, x + s, x + s, x + 2 * s},
                new int[]{y, y, y + s, y + s, y + 2 * s, y + 2 * s, b - 2 * s, b - 2 * s, b - s, b - s, b, b, b - s, b - s, b - 2 * s, b - 2 * s, y + 2 * s, y + 2 * s, y + s, y + s}, 20);
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        boolean hot = getModel().isRollover(), down = getModel().isPressed() && getModel().isArmed();
        Color base = state == State.PLAY ? accent : Theme.dark ? new Color(0x3B4B5E) : new Color(0xD3DEE9);
        if (hot) base = Theme.mix(base, Color.WHITE, .12);
        int w = getWidth(), h = getHeight(), lip = 6, y = down ? lip - 2 : 0, s = 4;
        // Тень на лесу и нижняя грань, как у блока; при нажатии кнопка «проседает»
        g2.setColor(new Color(0, 0, 0, 70));
        g2.fill(stepped(0, lip + 2, w, h - lip - 2));
        g2.setColor(Theme.mix(base, Color.BLACK, .5));
        g2.fill(stepped(0, lip, w, h - lip - 2));
        Shape face = stepped(0, y, w, h - lip - 2);
        g2.setColor(base);
        g2.fill(face);
        Shape clip = g2.getClip();
        g2.clip(face);
        int fh = h - lip - 2;
        // Крапинки, как на текстуре блока
        for (int cy = 0; cy < fh / s; cy++) for (int cx = 0; cx < w / s; cx++) {
            double n = BlockArt.noise(cx, cy, 31);
            if (n > .3 && n < .72) continue;
            g2.setColor(n > .5 ? new Color(255, 255, 255, n > .88 ? 34 : 18) : new Color(0, 0, 0, n < .12 ? 26 : 14));
            g2.fillRect(cx * s, y + cy * s, s, s);
        }
        g2.setColor(new Color(255, 255, 255, 95));
        g2.fillRect(2 * s, y, w - 4 * s, s);
        g2.fillRect(0, y + 2 * s, s, fh - 4 * s);
        g2.fillRect(s, y + s, s, s);
        g2.setColor(new Color(0, 0, 0, 48));
        g2.fillRect(2 * s, y + fh - s, w - 4 * s, s);
        g2.fillRect(w - s, y + 2 * s, s, fh - 4 * s);
        g2.fillRect(w - 2 * s, y + fh - 2 * s, s, s);
        g2.setClip(clip);
        if (Ui.ring(this)) {
            g2.setColor(Theme.text);
            g2.setStroke(new BasicStroke(2));
            g2.draw(stepped(1, y + 1, w - 3, fh - 3));
        }
        g2.translate(0, y - lip / 2 - 1);
        super.paintComponent(g2);
        g2.translate(0, 1 + lip / 2);
        if (Holiday.winter()) Holiday.cap(g2, 8, 0, w - 16, 4, 3);
        g2.dispose();
    }
}
