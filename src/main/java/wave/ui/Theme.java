package wave.ui;

import com.formdev.flatlaf.*;
import com.formdev.flatlaf.extras.FlatSVGIcon;

import javax.swing.*;
import java.awt.*;
import java.io.InputStream;
import java.util.*;

/** Цвета, шрифты и значки. Палитра держится на морской воде: глубина для фона, пена для текста. */
public final class Theme {
    public static Color bg, surface, raised, field, line, text, muted, accent, onAccent, danger, warn;
    public static boolean dark = true;

    private static final Font BODY = font("Onest-Regular"), BOLD = font("Onest-SemiBold"),
            DISPLAY = font("Tektur-SemiBold"), MONO = font("JetBrainsMono-Regular");

    private Theme() {}

    private static Font font(String name) {
        try (InputStream in = Theme.class.getResourceAsStream("/fonts/" + name + ".ttf")) {
            Font f = Font.createFont(Font.TRUETYPE_FONT, in);
            // Знаки, которых в шрифте нет (иероглифы, эмодзи), Java возьмёт из системных, если получить его через StyleContext
            if (GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(f))
                return javax.swing.text.StyleContext.getDefaultStyleContext().getFont(f.getFontName(), Font.PLAIN, 13);
            return f;
        } catch (Exception e) {
            return new Font(Font.SANS_SERIF, Font.PLAIN, 13);
        }
    }

    public static Font body(float size) {
        return BODY.deriveFont(size);
    }

    public static Font bold(float size) {
        return BOLD.deriveFont(size);
    }

    public static Font display(float size) {
        return DISPLAY.deriveFont(size);
    }

    public static Font mono(float size) {
        return MONO.deriveFont(size);
    }

    public static void apply(boolean darkMode) {
        dark = darkMode;
        if (dark) {
            bg = new Color(0x0E1620);
            surface = new Color(0x15202D);
            raised = new Color(0x213044);
            field = new Color(0x1A2532);
            line = new Color(0x31445B);
            text = new Color(0xEAF1F8);
            muted = new Color(0xA3B4C6);
            accent = new Color(0x6CCBE8);
            onAccent = new Color(0x06202C);
            danger = new Color(0xFF8F7C);
            warn = new Color(0xF0C36A);
        } else {
            bg = new Color(0xDDE6EF);
            surface = new Color(0xF1F5FA);
            raised = field = new Color(0xFFFFFF);
            line = new Color(0xBFCDDB);
            text = new Color(0x12202E);
            muted = new Color(0x4A5D70);
            accent = new Color(0x0D6C93);
            onAccent = new Color(0xF4FAFE);
            danger = new Color(0xB3351F);
            warn = new Color(0x80590A);
        }
        Map<String, String> d = new HashMap<>();
        d.put("@background", hex(surface));
        d.put("@foreground", hex(text));
        d.put("@accentColor", hex(accent));
        d.put("@componentBackground", hex(field));
        d.put("@menuBackground", hex(raised));
        d.put("@disabledForeground", hex(muted));
        d.put("Component.borderColor", hex(line));
        d.put("Component.arc", "8");
        d.put("Button.arc", "8");
        d.put("TextComponent.arc", "8");
        d.put("CheckBox.arc", "4");
        d.put("Component.focusWidth", "1");
        d.put("ScrollBar.width", "11");
        d.put("ScrollBar.thumbArc", "999");
        d.put("ScrollBar.thumbInsets", "2,3,2,3");
        d.put("ScrollBar.thumb", hex(mix(bg, text, .32)));
        d.put("TitlePane.background", hex(surface));
        d.put("TitlePane.unifiedBackground", "false");
        d.put("PopupMenu.borderCornerRadius", "8");
        d.put("ToolTip.background", hex(raised));
        d.put("TextField.placeholderForeground", hex(muted));
        d.put("TextArea.placeholderForeground", hex(muted));
        // Масштаб экрана учитывает сама Java. FlatLaf добавил бы на Windows свой, от размера шрифта, и карточки обрезались бы
        System.setProperty("flatlaf.uiScale.enabled", "false");
        FlatLaf.setGlobalExtraDefaults(d);
        UIManager.put("defaultFont", body(13.5f));
        Plain.install();
        if (dark) FlatDarkLaf.setup();
        else FlatLightLaf.setup();
    }

    public static String hex(Color c) {
        return String.format("#%06x", c.getRGB() & 0xFFFFFF);
    }

    public static Color mix(Color a, Color b, double t) {
        return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    public static Icon icon(String name, int size, Color color) {
        FlatSVGIcon i = new FlatSVGIcon("icons/" + name + ".svg", size, size);
        i.setColorFilter(new FlatSVGIcon.ColorFilter(c -> color));
        return i;
    }

    public static Icon icon(String name) {
        return icon(name, 18, text);
    }

    public static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }
}
