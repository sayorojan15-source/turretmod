package com.example.turretmod;

/** Numbers and timing for the Erad MK3 pod and its troopers. No Minecraft types, so it can be tested alone. */
public final class EradSpec {
    public static final int TROOPERS = 2, HEALTH = 75, FIRE_INTERVAL = 30, RANGE = 22;
    public static final float DAMAGE = 20F, IMPACT_DAMAGE = 14F;
    public static final double DROP = 90, IMPACT_RADIUS = 8;

    public static final int SETTLE = 30;          // ticks between touchdown and the hatches moving
    public static final int OPEN = 45;            // ticks the hatches take to come down
    public static final int STAGGER = 16;         // the second trooper follows the first
    public static final int EMERGE = 36;          // ticks spent walking down the ramp
    public static final int LIFETIME = 20 * 75;   // the empty pod is cleared away afterwards

    private EradSpec() {}

    /** Height above the landing spot. Falls ever faster: no gentle braking before this one hits. */
    public static double height(double age) {
        if (age <= 0) return DROP;
        double speed = 0.8, gain = 0.06, top = 2.6;
        double ramp = (top - speed) / gain;
        double fallen = age < ramp ? speed * age + gain * age * age / 2
                : speed * ramp + gain * ramp * ramp / 2 + top * (age - ramp);
        return Math.max(0, DROP - fallen);
    }

    /** Age at which the pod touches down. */
    public static final int FALL = fallTicks();

    private static int fallTicks() {
        int t = 0;
        while (height(t) > 0) t++;
        return t;
    }

    /** 0 shut, 1 fully down. */
    public static float hatch(float age) {
        float t = (age - FALL - SETTLE) / OPEN;
        t = t < 0 ? 0 : t > 1 ? 1 : t;
        return t * t * (3 - 2 * t);
    }

    /** Age at which trooper number i steps out, always after the hatches are fully down. */
    public static int emergeAt(int i) {
        return FALL + SETTLE + OPEN + 8 + i * STAGGER;
    }
}
