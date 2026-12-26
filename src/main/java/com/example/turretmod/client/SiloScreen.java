package com.example.turretmod.client;

import com.example.turretmod.SiloBlockEntity;
import com.example.turretmod.SiloMenu;
import com.example.turretmod.TurretMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** The boulder silo's control panel, in the style of the howitzer's. */
public class SiloScreen extends AbstractContainerScreen<SiloMenu> {
    private static final int GREEN = 0xFF8CFF66, DIM = 0xFF4F6B3A, AMBER = 0xFFFFC233, RED = 0xFFFF4D3D;
    private static final String[] MODES = {"gui.turretmod.silo_hostile", "gui.turretmod.silo_both", "gui.turretmod.silo_hold"};

    public SiloScreen(SiloMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = 214;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    private void panel(GuiGraphics g, int x, int y, int w, int h, int fill, int edge) {
        g.fill(leftPos + x, topPos + y, leftPos + x + w, topPos + y + h, fill);
        g.renderOutline(leftPos + x, topPos + y, w, h, edge);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        panel(g, 0, 0, imageWidth, imageHeight, 0xFF2B3320, 0xFF11150C);
        for (int mode = 0; mode < 3; mode++) {
            boolean on = menu.mode() == mode;
            panel(g, 8 + mode * 54, 20, 52, 15, on ? 0xFF3D5A22 : 0xFF151D10, on ? GREEN : DIM);
        }
        for (var slot : menu.slots) panel(g, slot.x - 1, slot.y - 1, 18, 18, 0xFF151D10, DIM);
        for (int slot = SiloBlockEntity.OPTICS; slot <= SiloBlockEntity.PLATING; slot++) { // level pips
            int fitted = menu.stack(slot).getCount();
            for (int pip = 0; pip < SiloBlockEntity.MAX_LEVEL; pip++) {
                panel(g, SiloMenu.SLOT_X[slot] - 1 + pip * 6, 71, 5, 4, pip < fitted ? GREEN : 0xFF151D10, DIM);
            }
        }
        panel(g, 8, 103, 160, 10, 0xFF151D10, DIM);
        int filled = 158 * Math.min(menu.health(), menu.maxHealth()) / menu.maxHealth();
        g.fill(leftPos + 9, topPos + 104, leftPos + 9 + filled, topPos + 112,
                menu.health() > menu.maxHealth() / 3 ? 0xFF3D7A22 : 0xFFA02A1A);
    }

    private void text(GuiGraphics g, int x, int y, int color, String key, Object... args) {
        g.drawString(font, Component.translatable(key, args), x, y, color, false);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        text(g, 8, 7, AMBER, "gui.turretmod.silo_title");
        Component range = Component.translatable("gui.turretmod.artillery_range", menu.range());
        g.drawString(font, range, 168 - font.width(range), 7, GREEN, false);
        for (int mode = 0; mode < 3; mode++) {
            g.drawCenteredString(font, Component.translatable(MODES[mode]), 34 + mode * 54, 24,
                    menu.mode() == mode ? GREEN : DIM);
        }
        text(g, 9, 40, GREEN, "gui.turretmod.silo_ammo");
        text(g, 79, 40, GREEN, "gui.turretmod.silo_upgrades");
        int ammo = menu.stack(SiloBlockEntity.AMMO).getCount();
        text(g, 34, 56, ammo > 0 ? GREEN : RED, "gui.turretmod.silo_count", ammo);
        text(g, 9, 79, ammo == 0 ? RED : menu.reload() > 0 ? AMBER : GREEN,
                ammo == 0 ? "gui.turretmod.empty" : menu.reload() > 0 ? "gui.turretmod.artillery_loading" : "gui.turretmod.artillery_ready");
        text(g, 9, 91, GREEN, "gui.turretmod.silo_damage", String.format("%.1f", menu.damage()));
        text(g, 96, 91, GREEN, "gui.turretmod.hull", menu.health(), menu.maxHealth());
        g.drawString(font, playerInventoryTitle, 8, 120, DIM, false);
    }

    private boolean opened; // init() runs again when the window is resized

    @Override
    protected void init() {
        super.init();
        if (!opened) play(TurretMod.UI_OPEN.get());
        opened = true;
    }

    private void play(net.minecraft.sounds.SoundEvent sound) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1F, 0.8F));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (int mode = 0; button == 0 && mode < 3; mode++) {
            double x = mouseX - leftPos - 8 - mode * 54, y = mouseY - topPos - 20;
            if (x >= 0 && x < 52 && y >= 0 && y < 15) {
                play(mode == 2 ? TurretMod.UI_SAFE.get() : TurretMod.UI_ARM.get());
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, mode);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
