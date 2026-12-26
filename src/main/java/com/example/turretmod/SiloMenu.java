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

public class SiloMenu extends AbstractContainerMenu {
    public static final int[] SLOT_X = {14, 80, 108, 136};
    public static final int SLOT_Y = 52, INVENTORY_Y = 132;
    private final BlockPos pos;
    private final ContainerData data;

    public SiloMenu(int id, Inventory inventory, BlockPos pos) {
        super(TurretMod.SILO_MENU.get(), id);
        this.pos = pos;
        SiloBlockEntity silo = !inventory.player.level().isClientSide
                && inventory.player.level().getBlockEntity(pos) instanceof SiloBlockEntity found ? found : null;
        IItemHandler items = silo != null ? silo.items : new ItemStackHandler(SiloBlockEntity.SLOTS) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return SiloBlockEntity.fits(slot, stack);
            }

            @Override
            public int getSlotLimit(int slot) {
                return slot == SiloBlockEntity.AMMO ? 64 : SiloBlockEntity.MAX_LEVEL;
            }
        };
        this.data = silo != null ? silo.data : new SimpleContainerData(6);
        for (int i = 0; i < SiloBlockEntity.SLOTS; i++) addSlot(new SlotItemHandler(items, i, SLOT_X[i], SLOT_Y));
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, column, 8 + column * 18, INVENTORY_Y + 58));
        addDataSlots(data);
    }

    public int mode() { return data.get(0); }
    public int health() { return data.get(1); }
    public int maxHealth() { return Math.max(1, data.get(2)); }
    public int range() { return data.get(3); }
    public float damage() { return data.get(4) / 10F; }
    public int reload() { return data.get(5); }
    public ItemStack stack(int slot) { return slots.get(slot).getItem(); }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id < 0 || id > 2 || !(player.level().getBlockEntity(pos) instanceof SiloBlockEntity silo)) return false;
        silo.setMode(id);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int own = SiloBlockEntity.SLOTS;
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
        return player.level().getBlockState(pos).is(TurretMod.SILO.get())
                && player.distanceToSqr(pos.getX() + 1.0, pos.getY() + 0.5, pos.getZ() + 1.0) <= 100;
    }
}
