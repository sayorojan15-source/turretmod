package com.example.turretmod.client;

import com.example.turretmod.Shot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class ShotRenderer extends EntityRenderer<Shot> {
    public ShotRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(Shot shot) {
        return UnitModels.ATLAS;
    }

    @Override
    public void render(Shot shot, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 d = shot.getDeltaMovement();
        int overlay = OverlayTexture.NO_OVERLAY;
        float time = shot.tickCount + partial;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
        if (shot.kind() == Shot.ROCKET) {
            UnitModels.draw("shot_rocket", pose, buffers, light, overlay);
            Effects.tongue(pose, buffers, 0, 0, -3F, -8F - Mth.sin(time * 4F) * 2F, 3.5F, time * 60F, 0);
            Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, 0, -4F, 7F, 0, 4, 2, 230);
        } else if (shot.kind() == Shot.PLASMA) {
            // A small hot bolt with a short blue wake
            UnitModels.draw("shot_plasma", pose, buffers, light, overlay);
            Effects.tongue(pose, buffers, 0, 0, -1F, -11F, 2.6F, time * 45F, 1);
            Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, 0, 0.5F,
                    5.5F + Mth.sin(time * 3F) * 0.6F, 0, 5, 2, 255);
        } else {
            UnitModels.draw("shot_bullet", pose, buffers, light, overlay);
            Effects.tongue(pose, buffers, 0, 0, -1F, -9F, 1.2F, 45F, 0);
        }
        pose.popPose();
        super.render(shot, yaw, partial, pose, buffers, light);
    }
}
