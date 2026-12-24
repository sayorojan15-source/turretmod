package com.example.turretmod;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TurretBlock extends BaseEntityBlock {
    public static final MapCodec<TurretBlock> CODEC = simpleCodec(TurretBlock::new);
    private static final VoxelShape SHAPE = box(1, 0, 1, 15, 14, 15);

    public TurretBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED; // the renderer draws everything, so it can animate
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TurretBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TurretMod.TURRET_BE.get(), TurretBlockEntity::tick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.getBlockEntity(pos) instanceof TurretBlockEntity turret) {
            // Face the same way as the player who placed it.
            if (state.is(TurretMod.HEAVY_TURRET.get())) {
                Direction forward = Direction.fromYRot(placer == null ? 0F : placer.getYRot());
                for (BlockPos cell : footprint(pos, forward)) {
                    level.setBlock(cell, TurretMod.TURRET_PART.get().defaultBlockState()
                            .setValue(TurretPartBlock.X, cell.getX() - pos.getX() + 2)
                            .setValue(TurretPartBlock.Z, cell.getZ() - pos.getZ() + 2), 3);
                }
                turret.startDeploy(-forward.toYRot()); // lines the platform up with the blocks
            } else {
                turret.startDeploy(placer == null ? 0F : -placer.getYRot());
            }
        }
    }

    /** The 3 wide, 5 long area around the heavy turret, not counting the centre. */
    private static List<BlockPos> footprint(BlockPos center, Direction forward) {
        List<BlockPos> cells = new ArrayList<>();
        Direction side = forward.getClockWise();
        for (int w = -1; w <= 1; w++) {
            for (int l = -2; l <= 2; l++) {
                if (w != 0 || l != 0) cells.add(center.relative(side, w).relative(forward, l));
            }
        }
        return cells;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (defaultBlockState().is(TurretMod.HEAVY_TURRET.get())) {
            Level level = context.getLevel();
            for (BlockPos cell : footprint(context.getClickedPos(), context.getHorizontalDirection())) {
                if (!level.getBlockState(cell).canBeReplaced()) {
                    if (level.isClientSide && context.getPlayer() != null) {
                        context.getPlayer().displayClientMessage(
                                Component.translatable("message.turretmod.no_room"), true);
                    }
                    return null;
                }
            }
        }
        return defaultBlockState();
    }

    // Repair with an iron ingot.
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.is(Items.IRON_INGOT) && level.getBlockEntity(pos) instanceof TurretBlockEntity turret
                && turret.isDamaged()) {
            if (!level.isClientSide) {
                turret.repair(20);
                stack.consume(1, player);
                player.displayClientMessage(Component.translatable("message.turretmod.repaired",
                        turret.getHealth(), turret.maxHealth()), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof TurretBlockEntity turret) {
            serverPlayer.openMenu(turret, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof TurretBlockEntity turret) {
            turret.dropAmmo();
            if (state.is(TurretMod.HEAVY_TURRET.get())) {
                // Clear every platform piece that belongs to this turret.
                for (BlockPos cell : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 0, 2))) {
                    BlockState part = level.getBlockState(cell);
                    if (part.is(TurretMod.TURRET_PART.get()) && TurretPartBlock.core(cell, part).equals(pos)) {
                        level.removeBlock(cell, false);
                    }
                }
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
