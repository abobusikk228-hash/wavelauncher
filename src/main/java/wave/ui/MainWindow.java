package wave.ui;

import static wave.core.Lang.t;

import net.miginfocom.swing.MigLayout;
import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.*;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.Timer;
import java.util.concurrent.CancellationException;
import java.util.function.*;

/** Главное окно: слева полка со сборками, справа выбранная сборка. */
public final class MainWindow {
    private static MainWindow self;

    interface Work<T> {
        T run(Job job) throws Exception;
    }

    final JFrame frame = new JFrame(App.NAME);
    private final Map<Path, Session> sessions = new HashMap<>();
    private List<Instance> instances = new ArrayList<>();
    private Instance selected;
    private Shelf shelf;
    private JPanel center, tasks;
    private JComponent page;
    private JComponent toast;
    /** Новая версия лаунчера, о которой сказано внизу окна; null, если её нет или о ней просили не напоминать. */
    private Updater.Release update;
    /** Она уже скачана и ждёт перезапуска. */
    private boolean updateReady;
    private JComponent updateBar;

    static MainWindow get() {
        return self;
    }

    public static void open() {
        self = new MainWindow();
        self.start();
    }

    private void start() {
        Ui.watchKeyboard();
        Settings s = Settings.get();
        frame.setIconImages(List.of(BlockArt.WATER.render(16), BlockArt.WATER.render(32), BlockArt.WATER.render(48), BlockArt.WATER.render(128), BlockArt.WATER.render(256)));
        try {
            Taskbar.getTaskbar().setIconImage(BlockArt.WATER.render(256));
        } catch (RuntimeException ignored) {
            // значок в доке есть только у macOS
        }
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                close(false);
            }
        });
        instances = Instance.all();
        selected = instances.stream().filter(i -> i.dir().getFileName().toString().equals(s.lastInstance)).findFirst()
                .orElse(instances.isEmpty() ? null : instances.get(0));
        if (Lang.of(s.language) == null) {
            JPanel first = new Backdrop(new BorderLayout());
            first.add(new LangPage(l -> {
                speak(l);
                build();
                frame.revalidate();
            }));
            frame.setContentPane(first);
        } else build();
        frame.setMinimumSize(new Dimension(940, 600));
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(screen.width, s.windowWidth > 0 ? s.windowWidth : 1160), Math.min(screen.height, s.windowHeight > 0 ? s.windowHeight : 760));
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        greet(s);
    }

    /** Меняет язык и запоминает его. Окно после этого надо собрать заново. */
    static void speak(Lang l) {
        Settings.get().language = l.code;
        Settings.get().save();
        Lang.use(l);
    }

    /** Собирает содержимое окна; вызывается и при смене темы или языка. */
    private void build() {
        JPanel root = new Backdrop(new BorderLayout());
        shelf = new Shelf(this);
        center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        tasks = new JPanel(new MigLayout("insets 0 16 0 16, gap 0, wrap", "[grow,fill]"));
        tasks.setOpaque(false);
        tasks.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
                if (toast != null) lift(toast);
            }
        });
        center.add(tasks, BorderLayout.SOUTH);
        root.add(shelf, BorderLayout.WEST);
        root.add(center, BorderLayout.CENTER);
        root.setTransferHandler(new Drop());
        frame.setContentPane(root);
        page = null;
        refresh();
        showUpdate();
    }

    void retheme() {
        Theme.apply(Settings.get().dark);
        SwingUtilities.updateComponentTreeUI(frame);
        build();
        openSettings();
        frame.revalidate();
        frame.repaint();
    }

    /** again: закрыться, чтобы открыться уже новой версией. */
    private void close(boolean again) {
        long playing = sessions.values().stream().filter(Session::running).count();
        boolean later = instances.stream().anyMatch(i -> session(i).running() && Worlds.wantsAfter(i));
        if (playing > 0 && !Ui.confirm(frame, t("Игра ещё идёт"), t("Если закрыть лаунчер, игра продолжит работать, но журнал и время игры не сохранятся.") + (later ? " " + t("Копии мира после игры тоже не будет.") : "") + (sessions.values().stream().anyMatch(x -> x.tunnel != null && x.world() > 0) ? " " + t("Друзья вылетят из твоего мира.") : "") + (Costume.worn(Account.active()) != null || Settings.get().playerSkins ? " " + t("Скины игроков в ней перестанут загружаться.") : ""), t("Закрыть лаунчер"))) return;
        // Приглашение отправили, но ещё не играли: друг вот-вот придёт, а адрес живёт вместе с лаунчером
        if (playing == 0 && sessions.values().stream().anyMatch(x -> x.tunnel != null && (x.game == null || x.game.started < x.shared))
                && !Ui.confirm(frame, t("Друг ещё не зашёл"), t("Приглашение работает, пока открыт лаунчер. Если закрыть его, для друга понадобится новый код."), t("Закрыть лаунчер"))) return;
        if (sessions.values().stream().anyMatch(x -> x.copying) && !Ui.confirm(frame, t("Мир ещё копируется"), t("Если закрыть лаунчер сейчас, эта копия не сохранится."), t("Закрыть лаунчер"))) return;
        if (page instanceof SkinEditor e && !e.leave()) return;
        Settings s = Settings.get();
        if ((frame.getExtendedState() & Frame.MAXIMIZED_BOTH) == 0) {
            s.windowWidth = frame.getWidth();
            s.windowHeight = frame.getHeight();
        }
        s.save();
        if (again) try {
            Updater.restart();
        } catch (java.io.IOException e) {
            e.printStackTrace();
            refresh();
            toast(t("Сам перезапуститься лаунчер не смог. Закрой его и открой снова"), true);
            return;
        }
        sessions.values().forEach(x -> {
            if (x.job != null) x.job.cancel();
            if (x.tunnel != null) x.tunnel.close();
        });
        frame.dispose();
        System.exit(0);
    }

    // ---------- Страницы ----------

    /** Новая страница строится после ухода со старой: редактор скина успевает сохранить файл, который она прочитает. */
    private void show(Supplier<JComponent> next) {
        if (page instanceof SkinEditor e && !e.leave()) return;
        JComponent p = next.get();
        if (page != null) center.remove(page);
        page = p;
        center.add(p, BorderLayout.CENTER);
        center.revalidate();
        center.repaint();
        shelf.rebuild();
    }

    enum Section {SERVERS, SKINS, SETTINGS}

    /** Какой раздел открыт; null, если открыта сборка. */
    Section section() {
        return page instanceof ServersPage ? Section.SERVERS : page instanceof SettingsPage ? Section.SETTINGS
                : page instanceof SkinsPage || page instanceof SkinCatalogPage || page instanceof SkinEditor ? Section.SKINS : null;
    }

    List<Instance> instances() {
        return instances;
    }

    Instance selected() {
        return page instanceof InstancePage ? selected : null;
    }

    void select(Instance i) {
        selected = i;
        Settings.get().lastInstance = i.dir().getFileName().toString();
        Settings.get().save();
        show(() -> new InstancePage(this, i));
        shelf.rebuild();
    }

    /** Перечитывает полку после создания, копирования или удаления сборки. */
    void reload(Instance focus) {
        Path want = focus != null ? focus.dir() : selected != null ? selected.dir() : null;
        // Объекты уже открытых сборок сохраняем: на них ссылаются запущенные игры
        Map<Path, Instance> known = new HashMap<>();
        for (Instance i : instances) known.put(i.dir(), i);
        if (focus != null) known.put(focus.dir(), focus);
        List<Instance> fresh = new ArrayList<>();
        for (Instance i : Instance.all()) fresh.add(known.getOrDefault(i.dir(), i));
        instances = fresh;
        selected = instances.stream().filter(i -> i.dir().equals(want)).findFirst().orElse(instances.isEmpty() ? null : instances.get(0));
        refresh();
    }

    private void refresh() {
        if (selected != null) select(selected);
        else {
            show(() -> new WelcomePage(this));
            shelf.rebuild();
        }
    }

    void openSettings() {
        show(() -> new SettingsPage(this));
        shelf.rebuild();
    }

    void openSkins() {
        show(() -> new SkinsPage(this));
        shelf.rebuild();
    }

    void openServers() {
        show(() -> new ServersPage(this));
        shelf.rebuild();
    }

    void openCatalog() {
        show(() -> new SkinCatalogPage(this));
        shelf.rebuild();
    }

    void openSkin(Costume c, boolean fresh, boolean draw) {
        show(() -> new SkinEditor(this, c, fresh, draw));
        shelf.rebuild();
    }

    void skinsChanged() {
        if (page instanceof SkinsPage p) p.refresh();
    }

    void openAccounts() {
        new AccountsDialog(this).setVisible(true);
        shelf.rebuild();
        skinsChanged();
    }

    void openNew(boolean packs) {
        new NewInstanceDialog(this, packs).setVisible(true);
    }

    void openJoin() {
        new JoinDialog(this).setVisible(true);
    }

    void shelfChanged() {
        shelf.rebuild();
    }

    // ---------- Игра ----------

    Session session(Instance i) {
        return sessions.computeIfAbsent(i.dir(), k -> new Session());
    }

    void play(Instance in, GameLauncher.Target target, boolean deep) {
        play(in, target, deep, true);
    }

    private void play(Instance in, GameLauncher.Target target, boolean deep, boolean check) {
        Session s = session(in);
        if (s.job != null || s.running()) return;
        Account who = Account.active();
        if (who == null) {
            openAccounts();
            who = Account.active();
            if (who == null) return;
        }
        Account player = who;
        Job job = s.job = new Job();
        s.problem = null;
        s.crashReport = null;
        s.mods = null;
        changed(in);
        if (!check) {
            launch(in, s, job, player, target, deep);
            return;
        }
        job.stage = t("Проверяю на вирусы");
        Ui.bg(() -> Guard.fresh(in, job), r -> {
            if (r.bad().isEmpty() || job.isCancelled()) {
                checkMods(in, s, job, player, target, deep);
                return;
            }
            s.job = null;
            changed(in);
            shelf.rebuild();
            suspects(in, GuardDialog.When.PLAY, r.bad(), () -> play(in, target, deep, true));
        }, t -> {
            if (t instanceof CancellationException) {
                s.job = null;
                changed(in);
                shelf.rebuild();
                return;
            }
            // Сломанная проверка не должна мешать играть
            t.printStackTrace();
            checkMods(in, s, job, player, target, deep);
        });
    }

    /** Показывает, что нашла проверка, и делает, что выберут. then: после того, как с файлами разобрались. */
    private void suspects(Instance in, GuardDialog.When when, List<Guard.Report> bad, Runnable then) {
        switch (GuardDialog.ask(frame, when, bad)) {
            case TRUST -> {
                Guard.trust(bad);
                then.run();
            }
            case REMOVE -> Ui.bg(() -> {
                for (Guard.Report r : bad) Content.delete(r.file());
                return null;
            }, x -> {
                if (page instanceof InstancePage p && p.instance == in) p.reread();
                toast(t("Удалено: {0}", Lang.plural(bad.size(), "файл|файла|файлов")), false);
                then.run();
            }, t -> toast(Ui.reason(t), true));
            default -> { }
        }
    }

    /** Проверка по просьбе человека: всё, что лежит в сборке. */
    void checkViruses(Instance in) {
        busy(in, t("Проверяю на вирусы"), false, job -> Guard.all(in, job), r -> {
            if (r.bad().isEmpty()) toast(r.files() == 0 ? t("В сборке нет модов, ресурспаков и шейдеров")
                    : r.antivirus() ? t("Вирусов не нашлось. Проверено файлов: {0}, вместе с антивирусом Windows", r.files()) : t("Вирусов не нашлось. Проверено файлов: {0}", r.files()), false);
            else suspects(in, GuardDialog.When.CHECK, r.bad(), () -> { });
        });
    }

    private void checkMods(Instance in, Session s, Job job, Account player, GameLauncher.Target target, boolean deep) {
        if (in.loader() == Loader.VANILLA) {
            launch(in, s, job, player, target, deep);
            return;
        }
        job.stage = t("Проверяю моды");
        Ui.bg(() -> {
            List<ModCheck.Problem> bad = ModCheck.problems(in);
            return ModCheck.signature(bad).equals(in.acceptedProblems) ? List.<ModCheck.Problem>of() : bad;
        }, bad -> {
            if (bad.isEmpty() || job.isCancelled()) {
                launch(in, s, job, player, target, deep);
                return;
            }
            s.job = null;
            changed(in);
            shelf.rebuild();
            new ModsDialog(this, in, ModsDialog.Mode.LAUNCH, new ModCrash.Result(bad, Map.of()), () -> play(in, target, deep, false)).setVisible(true);
        }, t -> {
            // Проверка лишь помогает: если она сама сломалась, решать загрузчику
            t.printStackTrace();
            launch(in, s, job, player, target, deep);
        });
    }

    private void launch(Instance in, Session s, Job job, Account player, GameLauncher.Target target, boolean deep) {
        // Позвали друга к себе в мир, а в настройках сборки записан сервер: туда сейчас не надо
        GameLauncher.Target to = s.tunnel != null && target == GameLauncher.Target.MENU ? GameLauncher.Target.STAY : target;
        Ui.bg(() -> GameLauncher.launch(in, player, to, job, deep), g -> {
            s.job = null;
            s.game = g;
            // Пока ждут друга, в окне видно, что делать дальше
            if (Settings.get().whilePlaying.equals("hide") && s.tunnel == null) frame.setVisible(false);
            changed(in);
            shelf.rebuild();
            g.exit.thenAccept(code -> SwingUtilities.invokeLater(() -> ended(in, s, g, code)));
        }, t -> {
            s.job = null;
            if (!(t instanceof CancellationException) && !job.isCancelled()) {
                s.problem = Ui.reason(t);
                t.printStackTrace();
            }
            changed(in);
            shelf.rebuild();
        });
    }

    private void ended(Instance in, Session s, GameProcess g, int code) {
        String log = g.text();
        // Forge при нехватке модов не падает, а показывает список и закрывается как обычно
        if (!g.wasKilled() && (code != 0 || ModCrash.refused(log))) {
            String why = Diagnosis.explain(log);
            s.problem = why != null ? why : code == 0 ? t("Загрузчик отказался запускать игру с этими модами.") : t("Игра упала с кодом {0}. Причина обычно видна в последних строках журнала.", code);
            s.crashReport = g.crashReport();
            boolean unclear = why == null;
            copyAfter(in, g, () -> blame(in, s, g, log, unclear));
        } else copyAfter(in, g, () -> { });
        if (!frame.isVisible()) {
            frame.setVisible(true);
            frame.toFront();
        }
        changed(in);
        shelf.rebuild();
        if (page instanceof InstancePage p && p.instance == in) {
            if (s.problem != null) p.showLog();
            else p.reread();
        }
    }

    /** Копии миров, для которых это просили; then выполняется после них в любом случае. */
    private void copyAfter(Instance in, GameProcess g, Runnable then) {
        if (!Worlds.wantsAfter(in)) {
            then.run();
            return;
        }
        busy(in, t("Сохраняю копию мира"), true, job -> Worlds.after(in, g.started, job), n -> {
            if (n > 0) toast(t("Копия мира сохранена"), false);
            then.run();
        }, t -> {
            if (!(t instanceof CancellationException)) toast(t("Копия мира не сохранилась. {0}", Ui.reason(t)), true);
            then.run();
        });
    }

    /** Дело, на время которого в сборку нельзя играть: ход виден в шапке, а кнопка «Играть» становится отменой. */
    <T> void busy(Instance in, String title, Work<T> work, Consumer<T> done) {
        busy(in, title, true, work, done);
    }

    /** copying: работа копирует мир, и перед закрытием лаунчера о ней надо предупредить. */
    <T> void busy(Instance in, String title, boolean copying, Work<T> work, Consumer<T> done) {
        busy(in, title, copying, work, done, t -> {
            if (!(t instanceof CancellationException)) toast(Ui.reason(t), true);
        });
    }

    private <T> void busy(Instance in, String title, boolean copying, Work<T> work, Consumer<T> done, Consumer<Throwable> failed) {
        Session s = session(in);
        if (s.job != null || s.running()) {
            toast(t("Сначала закрой игру этой сборки"), true);
            return;
        }
        Job job = s.job = new Job();
        job.stage = title;
        job.judge = GuardDialog.judge(frame);
        s.copying = copying;
        changed(in);
        shelf.rebuild();
        Runnable free = () -> {
            s.job = null;
            s.copying = false;
            changed(in);
            shelf.rebuild();
        };
        Ui.bg(() -> work.run(job), r -> {
            free.run();
            done.accept(r);
        }, t -> {
            free.run();
            if (!(t instanceof CancellationException)) t.printStackTrace();
            failed.accept(t);
        });
    }

    /** Ищет в журнале виноватые моды и, если игра упала сразу, предлагает их заменить. */
    private void blame(Instance in, Session s, GameProcess g, String log, boolean unclear) {
        if (in.loader() == Loader.VANILLA) return;
        Path report = s.crashReport;
        Ui.bg(() -> {
            ModCrash.Result r = ModCrash.read(in, log, report == null ? null : java.nio.file.Files.readString(report));
            return r.problems().isEmpty() ? new ModCrash.Result(ModCheck.problems(in), Map.of()) : r;
        }, r -> {
            if (s.game != g || r.problems().isEmpty() && !unclear) return;
            s.mods = r;
            changed(in);
            boolean asked = ModCheck.signature(r.problems()).equals(in.acceptedProblems);
            // Человек согласился играть с конфликтом, но игра с ним не пошла: в следующий раз скажем о нём снова
            if (in.acceptedProblems != null) {
                in.acceptedProblems = null;
                try {
                    in.save();
                } catch (java.io.IOException e) {
                    // спросим снова только в этот раз
                }
            }
            if (!r.problems().isEmpty() && !asked && System.currentTimeMillis() - g.started < 300_000) fixMods(in);
        }, Throwable::printStackTrace);
    }

    /** Подбор версий после падения. */
    void fixMods(Instance in) {
        Session s = session(in);
        if (s.job != null || s.running() || s.mods == null) return;
        new ModsDialog(this, in, ModsDialog.Mode.CRASH, s.mods, () -> play(in, GameLauncher.Target.MENU, false)).setVisible(true);
    }

    /** Возвращает моды, какими они были до последнего подбора. */
    void undoMods(Instance in) {
        Session s = session(in);
        if (s.job != null || s.running()) {
            toast(t("Сначала закрой игру этой сборки"), true);
            return;
        }
        task(t("Возвращаю прежние моды"), job -> {
            ModFixer.undo(in);
            return null;
        }, x -> {
            s.problem = null;
            s.mods = null;
            select(in);
            toast(ModFixer.canUndo(in) ? t("Последний подбор отменён. Так же можно отменить и предыдущий") : t("Прежние моды на месте"), false);
        });
    }

    void stop(Instance in) {
        Session s = session(in);
        if (s.job != null) s.job.cancel();
        else if (s.running() && Ui.confirm(frame, t("Остановить игру?"), t("Игра закроется сразу. То, что она ещё не сохранила, пропадёт."), t("Остановить"))) s.game.kill();
    }

    // ---------- Друг в своём мире ----------

    /** Открывает друзьям дорогу в мир этой сборки; если она уже есть, возвращает прежнюю. */
    Tunnel share(Instance in) {
        Session s = session(in);
        if (s.tunnel == null) s.tunnel = new Tunnel(s::world, () -> SwingUtilities.invokeLater(() -> changed(in)));
        s.shared = System.currentTimeMillis();
        changed(in);
        return s.tunnel;
    }

    void unshare(Instance in) {
        Session s = session(in);
        Tunnel was = s.tunnel;
        s.tunnel = null;
        if (was != null) was.close();
        changed(in);
    }

    /** Приглашение с нынешним адресом ещё раз: для второго друга или когда адрес сменился. */
    void inviteAgain(Instance in) {
        Tunnel t = session(in).tunnel;
        if (t == null || t.address() == null) return;
        Ui.bg(() -> Invite.of(in, new Job()), i -> {
            String now = t.address();
            if (now == null) return;
            Ui.copy(InviteDialog.message(i.to(now, true)));
            t.sent();
            changed(in);
            toast(t("Приглашение скопировано. Отправь его другу"), false);
        }, e -> toast(Ui.reason(e), true));
    }

    private void changed(Instance in) {
        Holiday.still(sessions.values().stream().anyMatch(Session::running));
        if (page instanceof InstancePage p && p.instance == in) p.sync();
    }

    // ---------- Обновление лаунчера ----------

    /** Говорит, чем закончилось прошлое обновление, и ищет следующее. */
    private void greet(Settings s) {
        String failed = Updater.failed();
        if (failed != null) {
            toast(t("Версия {0} не открылась, поэтому работает прежняя", failed), true);
            s.badUpdate = failed;
            try {
                Updater.forget();
            } catch (java.io.IOException e) {
                e.printStackTrace();
            }
        } else if (s.version != null && VersionOrder.compare(App.VERSION, s.version) > 0) toast(t("Лаунчер обновлён до версии {0}", App.VERSION), false);
        if (failed != null || !App.VERSION.equals(s.version)) {
            s.version = App.VERSION;
            s.save();
        }
        if (s.updates) Ui.bg(() -> Updater.find(false), r -> {
            if (r != null && !r.version().equals(s.badUpdate)) offer(r);
        }, Throwable::printStackTrace);
    }

    void checkUpdate() {
        task(t("Проверяю обновления лаунчера"), job -> Updater.find(true), r -> {
            if (r == null) toast(t("У тебя последняя версия лаунчера"), false);
            else offer(r);
        });
    }

    private void offer(Updater.Release r) {
        if (update != null && updateReady && update.version().equals(r.version())) return;
        update = r;
        updateReady = false;
        showUpdate();
    }

    /** Полоса внизу окна: вышла новая версия или она уже скачана. */
    private void showUpdate() {
        if (tasks == null) return;
        if (updateBar != null) tasks.remove(updateBar);
        updateBar = null;
        if (update != null) {
            Updater.Release r = update;
            Ui.Glass bar = new Ui.Glass("insets 10 18 10 10", "[grow]12[]8[]6[]", "[]");
            bar.add(Ui.label(updateReady ? t("Версия {0} скачана и откроется после перезапуска", r.version()) : t("Вышла новая версия лаунчера: {0}", r.version()), Theme.bold(13.5f), Theme.text), "wmin 0");
            bar.add(Ui.button(t("Что нового"), "external", () -> Ui.browse(r.page())));
            bar.add(updateReady ? Ui.main(t("Перезапустить"), "refresh", () -> close(true))
                    : Updater.able() ? Ui.main(t("Обновить"), "download", this::installUpdate)
                    : Ui.main(t("Скачать"), "download", () -> Ui.browse(r.page())));
            bar.add(Ui.iconButton("x", t("Не сейчас"), () -> {
                update = null;
                showUpdate();
            }));
            tasks.add(updateBar = bar, "gapbottom 12", 0);
        }
        tasks.revalidate();
        tasks.repaint();
    }

    private void installUpdate() {
        Updater.Release r = update;
        update = null;
        showUpdate();
        task(t("Скачиваю версию {0}", r.version()), job -> {
            Updater.install(r, job);
            return null;
        }, x -> {
            update = r;
            updateReady = true;
            // Чужое дело перезапуском не прерываем: человек нажмёт кнопку, когда освободится
            boolean busy = tasks.getComponentCount() > 0 || Arrays.stream(frame.getOwnedWindows()).anyMatch(Window::isShowing)
                    || sessions.values().stream().anyMatch(s -> s.job != null || s.running());
            showUpdate();
            if (!busy) close(true);
        }, () -> offer(r));
    }

    // ---------- Фоновые дела ----------

    /** Долгое дело с полосой внизу окна и кнопкой отмены. */
    <T> void task(String title, Work<T> work, Consumer<T> done) {
        task(title, work, done, () -> { });
    }

    /** failed выполняется и после ошибки, и после отмены. */
    private <T> void task(String title, Work<T> work, Consumer<T> done, Runnable failed) {
        Job job = new Job();
        job.stage(title);
        job.judge = GuardDialog.judge(frame);
        TaskBar bar = new TaskBar(job);
        tasks.add(bar, "gapbottom 12");
        tasks.revalidate();
        Ui.bg(() -> work.run(job), r -> {
            finish(bar);
            done.accept(r);
        }, t -> {
            finish(bar);
            failed.run();
            if (!(t instanceof CancellationException)) {
                t.printStackTrace();
                toast(Ui.reason(t), true);
            }
        });
    }

    private void finish(TaskBar bar) {
        bar.stop();
        Container p = bar.getParent();
        if (p != null) {
            p.remove(bar);
            p.revalidate();
            p.repaint();
        }
    }

    static String progress(Job job) {
        long d = job.done.get(), t = job.total.get();
        return t > 0 ? t("{0}, {1} из {2}", job.stage, FileUtil.size(Math.min(d, t)), FileUtil.size(t)) : d > 0 ? job.stage + ", " + FileUtil.size(d) : job.stage;
    }

    private static final class TaskBar extends Ui.Glass {
        private final Timer timer;

        TaskBar(Job job) {
            super("insets 10 18 10 10", "[grow]14[220!]12[]", "[]");
            JLabel l = Ui.body(job.stage);
            Ui.Bar bar = new Ui.Bar();
            add(l, "wmin 0, growx");
            add(bar, "growx");
            add(Ui.iconButton("x", t("Отменить"), job::cancel));
            timer = new Timer(120, e -> {
                l.setText(job.isCancelled() ? t("Отменяю…") : progress(job));
                long t = job.total.get();
                bar.set(t > 0 ? (double) job.done.get() / t : -1);
            });
            timer.start();
        }

        void stop() {
            timer.stop();
        }
    }

    /** Короткое сообщение внизу окна. */
    void toast(String text, boolean error) {
        JLayeredPane layers = frame.getLayeredPane();
        if (toast != null) layers.remove(toast);
        Ui.Card c = new Ui.Card("insets 12 16 12 10", "[grow]10[]", "[]");
        c.fill = Theme.mix(Theme.raised, error ? Theme.danger : Theme.accent, .22);
        JTextArea t = Ui.text(text, Theme.text);
        int width = Math.min(560, layers.getWidth() - 60);
        t.setSize(new Dimension(width - 70, 10));
        c.add(t, "growx, wmin 0, w " + (width - 70) + "!");
        c.add(Ui.iconButton("x", t("Закрыть"), () -> hide(c)), "top");
        layers.add(c, JLayeredPane.POPUP_LAYER);
        Dimension d = c.getPreferredSize();
        int h = Math.max(d.height, t.getPreferredSize().height + 24);
        c.setSize(d.width, h);
        lift(c);
        c.validate();
        toast = c;
        layers.repaint();
        Timer timer = new Timer(error ? 12_000 : 5_000, e -> hide(c));
        timer.setRepeats(false);
        timer.start();
    }

    /** Ставит сообщение внизу окна, но над полосами: на них кнопки. */
    private void lift(JComponent c) {
        JLayeredPane layers = frame.getLayeredPane();
        c.setLocation((layers.getWidth() - c.getWidth()) / 2, layers.getHeight() - c.getHeight() - 24 - (tasks == null ? 0 : tasks.getHeight()));
    }

    private void hide(JComponent c) {
        Container p = c.getParent();
        if (p == null) return;
        p.remove(c);
        p.repaint();
        if (toast == c) toast = null;
    }

    void importPack(Path file) {
        task(t("Ставлю сборку"), job -> Modrinth.importPack(file, null, job), i -> {
            reload(i);
            toast(t("Сборка «{0}» готова", i.name), false);
        });
    }

    /** Файлы, брошенные мышью в окно. */
    private final class Drop extends TransferHandler {
        @Override public boolean canImport(TransferSupport s) {
            return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override public boolean importData(TransferSupport s) {
            List<File> files = new ArrayList<>();
            try {
                for (Object o : (List<?>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor)) files.add((File) o);
            } catch (Exception e) {
                return false;
            }
            accept(files);
            return true;
        }
    }

    void accept(List<File> files) {
        Instance in = selected();
        Map<Content.Kind, List<File>> sorted = new EnumMap<>(Content.Kind.class);
        for (File f : files) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (n.endsWith(".mrpack")) importPack(f.toPath());
            else if (n.endsWith(".png") && (page instanceof SkinsPage || page instanceof SkinCatalogPage)) openPicture(f.toPath());
            else if (n.endsWith(".jar")) sorted.computeIfAbsent(Content.Kind.MODS, k -> new ArrayList<>()).add(f);
            else if (n.endsWith(".zip")) sorted.computeIfAbsent(isShader(f) ? Content.Kind.SHADERS : Content.Kind.RESOURCE_PACKS, k -> new ArrayList<>()).add(f);
        }
        if (sorted.isEmpty()) return;
        if (in == null) {
            toast(t("Сначала выбери сборку, в которую положить файлы"), true);
            return;
        }
        task(t("Проверяю на вирусы"), job -> Content.add(in, sorted, job), n -> {
            toast(t("Добавлено в «{0}»: {1}", in.name, Lang.plural(n, "файл|файла|файлов")), false);
            if (page instanceof InstancePage p && p.instance == in) p.showContent(sorted.keySet().iterator().next());
        });
    }

    /** Открывает картинку скина в редакторе. */
    void openPicture(Path file) {
        Ui.bg(() -> Costume.of(file.getFileName().toString().replaceFirst("(?i)\\.png$", ""), Files.readAllBytes(file)), c -> openSkin(c, true, false), t -> toast(Ui.reason(t), true));
    }

    private static boolean isShader(File f) {
        try (var z = new java.util.zip.ZipFile(f)) {
            return z.stream().anyMatch(e -> e.getName().matches("([^/]+/)?shaders/.*"));
        } catch (java.io.IOException e) {
            return false;
        }
    }
}
