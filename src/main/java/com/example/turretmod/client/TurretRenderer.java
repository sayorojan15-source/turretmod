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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class TurretRenderer implements BlockEntityRenderer<TurretBlockEntity> {
    private static final ResourceLocation BODY = texture("body");
    private static final ResourceLocation BARREL = texture("barrel");
    private static final ResourceLocation STEEL = texture("steel");
    private static final ResourceLocation AMMO_BOX = texture("ammo_box");
    private static final ResourceLocation FLASH = texture("muzzle_flash");
    private static final ResourceLocation TRACER = texture("tracer");
    private static final ResourceLocation BRASS = texture("brass");
    private static final int FULL_BRIGHT = 0xF000F0;

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public TurretRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        renderCasings(turret, partial, pose, buffers, light, overlay);

        Entity target = turret.getTargetEntity();
        if (turret.isFiring() && target != null && turret.getLevel() != null) {
            renderGunfire(turret, target, partial, pose, buffers, overlay);
        }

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

    private void renderGunfire(TurretBlockEntity turret, Entity target, float partial, PoseStack pose,
                               MultiBufferSource buffers, int overlay) {
        Vec3 pivot = Vec3.atLowerCornerOf(turret.getBlockPos()).add(0.5, 0.95, 0.5);
        Vec3 d = target.getPosition(partial).add(0, target.getBbHeight() / 2, 0).subtract(pivot);
        float time = (turret.getLevel().getGameTime() % 1000) + partial;

        pose.pushPose();
        pose.translate(0.5, 0.95, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));

        // Bullets: a white-hot core inside two see-through glowing shells
        float start = 16F;
        float travel = (float) d.length() * 16F - start - 8F;
        if (travel > 0) {
            for (int i = 0; i < 4; i++) {
                float z = start + ((time * 0.4F + i / 4F) % 1F) * travel;
                cube(TRACER, -0.45F, -0.45F, z, 0.9F, 0.9F, 7, pose, buffers, FULL_BRIGHT, overlay);
                VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
                glowBox(glow, pose.last(), 1.1F, z - 1, 9, 255, 190, 40, 150);
                glowBox(glow, pose.last(), 2.2F, z - 2, 11, 255, 110, 10, 70);
            }
        }

        // Muzzle flash: three crossed star shapes that flicker and rotate
        if ((int) time % 2 == 0) {
            pose.mulPose(Axis.ZP.rotationDegrees(time * 73F));
            cube(FLASH, -5, 0, 13, 10, 0.02F, 10, pose, buffers, FULL_BRIGHT, overlay);
            cube(FLASH, 0, -5, 13, 0.02F, 10, 10, pose, buffers, FULL_BRIGHT, overlay);
            cube(FLASH, -4, -4, 15.5F, 8, 8, 0.02F, pose, buffers, FULL_BRIGHT, overlay);
        }
        pose.popPose();
    }

    /** Brass thrown from the right side of the gun. Each casing loops through a short arc. */
    private void renderCasings(TurretBlockEntity turret, float partial, PoseStack pose,
                               MultiBufferSource buffers, int light, int overlay) {
        if (!turret.isFiring() || turret.getLevel() == null) return;
        float time = (turret.getLevel().getGameTime() % 1000) + partial;
        pose.pushPose();
        pose.translate(0.5, 0.95, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(partial, turret.oldYaw, turret.yaw)));
        for (int i = 0; i < 30; i++) {
            float age = (time + i * 0.5F) % 15F; // ticks since this casing left the gun
            float spread = ((i * 7) % 11 - 5) / 5F;
            pose.pushPose();
            pose.translate((-4F - age * (1.0F + 0.2F * spread)) / 16F,
                    (age * 1.6F - age * age * 0.17F) / 16F,
                    (-1F + age * 0.35F * spread) / 16F);
            pose.mulPose(Axis.XP.rotationDegrees(age * 47F + i * 31F));
            pose.mulPose(Axis.ZP.rotationDegrees(age * 29F + i * 53F));
            cube(BRASS, -0.45F, -0.45F, -1.1F, 0.9F, 0.9F, 2.2F, pose, buffers, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    /** An additive box, so overlapping layers brighten like a glow. */
    private void glowBox(VertexConsumer out, PoseStack.Pose p, float half, float z, float length,
                         int r, int g, int b, int a) {
        float n = -half / 16F, h = half / 16F, z0 = z / 16F, z1 = (z + length) / 16F;
        float[][] corners = {
                {h, n, z0}, {n, n, z0}, {n, h, z0}, {h, h, z0},
                {n, n, z1}, {h, n, z1}, {h, h, z1}, {n, h, z1},
                {n, n, z0}, {n, n, z1}, {n, h, z1}, {n, h, z0},
                {h, n, z1}, {h, n, z0}, {h, h, z0}, {h, h, z1},
                {n, n, z0}, {h, n, z0}, {h, n, z1}, {n, n, z1},
                {n, h, z1}, {h, h, z1}, {h, h, z0}, {n, h, z0}};
        for (float[] c : corners) {
            out.addVertex(p, c[0], c[1], c[2]).setColor(r, g, b, a);
        }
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
        return new AABB(turret.getBlockPos()).inflate(29.0); // tracers reach as far as the turret's range
    }

    @Override
    public boolean shouldRenderOffScreen(TurretBlockEntity turret) {
        return true;
    }
}
