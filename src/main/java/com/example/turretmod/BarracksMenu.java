package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

public class BarracksMenu extends AbstractContainerMenu {
    public static final int UPGRADE = 10, CLEAR_PATROL = 11, DISMISS = 12;
    private final BlockPos pos;
    private final Player player;
    private final ContainerData data;

    public BarracksMenu(int id, Inventory inventory, BlockPos pos) {
        super(TurretMod.BARRACKS_MENU.get(), id);
        this.pos = pos;
        this.player = inventory.player;
        this.data = !player.level().isClientSide
                && player.level().getBlockEntity(pos) instanceof BarracksBlockEntity barracks
                ? barracks.data : new SimpleContainerData(3);
        addDataSlots(data);
    }

    public BlockPos pos() { return pos; }
    public int rank() { return Math.max(1, data.get(0)); }
    public int squad() { return data.get(1); }
    public int points() { return data.get(2); }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player.level().getBlockEntity(pos) instanceof BarracksBlockEntity barracks)) return false;
        if (id >= 0 && id < UnitType.values().length) barracks.deploy(player, UnitType.byId(id));
        else if (id == UPGRADE) barracks.upgrade(player);
        else if (id == CLEAR_PATROL) barracks.clearPoints();
        else if (id == DISMISS) barracks.disband();
        else return false;
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockState(pos).is(TurretMod.BARRACKS.get())
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 100;
    }
}
