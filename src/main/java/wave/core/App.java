package wave.core;

import java.io.*;
import java.util.Properties;

/** Сведения о самой программе. */
public final class App {
    public static final String NAME = "Wavelauncher";
    private static final Properties PROPS = load();
    public static final String VERSION = PROPS.getProperty("version", "dev");
    public static final String CLIENT_ID = PROPS.getProperty("microsoft.clientId", "").strip();
    /** Где искать новые версии: владелец/репозиторий на GitHub. */
    public static final String REPOSITORY = PROPS.getProperty("github.repository", "").strip();

    private App() {}

    private static Properties load() {
        Properties p = new Properties();
        try (InputStream in = App.class.getResourceAsStream("/wavelauncher.properties")) {
            if (in != null) p.load(in);
        } catch (IOException ignored) {
            // без файла работают значения по умолчанию
        }
        return p;
    }
}
