package wave.ui;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import wave.core.Settings;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.Arrays;

class HolidayTest {
    private final Settings s = Settings.get();

    @AfterEach void back() {
        s.holiday = "auto";
        s.snow = true;
    }

    @Test void calendar() {
        s.holiday = "auto";
        for (String d : new String[]{"2026-12-01", "2026-12-25", "2026-12-31", "2027-01-07", "2027-01-14"}) assertTrue(s.festive(LocalDate.parse(d)), d);
        for (String d : new String[]{"2026-11-30", "2027-01-15", "2027-07-01"}) assertFalse(s.festive(LocalDate.parse(d)), d);
        s.holiday = "on";
        assertTrue(s.festive(LocalDate.parse("2027-07-01")));
        s.holiday = "off";
        assertFalse(s.festive(LocalDate.parse("2026-12-25")));
        // Значение, которого эта версия не знает, или null в файле не ломают запуск
        s.holiday = null;
        assertTrue(s.festive(LocalDate.parse("2026-12-25")));
    }

    @Test void figuresAreWhole() {
        for (String[] f : new String[][]{Holiday.TREE, Holiday.SNOWMAN, Holiday.GIFT, Holiday.SMALL_GIFT, Holiday.HAT, Holiday.SMALL_HAT})
            for (String row : f) assertEquals(f[0].length(), row.length(), row);
    }

    private static int[] header(boolean hero, double level) {
        WaveHeader h = new WaveHeader("insets 0", "", "");
        if (hero) h.setHero(BlockArt.WATER, "");
        h.set(level, false);
        h.setSize(900, hero ? 700 : 190);
        h.doLayout();
        BufferedImage i = new BufferedImage(h.getWidth(), h.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        h.paint(g);
        g.dispose();
        return i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth());
    }

    @Test void nothingIsLeftWhenOff() {
        for (boolean dark : new boolean[]{true, false}) {
            Theme.apply(dark);
            s.holiday = "off";
            double before = Holiday.time;
            int[] plain = header(true, .2), small = header(false, .2);
            Holiday.time += 5;
            assertArrayEquals(plain, header(true, .2));
            s.holiday = "on";
            assertFalse(Arrays.equals(plain, header(true, .2)));
            assertFalse(Arrays.equals(small, header(false, .2)));
            // Снег действительно движется
            int[] now = header(false, .2);
            Holiday.time += 1;
            assertFalse(Arrays.equals(now, header(false, .2)));
            Holiday.time = before;
        }
    }

    @Test void blockKeepsItsPictureUnderTheSnow() {
        BufferedImage plain = BlockArt.GRASS.render(64), snowy = BlockArt.GRASS.render(64, true);
        assertNotEquals(plain.getRGB(32, 12), snowy.getRGB(32, 12));
        assertEquals(plain.getRGB(20, 48), snowy.getRGB(20, 48));
        assertSame(plain, BlockArt.GRASS.render(64));
    }
}
