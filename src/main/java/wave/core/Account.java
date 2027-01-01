package wave.core;

import static wave.core.Lang.t;

import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;

/** Профиль игрока: лицензия Microsoft, учётная запись Ely.by или офлайн-ник. */
public final class Account {
    private static final Path FILE = Dirs.ROOT.resolve("accounts.json");
    private static List<Account> list;

    public String type, name, uuid;
    public boolean active;
    public String accessToken, refreshToken, clientId, clientToken, xuid, skinUrl;
    /** Скин из лаунчера, надетый на офлайн-профиль. */
    public String skin;
    public long expires;

    public boolean microsoft() {
        return "msa".equals(type);
    }

    public boolean ely() {
        return "ely".equals(type);
    }

    public String kind() {
        return microsoft() ? t("Лицензия") : ely() ? "Ely.by" : t("Офлайн");
    }

    void refresh(Job job) throws IOException {
        if (microsoft()) Microsoft.refresh(this, job);
        else if (ely()) ElyBy.refresh(this, job);
    }

    public static Account offline(String name) {
        Account a = new Account();
        a.type = "offline";
        a.name = name;
        // Так же считает UUID сервер без проверки лицензии, поэтому вещи игрока не потеряются
        a.uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
        return a;
    }

    /** Офлайн-профиль с этим ником: сохранённый, если такой есть, чтобы на нём остался его скин. */
    public static Account byNick(String name) {
        for (Account a : all()) if (!a.microsoft() && !a.ely() && a.name.equals(name)) return a;
        return offline(name);
    }

    public static boolean validName(String name) {
        return name.matches("[A-Za-z0-9_]{3,16}");
    }

    public static synchronized List<Account> all() {
        if (list == null) {
            list = new ArrayList<>();
            try {
                if (Files.exists(FILE)) {
                    List<Account> read = Json.GSON.fromJson(Files.readString(FILE), new TypeToken<List<Account>>() {}.getType());
                    if (read != null) for (Account a : read) if (a != null && a.name != null && a.uuid != null) list.add(a);
                }
            } catch (IOException | RuntimeException e) {
                System.err.println(t("Не читаются профили: {0}", e.getMessage()));
            }
        }
        return List.copyOf(list);
    }

    public static synchronized Account active() {
        List<Account> l = all();
        return l.stream().filter(a -> a.active).findFirst().orElse(l.isEmpty() ? null : l.get(0));
    }

    /** Добавляет профиль или обновляет такой же и делает его текущим. */
    public static synchronized void put(Account a) throws IOException {
        all();
        list.removeIf(x -> x.type.equals(a.type) && x.uuid.equals(a.uuid));
        list.add(a);
        select(a);
    }

    public static synchronized void select(Account a) throws IOException {
        all();
        for (Account x : list) x.active = x == a;
        save();
    }

    /** Надевает скин на офлайн-профиль; null снимает. */
    public static synchronized void wear(Account a, String skin) throws IOException {
        a.skin = skin;
        save();
    }

    public static synchronized void remove(Account a) throws IOException {
        all();
        list.remove(a);
        if (a.active && !list.isEmpty()) list.get(0).active = true;
        save();
    }

    static synchronized void save() throws IOException {
        Json.write(FILE, list);
        // В файле лежат ключи входа, другим пользователям компьютера их видеть незачем
        if (Os.CURRENT != Os.WINDOWS) Files.setPosixFilePermissions(FILE, PosixFilePermissions.fromString("rw-------"));
    }
}
