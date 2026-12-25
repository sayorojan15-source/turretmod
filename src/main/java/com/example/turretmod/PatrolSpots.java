package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Turns a column picked on the map into a place a soldier can stand. Used by both sides. */
public final class PatrolSpots {
    private PatrolSpots() {}

    /** Null if the column is not loaded or has nowhere to stand, such as open water. */
    public static BlockPos find(Level level, BlockPos barracks, int x, int z) {
        BlockPos column = new BlockPos(x, barracks.getY(), z);
        if (!level.isLoaded(column)) return null;
        if (underOpenSky(level, barracks)) {
            // Walk down from the surface, through tree tops.
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            while (y > level.getMinBuildHeight()) {
                BlockState below = level.getBlockState(new BlockPos(x, y - 1, z));
                if (!below.isAir() && !below.is(BlockTags.LEAVES)) break;
                y--;
            }
            BlockPos spot = new BlockPos(x, y, z);
            return standable(level, spot) ? spot : null;
        }
        // Underground or indoors: the floor closest to the barracks' own height.
        for (int step = 0; step <= 16; step++) {
            if (standable(level, column.above(step))) return column.above(step);
            if (standable(level, column.below(step))) return column.below(step);
        }
        return null;
    }

    private static boolean underOpenSky(Level level, BlockPos barracks) {
        int roof = barracks.getY() + 2;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, barracks.getX(), barracks.getZ());
        while (y > roof) {
            BlockState below = level.getBlockState(new BlockPos(barracks.getX(), y - 1, barracks.getZ()));
            if (!below.isAir() && !below.is(BlockTags.LEAVES)) return false;
            y--;
        }
        return true;
    }

    private static boolean standable(Level level, BlockPos feet) {
        BlockPos floor = feet.below();
        return !level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()
                && open(level, feet) && open(level, feet.above());
    }

    private static boolean open(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }
}
