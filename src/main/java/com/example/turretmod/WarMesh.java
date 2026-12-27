package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of War Machine X in model pixels, one list per jointed part. +z is forward, its right is -x.
 * No Minecraft types, so the model can be previewed outside the game.
 */
public final class WarMesh {
    /** Tiles of textures/entity/war_machine.png, four to a row. */
    public static final int OLIVE = 0, DARK = 1, WHITE = 2, GREY = 3, METAL = 4, BLACK = 5, STEEL = 6, STAR = 7,
            GLASS = 8, LAMP = 9, BLUE = 10, STRIPE = 11, VENT = 12, PANEL = 13, ORANGE = 14, GLOW = 15;

    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new HashMap<>();
    private static List<Quad> current;
    private static float[] centre;

    private WarMesh() {}

    public static List<Quad> part(String name) {
        return PARTS.getOrDefault(name, List.of());
    }

    private static void begin(String name) {
        current = PARTS.computeIfAbsent(name, key -> new ArrayList<>());
    }

    private static void quad(int mat, float[] a, float[] b, float[] c, float[] d) {
        float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        float vx = d[0] - a[0], vy = d[1] - a[1], vz = d[2] - a[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1e-5F) return;
        float out = nx * ((a[0] + b[0] + c[0] + d[0]) / 4 - centre[0]) + ny * ((a[1] + b[1] + c[1] + d[1]) / 4 - centre[1])
                + nz * ((a[2] + b[2] + c[2] + d[2]) / 4 - centre[2]);
        if (out < 0) {
            float[] swap = b;
            b = d;
            d = swap;
            nx = -nx;
            ny = -ny;
            nz = -nz;
        }
        float e = 0.5F / 256F, u = (mat % 4) / 4F + e, v = (mat / 4) / 4F + e, w = 0.25F - 2 * e, h = w;
        current.add(new Quad(new float[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]},
                new float[]{u, v, u + w, v, u + w, v + h, u, v + h},
                nx / length, ny / length, nz / length, mat == LAMP || mat == BLUE || mat == GLOW));
    }

    private static float[] v(double x, double y, double z) {
        return new float[]{(float) x, (float) y, (float) z};
    }

    private static void loft(int mat, float[][] near, float[][] far) {
        int n = near.length;
        centre = new float[3];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 3; k++) centre[k] += (near[i][k] + far[i][k]) / (2F * n);
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            quad(mat, near[i], near[j], far[j], far[i]);
        }
        if (n == 4) {
            quad(mat, far[0], far[1], far[2], far[3]);
            quad(mat, near[0], near[3], near[2], near[1]);
            return;
        }
        for (int i = 1; i + 1 < n; i++) {
            quad(mat, far[0], far[i], far[i + 1], far[i + 1]);
            quad(mat, near[0], near[i + 1], near[i], near[i]);
        }
    }

    private static void box(int mat, double x0, double y0, double z0, double x1, double y1, double z1) {
        loft(mat, new float[][]{v(x0, y0, z0), v(x1, y0, z0), v(x1, y1, z0), v(x0, y1, z0)},
                new float[][]{v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1), v(x0, y1, z1)});
    }

    /** A solid between two level rectangles: {half width, height, back, front} for bottom and top. */
    private static void wedge(int mat, double w0, double y0, double b0, double f0, double w1, double y1, double b1, double f1) {
        loft(mat, new float[][]{v(-w0, y0, b0), v(w0, y0, b0), v(w0, y0, f0), v(-w0, y0, f0)},
                new float[][]{v(-w1, y1, b1), v(w1, y1, b1), v(w1, y1, f1), v(-w1, y1, f1)});
    }

    /** A side-view outline of z,y points, extruded from x0 to x1. */
    private static void plate(int mat, double x0, double x1, double... zy) {
        int n = zy.length / 2;
        float[][] near = new float[n][], far = new float[n][];
        for (int i = 0; i < n; i++) {
            near[i] = v(x0, zy[i * 2 + 1], zy[i * 2]);
            far[i] = v(x1, zy[i * 2 + 1], zy[i * 2]);
        }
        loft(mat, near, far);
    }

    /** A round bar along x (axis 0), y (1) or z (2), centred on the other two coordinates. */
    private static void tube(int mat, int axis, double cx, double cy, double cz, double from, double to, double r, int sides) {
        float[][] near = new float[sides][], far = new float[sides][];
        for (int i = 0; i < sides; i++) {
            double angle = 2 * Math.PI * (i + 0.5) / sides, a = Math.cos(angle) * r, b = Math.sin(angle) * r;
            if (axis == 2) {
                near[i] = v(cx + a, cy + b, from);
                far[i] = v(cx + a, cy + b, to);
            } else if (axis == 1) {
                near[i] = v(cx + b, from, cz + a);
                far[i] = v(cx + b, to, cz + a);
            } else {
                near[i] = v(from, cy + a, cz + b);
                far[i] = v(to, cy + a, cz + b);
            }
        }
        loft(mat, near, far);
    }

    /** A square strut between two points. */
    private static void strut(int mat, double r, double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= l; dy /= l; dz /= l;
        double ax = Math.abs(dy) < 0.9 ? -dz : 1, ay = 0, az = Math.abs(dy) < 0.9 ? dx : 0;
        double k = Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= k; az /= k;
        double bx = dy * az - dz * ay, by = dz * ax - dx * az, bz = dx * ay - dy * ax;
        float[][] near = new float[4][], far = new float[4][];
        int[][] turn = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        for (int i = 0; i < 4; i++) {
            double ox = (ax * turn[i][0] + bx * turn[i][1]) * r, oy = (ay * turn[i][0] + by * turn[i][1]) * r,
                    oz = (az * turn[i][0] + bz * turn[i][1]) * r;
            near[i] = v(x0 + ox, y0 + oy, z0 + oz);
            far[i] = v(x1 + ox, y1 + oy, z1 + oz);
        }
        loft(mat, near, far);
    }

    /** A square frame with crossed braces, facing forwards, centred on x, y. */
    private static void lattice(int mat, double x, double y, double z, double half) {
        double a = x - half, b = x + half, c = y - half, d = y + half;
        strut(mat, 0.9, a, c, z, b, c, z);
        strut(mat, 0.9, a, d, z, b, d, z);
        strut(mat, 0.9, a, c, z, a, d, z);
        strut(mat, 0.9, b, c, z, b, d, z);
        strut(mat, 0.55, a, c, z, b, d, z);
        strut(mat, 0.55, a, d, z, b, c, z);
    }

    static {
        pelvis();
        legs();
        torso();
        arms();
        guns();
    }

    private static void pelvis() {
        begin("pelvis");
        box(METAL, -9, 43, -7, 9, 52, 7);
        box(DARK, -6, 40, -5, 6, 44, 5);
        tube(STEEL, 0, 0, 48, 0, -13, 13, 3.5, 8);
        // the pointed skirt plate hanging in front
        loft(OLIVE, new float[][]{v(-8, 52, 9), v(8, 52, 9), v(8, 52, 12), v(-8, 52, 12)},
                new float[][]{v(-6, 38, 11), v(6, 38, 11), v(6, 38, 13.5), v(-6, 38, 13.5)});
        loft(OLIVE, new float[][]{v(-6, 38, 11), v(6, 38, 11), v(6, 38, 13.5), v(-6, 38, 13.5)},
                new float[][]{v(-0.6, 27, 12.5), v(0.6, 27, 12.5), v(0.6, 27, 14), v(-0.6, 27, 14)});
        box(DARK, -8.5, 51, 8.5, 8.5, 53.5, 12.5);
        box(DARK, -7, 40, -9.5, 7, 51, -7);
    }

    private static void legs() {
        for (int side = -1; side <= 1; side += 2) {
            begin(side < 0 ? "thigh_r" : "thigh_l");
            box(METAL, -3.5, -23, -3.5, 3.5, 2, 3.5);
            box(OLIVE, -6, -19, -5, 6, -1, 6);
            box(DARK, -6.6, -6, -5.6, 6.6, -2, 6.6);
            // hip armour with the white star
            double outer = side * 6.0;
            box(OLIVE, Math.min(outer, outer + side * 2.5), -15, -5, Math.max(outer, outer + side * 2.5), 3, 7);
            box(STAR, -4.6, -16, 6, 4.6, -6.8, 7.2);
            box(STAR, Math.min(outer + side * 2.5, outer + side * 3.3), -11, -3.5,
                    Math.max(outer + side * 2.5, outer + side * 3.3), 1, 6);
        }
        begin("shin");
        tube(STEEL, 0, 0, 0, 0, -6.5, 6.5, 4, 8);
        box(GREY, -5, -6, 1, 5, 5, 7.5);          // knee armour
        box(WHITE, -4, -4.5, 7.5, 4, 3.5, 8.8);
        box(BLACK, -2, -2.5, 8.8, 2, 0.5, 9.3);
        box(METAL, -3, -21, -3, 3, -2, 3);
        tube(STEEL, 1, -3.6, 0, -3.6, -21, -5, 1.2, 6); // pistons behind
        tube(STEEL, 1, 3.6, 0, -3.6, -21, -5, 1.2, 6);
        wedge(OLIVE, 5.5, -21, -2, 7, 4.5, -8, -1, 5.5);
        box(WHITE, -5.8, -18, 5, -3.8, -9, 7.6);
        box(WHITE, 3.8, -18, 5, 5.8, -9, 7.6);
        box(WHITE, -3.8, -11, 5.6, 3.8, -9, 7);
        tube(STEEL, 0, 0, -23, 0, -5, 5, 2.6, 8);

        begin("foot");
        box(METAL, -3.5, -3, -3, 3.5, 2, 3);
        box(DARK, -6, -7, -5, 6, -3, 5);
        for (int side = -1; side <= 1; side += 2) { // two broad toes and a heel
            double a = side < 0 ? -6.5 : 1.2, b = side < 0 ? -1.2 : 6.5;
            plate(OLIVE, a, b, 4, -2.5, 8, -2.5, 13, -5, 13, -7, 4, -7);
            box(GREY, a + 0.6, -7, 13, b - 0.6, -5.4, 14.5);
        }
        plate(GREY, -4, 4, -5, -3, -9, -5.5, -9, -7, -5, -7);
    }

    private static void torso() {
        begin("torso");
        tube(STEEL, 1, 0, 0, 0, 50, 56, 8, 10);            // waist ring
        wedge(OLIVE, 13, 54, -13, 10, 18, 62, -15, 12);     // hull
        box(OLIVE, -18, 62, -15, 18, 74, 11);
        wedge(DARK, 18, 74, -15, 11, 12, 78, -12, 7);
        // cockpit block: white shell with two dark windows, jutting forward
        plate(WHITE, -8.5, 8.5, 8, 56, 8, 79, 17, 79, 24, 72, 24, 59, 19, 56);
        plate(GLASS, -4.5, 4.5, 17.2, 79.4, 24.4, 72.2, 23.4, 71.4, 16.4, 78.4);
        box(GLASS, -4.5, 60, 23.6, 4.5, 68, 24.8);
        box(GREY, -6, 56.5, 20, 6, 59, 24.4);
        for (int side = -1; side <= 1; side += 2) {
            double a = side < 0 ? -11 : 8.5, b = side < 0 ? -8.5 : 11;
            plate(WHITE, a, b, 8, 58, 8, 77, 18, 77, 21, 72, 21, 62, 16, 58);
            box(LAMP, side * 11 - 0.6, 66, 17, side * 11 + 0.6, 69, 20);
            box(BLACK, side * 9.2 - 0.8, 60, 20.5, side * 9.2 + 0.8, 70, 22.5);
            // collar rails over the cockpit
            strut(GREY, 0.8, side * 10, 80, 6, side * 10, 80, 17);
            strut(GREY, 0.8, side * 10, 80, 17, side * 9, 76, 21);
            // shoulder joint and the big angled pauldron
            tube(STEEL, 0, 0, 68, 0, side < 0 ? -26 : 17, side < 0 ? -17 : 26, 4.5, 8);
            double in = side * 18.0, out = side * 32.0;
            double lo = Math.min(in, out), hi = Math.max(in, out);
            plate(OLIVE, lo, hi, -9, 70, -9, 78, 7, 78, 11, 72, 11, 70);
            plate(STRIPE, lo + 1, hi - 1, -7, 78, -7, 79, 6.6, 79, 7.4, 78);
            plate(STRIPE, lo + 1, hi - 1, 7.4, 78.2, 11.4, 72.2, 12.2, 72.8, 8.2, 78.8);
            box(WHITE, lo - 0.3, 69, -9.5, hi + 0.3, 70.5, 11.5);
        }
        // back pack and exhausts
        box(DARK, -13, 58, -22, 13, 74, -15);
        box(VENT, -10, 61, -23, 10, 71, -22);
        for (int side = -1; side <= 1; side += 2) {
            tube(METAL, 1, side * 14, 0, -19, 62, 80, 2.6, 8);
            tube(BLACK, 1, side * 14, 0, -19, 80, 81, 1.8, 8);
        }
    }

    private static void arms() {
        for (int side = -1; side <= 1; side += 2) {
            begin(side < 0 ? "upperarm_r" : "upperarm_l");
            box(METAL, -3, -17, -3, 3, 3, 3);
            box(OLIVE, -5.5, -13, -5, 5.5, 1, 5);
            box(STAR, side * 5.5 - 0.5, -11.5, -4.5, side * 5.5 + 0.9, -0.5, 4.5);
            box(DARK, -5.8, -15, -5.3, 5.8, -13, 5.3);
            tube(STEEL, 0, 0, -17, 0, -5.5, 5.5, 3.4, 8);
        }
        begin("fist"); // right forearm
        box(METAL, -3.5, -6, -3.5, 3.5, 2, 3.5);
        wedge(OLIVE, 6.5, -19, -6, 6.5, 5.5, -3, -5, 5.5);
        box(PANEL, -7.6, -17, -4.5, -6.3, -5, 4.5);
        box(BLACK, -8, -13, -3.5, -7.5, -12, 3.5);
        box(BLACK, -8, -9, -3.5, -7.5, -8, 3.5);
        box(GREY, -4, -22, -4, 4, -19, 4);
        box(GREY, -6, -30, -4.5, 6, -22, 4);          // the fist
        for (int i = 0; i < 4; i++) {
            double x = -6 + i * 3.1;
            box(STEEL, x, -32, -1, x + 2.6, -24, 6.2);
            box(METAL, x, -33, -3.5, x + 2.6, -30, 1);
        }
        box(GREY, 6, -29, -1, 8.5, -23, 4);           // thumb

        begin("flamer"); // left forearm
        box(METAL, -3.5, -6, -3.5, 3.5, 2, 3.5);
        wedge(OLIVE, 6.5, -18, -6, 7, 5.5, -3, -5, 6);
        box(PANEL, 6.3, -16, -4.5, 7.6, -5, 4.5);
        tube(ORANGE, 1, 0, 0, -8.5, -17, -3, 3, 8);   // fuel bottle
        tube(STEEL, 1, 0, 0, -8.5, -3, -1.5, 1.6, 6);
        strut(BLACK, 0.8, 0, -17, -8.5, 0, -21, -3);
        tube(DARK, 1, 0, 0, 0, -22, -18, 5.2, 10);
        tube(METAL, 1, 0, 0, 0, -28, -22, 3.8, 10);
        for (int i = 0; i < 3; i++) tube(STEEL, 1, 0, 0, 0, -23.5 - i * 2, -22.5 - i * 2, 4.6, 10);
        tube(DARK, 1, 0, 0, 0, -30, -28, 5, 10);
        tube(BLACK, 1, 0, 0, 0, -30.3, -30, 3.2, 10);
        box(STEEL, -0.8, -31, 3.6, 0.8, -27, 5.2);    // pilot light
        box(GLOW, -0.5, -31.4, 3.9, 0.5, -31, 4.9);
    }

    private static void guns() {
        begin("rail"); // origin at the trunnion
        box(OLIVE, -4.5, -4.5, -16, 4.5, 4.5, 16);
        box(DARK, -5, -5, -4, 5, 5, 4);
        box(OLIVE, -3.8, 1.2, 16, 3.8, 4.2, 40);      // the two rails
        box(OLIVE, -3.8, -4.2, 16, 3.8, -1.2, 40);
        box(BLACK, -2.6, -1.2, 16, 2.6, 1.2, 37);
        box(BLUE, -1.2, -0.5, 37, 1.2, 0.5, 38);
        for (double z : new double[]{17, 27, 37}) box(GREY, -4.6, -5, z, 4.6, 5, z + 2.5);
        box(BLACK, -3.4, 1.8, 40, 3.4, 3.6, 41);
        box(BLACK, -3.4, -3.6, 40, 3.4, -1.8, 41);
        box(BLUE, -4.7, -0.7, -14, -4.5, 0.7, 14);    // charge strips
        box(BLUE, 4.5, -0.7, -14, 4.7, 0.7, 14);
        // rear support structure: a braced frame carried behind the breech
        box(METAL, -3, -3, -20, 3, 3, -16);
        lattice(GREY, 0, 2, -24, 8);
        lattice(GREY, 0, 2, -19.5, 5);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) strut(STEEL, 0.6, sx * 8, 2 + sy * 8, -24, sx * 4, sy * 3, -16);
        }

        begin("railmount"); // fixed to the roof under each gun
        box(METAL, -4, 76, -10, 4, 83, 4);
        tube(STEEL, 0, 0, 87, -4, -5.8, 5.8, 2.2, 8);
        box(GREY, -6, 80, -7, -4.6, 88, -1);
        box(GREY, 4.6, 80, -7, 6, 88, -1);
        strut(STEEL, 0.9, 0, 77, -11, 0, 85, -20);

        begin("pod"); // origin at its pivot
        box(OLIVE, -7.5, -5, -9, 7.5, 5, 7);
        box(DARK, -8, -5.5, -5, 8, 5.5, -2);
        box(GREY, -8, -5.5, 6, 8, 5.5, 8);
        for (int tube = -1; tube <= 1; tube += 2) { // two missiles a pod
            tube(STEEL, 2, tube * 3.5, 0, 0, 8, 9, 3.3, 10);
            tube(BLACK, 2, tube * 3.5, 0, 0, 9, 9.3, 2.5, 10);
            tube(WHITE, 2, tube * 3.5, 0, 0, 9.3, 10, 1.2, 8);
        }
        lattice(GREY, 0, 0, -12, 7);                  // rear frame
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) strut(STEEL, 0.6, sx * 7, sy * 7, -12, sx * 6, sy * 4, -9);
        }
        box(METAL, -3, -9, -5, 3, -5, 1);             // stalk down to the shoulder
    }
}
