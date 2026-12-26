package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The howitzer's geometry, in model pixels (16 to a block), measured off the reference drawing.
 * +z is the way the gun points. No Minecraft types, so the model can be previewed outside the game.
 */
public final class ArtilleryMesh {
    /** Tiles of artillery.png, four to a row. */
    public static final int OLIVE = 0, DARK = 1, GUNMETAL = 2, GREY = 3, BLACK = 4, STEEL = 5, BRASS = 6, RED = 7, GLOW = 8,
            STONE = 9, HAZARD = 10;
    /** Where the barrel turns, above and behind the middle of the base. */
    public static final float PIVOT_Y = 40F, PIVOT_Z = -2F;
    public static final float MUZZLE = 59F;

    /** Four corners as x,y,z triples, matching texture coordinates, a normal and a glow flag. */
    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new HashMap<>();
    private static List<Quad> current;
    private static float[] centre;

    private ArtilleryMesh() {}

    public static List<Quad> part(String name) {
        return PARTS.getOrDefault(name, List.of());
    }

    private static void begin(String name) {
        current = PARTS.computeIfAbsent(name, key -> new ArrayList<>());
    }

    // ---------------- shapes ----------------

    private static void quad(int mat, float[] a, float[] b, float[] c, float[] d) {
        float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        float vx = d[0] - a[0], vy = d[1] - a[1], vz = d[2] - a[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1e-5F) return;
        // The normal must point away from the middle of the solid, or the lighting turns inside out.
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
        // One texel per model pixel, up to the size of a tile.
        float w = Math.max(2F, Math.min(16F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz))) / 64F;
        float h = Math.max(2F, Math.min(16F, (float) Math.sqrt(vx * vx + vy * vy + vz * vz))) / 64F;
        float u = (mat % 4) / 4F, v = (mat / 4) / 4F;
        current.add(new Quad(new float[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]},
                new float[]{u, v, u + w, v, u + w, v + h, u, v + h},
                nx / length, ny / length, nz / length, mat == GLOW));
    }

    private static float[] v(double x, double y, double z) {
        return new float[]{(float) x, (float) y, (float) z};
    }

    /** A solid between two outlines with the same number of points. Both run counter clockwise seen from the far end. */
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
        for (int i = 1; i + 1 < n; i++) {
            quad(cap, far[0], far[i], far[i + 1], far[i + 1]);
            quad(cap, near[0], near[i + 1], near[i], near[i]);
        }
    }

    /** A many sided tube along z (axis 2), y (axis 1) or x (axis 0), from one end to the other. */
    private static void tube(int mat, int cap, int axis, float cx, float cy, float cz, float from, float to,
                             float r0, float r1, int sides) {
        float[][] near = new float[sides][], far = new float[sides][];
        for (int i = 0; i < sides; i++) {
            double angle = 2 * Math.PI * (i + 0.5) / sides;
            double a = Math.cos(angle), b = Math.sin(angle);
            if (axis == 2) {
                near[i] = v(cx + a * r0, cy + b * r0, from);
                far[i] = v(cx + a * r1, cy + b * r1, to);
            } else if (axis == 1) {
                near[i] = v(cx + b * r0, from, cz + a * r0);
                far[i] = v(cx + b * r1, to, cz + a * r1);
            } else {
                near[i] = v(from, cy + a * r0, cz + b * r0);
                far[i] = v(to, cy + a * r1, cz + b * r1);
            }
        }
        loft(mat, cap, near, far);
    }

    private static void box(int mat, float x0, float y0, float z0, float x1, float y1, float z1) {
        loft(mat, mat, new float[][]{v(x0, y0, z0), v(x1, y0, z0), v(x1, y1, z0), v(x0, y1, z0)},
                new float[][]{v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1), v(x0, y1, z1)});
    }

    /** A flat plate cut to a convex outline of z,y points (clockwise on a z right, y up drawing), x0 to x1 thick. */
    private static void plate(int mat, float x0, float x1, float... zy) {
        int n = zy.length / 2;
        float[][] near = new float[n][], far = new float[n][];
        for (int i = 0; i < n; i++) {
            near[i] = v(x0, zy[i * 2 + 1], zy[i * 2]);
            far[i] = v(x1, zy[i * 2 + 1], zy[i * 2]);
        }
        loft(mat, mat, near, far);
    }

    /** A square block with its corners cut off; half is the half width. */
    private static float[][] octagon(float half, float cut, float y) {
        float c = half - cut;
        return new float[][]{v(-c, y, half), v(c, y, half), v(half, y, c), v(half, y, -c),
                v(c, y, -half), v(-c, y, -half), v(-half, y, -c), v(-half, y, c)};
    }

    private static void slab(int side, int top, float half0, float y0, float half1, float y1) {
        loft(side, top, octagon(half0, half0 * 0.42F, y0), octagon(half1, half1 * 0.42F, y1));
    }

    /** A blade standing out from the base, turned to the given heading. */
    private static void fin(float degrees, float inner, float outerBottom, float outerTop, float height, float half) {
        double a = Math.toRadians(degrees), s = Math.sin(a), c = Math.cos(a);
        float[][] left = new float[4][], right = new float[4][];
        float[][] zy = {{inner, 0}, {inner, height}, {outerTop, height}, {outerBottom, 0}};
        for (int i = 0; i < 4; i++) {
            float z = zy[i][0], y = zy[i][1];
            left[i] = v(-half * c + z * s, y, half * s + z * c);
            right[i] = v(half * c + z * s, y, -half * s + z * c);
        }
        loft(GREY, GREY, left, right);
    }

    // ---------------- the model ----------------

    static {
        // Fixed base: glowing skirt, dark drum, olive shoulder.
        begin("base");
        slab(GLOW, BLACK, 20.8F, 0F, 20.8F, 1.3F);
        slab(DARK, DARK, 21.4F, 1.3F, 21.4F, 13.5F);
        slab(BLACK, BLACK, 21.9F, 13.5F, 21.9F, 14.6F);
        slab(OLIVE, OLIVE, 21.2F, 14.6F, 18.6F, 20F);
        for (int i = 0; i < 4; i++) {
            fin(i * 90F, 16F, 22.9F, 22.9F, 21.4F, 2.2F);           // square posts on the flats
            fin(i * 90F + 45F, 13F, 25.4F, 18.6F, 21F, 0.9F);   // thin slanted braces on the corners
        }

        // Turntable, turns with the gun.
        begin("turntable");
        tube(GREY, GREY, 1, 0, 0, 0, 20F, 23F, 13.8F, 13.8F, 16);
        tube(GREY, GUNMETAL, 1, 0, 0, 0, 23F, 27F, 12.8F, 11.6F, 16);

        // Cheeks that carry the trunnions.
        begin("mount");
        for (int side = -1; side <= 1; side += 2) {
            float x0 = side < 0 ? -8.4F : 5.2F, x1 = x0 + 3.2F;
            plate(OLIVE, x0, x1, -10.5F, 27F, -10.5F, 39F, -7.5F, 45F, 0F, 45F, 4F, 36F, 6F, 27F);
            plate(DARK, x0 - 0.3F, x1 + 0.3F, -9F, 27F, -8F, 34F, 1F, 34F, 4F, 27F);
            tube(DARK, GUNMETAL, 0, 0, PIVOT_Y, PIVOT_Z, side * 8.2F, side * 9.8F, 2.3F, 2.3F, 10);
            tube(DARK, GUNMETAL, 0, 0, 33F, -10F, side * 8F, side * 11F, 1.8F, 1.8F, 8);   // traverse wheel hub
        }
        box(BLACK, -5.2F, 27F, -8F, 5.2F, 31F, 4F);

        // The sliding barrel. Origin at the pivot, barrel along +z, +y is the top of the tube.
        begin("barrel");
        tube(GUNMETAL, BLACK, 2, 0, 0, 0, -3F, 20F, 2.5F, 2.5F, 10);
        tube(GREY, GUNMETAL, 2, 0, 0, 0, 20F, 36F, 4.1F, 4.1F, 12);
        tube(GUNMETAL, GUNMETAL, 2, 0, 0, 0, 36F, 45F, 2.8F, 2.7F, 10);
        tube(GUNMETAL, GUNMETAL, 2, 0, 0, 0, 44F, 47F, 3F, 4.6F, 12);
        tube(GUNMETAL, BLACK, 2, 0, 0, 0, 47F, MUZZLE, 4.6F, 4.6F, 12);
        tube(BLACK, BLACK, 2, 0, 0, 0, MUZZLE, MUZZLE + 0.2F, 2.8F, 2.8F, 12);           // the bore
        box(OLIVE, -5F, -5F, -9F, 5F, 5F, 5F);                                            // breech housing
        box(BLACK, -5.3F, -5.3F, -2F, 5.3F, 5.3F, 0F);
        box(DARK, -3.6F, -8.6F, -7F, 3.6F, -5F, 2F);
        tube(BLACK, BLACK, 2, 0, 0, 0, -9.2F, -8.9F, 2.6F, 2.6F, 10);                     // open chamber

        // The cradle the barrel slides in.
        begin("cradle");
        box(OLIVE, -4.6F, -4.4F, 5F, 4.6F, 4.4F, 16F);
        box(DARK, -4.9F, -1.6F, 6F, 4.9F, 1.6F, 15F);
        tube(DARK, GUNMETAL, 1, 0, 0, 12.5F, 4.4F, 8.6F, 1.8F, 1.8F, 8);                  // sight knob
        tube(BLACK, GUNMETAL, 1, 0, 0, 12.5F, 8.6F, 9.8F, 2.2F, 2.2F, 8);
        tube(GUNMETAL, GREY, 2, 0, -6.6F, 0, 2F, 33F, 2.2F, 2.2F, 10);                    // recuperator
        tube(GREY, BLACK, 2, 0, -6.6F, 0, 33F, 36.5F, 2.6F, 2.6F, 10);
        box(DARK, -2F, -6.6F, 8F, 2F, -2F, 11F);
        box(DARK, -2F, -6.6F, 26F, 2F, -3F, 28F);

        begin("breechblock"); // drops to open
        box(GUNMETAL, -3.4F, -3.4F, -11.4F, 3.4F, 3.4F, -9.3F);
        box(STEEL, -1F, -2.6F, -12.2F, 1F, 2.6F, -11.4F);

        // Hydraulic legs, one unit long along +y; stretched between their ends when drawn.
        begin("strut_low");
        tube(GREY, GREY, 1, 0, 0, 0, 0F, 0.62F, 2.2F, 2.2F, 8);
        tube(GUNMETAL, STEEL, 1, 0, 0, 0, 0.62F, 1F, 1.4F, 1.4F, 8);
        begin("strut_high");
        tube(GREY, GREY, 1, 0, 0, 0, 0F, 1F, 1.8F, 1.8F, 8);

        begin("casing"); // the spent case that drops out
        tube(BRASS, BLACK, 2, 0, 0, 0, -3F, 3F, 2.4F, 2.4F, 10);

        begin("tray"); // carries the next shell up to the breech
        box(GUNMETAL, -3.2F, -3.6F, -6F, 3.2F, -2.4F, 5F);
        box(DARK, -3.2F, -2.4F, -6F, -2.4F, -0.6F, 5F);
        box(DARK, 2.4F, -2.4F, -6F, 3.2F, -0.6F, 5F);

        begin("shell"); // centred, nose towards +z
        tube(BRASS, BRASS, 2, 0, 0, 0, -7F, -3F, 2.4F, 2.4F, 10);
        tube(DARK, DARK, 2, 0, 0, 0, -3F, 3F, 2.4F, 2.4F, 10);
        tube(RED, RED, 2, 0, 0, 0, 1F, 2F, 2.55F, 2.55F, 10);
        tube(GUNMETAL, STEEL, 2, 0, 0, 0, 3F, 7.5F, 2.4F, 0.4F, 10);
        silo();
    }

    // ---------------- the boulder silo ----------------

    /** Centred on the middle of its 2 by 2 footprint, ground at y = 0. */
    private static void silo() {
        begin("silo_base");
        box(DARK, -16F, 0F, -16F, 16F, 2F, 16F);                      // apron
        for (int i = 0; i < 4; i++) {                                 // the four walls of the shaft housing
            turned(i, OLIVE, -13.5F, 2F, 9.6F, 9.6F, 11F, 13.5F);
            turned(i, HAZARD, -13.7F, 11F, 9.6F, 9.6F, 12F, 13.7F);
            turned(i, GREY, -8F, 2F, 13.5F, 8F, 8.5F, 15F);           // bolted armour plate
            turned(i, GUNMETAL, -6.5F, 8.5F, 13.5F, 6.5F, 10F, 14.4F);
            for (int bolt = -1; bolt <= 1; bolt += 2) {
                turned(i, STEEL, bolt * 6F - 0.6F, 3.2F, 15F, bolt * 6F + 0.6F, 4.4F, 15.5F);
                turned(i, STEEL, bolt * 6F - 0.6F, 6.2F, 15F, bolt * 6F + 0.6F, 7.4F, 15.5F);
            }
            turned(i, BLACK, -3F, 4F, 14.9F, 3F, 6.6F, 15.2F);        // vent
            turned(i, BLACK, -9.6F, 2F, 9.3F, 9.6F, 11F, 9.6F);       // shaft lining
        }
        box(BLACK, -9.4F, 2F, -9.4F, 9.4F, 2.2F, 9.4F);               // the dark at the bottom
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {                        // corner bastions with warning lamps
                box(GUNMETAL, x * 16F, 0F, z * 16F, x * 10.6F, 14F, z * 10.6F);
                box(DARK, x * 15.4F, 14F, z * 15.4F, x * 11.2F, 15F, z * 11.2F);
                tube(RED, RED, 1, x * 13.3F, 0, z * 13.3F, 15F, 16.2F, 1.1F, 0.8F, 6);
            }
        }
        for (int side = -1; side <= 1; side += 2) {                   // door rails
            box(STEEL, -16F, 12F, side * 9.9F, 16F, 12.7F, side * 11F);
        }
        tube(GUNMETAL, STEEL, 2, -15F, 6F, 0, -10.6F, 10.6F, 1.1F, 1.1F, 8);  // hydraulic lines
        tube(BRASS, STEEL, 2, -15F, 3.4F, 0, -10.6F, 10.6F, 0.7F, 0.7F, 6);
        tube(GREY, BLACK, 1, 13.3F, 0, 13.3F, 16.2F, 20F, 0.5F, 0.5F, 6);     // sensor mast
        box(DARK, 11.8F, 19F, 12.6F, 14.8F, 21F, 14F);
        box(GLOW, 12.6F, 19.6F, 14F, 14F, 20.4F, 14.2F);

        begin("silo_door"); // the half on +x; drawn a second time turned round
        box(GUNMETAL, 0.05F, 12F, -9.8F, 10F, 13.4F, 9.8F);
        box(HAZARD, 0.05F, 13.4F, -9.8F, 2.2F, 13.7F, 9.8F);
        box(GREY, 3.4F, 13.4F, -7.6F, 8.8F, 14.1F, 7.6F);
        for (int z = -1; z <= 1; z += 2) {
            box(STEEL, 4.2F, 14.1F, z * 6.6F, 8F, 14.4F, z * 5.4F);
        }
        box(BLACK, 5.4F, 14.1F, -2.4F, 6.8F, 14.9F, 2.4F);

        begin("silo_ram"); // the launch plate under the boulder
        tube(STEEL, STEEL, 1, 0, 0, 0, -8F, 3F, 2.2F, 2.2F, 8);
        tube(GUNMETAL, DARK, 1, 0, 0, 0, 3F, 4.6F, 7.2F, 7.2F, 12);

        begin("boulder"); // centred on the origin, lumpy
        float[] ys = {-7.6F, -5.2F, -1.6F, 2.4F, 5.6F, 7.4F};
        float[] rs = {3F, 6.4F, 8F, 7.6F, 5.4F, 2.4F};
        float[][][] rings = new float[ys.length][8][];
        for (int r = 0; r < ys.length; r++) {
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4 + r * 0.3;
                float lump = 1F + 0.16F * (float) Math.sin(i * 2.7 + r * 4.1) + 0.08F * (float) Math.cos(i * 5.3 - r);
                rings[r][i] = v(Math.sin(angle) * rs[r] * lump, ys[r] + Math.sin(i * 3.1 + r) * 0.7,
                        Math.cos(angle) * rs[r] * lump);
            }
        }
        for (int r = 0; r + 1 < ys.length; r++) loft(STONE, STONE, rings[r], rings[r + 1]);
    }

    /** A box given as if it faced +z, then turned a quarter turn {@code turns} times. */
    private static void turned(int turns, int mat, float x0, float y0, float z0, float x1, float y1, float z1) {
        for (int i = 0; i < turns; i++) {
            float a = z0, b = z1, c = -x1, d = -x0;
            x0 = a;
            x1 = b;
            z0 = c;
            z1 = d;
        }
        box(mat, x0, y0, z0, x1, y1, z1);
    }

    // ---------------- the moving joints ----------------

    /** y and z of a point fixed to the barrel (along the tube, above it), for a given elevation. */
    public static float[] onBarrel(float pitch, float along, float above) {
        double a = Math.toRadians(pitch), s = Math.sin(a), c = Math.cos(a);
        return new float[]{(float) (PIVOT_Y + along * s + above * c), (float) (PIVOT_Z + along * c - above * s)};
    }

    /** The two pairs of legs: x, bottom y, bottom z, top y, top z, which part. */
    public static List<float[]> struts(float pitch) {
        List<float[]> out = new ArrayList<>(4);
        float[] low = onBarrel(pitch, 11.7F, -1F), high = onBarrel(pitch, 19F, -4F);
        for (int side = -1; side <= 1; side += 2) {
            out.add(new float[]{side * 6.2F, 26F, 0.5F, low[0], low[1], 0});
            out.add(new float[]{side * 4.4F, 26F, 7F, high[0], high[1], 1});
        }
        return out;
    }
}
