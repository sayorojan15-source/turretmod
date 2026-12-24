package com.example.turretmod;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** The stats that differ between turret types. */
public enum TurretKind {
    //      range, damage, damage per level, rounds per item, deploy ticks
    MINIGUN(16, 1.5F, 0.5F, 25, 44),
    ROCKET(24, 12F, 4F, 1, 50),
    TESLA(10, 6F, 2F, 4, 48);

    public final int range, roundsPerItem, deployTicks;
    private final float damage, damagePerLevel;

    TurretKind(int range, float damage, float damagePerLevel, int roundsPerItem, int deployTicks) {
        this.range = range;
        this.damage = damage;
        this.damagePerLevel = damagePerLevel;
        this.roundsPerItem = roundsPerItem;
        this.deployTicks = deployTicks;
    }

    public float damage(int level) {
        return damage + level * damagePerLevel;
    }

    public Item ammo() {
        return switch (this) {
            case MINIGUN -> TurretMod.AMMO.get();
            case ROCKET -> TurretMod.ROCKET.get();
            case TESLA -> Items.REDSTONE;
        };
    }

    public static TurretKind of(BlockState state) {
        if (state.is(TurretMod.ROCKET_TURRET.get())) return ROCKET;
        if (state.is(TurretMod.TESLA_TURRET.get())) return TESLA;
        return MINIGUN;
    }
}
