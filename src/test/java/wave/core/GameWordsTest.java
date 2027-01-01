package wave.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Кнопки игры, которыми открывают мир для друзей. */
class GameWordsTest {
    private static final String OLD = "{\"menu.shareToLan\":\"Open to LAN\",\"lanServer.start\":\"Start LAN World\"}",
            NEW = "{\"options.worldOptions.button\":\"World Options...\",\"menu.multiplayerOptions.lan\":\"LAN\",\"menu.multiplayerOptions.applyChanges\":\"Apply\"}",
            // Перевод у Mojang один на много версий: в нём есть и старые слова, и новые
            RUSSIAN = "{\"menu.shareToLan\":\"Открыть для сети\",\"lanServer.start\":\"Открыть мир для сети\",\"options.worldOptions.button\":\"Настройки мира…\",\"menu.multiplayerOptions.lan\":\"Локальная сеть\",\"menu.multiplayerOptions.applyChanges\":\"§lПрименить\"}";

    /** Сборка на версии игры с такими словами внутри; lang это строка из options.txt. */
    private static Instance game(String mc, String file, String english, String lang) throws IOException {
        Path dir = Files.createDirectories(Dirs.VERSIONS.resolve(mc));
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(dir.resolve(mc + ".jar")))) {
            z.putNextEntry(new ZipEntry(file));
            z.write(english.getBytes(StandardCharsets.UTF_8));
        }
        Files.writeString(dir.resolve(mc + ".json"), "{\"assetIndex\":{\"id\":\"words\"}}");
        String hash = "ab" + "0".repeat(38);
        Files.createDirectories(Dirs.ASSETS.resolve("indexes"));
        Files.createDirectories(Dirs.ASSETS.resolve("objects/ab"));
        Files.writeString(Dirs.ASSETS.resolve("indexes/words.json"), "{\"objects\":{\"realms/lang/ru_ru.json\":{\"hash\":\"cd\"},\"minecraft/lang/ru_ru.json\":{\"hash\":\"" + hash + "\"}}}");
        Files.writeString(Dirs.ASSETS.resolve("objects/ab").resolve(hash), RUSSIAN);
        Instance in = Instance.create(mc, mc, Loader.VANILLA, null, "grass");
        Files.createDirectories(in.game());
        if (lang != null) Files.writeString(in.game().resolve("options.txt"), "fov:0\nlang:" + lang + "\n");
        return in;
    }

    @Test void buttonsAreNamedAsInTheGame() throws IOException {
        GameWords.Steps s = GameWords.openWorld(game("1.21.1", "assets/minecraft/lang/en_us.json", OLD, "ru_ru"));
        assertEquals(List.of("Открыть для сети", "Открыть мир для сети"), s.buttons());
        assertFalse(s.toggle());
        s = GameWords.openWorld(game("26.2", "assets/minecraft/lang/en_us.json", NEW, "ru_ru"));
        assertEquals(List.of("Настройки мира", "Локальная сеть", "Применить"), s.buttons());
        assertTrue(s.toggle());
        assertEquals(List.of("World Options", "LAN", "Apply"), GameWords.openWorld(game("26.3", "assets/minecraft/lang/en_us.json", NEW, "en_us")).buttons(), "игра на английском");
        assertEquals(List.of("Открыть для сети", "Открыть мир для сети"), GameWords.openWorld(game("1.20.1", "assets/minecraft/lang/en_us.json", OLD, null)).buttons(), "новой сборке лаунчер поставит свой язык");
        assertEquals(List.of("Open to LAN", "Start LAN"), GameWords.openWorld(game("1.8.9", "assets/minecraft/lang/en_US.lang", "menu.shareToLan=Open to LAN\nlanServer.start=Start LAN\n", "en_US")).buttons());
    }

    @Test void gameThatIsNotDownloadedYet() throws IOException {
        assertEquals(2, GameWords.openWorld(Instance.create("x", "1.19.2", Loader.VANILLA, null, "grass")).buttons().size());
        assertEquals(List.of("Настройки мира", "Локальная сеть", "Применить"), GameWords.openWorld(Instance.create("y", "26.4", Loader.VANILLA, null, "grass")).buttons());
    }
}
