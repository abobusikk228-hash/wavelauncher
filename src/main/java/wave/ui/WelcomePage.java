package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import java.awt.*;

/** Первый запуск: ник и первая сборка. */
final class WelcomePage extends JPanel {
    WelcomePage(MainWindow win) {
        super(new BorderLayout());
        setOpaque(false);
        WaveHeader sea = new WaveHeader("insets 0, wrap, align 50% 42%, gap 0, hidemode 3", "[480!,fill]", "");
        sea.setAccent(BlockArt.WATER.accent);
        sea.set(.2, true);
        sea.setHero(BlockArt.WATER, "growx 0, center, gapbottom 14");
        Ui.Glass card = new Ui.Glass("insets 20 26 22 26, gap 0, wrap, hidemode 3", "[grow,fill]", "");
        card.snowy = true;
        sea.add(card);
        JLabel t = Ui.label(t("Соберём первую сборку"), Theme.display(27f), Theme.text);
        t.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(t, "gapbottom 18");

        JTextField nick = Ui.field("", t("Ник в игре, латиницей"));
        nick.setFont(Theme.body(15f));
        JLabel wrong = Ui.label(t("От 3 до 16 знаков: латинские буквы, цифры, подчёркивание"), Theme.body(12.5f), Theme.danger);
        wrong.setVisible(false);
        if (Account.active() == null) {
            card.add(nick, "h 42!");
            card.add(wrong, "gaptop 6");
        }
        String[] latest = {null};
        Ui.Btn go = Ui.main(t("Играть в последнюю версию"), "play", null);
        go.setFont(Theme.bold(15f));
        java.util.function.BooleanSupplier account = () -> {
            if (Account.active() != null) return true;
            String n = nick.getText().strip();
            boolean ok = Account.validName(n);
            wrong.setVisible(!ok);
            sea.revalidate();
            if (!ok) {
                nick.requestFocusInWindow();
                return false;
            }
            try {
                Account.put(Account.offline(n));
                return true;
            } catch (java.io.IOException e) {
                win.toast(t("Профиль не сохранился. {0}", Ui.reason(e)), true);
                return false;
            }
        };
        go.addActionListener(e -> {
            if (!account.getAsBoolean()) return;
            Ui.bg(() -> Instance.create(Versions.latestRelease(), Versions.latestRelease(), Loader.VANILLA, null, "water"), i -> {
                win.reload(i);
                win.play(i, GameLauncher.Target.MENU, false);
            }, x -> win.toast(t("Список версий не загрузился. {0}", Ui.reason(x)), true));
        });
        nick.addActionListener(e -> go.doClick());
        card.add(go, "h 46!, gaptop 10");
        JPanel two = new JPanel(new MigLayout("insets 0, gap 8", "[grow,fill,sg][grow,fill,sg]", ""));
        two.setOpaque(false);
        two.add(Ui.button(t("Выбрать версию и моды"), null, () -> {
            if (account.getAsBoolean()) win.openNew(false);
        }));
        two.add(Ui.button(t("Войти в аккаунт"), null, win::openAccounts));
        card.add(two, "gaptop 8");
        card.add(Ui.button(t("Зайти к другу по коду"), "friends", () -> {
            if (account.getAsBoolean()) win.openJoin();
        }), "gaptop 8");
        add(sea);
        Ui.bg(Versions::latestRelease, v -> {
            latest[0] = v;
            go.setText(t("Играть в {0}", v));
        }, x -> { });
    }
}
