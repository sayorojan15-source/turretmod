package com.example.turretmod.client;

import com.example.turretmod.BarracksBlockEntity;
import com.example.turretmod.BarracksMenu;
import com.example.turretmod.PatrolPayload;
import com.example.turretmod.TurretMod;
import com.example.turretmod.UnitType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class BarracksScreen extends AbstractContainerScreen<BarracksMenu> {
    private static final int GREEN = 0xFF8CFF66, DIM = 0xFF4F6B3A, AMBER = 0xFFFFC233, RED = 0xFFFF4D3D;
    private static final int ROW_Y = 48, ROW_H = 22, FOOT_Y = 162;
    private static final int TAB_Y = 19, MAP_X = 8, MAP_Y = 36, SIDE_X = 158, SIDE_W = 74, CONFIRM_Y = 185;

    private boolean rally;                 // which tab is showing
    private RallyMap map;
    private final List<BlockPos> draft = new ArrayList<>();
    private List<BlockPos> known = List.of(); // the confirmed route as last seen
    private String notice = "";             // why the last click was refused
    private int age;

    public BarracksScreen(BarracksMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 240;
        imageHeight = 208;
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

    private List<BlockPos> confirmed() {
        return minecraft.level.getBlockEntity(menu.pos()) instanceof BarracksBlockEntity barracks
                ? barracks.points() : List.of();
    }

    private boolean changed() {
        if (draft.size() != known.size()) return true;
        for (int i = 0; i < draft.size(); i++) {
            if (draft.get(i).getX() != known.get(i).getX() || draft.get(i).getZ() != known.get(i).getZ()) return true;
        }
        return false;
    }

    private void text(GuiGraphics g, String key, int x, int y, int color, Object... args) {
        g.drawCenteredString(font, Component.translatable(key, args), x, y, color);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF2B3320);
        g.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF11150C);
        g.renderOutline(leftPos + 2, topPos + 2, imageWidth - 4, imageHeight - 4, DIM);
        button(g, 8, TAB_Y, 111, 13, true, mouseX, mouseY);
        button(g, 121, TAB_Y, 111, 13, true, mouseX, mouseY);
        int tab = rally ? 121 : 8;
        g.fill(leftPos + tab + 1, topPos + TAB_Y + 1, leftPos + tab + 110, topPos + TAB_Y + 12, 0xFF3D5A22);
        if (rally) {
            g.fill(leftPos + MAP_X - 1, topPos + MAP_Y - 1, leftPos + MAP_X + RallyMap.SIZE + 1,
                    topPos + MAP_Y + RallyMap.SIZE + 1, 0xFF11150C);
            map.draw(g, leftPos + MAP_X, topPos + MAP_Y);
            if (changed()) {
                map.drawRoute(g, font, leftPos + MAP_X, topPos + MAP_Y, known, DIM, 1);
                map.drawRoute(g, font, leftPos + MAP_X, topPos + MAP_Y, draft, AMBER, 4);
            } else {
                map.drawRoute(g, font, leftPos + MAP_X, topPos + MAP_Y, known, GREEN, 1);
            }
            button(g, SIDE_X, 126, SIDE_W, 16, !draft.isEmpty(), mouseX, mouseY);  // undo
            button(g, SIDE_X, 145, SIDE_W, 16, changed(), mouseX, mouseY);         // revert
            button(g, SIDE_X, 164, SIDE_W, 16, menu.points() > 0, mouseX, mouseY); // clear
            button(g, 8, CONFIRM_Y, 224, 17, !draft.isEmpty(), mouseX, mouseY);
        } else {
            for (UnitType type : UnitType.values()) {
                button(g, 8, ROW_Y + type.ordinal() * ROW_H, 224, 20, menu.rank() >= type.level, mouseX, mouseY);
            }
            button(g, 8, FOOT_Y, 224, 16, menu.rank() < BarracksBlockEntity.MAX_LEVEL, mouseX, mouseY);
            button(g, 8, FOOT_Y + 20, 224, 16, menu.squad() > 0, mouseX, mouseY);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        int rank = menu.rank();
        int emeralds = minecraft.player.getInventory().countItem(Items.EMERALD);
        g.drawString(font, Component.translatable("gui.turretmod.barracks_title", rank), 8, 7, AMBER, false);
        g.renderItem(new ItemStack(Items.EMERALD), 216, 2);
        String have = String.valueOf(emeralds);
        g.drawString(font, have, 214 - font.width(have), 7, GREEN, false);
        text(g, "gui.turretmod.tab_units", 63, TAB_Y + 3, rally ? DIM : GREEN);
        text(g, "gui.turretmod.tab_rally", 176, TAB_Y + 3, rally ? GREEN : DIM);
        if (rally) rallyLabels(g);
        else unitLabels(g, rank, emeralds);
    }

    private void rallyLabels(GuiGraphics g) {
        int mid = SIDE_X + SIDE_W / 2;
        text(g, "gui.turretmod.route_count", mid, 37, GREEN, draft.size(), BarracksBlockEntity.MAX_POINTS);
        if (draft.isEmpty()) text(g, "gui.turretmod.route_none", mid, 52, DIM);
        else if (changed()) text(g, "gui.turretmod.route_draft", mid, 52, AMBER);
        else text(g, "gui.turretmod.route_active", mid, 52, GREEN);
        text(g, "gui.turretmod.hint_add", mid, 70, DIM);
        text(g, "gui.turretmod.hint_remove", mid, 80, DIM);
        text(g, "gui.turretmod.squad_short", mid, 96, GREEN, menu.squad());
        if (!notice.isEmpty()) text(g, notice, mid, 111, RED);
        g.drawString(font, "N", MAP_X + 3, MAP_Y + 3, 0xFFFFFFFF, true);
        text(g, "gui.turretmod.undo", mid, 130, GREEN);
        text(g, "gui.turretmod.revert", mid, 149, GREEN);
        text(g, "gui.turretmod.clear_patrol", mid, 168, RED);
        text(g, "gui.turretmod.confirm", 120, CONFIRM_Y + 5, draft.isEmpty() ? DIM : AMBER);
    }

    private void unitLabels(GuiGraphics g, int rank, int emeralds) {
        g.drawString(font, Component.translatable("gui.turretmod.squad", menu.squad(),
                BarracksBlockEntity.squadLimit(rank)), 8, 36, GREEN, false);
        Component patrol = Component.translatable("gui.turretmod.points", menu.points());
        g.drawString(font, patrol, 232 - font.width(patrol), 36, GREEN, false);

        for (UnitType type : UnitType.values()) {
            int y = ROW_Y + type.ordinal() * ROW_H;
            boolean unlocked = rank >= type.level;
            String key = "unit.turretmod." + type.name().toLowerCase(Locale.ROOT);
            g.drawString(font, Component.translatable(key), 13, y + 2, unlocked ? GREEN : DIM, false);
            g.drawString(font, Component.translatable(key + ".info"), 13, y + 11, DIM, false);
            Component price = unlocked ? Component.translatable("gui.turretmod.price", type.cost)
                    : Component.translatable("gui.turretmod.locked", type.level);
            g.drawString(font, price, 227 - font.width(price), y + 6,
                    !unlocked ? RED : emeralds >= type.cost ? AMBER : DIM, false);
        }
        Component upgrade = rank >= BarracksBlockEntity.MAX_LEVEL ? Component.translatable("gui.turretmod.max_level")
                : Component.translatable("gui.turretmod.upgrade", rank + 1, BarracksBlockEntity.upgradeCost(rank));
        g.drawCenteredString(font, upgrade, 120, FOOT_Y + 4, AMBER);
        text(g, "gui.turretmod.dismiss", 120, FOOT_Y + 24, RED);
    }

    /** Picks up route changes from the server. An unconfirmed draft is left alone. */
    @Override
    protected void containerTick() {
        super.containerTick();
        List<BlockPos> now = confirmed();
        if (!now.equals(known)) {
            boolean untouched = !changed();
            known = List.copyOf(now);
            if (untouched) resetDraft();
        }
        if (rally && ++age % 20 == 0) map.refresh();
    }

    private void resetDraft() {
        draft.clear();
        draft.addAll(known);
    }

    @Override
    public void removed() {
        if (map != null) map.close();
        super.removed();
    }

    private void sound(DeferredHolder<SoundEvent, SoundEvent> sound) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound.get(), 1.0F, 0.8F));
    }

    private boolean opened;

    @Override
    protected void init() {
        super.init();
        if (!opened) {
            sound(TurretMod.UI_OPEN);
            known = List.copyOf(confirmed());
            resetDraft();
        }
        opened = true;
        if (map == null) map = new RallyMap(menu.pos());
        if (rally) map.refresh();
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
        if (button == 0 && over(mouseX, mouseY, 8, TAB_Y, 111, 13)) return tab(false);
        if (button == 0 && over(mouseX, mouseY, 121, TAB_Y, 111, 13)) return tab(true);
        if (rally ? clickRally(mouseX, mouseY, button) : button == 0 && clickUnits(mouseX, mouseY)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean tab(boolean toRally) {
        if (rally != toRally) {
            rally = toRally;
            notice = "";
            sound(TurretMod.UI_ARM);
            if (rally) map.refresh();
        }
        return true;
    }

    private boolean clickUnits(double mouseX, double mouseY) {
        for (UnitType type : UnitType.values()) {
            if (menu.rank() >= type.level && over(mouseX, mouseY, 8, ROW_Y + type.ordinal() * ROW_H, 224, 20)) {
                press(type.ordinal());
                return true;
            }
        }
        if (over(mouseX, mouseY, 8, FOOT_Y, 224, 16)) {
            press(BarracksMenu.UPGRADE);
            return true;
        }
        if (over(mouseX, mouseY, 8, FOOT_Y + 20, 224, 16)) {
            press(BarracksMenu.DISMISS);
            return true;
        }
        return false;
    }

    private boolean clickRally(double mouseX, double mouseY, int button) {
        if (over(mouseX, mouseY, MAP_X, MAP_Y, RallyMap.SIZE, RallyMap.SIZE)) {
            notice = "";
            if (button == 1) { // right click removes the nearest point under the cursor
                for (int i = draft.size() - 1; i >= 0; i--) {
                    double dx = mouseX - map.screenX(leftPos + MAP_X, draft.get(i));
                    double dy = mouseY - map.screenY(topPos + MAP_Y, draft.get(i));
                    if (dx * dx + dy * dy <= 36) {
                        draft.remove(i);
                        sound(TurretMod.UI_SAFE);
                        break;
                    }
                }
            } else if (button == 0) {
                if (draft.size() >= BarracksBlockEntity.MAX_POINTS) {
                    notice = "gui.turretmod.route_full";
                } else {
                    BlockPos spot = map.pick(mouseX - leftPos - MAP_X, mouseY - topPos - MAP_Y);
                    if (spot == null) notice = "gui.turretmod.route_bad";
                    else {
                        draft.add(spot);
                        sound(TurretMod.UI_LOAD);
                    }
                }
            }
            return true;
        }
        if (button != 0) return false;
        if (over(mouseX, mouseY, SIDE_X, 126, SIDE_W, 16) && !draft.isEmpty()) {
            draft.remove(draft.size() - 1);
            notice = "";
            sound(TurretMod.UI_SAFE);
            return true;
        }
        if (over(mouseX, mouseY, SIDE_X, 145, SIDE_W, 16) && changed()) {
            resetDraft();
            notice = "";
            sound(TurretMod.UI_SAFE);
            return true;
        }
        if (over(mouseX, mouseY, SIDE_X, 164, SIDE_W, 16) && menu.points() > 0) {
            press(BarracksMenu.CLEAR_PATROL);
            draft.clear();
            return true;
        }
        if (over(mouseX, mouseY, 8, CONFIRM_Y, 224, 17) && !draft.isEmpty()) {
            PacketDistributor.sendToServer(new PatrolPayload(menu.pos(), List.copyOf(draft)));
            RelocationVoice.play();
            return true;
        }
        return false;
    }
}
