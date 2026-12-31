package com.example.turretmod;

/** Numbers and timing for War Machine X. No Minecraft types, so it can be tested alone. */
public final class WarSpec {
    // arrival
    // The call-down, in ticks from the beacon landing: "we have your coordinates", then the startup voiceline,
    // which runs straight on into the theme. It falls while the voiceline is finishing and lands on the beat
    // drop, INTRO_DROP ticks into that recording, where it also says "War Machine online".
    public static final int COORDS_AT = 5, INTRO_AT = 32, INTRO_DROP = 236;
    public static final int FALL = 40, SETTLE = 40;
    public static final int COUNTDOWN = INTRO_AT + INTRO_DROP - FALL;
    public static final int LANDED = COUNTDOWN + FALL, READY = LANDED + SETTLE;
    public static final float DROP = 60F;
    public static final float LANDING_DAMAGE = 40F, LANDING_RADIUS = 9F;

    public static final float HEALTH = 1000F;

    // abilities
    public static final int NONE = 0, FLAME = 1, PUNCH = 2, STOMP = 3, ROCKETS = 4, RAIL = 5, SHIELD = 6, PLASMA = 7, COUNT = 8;
    private static final int[] DURATION = {0, 80, 52, 44, 48, 44, 104, 205};
    private static final int[] COOLDOWN = {0, 0, 200, 300, 900, 1200, 0, 1205}; // plasma: 50 s after it has finished

    public static final float FLAME_RANGE = 16F, FLAME_CONE = 0.9F, FLAME_DAMAGE = 9F;
    public static final int FLAME_EVERY = 5, FLAME_FROM = 8, FLAME_HOLD = 70;
    public static final float PUNCH_REACH = 5F, PUNCH_DAMAGE = 70F, PUNCH_KNOCKBACK = 4.2F, PUNCH_LIFT = 1.25F;
    public static final int PUNCH_HIT = 21;
    public static final float STOMP_RADIUS = 9F, STOMP_DAMAGE = 45F;
    public static final float STOMP_KNOCKBACK = 1.1F, STOMP_LIFT = 0.25F;
    public static final int STOMP_HIT = 17, SLOW_TICKS = 120, SLOW_LEVEL = 3;
    public static final float ROCKET_DAMAGE = 40F, ROCKET_MIN = 6F, ROCKET_RANGE = 40F;
    public static final int ROCKET_COUNT = 4, ROCKET_FIRST = 10, ROCKET_GAP = 6;
    public static final float RAIL_DAMAGE = 100F, RAIL_RANGE = 48F, RAIL_MIN = 7F;
    public static final float RAIL_WORTH = 20F; // does not spend the railguns on anything weaker
    public static final int RAIL_FIRE = 2, RAIL_GAP = 10; // no charge: it fires as soon as it faces
    public static final float SLUG_SPEED = 3.5F;

    // Shield Twerk: once each as it drops to 75%, 50% and 25%, and it gains health back when the dance ends
    public static final int SHIELD_STAGES = 3, SHIELD_STEP = 5;
    public static final float SHIELD_HEAL = 100F;
    public static final float REPAIR = 3F; // a second, with no enemy close
    public static final int[] THUMPS = {12, 20, 27};
    public static final int SLAM = 49, TWERK_FROM = 58, TWERK_TO = 92;
    public static final float TWERK_BEAT = 7.2F, TWERK_FIRST = 62F;

    // Plasma Overcharge: a charge, then twin beams for five seconds
    public static final float PLASMA_DAMAGE = 450F, PLASMA_RANGE = 48F, PLASMA_WIDTH = 1.4F;
    public static final int PLASMA_FIRE = 90, PLASMA_TICKS = 100, PLASMA_EVERY = 5;

    // Death: hit, staggering, down and burning, then it goes up
    public static final int DEATH_LEFT = 16, DEATH_SHOULDER = 22, DEATH_LEFT_2 = 48, DEATH_ARM = 93,
            DEATH_LAST = 123, DEATH_BOOM = 128, DEATH_GONE = 162;
    public static final int FIRE_LEFT = 35, FIRE_RIGHT = 62;

    // movement and self-preservation
    public static final double SPEED = 0.28, BACK_SPEED = 0.15;
    public static final float SPACE = 6F, LOW_HEALTH = 0.35F;

    // voice lines: no line starts over another, and each waits its own time before it is heard again
    public static final int VO_PUNCH = 0, VO_STOMP = 1, VO_BURN = 2, VO_HURT = 3, VO_LINES = 4;
    private static final int[] VO_GAP = {500, 500, 700, 0};
    public static final int VO_APART = 50;

    // aiming: a shot is only let off when the body is turned this close to the target (degrees)
    public static final float AIM_RANGED = 8F, AIM_FIRE = 18F, AIM_FLAME = 16F, AIM_MELEE = 22F;
    public static final int HOLD_MOST = 50;

    private WarSpec() {}

    /** Whether a line may be spoken now; if so it is noted down. last holds a time per line, then the last of any. */
    public static boolean speak(int line, long now, long[] last) {
        boolean urgent = line == VO_HURT;
        if (!urgent && last[VO_LINES] != 0 && now - last[VO_LINES] < VO_APART) return false;
        if (last[line] != 0 && now - last[line] < VO_GAP[line]) return false;
        last[line] = now;
        last[VO_LINES] = now;
        return true;
    }

    /** How far above its mark health has to climb before that Shield Twerk is ready again. More than it heals. */
    public static final float SHIELD_REARM = 0.15F;

    /** The share of health each Shield Twerk starts at: 75%, 50%, 25%. */
    public static float shieldMark(int stage) {
        return 0.75F - 0.25F * stage;
    }

    /** Which Shield Twerk is due, or -1. spent has one bit for each one already danced. */
    public static int shieldDue(int spent, float health, float max) {
        for (int stage = 0; stage < SHIELD_STAGES && health > 0; stage++) {
            if ((spent & 1 << stage) == 0 && health <= max * shieldMark(stage)) return stage;
        }
        return -1;
    }

    /** spent, with every Shield Twerk whose mark it has healed well clear of made ready again. */
    public static int shieldRearm(int spent, float health, float max) {
        for (int stage = 0; stage < SHIELD_STAGES; stage++) {
            if (health >= max * Math.min(1F, shieldMark(stage) + SHIELD_REARM)) spent &= ~(1 << stage);
        }
        return spent;
    }

    /** What each of the beam's pulses does, so that a full five seconds adds up to PLASMA_DAMAGE. */
    public static float plasmaPulse() {
        return PLASMA_DAMAGE * PLASMA_EVERY / PLASMA_TICKS;
    }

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

    /**
     * Which ability to start: the first one that is ready and suits the distance. Cooldowns are ticks left. The
     * flamethrower never cools down: it is what it falls back on whenever nothing else is ready.
     */
    public static int choose(int[] cooldowns, double distance, double nearest, int crowd, float toughest) {
        if (cooldowns[PUNCH] <= 0 && nearest <= PUNCH_REACH - 0.5) return PUNCH;
        if (cooldowns[STOMP] <= 0 && nearest <= STOMP_RADIUS - 1 && (crowd >= 2 || cooldowns[PUNCH] > 0)) return STOMP;
        if (cooldowns[PLASMA] <= 0 && distance >= RAIL_MIN && distance <= PLASMA_RANGE && toughest >= RAIL_WORTH) {
            return PLASMA;
        }
        if (cooldowns[RAIL] <= 0 && distance >= RAIL_MIN && distance <= RAIL_RANGE && toughest >= RAIL_WORTH) return RAIL;
        if (cooldowns[ROCKETS] <= 0 && distance >= ROCKET_MIN && distance <= ROCKET_RANGE) return ROCKETS;
        if (distance <= FLAME_RANGE - 1) return FLAME;
        return NONE;
    }
}
