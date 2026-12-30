package com.example.turretmod;

/** Numbers and timing for the Erad MK3 pod and its troopers. No Minecraft types, so it can be tested alone. */
public final class EradSpec {
    public static final int TROOPERS = 2, HEALTH = 75, FIRE_INTERVAL = 30, RANGE = 22;
    public static final float DAMAGE = 20F, IMPACT_DAMAGE = 14F;
    public static final double DROP = 60, IMPACT_RADIUS = 8;

    public static final int FALL = 80;            // ticks the pod takes to come down, braking all the way
    public static final int SETTLE = 9;           // ticks between touchdown and the door blowing off
    public static final int OPEN = 16;            // ticks the door and side cover spend flying before they lie flat
    public static final int STAGGER = 20;         // the second trooper follows the first
    public static final int EMERGE = 36;          // ticks spent walking out
    public static final int FADE = 24;            // ticks the empty pod takes to dissolve
    /** When the pod starts to dissolve: a little after the last trooper is clear of it. */
    public static final int GONE = FALL + SETTLE + OPEN + 6 + (TROOPERS - 1) * STAGGER + EMERGE + 40;
    public static final int LIFETIME = GONE + FADE;

    private EradSpec() {}

    /** Height above the landing spot: fast out of the sky, then braking on the thruster until it sets down. */
    public static double height(double age) {
        if (age <= 0) return DROP;
        if (age >= FALL) return 0;
        double left = 1 - age / FALL;
        return DROP * left * left;
    }

    /** Degrees the pod leans while it is still steering itself down. */
    public static float tilt(float age) {
        float near = (float) Math.min(1, height(age) / 14);
        return near * (7F + 3F * (float) Math.sin(age * 0.11));
    }

    /** 1 solid, 0 gone. */
    public static float visible(float age) {
        float t = 1 - (age - GONE) / FADE;
        return t < 0 ? 0 : t > 1 ? 1 : t;
    }

    /**
     * Where a blown-off panel is, in the pod's own pixels: x, y, z, pitch, yaw. Panel 0 is the door on the front,
     * panel 1 the cover over its right flank. Each tumbles once and comes down flat.
     */
    public static float[] panel(int which, float age) {
        float u = (age - FALL - SETTLE - which * 2) / (OPEN - which * 2);
        u = u < 0 ? 0 : u > 1 ? 1 : u;
        float azimuth = which == 0 ? 0F : -90F; // the cover sits on the flank pod
        float out = 1 - (1 - u) * (1 - u);
        float radius = which == 0 ? 21F + out * 50F : 31F + out * 30F;
        float aside = which == 0 ? -15F * out : 0F;
        double a = Math.toRadians(azimuth);
        float from = which == 0 ? 26F : 27F;
        float y = from + (1F - from) * u * u + (float) Math.sin(u * Math.PI) * (which == 0 ? 20F : 24F);
        return new float[]{(float) (Math.sin(a) * radius + Math.cos(a) * aside), y,
                (float) (Math.cos(a) * radius - Math.sin(a) * aside), -450F * u, azimuth + 24F * u};
    }

    /** Age at which trooper number i steps out, once the door is out of the way. */
    public static int emergeAt(int i) {
        return FALL + SETTLE + OPEN + 6 + i * STAGGER;
    }
}
