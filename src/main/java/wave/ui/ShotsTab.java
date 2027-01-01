package wave.ui;

import static wave.core.Lang.t;

import wave.core.*;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/** Скриншоты сборки плиткой. */
final class ShotsTab extends JPanel {
    private static final int W = 232, H = 132;
    private final MainWindow win;
    private final Instance in;
    private final Grid grid = new Grid();

    ShotsTab(MainWindow win, Instance in) {
        super(new BorderLayout());
        this.win = win;
        this.in = in;
        setOpaque(false);
        add(Ui.scroll(grid));
        load();
    }

    /** Плитка, которая сама переносится по ширине окна. */
    private static final class Grid extends JPanel implements Scrollable {
        Grid() {
            super(new FlowLayout(FlowLayout.LEFT, 12, 12));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0, 12, 12, 0));
        }

        @Override public Dimension getPreferredSize() {
            if (getComponentCount() == 1 && !(getComponent(0) instanceof Shot)) return super.getPreferredSize();
            int width = getParent() == null ? 800 : getParent().getWidth(), per = Math.max(1, (width - 24) / (W + 12));
            int lines = (getComponentCount() + per - 1) / per;
            return new Dimension(width, lines * (H + 12) + 24);
        }

        @Override public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 36;
        }

        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return r.height - 40;
        }

        @Override public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    void load() {
        Ui.bg(() -> {
            List<Path> l = new ArrayList<>();
            Path dir = in.game().resolve("screenshots");
            if (Files.isDirectory(dir)) try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.png")) {
                ds.forEach(l::add);
            }
            l.sort(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed());
            return l;
        }, list -> {
            grid.removeAll();
            for (Path p : list) grid.add(new Shot(p));
            if (list.isEmpty()) {
                JComponent e = ContentTab.empty(t("Скриншотов пока нет"), t("Нажми F2 в игре, и снимок появится здесь."), null, null);
                e.setPreferredSize(new Dimension(420, 120));
                e.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
                grid.add(e);
            }
            grid.revalidate();
            grid.repaint();
        }, t -> win.toast(Ui.reason(t), true));
    }

    private final class Shot extends JButton {
        Shot(Path p) {
            setLayout(new BorderLayout());
            setBorder(null);
            setContentAreaFilled(false);
            setPreferredSize(new Dimension(W, H));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(p.getFileName().toString());
            getAccessibleContext().setAccessibleName(t("Скриншот {0}", p.getFileName()));
            Images.Thumb t = new Images.Thumb(W, H, 14, Theme.icon("image", 26, Theme.muted));
            Images.load(p.toString(), W * 2, H * 2, () -> Files.readAllBytes(p), t::set);
            add(t);
            addActionListener(e -> Ui.open(p));
            JPopupMenu m = new JPopupMenu();
            item(m, t("Открыть"), "external", () -> Ui.open(p));
            item(m, t("Скопировать картинку"), "copy", () -> copy(p));
            item(m, t("Удалить"), "trash", () -> {
                if (Ui.confirm(win.frame, t("Удалить скриншот?"), p.getFileName().toString(), t("Удалить"))) Ui.bg(() -> {
                    Content.delete(p);
                    return null;
                }, x -> load(), err -> win.toast(Ui.reason(err), true));
            });
            setComponentPopupMenu(m);
        }

        private void item(JPopupMenu m, String text, String icon, Runnable a) {
            JMenuItem i = new JMenuItem(text, Theme.icon(icon, 16, Theme.text));
            i.addActionListener(e -> a.run());
            m.add(i);
        }

        private void copy(Path p) {
            Ui.bg(() -> javax.imageio.ImageIO.read(p.toFile()), img -> {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new Transferable() {
                    @Override public DataFlavor[] getTransferDataFlavors() {
                        return new DataFlavor[]{DataFlavor.imageFlavor};
                    }

                    @Override public boolean isDataFlavorSupported(DataFlavor f) {
                        return f.equals(DataFlavor.imageFlavor);
                    }

                    @Override public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException, IOException {
                        if (!isDataFlavorSupported(f)) throw new UnsupportedFlavorException(f);
                        return img;
                    }
                }, null);
                win.toast(t("Картинка скопирована"), false);
            }, t -> win.toast(Ui.reason(t), true));
        }
    }
}
