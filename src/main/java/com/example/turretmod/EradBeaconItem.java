package com.example.turretmod;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class EradBeaconItem extends Item {
    public EradBeaconItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW,
                SoundSource.PLAYERS, 0.6F, 0.6F);
        if (!level.isClientSide) {
            EradFlare flare = new EradFlare(player, level);
            flare.setItem(stack);
            flare.shootFromRotation(player, player.getXRot(), player.getYRot(), 0F, 1.4F, 0.5F);
            level.addFreshEntity(flare);
        }
        player.getCooldowns().addCooldown(this, 100);
        stack.consume(1, player);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
