package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Bounces around until it lands somewhere with open sky, then calls in the drop pod. */
public class BeaconBall extends ThrowableItemProjectile {
    private static final int SEARCH_TICKS = 100; // 5 seconds of bouncing
    private int searching = -1; // ticks since the first bounce

    public BeaconBall(EntityType<? extends BeaconBall> type, Level level) {
        super(type, level);
    }

    public BeaconBall(Level level, LivingEntity thrower) {
        super(TurretMod.BEACON_BALL_ENTITY.get(), thrower, level);
    }

    @Override
    protected Item getDefaultItem() {
        return TurretMod.BEACON_BALL.get();
    }

    @Override
    public void tick() {
        super.tick();
        if (searching >= 0) searching++;
        if (level().isClientSide) {
            if (tickCount % 2 == 0) {
                level().addParticle(new DustParticleOptions(new Vector3f(1F, 0.15F, 0.1F), 0.8F),
                        getX(), getY() + 0.15, getZ(), 0, 0, 0);
            }
        } else if (searching > SEARCH_TICKS || tickCount > 400) {
            giveBack();
        }
    }

    /** No spot was found: the beacon drops as an item again. */
    private void giveBack() {
        if (getOwner() instanceof Player player) {
            player.displayClientMessage(Component.translatable("message.turretmod.beacon_failed"), true);
            if (player.getAbilities().instabuild) {
                discard();
                return;
            }
        }
        spawnAtLocation(new ItemStack(TurretMod.BEACON_BALL.get()));
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (searching < 0) searching = 0;
        Direction face = hit.getDirection();

        if (!level().isClientSide && face == Direction.UP) {
            BlockPos spot = hit.getBlockPos().above();
            if (canDeploy(spot)) {
                deploy(spot);
                return;
            }
        }

        Vec3 v = getDeltaMovement();
        double x = v.x * 0.75, y = v.y * 0.6, z = v.z * 0.75;
        if (face.getAxis() == Direction.Axis.X) x = -x;
        if (face.getAxis() == Direction.Axis.Z) z = -z;
        if (face == Direction.DOWN) y = -Math.abs(y);
        if (face == Direction.UP) {
            y = Math.max(0.34, Math.abs(y)); // keeps hopping while it searches
            // Hop off in a new direction each time (the same on client and server).
            double angle = tickCount * 2.4 + getId();
            x = x * 0.4 + Math.cos(angle) * 0.14;
            z = z * 0.4 + Math.sin(angle) * 0.14;
        }
        setDeltaMovement(x, y, z);
        hasImpulse = true;
        if (!level().isClientSide) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.PLAYERS,
                    0.8F, 1.4F);
        }
    }

    /** Needs solid ground and nothing at all between the spot and the sky. */
    private boolean canDeploy(BlockPos spot) {
        Level level = level();
        if (!level.getBlockState(spot).canBeReplaced() || !level.getFluidState(spot).isEmpty()) return false;
        if (!level.getBlockState(spot.below()).isFaceSturdy(level, spot.below(), Direction.UP)) return false;
        BlockPos.MutableBlockPos above = spot.mutable();
        for (int y = spot.getY() + 1; y < level.getMaxBuildHeight(); y++) {
            above.setY(y);
            BlockState state = level.getBlockState(above);
            if (!state.getCollisionShape(level, above).isEmpty() || !state.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    private void deploy(BlockPos spot) {
        level().setBlock(spot, TurretMod.DROP_POD.get().defaultBlockState(), 3);
        if (level().getBlockEntity(spot) instanceof DropPodBlockEntity pod) {
            pod.launch(getOwner() == null ? 0F : -getOwner().getYRot());
        }
        level().playSound(null, spot, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2.0F, 1.3F);
        discard();
    }
}
