package wave.core;

import static wave.core.Lang.key;
import static wave.core.Skin.Part.*;
import static wave.core.Skin.Side.*;

import wave.core.Skin.*;

import java.util.*;

/** Гардероб: причёски, лица и одежда, из которых собирается скин. Всё рисуется кодом, картинок внутри нет. */
public final class Wardrobe {
    private static final int[] TONES = {0xF9DCC4, 0xF2C9A1, 0xE0AC7E, 0xC98E5E, 0xA66E42, 0x7F4F2E, 0x5A3722, 0x8FB573, 0x7FA9D6, 0xB9A3DB, 0xC4CCD1, 0xE58A7A},
            HAIRS = {0x1E1A1D, 0x3B2419, 0x6A4023, 0x9A6233, 0xC98F45, 0xE9CB7F, 0xEFE9DC, 0x9AA0A6, 0xA23B22, 0xD9622B, 0xE58FB5, 0x8A5CC2, 0x3F7FC9, 0x3FA79A, 0x5E9E4A, 0xC23A4B},
            EYES = {0x4A2F1C, 0x7A5230, 0x3F7A45, 0x6FA05A, 0x2F62B0, 0x5FA9DC, 0x7E8A93, 0x7A4FB0, 0xC4392F, 0xE0A92E, 0x35B7A6, 0xD868A6},
            LIPS = {0x9C5B4B, 0xB9685A, 0xC94F5E, 0xA8324A, 0x7A2E3A, 0xD98A94, 0x5B3A6E, 0x2B2629},
            CLOTH = {0xF1EFE8, 0xB8BEC4, 0x6C747C, 0x2A2D33, 0x8A5A38, 0xC9A26B, 0xC23B3B, 0xE5793A, 0xEBC04A, 0x7DB04B, 0x2F7D57, 0x3FB0B5, 0x3B7BC4, 0x2B3F73, 0x7C52A8, 0xDE7FA8},
            METAL = {0xC8D0D6, 0x8E989F, 0x4A5157, 0xE2B840, 0xB87B3E, 0x6FC7CF, 0xB45C5C, 0x7C6BB0, 0xF1EFE8, 0x2A2D33, 0xC23B3B, 0x3B7BC4};

    private Wardrobe() {}

    public enum Slot {
        SKIN(key("Кожа"), TONES), EYES(key("Глаза"), Wardrobe.EYES), BROWS(key("Брови"), HAIRS), MOUTH(key("Рот"), LIPS), BEARD(key("Борода"), HAIRS), HAIR(key("Волосы"), HAIRS),
        TOP(key("Верх"), CLOTH), BOTTOM(key("Низ"), CLOTH), SHOES(key("Обувь"), CLOTH), HAT(key("Голова"), CLOTH), GLASSES(key("Очки и маски"), CLOTH),
        NECK(key("Шея"), CLOTH), HANDS(key("Руки"), CLOTH), BACK(key("Спина"), CLOTH);

        public final String title;
        public final int[] palette;

        Slot(String title, int[] palette) {
            this.title = title;
            this.palette = palette;
        }

        /** Без этого собранный человечек не бывает: пустой вариант не предлагаем. */
        public boolean needed() {
            return this == SKIN || this == EYES || this == TOP || this == BOTTOM;
        }

        public List<Style> styles() {
            return Arrays.stream(Style.values()).filter(s -> s.slot == this).toList();
        }
    }

    public enum Style {
        PLAIN(Slot.SKIN, key("Обычная"), 1, 0xF2C9A1, 0), BLUSH(Slot.SKIN, key("Румянец"), 1, 0xF2C9A1, 0), FRECKLES(Slot.SKIN, key("Веснушки"), 1, 0xF2C9A1, 0),
        SCAR(Slot.SKIN, key("Шрам"), 1, 0xF2C9A1, 0), CYBORG(Slot.SKIN, key("Киборг"), 1, 0xF2C9A1, 0),

        CLASSIC(Slot.EYES, key("Обычные"), 1, 0x2F62B0, 0), TALL(Slot.EYES, key("Большие"), 1, 0x2F62B0, 0), ANIME(Slot.EYES, key("Аниме"), 1, 0x2F62B0, 0), NARROW(Slot.EYES, key("Прищур"), 1, 0x2F62B0, 0),
        SLEEPY(Slot.EYES, key("Сонные"), 1, 0x2F62B0, 0), CLOSED(Slot.EYES, key("Закрытые"), 0, 0, 0), DOTS(Slot.EYES, key("Точки"), 1, 0x2A2320, 0), GLOW(Slot.EYES, key("Светятся"), 1, 0x5FE0E6, 0),

        THIN(Slot.BROWS, key("Тонкие"), 1, 0x3B2419, 0), THICK(Slot.BROWS, key("Густые"), 1, 0x3B2419, 0), ANGRY(Slot.BROWS, key("Сердитые"), 1, 0x3B2419, 0), RAISED(Slot.BROWS, key("Удивлённые"), 1, 0x3B2419, 0), JOINED(Slot.BROWS, key("Сросшиеся"), 1, 0x3B2419, 0),

        NEUTRAL(Slot.MOUTH, key("Спокойный"), 1, 0x9C5B4B, 0), SMILE(Slot.MOUTH, key("Улыбка"), 1, 0x9C5B4B, 0), GRIN(Slot.MOUTH, key("Широкая улыбка"), 1, 0x9C5B4B, 0), SAD(Slot.MOUTH, key("Грустный"), 1, 0x9C5B4B, 0),
        OPEN(Slot.MOUTH, key("Открытый"), 1, 0x7A2E3A, 0), TONGUE(Slot.MOUTH, key("Язык"), 1, 0x9C5B4B, 0), LIPS_(Slot.MOUTH, key("Помада"), 1, 0xC94F5E, 0), FANGS(Slot.MOUTH, key("Клыки"), 1, 0x7A2E3A, 0),

        STUBBLE(Slot.BEARD, key("Щетина"), 1, 0x3B2419, 0), MOUSTACHE(Slot.BEARD, key("Усы"), 1, 0x3B2419, 0), GOATEE(Slot.BEARD, key("Бородка"), 1, 0x3B2419, 0), FULL(Slot.BEARD, key("Борода"), 1, 0x3B2419, 0), LONG_BEARD(Slot.BEARD, key("Длинная борода"), 1, 0x3B2419, 0),

        BUZZ(Slot.HAIR, key("Ёжик"), 1, 0x3B2419, 0), SHORT(Slot.HAIR, key("Короткие"), 2, 0x3B2419, 0x3B2419), SIDE(Slot.HAIR, key("На пробор"), 2, 0x3B2419, 0x3B2419), CURTAINS(Slot.HAIR, key("Шторки"), 2, 0x3B2419, 0x3B2419),
        SPIKY(Slot.HAIR, key("Торчком"), 2, 0x3B2419, 0x3B2419), UNDERCUT(Slot.HAIR, key("Выбритые виски"), 2, 0x3B2419, 0x3B2419), MOHAWK(Slot.HAIR, key("Ирокез"), 2, 0x3B2419, 0x3B2419), CURLY(Slot.HAIR, key("Кудри"), 2, 0x3B2419, 0x3B2419),
        BOB(Slot.HAIR, key("Каре"), 2, 0x3B2419, 0x3B2419), LONG(Slot.HAIR, key("Длинные"), 2, 0x3B2419, 0x3B2419), PONYTAIL(Slot.HAIR, key("Хвост"), 2, 0x3B2419, 0x3B2419), BUNS(Slot.HAIR, key("Пучки"), 2, 0x3B2419, 0x3B2419), BRAIDS(Slot.HAIR, key("Косички"), 2, 0x3B2419, 0x3B2419),

        TSHIRT(Slot.TOP, key("Футболка"), 2, 0x3FB0B5, 0xF1EFE8), RAGLAN(Slot.TOP, key("Реглан"), 2, 0xF1EFE8, 0x2B3F73), STRIPES(Slot.TOP, key("В полоску"), 2, 0xF1EFE8, 0x2B3F73), TANK(Slot.TOP, key("Майка"), 2, 0xF1EFE8, 0xB8BEC4),
        HOODIE(Slot.TOP, key("Худи"), 2, 0x6C747C, 0xF1EFE8), SWEATER(Slot.TOP, key("Свитер"), 2, 0xC23B3B, 0xF1EFE8), SHIRT(Slot.TOP, key("Рубашка с галстуком"), 2, 0xF1EFE8, 0xC23B3B), SUIT(Slot.TOP, key("Пиджак"), 2, 0x2A2D33, 0xC23B3B),
        JACKET(Slot.TOP, key("Куртка"), 2, 0x8A5A38, 0xF1EFE8), OVERALLS(Slot.TOP, key("Комбинезон"), 2, 0x3B7BC4, 0xEBC04A), DRESS(Slot.TOP, key("Платье"), 2, 0xDE7FA8, 0xF1EFE8), ARMOR(Slot.TOP, key("Доспех"), 2, 0xC8D0D6, 0xE2B840),

        JEANS(Slot.BOTTOM, key("Джинсы"), 1, 0x3E5F94, 0), RIPPED(Slot.BOTTOM, key("Рваные джинсы"), 1, 0x3E5F94, 0), TROUSERS(Slot.BOTTOM, key("Брюки"), 2, 0x2A2D33, 0x8A5A38), JOGGERS(Slot.BOTTOM, key("Спортивные"), 2, 0x2A2D33, 0xF1EFE8),
        CARGO(Slot.BOTTOM, key("С карманами"), 2, 0x6B6B47, 0x8A5A38), SHORTS(Slot.BOTTOM, key("Шорты"), 2, 0xC9A26B, 0xF1EFE8), SKIRT(Slot.BOTTOM, key("Юбка"), 2, 0x2B3F73, 0xF1EFE8),

        SNEAKERS(Slot.SHOES, key("Кроссовки"), 2, 0xC23B3B, 0xF1EFE8), SOCKS(Slot.SHOES, key("Кеды и носки"), 2, 0x2A2D33, 0xF1EFE8), BOOTS(Slot.SHOES, key("Ботинки"), 2, 0x8A5A38, 0x2A2D33), HIGH_BOOTS(Slot.SHOES, key("Высокие сапоги"), 2, 0x2A2D33, 0x6C747C), SLIPPERS(Slot.SHOES, key("Шлёпанцы"), 2, 0x3B7BC4, 0xF1EFE8),

        CAP(Slot.HAT, key("Кепка"), 2, 0xC23B3B, 0xF1EFE8), BEANIE(Slot.HAT, key("Шапка"), 2, 0x3B7BC4, 0xF1EFE8), HEADPHONES(Slot.HAT, key("Наушники"), 2, 0x2A2D33, 0x3FB0B5), CROWN(Slot.HAT, key("Корона"), 2, 0xE2B840, 0xC23B3B),
        EARS(Slot.HAT, key("Ушки"), 2, 0x2A2D33, 0xDE7FA8), WREATH(Slot.HAT, key("Венок"), 2, 0xDE7FA8, 0xEBC04A), BANDANA(Slot.HAT, key("Повязка"), 2, 0xC23B3B, 0xF1EFE8), BOW(Slot.HAT, key("Бант"), 1, 0xC23B3B, 0), HORNS(Slot.HAT, key("Рожки"), 1, 0xC23B3B, 0), HELMET(Slot.HAT, key("Шлем"), 2, 0xC8D0D6, 0xC23B3B),

        SPECS(Slot.GLASSES, key("Очки"), 1, 0x2A2D33, 0), SUNGLASSES(Slot.GLASSES, key("Тёмные очки"), 2, 0x2A2D33, 0x2B3F73), GOGGLES(Slot.GLASSES, key("Очки на лбу"), 2, 0x8A5A38, 0x3FB0B5), VISOR(Slot.GLASSES, key("Визор"), 2, 0x2A2D33, 0x3FB0B5),
        PATCH(Slot.GLASSES, key("Повязка на глаз"), 1, 0x2A2D33, 0), MASK(Slot.GLASSES, key("Маска"), 1, 0xF1EFE8, 0), BANDIT(Slot.GLASSES, key("Маска героя"), 1, 0x2A2D33, 0),

        SCARF(Slot.NECK, key("Шарф"), 2, 0xC23B3B, 0xF1EFE8), KERCHIEF(Slot.NECK, key("Платок"), 2, 0xC23B3B, 0xF1EFE8), CHAIN(Slot.NECK, key("Цепочка"), 2, 0xE2B840, 0xC23B3B), BOWTIE(Slot.NECK, key("Бабочка"), 1, 0x2A2D33, 0), MEDAL(Slot.NECK, key("Медаль"), 2, 0x3B7BC4, 0xEBC04A),

        GLOVES(Slot.HANDS, key("Перчатки"), 2, 0x2A2D33, 0x6C747C), FINGERLESS(Slot.HANDS, key("Без пальцев"), 1, 0x2A2D33, 0), WRAPS(Slot.HANDS, key("Бинты"), 1, 0xF1EFE8, 0), WATCH(Slot.HANDS, key("Часы"), 2, 0x2A2D33, 0x3FB0B5), BRACELETS(Slot.HANDS, key("Браслеты"), 2, 0xEBC04A, 0xC23B3B),

        BACKPACK(Slot.BACK, key("Рюкзак"), 2, 0x2F7D57, 0x8A5A38), CAPE(Slot.BACK, key("Плащ"), 2, 0xC23B3B, 0xEBC04A), WINGS(Slot.BACK, key("Крылья"), 2, 0xF1EFE8, 0xB8BEC4), SWORD(Slot.BACK, key("Меч"), 2, 0xC8D0D6, 0x8A5A38), TAIL(Slot.BACK, key("Хвостик"), 2, 0x2A2D33, 0xF1EFE8);

        public final Slot slot;
        public final String title;
        /** Сколько цветов у вещи: 0, 1 или 2. */
        public final int colors;
        public final int first, second;

        Style(Slot slot, String title, int colors, int first, int second) {
            this.slot = slot;
            this.title = title;
            this.colors = colors;
            this.first = first;
            this.second = second;
        }

        public int[] palette() {
            return this == ARMOR || this == HELMET || this == CROWN || this == CHAIN || this == SWORD ? METAL : slot.palette;
        }
    }

    /** Выбранная вещь и её цвета. */
    public static final class Pick {
        public Style style;
        public int first, second;

        Pick() {}

        public Pick(Style style, int first, int second) {
            this.style = style;
            this.first = first;
            this.second = second;
        }

        public Pick(Style style) {
            this(style, style.first, style.second);
        }

        /** Другая вещь на то же место. Цвета, которые человек выбрал сам, остаются. */
        public Pick with(Style s) {
            boolean own = first != style.first || second != style.second;
            if (!own || style.colors == 0 || s.palette() != style.palette()) return new Pick(s);
            return new Pick(s, first, style.colors > 1 ? second : s.slot == Slot.HAIR ? first : s.second);
        }

        @Override public boolean equals(Object o) {
            return o instanceof Pick p && p.style == style && p.first == first && p.second == second;
        }

        @Override public int hashCode() {
            return Objects.hash(style, first, second);
        }
    }

    // ---------- Случайный наряд ----------

    public static Map<Slot, Pick> basic() {
        Map<Slot, Pick> m = new EnumMap<>(Slot.class);
        for (Style s : new Style[]{Style.PLAIN, Style.CLASSIC, Style.THIN, Style.NEUTRAL, Style.SHORT, Style.TSHIRT, Style.JEANS, Style.SNEAKERS}) m.put(s.slot, new Pick(s));
        return m;
    }

    public static Map<Slot, Pick> random(Random r) {
        Map<Slot, Pick> m = new EnumMap<>(Slot.class);
        int tone = TONES[r.nextInt(12) == 0 ? 7 + r.nextInt(5) : r.nextInt(7)], hair;
        do hair = HAIRS[r.nextInt(6) == 0 ? 8 + r.nextInt(8) : r.nextInt(7)];
        while (near(hair, tone));
        // Два цвета на весь наряд и спокойный третий: так вещи подходят друг к другу
        int[] calm = {0xF1EFE8, 0xB8BEC4, 0x6C747C, 0x2A2D33, 0x8A5A38, 0xC9A26B, 0x2B3F73};
        int main;
        do main = CLOTH[r.nextInt(CLOTH.length)];
        while (near(main, tone)); // иначе одежда сольётся с кожей
        int quiet = calm[r.nextInt(calm.length)], accent = CLOTH[6 + r.nextInt(CLOTH.length - 6)];
        if (quiet == main || near(quiet, tone)) quiet = main == 0xF1EFE8 ? 0x2A2D33 : 0xF1EFE8;
        List<Style> cuts = Slot.HAIR.styles();
        Style hairstyle = cuts.get(r.nextInt(cuts.size()));
        for (Slot s : Slot.values()) {
            int chance = switch (s) {
                case SKIN, EYES, TOP, BOTTOM -> 100;
                case HAIR, SHOES -> 97;
                case BROWS -> 80;
                case MOUTH -> 90;
                case BEARD -> 18;
                case HAT -> 32;
                case GLASSES -> 22;
                case NECK -> 18;
                case HANDS -> 24;
                case BACK -> 20;
            };
            if (r.nextInt(100) >= chance) continue;
            List<Style> all = s.styles();
            Style style = all.get(r.nextInt(all.size()));
            // Необычное попадается, но изредка: иначе каждый второй выходит чудищем
            boolean usual = r.nextInt(6) > 0;
            if (s == Slot.SKIN && usual) style = Style.PLAIN;
            if (s == Slot.EYES && usual) style = r.nextBoolean() ? Style.CLASSIC : Style.TALL;
            if (s == Slot.MOUTH && usual) style = r.nextBoolean() ? Style.NEUTRAL : Style.SMILE;
            if (s == Slot.BEARD && EnumSet.of(Style.BOB, Style.LONG, Style.PONYTAIL, Style.BRAIDS, Style.BUNS).contains(hairstyle)) continue;
            if (s == Slot.HAIR) style = hairstyle;
            Pick p = new Pick(style);
            switch (s) {
                case SKIN -> p.first = tone;
                case EYES -> p.first = style == Style.DOTS || style == Style.GLOW ? style.first : EYES[r.nextInt(EYES.length)];
                case BROWS, BEARD -> p.first = tone(hair, -.1);
                case HAIR -> {
                    p.first = hair;
                    p.second = r.nextInt(6) == 0 ? HAIRS[r.nextInt(HAIRS.length)] : hair;
                }
                case TOP -> {
                    if (style.palette() != METAL) {
                        p.first = main;
                        p.second = style == Style.SUIT || style == Style.SHIRT ? accent : quiet;
                    }
                }
                case BOTTOM -> {
                    if (style != Style.JEANS && style != Style.RIPPED) p.first = quiet;
                    p.second = r.nextBoolean() ? main : 0x8A5A38;
                }
                case MOUTH -> { }
                default -> {
                    if (style.palette() != METAL && r.nextInt(3) > 0) {
                        p.first = r.nextBoolean() ? main : accent;
                        p.second = quiet;
                    }
                }
            }
            m.put(s, p);
        }
        return m;
    }

    private static boolean near(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)) < 90;
    }

    // ---------- Рисование ----------

    /** Рисует вещи поверх base. Без base человечек начинается с кожи. */
    public static int[] draw(int[] base, Map<Slot, Pick> picks, boolean slim) {
        Brush b = new Brush(base == null ? new int[Skin.SIZE * Skin.SIZE] : base.clone(), slim, picks);
        // Порядок, в котором вещи ложатся друг на друга
        for (Slot s : new Slot[]{Slot.SKIN, Slot.EYES, Slot.BROWS, Slot.BEARD, Slot.MOUTH, Slot.BOTTOM, Slot.SHOES, Slot.TOP, Slot.HANDS, Slot.NECK, Slot.BACK, Slot.HAIR, Slot.GLASSES, Slot.HAT}) {
            Pick p = picks.get(s);
            if (p != null && p.style != null && p.style.slot == s) b.draw(p);
        }
        return b.p;
    }

    /** Темнее при k меньше нуля, светлее при k больше. Тени уходят в синеву, свет в тепло: так цвет не становится грязным. */
    public static int tone(int c, double k) {
        double r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        if (k < 0) {
            r *= 1 + 1.4 * k;
            g *= 1 + 1.35 * k;
            b *= 1 + 1.1 * k;
        } else {
            r += (255 - r) * k;
            g += (250 - g) * k * .95;
            b += (235 - b) * k * .8;
        }
        return clamp(r) << 16 | clamp(g) << 8 | clamp(b);
    }

    private static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    /** Лёгкая неровность цвета: в одной и той же точке всегда одинаковая. */
    public static int rough(int c, int index) {
        return tone(c, .055 * Brush.noise(index, c));
    }

    static int mix(int a, int b, double t) {
        int r = 0;
        for (int s = 16; s >= 0; s -= 8) r |= clamp((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * t) << s;
        return r;
    }

    private static final int WHITE = 0xF4F4EF, BLACK = 0x1B1A1E, GOLD = 0xE2B840, STEEL = 0xB4BDC4;

    private static final class Brush {
        final int[] p;
        final boolean slim;
        final Map<Slot, Pick> picks;
        int a, b;

        Brush(int[] p, boolean slim, Map<Slot, Pick> picks) {
            this.p = p;
            this.slim = slim;
            this.picks = picks;
        }

        // Точки

        void dot(Part part, boolean over, Side s, int x, int y, int c) {
            Box box = Skin.box(part, over, slim);
            if (x >= 0 && y >= 0 && x < box.width(s) && y < box.height(s)) p[box.at(s, x, y)] = 0xFF000000 | c;
        }

        /** То же и на второй руке или ноге. */
        void both(Part part, boolean over, Side s, int x, int y, int c) {
            Box box = Skin.box(part, over, slim);
            if (x < 0 || y < 0 || x >= box.width(s) || y >= box.height(s)) return;
            int i = box.at(s, x, y);
            p[i] = p[Skin.mirror(i, slim)] = 0xFF000000 | c;
        }

        int get(Part part, boolean over, Side s, int x, int y) {
            return p[Skin.box(part, over, slim).at(s, x, y)];
        }

        /** Цвет с объёмом: сверху светлее, снизу и по краям темнее, плюс лёгкая неровность. */
        int lit(int c, Box box, Side s, int x, int y, double rough) {
            double k = switch (s) {
                case FRONT -> 0;
                case RIGHT, LEFT -> -.045;
                case BACK -> -.035;
                case TOP -> .1;
                case BOTTOM -> -.2;
            };
            if (s != TOP && s != BOTTOM) {
                k += .055 - .13 * y / (box.h() - 1);
                if (x == 0 || x == box.width(s) - 1) k -= .03;
            }
            return tone(c, k + rough * noise(box.at(s, x, y), c));
        }

        static double noise(int i, int salt) {
            int h = i * 0x9E3779B1 ^ salt * 0x85EBCA6B;
            h = (h ^ h >>> 15) * 0xC2B2AE35;
            return ((h >>> 13 & 1023) / 511.5) - 1;
        }

        /** Красит строки from..to включительно по кругу, вместе с крышкой и дном, если их просили. */
        void wrap(Part part, boolean over, int from, int to, int c, boolean top, boolean bottom) {
            Box box = Skin.box(part, over, slim);
            boolean pair = part.mirror() != part;
            for (Side s : Side.values()) {
                if (s == TOP && !top || s == BOTTOM && !bottom) continue;
                boolean flat = s == TOP || s == BOTTOM;
                for (int y = flat ? 0 : from; y <= (flat ? box.height(s) - 1 : to); y++) for (int x = 0; x < box.width(s); x++) {
                    int v = lit(c, box, s, x, y, .03);
                    if (pair) both(part, over, s, x, y, v);
                    else dot(part, over, s, x, y, v);
                }
            }
        }

        /** Картинка из знаков: 1 и 2 цвета вещи, d и l темнее и светлее первого, D и L второго, w белый, k чёрный, g золото, m сталь, точка пропуск. */
        void art(Part part, boolean over, Side s, int x0, int y0, String... rows) {
            Box box = Skin.box(part, over, slim);
            for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
                char ch = rows[y].charAt(x);
                if (ch == '.') continue;
                int c = switch (ch) {
                    case '1' -> a;
                    case '2' -> b;
                    case 'd' -> tone(a, -.16);
                    case 'l' -> tone(a, .16);
                    case 'D' -> tone(b, -.16);
                    case 'L' -> tone(b, .16);
                    case 'w' -> WHITE;
                    case 'k' -> BLACK;
                    case 'g' -> GOLD;
                    case 'm' -> STEEL;
                    default -> throw new IllegalArgumentException(rows[y]);
                };
                if (x0 + x < box.width(s) && y0 + y < box.height(s)) dot(part, over, s, x0 + x, y0 + y, lit(c, box, s, x0 + x, y0 + y, .015));
            }
        }

        /** Кольцо вокруг части тела: c считается от задней кромки правой стороны. */
        void ring(Part part, boolean over, int c, int y, int color) {
            Box box = Skin.box(part, over, slim);
            int d = box.d(), w = box.w();
            Side s = c < d ? RIGHT : c < d + w ? FRONT : c < 2 * d + w ? LEFT : BACK;
            int x = c - (s == RIGHT ? 0 : s == FRONT ? d : s == LEFT ? d + w : 2 * d + w);
            dot(part, over, s, x, y, lit(color, box, s, x, y, .03));
        }

        /** Гасит точку верхнего слоя. */
        void clear(Part part, Side s, int x, int y) {
            p[Skin.box(part, true, slim).at(s, x, y)] = 0;
        }

        int skin() {
            Pick s = picks.get(Slot.SKIN);
            // На чужой картинке цвет кожи берём со лба
            return s != null ? s.first : get(HEAD, false, FRONT, 3, 5) & 0xFFFFFF;
        }

        /** Верхняя строка глаз: у больших она выше. */
        int eyes() {
            Pick e = picks.get(Slot.EYES);
            return e != null && (e.style == Style.TALL || e.style == Style.ANIME) ? 3 : 4;
        }

        void draw(Pick k) {
            a = k.first;
            b = k.second;
            switch (k.style.slot) {
                case SKIN -> skin(k.style);
                case EYES -> eyes(k.style);
                case BROWS -> brows(k.style);
                case MOUTH -> mouth(k.style);
                case BEARD -> beard(k.style);
                case HAIR -> hair(k.style);
                case TOP -> top(k.style);
                case BOTTOM -> bottom(k.style);
                case SHOES -> shoes(k.style);
                case HAT -> hat(k.style);
                case GLASSES -> glasses(k.style);
                case NECK -> neck(k.style);
                case HANDS -> hands(k.style);
                case BACK -> back(k.style);
            }
        }

        // Тело и лицо

        void skin(Style s) {
            for (Part part : new Part[]{HEAD, BODY, ARM_R, LEG_R}) wrap(part, false, 0, part == HEAD ? 7 : 11, a, true, true);
            // Нос, уши, пальцы и тень под подбородком
            for (int x = 3; x < 5; x++) dot(HEAD, false, FRONT, x, 5, tone(a, -.07));
            for (Side e : new Side[]{RIGHT, LEFT}) for (int y = 4; y < 6; y++) dot(HEAD, false, e, e == RIGHT ? 4 : 3, y, tone(a, -.1));
            for (int x = 2; x < 6; x++) dot(BODY, false, FRONT, x, 0, tone(a, -.08));
            for (int x = 0; x < 4; x += 2) for (Side e : new Side[]{RIGHT, LEFT}) both(ARM_R, false, e, x, 11, tone(a, -.14));
            switch (s) {
                case BLUSH -> {
                    for (int x : new int[]{1, 6}) dot(HEAD, false, FRONT, x, 5, mix(a, 0xE8606A, .38));
                    for (int x : new int[]{0, 7}) dot(HEAD, false, FRONT, x, 5, mix(a, 0xE8606A, .2));
                }
                case FRECKLES -> {
                    for (int x : new int[]{1, 6}) dot(HEAD, false, FRONT, x, 5, tone(mix(a, 0xB05A2A, .4), -.04));
                    for (int x : new int[]{0, 2, 5, 7}) dot(HEAD, false, FRONT, x, x == 0 || x == 7 ? 6 : 5, mix(a, 0xB05A2A, .16));
                }
                case SCAR -> {
                    for (int y = 1; y < 7; y++) if (y != 4) dot(HEAD, false, FRONT, y < 4 ? 6 : 5, y, mix(a, 0xB8465A, y == 1 || y == 6 ? .3 : .5));
                }
                case CYBORG -> {
                    int wasA = a, wasB = b;
                    a = 0x8E989F;
                    b = 0x35D0DA;
                    art(HEAD, false, FRONT, 5, 0, "111", "1l1", "d11", "d1l", "...", "d1d", "11d", "ddd");
                    art(HEAD, false, LEFT, 0, 0, "11111", "1ddd1", "1d2d1", "1d2d1", "1ddd1", "11111", "1d1d.", "ddd..");
                    for (int y = 0; y < 12; y++) for (Side e : new Side[]{RIGHT, FRONT, LEFT, BACK}) for (int x = 0; x < Skin.box(ARM_L, false, slim).width(e); x++) {
                        Box box = Skin.box(ARM_L, false, slim);
                        boolean joint = y == 5 || y == 9;
                        dot(ARM_L, false, e, x, y, lit(joint ? 0x4A5157 : e == LEFT && x == 1 && y > 0 && y < 5 ? b : a, box, e, x, y, .02));
                    }
                    for (int y = 0; y < 4; y++) for (int x = 0; x < Skin.box(ARM_L, false, slim).w(); x++) dot(ARM_L, false, BOTTOM, x, y, 0x4A5157);
                    a = wasA;
                    b = wasB;
                }
                default -> { }
            }
        }

        /** Точка на лице и её отражение. */
        void face(int x, int y, int c) {
            dot(HEAD, false, FRONT, x, y, c);
            dot(HEAD, false, FRONT, 7 - x, y, c);
        }

        void eyes(Style s) {
            int skin = skin(), dark = tone(mix(skin, 0x3A2420, .75), 0);
            switch (s) {
                case CLASSIC -> {
                    face(1, 4, WHITE);
                    face(2, 4, a);
                }
                case TALL -> {
                    face(1, 3, tone(WHITE, -.08));
                    face(2, 3, tone(a, -.18));
                    face(1, 4, WHITE);
                    face(2, 4, tone(a, .1));
                }
                case ANIME -> {
                    face(0, 3, dark);
                    face(1, 3, dark);
                    face(2, 3, dark);
                    face(1, 4, tone(a, -.2));
                    face(2, 4, a);
                    face(1, 5, tone(a, .3));
                    face(2, 5, tone(a, .12));
                    dot(HEAD, false, FRONT, 1, 4, WHITE);
                    dot(HEAD, false, FRONT, 6, 4, WHITE);
                }
                case NARROW -> {
                    face(1, 4, tone(WHITE, -.12));
                    face(2, 4, a);
                    face(1, 3, tone(skin, -.14));
                    face(2, 3, tone(skin, -.2));
                    face(1, 5, tone(skin, -.07));
                }
                case SLEEPY -> {
                    face(1, 4, tone(WHITE, -.14));
                    face(2, 4, tone(a, -.12));
                    face(1, 3, tone(skin, -.1));
                    face(2, 3, tone(skin, -.1));
                    face(1, 5, mix(skin, 0x6A4A7A, .3));
                    face(2, 5, mix(skin, 0x6A4A7A, .22));
                }
                case CLOSED -> {
                    face(1, 4, dark);
                    face(2, 4, dark);
                }
                case DOTS -> face(2, 4, a);
                case GLOW -> {
                    face(1, 4, tone(a, .55));
                    face(2, 4, tone(a, .3));
                    face(1, 3, mix(skin, a, .3));
                    face(2, 3, mix(skin, a, .3));
                    face(1, 5, mix(skin, a, .22));
                    face(2, 5, mix(skin, a, .22));
                }
                default -> { }
            }
        }

        void brows(Style s) {
            int y = eyes() - 1, thin = mix(skin(), a, .6);
            switch (s) {
                case THIN -> {
                    face(1, y, thin);
                    face(2, y, thin);
                }
                case THICK -> {
                    face(0, y, thin);
                    face(1, y, a);
                    face(2, y, a);
                }
                case ANGRY -> {
                    face(1, y - 1, a);
                    face(2, y, a);
                }
                case RAISED -> {
                    face(1, y - 1, a);
                    face(2, y - 1, thin);
                }
                case JOINED -> {
                    face(1, y, a);
                    face(2, y, a);
                    face(3, y, thin);
                }
                default -> { }
            }
        }

        void mouth(Style s) {
            int skin = skin(), line = mix(skin, a, .75);
            switch (s) {
                case NEUTRAL -> face(3, 6, line);
                case SMILE -> {
                    face(3, 6, line);
                    face(2, 5, mix(skin, a, .5));
                }
                case GRIN -> {
                    face(3, 6, WHITE);
                    face(2, 6, line);
                    face(3, 7, mix(skin, a, .45));
                    face(2, 5, mix(skin, a, .3));
                }
                case SAD -> {
                    face(3, 6, line);
                    face(2, 7, mix(skin, a, .6));
                }
                case OPEN -> {
                    face(3, 6, tone(a, -.25));
                    face(3, 7, mix(a, 0xE07A84, .6));
                }
                case TONGUE -> {
                    face(3, 6, line);
                    face(2, 6, mix(skin, a, .5));
                    dot(HEAD, false, FRONT, 4, 7, 0xE07A84);
                }
                case LIPS_ -> {
                    face(3, 6, a);
                    face(3, 7, mix(skin, tone(a, .1), .35));
                }
                case FANGS -> {
                    face(3, 6, tone(a, -.2));
                    face(2, 6, tone(a, -.2));
                    face(2, 7, WHITE);
                }
                default -> { }
            }
        }

        void beard(Style s) {
            int skin = skin();
            switch (s) {
                case STUBBLE -> {
                    int c = mix(skin, a, .32);
                    for (int x = 0; x < 8; x++) for (int y = 6; y < 8; y++) dot(HEAD, false, FRONT, x, y, tone(c, .04 * noise(x + y * 8, 7)));
                    for (int x = 4; x < 8; x++) for (int y = 6; y < 8; y++) side(false, x, y, c);
                }
                case MOUSTACHE -> {
                    face(3, 5, tone(a, .05));
                    face(2, 5, a);
                    face(1, 6, tone(a, -.05));
                    for (int x = 2; x < 6; x++) dot(HEAD, true, FRONT, x, 5, tone(a, .06 * noise(x, 3)));
                }
                case GOATEE -> {
                    face(2, 6, a);
                    face(2, 7, a);
                    face(3, 7, tone(a, -.05));
                    for (int x = 3; x < 5; x++) dot(HEAD, true, FRONT, x, 7, a);
                    for (int x = 2; x < 6; x++) dot(HEAD, false, BOTTOM, x, 7, tone(a, -.15));
                }
                case FULL, LONG_BEARD -> {
                    String[] f = {"1......1", "11.11.11", "111..111", "11111111"};
                    for (int layer = 0; layer < 2; layer++) for (int y = 0; y < 4; y++) for (int x = 0; x < 8; x++)
                        if (f[y].charAt(x) == '1' && (layer == 0 || y > 1)) dot(HEAD, layer == 1, FRONT, x, 4 + y, tone(a, .08 * noise(x + y * 8, 5) - .02 * y));
                    for (int y = 3; y < 8; y++) for (int x = y < 5 ? 6 : 4; x < 8; x++) {
                        side(false, x, y, tone(a, .08 * noise(x + y * 8, 9) - .03));
                        if (y > 5) side(true, x, y, tone(a, .08 * noise(x + y * 8, 9) - .03));
                    }
                    for (int y = 4; y < 8; y++) for (int x = 0; x < 8; x++) {
                        dot(HEAD, false, BOTTOM, x, y, tone(a, -.2));
                        dot(HEAD, true, BOTTOM, x, y, tone(a, -.2));
                    }
                    if (s == Style.LONG_BEARD) {
                        String[] l = {"11111111", ".111111.", ".111111.", "..1111..", "..1111..", "...11..."};
                        for (int y = 0; y < l.length; y++) for (int x = 0; x < 8; x++) if (l[y].charAt(x) == '1') dot(BODY, true, FRONT, x, y, tone(a, .09 * noise(x * 3 + y, 11) - .03 * y));
                    }
                }
                default -> { }
            }
        }

        /** Точка на обеих щеках: x считается от затылка. */
        void side(boolean over, int x, int y, int c) {
            dot(HEAD, over, RIGHT, x, y, tone(c, -.04));
            dot(HEAD, over, LEFT, 7 - x, y, tone(c, -.04));
        }

        // Волосы

        /** Насколько волосы спускаются в каждом столбце: правая сторона от затылка, лицо, левая от лица, затылок. */
        void cut(boolean over, String right, String front, String left, String back) {
            String all = right + front + left + back;
            for (int c = 0; c < 32; c++) {
                int drop = all.charAt(c) - '0';
                for (int y = 0; y < drop; y++) ring(HEAD, over, c, y, strand(c, y, drop));
            }
        }

        int strand(int c, int y, int drop) {
            double k = .075 * noise(c, 21) + .035 * noise(c * 7 + y, 22) + (y == 1 && c % 3 != 0 ? .07 : 0) - .015 * y;
            // Второй цвет ложится на кончики
            int color = b == a || drop < 3 || y < drop - 2 ? a : y == drop - 2 ? mix(a, b, .55) : b;
            return tone(color, k + (y == drop - 1 ? -.05 : 0));
        }

        void crown(boolean over, int x0, int x1) {
            for (int y = 0; y < 8; y++) for (int x = x0; x <= x1; x++) dot(HEAD, over, TOP, x, y, tone(a, .05 + .07 * noise(x, 21) + .04 * noise(x + y * 8, 23)));
        }

        void hair(Style s) {
            int main = a;
            switch (s) {
                case BUZZ -> {
                    a = b = mix(skin(), a, .72);
                    crown(false, 0, 7);
                    cut(false, "66655432", "21111112", "23455666", "66666666");
                }
                case SHORT -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "77665543", "32222223", "34556677", "77777777");
                    cut(true, "44433332", "21221122", "23333444", "55455455");
                }
                case SIDE -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "77665544", "43222212", "23456677", "77777777");
                    cut(true, "55544444", "43332110", "11223344", "55555555");
                }
                case CURTAINS -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "77776655", "53211235", "55667777", "77777777");
                    cut(true, "66655555", "43100134", "55555666", "66666666");
                }
                case SPIKY -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "77665543", "32222223", "34556677", "77777777");
                    cut(true, "46353423", "13131313", "32435364", "57475746");
                }
                case UNDERCUT -> {
                    a = b = mix(skin(), main, .55);
                    cut(false, "66655432", "21111112", "23455666", "66666666");
                    a = main;
                    b = picks.get(Slot.HAIR).second;
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "22222222", "22222222", "22222222", "33333333");
                    cut(true, "22222223", "44321111", "11111111", "22222222");
                }
                case MOHAWK -> {
                    a = b = mix(skin(), main, .4);
                    crown(false, 0, 7);
                    cut(false, "66655432", "21111112", "23455666", "66666666");
                    a = main;
                    b = picks.get(Slot.HAIR).second;
                    crown(false, 3, 4);
                    crown(true, 3, 4);
                    cut(false, "00000000", "00022000", "00000000", "00077000");
                    cut(true, "00000000", "00032000", "00000000", "00088000");
                }
                case CURLY -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "88887765", "53222235", "56778888", "88888888");
                    cut(true, "87878676", "43232324", "67687878", "87878787");
                    // Завитки: пятна по две точки
                    Box box = Skin.box(HEAD, true, slim);
                    for (Side e : Side.values()) if (e != BOTTOM) for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                        int i = box.at(e, x, y);
                        if (p[i] != 0) p[i] = 0xFF000000 | tone(p[i] & 0xFFFFFF, .13 * noise((x + (y >> 1)) / 2 + y * 16 + e.ordinal() * 256, 31) + (x + y & 1) * .05 - .02);
                    }
                }
                case BOB -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "88888886", "63222236", "68888888", "88888888");
                    cut(true, "88888887", "62222226", "78888888", "88888888");
                }
                case LONG -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "88888877", "73211237", "77888888", "88888888");
                    cut(true, "88888888", "72100127", "88888888", "88888888");
                    int[] len = {7, 8, 9, 9, 9, 9, 8, 7};
                    for (int x = 0; x < 8; x++) for (int y = 0; y < len[x]; y++) dot(BODY, true, BACK, x, y, strand(24 + x, y + 8, len[x] + 8));
                    for (int y = 0; y < 5; y++) for (int x : new int[]{0, 7}) dot(BODY, true, FRONT, x, y, strand(8 + x, y + 8, 13));
                    for (int x : new int[]{1, 6}) for (int y = 0; y < 3; y++) dot(BODY, true, FRONT, x, y, strand(8 + x, y + 8, 11));
                    for (int x = 0; x < 8; x++) for (int y = 0; y < 4; y++) if (x < 2 || x > 5 || y == 0) dot(BODY, true, TOP, x, y, tone(a, -.05 + .07 * noise(x, 21)));
                    for (Side e : new Side[]{RIGHT, LEFT}) for (int x = 0; x < 4; x++) for (int y = 0; y < 3; y++) dot(BODY, true, e, x, y, strand(x, y + 8, 11));
                }
                case PONYTAIL -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "66655544", "42111124", "44555666", "66666666");
                    cut(true, "32222223", "21100112", "32222223", "33333333");
                    for (int y = 1; y < 8; y++) for (int x = 2; x < 6; x++) if (y > 2 || x > 2 && x < 5) dot(HEAD, true, BACK, x, y, y == 1 ? 0xC23B3B : strand(24 + x, y, 17));
                    for (int y = 0; y < 8; y++) for (int x = 2; x < 6; x++) if (y < 6 || x > 2 && x < 5) dot(BODY, true, BACK, x, y, strand(24 + x, y + 8, 16));
                }
                case BUNS -> {
                    crown(false, 0, 7);
                    cut(false, "66655544", "42211224", "44555666", "66666666");
                    cut(true, "00000000", "20000002", "00000000", "00000000");
                    for (int y = 2; y < 6; y++) for (int x = 0; x < 3; x++) for (int m : new int[]{x, 7 - x}) dot(HEAD, true, TOP, m, y, tone(a, (x + y) % 2 == 0 ? .14 : .02));
                    for (int x = 2; x < 6; x++) for (int y = 0; y < 3; y++) if (y < 2 || x > 2 && x < 5) side(true, x, y, tone(a, y == 2 ? -.12 : (x + y) % 2 == 0 ? .1 : -.02));
                    for (int x = 0; x < 3; x++) face2(x, 0, tone(a, x == 1 ? .1 : 0));
                }
                case BRAIDS -> {
                    crown(false, 0, 7);
                    crown(true, 0, 7);
                    cut(false, "77777665", "53211235", "56677777", "77777777");
                    cut(true, "44444455", "42100124", "55444444", "44444444");
                    for (int y = 5; y < 8; y++) side(true, 6, y, tone(a, y % 2 == 0 ? .08 : -.08));
                    for (int y = 0; y < 8; y++) for (int m = 0; m < 2; m++) {
                        int x = m == 0 ? 1 : 6;
                        int c = y == 6 ? 0xC23B3B : y == 7 ? b : tone(a, y % 2 == 0 ? .1 : -.1);
                        dot(BODY, true, FRONT, x, y, c);
                        if (y < 6) dot(BODY, true, FRONT, m == 0 ? 0 : 7, y, tone(c, y % 2 == 0 ? -.14 : .08));
                    }
                }
                default -> { }
            }
        }

        /** Точка верхнего слоя на лбу и её отражение. */
        void face2(int x, int y, int c) {
            dot(HEAD, true, FRONT, x, y, c);
            dot(HEAD, true, FRONT, 7 - x, y, c);
        }

        // Одежда

        void sleeves(boolean over, int to, int c) {
            wrap(ARM_R, over, 0, to, c, true, false);
        }

        /** Одна строка рукава или штанины другим тоном. */
        void band(Part part, boolean over, int y, int c) {
            wrap(part, over, y, y, c, false, false);
        }

        void neckline() {
            Pick s = picks.get(Slot.SKIN);
            if (s == null) return;
            for (int x = 3; x < 5; x++) dot(BODY, false, FRONT, x, 0, tone(s.first, -.1));
        }

        void folds(int c) {
            int[][] f = {{1, 7}, {2, 8}, {5, 9}, {6, 8}, {2, 3}, {5, 4}};
            for (int[] q : f) dot(BODY, false, FRONT, q[0], q[1], tone(c, -.11));
            for (int[] q : new int[][]{{2, 4}, {3, 5}, {5, 8}, {4, 9}}) dot(BODY, false, BACK, q[0], q[1], tone(c, -.12));
            both(ARM_R, false, FRONT, 1, 3, tone(c, -.1));
        }

        void top(Style s) {
            switch (s) {
                case TSHIRT -> {
                    wrap(BODY, false, 0, 11, a, true, true);
                    sleeves(false, 4, a);
                    folds(a);
                    band(ARM_R, false, 4, b);
                    art(BODY, false, FRONT, 2, 0, "2..2", ".22.");
                    neckline();
                }
                case RAGLAN -> {
                    wrap(BODY, false, 0, 11, a, true, true);
                    folds(a);
                    sleeves(false, 7, b);
                    art(BODY, false, FRONT, 0, 0, "22....22", "2.2222.2", "2......2", "2......2");
                    art(BODY, false, BACK, 0, 0, "22222222", "22....22", "2......2", "2......2");
                    neckline();
                }
                case STRIPES -> {
                    for (int y = 0; y < 12; y++) wrap(BODY, false, y, y, y % 4 < 2 ? a : b, y == 0, y == 11);
                    for (int y = 0; y < 10; y++) wrap(ARM_R, false, y, y, y % 4 < 2 ? a : b, y == 0, false);
                    neckline();
                }
                case TANK -> {
                    wrap(BODY, false, 2, 11, a, false, true);
                    for (Side e : new Side[]{FRONT, BACK}) art(BODY, false, e, 0, 0, ".1....1.", ".11..11.", "21111112");
                    art(BODY, false, TOP, 0, 0, ".1....1.", ".1....1.", ".1....1.", ".1....1.");
                    for (int[] q : new int[][]{{2, 6}, {5, 8}, {3, 9}}) dot(BODY, false, FRONT, q[0], q[1], tone(a, -.1));
                    band(BODY, false, 11, b);
                }
                case HOODIE -> {
                    wrap(BODY, false, 0, 11, a, true, true);
                    sleeves(false, 9, a);
                    folds(a);
                    band(BODY, false, 11, tone(a, -.12));
                    band(ARM_R, false, 9, tone(a, -.14));
                    art(BODY, false, FRONT, 2, 7, "dddd", "d11d", "d11d", "d11d");
                    // Капюшон лежит на плечах и спине
                    wrap(BODY, true, 0, 0, tone(a, .05), true, false);
                    art(BODY, true, BACK, 0, 0, "11111111", "11dddd11", ".1dddd1.", "..1111..");
                    art(BODY, true, FRONT, 0, 0, "11d..d11", "..2..2..", "..2..2..", "..2.....");
                    neckline();
                }
                case SWEATER -> {
                    wrap(BODY, false, 0, 11, a, true, true);
                    sleeves(false, 9, a);
                    for (int c = 0; c < 24; c++) {
                        ring(BODY, false, c, c % 4 == 0 ? 3 : c % 4 == 2 ? 5 : 4, b);
                        if (c % 4 == 2) ring(BODY, false, c, 3, tone(b, -.1));
                        if (c % 2 == 0) ring(BODY, false, c, 8, b);
                        else ring(BODY, false, c, 9, b);
                    }
                    band(BODY, false, 11, tone(a, -.14));
                    band(ARM_R, false, 9, tone(a, -.14));
                    band(ARM_R, false, 4, b);
                    wrap(BODY, true, 0, 0, tone(a, -.05), true, false);
                }
                case SHIRT -> {
                    wrap(BODY, false, 0, 10, a, true, false);
                    sleeves(false, 9, a);
                    folds(a);
                    band(ARM_R, false, 9, tone(a, -.1));
                    art(BODY, false, FRONT, 0, 0, "...22...", "...22...", "...DD...", "...22...", "...22...", "...22...", "...22...", "...DD...", "...d....", "........", "...d....");
                    art(BODY, true, FRONT, 1, 0, "ll..ll", ".l..l.");
                    art(BODY, true, BACK, 1, 0, "llllll");
                }
                case SUIT -> {
                    wrap(BODY, false, 0, 11, a, true, true);
                    sleeves(false, 9, a);
                    folds(a);
                    band(ARM_R, false, 9, WHITE);
                    art(BODY, false, FRONT, 0, 0, "1lw22wl1", "1lw22wl1", "1llDDll1", "11l22l11", "11l22l11", "11d2wd11", "111dd111", "111g1111", "1111d111", "dd1gd1dd", "1111d111", "1111d111");
                    wrap(BODY, true, 0, 11, a, true, false);
                    for (int y = 0; y < 12; y++) for (int x = 2; x < 6; x++) if (y < 6 || x == 4) clear(BODY, FRONT, x, y);
                    for (int y = 0; y < 4; y++) for (int x = 2; x < 6; x++) clear(BODY, TOP, x, y);
                    art(BODY, true, FRONT, 0, 0, ".l....l.", ".l....l.", ".ll..ll.", "..l..l..");
                    art(BODY, true, FRONT, 3, 7, "g", "1", "g");
                }
                case JACKET -> {
                    wrap(BODY, false, 0, 11, b, true, true);
                    sleeves(false, 9, a);
                    neckline();
                    wrap(BODY, true, 0, 10, a, true, false);
                    wrap(ARM_R, true, 0, 9, a, true, false);
                    for (int y = 0; y < 11; y++) for (int x = 2; x < 6; x++) clear(BODY, FRONT, x, y);
                    for (int y = 0; y < 4; y++) for (int x = 3; x < 5; x++) clear(BODY, TOP, x, y);
                    for (int y = 1; y < 11; y++) for (int x : new int[]{1, 6}) dot(BODY, true, FRONT, x, y, y % 2 == 0 ? STEEL : tone(STEEL, -.25));
                    for (int x : new int[]{1, 2, 5, 6}) dot(BODY, true, FRONT, x, 0, tone(a, .12));
                    band(BODY, true, 10, tone(a, -.2));
                    for (int x = 2; x < 6; x++) clear(BODY, FRONT, x, 10);
                    band(ARM_R, true, 9, tone(a, -.2));
                    art(BODY, true, BACK, 1, 2, "dddddd");
                }
                case OVERALLS -> {
                    wrap(BODY, false, 0, 11, b, true, true);
                    sleeves(false, 4, b);
                    band(ARM_R, false, 4, tone(b, -.14));
                    neckline();
                    wrap(BODY, false, 7, 11, a, false, true);
                    art(BODY, false, FRONT, 0, 0, ".1....1.", ".1....1.", ".1....1.", ".g1111g.", ".111111.", ".1dddd1.", ".1d11d1.", "11dddd11");
                    art(BODY, false, BACK, 0, 0, ".1....1.", ".11..11.", "..1111..", "...11...", "..1111..", ".111111.", "11111111", "11111111");
                    art(BODY, false, TOP, 0, 0, ".1....1.", ".1....1.", ".1....1.", ".1....1.");
                }
                case DRESS -> {
                    wrap(BODY, false, 0, 11, a, true, true);
                    sleeves(false, 2, a);
                    sleeves(true, 1, tone(a, .06));
                    band(ARM_R, false, 2, b);
                    art(BODY, false, FRONT, 1, 0, "2....2", ".2222.");
                    neckline();
                    band(BODY, false, 7, b);
                    art(BODY, true, BACK, 2, 7, "2..2", ".22.", "2..2");
                    wrap(LEG_R, false, 0, 5, a, true, false);
                    hem(7, a, b);
                }
                case ARMOR -> {
                    wrap(BODY, false, 0, 11, tone(a, -.12), true, true);
                    sleeves(false, 9, tone(a, -.18));
                    wrap(BODY, true, 0, 6, a, true, false);
                    art(BODY, true, FRONT, 0, 0, "22l..l22", "1ll11ll1", "1l1221l1", "11122111", "d111111d", ".d1dd1d.", "..dddd..");
                    for (int x = 0; x < 8; x++) if (x < 1 || x > 6) clear(BODY, FRONT, x, 5);
                    art(BODY, false, FRONT, 0, 8, "22222222", "1d1dd1d1", "d1d11d1d");
                    wrap(ARM_R, true, 0, 3, a, true, false);
                    band(ARM_R, true, 3, b);
                    wrap(ARM_R, true, 7, 9, a, false, false);
                    band(ARM_R, true, 7, b);
                }
                default -> { }
            }
        }

        /** Подол поверх ног со складками; по внутренней стороне ног его нет, чтобы ноги не просвечивали друг через друга. */
        void hem(int rows, int c, int edge) {
            Box box = Skin.box(LEG_R, true, slim);
            for (Side e : new Side[]{RIGHT, FRONT, BACK}) for (int y = 0; y < rows; y++) for (int x = 0; x < 4; x++)
                both(LEG_R, true, e, x, y, lit(tone(y == rows - 1 ? edge : c, x % 2 == 0 ? .03 : -.09), box, e, x, y, .02));
        }

        void bottom(Style s) {
            // Пояс виден, если верх заправлен
            wrap(BODY, false, 10, 11, a, false, true);
            int to = s == Style.SHORTS ? 5 : s == Style.SKIRT ? 3 : 11;
            wrap(LEG_R, false, 0, to, a, true, s != Style.SHORTS && s != Style.SKIRT);
            switch (s) {
                case JEANS, RIPPED -> {
                    for (int y = 0; y < 12; y++) {
                        both(LEG_R, false, RIGHT, 1, y, tone(a, -.13));
                        both(LEG_R, false, FRONT, 1, y, tone(a, y == 5 || y == 6 ? .14 : .05));
                    }
                    both(LEG_R, false, FRONT, 2, 5, tone(a, .1));
                    both(LEG_R, false, FRONT, 0, 1, tone(a, -.18));
                    both(LEG_R, false, FRONT, 1, 0, tone(a, -.14));
                    both(LEG_R, false, BACK, 1, 1, tone(a, -.14));
                    both(LEG_R, false, BACK, 2, 1, tone(a, -.14));
                    both(LEG_R, false, BACK, 1, 6, tone(a, -.12));
                    if (s == Style.RIPPED) for (int[] q : new int[][]{{1, 5}, {2, 5}, {1, 6}, {2, 7}, {1, 3}}) both(LEG_R, false, FRONT, q[0], q[1], q[1] == 7 ? WHITE : tone(skin(), -.06));
                }
                case TROUSERS -> {
                    for (int y = 0; y < 12; y++) both(LEG_R, false, FRONT, 1, y, tone(a, .1));
                    band(BODY, false, 11, b);
                    art(BODY, false, FRONT, 3, 11, "gg");
                }
                case JOGGERS -> {
                    for (int y = 0; y < 12; y++) for (int x = 1; x < 3; x++) both(LEG_R, false, RIGHT, x, y, x == 1 ? b : tone(b, -.08));
                    both(LEG_R, false, FRONT, 1, 6, tone(a, .08));
                    band(LEG_R, false, 9, tone(a, -.14));
                    band(BODY, false, 11, tone(a, -.14));
                    art(BODY, false, FRONT, 3, 11, "22");
                }
                case CARGO -> {
                    both(LEG_R, false, FRONT, 1, 5, tone(a, .1));
                    both(LEG_R, false, FRONT, 2, 7, tone(a, -.1));
                    for (int y = 3; y < 8; y++) for (int x = 0; x < 4; x++) both(LEG_R, true, RIGHT, x, y, tone(a, y == 3 ? .1 : x == 0 || x == 3 || y == 7 ? -.2 : -.05));
                    both(LEG_R, true, RIGHT, 1, 4, tone(a, -.3));
                    both(LEG_R, true, RIGHT, 2, 4, tone(a, -.3));
                    band(BODY, false, 11, b);
                    art(BODY, false, FRONT, 3, 11, "gg");
                }
                case SHORTS -> {
                    band(LEG_R, false, 5, b);
                    both(LEG_R, false, FRONT, 1, 1, tone(a, -.12));
                    both(LEG_R, false, RIGHT, 2, 2, tone(a, -.16));
                    both(LEG_R, false, RIGHT, 2, 3, tone(a, -.16));
                }
                case SKIRT -> {
                    band(BODY, false, 11, b);
                    hem(6, a, b);
                }
                default -> { }
            }
        }

        void shoes(Style s) {
            switch (s) {
                case SNEAKERS -> {
                    wrap(LEG_R, false, 10, 10, a, false, false);
                    wrap(LEG_R, false, 11, 11, b, false, true);
                    for (Side e : new Side[]{BACK, RIGHT, LEFT}) for (int x = 0; x < 4; x++) if (e == BACK || x == (e == RIGHT ? 0 : 3)) both(LEG_R, false, e, x, 9, tone(a, -.04));
                    both(LEG_R, false, FRONT, 1, 10, b);
                    both(LEG_R, false, FRONT, 2, 10, tone(b, -.08));
                    both(LEG_R, false, RIGHT, 2, 10, tone(b, -.05));
                    wrap(LEG_R, true, 11, 11, b, false, false);
                }
                case SOCKS -> {
                    wrap(LEG_R, false, 5, 9, b, false, false);
                    band(LEG_R, false, 6, a);
                    wrap(LEG_R, false, 10, 11, a, false, true);
                    band(LEG_R, false, 11, WHITE);
                    both(LEG_R, false, FRONT, 1, 10, WHITE);
                    both(LEG_R, false, FRONT, 2, 10, tone(WHITE, -.1));
                }
                case BOOTS -> {
                    for (int layer = 0; layer < 2; layer++) {
                        wrap(LEG_R, layer == 1, 8, 10, a, false, false);
                        wrap(LEG_R, layer == 1, 11, 11, b, false, true);
                        band(LEG_R, layer == 1, 8, tone(a, .1));
                        for (int y = 9; y < 11; y++) both(LEG_R, layer == 1, FRONT, 1 + (y & 1), y, tone(a, .32));
                    }
                }
                case HIGH_BOOTS -> {
                    for (int layer = 0; layer < 2; layer++) {
                        wrap(LEG_R, layer == 1, 4, 10, a, false, false);
                        wrap(LEG_R, layer == 1, 11, 11, tone(a, -.3), false, true);
                        band(LEG_R, layer == 1, 4, b);
                        band(LEG_R, layer == 1, 9, tone(b, -.05));
                        for (int y = 5; y < 9; y++) both(LEG_R, layer == 1, FRONT, 1, y, tone(a, .16));
                    }
                }
                case SLIPPERS -> {
                    wrap(LEG_R, false, 11, 11, b, false, true);
                    for (int x = 0; x < 4; x++) both(LEG_R, false, FRONT, x, 10, a);
                    for (int x = 2; x < 4; x++) {
                        both(LEG_R, false, RIGHT, x, 10, a);
                        both(LEG_R, false, LEFT, 3 - x, 10, a);
                    }
                }
                default -> { }
            }
        }

        // Мелочи

        void hat(Style s) {
            switch (s) {
                case CAP -> {
                    wrap(HEAD, true, 0, 2, a, true, false);
                    art(HEAD, true, FRONT, 0, 0, "11122111", "11122111", "22222222", "DDDDDDDD");
                    art(HEAD, true, RIGHT, 6, 3, ".D");
                    art(HEAD, true, LEFT, 0, 3, "D.");
                    art(HEAD, true, TOP, 0, 0, "1d1dd1d1", "1d1dd1d1", "1d1dd1d1", "dd122ddd", "1d122dd1", "1d1dd1d1", "1d1dd1d1", "1d1dd1d1");
                    art(HEAD, true, BACK, 2, 2, "dddd");
                }
                case BEANIE -> {
                    wrap(HEAD, true, 0, 3, a, true, false);
                    for (int c = 0; c < 32; c++) {
                        ring(HEAD, true, c, 2, tone(b, c % 2 == 0 ? .04 : -.1));
                        ring(HEAD, true, c, 3, tone(b, c % 2 == 0 ? -.02 : -.16));
                        if (c % 2 == 0) for (int y = 0; y < 2; y++) ring(HEAD, true, c, y, tone(a, -.09));
                    }
                    art(HEAD, true, TOP, 2, 2, ".22.", "2L2L", "L2L2", ".22.");
                }
                case HEADPHONES -> {
                    for (int y = 3; y < 5; y++) for (int x = 0; x < 8; x++) dot(HEAD, true, TOP, x, y, tone(a, y == 3 ? .14 : .02));
                    for (Side e : new Side[]{RIGHT, LEFT}) art(HEAD, true, e, 2, 0, ".11.", ".11.", ".dd.", "1111", "1221", "1221", "dddd");
                }
                case CROWN -> {
                    for (int c = 0; c < 32; c++) {
                        ring(HEAD, true, c, 2, tone(a, -.08));
                        ring(HEAD, true, c, 1, c % 4 == 1 ? b : tone(a, .1));
                        if (c % 4 == 1 || c % 4 == 2 && c / 8 % 2 == 1) ring(HEAD, true, c, 0, tone(a, .25));
                    }
                    for (int i = 0; i < 8; i++) for (int[] q : new int[][]{{i, 0}, {i, 7}, {0, i}, {7, i}}) if (i % 4 == 1 || i % 4 == 2) dot(HEAD, true, TOP, q[0], q[1], tone(a, .2));
                }
                case EARS -> {
                    art(HEAD, true, TOP, 0, 3, "11....11", "111..111");
                    art(HEAD, true, FRONT, 0, 0, "12l..l21", "121..121", "1......1");
                    art(HEAD, true, BACK, 0, 0, "111..111", "111..111", "1......1");
                    art(HEAD, true, RIGHT, 5, 0, "111", ".11");
                    art(HEAD, true, LEFT, 0, 0, "111", "11.");
                }
                case WREATH -> {
                    int leaf = 0x5C9A48;
                    for (int c = 0; c < 32; c++) {
                        ring(HEAD, true, c, 1, tone(leaf, c % 2 == 0 ? .08 : -.12));
                        if (c % 4 == 0) ring(HEAD, true, c, 2, tone(leaf, -.15));
                        if (c % 4 == 2) {
                            int f = c % 8 == 2 ? a : b;
                            ring(HEAD, true, c, 0, f);
                            ring(HEAD, true, c, 1, tone(f, c % 8 == 2 ? .3 : -.2));
                            ring(HEAD, true, c, 2, f);
                            ring(HEAD, true, (c + 1) % 32, 1, f);
                            ring(HEAD, true, c - 1, 1, f);
                        }
                    }
                }
                case BANDANA -> {
                    for (int c = 0; c < 32; c++) for (int y = 1; y < 3; y++) ring(HEAD, true, c, y, (c + y * 2) % 5 == 0 ? b : a);
                    art(HEAD, true, BACK, 2, 1, "dlld", "1dd1", "1..1", "1..1", "...1");
                }
                case BOW -> {
                    art(HEAD, true, TOP, 0, 7, "ll....ll");
                    art(HEAD, true, FRONT, 0, 0, "111..111", "1l1dd1l1", "d1....1d");
                }
                case HORNS -> {
                    art(HEAD, true, TOP, 0, 4, ".l....l.", ".l....l.", ".1....1.", ".1....1.");
                    art(HEAD, true, FRONT, 0, 0, ".1....1.", "11....11", "d......d");
                    art(HEAD, true, RIGHT, 6, 1, "11", ".d");
                    art(HEAD, true, LEFT, 0, 1, "11", "d.");
                }
                case HELMET -> {
                    wrap(HEAD, true, 0, 7, a, true, false);
                    art(HEAD, true, FRONT, 0, 0, "111ll111", "111ll111", "dd1ll1dd", "k..ll..k", "k..ll..k", "dd1ll1dd", "1k1ll1k1", "d1kllk1d");
                    int e = eyes();
                    for (int x : new int[]{1, 2, 5, 6}) for (int y = 3; y < 5; y++) {
                        clear(HEAD, FRONT, x, y);
                        if (y < e) dot(HEAD, true, FRONT, x, y, BLACK);
                    }
                    for (int y = 0; y < 8; y++) for (int x = 3; x < 5; x++) dot(HEAD, true, TOP, x, y, tone(b, (x + y) % 2 == 0 ? .12 : -.05));
                    for (int y = 0; y < 7; y++) for (int x = 3; x < 5; x++) dot(HEAD, true, BACK, x, y, tone(b, ((x + y) % 2 == 0 ? .04 : -.12) - .02 * y));
                    for (Side x : new Side[]{RIGHT, LEFT}) art(HEAD, true, x, 3, 4, "gd", "dg");
                }
                default -> { }
            }
        }

        void glasses(Style s) {
            int e = eyes();
            switch (s) {
                case SPECS -> {
                    for (int x : new int[]{1, 2}) {
                        face2(x, e - 1, a);
                        face2(x, 5, tone(a, .1));
                    }
                    for (int y = e; y < 5; y++) {
                        face2(0, y, a);
                        if (y == e) face2(3, y, tone(a, -.05));
                    }
                    for (int x = 4; x < 8; x++) side(true, x, e, a);
                }
                case SUNGLASSES -> {
                    for (int x = 0; x < 4; x++) face2(x, e - 1, a);
                    for (int y = e; y < 6; y++) for (int x = 1; x < 3; x++) face2(x, y, tone(b, y == 5 ? -.1 : -.2));
                    dot(HEAD, true, FRONT, 1, e, tone(b, .45));
                    dot(HEAD, true, FRONT, 5, e, tone(b, .45));
                    for (int x = 4; x < 8; x++) side(true, x, e - 1, a);
                }
                case GOGGLES -> {
                    for (int c = 0; c < 32; c++) for (int y = 1; y < 3; y++) ring(HEAD, true, c, y, y == 1 ? a : tone(a, -.12));
                    art(HEAD, true, FRONT, 0, 0, ".mm..mm.", "mL2mmL2m", "m22mm22m");
                    for (int x : new int[]{1, 2, 5, 6}) dot(HEAD, true, FRONT, x, 3, tone(STEEL, -.25));
                }
                case VISOR -> {
                    for (int c = 4; c < 20; c++) ring(HEAD, true, c, e - 1, a);
                    for (int c = 4; c < 20; c++) ring(HEAD, true, c, 5, a);
                    for (int y = e; y < 5; y++) for (int c = 4; c < 20; c++) ring(HEAD, true, c, y, c < 6 || c > 17 ? a : tone(b, c % 5 == 0 ? .5 : .12));
                }
                case PATCH -> {
                    art(HEAD, true, FRONT, 0, 1, "11......", "..11....", "....111.", "....1l11", ".....1..");
                    art(HEAD, true, LEFT, 0, 4, "11......", "..111...", ".....111");
                    art(HEAD, true, RIGHT, 0, 0, "....1111", "1111....");
                }
                case MASK -> {
                    art(HEAD, true, FRONT, 0, 5, "llllllll", "11111111", "d111111d");
                    art(HEAD, true, RIGHT, 3, 5, "11111", "...11", "...11");
                    art(HEAD, true, LEFT, 0, 5, "11111", "11...", "11...");
                    for (int x = 1; x < 7; x++) dot(HEAD, true, BOTTOM, x, 7, tone(a, -.2));
                }
                case BANDIT -> {
                    for (int c = 4; c < 20; c++) for (int y = e - 1; y < 6; y++) ring(HEAD, true, c, y, a);
                    for (int c = 0; c < 32; c++) if (c < 4 || c > 19) ring(HEAD, true, c, e, a);
                    for (int x : new int[]{1, 2, 5, 6}) for (int y = e; y < 5; y++) clear(HEAD, FRONT, x, y);
                    art(HEAD, true, BACK, 3, e, "11", ".1", "1.");
                }
                default -> { }
            }
        }

        void neck(Style s) {
            switch (s) {
                case SCARF -> {
                    for (int c = 0; c < 24; c++) for (int y = 0; y < 2; y++) ring(BODY, true, c, y, c % 6 < 2 ? b : a);
                    for (int x = 0; x < 8; x++) for (int y = 0; y < 4; y++) dot(BODY, true, TOP, x, y, tone(a, .05));
                    art(BODY, true, FRONT, 5, 2, "11", "11", "22", "11", "22", "d1");
                }
                case KERCHIEF -> {
                    for (int c = 0; c < 24; c++) ring(BODY, true, c, 0, a);
                    art(BODY, true, FRONT, 1, 0, "112111", ".1121.", "..11..", "...1..");
                    art(BODY, true, BACK, 3, 0, "dd", "11", "1.");
                }
                case CHAIN -> art(BODY, true, FRONT, 1, 0, "1....1", ".1..1.", "..11..", "..22..", "..DD..");
                case BOWTIE -> art(BODY, true, FRONT, 2, 0, "1dd1", "1dd1");
                case MEDAL -> art(BODY, true, FRONT, 1, 0, "1....1", "11..11", ".1111.", "..11..", "..L2..", "..2D..");
                default -> { }
            }
        }

        void hands(Style s) {
            switch (s) {
                case GLOVES -> {
                    wrap(ARM_R, false, 8, 11, a, false, true);
                    wrap(ARM_R, true, 8, 11, a, false, true);
                    band(ARM_R, true, 8, b);
                    for (Side e : new Side[]{RIGHT, LEFT}) for (int x = 0; x < 4; x += 2) both(ARM_R, true, e, x, 11, tone(a, -.2));
                }
                case FINGERLESS -> {
                    wrap(ARM_R, false, 7, 10, a, false, false);
                    band(ARM_R, false, 7, tone(a, .12));
                    both(ARM_R, false, RIGHT, 1, 9, tone(a, .3));
                    both(ARM_R, false, RIGHT, 2, 9, tone(a, .3));
                }
                case WRAPS -> {
                    for (int y = 4; y < 11; y++) band(ARM_R, false, y, tone(a, y % 2 == 0 ? 0 : -.14));
                }
                case WATCH -> {
                    Box box = Skin.box(ARM_L, true, slim);
                    for (Side e : new Side[]{RIGHT, FRONT, LEFT, BACK}) for (int x = 0; x < box.width(e); x++) dot(ARM_L, true, e, x, 8, lit(a, box, e, x, 8, .02));
                    art(ARM_L, true, LEFT, 1, 7, "11", "L2", "11");
                }
                case BRACELETS -> {
                    band(ARM_R, true, 8, a);
                    band(ARM_R, true, 6, b);
                }
                default -> { }
            }
        }

        void back(Style s) {
            switch (s) {
                case BACKPACK -> {
                    art(BODY, true, BACK, 0, 0, ".1dddd1.", ".l1111l.", "11111111", "11111111", "1dddddd1", "12222221", "12L22221", "122gg221", "12222221", ".dddddd.");
                    for (int y = 0; y < 8; y++) for (int x : new int[]{1, 6}) dot(BODY, true, FRONT, x, y, tone(b, y == 4 ? .2 : -.03 * (y % 2)));
                    for (int y = 0; y < 4; y++) for (int x : new int[]{1, 6}) dot(BODY, true, TOP, x, y, tone(b, .05));
                    for (Side e : new Side[]{RIGHT, LEFT}) for (int x = 0; x < 4; x++) dot(BODY, true, e, x, 7, tone(b, -.08));
                }
                case CAPE -> {
                    Box box = Skin.box(BODY, true, slim), leg = Skin.box(LEG_R, true, slim);
                    for (int y = 0; y < 12; y++) for (int x = 0; x < 8; x++) dot(BODY, true, BACK, x, y, lit(tone(a, x % 3 == 1 ? .05 : x % 3 == 2 ? -.08 : 0), box, BACK, x, y, .02));
                    for (int y = 0; y < 8; y++) for (int x = 0; x < 4; x++) both(LEG_R, true, BACK, x, y, lit(y == 7 ? b : tone(a, (x % 3 == 1 ? .03 : -.05) - .08), leg, BACK, x, y, .02));
                    for (int x = 0; x < 8; x++) for (int y = 0; y < 4; y++) if (y < 2 || x < 2 || x > 5) dot(BODY, true, TOP, x, y, tone(a, .08));
                    art(BODY, true, FRONT, 0, 0, "11....11", "2......2");
                    for (Side e : new Side[]{RIGHT, LEFT}) for (int y = 0; y < 12; y++) dot(BODY, true, e, e == RIGHT ? 0 : 3, y, lit(a, box, e, 1, y, .02));
                    art(BODY, true, BACK, 0, 0, "22222222");
                }
                case WINGS -> art(BODY, true, BACK, 0, 0, "11....11", "111..111", "1111.111", "1211.121", "12111121", "12111121", "D211112D", "D21..12D", "D2....2D", ".D....D.", ".D....D.");
                case SWORD -> art(BODY, true, BACK, 0, 0, "......22", ".....g22", "....1gg.", "...1l1g.", "..1l1...", ".1l1....", "1l1.....", "l1......", "1.......");
                case TAIL -> {
                    art(BODY, true, BACK, 3, 9, "11", "11", "11");
                    for (int y = 0; y < 8; y++) for (int x = 0; x < 3; x++) {
                        // Кончик загибается в сторону
                        boolean on = y < 5 ? x == (y < 2 ? 0 : 1) || x == 0 && y < 4 : x > 0;
                        if (on) dot(LEG_R, true, BACK, x, y, tone(y > 5 ? b : a, (x + y) % 2 == 0 ? .05 : -.08));
                    }
                }
                default -> { }
            }
        }
    }
}
