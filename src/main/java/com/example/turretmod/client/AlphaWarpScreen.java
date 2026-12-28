package com.example.turretmod.client;

import com.example.turretmod.AlphaPredator;
import com.example.turretmod.AlphaSpec;
import com.example.turretmod.TurretMod;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector4f;

/**
 * Bends the picture itself while Alpha Predator warps in: the world is pinched and twisted round the spot it is
 * coming through, ripples run out of it, colours split, and a shock ring crosses the screen when it lands. A
 * full-screen shader (shaders/post/alpha_warp.json). If it will not load, the rest of the warp carries on.
 */
@EventBusSubscriber(modid = TurretMod.MODID, value = Dist.CLIENT)
public final class AlphaWarpScreen {
    private static final ResourceLocation EFFECT =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "shaders/post/alpha_warp.json");

    private static PostChain chain;
    private static boolean broken;
    private static int width, height, age;
    private static long seen = Long.MIN_VALUE;
    private static float near;
    private static Vec3 heart = Vec3.ZERO;

    private AlphaWarpScreen() {}

    /** Told each tick about a machine that is warping in or has just arrived. The strongest one wins. */
    static void see(Vec3 viewer, AlphaPredator alpha, int alphaAge) {
        long now = alpha.level().getGameTime();
        Vec3 at = alpha.position().add(0, 3.6, 0);
        float close = (float) Math.max(0, Math.min(1, (64 - viewer.distanceTo(at)) / 40));
        if (now == seen && close <= near) return;
        seen = now;
        near = close;
        age = alphaAge;
        heart = at;
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || Math.abs(mc.level.getGameTime() - seen) > 2 || near <= 0F) {
            close();
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float now = age + partial, since = now - AlphaSpec.APPEAR;
        float k = Math.min(1F, now / AlphaSpec.APPEAR);
        float strength = since < 0 ? Math.min(1F, now / 40F) * (0.12F + 0.88F * k * k * k)
                : Math.max(0F, 1F - since / 30F);
        strength *= near * mc.options.screenEffectScale().get().floatValue();
        if (strength <= 0.005F || broken) return;
        try {
            int w = mc.getWindow().getWidth(), h = mc.getWindow().getHeight();
            if (chain == null) {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), mc.getMainRenderTarget(), EFFECT);
                width = height = 0;
            }
            if (w != width || h != height) {
                chain.resize(w, h);
                width = w;
                height = h;
            }
            // Where the spot is on screen; if it is behind the camera the middle of the screen is used.
            Vec3 to = heart.subtract(event.getCamera().getPosition());
            Vector4f p = new Vector4f((float) to.x, (float) to.y, (float) to.z, 1F)
                    .mul(event.getModelViewMatrix()).mul(event.getProjectionMatrix());
            float x = 0.5F, y = 0.5F;
            if (p.w > 0.1F) {
                x = Math.max(-0.5F, Math.min(1.5F, 0.5F + 0.5F * p.x / p.w));
                y = Math.max(-0.5F, Math.min(1.5F, 0.5F + 0.5F * p.y / p.w));
            }
            chain.setUniform("Strength", strength);
            chain.setUniform("Progress", k);
            chain.setUniform("Shock", since < 0 ? -1F : since / 30F);
            chain.setUniform("Clock", now / 20F);
            chain.setUniform("CenterX", x);
            chain.setUniform("CenterY", y);
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            chain.process(partial);
            RenderSystem.enableDepthTest();
        } catch (Exception error) {
            broken = true;
            LogUtils.getLogger().warn("Alpha Predator's screen distortion could not run", error);
            close();
        }
        mc.getMainRenderTarget().bindWrite(false);
    }

    private static void close() {
        if (chain == null) return;
        chain.close();
        chain = null;
    }
}
