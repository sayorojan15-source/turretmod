package com.example.turretmod;

/**
 * Runs Alpha Predator's body on the client, one step a tick: a slow heavy walk driven by the distance really
 * covered, the ability or death on top, and a short cross fade whenever one gives way to another.
 * No Minecraft types.
 */
public final class AlphaAnim {
    public static final float STRIDE = 17F, LIFT = 8F;
    private static final int FADE = 8;

    public AlphaRig.Pose now = new AlphaRig.Pose(), old = new AlphaRig.Pose();
    private AlphaRig.Pose from;
    private float phase, amount;
    private int state = Integer.MIN_VALUE, faded = FADE;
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

    /**
     * blocks is the distance walked this tick, turned the degrees turned, head how far the head looks off the
     * body, arrived the ticks since it tore through, dying the ticks since death or -1.
     */
    public void tick(float blocks, float turned, float head, float arrived, int action, float actionAge,
                     float dying, float time) {
        AlphaRig.Pose p = new AlphaRig.Pose();
        float pixels = blocks * 16F / AlphaSpec.SCALE + Math.abs(turned) * 0.25F;
        boolean walking = dying < 0 && action == AlphaSpec.NONE && arrived >= AlphaSpec.READY - AlphaSpec.APPEAR;
        amount += ((walking ? Math.min(1F, pixels / 0.8F) : 0F) - amount) * 0.22F;
        float before = phase;
        phase = wrap(phase + pixels / (2F * STRIDE));
        if (amount > 0.4F && (phase < before || before < 0.5F && phase >= 0.5F)) stepped = true;

        float[] c = p.c;
        float swing = (float) Math.sin(2 * Math.PI * phase) * amount, beat = (float) Math.cos(2 * Math.PI * phase) * amount;
        c[AlphaRig.HIP] += -2.4F * (float) Math.cos(4 * Math.PI * phase) * amount; // drops as a foot lands
        c[AlphaRig.ROLL] += 3.5F * swing;                                          // rolls over the standing leg
        c[AlphaRig.TWIST] += 6F * beat;
        c[AlphaRig.LEAN] += 4F * amount;
        c[AlphaRig.LHZ] -= 11F * beat;
        c[AlphaRig.LHY] += 3F * Math.abs(beat);
        c[AlphaRig.GY] += 1.6F * (float) Math.sin(4 * Math.PI * phase) * amount;
        for (int i = 0; i < 2; i++) {
            float at = wrap(phase + i * 0.5F), z, y = 0F;
            if (at < 0.5F) {
                z = STRIDE * (0.5F - 2F * at);          // planted: goes back as fast as the body goes on
            } else {
                float q = (at - 0.5F) * 2F;
                z = STRIDE * (q * q * (3 - 2 * q) - 0.5F);
                y = LIFT * (float) Math.sin(Math.PI * q);
            }
            c[i == 0 ? AlphaRig.RFZ : AlphaRig.LFZ] += z * amount;
            c[i == 0 ? AlphaRig.RFY : AlphaRig.LFY] += y * amount;
        }
        c[AlphaRig.HIP] += (float) Math.sin(time * 0.06F) * 0.6F; // breathing
        c[AlphaRig.LEAN] += (float) Math.sin(time * 0.04F) * 0.9F;
        c[AlphaRig.LHY] += (float) Math.sin(time * 0.06F - 0.8F) * 1.2F;

        int next;
        if (dying >= 0) {
            next = -1;
            AlphaRig.die(p, dying);
        } else if (action != AlphaSpec.NONE) {
            next = action;
            AlphaRig.act(p, action, actionAge);
        } else if (arrived >= AlphaSpec.WARP - AlphaSpec.APPEAR - AlphaSpec.ENTRANCE_LEAD
                && arrived < AlphaSpec.READY - AlphaSpec.APPEAR) {
            next = -2;
            AlphaRig.entrance(p, arrived - (AlphaSpec.WARP - AlphaSpec.APPEAR));
        } else {
            next = 0;
            if (arrived >= AlphaSpec.READY - AlphaSpec.APPEAR) c[AlphaRig.HEADY] += Math.max(-35F, Math.min(35F, head));
        }
        if (next != state) {
            // Whatever it was doing, carry on from there rather than jumping.
            from = started && next != -2 ? now : null; // the spawn animation brings its own lead in
            faded = from == null ? FADE : 0;
            state = next;
        }
        if (faded < FADE) {
            faded++;
            float k = WarRig.ramp(faded, 0, FADE);
            AlphaRig.Pose mixed = blend(from, p, k);
            mixed.spin = p.spin;
            p = mixed;
        }
        old = started ? now : p;
        now = p;
        started = true;
    }

    /** A pose part way from a to b. */
    public static AlphaRig.Pose blend(AlphaRig.Pose a, AlphaRig.Pose b, float k) {
        AlphaRig.Pose p = new AlphaRig.Pose();
        for (int i = 0; i < p.c.length; i++) p.c[i] = a.c[i] + (b.c[i] - a.c[i]) * k;
        p.spin = a.spin + (b.spin - a.spin) * k;
        return p;
    }
}
