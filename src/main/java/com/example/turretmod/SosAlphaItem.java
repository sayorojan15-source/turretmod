package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** SOS ALPHA: point at open ground and Alpha Predator warps in there. It fights on your side; used while sneaking, it comes as your enemy. */
public class SosAlphaItem extends Item {
    private static final double REACH = 48;

    public SosAlphaItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Vec3 eye = player.getEyePosition();
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(REACH)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.MISS) return refuse(level, player, stack, "message.turretmod.alpha_aim");
        BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
        for (int i = 0; i < 24 && level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty(); i++) {
            pos = pos.below();
        }
        if (!level.isClientSide) {
            Vec3 ground = Vec3.atBottomCenterOf(pos);
            AlphaPredator alpha = TurretMod.ALPHA_PREDATOR.get().create(level);
            if (alpha == null) return InteractionResultHolder.fail(stack);
            // It is huge: it needs five blocks across and eight high.
            boolean room = !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
            for (BlockPos at : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 7, 2))) {
                if (!room) break;
                room = level.getBlockState(at).getCollisionShape(level, at).isEmpty();
            }
            if (!room) return refuse(level, player, stack, "message.turretmod.alpha_blocked");
            alpha.call(ground, player.getYRot() + 180F, player.isShiftKeyDown());
            level.addFreshEntity(alpha);
            level.playSound(null, ground.x, ground.y + 3, ground.z, TurretMod.ALPHA_WARP.get(), SoundSource.HOSTILE, 6F, 1F);
            player.getCooldowns().addCooldown(this, 600);
            stack.consume(1, player);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    private static InteractionResultHolder<ItemStack> refuse(Level level, Player player, ItemStack stack, String why) {
        if (!level.isClientSide) player.displayClientMessage(Component.translatable(why), true);
        return InteractionResultHolder.fail(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.turretmod.sos_alpha.tip"));
        lines.add(Component.translatable("item.turretmod.sos_alpha.tip.enemy"));
    }
}
