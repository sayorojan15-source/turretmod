package com.example.turretmod.client;

import com.example.turretmod.BarracksBlockEntity;
import com.example.turretmod.BehemothFactoryBlockEntity;
import com.example.turretmod.BehemothFactoryMenu;
import com.example.turretmod.BehemothRoutePayload;
import com.example.turretmod.BehemothSpec;
import com.example.turretmod.TurretMod;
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

/** Two tabs: the works (path, upgrades, deployment) and the same rally map the Barracks uses. */
public class BehemothFactoryScreen extends AbstractContainerScreen<BehemothFactoryMenu> {
    private static final int GREEN = 0xFF8CFF66, DIM = 0xFF4F6B3A, AMBER = 0xFFFFC233, RED = 0xFFFF4D3D;
    private static final int TAB_Y = 19, PATH_Y = 36, DEPLOY_Y = 145, UPGRADE_Y = 165, RECALL_Y = 185;
    private static final int MAP_X = 8, MAP_Y = 36, SIDE_X = 158, SIDE_W = 74, CONFIRM_Y = 185;

    private boolean rally, opened;
    private RallyMap map;
    private final List<BlockPos> draft = new ArrayList<>();
    private List<BlockPos> known = List.of(); // the confirmed route as last seen
    private String notice = "";
    private int age;

    public BehemothFactoryScreen(BehemothFactoryMenu menu, Inventory inventory, Component title) {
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

    private void button(GuiGraphics g, int x, int y, int w, int h, boolean enabled, boolean lit, int mouseX, int mouseY) {
        boolean hover = enabled && over(mouseX, mouseY, x, y, w, h);
        g.fill(leftPos + x, topPos + y, leftPos + x + w, topPos + y + h, hover || lit ? 0xFF3D5A22 : 0xFF151D10);
        g.renderOutline(leftPos + x, topPos + y, w, h, enabled ? GREEN : DIM);
    }

    private int upgradeCost() {
        return BehemothSpec.upgradeCost(menu.laser(), menu.rank(menu.laser()));
    }

    private boolean canDeploy() {
        return menu.deployed() < BehemothSpec.LIMIT && menu.rebuild() == 0 && menu.rank(menu.laser()) > 0;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF2B3320);
        g.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF11150C);
        g.renderOutline(leftPos + 2, topPos + 2, imageWidth - 4, imageHeight - 4, DIM);
        button(g, 8, TAB_Y, 111, 13, true, !rally, mouseX, mouseY);
        button(g, 121, TAB_Y, 111, 13, true, rally, mouseX, mouseY);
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
            button(g, SIDE_X, 126, SIDE_W, 16, !draft.isEmpty(), false, mouseX, mouseY);  // undo
            button(g, SIDE_X, 145, SIDE_W, 16, changed(), false, mouseX, mouseY);         // revert
            button(g, SIDE_X, 164, SIDE_W, 16, menu.points() > 0, false, mouseX, mouseY); // clear
            button(g, 8, CONFIRM_Y, 224, 17, !draft.isEmpty(), false, mouseX, mouseY);
            return;
        }
        button(g, 8, PATH_Y, 111, 15, true, !menu.laser(), mouseX, mouseY);
        button(g, 121, PATH_Y, 111, 15, true, menu.laser(), mouseX, mouseY);
        // The deployment limit: one bay light per tank, with its hull bar.
        for (int slot = 0; slot < BehemothSpec.LIMIT; slot++) {
            int x = leftPos + 8 + slot * 113, y = topPos + 111, state = menu.tank(slot);
            g.fill(x, y, x + 111, y + 30, 0xFF151D10);
            g.renderOutline(x, y, 111, 30, state == 0 ? DIM : GREEN);
            int percent = state % 1000 - 2;
            if (state != 0 && percent >= 0) {
                g.fill(x + 5, y + 21, x + 106, y + 25, 0xFF000000);
                g.fill(x + 5, y + 21, x + 5 + 101 * percent / 100, y + 25, percent > 35 ? GREEN : RED);
            }
        }
        button(g, 8, DEPLOY_Y, 224, 16, canDeploy(), false, mouseX, mouseY);
        button(g, 8, UPGRADE_Y, 224, 16, upgradeCost() > 0, false, mouseX, mouseY);
        button(g, 8, RECALL_Y, 224, 16, menu.deployed() > 0, false, mouseX, mouseY);
    }

    private void text(GuiGraphics g, String key, int x, int y, int color, Object... args) {
        g.drawCenteredString(font, Component.translatable(key, args), x, y, color);
    }

    private static String loadout(boolean laser, int rank) {
        return "gui.turretmod." + (laser ? "behemoth_laser" : "behemoth_std") + rank;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, Component.translatable("gui.turretmod.behemoth_title"), 8, 7, AMBER, false);
        g.renderItem(new ItemStack(Items.EMERALD), 216, 2);
        String have = String.valueOf(minecraft.player.getInventory().countItem(Items.EMERALD));
        g.drawString(font, have, 214 - font.width(have), 7, GREEN, false);
        text(g, "gui.turretmod.tab_works", 63, TAB_Y + 3, rally ? DIM : GREEN);
        text(g, "gui.turretmod.tab_rally", 176, TAB_Y + 3, rally ? GREEN : DIM);
        if (rally) rallyLabels(g);
        else worksLabels(g);
    }

    private void worksLabels(GuiGraphics g) {
        boolean laser = menu.laser();
        int rank = menu.rank(laser);
        text(g, "gui.turretmod.path_standard", 63, PATH_Y + 4, laser ? DIM : AMBER);
        text(g, "gui.turretmod.path_laser", 176, PATH_Y + 4, laser ? AMBER : DIM);

        if (rank == 0) text(g, "gui.turretmod.laser_locked", 120, 56, RED);
        else text(g, "gui.turretmod.behemoth_level", 120, 56, GREEN, rank,
                laser ? BehemothSpec.MAX_LASER : BehemothSpec.MAX_STANDARD);
        if (rank > 0) {
            text(g, loadout(laser, rank), 120, 68, GREEN);
            text(g, "gui.turretmod.behemoth_stats", 120, 79, DIM, BehemothSpec.health(laser, rank),
                    (int) BehemothSpec.damage(laser, rank), BehemothSpec.range(laser, rank));
        }
        if (upgradeCost() > 0) {
            text(g, "gui.turretmod.next", 120, 91, DIM);
            text(g, loadout(laser, rank + 1), 120, 100, AMBER);
        }

        for (int slot = 0; slot < BehemothSpec.LIMIT; slot++) {
            int mid = 63 + slot * 113, state = menu.tank(slot);
            if (state == 0) {
                text(g, "gui.turretmod.bay_free", mid, 118, DIM);
                continue;
            }
            text(g, state >= 1000 ? "gui.turretmod.path_laser" : "gui.turretmod.path_standard", mid, 115, GREEN);
            if (state % 1000 == 1) text(g, "gui.turretmod.tank_away", mid, 128, DIM);
        }

        if (menu.rebuild() > 0) text(g, "gui.turretmod.strider_rebuilding", 120, DEPLOY_Y + 4, RED, menu.rebuild());
        else if (menu.deployed() >= BehemothSpec.LIMIT) {
            text(g, "gui.turretmod.limit_reached", 120, DEPLOY_Y + 4, DIM, menu.deployed(), BehemothSpec.LIMIT);
        } else {
            text(g, "gui.turretmod.deploy_behemoth", 120, DEPLOY_Y + 4, canDeploy() ? AMBER : DIM,
                    BehemothSpec.deployCost(laser), menu.deployed(), BehemothSpec.LIMIT);
        }
        if (upgradeCost() == 0) text(g, "gui.turretmod.max_level", 120, UPGRADE_Y + 4, DIM);
        else if (rank == 0) text(g, "gui.turretmod.unlock_laser", 120, UPGRADE_Y + 4, AMBER, upgradeCost());
        else text(g, "gui.turretmod.upgrade", 120, UPGRADE_Y + 4, AMBER, rank + 1, upgradeCost());
        text(g, "gui.turretmod.recall_behemoths", 120, RECALL_Y + 4, menu.deployed() > 0 ? RED : DIM);
    }

    private void rallyLabels(GuiGraphics g) {
        int mid = SIDE_X + SIDE_W / 2;
        text(g, "gui.turretmod.route_count", mid, 37, GREEN, draft.size(), BarracksBlockEntity.MAX_POINTS);
        if (draft.isEmpty()) text(g, "gui.turretmod.route_none", mid, 52, DIM);
        else if (changed()) text(g, "gui.turretmod.route_draft", mid, 52, AMBER);
        else text(g, "gui.turretmod.route_active", mid, 52, GREEN);
        text(g, "gui.turretmod.hint_add", mid, 70, DIM);
        text(g, "gui.turretmod.hint_remove", mid, 80, DIM);
        text(g, "gui.turretmod.tanks_short", mid, 96, GREEN, menu.deployed(), BehemothSpec.LIMIT);
        if (!notice.isEmpty()) text(g, notice, mid, 111, RED);
        g.drawString(font, "N", MAP_X + 3, MAP_Y + 3, 0xFFFFFFFF, true);
        text(g, "gui.turretmod.undo", mid, 130, GREEN);
        text(g, "gui.turretmod.revert", mid, 149, GREEN);
        text(g, "gui.turretmod.clear_patrol", mid, 168, RED);
        text(g, "gui.turretmod.confirm", 120, CONFIRM_Y + 5, draft.isEmpty() ? DIM : AMBER);
    }

    private List<BlockPos> confirmed() {
        return minecraft.level.getBlockEntity(menu.pos()) instanceof BehemothFactoryBlockEntity factory
                ? factory.points() : List.of();
    }

    private boolean changed() {
        if (draft.size() != known.size()) return true;
        for (int i = 0; i < draft.size(); i++) {
            if (draft.get(i).getX() != known.get(i).getX() || draft.get(i).getZ() != known.get(i).getZ()) return true;
        }
        return false;
    }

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

    private boolean press(int id) {
        sound(TurretMod.UI_ARM);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        return true;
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

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && over(mouseX, mouseY, 8, TAB_Y, 111, 13)) return tab(false);
        if (button == 0 && over(mouseX, mouseY, 121, TAB_Y, 111, 13)) return tab(true);
        if (rally ? clickRally(mouseX, mouseY, button) : button == 0 && clickWorks(mouseX, mouseY)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean clickWorks(double mouseX, double mouseY) {
        if (over(mouseX, mouseY, 8, PATH_Y, 111, 15)) return press(BehemothFactoryMenu.STANDARD);
        if (over(mouseX, mouseY, 121, PATH_Y, 111, 15)) return press(BehemothFactoryMenu.LASER);
        if (over(mouseX, mouseY, 8, DEPLOY_Y, 224, 16) && canDeploy()) return press(BehemothFactoryMenu.DEPLOY);
        if (over(mouseX, mouseY, 8, UPGRADE_Y, 224, 16) && upgradeCost() > 0) return press(BehemothFactoryMenu.UPGRADE);
        if (over(mouseX, mouseY, 8, RECALL_Y, 224, 16) && menu.deployed() > 0) return press(BehemothFactoryMenu.RECALL);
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
                    if (spot == null || !BehemothFactoryBlockEntity.allowed(spot.getX() - menu.pos().getX(),
                            spot.getZ() - menu.pos().getZ())) notice = "gui.turretmod.route_bad";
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
            draft.clear();
            return press(BehemothFactoryMenu.CLEAR_ROUTE);
        }
        if (over(mouseX, mouseY, 8, CONFIRM_Y, 224, 17) && !draft.isEmpty()) {
            PacketDistributor.sendToServer(new BehemothRoutePayload(menu.pos(), List.copyOf(draft)));
            RelocationVoice.play();
            return true;
        }
        return false;
    }
}
