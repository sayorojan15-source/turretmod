package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

public class StriderFactoryMenu extends AbstractContainerMenu {
    public static final int DEPLOY = 0, UPGRADE = 1, RECALL = 2;
    private final BlockPos pos;
    private final ContainerData data;

    public StriderFactoryMenu(int id, Inventory inventory, BlockPos pos) {
        super(TurretMod.WAR_FACTORY_MENU.get(), id);
        this.pos = pos;
        Player player = inventory.player;
        this.data = !player.level().isClientSide
                && player.level().getBlockEntity(pos) instanceof StriderFactoryBlockEntity factory
                ? factory.data : new SimpleContainerData(4);
        addDataSlots(data);
    }

    public int rank() { return Math.max(1, data.get(0)); }
    public boolean deployed() { return data.get(1) == 1; }
    public int health() { return (short) data.get(2); }
    public int rebuild() { return data.get(3); }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player.level().getBlockEntity(pos) instanceof StriderFactoryBlockEntity factory)) return false;
        switch (id) {
            case DEPLOY -> factory.deploy(player);
            case UPGRADE -> factory.upgrade(player);
            case RECALL -> factory.recall();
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
        return player.level().getBlockState(pos).is(TurretMod.WAR_FACTORY.get())
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 100;
    }
}
