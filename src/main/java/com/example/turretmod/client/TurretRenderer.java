package com.example.turretmod.client;

import com.example.turretmod.TurretBlockEntity;
import com.example.turretmod.TurretKind;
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
    private static final ResourceLocation COPPER = texture("copper");
    private static final ResourceLocation CERAMIC = texture("ceramic");
    private static final ResourceLocation CAMO = ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/block/camo.png");
    private static final ResourceLocation HAZARD = ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/block/hazard.png");
    private static final int FULL_BRIGHT = 0xF000F0;

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public TurretRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        TurretKind kind = turret.kind();
        float deploy = turret.deployProgress(partial);
        float yaw = Mth.rotLerp(partial, turret.oldYaw, turret.yaw);
        float pitch = Mth.lerp(partial, turret.oldPitch, turret.pitch);
        Vec3 pivot = Vec3.atLowerCornerOf(turret.getBlockPos()).add(0.5, kind == TurretKind.TESLA ? 1.45 : 0.95, 0.5);

        // Effects, positioned relative to the weapon's pivot
        pose.pushPose();
        pose.translate(pivot.x - turret.getBlockPos().getX(), pivot.y - turret.getBlockPos().getY(),
                pivot.z - turret.getBlockPos().getZ());
        renderCasings(turret, partial, pose, buffers, light, overlay);
        renderRockets(turret, partial, pivot, pose, buffers, overlay);
        renderTracers(turret, partial, pose, buffers, overlay);
        renderBlasts(turret, partial, pivot, pose, buffers, overlay);
        renderArcs(turret, partial, pivot, pose, buffers);
        pose.popPose();

        renderBase(deploy, pose, buffers, light, overlay);
        if (kind == TurretKind.TESLA) {
            renderTesla(turret, partial, deploy, pose, buffers, light, overlay);
            return;
        }

        // The column lifts the mount out of the base
        boolean rocket = kind == TurretKind.ROCKET;
        float rise = rocket ? ease(deploy, 0.12F, 0.36F) : bounce(deploy, 0.18F, 0.42F);
        float arms = rocket ? ease(deploy, 0.3F, 0.44F) : bounce(deploy, 0.4F, 0.56F);
        // A quick look left and right once the minigun is assembled
        float scan = !rocket && deploy > 0.78F && deploy < 1F
                ? Mth.sin((deploy - 0.78F) / 0.22F * (float) (Math.PI * 2)) * 28F : 0F;

        pose.pushPose();
        pose.translate(0.5, 0.95 - (1F - rise) * 6.5F / 16F, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(yaw + scan));
        cube(STEEL, -4, -6.6F, -4, 8, 1, 8, pose, buffers, light, overlay);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(45));
        cube(DARK, -3.5F, -6.8F, -3.5F, 7, 1.4F, 7, pose, buffers, light, overlay);
        pose.popPose();
        cube(BODY, -2, -5.6F, -2, 4, 2, 4, pose, buffers, light, overlay);
        float arm = rocket ? 2.2F : 3.6F;
        cube(BODY, -arm - 1, -4.6F, -1.5F, arm * 2 + 2, 1.2F, 3, pose, buffers, light, overlay);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose(); // support arms swing up from flat
            pose.translate(side * arm / 16F, -4F / 16F, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(-side * 90F * (1F - arms)));
            cube(ARMOR, -0.5F, 0, -1.8F, 1, 5, 3.6F, pose, buffers, light, overlay);
            cube(STEEL, -0.8F, 3.1F, -0.9F, 1.6F, 1.8F, 1.8F, pose, buffers, light, overlay);
            pose.popPose();
        }

        if (rocket) {
            if (deploy > 0.3F) {
                pose.mulPose(Axis.XP.rotationDegrees(-pitch));
                renderLauncher(deploy, pose, buffers, light, overlay);
            }
        } else if (deploy > 0.45F) {
            // The gun flips up from pointing at the floor
            float unfold = bounce(deploy, 0.5F, 0.72F);
            pose.mulPose(Axis.XP.rotationDegrees(-pitch + 80F * (1F - unfold)));
            renderMinigun(turret, partial, deploy, pose, buffers, light, overlay);
        }
        pose.popPose();
    }

    /** Smooth 0 to 1 as the animation moves from "from" to "to". */
    private static float ease(float progress, float from, float to) {
        float t = Mth.clamp((progress - from) / (to - from), 0F, 1F);
        return 1F - (1F - t) * (1F - t) * (1F - t);
    }

    /** Like ease, but overshoots a little and settles. */
    private static float bounce(float progress, float from, float to) {
        float t = Mth.clamp((progress - from) / (to - from), 0F, 1F) - 1F;
        return 1F + 2.7F * t * t * t + 1.7F * t * t;
    }

    /** The platform. Its feet slide out from the middle. Units are pixels above the floor. */
    private void renderBase(float deploy, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float spread = bounce(deploy, 0F, 0.2F);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                float cx = x * (2F + 4F * spread), cz = z * (2F + 4F * spread);
                cube(BODY, cx - 2, 0, cz - 2, 4, 2, 4, pose, buffers, light, overlay);
                cube(STEEL, cx - 1, 2, cz - 1, 2, 0.6F, 2, pose, buffers, light, overlay);
            }
        }
        cube(CAMO, -6, 1, -6, 12, 3, 12, pose, buffers, light, overlay);
        cube(HAZARD, -6.2F, 4, -6.2F, 12.4F, 1, 12.4F, pose, buffers, light, overlay);
        cube(CAMO, -5, 5, -5, 10, 2, 10, pose, buffers, light, overlay);
        cube(BODY, -4, 7, -4, 8, 1, 8, pose, buffers, light, overlay);
        cube(STEEL, -2, 8, -2, 4, 2, 4, pose, buffers, light, overlay);
        pose.popPose();
    }

    private void renderMinigun(TurretBlockEntity turret, float partial, float deploy, PoseStack pose,
                               MultiBufferSource buffers, int light, int overlay) {
        // Receiver with top cover, rear drive motor and grips
        cube(BODY, -2.8F, -2.6F, -5, 5.6F, 5.2F, 8, pose, buffers, light, overlay);
        cube(STEEL, -2.2F, 2.6F, -4, 4.4F, 0.7F, 6, pose, buffers, light, overlay);
        cube(DARK, -2, -2, -7.5F, 4, 4, 2.5F, pose, buffers, light, overlay);
        cube(STEEL, -1.4F, -1.4F, -9, 2.8F, 2.8F, 1.5F, pose, buffers, light, overlay);
        cube(DARK, -2.6F, -2.6F, -8.2F, 0.8F, 2, 0.8F, pose, buffers, light, overlay);
        cube(DARK, 1.8F, -2.6F, -8.2F, 0.8F, 2, 0.8F, pose, buffers, light, overlay);
        // Optic pops up last
        if (deploy > 0.7F) {
            float up = (1F - bounce(deploy, 0.7F, 0.85F)) * -2.5F;
            cube(DARK, -0.4F, 3.3F + up, -2, 0.8F, 0.8F, 2, pose, buffers, light, overlay);
            cube(BODY, -1, 4 + up, -3, 2, 2, 4.5F, pose, buffers, light, overlay);
            cube(LENS, -0.7F, 4.3F + up, 1.5F, 1.4F, 1.4F, 0.3F, pose, buffers, FULL_BRIGHT, overlay);
        }
        // Ejection port
        cube(STEEL, -3.3F, -1.2F, -2.5F, 0.6F, 2.4F, 4, pose, buffers, light, overlay);
        cube(DARK, -3.45F, -0.6F, -1.8F, 0.3F, 1.2F, 2.6F, pose, buffers, light, overlay);
        // Ammo box swings in from the side, then the feed belt connects
        if (deploy > 0.66F) {
            float in = (1F - bounce(deploy, 0.66F, 0.82F)) * 7F;
            cube(AMMO_BOX, 4.4F + in, -6, -4.5F, 4, 5, 6, pose, buffers, light, overlay);
            cube(DARK, 4.6F + in, -1, -4.3F, 3.6F, 0.5F, 5.6F, pose, buffers, light, overlay);
        }
        if (deploy > 0.8F) {
            float[][] chute = {{5.2F, -0.8F}, {4.8F, 0.1F}, {4.1F, 0.7F}, {3.2F, 0.8F}};
            for (float[] link : chute) {
                cube(STEEL, link[0] - 0.5F, link[1], -2, 1.1F, 0.9F, 2.4F, pose, buffers, light, overlay);
                cube(BRASS, link[0] - 0.2F, link[1] + 0.9F, -1.8F, 0.5F, 0.4F, 2, pose, buffers, light, overlay);
            }
        }
        cube(STEEL, -2.4F, -2.4F, 3, 4.8F, 4.8F, 1.2F, pose, buffers, light, overlay);

        boolean flash = turret.isFiring() && turret.getLevel() != null && turret.getLevel().getGameTime() % 2 == 0;
        float extend = bounce(deploy, 0.6F, 0.78F);
        float testSpin = ease(deploy, 0.76F, 1F) * 720F; // barrel check
        pose.pushPose();
        pose.translate(0, 0, -(1F - extend) * 10F / 16F); // barrels slide out of the receiver
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, turret.oldSpin, turret.spin) + testSpin));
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

    private void renderLauncher(float deploy, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        // Sensor head rises out of the mount
        float head = (1F - ease(deploy, 0.3F, 0.46F)) * -4F;
        cube(BODY, -1.7F, -2 + head, -3, 3.4F, 4, 6, pose, buffers, light, overlay);
        cube(DARK, -1.3F, -1.3F + head, 3, 2.6F, 2.6F, 0.8F, pose, buffers, light, overlay);
        if (deploy > 0.9F) {
            cube(LENS, -0.8F, -0.8F, 3.8F, 1.6F, 1.6F, 0.3F, pose, buffers, FULL_BRIGHT, overlay);
        }
        if (deploy <= 0.4F) return;

        // Pods start upright against the head, slide apart, then tip down level
        float apart = ease(deploy, 0.46F, 0.62F);
        float tip = bounce(deploy, 0.62F, 0.8F);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(-side * (1F - apart) * 3F / 16F, 0, 0);
            pose.translate(side * 6.2F / 16F, 0, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-90F * (1F - tip)));
            float x = -3.2F;
            cube(ARMOR, x, -3.2F, -6, 6.4F, 6.4F, 13, pose, buffers, light, overlay);
            cube(STEEL, x - 0.2F, -3.4F, 6, 6.8F, 6.8F, 1.2F, pose, buffers, light, overlay);
            cube(DARK, x - 0.2F, -3.4F, -6.6F, 6.8F, 6.8F, 0.8F, pose, buffers, light, overlay);
            cube(AMMO_BOX, x + 1.2F, 3.2F, -4, 4, 0.5F, 7, pose, buffers, light, overlay);
            for (int col = 0; col < 2; col++) {
                for (int row = 0; row < 2; row++) {
                    float tx = x + 0.5F + col * 2.9F, ty = -2.7F + row * 2.9F;
                    cube(DARK, tx, ty, 7.2F, 2.5F, 2.5F, 0.3F, pose, buffers, light, overlay);
                    // Rockets load into the tubes one column at a time
                    if (deploy > 0.78F + col * 0.05F + row * 0.025F) {
                        cube(WARHEAD, tx + 0.6F, ty + 0.6F, 7.5F, 1.3F, 1.3F, 0.9F, pose, buffers, light, overlay);
                    }
                }
            }
            pose.popPose();
        }
    }

    /** A box plus a copy turned 45 degrees, which reads as round. */
    private void disc(ResourceLocation texture, float half, float y, float height, PoseStack pose,
                      MultiBufferSource buffers, int light, int overlay) {
        cube(texture, -half, y, -half, half * 2, height, half * 2, pose, buffers, light, overlay);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(45));
        cube(texture, -half, y + 0.02F, -half, half * 2, height - 0.04F, half * 2, pose, buffers, light, overlay);
        pose.popPose();
    }

    private void renderTesla(TurretBlockEntity turret, float partial, float deploy, PoseStack pose,
                             MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        float core = ease(deploy, 0.08F, 0.25F);
        disc(CERAMIC, 1.5F, 10, 10 * core + 0.1F, pose, buffers, light, overlay);

        // Copper windings drop onto the core one at a time
        for (int i = 0; i < 5; i++) {
            float start = 0.08F + i * 0.085F;
            if (deploy <= start) continue;
            float fall = (1F - bounce(deploy, start, start + 0.14F)) * 12F;
            disc(COPPER, 3.4F - i * 0.25F, 10.6F + i * 2F + fall, 1.1F, pose, buffers, light, overlay);
        }
        // Side rods rise from the deck
        float rods = bounce(deploy, 0.5F, 0.68F);
        for (int i = 0; i < 4; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(i * 90F + 45F));
            cube(STEEL, -0.4F, 7, 6, 0.8F, 8 * rods + 0.1F, 0.8F, pose, buffers, light, overlay);
            disc(COPPER, 0.1F, 7, 0.2F, pose, buffers, light, overlay);
            cube(COPPER, -0.8F, 7 + 8 * rods, 5.6F, 1.6F, 1.6F, 1.6F, pose, buffers, light, overlay);
            pose.popPose();
        }
        // The orb lowers into place
        if (deploy > 0.55F) {
            float drop = (1F - bounce(deploy, 0.55F, 0.76F)) * 14F;
            disc(COPPER, 3.6F, 22 + drop, 2, pose, buffers, light, overlay);
            disc(STEEL, 2.6F, 20.8F + drop, 4.4F, pose, buffers, light, overlay);
            disc(COPPER, 1.6F, 25.2F + drop, 0.8F, pose, buffers, light, overlay);
        }
        pose.popPose();

        // Idle crackle, heavier while charging
        boolean charging = turret.getTargetEntity() != null;
        if (deploy < 0.8F || turret.getLevel() == null) return;
        long time = turret.getLevel().getGameTime();
        boolean setup = deploy < 1F;
        if (!setup && !charging && (time / 4) % 7 != 0) return;
        RandomSource random = RandomSource.create(time / 2 * 341L + turret.getBlockPos().asLong());
        Vec3 top = new Vec3(0.5, 1.45, 0.5);
        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        for (int i = 0; i < (charging || setup ? 5 : 1); i++) {
            Vec3 end = top.add(randomDirection(random).scale(0.45 + random.nextDouble() * 0.3));
            bolt(glow, pose, top, end, random, 0.6F);
        }
    }

    /** A jagged glowing line from one point to another. */
    private void bolt(VertexConsumer glow, PoseStack pose, Vec3 from, Vec3 to, RandomSource random, float width) {
        int steps = Math.max(3, (int) (from.distanceTo(to) * 4));
        double jitter = Math.min(0.28, from.distanceTo(to) * 0.12);
        Vec3 last = from;
        for (int i = 1; i <= steps; i++) {
            Vec3 point = from.lerp(to, i / (double) steps);
            if (i < steps) point = point.add(randomDirection(random).scale(random.nextDouble() * jitter));
            Vec3 d = point.subtract(last);
            float length = (float) d.length() * 16F;
            pose.pushPose();
            pose.translate(last.x, last.y, last.z);
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            glowBox(glow, pose.last(), 0.22F * width, 0, length, 235, 250, 255, 255);
            glowBox(glow, pose.last(), 0.8F * width, 0, length, 80, 160, 255, 90);
            pose.popPose();
            last = point;
        }
    }

    private void renderArcs(TurretBlockEntity turret, float partial, Vec3 pivot, PoseStack pose,
                            MultiBufferSource buffers) {
        for (TurretBlockEntity.Arc arc : turret.arcs) {
            RandomSource random = RandomSource.create(arc.seed + arc.age / 2); // reshapes as it fades
            VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
            float width = 1.3F * (1F - (arc.age + partial) / (TurretBlockEntity.Arc.LIFETIME + 1F));
            for (int i = 1; i < arc.points.size(); i++) {
                Vec3 from = arc.points.get(i - 1).subtract(pivot), to = arc.points.get(i).subtract(pivot);
                bolt(glow, pose, from, to, random, width);
                bolt(glow, pose, from, to, random, width * 0.5F);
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
