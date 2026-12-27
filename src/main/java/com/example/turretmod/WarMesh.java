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
        beacon();
    }

    private static void pelvis() {
        begin("pelvis");
        box(METAL, -10, 43, -8, 10, 53, 7);
        box(DARK, -7, 39, -6, 7, 45, 6);
        tube(STEEL, 0, 0, 48, 0, -15, 15, 4, 10);
        // the long pointed skirt plate
        loft(OLIVE, new float[][]{v(-8.5, 54, 8), v(8.5, 54, 8), v(8.5, 54, 12), v(-8.5, 54, 12)},
                new float[][]{v(-6, 36, 11), v(6, 36, 11), v(6, 36, 14.5), v(-6, 36, 14.5)});
        loft(OLIVE, new float[][]{v(-6, 36, 11), v(6, 36, 11), v(6, 36, 14.5), v(-6, 36, 14.5)},
                new float[][]{v(-0.5, 23, 13), v(0.5, 23, 13), v(0.5, 23, 14.5), v(-0.5, 23, 14.5)});
        box(DARK, -7, 40, -11, 7, 52, -8);
    }

    private static void legs() {
        for (int side = -1; side <= 1; side += 2) {
            begin(side < 0 ? "thigh_r" : "thigh_l");
            box(METAL, -4, -23, -4, 4, 3, 4);
            // one big wedge of armour, widest towards the knee, carrying the star
            wedge(OLIVE, 6, -19, -5, 9.5, 7.5, 3, -6, 6);
            box(DARK, -6.4, -21, -5.4, 6.4, -19, 8);
            tube(GREY, 0, 0, 0, -1, side < 0 ? -10.5 : 6.5, side < 0 ? -6.5 : 10.5, 5.4, 14);
            tube(METAL, 0, 0, 0, -1, side < 0 ? -11 : 10.5, side < 0 ? -10.5 : 11, 3, 10);
            wedge(STAR, 5.8, -15.5, 8, 9.1, 5.8, -3.9, 6, 7.2);
            box(OLIVE, side < 0 ? -9.5 : 6.5, -13, -4, side < 0 ? -6.5 : 9.5, 2, 4);
        }
        begin("shin");
        tube(GREY, 0, 0, 0, 1, -7.5, 7.5, 5.2, 10);   // knee roller
        tube(STEEL, 0, 0, 0, 1, -8.4, 8.4, 2, 8);
        box(METAL, -3.5, -22, -3.5, 3.5, -1, 3);
        // the big waisted knee armour
        wedge(GREY, 7, -10, 2, 9, 8, -4.5, 2, 9.5);
        box(GREY, -4.6, -14, 2, 4.6, -10, 8.4);
        wedge(GREY, 7.5, -20, 1, 9, 6.6, -14, 2, 8.6);
        box(BLACK, -6.6, -14, 3, -4.6, -10, 7);
        box(BLACK, 4.6, -14, 3, 6.6, -10, 7);
        box(WHITE, -4, -8, 9.2, 4, -6, 10);
        wedge(OLIVE, 4.6, -22, -7, -2, 5.4, -8, -7.5, -2);  // calf
        tube(BLACK, 1, -3.8, 0, -4, -23, -7, 1.5, 6);
        tube(BLACK, 1, 3.8, 0, -4, -23, -7, 1.5, 6);
        tube(STEEL, 0, 0, -23, 0, -6, 6, 3, 8);

        begin("foot"); // sole at y = -7
        box(METAL, -5, -4, -5, 5, 1.5, 4);
        tube(GREY, 0, 0, -1, -1, -6.8, 6.8, 3.6, 12);           // ankle pins
        tube(STEEL, 0, 0, -1, -1, -7.2, 7.2, 1.6, 8);
        for (int side = -1; side <= 1; side += 2) { // two long grey toes, split apart
            double a = side < 0 ? -8.6 : 2.4, b = side < 0 ? -2.4 : 8.6;
            plate(GREY, a, b, 2, -3, 9, -3, 18, -5, 18, -7, 2, -7);
            box(DARK, a + 0.7, -7, 18, b - 0.7, -5.4, 19);
            strut(GREY, 0.85, side * 6.4, -3, 10, side * 6.4, 6, 3);   // the loop guard over the cap
            strut(GREY, 0.85, side * 6.4, 6, 3, side * 6.4, -2, -6);
        }
        // white cap over the instep, with its blue tab
        plate(WHITE, -5.4, 5.4, -1, 1, 3, 5.6, 8, 4, 13, -3, 1, -3);
        box(BLUE, -2, 3.6, 7.6, 2, 4.8, 9);
        strut(GREY, 0.85, -6.4, 6, 3, 6.4, 6, 3);
        box(GREY, -4.5, -7, -12, 4.5, -3, -4);                   // heel
        box(DARK, -5, -7, -5, 5, -4, 4);
    }

    private static void torso() {
        begin("torso");
        tube(STEEL, 1, 0, 0, -1, 49, 57, 9, 12);
        wedge(OLIVE, 12, 55, -13, 9, 19, 64, -15, 11);
        box(OLIVE, -19, 64, -15, 19, 74, 9);
        wedge(OLIVE, 19, 74, -15, 9, 13, 80, -12, 4);
        // cockpit: a long white head sloping down and forward between two olive cheeks
        plate(WHITE, -9.5, 9.5, 0, 62, 0, 83, 8, 82, 26, 67, 25, 58, 19, 56, 11, 61);
        plate(GLASS, -5, 5, 8.6, 82.4, 22, 71.2, 21.3, 70.4, 7.9, 81.6);      // window on the slope
        strut(GREY, 0.6, -5.8, 82.6, 8.4, 5.8, 82.6, 8.4);
        strut(GREY, 0.8, -10.2, 70.6, 22.4, 10.2, 70.6, 22.4);                // bar across the brow
        box(BLACK, -3.4, 59, 24.6, 3.4, 68, 26.3);                            // dark strip down the face
        for (int side = -1; side <= 1; side += 2) {
            strut(GREY, 0.6, side * 5.8, 82.6, 8.4, side * 5.8, 70.8, 22.6);  // window frame
            strut(GREY, 0.8, side * 2.8, 70, 25.6, side * 5.4, 63, 27);       // chevrons framing the face
            strut(GREY, 0.8, side * 5.4, 63, 27, side * 3.4, 56, 24.5);
            box(BLUE, side * 4.6 - 0.8, 57.5, 25.2, side * 4.6 + 0.8, 61.5, 26.4);
            double in = side * 9.5, out = side * 14.5, lo = Math.min(in, out), hi = Math.max(in, out);
            plate(OLIVE, lo, hi, -11, 66, -11, 82, -1, 85, 9, 79, 13, 69, 7, 62, -5, 62);
            double face = side * 14.5, proud = side * 15.3;                  // the dark side window with its cross
            plate(BLACK, Math.min(face, proud), Math.max(face, proud), 7, 74, 1, 79, -5, 78, -5.5, 68.5, 3, 66);
            strut(GREY, 0.35, side * 15.4, 78, -4.5, side * 15.4, 68.5, 4);
            strut(GREY, 0.35, side * 15.4, 69, -5, side * 15.4, 76, 5);
            // the grey frame running round the top of the head
            strut(GREY, 0.85, side * 11, 85.4, -1, side * 11, 80, 9);
            strut(GREY, 0.85, side * 11, 80, 9, side * 10.4, 69, 27);
            strut(GREY, 0.85, side * 10.4, 69, 27, side * 10, 57, 26);
            strut(GREY, 0.85, side * 10, 57, 26, side * 10, 56, 17);
            // white side boxes with slit lamps
            double a = side < 0 ? -13 : 9.5, b = side < 0 ? -9.5 : 13;
            plate(WHITE, a, b, 9, 60, 11, 70, 17, 69, 23, 65, 23, 60, 17, 57.5);
            box(BLACK, side * 11.3 - 1.2, 61.5, 22.6, side * 11.3 + 1.2, 66.5, 23.5);
            box(LAMP, side * 11.3 - 0.45, 62.2, 23.3, side * 11.3 + 0.45, 65.8, 23.9);
            // shoulder joint, pauldron and hub
            tube(GREY, 0, 0, 69, -1, side < 0 ? -25 : 14, side < 0 ? -14 : 25, 6, 10);
            in = side * 21.0;
            out = side * 34.0;
            lo = Math.min(in, out);
            hi = Math.max(in, out);
            plate(OLIVE, lo, hi, -10, 66, -10, 77, 7, 77, 12, 70, 12, 64, 5, 62);
            plate(STRIPE, lo + 1.5, hi - 1.5, 7.3, 77.3, 12.4, 70.2, 13, 70.7, 7.9, 77.8);
            tube(GREY, 0, 0, 69, -1, side < 0 ? -36.5 : 34, side < 0 ? -34 : 36.5, 5, 10);
        }
        // the ammunition box behind the head
        box(WHITE, -7.5, 76, -16, 7.5, 86, -6);
        box(GREY, -5.5, 77.5, -17, 5.5, 84.5, -16);
        strut(BLACK, 0.45, -5, 78, -17.2, 5, 84, -17.2);
        strut(BLACK, 0.45, -5, 84, -17.2, 5, 78, -17.2);
        box(METAL, -5, 86, -14.5, 5, 87, -8);
        box(DARK, -13, 58, -23, 13, 76, -15);
        box(VENT, -10, 61, -24, 10, 72, -23);
        for (int side = -1; side <= 1; side += 2) {
            tube(METAL, 1, side * 15, 0, -19, 62, 80, 2.8, 8);
            tube(BLACK, 1, side * 15, 0, -19, 80, 81, 2, 8);
        }
    }

    private static void arms() {
        for (int side = -1; side <= 1; side += 2) {
            begin(side < 0 ? "upperarm_r" : "upperarm_l");
            box(METAL, -3.5, -18, -3.5, 3.5, 3, 3.5);
            wedge(OLIVE, 5.5, -14, -5, 5.5, 6.5, 1, -6, 6);
            box(STAR, side * 6 - 0.5, -11.5, -4.5, side * 6 + 0.8, -0.5, 4.5);
            box(DARK, -3, -9, 5.4, 3, -5, 6.2);
            tube(GREY, 0, 0, -17, 0, -6, 6, 4.4, 10);
        }
        begin("fist"); // right forearm
        box(METAL, -4, -6, -4, 4, 2, 4);
        wedge(OLIVE, 7.5, -20, -7, 7.5, 6, -3, -5.5, 6);
        box(PANEL, -8.6, -18, -5, -7.2, -6, 5);
        box(WHITE, -7.9, -20.4, -7.4, 7.9, -17.6, 6.4);
        box(GREY, -4.5, -23, -4.5, 4.5, -20, 4.5);
        box(GREY, -6.5, -28, -5, 6.5, -23, 4.5);
        for (int i = 0; i < 4; i++) { // knuckled fingers curled under
            double x = -6.6 + i * 3.35;
            box(GREY, x, -33, 2, x + 2.9, -26.5, 7);
            box(METAL, x, -35, -2.5, x + 2.9, -31, 3.5);
            box(GREY, x, -33, -5.5, x + 2.9, -29, -2);
        }
        box(GREY, 6.5, -30, -1, 9.5, -23, 4.5);
        box(METAL, 6.8, -33, 1, 9.2, -29, 5);

        begin("flamer"); // left forearm
        box(METAL, -4, -6, -4, 4, 2, 4);
        wedge(OLIVE, 7.5, -22, -6.5, 7.5, 6.5, -3, -6, 6);
        for (int side = -1; side <= 1; side += 2) { // the two prongs at the elbow end
            plate(OLIVE, side < 0 ? -7.5 : 3.5, side < 0 ? -3.5 : 7.5, -6, -3, -3, 9, -1, -3);
        }
        for (int i = 0; i < 2; i++) { // two braced panels on the face
            double y = -20 + i * 8.6;
            box(GREY, -5.6, y, 6.3, 5.6, y + 7.6, 7.8);
            box(METAL, -4.6, y + 1, 7.8, 4.6, y + 6.6, 8.1);
            strut(BLACK, 0.55, -4.4, y + 1.2, 8.3, 4.4, y + 6.4, 8.3);
        }
        box(GREY, 7.4, -19, -4, 10.4, -4, 3);                 // side tanks
        box(GREY, -10.4, -17, -3, -7.4, -8, 3);
        box(BLACK, 10.4, -18, -3, 10.8, -5, 2);
        for (int side = -1; side <= 1; side += 2) {           // looping hoses
            strut(BLACK, 1.1, side * 9, -5, -3, side * 11.5, -11, -7);
            strut(BLACK, 1.1, side * 11.5, -11, -7, side * 9, -20, -6);
            strut(BLACK, 1.1, side * 9, -20, -6, side * 4, -25, -2);
        }
        box(DARK, -5.2, -24, -5, 5.2, -22, 6);
        box(GREY, -4, -34, -3.6, 4, -24, 4.4);                // the vented nozzle block
        for (int i = 0; i < 6; i++) box(BLACK, -3.2, -32.8 + i * 1.45, 4.4, 3.2, -32.1 + i * 1.45, 4.9);
        for (int side = -1; side <= 1; side += 2) box(METAL, side * 4.1 - 0.4, -33, -2.6, side * 4.1 + 0.4, -25, 3.4);
        tube(GREY, 1, 0, 0, 0.4, -36, -34, 2.9, 12);
        tube(WHITE, 1, 0, 0, 0.4, -38.4, -36, 3.1, 12);
        tube(BLACK, 1, 0, 0, 0.4, -39, -38.3, 2, 12);
        strut(GREY, 0.9, 0, -23, 6, 0, -36, 7);               // stalk carrying the pilot light
        box(OLIVE, -2.2, -40.5, 5, 2.2, -35.5, 9.4);
        box(BLACK, -1.6, -39.6, 9.4, 1.6, -36.6, 9.8);
        box(GLOW, -0.5, -40.9, 6.6, 0.5, -40.4, 7.8);
    }

    private static void guns() {
        begin("rail"); // origin at the rear hinge; the gun runs forward from it
        tube(GREY, 0, 0, 0, 0, -4.4, 4.4, 4.8, 14);              // hinge drum
        tube(METAL, 0, 0, 0, 0, -5, 5, 3.2, 14);
        tube(GREY, 0, 0, -4.6, 1.5, -3.4, 3.4, 1.7, 8);
        box(GREY, -3.2, -2.5, 3, 3.2, 3.6, 27);                  // breech
        box(METAL, -3.5, -1.5, 8, 3.5, 2, 20);
        box(OLIVE, -2.8, 3.6, 4, 2.8, 5.2, 30);                  // top strip
        for (double z : new double[]{9, 12}) tube(BLACK, 1, 0, 0, z, 5.2, 5.6, 1, 8);
        box(OLIVE, -3.8, -2, 27, 3.8, 4.8, 56);                  // barrel shroud
        box(DARK, -3.2, 4.8, 33, 3.2, 5.4, 50);
        box(GREY, -2.6, -4.6, 1, 2.6, -2, 55);                   // under-rail, full length
        box(METAL, -1.8, -2.6, 27, 1.8, -2, 56);
        box(WHITE, -3.9, -2.2, 56, 3.9, 5, 58);                  // muzzle collar
        box(BLACK, -2.2, -0.4, 58, 2.2, 3.2, 58.4);
        for (int side = -1; side <= 1; side += 2) {              // four slanted slats a side
            for (int i = 0; i < 4; i++) {
                strut(BLACK, 0.55, side * 3.9, -1.2, 33 + i * 2.6, side * 3.9, 4, 30 + i * 2.6);
            }
            strut(BLUE, 0.25, side * 3.95, 1.4, 44, side * 3.95, 1.4, 54);
        }

        begin("railmount"); // the hinge brackets, fixed to the back of the hull
        strut(GREY, 1.2, -3, 80, -12, -2, 89, -17);
        strut(GREY, 1.2, 3, 80, -12, 2, 89, -17);
        tube(STEEL, 0, 0, 89, -17, -5.4, 5.4, 1.8, 8);
        strut(STEEL, 0.9, 0, 72, -17, 0, 86, -18);

        begin("pod"); // a wire cage round two fat rockets
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) strut(GREY, 0.8, sx * 8, sy * 6, -7, sx * 8, sy * 6, 8);
            strut(GREY, 0.6, sx * 8, -6, -7, sx * 8, 6, 8);
        }
        for (double z : new double[]{-7, 8}) {
            for (int s = -1; s <= 1; s += 2) {
                strut(GREY, 0.8, -8, s * 6, z, 8, s * 6, z);
                strut(GREY, 0.8, s * 8, -6, z, s * 8, 6, z);
            }
        }
        strut(GREY, 0.6, -8, -6, -7, 8, 6, -7);
        strut(GREY, 0.6, -8, 6, -7, 8, -6, -7);
        for (int side = -1; side <= 1; side += 2) {
            tube(METAL, 2, side * 3.8, 0, 0, -5, 7, 3.6, 10);
            tube(GREY, 2, side * 3.8, 0, 0, 7, 9, 3.2, 10);
            strut(BLACK, 0.55, side * 3.8 - 1.8, -1.8, 9.2, side * 3.8 + 1.8, 1.8, 9.2);
        }
        box(METAL, -3, -8, -5, 3, -5, 3);
    }

    /** The beacon canister that sits where the machine will land. */
    private static void beacon() {
        begin("beacon");
        tube(METAL, 1, 0, 0, 0, 0, 2.5, 8, 8);
        tube(DARK, 1, 0, 0, 0, 2.5, 4, 6, 8);
        tube(OLIVE, 1, 0, 0, 0, 4, 7, 4.6, 8);
        tube(BLUE, 1, 0, 0, 0, 7, 13, 3, 8);
        tube(OLIVE, 1, 0, 0, 0, 13, 15, 4.6, 8);
        tube(DARK, 1, 0, 0, 0, 15, 16.5, 3, 8);
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + Math.PI / 4, c = Math.cos(a), d = Math.sin(a);
            strut(STEEL, 0.9, c * 13, 0.6, d * 13, c * 6, 6, d * 6);
            strut(STEEL, 0.9, c * 6, 6, d * 6, c * 4.4, 13, d * 4.4);
            box(GREY, c * 13 - 1.6, 0, d * 13 - 1.6, c * 13 + 1.6, 1.6, d * 13 + 1.6);
        }
        begin("beaconhead"); // turns on top
        tube(METAL, 1, 0, 0, 0, 17, 18.5, 2.4, 8);
        for (int i = 0; i < 3; i++) {
            double a = i * Math.PI * 2 / 3, c = Math.cos(a), d = Math.sin(a);
            strut(GREY, 0.55, 0, 18, 0, c * 7, 21, d * 7);
            box(BLUE, c * 7 - 0.8, 20.4, d * 7 - 0.8, c * 7 + 0.8, 22.4, d * 7 + 0.8);
        }
        box(GLOW, -1.2, 19, -1.2, 1.2, 23, 1.2);
    }
}
