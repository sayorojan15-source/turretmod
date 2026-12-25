package com.example.turretmod.client;

import com.example.turretmod.ArtilleryShell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class ArtilleryShellRenderer extends EntityRenderer<ArtilleryShell> {
    public ArtilleryShellRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(ArtilleryShell shell) {
        return ArtilleryRenderer.TEXTURE;
    }

    @Override
    public void render(ArtilleryShell shell, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 d = shell.getDeltaMovement();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
        pose.pushPose();
        pose.scale(1.4F, 1.4F, 1.4F);
        ArtilleryRenderer.draw("shell", pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, 0, -11F, 14F, 0, 4, 2, 230);
        pose.popPose();
        super.render(shell, yaw, partial, pose, buffers, light);
    }
}
