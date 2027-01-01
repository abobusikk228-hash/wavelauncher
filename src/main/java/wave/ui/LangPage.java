package wave.ui;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/** Самый первый вопрос лаунчера: на каком языке говорить. */
final class LangPage extends JPanel {
    LangPage(Consumer<Lang> chosen) {
        super(new BorderLayout());
        setOpaque(false);
        WaveHeader sea = new WaveHeader("insets 0, wrap, align 50% 42%, gap 0", "[380!,fill]", "");
        sea.setAccent(BlockArt.WATER.accent);
        sea.set(.2, true);
        sea.setHero(BlockArt.WATER, "growx 0, center, gapbottom 16");
        Ui.Glass card = new Ui.Glass("insets 20 26 22 26, gap 0, wrap", "[grow,fill]", "");
        card.snowy = true;
        sea.add(card);
        Lang system = Lang.system();
        // Вопрос на языке системы и на английском: хотя бы один человек поймёт
        String ask = system.say("Выбери язык"), english = Lang.EN.say("Выбери язык");
        JLabel title = Ui.label(ask, Theme.display(27f), Theme.text);
        title.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(title, "gapbottom " + (ask.equals(english) ? 20 : 4));
        if (!ask.equals(english)) {
            JLabel second = Ui.label(english, Theme.body(14f), Theme.muted);
            second.setHorizontalAlignment(SwingConstants.CENTER);
            card.add(second, "gapbottom 20");
        }
        for (Lang l : Lang.values()) {
            Ui.Btn b = l == system ? Ui.main(l.title, null, () -> chosen.accept(l)) : Ui.button(l.title, null, () -> chosen.accept(l));
            b.setFont(Theme.bold(15f));
            card.add(b, "h 44!, gaptop 8");
            if (l == system) SwingUtilities.invokeLater(b::requestFocusInWindow);
        }
        add(sea);
    }
}
