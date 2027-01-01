package wave.core;

import static wave.core.Lang.key;
import static wave.core.Lang.t;

import com.google.gson.*;

import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

/** Каталоги готовых скинов: на Ely.by ищут по меткам, на LittleSkin по названиям. Ключ и вход для них не нужны. */
public final class SkinCatalog {
    public enum Site {
        ELY("Ely.by", System.getProperty("wave.ely.site", "https://ely.by")), LITTLE("LittleSkin", System.getProperty("wave.little.site", "https://littleskin.cn"));

        public final String title, url;

        Site(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }

    private static final String API = Site.ELY.url + "/api/legacy/";
    /** Такого в каталоге для Minecraft быть не должно, но метки и названия с этим там встречаются. */
    private static final Pattern BAD = Pattern.compile("(?iu)18\\s?\\+|18禁|(^|[^a-z])r-?18|nsfw|porn|порн|色情|hentai|хентай|nude|naked|(^|\\s)гол(ый|ая|ые)|裸(?!足|脚)|\\bsex|секс|性感|性爱|penis|vagina|boobs|nipple|stripper|стриптиз"
            + "|情趣|内衣|lingerie|underwear|panties|(^|[^a-z])bra([^a-z]|$)|нижнее бель|bikini|比基尼|(^|[^a-z])loli([^a-z]|$)|萝莉|蘿莉|bdsm|hitler|гитлер|希特勒|adolf|адольф|nazi|нацист|纳粹|фашист|swasti|svasti|свасти|reich|рейх|epstein|эпштейн|terrorist|террорист|恐怖分子");

    /** Меньше стольких скинов это мало: стоит подсказать похожие метки. */
    private static final int FEW = 15;

    /** Что предложить, пока человек ничего не искал: метка на Ely.by, слово для китайских названий LittleSkin и подпись. */
    public enum Topic {
        ANIME("Anime", "少女", key("Аниме")), CAT("Cat", "猫", key("Коты")), KNIGHT("Knight", "盔甲", key("Рыцари")), ROBOT("Robot", "机器人", key("Роботы")), FOX("Fox", "狐", key("Лисы")),
        NINJA("Ninja", "忍者", key("Ниндзя")), SPIDER("Spider-Man", "蜘蛛侠", key("Человек-паук")), HOODIE("Hoodie", "卫衣", key("В толстовке")), SUIT("Suit", "西装", key("В костюме")),
        ENDERMAN("Enderman", "末影人", key("Эндермены")), HORROR("Horror", "恐怖", key("Страшные")), PIRATE("Pirate", "海盗", key("Пираты")), DRAGON("Dragon", "龙", key("Драконы")), CHRISTMAS("Christmas", "圣诞", key("Новый год"));

        private final String tag, word;
        public final String title;

        Topic(String tag, String word, String title) {
            this.tag = tag;
            this.word = word;
            this.title = title;
        }

        public String query(Site site) {
            return site == Site.ELY ? tag : word;
        }
    }

    /** slim здесь по словам каталога; как на самом деле, видно по картинке. tags: метки, а на LittleSkin название скина. */
    public record Entry(Site site, long id, String image, boolean slim, List<String> tags) {
        /** Страница скина. На Ely.by его можно там же надеть на учётную запись. */
        public String page() {
            return site.url + (site == Site.ELY ? "/skins/s" : "/skinlib/show/") + id;
        }

        /** По этой пометке лаунчер узнаёт скин, который уже взяли из каталога. */
        public String origin() {
            return (site == Site.ELY ? "ely:" : "little:") + id;
        }
    }

    /** tag: что искали на самом деле; similar: похожие метки, если по точной нашлось мало или ничего. */
    public record Page(List<Entry> items, int number, boolean more, String tag, List<String> similar) {}

    private SkinCatalog() {}

    /** page начинается с 1. fresh: сначала новые, а не лучшие. */
    public static Page find(Site site, String query, boolean fresh, int page) throws IOException {
        String q = query.strip().replaceAll("\\s+", " ");
        if (site == Site.LITTLE) return little(q, fresh, page);
        if (q.isEmpty()) return load(List.of(), fresh, page, null, List.of());
        Page exact = load(List.of(q), fresh, page, q, List.of());
        if (exact.more || exact.items.size() >= FEW || page > 1) return exact;
        // Ищет каталог только по целым меткам, а человек мог написать часть слова или несколько слов сразу
        List<String> similar = similar(q);
        if (!exact.items.isEmpty()) return new Page(exact.items, 1, false, q, similar);
        if (!similar.isEmpty()) return load(List.of(similar.get(0)), fresh, page, similar.get(0), similar);
        String[] words = q.split(" ");
        return words.length == 1 ? exact : load(List.of(words), fresh, page, q, List.of());
    }

    private static Page little(String q, boolean fresh, int page) throws IOException {
        JsonObject r = answer(Site.LITTLE.url + "/skinlib/list?filter=skin&sort=" + (fresh ? "time" : "likes") + "&page=" + page + (q.isEmpty() ? "" : "&keyword=" + Modrinth.enc(q)), false).getAsJsonObject();
        List<Entry> items = new ArrayList<>();
        for (JsonElement e : Json.arr(r, "data")) {
            JsonObject s = e.getAsJsonObject();
            String name = Json.str(s, "name", "").strip();
            long id = Json.num(s, "tid", 0);
            // Скины высокой чёткости сама игра не понимает
            if (id <= 0 || Json.bool(s, "hd") || BAD.matcher(name).find()) continue;
            items.add(new Entry(Site.LITTLE, id, Site.LITTLE.url + "/raw/" + id, "alex".equals(Json.str(s, "type", "")), name.isEmpty() ? List.of() : List.of(name)));
        }
        return new Page(items, page, !Json.str(r, "next_page_url", "").isEmpty(), q.isEmpty() ? null : q, List.of());
    }

    private static Page load(List<String> tags, boolean fresh, int page, String tag, List<String> similar) throws IOException {
        StringBuilder url = new StringBuilder(API + "skins?page=" + page + "&sort=" + (fresh ? "time" : "best"));
        for (String x : tags) url.append("&tags%5B%5D=").append(Modrinth.enc(x));
        JsonObject r = answer(url.toString(), false).getAsJsonObject();
        List<Entry> items = new ArrayList<>();
        for (JsonElement e : Json.arr(r, "items")) {
            JsonObject s = e.getAsJsonObject();
            List<String> own = new ArrayList<>();
            for (JsonElement x : Json.arr(s, "tags")) own.add(x.getAsString());
            String image = Json.str(s, "skin_url", "");
            // Чужим адресам из ответа не верим
            if (!image.startsWith(Site.ELY.url + "/") || own.stream().anyMatch(x -> BAD.matcher(x).find())) continue;
            items.add(new Entry(Site.ELY, Json.num(s, "id", 0), image, Json.bool(s, "is_slim"), List.copyOf(own)));
        }
        return new Page(items, page, page < Json.num(r, "last", 1), tag, similar);
    }

    /** Метки, в которых есть это слово. */
    private static List<String> similar(String q) throws IOException {
        if (q.length() < 3) return List.of();
        List<String> r = new ArrayList<>();
        for (JsonElement e : answer(API + "tags?term=" + Modrinth.enc(q), true).getAsJsonArray()) {
            String s = e.getAsString();
            if (!BAD.matcher(s).find()) r.add(s);
        }
        return r;
    }

    private static JsonElement answer(String url, boolean list) throws IOException {
        JsonElement e = Net.json(url);
        if (list ? !e.isJsonArray() : !e.isJsonObject()) throw new IOException(t("{0} ответил не так, как ожидалось.", Net.host(url)));
        return e;
    }
}
