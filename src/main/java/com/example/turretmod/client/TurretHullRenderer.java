package com.example.turretmod.client;

import com.example.turretmod.TurretHull;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** The hull has no body to draw, only a health bar once the turret is damaged. */
public class TurretHullRenderer extends EntityRenderer<TurretHull> {
    public TurretHullRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(TurretHull hull) {
        return UnitModels.ATLAS;
    }

    @Override
    public void render(TurretHull hull, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float health = Mth.clamp(hull.getHealth() / hull.getMaxHealth(), 0F, 1F);
        if (health >= 1F) return;
        int overlay = OverlayTexture.NO_OVERLAY;
        pose.pushPose();
        pose.translate(0, hull.getBbHeight() + 1.4F, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.scale(2.2F, 1.6F, 1F);
        UnitModels.draw("bar_back", pose, buffers, 0xF000F0, overlay);
        pose.translate(-6F / 16F, 0, 0.02F);
        pose.scale(health, 1F, 1F);
        UnitModels.draw(health > 0.35F ? "bar_good" : "bar_low", pose, buffers, 0xF000F0, overlay);
        pose.popPose();
    }
}
