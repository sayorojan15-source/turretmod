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

    private static void part(String name, PoseStack pose, MultiBufferSource buffers, int light) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose last = pose.last();
        for (EradMesh.Quad q : EradMesh.part(name)) {
            for (int i = 0; i < 4; i++) {
                out.addVertex(last, q.p()[i * 3] / 16F, q.p()[i * 3 + 1] / 16F, q.p()[i * 3 + 2] / 16F)
                        .setColor(255, 255, 255, 255).setUv(q.uv()[i * 2], q.uv()[i * 2 + 1])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(q.glow() ? 0xF000F0 : light)
                        .setNormal(last, q.nx(), q.ny(), q.nz());
            }
        }
    }

    @Override
    public void render(EradPod pod, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = pod.age() + partial;
        float open = EradSpec.hatch(age);
        float since = age - EradSpec.FALL;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-pod.getYRot()));
        pose.pushPose();
        if (since >= 0 && since < 14) { // the hull squats on its legs, then settles
            float squat = Mth.sin(since / 14F * Mth.PI) * (1F - since / 14F);
            pose.translate(0, -squat * 0.35F, 0);
        }
        part("shell", pose, buffers, light);

        pose.pushPose();
        pose.translate(0, EradMesh.HINGE_Y / 16F, EradMesh.HINGE_Z / 16F);
        pose.mulPose(Axis.XP.rotationDegrees(open * EradMesh.HATCH_SWING));
        part("hatch", pose, buffers, light);
        pose.popPose();

        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(side * EradMesh.FLAP_ANGLE));
            pose.translate(0, EradMesh.FLAP_Y / 16F, EradMesh.FLAP_RADIUS / 16F);
            pose.mulPose(Axis.XP.rotationDegrees(open * 115F));
            part("flap", pose, buffers, light);
            pose.popPose();
        }

        if (since < 0) { // burning its way down
            float flicker = 0.85F + Mth.sin(age * 4.3F) * 0.15F;
            Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, -2F, 0, 52F * flicker,
                    age * 31F, 4, 2, 190);
            for (int i = 0; i < 4; i++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(45F + i * 90F));
                pose.translate(0, 0, 1.5F);
                pose.mulPose(Axis.XP.rotationDegrees(-90F)); // the tongue now points up, streaming behind
                Effects.tongue(pose, buffers, 0, 0, 8F, (34F + Mth.sin(age * 3F + i) * 8F), 12F, age * 40F + i * 45F, 0);
                pose.popPose();
            }
        }
        pose.popPose();

        if (since >= 0 && since < 12) { // shockwave racing outwards along the ground
            float grow = 1F + since * 0.75F;
            pose.pushPose();
            pose.scale(grow, 1F, grow);
            part("ring", pose, buffers, 0xF000F0);
            pose.popPose();
            Effects.sprite(pose, buffers, entityRenderDispatcher.cameraOrientation(), 0, 8F, 0,
                    60F + since * 16F, 0, 4, 2, (int) (220 * (1F - since / 12F)));
        }
        pose.popPose();
        super.render(pod, yaw, partial, pose, buffers, light);
    }
}
