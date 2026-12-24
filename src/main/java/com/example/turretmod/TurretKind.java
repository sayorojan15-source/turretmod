package com.example.turretmod;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** The stats that differ between turret types. */
public enum TurretKind {
    //      range, damage, per level, rounds, deploy ticks, fire interval, health, pivot height
    MINIGUN(16, 1.5F, 0.5F, 25, 120, 2, 100, 0.95),
    ROCKET(24, 12F, 4F, 1, 120, 1, 100, 0.95),
    TESLA(10, 6F, 2F, 4, 120, 1, 100, 1.45),
    HEAVY(24, 2.5F, 0.75F, 25, 120, 1, 300, 2.0);

    public final int range, roundsPerItem, deployTicks, fireInterval, baseHealth;
    public final double pivotHeight;
    private final float damage, damagePerLevel;

    TurretKind(int range, float damage, float damagePerLevel, int roundsPerItem, int deployTicks,
               int fireInterval, int baseHealth, double pivotHeight) {
        this.range = range;
        this.damage = damage;
        this.damagePerLevel = damagePerLevel;
        this.roundsPerItem = roundsPerItem;
        this.deployTicks = deployTicks;
        this.fireInterval = fireInterval;
        this.baseHealth = baseHealth;
        this.pivotHeight = pivotHeight;
    }

    public float damage(int level) {
        return damage + level * damagePerLevel;
    }

    public Item ammo() {
        return switch (this) {
            case MINIGUN, HEAVY -> TurretMod.AMMO.get();
            case ROCKET -> TurretMod.ROCKET.get();
            case TESLA -> Items.REDSTONE;
        };
    }

    public static TurretKind of(BlockState state) {
        if (state.is(TurretMod.ROCKET_TURRET.get())) return ROCKET;
        if (state.is(TurretMod.TESLA_TURRET.get())) return TESLA;
        if (state.is(TurretMod.HEAVY_TURRET.get())) return HEAVY;
        return MINIGUN;
    }
}
