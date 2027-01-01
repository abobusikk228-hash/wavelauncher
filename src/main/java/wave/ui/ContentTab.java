package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

/** Моды, ресурспаки или шейдеры: то, что стоит, и поиск нового на Modrinth. */
final class ContentTab extends JPanel {
    private final MainWindow win;
    private final Instance in;
    private final Content.Kind kind;
    private final Ui.Segments<Boolean> mode = new Ui.Segments<>(this::switchTo);
    private final JTextField search;
    private final Ui.Btn add, updateAll;
    private final JComboBox<String> sort = new JComboBox<>(new String[]{t("По популярности"), t("По совпадению"), t("Недавно обновлённые"), t("Новые")});
    private static final String[] SORTS = {"downloads", "relevance", "updated", "newest"};
    private final Ui.Column rows = new Ui.Column("insets 0 24 24 13, gap 6, wrap");
    private final JScrollPane scroll = Ui.scroll(rows);

    private List<Content.Item> items = List.of();
    private Map<Path, Modrinth.Known> updates = Map.of();
    /** Моды, с которыми игра не запустится. */
    private List<ModCheck.Problem> conflicts = List.of();
    private final Set<String> installed = new HashSet<>();
    private final Set<String> working = new HashSet<>();
    private int request, shown;
    /** Чем можно оживить сборку без модов; null, пока не узнали. */
    private Loader offer;

    ContentTab(MainWindow win, Instance in, Content.Kind kind) {
        super(new net.miginfocom.swing.MigLayout("insets 6 0 0 0, gap 0, wrap", "[grow,fill]", "[]12[grow,fill]"));
        this.win = win;
        this.in = in;
        this.kind = kind;
        setOpaque(false);
        mode.option(false, t("Установлены")).option(true, t("Найти новые"));
        search = Ui.search(t("Название"));
        sort.setSelectedIndex(0);
        updateAll = Ui.main(t("Обновить"), "refresh", this::updateAll);
        updateAll.setVisible(false);
        add = Ui.button(t("Из файла"), "plus", this::addFile);

        JPanel bar = Ui.panel("insets 0 24 0 24, hidemode 3", "[][grow,fill][][][]", "[]");
        bar.add(mode);
        bar.add(search, "wmin 64, h 34!");
        bar.add(sort, "h 34!");
        bar.add(updateAll);
        bar.add(add);
        add(bar);
        add(scroll);

        Ui.typed(search, 350, () -> {
            if (!mode.value()) {
                showInstalled();
                return;
            }
            // По запросу полезнее совпадения, без запроса популярное. Свой выбор человека не трогаем
            int now = sort.getSelectedIndex(), want = now > 1 ? now : search.getText().isBlank() ? 0 : 1;
            if (want != now) sort.setSelectedIndex(want);
            else find(0);
        });
        sort.addActionListener(e -> {
            if (mode.value()) find(0);
        });
        mode.set(false, false);
        sort.setVisible(false);
        load();
        if (kind == Content.Kind.MODS && in.loader() == Loader.VANILLA) Ui.bg(() -> Loader.suggest(in.mc), l -> {
            offer = l;
            showInstalled();
        }, t -> { });
    }

    private void switchTo(boolean online) {
        search.setText("");
        sort.setVisible(online);
        add.setVisible(!online);
        updateAll.setVisible(!online && !updates.isEmpty());
        search.putClientProperty("JTextField.placeholderText", online ? t("Искать на Modrinth") : t("Название"));
        if (online) find(0);
        else showInstalled();
        revalidate();
    }

    // ---------- Установленные ----------

    private void load() {
        Ui.bg(() -> Content.list(in, kind), list -> {
            items = list;
            mode.rename(false, list.isEmpty() ? t("Установлены") : t("Установлены: {0}", list.size()));
            if (!mode.value()) showInstalled();
            if (kind == Content.Kind.MODS) Ui.bg(() -> ModCheck.problems(in), bad -> {
                conflicts = bad;
                if (!mode.value()) showInstalled();
            }, t -> { });
            // Сверяемся с Modrinth молча: без сети список всё равно полезен
            Ui.bg(() -> {
                Set<String> ids = new HashSet<>();
                for (Modrinth.Known k : Modrinth.identify(list)) ids.add(k.release().project());
                return ids;
            }, ids -> {
                installed.clear();
                installed.addAll(ids);
                if (mode.value()) refreshButtons();
            }, t -> { });
            Ui.bg(() -> {
                Map<Path, Modrinth.Known> m = new HashMap<>();
                for (Modrinth.Known k : Modrinth.updates(in, kind, list)) m.put(k.file(), k);
                return m;
            }, m -> {
                updates = m;
                updateAll.setText(t("Обновить: {0}", m.size()));
                updateAll.setVisible(!mode.value() && !m.isEmpty());
                if (!mode.value() && !m.isEmpty()) showInstalled();
            }, t -> { });
        }, t -> message(Ui.reason(t)));
    }

    private void showInstalled() {
        request++;
        int at = scroll.getVerticalScrollBar().getValue();
        rows.removeAll();
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        List<String> asked = kind == Content.Kind.MODS && q.isEmpty() ? in.asked() : List.of();
        if (!asked.isEmpty()) rows.add(asked(asked));
        if (!conflicts.isEmpty() && q.isEmpty() && !items.isEmpty()) rows.add(warning());
        for (Content.Item i : items)
            if (q.isEmpty() || i.title().toLowerCase(Locale.ROOT).contains(q) || i.file().getFileName().toString().toLowerCase(Locale.ROOT).contains(q)) rows.add(row(i));
        if (rows.getComponentCount() == 0) {
            if (!q.isEmpty()) rows.add(empty(t("Ничего не нашлось"), t("Среди установленных нет «{0}».", search.getText().strip()), null, null));
            else if (kind == Content.Kind.MODS && in.loader() == Loader.VANILLA)
                rows.add(offer == Loader.VANILLA
                        ? empty(t("Эта сборка без модов"), t("Загрузчиков модов для Minecraft {0} нет, такую версию можно играть только чистой.", in.mc), null, null)
                        : empty(t("Эта сборка без модов"), t("Чтобы ставить моды, ей нужен загрузчик.") + (offer == null ? "" : " " + t("{0} подойдёт для большинства, его можно поставить прямо сейчас.", offer.title)),
                                offer == null ? null : t("Поставить {0}", offer.title), this::installLoader));
            else rows.add(empty(switch (kind) {
                case MODS -> t("Модов пока нет");
                case RESOURCE_PACKS -> t("Ресурспаков пока нет");
                case SHADERS -> t("Шейдеров пока нет");
            }, t("Найди их на Modrinth или перетащи файл в окно."), t("Найти на Modrinth"), () -> mode.set(true, true)));
        }
        rows.revalidate();
        rows.repaint();
        SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(at));
    }

    /** Сборка поставлена по приглашению, а этих файлов в нём не было. */
    private JComponent asked(List<String> names) {
        Ui.Card c = new Ui.Card("insets 12 16 12 12", "[grow,fill]", "[]");
        c.fill = Theme.mix(Theme.surface, Theme.warn, .16);
        c.add(Ui.text(t("Попроси у друга файлы, которых нет на Modrinth, и перетащи их в это окно: {0}. Без них сервер может не пустить.", JoinDialog.names(names)), Theme.text), "wmin 0");
        return c;
    }

    private JComponent warning() {
        Ui.Card c = new Ui.Card("insets 12 16 12 12", "[grow,fill]14[]", "[]");
        c.fill = Theme.mix(Theme.surface, Theme.warn, .16);
        long bad = conflicts.stream().map(p -> p.mod().file).distinct().count();
        boolean harmless = conflicts.stream().allMatch(ModCheck.Problem::harmless);
        c.add(Ui.text(harmless ? Lang.plural(bad, "{0} мод не подходит этой сборке и работать не будет.|{0} мода не подходят этой сборке и работать не будут.|{0} модов не подходят этой сборке и работать не будут.")
                : t("Моды конфликтуют, игра с ними не запустится. Проблемных модов: {0}.", bad), Theme.text), "wmin 0");
        c.add(Ui.main(t("Подобрать версии"), "refresh", () -> {
            if (win.session(in).running() || win.session(in).job != null) win.toast(t("Сначала закрой игру: её файлы сейчас заняты"), true);
            else new ModsDialog(win, in, ModsDialog.Mode.CHECK, new ModCrash.Result(conflicts, Map.of()), null).setVisible(true);
        }));
        return c;
    }

    private JComponent row(Content.Item i) {
        Ui.Card c = new Ui.Card("insets 10 12 10 12, gap 0", "[44!]14[grow,fill]14[]2[]8[]", "[]2[]");
        Images.Thumb icon = new Images.Thumb(44, 44, 10, Theme.icon("file", 20, Theme.muted));
        if (i.icon() != null) Images.load(i.file() + "#" + i.size(), 88, 88, i::icon, icon::set);
        c.add(icon, "spany 2, aligny center");
        JPanel head = Ui.panel("insets 0, gap 8", "[shrink 0][shrink 0]", "");
        JLabel title = Ui.label(i.title(), Theme.bold(14f), i.enabled() ? Theme.text : Theme.muted);
        head.add(title, "wmin 0, shrinkprio 200");
        head.add(Ui.muted(i.version()), "wmin 0");
        c.add(head, "wmin 0");
        Modrinth.Known up = updates.get(i.file());
        if (up != null) c.add(Ui.iconButton("refresh", t("Обновить до {0}", up.release().number()), () -> update(List.of(up))), "spany 2");
        else c.add(new JLabel(), "spany 2");
        c.add(Ui.iconButton("trash", t("Удалить {0}", i.title()), () -> delete(i)), "spany 2");
        if (kind == Content.Kind.MODS) {
            Ui.Switch s = new Ui.Switch(i.enabled(), i.title());
            s.setToolTipText(i.enabled() ? t("Выключить") : t("Включить"));
            s.addActionListener(e -> act(() -> Content.toggle(i)));
            c.add(s, "spany 2, wrap");
        } else c.add(new JLabel(), "spany 2, wrap");
        String bad = conflicts.stream().filter(p -> p.mod().file.equals(i.file())).map(ModCheck.Problem::text).collect(java.util.stream.Collectors.joining(" "));
        JLabel about = Ui.muted(!bad.isEmpty() ? bad : i.description().isEmpty() ? i.file().getFileName().toString() : i.description());
        if (!bad.isEmpty()) {
            about.setForeground(Theme.warn);
            about.setToolTipText(bad);
        }
        c.add(about, "wmin 0");
        return c;
    }

    private interface Act {
        void run() throws Exception;
    }

    private void act(Act a) {
        Ui.bg(() -> {
            a.run();
            return null;
        }, x -> load(), t -> {
            win.toast(Ui.reason(t), true);
            load();
        });
    }

    private void delete(Content.Item i) {
        if (Ui.confirm(win.frame, t("Удалить «{0}»?", i.title()), t("Файл {0} будет убран из сборки.", i.file().getFileName()), t("Удалить"))) act(() -> Content.delete(i.file()));
    }

    private void update(List<Modrinth.Known> list) {
        if (win.session(in).running()) {
            win.toast(t("Сначала закрой игру: её файлы сейчас заняты"), true);
            return;
        }
        updateAll.setEnabled(false);
        win.task(t("Обновляю"), job -> {
            Modrinth.update(in, kind, list, job);
            return null;
        }, x -> {
            win.toast(t("Обновлено: {0}", list.size()), false);
            updates = Map.of();
            updateAll.setVisible(false);
            load();
        });
        updateAll.setEnabled(true);
    }

    private void updateAll() {
        update(List.copyOf(updates.values()));
    }

    private void addFile() {
        java.io.File f = Ui.chooseFile(win.frame, t("Выбери файл"), kind == Content.Kind.MODS ? t("Моды (.jar)") : t("Архивы (.zip)"), kind.ext.substring(1));
        if (f != null) win.task(t("Проверяю на вирусы"), job -> {
            if (Content.add(in, Map.of(kind, List.of(f)), job) == 0) throw new java.io.IOException(t("Нужен файл {0}", kind.ext));
            return null;
        }, x -> load());
    }

    private void installLoader() {
        Loader l = offer;
        win.task(t("Ставлю {0}", l.title), job -> {
            String v = l.versions(in.mc).get(0);
            in.loader = l.id;
            in.loaderVersion = v;
            in.save();
            return v;
        }, v -> {
            win.toast(t("Готово: {0} {1}", l.title, v), false);
            win.select(in);
        });
    }

    // ---------- Поиск ----------

    private void find(int offset) {
        if (kind == Content.Kind.MODS && in.loader() == Loader.VANILLA) {
            showInstalled();
            return;
        }
        int mine = ++request;
        if (offset == 0) message(t("Ищу…"));
        String q = search.getText().strip(), order = SORTS[sort.getSelectedIndex()];
        Ui.bg(() -> Modrinth.search(in, kind, q, order, offset), page -> {
            if (mine != request) return;
            if (offset == 0) {
                rows.removeAll();
                shown = 0;
                scroll.getVerticalScrollBar().setValue(0);
            } else rows.remove(rows.getComponentCount() - 1);
            for (Modrinth.Project p : page.items()) rows.add(new Found(p));
            shown += page.items().size();
            if (shown == 0) rows.add(empty(t("Ничего не нашлось"), t("Для Minecraft {0}{1} такого нет.", in.mc, kind == Content.Kind.MODS ? t(" и {0}", in.loader().title) : ""), null, null));
            else if (shown < page.total() && !page.items().isEmpty()) rows.add(Ui.button(t("Показать ещё"), null, () -> find(shown)), "growx 0, center, gapy 6");
            rows.revalidate();
            rows.repaint();
        }, t -> {
            if (mine == request) message(t("Каталог не открылся. {0}", Ui.reason(t)));
        });
    }

    private void refreshButtons() {
        for (Component c : rows.getComponents()) if (c instanceof Found f) f.sync();
    }

    private final class Found extends Ui.Card {
        private final Modrinth.Project p;
        private final Ui.Btn get;

        Found(Modrinth.Project p) {
            super("insets 10 12 10 12, gap 0", "[48!]14[grow,fill]14[]", "[]2[]");
            this.p = p;
            Images.Thumb icon = new Images.Thumb(48, 48, 10, null);
            Images.loadUrl(p.iconUrl(), 96, icon::set);
            add(icon, "spany 2, aligny center");
            JPanel head = Ui.panel("insets 0, gap 8", "[shrink 0][]", "");
            head.add(Ui.label(p.title(), Theme.bold(14f), Theme.text), "wmin 0, shrinkprio 50");
            head.add(Ui.muted(p.author() + ", " + count(p.downloads())), "wmin 0");
            add(head, "wmin 0");
            get = Ui.button(t("Установить"), "download", this::install);
            add(get, "spany 2, w 142!, wrap");
            add(Ui.muted(p.description()), "wmin 0");
            sync();
        }

        void sync() {
            boolean has = installed.contains(p.id()), busy = working.contains(p.id());
            get.setText(busy ? t("Ставлю…") : has ? t("Стоит") : t("Установить"));
            get.setEnabled(!busy && !has);
        }

        private void install() {
            working.add(p.id());
            sync();
            Set<String> have = Set.copyOf(installed);
            Job job = new Job();
            job.judge = GuardDialog.judge(win.frame);
            Ui.bg(() -> Modrinth.install(in, kind, p.id(), have, job), files -> {
                working.remove(p.id());
                installed.add(p.id());
                sync();
                win.toast(files.size() == 1 ? t("«{0}» установлен", p.title())
                        : t("«{0}» установлен, вместе с ним нужные ему моды: {1}", p.title(), files.size() - 1), false);
                load();
            }, t -> {
                working.remove(p.id());
                sync();
                if (!(t instanceof java.util.concurrent.CancellationException)) win.toast(t("«{0}» не установился. {1}", p.title(), Ui.reason(t)), true);
            });
        }
    }

    private static String count(long n) {
        return n >= 1_000_000 ? t("{0} млн загрузок", String.format("%.1f", n / 1e6)) : n >= 1000 ? t("{0} тыс. загрузок", n / 1000) : Lang.plural(n, "загрузка|загрузки|загрузок");
    }

    private void message(String s) {
        rows.removeAll();
        rows.add(Ui.text(s, Theme.muted), "gapy 18, wmin 0");
        rows.revalidate();
        rows.repaint();
    }

    static JComponent empty(String title, String text, String action, Runnable run) {
        JPanel p = Ui.panel("insets 28 0 0 0, wrap, gap 0", "[grow,fill]", "[]6[]14[]");
        p.add(Ui.title(title));
        p.add(Ui.text(text, Theme.muted), "wmin 0, wmax 520");
        if (action != null) p.add(Ui.main(action, null, run), "growx 0");
        return p;
    }
}
