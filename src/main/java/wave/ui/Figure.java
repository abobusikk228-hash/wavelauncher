package wave.ui;

import wave.core.Skin;
import wave.core.Skin.*;

import java.awt.image.BufferedImage;
import java.util.*;
import java.util.stream.IntStream;

/**
 * Человечек со скином: рисуется без видеокарты. Для каждой грани считаем, куда на ней попадает луч
 * из каждой точки экрана, поэтому тем же счётом находится и точка скина под мышью.
 */
final class Figure {
    /** Камера и поза. Углы в градусах; zoom 1 показывает человечка целиком. */
    static final class Look {
        double yaw = -28, pitch = 12, zoom = 1, walk;
        /** Куда смотрит камера, в точках скина: 0 это ступни, 32 макушка. */
        double height = 16;
        final EnumSet<Part> hidden = EnumSet.noneOf(Part.class);
        boolean base = true, over = true;

        Look yaw(double y) {
            yaw = y;
            return this;
        }

        Look at(double h, double z) {
            height = h;
            zoom = z;
            return this;
        }
    }

    /** Грань в координатах камеры: угол, два ребра длиной в точку скина и нормаль. */
    private record Face(Box box, Side side, double[] o, double[] u, double[] v, double[] n, int w, int h, double light) {}

    private static final double DISTANCE = 86;

    private Figure() {}

    private static double[] v(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static List<Face> faces(boolean slim, Look l) {
        double cy = Math.cos(Math.toRadians(l.yaw)), sy = Math.sin(Math.toRadians(l.yaw)), cp = Math.cos(Math.toRadians(l.pitch)), sp = Math.sin(Math.toRadians(l.pitch));
        List<Face> r = new ArrayList<>();
        for (Box b : Skin.boxes(slim)) {
            if (l.hidden.contains(b.part()) || !(b.over() ? l.over : l.base)) continue;
            double grow = !b.over() ? 0 : b.part() == Part.HEAD ? .5 : .25;
            double hx = b.w() / 2.0 + grow, hy = b.h() / 2.0 + grow, hz = b.d() / 2.0 + grow;
            double x = switch (b.part()) {
                case HEAD, BODY -> 0;
                case ARM_R -> -4 - b.w() / 2.0;
                case ARM_L -> 4 + b.w() / 2.0;
                case LEG_R -> -2;
                case LEG_L -> 2;
            };
            double y = b.part() == Part.HEAD ? 28 : b.part() == Part.LEG_R || b.part() == Part.LEG_L ? 6 : 18;
            double pivot = b.part() == Part.LEG_R || b.part() == Part.LEG_L ? 12 : 22;
            double swing = l.walk * switch (b.part()) {
                case ARM_R, LEG_L -> 1;
                case ARM_L, LEG_R -> -1;
                default -> 0;
            };
            double cs = Math.cos(swing), ss = Math.sin(swing);
            for (Side s : Side.values()) {
                double[] o, u, w, n;
                switch (s) {
                    case FRONT -> { o = v(-hx, hy, hz); u = v(2 * hx, 0, 0); w = v(0, -2 * hy, 0); n = v(0, 0, 1); }
                    case BACK -> { o = v(hx, hy, -hz); u = v(-2 * hx, 0, 0); w = v(0, -2 * hy, 0); n = v(0, 0, -1); }
                    case RIGHT -> { o = v(-hx, hy, -hz); u = v(0, 0, 2 * hz); w = v(0, -2 * hy, 0); n = v(-1, 0, 0); }
                    case LEFT -> { o = v(hx, hy, hz); u = v(0, 0, -2 * hz); w = v(0, -2 * hy, 0); n = v(1, 0, 0); }
                    case TOP -> { o = v(-hx, hy, -hz); u = v(2 * hx, 0, 0); w = v(0, 0, 2 * hz); n = v(0, 1, 0); }
                    default -> { o = v(-hx, -hy, -hz); u = v(2 * hx, 0, 0); w = v(0, 0, 2 * hz); n = v(0, -1, 0); }
                }
                o[0] += x;
                o[1] += y;
                for (double[] q : new double[][]{o, u, w, n}) {
                    boolean place = q == o;
                    if (swing != 0) {
                        double qy = q[1] - (place ? pivot : 0), qz = q[2];
                        q[1] = qy * cs + qz * ss + (place ? pivot : 0);
                        q[2] = qz * cs - qy * ss;
                    }
                    if (place) q[1] -= l.height;
                    // Поворот вокруг оси, затем наклон камеры
                    double qx = q[0] * cy + q[2] * sy, qz = q[2] * cy - q[0] * sy, qy = q[1];
                    q[0] = qx;
                    q[1] = qy * cp - qz * sp;
                    q[2] = qz * cp + qy * sp;
                    if (place) q[2] -= DISTANCE;
                }
                int tw = b.width(s), th = b.height(s);
                for (int i = 0; i < 3; i++) {
                    u[i] /= tw;
                    w[i] /= th;
                }
                // Свет сверху слева от камеры: объём виден с любой стороны
                double light = Math.max(0, dot(n, v(-.32, .74, .59)));
                r.add(new Face(b, s, o, u, w, n, tw, th, .74 + .3 * light));
            }
        }
        return r;
    }

    private static double scale(Look l, int h) {
        return h * DISTANCE / 38 * l.zoom;
    }

    static BufferedImage render(int[] skin, boolean slim, Look l, int w, int h) {
        // Вдвое больше точек, чем нужно: края получаются ровными
        int k = 2, W = w * k, H = h * k;
        float[] depth = new float[W * H];
        int[] out = new int[W * H];
        double f = scale(l, H);
        List<Face> faces = new ArrayList<>();
        for (Face q : faces(slim, l)) if (dot(q.n, q.o) < 0 || q.box.over()) faces.add(q); // изнанку видно только у верхнего слоя, сквозь его дыры
        int bands = Math.max(1, H / 64);
        IntStream.range(0, bands).parallel().forEach(i -> {
            for (Face q : faces) draw(q, skin, f, W, H, H * i / bands, H * (i + 1) / bands, depth, out);
        });
        int[] small = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int a = 0, r = 0, g = 0, b = 0;
            for (int d = 0; d < 4; d++) {
                int c = out[(y * 2 + (d >> 1)) * W + x * 2 + (d & 1)];
                if (c == 0) continue;
                a++;
                r += c >> 16 & 255;
                g += c >> 8 & 255;
                b += c & 255;
            }
            if (a > 0) small[y * w + x] = a * 255 / 4 << 24 | r / a << 16 | g / a << 8 | b / a;
        }
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        i.setRGB(0, 0, w, h, small, 0, w);
        return i;
    }

    /** Строки from..to одной грани. */
    private static void draw(Face q, int[] skin, double f, int W, int H, int from, int to, float[] depth, int[] out) {
        double facing = dot(q.n, q.o), light = facing >= 0 ? q.light * .72 : q.light;
        double x0 = W, x1 = 0, y0 = H, y1 = 0;
        double[] px = new double[4], py = new double[4];
        for (int c = 0; c < 4; c++) {
            double a = c == 1 || c == 2 ? q.w : 0, b = c > 1 ? q.h : 0, z = Math.max(1, -(q.o[2] + q.u[2] * a + q.v[2] * b));
            px[c] = W / 2.0 + f * (q.o[0] + q.u[0] * a + q.v[0] * b) / z;
            py[c] = H / 2.0 - f * (q.o[1] + q.u[1] * a + q.v[1] * b) / z;
            y0 = Math.min(y0, py[c]);
            y1 = Math.max(y1, py[c]);
        }
        double uu = dot(q.u, q.u), vv = dot(q.v, q.v), ou = dot(q.o, q.u), ov = dot(q.o, q.v);
        for (int y = Math.max(from, (int) y0); y < Math.min(to, y1 + 1); y++) {
            // Где строка пересекает контур грани
            x0 = W;
            x1 = 0;
            double at = y + .5;
            for (int c = 0; c < 4; c++) {
                int e = c + 1 & 3;
                if (py[c] > at == py[e] > at) continue;
                double x = px[c] + (px[e] - px[c]) * (at - py[c]) / (py[e] - py[c]);
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
            }
            double dy = (H / 2.0 - at) / f;
            for (int x = Math.max(0, (int) x0); x <= Math.min(W - 1, (int) x1); x++) {
                double dx = (x + .5 - W / 2.0) / f, below = q.n[0] * dx + q.n[1] * dy - q.n[2];
                double t = facing / below;
                if (!(t > 0)) continue;
                double a = (t * (dx * q.u[0] + dy * q.u[1] - q.u[2]) - ou) / uu, b = (t * (dx * q.v[0] + dy * q.v[1] - q.v[2]) - ov) / vv;
                if (a < 0 || b < 0 || a >= q.w || b >= q.h) continue;
                int c = skin[q.box.at(q.side, (int) a, (int) b)];
                if (c >>> 24 < 26) continue;
                int i = y * W + x;
                float near = (float) (1 / t);
                if (near <= depth[i]) continue;
                depth[i] = near;
                out[i] = 0xFF000000 | (int) Math.min(255, (c >> 16 & 255) * light) << 16 | (int) Math.min(255, (c >> 8 & 255) * light) << 8 | (int) Math.min(255, (c & 255) * light);
            }
        }
    }

    /** Место на полу под человечком: x, y, ширина и высота тени. */
    static double[] ground(Look l, int w, int h) {
        double p = Math.toRadians(l.pitch), y = -l.height, f = scale(l, h), z = DISTANCE - y * Math.sin(p);
        return new double[]{w / 2.0, h / 2.0 - f * y * Math.cos(p) / z, f * 17 / z, f * 17 / z * Math.abs(Math.sin(p))};
    }

    /** Точка скина под мышью или null. over говорит, по какому слою рисуют: у верхнего ловим и пустые места. */
    static Spot pick(int[] skin, boolean slim, Look l, int w, int h, double x, double y, boolean over) {
        double f = scale(l, h), dx = (x - w / 2.0) / f, dy = (h / 2.0 - y) / f, best = Double.MAX_VALUE;
        Spot r = null;
        for (Face q : faces(slim, l)) {
            if (q.box.over() != over) continue;
            double facing = dot(q.n, q.o), below = q.n[0] * dx + q.n[1] * dy - q.n[2];
            if (facing >= 0 || Math.abs(below) < 1e-9) continue;
            double t = facing / below;
            if (t <= 0 || t >= best) continue;
            double a = (t * (dx * q.u[0] + dy * q.u[1] - q.u[2]) - dot(q.o, q.u)) / dot(q.u, q.u), b = (t * (dx * q.v[0] + dy * q.v[1] - q.v[2]) - dot(q.o, q.v)) / dot(q.v, q.v);
            if (a < 0 || b < 0 || a >= q.w || b >= q.h) continue;
            best = t;
            r = new Spot(q.box, q.side, (int) a, (int) b);
        }
        return r;
    }

    /** Углы точки скина на экране: так подсвечивается место под мышью. */
    static double[][] outline(Spot s, boolean slim, Look l, int w, int h) {
        double f = scale(l, h);
        for (Face q : faces(slim, l)) {
            if (!q.box.equals(s.box()) || q.side != s.side() || dot(q.n, q.o) >= 0) continue;
            double[][] r = new double[4][];
            for (int c = 0; c < 4; c++) {
                double a = s.x() + (c == 1 || c == 2 ? 1 : 0), b = s.y() + (c > 1 ? 1 : 0), z = -(q.o[2] + q.u[2] * a + q.v[2] * b);
                r[c] = new double[]{w / 2.0 + f * (q.o[0] + q.u[0] * a + q.v[0] * b) / z, h / 2.0 - f * (q.o[1] + q.u[1] * a + q.v[1] * b) / z};
            }
            return r;
        }
        return null;
    }
}
