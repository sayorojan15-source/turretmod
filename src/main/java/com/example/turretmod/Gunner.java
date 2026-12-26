package com.example.turretmod;

import net.minecraft.world.entity.LivingEntity;

/** A unit that fires Shots, and says what they may hit. */
public interface Gunner {
    boolean canHarm(LivingEntity entity);
}
