package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Invisible platform pieces around the heavy turret. Each one remembers where the centre block is. */
public class TurretPartBlock extends Block {
    public static final IntegerProperty X = IntegerProperty.create("x", 0, 4);
    public static final IntegerProperty Z = IntegerProperty.create("z", 0, 4);
    public static final IntegerProperty Y = IntegerProperty.create("y", 0, 2);
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 16, 16);
    private static final VoxelShape TOP_SHAPE = box(0, 0, 0, 16, 12, 16);

    public TurretPartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(X, 2).setValue(Y, 0).setValue(Z, 2));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(X, Y, Z);
    }

    public static BlockPos core(BlockPos pos, BlockState state) {
        return pos.offset(2 - state.getValue(X), -state.getValue(Y), 2 - state.getValue(Z));
    }

    private static boolean isCore(BlockState state) {
        return state.is(TurretMod.HEAVY_TURRET.get()) || state.is(TurretMod.BARRACKS.get())
                || state.is(TurretMod.ARTILLERY.get()) || state.is(TurretMod.SILO.get())
                || state.is(TurretMod.WAR_FACTORY.get());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(Y) == 2 ? TOP_SHAPE : SHAPE;
    }

    // Right-clicking any part works like clicking the turret itself.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos core = core(pos, state);
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(core) instanceof MenuProvider menu) {
            serverPlayer.openMenu(menu, core);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof PatrolMarkerItem) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (stack.is(Items.IRON_INGOT) && level.getBlockEntity(core(pos, state)) instanceof Armoured armoured
                && armoured.health() < armoured.maxHealth()) {
            return Armoured.patch(armoured, stack, level, player);
        }
        if (stack.is(Items.IRON_INGOT) && level.getBlockEntity(core(pos, state)) instanceof TurretBlockEntity turret
                && turret.isDamaged()) {
            if (!level.isClientSide) {
                turret.repair(20);
                stack.consume(1, player);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos core = core(pos, state);
        if (!level.isClientSide && isCore(level.getBlockState(core))) {
            level.destroyBlock(core, !player.isCreative());
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        BlockPos core = core(pos, state);
        if (!state.is(newState.getBlock()) && isCore(level.getBlockState(core))) {
            level.destroyBlock(core, true);
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
