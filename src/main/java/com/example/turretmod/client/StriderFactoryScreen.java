package com.example.turretmod.client;

import com.example.turretmod.StriderFactoryMenu;
import com.example.turretmod.StriderSpec;
import com.example.turretmod.TurretMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class StriderFactoryScreen extends AbstractContainerScreen<StriderFactoryMenu> {
    private static final int GREEN = 0xFF8CFF66, DIM = 0xFF4F6B3A, AMBER = 0xFFFFC233, RED = 0xFFFF4D3D;
    private static final int DEPLOY_Y = 86, UPGRADE_Y = 106, RECALL_Y = 126;

    public StriderFactoryScreen(StriderFactoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 220;
        imageHeight = 148;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    private boolean over(double x, double y, int row) {
        return x >= leftPos + 8 && x < leftPos + imageWidth - 8 && y >= topPos + row && y < topPos + row + 16;
    }

    private boolean enabled(int row) {
        if (row == DEPLOY_Y) return !menu.deployed() && menu.rebuild() == 0;
        if (row == UPGRADE_Y) return menu.rank() < StriderSpec.MAX_LEVEL;
        return menu.deployed();
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF2B3320);
        g.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF11150C);
        g.renderOutline(leftPos + 2, topPos + 2, imageWidth - 4, imageHeight - 4, DIM);
        for (int row : new int[]{DEPLOY_Y, UPGRADE_Y, RECALL_Y}) {
            boolean hover = enabled(row) && over(mouseX, mouseY, row);
            g.fill(leftPos + 8, topPos + row, leftPos + imageWidth - 8, topPos + row + 16, hover ? 0xFF3D5A22 : 0xFF151D10);
            g.renderOutline(leftPos + 8, topPos + row, imageWidth - 16, 16, enabled(row) ? GREEN : DIM);
        }
    }

    private void line(GuiGraphics g, int y, int color, String key, Object... args) {
        g.drawString(font, Component.translatable(key, args), 10, y, color, false);
    }

    private void centre(GuiGraphics g, int row, int color, String key, Object... args) {
        g.drawCenteredString(font, Component.translatable(key, args), imageWidth / 2, row + 4, color);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        int rank = menu.rank();
        line(g, 8, AMBER, "gui.turretmod.factory_title", rank);
        g.renderItem(new ItemStack(Items.EMERALD), 196, 3);
        String have = String.valueOf(minecraft.player.getInventory().countItem(Items.EMERALD));
        g.drawString(font, have, 194 - font.width(have), 8, GREEN, false);

        if (menu.rebuild() > 0) line(g, 24, RED, "gui.turretmod.strider_rebuilding", menu.rebuild());
        else if (!menu.deployed()) line(g, 24, GREEN, "gui.turretmod.strider_ready");
        else if (menu.health() < 0) line(g, 24, GREEN, "gui.turretmod.strider_away");
        else line(g, 24, GREEN, "gui.turretmod.strider_health", menu.health());

        line(g, 40, DIM, "gui.turretmod.now");
        line(g, 50, GREEN, "gui.turretmod.loadout" + rank);
        if (rank < StriderSpec.MAX_LEVEL) {
            line(g, 64, DIM, "gui.turretmod.next");
            line(g, 74, AMBER, "gui.turretmod.loadout" + (rank + 1));
        }
        centre(g, DEPLOY_Y, enabled(DEPLOY_Y) ? AMBER : DIM, "gui.turretmod.deploy_strider", StriderSpec.DEPLOY_COST);
        if (rank < StriderSpec.MAX_LEVEL) {
            centre(g, UPGRADE_Y, AMBER, "gui.turretmod.upgrade", rank + 1, StriderSpec.upgradeCost(rank));
        } else {
            centre(g, UPGRADE_Y, DIM, "gui.turretmod.max_level");
        }
        centre(g, RECALL_Y, enabled(RECALL_Y) ? RED : DIM, "gui.turretmod.recall_strider");
    }

    private boolean opened;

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
        if (button == 0) {
            int[] rows = {DEPLOY_Y, UPGRADE_Y, RECALL_Y};
            for (int id = 0; id < rows.length; id++) {
                if (enabled(rows[id]) && over(mouseX, mouseY, rows[id])) {
                    play(TurretMod.UI_ARM.get());
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
