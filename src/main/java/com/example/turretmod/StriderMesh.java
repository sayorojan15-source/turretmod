package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of the War Strider and its factory, in model pixels. +z is forward, the strider's right is -x.
 * No Minecraft types, so the models can be previewed outside the game.
 */
public final class StriderMesh {
    /** Tiles of textures/entity/strider.png, four to a row. */
    public static final int ARMOR = 0, PANEL = 1, SHADE = 2, RUBBER = 3, GUNMETAL = 4, STEEL = 5, BRASS = 6,
            HAZARD = 7, GLASS = 8, LAMP = 9, AMBER = 10, HANGAR = 11, FLOOR = 12, GRATE = 13, ERA = 14, MARK = 15;

    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new HashMap<>();
    private static List<Quad> current;
    private static float[] centre;

    private StriderMesh() {}

    public static List<Quad> part(String name) {
        return PARTS.getOrDefault(name, List.of());
    }

    public static java.util.Set<String> names() {
        return PARTS.keySet();
    }

    private static void begin(String name) {
        current = PARTS.computeIfAbsent(name, key -> new ArrayList<>());
    }

    // ---------------- shapes ----------------

    /** Plates and panels show their whole tile (worn edges, rivets); plain metal keeps its grain size. */
    private static boolean stretched(int mat) {
        return mat == ARMOR || mat == PANEL || mat == SHADE || mat == ERA || mat == HANGAR || mat == MARK
                || mat == GLASS || mat == LAMP || mat == GRATE;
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
        float u = (mat % 4) / 4F, v = (mat / 4) / 4F;
        float w = 0.25F, h = 0.25F;
        if (!stretched(mat)) {
            w = Math.max(3F, Math.min(64F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz) * 2F)) / 256F;
            h = Math.max(3F, Math.min(64F, (float) Math.sqrt(vx * vx + vy * vy + vz * vz) * 2F)) / 256F;
        }
        float e = 0.5F / 256F; // keep clear of the neighbouring tile
        current.add(new Quad(new float[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]},
                new float[]{u + e, v + e, u + w - e, v + e, u + w - e, v + h - e, u + e, v + h - e},
                nx / length, ny / length, nz / length, mat == LAMP || mat == AMBER));
    }

    private static float[] v(double x, double y, double z) {
        return new float[]{(float) x, (float) y, (float) z};
    }

    private static void loft(int side, int cap, float[][] near, float[][] far) {
        int n = near.length;
        centre = new float[3];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 3; k++) centre[k] += (near[i][k] + far[i][k]) / (2F * n);
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            quad(side, near[i], near[j], far[j], far[i]);
        }
        if (n == 4) {
            quad(cap, far[0], far[1], far[2], far[3]);
            quad(cap, near[0], near[3], near[2], near[1]);
            return;
        }
        for (int i = 1; i + 1 < n; i++) {
            quad(cap, far[0], far[i], far[i + 1], far[i + 1]);
            quad(cap, near[0], near[i + 1], near[i], near[i]);
        }
    }

    private static void box(int mat, float x0, float y0, float z0, float x1, float y1, float z1) {
        loft(mat, mat, new float[][]{v(x0, y0, z0), v(x1, y0, z0), v(x1, y1, z0), v(x0, y1, z0)},
                new float[][]{v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1), v(x0, y1, z1)});
    }

    /** A solid between two level rectangles: {half width, height, back, front} for bottom and top. */
    private static void wedge(int mat, float w0, float y0, float b0, float f0, float w1, float y1, float b1, float f1) {
        loft(mat, mat, new float[][]{v(-w0, y0, b0), v(w0, y0, b0), v(w0, y0, f0), v(-w0, y0, f0)},
                new float[][]{v(-w1, y1, b1), v(w1, y1, b1), v(w1, y1, f1), v(-w1, y1, f1)});
    }

    /** A side-view outline of z,y points, extruded from x0 to x1. */
    private static void plate(int mat, float x0, float x1, float... zy) {
        int n = zy.length / 2;
        float[][] near = new float[n][], far = new float[n][];
        for (int i = 0; i < n; i++) {
            near[i] = v(x0, zy[i * 2 + 1], zy[i * 2]);
            far[i] = v(x1, zy[i * 2 + 1], zy[i * 2]);
        }
        loft(mat, mat, near, far);
    }

    /** A round bar along x (axis 0), y (1) or z (2), centred on the other two coordinates. */
    private static void tube(int mat, int axis, float cx, float cy, float cz, float from, float to, float r, int sides) {
        float[][] near = new float[sides][], far = new float[sides][];
        for (int i = 0; i < sides; i++) {
            double angle = 2 * Math.PI * (i + 0.5) / sides;
            double a = Math.cos(angle) * r, b = Math.sin(angle) * r;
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
        loft(mat, mat, near, far);
    }

    static {
        legs();
        body();
        upgrades();
        weapons();
        factory();
    }

    // ---------------- legs ----------------

    private static void legs() {
        float length = StriderSpec.THIGH;
        // Thigh, hip at the origin: broad angular plates with a chamfered lower end over the knee.
        // Drawn mirrored for the other side, so its outer face is +x.
        begin("thigh");
        tube(GUNMETAL, 0, 0, 0, 0, -4.5F, 5.6F, 3.4F, 10);
        plate(ARMOR, -3.6F, 3.8F, -4F, 2F, 3.5F, 2.5F, 5.5F, -4F, 5F, -length + 1F, 2.5F, -length - 2F,
                -2.5F, -length - 1F, -4.5F, -9F);
        plate(PANEL, 3.8F, 5.2F, -3F, 0F, 2.5F, 0.5F, 4F, -4F, 3.6F, -13F, -2.8F, -12F);
        box(RUBBER, -3.2F, -length - 2.6F, -2.2F, 3.4F, -length - 1F, 2.2F);
        box(RUBBER, -1.5F, -7F, 5F, 1.8F, -5.6F, 6F);                   // the grab slot on the front plate
        tube(STEEL, 0, 0, -5F, 0.3F, 5.2F, 5.7F, 1.9F, 8);              // round slashed fitting
        box(SHADE, 5.6F, -5.6F, -1.2F, 6F, -4.4F, 1.8F);
        tube(GUNMETAL, 0, 0, -length, 0, -4.4F, 4.6F, 2.4F, 10);        // knee pin

        // Shin, knee at the origin: two olive struts, a black rod between them and a light clamp band.
        begin("shin");
        length = StriderSpec.SHIN;
        box(ARMOR, -3.4F, -4F, -2.6F, 3.4F, 1F, 2.6F);
        for (int side = -1; side <= 1; side += 2) {
            float a = side * 1.7F, b = side * 3.6F;
            plate(ARMOR, Math.min(a, b), Math.max(a, b), -2.6F, -3F, 2.6F, -3F, 3F, -9F, 1.8F, -length + 2F,
                    -1.6F, -length + 1F, -2.2F, -10F);
        }
        tube(RUBBER, 1, 0, 0, 0, -length + 1F, -3F, 1.1F, 8);
        tube(STEEL, 1, 0, 0, 0, -9F, -3F, 0.6F, 6);
        box(STEEL, -4F, -8.6F, -3.2F, 4F, -6.4F, 3.4F);

        // Foot, ankle at the origin, sole 4 below: a black hub between two long chamfered slabs.
        begin("foot");
        tube(RUBBER, 0, 0, 0, 0, -3.2F, 3.2F, 2.3F, 10);
        box(GUNMETAL, -2F, -3F, -2F, 2F, 0F, 2F);
        for (int side = -1; side <= 1; side += 2) {
            float a = side * 1.6F, b = side * 6.2F;
            float x0 = Math.min(a, b), x1 = Math.max(a, b);
            plate(RUBBER, x0, x1, -7F, -4F, 9F, -4F, 10.5F, -2.8F, 8F, -1.2F, -5.5F, -1.2F, -8F, -2.6F);
            box(GUNMETAL, x0 + 0.8F, -1.2F, -3F, x1 - 0.8F, -0.6F, 4F);
        }
    }

    // ---------------- body ----------------

    private static void body() {
        // Pelvis turns with the legs; the hip axle runs through it.
        begin("pelvis");
        tube(GUNMETAL, 0, 0, StriderSpec.HIP_Y, 0, -8F, 8F, 2.6F, 10);
        wedge(ARMOR, 4.5F, 31F, -4F, 5F, 6F, 40F, -6F, 6F);
        box(RUBBER, -2F, 33F, 5F, 2F, 36F, 6.6F);
        box(LAMP, -1.2F, 34F, 6.6F, -0.2F, 35F, 6.9F);

        // Everything from here up twists towards the target.
        begin("hull");
        tube(GUNMETAL, 1, 0, 0, 0, 40F, 43F, 6.5F, 14);                             // turret ring
        wedge(SHADE, 8F, 43F, -10F, 9F, 14F, 49F, -14F, 13F);                       // chamfered belly
        box(ARMOR, -14.5F, 49F, -15F, 14.5F, 53F, 13F);                             // hull deck
        plate(ARMOR, -14.5F, 14.5F, 13F, 49F, 18F, 51F, 13F, 53F);                  // glacis lip
        // Abrams turret: long flat wedge nose, sloped cheeks, deep bustle.
        wedge(ARMOR, 13F, 53F, -13F, 12F, 13F, 56F, -13F, 18F);
        wedge(ARMOR, 13F, 56F, -13F, 18F, 9.5F, 63F, -12F, 7F);
        box(ARMOR, -11F, 54F, -20F, 11F, 61F, -12.5F);                              // bustle
        for (int side = -1; side <= 1; side += 2) {
            float x = side * 13F;
            box(PANEL, x - 1F, 54F, -12F, x + 1F, 58F, -2F);                        // cheek stowage
            box(PANEL, x - 1F, 54F, -1.5F, x + 1F, 58F, 8F);
            box(PANEL, side * 14.5F - 0.8F, 45F, -12F, side * 14.5F + 0.8F, 52F, -1F); // side skirts
            box(PANEL, side * 14.5F - 0.8F, 45F, -0.5F, side * 14.5F + 0.8F, 52F, 10F);
            box(LAMP, side * 10F - 1.2F, 50.3F, 15.2F, side * 10F + 1.2F, 51.7F, 16.3F);  // headlights
            tube(GUNMETAL, 0, 0, 51F, 2F, side < 0 ? -19F : 14F, side < 0 ? -14F : 19F, 2.2F, 10); // shoulder trunnion
        }
        // Mantlet with a stubby sight housing where the cannon would sit.
        box(SHADE, -4F, 55F, 12F, 4F, 60F, 17.5F);
        tube(GUNMETAL, 2, -1.5F, 57.5F, 0, 17.5F, 19.5F, 1.2F, 8);
        box(GLASS, 1F, 56.5F, 17.5F, 3F, 58.5F, 17.8F);
        // Gunner's sight doghouse, hatches, cupola.
        box(PANEL, -8.5F, 63F, 1F, -4F, 66F, 6F);
        box(GLASS, -8F, 63.6F, 6F, -4.5F, 65.4F, 6.3F);
        tube(PANEL, 1, -5F, 0, -6F, 63F, 64.6F, 3.8F, 10);
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            float x = -5F + (float) Math.sin(a) * 3.4F, z = -6F + (float) Math.cos(a) * 3.4F;
            box(GLASS, x - 0.6F, 64.6F, z - 0.6F, x + 0.6F, 65.6F, z + 0.6F);
        }
        tube(SHADE, 1, 5F, 0, -7F, 63F, 63.8F, 3.2F, 10);
        // Engine deck grilles, bustle rack with gear, antennae, markings.
        box(GRATE, -9F, 61F, -19F, 9F, 61.4F, -13.5F);
        for (float x = -10.5F; x <= 10.5F; x += 5.25F) box(GUNMETAL, x - 0.3F, 55F, -23F, x + 0.3F, 60F, -20F);
        box(GUNMETAL, -11F, 59F, -23.4F, 11F, 59.8F, -22.6F);
        box(SHADE, -9F, 55F, -22.5F, -2F, 58.5F, -20F);
        box(HAZARD, 2F, 55F, -22.5F, 9F, 57F, -20F);
        tube(GUNMETAL, 1, -10F, 0, -17F, 61F, 79F, 0.25F, 4);
        box(MARK, -13.2F, 58.2F, -9F, -12.7F, 61.6F, -4F);
        box(MARK, 12.7F, 58.2F, -9F, 13.2F, 61.6F, -4F);

        // The commander's independent sight: turns on its own while idle.
        begin("sight");
        tube(GUNMETAL, 1, 0, 0, 0, 0F, 2.4F, 1F, 8);
        box(PANEL, -2F, 2.4F, -2F, 2F, 5.6F, 2F);
        box(GLASS, -1.3F, 3F, 2F, 1.3F, 5F, 2.3F);
    }

    // ---------------- what each level bolts on ----------------

    private static void upgrades() {
        begin("armor2"); // thigh-side racks and smoke dischargers
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 4; i++) {
                float x = side * (9.5F + i * 1.3F);
                tube(GUNMETAL, 2, x, 61.5F - i * 0.2F, 0, 8F - i, 13F - i, 0.8F, 6);
            }
            box(GUNMETAL, side * 11F - 3F, 59.5F, 6F, side * 11F + 3F, 60.6F, 10F);
        }

        begin("armor3"); // ammunition bins and a second antenna
        box(PANEL, -13F, 54F, -19F, -11F, 60F, -13F);
        box(PANEL, 11F, 54F, -19F, 13F, 60F, -13F);
        tube(GUNMETAL, 1, 10F, 0, -17F, 61F, 76F, 0.25F, 4);

        begin("armor4"); // reactive armour on the cheeks and glacis
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 3; i++) {
                float z = -10F + i * 6.4F;
                box(ERA, side * 14.4F - 1F, 53.5F, z, side * 14.4F + 1F, 56.5F, z + 5.6F);
                box(ERA, side * (1F + i * 4F), 49.2F, 16F, side * (4.4F + i * 4F), 52F, 17.6F);
            }
        }

        begin("armor5"); // heavy assault kit: roof blocks, hazard bars, extra belly plate, third antenna
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 2; i++) box(ERA, side * 6F - 3F, 63F, -3F + i * 3.4F - 7F, side * 6F + 3F, 64F, -0.2F + i * 3.4F - 7F);
            box(HAZARD, side * 15.4F - 0.3F, 49F, -14F, side * 15.4F + 0.3F, 50.4F, 12F);
            box(ERA, side * 15.2F - 0.8F, 45.5F, -11F, side * 15.2F + 0.8F, 48.8F, 9F);
        }
        box(ERA, -7F, 43.5F, 10F, 7F, 48F, 12.5F);
        tube(GUNMETAL, 1, 0, 0, -20F, 61F, 74F, 0.25F, 4);
        box(AMBER, -1F, 74F, -21F, 1F, 75.4F, -19F);

        begin("kneeguard4"); // drawn on each thigh from level 4
        plate(ERA, -3F, 3.2F, 4.6F, -13F, 7F, -15F, 6.4F, -21F, 3.6F, -21F);
        begin("shinguard5"); // and on each shin at level 5
        plate(ERA, -3.8F, 3.8F, 2.8F, -1F, 5F, -3F, 4F, -6F, 3F, -6F);
        plate(ERA, -3.2F, 3.2F, 3.2F, -9F, 4.6F, -10F, 3.4F, -15F, 2.4F, -15F);
    }

    // ---------------- weapons, each with its pivot at the origin and pointing +z ----------------

    private static void weapons() {
        begin("mg"); // a long receiver, perforated barrel jacket and an ammunition can
        box(GUNMETAL, -1.8F, -2F, -8F, 1.8F, 2F, 7F);
        box(SHADE, -1.4F, 2F, -6F, 1.4F, 2.8F, 4F);
        box(RUBBER, -1F, -1.2F, -11F, 1F, 1.2F, -8F);
        tube(STEEL, 2, 0, 0.3F, 0, 7F, 22F, 0.7F, 8);
        for (float z = 8F; z < 17F; z += 2.2F) tube(GUNMETAL, 2, 0, 0.3F, 0, z, z + 1.2F, 1.2F, 8);
        tube(RUBBER, 2, 0, 0.3F, 0, 21F, 24F, 1.05F, 8);
        box(GUNMETAL, -0.3F, 1F, 17F, 0.3F, 3F, 18F);
        box(ARMOR, -2F, -6.4F, -5F, 2F, -2F, 2F);
        box(BRASS, -1.2F, -2.4F, 2F, 1.2F, -1.4F, 3.4F);

        begin("minigun"); // motor housing and drum, the barrels are separate so they can spin
        tube(GUNMETAL, 2, 0, 0, 0, -9F, 5F, 3.6F, 12);
        tube(ARMOR, 2, 0, 0, 0, -8F, -1F, 4.2F, 12);
        box(SHADE, -2F, 3.4F, -6F, 2F, 4.8F, 2F);
        tube(ARMOR, 0, 0, -6F, -4F, -3.5F, 3.5F, 3.4F, 12);
        tube(RUBBER, 2, 0, -3.6F, 0, -3F, 1F, 1.2F, 8);

        begin("barrels"); // six in a ring about the z axis
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            tube(STEEL, 2, (float) Math.cos(a) * 2.2F, (float) Math.sin(a) * 2.2F, 0, 5F, 26F, 0.65F, 6);
        }
        tube(GUNMETAL, 2, 0, 0, 0, 5F, 6.5F, 3.2F, 12);
        tube(GUNMETAL, 2, 0, 0, 0, 15F, 16F, 3.1F, 12);
        tube(GUNMETAL, 2, 0, 0, 0, 23.5F, 25F, 3.1F, 12);
        tube(RUBBER, 2, 0, 0, 0, 5F, 24F, 0.9F, 8);

        // Mk 19: long slab-sided receiver, short fat barrel with a heavy collar, can on the left, spade grips.
        begin("mk19");
        box(GUNMETAL, -2.4F, -2F, -8F, 2.4F, 2.4F, 5F);
        box(SHADE, -2F, 2.4F, -7F, 2F, 3.2F, 3F);
        tube(GUNMETAL, 2, 0, 0.4F, 0, 5F, 7F, 2.1F, 10);
        tube(STEEL, 2, 0, 0.4F, 0, 7F, 11F, 1.3F, 10);
        tube(GUNMETAL, 2, 0, 0.4F, 0, 11F, 13F, 1.7F, 10);
        box(RUBBER, -0.9F, -0.5F, 13F, 0.9F, 1.3F, 13.2F);
        box(ARMOR, 2.6F, -2.4F, -4F, 6.6F, 2F, 3F);              // ammunition can
        box(BRASS, 2.3F, 0.4F, -1.5F, 2.8F, 1.8F, 1.5F);
        for (int side = -1; side <= 1; side += 2) {
            box(GUNMETAL, side * 1.9F - 0.3F, -0.4F, -10.4F, side * 1.9F + 0.3F, 0.2F, -8F);
            tube(RUBBER, 1, side * 1.9F, 0, -10.4F, -1.8F, 1.6F, 0.55F, 6);
        }
        box(GUNMETAL, -0.3F, 3.2F, -5.5F, 0.3F, 5F, -4.5F);
        box(GUNMETAL, -0.2F, 3.2F, 2F, 0.2F, 4.4F, 2.6F);

        begin("mk19_mount"); // stands on the turret roof, turret coordinates
        tube(GUNMETAL, 1, 6F, 0, 2F, 63F, 66F, 1.1F, 8);
        box(GUNMETAL, 3F, 65F, 0.5F, 9F, 66.2F, 3.5F);

        begin("pylon"); // from the shoulder trunnion out to a gun on the right; mirrored for the left
        box(SHADE, -20F, 49.6F, 0F, -17F, 52.4F, 4F);
        begin("pylon_double");
        box(GUNMETAL, -26F, 50F, -4F, -18F, 51.4F, -1F);
        begin("pylon_stack");
        box(SHADE, -20F, 44F, 0F, -18F, 58F, 4F);
        box(GUNMETAL, -23F, 55F, -5F, -18.5F, 57F, -1F);
        box(GUNMETAL, -23F, 45F, -5F, -18.5F, 47F, -1F);

        begin("grenade"); // the round in flight
        tube(BRASS, 2, 0, 0, 0, -2F, 0F, 1.2F, 8);
        tube(ARMOR, 2, 0, 0, 0, 0F, 2F, 1.2F, 8);
        tube(HAZARD, 2, 0, 0, 0, 2F, 2.8F, 0.7F, 8);
    }

    // ---------------- factory, door towards +z, centred on its 5 by 5 footprint ----------------

    private static void factory() {
        begin("factory");
        box(FLOOR, -40F, 0F, -40F, 40F, 1F, 46F);
        for (int side = -1; side <= 1; side += 2) {
            box(HAZARD, side * 21F - 1F, 1F, -30F, side * 21F + 1F, 1.2F, 46F);       // lane lines
            box(HANGAR, side * 33F, 1F, -40F, side * 40F, 86F, 30F);                  // side walls
            box(PANEL, side * 32.4F, 1F, -30F, side * 33F, 80F, 28F);                 // dark lining
            box(HANGAR, side * 31F, 1F, 30F, side * 41F, 86F, 38F);                   // front pillars
            for (float z = -28F; z <= 16F; z += 22F) {
                box(HANGAR, side * 40F, 1F, z, side * 42.5F, 80F, z + 5F);            // outer ribs
                box(AMBER, side * 31.8F, 62F, z + 2F, side * 32.4F, 64F, z + 8F);     // bay lamps
            }
        }
        box(SHADE, -33F, 1F, -40F, 33F, 86F, -35F);                                   // back wall
        for (float y = 20F; y <= 68F; y += 24F) box(GRATE, -24F, y, -35F, 24F, y + 8F, -34.4F);
        box(HANGAR, -40F, 86F, -40F, 40F, 92F, 30F);                                  // roof
        // Header with chamfered shoulders, four lamps, a triangle of trim and an amber bar.
        loft(HANGAR, HANGAR, new float[][]{v(-41, 84, 30), v(41, 84, 30), v(41, 100, 30), v(30, 110, 30), v(-30, 110, 30), v(-41, 100, 30)},
                new float[][]{v(-41, 84, 39), v(41, 84, 39), v(41, 100, 39), v(30, 110, 39), v(-30, 110, 39), v(-41, 100, 39)});
        for (float x : new float[]{-30F, -19F, 19F, 30F}) {
            tube(GUNMETAL, 2, x, 93F, 0, 39F, 40F, 5.2F, 8);
            tube(LAMP, 2, x, 93F, 0, 40F, 40.6F, 3.8F, 8);
        }
        box(AMBER, -6F, 87F, 39F, 6F, 90F, 39.8F);
        box(STEEL, -12F, 92F, 39F, 12F, 93F, 39.6F);
        for (int side = -1; side <= 1; side += 2) {
            float low = side * 11F, high = side * 0.6F;
            loft(STEEL, STEEL, new float[][]{v(low - 0.7F, 93F, 39F), v(low + 0.7F, 93F, 39F), v(high + 0.7F, 108F, 39F), v(high - 0.7F, 108F, 39F)},
                    new float[][]{v(low - 0.7F, 93F, 39.5F), v(low + 0.7F, 93F, 39.5F), v(high + 0.7F, 108F, 39.5F), v(high - 0.7F, 108F, 39.5F)});
        }
        // Yellow catwalk rail across the back.
        box(HAZARD, -32F, 30F, -30F, 32F, 31.4F, -28.6F);
        box(GUNMETAL, -32F, 21F, -35F, 32F, 22.6F, -28F);
        for (float x = -30F; x <= 30F; x += 12F) box(HAZARD, x - 0.6F, 22F, -30F, x + 0.6F, 30F, -28.8F);
        // Service module on the viewer's left, with light strips and our own stencil.
        box(HANGAR, -56F, 0F, 10F, -41F, 26F, 38F);
        loft(HANGAR, HANGAR, new float[][]{v(-56, 26, 12), v(-41, 26, 12), v(-41, 38, 12), v(-45, 42, 12), v(-52, 42, 12), v(-56, 38, 12)},
                new float[][]{v(-56, 26, 36), v(-41, 26, 36), v(-41, 38, 36), v(-45, 42, 36), v(-52, 42, 36), v(-56, 38, 36)});
        box(MARK, -53F, 28F, 36F, -44F, 37F, 36.6F);
        box(GRATE, -53F, 6F, 38F, -44F, 17F, 38.6F);
        for (float x : new float[]{-55F, -46F}) {
            box(AMBER, x, 20F, 38F, x + 4F, 22F, 38.7F);
            box(AMBER, x, 2F, 38F, x + 4F, 4F, 38.7F);
        }
        // Boarding stairs and two equipment cases at the front right.
        for (int i = 0; i < 6; i++) box(STEEL, 22F, i * 4F, 40F - i * 4F, 31F, i * 4F + 1.4F, 45F - i * 4F);
        for (float x : new float[]{22F, 30F}) {
            plate(HAZARD, x, x + 1F, 45F, 8F, 45F, 10F, 22F, 34F, 20F, 33F);
            box(GUNMETAL, x, 0F, 21F, x + 1F, 25F, 22F);
        }
        box(RUBBER, 36F, 0F, 40F, 46F, 7F, 48F);
        box(STEEL, 36F, 7F, 40F, 46F, 8.4F, 48F);
        box(RUBBER, 43F, 0F, 31F, 51F, 6F, 38F);

        begin("arm"); // a robot crane, hanging from the origin
        box(HAZARD, -3.5F, -5F, -3.5F, 3.5F, 0F, 3.5F);
        tube(GUNMETAL, 1, 0, 0, 0, -14F, -5F, 2F, 10);
        tube(STEEL, 1, 0, 0, 0, -23F, -14F, 2.8F, 10);
        box(HAZARD, -3F, -25F, -3F, 3F, -23F, 3F);
        for (int side = -1; side <= 1; side += 2) {
            box(STEEL, side * 2.2F - 0.8F, -32F, -1.2F, side * 2.2F + 0.8F, -25F, 1.2F);
            box(STEEL, side * 1.2F - 1F, -33F, -1.2F, side * 1.2F + 1F, -31.6F, 1.2F);
        }
    }
}
