package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Invisible solid pieces of the Behemoth Factory's shed. Each one remembers where the centre block is. */
public class BehemothPartBlock extends Block {
    public static final IntegerProperty X = IntegerProperty.create("x", 0, 6);
    public static final IntegerProperty Z = IntegerProperty.create("z", 0, 6);
    public static final IntegerProperty Y = IntegerProperty.create("y", 0, 3);

    public BehemothPartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(X, 3).setValue(Y, 0).setValue(Z, 3));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(X, Y, Z);
    }

    public static BlockPos core(BlockPos pos, BlockState state) {
        return pos.offset(3 - state.getValue(X), -state.getValue(Y), 3 - state.getValue(Z));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos core = core(pos, state);
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(core) instanceof MenuProvider menu) {
            serverPlayer.openMenu(menu, core);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos core = core(pos, state);
        if (!level.isClientSide && level.getBlockState(core).is(TurretMod.BEHEMOTH_FACTORY.get())) {
            level.destroyBlock(core, !player.isCreative());
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
