package com.example.turretmod.client;

import com.example.turretmod.TurretBlockEntity;
import com.example.turretmod.TurretMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

public class TurretRenderer implements BlockEntityRenderer<TurretBlockEntity> {
    private static final ResourceLocation BODY = texture("body");
    private static final ResourceLocation BARREL = texture("barrel");
    private static final ResourceLocation STEEL = texture("steel");
    private static final ResourceLocation AMMO_BOX = texture("ammo_box");

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public TurretRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        pose.pushPose();
        pose.translate(0.5, 0.95, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(partial, turret.oldYaw, turret.yaw)));
        pose.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial, turret.oldPitch, turret.pitch)));

        // Receiver, motor, sight, ammo box and feed chute (the gun points along +Z)
        cube(BODY, -3, -3, -5, 6, 6, 8, pose, buffers, light, overlay);
        cube(STEEL, -2, -2, -7, 4, 4, 2, pose, buffers, light, overlay);
        cube(BARREL, -0.5F, 3, -3, 1, 2, 4, pose, buffers, light, overlay);
        cube(AMMO_BOX, 4, -5, -4, 4, 6, 6, pose, buffers, light, overlay);
        cube(STEEL, 3, -1, -2, 1.5F, 1.5F, 2, pose, buffers, light, overlay);

        // Six spinning barrels around a spindle
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, turret.oldSpin, turret.spin)));
        cube(BODY, -0.6F, -0.6F, 3, 1.2F, 1.2F, 9, pose, buffers, light, overlay);
        for (int i = 0; i < 6; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees(i * 60F));
            cube(BARREL, -0.6F, 1.4F, 3, 1.2F, 1.2F, 12, pose, buffers, light, overlay);
            cube(STEEL, -1.5F, 0.9F, 6, 3, 2.2F, 1, pose, buffers, light, overlay);
            cube(STEEL, -1.5F, 0.9F, 13, 3, 2.2F, 1, pose, buffers, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    /** Draws a textured box. Units are pixels (1/16 block). */
    private void cube(ResourceLocation texture, float x, float y, float z, float w, float h, float d,
                      PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        PoseStack.Pose p = pose.last();
        float x0 = x / 16F, y0 = y / 16F, z0 = z / 16F;
        float x1 = (x + w) / 16F, y1 = (y + h) / 16F, z1 = (z + d) / 16F;

        face(out, p, light, overlay, 0, 0, -1, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        face(out, p, light, overlay, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        face(out, p, light, overlay, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        face(out, p, light, overlay, 1, 0, 0, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        face(out, p, light, overlay, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        face(out, p, light, overlay, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
    }

    private void face(VertexConsumer out, PoseStack.Pose p, int light, int overlay, float nx, float ny, float nz,
                      float ax, float ay, float az, float bx, float by, float bz,
                      float cx, float cy, float cz, float dx, float dy, float dz) {
        vertex(out, p, light, overlay, nx, ny, nz, ax, ay, az, 0, 1);
        vertex(out, p, light, overlay, nx, ny, nz, bx, by, bz, 1, 1);
        vertex(out, p, light, overlay, nx, ny, nz, cx, cy, cz, 1, 0);
        vertex(out, p, light, overlay, nx, ny, nz, dx, dy, dz, 0, 0);
    }

    private void vertex(VertexConsumer out, PoseStack.Pose p, int light, int overlay, float nx, float ny, float nz,
                        float x, float y, float z, float u, float v) {
        out.addVertex(p, x, y, z).setColor(-1).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(p, nx, ny, nz);
    }

    @Override
    public AABB getRenderBoundingBox(TurretBlockEntity turret) {
        return new AABB(turret.getBlockPos()).inflate(1.0);
    }
}
