package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;

/** Записать сервер в список игры, не заходя в неё. */
final class AddServerDialog extends JDialog {
    AddServerDialog(MainWindow win, Runnable done) {
        super(win.frame, t("Добавить сервер"), true);
        JPanel root = Ui.panel("insets 20, wrap, gap 0", "[420!,fill]", "");
        JTextField address = Ui.field("", t("Например, play.example.com")), name = Ui.field("", t("Можно не заполнять"));
        JComboBox<Choice> where = new JComboBox<>(win.instances().stream().map(Choice::new).toArray(Choice[]::new));
        where.setMaximumRowCount(12);
        JTextArea wrong = Ui.text(" ", Theme.danger);
        row(root, t("Адрес"), address);
        row(root, t("Название"), name);
        row(root, t("В какой сборке"), where);
        root.add(wrong, "wmin 0");
        JPanel foot = Ui.panel("insets 0", "push[]8[]", "");
        foot.add(Ui.button(t("Отмена"), null, this::dispose));
        Ui.Btn go = Ui.main(t("Добавить"), "plus", () -> {
            String at = Servers.clean(address.getText());
            if (at.isEmpty()) {
                wrong.setText(t("Это не похоже на адрес сервера."));
                address.requestFocusInWindow();
                return;
            }
            Instance in = ((Choice) where.getSelectedItem()).in;
            if (win.session(in).running()) {
                wrong.setText(t("Сначала закрой игру этой сборки"));
                return;
            }
            String called = name.getText().strip();
            Ui.bg(() -> {
                Servers.add(in, called.isEmpty() ? at : called, at);
                return null;
            }, x -> {
                dispose();
                done.run();
            }, e -> {
                wrong.setText(Ui.reason(e));
                Ui.fit(this);
            });
        });
        foot.add(go);
        root.add(foot, "gaptop 10");
        setContentPane(SetupTab.wrap(root));
        getRootPane().setDefaultButton(go);
        Ui.onEscape(this);
        setResizable(false);
        Ui.fit(this);
        setLocationRelativeTo(win.frame);
    }

    private static void row(JPanel p, String title, JComponent field) {
        p.add(Ui.label(title, Theme.bold(13f), Theme.text), "gapbottom 6");
        field.getAccessibleContext().setAccessibleName(title);
        p.add(field, "h 34!, wmin 0, gapbottom 14");
    }

    record Choice(Instance in) {
        @Override public String toString() {
            return in.name + ", " + in.versionTitle();
        }
    }
}
