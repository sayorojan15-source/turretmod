package com.example.turretmod;

/**
 * Shapes of War Machine X's drawn effects: the call-down beacon, ground cracks and lightning. Sizes in blocks.
 * No Minecraft types, so the effects can be previewed outside the game.
 */
public final class WarFx {
    /** Takes one four-cornered face. a0 is the alpha of the first two corners, a1 of the last two (0..255). */
    public interface Sink {
        void quad(float[] p, int rgb, int a0, int a1);
    }

    private static final float TAU = (float) (Math.PI * 2);
    public static final int BLUE = 0x2FA8FF, PALE = 0x9FE4FF, WHITE = 0xF4FCFF, ORANGE = 0xFF7A20, GOLD = 0xFFD060,
            RED = 0xFF3818, CHAR = 0x140E0A;

    private WarFx() {}

    private static float sin(float a) { return (float) Math.sin(a); }
    private static float cos(float a) { return (float) Math.cos(a); }
    private static float frac(float a) { return a - (float) Math.floor(a); }
    private static float clamp(float a) { return Math.max(0F, Math.min(1F, a)); }

    private static void quad(Sink s, int rgb, int a0, int a1, float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3) {
        s.quad(new float[]{x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3}, rgb, Math.max(0, Math.min(255, a0)),
                Math.max(0, Math.min(255, a1)));
    }

    /** Part of a flat ring on the ground, between two angles. */
    public static void arc(Sink s, float y, float inner, float outer, float from, float to, int steps, int rgb, int alpha) {
        for (int i = 0; i < steps; i++) {
            float a = from + (to - from) * i / steps, b = from + (to - from) * (i + 1) / steps;
            quad(s, rgb, alpha, alpha, cos(a) * outer, y, sin(a) * outer, cos(b) * outer, y, sin(b) * outer,
                    cos(b) * inner, y, sin(b) * inner, cos(a) * inner, y, sin(a) * inner);
        }
    }

    /** An open tube standing upright, fading towards the top. */
    private static void column(Sink s, float radius, float y0, float y1, float turn, int sides, int rgb, int a0, int a1) {
        for (int i = 0; i < sides; i++) {
            float a = turn + i * TAU / sides, b = turn + (i + 1) * TAU / sides;
            quad(s, rgb, a0, a1, cos(a) * radius, y0, sin(a) * radius, cos(b) * radius, y0, sin(b) * radius,
                    cos(b) * radius, y1, sin(b) * radius, cos(a) * radius, y1, sin(a) * radius);
        }
    }

    /** A flat bar on the ground from one point to another. */
    private static void bar(Sink s, float y, float x0, float z0, float x1, float z1, float half, int rgb, int a0, int a1) {
        float dx = x1 - x0, dz = z1 - z0, l = (float) Math.max(1e-4, Math.hypot(dx, dz));
        float nx = -dz / l * half, nz = dx / l * half;
        quad(s, rgb, a0, a1, x0 + nx, y, z0 + nz, x0 - nx, y, z0 - nz, x1 - nx, y, z1 - nz, x1 + nx, y, z1 + nz);
    }

    /** The star in a circle painted on its thighs, lying on the ground. */
    private static void emblem(Sink s, float y, float radius, float turn, int rgb, int alpha) {
        for (int i = 0; i < 5; i++) {
            float tip = turn + i * TAU / 5, left = tip - TAU / 10, right = tip + TAU / 10;
            float in = radius * 0.42F;
            quad(s, rgb, alpha, alpha, 0, y, 0, cos(left) * in, y, sin(left) * in,
                    cos(tip) * radius, y, sin(tip) * radius, cos(right) * in, y, sin(right) * in);
        }
    }

    /** A jagged bolt between two points, redrawn differently every couple of ticks. */
    public static void bolt(Sink s, float[] from, float[] to, float time, int seed, float jitter, float half, int rgb,
                            int alpha) {
        float[] last = from;
        int pieces = 7, frame = (int) (time / 1.5F);
        for (int i = 1; i <= pieces; i++) {
            float k = i / (float) pieces;
            float[] next = {from[0] + (to[0] - from[0]) * k, from[1] + (to[1] - from[1]) * k, from[2] + (to[2] - from[2]) * k};
            if (i < pieces) {
                for (int c = 0; c < 3; c++) next[c] += (noise(seed + i * 3 + c + frame * 41) - 0.5F) * jitter;
            }
            quad(s, rgb, alpha, alpha, last[0], last[1] - half, last[2], last[0], last[1] + half, last[2],
                    next[0], next[1] + half, next[2], next[0], next[1] - half, next[2]);
            quad(s, rgb, alpha, alpha, last[0] - half, last[1], last[2], last[0] + half, last[1], last[2],
                    next[0] + half, next[1], next[2], next[0] - half, next[1], next[2]);
            last = next;
        }
    }

    private static float noise(int n) {
        n = (n << 13) ^ n;
        return ((n * (n * n * 15731 + 789221) + 1376312589) & 0x7FFFFFFF) / 2147483647F;
    }

    /** Split ground around a heavy blow: it races out, glows, then fades. since is in ticks. */
    public static void cracks(Sink s, float since, float radius, float life, int seed) {
        if (since < 0 || since >= life) return;
        float reach = radius * clamp(since / 4F), fade = clamp((life - since) / (life * 0.4F));
        float heat = clamp(1F - since / (life * 0.6F));
        for (int i = 0; i < 11; i++) {
            float a = (i + noise(seed + i)) * TAU / 11, x = cos(a) * 0.8F, z = sin(a) * 0.8F;
            for (int k = 1; k <= 5; k++) {
                float r = 0.8F + (reach - 0.8F) * k / 5F;
                if (r <= 0.8F) break;
                float bend = (noise(seed + i * 17 + k) - 0.5F) * 0.55F;
                float nx = cos(a + bend) * r, nz = sin(a + bend) * r, wide = 0.17F * (1F - (k - 1) / 6F);
                bar(s, 0.03F, x, z, nx, nz, wide, CHAR, (int) (230 * fade), (int) (230 * fade));
                bar(s, 0.045F, x, z, nx, nz, wide * 0.45F, heat > 0.5F ? GOLD : ORANGE, (int) (255 * heat),
                        (int) (255 * heat));
                x = nx;
                z = nz;
            }
        }
    }

    /** The whole call-down, around the canister at the origin. age is ticks since it went off. */
    public static void beacon(Sink s, float age) {
        float countdown = WarSpec.COUNTDOWN, urgency = clamp(age / countdown), appear = clamp(age / 12F);
        boolean hot = age > countdown - 25;
        int main = hot ? ORANGE : BLUE, soft = hot ? GOLD : PALE;
        float flash = 0.5F + 0.5F * sin(age * (0.35F + urgency * 0.9F));
        float falling = clamp((age - countdown) / WarSpec.FALL);
        float swell = 1F + falling * 2.2F;

        // the pillar: three nested tubes, with bright bands running up it. Until the drop it starts above the
        // hologram, joined to the canister by a thin thread, so that the hologram stays clear to see.
        float base = falling > 0 ? 0F : 6F;
        column(s, 0.75F * swell * appear, base, 50, age * 0.04F, 10, main, (int) (60 + 30 * flash), 0);
        column(s, 0.38F * swell * appear, base, 57, -age * 0.07F, 8, soft, 130, 0);
        column(s, 0.11F * swell * appear, base, 62, age * 0.11F, 6, WHITE, 255, 20);
        column(s, 0.035F * appear, 0.9F, base, age * 0.2F, 4, soft, 210, 210);
        for (int i = 0; i < 5; i++) {
            float h = base + frac(age / 30F + i / 5F) * 20F;
            column(s, 0.9F * swell * appear, h, h + 0.35F, 0, 12, soft, (int) (170 * (1F - (h - base) / 20F)), 0);
        }

        // two ribbons winding up round it
        for (int strand = 0; strand < 2; strand++) {
            for (int i = 0; i < 40; i++) {
                float h = i * 0.28F, next = h + 0.28F;
                float a = h * 1.3F - age * 0.28F + strand * (float) Math.PI, b = next * 1.3F - age * 0.28F + strand * (float) Math.PI;
                float r = (2.3F - h * 0.1F) * appear, q = (2.3F - next * 0.1F) * appear;
                quad(s, strand == 0 ? soft : main, (int) (230 * (1F - i / 40F)), (int) (230 * (1F - i / 40F)),
                        cos(a) * r, h, sin(a) * r, cos(a) * r, h + 0.2F, sin(a) * r,
                        cos(b) * q, next + 0.2F, sin(b) * q, cos(b) * q, next, sin(b) * q);
            }
        }

        // the landing mark: graduated outer ring, turning dashes, a filling timer and arrows closing in
        float outer = 5.6F * appear, spin = age * 0.025F;
        arc(s, 0.05F, outer - 0.16F, outer, 0, TAU, 48, main, 220);
        arc(s, 0.05F, outer + 0.22F, outer + 0.3F, 0, TAU, 48, main, 110);
        for (int i = 0; i < 48; i++) {
            float a = spin + i * TAU / 48, in = outer - (i % 4 == 0 ? 0.75F : 0.42F);
            bar(s, 0.055F, cos(a) * in, sin(a) * in, cos(a) * (outer - 0.16F), sin(a) * (outer - 0.16F), 0.05F, soft, 200, 200);
        }
        for (int i = 0; i < 8; i++) {
            float a = -spin * 3 + i * TAU / 8;
            arc(s, 0.06F, 3.55F * appear, 3.85F * appear, a, a + TAU / 14, 3, main, 210);
        }
        arc(s, 0.065F, 4.2F * appear, 4.6F * appear, -(float) Math.PI / 2, -(float) Math.PI / 2 + TAU * urgency,
                Math.max(1, (int) (48 * urgency)), hot ? RED : GOLD, 240);
        arc(s, 0.07F, 2.3F * appear, 2.42F * appear, 0, TAU, 32, soft, 180);
        emblem(s, 0.04F, 2.25F * appear, -spin * 2, soft, (int) (70 + 60 * flash));
        for (int i = 0; i < 4; i++) {
            float a = i * TAU / 4 + (float) Math.PI / 4, k = frac(age / (hot ? 10F : 20F));
            float r = (8F - 4.6F * k) * appear;
            for (int side = -1; side <= 1; side += 2) {
                bar(s, 0.08F, cos(a) * r, sin(a) * r, cos(a + side * 0.13F) * (r + 0.75F), sin(a + side * 0.13F) * (r + 0.75F),
                        0.13F, soft, (int) (255 * (1F - k * 0.4F)), (int) (90 * (1F - k)));
            }
        }
        for (int i = 0; i < 3; i++) { // ripples running outwards
            float k = frac(age / 26F + i / 3F);
            arc(s, 0.09F, 7.5F * k, 7.5F * k + 0.25F, 0, TAU, 40, main, (int) (150 * (1F - k) * appear));
        }
        // a low wall of light round the mark
        column(s, outer, 0, 0.9F + 0.5F * flash, spin, 32, main, (int) (90 * appear), 0);

        // where it will come through: rings stacked in the sky, sliding down
        for (int i = 0; i < 4; i++) {
            float k = frac(age / 34F + i / 4F), h = 34F - 26F * k, r = (4.2F - 2F * k) * appear;
            arc(s, h, r - 0.2F, r, spin * 4 + i, spin * 4 + i + TAU, 24, soft, (int) (190 * sin(k * (float) Math.PI)));
        }
        // lightning licking up from the canister as the time runs out
        for (int i = 0; i < (int) (2 + urgency * 4); i++) {
            float a = i * 2.4F + (int) (age / 3F) * 1.7F;
            bolt(s, new float[]{0, 0.9F, 0}, new float[]{cos(a) * (1.2F + i * 0.35F), 0.1F, sin(a) * (1.2F + i * 0.35F)},
                    age, i * 97, 0.7F, 0.03F, soft, 220);
        }
    }
}
