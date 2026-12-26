package com.example.turretmod;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.Containers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One corner of the 2 by 2 boulder silo (the one with the smallest x and z). The other three are
 * TurretPartBlocks. Right-click changes what it shoots at.
 */
public class SiloBlock extends BaseEntityBlock {
    public static final MapCodec<SiloBlock> CODEC = simpleCodec(SiloBlock::new);
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 16, 16);
    private static final int[][] OTHERS = {{1, 0}, {0, 1}, {1, 1}};

    public SiloBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos at = context.getClickedPos();
        boolean free = level.getEntitiesOfClass(LivingEntity.class, new AABB(at).expandTowards(1, 0, 1), e -> !(e instanceof TurretHull)).isEmpty();
        for (int[] o : OTHERS) free &= level.getBlockState(at.offset(o[0], 0, o[1])).canBeReplaced();
        if (free) return defaultBlockState();
        if (level.isClientSide && context.getPlayer() != null) {
            context.getPlayer().displayClientMessage(Component.translatable("message.turretmod.no_room_silo"), true);
        }
        return null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        for (int[] o : OTHERS) {
            level.setBlock(pos.offset(o[0], 0, o[1]), TurretMod.TURRET_PART.get().defaultBlockState()
                    .setValue(TurretPartBlock.X, o[0] + 2)
                    .setValue(TurretPartBlock.Y, 0)
                    .setValue(TurretPartBlock.Z, o[1] + 2), 3);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SiloBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TurretMod.SILO_BE.get(), SiloBlockEntity::tick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.is(Items.IRON_INGOT) && level.getBlockEntity(pos) instanceof Armoured armoured
                && armoured.health() < armoured.maxHealth()) {
            return Armoured.patch(armoured, stack, level, player);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof SiloBlockEntity silo) {
            serverPlayer.openMenu(silo, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof SiloBlockEntity silo) {
                for (int slot = 0; slot < silo.items.getSlots(); slot++) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            silo.items.getStackInSlot(slot).copy());
                }
            }
            for (int[] o : OTHERS) {
                BlockPos cell = pos.offset(o[0], 0, o[1]);
                BlockState part = level.getBlockState(cell);
                if (part.is(TurretMod.TURRET_PART.get()) && TurretPartBlock.core(cell, part).equals(pos)) {
                    level.removeBlock(cell, false);
                }
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
