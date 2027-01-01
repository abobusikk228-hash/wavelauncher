package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.*;

/** Поля, общие для настроек лаунчера и сборки. */
final class Fields {
    private Fields() {}

    /** Раздел настроек: подпись слева, управление справа. */
    static JPanel section(String title) {
        JPanel p = new Ui.Card("insets 14 16 4 16, gap 0, wrap 2, hidemode 3", "[210!,fill]20[grow,fill]", "");
        p.add(Ui.title(title), "spanx 2, gapbottom 12");
        return p;
    }

    static void row(JPanel p, String name, String hint, JComponent field, String more) {
        JPanel left = Ui.panel("insets 0, wrap, gap 0", "[grow,fill]", "");
        JLabel l = Ui.body(name);
        l.setLabelFor(field);
        left.add(l);
        if (hint != null) {
            JTextArea t = Ui.text(hint, Theme.muted);
            t.setFont(Theme.body(12f));
            // Ширина подписи известна заранее, поэтому известна и высота
            t.setSize(210, Short.MAX_VALUE);
            left.add(t, "wmin 0, gaptop 2, h " + t.getPreferredSize().height + "!");
        }
        p.add(left, "top, gaptop 7, gapbottom 12, wmin 0");
        p.add(field, "top, gapbottom 12, wmin 0, " + more);
    }

    /** Ползунок памяти с подписью в гигабайтах. */
    static JPanel memory(int value, IntConsumer changed) {
        JPanel p = Ui.panel("insets 0", "[grow,fill]14[86!,right]", "");
        int max = Memory.limit();
        JSlider s = new JSlider(1024 / 256, Math.max(5, max / 256), Math.min(max, Math.max(1024, value)) / 256);
        s.setOpaque(false);
        s.getAccessibleContext().setAccessibleName(t("Память для игры"));
        JLabel l = Ui.label(gb(s.getValue() * 256), Theme.bold(13.5f), Theme.text);
        s.addChangeListener(e -> {
            l.setText(gb(s.getValue() * 256));
            if (!s.getValueIsAdjusting()) changed.accept(s.getValue() * 256);
        });
        p.add(s);
        p.add(l);
        return p;
    }

    static String gb(int mb) {
        double g = mb / 1024.0;
        return t("{0} ГБ", g == Math.rint(g) ? String.valueOf((int) g) : String.format("%.2f", g).replaceFirst("0$", ""));
    }

    static JPanel onOff(boolean on, String text, Consumer<Boolean> changed) {
        JPanel p = Ui.panel("insets 2 0 0 0", "[]10[grow]", "");
        Ui.Switch s = new Ui.Switch(on, text);
        s.addActionListener(e -> changed.accept(s.isSelected()));
        p.add(s);
        p.add(Ui.body(text), "wmin 0");
        return p;
    }

    /** Делает строку с выключателем доступной или бледной. */
    static void enable(JPanel onOff, boolean enabled) {
        for (Component c : onOff.getComponents()) {
            if (c instanceof Ui.Switch) c.setEnabled(enabled);
            else c.setForeground(enabled ? Theme.text : Theme.muted);
        }
    }

    static void turn(JPanel onOff, boolean on) {
        for (Component c : onOff.getComponents()) if (c instanceof Ui.Switch s) s.setSelected(on);
    }

    /** Выбор блока-значка. */
    static JButton iconPicker(String current, int size, Consumer<BlockArt> chosen) {
        JButton b = new JButton(BlockArt.of(current).icon(size));
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setToolTipText(t("Выбрать другой блок"));
        b.getAccessibleContext().setAccessibleName(t("Значок сборки"));
        b.addActionListener(e -> {
            JPopupMenu m = new JPopupMenu();
            JPanel grid = new JPanel(new GridLayout(4, 4, 4, 4));
            grid.setBackground(Theme.raised);
            grid.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            for (BlockArt a : BlockArt.values()) {
                Ui.Btn x = new Ui.Btn("", null, Ui.Kind.GHOST, () -> {
                    b.setIcon(a.icon(size));
                    m.setVisible(false);
                    chosen.accept(a);
                });
                x.setIcon(a.icon(44));
                x.tip(t(a.title));
                grid.add(x);
            }
            m.add(grid);
            m.show(b, 0, b.getHeight() + 2);
        });
        return b;
    }

    /** Загрузчик и его версия. Список версий подгружается сам. */
    static final class LoaderPicker extends JPanel {
        private final Ui.Segments<Loader> kinds = new Ui.Segments<>(l -> reload());
        private final JComboBox<String> versions = new JComboBox<>();
        private final JLabel hint = Ui.muted("");
        private final Runnable changed;
        private String mc;
        private int request;
        private boolean loading;

        LoaderPicker(Runnable changed) {
            super(new net.miginfocom.swing.MigLayout("insets 0, wrap, hidemode 3, gap 0 8", "[grow,fill]", ""));
            this.changed = changed;
            setOpaque(false);
            for (Loader l : Loader.values()) kinds.option(l, t(l.title));
            kinds.set(Loader.VANILLA, false);
            add(kinds, "growx 0");
            JPanel line = Ui.panel("insets 0, hidemode 3", "[220!,fill]12[grow]", "");
            line.add(versions);
            line.add(hint, "wmin 0");
            add(line, "wmin 0");
            versions.addActionListener(e -> {
                if (!loading) changed.run();
            });
            versions.setVisible(false);
        }

        void init(String mc, Loader l, String version) {
            this.mc = mc;
            kinds.set(l, false);
            fill(version == null ? List.of() : List.of(version), version);
            if (l != Loader.VANILLA) load(version);
        }

        void game(String mc) {
            if (mc == null || mc.equals(this.mc)) return;
            this.mc = mc;
            reload();
        }

        private void reload() {
            fill(List.of(), null);
            load(null);
        }

        private void load(String keep) {
            int mine = ++request;
            Loader l = kinds.value();
            hint.setText(l == Loader.VANILLA ? t("Чистая игра") : t("Ищу версии…"));
            if (l == Loader.VANILLA || mc == null) {
                changed.run();
                return;
            }
            changed.run();
            Ui.bg(() -> l.versions(mc), v -> {
                if (mine != request) return;
                hint.setText(v.isEmpty() ? t("{0} не выпущен для {1}", l.title, mc) : "");
                fill(v, keep);
                changed.run();
            }, t -> {
                if (mine == request) hint.setText(t("Список не загрузился. {0}", Ui.reason(t)));
            });
        }

        private void fill(List<String> list, String select) {
            loading = true;
            versions.removeAllItems();
            if (select != null && !list.contains(select)) versions.addItem(select);
            list.forEach(versions::addItem);
            if (select != null) versions.setSelectedItem(select);
            versions.setVisible(versions.getItemCount() > 0);
            loading = false;
            revalidate();
        }

        Loader loader() {
            return kinds.value();
        }

        String version() {
            return loader() == Loader.VANILLA ? null : (String) versions.getSelectedItem();
        }

        boolean ready() {
            return loader() == Loader.VANILLA || version() != null;
        }
    }
}
