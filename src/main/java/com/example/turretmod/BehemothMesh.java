package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of both Behemoths and their factory, in model pixels. +z is forward, +x is the tank's left.
 * Parts ending _std are tan, parts ending _laser are white. No Minecraft types, so it previews outside the game.
 */
public final class BehemothMesh {
    /** Tiles of textures/entity/behemoth.png, four to a row. */
    public static final int TAN = 0, TAN_PANEL = 1, TAN_DARK = 2, WHITE = 3, BLACK = 4, RUBBER = 5, METAL = 6,
            STEEL = 7, HAZARD = 8, RED = 9, YELLOW = 10, GDA_TAN = 11, GDA_WHITE = 12, OLIVE = 13, ORANGE = 14, BEAM = 15;

    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new HashMap<>();
    private static List<Quad> current;
    private static float[] centre;

    private BehemothMesh() {}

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

    private static void add(int mat, float[] a, float[] b, float[] c, float[] d, float nx, float ny, float nz, float w, float h) {
        float u = (mat % 4) / 4F, v = (mat / 4) / 4F, e = 0.5F / 256F;
        current.add(new Quad(new float[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]},
                new float[]{u + e, v + e, u + e, v + h - e, u + w - e, v + h - e, u + w - e, v + e},
                nx, ny, nz, mat == RED || mat == BEAM));
    }

    /** Corners a, b, c, d in order round the face; wound and lit to face away from the solid's centre. */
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
        // Small faces take only a corner of their tile, so the grain keeps its size.
        float w = Math.max(6F, Math.min(64F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz) * 3F)) / 256F;
        float h = Math.max(6F, Math.min(64F, (float) Math.sqrt(vx * vx + vy * vy + vz * vz) * 3F)) / 256F;
        add(mat, a, d, c, b, nx / length, ny / length, nz / length, w, h);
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
        float a = Math.min(x0, x1), b = Math.max(x0, x1);
        loft(mat, mat, new float[][]{v(a, y0, z0), v(b, y0, z0), v(b, y1, z0), v(a, y1, z0)},
                new float[][]{v(a, y0, z1), v(b, y0, z1), v(b, y1, z1), v(a, y1, z1)});
    }

    /** A solid between two level rectangles: half width, height, back and front for bottom then top. */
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

    /** A lettered sign on a face looking along +x (side 1) or -x (side -1), readable from outside. */
    private static void sign(int mat, int side, float x, float y0, float y1, float zMid, float half) {
        float left = zMid + side * half, right = zMid - side * half; // as the reader sees it
        add(mat, v(x, y1, left), v(x, y0, left), v(x, y0, right), v(x, y1, right), side, 0, 0, 0.25F, 0.25F);
    }

    /** The same lying flat, read by someone standing towards +z. */
    private static void roofSign(int mat, float y, float z0, float z1, float half) {
        add(mat, v(-half, y, z0), v(-half, y, z1), v(half, y, z1), v(half, y, z0), 0, 1, 0, 0.25F, 0.25F);
    }

    static {
        for (boolean laser : new boolean[]{false, true}) {
            String s = laser ? "_laser" : "_std";
            int body = laser ? WHITE : TAN, panel = laser ? WHITE : TAN_PANEL, dark = laser ? BLACK : TAN_DARK;
            hull(s, laser, body, panel, dark);
            unit(s + "_left", 1, laser, body, panel, dark);
            unit(s + "_right", -1, laser, body, panel, dark);
            wheel(s, laser);
            podSign(s + "_left", 1, laser ? GDA_WHITE : GDA_TAN);
            podSign(s + "_right", -1, laser ? GDA_WHITE : GDA_TAN);
        }
        tracks();
        standardTurrets();
        laserTurrets();
        weapons();
        factory("_std", OLIVE);
        factory("_laser", BLACK);
        factoryExtras();
        // The shed stands tall enough for a level 5 tank to drive out under the gantry.
        for (String name : new String[]{"factory_std", "factory_laser", "braces", "carriage", "antenna", "dish"}) {
            stretch(name, 1.25F);
        }
    }

    private static void stretch(String name, float tall) {
        for (Quad q : PARTS.get(name)) {
            for (int i = 1; i < 12; i += 3) q.p()[i] *= tall;
        }
    }

    // ---------------- chassis ----------------

    private static void hull(String s, boolean laser, int body, int panel, int dark) {
        begin("hull" + s);
        // Central tub between the tracks, with a sloped nose and a raised engine deck.
        plate(body, -14.5F, 14.5F, -36F, 9F, 28F, 7F, 37F, 13F, 27F, 20F, -34F, 20F, -37F, 16F);
        plate(panel, -11F, 11F, 28F, 19.8F, 36.5F, 13.6F, 37.4F, 14.6F, 29F, 20.6F);
        box(dark, -9F, 9F, 34.6F, 9F, 14F, 37.2F);
        box(METAL, -3F, 12F, 36F, 3F, 15F, 38F);
        box(body, -15F, 19F, -35F, 15F, 22F, 12F);
        box(BLACK, -9F, 22F, -18F, 9F, 23F, 10F);              // turret ring
        // Rear plate: hazard bars, hatches and the two red lamp blocks.
        box(HAZARD, -12F, 11F, -37.6F, -3F, 14.5F, -36F);
        box(HAZARD, 3F, 11F, -37.6F, 12F, 14.5F, -36F);
        box(dark, -2.5F, 8F, -38F, 2.5F, 16F, -36F);
        for (int side = -1; side <= 1; side += 2) {
            box(BLACK, side * 9F, 19F, -38F, side * 15F, 25F, -32F);
            box(laser ? YELLOW : HAZARD, side * 9F, 23.6F, -38.6F, side * 15F, 25.2F, -37F);
            box(RED, side * 10.5F, 20.5F, -38.6F, side * 12F, 22.5F, -38F);
            box(RED, side * 12.8F, 20.5F, -38.6F, side * 14.3F, 22.5F, -38F);
            box(METAL, side * 4F, 16F, -37.4F, side * 8F, 17F, -36.6F);
        }
    }

    /** One of the four track assemblies: frame, fender and the big side armour. Origin under its middle. */
    private static void unit(String s, int side, boolean laser, int body, int panel, int dark) {
        begin("unit" + s);
        box(METAL, -side * 6F, 5F, -11F, -side * 3F, 9F, 11F);       // axle beam
        box(dark, -side * 6F, 13F, -14F, side * 4.5F, 15.5F, 14F);   // fender over the track
        // The side pod of the references: a chamfered slab, higher at its outer end.
        plate(body, side * 4.6F, side * 9.4F, -16F, 9F, -12F, 5F, 9F, 5F, 17F, 11F, 15F, 19F, -10F, 21F, -16F, 17F);
        plate(panel, side * 9.4F, side * 10.4F, -12F, 9F, -9F, 7F, 6F, 7F, 11F, 11F, 10F, 16.5F, -11F, 17.5F);
        box(dark, side * 10.4F, 13.5F, -9F, side * 11F, 17F, -5F);
        box(dark, side * 10.4F, 8.5F, 0F, side * 11F, 11F, 6F);
        if (laser) {
            box(HAZARD, side * 9.5F, 7F, 11F, side * 10.6F, 12F, 13F);
            box(YELLOW, side * 4.8F, 17F, -16.4F, side * 9.2F, 19F, -15.6F);
        } else {
            box(RED, side * 10.45F, 9F, 8F, side * 11.05F, 17F, 9.2F);
        }
        // Mud guard at each end.
        box(BLACK, -side * 4F, 9F, 13.5F, side * 4.4F, 14F, 17F);
        box(BLACK, -side * 4F, 9F, -17F, side * 4.4F, 14F, -13.5F);
    }

    /** The big lettering on the rear pods. */
    private static void podSign(String s, int side, int mat) {
        begin("podsign" + s);
        sign(mat, side, side * 11.1F, 9F, 16F, -1F, 7F);
    }

    private static void wheel(String s, boolean laser) {
        begin("wheel" + s);
        tube(RUBBER, 0, 0, 0, 0, -3.4F, 3.4F, 4.6F, 10);
        tube(laser ? YELLOW : METAL, 0, 0, 0, 0, -3.9F, 3.9F, 2.8F, 8);
        tube(BLACK, 0, 0, 0, 0, -4.3F, 4.3F, 1F, 6);
        box(STEEL, -4.1F, -0.4F, -2.4F, 4.1F, 0.4F, 2.4F); // a spoke, so the turning shows
    }

    private static void tracks() {
        begin("link"); // bottom face on the ground at the origin, travelling along z
        box(RUBBER, -4.4F, 0F, -2F, 4.4F, 1.5F, 2F);
        box(METAL, -4.7F, 0.2F, -0.7F, 4.7F, 1F, 0.7F);
        begin("track_far"); // a still stand-in for distant tanks
        plate(RUBBER, -4.4F, 4.4F, -17F, 6F, -12F, 0F, 12F, 0F, 17F, 6F, 12F, 12F, -12F, 12F);
    }

    // ---------------- turrets ----------------

    private static void standardTurrets() {
        // Levels 1 to 3: the compact turret. Origin at the pivot, y = 0 on the deck.
        begin("turret1");
        plate(TAN, -12F, 12F, -18F, 2F, 10F, 1F, 17F, 4F, 13F, 10F, -16F, 11F, -19F, 7F);
        for (int side = -1; side <= 1; side += 2) {
            plate(TAN_PANEL, side * 12F, side * 14.5F, -16F, 3F, 8F, 2F, 11F, 6F, 8F, 9F, -15F, 10F);
            box(RED, side * 14.55F, 3F, -9F, side * 15F, 9.4F, -6F);
            box(TAN_DARK, side * 6F, 11F, -15F, side * 10F, 13F, -11F);
            box(METAL, side * 7F, 10.6F, 2F, side * 11F, 12F, 7F);
        }
        box(BLACK, -5F, 2F, 14F, 5F, 10F, 18.5F);               // mantlet
        tube(TAN_DARK, 1, -5F, 0, -6F, 10F, 13F, 4F, 8);        // commander's hatch
        tube(METAL, 1, 9F, 0, -16F, 10F, 21F, 0.7F, 6);         // aerial

        begin("sensor2");                                       // the red-eyed sight of the level 2 drawing
        box(TAN_DARK, 5F, 5F, 9F, 10F, 15F, 14F);
        box(BLACK, 5.6F, 8F, 14F, 9.4F, 14F, 15F);
        box(RED, 6.8F, 9F, 14.9F, 8.2F, 13F, 15.3F);
        for (int side = -1; side <= 1; side += 2) box(TAN_PANEL, side * 4F, 11F, -9F, side * 11F, 12.4F, 0F);

        begin("armor3");                                        // bolted cheek plates and a rear bustle
        for (int side = -1; side <= 1; side += 2) {
            plate(TAN_DARK, side * 14.5F, side * 16.5F, -12F, 4F, 4F, 3F, 8F, 6F, 3F, 8.6F, -12F, 8.6F);
            plate(TAN, side * 5.2F, side * 12.2F, 10F, 1.6F, 19F, 3F, 15F, 9.6F, 10F, 10.6F);
            box(STEEL, side * 15F, 8.6F, -10F, side * 16F, 9.6F, 2F);
        }
        box(TAN_DARK, -10F, 3F, -23F, 10F, 9F, -19F);
        box(HAZARD, -10.4F, 5F, -23.4F, 10.4F, 6.4F, -22.8F);
        begin("skirt3");                                        // extra hull side armour, on the hull
        for (int side = -1; side <= 1; side += 2) {
            box(TAN_PANEL, side * 14.6F, 9F, -5F, side * 24F, 20F, 5F);
            box(RED, side * 24.05F, 10F, -2.5F, side * 24.5F, 18F, -1F);
            box(RED, side * 24.05F, 10F, 1F, side * 24.5F, 18F, 2.5F);
        }

        heavy("turret4_std", TAN, TAN_PANEL, TAN_DARK, GDA_TAN, false);
    }

    /** The long angular turret shared by levels 4 and 5 and by the laser. */
    private static void heavy(String name, int body, int panel, int dark, int gda, boolean laser) {
        begin(name);
        plate(body, -13F, 13F, -24F, 3F, 8F, 1F, 19F, 5F, 14F, 12F, -20F, 14F, -26F, 9F);
        for (int side = -1; side <= 1; side += 2) {
            plate(panel, side * 13F, side * 17F, -23F, 4F, 6F, 3F, 13F, 6F, 8F, 11F, -20F, 13F);
            sign(gda, side, side * 17.06F, 6.4F, 11F, -10F, 5.4F);
            for (int i = 0; i < 3; i++) box(BLACK, side * 17F, 5.6F + i * 2F, -20F, side * 17.5F, 6.6F + i * 2F, -16F);
            if (laser) {
                box(HAZARD, side * 13.1F, 3F, 7F, side * 17.2F, 8F, 11F);
                box(YELLOW, side * 17F, 11.6F, -18F, side * 17.3F, 12.6F, 2F);
            }
        }
        // Dark roof deck with a hatch and a red marker lamp, pointed at the front.
        plate(BLACK, -9F, 9F, -23F, 13.8F, 4F, 13F, 9F, 12.4F, 4F, 15.6F, -21F, 16.4F);
        box(dark, -4F, 15.6F, -14F, 4F, 18F, -6F);
        box(RED, -2F, 18F, -9F, 2F, 18.8F, -7.6F);
        box(BLACK, -8F, 2F, 12F, 8F, 11F, 19.5F);               // gun cradle
    }

    private static void laserTurrets() {
        heavy("turret_laser", WHITE, WHITE, BLACK, GDA_WHITE, true);
    }

    private static void weapons() {
        // Barrels: origin at the turret pivot height of the bore.
        begin("barrel1");
        tube(METAL, 2, 0, 0, 0, 16F, 36F, 2.1F, 8);
        tube(BLACK, 2, 0, 0, 0, 24F, 29F, 2.9F, 8);
        box(BLACK, -3F, -2.6F, 36F, 3F, 2.6F, 42F);             // slotted muzzle brake
        box(STEEL, -3.2F, -0.6F, 37.4F, 3.2F, 0.6F, 39F);
        begin("barrel2");                                       // one of the twins: square, olive, long
        plate(TAN_DARK, -3F, 3F, 16F, -4F, 36F, -3F, 48F, -2.6F, 48F, 2.6F, 34F, 3F, 16F, 4F);
        box(TAN_PANEL, -3.4F, -3.2F, 24F, 3.4F, 3.4F, 30F);
        box(RED, -0.4F, 3.4F, 26F, 0.4F, 3.9F, 29F);
        tube(BLACK, 2, 0, 0, 0, 48F, 48.6F, 1.7F, 8);

        begin("laser1");                                        // Mk I: one fat emitter banded in yellow
        box(WHITE, -5.6F, -5F, 16F, 5.6F, 5F, 40F);
        box(BLACK, -6F, -2F, 18F, 6F, 2F, 38F);
        box(YELLOW, -6.2F, 2.6F, 22F, 6.2F, 5.4F, 38F);
        box(YELLOW, -6.2F, -5.4F, 22F, 6.2F, -2.6F, 38F);
        for (int i = 0; i < 2; i++) box(YELLOW, -6.4F, -5.6F, 41F + i * 3F, 6.4F, 5.6F, 43F + i * 3F);
        box(BLACK, -4.6F, -4F, 40F, 4.6F, 4F, 45.6F);
        box(RED, -2F, -2F, 45.6F, 2F, 2F, 46.2F);
        begin("rail");                                          // Mk II: one of the two long emitter rails
        box(BLACK, -3F, -3.6F, 15F, 3F, 3.6F, 24F);
        box(WHITE, -2.8F, 1F, 22F, 2.8F, 3.4F, 48F);
        box(WHITE, -2.8F, -3.4F, 22F, 2.8F, -1F, 48F);
        box(BLACK, -1F, -0.6F, 24F, 1F, 0.6F, 46F);
        for (int side = -1; side <= 1; side += 2) {
            box(RED, side * 2.85F, -0.5F, 34F, side * 3.1F, 0.5F, 44F);
            box(YELLOW, side * 1.6F, 1F, 47F, side * 3.4F, 4F, 51F);
            box(YELLOW, side * 1.6F, -4F, 47F, side * 3.4F, -1F, 51F);
        }
        box(YELLOW, -1.6F, 2.6F, 47F, 1.6F, 4F, 51F);
        box(YELLOW, -1.6F, -4F, 47F, 1.6F, -2.6F, 51F);
        begin("emitters");                                      // the red lensed housings on top of Mk II
        for (int side = -1; side <= 1; side += 2) {
            box(BLACK, side * 2F, 11F, 6F, side * 9F, 17.6F, 14F);
            box(RED, side * 3.4F, 12.4F, 14F, side * 7.6F, 16.2F, 14.8F);
            box(YELLOW, side * 8.4F, 2F, 12F, side * 9.6F, 11F, 18F);
        }

        begin("pods");                                          // level 5: six tubes each side of the turret
        for (int side = -1; side <= 1; side += 2) {
            box(TAN, side * 17F, 2.4F, -1F, side * 21F, 13F, 9F);
            box(BLACK, side * 17.4F, 2.8F, 9F, side * 20.6F, 12.6F, 9.6F);
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 2; col++) {
                    float x = side * (18.2F + col * 1.7F);
                    tube(RED, 2, x, 4.6F + row * 3.1F, 0, 9.6F, 10.4F, 0.8F, 6);
                }
            }
        }
        begin("mgpost");                                        // pedestal at the back of the roof
        plate(TAN, -4F, 4F, -23F, 16F, -15F, 16F, -16F, 24F, -21F, 24F);
        begin("mg");                                            // origin at its swivel
        plate(TAN, -3.4F, 3.4F, -5F, 0F, 3F, 0F, 6F, 3F, 3F, 8F, -3F, 8F, -6F, 4F);
        box(TAN_DARK, -4.2F, 1.6F, -4F, 4.2F, 6F, 1F);
        tube(BLACK, 2, -1.2F, 4F, 0, 4F, 15F, 0.8F, 6);
        tube(BLACK, 2, 1.2F, 4F, 0, 4F, 12F, 0.8F, 6);
        box(METAL, -2.4F, 2.6F, 4F, 2.4F, 5.4F, 8F);
        box(RED, -0.6F, 8F, -1F, 0.6F, 8.8F, 1F);
    }

    // ---------------- factory: 7 by 7 footprint, door towards +z ----------------

    private static void factory(String s, int shell) {
        begin("factory" + s);
        // Apron: a black deck sloping to the ground in front, with the turntable set into it.
        box(RUBBER, -44F, 0F, -44F, 44F, 1F, 30F);
        plate(RUBBER, -44F, 44F, 30F, 0F, 55F, 0F, 55F, 0.3F, 30F, 1F);
        tube(METAL, 1, 0, 0, 2F, 1F, 1.8F, 30F, 16);
        tube(BLACK, 1, 0, 0, 2F, 1.8F, 2F, 25F, 16);
        box(STEEL, -24F, 2F, 1.2F, 24F, 2.2F, 2.8F);
        for (int side = -1; side <= 1; side += 2) {
            for (float z = -6F; z <= 46F; z += 13F) box(RED, side * 36F, 1F, z, side * 38F, 1.6F, z + 3F);
        }
        // The armoured shed at the back: thick sides, back wall and a chamfered roof.
        for (int side = -1; side <= 1; side += 2) {
            float a = side * 38F, b = side * 54F;
            plate(shell, Math.min(a, b), Math.max(a, b), -55F, 0F, -10F, 0F, -4F, 12F, -4F, 44F, -12F, 50F, -50F, 50F, -55F, 42F);
            plate(shell, side * 54F, side * 56F, -48F, 4F, -18F, 4F, -10F, 20F, -16F, 40F, -46F, 40F);
            box(BLACK, side * 54.5F, 14F, -8.5F, side * 55.5F, 20F, -4F);
            box(STEEL, side * 38.2F, 6F, -8F, side * 39F, 42F, -6F);
        }
        box(shell, -38F, 0F, -55F, 38F, 46F, -46F);
        for (float x = -30F; x <= 22F; x += 17F) box(BLACK, x, 6F, -46F, x + 8F, 34F, -45F);
        wedge(shell, 54F, 46F, -55F, -4F, 42F, 60F, -48F, -12F);
        box(BLACK, -38F, 42F, -6F, 38F, 47F, -3F);
        roofSign(GDA_TAN, 60.1F, -40F, -20F, 20F);
        // The orange gantry over the doorway.
        for (int side = -1; side <= 1; side += 2) {
            box(ORANGE, side * 28F, 5F, -2F, side * 33F, 42F, 3F);
            plate(ORANGE, side * 27F, side * 34F, -5F, 1F, 8F, 1F, 5F, 9F, -3F, 9F);
            box(BLACK, side * 27.5F, 18F, -2.5F, side * 33.5F, 21F, 3.5F);
        }
        box(ORANGE, -30F, 40F, -2F, 30F, 45F, 3F);
    }


    private static void factoryExtras() {
        begin("teeth");                                         // level 2 up: grey wedges along the apron
        for (float x = -34F; x <= 30F; x += 16F) plate(STEEL, x, x + 4F, 50F, 0F, 56F, 0F, 52F, 6F);
        for (int side = -1; side <= 1; side += 2) {
            for (float z = 2F; z <= 34F; z += 16F) {
                plate(STEEL, side * 44F, side * 48F, z, 0F, z + 7F, 0F, z + 3F, 5F);
            }
        }
        begin("braces");                                        // level 3 up: hazard sleeves on the gantry
        for (int side = -1; side <= 1; side += 2) {
            box(ORANGE, side * 26.5F, 14F, -3F, side * 34.5F, 30F, 4F);
            box(HAZARD, side * 26.3F, 17F, 4F, side * 34.7F, 27F, 4.4F);
            box(ORANGE, side * 24F, 0F, 6F, side * 37F, 5F, 13F);
        }
        begin("carriage");                                      // the tool that runs along the crossbar
        box(YELLOW, -6F, 39F, -1F, 6F, 43F, 4F);
        box(METAL, -1.5F, 37F, 0F, 1.5F, 39F, 3F);
        box(ORANGE, -4F, 36F, -1F, 4F, 37.5F, 4F);
        begin("antenna");                                       // standard level 5
        tube(BLACK, 1, -46F, 0, -30F, 50F, 74F, 3F, 8);
        tube(METAL, 1, -46F, 0, -30F, 74F, 88F, 1F, 6);
        box(RED, -47.4F, 88F, -31.4F, -44.6F, 91F, -28.6F);
        begin("dish");                                          // laser Mk II
        tube(BLACK, 1, -34F, 0, -34F, 56F, 66F, 3F, 8);
        tube(WHITE, 1, -34F, 0, -34F, 66F, 70F, 13F, 12);
        tube(STEEL, 1, -34F, 0, -34F, 70F, 71F, 9F, 12);
        box(BLACK, -36F, 71F, -36F, -32F, 75F, -32F);
        begin("redstrip");                                      // laser shed running lights
        for (int side = -1; side <= 1; side += 2) box(RED, side * 44F, 0.5F, 20F, side * 45F, 2F, 50F);
    }
}
