package com.example.turretmod;

/** Numbers and timing for War Machine X. No Minecraft types, so it can be tested alone. */
public final class WarSpec {
    // arrival
    public static final int COUNTDOWN = 100, FALL = 30, SETTLE = 40;
    public static final int LANDED = COUNTDOWN + FALL, READY = LANDED + SETTLE;
    public static final float DROP = 60F;
    public static final float LANDING_DAMAGE = 20F, LANDING_RADIUS = 9F;

    public static final float HEALTH = 800F;

    // abilities
    public static final int NONE = 0, FLAME = 1, PUNCH = 2, STOMP = 3, ROCKETS = 4, RAIL = 5, COUNT = 6;
    private static final int[] DURATION = {0, 80, 52, 44, 48, 80};
    private static final int[] COOLDOWN = {0, 180, 600, 400, 900, 1200};

    public static final float FLAME_RANGE = 10F, FLAME_CONE = 0.9F, FLAME_DAMAGE = 4F;
    public static final int FLAME_EVERY = 5, FLAME_FROM = 8;
    public static final float PUNCH_REACH = 5F, PUNCH_DAMAGE = 20F, PUNCH_KNOCKBACK = 3F;
    public static final int PUNCH_HIT = 21;
    public static final float STOMP_RADIUS = 8F;
    public static final int STOMP_HIT = 17, SLOW_TICKS = 120, SLOW_LEVEL = 3;
    public static final float ROCKET_DAMAGE = 25F, ROCKET_MIN = 6F, ROCKET_RANGE = 40F;
    public static final int ROCKET_COUNT = 4, ROCKET_FIRST = 10, ROCKET_GAP = 6;
    public static final float RAIL_DAMAGE = 100F, RAIL_RANGE = 48F, RAIL_MIN = 7F;
    public static final float RAIL_WORTH = 20F; // does not spend the railguns on anything weaker
    public static final int RAIL_FIRE = 44;

    private WarSpec() {}

    public static int duration(int action) {
        return DURATION[action];
    }

    public static int cooldown(int action) {
        return COOLDOWN[action];
    }

    /** Height above the landing spot, so many ticks after the beacon went off. */
    public static float height(int age) {
        if (age < COUNTDOWN) return DROP;
        float p = Math.min(1F, (age - COUNTDOWN) / (float) FALL);
        return DROP * (1F - p * p);
    }

    /** Which ability to start: the first one that is ready and suits the distance. Cooldowns are ticks left. */
    public static int choose(int[] cooldowns, double distance, double nearest, int crowd, float toughest) {
        if (cooldowns[PUNCH] <= 0 && nearest <= PUNCH_REACH - 0.5) return PUNCH;
        if (cooldowns[STOMP] <= 0 && nearest <= STOMP_RADIUS - 1 && (crowd >= 2 || cooldowns[PUNCH] > 0)) return STOMP;
        if (cooldowns[RAIL] <= 0 && distance >= RAIL_MIN && distance <= RAIL_RANGE && toughest >= RAIL_WORTH) return RAIL;
        if (cooldowns[ROCKETS] <= 0 && distance >= ROCKET_MIN && distance <= ROCKET_RANGE) return ROCKETS;
        if (cooldowns[FLAME] <= 0 && distance <= FLAME_RANGE - 1) return FLAME;
        return NONE;
    }
}
