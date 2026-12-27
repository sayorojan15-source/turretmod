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

    /** The call-down, around the canister at the origin. age is ticks since it went off. */
    public static void beacon(Sink s, float age) {
        float countdown = WarSpec.COUNTDOWN, urgency = clamp(age / countdown), appear = clamp(age / 12F);
        boolean hot = age > countdown - 25;
        int main = hot ? ORANGE : BLUE, soft = hot ? GOLD : PALE;
        float falling = clamp((age - countdown) / WarSpec.FALL);
        float swell = 1F + falling * 2.2F;

        // a slim pillar. Until the drop it starts above the hologram, joined to the canister by a thin thread.
        float base = falling > 0 ? 0F : 6F;
        column(s, 0.32F * swell * appear, base, 48, age * 0.04F, 8, main, 80, 0);
        column(s, 0.08F * swell * appear, base, 56, -age * 0.08F, 6, WHITE, 220, 0);
        column(s, 0.025F * appear, 0.9F, base, age * 0.2F, 4, soft, 180, 180);

        // the landing mark: one graduated ring, a filling timer and the star
        float outer = 4.2F * appear, spin = age * 0.02F;
        arc(s, 0.05F, outer - 0.1F, outer, 0, TAU, 48, main, 210);
        for (int i = 0; i < 24; i++) {
            float a = spin + i * TAU / 24, in = outer - (i % 6 == 0 ? 0.6F : 0.3F);
            bar(s, 0.055F, cos(a) * in, sin(a) * in, cos(a) * (outer - 0.1F), sin(a) * (outer - 0.1F), 0.04F, soft, 170, 170);
        }
        arc(s, 0.065F, 2.9F * appear, 3.15F * appear, -(float) Math.PI / 2, -(float) Math.PI / 2 + TAU * urgency,
                Math.max(1, (int) (48 * urgency)), hot ? RED : GOLD, 220);
        emblem(s, 0.04F, 1.9F * appear, -spin * 2, soft, 75);

        // where it will come through: two rings sliding down out of the sky
        for (int i = 0; i < 2; i++) {
            float k = frac(age / 40F + i / 2F), h = 30F - 22F * k, r = (3.4F - 1.4F * k) * appear;
            arc(s, h, r - 0.14F, r, 0, TAU, 24, soft, (int) (150 * sin(k * (float) Math.PI)));
        }
    }
}
