package wave.core;

import java.util.concurrent.TimeUnit;
import java.util.regex.*;

/** Сколько памяти в компьютере и сколько разумно отдать игре. */
public final class Memory {
    /** Всего оперативной памяти, МБ. */
    public static final int TOTAL_MB = total();
    private static String build;
    private static boolean buildAsked;

    private Memory() {}

    private static int total() {
        try {
            var os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            return (int) (os.getTotalMemorySize() >> 20);
        } catch (Throwable t) {
            return 8192;
        }
    }

    public static int recommended() {
        if (Os.ARCH.equals("x86")) return 1024;
        return TOTAL_MB >= 15000 ? 4096 : TOTAL_MB >= 7000 ? 3072 : TOTAL_MB >= 5000 ? 2048 : 1536;
    }

    /** Больше этого ставить нет смысла: системе тоже нужна память. */
    public static int limit() {
        if (Os.ARCH.equals("x86")) return 1536;
        return Math.max(1024, (TOTAL_MB - 1024) / 512 * 512);
    }

    static synchronized String windowsBuild() {
        if (buildAsked) return build;
        buildAsked = true;
        try {
            Process p = new ProcessBuilder(Os.system("cmd.exe").toString(), "/c", "ver").redirectErrorStream(true).start();
            p.getOutputStream().close();
            if (p.waitFor(5, TimeUnit.SECONDS)) {
                Matcher m = Pattern.compile("\\d+\\.\\d+\\.(\\d+)").matcher(new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.US_ASCII));
                if (m.find()) build = m.group(1);
            } else p.destroy();
        } catch (Exception ignored) {
            // без номера сборки считаем систему свежей
        }
        return build;
    }
}
