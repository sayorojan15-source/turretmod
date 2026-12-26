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

/** The turntable at the middle of the 7 by 7 works. BehemothPartBlocks make the shed round its back. */
public class BehemothFactoryBlock extends BaseEntityBlock {
    public static final MapCodec<BehemothFactoryBlock> CODEC = simpleCodec(BehemothFactoryBlock::new);
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 2, 16);

    public BehemothFactoryBlock(Properties properties) {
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

    /** Side walls three out from the middle and a back wall, four blocks high; the bay and door stay open. */
    private static List<BlockPos> walls(BlockPos centre, Direction front) {
        Direction side = front.getClockWise();
        List<BlockPos> cells = new ArrayList<>();
        for (int across = -3; across <= 3; across++) {
            for (int along = -3; along <= -1; along++) {
                if (Math.abs(across) != 3 && along != -3) continue;
                for (int up = 0; up <= 3; up++) cells.add(centre.relative(side, across).relative(front, along).above(up));
            }
        }
        return cells;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos at = context.getClickedPos();
        boolean free = level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(3, 0, 3),
                e -> !(e instanceof TurretHull)).isEmpty();
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                for (int y = 0; y <= 3; y++) free &= level.getBlockState(at.offset(x, y, z)).canBeReplaced();
            }
        }
        if (free) return defaultBlockState();
        if (level.isClientSide && context.getPlayer() != null) {
            context.getPlayer().displayClientMessage(Component.translatable("message.turretmod.no_room_behemoth"), true);
        }
        return null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        Direction front = placer == null ? Direction.SOUTH : placer.getDirection().getOpposite(); // door faces the builder
        for (BlockPos cell : walls(pos, front)) {
            level.setBlock(cell, TurretMod.BEHEMOTH_PART.get().defaultBlockState()
                    .setValue(BehemothPartBlock.X, cell.getX() - pos.getX() + 3)
                    .setValue(BehemothPartBlock.Y, cell.getY() - pos.getY())
                    .setValue(BehemothPartBlock.Z, cell.getZ() - pos.getZ() + 3), 3);
        }
        if (level.getBlockEntity(pos) instanceof BehemothFactoryBlockEntity factory) factory.setFront(front);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BehemothFactoryBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TurretMod.BEHEMOTH_BE.get(), BehemothFactoryBlockEntity::tick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof BehemothFactoryBlockEntity factory) {
            serverPlayer.openMenu(factory, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof BehemothFactoryBlockEntity factory) factory.recall();
            for (BlockPos cell : BlockPos.betweenClosed(pos.offset(-3, 0, -3), pos.offset(3, 3, 3))) {
                BlockState part = level.getBlockState(cell);
                if (part.is(TurretMod.BEHEMOTH_PART.get()) && BehemothPartBlock.core(cell, part).equals(pos)) {
                    level.removeBlock(cell, false);
                }
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
