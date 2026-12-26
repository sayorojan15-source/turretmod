package com.example.turretmod;

import java.util.ArrayList;
import java.util.List;

/**
 * What each War Strider level carries and where. Lengths are model pixels (16 to a block); +z is forward
 * and the strider's right side is -x. No Minecraft types, so it can be tested outside the game.
 */
public final class StriderSpec {
    public static final int MAX_LEVEL = 5, DEPLOY_COST = 32, REBUILD_TICKS = 600;
    public static final int MG = 0, MINIGUN = 1, GRENADE = 2;
    private static final int[] UPGRADE_COST = {0, 24, 40, 56, 80};
    private static final int[] HEALTH = {0, 200, 260, 320, 390, 480};
    private static final int[] RANGE = {0, 22, 26, 28, 30, 32};

    /** Leg measurements, shared by the model and the walk. */
    public static final float HIP_X = 10F, HIP_Y = 36F, THIGH = 19F, SHIN = 19F, ANKLE = 4F;
    /** The torso turns about the y axis; weapons tip about this height. */
    public static final float TURRET_Y = 45F;

    /** A weapon: what it is, its pivot, and how far ahead of the pivot the muzzle is. */
    public record Weapon(int type, float x, float y, float z, float muzzle) {}

    private StriderSpec() {}

    public static int clamp(int level) {
        return Math.max(1, Math.min(MAX_LEVEL, level));
    }

    public static int upgradeCost(int level) {
        return level >= MAX_LEVEL ? 0 : UPGRADE_COST[clamp(level)];
    }

    public static int health(int level) { return HEALTH[clamp(level)]; }
    public static int range(int level) { return RANGE[clamp(level)]; }

    private static Weapon mg(float x) { return new Weapon(MG, x, 52F, 2F, 24F); }
    private static Weapon minigun(float x, float y) { return new Weapon(MINIGUN, x, y, 2F, 26F); }
    private static final Weapon LAUNCHER = new Weapon(GRENADE, 6F, 68F, 2F, 13F);

    public static List<Weapon> weapons(int level) {
        List<Weapon> out = new ArrayList<>(5);
        switch (clamp(level)) {
            case 1 -> out.add(mg(-20F));
            case 2 -> {
                out.add(mg(-20F));
                out.add(mg(-26F));
            }
            case 3 -> out.add(minigun(-23F, 52F));
            case 4 -> { // the minigun stays; the pair of machine guns returns on the other side
                out.add(minigun(-23F, 52F));
                out.add(mg(20F));
                out.add(mg(26F));
            }
            default -> {
                for (int side = -1; side <= 1; side += 2) {
                    out.add(minigun(side * 23F, 56F));
                    out.add(minigun(side * 23F, 46F));
                }
            }
        }
        if (level >= 2) out.add(LAUNCHER);
        return out;
    }

    /** Damage per second of all the guns together, grenades aside. */
    public static float gunDamage(int level) {
        float total = 0F;
        for (Weapon w : weapons(level)) {
            if (w.type == MG) total += 6F;
            else if (w.type == MINIGUN) total += 11F;
        }
        return total;
    }

    /** Where a muzzle is, in blocks from the strider's feet, for a torso heading and an elevation in degrees. */
    public static double[] muzzle(Weapon w, float heading, float pitchDown) {
        double p = Math.toRadians(pitchDown), y = Math.toRadians(heading);
        double forward = w.z + w.muzzle * Math.cos(p), height = w.y - w.muzzle * Math.sin(p);
        // Minecraft heading: 0 faces +z, 90 faces -x.
        double x = w.x * Math.cos(y) - forward * Math.sin(y);
        double z = w.x * Math.sin(y) + forward * Math.cos(y);
        return new double[]{x / 16, height / 16, z / 16};
    }
}
