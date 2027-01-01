package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;

/** Готовые скины: каталоги Ely.by и LittleSkin и скин любого игрока по нику. */
final class SkinCatalogPage extends JPanel {
    /** Другие каталоги программам не отвечают, поэтому открываются в браузере. */
    private static final String[] SITES = {"NameMC", "https://namemc.com/minecraft-skins", "LABY", "https://laby.net/skins", "The Skindex", "https://www.minecraftskins.com", "Planet Minecraft", "https://www.planetminecraft.com/skins/"};
    /** Что искали в прошлый раз: из редактора возвращаются к тому же месту. */
    private static String lastQuery = "", lastNick = "";
    private static boolean lastFresh;
    private static Mode lastMode = Mode.ELY;
    /** Выбранная тема; пока она есть, строка поиска пустая. */
    private static SkinCatalog.Topic lastTopic;

    private enum Mode {
        ELY(SkinCatalog.Site.ELY), LITTLE(SkinCatalog.Site.LITTLE), NICK(null);

        final SkinCatalog.Site site;

        Mode(SkinCatalog.Site site) {
            this.site = site;
        }
    }

    private final MainWindow win;
    private final Ui.Segments<Mode> mode = new Ui.Segments<>(this::switchTo);
    private final Ui.Segments<Boolean> order = new Ui.Segments<>(f -> {
        lastFresh = f;
        load(1);
    });
    private final JTextField search = Ui.search("");
    private final JPanel topics = new JPanel(new Ui.Flow(6)), cards = new SkinCards();
    private final Ui.Column list = new Ui.Column("insets 8 28 28 24, wrap, gap 0, hidemode 3");
    private final JScrollPane scroll = Ui.scroll(list);
    private final JTextArea note = Ui.text("", Theme.muted);
    private final Ui.Btn more = Ui.button(t("Показать ещё"), null, null);
    private final Set<Long> shown = new HashSet<>();
    private SkinCatalog.Page page;
    private int request;

    SkinCatalogPage(MainWindow win) {
        super(new net.miginfocom.swing.MigLayout("insets 0, gap 0, wrap", "[grow,fill]", "[][][grow,fill]"));
        this.win = win;
        setOpaque(false);
        JPanel head = Ui.panel("insets 18 20 0 24", "[]8[grow,fill]8[]", "[]");
        head.add(Ui.iconButton("back", t("К списку скинов"), win::openSkins));
        head.add(Ui.label(t("Готовые скины"), Theme.display(26f), Theme.text), "wmin 0");
        Ui.Btn[] sites = new Ui.Btn[1];
        sites[0] = Ui.button(t("Другие сайты"), "external", () -> sites().show(sites[0], 0, sites[0].getHeight() + 4));
        head.add(sites[0]);
        add(head);

        JPanel bar = Ui.panel("insets 12 28 0 24, hidemode 3", "[][grow,fill][]", "[]");
        for (Mode m : Mode.values()) mode.option(m, m == Mode.NICK ? t("По нику игрока") : m.site.title);
        order.option(false, t("Лучшие")).option(true, t("Новые"));
        bar.add(mode);
        bar.add(search, "wmin 90, h 34!");
        bar.add(order);
        topics.setOpaque(false);
        // Пока подсказок нет, их строка не должна занимать место
        JPanel top = Ui.panel("insets 0 0 6 0, wrap, gap 0, hidemode 3", "[grow,fill]", "");
        top.add(bar);
        top.add(topics, "wmin 0, gapx 28 24, gaptop 10");
        add(top);
        list.add(note, "wmin 0, wmax 640, gapbottom 12");
        list.add(cards, "wmin 0");
        list.add(more, "growx 0, center, gaptop 16");
        add(scroll);

        more.addActionListener(e -> load(page.number() + 1));
        Ui.typed(search, 450, () -> {
            // Запрос мог подставить и сам лаунчер, тогда он уже ищется
            if (!search.getText().strip().equals(mode.value() == Mode.NICK ? lastNick : lastQuery)) find();
        });
        search.addActionListener(e -> find());
        order.set(lastFresh, false);
        mode.set(lastMode, false);
        switchTo(lastMode);
    }

    private void switchTo(Mode m) {
        lastMode = m;
        order.setVisible(m != Mode.NICK);
        search.putClientProperty("JTextField.placeholderText", switch (m) {
            case ELY -> t("Кот, рыцарь, аниме…");
            case LITTLE -> t("По-английски: cat, robot…");
            case NICK -> t("Ник латиницей");
        });
        search.setText(m == Mode.NICK ? lastNick : lastQuery);
        if (m == Mode.NICK) byNick(lastNick);
        else load(1);
        revalidate();
    }

    private void find() {
        String q = search.getText().strip();
        if (mode.value() == Mode.NICK) {
            lastNick = q;
            byNick(q);
            return;
        }
        lastQuery = q;
        lastTopic = null;
        load(1);
    }

    private void clear(String text) {
        cards.removeAll();
        shown.clear();
        more.setVisible(false);
        say(text);
        scroll.getVerticalScrollBar().setValue(0);
    }

    private void say(String text) {
        note.setText(text);
        note.setVisible(!text.isEmpty());
        list.revalidate();
        list.repaint();
    }

    // ---------- Каталог ----------

    private void load(int number) {
        int mine = ++request;
        // Дальше листаем то, что нашлось, а не то, что уже могли дописать в строке поиска
        SkinCatalog.Site site = mode.value().site;
        String q = number > 1 && page.tag() != null ? page.tag() : lastTopic != null ? lastTopic.query(site) : lastQuery;
        if (number == 1) {
            clear(t("Ищу…"));
            topics(List.of());
        } else more.setEnabled(false);
        Ui.bg(() -> SkinCatalog.find(site, q, lastFresh, number), p -> {
            if (mine != request) return;
            page = p;
            if (number == 1) {
                cards.removeAll();
                topics(p.similar());
            }
            for (SkinCatalog.Entry e : p.items()) if (shown.add(e.id())) cards.add(card(e));
            more.setVisible(p.more());
            more.setEnabled(true);
            say(shown.isEmpty() ? site == SkinCatalog.Site.LITTLE ? t("Ничего не нашлось. Названия на LittleSkin китайские и английские, поэтому ищи английским словом.")
                    : t("Ничего не нашлось. Попробуй одно слово: кого или что ты хочешь видеть.")
                    : number == 1 && p.tag() != null && !p.tag().equalsIgnoreCase(q) && !p.similar().isEmpty() ? t("Метки «{0}» в каталоге нет, вот самое похожее: «{1}».", q, p.tag()) : note.isVisible() && number > 1 ? note.getText() : "");
        }, e -> {
            if (mine != request) return;
            more.setEnabled(true);
            if (number == 1) say(t("Каталог не открылся. {0}", Ui.reason(e)));
            else win.toast(Ui.reason(e), true);
        });
    }

    /** Подсказки под строкой поиска: темы, а если искали неточно, похожие метки. */
    private void topics(List<String> similar) {
        topics.removeAll();
        if (similar.isEmpty()) for (SkinCatalog.Topic s : SkinCatalog.Topic.values()) topics.add(chip(t(s.title), s == lastTopic, () -> {
            search.setText("");
            lastQuery = "";
            lastTopic = s == lastTopic ? null : s;
            load(1);
        }));
        else for (String s : similar) topics.add(chip(s, s.equalsIgnoreCase(page.tag()), () -> {
            search.setText(s);
            find();
        }));
        topics.setVisible(mode.value() != Mode.NICK);
        topics.revalidate();
        topics.repaint();
    }

    private static JComponent chip(String text, boolean on, Runnable action) {
        JButton b = new JButton(text) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                Theme.smooth(g2);
                g2.setColor(on ? Theme.mix(Theme.raised, Theme.accent, .45) : Theme.mix(Theme.raised, Theme.text, getModel().isRollover() ? .09 : 0));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                if (Ui.ring(this)) {
                    g2.setColor(Theme.accent);
                    g2.setStroke(new BasicStroke(1.5f));
                    g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, getHeight() - 2, getHeight() - 2);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setFont(Theme.body(12.5f));
        b.setForeground(Theme.text);
        b.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        return b;
    }

    private JComponent card(SkinCatalog.Entry e) {
        String tags = String.join(", ", e.tags()), name = e.tags().isEmpty() ? null : e.tags().get(0);
        return card(tags.isEmpty() ? t("Без меток") : tags, name == null || name.length() <= 40 ? name : name.substring(0, 40).strip(), e.origin(), e, () -> Skin.read(Files.readAllBytes(Images.cached(e.image())), e.slim()));
    }

    // ---------- По нику ----------

    private void byNick(String nick) {
        int mine = ++request;
        topics.setVisible(false);
        if (!nick.matches("[A-Za-z0-9_]{2,16}")) {
            clear(nick.isEmpty() ? t("Впиши ник любого игрока, и лаунчер покажет его скин: с Ely.by, из TLauncher и из купленной игры.") : t("Ник пишется латиницей: буквы, цифры и подчёркивание, от 2 до 16 знаков."));
            return;
        }
        clear(t("Ищу…"));
        int[] left = {PlayerSkins.Source.values().length, 0};
        // Ely.by отдаёт и скины купленной игры: дважды один и тот же не показываем
        Set<String> seen = new HashSet<>();
        for (PlayerSkins.Source s : PlayerSkins.Source.values()) Ui.bg(() -> PlayerSkins.look(s, nick), f -> {
            if (mine != request) return;
            String origin = f == null ? null : "image:" + hash(f.png());
            if (f != null && seen.add(origin)) cards.add(card(s == PlayerSkins.Source.MOJANG ? t("Лицензия") : s.title, nick, origin, null, () -> Skin.read(f.png(), f.slim())));
            said(nick, left);
        }, e -> {
            if (mine != request) return;
            left[1]++;
            said(nick, left);
        });
    }

    private void said(String nick, int[] left) {
        boolean last = --left[0] == 0;
        if (cards.getComponentCount() > 0) say("");
        else if (last) say(left[1] > 0 ? t("Скин не нашёлся, но ответили не все. Попробуй ещё раз позже.") : t("Скина с ником {0} нигде нет.", nick));
        else list.revalidate();
    }

    private static String hash(byte[] png) {
        var md = FileUtil.sha1();
        md.update(png);
        return FileUtil.hex(md);
    }

    // ---------- Карточка ----------

    /** name может быть null: тогда скин получит обычное имя «Скин 3». from: запись каталога, если скин оттуда. */
    private JComponent card(String about, String name, String origin, SkinCatalog.Entry from, Callable<Skin.Picture> picture) {
        Ui.Card p = new Ui.Card("insets 6 10 10 10, wrap, gap 0", "[grow,fill]", "[]");
        Runnable edit = () -> take(() -> Costume.of(name(name), picture.call()), c -> win.openSkin(c, true, false));
        p.add(SkinCards.figure(win, picture, t("Рассмотреть и изменить"), t("Рассмотреть и изменить") + ": " + about, edit), SkinCards.figureSize());
        JLabel l = Ui.label(about, Theme.body(12.5f), Theme.muted);
        l.setHorizontalAlignment(SwingConstants.CENTER);
        l.setToolTipText(about);
        p.add(l, "wmin 0, gaptop 6, gapbottom 8");
        JPanel foot = Ui.panel("insets 0", "[grow,fill]4[]", "[]");
        foot.add(Ui.button(t("Надеть"), null, () -> {
            Account a = Account.active();
            // На Ely.by скин из их же каталога надевается прямо на его странице
            if (from != null && from.site() == SkinCatalog.Site.ELY && a != null && a.ely()) {
                Ui.browse(from.page());
                win.toast(t("На странице скина нажми галочку: Ely.by наденет его на тебя. В игре он появится после перезапуска"), false);
            } else take(() -> keep(origin, name, picture), c -> SkinsPage.wear(win, c));
        }), "wmin 0");
        Ui.Btn[] dots = new Ui.Btn[1];
        dots[0] = Ui.iconButton("more", t("Ещё"), () -> {
            JPopupMenu m = new JPopupMenu();
            item(m, t("Сохранить к своим"), "download", () -> take(() -> keep(origin, name, picture), c -> win.toast(t("«{0}» теперь среди твоих скинов", c.name), false)));
            item(m, t("Изменить"), "pencil", edit);
            if (from != null) item(m, t("Открыть на {0}", from.site().title), "external", () -> Ui.browse(from.page()));
            m.show(dots[0], 0, dots[0].getHeight() + 2);
        });
        foot.add(dots[0]);
        p.add(foot);
        return p;
    }

    private static String name(String name) {
        return name == null ? SkinsPage.name() : name;
    }

    private static Costume keep(String origin, String name, Callable<Skin.Picture> picture) throws Exception {
        return Costume.keep(origin, name(name), picture.call());
    }

    private void take(Callable<Costume> work, java.util.function.Consumer<Costume> done) {
        Ui.bg(work, done, e -> win.toast(Ui.reason(e), true));
    }

    private JPopupMenu sites() {
        JPopupMenu m = new JPopupMenu();
        for (int i = 0; i < SITES.length; i += 2) {
            String url = SITES[i + 1];
            item(m, SITES[i], "external", () -> {
                Ui.browse(url);
                win.toast(t("Скачай там картинку скина и перетащи её в это окно"), false);
            });
        }
        return m;
    }

    private static void item(JPopupMenu m, String text, String icon, Runnable a) {
        JMenuItem i = new JMenuItem(text, Theme.icon(icon, 16, Theme.text));
        i.addActionListener(e -> a.run());
        m.add(i);
    }
}
