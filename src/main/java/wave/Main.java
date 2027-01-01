package wave;

import static wave.core.Lang.t;

import wave.core.*;
import wave.ui.*;

import javax.swing.*;
import java.awt.*;

public final class Main {
    public static void main(String[] args) throws Exception {
        try {
            Dirs.create();
        } catch (java.io.IOException e) {
            fail(t("Не получилось создать папку {0}.\n{1}", Dirs.ROOT, e.getMessage()));
            return;
        }
        if (args.length > 0) {
            int code;
            try {
                code = Cli.run(args);
            } catch (Exception e) {
                System.err.println(t("Ошибка: {0}", Net.explain(e)));
                code = 1;
            }
            System.exit(code);
        }
        // На экранах с дробным масштабом Linux сам его не сообщает
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        System.setProperty("apple.awt.application.name", App.NAME);
        SwingUtilities.invokeLater(() -> {
            try {
                Theme.apply(Settings.get().dark);
                MainWindow.open();
            } catch (Throwable e) {
                // Иначе Java закроется молча, а Wavelauncher.exe не узнает, что окно не открылось
                e.printStackTrace();
                System.exit(1);
            }
        });
    }

    private static void fail(String text) {
        System.err.println(text);
        if (!GraphicsEnvironment.isHeadless()) JOptionPane.showMessageDialog(null, text, App.NAME, JOptionPane.ERROR_MESSAGE);
        System.exit(1);
    }
}
