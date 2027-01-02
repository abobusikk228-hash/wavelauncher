package wave.core;

import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Готовит файлы игры и собирает команду запуска. */
public final class GameLauncher {
    private static final String CLASSIC_GC = "-XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:G1NewSizePercent=20 "
            + "-XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M";

    /** Что открыть сразу после запуска; оба поля могут быть null. */
    public record Target(String world, String server) {
        public static final Target MENU = new Target(null, null);
        /** Остаться в меню, даже если в настройках сборки записан сервер. */
        public static final Target STAY = new Target(null, "");
    }

    /** Метка в описании версии: этот выпуск Forge падает на свежей Java 8 без заплатки. */
    static final String JAVA_FIX = "wave:java-fix";

    private GameLauncher() {}

    static Path clientJar(JsonObject version, String mc, Job job, boolean deep) throws IOException {
        JsonObject client = Json.obj(Json.obj(version, "downloads"), "client");
        if (client == null) throw new IOException(t("Для версии {0} нет файла игры", mc));
        Net.File f = new Net.File(Json.str(client, "url"), Versions.jar(mc), Json.str(client, "sha1"), Json.num(client, "size", 0));
        if (!Net.ready(f, deep)) {
            job.stage(t("Скачиваю Minecraft {0}", mc));
            job.total.set(f.size());
            Net.download(f, job);
        }
        return f.path();
    }

    /** Скачивает недостающее и запускает игру. deep перепроверяет содержимое всех файлов. */
    public static GameProcess launch(Instance in, Account who, Target target, Job job, boolean deep) throws IOException {
        List<String> cmd = prepare(in, who, target, job, deep);
        Worlds.before(in, target.world, job);
        job.stage(t("Запускаю игру"));
        Cards.prefer(Path.of(cmd.get(0)));
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(in.game().toFile()).redirectErrorStream(true);
        // Настройки Java, под которой работает сам лаунчер, игре не нужны
        pb.environment().remove("_JAVA_OPTIONS");
        in.lastPlayed = System.currentTimeMillis();
        in.save();
        return new GameProcess(in, pb.start(), cmd, who);
    }

    static List<String> prepare(Instance in, Account who, Target target, Job job, boolean deep) throws IOException {
        Files.createDirectories(in.game());
        who.refresh(job);
        job.stage(t("Читаю описание версии"));
        JsonObject base = Versions.describe(in.mc);
        JsonObject version = in.loader() == Loader.VANILLA ? base
                : Versions.merge(base, in.loader().profile(in.mc, in.loaderVersion, job));

        Path java = in.java != null && !in.java.isBlank() ? Path.of(in.java) : JavaRuntimes.forVersion(version, job, deep);
        if (!Files.isRegularFile(java)) throw new IOException(t("Нет файла Java: {0}. Проверь путь в настройках сборки.", java));

        Path jar = clientJar(base, in.mc, job, deep);
        // Заплатку выпустили сами авторы Forge. Папку mods/<версия> он читает наравне с mods
        if (Json.bool(version, JAVA_FIX)) {
            Net.File fix = new Net.File("https://maven.minecraftforge.net/net/minecraftforge/lex/legacyjavafixer/1.0/legacyjavafixer-1.0.jar",
                    in.game().resolve("mods").resolve(in.mc).resolve("legacyjavafixer-1.0.jar"), "a11b502bef19f49bfc199722b94da5f3d7b470a8", 6245);
            if (!Net.ready(fix, deep)) Net.download(fix, job);
        }
        Libraries libs = Libraries.of(Json.arr(version, "libraries"));
        job.stage(t("Скачиваю библиотеки"));
        Net.downloadAll(libs.files, job, deep);
        for (Path p : libs.classpath) if (!Files.isRegularFile(p)) {
            // Файл собирал установщик Forge, но его удалили: сборку загрузчика надо повторить
            if (in.loader() != Loader.VANILLA)
                FileUtil.deleteTree(Dirs.VERSIONS.resolve(in.loader + "-" + in.mc + "-" + in.loaderVersion));
            throw new IOException(t("Не хватает файла {0}. Запусти ещё раз: {1} поставится заново.", p.getFileName(), in.loader().title));
        }

        String logArg = null;
        JsonObject log = Json.obj(Json.obj(version, "logging"), "client");
        if (log != null) {
            JsonObject f = Json.obj(log, "file");
            Net.File file = new Net.File(Json.str(f, "url"), FileUtil.inside(Dirs.ASSETS, "log_configs/" + Json.str(f, "id")), Json.str(f, "sha1"), Json.num(f, "size", 0));
            if (!Net.ready(file, deep)) Net.download(file, job);
            logArg = Json.str(log, "argument").replace("${path}", file.path().toString());
        }

        job.stage(t("Скачиваю звуки и языки"));
        Path gameAssets = Assets.prepare(version, in.game(), job, deep);

        job.stage(t("Готовлю запуск"));
        chooseLanguage(in, Json.str(version, "releaseTime", ""));
        Path natives = in.dir().resolve("natives");
        libs.extractNatives(natives);

        List<Path> cp = new ArrayList<>(libs.classpath);
        cp.add(jar);
        return command(in, who, target, version, java, guarded(agent(who, in.mc, Json.str(version, "releaseTime", "")), libs.classpath, who), cp, natives, gameAssets, logArg);
    }

    /** Закрывает дыру Log4Shell там, где она есть: наше дополнение отключает в журнале игры загрузку программ с чужих серверов. */
    static List<String> guarded(List<String> agent, List<Path> classpath, Account who) throws IOException {
        boolean weak = classpath.stream().map(p -> p.getFileName().toString()).filter(n -> n.startsWith("log4j-core-"))
                .anyMatch(n -> VersionOrder.compare(n.substring(11, n.length() - 4), "2.17") < 0);
        if (!weak) return agent;
        List<String> r = new ArrayList<>(agent);
        r.add("-Dlog4j2.formatMsgNoLookups=true");
        if (r.stream().noneMatch(a -> a.contains("wave-skins.jar="))) r.add(Injector.skins(null, who.uuid, false));
        return r;
    }

    /** Подключает к игре вход через Ely.by и другие серверы, скины, свой из лаунчера и других игроков, и вход в мир друга без лицензии. */
    static List<String> agent(Account who, String mc, String released) throws IOException {
        List<String> r = new ArrayList<>();
        if (who.ely()) r.addAll(ElyBy.agent());
        if (who.yggdrasil()) r.addAll(Yggdrasil.agent(who));
        boolean online = who.online();
        // До 1.7.6 службу можно поменять только целиком, а с ней пропал бы и вход
        if (online && released.compareTo("2014-04-09") < 0) return r;
        Settings s = Settings.get();
        try {
            Costume worn = Costume.worn(who) != null ? Costume.load(who.skin) : null;
            Skin.Picture own = worn != null ? new Skin.Picture(worn.pixels(), worn.slim) : who.yggdrasil() ? Yggdrasil.skin(who) : null;
            if (own != null || s.playerSkins || who.tlauncher()) r.addAll(SkinServer.args(who, own, s.playerSkins ? PlayerSkins.Source.of(s.skinsFirst) : null, mc, released));
            else if (!online && released.compareTo("2014-04-09") >= 0) r.add(Injector.skins(null, who.uuid, true));
        } catch (IOException e) {
            // Играть можно и с обычными скинами
            System.err.println(e);
        }
        return r;
    }

    /** Перед первым запуском ставит язык лаунчера: сама игра всегда начинает с английского. */
    static void chooseLanguage(Instance in, String released) throws IOException {
        String lang = Lang.now().game;
        Path options = in.game().resolve("options.txt");
        if (lang == null || Files.exists(options)) return;
        // До снимка 16w32a (1.11) игра писала код языка с большими буквами
        Files.writeString(options, "lang:" + (released.compareTo("2016-08-10") < 0 ? lang : lang.toLowerCase(Locale.ROOT)) + "\n");
    }

    private static List<String> command(Instance in, Account who, Target target, JsonObject version, Path java, List<String> agent,
                                        List<Path> cp, Path natives, Path gameAssets, String logArg) {
        Settings s = Settings.get();
        String server = target.server != null ? target.server.isEmpty() ? null : target.server : target.world == null && in.server != null && !in.server.isBlank() ? in.server.strip() : null;
        boolean quickServer = server != null && Versions.hasFeature(version, "is_quick_play_multiplayer");
        Map<String, Boolean> features = new HashMap<>();
        features.put("has_custom_resolution", !s.fullscreen);
        features.put("is_quick_play_singleplayer", target.world != null);
        features.put("is_quick_play_multiplayer", quickServer);

        Map<String, String> v = new HashMap<>();
        String token = who.accessToken == null ? "0" : who.accessToken;
        v.put("auth_player_name", who.name);
        v.put("auth_uuid", who.uuid);
        v.put("auth_access_token", token);
        boolean online = who.online();
        v.put("auth_session", online ? "token:" + token + ":" + who.uuid : "-");
        v.put("auth_xuid", who.xuid == null ? "" : who.xuid);
        v.put("clientid", who.clientId == null ? "" : who.clientId);
        // С другим типом игра не просит ключ для подписи сообщений в чате, а Ely.by его выдаёт
        v.put("user_type", online ? "msa" : "legacy");
        v.put("user_properties", "{}");
        v.put("version_name", in.mc);
        v.put("version_type", Json.str(version, "type", "release"));
        v.put("game_directory", in.game().toString());
        v.put("assets_root", Dirs.ASSETS.toString());
        v.put("game_assets", gameAssets.toString());
        v.put("assets_index_name", Json.str(version, "assets", "legacy"));
        v.put("resolution_width", String.valueOf(s.width));
        v.put("resolution_height", String.valueOf(s.height));
        v.put("quickPlaySingleplayer", target.world == null ? "" : target.world);
        v.put("quickPlayMultiplayer", server == null ? "" : server);
        v.put("natives_directory", natives.toString());
        v.put("library_directory", Dirs.LIBRARIES.toString());
        v.put("classpath_separator", File.pathSeparator);
        v.put("launcher_name", "Wavelauncher");
        v.put("launcher_version", App.VERSION);
        v.put("classpath", String.join(File.pathSeparator, cp.stream().map(Path::toString).toList()));

        List<String> cmd = new ArrayList<>();
        cmd.add(java.toString());
        cmd.addAll(agent);
        JsonObject args = Json.obj(version, "arguments");
        if (in.jvmArgs != null && !in.jvmArgs.isBlank()) cmd.addAll(split(in.jvmArgs));
        else if (!Json.arr(args, "default-user-jvm").isEmpty()) expand(Json.arr(args, "default-user-jvm"), features, v, cmd);
        else cmd.addAll(split(CLASSIC_GC));
        cmd.add("-Xms" + Math.min(512, in.memoryMb()) + "M");
        cmd.add("-Xmx" + in.memoryMb() + "M");
        for (String stream : new String[]{"stdout", "stderr"}) {
            cmd.add("-D" + stream + ".encoding=UTF-8");
            cmd.add("-Dsun." + stream + ".encoding=UTF-8");
        }
        if (logArg != null) cmd.add(logArg);

        if (!Json.arr(args, "jvm").isEmpty()) expand(Json.arr(args, "jvm"), features, v, cmd);
        else {
            if (Os.CURRENT == Os.WINDOWS) cmd.add("-XX:HeapDumpPath=MojangTricksIntelDriversForPerformance_javaw.exe_minecraft.exe.heapdump");
            cmd.addAll(List.of("-Djava.library.path=" + natives, "-Dminecraft.launcher.brand=Wavelauncher",
                    "-Dminecraft.launcher.version=" + App.VERSION, "-cp", v.get("classpath")));
        }
        cmd.add(Json.str(version, "mainClass"));

        String old = Json.str(version, "minecraftArguments");
        if (old != null) {
            for (String a : old.split(" ")) if (!a.isEmpty()) cmd.add(fill(a, v));
            if (!s.fullscreen) cmd.addAll(List.of("--width", String.valueOf(s.width), "--height", String.valueOf(s.height)));
        } else expand(Json.arr(args, "game"), features, v, cmd);
        if (s.fullscreen) cmd.add("--fullscreen");
        if (server != null && !quickServer) {
            int colon = server.lastIndexOf(':');
            boolean port = colon > 0 && server.substring(colon + 1).matches("\\d+") && server.indexOf(':') == colon;
            cmd.addAll(List.of("--server", port ? server.substring(0, colon) : server, "--port", port ? server.substring(colon + 1) : "25565"));
        }
        return cmd;
    }

    private static void expand(JsonArray list, Map<String, Boolean> features, Map<String, String> vars, List<String> out) {
        for (JsonElement e : list) {
            if (e.isJsonPrimitive()) {
                out.add(fill(e.getAsString(), vars));
                continue;
            }
            JsonObject o = e.getAsJsonObject();
            if (!Os.allowed(o.getAsJsonArray("rules"), features)) continue;
            JsonElement value = o.get("value");
            if (value.isJsonArray()) value.getAsJsonArray().forEach(x -> out.add(fill(x.getAsString(), vars)));
            else out.add(fill(value.getAsString(), vars));
        }
    }

    private static final Pattern VAR = Pattern.compile("\\$\\{([a-zA-Z_]+)}");

    private static String fill(String arg, Map<String, String> vars) {
        return VAR.matcher(arg).replaceAll(m -> Matcher.quoteReplacement(vars.getOrDefault(m.group(1), m.group())));
    }

    /** Делит строку на аргументы по пробелам, кавычки держат пробелы внутри. */
    static List<String> split(String line) {
        List<String> r = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean quoted = false, any = false;
        for (char c : line.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
                any = true;
            } else if (Character.isWhitespace(c) && !quoted) {
                if (any || b.length() > 0) r.add(b.toString());
                b.setLength(0);
                any = false;
            } else b.append(c);
        }
        if (any || b.length() > 0) r.add(b.toString());
        return r;
    }
}
