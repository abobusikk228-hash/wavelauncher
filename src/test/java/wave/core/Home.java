package wave.core;

import org.junit.jupiter.api.extension.*;

import java.io.IOException;
import java.nio.file.*;

/** Каждому классу тестов своя пустая папка данных, чтобы классы можно было проверять одновременно. Язык фраз русский. */
public class Home implements BeforeAllCallback {
    @Override public void beforeAll(ExtensionContext c) throws IOException {
        Path home = Path.of(System.getProperty("wave.tests"), c.getRequiredTestClass().getSimpleName());
        if (Files.exists(home)) FileUtil.deleteTree(home);
        System.setProperty("wave.home", home.toString());
        Dirs.create();
        Lang.use(Lang.RU);
    }
}
