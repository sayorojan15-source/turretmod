package com.example.turretmod.client;

import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.ArrayList;
import java.util.List;

/** Camera shake for the artillery, stronger the closer you stand. */
@EventBusSubscriber(modid = TurretMod.MODID, value = Dist.CLIENT)
public final class ArtilleryShake {
    private record Quake(long start, float strength, int ticks) {}

    private static final List<Quake> QUAKES = new ArrayList<>();

    private ArtilleryShake() {}

    /** strength is in degrees right at the source and fades to nothing at radius. */
    public static void add(Vec3 source, float strength, double radius, int ticks) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        double near = 1 - mc.player.position().distanceTo(source) / radius;
        if (near <= 0) return;
        QUAKES.add(new Quake(mc.level.getGameTime(), (float) (strength * near), ticks));
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (QUAKES.isEmpty() || mc.level == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        double time = now + event.getPartialTick();
        QUAKES.removeIf(q -> now - q.start() >= q.ticks() || now < q.start());
        float total = 0;
        for (Quake q : QUAKES) {
            float left = (float) Math.max(0, 1 - (time - q.start()) / q.ticks());
            total += q.strength() * left * left;
        }
        // Follows the game's screen effects slider.
        total = Math.min(total, 6F) * mc.options.screenEffectScale().get().floatValue();
        event.setYaw(event.getYaw() + (float) Math.sin(time * 2.3) * total * 0.5F);
        event.setPitch(event.getPitch() + (float) Math.sin(time * 3.1) * total);
        event.setRoll(event.getRoll() + (float) Math.sin(time * 2.7) * total * 0.6F);
    }
}
