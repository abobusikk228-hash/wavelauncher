package wave.core;

import com.sun.source.tree.*;
import com.sun.source.util.*;
import org.junit.jupiter.api.*;

import javax.tools.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Читает исходники и сверяет их с файлами перевода. */
class LangTest {
    private static final Pattern RU = Pattern.compile("[А-Яа-яЁё]");
    /** Русские буквы здесь нужны самой программе, а не человеку. */
    private static final Set<String> LOGIC = Set.of("Diagnosis.java", "FileUtil.java", "Lang.java", "SkinCatalog.java");
    private static final Map<String, String> keys = new LinkedHashMap<>();
    private static final List<String> bare = new ArrayList<>();

    @BeforeAll static void scan() throws Exception {
        List<Path> files;
        try (var s = Files.walk(Path.of("src/main/java"))) {
            files = s.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
        JavaCompiler c = ToolProvider.getSystemJavaCompiler();
        var fm = c.getStandardFileManager(null, null, null);
        JavacTask task = (JavacTask) c.getTask(null, fm, null, List.of("-proc:none"), null, fm.getJavaFileObjectsFromPaths(files));
        for (CompilationUnitTree cu : task.parse()) {
            String file = Path.of(cu.getSourceFile().toUri()).getFileName().toString();
            new TreeScanner<Void, Void>() {
                @Override public Void visitMethodInvocation(MethodInvocationTree m, Void v) {
                    String n = m.getMethodSelect().toString();
                    int at = n.equals("t") || n.equals("key") ? 0 : n.endsWith("plural") ? 1 : n.endsWith(".say") ? 0 : -1;
                    if (at < 0 || m.getArguments().size() <= at) return super.visitMethodInvocation(m, v);
                    List<ExpressionTree> a = new ArrayList<>(m.getArguments());
                    if (a.get(at) instanceof LiteralTree l && l.getValue() instanceof String s) {
                        keys.putIfAbsent(s, file);
                        a.remove(at);
                        for (int i = 0; n.equals("t") && i < 10; i++)
                            assertEquals(i < a.size(), s.contains("{" + i + "}"), file + ": " + s);
                    }
                    return scan(a, v);
                }

                @Override public Void visitLiteral(LiteralTree l, Void v) {
                    if (l.getValue() instanceof String s && RU.matcher(s).find() && !LOGIC.contains(file)) bare.add(file + ": " + s);
                    return null;
                }
            }.scan(cu, null);
        }
    }

    private static Set<String> holes(String s) {
        return Pattern.compile("\\{\\d}").matcher(s).results().map(r -> r.group()).collect(Collectors.toCollection(TreeSet::new));
    }

    @Test void everyPhraseIsMarkedForTranslation() {
        assertEquals(List.of(), bare);
        assertTrue(keys.size() > 400);
    }

    @Test void everyPhraseIsTranslated() {
        List<String> wrong = new ArrayList<>();
        for (Lang l : Lang.values()) {
            if (l == Lang.RU) continue;
            Map<String, String> w = l.words();
            keys.forEach((k, file) -> {
                String t = w.get(k);
                if (t == null) wrong.add(l.code + " нет (" + file + "): " + k);
                else if (t.isBlank() || !holes(t).equals(holes(k))) wrong.add(l.code + " не совпадают {n}: " + k + " → " + t);
                else if (k.startsWith(" ") != t.startsWith(" ") || k.endsWith(" ") != t.endsWith(" ")) wrong.add(l.code + " пробелы по краям: " + k);
                else if (l != Lang.UK && RU.matcher(t).find()) wrong.add(l.code + " осталось по-русски: " + t);
                else if (k.split("\\|").length == 3 && t.split("\\|").length != (l == Lang.UK ? 3 : 2)) wrong.add(l.code + " формы слова: " + k + " → " + t);
            });
            for (String k : w.keySet()) if (!keys.containsKey(k)) wrong.add(l.code + " лишнее: " + k);
        }
        assertTrue(wrong.isEmpty(), wrong.size() + "\n" + String.join("\n", wrong));
    }

    @Test void plurals() {
        Lang was = Lang.now();
        try {
            Lang.use(Lang.RU);
            assertEquals("21 файл", Lang.plural(21, "файл|файла|файлов"));
            assertEquals("12 файлов", Lang.plural(12, "файл|файла|файлов"));
            Lang.use(Lang.EN);
            assertEquals("1 file", Lang.plural(1, "файл|файла|файлов"));
            assertEquals("0 files", Lang.plural(0, "файл|файла|файлов"));
            assertEquals("2 GB", Lang.t("{0} ГБ", 2));
        } finally {
            Lang.use(was);
        }
    }
}
