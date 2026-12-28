package com.example.turretmod.client;

import com.example.turretmod.AlphaFx;
import com.example.turretmod.AlphaMissile;
import com.example.turretmod.WarRig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A rocket, nose first along its flight, or the warhead tumbling end over end like a thrown stick. */
public class AlphaMissileRenderer extends EntityRenderer<AlphaMissile> {
    public AlphaMissileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(AlphaMissile missile) {
        return AlphaRenderer.TEXTURE;
    }

    @Override
    public void render(AlphaMissile missile, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (missile.exploded()) {
            AlphaRenderer.draw(AlphaFx.nuke(missile.blastAge() + partial), pose, buffers,
                    entityRenderDispatcher.cameraOrientation(), 0F, 0xA000A0);
            return;
        }
        Vec3 way = missile.getDeltaMovement();
        if (way.lengthSqr() < 1e-6) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(way.x, way.z) * Mth.RAD_TO_DEG)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG)));
        if (missile.nuke()) pose.mulPose(Axis.XP.rotationDegrees((missile.tickCount + partial) * 34F));
        float size = missile.nuke() ? 1.45F : 1.1F;
        pose.scale(size, size, size);
        AlphaRenderer.part(missile.nuke() ? "nuke" : "rocket", WarRig.identity(), pose.last(),
                buffers.getBuffer(RenderType.entityCutoutNoCull(AlphaRenderer.TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        if (!missile.nuke()) Effects.tongue(pose, buffers, 0, 0, -22F, 16F, 7F, missile.tickCount * 41F, 0);
        pose.popPose();
        super.render(missile, yaw, partial, pose, buffers, light);
    }
}
