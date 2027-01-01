package wave.core;

import com.google.gson.reflect.TypeToken;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Язык лаунчера. В коде фразы написаны по-русски, перевод ищется по ним в lang/<код>.json.
 * Тест LangTest следит, чтобы ни одна фраза не осталась без перевода.
 */
public enum Lang {
    RU("ru", "Русский", "ru_RU"), EN("en", "English", null), UK("uk", "Українська", "uk_UA"), DE("de", "Deutsch", "de_DE"), ES("es", "Español", "es_ES");

    public final String code, title;
    /** Код языка в самой игре; null, если это её язык по умолчанию. */
    public final String game;
    private Map<String, String> words;
    private static volatile Lang now;
    private static final String SYSTEM = Locale.getDefault().getLanguage();

    Lang(String code, String title, String game) {
        this.code = code;
        this.title = title;
        this.game = game;
    }

    public static Lang now() {
        Lang l = now;
        if (l == null) use(l = Optional.ofNullable(of(Settings.get().language)).orElseGet(Lang::system));
        return l;
    }

    public static void use(Lang l) {
        now = l;
        // Чтобы и дробные числа писались так, как принято в этом языке
        Locale.setDefault(l.locale());
    }

    public static Lang of(String code) {
        for (Lang l : values()) if (l.code.equals(code)) return l;
        return null;
    }

    /** Язык системы, а если такого нет, английский. */
    public static Lang system() {
        Lang l = of(SYSTEM);
        return l != null ? l : Set.of("be", "kk", "ky", "tg", "uz").contains(SYSTEM) ? RU : EN;
    }

    public Locale locale() {
        return Locale.forLanguageTag(code);
    }

    /** Фраза на выбранном языке; {0}, {1} и дальше заменяются на args. */
    public static String t(String ru, Object... args) {
        return now().say(ru, args);
    }

    public String say(String ru, Object... args) {
        String s = find(ru);
        if (args.length == 0) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' && i + 2 < s.length() && s.charAt(i + 2) == '}' && Character.isDigit(s.charAt(i + 1)) && s.charAt(i + 1) - '0' < args.length) {
                b.append(args[s.charAt(i + 1) - '0']);
                i += 2;
            } else b.append(c);
        }
        return b.toString();
    }

    /** Помечает фразу для перевода, когда сам перевод понадобится позже. */
    public static String key(String ru) {
        return ru;
    }

    /** Число с существительным. forms: формы через черту, «файл|файла|файлов»; в других языках их может быть две.
     *  Если число стоит внутри фразы, его место отмечает {0}. */
    public static String plural(long n, String forms) {
        String f = form(n, forms);
        return f.contains("{0}") ? f.replace("{0}", String.valueOf(n)) : n + " " + f;
    }

    private static String form(long n, String forms) {
        String[] f = now().find(forms).split("\\|");
        if (f.length < 3) return n == 1 ? f[0] : f[f.length - 1];
        long d = n % 10, h = n % 100;
        return d == 1 && h != 11 ? f[0] : d >= 2 && d <= 4 && (h < 12 || h > 14) ? f[1] : f[2];
    }

    private String find(String ru) {
        return this == RU ? ru : words().getOrDefault(ru, ru);
    }

    synchronized Map<String, String> words() {
        if (words == null) {
            try (InputStream in = Lang.class.getResourceAsStream("/lang/" + code + ".json")) {
                words = Json.GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), new TypeToken<Map<String, String>>() {}.getType());
            } catch (IOException | RuntimeException e) {
                words = Map.of();
            }
        }
        return words;
    }
}
