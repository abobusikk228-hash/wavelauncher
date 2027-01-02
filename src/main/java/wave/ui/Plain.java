package wave.ui;

import com.formdev.flatlaf.ui.*;

import javax.swing.*;
import javax.swing.plaf.ComponentUI;

/**
 * Запрещает HTML во всех подписях, кнопках, меню и подсказках. Swing считает вёрсткой любой текст, который начинается
 * с &lt;html&gt;, и сам загружает из него картинки. Название сборки из приглашения или приветствие сервера могло бы так
 * узнать адрес игрока, а на Windows и заставить её назваться чужому серверу.
 * Запрет должен стоять до того, как компонент впервые посмотрит на свой текст, поэтому его ставит само оформление.
 */
public final class Plain {
    private Plain() {}

    static void install() {
        for (Class<?> c : Plain.class.getClasses()) UIManager.put(c.getSimpleName() + "UI", c.getName());
    }

    private static JComponent plain(JComponent c) {
        c.putClientProperty("html.disable", true);
        return c;
    }

    public static final class Label {
        public static ComponentUI createUI(JComponent c) {
            return FlatLabelUI.createUI(plain(c));
        }
    }

    public static final class ToolTip {
        public static ComponentUI createUI(JComponent c) {
            return FlatToolTipUI.createUI(plain(c));
        }
    }

    public static final class Button {
        public static ComponentUI createUI(JComponent c) {
            return FlatButtonUI.createUI(plain(c));
        }
    }

    public static final class ToggleButton {
        public static ComponentUI createUI(JComponent c) {
            return FlatToggleButtonUI.createUI(plain(c));
        }
    }

    public static final class CheckBox {
        public static ComponentUI createUI(JComponent c) {
            return FlatCheckBoxUI.createUI(plain(c));
        }
    }

    public static final class RadioButton {
        public static ComponentUI createUI(JComponent c) {
            return FlatRadioButtonUI.createUI(plain(c));
        }
    }

    public static final class MenuItem {
        public static ComponentUI createUI(JComponent c) {
            return FlatMenuItemUI.createUI(plain(c));
        }
    }

    public static final class Menu {
        public static ComponentUI createUI(JComponent c) {
            return FlatMenuUI.createUI(plain(c));
        }
    }

    public static final class CheckBoxMenuItem {
        public static ComponentUI createUI(JComponent c) {
            return FlatCheckBoxMenuItemUI.createUI(plain(c));
        }
    }

    public static final class RadioButtonMenuItem {
        public static ComponentUI createUI(JComponent c) {
            return FlatRadioButtonMenuItemUI.createUI(plain(c));
        }
    }
}
