package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of the Erad MK3 in model pixels: standing on y = 0, the big hatch facing +z.
 * Parts: "shell", "hatch" (origin at its hinge), "flap" (origin at its hinge, faces +z), "ring".
 * The texture is a 4 by 4 sheet of flat painted tiles.
 */
public final class EradMesh {
    public static final int WHITE = 0, GREY = 1, ORANGE = 2, NAVY = 3, DARK = 4, BLACK = 5, LAMP = 6, STAR = 7,
            STEEL = 8, RED = 9, DUST = 10, TREAD = 11;
    public static final float HINGE_Y = 9F, HINGE_Z = 22F, FLAP_Y = 19F, FLAP_RADIUS = 27F, FLAP_ANGLE = 62F;
    /** Degrees the big hatch swings so that its tip rests on the ground. */
    public static final float HATCH_SWING = 100F;

    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new HashMap<>();
    private static List<Quad> current;
    // Height and radius of each ring of the hull, bottom to top.
    private static final float[][] PROFILE = {{3, 14}, {9, 22}, {19, 27}, {31, 28}, {42, 25}, {51, 18}, {58, 9}};
    private static final int[] BANDS = {NAVY, NAVY, GREY, WHITE, WHITE, ORANGE};
    private static final float STEP = 30F; // twelve sides

    private EradMesh() {}

    public static List<Quad> part(String name) {
        if (PARTS.isEmpty()) build();
        return PARTS.getOrDefault(name, List.of());
    }

    private static float[] v(float x, float y, float z) {
        return new float[]{x, y, z};
    }

    private static float[] polar(float degrees, float radius, float y) {
        double a = Math.toRadians(degrees);
        return v((float) Math.sin(a) * radius, y, (float) Math.cos(a) * radius);
    }

    private static void quad(int tile, float[] a, float[] b, float[] c, float[] d) {
        float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        float vx = d[0] - a[0], vy = d[1] - a[1], vz = d[2] - a[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float n = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (n < 1.0E-4F) { nx = 0; ny = 1; nz = 0; n = 1; }
        float u0 = (tile % 4) / 4F + 0.002F, v0 = (tile / 4) / 4F + 0.002F, u1 = u0 + 0.246F, v1 = v0 + 0.246F;
        float[] p = {a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]};
        current.add(new Quad(p, new float[]{u0, v1, u1, v1, u1, v0, u0, v0}, nx / n, ny / n, nz / n, tile == LAMP));
    }

    /** A solid between two four-cornered ends. */
    private static void solid(int tile, float[][] a, float[][] b) {
        quad(tile, a[0], a[3], a[2], a[1]);
        quad(tile, b[0], b[1], b[2], b[3]);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            quad(tile, a[i], a[j], b[j], b[i]);
        }
    }

    private static void box(int tile, float x0, float y0, float z0, float x1, float y1, float z1) {
        solid(tile, new float[][]{v(x0, y0, z0), v(x1, y0, z0), v(x1, y1, z0), v(x0, y1, z0)},
                new float[][]{v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1), v(x0, y1, z1)});
    }

    /** A thick curved panel covering one twelfth of the hull between two rings. */
    private static void panel(int outer, float azimuth, float y0, float r0, float y1, float r1, float oy, float oz) {
        float a = azimuth - STEP / 2, b = azimuth + STEP / 2;
        float[] p0 = polar(a, r0, y0), p1 = polar(b, r0, y0), p2 = polar(b, r1, y1), p3 = polar(a, r1, y1);
        float[] q0 = polar(a, r0 - 2, y0), q1 = polar(b, r0 - 2, y0), q2 = polar(b, r1 - 2, y1), q3 = polar(a, r1 - 2, y1);
        for (float[] c : new float[][]{p0, p1, p2, p3, q0, q1, q2, q3}) { c[1] -= oy; c[2] -= oz; }
        quad(outer, p0, p1, p2, p3);
        quad(DARK, q1, q0, q3, q2);
        quad(BLACK, q0, q1, p1, p0); // the lips, so the wall has thickness at the doorway
        quad(BLACK, p3, p2, q2, q3);
        quad(BLACK, q0, p0, p3, q3);
        quad(BLACK, p1, q1, q2, p2);
    }

    private static void build() {
        // ---- the hull, open at the front for the hatch
        current = new ArrayList<>();
        PARTS.put("shell", current);
        for (int side = 0; side < 12; side++) {
            float azimuth = side * STEP;
            boolean front = side == 0 || side == 1 || side == 11;
            for (int i = 0; i < PROFILE.length - 1; i++) {
                if (front && i >= 1 && i <= 3) continue; // the doorway
                int tile = i == 2 && side % 3 == 0 ? ORANGE : BANDS[i];
                panel(tile, azimuth, PROFILE[i][0], PROFILE[i][1], PROFILE[i + 1][0], PROFILE[i + 1][1], 0, 0);
            }
            // roof and belly
            quad(WHITE, polar(azimuth - 15, 9, 58), polar(azimuth + 15, 9, 58), v(0, 64, 0), v(0, 64, 0));
            quad(BLACK, polar(azimuth + 15, 14, 3), polar(azimuth - 15, 14, 3), v(0, 2, 0), v(0, 2, 0));
            quad(TREAD, polar(azimuth - 15, 20, 9), polar(azimuth + 15, 20, 9), v(0, 9, 0), v(0, 9, 0)); // deck
        }
        // Orange door frame
        for (int s = -1; s <= 1; s += 2) {
            float[][] line = {{9, 23}, {19, 28}, {31, 29}, {42, 26}};
            for (int i = 0; i < 3; i++) {
                float[] a = polar(s * 45F, line[i][1], line[i][0]), b = polar(s * 45F, line[i + 1][1], line[i + 1][0]);
                solid(ORANGE, new float[][]{v(a[0] - 2, a[1], a[2] - 2), v(a[0] + 2, a[1], a[2] - 2), v(a[0] + 2, a[1], a[2] + 1.5F), v(a[0] - 2, a[1], a[2] + 1.5F)},
                        new float[][]{v(b[0] - 2, b[1], b[2] - 2), v(b[0] + 2, b[1], b[2] - 2), v(b[0] + 2, b[1], b[2] + 1.5F), v(b[0] - 2, b[1], b[2] + 1.5F)});
            }
        }
        box(ORANGE, -16, 42, 16, 16, 46, 22); // lintel
        box(LAMP, -5, 43, 22, 5, 45, 22.6F);
        // Three tall pointed armour fins around the crown, and the thin mast of the reference
        for (float azimuth : new float[]{180F, 72F, -72F}) fin(azimuth);
        float[] mast = polar(-105F, 24, 40);
        box(STEEL, mast[0] - 1, 40, mast[2] - 1, mast[0] + 1, 90, mast[2] + 1);
        box(RED, mast[0] - 1.5F, 90, mast[2] - 1.5F, mast[0] + 1.5F, 93, mast[2] + 1.5F);
        // Orange thruster blocks with a yellow hex lamp, and four stubby feet
        for (int s = -1; s <= 1; s += 2) {
            float x0 = s * 24, x1 = s * 34;
            box(ORANGE, Math.min(x0, x1), 14, -10, Math.max(x0, x1), 36, 8);
            box(GREY, Math.min(x0, x1) + 1, 36, -8, Math.max(x0, x1) - 1, 40, 6);
            box(BLACK, Math.min(x0, x1) + 2, 9, -7, Math.max(x0, x1) - 2, 14, 5);
            box(LAMP, s > 0 ? 34 : -34.6F, 22, -4, s > 0 ? 34.6F : -34, 29, 2);
            box(WHITE, s > 0 ? 17 : -26, 30, -27, s > 0 ? 26 : -17, 46, -17); // rear shoulder pods
        }
        for (float azimuth : new float[]{55F, -55F, 135F, -135F}) {
            float[] top = polar(azimuth, 19, 12), foot = polar(azimuth, 29, 0);
            solid(NAVY, new float[][]{v(top[0] - 4, 8, top[2] - 4), v(top[0] + 4, 8, top[2] - 4), v(top[0] + 4, 16, top[2] + 4), v(top[0] - 4, 16, top[2] + 4)},
                    new float[][]{v(foot[0] - 3, 0, foot[2] - 3), v(foot[0] + 3, 0, foot[2] - 3), v(foot[0] + 3, 4, foot[2] + 3), v(foot[0] - 3, 4, foot[2] + 3)});
            box(BLACK, foot[0] - 5, 0, foot[2] - 5, foot[0] + 5, 2, foot[2] + 5);
        }
        box(STAR, -8, 46, -23.5F, 8, 56, -21);              // our own stencil, on the back
        for (int s = -1; s <= 1; s += 2) box(RED, s * 10 - 2, 12, -26.5F, s * 10 + 2, 15, -24);

        // ---- the big hatch: the three front panels, with a ramp lining inside
        current = new ArrayList<>();
        PARTS.put("hatch", current);
        for (int side = -1; side <= 1; side++) {
            for (int i = 1; i <= 3; i++) {
                panel(i == 3 ? WHITE : i == 2 ? GREY : NAVY, side * STEP, PROFILE[i][0], PROFILE[i][1],
                        PROFILE[i + 1][0], PROFILE[i + 1][1], HINGE_Y, HINGE_Z);
            }
        }
        box(ORANGE, -9, 14, 5.5F, 9, 19, 7.5F);
        box(STAR, -6, 21, 5, 6, 30, 6.8F);
        for (int i = 0; i < 6; i++) box(TREAD, -13, 3 + i * 5, -4F, 13, 5 + i * 5, -1.5F); // grips
        for (int s = -1; s <= 1; s += 2) box(STEEL, s * 15 - 1, 0, -3, s * 15 + 1, 30, 0);

        // ---- a side flap, drawn twice; its origin is the hinge and it faces +z
        current = new ArrayList<>();
        PARTS.put("flap", current);
        solid(WHITE, new float[][]{v(-7, 0, 0), v(7, 0, 0), v(7, 0, 2.5F), v(-7, 0, 2.5F)},
                new float[][]{v(-5, 22, -2), v(5, 22, -2), v(5, 22, 0.5F), v(-5, 22, 0.5F)});
        box(ORANGE, -5, 6, 2F, 5, 10, 3.2F);
        box(BLACK, -7, -1.5F, -0.5F, 7, 1, 3);

        // ---- the shockwave ring, radius 16
        current = new ArrayList<>();
        PARTS.put("ring", current);
        for (int i = 0; i < 24; i++) {
            float a = i * 15F, b = a + 15F;
            quad(DUST, polar(a, 16, 1.5F), polar(b, 16, 1.5F), polar(b, 14, 1.5F), polar(a, 14, 1.5F));
        }
    }

    /** A flat pointed plate leaning in over the crown. */
    private static void fin(float azimuth) {
        double a = Math.toRadians(azimuth);
        float ox = (float) Math.sin(a), oz = (float) Math.cos(a), sx = oz, sz = -ox;
        float[][] base = slice(ox, oz, sx, sz, 24, 36, 9), middle = slice(ox, oz, sx, sz, 19, 62, 7),
                tip = slice(ox, oz, sx, sz, 9, 86, 0.6F);
        solid(WHITE, base, middle);
        solid(WHITE, middle, tip);
        float[][] edge = slice(ox, oz, sx, sz, 26, 36, 2), edgeTop = slice(ox, oz, sx, sz, 20.8F, 62, 1.5F);
        solid(ORANGE, edge, edgeTop); // spine stripe
    }

    private static float[][] slice(float ox, float oz, float sx, float sz, float radius, float y, float half) {
        float cx = ox * radius, cz = oz * radius;
        return new float[][]{v(cx - sx * half - ox * 1.5F, y, cz - sz * half - oz * 1.5F), v(cx + sx * half - ox * 1.5F, y, cz + sz * half - oz * 1.5F),
                v(cx + sx * half + ox * 1.5F, y, cz + sz * half + oz * 1.5F), v(cx - sx * half + ox * 1.5F, y, cz - sz * half + oz * 1.5F)};
    }
}
