package wave.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;

/** Антивирус, встроенный в Windows: он знает куда больше вирусов, чем лаунчер. */
final class Antivirus {
    private static final Pattern THREAT = Pattern.compile("(?i)^\\s*Threat\\s*:\\s*(\\S.*?)\\s*$"), FILE = Pattern.compile("(?i)^\\s*(?:container)?file\\s*:\\s*(\\S.*?)\\s*$");
    private static final long PATIENCE = TimeUnit.MINUTES.toNanos(3);

    private Antivirus() {}

    /** Находки: файл внутри folder и название вируса. null, если антивируса нет или он сейчас не отвечает. */
    static Map<Path, String> scan(Path folder, Collection<Path> files, Job job) {
        Path tool = tool();
        if (tool == null) return null;
        Process p = null;
        try {
            // С DisableRemediation антивирус только смотрит: убирать или нет, решает человек в лаунчере
            p = new ProcessBuilder(tool.toString(), "-Scan", "-ScanType", "3", "-File", folder.toAbsolutePath().toString(), "-DisableRemediation").redirectErrorStream(true).start();
            p.getOutputStream().close();
            Process run = p;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thread reader = new Thread(() -> {
                try {
                    run.getInputStream().transferTo(out);
                } catch (IOException e) {
                    // остановили
                }
            }, "antivirus");
            reader.setDaemon(true);
            reader.start();
            for (long end = System.nanoTime() + PATIENCE; !p.waitFor(200, TimeUnit.MILLISECONDS); ) {
                job.check();
                if (System.nanoTime() > end) return null;
            }
            reader.join(3000);
            return read(out.toString(StandardCharsets.ISO_8859_1), files);
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (p != null) p.destroyForcibly();
        }
    }

    /** Код возврата не помогает: 2 бывает и после находки, и когда антивирус не запустился. */
    static Map<Path, String> read(String out, Collection<Path> files) {
        Map<Path, String> r = new LinkedHashMap<>();
        String threat = null;
        for (String line : out.split("\\R")) {
            Matcher m = THREAT.matcher(line);
            if (m.matches()) {
                threat = m.group(1);
                continue;
            }
            m = FILE.matcher(line);
            if (threat == null || !m.matches()) continue;
            // После «->» идёт имя файла внутри архива
            String at = m.group(1).split("->")[0];
            for (Path p : files) if (same(p, at)) r.putIfAbsent(p, threat);
        }
        return r.isEmpty() && !out.toLowerCase(Locale.ROOT).contains("found no threats") ? null : r;
    }

    /** Буквы не из ASCII антивирус печатает в кодировке консоли, и узнать их нельзя: сверяем остальные. */
    private static boolean same(Path p, String printed) {
        StringBuilder b = new StringBuilder("(?i)");
        for (String part : p.toAbsolutePath().toString().split("(?<=[^\\x20-\\x7E])(?=[\\x20-\\x7E])|(?<=[\\x20-\\x7E])(?=[^\\x20-\\x7E])"))
            b.append(part.chars().allMatch(c -> c >= 32 && c < 127) ? Pattern.quote(part) : ".+?");
        return Pattern.matches(b.toString(), printed);
    }

    private static Path tool() {
        if (!System.getProperty("os.name").startsWith("Windows")) return null;
        String data = System.getenv("ProgramData"), programs = System.getenv("ProgramFiles");
        // Свежая версия антивируса ставится отдельной папкой рядом с прежними
        if (data != null) try (var s = Files.list(Path.of(data, "Microsoft", "Windows Defender", "Platform"))) {
            Path p = s.map(d -> d.resolve("MpCmdRun.exe")).filter(Files::isRegularFile).max(Comparator.comparing(Path::toString)).orElse(null);
            if (p != null) return p;
        } catch (IOException | RuntimeException e) {
            // возьмём ту, что была с самого начала
        }
        Path p = programs == null ? null : Path.of(programs, "Windows Defender", "MpCmdRun.exe");
        return p != null && Files.isRegularFile(p) ? p : null;
    }
}
