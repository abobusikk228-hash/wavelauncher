package wave.core;

import static wave.core.Lang.t;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.Collectors;
import java.util.zip.*;

/**
 * Ищет в файле приметы вирусов. Только читает: ничего из файла не запускается.
 * Пороги подобраны на тысяче популярных модов с Modrinth: то, что встречается у обычных модов, само по себе не примета.
 */
public final class Scanner {
    /** VIRUS: обычному моду такое незачем. SUSPECT: бывает и у честных, решать человеку. */
    public enum Level {SUSPECT, VIRUS}

    /** where: класс или файл внутри, по которому это видно. */
    public record Finding(Level level, String text, String where) {}

    private record Sign(String group, String family, String text) {}

    private static final List<Sign> SIGNS = new ArrayList<>();
    private static final int SHORTEST;
    /** SHA-256 программ, которые честные моды носят с собой. По имени их узнавать нельзя: так назовётся и вирус. */
    static final Set<String> HONEST = new HashSet<>();

    static {
        try (var in = Scanner.class.getResourceAsStream("/guard/signs.txt"); var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String s; (s = r.readLine()) != null; ) {
                if (s.isBlank() || s.startsWith("#")) continue;
                String group = s.substring(0, s.indexOf(' ')), text = s.substring(12).replaceAll("[\\[\\]]", "");
                int bar = group.equals("known") ? text.indexOf('|') : -1;
                SIGNS.add(new Sign(group, bar < 0 ? null : text.substring(0, bar), text.substring(bar + 1).toLowerCase(Locale.ROOT)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try (var in = Scanner.class.getResourceAsStream("/guard/known.txt"); var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            r.lines().filter(s -> !s.startsWith("#")).forEach(HONEST::add);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        SHORTEST = SIGNS.stream().mapToInt(s -> s.text.length()).min().orElse(0);
    }

    /** Один архив: файл целиком или вложенный в него. Приметы складываются только внутри одного. */
    private static final class Unit {
        final String name;
        int classes;
        /** Группа примет, затем найденное и место первой находки. */
        final Map<String, Map<String, String>> found = new HashMap<>();

        Unit(String name) {
            this.name = name;
        }

        void add(String group, String text, String where) {
            found.computeIfAbsent(group, k -> new LinkedHashMap<>()).putIfAbsent(text, where);
        }

        int count(String group) {
            return found.getOrDefault(group, Map.of()).size();
        }

        boolean has(String... groups) {
            return Arrays.stream(groups).anyMatch(found::containsKey);
        }

        String where(String group) {
            String s = found.get(group).values().iterator().next();
            return name.isEmpty() ? s : name + " / " + s;
        }
    }

    /** Больше в файле такого размера читать не станем: честному моду столько не нужно. */
    private static final long LIMIT = 4L << 30;
    /** В больших модах подгрузка кода бывает нужна для дела, а крошечный мод из неё одной похож на приманку. */
    private static final int SMALL = 60;
    private static final Pattern PICTURE = Pattern.compile(".*\\.(png|jpe?g|gif|ico|ogg|wav|mp3|txt|json|lang|mcmeta|nbt|ttf|properties)"),
            PROGRAM = Pattern.compile(".*\\.(exe|scr|pif|msi|bat|cmd|vbs|vbe|jse|wsf|hta|lnk|reg)"),
            INSIDE_PACK = Pattern.compile(".*\\.(ps1|dll|jar|class|apk|com)"),
            TEXT = Pattern.compile(".*\\.(json|txt|properties|cfg|toml|js|yml|dat|mf)"),
            BASE64 = Pattern.compile("[A-Za-z0-9+/_-]{12,}={0,2}"), HEX = Pattern.compile("(?:[0-9a-fA-F]{2}){8,}"),
            HOOK = Pattern.compile("api/webhooks/\\d{5,}/[\\w-]{20,}"), BOT = Pattern.compile("\\b\\d{8,10}:AA[\\w-]{33}\\b"),
            LINK = Pattern.compile("(?i)https?://(?!textures\\.minecraft\\.net)[^\\s\"']+"), BARE = Pattern.compile("(?i)https?://\\d+\\.\\d+\\.\\d+\\.\\d+.*");
    private static final Set<String> ACCESS = Set.of("net/minecraft/class_320.method_1674", "net/minecraft/class_320.method_1675", "net/minecraft/client/User.m_92547_",
            "net/minecraft/client/User.getAccessToken", "net/minecraft/client/User.getSessionId", "net/minecraft/util/Session.func_148254_d", "net/minecraft/util/Session.func_111286_b");

    private final boolean mod;
    private final List<Unit> units = new ArrayList<>();
    private long read;
    /** Проверка упёрлась в предел, и дальше файл не читала. */
    private boolean full;

    private Scanner(boolean mod) {
        this.mod = mod;
    }

    /** Мод, ресурспак, шейдеры или любой другой файл сборки: что это, видно по имени и месту. */
    static List<Finding> scan(Path file) throws IOException {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT).replaceFirst("\\.disabled$", "");
        byte[] head;
        try (InputStream in = Files.newInputStream(file)) {
            head = in.readNBytes(2);
        }
        if (head.length == 2 && head[0] == 'M' && head[1] == 'Z' && !name.endsWith(".dll") || PROGRAM.matcher(name).matches())
            return List.of(new Finding(Level.SUSPECT, t("Это программа для Windows, а не мод и не настройки."), ""));
        boolean jar = name.endsWith(".jar") || name.endsWith(".litemod"), zip = head.length == 2 && head[0] == 'P' && head[1] == 'K';
        return jar || zip ? scan(file, jar || file.getParent().endsWith("mods")) : List.of();
    }

    /** mod: в файле должен быть код. В ресурспаке и шейдерах его быть не может. */
    static List<Finding> scan(Path file, boolean mod) throws IOException {
        Scanner s = new Scanner(mod);
        Unit u = new Unit("");
        s.units.add(u);
        try {
            s.archive(u, file, 0);
        } catch (ZipException e) {
            // такой архив не откроет и сама игра
        }
        return s.judge();
    }

    // ---------- Чтение ----------

    private void entry(Unit u, String name, InputStream in, int depth) throws IOException {
        byte[] head = in.readNBytes(4096);
        if (head.length < 4) return;
        String low = name.toLowerCase(Locale.ROOT);
        if (ClassFile.is(head)) {
            ClassFile c = ClassFile.read(all(head, in));
            u.classes++;
            if (!mod || PICTURE.matcher(low).matches()) u.add(mod ? "disguised" : "program", name, name);
            if (c != null) look(u, c);
        } else if (head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4) {
            if (depth > 5) {
                full = true;
                return;
            }
            Unit inner = new Unit(u.name.isEmpty() ? name : u.name + " / " + name);
            units.add(inner);
            nested(inner, all(head, in), depth + 1);
            if (inner.classes > 0 && PICTURE.matcher(low).matches()) u.add("disguised", name, name);
        } else if (head[0] == 'M' && head[1] == 'Z') {
            byte[] b = all(head, in);
            int pe = b.length > 64 ? b[60] & 255 | (b[61] & 255) << 8 | (b[62] & 255) << 16 : 0;
            boolean program = pe > 0 && pe + 24 < b.length && b[pe] == 'P' && b[pe + 1] == 'E', library = program && (b[pe + 23] & 0x20) != 0;
            if (program && !(mod && (library || HONEST.contains(FileUtil.sha256(b))))) u.add("program", name, name);
        } else if (PROGRAM.matcher(low).matches() || !mod && INSIDE_PACK.matcher(low).matches()) u.add("program", name, name);
        else if (TEXT.matcher(low).matches()) text(u, new String(head, StandardCharsets.ISO_8859_1) + new String(in.readNBytes(1 << 20), StandardCharsets.ISO_8859_1), name, "text ");
    }

    private void nested(Unit u, byte[] b, int depth) throws IOException {
        int n = 0, all = -1;
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(b))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null && !full; n++) if (!e.isDirectory()) entry(u, e.getName(), z, depth);
        } catch (IllegalArgumentException | IOException e) {
            n = -2;
        }
        for (int i = b.length - 22; i >= 0 && i > b.length - 70_000 && all < 0; i--)
            if (b[i] == 'P' && b[i + 1] == 'K' && b[i + 2] == 5 && b[i + 3] == 6) all = b[i + 10] & 255 | (b[i + 11] & 255) << 8;
        if (all < 0 || n == all || full) return;
        // Подряд архив читается не так, как по оглавлению. Игра читает по оглавлению, и вирус мог на это рассчитывать
        Path tmp = Files.createTempFile("wave", ".zip");
        try {
            Files.write(tmp, b);
            archive(u, tmp, depth);
        } catch (ZipException e) {
            // не откроет и игра
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void archive(Unit u, Path file, int depth) throws IOException {
        try (ZipFile z = new ZipFile(file.toFile())) {
            for (var it = z.entries(); it.hasMoreElements() && !full; ) {
                ZipEntry e = it.nextElement();
                if (!e.isDirectory()) try (InputStream in = z.getInputStream(e)) {
                    entry(u, e.getName(), in, depth);
                } catch (IOException x) {
                    // Битый файл не прочтёт и игра, а остальные она возьмёт: идём дальше
                }
            }
        }
    }

    private byte[] all(byte[] head, InputStream in) throws IOException {
        byte[] rest = in.readNBytes(256 << 20);
        if ((read += rest.length) > LIMIT || in.read() >= 0) full = true;
        byte[] b = Arrays.copyOf(head, head.length + rest.length);
        System.arraycopy(rest, 0, b, head.length, rest.length);
        return b;
    }

    private void look(Unit u, ClassFile c) {
        for (String s : c.strings) {
            if (s.length() < SHORTEST) continue;
            text(u, s, c.name, "");
            if (s.length() < 12) continue;
            if (s.contains("//:ptth") || s.contains("//:sptth")) {
                text(u, new StringBuilder(s).reverse().toString(), c.name, "secret ");
                u.add("reversed", s, c.name);
            }
            String d = decode(s);
            if (d != null) text(u, d, c.name, "secret ");
        }
        for (String s : c.built) text(u, s, c.name, "secret ");

        boolean net = c.calls("java/net/URL.openStream", "java/net/URL.openConnection") || c.classes.contains("java/net/http/HttpClient") || c.classes.contains("okhttp3/OkHttpClient")
                || c.classes.stream().anyMatch(x -> x.startsWith("org/apache/http/client/methods/"));
        boolean define = c.parent.equals("java/lang/ClassLoader") || c.methods.stream().anyMatch(x -> x.endsWith(".defineClass") || x.endsWith(".defineHiddenClass"));
        if (net) u.add("net", c.name, c.name);
        if (c.calls("java/lang/Runtime.exec", "java/lang/ProcessBuilder.start")) u.add("exec", c.name, c.name);
        if (define) u.add("define", c.name, c.name);
        if (define || c.calls("java/net/URLClassLoader.<init>", "java/net/URLClassLoader.newInstance")) u.add("load", c.name, c.name);
        for (String m : ACCESS) if (c.methods.contains(m)) u.add("access", m, c.name);
        // Так fractureiser дописывал себя в чужие моды: всё, что он вызывает, собрано по буквам
        if (c.built.size() > 2 && c.calls("java/net/URL.<init>") && c.calls("java/lang/Class.forName") && c.calls("java/lang/reflect/Constructor.newInstance")) u.add("known", "fractureiser", c.name);
    }

    private static String decode(String s) {
        if (HEX.matcher(s).matches()) {
            byte[] x = new byte[s.length() / 2];
            for (int i = 0; i < x.length; i++) x[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
            if (ClassFile.printable(x)) return new String(x, StandardCharsets.ISO_8859_1);
        }
        if (BASE64.matcher(s).matches()) try {
            byte[] x = Base64.getDecoder().decode(s.replace('-', '+').replace('_', '/').replace("=", ""));
            if (ClassFile.printable(x)) return new String(x, StandardCharsets.ISO_8859_1);
        } catch (IllegalArgumentException e) {
            // обычное слово
        }
        return null;
    }

    /** how: пусто для обычной строки, «secret » для спрятанной, «text » для текстового файла. */
    private static void text(Unit u, String s, String where, String how) {
        String low = s.toLowerCase(Locale.ROOT);
        for (Sign x : SIGNS) if (low.contains(x.text)) {
            if (x.family != null) u.add("known", x.family, where);
            else u.add(how + x.group, x.text, where);
        }
        if (low.contains("webhooks/") && HOOK.matcher(s).find()) u.add("hook", "Discord", where);
        if (low.contains(":aa") && BOT.matcher(s).find()) u.add("hook", "Telegram", where);
        if (how.equals("secret ")) {
            Matcher m = LINK.matcher(s);
            if (m.find()) u.add(BARE.matcher(m.group()).matches() ? "secret address" : "secret link", m.group(), where);
        }
    }

    // ---------- Выводы ----------

    private final List<Finding> result = new ArrayList<>();

    private void tell(Unit u, String group, Level level, String text) {
        if (result.stream().noneMatch(f -> f.text.equals(text))) result.add(new Finding(level, text, u.where(group)));
    }

    private List<Finding> judge() {
        boolean programs = false;
        for (Unit u : units) {
            if (u.has("known")) tell(u, "known", Level.VIRUS, t("Известный вирус {0}.", String.join(", ", u.found.get("known").keySet())));
            for (String how : List.of("", "secret ")) {
                boolean secret = !how.isEmpty();
                // Одно имя файла ещё ни о чём не говорит: через CryptUnprotectData его же упоминают обычные библиотеки
                if (u.count(how + "browser") > (secret ? 0 : 1)) tell(u, how + "browser", Level.VIRUS, t("Ищет пароли и куки, сохранённые в браузере."));
                if (u.has(how + "discord")) tell(u, how + "discord", Level.VIRUS, t("Ищет ключ входа в Discord."));
                if (u.has(how + "wallet")) tell(u, how + "wallet", Level.VIRUS, t("Ищет криптокошельки."));
                if (u.has(how + "telegram")) tell(u, how + "telegram", Level.VIRUS, t("Ищет файлы входа в Telegram."));
                if (u.has(how + "launcher")) tell(u, how + "launcher", secret || u.has("net", "hook") ? Level.VIRUS : Level.SUSPECT, t("Читает файлы, в которых лаунчеры хранят вход в аккаунт."));
                if (u.has(how + "defender")) tell(u, how + "defender", Level.VIRUS, t("Отключает защиту Windows."));
                if (u.has(how + "fetch")) tell(u, how + "fetch", secret || u.has("exec") ? Level.VIRUS : Level.SUSPECT, t("Командой Windows качает из интернета программу и запускает её."));
                if (u.has(how + "startup")) tell(u, how + "startup", secret ? Level.VIRUS : Level.SUSPECT, t("Прописывается в автозагрузку Windows."));
                if (u.has(how + "chain")) tell(u, how + "chain", secret || u.has("load") ? Level.VIRUS : Level.SUSPECT, t("Берёт адрес сервера из блокчейна, так прячутся вирусы."));
            }
            boolean sends = u.has("hook", "webhook", "bot"), hides = u.has("secret webhook", "secret bot");
            if (u.has("access") && (sends || hides)) tell(u, "access", u.has("hook") || hides ? Level.VIRUS : Level.SUSPECT, t("Берёт ключ входа в твой аккаунт Minecraft и умеет отправлять сообщения в Discord или Telegram."));
            if (u.has("token")) tell(u, "token", sends || hides ? Level.VIRUS : Level.SUSPECT, t("Обходным путём достаёт ключ входа в твой аккаунт Minecraft."));
            if (hides) tell(u, u.has("secret webhook") ? "secret webhook" : "secret bot", Level.VIRUS, t("Прячет адрес, на который отправляет данные."));
            else if (u.has("hook")) tell(u, "hook", Level.SUSPECT, t("Отправляет данные в чужой канал {0}: его адрес вшит в файл.", u.found.get("hook").keySet().iterator().next()));
            if (u.has("reversed")) tell(u, "reversed", u.has("load", "exec") ? Level.VIRUS : Level.SUSPECT, t("Прячет адрес сайта: он записан задом наперёд."));
            if (u.has("secret address")) tell(u, "secret address", u.has("load", "exec") ? Level.VIRUS : Level.SUSPECT, t("Прячет адрес сервера, к которому подключается."));
            else if (u.has("secret link") && u.has("load", "exec") && u.classes < 60) tell(u, "secret link", Level.SUSPECT, t("Прячет адрес сервера, к которому подключается."));
            if (u.has("define") && u.has("net") && u.classes <= SMALL && u.name.isEmpty() && mod) tell(u, "define", Level.SUSPECT, t("Скачивает код из интернета и сразу выполняет его: что в нём, заранее не узнать."));
            if (u.has("disguised")) tell(u, "disguised", Level.SUSPECT, t("Прячет код под видом картинки, звука или текста."));
            if (u.has("program") && !programs) tell(u, "program", Level.SUSPECT, mod ? t("Внутри лежит программа для Windows: {0}. Модам она почти никогда не нужна.", name(u))
                    : t("Внутри лежит программа: {0}. Ресурспакам и шейдерам она не нужна.", name(u)));
            programs |= u.has("program");
        }
        if (full) result.add(new Finding(Level.SUSPECT, t("Файл слишком большой или запутанный: проверить его целиком не вышло."), ""));
        result.sort(Comparator.comparing((Finding f) -> f.level).reversed());
        return result;
    }

    private static String name(Unit u) {
        List<String> l = u.found.get("program").keySet().stream().map(s -> s.substring(s.lastIndexOf('/') + 1)).limit(3).collect(Collectors.toList());
        return String.join(", ", l);
    }
}
