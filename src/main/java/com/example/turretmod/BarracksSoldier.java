package com.example.turretmod;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Deployable defensive infantry. Uses server-side hitscan attacks to avoid client projectile desync. */
public class BarracksSoldier extends PathfinderMob {
    public enum Unit {
        SCOUT("Scout", 2, 7.0, 2.0, 16, 24, 0.8),
        SCOUT_RIFLE("Scout II", 3, 9.0, 2.5, 20, 18, 0.9),
        M202("M202 Trooper", 8, 13.0, 4.0, 18, 140, 0.6),
        SCOUT_VETERAN("Scout III", 4, 11.0, 3.0, 22, 16, 1.0),
        RIOTER("Rioter", 5, 30.0, 3.0, 3, 24, 0.85),
        RAIL_TROOPER("Rail Trooper", 8, 16.0, 5.0, 24, 32, 0.75),
        FLAME_TROOPER("Flame Trooper", 7, 18.0, 2.0, 5, 36, 0.75);
        public final String displayName;
        public final int cost;
        public final double health, damage, range;
        public final int cooldown;
        public final double speed;
        Unit(String name, int cost, double health, double damage, double range, int cooldown, double speed) {
            this.displayName = name; this.cost = cost; this.health = health; this.damage = damage;
            this.range = range; this.cooldown = cooldown; this.speed = speed;
        }
    }

    private Unit unit = Unit.SCOUT;
    private UUID owner;
    private int attackCooldown;
    private int reloadTicks;
    private int burstShots;
    private int patrolIndex;
    private final List<BlockPosLike> patrolPoints = new ArrayList<>();

    // Small serializable point type keeps patrol state independent of block entities.
    private record BlockPosLike(int x, int y, int z) { }

    public BarracksSoldier(EntityType<? extends BarracksSoldier> type, Level level) {
        super(type, level);
        xpReward = 0;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 18.0)
                .add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.FOLLOW_RANGE, 28.0)
                .add(Attributes.ARMOR, 2.0).add(Attributes.ATTACK_DAMAGE, 2.0);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Monster.class, true));
    }

    public void setUnit(Unit unit) {
        this.unit = unit;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(unit.health);
        setHealth((float) unit.health);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(unit.speed * 0.32);
        getAttribute(Attributes.ARMOR).setBaseValue(unit == Unit.RIOTER ? 8 : unit == Unit.SCOUT_VETERAN ? 5 : 2);
        // Visible equipment communicates each role without requiring a custom model pack.
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(unit == Unit.FLAME_TROOPER ? Items.BLAZE_ROD
                : unit == Unit.RAIL_TROOPER ? Items.TRIDENT : Items.CROSSBOW));
        ItemStack helmet = new ItemStack(Items.LEATHER_HELMET);
        if (unit == Unit.SCOUT_VETERAN) {
            DyeableLeatherItem.setColor(helmet, 0xA51C30); // deep red helmet tint for the veteran look
        }
        setItemSlot(EquipmentSlot.HEAD, helmet);
        setItemSlot(EquipmentSlot.CHEST, new ItemStack(unit == Unit.SCOUT_VETERAN || unit == Unit.RIOTER
                ? Items.IRON_CHESTPLATE : Items.LEATHER_CHESTPLATE));
        setItemSlot(EquipmentSlot.LEGS, new ItemStack(unit == Unit.SCOUT_VETERAN ? Items.IRON_LEGGINGS : Items.LEATHER_LEGGINGS));
        setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        if (unit == Unit.RIOTER) setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        setCustomName(Component.literal(unit.displayName));
        setCustomNameVisible(false);
    }

    public Unit getUnit() { return unit; }
    public void setOwner(UUID owner) { this.owner = owner; }

    @Override public MobType getMobType() { return MobType.ILLAGER; }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (attackCooldown > 0) attackCooldown--;
        if (reloadTicks > 0) { reloadTicks--; getNavigation().stop(); }
        LivingEntity target = getTarget();
        if (target != null && target.isAlive()) {
            getLookControl().setLookAt(target, 30, 30);
            double distance = distanceToSqr(target);
            if (unit == Unit.RIOTER) {
                if (distance > 2.6) getNavigation().moveTo(target, 1.05);
                else {
                    getNavigation().stop();
                    if (attackCooldown == 0) {
                        target.hurt(damageSources().mobAttack(this), (float) unit.damage); // shield bash
                        target.hurt(damageSources().mobAttack(this), 1.0F); // close-range sidearm shot
                        attackCooldown = 24;
                    }
                }
            } else if (distance < (unit == Unit.M202 ? 25 : 9)) {
                // Tactical withdrawal: slowly create space, then stop to fire/reload.
                if (reloadTicks == 0) {
                    Vec3 away = position().subtract(target.position()).normalize();
                    getNavigation().moveTo(getX() + away.x * 4, getY(), getZ() + away.z * 4, 0.75);
                } else getNavigation().stop();
            } else if (distance > unit.range * unit.range) {
                getNavigation().moveTo(target, 0.9);
            } else {
                getNavigation().stop();
                if (attackCooldown == 0 && reloadTicks == 0) fireAt(target);
            }
        } else if (!patrolPoints.isEmpty() && getTarget() == null && getNavigation().isDone()) {
            BlockPosLike point = patrolPoints.get(patrolIndex % patrolPoints.size());
            getNavigation().moveTo(point.x + 0.5, point.y, point.z + 0.5, 0.7);
            if (distanceToSqr(point.x + 0.5, point.y, point.z + 0.5) < 2.25) patrolIndex++;
        }
    }

    private void fireAt(LivingEntity target) {
        if (!hasLineOfSight(target)) return;
        float damage = (float) unit.damage;
        if (unit == Unit.M202) {
            burstShots++;
            target.hurt(damageSources().mobAttack(this), damage * 1.65F);
            if (burstShots >= 4) {
                burstShots = 0;
                reloadTicks = 140; // seven-second reload after the four-rocket salvo
                if (level() instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY() + 0.5, target.getZ(), 1, 0, 0, 0, 0);
                }
            } else attackCooldown = 5;
            level().playSound(null, target.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.45F, 1.4F);
        } else if (unit == Unit.FLAME_TROOPER) {
            target.setSecondsOnFire(2);
            target.hurt(damageSources().mobAttack(this), damage);
            if (level() instanceof ServerLevel server) server.sendParticles(ParticleTypes.FLAME,
                    target.getX(), target.getY() + 0.8, target.getZ(), 7, 0.25, 0.3, 0.25, 0.02);
            attackCooldown = unit.cooldown;
        } else {
            target.hurt(damageSources().mobAttack(this), damage);
            if (unit == Unit.RAIL_TROOPER && level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + 0.8, target.getZ(), 5, 0.15, 0.2, 0.15, 0.02);
            }
            if (unit == Unit.SCOUT_RIFLE || unit == Unit.SCOUT_VETERAN) {
                burstShots++;
                if (burstShots >= 3) { burstShots = 0; reloadTicks = 18; }
                else attackCooldown = 3;
            } else attackCooldown = unit.cooldown;
        }
        if (unit != Unit.M202) level().playSound(null, blockPosition(), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 0.55F, 1.0F);
    }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level().isClientSide && owner != null && owner.equals(player.getUUID()) && stack.is(Items.STICK)) {
            if (patrolPoints.size() >= 16) {
                player.displayClientMessage(Component.literal("This soldier already has 16 patrol points."), true);
                return InteractionResult.CONSUME;
            }
            patrolPoints.add(new BlockPosLike(player.blockPosition().getX(), player.blockPosition().getY(), player.blockPosition().getZ()));
            player.displayClientMessage(Component.literal("Patrol point " + patrolPoints.size() + " added for " + unit.displayName + "."), true);
            return InteractionResult.CONSUME;
        }
        return super.mobInteract(player, hand);
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("BarracksUnit", unit.name());
        tag.putInt("AttackCooldown", attackCooldown);
        tag.putInt("ReloadTicks", reloadTicks);
        tag.putInt("PatrolIndex", patrolIndex);
        if (owner != null) tag.putUUID("BarracksOwner", owner);
        tag.putInt("PatrolCount", patrolPoints.size());
        for (int i = 0; i < patrolPoints.size(); i++) {
            BlockPosLike p = patrolPoints.get(i);
            tag.putInt("PatrolX" + i, p.x); tag.putInt("PatrolY" + i, p.y); tag.putInt("PatrolZ" + i, p.z);
        }
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        float savedHealth = getHealth();
        try { setUnit(Unit.valueOf(tag.getString("BarracksUnit"))); } catch (IllegalArgumentException ignored) { setUnit(Unit.SCOUT); }
        setHealth(Math.min(savedHealth, (float) unit.health));
        attackCooldown = tag.getInt("AttackCooldown");
        reloadTicks = tag.getInt("ReloadTicks");
        patrolIndex = tag.getInt("PatrolIndex");
        owner = tag.hasUUID("BarracksOwner") ? tag.getUUID("BarracksOwner") : null;
        patrolPoints.clear();
        int count = Math.min(16, tag.getInt("PatrolCount"));
        for (int i = 0; i < count; i++) patrolPoints.add(new BlockPosLike(tag.getInt("PatrolX" + i), tag.getInt("PatrolY" + i), tag.getInt("PatrolZ" + i)));
    }
}
