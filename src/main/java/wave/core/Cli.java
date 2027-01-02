package wave.core;

import static wave.core.Lang.key;
import static wave.core.Lang.t;

import java.util.*;

/** Запуск без окна: для ярлыков и проверки. */
public final class Cli {
    private static final String HELP = key("""
            Wavelauncher {0}
              --list                              показать сборки
              --create <название> <версия> [загрузчик] [версия загрузчика]
              --launch <название> [--nick <ник>] [--world <папка мира>] [--server <адрес>]
              --check <название>                  проверить, уживаются ли моды
              --fix <название>                    подобрать моды, которые уживаются
              --boost <название> [--max]          ускорить игру; с --max картинка проще, а кадров больше
              --unboost <название>                вернуть всё, как было до ускорения
              --scan <название>                   проверить файлы сборки на вирусы
              --share <порт>                      дать другу адрес мира, открытого для сети на этом порту
              --update                            обновить сам лаунчер
              --help                              эта справка
            Без параметров открывается окно лаунчера.
            """);

    private Cli() {}

    public static int run(String[] args) throws Exception {
        List<String> a = List.of(args);
        switch (a.get(0)) {
            case "--list" -> Instance.all().forEach(i -> System.out.println(i.name + "\t" + i.versionTitle()));
            case "--create" -> {
                if (a.size() < 3) return help(2);
                Loader l = a.size() > 3 ? Loader.of(a.get(3)) : Loader.VANILLA;
                String v = null;
                if (l != Loader.VANILLA) {
                    List<String> all = l.versions(a.get(2));
                    if (all.isEmpty()) throw new java.io.IOException(t("{0} не выпущен для Minecraft {1}", l.title, a.get(2)));
                    v = a.size() > 4 ? a.get(4) : all.get(0);
                }
                System.out.println(t("Создана сборка: {0}", Instance.create(a.get(1), a.get(2), l, v, "grass").versionTitle()));
            }
            case "--launch" -> {
                if (a.size() < 2) return help(2);
                Instance in = find(a.get(1));
                if (in == null) return 1;
                String nick = option(a, "--nick");
                Account who = nick == null ? Account.active() : Account.byNick(nick);
                if (who == null) {
                    System.err.println(t("Нет ни одного профиля: добавь его в окне лаунчера или укажи --nick"));
                    return 1;
                }
                Job job = new Job();
                watch(job);
                if (in.loader() != Loader.VANILLA) {
                    List<ModCheck.Problem> bad = ModCheck.problems(in);
                    bad.forEach(x -> System.err.println(t("Конфликт модов. {0}: {1}", x.mod(), x.text())));
                    if (!bad.isEmpty()) System.err.println(t("Подобрать подходящие версии: --fix \"{0}\"", in.name));
                }
                Guard.Result checked = Guard.fresh(in, job);
                checked.bad().forEach(Cli::print);
                if (checked.bad().stream().anyMatch(Guard.Report::virus)) return 1;
                GameProcess p = GameLauncher.launch(in, who, new GameLauncher.Target(option(a, "--world"), option(a, "--server")), job, false);
                Runtime.getRuntime().addShutdownHook(new Thread(p::kill));
                long at = 0;
                while (true) {
                    boolean over = p.exit.isDone();
                    List<GameProcess.Line> lines = new ArrayList<>();
                    at = p.since(at, lines);
                    lines.forEach(l -> System.out.println(l.level() + "| " + l.text()));
                    if (over) break;
                    Thread.sleep(200);
                }
                int code = p.exit.join();
                if (code != 0) {
                    String why = Diagnosis.explain(p.text());
                    if (why != null) System.out.println(t("Похоже, причина такая: {0}", why));
                    if (in.loader() != Loader.VANILLA) ModCrash.read(in, p.text(), p.crashReport() == null ? null : java.nio.file.Files.readString(p.crashReport())).problems()
                            .forEach(x -> System.out.println(x.mod() + ": " + x.text()));
                }
                return code;
            }
            case "--check", "--fix" -> {
                if (a.size() < 2) return help(2);
                Instance in = find(a.get(1));
                if (in == null) return 1;
                List<ModCheck.Problem> bad = ModCheck.problems(in);
                if (bad.isEmpty()) {
                    System.out.println(t("Моды уживаются."));
                    return 0;
                }
                bad.forEach(p -> System.out.println(p.mod() + ": " + p.text()));
                if (a.get(0).equals("--check")) return 1;
                Job job = new Job();
                watch(job);
                ModFixer.Plan plan = ModFixer.plan(in, bad, Map.of(), job);
                ModFixer.apply(in, plan, job);
                plan.changes().forEach(c -> System.out.println("  " + c.text()));
            }
            case "--boost" -> {
                if (a.size() < 2) return help(2);
                Instance in = find(a.get(1));
                if (in == null) return 1;
                Job job = new Job();
                watch(job);
                Boost.Plan p = Boost.plan(in, job);
                if (p.trouble() != null) System.err.println(t("Моды ускорения сейчас не поставить. {0}", p.trouble()));
                Boost.Result r = Boost.apply(in, p, EnumSet.complementOf(EnumSet.of(Boost.Step.SHADERS)), a.contains("--max") ? Boost.Look.HARD : Boost.Look.SOFT, job);
                System.out.println(in.versionTitle());
                if (!r.added().isEmpty()) System.out.println(t("Поставлены моды: {0}", String.join(", ", r.added())));
                if (p.card()) System.out.println(t("Windows попросят запускать игру на мощной видеокарте"));
                if (!r.left().isEmpty()) System.out.println(t("Не ужились с остальными: {0}", String.join(", ", r.left())));
                System.out.println(Boost.canUndo(in) ? t("Игра ускорена. Вернуть как было: --unboost \"{0}\"", in.name) : t("Ускорять здесь уже нечего"));
            }
            case "--unboost" -> {
                if (a.size() < 2) return help(2);
                Instance in = find(a.get(1));
                if (in == null) return 1;
                if (Boost.canUndo(in)) Boost.undo(in);
                System.out.println(t("Всё как было до ускорения"));
            }
            case "--scan" -> {
                if (a.size() < 2) return help(2);
                Instance in = find(a.get(1));
                if (in == null) return 1;
                Guard.Result r = Guard.all(in, new Job());
                r.bad().forEach(Cli::print);
                System.out.println(r.antivirus() ? t("Проверено файлов: {0}, вместе с антивирусом Windows.", r.files()) : t("Проверено файлов: {0}.", r.files()));
                return r.bad().isEmpty() ? 0 : 1;
            }
            case "--share" -> {
                if (a.size() < 2 || !a.get(1).matches("[1-9]\\d{0,4}")) return help(2);
                int port = Integer.parseInt(a.get(1));
                Tunnel tunnel = new Tunnel(() -> port, () -> { });
                Runtime.getRuntime().addShutdownHook(new Thread(tunnel::close));
                String said = tunnel.await(new Job(), 30);
                System.out.println(t("Друг может зайти на {0}", said));
                System.out.println(t("Адрес работает, пока открыта эта программа."));
                while (true) {
                    Thread.sleep(500);
                    // После обрыва связи узел даёт другой адрес
                    String now = tunnel.address();
                    if (now != null && !now.equals(said)) System.out.println(t("Друг может зайти на {0}", said = now));
                }
            }
            case "--update" -> {
                Updater.Release r = Updater.find(true);
                if (r == null) {
                    System.out.println(t("У тебя последняя версия лаунчера"));
                    return 0;
                }
                if (!Updater.able()) {
                    System.out.println(t("Вышла новая версия лаунчера: {0}", r.version()) + "\n" + r.page());
                    return 1;
                }
                Job job = new Job();
                watch(job);
                Updater.install(r, job);
                System.out.println(t("Версия {0} откроется при следующем запуске", r.version()));
            }
            default -> {
                return help(a.get(0).equals("--help") ? 0 : 2);
            }
        }
        return 0;
    }

    private static void print(Guard.Report r) {
        System.out.println(r.name());
        r.findings().forEach(f -> System.out.println("  " + f.text() + (f.where().isEmpty() ? "" : " " + f.where())));
    }

    private static Instance find(String name) throws java.io.IOException {
        Instance in = Instance.all().stream().filter(i -> i.name.equalsIgnoreCase(name)).findFirst().orElse(null);
        if (in == null) System.err.println(t("Нет сборки «{0}»", name));
        return in;
    }

    /** Печатает, чем занят лаунчер. */
    private static void watch(Job job) {
        Thread progress = new Thread(() -> {
            String last = "";
            while (true) {
                if (!job.stage.equals(last)) System.out.println(last = job.stage);
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        progress.setDaemon(true);
        progress.start();
    }

    private static int help(int code) {
        System.out.print(t(HELP, App.VERSION));
        return code;
    }

    private static String option(List<String> a, String name) {
        int i = a.indexOf(name);
        return i >= 0 && i + 1 < a.size() ? a.get(i + 1) : null;
    }
}
