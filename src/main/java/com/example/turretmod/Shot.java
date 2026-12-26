package com.example.turretmod;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.HashSet;
import java.util.Set;

/** A bullet, rocket or plasma bolt fired by a soldier. It only ever hits enemies and walls. */
public class Shot extends Entity {
    public static final int BULLET = 0, ROCKET = 1, PLASMA = 2, HEAVY = 3; // HEAVY: the drop troopers' bolt
    private static final EntityDataAccessor<Integer> KIND =
            SynchedEntityData.defineId(Shot.class, EntityDataSerializers.INT);

    private LivingEntity owner;
    private Gunner gunner;
    private float damage;
    private final Set<Integer> pierced = new HashSet<>();

    public Shot(EntityType<? extends Shot> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void launch(Soldier soldier, int kind, float power, Vec3 from, Vec3 velocity) {
        launch(soldier, soldier, kind, power, from, velocity);
    }

    public void launch(LivingEntity shooter, Gunner rules, int kind, float power, Vec3 from, Vec3 velocity) {
        owner = shooter;
        gunner = rules;
        damage = power;
        entityData.set(KIND, kind);
        setPos(from);
        setDeltaMovement(velocity);
    }

    public int kind() {
        return entityData.get(KIND);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, BULLET);
    }

    // Plain entities do not pick up their speed from the spawn packet on their own.
    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        setDeltaMovement(packet.getXa(), packet.getYa(), packet.getZa());
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 from = position();
        Vec3 to = from.add(getDeltaMovement());
        if (level().isClientSide) {
            if (kind() == ROCKET) {
                Vec3 step = getDeltaMovement();
                for (int i = 0; i < 3; i++) { // an unbroken smoke trail
                    Vec3 at = from.add(step.scale(i / 3.0));
                    level().addParticle(ParticleTypes.SMOKE, at.x, at.y, at.z, 0, 0.01, 0);
                }
                level().addParticle(ParticleTypes.FLAME, from.x, from.y, from.z, 0, 0, 0);
            } else if (kind() == HEAVY) {
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, from.x, from.y, from.z, 0, 0, 0);
                level().addParticle(ParticleTypes.ELECTRIC_SPARK, from.x, from.y, from.z, 0, 0, 0);
            } else if (kind() == PLASMA) {
                level().addParticle(ParticleTypes.ELECTRIC_SPARK, from.x, from.y, from.z, 0, 0, 0);
            }
            setPos(to);
            return;
        }
        if (owner == null || tickCount > 40) {
            discard();
            return;
        }
        HitResult wall = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();

        for (LivingEntity entity : level().getEntitiesOfClass(LivingEntity.class,
                new AABB(from, end).inflate(1), e -> gunner.canHarm(e))) {
            AABB box = entity.getBoundingBox().inflate(0.25);
            if (pierced.contains(entity.getId()) || (!box.contains(from) && box.clip(from, end).isEmpty())) continue;
            if (kind() == ROCKET) {
                explode(entity.getBoundingBox().getCenter());
                return;
            }
            strike(entity, damage);
            if (kind() == HEAVY) {
                splash(entity.getBoundingBox().getCenter());
                discard();
                return;
            }
            pierced.add(entity.getId());
            // Plasma goes through up to three enemies, bullets stop at the first.
            if (kind() == BULLET || pierced.size() >= 3) {
                discard();
                return;
            }
        }
        if (wall.getType() != HitResult.Type.MISS) {
            if (kind() == ROCKET) explode(end);
            if (kind() == HEAVY) splash(end);
            discard();
            return;
        }
        setPos(to);
    }

    private void strike(LivingEntity entity, float amount) {
        entity.invulnerableTime = 0;
        if (entity.hurt(damageSources().mobAttack(owner), amount)) {
            Vec3 push = getDeltaMovement().normalize();
            entity.knockback(kind() == PLASMA ? 0.5 : kind() == HEAVY ? 0.25 : 0.12, -push.x, -push.z);
            entity.hurtMarked = true;
        }
    }

    /** The burst of blue where a heavy bolt lands. Looks only: the damage is the direct hit. */
    private void splash(Vec3 at) {
        ServerLevel level = (ServerLevel) level();
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 12, 0.1, 0.1, 0.1, 0.09);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 16, 0.15, 0.15, 0.15, 0.4);
        level.playSound(null, at.x, at.y, at.z, TurretMod.ERAD_HIT.get(), SoundSource.NEUTRAL, 0.8F, 0.9F + random.nextFloat() * 0.2F);
    }

    private void explode(Vec3 at) {
        ServerLevel level = (ServerLevel) level();
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 5, 0.3, 0.3, 0.3, 0);
        level.playSound(null, at.x, at.y, at.z, TurretMod.ROCKET_EXPLODE.get(), SoundSource.NEUTRAL, 0.6F, 1.35F);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(2.5),
                e -> gunner.canHarm(e))) {
            double distance = entity.getBoundingBox().getCenter().distanceTo(at);
            if (distance <= 2.5) strike(entity, damage * (float) (1 - distance / 5));
        }
        discard();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96 * 96;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
