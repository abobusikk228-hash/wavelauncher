package wave.core;

import org.junit.jupiter.api.*;

import java.io.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static wave.core.SkinCatalog.Site.*;

/** Поиск готовых скинов; каталог заменяет местный сервер. */
class SkinCatalogTest {
    private static final FakeServer SERVER;

    static {
        try {
            SERVER = new FakeServer();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        System.setProperty("wave.ely.site", SERVER.url);
        System.setProperty("wave.little.site", SERVER.url);
    }

    @AfterAll static void stop() {
        SERVER.close();
    }

    private static String skin(long id, String image, String... tags) {
        return "{\"id\":" + id + ",\"skin_url\":\"" + image + "\",\"is_slim\":" + (id % 2 == 0) + ",\"color\":null,\"tags\":[" + String.join(",", Arrays.stream(tags).map(t -> "\"" + t + "\"").toList()) + "]}";
    }

    private static String page(int last, String... items) {
        return "200|{\"items\":[" + String.join(",", items) + "],\"total_items\":" + items.length + ",\"last\":" + last + "}";
    }

    private static String own(long id, String... tags) {
        return skin(id, SERVER.url + "/storage/skins/" + id + ".png", tags);
    }

    @Test void findsByTag() throws IOException {
        SERVER.reply("/api/legacy/skins", page(3, own(1, "Cat"), own(2), own(3, "Cat", "18+"), own(4, "Adolf Hitler"), skin(5, "https://evil.example.com/a.png", "Cat"), own(6, "голый кот"), own(7, "наголовье", "Zebra", "brave"), own(8, "BRA", "Cat")));
        SkinCatalog.Page p = SkinCatalog.find(ELY, "  Cat ", false, 1);
        assertEquals(List.of(1L, 2L, 7L), p.items().stream().map(SkinCatalog.Entry::id).toList());
        assertTrue(p.more());
        assertEquals("Cat", p.tag());
        assertEquals(List.of(), p.similar());
        assertTrue(p.items().get(1).slim());
        assertEquals(SERVER.url + "/skins/s1", p.items().get(0).page());
        assertFalse(SkinCatalog.find(ELY, "Cat", false, 3).more());
        assertNull(SkinCatalog.find(ELY, "", true, 1).tag());
    }

    @Test void guessesTheTag() throws IOException {
        SERVER.reply("/api/legacy/skins", page(1), page(1, own(1, "Naruto")));
        SERVER.reply("/api/legacy/tags", "200|[\"Naruto hentai\",\"Naruto\",\"Naruhina\"]");
        SkinCatalog.Page p = SkinCatalog.find(ELY, "naru", false, 1);
        assertEquals("Naruto", p.tag());
        assertEquals(List.of("Naruto", "Naruhina"), p.similar());
        assertEquals(1, p.items().size());
    }

    @Test void offersMoreWhenFewAreFound() throws IOException {
        SERVER.reply("/api/legacy/skins", page(1, own(1, "naru")));
        SERVER.reply("/api/legacy/tags", "200|[\"naru\",\"Naruto\"]");
        SkinCatalog.Page p = SkinCatalog.find(ELY, "naru", false, 1);
        assertEquals("naru", p.tag());
        assertEquals(1, p.items().size());
        assertEquals(List.of("naru", "Naruto"), p.similar());
    }

    @Test void splitsWords() throws IOException {
        SERVER.reply("/api/legacy/skins", page(1), page(1, own(1, "Cat")));
        SERVER.reply("/api/legacy/tags", "200|[]");
        SkinCatalog.Page p = SkinCatalog.find(ELY, "чёрный кот", false, 1);
        assertEquals("чёрный кот", p.tag());
        assertEquals(1, p.items().size());
        SERVER.reply("/api/legacy/skins", page(1));
        assertEquals(0, SkinCatalog.find(ELY, "абырвалг", false, 1).items().size());
    }

    private static String named(long id, String name, String more) {
        return "{\"tid\":" + id + ",\"name\":\"" + name + "\",\"type\":\"" + (id % 2 == 0 ? "alex" : "steve") + "\",\"public\":true,\"hd\":" + more + ",\"likes\":5}";
    }

    @Test void findsOnLittleSkin() throws IOException {
        SERVER.reply("/skinlib/list", "200|{\"data\":[" + String.join(",", named(2, "猫 cat", "false"), named(3, "big cat", "true"), named(5, "sexy_cat", "false"), named(7, "日本动漫女孩-半裸", "false"), named(9, "圣诞-裸足", "false"), named(11, " ", "false"))
                + "],\"next_page_url\":\"https://x/2\"}", "200|{\"data\":[],\"next_page_url\":null}");
        SkinCatalog.Page p = SkinCatalog.find(LITTLE, "cat", false, 1);
        assertEquals(List.of(2L, 9L, 11L), p.items().stream().map(SkinCatalog.Entry::id).toList());
        assertTrue(p.more());
        SkinCatalog.Entry e = p.items().get(0);
        assertEquals(SERVER.url + "/raw/2", e.image());
        assertEquals(SERVER.url + "/skinlib/show/2", e.page());
        assertEquals("little:2", e.origin());
        assertEquals(List.of("猫 cat"), e.tags());
        assertTrue(e.slim());
        assertEquals(List.of(), p.items().get(2).tags());
        SkinCatalog.Page last = SkinCatalog.find(LITTLE, "cat", true, 2);
        assertFalse(last.more());
        assertEquals(0, last.items().size());
    }

    @Test void strangeAnswerIsAnError() {
        SERVER.reply("/api/legacy/skins", "200|[]");
        assertTrue(assertThrows(IOException.class, () -> SkinCatalog.find(ELY, "", false, 1)).getMessage().contains("не так"));
        SERVER.reply("/api/legacy/skins", "404|{}");
        assertThrows(Net.HttpError.class, () -> SkinCatalog.find(ELY, "", false, 1));
    }

    @Test void sameSkinIsKeptOnce() throws IOException {
        int[] pixels = new Costume("x", Wardrobe.random(new Random(5))).pixels();
        Skin.Picture p = Skin.read(Skin.png(pixels), false);
        Costume a = Costume.keep("ely:1", "Кот", p), b = Costume.keep("ely:1", "Другое имя", p), c = Costume.keep("ely:2", "Пёс", p);
        assertEquals(a.id, b.id);
        assertNotEquals(a.id, c.id);
        assertEquals("ely:1", Costume.load(a.id).origin);
        assertArrayEquals(pixels, Costume.load(a.id).pixels());
        // В каталоге сказано, что руки тонкие, а по картинке этого не видно
        Costume s = Costume.keep("ely:3", "Тонкие руки", Skin.read(Skin.png(pixels), true));
        assertTrue(s.slim && Costume.load(s.id).slim);
        assertArrayEquals(s.pixels(), Costume.load(s.id).pixels());
    }
}
