package com.example.turretmod.client;

import com.example.turretmod.ArtilleryBlockEntity;
import com.example.turretmod.ArtilleryMenu;
import com.example.turretmod.Ballistics;
import com.example.turretmod.TargetMode;
import com.example.turretmod.TurretMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.Locale;

public class ArtilleryScreen extends AbstractContainerScreen<ArtilleryMenu> {
    private static final int GREEN = 0xFF8CFF66, DIM = 0xFF4F6B3A, AMBER = 0xFFFFC233, RED = 0xFFFF4D3D;

    public ArtilleryScreen(ArtilleryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = 200;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    private boolean over(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= leftPos + x && mouseX < leftPos + x + w && mouseY >= topPos + y && mouseY < topPos + y + h;
    }

    private void panel(GuiGraphics g, int x, int y, int w, int h, int fill, int edge) {
        g.fill(leftPos + x, topPos + y, leftPos + x + w, topPos + y + h, fill);
        g.renderOutline(leftPos + x, topPos + y, w, h, edge);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        panel(g, 0, 0, imageWidth, imageHeight, 0xFF2B3320, 0xFF11150C);
        for (TargetMode mode : TargetMode.values()) {
            panel(g, 8 + mode.ordinal() * 54, 20, 52, 15, menu.targets(mode) ? 0xFF3D5A22 : 0xFF151D10,
                    menu.targets(mode) ? GREEN : DIM);
        }
        for (var slot : menu.slots) panel(g, slot.x - 1, slot.y - 1, 18, 18, 0xFF151D10, DIM);
        panel(g, 8, 74, 160, 15, over(mouseX, mouseY, 8, 74, 160, 15) ? 0xFF3D5A22 : 0xFF151D10,
                menu.armed() ? GREEN : RED);
        // Reload bar
        float done = menu.loaded() ? 1F : menu.reload() > 0 ? 1F - menu.reload() / (float) Ballistics.RELOAD_TICKS : 0F;
        panel(g, 8, 93, 160, 9, 0xFF151D10, DIM);
        g.fill(leftPos + 9, topPos + 94, leftPos + 9 + (int) (158 * done), topPos + 101,
                menu.loaded() ? 0xFF3D7A22 : 0xFFB07A18);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, Component.translatable("gui.turretmod.artillery_title"), 8, 7, AMBER, false);
        Component range = Component.translatable("gui.turretmod.artillery_range", menu.range());
        g.drawString(font, range, 168 - font.width(range), 7, GREEN, false);
        for (TargetMode mode : TargetMode.values()) {
            g.drawCenteredString(font, Component.translatable("gui.turretmod." + mode.name().toLowerCase(Locale.ROOT)),
                    34 + mode.ordinal() * 54, 24, menu.targets(mode) ? GREEN : DIM);
        }
        g.drawString(font, Component.translatable("gui.turretmod.artillery_shells"), 9, 40, GREEN, false);
        g.drawString(font, Component.translatable("gui.turretmod.mods"), 63, 40, GREEN, false);
        g.drawCenteredString(font, Component.translatable(menu.armed() ? "gui.turretmod.armed" : "gui.turretmod.standby"),
                88, 78, menu.armed() ? GREEN : RED);
        String status = menu.loaded() ? "gui.turretmod.artillery_ready"
                : menu.reload() > 0 ? "gui.turretmod.artillery_loading" : "gui.turretmod.empty";
        g.drawString(font, Component.translatable(status), 112, 56, menu.loaded() ? GREEN : menu.reload() > 0 ? AMBER : RED, false);
        g.drawString(font, playerInventoryTitle, 8, 107, DIM, false);
        Component hull = Component.translatable("gui.turretmod.hull", menu.health(), (int) ArtilleryBlockEntity.MAX_HEALTH);
        g.drawString(font, hull, 168 - font.width(hull), 107,
                menu.health() > ArtilleryBlockEntity.MAX_HEALTH / 3 ? GREEN : RED, false);
    }

    private static SimpleSoundInstance openSound;
    private boolean opened; // init() runs again when the window is resized

    @Override
    protected void init() {
        super.init();
        if (opened) return;
        opened = true;
        // Reopening quickly must not stack the sound on itself.
        if (openSound == null || !minecraft.getSoundManager().isActive(openSound)) {
            openSound = SimpleSoundInstance.forUI(TurretMod.ARTILLERY_UI_OPEN.get(), 1F, 0.8F);
            minecraft.getSoundManager().play(openSound);
        }
    }

    private void click(net.minecraft.sounds.SoundEvent sound) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1F, 0.8F));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (TargetMode mode : TargetMode.values()) {
                if (over(mouseX, mouseY, 8 + mode.ordinal() * 54, 20, 52, 15)) {
                    click(menu.targets(mode) ? TurretMod.UI_SAFE.get() : TurretMod.UI_ARM.get());
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, mode.ordinal());
                    return true;
                }
            }
            if (over(mouseX, mouseY, 8, 74, 160, 15)) {
                click(menu.armed() ? TurretMod.UI_SAFE.get() : TurretMod.UI_ARM.get());
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ArtilleryMenu.ARM);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
