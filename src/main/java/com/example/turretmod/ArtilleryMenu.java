package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

public class ArtilleryMenu extends AbstractContainerMenu {
    public static final int ARM = 3; // buttons 0 to 2 are the target groups
    public static final int[] SLOT_X = {14, 64, 90};
    public static final int SLOT_Y = 52, INVENTORY_Y = 118;
    private final BlockPos pos;
    private final ContainerData data;

    public ArtilleryMenu(int id, Inventory inventory, BlockPos pos) {
        super(TurretMod.ARTILLERY_MENU.get(), id);
        this.pos = pos;
        ArtilleryBlockEntity gun = !inventory.player.level().isClientSide
                && inventory.player.level().getBlockEntity(pos) instanceof ArtilleryBlockEntity found ? found : null;
        IItemHandler items = gun != null ? gun.items : new ItemStackHandler(ArtilleryBlockEntity.SLOTS) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return ArtilleryBlockEntity.fits(slot, stack);
            }

            @Override
            public int getSlotLimit(int slot) {
                return slot == ArtilleryBlockEntity.SHELLS ? 16 : 1;
            }
        };
        this.data = gun != null ? gun.data : new SimpleContainerData(6);
        for (int i = 0; i < ArtilleryBlockEntity.SLOTS; i++) addSlot(new SlotItemHandler(items, i, SLOT_X[i], SLOT_Y));
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, column, 8 + column * 18, INVENTORY_Y + 58));
        addDataSlots(data);
    }

    public boolean targets(TargetMode mode) { return (data.get(0) & mode.bit()) != 0; }
    public boolean armed() { return data.get(1) == 1; }
    public int reload() { return data.get(2); }
    public boolean loaded() { return data.get(3) == 1; }
    public int range() { return data.get(4); }
    public int health() { return data.get(5); }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player.level().getBlockEntity(pos) instanceof ArtilleryBlockEntity gun)) return false;
        if (id >= 0 && id < TargetMode.values().length) gun.toggleMode(TargetMode.values()[id]);
        else if (id == ARM) gun.toggleArmed();
        else return false;
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int own = ArtilleryBlockEntity.SLOTS;
        if (index < own) {
            if (!moveItemStackTo(stack, own, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, own, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockState(pos).is(TurretMod.ARTILLERY.get())
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 100;
    }
}
