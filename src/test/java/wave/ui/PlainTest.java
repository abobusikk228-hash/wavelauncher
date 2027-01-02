package wave.ui;

import org.junit.jupiter.api.*;

import javax.swing.*;
import javax.swing.plaf.basic.BasicHTML;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Названия серверов, сборок и модов приходят от чужих людей. Разметка в них не должна превращаться в картинку с чужого адреса. */
class PlainTest {
    private static final String EVIL = "<html><img src='http://127.0.0.1:9/x.png'>";

    @BeforeAll static void look() {
        Theme.apply(true);
    }

    @Test void foreignMarkupStaysText() {
        JToolTip tip = new JToolTip();
        tip.setTipText(EVIL);
        assertNull(tip.getClientProperty(BasicHTML.propertyKey));
        List<JComponent> all = List.of(new JLabel(EVIL), new JButton(EVIL), new JToggleButton(EVIL), new JCheckBox(EVIL), new JRadioButton(EVIL), new JMenuItem(EVIL),
                new JMenu(EVIL), new JCheckBoxMenuItem(EVIL), new JRadioButtonMenuItem(EVIL), Ui.label(EVIL, Theme.body(13f), Theme.text), Ui.button(EVIL, null, () -> {}));
        for (JComponent c : all) assertNull(c.getClientProperty(BasicHTML.propertyKey), c.getClass().getName());
        for (JComponent c : List.of(new JLabel(), new JButton(), new JMenuItem())) {
            if (c instanceof JLabel l) l.setText(EVIL);
            else ((AbstractButton) c).setText(EVIL);
            assertNull(c.getClientProperty(BasicHTML.propertyKey), "текст, который поменяли позже: " + c.getClass().getName());
        }
        JComboBox<String> box = new JComboBox<>(new String[]{EVIL});
        var cell = (JComponent) box.getRenderer().getListCellRendererComponent(new JList<>(new String[]{EVIL}), EVIL, 0, true, false);
        assertNull(cell.getClientProperty(BasicHTML.propertyKey), "строка списка");
    }

    @Test void longTipsAreWrapped() {
        assertEquals("раз два\nтри", Ui.wrap("раз два три", 8));
        for (String l : Ui.wrap("слово ".repeat(40), 50).split("\n")) assertTrue(l.length() <= 50, l);
    }
}
