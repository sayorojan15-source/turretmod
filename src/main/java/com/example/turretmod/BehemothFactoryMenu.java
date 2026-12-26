package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

public class BehemothFactoryMenu extends AbstractContainerMenu {
    public static final int DEPLOY = 0, UPGRADE = 1, RECALL = 2, STANDARD = 3, LASER = 4, CLEAR_ROUTE = 5;
    private final BlockPos pos;
    private final ContainerData data;

    public BehemothFactoryMenu(int id, Inventory inventory, BlockPos pos) {
        super(TurretMod.BEHEMOTH_MENU.get(), id);
        this.pos = pos;
        Player player = inventory.player;
        this.data = !player.level().isClientSide
                && player.level().getBlockEntity(pos) instanceof BehemothFactoryBlockEntity factory
                ? factory.data : new SimpleContainerData(7);
        addDataSlots(data);
    }

    public BlockPos pos() { return pos; }
    public boolean laser() { return data.get(0) == 1; }
    public int rank(boolean laserPath) { return laserPath ? data.get(2) : Math.max(1, data.get(1)); }
    /** 0 empty, 1 out of range, else 2 + hull percent; 1000 more for a laser tank. */
    public int tank(int slot) { return data.get(3 + slot); }
    public int deployed() { return (tank(0) != 0 ? 1 : 0) + (tank(1) != 0 ? 1 : 0); }
    public int rebuild() { return data.get(5); }
    public int points() { return data.get(6); }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player.level().getBlockEntity(pos) instanceof BehemothFactoryBlockEntity factory)) return false;
        switch (id) {
            case DEPLOY -> factory.deploy(player);
            case UPGRADE -> factory.upgrade(player);
            case RECALL -> factory.recall();
            case STANDARD -> factory.selectPath(false);
            case LASER -> factory.selectPath(true);
            case CLEAR_ROUTE -> factory.clearPoints();
            default -> { return false; }
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockState(pos).is(TurretMod.BEHEMOTH_FACTORY.get())
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 144;
    }
}
