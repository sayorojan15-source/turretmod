package com.example.turretmod;

/** The numbers behind the artillery: shell flight, gun angles and the reload timeline. No Minecraft types. */
public final class Ballistics {
    public static final int MIN_RANGE = 10, RANGE = 80, RANGE_UPGRADED = 96;
    public static final int RELOAD_TICKS = 200;           // ten seconds between shots
    public static final float DAMAGE = 40F, DAMAGE_UPGRADED = 56F, BLAST = 6F;
    public static final float REST_PITCH = 52F, LOAD_PITCH = 28F, MIN_PITCH = 40F, MAX_PITCH = 75F;
    public static final float YAW_SPEED = 3F, PITCH_SPEED = 2F;
    /** Arc heights tried in turn, as a fraction of the distance, until one clears the terrain. */
    public static final double[] ARCS = {0.35, 0.6, 0.2};

    // Boulder silo
    public static final int SILO_RANGE = 40, SILO_RELOAD = 80, SILO_WINDUP = 14;
    public static final float BOULDER_DAMAGE = 16F, BOULDER_BLAST = 3.5F;
    public static final int SILO_ARCS = 3;

    /** Boulders are lobbed high to drop in behind walls; each try goes higher than the last. */
    public static double siloApex(double distance, int attempt) {
        return Math.max(8 * (attempt + 1), distance * new double[]{0.4, 0.8, 1.3}[attempt]);
    }

    public static int siloFlightTicks(double distance, double apex) {
        return 18 + (int) Math.round(distance * 0.4 + apex * 0.5);
    }

    /** Reload moments, in ticks since the shot. */
    public static final int BREECH_OPEN = 56, SHELL_UP = 82, RAM = 132, BREECH_CLOSE = 158;

    private Ballistics() {}

    public static int flightTicks(double distance) {
        return 20 + (int) Math.round(distance * 0.6);
    }

    public static double apex(double distance, double arc) {
        return Math.max(6, distance * arc);
    }

    /** Position along the arc for f from 0 (muzzle) to 1 (target), written into out. */
    public static double[] point(double[] from, double[] to, double apex, double f, double[] out) {
        out[0] = from[0] + (to[0] - from[0]) * f;
        out[1] = from[1] + (to[1] - from[1]) * f + 4 * apex * f * (1 - f);
        out[2] = from[2] + (to[2] - from[2]) * f;
        return out;
    }

    /** Barrel elevation that matches the start of the arc, in degrees. */
    public static float elevation(double distance, double rise, double apex) {
        float degrees = (float) Math.toDegrees(Math.atan2(rise + 4 * apex, Math.max(1, distance)));
        return Math.max(MIN_PITCH, Math.min(MAX_PITCH, degrees));
    }

    /** Turns from current towards wanted by at most step degrees, the short way round. */
    public static float approach(float current, float wanted, float step) {
        float difference = wrap(wanted - current);
        if (Math.abs(difference) <= step) return wanted;
        return wrap(current + Math.copySign(step, difference));
    }

    public static float wrap(float degrees) {
        degrees %= 360F;
        if (degrees >= 180F) degrees -= 360F;
        if (degrees < -180F) degrees += 360F;
        return degrees;
    }

    /** Full damage in the middle of the blast, a third at its edge, nothing beyond. */
    public static float blastDamage(float full, double distance) {
        return blastDamage(full, distance, BLAST);
    }

    public static float blastDamage(float full, double distance, double blast) {
        if (distance > blast) return 0F;
        double near = Math.max(0, distance - 1.5) / (blast - 1.5);
        return (float) (full * (1 - near * 0.67));
    }

    /** 0 to 1 as t goes from a to b, eased at both ends. */
    public static float ramp(float t, float a, float b) {
        float x = Math.max(0F, Math.min(1F, (t - a) / (b - a)));
        return x * x * (3 - 2 * x);
    }

    /** Barrel elevation while reloading: it drops to the loading angle and climbs back. */
    public static float reloadPitch(float aim, float age) {
        float down = ramp(age, 24, BREECH_OPEN) * (1 - ramp(age, BREECH_CLOSE + 6, RELOAD_TICKS - 8));
        return aim + (LOAD_PITCH - aim) * down;
    }

    /** How far the barrel has slid back, in model pixels, this long after firing. */
    public static float recoil(float age) {
        if (age < 0) return 0F;
        if (age < 2) return 9F * age / 2F;
        return 9F * (1 - ramp(age, 5, 34));
    }
}
