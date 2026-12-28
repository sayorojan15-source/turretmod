package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of the GDA Drop Trooper and its fork-nosed plasma gun in model pixels, one list per jointed part,
 * following the reference picture. +z is forward, its right is -x. No Minecraft types.
 */
public final class TrooperMesh {
    /** Tiles of textures/entity/drop_trooper.png, four to a row. */
    public static final int ORANGE = 0, RUST = 1, YELLOW = 2, WHITE = 3, GREY = 4, DARK = 5, BLACK = 6, RED = 7,
            NUMBER = 8, EMBLEM = 9, FACE = 10, STEEL = 11;

    public static final float THIGH = 7F, SHIN = 7F, NECK = 13F, SHOULDER_X = 7.4F, SHOULDER_Y = 10.2F;
    public static final float UPPER = 5.8F, LOWER = 7.2F;
    /** Where the bolts leave the gun, in its own pixels. */
    public static final float MUZZLE_Y = 1.2F, MUZZLE_Z = 18F;

    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new HashMap<>();
    private static List<Quad> current;

    private TrooperMesh() {}

    public static List<Quad> part(String name) {
        return PARTS.getOrDefault(name, List.of());
    }

    private static void begin(String name) {
        current = PARTS.computeIfAbsent(name, key -> new ArrayList<>());
    }

    /** One face, wound so that it looks away from the given inside point. Corners run from the top left. */
    private static void quad(int mat, float[] in, float[] a, float[] b, float[] c, float[] d) {
        float ux = c[0] - a[0], uy = c[1] - a[1], uz = c[2] - a[2];
        float vx = d[0] - b[0], vy = d[1] - b[1], vz = d[2] - b[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1e-5F) return;
        float out = nx * ((a[0] + b[0] + c[0] + d[0]) / 4 - in[0]) + ny * ((a[1] + b[1] + c[1] + d[1]) / 4 - in[1])
                + nz * ((a[2] + b[2] + c[2] + d[2]) / 4 - in[2]);
        float sign = out < 0 ? -1 : 1;
        float e = 0.5F / 256F, u = (mat % 4) / 4F + e, v = (mat / 4) / 4F + e, w = 0.25F - 2 * e;
        current.add(new Quad(new float[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]},
                new float[]{u, v, u, v + w, u + w, v + w, u + w, v},
                sign * nx / length, sign * ny / length, sign * nz / length, mat == RED));
    }

    private static float[] v(double x, double y, double z) {
        return new float[]{(float) x, (float) y, (float) z};
    }

    /** Eight corners: the bottom four then the top four, each going left-back, right-back, right-front, left-front. */
    private static void solid(int mat, float[][] p) {
        float[] in = new float[3];
        for (float[] q : p) for (int i = 0; i < 3; i++) in[i] += q[i] / 8F;
        quad(mat, in, p[7], p[3], p[2], p[6]); // front
        quad(mat, in, p[5], p[1], p[0], p[4]); // back
        quad(mat, in, p[6], p[2], p[1], p[5]);
        quad(mat, in, p[4], p[0], p[3], p[7]);
        quad(mat, in, p[4], p[7], p[6], p[5]); // top
        quad(mat, in, p[3], p[0], p[1], p[2]);
    }

    private static void box(int mat, double x0, double y0, double z0, double x1, double y1, double z1) {
        taper(mat, y0, x0, x1, z0, z1, y1, x0, x1, z0, z1);
    }

    /** A block whose top and bottom differ. */
    private static void taper(int mat, double y0, double ax0, double ax1, double az0, double az1,
                              double y1, double bx0, double bx1, double bz0, double bz1) {
        solid(mat, new float[][]{v(ax0, y0, az0), v(ax1, y0, az0), v(ax1, y0, az1), v(ax0, y0, az1),
                v(bx0, y1, bz0), v(bx1, y1, bz0), v(bx1, y1, bz1), v(bx0, y1, bz1)});
    }

    /** A block given by its side outline (z, y): bottom back, bottom front, top front, top back. */
    private static void profile(int mat, double half, double z0, double y0, double z1, double y1,
                                double z2, double y2, double z3, double y3) {
        solid(mat, new float[][]{v(-half, y0, z0), v(half, y0, z0), v(half, y1, z1), v(-half, y1, z1),
                v(-half, y3, z3), v(half, y3, z3), v(half, y2, z2), v(-half, y2, z2)});
    }

    /** An eight sided rod between two points. */
    private static void rod(int mat, double r, double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= l;
        dy /= l;
        dz /= l;
        double sx = Math.abs(dy) > 0.9 ? 1 : dz, sy = 0, sz = Math.abs(dy) > 0.9 ? 0 : -dx;
        double s = Math.sqrt(sx * sx + sz * sz);
        sx /= s;
        sz /= s;
        double tx = dy * sz - dz * sy, ty = dz * sx - dx * sz, tz = dx * sy - dy * sx;
        float[] in = v((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), a = v(x0, y0, z0), b = v(x1, y1, z1);
        for (int i = 0; i < 8; i++) {
            double p = i * Math.PI / 4 + Math.PI / 8, q = p + Math.PI / 4;
            float[] o0 = v(Math.cos(p) * sx * r + Math.sin(p) * tx * r, Math.sin(p) * ty * r,
                    Math.cos(p) * sz * r + Math.sin(p) * tz * r);
            float[] o1 = v(Math.cos(q) * sx * r + Math.sin(q) * tx * r, Math.sin(q) * ty * r,
                    Math.cos(q) * sz * r + Math.sin(q) * tz * r);
            float[] a0 = v(a[0] + o0[0], a[1] + o0[1], a[2] + o0[2]), a1 = v(a[0] + o1[0], a[1] + o1[1], a[2] + o1[2]);
            float[] b0 = v(b[0] + o0[0], b[1] + o0[1], b[2] + o0[2]), b1 = v(b[0] + o1[0], b[1] + o1[1], b[2] + o1[2]);
            quad(mat, in, b0, a0, a1, b1);
            quad(mat, in, a, a0, a1, a);
            quad(mat, in, b, b0, b1, b);
        }
    }

    /** A flat four cornered plate facing forward. */
    private static void plate(int mat, double z, double x0, double y0, double x1, double y1, double x2, double y2,
                              double x3, double y3) {
        quad(mat, v((x0 + x2) / 2, (y0 + y2) / 2, z - 1), v(x0, y0, z), v(x1, y1, z), v(x2, y2, z), v(x3, y3, z));
    }

    static {
        legs();
        torso();
        head();
        arms();
        gun();
    }

    private static void legs() {
        begin("thigh"); // from the hip down
        box(BLACK, -1.7, -7.2, -1.7, 1.7, 0.3, 1.7);
        taper(GREY, -5.6, -1.9, 1.9, 0.6, 2.4, -1.4, -2.1, 2.1, 0.6, 2.2);
        begin("shin"); // from the knee down
        box(DARK, -1.6, -5, -1.6, 1.6, 0.2, 1.6);
        taper(WHITE, -5.2, -2.4, 2.4, -1.9, 2.5, 0.6, -1.9, 1.9, 0.4, 2.3);
        box(ORANGE, -1.5, 0.6, 1.4, 1.5, 1.6, 2.6); // knee cap
        taper(BLACK, -7.3, -2.6, 2.6, -2.4, 3.8, -5.2, -2.3, 2.3, -2.1, 2.6); // boot
        box(STEEL, -2.2, -6.6, 3.2, 2.2, -5.8, 3.9);
    }

    private static void torso() {
        begin("torso"); // from the hips up
        box(BLACK, -4.4, -1.2, -2.6, 4.4, 2.2, 2.6); // pelvis
        taper(DARK, -3.8, -1.7, 1.7, 1.8, 3.4, 0.6, -2.9, 2.9, 2, 3.7);
        plate(EMBLEM, 3.75, -1.7, 0.2, -1.5, -3, 1.5, -3, 1.7, 0.2); // the triangle badge
        box(RED, -0.5, 1, 2.6, 0.5, 1.9, 3.2);
        box(BLACK, -3.6, 2.2, -2.4, 3.6, 5.2, 2.4); // waist
        rod(DARK, 0.6, -2.4, 1.5, 2.6, -3.4, 5.6, 3);
        rod(DARK, 0.6, 2.4, 1.5, 2.6, 3.4, 5.6, 3);
        taper(WHITE, 5, -5, 5, -3, 3.4, 8, -6.4, 6.4, -3.6, 4.4); // chest
        taper(WHITE, 8, -6.4, 6.4, -3.6, 4.4, 12.6, -5.2, 5.2, -3, 3.4);
        box(DARK, 0.6, 6.6, 4.1, 2, 8.8, 4.7); // the lamp on the chest
        box(RED, 0.95, 7.3, 4.6, 1.65, 8, 4.95);
        box(RED, -4.9, 5.6, 3.3, -4.1, 6.4, 3.9);
        box(DARK, -3.9, 12.4, -3, 3.9, 13.4, 3.2); // collar
        box(GREY, -4, 4.4, -5.6, 4, 11.8, -3.4); // power pack
        box(DARK, -3, 5.2, -6.4, -0.8, 10.8, -5.4);
        box(DARK, 0.8, 5.2, -6.4, 3, 10.8, -5.4);

        // its right shoulder: a squared rust-orange pod stamped 03, on a yellow band
        taper(ORANGE, 10.6, -11.8, -5.8, -3.2, 3.2, 15.2, -11.2, -6.2, -3.2, 3.2);
        box(RUST, -12.2, 10.8, -2.8, -11.2, 13.6, 2.8);
        box(BLACK, -12.4, 12.2, -2.2, -12.1, 13, 2.2);
        plate(NUMBER, 3.3, -10.6, 14.6, -10.6, 11.6, -6.8, 11.6, -6.8, 14.6);
        box(YELLOW, -11.9, 9.5, -3.3, -5.8, 10.7, 3.3);
        box(BLACK, -11.2, 8.6, -2.8, -6, 9.6, 2.8);

        // its left shoulder: a slab canted up and outwards with a lug at each end
        solid(ORANGE, new float[][]{v(5.8, 10.6, -3.2), v(11.6, 9.4, -3.2), v(11.6, 9.4, 3.2), v(5.8, 10.6, 3.2),
                v(6.4, 14.4, -3.2), v(12.4, 12.8, -3.2), v(12.4, 12.8, 3.2), v(6.4, 14.4, 3.2)});
        solid(BLACK, new float[][]{v(7.4, 14.25, -2.2), v(11.4, 13.2, -2.2), v(11.4, 13.2, 2.2), v(7.4, 14.25, 2.2),
                v(7.5, 14.6, -2.2), v(11.5, 13.55, -2.2), v(11.5, 13.55, 2.2), v(7.5, 14.6, 2.2)});
        box(RUST, 10.6, 12.6, 2.4, 12.8, 14, 3.8);
        box(RUST, 10.6, 12.6, -3.8, 12.8, 14, -2.4);
        solid(YELLOW, new float[][]{v(5.8, 9.5, -3.3), v(11.7, 8.3, -3.3), v(11.7, 8.3, 3.3), v(5.8, 9.5, 3.3),
                v(5.8, 10.7, -3.3), v(11.7, 9.5, -3.3), v(11.7, 9.5, 3.3), v(5.8, 10.7, 3.3)});
        box(BLACK, 6, 8, -2.8, 10.6, 9.4, 2.8);
    }

    private static void head() {
        begin("head"); // from the collar up, inside an open black hood
        box(BLACK, -5, -0.6, -3.2, -3.8, 6.6, 2.2);
        box(BLACK, 3.8, -0.6, -3.2, 5, 6.6, 2.2);
        taper(BLACK, 6.6, -5, 5, -3.2, 2.2, 8, -3.8, 3.8, -3, 2);
        box(DARK, -4, -0.6, -3.6, 4, 6.8, -2.6);
        box(DARK, -4.4, -0.8, 1.4, 4.4, 0.3, 3.2); // chin rim
        taper(BLACK, 0.2, -2.9, 2.9, -2.6, 2.8, 4.4, -3.3, 3.3, -2.6, 3.2); // helmet
        taper(BLACK, 4.4, -3.3, 3.3, -2.6, 3.2, 6.4, -2.2, 2.2, -2, 2);
        plate(FACE, 3.35, -2.6, 4.4, -1.6, 1.2, 1.6, 1.2, 2.6, 4.4);
        plate(RED, 3.45, -2.5, 4.2, -2.1, 2.7, -0.55, 2.55, -0.75, 3.5); // eyes, drawn down towards the middle
        plate(RED, 3.45, 0.75, 3.5, 0.55, 2.55, 2.1, 2.7, 2.5, 4.2);
        taper(GREY, 0.6, -0.3, 0.3, 3, 3.6, 4.4, -0.65, 0.65, 3, 3.75); // nose ridge
        box(DARK, -4.4, 7.6, -1.4, -1.6, 9.6, 1.4); // twin lamps on the corner of the hood
        box(RED, -4, 8.2, 1.35, -3.1, 9, 1.7);
        box(RED, -2.8, 8.2, 1.35, -1.9, 9, 1.7);
    }

    private static void arms() {
        for (String side : new String[]{"_l", "_r"}) {
            begin("uparm" + side); // hangs from the shoulder
            box(BLACK, -1.7, -6.2, -1.7, 1.7, 0.6, 1.7);
            box(GREY, -1.9, -3.2, -1.9, 1.9, -1.8, 1.9);
            begin("forearm" + side); // hangs from the elbow, hand and all
            box(BLACK, -1.6, -1, -1.6, 1.6, 0.8, 1.6);
            taper(WHITE, -5.9, -2.9, 2.9, -2.9, 2.9, -0.5, -2.3, 2.3, -2.3, 2.3);
            box(DARK, -3.05, -5.3, -3.05, 3.05, -4.5, 3.05);
            box(BLACK, -0.75, -3.9, 2.4, 0.75, -1.2, 3.05); // the slot in the gauntlet
            box(BLACK, -0.75, -3.9, -3.05, 0.75, -1.2, -2.4);
            box(BLACK, -1.6, -8, -1.5, 1.6, -5.9, 1.5); // hand
            box(DARK, -1.7, -7.6, -1.6, 1.7, -7, 1.6);
        }
    }

    private static void gun() {
        begin("gun"); // origin at the trigger hand
        box(BLACK, -1.7, -0.8, -3, 1.7, 3.6, 4);
        box(DARK, -1.9, 2, -2, 1.9, 2.8, 3);
        box(BLACK, -0.8, -3.4, -1, 0.8, -0.6, 1); // grip
        box(BLACK, 0.2, -2.8, 3.8, 2, -1.4, 5.8); // fore grip
        rod(BLACK, 2.3, 0, 0.2, -1.5, 0, -2.6, -8.5); // the fat canister slung under the back
        rod(YELLOW, 2.45, 0, -0.1, -2.6, 0, -0.45, -3.7);
        rod(DARK, 1.8, 0, -2.6, -8.5, 0, -2.9, -9.4);
        // the yellow fork: a shared root and two long jaws
        profile(YELLOW, 2.3, 3, -2.4, 8.6, -2.4, 9.4, 5, 4.6, 5);
        profile(YELLOW, 2.2, 8.6, 2.6, 16.4, 2.6, 17.6, 5, 9.4, 5); // upper jaw
        profile(YELLOW, 2.1, 16.4, 2.6, 19.8, 1.4, 20.6, 3.2, 17.6, 5);
        profile(BLACK, 1.7, 9, 1.6, 13, 1.6, 13, 2.7, 9, 2.7); // the stepped dark inner edge
        profile(BLACK, 1.7, 13, 1, 18.6, 1, 18, 2.7, 13, 2.7);
        profile(YELLOW, 2.2, 8, -2.4, 15.8, -2.4, 16.6, 0.2, 8.6, 0.2); // lower jaw
        box(BLACK, -1.5, 0.2, 8.6, 1.5, 0.8, 14.5);
        for (double[] rivet : new double[][]{{5.4, 0.6}, {6, -1.4}, {14.6, -1.2}, {16, 3.8}}) {
            box(BLACK, -2.45, rivet[1] - 0.45, rivet[0] - 0.45, 2.45, rivet[1] + 0.45, rivet[0] + 0.45);
        }
        rod(BLACK, 1.1, 0, -3.4, 7, 0, -3.4, 17.6); // the under barrel with its red lens
        rod(DARK, 1.35, 0, -3.4, 12, 0, -3.4, 13.4);
        box(BLACK, -0.6, -3, 9, 0.6, -2.2, 14);
        rod(RED, 0.85, 0, -3.4, 17.6, 0, -3.4, 18.4);
        box(RED, -2.4, 0.2, -0.4, 2.4, 0.9, 0.3);
    }
}
