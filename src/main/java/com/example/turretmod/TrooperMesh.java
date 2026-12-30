package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of the GDA Drop Trooper and its angular pale-yellow blaster in model pixels, one list per jointed
 * part, following the showcase video. +z is forward, its right is -x. No Minecraft types.
 */
public final class TrooperMesh {
    /** Tiles of textures/entity/drop_trooper.png, four to a row. */
    public static final int ORANGE = 0, RUST = 1, YELLOW = 2, WHITE = 3, GREY = 4, DARK = 5, BLACK = 6, RED = 7,
            NUMBER = 8, EMBLEM = 9, FACE = 10, PALE = 11;

    public static final float THIGH = 7F, SHIN = 7F, NECK = 12.6F, SHOULDER_X = 7.8F, SHOULDER_Y = 9.4F;
    public static final float UPPER = 5.8F, LOWER = 7.2F, ANKLE = 2.4F;
    /** Where the bolts leave the gun, in its own pixels. */
    public static final float MUZZLE_Y = -4.2F, MUZZLE_Z = 13.2F;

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
        box(BLACK, -1.9, -7.2, -1.9, 1.9, 0.3, 1.9);
        taper(WHITE, -6, -2.6, 2.6, -1.2, 2.8, -1.2, -2.3, 2.3, -1, 2.5);
        box(DARK, -2.8, -4.6, -1, 2.8, -3.6, 1.6);
        begin("shin"); // from the knee down to the ankle
        rod(BLACK, 1.9, -2.9, 0, 0.6, 2.9, 0, 0.6); // the round black knee joint
        box(BLACK, -1.7, -7, -1.7, 1.7, 0, 1.7);
        taper(WHITE, -7, -2.9, 2.9, -2.4, 3.0, -1.4, -2.4, 2.4, -1.8, 2.4);
        box(DARK, -3.3, -3.4, -2.3, 3.3, 0.8, 3.6); // the big navy knee guard with its triangle
        plate(EMBLEM, 3.65, -1.7, 0.2, -1.7, -2.6, 1.7, -2.6, 1.7, 0.2);
        box(RED, -0.6, -6.6, 2.9, 0.6, -5.8, 3.3);
        box(RED, -0.6, -4.9, 2.7, 0.6, -4.1, 3.2);
        begin("boot"); // from the ankle down, kept flat on the ground
        taper(DARK, -0.8, -2.8, 2.8, -2.6, 3.0, 0.6, -2.4, 2.4, -2.2, 2.4);
        taper(BLACK, -2.4, -3.2, 3.2, -3.0, 4.4, -0.8, -3.0, 3.0, -2.8, 3.4);
        box(RED, -0.7, -1.7, 3.9, 0.7, -1.0, 4.3);
        box(WHITE, -3.3, -2.0, -1.4, 3.3, -1.3, 1.8);
    }

    private static void torso() {
        begin("torso"); // from the hips up
        box(BLACK, -4.6, -1.4, -2.8, 4.6, 2.2, 2.8); // pelvis
        taper(DARK, -3.0, -2.0, 2.0, 1.6, 3.3, 0.8, -3.0, 3.0, 2.0, 3.7);
        box(RED, -0.6, -0.8, 3.2, 0.6, 0.1, 3.6);
        box(BLACK, -4.0, 2.0, -2.8, 4.0, 4.8, 3.0); // waist
        box(YELLOW, -4.3, 2.4, -3.0, 4.3, 3.4, 3.2);
        taper(WHITE, 4.6, -4.8, 4.8, -3.2, 4.0, 8.2, -6.2, 6.2, -3.6, 5.4); // the chest plate
        taper(WHITE, 8.2, -6.2, 6.2, -3.6, 5.4, 11.6, -5.2, 5.2, -3.2, 3.6);
        box(DARK, -2.4, 5.2, 4.2, 2.4, 7.6, 5.2);
        box(RED, -0.6, 6.0, 5.1, 0.6, 6.8, 5.5);
        box(BLACK, -5.4, 5.0, 3.0, -3.6, 6.4, 4.6);
        box(BLACK, 3.6, 5.0, 3.0, 5.4, 6.4, 4.6);
        box(BLACK, -4.2, 11.4, -3.4, 4.2, 13.0, 3.4); // collar
        box(BLACK, -5.0, 2.8, -6.6, 5.0, 12.0, -3.4); // backpack
        box(DARK, -3.8, 4.0, -7.6, 3.8, 10.6, -6.4);
        box(YELLOW, -5.2, 8.6, -6.8, 5.2, 9.8, -3.6);
        box(RED, -1.4, 5.4, -7.9, -0.4, 6.4, -7.5);
        box(RED, 0.4, 5.4, -7.9, 1.4, 6.4, -7.5);
        collar();
        pods();
    }

    /** Its right shoulder is a squared pod stamped 03; its left a slab canted up and out with a rail along it. */
    private static void pods() {
        side(ORANGE, -1, 6.4, 13.0, 8.6, -4.8, 3.4, 15.8, -6.2, 2.2);
        side(YELLOW, -1, 6.2, 13.25, 9.9, -5.1, 3.45, 11.3, -5.4, 3.3);
        side(BLACK, -1, 6.3, 13.15, 9.1, -4.95, 3.5, 9.9, -5.1, 3.45);
        side(RUST, -1, 13.0, 13.9, 11.8, -4.6, 2.2, 14.8, -5.2, 1.8);
        plate(NUMBER, 3.45, -12.2, 14.8, -12.2, 11.6, -7.2, 11.6, -7.2, 14.8);

        solid(ORANGE, new float[][]{v(6.2, 11.2, -4.6), v(11.4, 7.4, -4.6), v(11.4, 7.4, 3.2), v(6.2, 11.2, 3.2),
                v(8.8, 16.2, -5.4), v(14.4, 11.8, -5.4), v(14.4, 11.8, 2.6), v(8.8, 16.2, 2.6)});
        solid(BLACK, new float[][]{v(10.6, 15.1, -4.0), v(11.6, 14.35, -4.0), v(11.6, 14.35, 2.0), v(10.6, 15.1, 2.0),
                v(11.1, 15.75, -4.0), v(12.1, 15.0, -4.0), v(12.1, 15.0, 2.0), v(11.1, 15.75, 2.0)});
        solid(YELLOW, new float[][]{v(6.0, 11.0, -4.9), v(11.6, 7.0, -4.9), v(11.6, 7.0, 3.5), v(6.0, 11.0, 3.5),
                v(6.8, 12.4, -4.9), v(12.4, 8.4, -4.9), v(12.4, 8.4, 3.5), v(6.8, 12.4, 3.5)});
    }

    /** A block on one side of the body whose top is shifted against its bottom. */
    private static void side(int mat, int side, double in, double out, double y0, double az0, double az1,
                             double y1, double bz0, double bz1) {
        double a = side < 0 ? -out : in, b = side < 0 ? -in : out;
        taper(mat, y0, a, b, az0, az1, y1, a, b, bz0, bz1);
    }

    private static void head() {
        begin("head"); // his own head, small and black, well inside the collar
        box(BLACK, -2.2, -1.2, -2.2, 2.2, 0.6, 2.2); // neck
        column(0.2, 3.7, 3.2, 1.2, 6.9, 3.7, 3.2, 1.2);
        column(6.9, 3.7, 3.2, 1.2, 8.2, 2.5, 2.1, 0.9);
        plate(FACE, 3.28, -3.2, 7.2, -3.2, 0.5, 3.2, 0.5, 3.2, 7.2); // the skull design on the front
        // two glowing eyes, slanting down towards the nose
        plate(RED, 3.4, -2.9, 5.15, -2.45, 3.05, -0.8, 3.05, -0.65, 4.55);
        plate(RED, 3.4, 0.65, 4.55, 0.8, 3.05, 2.45, 3.05, 2.9, 5.15);
    }

    /** A block with its upright edges cut off, from one height and size to another. */
    private static void column(double y0, double x0, double z0, double c0, double y1, double x1, double z1, double c1) {
        float[][] low = ring(y0, x0, z0, c0), high = ring(y1, x1, z1, c1);
        float[] in = v(0, (y0 + y1) / 2, 0), top = v(0, y1, 0), bottom = v(0, y0, 0);
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            quad(BLACK, in, high[i], low[i], low[j], high[j]);
            quad(BLACK, in, top, high[i], high[j], top);
            quad(BLACK, in, bottom, low[j], low[i], bottom);
        }
    }

    private static float[][] ring(double y, double x, double z, double c) {
        return new float[][]{v(-x + c, y, z), v(x - c, y, z), v(x, y, z - c), v(x, y, -z + c),
                v(x - c, y, -z), v(-x + c, y, -z), v(-x, y, -z + c), v(-x, y, z - c)};
    }

    /** The high black collar standing open round the head, arched over behind it, with its lamp box on one corner. */
    private static void collar() {
        for (int side = -1; side <= 1; side += 2) {
            side(BLACK, side, 4.3, 6.4, 11.4, -4.0, 3.0, 19.6, -4.0, 1.8);
            solid(BLACK, side > 0
                    ? new float[][]{v(4.3, 19.6, -4), v(6.4, 19.6, -4), v(6.4, 19.6, 1.8), v(4.3, 19.6, 1.8),
                            v(2.6, 21.2, -4), v(4.4, 22.0, -4), v(4.4, 22.0, 0.6), v(2.6, 21.2, 0.6)}
                    : new float[][]{v(-6.4, 19.6, -4), v(-4.3, 19.6, -4), v(-4.3, 19.6, 1.8), v(-6.4, 19.6, 1.8),
                            v(-4.4, 22.0, -4), v(-2.6, 21.2, -4), v(-2.6, 21.2, 0.6), v(-4.4, 22.0, 0.6)});
            side(DARK, side, 4.0, 5.2, 11.4, 2.4, 3.9, 14.6, 2.0, 3.3); // the rim at the throat
        }
        box(BLACK, -4.4, 20.2, -4.0, 4.4, 22.0, -1.2);
        box(BLACK, -4.6, 11.4, -4.6, 4.6, 20.4, -3.8);
        box(BLACK, -4.4, 11.4, 2.4, 4.4, 12.6, 4.0);
        box(DARK, -7.0, 20.4, -2.6, -2.8, 23.0, 0.8); // the lamp box
        box(RED, -6.5, 21.1, 0.8, -5.1, 22.3, 1.2);
        box(RED, -4.7, 21.1, 0.8, -3.3, 22.3, 1.2);
    }

    private static void arms() {
        for (String side : new String[]{"_l", "_r"}) {
            begin("uparm" + side); // hangs from the shoulder
            box(BLACK, -1.8, -6.2, -1.8, 1.8, 0.6, 1.8);
            box(WHITE, -2.7, -6.0, -2.6, 2.7, -1.2, 2.6);
            box(DARK, -2.85, -2.2, -2.75, 2.85, -1.2, 2.75);
            for (int s = -1; s <= 1; s += 2) {
                box(BLACK, s * 2.75 - 0.15, -5.2, -1.7, s * 2.75 + 0.15, -2.6, -0.5);
                box(BLACK, s * 2.75 - 0.15, -5.2, 0.5, s * 2.75 + 0.15, -2.6, 1.7);
            }
            begin("forearm" + side); // hangs from the elbow, hand and all
            box(BLACK, -1.6, -1, -1.6, 1.6, 0.8, 1.6);
            taper(WHITE, -5.6, -2.4, 2.4, -2.4, 2.4, -0.8, -2.0, 2.0, -2.0, 2.0);
            box(DARK, -2.55, -5.6, -2.55, 2.55, -4.7, 2.55);
            box(BLACK, -1.7, -8, -1.6, 1.7, -5.6, 1.6); // hand
        }
    }

    /**
     * The blaster, traced off the reference picture: a thin gold frame open like a C, black stepped teeth inside
     * its gap, a black receiver and drum at the back and a red lensed barrel slung under the lower prong.
     * The numbers are points on that picture.
     */
    private static void gun() {
        begin("gun"); // origin at the trigger hand
        // upper prong and its angled nose
        traced(PALE, 1.1, 490, 232, 700, 260, 700, 425, 476, 388);
        traced(PALE, 1.1, 700, 260, 900, 286, 900, 395, 700, 425);
        traced(PALE, 1.1, 900, 286, 945, 292, 965, 362, 900, 395);
        traced(PALE, 1.1, 945, 292, 1055, 420, 965, 362, 965, 362);
        // the spine joining the two
        traced(PALE, 1.1, 376, 322, 490, 232, 480, 440, 300, 505);
        // lower prong, stepped along its underside, square at the end
        traced(PALE, 1.1, 300, 505, 480, 440, 470, 600, 310, 555);
        traced(PALE, 1.1, 480, 440, 610, 492, 590, 620, 470, 600);
        traced(PALE, 1.1, 610, 492, 830, 546, 830, 662, 590, 620);
        traced(PALE, 1.1, 392, 540, 500, 590, 492, 646, 396, 636); // the little block under it
        // the black teeth lining the top of the gap, which stays open
        traced(BLACK, 0.8, 478, 386, 700, 423, 700, 455, 520, 428);
        traced(BLACK, 0.8, 700, 423, 762, 390, 830, 488, 700, 455);
        traced(BLACK, 0.8, 762, 390, 900, 393, 900, 452, 830, 488);
        traced(BLACK, 0.8, 900, 393, 965, 360, 992, 472, 900, 452);
        traced(BLACK, 0.8, 965, 360, 1052, 418, 992, 472, 992, 472);
        // receiver, stepped, behind the gold
        traced(BLACK, 1.45, 300, 265, 462, 225, 440, 320, 280, 370);
        traced(BLACK, 1.45, 225, 330, 385, 315, 345, 470, 200, 420);
        traced(BLACK, 1.45, 240, 415, 345, 440, 330, 540, 250, 520);
        traced(DARK, 1.6, 300, 300, 380, 300, 372, 345, 292, 345);
        // the fat drum hanging off the back
        tube(BLACK, 1.75, 345, 500, 90, 650);
        tube(DARK, 1.9, 250, 556, 215, 576);
        tube(DARK, 1.5, 90, 650, 68, 663);
        // front barrel under the lower prong, on its bracket, with the red lens
        traced(BLACK, 0.8, 832, 585, 916, 600, 916, 700, 832, 672);
        tube(BLACK, 0.75, 635, 668, 730, 690);
        tube(BLACK, 0.95, 720, 688, 885, 728);
        tube(RED, 0.8, 885, 728, 912, 735);
        // the screws, and the little red light by the grip
        for (int[] screw : new int[][]{{885, 385}, {447, 437}, {462, 575}, {795, 565}}) {
            traced(BLACK, 1.22, screw[0] - 13, screw[1] - 13, screw[0] + 13, screw[1] - 13, screw[0] + 13,
                    screw[1] + 13, screw[0] - 13, screw[1] + 13);
        }
        traced(RED, 1.65, 318, 405, 340, 405, 340, 427, 318, 427);
    }

    /** A point of the reference picture as height and forward distance, with the picture's downward tilt taken out. */
    private static double[] spot(double px, double py) {
        double z = (px - 340) * 0.022, y = (470 - py) * 0.022, c = Math.cos(0.13), s = Math.sin(0.13);
        return new double[]{z * s + y * c, z * c - y * s};
    }

    /** A flat plate of this half thickness with the outline of four points on the picture. */
    private static void traced(int mat, double half, double... points) {
        float[][] left = new float[4][], right = new float[4][];
        for (int i = 0; i < 4; i++) {
            double[] at = spot(points[i * 2], points[i * 2 + 1]);
            left[i] = v(-half, at[0], at[1]);
            right[i] = v(half, at[0], at[1]);
        }
        solid(mat, new float[][]{left[0], right[0], right[1], left[1], left[3], right[3], right[2], left[2]});
    }

    private static void tube(int mat, double radius, double x0, double y0, double x1, double y1) {
        double[] a = spot(x0, y0), b = spot(x1, y1);
        rod(mat, radius, 0, a[0], a[1], 0, b[0], b[1]);
    }
}
