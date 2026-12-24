package com.example.turretmod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

public class TurretMenu extends AbstractContainerMenu {
    public static final int AMMO_X = 9, AMMO_Y = 105, UPGRADE_X = 115, INV_Y = 158;

    private final ContainerData data;
    private final ContainerLevelAccess access;
    private final TurretBlockEntity turret; // null on the client

    public TurretMenu(int id, Inventory inventory, BlockPos pos) {
        super(TurretMod.TURRET_MENU.get(), id);
        Player player = inventory.player;
        this.access = ContainerLevelAccess.create(player.level(), pos);

        boolean server = !player.level().isClientSide;
        this.turret = server && player.level().getBlockEntity(pos) instanceof TurretBlockEntity t ? t : null;
        this.data = turret != null ? turret.data : new SimpleContainerData(6);
        IItemHandler ammo = turret != null ? turret.ammo : new ItemStackHandler(TurretBlockEntity.AMMO_SLOTS) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return stack.is(TurretKind.of(player.level().getBlockState(pos)).ammo());
            }
        };

        for (int i = 0; i < TurretBlockEntity.AMMO_SLOTS; i++) {
            addSlot(new SlotItemHandler(ammo, i, AMMO_X + i * 18, AMMO_Y));
        }
        IItemHandler upgrades = turret != null ? turret.upgrades
                : new ItemStackHandler(TurretBlockEntity.UPGRADE_SLOTS) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return stack.is(TurretBlockEntity.upgradeItem(slot));
            }

            @Override
            public int getSlotLimit(int slot) {
                return TurretBlockEntity.MAX_LEVEL;
            }
        };
        for (int i = 0; i < TurretBlockEntity.UPGRADE_SLOTS; i++) {
            addSlot(new SlotItemHandler(upgrades, i, UPGRADE_X + i * 18, AMMO_Y));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, INV_Y + 58));
        }
        addDataSlots(data);
    }

    public int health() { return data.get(0); }
    public int rounds() { return data.get(1); }
    public int maxHealth() { return Math.max(1, data.get(3)); }
    public int upgradeLevel(int i) { return slots.get(TurretBlockEntity.AMMO_SLOTS + i).getItem().getCount(); }
    public TurretKind kind() { return TurretKind.values()[Math.floorMod(data.get(4), TurretKind.values().length)]; }
    public Priority priority() { return Priority.values()[Math.floorMod(data.get(5), Priority.values().length)]; }
    public boolean targets(TargetMode mode) { return (data.get(2) & mode.bit()) != 0; }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (turret == null || id < 0) return false;
        // Buttons 10 and up choose the target priority.
        if (id >= 10 && id < 10 + Priority.values().length) {
            turret.setPriority(Priority.values()[id - 10]);
            return true;
        }
        if (id >= TargetMode.values().length) return false;
        turret.toggleMode(TargetMode.values()[id]);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int turretSlots = TurretBlockEntity.AMMO_SLOTS + TurretBlockEntity.UPGRADE_SLOTS;
        boolean moved = index < turretSlots
                ? moveItemStackTo(stack, turretSlots, slots.size(), true)
                : moveItemStackTo(stack, 0, turretSlots, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, TurretMod.TURRET.get())
                || stillValid(access, player, TurretMod.ROCKET_TURRET.get())
                || stillValid(access, player, TurretMod.TESLA_TURRET.get())
                || stillValid(access, player, TurretMod.HEAVY_TURRET.get());
    }
}
