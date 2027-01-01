package wave.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** authlib-injector: заставляет игру брать профиль и скин не у Mojang. Официальный файл лежит в программе без изменений. */
final class Injector {
    private static final String JAR = "authlib-injector-1.2.8.jar", SHA1 = "0e0e66d8a4f91a26f33b9c09f5cdffce4a11f0b8";

    private Injector() {}

    /** Параметры Java: api это адрес службы, meta её описание. */
    static List<String> args(String api, String meta) throws IOException {
        Path jar = Dirs.LIBRARIES.resolve("moe/yushi/authlib-injector").resolve(JAR);
        if (!Files.isRegularFile(jar) || !FileUtil.sha1(jar).equals(SHA1)) {
            Files.createDirectories(jar.getParent());
            Path tmp = Files.createTempFile(jar.getParent(), ".in", ".jar");
            try (InputStream in = Injector.class.getResourceAsStream("/agent/" + JAR)) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                FileUtil.moveOver(tmp, jar);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
        // Описание службы передаём сами, иначе без интернета игра закрывалась бы при запуске
        return List.of("-javaagent:" + jar + "=" + api, "-Dauthlibinjector.side=client", "-Dauthlibinjector.noLogFile",
                "-Dauthlibinjector.yggdrasil.prefetched=" + Base64.getEncoder().encodeToString(meta.getBytes(StandardCharsets.UTF_8)));
    }
}
