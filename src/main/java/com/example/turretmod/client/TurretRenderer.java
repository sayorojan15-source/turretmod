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
import net.minecraft.util.RandomSource;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.LevelRenderer;

public class TurretRenderer implements BlockEntityRenderer<TurretBlockEntity> {
    private static final ResourceLocation BODY = texture("body");
    private static final ResourceLocation STEEL = texture("steel");
    private static final ResourceLocation DARK = texture("dark");
    private static final ResourceLocation BARREL = texture("barrel");
    private static final ResourceLocation ARMOR = texture("armor");
    private static final ResourceLocation AMMO_BOX = texture("ammo_box");
    private static final ResourceLocation LENS = texture("lens");
    private static final ResourceLocation WARHEAD = texture("warhead");
    private static final ResourceLocation BRASS = texture("brass");
    private static final ResourceLocation MUZZLE_FLASH = texture("muzzle_flash");
    private static final ResourceLocation TRACER = texture("tracer");
    private static final ResourceLocation FIREBALL = texture("fireball");
    private static final ResourceLocation BLAST_SMOKE = texture("blast_smoke");
    private static final int FULL_BRIGHT = 0xF000F0;

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public TurretRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        float yaw = Mth.rotLerp(partial, turret.oldYaw, turret.yaw);
        float pitch = Mth.lerp(partial, turret.oldPitch, turret.pitch);
        Vec3 pivot = Vec3.atLowerCornerOf(turret.getBlockPos()).add(0.5, 0.95, 0.5);

        pose.pushPose();
        pose.translate(0.5, 0.95, 0.5);
        renderCasings(turret, partial, pose, buffers, light, overlay);
        renderRockets(turret, partial, pivot, pose, buffers, overlay);
        renderTracers(turret, partial, pose, buffers, overlay);
        renderBlasts(turret, partial, pivot, pose, buffers, overlay);

        // Turntable and mount: turns left and right only
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        cube(STEEL, -4, -6.6F, -4, 8, 1, 8, pose, buffers, light, overlay);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(45));
        cube(DARK, -3.5F, -6.8F, -3.5F, 7, 1.4F, 7, pose, buffers, light, overlay);
        pose.popPose();
        cube(BODY, -2, -5.6F, -2, 4, 2, 4, pose, buffers, light, overlay);
        boolean rocket = turret.isRocket();
        float arm = rocket ? 2.2F : 3.6F;
        cube(BODY, -arm - 1, -4.6F, -1.5F, arm * 2 + 2, 1.2F, 3, pose, buffers, light, overlay);
        for (int side = -1; side <= 1; side += 2) {
            cube(ARMOR, side * arm - 0.5F, -4, -1.8F, 1, 5, 3.6F, pose, buffers, light, overlay);
            cube(STEEL, side * arm - 0.8F, -0.9F, -0.9F, 1.6F, 1.8F, 1.8F, pose, buffers, light, overlay);
        }

        // The weapon itself also tilts up and down
        pose.mulPose(Axis.XP.rotationDegrees(-pitch));
        if (rocket) {
            renderLauncher(pose, buffers, light, overlay);
        } else {
            renderMinigun(turret, partial, pose, buffers, light, overlay);
        }
        pose.popPose();
    }

    private void renderMinigun(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                               int light, int overlay) {
        // Receiver with top cover, rear drive motor and grips
        cube(BODY, -2.8F, -2.6F, -5, 5.6F, 5.2F, 8, pose, buffers, light, overlay);
        cube(STEEL, -2.2F, 2.6F, -4, 4.4F, 0.7F, 6, pose, buffers, light, overlay);
        cube(DARK, -2, -2, -7.5F, 4, 4, 2.5F, pose, buffers, light, overlay);
        cube(STEEL, -1.4F, -1.4F, -9, 2.8F, 2.8F, 1.5F, pose, buffers, light, overlay);
        cube(DARK, -2.6F, -2.6F, -8.2F, 0.8F, 2, 0.8F, pose, buffers, light, overlay);
        cube(DARK, 1.8F, -2.6F, -8.2F, 0.8F, 2, 0.8F, pose, buffers, light, overlay);
        // Optic with a red lens
        cube(DARK, -0.4F, 3.3F, -2, 0.8F, 0.8F, 2, pose, buffers, light, overlay);
        cube(BODY, -1, 4, -3, 2, 2, 4.5F, pose, buffers, light, overlay);
        cube(LENS, -0.7F, 4.3F, 1.5F, 1.4F, 1.4F, 0.3F, pose, buffers, FULL_BRIGHT, overlay);
        // Ejection port on the right side
        cube(STEEL, -3.3F, -1.2F, -2.5F, 0.6F, 2.4F, 4, pose, buffers, light, overlay);
        cube(DARK, -3.45F, -0.6F, -1.8F, 0.3F, 1.2F, 2.6F, pose, buffers, light, overlay);
        // Ammo box and linked feed chute on the left
        cube(AMMO_BOX, 4.4F, -6, -4.5F, 4, 5, 6, pose, buffers, light, overlay);
        cube(DARK, 4.6F, -1, -4.3F, 3.6F, 0.5F, 5.6F, pose, buffers, light, overlay);
        float[][] chute = {{5.2F, -0.8F}, {4.8F, 0.1F}, {4.1F, 0.7F}, {3.2F, 0.8F}};
        for (float[] link : chute) {
            cube(STEEL, link[0] - 0.5F, link[1], -2, 1.1F, 0.9F, 2.4F, pose, buffers, light, overlay);
            cube(BRASS, link[0] - 0.2F, link[1] + 0.9F, -1.8F, 0.5F, 0.4F, 2, pose, buffers, light, overlay);
        }
        // Front bearing
        cube(STEEL, -2.4F, -2.4F, 3, 4.8F, 4.8F, 1.2F, pose, buffers, light, overlay);

        boolean flash = turret.isFiring() && turret.getLevel() != null && turret.getLevel().getGameTime() % 2 == 0;
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, turret.oldSpin, turret.spin)));
        cube(DARK, -0.7F, -0.7F, 4, 1.4F, 1.4F, 11, pose, buffers, light, overlay);
        for (int i = 0; i < 6; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees(i * 60F));
            cube(BARREL, -0.55F, 1.25F, 4.2F, 1.1F, 1.1F, 13, pose, buffers, light, overlay);
            cube(DARK, -0.7F, 1.1F, 17.2F, 1.4F, 1.4F, 1, pose, buffers, light, overlay);
            for (float z : new float[]{5, 10.5F, 15.5F}) {
                cube(STEEL, -1.3F, 0.7F, z, 2.6F, 2.1F, 0.8F, pose, buffers, light, overlay);
            }
            pose.popPose();
        }
        pose.popPose();

        if (flash) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees((turret.getLevel().getGameTime() % 360) * 73F));
            cube(MUZZLE_FLASH, -5, 0, 16, 10, 0.02F, 10, pose, buffers, FULL_BRIGHT, overlay);
            cube(MUZZLE_FLASH, 0, -5, 16, 0.02F, 10, 10, pose, buffers, FULL_BRIGHT, overlay);
            cube(MUZZLE_FLASH, -4, -4, 18.6F, 8, 8, 0.02F, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }
    }

    private void renderLauncher(PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        // Sensor head in the middle
        cube(BODY, -1.7F, -2, -3, 3.4F, 4, 6, pose, buffers, light, overlay);
        cube(DARK, -1.3F, -1.3F, 3, 2.6F, 2.6F, 0.8F, pose, buffers, light, overlay);
        cube(LENS, -0.8F, -0.8F, 3.8F, 1.6F, 1.6F, 0.3F, pose, buffers, FULL_BRIGHT, overlay);
        // Two pods with four tubes each
        for (int side = -1; side <= 1; side += 2) {
            float x = side < 0 ? -9.4F : 3;
            cube(ARMOR, x, -3.2F, -6, 6.4F, 6.4F, 13, pose, buffers, light, overlay);
            cube(STEEL, x - 0.2F, -3.4F, 6, 6.8F, 6.8F, 1.2F, pose, buffers, light, overlay);
            cube(DARK, x - 0.2F, -3.4F, -6.6F, 6.8F, 6.8F, 0.8F, pose, buffers, light, overlay);
            cube(AMMO_BOX, x + 1.2F, 3.2F, -4, 4, 0.5F, 7, pose, buffers, light, overlay);
            for (int col = 0; col < 2; col++) {
                for (int row = 0; row < 2; row++) {
                    float tx = x + 0.5F + col * 2.9F, ty = -2.7F + row * 2.9F;
                    cube(DARK, tx, ty, 7.2F, 2.5F, 2.5F, 0.3F, pose, buffers, light, overlay);
                    cube(WARHEAD, tx + 0.6F, ty + 0.6F, 7.5F, 1.3F, 1.3F, 0.9F, pose, buffers, light, overlay);
                }
            }
        }
    }

    private void renderCasings(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                               int light, int overlay) {
        for (TurretBlockEntity.Casing c : turret.casings) {
            Vec3 at = c.oldPos.lerp(c.pos, partial);
            float spin = Mth.lerp(partial, c.oldSpin, c.spin);
            float size = c.age > 70 ? Math.max(0.05F, (80 - c.age) / 10F) : 1F; // shrink away at the end
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(Axis.YP.rotationDegrees(spin * 0.7F));
            pose.mulPose(Axis.XP.rotationDegrees(spin));
            pose.scale(size, size, size);
            cube(BRASS, -0.4F, -0.4F, -1, 0.8F, 0.8F, 2, pose, buffers, light, overlay);
            pose.popPose();
        }
    }

    private void renderTracers(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                               int overlay) {
        for (TurretBlockEntity.Tracer t : turret.tracers) {
            double head = 1.1 + Mth.lerp(partial, t.oldTravelled, t.travelled);
            if (head >= t.length) continue;
            Vec3 d = t.direction;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            float z = (float) head * 16F;
            cube(TRACER, -0.35F, -0.35F, z, 0.7F, 0.7F, 6, pose, buffers, FULL_BRIGHT, overlay);
            VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
            glowBox(glow, pose.last(), 0.85F, z - 1, 8, 255, 190, 40, 150);
            glowBox(glow, pose.last(), 1.7F, z - 2, 10, 255, 110, 10, 60);
            pose.popPose();
        }
    }

    private void renderRockets(TurretBlockEntity turret, float partial, Vec3 pivot, PoseStack pose,
                               MultiBufferSource buffers, int overlay) {
        for (TurretBlockEntity.Rocket r : turret.rockets) {
            Vec3 at = r.oldPos.lerp(r.pos, partial);
            Vec3 d = r.velocity;
            int light = LevelRenderer.getLightColor(turret.getLevel(), net.minecraft.core.BlockPos.containing(at));
            pose.pushPose();
            pose.translate(at.x - pivot.x, at.y - pivot.y, at.z - pivot.z);
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            cube(ARMOR, -1.2F, -1.2F, -5, 2.4F, 2.4F, 8, pose, buffers, light, overlay);
            cube(WARHEAD, -1, -1, 3, 2, 2, 2, pose, buffers, light, overlay);
            cube(WARHEAD, -0.5F, -0.5F, 5, 1, 1, 1.2F, pose, buffers, light, overlay);
            cube(STEEL, -2.6F, -0.2F, -5, 5.2F, 0.4F, 2.2F, pose, buffers, light, overlay);
            cube(STEEL, -0.2F, -2.6F, -5, 0.4F, 5.2F, 2.2F, pose, buffers, light, overlay);
            cube(TRACER, -0.8F, -0.8F, -6, 1.6F, 1.6F, 1, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }
    }

    /** Custom explosion: flash, fireball, shockwave ring, sparks and rising smoke. */
    private void renderBlasts(TurretBlockEntity turret, float partial, Vec3 pivot, PoseStack pose,
                              MultiBufferSource buffers, int overlay) {
        for (TurretBlockEntity.Blast blast : turret.blasts) {
            float age = blast.age + partial;
            float life = Math.min(1F, age / TurretBlockEntity.Blast.LIFETIME);
            RandomSource random = RandomSource.create(blast.seed); // same pieces every frame
            pose.pushPose();
            pose.translate(blast.pos.x - pivot.x, blast.pos.y - pivot.y, blast.pos.z - pivot.z);

            // Dark smoke that swells, rises and fades
            for (int i = 0; i < 12; i++) {
                Vec3 d = randomDirection(random);
                float grow = 1 - (1 - life) * (1 - life);
                float alpha = Mth.clamp((age - 3) / 5F, 0, 1) * (1 - life);
                puff(BLAST_SMOKE, d.x * 1.9 * grow, d.y * 0.9 * grow + life * 1.8, d.z * 1.9 * grow,
                        0.5F + grow * 0.8F, (int) (alpha * 230), pose, buffers, 0xA000A0, overlay);
            }
            // Fireball, with a big white-hot flash in the first moments
            float fire = Math.min(1F, age / 14F);
            if (fire < 1F) {
                float grow = 1 - (1 - fire) * (1 - fire) * (1 - fire);
                int alpha = (int) (255 * (1 - fire * fire));
                for (int i = 0; i < 9; i++) {
                    Vec3 d = randomDirection(random);
                    puff(FIREBALL, d.x * 1.5 * grow, d.y * 1.2 * grow, d.z * 1.5 * grow,
                            0.4F + grow * 0.9F, alpha, pose, buffers, FULL_BRIGHT, overlay);
                }
            }
            if (age < 4F) {
                puff(FIREBALL, 0, 0, 0, 2.8F - age * 0.3F, 255, pose, buffers, FULL_BRIGHT, overlay);
            }

            VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
            // Shockwave ring
            if (age < 9F) {
                float outer = 0.4F + age * 0.5F, inner = outer * 0.82F;
                int alpha = (int) (170 * (1 - age / 9F));
                PoseStack.Pose p = pose.last();
                for (int i = 0; i < 32; i++) {
                    float a = i * (float) (Math.PI * 2) / 32, b = (i + 1) * (float) (Math.PI * 2) / 32;
                    float[][] c = {{Mth.cos(a) * inner, Mth.sin(a) * inner}, {Mth.cos(a) * outer, Mth.sin(a) * outer},
                            {Mth.cos(b) * outer, Mth.sin(b) * outer}, {Mth.cos(b) * inner, Mth.sin(b) * inner}};
                    // Drawn in both windings so it shows from above and below.
                    for (int k : new int[]{0, 1, 2, 3, 3, 2, 1, 0}) {
                        glow.addVertex(p, c[k][0], 0, c[k][1]).setColor(255, 190, 90, alpha);
                    }
                }
            }
            // Burning shrapnel
            if (age < 16F) {
                for (int i = 0; i < 26; i++) {
                    Vec3 d = randomDirection(random);
                    double speed = 0.2 + random.nextDouble() * 0.25;
                    double travel = speed * age;
                    pose.pushPose();
                    pose.translate(d.x * travel, d.y * travel - 0.008 * age * age, d.z * travel);
                    pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
                    pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
                    glowBox(glow, pose.last(), 0.45F, -3, 6, 255, 160, 40, (int) (255 * (1 - age / 16F)));
                    pose.popPose();
                }
            }
            pose.popPose();
        }
    }

    private static Vec3 randomDirection(RandomSource random) {
        return new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.3, random.nextDouble() - 0.5).normalize();
    }

    /** A soft sprite that always faces the camera. */
    private void puff(ResourceLocation texture, double x, double y, double z, float radius, int alpha,
                      PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (alpha <= 2) return;
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(texture));
        PoseStack.Pose p = pose.last();
        float[][] corners = {{-1, -1, 0, 1}, {1, -1, 1, 1}, {1, 1, 1, 0}, {-1, 1, 0, 0}};
        for (float[] c : corners) {
            out.addVertex(p, c[0] * radius, c[1] * radius, 0).setColor(255, 255, 255, alpha).setUv(c[2], c[3])
                    .setOverlay(overlay).setLight(light).setNormal(p, 0, 1, 0);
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
        return new AABB(turret.getBlockPos()).inflate(40.0); // rockets and bullets fly this far
    }

    @Override
    public boolean shouldRenderOffScreen(TurretBlockEntity turret) {
        return true;
    }
}
