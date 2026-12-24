package com.example.turretmod.client;

import com.example.turretmod.DropPodBlockEntity;
import com.example.turretmod.TurretMod;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Shakes the camera when a drop pod hits the ground nearby. */
@EventBusSubscriber(modid = TurretMod.MODID, value = Dist.CLIENT)
public class ScreenShake {
    private static final double REACH = 28;
    private static float strength;

    public static void impact(DropPodBlockEntity pod) {
        if (Minecraft.getInstance().player == null) return;
        double distance = Math.sqrt(Minecraft.getInstance().player.distanceToSqr(Vec3.atCenterOf(pod.getBlockPos())));
        if (distance < REACH) strength = Math.max(strength, (float) Math.min(1, 1.25 * (1 - distance / REACH)));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().isPaused()) return;
        strength = strength < 0.02F ? 0F : strength * 0.87F;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        if (strength <= 0F || Minecraft.getInstance().level == null) return;
        float time = (float) (Minecraft.getInstance().level.getGameTime() % 24000 + event.getPartialTick());
        event.setPitch(event.getPitch() + Mth.sin(time * 2.9F) * 5F * strength);
        event.setYaw(event.getYaw() + Mth.sin(time * 2.1F + 1.3F) * 3F * strength);
        event.setRoll(event.getRoll() + Mth.sin(time * 3.7F + 0.6F) * 4F * strength);
    }
}
