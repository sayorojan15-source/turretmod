package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The thrown beacon that calls an Erad MK3 down where it lands. */
public class EradFlare extends ThrowableItemProjectile {
    public EradFlare(EntityType<? extends EradFlare> type, Level level) {
        super(type, level);
    }

    public EradFlare(LivingEntity thrower, Level level) {
        super(TurretMod.ERAD_FLARE.get(), thrower, level);
    }

    @Override
    protected Item getDefaultItem() {
        return TurretMod.ERAD_BEACON.get();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY(), getZ(), 0, 0, 0);
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level().isClientSide) return;
        BlockPos pos = blockPosition();
        if (hit instanceof BlockHitResult block) {
            pos = block.getBlockPos().relative(block.getDirection() == Direction.DOWN ? Direction.DOWN : block.getDirection());
        }
        // Drop to the floor below wherever it struck.
        for (int i = 0; i < 24 && level().getBlockState(pos.below()).getCollisionShape(level(), pos.below()).isEmpty(); i++) {
            pos = pos.below();
        }
        Player player = getOwner() instanceof Player p ? p : null;
        boolean open = level().canSeeSky(pos) && !level().getBlockState(pos.below()).getCollisionShape(level(), pos.below()).isEmpty();
        for (int y = 0; y <= 3 && open; y++) open = level().getBlockState(pos.above(y)).getCollisionShape(level(), pos.above(y)).isEmpty();
        if (open) {
            EradPod pod = TurretMod.ERAD_POD.get().create(level());
            if (pod != null) {
                float yaw = player == null ? 0F : player.getYRot() + 180F; // hatch towards the caller
                pod.launch(Vec3.atBottomCenterOf(pos), yaw);
                level().addFreshEntity(pod);
                level().playSound(null, pos, TurretMod.ARTILLERY_WHISTLE.get(), net.minecraft.sounds.SoundSource.BLOCKS, 4F, 0.7F);
            }
        } else {
            if (player != null) {
                player.displayClientMessage(Component.translatable("message.turretmod.erad_blocked"), true);
                if (!player.isCreative()) spawnAtLocation(new ItemStack(getDefaultItem()));
            }
        }
        discard();
    }
}
