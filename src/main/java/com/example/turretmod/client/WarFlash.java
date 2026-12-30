package com.example.turretmod.client;

import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** The screen going white for a moment when War Machine X blows up close by. */
@EventBusSubscriber(modid = TurretMod.MODID, value = Dist.CLIENT)
public final class WarFlash {
    private static final int TICKS = 24;
    private static long start;
    private static float strength;

    private WarFlash() {}

    /** Strongest within 16 blocks, nothing past 56. */
    static void flash(Vec3 source) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        strength = (float) Math.max(0, Math.min(1, (56 - mc.player.position().distanceTo(source)) / 40));
        start = mc.level.getGameTime();
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (level == null || strength <= 0) return;
        long since = level.getGameTime() - start;
        if (since < 0 || since >= TICKS) {
            strength = 0;
            return;
        }
        float left = 1F - since / (float) TICKS;
        int alpha = (int) (235 * strength * left * left);
        var gui = event.getGuiGraphics();
        if (alpha > 3) gui.fill(0, 0, gui.guiWidth(), gui.guiHeight(), alpha << 24 | 0xFFF6E0);
    }
}
