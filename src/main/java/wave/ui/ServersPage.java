package wave.ui;

import static wave.core.Lang.*;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;

/** Серверы: свои из всех сборок и каталог, в котором можно найти новый. */
final class ServersPage extends Ui.Page {
    /** Что искали в прошлый раз: после игры возвращаются к тому же месту. */
    private static boolean finding;
    private static String lastQuery = "";
    private static Boolean free, packs;
    private static boolean ours;
    private static Modrinth.Order lastOrder = Modrinth.Order.PLAYERS;

    private final MainWindow win;
    private final Ui.Segments<Boolean> mode = new Ui.Segments<>(this::switchTo);
    private final Ui.Segments<Modrinth.Order> order = new Ui.Segments<>(o -> {
        lastOrder = o;
        find(0);
    });
    private final JTextField search = Ui.search(t("Название или слово"));
    private final JPanel filters = new JPanel(new Ui.Flow(6));
    private final Ui.Column list = new Ui.Column("insets 8 16 16 5, wrap, gap 0 8, hidemode 3");
    private final JScrollPane scroll = Ui.scroll(list);
    private final JTextArea note = Ui.text("", Theme.muted);
    private final Ui.Btn more = Ui.button(t("Показать ещё"), null, null);
    private final Ui.Btn refresh, add;
    private final List<Row> rows = new ArrayList<>();
    private final javax.swing.Timer again = new javax.swing.Timer(60_000, e -> ping());
    private int request, offset;

    ServersPage(MainWindow win) {
        super(t("Серверы"), new Ui.Glass("insets 0 0 8 3, gap 0, wrap", "[grow,fill]", "[][grow,fill]"));
        this.win = win;
        // Без лицензии на большинство серверов не пустят, поэтому сразу показываем те, куда пустят
        if (free == null) free = Account.active() == null || !Account.active().microsoft();
        refresh = Ui.button("", "refresh", this::ping).tip(t("Спросить ещё раз, кто играет"));
        add = Ui.button(t("Добавить сервер"), "plus", this::addServer);
        head.add(refresh);
        head.add(add);

        JPanel bar = Ui.panel("insets 14 16 0 16, hidemode 3", "[][grow,fill][]", "[]");
        mode.option(false, t("Мои серверы")).option(true, t("Найти новый"));
        order.option(Modrinth.Order.PLAYERS, t("Где больше игроков")).option(Modrinth.Order.PLAYED, t("Популярные"));
        bar.add(mode);
        bar.add(search, "wmin 90, h 34!");
        bar.add(order);
        filters.setOpaque(false);
        JPanel top = Ui.panel("insets 0 0 6 0, wrap, gap 0, hidemode 3", "[grow,fill]", "");
        top.add(bar);
        top.add(filters, "wmin 0, gapx 16 16, gaptop 10");
        sheet.add(top);
        sheet.add(scroll, "hmin 0");

        search.setText(lastQuery);
        more.addActionListener(e -> find(offset));
        Ui.typed(search, 450, () -> {
            if (!search.getText().strip().equals(lastQuery)) asked();
        });
        search.addActionListener(e -> asked());
        order.set(lastOrder, false);
        mode.set(finding, false);
        switchTo(finding);
    }

    @Override public void addNotify() {
        super.addNotify();
        again.start();
    }

    @Override public void removeNotify() {
        again.stop();
        super.removeNotify();
    }

    private void switchTo(boolean find) {
        finding = find;
        request++;
        search.setVisible(find);
        order.setVisible(find);
        filters.setVisible(find);
        refresh.setVisible(!find);
        add.setVisible(!find);
        tall(find);
        if (find) {
            chips();
            find(0);
        } else mine();
        revalidate();
        repaint();
    }

    private void clear(String text) {
        list.removeAll();
        rows.clear();
        list.add(note, "wmin 0, wmax 640, gapbottom 8");
        say(text);
        scroll.getVerticalScrollBar().setValue(0);
    }

    private void say(String text) {
        note.setText(text);
        note.setVisible(!text.isEmpty());
        list.revalidate();
        list.repaint();
    }

    // ---------- Свои ----------

    private void mine() {
        int mine = ++request;
        clear("");
        Ui.bg(() -> Servers.mine(win.instances()), all -> {
            if (mine != request) return;
            for (Servers.Mine m : all) {
                Row r = new Row(m);
                rows.add(r);
                list.add(r, "wmin 0");
            }
            if (all.isEmpty()) {
                say(t("Здесь появятся серверы из списка игры во всех твоих сборках: кто на них играет, сколько там людей и кнопка, чтобы зайти сразу."));
                JPanel go = Ui.panel("insets 0", "", "");
                go.add(Ui.main(t("Найти сервер"), "search", () -> {
                    mode.set(true, false);
                    switchTo(true);
                }));
                go.add(Ui.button(t("Добавить сервер"), "plus", this::addServer));
                list.add(go, "growx 0");
            }
            list.revalidate();
            list.repaint();
            ping();
        }, e -> say(Ui.reason(e)));
    }

    /** Спрашивает каждый сервер, кто на нём сейчас. */
    private void ping() {
        if (finding) return;
        for (Row r : rows) Ui.bg(() -> Ping.of(r.mine.server().address()), r::show, e -> r.silent());
    }

    private void addServer() {
        if (win.instances().isEmpty()) {
            win.toast(t("Сначала создай сборку: серверы хранятся в ней"), true);
            return;
        }
        new AddServerDialog(win, this::mine).setVisible(true);
    }

    // ---------- Каталог ----------

    private void asked() {
        lastQuery = search.getText().strip();
        find(0);
    }

    private void chips() {
        filters.removeAll();
        filters.add(Ui.chip(t("Можно без лицензии"), free, () -> {
            free = !free;
            filtered();
        }));
        // Название фильтра переведено на каждый язык как «на этом языке»
        filters.add(Ui.chip(t("На русском языке"), ours, () -> {
            ours = !ours;
            filtered();
        }));
        filters.add(Ui.chip(t("Обычная игра"), Boolean.FALSE.equals(packs), () -> {
            packs = Boolean.FALSE.equals(packs) ? null : Boolean.FALSE;
            filtered();
        }));
        filters.add(Ui.chip(t("С модами"), Boolean.TRUE.equals(packs), () -> {
            packs = Boolean.TRUE.equals(packs) ? null : Boolean.TRUE;
            filtered();
        }));
        filters.revalidate();
        filters.repaint();
    }

    private void filtered() {
        chips();
        find(0);
    }

    private void find(int from) {
        int mine = ++request;
        if (from == 0) clear(t("Ищу…"));
        else more.setEnabled(false);
        String q = lastQuery, lang = ours ? Lang.now().code : null;
        Ui.bg(() -> Modrinth.servers(q, free, lang, packs, lastOrder, from), p -> {
            if (mine != request) return;
            list.remove(more);
            for (Modrinth.Server s : p.items()) list.add(new Row(s), "wmin 0");
            offset = from + 20;
            if (offset < p.total()) list.add(more, "growx 0, center, gaptop 8");
            more.setEnabled(true);
            say(from == 0 && p.items().isEmpty() ? t("Ничего не нашлось. Попробуй другое слово или выключи часть фильтров.") : "");
        }, e -> {
            if (mine != request) return;
            more.setEnabled(true);
            if (from == 0) say(t("Каталог не открылся. {0}", Ui.reason(e)));
            else win.toast(Ui.reason(e), true);
        });
    }

    // ---------- Строка ----------

    private final class Row extends Ui.Card {
        /** Чужая картинка приходит без имени, поэтому отличаем её по адресу и содержимому. */
        private final Images.Thumb icon = new Images.Thumb(52, 52, 10, Theme.icon("server", 24, Theme.muted));
        private final JLabel name = Ui.label("", Theme.bold(14.5f), Theme.text), about = Ui.muted(""), state = Ui.label("", Theme.bold(12.5f), Theme.muted), tail = Ui.muted("");
        final Servers.Mine mine;

        private Row(Servers.Mine mine, Runnable play, Supplier<JPopupMenu> menu) {
            super("insets 11 14 11 10, gap 0, hidemode 3", "[52!]14[grow,fill]14[]2[]", "[]1[]3[]");
            this.mine = mine;
            add(icon, "spany 3, aligny center");
            add(name, "wmin 0");
            add(Ui.main(t("Играть"), "play", play), "spany 3, aligny center");
            Ui.Btn dots = Ui.iconButton("more", t("Ещё"), null);
            dots.addActionListener(e -> {
                JPopupMenu p = menu.get();
                p.show(dots, dots.getWidth() - p.getPreferredSize().width, dots.getHeight() + 2);
            });
            add(dots, "spany 3, aligny center, wrap");
            add(about, "wmin 0, wrap");
            JPanel line = Ui.panel("insets 0, gap 0", "[][grow,fill]", "");
            line.add(state);
            line.add(tail, "wmin 0");
            add(line, "wmin 0");
        }

        /** Свой сервер. */
        Row(Servers.Mine m) {
            this(m, () -> play(m.where().get(0), m.server()), () -> options(m));
            Servers.Server s = m.server();
            name.setText(Servers.title(s));
            about.setText(s.address());
            state.setText(t("Спрашиваю…"));
            tail.setText(where());
        }

        /** Сервер из каталога. */
        Row(Modrinth.Server s) {
            this(null, () -> new ServerDialog(win, s).setVisible(true), () -> options(s));
            Images.loadUrl(s.iconUrl(), 104, icon::set);
            name.setText(s.name());
            about.setText(s.about().isEmpty() ? s.address() : s.about());
            about.setToolTipText(s.about().isEmpty() ? null : "<html><div style='width:280px'>" + s.about().replace("&", "&amp;").replace("<", "&lt;") + "</div></html>");
            state.setText(t("Играют: {0}", s.online()));
            state.setForeground(s.online() > 0 ? Theme.accent : Theme.muted);
            List<String> t = new ArrayList<>();
            t.add(s.pack() != null ? t("со своими модами") : s.games().size() == 1 ? s.best() : t("лучше всего на {0}", s.best()));
            if (s.offline()) t.add(t("можно без лицензии"));
            tail.setText(" · " + String.join(" · ", t));
        }

        private String where() {
            return " · " + t("сборка «{0}»", mine.where().get(0).name);
        }

        void show(Ping.Status s) {
            if (s.icon() != null) Images.load("server:" + mine.server().address() + Arrays.hashCode(s.icon()), 104, 104, s::icon, icon::set);
            Tunnel.World friend = Tunnel.look(s);
            if (friend != Tunnel.World.OPEN) {
                // Мир друга: за него отвечает узел или лаунчер самого друга
                state.setText(friend == Tunnel.World.CLOSED ? t("Мир ещё закрыт") : t("Код устарел, попроси у друга новый"));
                state.setForeground(Theme.warn);
                tail.setText(where());
                return;
            }
            about.setText(s.text().isEmpty() ? mine.server().address() : s.text());
            about.setToolTipText(mine.server().address());
            state.setText(s.max() > 0 ? t("Играют {0} из {1}", s.online(), s.max()) : t("Играют: {0}", s.online()));
            state.setForeground(s.online() > 0 ? Theme.accent : Theme.muted);
            state.setToolTipText(s.names().isEmpty() ? null : String.join(", ", s.names()));
            tail.setText(" · " + t("{0} мс", s.ms()) + (s.version().isEmpty() ? "" : " · " + s.version()) + where());
            tail.setToolTipText(tail.getText().substring(3));
        }

        void silent() {
            state.setText(t("Не отвечает"));
            state.setForeground(Theme.danger);
            tail.setText(where());
        }
    }

    private JPopupMenu options(Servers.Mine m) {
        JPopupMenu p = new JPopupMenu();
        List<Instance> other = win.instances().stream().filter(i -> i != m.where().get(0)).limit(12).toList();
        if (!other.isEmpty()) {
            JMenuItem h = new JMenuItem(t("Зайти в другой сборке:"));
            h.setEnabled(false);
            p.add(h);
            for (Instance in : other) {
                JMenuItem i = new JMenuItem(in.name + ", " + in.mc, BlockArt.of(in.icon).icon(18));
                i.putClientProperty("html.disable", true);
                i.addActionListener(e -> play(in, m.server()));
                p.add(i);
            }
            p.addSeparator();
        }
        item(p, t("Скопировать адрес"), "copy", () -> copy(m.server().address()));
        item(p, t("Убрать из списка"), "trash", () -> drop(m));
        return p;
    }

    private JPopupMenu options(Modrinth.Server s) {
        JPopupMenu p = new JPopupMenu();
        item(p, t("Скопировать адрес"), "copy", () -> copy(s.address()));
        item(p, t("Открыть на {0}", "Modrinth"), "external", () -> Ui.browse("https://modrinth.com/server/" + s.id()));
        return p;
    }

    private static void item(JPopupMenu m, String text, String icon, Runnable a) {
        JMenuItem i = new JMenuItem(text, Theme.icon(icon, 16, Theme.text));
        i.addActionListener(e -> a.run());
        m.add(i);
    }

    private void copy(String address) {
        Ui.copy(address);
        win.toast(t("Адрес скопирован: {0}", address), false);
    }

    private void drop(Servers.Mine m) {
        boolean running = m.where().stream().anyMatch(i -> win.session(i).running());
        if (running) {
            // Игра держит список у себя и записала бы сервер обратно
            win.toast(t("Сначала закрой игру этой сборки"), true);
            return;
        }
        if (!Ui.confirm(win.frame, t("Убрать «{0}»?", Servers.title(m.server())), t("Сервер пропадёт и из списка в самой игре."), t("Убрать"))) return;
        Ui.bg(() -> {
            for (Instance i : m.where()) {
                Servers.remove(i, m.server().address());
                if (m.server().address().equalsIgnoreCase(Servers.clean(i.server))) {
                    i.server = null;
                    i.save();
                }
            }
            return null;
        }, x -> mine(), e -> win.toast(Ui.reason(e), true));
    }

    private void play(Instance in, Servers.Server s) {
        enter(win, in, Servers.title(s), s.address());
    }

    /** Запускает сборку сразу на сервер и записывает его в список игры. */
    static void enter(MainWindow win, Instance in, String name, String address) {
        Session now = win.session(in);
        if (now.job != null || now.running()) {
            win.toast(t("Сначала закрой игру этой сборки"), true);
            return;
        }
        win.select(in);
        Ui.bg(() -> {
            Servers.add(in, name, address);
            return null;
        }, x -> win.play(in, new GameLauncher.Target(null, address), false), e -> win.play(in, new GameLauncher.Target(null, address), false));
    }
}
