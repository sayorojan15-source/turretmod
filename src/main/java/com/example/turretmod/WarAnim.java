package com.example.turretmod;

/**
 * Runs War Machine X's body on the client, one step a tick: a walk cycle driven by the distance really
 * covered (so planted feet do not slide), abilities on top, and everything eased so nothing snaps.
 * No Minecraft types.
 */
public final class WarAnim {
    /** Half a walk cycle's foot travel in model pixels, at a stroll and at full pace, and how high a foot lifts. */
    public static final float STRIDE = 22F, LONG_STRIDE = 30F, LIFT = 10F;

    /** How high the ground is under a spot in the machine's own frame, in pixels above its feet. */
    public interface Ground {
        float at(float x, float z);
    }

    public WarRig.Pose now = new WarRig.Pose(), old = new WarRig.Pose();
    private float phase, amount, stride = STRIDE;
    private final float[] under = new float[2];
    private boolean started, stepped;

    /** True once after a foot has come down. */
    public boolean takeStep() {
        boolean s = stepped;
        stepped = false;
        return s;
    }

    private static float wrap(float x) {
        return x - (float) Math.floor(x);
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /**
     * blocks is the distance walked this tick (below nothing when backing away), turned the degrees turned, head how far the head looks off
     * the body, since the ticks after touchdown (negative in the air).
     */
    public void tick(float blocks, float turned, float head, float since, int action, float actionAge,
                     float elevation, float time, Ground ground) {
        WarRig.Pose p = new WarRig.Pose();
        boolean landed = since >= 0;
        float moving = landed ? Math.min(1F, (Math.abs(blocks) * 16F + Math.abs(turned) * 0.25F) / 0.9F) : 0F;
        amount += (moving - amount) * 0.25F;
        float before = phase;
        // Faster walking takes longer strides rather than only quicker ones, so it never patters.
        float pace = Math.max(0F, Math.min(1F, (blocks - 0.09F) / 0.08F));
        stride += (mix(STRIDE, LONG_STRIDE, pace) - stride) * 0.15F;
        boolean back = blocks < 0F; // the same cycle run the other way, so backing off does not moonwalk
        phase = wrap(phase + (blocks * 16F + (back ? -0.25F : 0.25F) * Math.abs(turned)) / (2F * stride));
        float low = Math.min(before, phase), high = Math.max(before, phase);
        boolean footDown = high - low > 0.5F || low < 0.5F && high >= 0.5F;
        if (amount > 0.4F && footDown) stepped = true;

        float swing = (float) Math.sin(2 * Math.PI * phase) * amount;
        p.hip += -1.8F * (float) Math.cos(4 * Math.PI * phase) * amount; // low as a foot lands
        p.sway += -2.6F * swing;                                         // over the standing leg
        p.roll += 2.2F * swing;
        p.twist += 4F * (float) Math.cos(2 * Math.PI * phase) * amount;
        p.lean += 3F * amount;
        p.swing[0] += 10F * (float) Math.cos(2 * Math.PI * phase) * amount;
        p.swing[1] -= 10F * (float) Math.cos(2 * Math.PI * phase) * amount;
        for (int i = 0; i < 2; i++) {
            float at = wrap(phase + i * 0.5F), z, y = 0F;
            if (at < 0.5F) {
                z = stride * (0.5F - 2F * at);          // planted: goes back exactly as fast as the body goes on
            } else {
                float q = (at - 0.5F) * 2F;
                z = stride * (q * q * (3 - 2 * q) - 0.5F);
                y = LIFT * (float) Math.sin(Math.PI * q);
            }
            p.ankle[i][2] += z * amount;
            p.ankle[i][1] += y * amount;
            if (landed) {
                float g = Math.max(-12F, Math.min(16F, ground.at(p.ankle[i][0], p.ankle[i][2])));
                under[i] += (g - under[i]) * 0.35F;
                p.ankle[i][1] += under[i];
            }
        }
        p.hip += Math.min(0F, Math.min(under[0], under[1]));
        p.hip += (float) Math.sin(time * 0.07F) * 0.5F; // breathing
        p.lean += (float) Math.sin(time * 0.045F) * 0.8F;
        if (action == WarSpec.NONE) p.twist += Math.max(-35F, Math.min(35F, head));
        if (since < WarSpec.SETTLE) WarRig.arrive(p, since);
        else WarRig.act(p, action, actionAge, elevation);

        float k = started ? 0.72F : 1F, feet = started ? 0.85F : 1F;
        started = true;
        old = now;
        now = blend(old, p, k, feet);
    }

    /** A pose part way from a to b. */
    public static WarRig.Pose blend(WarRig.Pose a, WarRig.Pose b, float k, float feet) {
        WarRig.Pose p = new WarRig.Pose();
        p.hip = mix(a.hip, b.hip, k);
        p.sway = mix(a.sway, b.sway, k);
        p.roll = mix(a.roll, b.roll, k);
        p.hipTwist = mix(a.hipTwist, b.hipTwist, k);
        p.twist = mix(a.twist, b.twist, k);
        p.lean = mix(a.lean, b.lean, k);
        for (int i = 0; i < 2; i++) {
            p.swing[i] = mix(a.swing[i], b.swing[i], k);
            p.elbow[i] = mix(a.elbow[i], b.elbow[i], k);
            p.out[i] = mix(a.out[i], b.out[i], k);
            p.footYaw[i] = mix(a.footYaw[i], b.footYaw[i], k);
            for (int j = 0; j < 3; j++) p.ankle[i][j] = mix(a.ankle[i][j], b.ankle[i][j], feet);
        }
        p.railPitch = mix(a.railPitch, b.railPitch, k);
        p.turn = mix(a.turn, b.turn, k);
        p.hipPitch = mix(a.hipPitch, b.hipPitch, Math.max(k, 0.95F));
        for (int i = 0; i < 2; i++) p.in[i] = mix(a.in[i], b.in[i], k);
        p.railKick = mix(a.railKick, b.railKick, Math.max(k, 0.95F));
        p.podPitch = mix(a.podPitch, b.podPitch, k);
        return p;
    }
}
