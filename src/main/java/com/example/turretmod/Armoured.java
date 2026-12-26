package com.example.turretmod;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** A turret with health, which a TurretHull passes damage on to. */
public interface Armoured {
    float health();

    float maxHealth();

    void setHealth(float value);

    /** One iron ingot mends 20 health. */
    static ItemInteractionResult patch(Armoured turret, ItemStack stack, Level level, Player player) {
        if (!level.isClientSide) {
            turret.setHealth(turret.health() + 20F);
            stack.consume(1, player);
            level.playSound(null, player.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.4F, 1.6F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
