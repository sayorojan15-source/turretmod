package com.rojan.barracks;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = BarracksMod.MOD_ID)
public final class BarracksInteractions {
    private static final String[] UNIT_NAMES = {
            "Scout", "Scout II", "M202 Trooper", "Scout III", "Rioter", "Rail Trooper", "Flame Trooper"
    };
    private static final int[] DEPLOY_COSTS = {3, 5, 7, 9, 11, 13, 15};

    private BarracksInteractions() {}

    @SubscribeEvent
    public static void onBarracksUse(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!state.is(BarracksMod.BARRACKS.get())) return;

        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (level.isClientSide()) return;

        int barracksLevel = state.getValue(BarracksBlock.LEVEL);
        int selected = state.getValue(BarracksBlock.UNIT);

        if (player.isShiftKeyDown() && held.isEmpty()) {
            int maxUnlocked = unlockedCount(barracksLevel) - 1;
            int next = (selected + 1) % (maxUnlocked + 1);
            level.setBlock(pos, state.setValue(BarracksBlock.UNIT, next), 3);
            player.displayClientMessage(Component.literal("Selected unit: " + UNIT_NAMES[next]), true);
            return;
        }

        if (held.is(Items.GOLD_INGOT)) {
            if (barracksLevel >= 4) {
                player.displayClientMessage(Component.literal("Barracks is already fully upgraded."), true);
                return;
            }
            int cost = barracksLevel * 8;
            if (!player.getAbilities().instabuild && !hasItems(player, Items.GOLD_INGOT, cost)) {
                player.displayClientMessage(Component.literal("Upgrade requires " + cost + " gold ingots."), true);
                return;
            }
            if (!player.getAbilities().instabuild) removeItems(player, Items.GOLD_INGOT, cost);
            level.setBlock(pos, state.setValue(BarracksBlock.LEVEL, barracksLevel + 1), 3);
            player.displayClientMessage(Component.literal("Barracks upgraded to level " + (barracksLevel + 1) + "."), true);
            return;
        }

        if (held.isEmpty() || held.is(Items.EMERALD)) {
            if (selected >= unlockedCount(barracksLevel)) {
                player.displayClientMessage(Component.literal("Upgrade the barracks to unlock this unit."), true);
                return;
            }
            int cost = DEPLOY_COSTS[selected];
            if (!hasItems(player, Items.EMERALD, cost)) {
                player.displayClientMessage(Component.literal(UNIT_NAMES[selected] + " requires " + cost + " emeralds."), true);
                return;
            }
            if (!player.getAbilities().instabuild) removeItems(player, Items.EMERALD, cost);
            if (!(level instanceof ServerLevel serverLevel)) return;
            IronGolem soldier = EntityType.IRON_GOLEM.create(serverLevel);
            if (soldier == null) return;
            soldier.setPlayerCreated(true);
            soldier.setCustomName(Component.literal(UNIT_NAMES[selected]));
            soldier.setCustomNameVisible(true);
            soldier.moveTo(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 1.5, player.getYRot(), 0.0F);
            serverLevel.addFreshEntity(soldier);
            player.displayClientMessage(Component.literal(UNIT_NAMES[selected] + " deployed."), true);
        }
    }

    private static int unlockedCount(int level) {
        return switch (level) { case 1 -> 1; case 2 -> 3; case 3 -> 5; default -> 7; };
    }

    private static boolean hasItems(Player player, net.minecraft.world.item.Item item, int count) {
        return player.getInventory().countItem(item) >= count;
    }

    private static void removeItems(Player player, net.minecraft.world.item.Item item, int count) {
        int remaining = count;
        for (int i = 0; i < player.getInventory().getContainerSize() && remaining > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                int take = Math.min(stack.getCount(), remaining);
                stack.shrink(take);
                remaining -= take;
            }
        }
    }
}
