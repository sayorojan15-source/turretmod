package com.example.turretmod;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;

import java.util.function.Consumer;

/** One of Alpha Predator's rockets, or its red warhead. Both sides follow the same arc. No block damage. */
public class AlphaMissile extends Entity implements IEntityWithComplexSpawn {
    private final double[] from = new double[3], to = new double[3];
    private double apex;
    private int flight = 1;
    private boolean nuke;
    private AlphaPredator owner;

    public static Consumer<AlphaMissile> clientTick = missile -> {};

    public AlphaMissile(EntityType<? extends AlphaMissile> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void launch(AlphaPredator by, Vec3 start, Vec3 end, double height, int ticks, boolean warhead) {
        owner = by;
        from[0] = start.x; from[1] = start.y; from[2] = start.z;
        to[0] = end.x; to[1] = end.y; to[2] = end.z;
        apex = height;
        flight = ticks;
        nuke = warhead;
        setPos(start);
    }

    public boolean nuke() {
        return nuke;
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        for (double d : from) buffer.writeDouble(d);
        for (double d : to) buffer.writeDouble(d);
        buffer.writeDouble(apex);
        buffer.writeVarInt(flight);
        buffer.writeBoolean(nuke);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        for (int i = 0; i < 3; i++) from[i] = buffer.readDouble();
        for (int i = 0; i < 3; i++) to[i] = buffer.readDouble();
        apex = buffer.readDouble();
        flight = Math.max(1, buffer.readVarInt());
        nuke = buffer.readBoolean();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    // The client follows its own copy of the arc, not position packets.
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
    }

    @Override
    public void tick() {
        super.tick();
        double[] p = Ballistics.point(from, to, apex, Math.min(1.0, tickCount / (double) flight), new double[3]);
        Vec3 last = position(), next = new Vec3(p[0], p[1], p[2]);
        setDeltaMovement(next.subtract(last));
        if (level().isClientSide) {
            setPos(next);
            clientTick.accept(this);
            return;
        }
        if (owner == null || owner.isRemoved()) {
            discard();
            return;
        }
        HitResult wall = level().clip(new ClipContext(last, next, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY, CollisionContext.empty()));
        if (wall.getType() != HitResult.Type.MISS) {
            detonate(wall.getLocation());
            return;
        }
        for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class, new AABB(last, next).inflate(1),
                owner::isEnemy)) {
            if (victim.getBoundingBox().inflate(0.3).clip(last, next).isPresent()) {
                detonate(victim.getBoundingBox().getCenter());
                return;
            }
        }
        setPos(next);
        if (tickCount >= flight) detonate(next);
    }

    private void detonate(Vec3 at) {
        ServerLevel level = (ServerLevel) level();
        double radius = nuke ? AlphaSpec.NUKE_RADIUS : AlphaSpec.ROCKET_BLAST;
        Vec3 eye = at.add(0, 1.0, 0);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
                owner::isEnemy)) {
            AABB box = victim.getBoundingBox();
            Vec3 nearest = new Vec3(Math.max(box.minX, Math.min(at.x, box.maxX)),
                    Math.max(box.minY, Math.min(at.y, box.maxY)), Math.max(box.minZ, Math.min(at.z, box.maxZ)));
            if (nearest.distanceTo(at) > radius) continue;
            // Solid cover protects from a rocket, not from the warhead.
            if (!nuke && level.clip(new ClipContext(eye, box.getCenter(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS) continue;
            victim.invulnerableTime = 0;
            victim.hurt(new net.minecraft.world.damagesource.DamageSource(level.registryAccess()
                            .registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                            .getHolderOrThrow(nuke ? AlphaPredator.NUKE_DAMAGE : AlphaPredator.ATTACK), this, owner),
                    nuke ? AlphaSpec.NUKE_DAMAGE : AlphaSpec.ROCKET_DAMAGE);
            Vec3 away = victim.position().subtract(at).multiply(1, 0, 1);
            if (away.lengthSqr() > 0.01) away = away.normalize();
            victim.setDeltaMovement(victim.getDeltaMovement().add(away.x * (nuke ? 2.2 : 0.25), nuke ? 0.9 : 0.12,
                    away.z * (nuke ? 2.2 : 0.25)));
            victim.hurtMarked = true;
        }
        if (nuke) {
            level.playSound(null, at.x, at.y, at.z, TurretMod.ALPHA_NUKE_BOOM.get(), SoundSource.HOSTILE, 8F, 1F);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 1, at.z, 8, 3, 1, 3, 0);
            level.sendParticles(ParticleTypes.FLASH, at.x, at.y + 2, at.z, 4, 2, 1, 2, 0);
            level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.5, at.z, 220, 0.6, 0.3, 0.6, 0.6);
            // a stem and a cap, no bigger than a few blocks
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 3, at.z, 50, 0.5, 2, 0.5, 0.02);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 6.5, at.z, 80, 2.5, 0.8, 2.5, 0.03);
            level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 1, at.z, 50, 2.5, 0.5, 2.5, 0);
        } else {
            level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 2, 0.4, 0.3, 0.4, 0);
            level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.2, at.z, 16, 0.2, 0.2, 0.2, 0.18);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.5, at.z, 6, 0.6, 0.4, 0.6, 0.02);
            level.playSound(null, at.x, at.y, at.z, TurretMod.ROCKET_EXPLODE.get(), SoundSource.HOSTILE, 2F, 0.9F);
        }
        discard();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 192 * 192;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
