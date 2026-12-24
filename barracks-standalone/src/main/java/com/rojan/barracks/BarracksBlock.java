package com.rojan.barracks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class BarracksBlock extends Block {
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 1, 4);
    public static final IntegerProperty UNIT = IntegerProperty.create("unit", 0, 6);

    public BarracksBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LEVEL, 1).setValue(UNIT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL, UNIT);
    }
}
