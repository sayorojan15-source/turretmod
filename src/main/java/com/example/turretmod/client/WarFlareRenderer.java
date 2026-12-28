package com.example.turretmod.client;

import com.example.turretmod.WarFlare;
import com.example.turretmod.WarRig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The thrown beacon: the canister itself tumbling end over end, its lamp lit, a ribbon of light behind it. */
public class WarFlareRenderer extends EntityRenderer<WarFlare> {
    public WarFlareRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(WarFlare flare) {
        return WarRenderer.TEXTURE;
    }

    @Override
    public boolean shouldRender(WarFlare flare, Frustum frustum, double x, double y, double z) {
        return true; // the ribbon can still be in view when the canister is not
    }

    @Override
    public void render(WarFlare flare, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = flare.tickCount + partial;
        ribbon(flare, partial, pose, buffers);

        pose.pushPose();
        pose.translate(0, 0.125, 0);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.mulPose(Axis.XP.rotationDegrees(age * 31F)); // end over end
        pose.scale(0.55F, 0.55F, 0.55F);
        pose.translate(0, -11.5 / 16.0, 0);
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(WarRenderer.TEXTURE));
        WarRenderer.part("beacon", WarRig.identity(), pose.last(), solid, light, OverlayTexture.NO_OVERLAY);
        WarRenderer.part("beaconhead", WarRig.turnY(age * 40F), pose.last(), solid, 0xF000F0, OverlayTexture.NO_OVERLAY);
        pose.popPose();

        WarRenderer.glow(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, 2F, 0,
                9F + 3F * Mth.sin(age * 1.4F));
        super.render(flare, yaw, partial, pose, buffers, light);
    }

    /** A tapering strip back along where it has just been, turned to face the camera. */
    private void ribbon(WarFlare flare, float partial, PoseStack pose, MultiBufferSource buffers) {
        Vec3 here = flare.getPosition(partial), eye = entityRenderDispatcher.camera.getPosition();
        Vec3[] points = new Vec3[flare.trail.size() + 1];
        points[0] = here;
        int n = 1;
        for (Vec3 p : flare.trail) points[n++] = p;
        if (n < 2) return;
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(WarRenderer.TEXTURE));
        PoseStack.Pose last = pose.last();
        strip(out, last, points, here, eye, 0.2, 47, 168, 255, 150);
        strip(out, last, points, here, eye, 0.06, 240, 252, 255, 240);
    }

    private static void strip(VertexConsumer out, PoseStack.Pose p, Vec3[] points, Vec3 here, Vec3 eye, double half,
                              int r, int g, int b, int a) {
        for (int i = 0; i + 1 < points.length; i++) {
            Vec3 from = points[i], to = points[i + 1];
            Vec3 side = to.subtract(from).cross(eye.subtract(from));
            if (side.lengthSqr() < 1.0E-8) continue;
            side = side.normalize();
            double k = i / (double) (points.length - 1), j = (i + 1) / (double) (points.length - 1);
            Vec3 near = side.scale(half * (1 - k)), far = side.scale(half * (1 - j));
            Vec3 at = from.subtract(here).add(0, 0.125, 0), back = to.subtract(here).add(0, 0.125, 0);
            corner(out, p, at.add(near), r, g, b, (int) (a * (1 - k)));
            corner(out, p, at.subtract(near), r, g, b, (int) (a * (1 - k)));
            corner(out, p, back.subtract(far), r, g, b, (int) (a * (1 - j)));
            corner(out, p, back.add(far), r, g, b, (int) (a * (1 - j)));
        }
    }

    private static void corner(VertexConsumer out, PoseStack.Pose p, Vec3 v, int r, int g, int b, int a) {
        WarRenderer.vertex(out, p, (float) v.x, (float) v.y, (float) v.z, r, g, b, a);
    }
}
