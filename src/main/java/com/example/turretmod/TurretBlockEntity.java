package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.Comparator;

public class TurretBlockEntity extends BlockEntity {
    // Tuning values
    private static final double RANGE = 16.0;
    private static final float DAMAGE = 1.5F;   // per bullet (half a heart = 1.0)
    private static final int FIRE_INTERVAL = 2; // ticks between shots (10 per second)
    private static final int SPIN_UP = 15;      // ticks before the first shot

    private TargetMode mode = TargetMode.HOSTILE;
    private int targetId = -1;
    private int spinTicks;

    // Client-side animation
    public float yaw, oldYaw, pitch, oldPitch, spin, oldSpin;
    private float spinSpeed;

    public TurretBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.TURRET_BE.get(), pos, state);
    }

    public TargetMode cycleMode() {
        mode = mode.next();
        targetId = -1;
        spinTicks = 0;
        sync();
        return mode;
    }

    private Vec3 pivot() {
        return Vec3.atLowerCornerOf(worldPosition).add(0.5, 0.95, 0.5);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TurretBlockEntity turret) {
        if (level.isClientSide) {
            turret.animate(level);
        } else {
            turret.serverTick((ServerLevel) level);
        }
    }

    private void serverTick(ServerLevel level) {
        // A redstone signal switches the turret off.
        if (level.hasNeighborSignal(worldPosition)) {
            setTarget(-1);
            return;
        }

        Mob target = level.getEntity(targetId) instanceof Mob mob && isValid(level, mob) ? mob : null;
        if (target == null && level.getGameTime() % 5 == 0) {
            target = level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(RANGE),
                            mob -> isValid(level, mob))
                    .stream()
                    .min(Comparator.comparingDouble(mob -> mob.distanceToSqr(pivot())))
                    .orElse(null);
        }

        setTarget(target == null ? -1 : target.getId());
        if (target == null) return;

        spinTicks++;
        if (spinTicks >= SPIN_UP && spinTicks % FIRE_INTERVAL == 0) {
            shoot(level, target);
        }
    }

    private boolean isValid(Level level, Mob mob) {
        Vec3 start = pivot();
        Vec3 end = mob.getBoundingBox().getCenter();
        if (!mob.isAlive() || mob.isInvulnerable() || !mode.matches(mob)) return false;
        if (start.distanceToSqr(end) > RANGE * RANGE) return false;
        // Start just outside the turret so it doesn't block its own view.
        Vec3 from = start.add(end.subtract(start).normalize().scale(0.8));
        return level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private void shoot(ServerLevel level, Mob target) {
        Vec3 start = pivot();
        Vec3 path = target.getBoundingBox().getCenter().subtract(start);
        Vec3 dir = path.normalize();
        Vec3 muzzle = start.add(dir.scale(0.9));

        level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0.01);
        for (double d = 1.5; d < path.length(); d += 1.0) {
            Vec3 p = start.add(dir.scale(d));
            level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, worldPosition, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.BLOCKS, 0.6F,
                1.6F + level.random.nextFloat() * 0.2F);

        // Skip the usual post-hit immunity so every bullet counts.
        target.invulnerableTime = 0;
        target.hurt(level.damageSources().generic(), DAMAGE);
    }

    private void setTarget(int id) {
        if (id == targetId) return;
        if (id == -1) spinTicks = 0;
        targetId = id;
        sync();
    }

    private void animate(Level level) {
        oldYaw = yaw;
        oldPitch = pitch;
        oldSpin = spin;

        Entity target = targetId == -1 ? null : level.getEntity(targetId);
        if (target != null) {
            Vec3 d = target.getBoundingBox().getCenter().subtract(pivot());
            float wantYaw = (float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG);
            float wantPitch = (float) (Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
            yaw += Mth.wrapDegrees(wantYaw - yaw) * 0.4F;
            pitch += (wantPitch - pitch) * 0.4F;
            spinSpeed = Math.min(45F, spinSpeed + 3F);
        } else {
            pitch *= 0.9F;
            spinSpeed = Math.max(0F, spinSpeed - 1.5F);
        }
        spin += spinSpeed;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Mode", mode.name());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (TargetMode m : TargetMode.values()) {
            if (m.name().equals(tag.getString("Mode"))) mode = m;
        }
        targetId = tag.contains("Target") ? tag.getInt("Target") : -1;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        tag.putInt("Target", targetId);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
