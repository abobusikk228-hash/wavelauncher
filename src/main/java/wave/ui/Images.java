package wave.ui;

import wave.core.*;

import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Картинки из файлов и сети: читаются в фоне, хранятся уменьшенными. */
final class Images {
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "images");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, BufferedImage> CACHE = Collections.synchronizedMap(new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) {
            return size() > 300;
        }
    });

    private Images() {}

    interface Source {
        byte[] read() throws IOException;
    }

    /** Загружает картинку и вызывает ready в потоке интерфейса; при неудаче не вызывает ничего. */
    static void load(String key, int w, int h, Source source, Consumer<BufferedImage> ready) {
        String id = key + "|" + w + "x" + h;
        BufferedImage have = CACHE.get(id);
        if (have != null) {
            ready.accept(have);
            return;
        }
        POOL.execute(() -> {
            try {
                BufferedImage i = decode(source.read(), w, h);
                if (i == null) return;
                CACHE.put(id, i);
                SwingUtilities.invokeLater(() -> ready.accept(i));
            } catch (IOException | RuntimeException ignored) {
                // останется заглушка
            }
        });
    }

    /** Готовит что-то для показа по нескольку штук сразу, а не всё разом; при неудаче остаётся заглушка. */
    static <T> void queue(Callable<T> work, Consumer<T> ready) {
        POOL.execute(() -> {
            try {
                T r = work.call();
                SwingUtilities.invokeLater(() -> ready.accept(r));
            } catch (Exception e) {
                System.err.println(e.getMessage());
            }
        });
    }

    static void loadUrl(String url, int size, Consumer<BufferedImage> ready) {
        if (url == null || url.isBlank()) return;
        load(url, size, size, () -> Files.readAllBytes(cached(url)), ready);
    }

    private static Path place(String url) {
        var md = FileUtil.sha1();
        md.update(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return Dirs.CACHE.resolve("images").resolve(FileUtil.hex(md));
    }

    /** Забывает скачанную картинку: по тому же адресу могла появиться другая. */
    static void forget(String url) {
        if (url != null) try {
            Files.deleteIfExists(place(url));
        } catch (IOException e) {
            // останется прежняя
        }
    }

    static Path cached(String url) throws IOException {
        Path f = place(url);
        if (!Files.isRegularFile(f)) Net.download(new Net.File(url, f, null, 0), new Job());
        return f;
    }

    /** Читает с прореживанием, чтобы огромный скриншот не занимал память целиком. */
    private static BufferedImage decode(byte[] data, int w, int h) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> it = ImageIO.getImageReaders(in);
            if (!it.hasNext()) return null;
            ImageReader r = it.next();
            try {
                r.setInput(in, true, true);
                int iw = r.getWidth(0), ih = r.getHeight(0);
                if ((long) iw * ih > 120_000_000L) return null;
                ImageReadParam p = r.getDefaultReadParam();
                int step = Math.max(1, Math.min(iw / (w * 2), ih / (h * 2)));
                p.setSourceSubsampling(step, step, 0, 0);
                BufferedImage src = r.read(0, p);
                double k = Math.max((double) w / src.getWidth(), (double) h / src.getHeight());
                BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = out.createGraphics();
                // Пиксельные значки увеличиваем без размытия
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, k >= 1 ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                int dw = (int) Math.round(src.getWidth() * k), dh = (int) Math.round(src.getHeight() * k);
                g.drawImage(src, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
                g.dispose();
                return out;
            } finally {
                r.dispose();
            }
        }
    }

    /** Место под картинку: пока её нет, показывает заглушку. */
    static final class Thumb extends JComponent {
        private final Icon placeholder;
        private BufferedImage image;
        private final int arc;

        Thumb(int w, int h, int arc, Icon placeholder) {
            this.placeholder = placeholder;
            this.arc = arc;
            Dimension d = new Dimension(w, h);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        void set(BufferedImage i) {
            image = i;
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Theme.smooth(g2);
            var shape = new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), arc, arc);
            if (image != null) {
                double kx = (double) getWidth() / image.getWidth(), ky = (double) getHeight() / image.getHeight();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g2.setPaint(new TexturePaint(image, new java.awt.geom.Rectangle2D.Double(0, 0, image.getWidth() * kx, image.getHeight() * ky)));
                g2.fill(shape);
            } else {
                g2.setColor(Theme.raised);
                g2.fill(shape);
                if (placeholder != null) placeholder.paintIcon(this, g2, (getWidth() - placeholder.getIconWidth()) / 2, (getHeight() - placeholder.getIconHeight()) / 2);
            }
            g2.dispose();
        }
    }

    /** Лицо игрока: из скина, а у офлайн-профиля нарисованное по его нику. */
    static JComponent face(Account a, int size) {
        Thumb t = new Thumb(size, size, 6, null);
        t.set(drawnFace(a == null ? "?" : a.name));
        Path own = Costume.worn(a);
        if (own != null || a != null && a.skinUrl != null && !a.skinUrl.isBlank()) POOL.execute(() -> {
            try {
                // Размер картинки проверяется до чтения
                BufferedImage skin = new BufferedImage(Skin.SIZE, Skin.SIZE, BufferedImage.TYPE_INT_ARGB);
                skin.setRGB(0, 0, Skin.SIZE, Skin.SIZE, Skin.read(Files.readAllBytes(own != null ? own : cached(a.skinUrl)), false).pixels(), 0, Skin.SIZE);
                BufferedImage f = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = f.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(skin, 0, 0, 64, 64, 8, 8, 16, 16, null);
                g.drawImage(skin, 0, 0, 64, 64, 40, 8, 48, 16, null);
                g.dispose();
                SwingUtilities.invokeLater(() -> t.set(f));
            } catch (IOException ignored) {
                // останется нарисованное лицо
            }
        });
        return t;
    }

    private static BufferedImage drawnFace(String name) {
        Random r = new Random(name.hashCode() * 31L);
        int[] skins = {0xF0C8A0, 0xD9A06B, 0xA8713F, 0x7A4B2A, 0xF6D7BC}, hairs = {0x2B1B12, 0x6B4423, 0xC9973B, 0x8E2F1C, 0x33475B, 0x4F7F6A}, eyes = {0x2F5FA8, 0x3D7A3A, 0x5A3A1E, 0x7A4FB0};
        int skin = skins[r.nextInt(skins.length)], hair = hairs[r.nextInt(hairs.length)], eye = eyes[r.nextInt(eyes.length)], fringe = r.nextInt(3);
        BufferedImage f = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = f.createGraphics();
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
            boolean h = y < 2 || y == 2 && (fringe == 0 || (x < 2 || x > 5)) || y == 3 && fringe != 1 && (x == 0 || x == 7);
            int c = h ? hair : skin;
            if (y == 4 && (x == 1 || x == 6)) c = 0xFFFFFF;
            if (y == 4 && (x == 2 || x == 5)) c = eye;
            if (y == 6 && x > 2 && x < 5) c = Theme.mix(new Color(skin), new Color(0x8A3B2A), .5).getRGB();
            g.setColor(new Color(c));
            g.fillRect(x * 8, y * 8, 8, 8);
        }
        g.dispose();
        return f;
    }
}
