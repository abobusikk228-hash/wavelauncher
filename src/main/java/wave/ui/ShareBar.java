package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** Полоса на странице сборки, пока друзей зовут в свой мир: что уже готово и что сделать дальше. */
final class ShareBar extends Ui.Card {
    private final Instance in;
    private final JLabel mark = new JLabel(), title = Ui.label("", Theme.bold(13.5f), Theme.text);
    private final JTextArea more = Ui.text("", Theme.muted);
    private final Ui.Btn copy, again;
    private GameWords.Steps steps;
    private boolean asked;
    private String shown = "";

    ShareBar(MainWindow win, Instance in) {
        super("insets 10 14 10 8, gap 0, hidemode 3", "[20!]12[grow,fill]12[]4[]", "[]");
        this.in = in;
        add(mark, "aligny center");
        JPanel words = Ui.panel("insets 0, wrap, gap 0, hidemode 3", "[grow,fill]", "");
        words.add(title, "wmin 0");
        more.setFont(Theme.body(12.5f));
        words.add(more, "wmin 0, gaptop 1");
        add(words, "wmin 0, aligny center");
        JPanel buttons = Ui.panel("insets 0, hidemode 3", "", "");
        // Новый адрес нужно отправить обязательно, поэтому тогда кнопка главная
        again = Ui.main(t("Скопировать приглашение"), "copy", () -> win.inviteAgain(in));
        copy = Ui.button(t("Скопировать приглашение"), "copy", () -> win.inviteAgain(in));
        buttons.add(again);
        buttons.add(copy);
        add(buttons);
        add(Ui.iconButton("x", t("Больше не пускать друзей"), () -> {
            List<String> now = win.session(in).tunnel == null ? List.of() : win.session(in).tunnel.guests();
            if (now.isEmpty() || Ui.confirm(win.frame, t("Закрыть мир для друзей?"), t("Сейчас с тобой играют: {0}. Они вылетят из мира.", String.join(", ", now)), t("Закрыть для друзей"))) win.unshare(in);
        }));
        setVisible(false);
    }

    /** Одной фразой: какие кнопки в игре открывают мир. */
    static String steps(GameWords.Steps s) {
        List<String> b = s.buttons();
        return s.toggle() ? t("Зайди в мир, нажми Esc, потом «{0}», включи «{1}» и нажми «{2}».", b.get(0), b.get(1), b.get(2)) : t("Зайди в мир, нажми Esc, потом «{0}» и «{1}».", b.get(0), b.get(1));
    }

    void sync(Session s) {
        Tunnel now = s.tunnel;
        if (now == null) {
            if (isVisible()) setVisible(false);
            return;
        }
        if (!asked) {
            asked = true;
            Ui.bg(() -> GameWords.openWorld(in), w -> steps = w, Throwable::printStackTrace);
        }
        List<String> guests = now.guests();
        String head, text, how = steps == null ? "" : steps(steps);
        Color c = Theme.text;
        if (now.address() == null) {
            head = now.problem() == null ? t("Получаю адрес для друга…") : t("Друзья пока не могут зайти");
            text = now.problem() == null ? "" : now.problem() + " " + t("Пробую снова.");
            if (now.problem() != null) c = Theme.warn;
        } else if (now.moved()) {
            head = t("Связь пропадала, и адрес теперь другой");
            text = t("Прежний код уже не работает. Отправь друзьям новое приглашение.");
            c = Theme.warn;
        } else if (s.world() > 0) {
            head = guests.isEmpty() ? t("Мир открыт, друг может заходить") : t("С тобой играют: {0}", String.join(", ", guests));
            text = guests.isEmpty() ? t("Не закрывай мир и лаунчер, пока играете.") : "";
        } else if (now.knocked()) {
            head = t("Друг уже стучится, а мир ещё закрыт");
            text = s.running() ? how : t("Нажми «Играть».") + " " + how;
            c = Theme.warn;
        } else {
            head = s.running() ? t("Осталось открыть мир") : t("Отправь приглашение другу и нажми «Играть»");
            text = how;
        }
        if (now.notice() != null) text = (text + "\n" + t("Служба e4mc сообщает: {0}", now.notice())).strip();
        boolean urgent = now.moved() && now.address() != null;
        String all = head + "\n" + text + "\n" + c.getRGB() + urgent + (now.address() != null);
        if (isVisible() && all.equals(shown)) return;
        shown = all;
        mark.setIcon(Theme.icon("friends", 20, c == Theme.text ? Theme.accent : c));
        fill = Theme.mix(Theme.surface, c == Theme.text ? Theme.accent : c, .12);
        title.setText(head);
        title.setToolTipText(guests.size() > 3 ? head : null);
        more.setText(text);
        more.setVisible(!text.isEmpty());
        again.setVisible(urgent);
        copy.setVisible(!urgent && now.address() != null);
        setVisible(true);
        revalidate();
        repaint();
    }
}
