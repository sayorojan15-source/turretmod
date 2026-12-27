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

/** The thrown beacon that calls War Machine X down where it lands. */
public class WarFlare extends ThrowableItemProjectile {
    public WarFlare(EntityType<? extends WarFlare> type, Level level) {
        super(type, level);
    }

    public WarFlare(LivingEntity thrower, Level level) {
        super(TurretMod.WAR_FLARE.get(), thrower, level);
    }

    @Override
    protected Item getDefaultItem() {
        return TurretMod.WAR_BEACON_ITEM.get();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            for (int i = 0; i < 4; i++) { // fills the gap since last tick so the trail is unbroken
                double k = i / 4.0;
                level().addParticle(ParticleTypes.END_ROD, getX() - (getX() - xo) * k, getY() - (getY() - yo) * k,
                        getZ() - (getZ() - zo) * k, 0, 0.02, 0);
            }
            level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY(), getZ(), 0, 0.03, 0);
        }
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
        // It needs open sky to fall through and room to stand: five blocks across, seven high.
        boolean open = level().canSeeSky(pos) && !level().getBlockState(pos.below()).getCollisionShape(level(), pos.below()).isEmpty();
        for (BlockPos at : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 6, 1))) {
            if (!open) break;
            open = level().getBlockState(at).getCollisionShape(level(), at).isEmpty();
        }
        if (open) {
            WarMachine machine = TurretMod.WAR_MACHINE.get().create(level());
            if (machine != null) {
                float yaw = player == null ? 0F : player.getYRot() + 180F; // faces the caller
                machine.call(Vec3.atBottomCenterOf(pos), yaw, player);
                level().addFreshEntity(machine);
                level().playSound(null, pos, TurretMod.WAR_BEACON.get(), net.minecraft.sounds.SoundSource.BLOCKS, 3F, 1F);
            }
        } else if (player != null) {
            player.displayClientMessage(Component.translatable("message.turretmod.war_blocked"), true);
            if (!player.isCreative()) spawnAtLocation(new ItemStack(getDefaultItem()));
        }
        discard();
    }
}
