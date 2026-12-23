package com.example.turretmod;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;

public enum TargetMode {
    HOSTILE(ChatFormatting.RED),
    NEUTRAL(ChatFormatting.YELLOW),
    PEACEFUL(ChatFormatting.GREEN);

    private static final TagKey<EntityType<?>> EXTRA_NEUTRAL = tag("neutral");
    private static final TagKey<EntityType<?>> NEVER_TARGET = tag("never_target");

    public final ChatFormatting color;

    TargetMode(ChatFormatting color) {
        this.color = color;
    }

    private static TagKey<EntityType<?>> tag(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, name));
    }

    public TargetMode next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public boolean matches(Mob mob) {
        // Protect villagers, pets, name-tagged mobs and player-built golems.
        if (mob.getType().is(NEVER_TARGET) || mob.hasCustomName()) return false;
        if (mob instanceof TamableAnimal pet && pet.isTame()) return false;
        if (mob instanceof AbstractHorse horse && horse.isTamed()) return false;
        if (mob instanceof IronGolem golem && golem.isPlayerCreated()) return false;

        boolean neutral = mob instanceof NeutralMob || mob.getType().is(EXTRA_NEUTRAL);
        return switch (this) {
            case NEUTRAL -> neutral;
            case HOSTILE -> !neutral && mob instanceof Enemy;
            case PEACEFUL -> !neutral && !(mob instanceof Enemy);
        };
    }
}
