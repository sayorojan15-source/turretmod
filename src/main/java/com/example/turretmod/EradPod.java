package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/**
 * The Erad MK3 Drop Pod. Both sides work its height and hatches out from the launch time,
 * so it moves smoothly and costs no packets on the way down. It is separate from the turret drop pod.
 */
public class EradPod extends Entity {
    private static final EntityDataAccessor<Integer> LAUNCH =
            SynchedEntityData.defineId(EradPod.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> GROUND =
            SynchedEntityData.defineId(EradPod.class, EntityDataSerializers.FLOAT);

    /** Set by the client, so that this class never touches client code. */
    public static Consumer<EradPod> clientTick = pod -> {};

    private int deployed;
    private boolean struck;
    public boolean sawFall, sawImpact; // client: plays the landing once, and only if it was watched

    public EradPod(EntityType<? extends EradPod> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void launch(Vec3 ground, float yaw) {
        entityData.set(LAUNCH, (int) level().getGameTime());
        entityData.set(GROUND, (float) ground.y);
        setPos(ground.x, ground.y + EradSpec.DROP, ground.z);
        setYRot(yaw);
    }

    /** Ticks since launch. */
    public int age() {
        return (int) level().getGameTime() - entityData.get(LAUNCH);
    }

    public float ground() {
        return entityData.get(GROUND);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(LAUNCH, 0);
        builder.define(GROUND, 0F);
    }

    @Override
    public void tick() {
        super.tick();
        int age = age();
        setPos(getX(), ground() + EradSpec.height(age), getZ());
        if (level().isClientSide) {
            clientTick.accept(this);
            return;
        }
        ServerLevel level = (ServerLevel) level();
        if (!struck && age >= EradSpec.FALL) strike(level);
        if (deployed < EradSpec.TROOPERS && age >= EradSpec.emergeAt(deployed)) deploy(level, deployed++);
        if (age > EradSpec.LIFETIME && deployed >= EradSpec.TROOPERS) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.5, getZ(), 60, 1, 1, 1, 0.03);
            discard();
        }
    }

    /** The shockwave: throws hostile mobs back. Blocks, players and friends are left alone. */
    private void strike(ServerLevel level) {
        struck = true;
        Vec3 at = position();
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(EradSpec.IMPACT_RADIUS, 4,
                EradSpec.IMPACT_RADIUS), m -> m.isAlive() && TargetMode.of(m) == TargetMode.HOSTILE)) {
            double distance = mob.position().distanceTo(at);
            if (distance > EradSpec.IMPACT_RADIUS) continue;
            float near = (float) (1 - distance / (EradSpec.IMPACT_RADIUS * 1.5));
            mob.hurt(damageSources().explosion(this, null), EradSpec.IMPACT_DAMAGE * near);
            mob.knockback(2.2 * near, at.x - mob.getX(), at.z - mob.getZ());
            mob.setDeltaMovement(mob.getDeltaMovement().add(0, 0.35 * near, 0));
            mob.hurtMarked = true;
        }
        level.playSound(null, at.x, at.y, at.z, TurretMod.ERAD_IMPACT.get(), SoundSource.BLOCKS, 6F, 1F);
    }

    private void deploy(ServerLevel level, int index) {
        DropTrooper trooper = TurretMod.DROP_TROOPER.get().create(level);
        if (trooper == null) return;
        Vec3 forward = Vec3.directionFromRotation(0, getYRot());
        Vec3 side = new Vec3(-forward.z, 0, forward.x).scale(index == 0 ? 0.5 : -0.5);
        Vec3 inside = position().add(side).add(forward.scale(0.1)).add(0, 0.5, 0);
        Vec3 wanted = position().add(side.scale(2.2)).add(forward.scale(4.6));
        Vec3 exit = DropTrooper.standing(level, wanted, ground());
        trooper.moveTo(inside.x, inside.y, inside.z, getYRot(), 0F);
        trooper.yBodyRot = trooper.yHeadRot = getYRot();
        trooper.emerge(BlockPos.containing(exit), inside, exit);
        level.addFreshEntity(trooper);
        if (index == 0) level.playSound(null, blockPosition(), TurretMod.ERAD_DEPLOY.get(), SoundSource.NEUTRAL, 1.5F, 1F);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(3, 3, 3);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 192 * 192;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(LAUNCH, tag.getInt("Launch"));
        entityData.set(GROUND, tag.getFloat("Ground"));
        deployed = tag.getInt("Deployed");
        struck = tag.getBoolean("Struck");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Launch", entityData.get(LAUNCH));
        tag.putFloat("Ground", ground());
        tag.putInt("Deployed", deployed);
        tag.putBoolean("Struck", struck);
    }
}
