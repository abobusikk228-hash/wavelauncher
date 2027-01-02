package wave.core;

import static wave.core.Lang.t;

import java.util.regex.*;

/** Угадывает по журналу, почему игра упала, и подсказывает, что сделать. */
public final class Diagnosis {
    private Diagnosis() {}

    private static final Pattern LONG = Pattern.compile("(?m)^(.{2000}).+$");

    /** Без хвостов у очень длинных строк. В журнал попадает и чат, а разбирать нарочно запутанную строку можно часами. */
    static String cut(String log) {
        return LONG.matcher(log).replaceAll("$1");
    }

    public static String explain(String text) {
        Matcher m;
        String log = cut(text);
        if (log.contains("java.lang.OutOfMemoryError") || log.contains("Could not reserve enough space"))
            return log.contains("Could not reserve enough space")
                    ? t("Системе не хватило свободной памяти. Закрой лишние программы или уменьши память в настройках сборки.")
                    : t("Игре не хватило памяти. Добавь её в настройках сборки.");
        m = Pattern.compile("(?m)^(?>[^\\n]*?(?:Mod|мод) ')([^'\\n]+)' \\(([^)\\n]+)\\) (?>[^\\n]*?(?:requires|требует))(?>[^\\n]*?(?:of|мода|mod) (?:mod )?'?([\\w-]+)'?)[^\\n]*?(?:which is missing|missing|отсутству)", Pattern.CASE_INSENSITIVE).matcher(log);
        if (m.find()) return t("Моду «{0}» не хватает мода {1}. Найди его на вкладке «Моды» и установи.", m.group(1), m.group(3));
        if (log.contains("Incompatible mods found") || log.contains("Some of your mods are incompatible") || log.contains("ModResolutionException"))
            return t("Моды не подходят друг к другу или к этой версии игры. В журнале ниже написано, какие именно: обнови их или выключи.");
        m = Pattern.compile("Missing or unsupported mandatory dependencies:([\\s\\S]{0,400})").matcher(log);
        if (m.find()) return t("Не хватает обязательных модов или они не той версии:{0}", m.group(1).lines().limit(4).reduce("", (a, b) -> a + "\n" + b.strip()).stripTrailing());
        if (log.contains("UnsupportedClassVersionError"))
            return t("Моду или игре нужна Java новее. Убери свой путь к Java в настройках сборки, и лаунчер возьмёт подходящую.");
        if (log.contains("MixinApplyError") || log.contains("Mixin apply failed") || log.contains("MixinTransformerError")) {
            m = Pattern.compile("from mod ([\\w-]+)").matcher(log);
            return t("Мод не смог встроиться в игру{0}. Обычно он сделан для другой версии. Обнови его или выключи.", m.find() ? ": " + m.group(1) : "");
        }
        if (log.contains("Pixel format not accelerated") || log.contains("GLFW error 65542") || log.contains("WGL: The driver does not appear to support OpenGL"))
            return t("Видеодрайвер не поддерживает OpenGL. Поставь драйвер видеокарты с сайта её производителя.");
        if (log.contains("BackendCreationException") && log.contains("Failed to create backend OpenGL"))
            return t("Игра не смогла включить ни Vulkan, ни OpenGL. Поставь свежий драйвер видеокарты с сайта её производителя.");
        if (log.contains("GLFW error 65543")) return t("Видеокарта или её драйвер не умеет ту версию OpenGL, которую просит игра. Обнови драйвер.");
        if (log.contains("Unrecognized VM option") || log.contains("Unrecognized option:") || log.contains("Invalid maximum heap size"))
            return t("Java не поняла параметры запуска. Проверь их в настройках сборки.");
        if (log.contains("Could not find or load main class") || log.contains("ZipException") || log.contains("invalid LOC header"))
            return t("Файл игры или мода повреждён. Нажми «Проверить файлы» в настройках сборки, потом скачай моды заново.");
        if (log.contains("LinuxDisplay.getAvailableDisplayModes"))
            return t("Старым версиям на Linux нужна программа xrandr. Поставь пакет x11-xserver-utils (Debian, Ubuntu) или xorg-xrandr (Arch).");
        if (log.contains("EXCEPTION_ACCESS_VIOLATION") || log.contains("SIGSEGV"))
            return t("Упала сама Java, чаще всего из-за видеодрайвера или мода на графику. Обнови драйвер и попробуй без шейдеров.");
        return null;
    }
}
