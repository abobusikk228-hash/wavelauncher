package wave.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.formdev.flatlaf.util.UIScale;
import net.miginfocom.swing.MigLayout;
import org.junit.jupiter.api.Test;

import java.awt.Dimension;
import javax.swing.*;

class ThemeTest {
    /** На Windows FlatLaf считает обычным шрифт в 12 точек, а у лаунчера он крупнее. Размеры от этого меняться не должны. */
    @Test void sizesAreTheSameOnWindows() {
        System.setProperty("flatlaf.uiScale.fontSizeDivider", "12");
        try {
            Theme.apply(true);
            assertEquals(1f, UIScale.getUserScaleFactor());
            JPanel p = new JPanel(new MigLayout("insets 10"));
            p.add(new JLabel("x"), "w 100!, h 50!");
            assertEquals(new Dimension(120, 70), p.getPreferredSize());
        } finally {
            System.clearProperty("flatlaf.uiScale.fontSizeDivider");
        }
    }
}
