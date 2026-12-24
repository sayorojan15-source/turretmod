package com.example.turretmod.client;

import com.example.turretmod.BarracksBlockEntity;
import com.example.turretmod.BarracksMenu;
import com.example.turretmod.TurretMod;
import com.example.turretmod.UnitType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.Locale;

public class BarracksScreen extends AbstractContainerScreen<BarracksMenu> {
    private static final int GREEN = 0xFF8CFF66, DIM = 0xFF4F6B3A, AMBER = 0xFFFFC233, RED = 0xFFFF4D3D;
    private static final int ROW_Y = 34, ROW_H = 22, FOOT_Y = 148;

    public BarracksScreen(BarracksMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 200;
        imageHeight = 190;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    private boolean over(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= leftPos + x && mouseX < leftPos + x + w && mouseY >= topPos + y && mouseY < topPos + y + h;
    }

    private void button(GuiGraphics g, int x, int y, int w, int h, boolean enabled, int mouseX, int mouseY) {
        boolean hover = enabled && over(mouseX, mouseY, x, y, w, h);
        g.fill(leftPos + x, topPos + y, leftPos + x + w, topPos + y + h, hover ? 0xFF3D5A22 : 0xFF151D10);
        g.renderOutline(leftPos + x, topPos + y, w, h, enabled ? GREEN : DIM);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF2B3320);
        g.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF11150C);
        g.renderOutline(leftPos + 2, topPos + 2, imageWidth - 4, imageHeight - 4, DIM);
        for (UnitType type : UnitType.values()) {
            button(g, 8, ROW_Y + type.ordinal() * ROW_H, 184, 20, menu.rank() >= type.level, mouseX, mouseY);
        }
        button(g, 8, FOOT_Y, 184, 16, menu.rank() < BarracksBlockEntity.MAX_LEVEL, mouseX, mouseY);
        button(g, 8, FOOT_Y + 20, 90, 16, menu.points() > 0, mouseX, mouseY);
        button(g, 102, FOOT_Y + 20, 90, 16, menu.squad() > 0, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        int rank = menu.rank();
        int emeralds = minecraft.player.getInventory().countItem(Items.EMERALD);
        g.drawString(font, Component.translatable("gui.turretmod.barracks_title", rank), 8, 7, AMBER, false);
        g.drawString(font, Component.translatable("gui.turretmod.squad", menu.squad(),
                BarracksBlockEntity.squadLimit(rank)), 8, 20, GREEN, false);
        g.renderItem(new ItemStack(Items.EMERALD), 160, 4);
        String have = String.valueOf(emeralds);
        g.drawString(font, have, 158 - font.width(have), 8, GREEN, false);
        Component patrol = Component.translatable("gui.turretmod.points", menu.points());
        g.drawString(font, patrol, 192 - font.width(patrol), 20, GREEN, false);

        for (UnitType type : UnitType.values()) {
            int y = ROW_Y + type.ordinal() * ROW_H;
            boolean unlocked = rank >= type.level;
            String key = "unit.turretmod." + type.name().toLowerCase(Locale.ROOT);
            g.drawString(font, Component.translatable(key), 13, y + 2, unlocked ? GREEN : DIM, false);
            g.drawString(font, Component.translatable(key + ".info"), 13, y + 11, DIM, false);
            Component price = unlocked ? Component.translatable("gui.turretmod.price", type.cost)
                    : Component.translatable("gui.turretmod.locked", type.level);
            g.drawString(font, price, 187 - font.width(price), y + 6,
                    !unlocked ? RED : emeralds >= type.cost ? AMBER : DIM, false);
        }
        Component upgrade = rank >= BarracksBlockEntity.MAX_LEVEL ? Component.translatable("gui.turretmod.max_level")
                : Component.translatable("gui.turretmod.upgrade", rank + 1, BarracksBlockEntity.upgradeCost(rank));
        g.drawCenteredString(font, upgrade, 100, FOOT_Y + 4, AMBER);
        g.drawCenteredString(font, Component.translatable("gui.turretmod.clear_patrol"), 53, FOOT_Y + 24, GREEN);
        g.drawCenteredString(font, Component.translatable("gui.turretmod.dismiss"), 147, FOOT_Y + 24, RED);
    }

    private void sound(DeferredHolder<SoundEvent, SoundEvent> sound) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound.get(), 1.0F, 0.8F));
    }

    private boolean opened;

    @Override
    protected void init() {
        super.init();
        if (!opened) sound(TurretMod.UI_OPEN);
        opened = true;
    }

    @Override
    public void onClose() {
        sound(TurretMod.UI_CLOSE);
        super.onClose();
    }

    private void press(int id) {
        sound(TurretMod.UI_ARM);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (UnitType type : UnitType.values()) {
                if (menu.rank() >= type.level && over(mouseX, mouseY, 8, ROW_Y + type.ordinal() * ROW_H, 184, 20)) {
                    press(type.ordinal());
                    return true;
                }
            }
            if (over(mouseX, mouseY, 8, FOOT_Y, 184, 16)) {
                press(BarracksMenu.UPGRADE);
                return true;
            }
            if (over(mouseX, mouseY, 8, FOOT_Y + 20, 90, 16)) {
                press(BarracksMenu.CLEAR_PATROL);
                return true;
            }
            if (over(mouseX, mouseY, 102, FOOT_Y + 20, 90, 16)) {
                press(BarracksMenu.DISMISS);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
