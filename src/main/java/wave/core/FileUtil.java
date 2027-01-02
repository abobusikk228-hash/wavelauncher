package wave.core;

import static wave.core.Lang.t;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.HexFormat;
import java.util.function.Predicate;
import java.util.zip.*;

public final class FileUtil {
    private FileUtil() {}

    public static void moveOver(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static MessageDigest sha1() {
        return digest("SHA-1");
    }

    private static MessageDigest digest(String name) {
        try {
            return MessageDigest.getInstance(name);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha1(Path file) throws IOException {
        return sum(file, sha1());
    }

    public static String sha256(Path file) throws IOException {
        return sum(file, digest("SHA-256"));
    }

    public static String sha256(byte[] b) {
        return HexFormat.of().formatHex(digest("SHA-256").digest(b));
    }

    private static String sum(Path file, MessageDigest md) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
        }
        return hex(md);
    }

    public static String hex(MessageDigest md) {
        return HexFormat.of().formatHex(md.digest());
    }

    /** Удаляет папку целиком. По символическим ссылкам не ходит: удаляется сама ссылка. */
    public static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                Files.delete(f);
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                if (e != null) throw e;
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public static void copyTree(Path from, Path to, Job job) throws IOException {
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) throws IOException {
                Files.createDirectories(to.resolve(from.relativize(d).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                job.check();
                Files.copy(f, to.resolve(from.relativize(f).toString()), StandardCopyOption.REPLACE_EXISTING);
                job.done.addAndGet(a.size());
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public static long treeSize(Path dir) {
        long[] sum = {0};
        try {
            Files.walkFileTree(dir, new SimpleFileVisitor<>() {
                @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    sum[0] += a.size();
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFileFailed(Path f, IOException e) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
            // размер нужен только для показа
        }
        return sum[0];
    }

    /**
     * Путь внутри base из чужих данных (архив, сборка из интернета).
     * Имена вида ../../что-то и абсолютные пути отклоняются.
     */
    public static Path inside(Path base, String relative) throws IOException {
        String clean = relative.replace('\\', '/');
        Path root = base.toAbsolutePath().normalize();
        Path p;
        try {
            p = root.resolve(clean).normalize();
        } catch (InvalidPathException e) {
            throw new IOException(t("Недопустимое имя файла: {0}", relative), e);
        }
        if (clean.startsWith("/") || clean.matches("^[A-Za-z]:.*") || !p.startsWith(root) || p.equals(root))
            throw new IOException(t("Недопустимый путь в архиве: {0}", relative));
        return p;
    }

    /** Больше этого распакованный архив бывает, только если он и сам большой: мегабайт, из которого выходят сотни гигабайт, сделан, чтобы забить диск. */
    static final long ROOM = 2L << 30;

    /** Распаковывает файлы архива, чьё имя начинается с prefix (сам prefix отрезается). */
    public static void unzip(Path zip, String prefix, Path to, Predicate<String> accept) throws IOException {
        unzip(zip, prefix, to, accept, Math.max(ROOM, Files.size(zip) * 50));
    }

    static void unzip(Path zip, String prefix, Path to, Predicate<String> accept, long room) throws IOException {
        try (ZipFile z = new ZipFile(zip.toFile())) {
            byte[] buf = new byte[1 << 16];
            var it = z.entries();
            while (it.hasMoreElements()) {
                ZipEntry e = it.nextElement();
                if (e.isDirectory() || !e.getName().startsWith(prefix)) continue;
                String name = e.getName().substring(prefix.length());
                if (name.isEmpty() || !accept.test(name)) continue;
                Path out = inside(to, name);
                Files.createDirectories(out.getParent());
                // Размеру, который назван в архиве, не верим: считаем то, что вышло на самом деле
                try (InputStream in = z.getInputStream(e); OutputStream file = Files.newOutputStream(out)) {
                    for (int n; (n = in.read(buf)) > 0; ) {
                        if ((room -= n) < 0) throw new IOException(t("Архив {0} распаковывается в слишком много места. Похоже, его сделали, чтобы забить диск.", zip.getFileName()));
                        file.write(buf, 0, n);
                    }
                }
            }
        }
    }

    public static void zipTree(Path dir, String prefix, ZipOutputStream out, Predicate<Path> accept) throws IOException {
        if (!Files.isDirectory(dir)) return;
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                if (!a.isRegularFile() || !accept.test(f)) return FileVisitResult.CONTINUE;
                out.putNextEntry(new ZipEntry(prefix + dir.relativize(f).toString().replace('\\', '/')));
                Files.copy(f, out);
                out.closeEntry();
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Свободное имя файла в папке: «имя», «имя (2)», «имя (3)»… */
    public static Path free(Path dir, String base, String ext) {
        Path p = dir.resolve(base + ext);
        for (int i = 2; Files.exists(p); i++) p = dir.resolve(base + " (" + i + ")" + ext);
        return p;
    }

    /** Делает из названия безопасное имя файла для всех трёх систем. */
    public static String safeName(String name) {
        String s = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").strip();
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1);
        while (s.startsWith(".")) s = s.substring(1);
        if (s.length() > 60) s = s.substring(0, 60).strip();
        if (s.isEmpty() || s.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")) s = "_" + s;
        return s;
    }

    private static final String[] LATIN = ("a b v g d e zh z i y k l m n o p r s t u f kh ts ch sh shch _ y _ e yu ya").split(" ");

    /**
     * Имя папки латиницей. Java на Windows получает пути в кодировке системы, и на английской Windows
     * игра из папки с русским именем не запустится.
     */
    public static String folderName(String name) {
        StringBuilder b = new StringBuilder();
        for (char c : name.toCharArray()) {
            char low = Character.toLowerCase(c);
            String s = low == 'ё' ? "e" : low >= 'а' && low <= 'я' ? LATIN[low - 'а'].replace("_", "") : null;
            if (s == null) b.append(c);
            else b.append(c == low || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1));
        }
        String plain = java.text.Normalizer.normalize(b, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^\\x20-\\x7E]+", "_");
        String r = safeName(plain);
        return r.matches("[_\\s]*") ? "instance" : r;
    }

    public static String size(long bytes) {
        if (bytes < 1024) return t("{0} Б", bytes);
        double v = bytes / 1024.0;
        if (v < 1024) return t("{0} КБ", Math.round(v));
        v /= 1024;
        if (v < 1024) return t("{0} МБ", v < 10 ? String.format("%.1f", v) : String.valueOf(Math.round(v)));
        return t("{0} ГБ", String.format("%.1f", v / 1024));
    }
}
