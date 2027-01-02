package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Общие настройки лаунчера. */
public final class Settings {
    private static final Path FILE = Dirs.ROOT.resolve("settings.json");
    private static Settings current;

    /** Язык лаунчера; пока null, при запуске спрашиваем. */
    public String language;
    public boolean dark = true;
    public int memory = Memory.recommended();
    public int width = 1280, height = 720;
    public boolean fullscreen;
    /** Что делать с окном, пока идёт игра: stay, hide. */
    public String whilePlaying = "stay";
    public boolean snapshots, oldVersions;
    public String clientId = "";
    public String lastInstance;
    public int windowWidth, windowHeight;
    public boolean waves = true;
    /** Что позади панелей: forest (зимний лес), waves (волны в шапке). */
    public String scene = "forest";
    /** Рождественское оформление: auto (по календарю), on, off. */
    public String holiday = "auto";
    /** Снег падает, гирлянда мигает. */
    public boolean snow = true;
    /** Кисть редактора скинов красит с лёгкой неровностью. */
    public boolean roughBrush = true;
    /** Показывать в игре скины тех, кого сервер без проверки лицензии прислал без скина. */
    public boolean playerSkins = true;
    /** Где искать их сначала: ник бывает занят разными людьми. */
    public String skinsFirst = PlayerSkins.Source.ELY.name();
    /** Просить Windows запускать игру на мощной видеокарте. Это запись в реестре, поэтому включает её только сам человек. */
    public boolean strongCard;
    /** Для каких программ Java лаунчер уже попросил, чтобы потом убрать ровно эти записи. */
    public Set<String> strongJavas = new TreeSet<>();
    /** Проверять моды, ресурспаки и шейдеры на вирусы. */
    public boolean guard = true;
    /** SHA-1 файлов, которые проверке не понравились, а человек их оставил. */
    public Set<String> trusted = new TreeSet<>();
    /** Проверять при запуске, не вышла ли новая версия лаунчера. */
    public boolean updates = true;
    /** Версия, которая открывалась в прошлый раз. */
    public String version;
    /** Обновление, которое на этом компьютере не открылось: само оно больше не предлагается. */
    public String badUpdate;

    public static synchronized Settings get() {
        if (current == null) {
            // Обычные настройки нужны уже при чтении: о повреждённом файле надо сказать на каком-то языке, а язык записан в нём же
            current = new Settings();
            if (Files.exists(FILE)) try {
                current = Json.GSON.fromJson(Json.read(FILE), Settings.class);
            } catch (IOException | JsonParseException e) {
                System.err.println(FILE + ": " + e.getMessage());
            }
            if (current.trusted == null) current.trusted = new TreeSet<>();
            if (current.strongJavas == null) current.strongJavas = new TreeSet<>();
            if (current.memory <= 0) current.memory = Memory.recommended();
        }
        return current;
    }

    public synchronized void save() {
        try {
            Json.write(FILE, this);
        } catch (IOException e) {
            System.err.println(t("Не сохранились настройки: {0}", e.getMessage()));
        }
    }

    public void strongCard(boolean on) {
        strongCard = on;
        save();
        if (!on) Cards.forget();
    }

    /** Пора ли украшать лаунчер: сам он это делает с 1 декабря по 14 января. */
    public boolean festive(LocalDate day) {
        if ("on".equals(holiday)) return true;
        if ("off".equals(holiday)) return false;
        return day.getMonth() == Month.DECEMBER || day.getMonth() == Month.JANUARY && day.getDayOfMonth() <= 14;
    }

    public String microsoftClientId() {
        return clientId == null || clientId.isBlank() ? App.CLIENT_ID : clientId.strip();
    }
}
