package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

/** Список версий Minecraft с поиском и фильтрами. */
final class VersionList extends JPanel {
    private final JTextField search = Ui.search(t("Версия, например 1.21"));
    private final JCheckBox snapshots = new JCheckBox(t("Снапшоты")), old = new JCheckBox(t("Бета и альфа"));
    private final DefaultListModel<Versions.Version> model = new DefaultListModel<>();
    private final JList<Versions.Version> list = new JList<>(model);
    private final JLabel problem = Ui.muted("");
    private List<Versions.Version> all = List.of();
    private String want;

    VersionList(String select, Consumer<String> chosen) {
        super(new net.miginfocom.swing.MigLayout("insets 0, wrap, gap 0 8, hidemode 3", "[grow,fill]", "[][][grow,fill]"));
        want = select;
        setOpaque(false);
        Settings s = Settings.get();
        snapshots.setSelected(s.snapshots);
        old.setSelected(s.oldVersions);
        for (JCheckBox c : new JCheckBox[]{snapshots, old}) {
            c.setOpaque(false);
            c.addActionListener(e -> {
                s.snapshots = snapshots.isSelected();
                s.oldVersions = old.isSelected();
                s.save();
                fill();
            });
        }
        JPanel top = Ui.panel("insets 0", "[grow,fill]12[][]", "");
        top.add(search, "h 34!, wmin 120");
        top.add(snapshots);
        top.add(old);
        add(top);
        problem.setVisible(false);
        add(problem, "wmin 0");
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(34);
        list.setBackground(Theme.surface);
        list.setCellRenderer(new Cell());
        list.getAccessibleContext().setAccessibleName(t("Версии Minecraft"));
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && list.getSelectedValue() != null) {
                want = list.getSelectedValue().id();
                chosen.accept(want);
            }
        });
        JScrollPane p = new JScrollPane(list);
        p.setBorder(BorderFactory.createLineBorder(Theme.line));
        add(p, "hmin 120");
        Ui.typed(search, 120, this::fill);
        Ui.bg(Versions::all, v -> {
            all = v;
            fill();
        }, t -> {
            problem.setText(t("Список версий не загрузился. {0}", Ui.reason(t)));
            problem.setForeground(Theme.danger);
            problem.setVisible(true);
        });
    }

    private void fill() {
        String q = search.getText().strip().toLowerCase(Locale.ROOT), keep = want;
        model.clear();
        for (Versions.Version v : all) {
            boolean type = switch (v.type()) {
                case "release" -> true;
                case "snapshot" -> snapshots.isSelected();
                default -> old.isSelected();
            };
            // Уже выбранную версию не прячем, даже если её тип отключён
            if ((type || v.id().equals(keep)) && v.id().toLowerCase(Locale.ROOT).contains(q)) model.addElement(v);
        }
        int at = 0;
        for (int i = 0; i < model.size(); i++) if (model.get(i).id().equals(keep)) at = i;
        if (!model.isEmpty()) {
            list.setSelectedIndex(at);
            list.ensureIndexIsVisible(at);
        }
    }

    private static final class Cell extends JPanel implements ListCellRenderer<Versions.Version> {
        private final DateTimeFormatter date = DateTimeFormatter.ofPattern("d MMMM yyyy", Lang.now().locale());
        private final JLabel id = Ui.label("", Theme.bold(13.5f), Theme.text), about = Ui.muted("");

        Cell() {
            super(new BorderLayout());
            setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            add(id, BorderLayout.WEST);
            add(about, BorderLayout.EAST);
        }

        @Override public Component getListCellRendererComponent(JList<? extends Versions.Version> l, Versions.Version v, int i, boolean on, boolean focus) {
            id.setText(v.id());
            about.setText((v.type().equals("release") ? "" : v.typeTitle() + ", ") + date.format(v.released()));
            setBackground(on ? Theme.mix(Theme.surface, Theme.accent, .3) : Theme.surface);
            about.setForeground(on ? Theme.text : Theme.muted);
            return this;
        }
    }
}
