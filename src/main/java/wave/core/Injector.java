package wave.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Дополнения, которые подключаются к игре при запуске. */
final class Injector {
    private static final String JAR = "authlib-injector-1.2.8.jar", SHA1 = "0e0e66d8a4f91a26f33b9c09f5cdffce4a11f0b8";

    private Injector() {}

    /**
     * Своё дополнение: игра спрашивает скины игроков у службы лаунчера по этому адресу; null, если их не показываем.
     * guest: игрок без лицензии, и заходить в мир друга игра должна без отметки на сайте Minecraft.
     */
    static String skins(String service, String uuid, boolean guest) throws IOException {
        byte[] code;
        try (InputStream in = Injector.class.getResourceAsStream("/agent/wave-skins.jar")) {
            code = in.readAllBytes();
        }
        var md = FileUtil.sha1();
        md.update(code);
        String sha1 = FileUtil.hex(md);
        // У другой сборки дополнения другая папка: открытую игрой программу Windows заменить не даст
        Path jar = Dirs.LIBRARIES.resolve("wave/skins").resolve(sha1.substring(0, 12)).resolve("wave-skins.jar");
        // По знаку «=» Java отделяет параметры дополнения: с ним в пути игра бы не открылась
        if (jar.toString().contains("=")) throw new IOException(jar.toString());
        if (!Files.isRegularFile(jar) || !FileUtil.sha1(jar).equals(sha1)) {
            Files.createDirectories(jar.getParent());
            Path tmp = Files.createTempFile(jar.getParent(), ".in", ".jar");
            try {
                Files.write(tmp, code);
                FileUtil.moveOver(tmp, jar);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
        return "-javaagent:" + jar + "=" + (service == null ? "-" : service) + "," + uuid + (guest ? ",guest" : "");
    }

    /**
     * authlib-injector заставляет игру брать профиль не у Mojang; официальный файл лежит в программе без изменений.
     * api это адрес службы, meta её описание.
     */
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
