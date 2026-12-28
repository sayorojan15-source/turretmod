package com.example.turretmod;

import java.util.ArrayDeque;
import java.util.function.Consumer;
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
    private static final byte LANDED_EVENT = 100;
    /** Set by the client: the burst where the canister comes down. */
    public static Consumer<WarFlare> clientImpact = flare -> {};
    /** Where it was on the last few ticks, newest first. Client only, for the ribbon behind it. */
    public final ArrayDeque<Vec3> trail = new ArrayDeque<>();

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
        if (!level().isClientSide) return;
        trail.addFirst(new Vec3(xo, yo, zo));
        while (trail.size() > 7) trail.removeLast();
        if (tickCount < 2) return; // not in the thrower's face
        for (int i = 0; i < 2; i++) { // sparks shaken loose as it tumbles
            level().addParticle(ParticleTypes.ELECTRIC_SPARK, getRandomX(0.6), getRandomY(), getRandomZ(0.6),
                    random.nextGaussian() * 0.12, random.nextGaussian() * 0.12, random.nextGaussian() * 0.12);
        }
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == LANDED_EVENT) clientImpact.accept(this);
        else super.handleEntityEvent(id);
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
            }
        } else if (player != null) {
            player.displayClientMessage(Component.translatable("message.turretmod.war_blocked"), true);
            if (!player.isCreative()) spawnAtLocation(new ItemStack(getDefaultItem()));
        }
        level().broadcastEntityEvent(this, LANDED_EVENT);
        discard();
    }
}
