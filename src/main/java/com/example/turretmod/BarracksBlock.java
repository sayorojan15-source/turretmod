package com.example.turretmod;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class BarracksBlock extends BaseEntityBlock {
    public static final MapCodec<BarracksBlock> CODEC = simpleCodec(BarracksBlock::new);

    public BarracksBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BarracksBlockEntity(pos, state); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TurretMod.BARRACKS_BE.get(), BarracksBlockEntity::tick);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide || !(level.getBlockEntity(pos) instanceof BarracksBlockEntity barracks))
            return InteractionResult.sidedSuccess(level.isClientSide);
        if (player.isShiftKeyDown()) {
            barracks.cycleUnit(player);
        } else {
            barracks.deploy(player);
        }
        return InteractionResult.CONSUME;
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                         Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide || !(level.getBlockEntity(pos) instanceof BarracksBlockEntity barracks))
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        if (stack.is(Items.GOLD_INGOT)) {
            int cost = barracks.nextUpgradeCost();
            if (cost > 0 && barracks.upgrade(player)) {
                return ItemInteractionResult.CONSUME;
            }
            player.displayClientMessage(Component.literal("Barracks upgrade requires " + Math.max(0, cost) + " gold ingots."), true);
            return ItemInteractionResult.CONSUME;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
}
