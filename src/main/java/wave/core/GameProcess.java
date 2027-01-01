package wave.core;

import static wave.core.Lang.t;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.regex.*;

/** Запущенная игра: журнал, время игры и разбор причины, если она упала. */
public final class GameProcess {
    private static final int KEEP = 20_000;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    /** level: INFO, WARN, ERROR или LAUNCHER. */
    public record Line(String level, String text) {}

    public final Instance instance;
    public final long started = System.currentTimeMillis();
    /** Завершается кодом выхода после того, как прочитан весь журнал. */
    public final CompletableFuture<Integer> exit = new CompletableFuture<>();
    private final Process process;
    private final ArrayDeque<Line> lines = new ArrayDeque<>();
    private final String secret;
    private long total;
    private volatile boolean killed;

    GameProcess(Instance instance, Process process, List<String> cmd, Account who) {
        this.instance = instance;
        this.process = process;
        this.secret = who.accessToken != null && who.accessToken.length() > 8 ? who.accessToken : null;
        add(new Line("LAUNCHER", t("{0}, память {1} МБ, Java: {2}", instance.versionTitle(), instance.memoryMb(), cmd.get(0))));
        Thread t = new Thread(this::read, "game-log");
        t.setDaemon(true);
        t.start();
    }

    public boolean alive() {
        return process.isAlive();
    }

    public boolean wasKilled() {
        return killed;
    }

    public void kill() {
        killed = true;
        process.destroy();
        CompletableFuture.delayedExecutor(5, java.util.concurrent.TimeUnit.SECONDS).execute(() -> {
            if (process.isAlive()) process.destroyForcibly();
        });
    }

    private void add(Line l) {
        String text = secret == null ? l.text : l.text.replace(secret, "***");
        synchronized (lines) {
            lines.add(new Line(l.level, text));
            total++;
            if (lines.size() > KEEP) lines.removeFirst();
        }
    }

    /** Строки журнала с номера from; второе значение вернётся как следующий from. */
    public long since(long from, List<Line> out) {
        synchronized (lines) {
            long first = total - lines.size();
            int skip = (int) Math.max(0, from - first), i = 0;
            for (Line l : lines) if (i++ >= skip) out.add(l);
            return total;
        }
    }

    public String text() {
        StringBuilder b = new StringBuilder();
        synchronized (lines) {
            for (Line l : lines) b.append(l.text).append('\n');
        }
        return b.toString();
    }

    private void read() {
        LogParser parser = new LogParser(this::add);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String s; (s = r.readLine()) != null; ) parser.accept(s);
        } catch (IOException ignored) {
            // поток закрылся вместе с игрой
        }
        int code;
        try {
            code = process.waitFor();
        } catch (InterruptedException e) {
            code = -1;
        }
        parser.flush();
        add(new Line("LAUNCHER", killed ? t("Игра остановлена") : t("Игра закрылась, код {0}", code)));
        instance.playedSeconds += (System.currentTimeMillis() - started) / 1000;
        try {
            // Папку сборки могли удалить, пока игра работала: не создаём её заново
            if (Files.isDirectory(instance.dir())) instance.save();
        } catch (IOException e) {
            System.err.println(t("Не сохранилось время игры: {0}", e.getMessage()));
        }
        exit.complete(code);
    }

    /** Свежий отчёт о падении, если игра его написала. */
    public Path crashReport() {
        Path newest = null;
        long time = started - 1000;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(instance.game().resolve("crash-reports"), "*.txt")) {
            for (Path p : ds) {
                long t = Files.getLastModifiedTime(p).toMillis();
                if (t > time) {
                    time = t;
                    newest = p;
                }
            }
        } catch (IOException ignored) {
            // отчётов нет
        }
        return newest;
    }

    /** Собирает строки из потока: современные версии пишут журнал в XML, старые обычным текстом. */
    static final class LogParser {
        private static final Pattern ATTR = Pattern.compile("(\\w+)=\"([^\"]*)\"");
        private static final Pattern PLAIN = Pattern.compile("[\\[/ ](INFO|WARN|WARNING|ERROR|FATAL|SEVERE|DEBUG)[]:]");
        private final java.util.function.Consumer<Line> out;
        private StringBuilder event;
        private String last = "INFO";

        LogParser(java.util.function.Consumer<Line> out) {
            this.out = out;
        }

        void accept(String s) {
            if (event == null) {
                int i = s.indexOf("<log4j:Event ");
                if (i < 0) {
                    if (!s.isBlank()) plain(s);
                    return;
                }
                if (i > 0 && !s.substring(0, i).isBlank()) plain(s.substring(0, i));
                event = new StringBuilder();
                s = s.substring(i);
            }
            event.append(s).append('\n');
            if (s.contains("</log4j:Event>")) flush();
        }

        void flush() {
            if (event == null) return;
            String e = event.toString();
            event = null;
            Map<String, String> a = new HashMap<>();
            Matcher m = ATTR.matcher(e.substring(0, e.indexOf('>') < 0 ? e.length() : e.indexOf('>')));
            while (m.find()) a.put(m.group(1), m.group(2));
            String level = level(a.getOrDefault("level", "INFO"));
            String time = "";
            try {
                time = CLOCK.format(Instant.ofEpochMilli(Long.parseLong(a.get("timestamp"))));
            } catch (RuntimeException ignored) {
                // без времени
            }
            String head = "[" + time + "] [" + a.getOrDefault("thread", "?") + "/" + a.getOrDefault("level", "INFO") + "] ";
            boolean first = true;
            for (String part : new String[]{cdata(e, "Message"), cdata(e, "Throwable")}) {
                if (part.isBlank()) continue;
                for (String line : part.stripTrailing().split("\n")) {
                    out.accept(new Line(level, first ? head + line : line));
                    first = false;
                }
            }
        }

        private static String cdata(String e, String tag) {
            int from = e.indexOf("<log4j:" + tag + ">"), to = e.lastIndexOf("</log4j:" + tag + ">");
            if (from < 0 || to < from) return "";
            return e.substring(from + tag.length() + 8, to).strip().replace("]]>]]&gt;<![CDATA[", "]]>").replaceFirst("^<!\\[CDATA\\[", "").replaceFirst("]]>$", "");
        }

        private void plain(String s) {
            Matcher m = PLAIN.matcher(s);
            if (m.find()) last = level(m.group(1));
            // Строки трассировки продолжают предыдущую запись
            else if (!s.startsWith("\t") && !s.startsWith("Caused by") && !s.startsWith("    at ")) last = s.contains("Exception") || s.contains("Error:") ? "ERROR" : "INFO";
            out.accept(new Line(last, s));
        }

        private static String level(String l) {
            return switch (l) {
                case "WARN", "WARNING" -> "WARN";
                case "ERROR", "FATAL", "SEVERE" -> "ERROR";
                default -> "INFO";
            };
        }
    }
}
