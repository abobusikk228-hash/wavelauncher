package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;

/** Профиль игрока: лицензия Microsoft, учётная запись Ely.by или другого сервера входа, ник из TLauncher или просто ник. */
public final class Account {
    private static final Path FILE = Dirs.ROOT.resolve("accounts.json");
    private static List<Account> list;

    public String type, name, uuid;
    public boolean active;
    public String accessToken, refreshToken, clientId, clientToken, xuid, skinUrl;
    /** Скин из лаунчера, надетый на офлайн-профиль. */
    public String skin;
    public long expires;
    /** Ключи входа, запертые в {@link Vault}: в файле они лежат только так, если есть чем запереть. */
    private String keys;
    /** Адрес и название сервера входа, если это не Microsoft и не Ely.by. */
    public String api, server;
    /** Ник из TLauncher: вход в игру для него такой же, как без лицензии, а скин лежит там. */
    private boolean tlauncher;

    public boolean microsoft() {
        return "msa".equals(type);
    }

    public boolean ely() {
        return "ely".equals(type);
    }

    /** Профиль с сервера, который умеет заменять сервер Mojang: LittleSkin и другие. */
    public boolean yggdrasil() {
        return "yggdrasil".equals(type);
    }

    /** Вошёл с паролем, и серверы могут его проверить. */
    public boolean online() {
        return microsoft() || ely() || yggdrasil();
    }

    public boolean tlauncher() {
        return tlauncher;
    }

    public String kind() {
        return microsoft() ? t("Лицензия") : ely() ? "Ely.by" : yggdrasil() ? server : tlauncher ? "TLauncher" : t("Офлайн");
    }

    void refresh(Job job) throws IOException {
        // Ключи заперты на другом компьютере или под другой Java
        if (online() && accessToken == null) throw stale();
        if (microsoft()) Microsoft.refresh(this, job);
        else if (ely()) ElyBy.refresh(this, job);
        else if (yggdrasil()) Yggdrasil.refresh(this, job);
    }

    IOException stale() {
        return new IOException(t("Вход в {0} устарел. Войди в профиль заново.", name));
    }

    /** Ник из TLauncher. Пароль не нужен: в игре эта учётная запись даёт только ник и скин, а он виден всем. */
    public static Account tlauncher(String name) throws IOException {
        Account a = offline(name);
        a.tlauncher = true;
        PlayerSkins.Found f = PlayerSkins.look(PlayerSkins.Source.TLAUNCHER, name);
        a.skinUrl = f == null ? null : f.url();
        return a;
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
        for (Account a : all()) if (!a.online() && a.name.equals(name)) return a;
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
                    boolean open = false;
                    if (read != null) for (Account a : read) if (a != null && a.type != null && a.name != null && a.uuid != null) {
                        open |= a.accessToken != null;
                        a.unlock();
                        list.add(a);
                    }
                    // До 1.11 ключи лежали в файле открытыми
                    if (open && Vault.able()) save();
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
        list.removeIf(x -> x.type.equals(a.type) && x.uuid.equals(a.uuid) && Objects.equals(x.api, a.api));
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

    /** Профиль, каким он ляжет в файл. */
    private Account locked() {
        if (accessToken == null) return this;
        JsonObject o = new JsonObject();
        o.addProperty("access", accessToken);
        o.addProperty("refresh", refreshToken);
        o.addProperty("client", clientToken);
        o.addProperty("expires", expires);
        String sealed = Vault.seal(o.toString());
        Account a = Json.GSON.fromJson(Json.GSON.toJson(this), Account.class);
        a.keys = sealed;
        if (sealed == null) return a;
        a.accessToken = a.refreshToken = a.clientToken = null;
        a.expires = 0;
        return a;
    }

    private void unlock() {
        String text = accessToken != null || keys == null ? null : Vault.open(keys);
        if (text == null) return;
        JsonObject o = JsonParser.parseString(text).getAsJsonObject();
        accessToken = Json.str(o, "access");
        refreshToken = Json.str(o, "refresh");
        clientToken = Json.str(o, "client");
        expires = Json.num(o, "expires", 0);
    }

    static synchronized void save() throws IOException {
        Json.write(FILE, list.stream().map(Account::locked).toList());
        // В файле лежат ключи входа, другим пользователям компьютера их видеть незачем
        if (Os.CURRENT != Os.WINDOWS) Files.setPosixFilePermissions(FILE, PosixFilePermissions.fromString("rw-------"));
    }
}
