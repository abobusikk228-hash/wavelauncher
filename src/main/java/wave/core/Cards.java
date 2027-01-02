package wave.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * В ноутбуке часто две видеокарты, и игру на Java Windows запускает на слабой: в самой программе Java нет просьбы о мощной,
 * которую другие игры о себе пишут. Здесь лаунчер просит за неё, той же настройкой, что и в «Параметры, Дисплей, Графика».
 */
final class Cards {
    private static final String KEY = "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences", STRONG = "GpuPreference=2;";
    private static final Set<Path> asked = new HashSet<>();

    private Cards() {}

    /** Стоит ли предложить человеку мощную видеокарту: их две, а просьба ещё не включена. */
    static boolean worth() {
        return Os.CURRENT == Os.WINDOWS && !Settings.get().strongCard && count(adapters()) > 1;
    }

    /** Сколько разных видеокарт в списке. Виртуальные, вроде экрана удалённого доступа, на шине PCI не сидят. */
    static long count(String adapters) {
        return Pattern.compile("(?i)pci\\\\ven_\\w+&dev_\\w+").matcher(adapters).results().map(m -> m.group().toLowerCase(Locale.ROOT)).distinct().count();
    }

    private static String adapters() {
        StringBuilder out = new StringBuilder();
        try {
            // В конце списка лежит раздел, куда обычного человека не пускают, и код ответа из-за него бывает с ошибкой
            run(out, "query", "HKLM\\SYSTEM\\CurrentControlSet\\Control\\Class\\{4d36e968-e325-11ce-bfc1-08002be10318}", "/s", "/v", "MatchingDeviceId");
        } catch (IOException e) {
            System.err.println(e);
        }
        return out.toString();
    }

    /** Просит о мощной видеокарте для этой Java. Если человек уже выбрал в Windows сам, его выбор остаётся. */
    static synchronized void prefer(Path java) {
        // Чужую Java не трогаем: на ней работают и другие программы
        if (Os.CURRENT != Os.WINDOWS || !Settings.get().strongCard || !java.startsWith(Dirs.JAVA) || !asked.add(java)) return;
        try {
            if (run(null, "query", KEY, "/v", java.toString()) == 0) return;
            int code = run(null, "add", KEY, "/v", java.toString(), "/t", "REG_SZ", "/d", STRONG, "/f");
            if (code == 0) {
                Settings.get().strongJavas.add(java.toString());
                Settings.get().save();
            } else System.err.println("reg add: " + code);
        } catch (IOException e) {
            // Игра запустится и так
            System.err.println(e);
        }
    }

    /** Убирает просьбы, которые записал лаунчер. */
    static synchronized void forget() {
        asked.clear();
        Settings s = Settings.get();
        if (Os.CURRENT != Os.WINDOWS || s.strongJavas.isEmpty()) return;
        try {
            for (String java : s.strongJavas) {
                StringBuilder now = new StringBuilder();
                // С тех пор человек мог выбрать в Windows другое
                if (run(now, "query", KEY, "/v", java) == 0 && now.toString().contains(STRONG)) run(null, "delete", KEY, "/v", java, "/f");
            }
            s.strongJavas.clear();
            s.save();
        } catch (IOException e) {
            System.err.println(e);
        }
    }

    private static int run(StringBuilder out, String... args) throws IOException {
        List<String> cmd = new ArrayList<>(List.of(Os.system("reg.exe").toString()));
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            p.getOutputStream().close();
            // Нужны только английские буквы, остальное пусть читается как попало
            String text = new String(p.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
            if (out != null) out.append(text);
            if (p.waitFor(5, TimeUnit.SECONDS)) return p.exitValue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        p.destroy();
        return -1;
    }
}
