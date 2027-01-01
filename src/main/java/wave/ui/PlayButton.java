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
        setFont(Theme.display(19f));
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setIconTextGap(10);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setPreferredSize(new Dimension(196, 54));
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
        setIcon(Theme.icon(s.icon, 22, fg));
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
        Color base = state == State.PLAY ? accent : Theme.mix(Theme.raised, Theme.text, .12);
        int w = getWidth(), h = getHeight(), lip = down ? 0 : 4;
        // Нижняя грань, как у блока; при нажатии кнопка «проседает»
        g2.setColor(Theme.mix(base, Color.BLACK, .35));
        g2.fill(stepped(0, 4, w, h - 4));
        g2.setColor(Theme.mix(base, Color.WHITE, hot ? .14 : 0));
        g2.fill(stepped(0, 4 - lip, w, h - 4));
        if (Ui.ring(this)) {
            g2.setColor(Theme.text);
            g2.setStroke(new BasicStroke(2));
            g2.draw(stepped(1, 5 - lip, w - 3, h - 7));
        }
        g2.translate(0, 2 - lip);
        super.paintComponent(g2);
        if (Holiday.on()) {
            g2.translate(0, 2);
            Holiday.cap(g2, 8, 0, w - 16, 4, 3);
        }
        g2.dispose();
    }
}
