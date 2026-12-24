package com.example.turretmod.client;

import com.example.turretmod.Priority;
import com.example.turretmod.TargetMode;
import com.example.turretmod.TurretBlockEntity;
import com.example.turretmod.TurretMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import com.example.turretmod.TurretMod;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import java.util.Locale;

public class TurretScreen extends AbstractContainerScreen<TurretMenu> {
    private static final int GREEN = 0xFF8CFF66, DIM = 0xFF4F6B3A, AMBER = 0xFFFFC233, RED = 0xFFFF4D3D;
    private static final int BTN_Y = 30, BTN_W = 50, BTN_H = 22;

    public TurretScreen(TurretMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = 240;
    }

    private static final int PRIORITY_Y = 63;

    private int buttonX(int i) {
        return leftPos + 10 + i * (BTN_W + 3);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        // Olive casing and dark screen
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2B3320);
        g.renderOutline(x, y, imageWidth, imageHeight, 0xFF11150C);
        g.renderOutline(x + 2, y + 2, imageWidth - 4, imageHeight - 4, DIM);
        g.fill(x + 6, y + 16, x + imageWidth - 6, y + 136, 0xFF0C1409);
        for (int line = y + 17; line < y + 136; line += 3) {
            g.fill(x + 6, line, x + imageWidth - 6, line + 1, 0x18000000 | 0x66FF66);
        }
        // Hazard stripe and rivets
        for (int i = 0; i < 20; i++) {
            g.fill(x + 8 + i * 8, y + 146, x + 12 + i * 8, y + 149, 0xFFD6B228);
        }
        for (int[] r : new int[][]{{5, 5}, {imageWidth - 8, 5}, {5, imageHeight - 8}, {imageWidth - 8, imageHeight - 8}}) {
            g.fill(x + r[0], y + r[1], x + r[0] + 3, y + r[1] + 3, 0xFF9AA58A);
        }

        // Target toggle switches
        TargetMode[] modes = TargetMode.values();
        for (int i = 0; i < modes.length; i++) {
            int bx = buttonX(i), by = y + BTN_Y;
            boolean on = menu.targets(modes[i]);
            boolean hover = mouseX >= bx && mouseX < bx + BTN_W && mouseY >= by && mouseY < by + BTN_H;
            g.fill(bx, by, bx + BTN_W, by + BTN_H, on ? 0xFF3D5A22 : hover ? 0xFF1F2B17 : 0xFF151D10);
            g.renderOutline(bx, by, BTN_W, BTN_H, on ? GREEN : DIM);
            g.fill(bx + 3, by + 3, bx + 7, by + 7, on ? RED : 0xFF33211E); // indicator lamp
            g.drawCenteredString(font, Component.translatable("gui.turretmod." + modes[i].name().toLowerCase(Locale.ROOT)),
                    bx + BTN_W / 2, by + 11, on ? GREEN : DIM);
        }

        // Target priority: one of five
        for (Priority priority : Priority.values()) {
            int bx = x + 10 + priority.ordinal() * 32, by = y + PRIORITY_Y;
            boolean on = menu.priority() == priority;
            g.fill(bx, by, bx + 30, by + 12, on ? 0xFF5A4A18 : 0xFF151D10);
            g.renderOutline(bx, by, 30, 12, on ? AMBER : DIM);
        }

        // Armor bar, split into segments
        int hp = menu.health(), max = menu.maxHealth();
        int color = hp * 2 > max ? GREEN : hp * 4 > max ? AMBER : RED;
        for (int i = 0; i < 26; i++) {
            g.fill(x + 10 + i * 6, y + 77, x + 15 + i * 6, y + 82, i * max < hp * 26 ? color : 0xFF1A1F14);
        }

        // Every slot gets a frame
        for (Slot slot : menu.slots) {
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, DIM);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, 0xFF171D11);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 10, 6, AMBER, false);

        boolean armed = menu.targets(TargetMode.HOSTILE) || menu.targets(TargetMode.NEUTRAL)
                || menu.targets(TargetMode.PEACEFUL);
        String key = menu.rounds() <= 0 ? "empty" : armed ? "armed" : "standby";
        Component status = Component.translatable("gui.turretmod." + key);
        g.drawString(font, status, imageWidth - 10 - font.width(status), 6,
                menu.rounds() <= 0 ? RED : armed ? GREEN : DIM, false);

        g.drawString(font, Component.translatable("gui.turretmod.targets"), 10, 20, GREEN, false);
        g.drawString(font, Component.translatable("gui.turretmod.hull", menu.health(), menu.maxHealth()),
                10, 85, GREEN, false);
        Component rounds = Component.translatable("gui.turretmod.rounds", menu.rounds());
        g.drawString(font, rounds, imageWidth - 10 - font.width(rounds), 85, AMBER, false);
        g.drawString(font, Component.translatable("gui.turretmod.ammo"), 9, 95, DIM, false);
        g.drawString(font, Component.translatable("gui.turretmod.mods"), TurretMenu.UPGRADE_X, 95, DIM, false);
        int range = menu.kind().range + menu.upgradeLevel(0) * TurretBlockEntity.RANGE_PER_LEVEL;
        float damage = menu.kind().damage(menu.upgradeLevel(1));
        g.drawCenteredString(font, Component.translatable("gui.turretmod.stats", range, damage),
                imageWidth / 2, 125, GREEN);

        g.drawString(font, Component.translatable("gui.turretmod.priority"), 10, 55, GREEN, false);
        for (Priority priority : Priority.values()) {
            g.drawCenteredString(font, Component.translatable("gui.turretmod." + priority.name().toLowerCase(Locale.ROOT)),
                    25 + priority.ordinal() * 32, PRIORITY_Y + 2, menu.priority() == priority ? AMBER : DIM);
        }
    }

    // Interface sounds
    private boolean opened;
    private int lastAmmo = -1, lastUpgrades = -1;

    private void click(DeferredHolder<SoundEvent, SoundEvent> sound) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound.get(), 1.0F, 0.8F));
    }

    @Override
    protected void init() {
        super.init();
        if (!opened) click(TurretMod.UI_OPEN);
        opened = true;
    }

    @Override
    public void onClose() {
        click(TurretMod.UI_CLOSE);
        super.onClose();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        int ammo = 0, upgrades = 0;
        for (int i = 0; i < TurretBlockEntity.AMMO_SLOTS; i++) ammo += menu.slots.get(i).getItem().getCount();
        for (int i = 0; i < TurretBlockEntity.UPGRADE_SLOTS; i++) upgrades += menu.upgradeLevel(i);
        // Skip the first ticks, while the contents are still arriving from the server.
        if (++age > 5) {
            if (ammo > lastAmmo) click(TurretMod.UI_LOAD);
            if (upgrades > lastUpgrades) click(TurretMod.UI_UPGRADE);
        }
        lastAmmo = ammo;
        lastUpgrades = upgrades;
    }

    private int age;

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (Priority priority : Priority.values()) {
                int bx = leftPos + 10 + priority.ordinal() * 32, by = topPos + PRIORITY_Y;
                if (mouseX >= bx && mouseX < bx + 30 && mouseY >= by && mouseY < by + 12) {
                    click(TurretMod.UI_ARM);
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 10 + priority.ordinal());
                    return true;
                }
            }
            for (int i = 0; i < TargetMode.values().length; i++) {
                int bx = buttonX(i), by = topPos + BTN_Y;
                if (mouseX >= bx && mouseX < bx + BTN_W && mouseY >= by && mouseY < by + BTN_H) {
                    click(menu.targets(TargetMode.values()[i]) ? TurretMod.UI_SAFE : TurretMod.UI_ARM);
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, i);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
