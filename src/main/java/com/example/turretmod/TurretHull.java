package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * An unseen living body wrapped round a turret's blocks. Monsters can only fight living things, so this
 * is what they target: their own melee, arrows, fireballs, blasts and spells all land on it, and the
 * damage is passed to the turret. It is never saved; the turret makes a new one when it needs to.
 */
public class TurretHull extends Mob {
    private static final double NOTICE = 16;

    private BlockPos turret;
    private Vec3 anchor;

    public TurretHull(EntityType<? extends TurretHull> type, Level level) {
        super(type, level);
        noPhysics = true;
        blocksBuilding = false;
        setNoAi(true);
        setNoGravity(true);
        setInvisible(true);
        setSilent(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 300)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    /** Called by the turret every tick; hands back its hull, making one if there is none. */
    public static <T extends BlockEntity & Armoured> TurretHull keep(ServerLevel level, TurretHull hull,
                                                                  EntityType<TurretHull> type, T turret, Vec3 at) {
        if (hull != null && !hull.isRemoved()) return hull;
        if (level.getGameTime() % 10 != 0) return null;
        TurretHull made = type.create(level);
        if (made == null) return null;
        made.turret = turret.getBlockPos();
        made.anchor = at;
        made.moveTo(at.x, at.y, at.z, 0F, 0F);
        made.copyHealth(turret);
        made.setCustomName(Component.translatable("entity.turretmod.turret_hull"));
        level.addFreshEntity(made);
        return made;
    }

    private void copyHealth(Armoured armoured) {
        if (getMaxHealth() != armoured.maxHealth()) getAttribute(Attributes.MAX_HEALTH).setBaseValue(armoured.maxHealth());
        float health = Math.max(1F, armoured.health());
        if (getHealth() != health) setHealth(health);
    }

    private Armoured owner() {
        return turret != null && level().getBlockEntity(turret) instanceof Armoured armoured
                && !((BlockEntity) armoured).isRemoved() ? armoured : null;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        Armoured owner = owner();
        if (owner == null) {
            discard();
            return;
        }
        setPos(anchor);
        copyHealth(owner);
        if ((tickCount + getId()) % 20 == 0) drawFire();
    }

    /** Monsters with nothing else to fight, and a clear view, turn on the turret. */
    private void drawFire() {
        for (Mob mob : level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(NOTICE, 8, NOTICE),
                m -> m.isAlive() && m.getTarget() == null && TargetMode.of(m) == TargetMode.HOSTILE)) {
            if (!mob.hasLineOfSight(this)) continue;
            if (mob instanceof Warden warden) warden.increaseAngerAt(this, 40, false);
            mob.setTarget(this);
            mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, this); // for mobs run by a brain instead
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || amount <= 0) return false;
        Entity by = source.getEntity();
        if (by instanceof Soldier || by instanceof DropTrooper || by instanceof WarStrider || by instanceof BehemothTank || by instanceof WarMachine
                || by instanceof AlphaPredator alpha && !alpha.enemy()) return false;
        if (by instanceof Player player && !player.isCreative()) return false;
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.DROWN)) return false;
        if (invulnerableTime > 10 && !source.is(DamageTypeTags.BYPASSES_COOLDOWN)) return false;
        Armoured owner = owner();
        if (owner == null) return false;
        invulnerableTime = 20;
        if (by instanceof LivingEntity attacker) setLastHurtByMob(attacker);
        owner.setHealth(owner.health() - amount);
        level().playSound(null, getX(), getY() + 1, getZ(), SoundEvents.IRON_GOLEM_HURT, SoundSource.BLOCKS, 0.7F, 0.6F);
        if (owner.health() <= 0) destroyTurret((ServerLevel) level());
        else copyHealth(owner);
        return true;
    }

    /** Wrecks the turret: a blast that harms nothing, the contents dropped, the block itself lost. */
    private void destroyTurret(ServerLevel level) {
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 60, 1, 0.8, 1, 0.05);
        level.playSound(null, getX(), getY() + 1, getZ(), TurretMod.ROCKET_EXPLODE.get(), SoundSource.BLOCKS, 2F, 0.6F);
        for (Player player : level.getEntitiesOfClass(Player.class, new AABB(turret).inflate(48))) {
            player.displayClientMessage(Component.translatable("message.turretmod.wrecked",
                    level.getBlockState(turret).getBlock().getName()), false);
        }
        level.destroyBlock(turret, false);
        discard();
    }

    // Solid to attacks, but not to the player's crosshair, so the blocks can still be used and mined.
    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean canBeHitByProjectile() { return isAlive(); }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public void push(Entity entity) {}

    @Override
    protected void doPush(Entity entity) {}

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public boolean isInWall() { return false; }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) { return false; }

    @Override
    public void setRemainingFireTicks(int ticks) {}

    @Override
    public boolean isIgnoringBlockTriggers() { return true; }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public boolean shouldShowName() { return false; }

    @Override
    public boolean isCustomNameVisible() { return false; }
}
