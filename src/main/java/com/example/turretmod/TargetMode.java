package com.example.turretmod;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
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

    private static final TagKey<EntityType<?>> EXTRA_HOSTILE = tag("hostile");
    private static final TagKey<EntityType<?>> EXTRA_NEUTRAL = tag("neutral");
    private static final TagKey<EntityType<?>> NEVER_TARGET = tag("never_target");

    public final ChatFormatting color;

    TargetMode(ChatFormatting color) {
        this.color = color;
    }

    private static TagKey<EntityType<?>> tag(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, name));
    }

    public int bit() {
        return 1 << ordinal();
    }

    /**
     * Which group a mob belongs to, or null if it must never be shot. Players are not mobs, so they can
     * never get here. A custom name only protects a mob that is not hostile: monster mods such as Spore
     * give their monsters players' names.
     */
    public static TargetMode of(Mob mob) {
        // Alpha Predator is a target unless it was called as an ally (or has not come through the warp yet).
        if (mob instanceof AlphaPredator alpha) return alpha.ally() || alpha.warping() ? null : HOSTILE;
        if (mob instanceof Soldier || mob instanceof DropTrooper || mob instanceof WarStrider || mob instanceof BehemothTank || mob instanceof WarMachine
                || mob instanceof TurretHull) return null;
        if (mob.getType().is(NEVER_TARGET) || isAlly(mob)) return null;

        boolean hostile = isHostile(mob);
        if (mob.hasCustomName() && !hostile) return null;
        if (mob instanceof NeutralMob || mob.getType().is(EXTRA_NEUTRAL)) return NEUTRAL;
        return hostile ? HOSTILE : PEACEFUL;
    }

    /** Pets, mounts, built golems, anything with an owner, and anything on a player's scoreboard team. */
    private static boolean isAlly(Mob mob) {
        if (mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null) return true;
        if (mob instanceof TamableAnimal pet && pet.isTame()) return true;
        if (mob instanceof AbstractHorse horse && horse.isTamed()) return true;
        if (mob instanceof IronGolem golem && golem.isPlayerCreated()) return true;
        if (mob.getTeam() != null) {
            for (Player player : mob.level().players()) {
                if (player.isAlliedTo(mob)) return true;
            }
        }
        return false;
    }

    /** By class, by spawn category, by data tag, or by what it is doing: attacking our side. */
    private static boolean isHostile(Mob mob) {
        if (mob instanceof Enemy || mob.getType().getCategory() == MobCategory.MONSTER
                || mob.getType().is(EXTRA_HOSTILE)) return true;
        if (mob instanceof NeutralMob) return false; // an angry pet wolf is still not a monster
        LivingEntity victim = mob.getTarget();
        return victim instanceof Player || victim instanceof Soldier || victim instanceof DropTrooper
                || victim instanceof WarStrider || victim instanceof BehemothTank || victim instanceof WarMachine || victim instanceof TurretHull;
    }
}
