package com.example.turretmod;

/** Alpha Predator's numbers: health, timings (ticks, matched to the reference video), damage and cooldowns. */
public final class AlphaSpec {
    public static final float HEALTH = 1000F, SCALE = 1.15F, WIDTH = 3.6F, HEIGHT = 6.8F;

    public static final int NONE = 0, ROCKETS = 1, BEAM = 2, SWEEP = 3, SLAM = 4, CHEST = 5, FLAME = 6,
            THRUST = 7, CRUSH = 8, NUKE = 9, COUNT = 10;
    private static final int[] DURATION = {0, 93, 44, 59, 116, 95, 64, 80, 257, 118};
    private static final int[] COOLDOWN = {0, 240, 600, 220, 600, 300, 100, 500, 0, 900};
    /** Breathing space between abilities. */
    public static final int GAP = 10;

    /**
     * The warp, over the whole 30 seconds of its sound: reality bends further and further, it arrives on the bang
     * 28 seconds in, then straightens up.
     */
    public static final int WARP = 602, APPEAR = 560;
    /** The entrance it makes once the warp has finished, matched to the spawn recording; then it is free to fight. */
    public static final int ENTRANCE_LEAD = 6, ENTRANCE = 78, READY = WARP + ENTRANCE;
    /** The moment in the entrance its front foot stamps down. */
    public static final int ENTRANCE_STAMP = 59;
    /** The death animation plays in full, then the wreck is removed. */
    public static final int DEATH = 150;

    public static final int ROCKET_COUNT = 8, ROCKET_FIRST = 27, ROCKET_GAP = 2;
    public static final float ROCKET_DAMAGE = 20F, ROCKET_BLAST = 3F, ROCKET_RANGE = 56, ROCKET_SPREAD = 24F;
    public static final int BEAM_FROM = 9, BEAM_PULSES = 10, BEAM_EVERY = 2;
    public static final float BEAM_DAMAGE = 200F, BEAM_RANGE = 48F;
    public static final int SWEEP_FROM = 8, SWEEP_TO = 32;
    public static final float SWEEP_DAMAGE = 15F, SWEEP_RANGE = 28F, SWEEP_ARC = 60F, SWEEP_WIDTH = 2F;
    public static final int SLAM_PLANT = 30, SLAM_BOOM = 49;
    public static final float SLAM_DAMAGE = 250F, SLAM_RADIUS = 10F;
    public static final int CHEST_BOOM = 47;
    public static final float CHEST_DAMAGE = 20F, CHEST_RADIUS = 15F;
    public static final int FLAME_FROM = 22, FLAME_TO = 48, FLAME_EVERY = 5;
    public static final float FLAME_DAMAGE = 10F, FLAME_RANGE = 12F, FLAME_ARC = 65F, FLAME_CONE = 30F;
    public static final int THRUST_LIFT = 21, THRUST_LAND = 66;
    public static final float THRUST_ABOVE = 14F;
    public static final int CRUSH_BOOM = 160;
    public static final float CRUSH_DAMAGE = 30F, CRUSH_RADIUS = 11F;
    public static final int NUKE_THROW = 30;
    public static final float NUKE_DAMAGE = 450F, NUKE_RADIUS = 8F, NUKE_RANGE = 56F;

    private AlphaSpec() {}

    public static int duration(int action) { return DURATION[action]; }

    public static int cooldown(int action) { return COOLDOWN[action]; }

    /** Direction of the eye sweep, degrees towards its left; it travels from left to right. */
    public static float sweepAngle(float t) {
        return SWEEP_ARC * (1F - 2F * WarRig.ramp(t, SWEEP_FROM, SWEEP_TO));
    }

    public static float flameAngle(float t) {
        return FLAME_ARC * (1F - 2F * WarRig.ramp(t, FLAME_FROM, FLAME_TO));
    }

    /**
     * Which ability to start. distance is to the target, near the enemies within 9 blocks, crowd those within
     * SWEEP_RANGE, last the one it used before (less likely twice running). roll is from 0 to 1.
     */
    public static int choose(int[] cooldowns, double distance, int near, int crowd, boolean crushed, int last, float roll) {
        // Anything well out of arm's reach is closed down with the thrusters as soon as they are ready.
        if (distance > THRUST_ABOVE && cooldowns[THRUST] <= 0) return THRUST;
        float[] want = new float[COUNT];
        if (crushed && distance > NUKE_RADIUS && distance <= NUKE_RANGE) want[NUKE] = 8F;
        if (distance < SLAM_RADIUS) want[SLAM] = near > 1 ? 6F : 4F;
        if (distance < 9 || near >= 3) want[CHEST] = near > 2 ? 5F : 2F;
        if (distance < FLAME_RANGE - 1) want[FLAME] = 2F; // the one that is nearly always ready
        if (distance > 3 && distance < SWEEP_RANGE - 2) want[SWEEP] = crowd >= 3 ? 5F : 2F;
        if (distance > 6 && distance <= ROCKET_RANGE) want[ROCKETS] = 4F;
        if (distance > 4 && distance <= BEAM_RANGE) want[BEAM] = crowd >= 3 ? 1F : 3F;
        float total = 0;
        for (int i = 1; i < COUNT; i++) {
            if (cooldowns[i] > 0) want[i] = 0;
            if (i == last) want[i] *= 0.35F;
            total += want[i];
        }
        float left = Math.min(0.9999F, Math.max(0F, roll)) * total;
        for (int i = 1; i < COUNT; i++) {
            if (want[i] <= 0) continue;
            left -= want[i];
            if (left < 0) return i;
        }
        return NONE;
    }

    /** Whether an ability is thrown at what it can see, rather than going off all round it. */
    public static boolean aimed(int action) {
        return action == ROCKETS || action == BEAM || action == SWEEP || action == NUKE || action == FLAME;
    }
}
