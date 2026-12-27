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
        if (shell.kind() == ArtilleryShell.GRENADE || shell.kind() == ArtilleryShell.ROCKET) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            StriderRenderer.part("grenade", pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
            super.render(shell, yaw, partial, pose, buffers, light);
            return;
        }
        if (shell.kind() == ArtilleryShell.SLUG) { // a long white-hot bolt of metal with a blue wake
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            WarRenderer.slug(pose, buffers);
            Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, 0, 0, 22F, shell.tickCount * 40F, 0, 2, 255);
            pose.popPose();
            super.render(shell, yaw, partial, pose, buffers, light);
            return;
        }
        if (shell.kind() == ArtilleryShell.BOULDER) { // a tumbling rock
            float spin = (shell.tickCount + partial) * 17F;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(spin * 0.4F));
            pose.mulPose(Axis.XP.rotationDegrees(spin));
            ArtilleryRenderer.draw("boulder", pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
            super.render(shell, yaw, partial, pose, buffers, light);
            return;
        }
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
