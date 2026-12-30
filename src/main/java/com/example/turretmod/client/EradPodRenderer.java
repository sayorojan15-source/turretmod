package com.example.turretmod.client;

import com.example.turretmod.EradMesh;
import com.example.turretmod.EradPod;
import com.example.turretmod.EradSpec;
import com.example.turretmod.TurretMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public class EradPodRenderer extends EntityRenderer<EradPod> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/erad.png");

    public EradPodRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 2F;
    }

    @Override
    public ResourceLocation getTextureLocation(EradPod pod) {
        return TEXTURE;
    }

    private static void part(String name, PoseStack pose, MultiBufferSource buffers, int light, int alpha) {
        VertexConsumer out = buffers.getBuffer(alpha < 255 ? RenderType.entityTranslucent(TEXTURE)
                : RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose last = pose.last();
        for (EradMesh.Quad q : EradMesh.part(name)) {
            for (int i = 0; i < 4; i++) {
                out.addVertex(last, q.p()[i * 3] / 16F, q.p()[i * 3 + 1] / 16F, q.p()[i * 3 + 2] / 16F)
                        .setColor(255, 255, 255, alpha).setUv(q.uv()[i * 2], q.uv()[i * 2 + 1])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(q.glow() ? 0xF000F0 : light)
                        .setNormal(last, q.nx(), q.ny(), q.nz());
            }
        }
    }

    @Override
    public void render(EradPod pod, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = pod.age() + partial;
        float since = age - EradSpec.FALL;
        int alpha = (int) (255 * EradSpec.visible(age));
        if (alpha <= 8) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-pod.getYRot()));

        pose.pushPose(); // the hull, leaning a little while it is still steering itself down
        if (since < 0) {
            pose.translate(0, 2F, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(EradSpec.tilt(age)));
            pose.translate(0, -2F, 0);
        } else if (since < 12) { // it takes the weight on its legs
            pose.translate(0, -Mth.sin(since / 12F * Mth.PI) * (1F - since / 12F) * 0.3F, 0);
        }
        part("shell", pose, buffers, light, alpha);
        if (since < 0) thruster(pod, age, pose, buffers);
        pose.popPose();

        // the door and the side cover: in place until they blow off, then tumbling, then lying flat
        for (int which = 0; which < 2; which++) {
            float[] at = EradSpec.panel(which, age);
            pose.pushPose();
            pose.translate(at[0] / 16F, at[1] / 16F, at[2] / 16F);
            pose.mulPose(Axis.YP.rotationDegrees(at[4]));
            pose.mulPose(Axis.XP.rotationDegrees(at[3]));
            part(which == 0 ? "door" : "cover", pose, buffers, light, alpha);
            pose.popPose();
        }

        if (since >= 0 && since < 14) { // dust rolling out along the ground, the thruster's blue dying away
            float grow = 1.4F + since * 0.32F;
            pose.pushPose();
            pose.scale(grow, 1F, grow);
            part("ring", pose, buffers, light, (int) (230 * (1F - since / 14F)));
            pose.popPose();
            Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, 3F, 0,
                    66F * (1F - since / 14F), 0, 5, 2, (int) (230 * (1F - since / 14F)));
        }
        pose.popPose();
        super.render(pod, yaw, partial, pose, buffers, light);
    }

    /** The blue-white jet under the pod, long while high and crushed short as the ground comes up. */
    private void thruster(EradPod pod, float age, PoseStack pose, MultiBufferSource buffers) {
        float flicker = 0.9F + Mth.sin(age * 4.3F) * 0.1F;
        float length = Math.min(52F, (float) EradSpec.height(age) * 16F + 8F) * flicker;
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(90F)); // tongues run along +z, so this points them down
            Effects.tongue(pose, buffers, 0, 0, -3F, length, 17F, i * 60F + age * 23F, 1);
            pose.popPose();
        }
        Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, -3F, 0, 54F * flicker, 0, 5, 2, 235);
        Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, 0F, 0, 24F * flicker,
                age * 37F, 2 + (pod.getId() + (int) age & 1), 2, 255);
    }
}
