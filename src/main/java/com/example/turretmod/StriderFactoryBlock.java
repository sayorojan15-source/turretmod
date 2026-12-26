package com.example.turretmod;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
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

import java.util.ArrayList;
import java.util.List;

/** The floor plate in the middle of the 5 by 5 hangar. TurretPartBlocks make its back and side walls. */
public class StriderFactoryBlock extends BaseEntityBlock {
    public static final MapCodec<StriderFactoryBlock> CODEC = simpleCodec(StriderFactoryBlock::new);
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 2, 16);

    public StriderFactoryBlock(Properties properties) {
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

    private static List<BlockPos> walls(BlockPos centre, Direction front) {
        Direction side = front.getClockWise();
        List<BlockPos> cells = new ArrayList<>();
        for (int across = -2; across <= 2; across++) {
            for (int along = -2; along <= 2; along++) {
                if (Math.abs(across) != 2 && along != -2) continue;
                for (int up = 0; up <= 2; up++) cells.add(centre.relative(side, across).relative(front, along).above(up));
            }
        }
        return cells;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos at = context.getClickedPos();
        boolean free = level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(2, 0, 2), e -> !(e instanceof TurretHull)).isEmpty();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 0; y <= 2; y++) free &= level.getBlockState(at.offset(x, y, z)).canBeReplaced();
            }
        }
        if (free) return defaultBlockState();
        if (level.isClientSide && context.getPlayer() != null) {
            context.getPlayer().displayClientMessage(Component.translatable("message.turretmod.no_room_factory"), true);
        }
        return null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        Direction front = placer == null ? Direction.SOUTH : placer.getDirection().getOpposite(); // door faces the builder
        for (BlockPos cell : walls(pos, front)) {
            level.setBlock(cell, TurretMod.TURRET_PART.get().defaultBlockState()
                    .setValue(TurretPartBlock.X, cell.getX() - pos.getX() + 2)
                    .setValue(TurretPartBlock.Y, cell.getY() - pos.getY())
                    .setValue(TurretPartBlock.Z, cell.getZ() - pos.getZ() + 2), 3);
        }
        if (level.getBlockEntity(pos) instanceof StriderFactoryBlockEntity factory) factory.setFront(front);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StriderFactoryBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TurretMod.WAR_FACTORY_BE.get(), StriderFactoryBlockEntity::tick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof StriderFactoryBlockEntity factory) {
            serverPlayer.openMenu(factory, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof StriderFactoryBlockEntity factory) factory.recall();
            for (BlockPos cell : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 2, 2))) {
                BlockState part = level.getBlockState(cell);
                if (part.is(TurretMod.TURRET_PART.get()) && TurretPartBlock.core(cell, part).equals(pos)) {
                    level.removeBlock(cell, false);
                }
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
