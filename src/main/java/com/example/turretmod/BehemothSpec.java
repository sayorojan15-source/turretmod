package com.example.turretmod;

/**
 * Numbers for both Behemoth paths. Lengths are model pixels (16 to a block); +z is forward and +x is the
 * tank's left. No Minecraft types, so it can be tested outside the game.
 */
public final class BehemothSpec {
    public static final int MAX_STANDARD = 5, MAX_LASER = 2, LIMIT = 2, REBUILD_TICKS = 600;
    public static final int DEPLOY_STANDARD = 48, DEPLOY_LASER = 64;
    private static final int[] STANDARD_UPGRADE = {0, 32, 48, 64, 96};
    private static final int[] LASER_UPGRADE = {96, 96}; // unlock Mk I, then Mk II

    /** Turret pivot, and the barrels measured from it. */
    public static final float TURRET_Y = 22F, TURRET_Z = -4F, BARREL_Y = 6F, TWIN_X = 4.5F, RAIL_X = 5F;
    public static final int CHARGE_TICKS = 40, BURST_GAP = 5, ROCKETS = 6, ROCKET_RELOAD = 120;

    private BehemothSpec() {}

    public static int clamp(boolean laser, int level) {
        return Math.max(1, Math.min(laser ? MAX_LASER : MAX_STANDARD, level));
    }

    /** Price of the next step from this level, or 0 if there is none. Level 0 means the laser is locked. */
    public static int upgradeCost(boolean laser, int level) {
        if (laser) return level >= 0 && level < MAX_LASER ? LASER_UPGRADE[level] : 0;
        return level >= 1 && level < MAX_STANDARD ? STANDARD_UPGRADE[level] : 0;
    }

    public static int deployCost(boolean laser) { return laser ? DEPLOY_LASER : DEPLOY_STANDARD; }

    public static int health(boolean laser, int level) {
        return laser ? new int[]{450, 600}[clamp(true, level) - 1]
                : new int[]{300, 360, 420, 500, 600}[clamp(false, level) - 1];
    }

    public static int range(boolean laser, int level) {
        return laser ? (clamp(true, level) == 1 ? 52 : 60) : new int[]{32, 34, 36, 38, 40}[clamp(false, level) - 1];
    }

    /** Damage of one shell, or of the laser's direct hit. */
    public static float damage(boolean laser, int level) {
        return laser ? (clamp(true, level) == 1 ? 150F : 220F)
                : new float[]{30F, 34F, 40F, 30F, 36F}[clamp(false, level) - 1];
    }

    public static int reload(boolean laser, int level) {
        return laser ? (clamp(true, level) == 1 ? 200 : 170) : new int[]{60, 60, 56, 70, 66}[clamp(false, level) - 1];
    }

    public static int barrels(boolean laser, int level) { return !laser && level >= 4 ? 2 : 1; }

    /** How far ahead of the turret pivot the muzzle is. */
    public static float muzzle(boolean laser, int level) {
        return laser ? (level >= 2 ? 50F : 46F) : (level >= 4 ? 48F : 42F);
    }

    /** Sideways offset of a barrel: barrel 0 is the left one when there are two. */
    public static float barrelX(boolean laser, int level, int barrel) {
        return barrels(laser, level) == 2 ? (barrel == 0 ? TWIN_X : -TWIN_X) : 0F;
    }

    /** A point on the turret, in blocks from the tank's feet: x sideways, y up, z along the barrel. */
    public static double[] turretPoint(float x, float y, float z, float hullYaw, float turretYaw) {
        double h = Math.toRadians(hullYaw), t = Math.toRadians(turretYaw);
        double px = -TURRET_Z * Math.sin(h), pz = TURRET_Z * Math.cos(h); // the pivot turns with the hull
        double wx = px + x * Math.cos(t) - z * Math.sin(t), wz = pz + x * Math.sin(t) + z * Math.cos(t);
        return new double[]{wx / 16, (TURRET_Y + y) / 16, wz / 16};
    }
}
