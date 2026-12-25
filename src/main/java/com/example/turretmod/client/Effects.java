package com.example.turretmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Full bright sprites from fx.png: muzzle flashes and flames. Positions are in model pixels. */
public final class Effects {
    private static final int FULL_BRIGHT = 0xF000F0;

    private Effects() {}

    /** A square sprite that always faces the camera. col/row pick a 32 pixel cell of the sheet. */
    public static void sprite(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float x, float y, float z,
                              float size, float spin, int col, int row, int alpha) {
        Vector3f at = pose.last().pose().transformPosition(x / 16F, y / 16F, z / 16F, new Vector3f());
        PoseStack flat = new PoseStack();
        flat.translate(at.x, at.y, at.z);
        flat.mulPose(camera);
        flat.mulPose(Axis.ZP.rotationDegrees(spin));
        float h = size / 32F;
        float u0 = col / 8F, v0 = row / 4F, u1 = u0 + 1F / 8F, v1 = v0 + 1F / 4F;
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(UnitModels.FX));
        PoseStack.Pose p = flat.last();
        vertex(out, p, -h, h, 0, u0, v0, alpha);
        vertex(out, p, -h, -h, 0, u0, v1, alpha);
        vertex(out, p, h, -h, 0, u1, v1, alpha);
        vertex(out, p, h, h, 0, u1, v0, alpha);
    }

    /** Two crossed planes running forward (+z) from a muzzle. kind 0 is fire, 1 is plasma. */
    public static void tongue(PoseStack pose, MultiBufferSource buffers, float x, float y, float z,
                              float length, float width, float roll, int kind) {
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(UnitModels.FX));
        PoseStack.Pose p = pose.last();
        float l = length / 16F, h = width / 32F;
        float u0 = kind / 8F, u1 = u0 + 1F / 8F, v0 = 3F / 4F, v1 = v0 + 1F / 8F;
        vertex(out, p, 0, h, 0, u0, v0, 255);
        vertex(out, p, 0, -h, 0, u0, v1, 255);
        vertex(out, p, 0, -h, l, u1, v1, 255);
        vertex(out, p, 0, h, l, u1, v0, 255);
        vertex(out, p, h, 0, 0, u0, v0, 255);
        vertex(out, p, -h, 0, 0, u0, v1, 255);
        vertex(out, p, -h, 0, l, u1, v1, 255);
        vertex(out, p, h, 0, l, u1, v0, 255);
        pose.popPose();
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose p, float x, float y, float z, float u, float v, int a) {
        out.addVertex(p, x, y, z).setColor(255, 255, 255, a).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(p, 0, 1, 0);
    }

    /** A stable pseudo random number from 0 to 1. */
    public static float hash(int n) {
        return Mth.frac(Mth.sin(n * 12.9898F) * 43758.547F);
    }
}
