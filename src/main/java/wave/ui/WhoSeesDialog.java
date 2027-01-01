package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;
import wave.core.PlayerSkins.*;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

/** Что увидят другие игроки: показывает, какой скин лежит под этим ником в каждом месте, где лаунчеры его ищут. */
final class WhoSeesDialog extends JDialog {
    private static final int W = 84, H = 112;
    private final MainWindow win;
    private final JPanel root = Ui.panel("insets 20 0 20 0, wrap, gap 0", "[600!,fill]", "");
    /** На невысоком экране места прокручиваются, а поле с ником остаётся на виду. */
    private final Ui.Column places = new Ui.Column("insets 0 20 0 9, wrap, gap 0") {
        @Override public Dimension getPreferredScrollableViewportSize() {
            Dimension s = getPreferredSize();
            return new Dimension(s.width, Math.min(s.height, GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds().height - 240));
        }
    };
    private final JTextField nick;
    /** Ответы на прошлый ник показывать уже не надо. */
    private int asked;

    WhoSeesDialog(MainWindow win) {
        super(win.frame, t("Кто видит мой скин"), true);
        this.win = win;
        Account who = Account.active();
        nick = Ui.field(who == null ? "" : who.name, t("Ник латиницей"));
        root.add(Ui.text(t("Minecraft сам передаёт скины только на серверах с проверкой лицензии. На остальных каждый лаунчер ищет скин по нику у себя, поэтому игроки разных лаунчеров не видят друг друга. Чтобы твой скин видели, он должен лежать там, где его ищут."), Theme.muted), "wmin 0, gapx 20 20, gapbottom 14");
        JPanel line = Ui.panel("insets 0", "[grow,fill]8[]", "");
        nick.addActionListener(e -> check());
        nick.getAccessibleContext().setAccessibleName(t("Ник"));
        line.add(nick, "h 34!");
        line.add(Ui.button(t("Проверить"), "search", this::check));
        root.add(line, "gapx 20 20, gapbottom 12");
        root.add(Ui.scroll(places, Theme.surface), "w 10");
        setContentPane(SetupTab.wrap(root));
        Ui.onEscape(this);
        check();
        setLocationRelativeTo(win.frame);
        setResizable(false);
    }

    private void check() {
        int n = ++asked;
        String name = nick.getText().strip();
        boolean valid = name.matches("[A-Za-z0-9_]{2,16}");
        places.removeAll();
        Account me = Account.active();
        boolean ely = me != null && me.ely() && me.name.equals(name);
        place(Source.ELY, name, valid, n, t("Отсюда скины берут Wavelauncher и другие лаунчеры, которые умеют Ely.by. Заведи там учётную запись с этим же ником и загрузи скин."),
                t("Открыть Ely.by"), ely ? ElyBy.UPLOAD : ElyBy.REGISTER);
        place(Source.TLAUNCHER, name, valid, n, t("Отсюда их берёт TLauncher, и сюда же смотрит Wavelauncher. Чтобы тебя видели друзья с TLauncher, нужен такой же ник и там."),
                t("Открыть TLauncher"), "https://tlauncher.org");
        place(Source.MOJANG, name, valid, n, t("Скин того, кто купил игру с этим ником. Его покажут, если в других местах ничего нет."), null, null);
        Ui.Card c = card();
        c.add(new JLabel(Theme.icon("net", 40, Theme.muted)), "spany 3, center");
        c.add(Ui.title(t("Свой сервер")), "wmin 0");
        c.add(Ui.text(t("Самый надёжный способ. Если хозяин сервера поставит SkinsRestorer, скины увидят все, с каким бы лаунчером они ни зашли. Свой скин потом ставят командой /skin."), Theme.muted), "wmin 0");
        c.add(Ui.button(t("Открыть SkinsRestorer"), "external", () -> Ui.browse("https://modrinth.com/plugin/skinsrestorer")), "growx 0, gaptop 6");
        places.add(c);
        root.revalidate();
        pack();
        // Высота абзацев известна только после первой раскладки, а посчитанная до неё запомнилась
        Ui.forget(root);
        pack();
        repaint();
    }

    private static Ui.Card card() {
        Ui.Card c = new Ui.Card("insets 8 10 10 14, wrap 2, gap 0", "[" + W + "!]14[grow,fill]", "[]4[]4[]push");
        return c;
    }

    private void place(Source from, String name, boolean valid, int n, String about, String action, String url) {
        Ui.Card c = card();
        BufferedImage[] image = new BufferedImage[1];
        JComponent figure = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                if (image[0] != null) g.drawImage(image[0], 0, 0, getWidth(), getHeight(), null);
                else {
                    Icon i = Theme.icon("shirt", 40, Theme.mix(Theme.surface, Theme.text, .25));
                    i.paintIcon(this, g, (getWidth() - i.getIconWidth()) / 2, (getHeight() - i.getIconHeight()) / 2);
                }
            }
        };
        c.add(figure, "spany 3, w " + W + "!, h " + H + "!");
        JPanel head = new JPanel(new MigLayout("insets 0", "[]10[grow]", "[]"));
        head.setOpaque(false);
        head.add(Ui.title(from == Source.MOJANG ? t("Лицензия") : from.title));
        JLabel state = Ui.muted(valid ? t("Ищу…") : t("Впиши ник"));
        head.add(state, "wmin 0");
        c.add(head, "wmin 0");
        c.add(Ui.text(about, Theme.muted), "wmin 0");
        if (action != null) c.add(Ui.button(action, "external", () -> Ui.browse(url)), "growx 0, gaptop 6");
        places.add(c, "gapbottom 8");
        if (!valid) return;
        double k = win.frame.getGraphicsConfiguration() == null ? 1 : win.frame.getGraphicsConfiguration().getDefaultTransform().getScaleX();
        Ui.bg(() -> {
            Found f = PlayerSkins.look(from, name);
            return f == null ? null : Figure.render(f.picture(), f.slim(), new Figure.Look(), (int) (W * k), (int) (H * k));
        }, i -> {
            if (n != asked) return;
            image[0] = i;
            state.setText(i == null ? t("Скина нет") : t("Скин есть"));
            state.setForeground(i == null ? Theme.muted : Theme.accent);
            figure.repaint();
        }, e -> {
            if (n != asked) return;
            state.setText(t("Не отвечает"));
            state.setToolTipText(Ui.reason(e));
        });
    }
}
