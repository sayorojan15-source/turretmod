package com.example.turretmod;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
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

/** The centre block of the 3 by 3, two high barracks. The rest is made of TurretPartBlocks. */
public class BarracksBlock extends BaseEntityBlock {
    public static final MapCodec<BarracksBlock> CODEC = simpleCodec(BarracksBlock::new);
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 16, 16);

    public BarracksBlock(Properties properties) {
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

    private static List<BlockPos> footprint(BlockPos center) {
        List<BlockPos> cells = new ArrayList<>();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                for (int y = 0; y <= 1; y++) {
                    if (x != 0 || y != 0 || z != 0) cells.add(center.offset(x, y, z));
                }
            }
        }
        return cells;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos at = context.getClickedPos();
        boolean occupied = !level.getEntitiesOfClass(LivingEntity.class,
                new AABB(at).inflate(1, 0, 1).expandTowards(0, 1, 0), e -> !(e instanceof TurretHull)).isEmpty();
        for (BlockPos cell : footprint(at)) {
            if (occupied || !level.getBlockState(cell).canBeReplaced()) {
                if (level.isClientSide && context.getPlayer() != null) {
                    context.getPlayer().displayClientMessage(Component.translatable("message.turretmod.no_room_barracks"), true);
                }
                return null;
            }
        }
        return defaultBlockState();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        for (BlockPos cell : footprint(pos)) {
            level.setBlock(cell, TurretMod.TURRET_PART.get().defaultBlockState()
                    .setValue(TurretPartBlock.X, cell.getX() - pos.getX() + 2)
                    .setValue(TurretPartBlock.Y, cell.getY() - pos.getY())
                    .setValue(TurretPartBlock.Z, cell.getZ() - pos.getZ() + 2), 3);
        }
        if (level.getBlockEntity(pos) instanceof BarracksBlockEntity barracks) {
            // The door faces whoever built it.
            Direction front = placer == null ? Direction.SOUTH : placer.getDirection().getOpposite();
            barracks.setFront(front);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BarracksBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TurretMod.BARRACKS_BE.get(), BarracksBlockEntity::tick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        // Let the patrol marker handle the click itself instead of opening the menu.
        if (stack.getItem() instanceof PatrolMarkerItem) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof BarracksBlockEntity barracks) {
            serverPlayer.openMenu(barracks, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof BarracksBlockEntity barracks) barracks.disband();
            for (BlockPos cell : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 1, 1))) {
                BlockState part = level.getBlockState(cell);
                if (part.is(TurretMod.TURRET_PART.get()) && TurretPartBlock.core(cell, part).equals(pos)) {
                    level.removeBlock(cell, false);
                }
            }
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
