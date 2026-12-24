package com.example.turretmod;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class DropPodBlock extends BaseEntityBlock {
    public static final MapCodec<DropPodBlock> CODEC = simpleCodec(DropPodBlock::new);
    private static final VoxelShape CLOSED = box(1, 0, 1, 15, 30, 15);
    private static final VoxelShape OPEN = Shapes.or(box(0, 0, 0, 16, 7, 16), box(3, 7, 3, 13, 29, 13));

    public DropPodBlock(Properties properties) {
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

    // Nothing to bump into until the pod has actually landed.
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (level.getBlockEntity(pos) instanceof DropPodBlockEntity pod) {
            if (!pod.landed()) return Shapes.empty();
            return pod.turretUp() ? OPEN : CLOSED;
        }
        return Shapes.empty();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DropPodBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, TurretMod.DROP_POD_BE.get(), DropPodBlockEntity::tick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof DropPodBlockEntity pod) {
            player.displayClientMessage(Component.translatable("message.turretmod.pod_status",
                    pod.secondsLeft(), pod.rounds(), pod.health(), DropPodBlockEntity.MAX_HEALTH), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
