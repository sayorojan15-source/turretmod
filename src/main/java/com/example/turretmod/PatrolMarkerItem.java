package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Click a barracks to link, then click the ground to lay down patrol points. */
public class PatrolMarkerItem extends Item {
    public PatrolMarkerItem(Properties properties) {
        super(properties);
    }

    private static BlockPos linked(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.contains("Barracks") ? BlockPos.of(tag.getLong("Barracks")) : null;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (level.isClientSide || player == null) return InteractionResult.sidedSuccess(level.isClientSide);

        BlockPos clicked = context.getClickedPos();
        BlockState state = level.getBlockState(clicked);
        BlockPos core = state.is(TurretMod.TURRET_PART.get()) ? TurretPartBlock.core(clicked, state) : clicked;
        if (level.getBlockEntity(core) instanceof BarracksBlockEntity) {
            CustomData.update(DataComponents.CUSTOM_DATA, context.getItemInHand(),
                    tag -> tag.putLong("Barracks", core.asLong()));
            player.displayClientMessage(Component.translatable("message.turretmod.linked"), true);
            return InteractionResult.SUCCESS;
        }

        BlockPos home = linked(context.getItemInHand());
        if (home == null || !(level.getBlockEntity(home) instanceof BarracksBlockEntity barracks)) {
            player.displayClientMessage(Component.translatable("message.turretmod.not_linked"), true);
            return InteractionResult.SUCCESS;
        }
        barracks.addPoint(player, clicked.relative(context.getClickedFace()));
        return InteractionResult.SUCCESS;
    }

    /** While held, the patrol points show up as green sparks. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!selected || level.isClientSide || level.getGameTime() % 10 != 0
                || !(entity instanceof ServerPlayer player)) return;
        BlockPos home = linked(stack);
        if (home == null || !(level.getBlockEntity(home) instanceof BarracksBlockEntity barracks)) return;
        List<BlockPos> points = barracks.points();
        for (BlockPos point : points) {
            for (int h = 0; h < 4; h++) {
                ((ServerLevel) level).sendParticles(player, ParticleTypes.HAPPY_VILLAGER, true,
                        point.getX() + 0.5, point.getY() + 0.2 + h * 0.4, point.getZ() + 0.5, 1, 0, 0, 0, 0);
            }
        }
    }
}
