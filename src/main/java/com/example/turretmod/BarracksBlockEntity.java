package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BarracksBlockEntity extends BlockEntity {
    private int level = 1;
    private int selectedUnit = 0;
    private UUID owner;
    private int deployCooldown;

    public BarracksBlockEntity(BlockPos pos, BlockState state) {
        super(TurretMod.BARRACKS_BE.get(), pos, state);
    }

    public int level() { return level; }

    public static void tick(Level level, BlockPos pos, BlockState state, BarracksBlockEntity entity) {
        if (!level.isClientSide && entity.deployCooldown > 0) entity.deployCooldown--;
    }
    public int nextUpgradeCost() { return level >= 4 ? 0 : level * 8; }

    private List<BarracksSoldier.Unit> availableUnits() {
        List<BarracksSoldier.Unit> result = new ArrayList<>();
        result.add(BarracksSoldier.Unit.SCOUT);
        if (level >= 2) { result.add(BarracksSoldier.Unit.SCOUT_RIFLE); result.add(BarracksSoldier.Unit.M202); }
        if (level >= 3) { result.add(BarracksSoldier.Unit.SCOUT_VETERAN); result.add(BarracksSoldier.Unit.RIOTER); }
        if (level >= 4) { result.add(BarracksSoldier.Unit.RAIL_TROOPER); result.add(BarracksSoldier.Unit.FLAME_TROOPER); }
        return result;
    }

    public boolean upgrade(Player player) {
        if (level >= 4) return false;
        int cost = nextUpgradeCost();
        if (!player.getAbilities().instabuild && countItem(player, Items.GOLD_INGOT) < cost) return false;
        if (!player.getAbilities().instabuild) removeItem(player, Items.GOLD_INGOT, cost);
        level++;
        selectedUnit = Math.min(selectedUnit, availableUnits().size() - 1);
        setChanged();
        player.displayClientMessage(Component.literal("Barracks upgraded to level " + level + ". " +
                "New units: " + availableUnits().get(availableUnits().size() - 1).displayName), true);
        return true;
    }

    public void cycleUnit(Player player) {
        List<BarracksSoldier.Unit> units = availableUnits();
        selectedUnit = (selectedUnit + 1) % units.size();
        BarracksSoldier.Unit unit = units.get(selectedUnit);
        player.displayClientMessage(Component.literal("Selected: " + unit.displayName + " | Cost: " + unit.cost + " emeralds"), true);
        setChanged();
    }

    public void deploy(Player player) {
        if (!(level instanceof ServerLevel)) return;
        if (deployCooldown > 0) {
            player.displayClientMessage(Component.literal("Barracks is preparing the next soldier."), true);
            return;
        }
        List<BarracksSoldier.Unit> units = availableUnits();
        BarracksSoldier.Unit unit = units.get(Math.floorMod(selectedUnit, units.size()));
        if (!player.getAbilities().instabuild && countItem(player, Items.EMERALD) < unit.cost) {
            player.displayClientMessage(Component.literal(unit.displayName + " costs " + unit.cost + " emeralds."), true);
            return;
        }
        if (!player.getAbilities().instabuild) removeItem(player, Items.EMERALD, unit.cost);
        ServerLevel server = (ServerLevel) level;
        BarracksSoldier soldier = TurretMod.BARRACKS_SOLDIER.get().create(server);
        if (soldier == null) return;
        soldier.setUnit(unit);
        soldier.setOwner(player.getUUID());
        soldier.moveTo(worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 1.5,
                player.getYRot(), 0);
        server.addFreshEntity(soldier);
        deployCooldown = 40;
        if (owner == null) owner = player.getUUID();
        setChanged();
        player.displayClientMessage(Component.literal(unit.displayName + " deployed."), true);
    }

    private static int countItem(Player player, Item item) {
        int total = 0;
        for (ItemStack stack : player.getInventory().items) if (stack.is(item)) total += stack.getCount();
        return total;
    }

    private static void removeItem(Player player, Item item, int amount) {
        for (ItemStack stack : player.getInventory().items) {
            if (amount <= 0) break;
            if (stack.is(item)) {
                int removed = Math.min(amount, stack.getCount());
                stack.shrink(removed);
                amount -= removed;
            }
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("BarracksLevel", level);
        tag.putInt("SelectedUnit", selectedUnit);
        tag.putInt("DeployCooldown", deployCooldown);
        if (owner != null) tag.putUUID("Owner", owner);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        level = Math.max(1, Math.min(4, tag.getInt("BarracksLevel")));
        selectedUnit = Math.max(0, tag.getInt("SelectedUnit"));
        deployCooldown = Math.max(0, tag.getInt("DeployCooldown"));
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }
}
