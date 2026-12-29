package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of Alpha Predator in model pixels, one list per jointed part. +z is forward, its right is -x.
 * No Minecraft types, so the model can be previewed outside the game.
 */
public final class AlphaMesh {
    /** Tiles of textures/entity/alpha_predator.png, four to a row. */
    public static final int RED = 0, DEEP = 1, ROSE = 2, BLACK = 3, CHAR = 4, ORANGE = 5, RUST = 6, WHITE = 7,
            OLIVE = 8, STRIPE = 9, HOSE = 10, EYE = 11, AMBER = 12, METAL = 13, HOT = 14, PLAIN = 15;

    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new HashMap<>();
    private static final Map<String, float[]> BOUNDS = new HashMap<>();
    private static List<Quad> current;
    private static float[] centre;

    private AlphaMesh() {}

    public static List<Quad> part(String name) {
        return PARTS.getOrDefault(name, List.of());
    }

    /** {min x, y, z, max x, y, z} of a part. */
    public static float[] bounds(String name) {
        return BOUNDS.computeIfAbsent(name, key -> {
            float[] b = {1e9F, 1e9F, 1e9F, -1e9F, -1e9F, -1e9F};
            for (Quad q : part(key)) {
                for (int i = 0; i < 12; i++) {
                    b[i % 3] = Math.min(b[i % 3], q.p()[i]);
                    b[3 + i % 3] = Math.max(b[3 + i % 3], q.p()[i]);
                }
            }
            return b;
        });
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
                nx / length, ny / length, nz / length, mat == EYE || mat == AMBER || mat == HOT || mat == PLAIN));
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

    /** An armour slab: a box with its edges cut back at the front, so it never reads as a plain cube. */
    private static void armour(int mat, double x0, double y0, double z0, double x1, double y1, double z1, double cut) {
        box(mat, x0, y0, z0, x1, y1, z1 - cut);
        loft(mat, new float[][]{v(x0, y0, z1 - cut), v(x1, y0, z1 - cut), v(x1, y1, z1 - cut), v(x0, y1, z1 - cut)},
                new float[][]{v(x0 + cut, y0 + cut, z1), v(x1 - cut, y0 + cut, z1), v(x1 - cut, y1 - cut, z1), v(x0 + cut, y1 - cut, z1)});
    }

    /** A ribbed yellow cable following a smooth curve through four control points. */
    private static void hose(double r, double[] a, double[] b, double[] c, double[] d) {
        int n = 11;
        double[] last = a;
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n, s = 1 - t;
            double[] p = new double[3];
            for (int k = 0; k < 3; k++) p[k] = s * s * s * a[k] + 3 * s * s * t * b[k] + 3 * s * t * t * c[k] + t * t * t * d[k];
            strut(HOSE, r * (i % 2 == 0 ? 1.0 : 0.86), last[0], last[1], last[2], p[0], p[1], p[2]);
            last = p;
        }
    }

    /** A thick orange wire on the same kind of curve, ribbed all along. */
    private static void wire(double r, double[] a, double[] b, double[] c, double[] d) {
        int n = 18;
        double[] last = a;
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n, s = 1 - t;
            double[] p = new double[3];
            for (int k = 0; k < 3; k++) p[k] = s * s * s * a[k] + 3 * s * s * t * b[k] + 3 * s * t * t * c[k] + t * t * t * d[k];
            strut(i % 2 == 0 ? ORANGE : RUST, r * (i % 2 == 0 ? 0.82 : 0.62), last[0], last[1], last[2], p[0], p[1], p[2]);
            last = p;
        }
    }

    private static double[] d(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    static {
        pelvis();
        legs();
        torso();
        collar();
        doors();
        head();
        core();
        arms();
        launcher();
        missiles();
    }

    private static void pelvis() {
        begin("pelvis");
        box(CHAR, -9, 36, -8, 9, 48, 7);
        tube(METAL, 0, 0, 40, 0, -15, 15, 4.2, 10);
        wedge(RED, 9, 34, -6, 10, 11, 46, -8, 11);            // groin plate
        wedge(ROSE, 4, 30, 2, 9, 7, 36, 3, 11.5);
        for (int side = -1; side <= 1; side += 2) {            // hanging hip armour
            double in = side * 11, out = side * 22, lo = Math.min(in, out), hi = Math.max(in, out);
            plate(DEEP, lo, hi, -8, 47, 8, 47, 12, 39, 8, 28, -5, 31);
            plate(RED, Math.min(side * 13, side * 20), Math.max(side * 13, side * 20), 9, 45, 12.6, 39, 9.4, 31, 8.4, 31, 11.4, 39, 8, 45);
            box(STRIPE, Math.min(side * 14, side * 20), 42, 10.6, Math.max(side * 14, side * 20), 45, 11.8);
        }
        armour(DEEP, -12, 35, -14, 12, 48, -8, 2);            // rear skirt
        for (int side = -1; side <= 1; side += 2) {            // black rocket pods behind the hips, round mouths
            double lo = Math.min(side * 8, side * 21), hi = Math.max(side * 8, side * 21);
            armour(BLACK, lo, 30, -23, hi, 45, -14, 1);
            box(RED, lo - 0.4, 44, -22, hi + 0.4, 46.4, -13);
            for (int col = 0; col < 2; col++) {
                for (int row = 0; row < 2; row++) {
                    double x = side * (11.3 + col * 6.4), y = 33.8 + row * 6.6;
                    tube(ORANGE, 2, x, y, 0, -24.2, -23, 2.7, 10);
                    tube(AMBER, 2, x, y, 0, -24.5, -24.2, 1.2, 8);
                }
            }
            box(WHITE, side * 21.1 - 0.2, 35, -21, side * 21.1 + 0.2, 40, -18);
        }
    }

    private static void legs() {
        for (int side = -1; side <= 1; side += 2) {
            begin(side < 0 ? "thigh_r" : "thigh_l");
            box(CHAR, -4.5, -17, -4.5, 4.5, 3, 4.5);
            wedge(RED, 7, -15, -6, 8, 8, 2, -7, 7);
            armour(ROSE, -5, -13, 6, 5, -2, 10, 1.5);
            box(AMBER, -3, -5, 10, -1, -3.8, 10.4);
            box(STRIPE, -4, -12, 9.9, 4, -8, 10.3);
            tube(CHAR, 0, 0, -16, 0, -8.6, 8.6, 4.4, 10);       // knee
            tube(METAL, 0, 0, -16, 0, -9.2, 9.2, 1.8, 8);
        }
        begin("shin"); // short, thick and almost all armour
        box(CHAR, -5, -17, -5, 5, 0, 4);
        wedge(RED, 8.5, -17, -8, 9, 7, -3, -6, 8);
        wedge(DEEP, 9.5, -19, -9, 10, 8.5, -12, -8, 9);
        wedge(CHAR, 2.6, -12, 8, 11, 1.8, 1, 6, 9);              // black blade up the knee
        box(AMBER, -6, -9, 9.2, -5, -7, 9.6);
        box(AMBER, 5, -9, 9.2, 6, -7, 9.6);

        begin("foot"); // sole at y = -12
        box(CHAR, -7, -8, -7, 7, 2, 7);
        wedge(RED, 12, -10, -13, 15, 8.5, 3, -9, 8);             // the huge boot
        wedge(DEEP, 13, -12, -14, 16, 12, -9, -13, 15);
        armour(ROSE, -8, -6, 8, 8, 0, 15, 2);
            strut(WHITE, 0.35, -2.8, -1.4, 15.3, 2.8, -1.4, 15.3);   // white outline on the instep
            strut(WHITE, 0.35, 2.8, -1.4, 15.3, 4.8, -4.6, 15.3);
            strut(WHITE, 0.35, 4.8, -4.6, 15.3, -4.8, -4.6, 15.3);
            strut(WHITE, 0.35, -4.8, -4.6, 15.3, -2.8, -1.4, 15.3);
        armour(RED, -6, -12, 14, 6, -5, 24, 2);                  // toe
        for (int side = -1; side <= 1; side += 2) {
            strut(CHAR, 1.3, side * 3, -8, 22, side * 3, -12, 29);   // black claws
            box(DEEP, Math.min(side * 9, side * 15), -12, -6, Math.max(side * 9, side * 15), -5, 8);
            tube(CHAR, 0, 0, -1, -13, Math.min(side * 2.6, side * 7), Math.max(side * 2.6, side * 7), 5.5, 12); // heel wheels
            tube(CHAR, 0, 0, -1, -13, Math.min(side * 2.8, side * 7.4), Math.max(side * 2.8, side * 7.4), 2.2, 8);
            box(AMBER, side * 6 - 0.6, 0, 9, side * 6 + 0.6, 2, 9.6);
        }
        armour(CHAR, -8, -12, -18.5, 8, -2, -13, 1);             // thruster block, three nozzles
        double[][] jets = {{-4.2, -8.8}, {4.2, -8.8}, {0, -4.6}};
        for (double[] j : jets) {
            tube(ORANGE, 2, j[0], j[1], 0, -21, -18.4, 3, 10);
            tube(RUST, 2, j[0], j[1], 0, -21.4, -21, 1.8, 8);
        }
        box(DEEP, -5, -12, -24, 5, -9, -14);
    }

    private static void torso() {
        begin("torso");
        box(CHAR, -10, 46, -10, 10, 56, 9);                      // waist
        wedge(RED, 14, 52, -13, 8, 24, 64, -17, 8);
        wedge(RED, 24, 64, -17, 8, 27, 76, -18, 8);
        wedge(DEEP, 27, 76, -18, 12, 20, 84, -16, 3);
        for (int side = -1; side <= 1; side += 2) {
            // the outer chest plates; the middle of the chest is the two doors over the core
            double lo = Math.min(side * 11, side * 22), hi = Math.max(side * 11, side * 22);
            plate(ROSE, lo, hi, 8, 80, 16, 76, 17.5, 68, 15, 64, 8, 62, 8, 79);
            box(AMBER, side * 17 - 1.4, 66, 16.2, side * 17 + 1.4, 67.2, 17.6);
            box(RED, Math.min(0, side * 11), 74, 8, Math.max(0, side * 11), 80, 14);     // over the hollow
            box(RED, Math.min(0, side * 14), 52, 8, Math.max(0, side * 14), 60, 12);     // under it
            strut(CHAR, 1.6, side * 10, 80, 6, side * 14, 88, 2);        // collar prongs
            armour(DEEP, Math.min(side * 18, side * 26), 54, 2, Math.max(side * 18, side * 26), 66, 14, 2);
            // the thick ribbed orange wires: out from each side under the chest and down into the abdomen
            double[] p0 = d(side * 20, 63, 6), p1 = d(side * 23, 53, 19), p2 = d(side * 14, 50, 19), p3 = d(side * 5, 53, 14);
            wire(2.9, p0, p1, p2, p3);
            for (double t : new double[]{0.3, 0.5, 0.7}) {         // white tipped plugs standing on it
                double u = 1 - t;
                double[] q = new double[3];
                for (int k = 0; k < 3; k++) q[k] = u * u * u * p0[k] + 3 * u * u * t * p1[k] + 3 * u * t * t * p2[k] + t * t * t * p3[k];
                tube(ORANGE, 1, q[0], 0, q[2], q[1] + 1.4, q[1] + 4.2, 1.6, 8);
                tube(WHITE, 1, q[0], 0, q[2], q[1] + 4.2, q[1] + 5.6, 1.3, 8);
            }
            // two yellow cables a side, arching up out of the back and in behind the head
            hose(1.7, d(side * 3.2, 66, -21), d(side * 4.5, 100, -36), d(side * 4, 114, -16), d(side * 3, 92, -10));
            hose(1.7, d(side * 8.2, 68, -19), d(side * 12, 96, -34), d(side * 10, 108, -17), d(side * 7, 90, -10));
            tube(CHAR, 0, 0, 74, 0, Math.min(side * 24, side * 33), Math.max(side * 24, side * 33), 7, 10); // shoulder joint
            // pauldron: a big block on the shoulder
            double in = side * 25, out = side * 46;
            lo = Math.min(in, out);
            hi = Math.max(in, out);
            plate(RED, lo, hi, -13, 74, -13, 90, -6, 94, 8, 93, 15, 83, 14, 74, 6, 71);
            plate(ROSE, lo + 3, hi - 3, -10, 94.2, 6, 93.6, 14, 83.4, 15.6, 83.6, 7.4, 95.4, -10, 95.8);
            box(AMBER, side * 32 - 2, 79, 14.6, side * 32 + 2, 80.4, 15.6);
            box(STRIPE, Math.min(side * 34, side * 43), 86, 12.4, Math.max(side * 34, side * 43), 89.5, 13.8);
            plate(CHAR, Math.min(side * 45, side * 48), Math.max(side * 45, side * 48), -8, 78, -8, 88, 8, 86, 10, 78);
            // the red horn with its white band
            wedgeAt(RED, side * 43, 88, -5, 4.2, side * 48.5, 104, -7, 1.9);
            wedgeAt(WHITE, side * 48.5, 104, -7, 2.0, side * 50, 109, -7.6, 1.3);
            wedgeAt(RED, side * 50, 109, -7.6, 1.3, side * 52, 116, -8.4, 0.15);
        }
        // the hollow in the chest, black, with a red glow round where the core seats
        box(BLACK, -11, 60, 7.6, 11, 74, 8.2);
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3, c = a + Math.PI / 3;
            strut(EYE, 0.5, Math.cos(a) * 6.2, 67 + Math.sin(a) * 6.2, 8.5, Math.cos(c) * 6.2, 67 + Math.sin(c) * 6.2, 8.5);
        }
        // the black faceted abdomen the wires run into
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 6 + i * Math.PI / 3, c = a + Math.PI / 3;
            strut(CHAR, 2.0, Math.cos(a) * 7, 52 + Math.sin(a) * 7, 14, Math.cos(c) * 7, 52 + Math.sin(c) * 7, 14);
        }
        tube(BLACK, 2, 0, 52, 0, 9, 13.6, 6.8, 6);
        tube(DEEP, 2, 0, 52, 0, 13.6, 14.4, 2.2, 4);
        // black spine column down the back
        for (int i = 0; i < 6; i++) {
            double y = 84 - i * 6.4;
            armour(CHAR, -5.5 + i * 0.25, y - 5.6, -24 + i * 0.6, 5.5 - i * 0.25, y, -16, 1);
            box(i % 2 == 0 ? WHITE : AMBER, -2, y - 3.4, -24.4 + i * 0.6, 2, y - 2.4, -23.8 + i * 0.6);
        }
        wedgeAt(RED, 0, 82, -18, 3.4, 0, 98, -24, 0.3);           // dorsal fin
        armour(DEEP, -15, 58, -20, -6, 74, -15, 1);
        armour(DEEP, 6, 58, -20, 15, 74, -15, 1);
    }

    /** A square tapering spike from one point to another. */
    private static void wedgeAt(int mat, double x0, double y0, double z0, double r0, double x1, double y1, double z1, double r1) {
        loft(mat, new float[][]{v(x0 - r0, y0, z0 - r0), v(x0 + r0, y0, z0 - r0), v(x0 + r0, y0, z0 + r0), v(x0 - r0, y0, z0 + r0)},
                new float[][]{v(x1 - r1, y1, z1 - r1), v(x1 + r1, y1, z1 - r1), v(x1 + r1, y1, z1 + r1), v(x1 - r1, y1, z1 + r1)});
    }

    private static void head() {
        begin("head"); // neck joint at y = 82, z = 8
        box(CHAR, -5, 78, 3, 5, 84, 12);
        wedge(RED, 7.5, 82, 0, 13.5, 6.5, 95, 0, 13);
        wedge(ROSE, 6.5, 95, 0, 13, 4, 98, 1, 10);
        // the dark faceted face plate
        loft(CHAR, new float[][]{v(-8.2, 90.5, 13), v(-5.2, 96.8, 13), v(5.2, 96.8, 13), v(8.2, 90.5, 13), v(5.8, 84.2, 13), v(-5.8, 84.2, 13)},
                new float[][]{v(-6.8, 90.5, 17.6), v(-4.3, 95.6, 17.6), v(4.3, 95.6, 17.6), v(6.8, 90.5, 17.6), v(4.8, 85.3, 17.6), v(-4.8, 85.3, 17.6)});
        // ONE eye: a point-down diamond with a white heart, and four slits round it in a cross
        loft(EYE, new float[][]{v(-3.5, 91.8, 17.5), v(0, 93.8, 17.5), v(3.5, 91.8, 17.5), v(0, 87.2, 17.5)},
                new float[][]{v(-3.5, 91.8, 18.1), v(0, 93.8, 18.1), v(3.5, 91.8, 18.1), v(0, 87.2, 18.1)});
        loft(PLAIN, new float[][]{v(-1.9, 91.4, 18), v(0, 92.5, 18), v(1.9, 91.4, 18), v(0, 89, 18)},
                new float[][]{v(-1.9, 91.4, 18.35), v(0, 92.5, 18.35), v(1.9, 91.4, 18.35), v(0, 89, 18.35)});
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                strut(EYE, 0.55, sx * 3.3, 90.4 + sy * 2.3, 17.8, sx * 5.0, 90.4 + sy * 3.9, 17.8);
            }
        }
        // the red block under the face with the peg hanging down its middle
        wedge(RED, 4.8, 78, 12, 19, 6.8, 84.4, 12, 19.6);
        box(DEEP, -5.2, 81.6, 19.2, 5.2, 82.4, 19.9);
        armour(ROSE, -1.3, 73.5, 18.6, 1.3, 83.6, 21.6, 0.5);
        for (int side = -1; side <= 1; side += 2) {
            box(CHAR, side * 3.9 - 0.8, 74.8, 17, side * 3.9 + 0.8, 79, 19);
            // layered plates down each side, hatched in white with amber marks
            box(DEEP, Math.min(side * 7.4, side * 10.4), 91.2, 1, Math.max(side * 7.4, side * 10.4), 96, 12);
            box(RED, Math.min(side * 7.4, side * 11), 85.8, 0, Math.max(side * 7.4, side * 11), 90.6, 13);
            box(DEEP, Math.min(side * 7, side * 10), 80.8, 2, Math.max(side * 7, side * 10), 85.2, 14);
            for (int i = 0; i < 3; i++) strut(WHITE, 0.32, side * 10.6, 92, 4 + i * 2.2, side * 10.6, 95.2, 5.6 + i * 2.2);
            box(AMBER, Math.min(side * 10.8, side * 11.3), 87, 8, Math.max(side * 10.8, side * 11.3), 89.4, 9.2);
            box(AMBER, Math.min(side * 10.8, side * 11.3), 87, 10, Math.max(side * 10.8, side * 11.3), 89.4, 11.2);
            wedgeAt(RED, side * 4.4, 96.5, 8, 1.3, side * 6.2, 101, 3, 0.3);
        }
        tube(WHITE, 1, -11.4, 0, 3, 79, 85, 1.4, 8);                        // the little canister
        tube(CHAR, 1, -11.4, 0, 3, 85, 87, 1.6, 8);
        wedgeAt(RED, 0, 97.4, 9, 1.9, 0, 104, 3.5, 0.3);                    // crest
    }

    /** The tall open cowl the head sits down inside. */
    private static void collar() {
        begin("torso");
        double[][] in = {{-6.5, -10}, {6.5, -10}, {13.5, -3}, {13.5, 9}, {10.5, 15}};
        double[][] out = {{-8.5, -13.5}, {8.5, -13.5}, {17.5, -4.5}, {17.5, 10.5}, {13, 18}};
        double[] top = {106, 106, 103, 95, 87};
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 4; i++) {
                if (i == 0 && side > 0) continue;                          // one back wall
                int a = i, b = i + 1;
                double sa = i == 0 ? 1 : side, sb = side < 0 && i == 0 ? 1 : side;
                wall(RED, in[a], out[a], top[a], sa, in[b], out[b], top[b], sb, 78, 0, 1);
                wall(BLACK, in[a], out[a], top[a], sa, in[b], out[b], top[b], sb, 81, -0.2, 0.06);
                wall(ROSE, in[a], out[a], top[a], sa, in[b], out[b], top[b], sb, -1.6, -0.05, 1.08);
            }
        }
        box(BLACK, -11, 78, -9, 11, 81, 12);
    }

    /**
     * One slab of the cowl. from..to say which part of its thickness it covers (0 inner, 1 outer); a negative
     * floor means a lip that many pixels deep along the top.
     */
    private static void wall(int mat, double[] ia, double[] oa, double ta, double sa, double[] ib, double[] ob,
                             double tb, double sb, double floor, double from, double to) {
        float[][] low = new float[4][], high = new float[4][];
        double[][] ins = {ia, ib, ib, ia}, outs = {oa, ob, ob, oa};
        double[] tops = {ta, tb, tb, ta}, signs = {sa, sb, sb, sa}, mix = {from, from, to, to};
        for (int k = 0; k < 4; k++) {
            double x = (ins[k][0] + (outs[k][0] - ins[k][0]) * mix[k]) * signs[k];
            double z = ins[k][1] + (outs[k][1] - ins[k][1]) * mix[k];
            double y0 = floor < 0 ? tops[k] + floor : floor, y1 = floor < 0 ? tops[k] + 0.7 : tops[k] - (to < 0.5 ? 0.6 : 0);
            low[k] = v(x, y0, z);
            high[k] = v(x * 1.06, y1, z);
        }
        loft(mat, low, high);
    }

    /** The two halves of the chest front, hinged at their outer edges (x = -11 and 11, z = 14). */
    private static void doors() {
        for (int side = -1; side <= 1; side += 2) {
            begin(side < 0 ? "door_r" : "door_l");
            double lo = Math.min(side * 0.25, side * 11), hi = Math.max(side * 0.25, side * 11);
            plate(ROSE, lo, hi, 14, 74, 17.5, 72, 19, 66, 17, 60, 14, 60);
            strut(DEEP, 0.7, side * 2, 73, 18, side * 8, 61.5, 18);
            box(CHAR, lo + 0.6, 61, 13.6, hi - 0.6, 73, 14);                  // the inside face
        }
    }

    private static void core() {
        begin("core"); // centred on the origin
        for (int i = 0; i < 3; i++) tube(i == 0 ? CHAR : i == 1 ? RED : EYE, 2, 0, 0, 0, -2 + i, 2 + i * 1.2, 6.3 - i * 2.1, 6);
        box(HOT, -0.8, -0.8, 4, 0.8, 0.8, 5);
    }

    private static void arms() {
        for (int side = -1; side <= 1; side += 2) {
            String s = side < 0 ? "_r" : "_l";
            begin("upperarm" + s); // shoulder at the origin, 20 long
            box(CHAR, -4, -21, -4, 4, 2, 4);
            wedge(RED, 8, -15, -8, 8, 9, -1, -9, 9);
            armour(ROSE, -6, -13, 7, 6, -3, 10, 1);
            tube(CHAR, 0, 0, -20, 0, -7.4, 7.4, 4.6, 10);
            tube(ORANGE, 0, 0, -20, 0, -5.6, -3.4, 5.4, 10);
            tube(ORANGE, 0, 0, -20, 0, 3.4, 5.6, 5.4, 10);

            begin("forearm" + s); // elbow at the origin, 24 long
            box(CHAR, -5, -24, -5, 5, 2, 5);
            wedge(RED, 11, -22, -10, 11, 8, -4, -7, 8);
            double a = side * 8, b = side * 15;                   // the great slab on the outside
            plate(DEEP, Math.min(a, b), Math.max(a, b), -9, 2, 7, 4, 13, -6, 12, -23, -4, -27, -11, -14);
            plate(RED, Math.min(side * 14, side * 17), Math.max(side * 14, side * 17), -5, -3, 6, -2, 9, -10, 7, -20, -3, -18);
            box(STRIPE, Math.min(side * 16.6, side * 17.6), -19, -2, Math.max(side * 16.6, side * 17.6), -15.5, 5);
            box(AMBER, -2, -8, 8.2, 2, -6.6, 9);
            armour(ROSE, -7, -19, 7, 7, -10, 11, 1.5);

            begin("hand" + s); // wrist at the origin, spins about y
            tube(CHAR, 1, 0, 0, 0, -3, 1, 6.5, 10);
            box(RED, -8, -9, -5, 8, -2, 6);
            box(DEEP, -8.6, -7, -3, 8.6, -3, 4);
            for (int i = 0; i < 3; i++) {                          // three thick segmented fingers
                double x = -7.6 + i * 5.6;
                box(RED, x, -14, 2.4, x + 4, -9, 7.4);
                tube(CHAR, 0, 0, -14.6, 5, x - 0.2, x + 4.2, 2.1, 8);
                box(DEEP, x, -19.5, 0.5, x + 4, -15, 5);
                box(CHAR, x + 0.8, -22, -1.5, x + 3.2, -19, 2.5);
            }
            double t0 = side < 0 ? 8 : -12;                        // thumb
            box(RED, t0, -12, -2, t0 + 4, -5, 4);
            box(CHAR, t0 + 0.6, -17, -0.5, t0 + 3.4, -12, 3);
        }
    }

    private static void launcher() {
        begin("launcher"); // origin in the middle of the tube box, muzzle along +z
        box(BLACK, -11, -17, -12, 11, 17, 34);
        armour(CHAR, -12.4, -10, -4, -11, 12, 24, 0.5);
        armour(CHAR, 11, -10, -4, 12.4, 12, 24, 0.5);
        box(BLACK, -13, -7, 2, -12.2, 7, 18);
        box(BLACK, 12.2, -7, 2, 13, 7, 18);
        box(ORANGE, -11.6, -17.6, 31.5, 11.6, 17.6, 34);            // orange rim behind the face
        box(CHAR, -9, 17, -6, 9, 19, 28);
        armour(ORANGE, -13, -20, 34, 13, 20, 39.5, 1.2);            // orange face plate
        box(ORANGE, -15, -9, 34, 15, 9, 37.5);
        for (int col = -1; col <= 1; col += 2) {                    // eight hexagonal tubes
            for (int row = 0; row < 4; row++) {
                double x = col * 5.8, y = 13.5 - row * 9;
                tube(RUST, 2, x, y, 0, 39, 40.6, 4.1, 6);
                tube(ORANGE, 2, x, y, 0, 40.5, 41, 2.3, 6);
                box(WHITE, x - 0.7, y - 0.3, 41, x + 0.7, y + 0.3, 41.3);
            }
        }
        armour(RED, -12, -15, -28, 12, 20, -12, 0.5);               // rear housing
        box(DEEP, -13, -13, -26, 13, -5, -14);
        tube(RED, 1, 0, 0, -20, 20, 40, 10.5, 9);                   // tall drum on top
        tube(ROSE, 1, 0, 0, -20, 40, 43, 11, 9);
        tube(WHITE, 1, 0, 0, -20, 37.5, 39.6, 10.9, 9);
        tube(BLACK, 1, 0, 0, -20, 43, 43.6, 3.4, 8);
        box(STRIPE, -10.9, 27, -21, -10, 36, -17);
        box(STRIPE, 10, 27, -21, 10.9, 36, -17);
        tube(DEEP, 1, -13, 0, -12, -6, 22, 5.2, 8);                 // side cylinder
        tube(BLACK, 1, -13, 0, -12, 22, 22.6, 2.2, 8);
        tube(WHITE, 1, -13, 0, -12, 3, 4, 5.4, 8);
        box(DEEP, -6, -26, -28, 6, -15, -18);                       // claw foot under the rear
        strut(RED, 1.8, 0, -20, -26, 0, -30, -30);
        strut(RED, 1.8, 0, -20, -20, 0, -30, -16);
        box(CHAR, -4, -23, -10, 4, -17, -2);                        // grip
    }

    private static void missiles() {
        begin("rocket"); // along +z, centred
        tube(METAL, 2, 0, 0, 0, -5, 4, 2.2, 8);
        tube(ORANGE, 2, 0, 0, 0, 4, 6, 2.0, 8);
        tube(RUST, 2, 0, 0, 0, 6, 8, 1.1, 6);
        box(RED, -4, -0.4, -6, 4, 0.4, -2);
        box(RED, -0.4, -4, -6, 0.4, 4, -2);
        tube(HOT, 2, 0, 0, 0, -6, -5, 1.6, 6);

        begin("nuke"); // along +z, centred on the middle of its length so that it tumbles about it
        tube(CHAR, 2, 0, 0, 0, -26, -21, 3.9, 10);                  // tail ring
        tube(BLACK, 2, 0, 0, 0, -26.6, -26, 2.4, 8);
        tube(RUST, 2, 0, 0, 0, -21, -6, 3.6, 10);
        tube(METAL, 2, 0, 0, 0, -6, 6, 3.75, 10);                   // grey band
        tube(RUST, 2, 0, 0, 0, 6, 19, 3.6, 10);
        tube(CHAR, 2, 0, 0, 0, 13, 14.2, 3.75, 10);                 // stripes near the nose
        tube(CHAR, 2, 0, 0, 0, 16.2, 17, 3.75, 10);
        tube(RUST, 2, 0, 0, 0, 19, 22.5, 3.1, 10);
        tube(DEEP, 2, 0, 0, 0, 22.5, 25, 2.3, 10);
        tube(BLACK, 2, 0, 0, 0, 25, 26.4, 1.3, 8);
        for (int side = -1; side <= 1; side += 2) {
            // four big tail fins and two small ones up by the nose
            loft(CHAR, new float[][]{v(side * 3, -0.45, -26), v(side * 9, -0.45, -26), v(side * 9, -0.45, -21), v(side * 3, -0.45, -15)},
                    new float[][]{v(side * 3, 0.45, -26), v(side * 9, 0.45, -26), v(side * 9, 0.45, -21), v(side * 3, 0.45, -15)});
            loft(CHAR, new float[][]{v(-0.45, side * 3, -26), v(-0.45, side * 9, -26), v(-0.45, side * 9, -21), v(-0.45, side * 3, -15)},
                    new float[][]{v(0.45, side * 3, -26), v(0.45, side * 9, -26), v(0.45, side * 9, -21), v(0.45, side * 3, -15)});
            loft(CHAR, new float[][]{v(side * 3, -0.4, 8), v(side * 6, -0.4, 8), v(side * 6, -0.4, 10), v(side * 3, -0.4, 12.5)},
                    new float[][]{v(side * 3, 0.4, 8), v(side * 6, 0.4, 8), v(side * 6, 0.4, 10), v(side * 3, 0.4, 12.5)});
        }
    }
}
