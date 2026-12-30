package com.example.turretmod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of the Erad MK3 in model pixels, following the showcase video: a tall six sided capsule standing on
 * y = 0 with its doorway facing +z, three long white blades running up past its crown, orange pods on its flanks.
 * Parts: "shell", "door" and "cover" (both centred on their own middle, facing +z), "ring".
 * The texture is a 4 by 4 sheet of flat painted tiles.
 */
public final class EradMesh {
    public static final int WHITE = 0, GREY = 1, ORANGE = 2, NAVY = 3, DARK = 4, BLACK = 5, LAMP = 6, EMBLEM = 7,
            STEEL = 8, RED = 9, DUST = 10, HAZARD = 11, DEEP = 12;

    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new HashMap<>();
    private static List<Quad> current;
    // Height and corner radius of each ring of the hull, bottom to top.
    private static final float[][] HULL = {{5, 17}, {10, 23}, {16, 24}, {32, 22.5F}, {47, 18}, {63, 9}};
    private static final int[] BANDS = {NAVY, HAZARD, ORANGE, ORANGE, ORANGE};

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

    /** Corners go round the face; the texture's top edge runs from d to c. */
    private static void quad(int tile, float[] a, float[] b, float[] c, float[] d) {
        float ux = c[0] - a[0], uy = c[1] - a[1], uz = c[2] - a[2];
        float vx = d[0] - b[0], vy = d[1] - b[1], vz = d[2] - b[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float n = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (n < 1.0E-4F) { nx = 0; ny = 1; nz = 0; n = 1; }
        float u0 = (tile % 4) / 4F + 0.002F, v0 = (tile / 4) / 4F + 0.002F, u1 = u0 + 0.246F, v1 = v0 + 0.246F;
        float[] p = {a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]};
        current.add(new Quad(p, new float[]{u0, v1, u1, v1, u1, v0, u0, v0}, nx / n, ny / n, nz / n, tile == LAMP));
    }

    /** A solid between two four-cornered ends. */
    private static void solid(int tile, float[][] a, float[][] b) {
        quad(tile, a[1], a[0], a[3], a[2]);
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

    private static void begin(String name) {
        current = new ArrayList<>();
        PARTS.put(name, current);
    }

    private static void build() {
        hull();
        panel("door", 11F, 22F);
        panel("cover", 8F, 15F);
        begin("ring"); // a low ring of dust, radius 16
        for (int i = 0; i < 24; i++) {
            float a = i * 15F, b = a + 15F;
            quad(DUST, polar(a, 16, 1.2F), polar(b, 16, 1.2F), polar(b, 14, 1.2F), polar(a, 14, 1.2F));
        }
    }

    private static void hull() {
        begin("shell");
        for (int side = 0; side < 6; side++) {
            float a = side * 60F - 30F, b = a + 60F;
            for (int i = 0; i < HULL.length - 1; i++) {
                float y0 = HULL[i][0], r0 = HULL[i][1], y1 = HULL[i + 1][0], r1 = HULL[i + 1][1];
                boolean doorway = side == 0 && i >= 1 && i <= 3;
                if (!doorway) quad(BANDS[i], polar(a, r0, y0), polar(b, r0, y0), polar(b, r1, y1), polar(a, r1, y1));
                if (!doorway) { // the lining, seen through the doorway
                    quad(DEEP, polar(b, r0 - 1.6F, y0), polar(a, r0 - 1.6F, y0), polar(a, r1 - 1.6F, y1),
                            polar(b, r1 - 1.6F, y1));
                }
            }
            quad(BLACK, polar(b, 17, 5), polar(a, 17, 5), v(0, 5, 0), v(0, 5, 0));      // belly
            quad(DARK, polar(a, 22, 10), polar(b, 22, 10), v(0, 10, 0), v(0, 10, 0));   // the deck they crouch on
            quad(ORANGE, polar(a, 9, 63), polar(b, 9, 63), v(0, 68, 0), v(0, 68, 0));   // crown
        }
        // the doorway: a dark frame coming to a blunt point
        float[][] frame = {{10, 23}, {16, 24}, {32, 22.5F}, {47, 18}};
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 3; i++) {
                float[] p = polar(s * 30F, frame[i][1] + 0.3F, frame[i][0]), q = polar(s * 30F, frame[i + 1][1] + 0.3F, frame[i + 1][0]);
                solid(NAVY, new float[][]{v(p[0] - 1.4F, p[1], p[2] - 1.4F), v(p[0] + 1.4F, p[1], p[2] - 1.4F), v(p[0] + 1.4F, p[1], p[2] + 1.2F), v(p[0] - 1.4F, p[1], p[2] + 1.2F)},
                        new float[][]{v(q[0] - 1.4F, q[1], q[2] - 1.4F), v(q[0] + 1.4F, q[1], q[2] - 1.4F), v(q[0] + 1.4F, q[1], q[2] + 1.2F), v(q[0] - 1.4F, q[1], q[2] + 1.2F)});
            }
        }
        box(NAVY, -10, 45, 13, 10, 48, 17);
        box(LAMP, -3, 45.6F, 17, 3, 47.2F, 17.4F);
        // three long white blades, their tips capped dark; the two either side of the door carry the emblem
        for (float azimuth : new float[]{60F, -60F, 180F}) blade(azimuth, azimuth != 180F);
        // the orange pods on the flanks, each with its lamp and three dots
        for (int s = -1; s <= 1; s += 2) {
            solid(ORANGE, new float[][]{v(s * 19, 9, -9), v(s * 30, 9, -9), v(s * 29, 25, -8), v(s * 18, 29, -8)},
                    new float[][]{v(s * 19, 9, 9), v(s * 30, 9, 9), v(s * 29, 25, 8), v(s * 18, 29, 8)});
            box(NAVY, s > 0 ? 20 : -29, 5, -7, s > 0 ? 29 : -20, 9, 7);
            box(BLACK, s > 0 ? 29.4F : -30.2F, 17, -6, s > 0 ? 30.2F : -29.4F, 22, 0);
            box(LAMP, s > 0 ? 30 : -30.6F, 18.2F, -4.6F, s > 0 ? 30.6F : -30, 20.8F, -1.4F);
            for (int i = 0; i < 3; i++) box(BLACK, s > 0 ? 29.4F : -30.2F, 12, i * 3F - 0.5F, s > 0 ? 30.2F : -29.4F, 14, i * 3F + 1.5F);
        }
        // four stubby legs and the thruster bell between them
        for (float azimuth : new float[]{40F, -40F, 140F, -140F}) {
            float[] top = polar(azimuth, 18, 6), foot = polar(azimuth, 25, 0);
            solid(NAVY, new float[][]{v(foot[0] - 3.4F, 0, foot[2] - 3.4F), v(foot[0] + 3.4F, 0, foot[2] - 3.4F), v(foot[0] + 3.4F, 0, foot[2] + 3.4F), v(foot[0] - 3.4F, 0, foot[2] + 3.4F)},
                    new float[][]{v(top[0] - 3, 11, top[2] - 3), v(top[0] + 3, 11, top[2] - 3), v(top[0] + 3, 11, top[2] + 3), v(top[0] - 3, 11, top[2] + 3)});
            box(BLACK, foot[0] - 4, 0, foot[2] - 4, foot[0] + 4, 1.6F, foot[2] + 4);
        }
        for (int i = 0; i < 8; i++) {
            float a = i * 45F, b = a + 45F;
            quad(BLACK, polar(a, 10, 0.5F), polar(b, 10, 0.5F), polar(b, 7, 5), polar(a, 7, 5));
        }
    }

    /** One blade: flat, standing just off the hull, widest low down and narrowing to a capped point. */
    private static void blade(float azimuth, boolean emblem) {
        double a = Math.toRadians(azimuth);
        float ox = (float) Math.sin(a), oz = (float) Math.cos(a), sx = oz, sz = -ox;
        float[][] stations = {{13, 22.6F, 5.5F}, {24, 23.2F, 8}, {45, 19.6F, 7}, {72, 12.5F, 3.2F}, {83, 10.5F, 2}};
        for (int i = 0; i < stations.length - 1; i++) {
            solid(i == 3 ? NAVY : WHITE, slice(ox, oz, sx, sz, stations[i][1], stations[i][0], stations[i][2]),
                    slice(ox, oz, sx, sz, stations[i + 1][1], stations[i + 1][0], stations[i + 1][2]));
        }
        if (emblem) {
            float low = 23.2F + 1.75F - (30 - 24) * 3.6F / 21F, high = 23.2F + 1.75F - (43 - 24) * 3.6F / 21F;
            quad(EMBLEM, face(ox, oz, sx, sz, low, 30, -6), face(ox, oz, sx, sz, low, 30, 6),
                    face(ox, oz, sx, sz, high, 43, 6), face(ox, oz, sx, sz, high, 43, -6));
        }
    }

    private static float[] face(float ox, float oz, float sx, float sz, float radius, float y, float across) {
        return v(ox * radius + sx * across, y, oz * radius + sz * across);
    }

    private static float[][] slice(float ox, float oz, float sx, float sz, float radius, float y, float half) {
        float cx = ox * radius, cz = oz * radius;
        return new float[][]{v(cx - sx * half - ox * 1.5F, y, cz - sz * half - oz * 1.5F), v(cx + sx * half - ox * 1.5F, y, cz + sz * half - oz * 1.5F),
                v(cx + sx * half + ox * 1.5F, y, cz + sz * half + oz * 1.5F), v(cx - sx * half + ox * 1.5F, y, cz - sz * half + oz * 1.5F)};
    }

    /** A blown-off plate: a long hexagon of orange with a black square port. */
    private static void panel(String name, float w, float h) {
        begin(name);
        float[][] outline = {{-w * 0.45F, -h}, {w * 0.45F, -h}, {w, -h * 0.5F}, {w, h * 0.5F}, {w * 0.3F, h},
                {-w * 0.3F, h}, {-w, h * 0.5F}, {-w, -h * 0.5F}};
        for (int[] slab : new int[][]{{0, 1, 2, 7}, {7, 2, 3, 6}, {6, 3, 4, 5}}) {
            for (int face = -1; face <= 1; face += 2) {
                float[][] c = new float[4][];
                for (int i = 0; i < 4; i++) c[i] = v(outline[slab[i]][0], outline[slab[i]][1], face * 1.2F);
                quad(ORANGE, c[0], c[1], c[2], c[3]);
            }
        }
        for (int i = 0; i < 8; i++) {
            float[] a = outline[i], b = outline[(i + 1) % 8];
            quad(DARK, v(a[0], a[1], -1.2F), v(b[0], b[1], -1.2F), v(b[0], b[1], 1.2F), v(a[0], a[1], 1.2F));
        }
        box(BLACK, -w * 0.3F, -h * 0.05F, -1.7F, w * 0.3F, h * 0.22F, 1.7F);
        for (int s = -1; s <= 1; s += 2) box(NAVY, -w * 0.55F, s * h * 0.55F - 0.8F, -1.5F, w * 0.55F, s * h * 0.55F + 0.8F, 1.5F);
    }
}
