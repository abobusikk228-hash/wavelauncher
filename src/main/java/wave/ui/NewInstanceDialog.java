package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** Новая сборка: с нуля, готовая с Modrinth, из файла или по коду друга. */
final class NewInstanceDialog extends JDialog {
    private final MainWindow win;
    private final JPanel body = new JPanel(new BorderLayout());

    NewInstanceDialog(MainWindow win, boolean packs) {
        super(win.frame, t("Новая сборка"), true);
        this.win = win;
        JPanel p = Ui.panel("insets 18 20 20 20, wrap", "[640!,fill]", "[]14[grow,fill]");
        Ui.Segments<Integer> kind = new Ui.Segments<>(k -> {
            if (k == 2) {
                dispose();
                java.io.File f = Ui.chooseFile(win.frame, t("Файл сборки"), t("Сборки (.mrpack)"), "mrpack");
                if (f != null) win.importPack(f.toPath());
            } else if (k == 3) {
                dispose();
                win.openJoin();
            } else show(k);
        });
        kind.option(0, t("С нуля")).option(1, t("Готовая с Modrinth")).option(2, t("Из файла .mrpack")).option(3, t("По коду друга"));
        p.add(kind, "growx 0");
        body.setOpaque(false);
        p.add(body);
        kind.set(packs ? 1 : 0, false);
        show(packs ? 1 : 0);
        setContentPane(SetupTab.wrap(p));
        Ui.onEscape(this);
        setSize(new Dimension(700, 660));
        setMinimumSize(new Dimension(700, 520));
        setLocationRelativeTo(win.frame);
    }

    private void show(int kind) {
        body.removeAll();
        body.add(kind == 1 ? packs() : blank());
        body.revalidate();
        body.repaint();
    }

    private JComponent blank() {
        JPanel p = Ui.panel("insets 0, wrap 2", "[]14[grow,fill]", "[]14[grow,fill]14[]16[]");
        String[] mc = {null};
        BlockArt[] art = {BlockArt.random()};
        boolean[] named = {false}, auto = {false};
        JTextField name = Ui.field("", t("Название сборки"));
        name.setFont(Theme.bold(15f));
        Fields.LoaderPicker[] loader = new Fields.LoaderPicker[1];
        Ui.Btn ok = Ui.main(t("Создать"), null, null);
        ok.setEnabled(false);
        Runnable check = () -> {
            if (loader[0] == null || mc[0] == null) return;
            if (!named[0]) {
                auto[0] = true;
                name.setText(mc[0] + (loader[0].loader() == Loader.VANILLA ? "" : " " + loader[0].loader().title));
                auto[0] = false;
            }
            ok.setEnabled(loader[0].ready());
        };
        name.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void touched() {
                if (!auto[0]) named[0] = !name.getText().isBlank();
            }

            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) {
                touched();
            }

            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) {
                touched();
            }

            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) {
                touched();
            }
        });
        loader[0] = new Fields.LoaderPicker(check);
        p.add(Fields.iconPicker(art[0].name(), 56, a -> art[0] = a));
        p.add(name, "h 40!");
        p.add(new VersionList(null, v -> {
            mc[0] = v;
            loader[0].game(v);
            check.run();
        }), "spanx 2, grow");
        p.add(loader[0], "spanx 2, growx");
        ok.addActionListener(e -> {
            String title = name.getText().isBlank() ? mc[0] : name.getText();
            try {
                Instance i = Instance.create(title, mc[0], loader[0].loader(), loader[0].version(), art[0].name().toLowerCase(java.util.Locale.ROOT));
                dispose();
                win.reload(i);
            } catch (java.io.IOException ex) {
                win.toast(t("Сборка не создалась. {0}", Ui.reason(ex)), true);
            }
        });
        JPanel foot = Ui.panel("insets 0", "[grow][][]", "");
        foot.add(new JLabel());
        foot.add(Ui.button(t("Отмена"), null, this::dispose));
        foot.add(ok);
        p.add(foot, "spanx 2, growx");
        SwingUtilities.invokeLater(() -> getRootPane().setDefaultButton(ok));
        return p;
    }

    // ---------- Готовые сборки ----------

    private JComponent packs() {
        JPanel p = Ui.panel("insets 0, wrap", "[grow,fill]", "[]10[grow,fill]");
        JTextField search = Ui.search(t("Искать сборку на Modrinth"));
        Ui.Column rows = new Ui.Column("insets 0 0 10 10, wrap, gap 6");
        int[] request = {0};
        Runnable find = () -> find(rows, search.getText().strip(), 0, request);
        Ui.typed(search, 350, find);
        p.add(search, "h 34!");
        p.add(Ui.scroll(rows, Theme.surface));
        find.run();
        return p;
    }

    private void find(Ui.Column rows, String q, int offset, int[] request) {
        int mine = ++request[0];
        if (offset == 0) say(rows, t("Ищу…"));
        Ui.bg(() -> Modrinth.searchPacks(q, offset), page -> {
            if (mine != request[0]) return;
            if (offset == 0) rows.removeAll();
            else rows.remove(rows.getComponentCount() - 1);
            List<Modrinth.Project> items = page.items();
            for (Modrinth.Project m : items) rows.add(pack(m));
            if (offset == 0 && items.isEmpty()) say(rows, t("Ничего не нашлось."));
            if (offset + items.size() < page.total() && !items.isEmpty())
                rows.add(Ui.button(t("Показать ещё"), null, () -> find(rows, q, offset + items.size(), request)), "growx 0, center");
            rows.revalidate();
            rows.repaint();
        }, t -> {
            if (mine == request[0]) say(rows, t("Каталог не открылся. {0}", Ui.reason(t)));
        });
    }

    private static void say(Ui.Column rows, String s) {
        rows.removeAll();
        rows.add(Ui.text(s, Theme.muted), "wmin 0, gapy 12");
        rows.revalidate();
        rows.repaint();
    }

    private JComponent pack(Modrinth.Project m) {
        Ui.Card c = new Ui.Card("insets 10 12 10 12, gap 0", "[48!]14[grow,fill]14[]", "[]2[]");
        c.fill = Theme.raised;
        Images.Thumb icon = new Images.Thumb(48, 48, 10, null);
        Images.loadUrl(m.iconUrl(), 96, icon::set);
        c.add(icon, "spany 2, aligny center");
        c.add(Ui.label(m.title(), Theme.bold(14f), Theme.text), "wmin 0");
        c.add(Ui.main(t("Установить"), null, () -> {
            dispose();
            win.task(t("Ставлю «{0}»", m.title()), job -> Modrinth.installPack(m, job), i -> {
                win.reload(i);
                win.toast(t("Сборка «{0}» готова", i.name), false);
            });
        }), "spany 2, wrap");
        c.add(Ui.muted(m.description()), "wmin 0");
        return c;
    }
}
