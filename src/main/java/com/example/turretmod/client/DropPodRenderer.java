package com.example.turretmod.client;

import com.example.turretmod.DropPodBlockEntity;
import com.example.turretmod.TurretMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws the beacon beam, the falling pod, the machine gun inside it and its effects. */
public class DropPodRenderer implements BlockEntityRenderer<DropPodBlockEntity> {
    private static final ResourceLocation HULL = texture("pod_hull");
    private static final ResourceLocation INNER = texture("pod_inner");
    private static final ResourceLocation TRIM = texture("pod_trim");
    private static final ResourceLocation GUN = texture("pod_gun");
    private static final ResourceLocation DARK = texture("dark");
    private static final ResourceLocation STEEL = texture("steel");
    private static final ResourceLocation BRASS = texture("brass");
    private static final ResourceLocation LENS = texture("lens");
    private static final ResourceLocation TRACER = texture("tracer");
    private static final ResourceLocation PLUME = texture("plume");
    private static final ResourceLocation STAR = texture("flash_star");
    private static final int FULL_BRIGHT = 0xF000F0;
    private final TurretRenderer draw; // shares the box drawing

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public DropPodRenderer(BlockEntityRendererProvider.Context context) {
        draw = new TurretRenderer(context);
    }

    private static float part(float time, float from, float to) {
        return Mth.clamp((time - from) / (to - from), 0F, 1F);
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    @Override
    public void render(DropPodBlockEntity pod, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        float age = pod.age() + partial;
        float close = pod.closing() < 0 ? 0F : pod.closing() + partial;
        float die = pod.dying() < 0 ? -1F : pod.dying() + partial;
        int sky = LevelRenderer.getLightColor(pod.getLevel(), pod.getBlockPos().above());

        if (age < DropPodBlockEntity.IMPACT) renderBeam(age, pose, buffers);

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        if (die >= DropPodBlockEntity.BOOM_AT) {
            renderBlast(die - DropPodBlockEntity.BOOM_AT, pose, buffers, overlay);
            pose.popPose();
            return;
        }

        if (age >= DropPodBlockEntity.FALL_START) {
            pose.pushPose();
            if (age < DropPodBlockEntity.IMPACT) {
                pose.translate(0, DropPodBlockEntity.fallHeight(age), 0);
            } else {
                // A short squash and rattle on landing
                float hit = 1F - part(age, DropPodBlockEntity.IMPACT, DropPodBlockEntity.IMPACT + 12);
                pose.scale(1 + 0.12F * hit, 1 - 0.18F * hit, 1 + 0.12F * hit);
            }
            if (die >= 0) pose.translate(Mth.sin(die * 4F) * 0.03F, 0, Mth.cos(die * 5F) * 0.03F);
            float gone = smooth(part(close, 42, DropPodBlockEntity.CLOSE_TICKS));
            if (gone > 0) {
                pose.translate(0, gone * 0.6F, 0);
                pose.mulPose(Axis.YP.rotationDegrees(gone * gone * 720F));
                pose.scale(Math.max(0.02F, 1 - gone), Math.max(0.02F, 1 - gone), Math.max(0.02F, 1 - gone));
            }
            pose.mulPose(Axis.YP.rotationDegrees(pod.facing()));

            float open = smooth(part(age, DropPodBlockEntity.RISE_START, DropPodBlockEntity.RISE_START + 16))
                    * (1F - smooth(part(close, 26, 42)));
            renderPod(open, age, pose, buffers, sky, overlay);
            if (age < DropPodBlockEntity.IMPACT) renderThrust(age, pose, buffers, overlay);
            pose.popPose();
        }

        if (age >= DropPodBlockEntity.RISE_START && close < 34) {
            renderGun(pod, partial, age, close, die, pose, buffers, sky, overlay);
        }
        pose.popPose();

        if (die < 0) renderShots(pod, partial, pose, buffers, sky, overlay);
    }

    /** A red beam from the ground to the sky. The falling pod eats it from the top down. */
    private void renderBeam(float age, PoseStack pose, MultiBufferSource buffers) {
        double grow = part(age, 0, 10);
        double top = Math.min(DropPodBlockEntity.DROP_HEIGHT, DropPodBlockEntity.fallHeight(age)) * grow;
        if (top < 0.05) return;
        float length = (float) top * 16F;
        float pulse = 1F + Mth.sin(age * 0.9F) * 0.18F;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.XP.rotationDegrees(-90)); // the box's length now points up
        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        draw.glowBox(glow, pose.last(), 0.7F * pulse, 0, length, 255, 170, 150, 230);
        draw.glowBox(glow, pose.last(), 1.8F * pulse, 0, length, 255, 40, 25, 130);
        draw.glowBox(glow, pose.last(), 3.6F * pulse, 0, length, 255, 20, 10, 55);
        pose.popPose();
    }

    /** Six petals around a heavy base. Closed they make the capsule, open they become its feet. */
    private void renderPod(float open, float age, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        draw.cube(INNER, -6, 0, -6, 12, 3, 12, pose, buffers, light, overlay);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(45));
        draw.cube(DARK, -6, 0.5F, -6, 12, 2, 12, pose, buffers, light, overlay);
        pose.popPose();
        for (int i = 0; i < 6; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(i * 60F));
            pose.translate(0, 2F / 16F, 6.6F / 16F); // hinge
            pose.mulPose(Axis.XP.rotationDegrees(open * 92F));
            draw.cube(HULL, -4, 0, 0, 8, 22, 1.6F, pose, buffers, light, overlay);
            draw.cube(TRIM, -3.6F, 15, 1.6F, 7.2F, 2, 0.4F, pose, buffers, light, overlay);
            draw.cube(DARK, -1, 3, 1.6F, 2, 10, 0.8F, pose, buffers, light, overlay);
            draw.cube(TRIM, -3, 12, -0.4F, 6, 2, 0.4F, pose, buffers, light, overlay);
            boolean blink = ((int) age / 6 + i) % 2 == 0;
            draw.cube(blink ? LENS : DARK, -0.7F, 18.5F, 1.6F, 1.4F, 1.4F, 0.5F, pose, buffers,
                    blink ? FULL_BRIGHT : light, overlay);
            // Nose section, leaning in to close the top
            pose.translate(0, 22F / 16F, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-42F * (1F - open)));
            draw.cube(HULL, -3, 0, 0, 6, 6, 1.4F, pose, buffers, light, overlay);
            draw.cube(TRIM, -1.6F, 6, 0, 3.2F, 3, 1.2F, pose, buffers, light, overlay);
            pose.popPose();
        }
    }

    private void renderThrust(float age, PoseStack pose, MultiBufferSource buffers, int overlay) {
        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        float flicker = 1F + Mth.sin(age * 7F) * 0.2F;
        // Braking jets fire upward off the four sides as it comes in
        for (int i = 0; i < 4; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(i * 90F + 30F));
            pose.translate(0, 22F / 16F, 9F / 16F);
            pose.mulPose(Axis.XP.rotationDegrees(-78));
            draw.glowBox(glow, pose.last(), 1.0F, 0, 18 * flicker, 255, 220, 140, 230);
            draw.glowBox(glow, pose.last(), 2.2F, 0, 30 * flicker, 255, 110, 20, 110);
            pose.popPose();
            glow = buffers.getBuffer(RenderType.lightning());
        }
    }

    /** The machine gun: a telescoping post, open yoke, one long jacketed barrel, split shield, drum on top. */
    private void renderGun(DropPodBlockEntity pod, float partial, float age, float close, float die, PoseStack pose,
                           MultiBufferSource buffers, int light, int overlay) {
        float rise = smooth(part(age, DropPodBlockEntity.RISE_START + 8, DropPodBlockEntity.BUILD_START))
                * (1F - smooth(part(close, 14, 34)));
        float build = part(age, DropPodBlockEntity.BUILD_START, DropPodBlockEntity.ACTIVE_START)
                * (1F - part(close, 0, 18));
        float height = 6F + 16F * rise; // the gun's pivot, in pixels

        float yaw = Mth.rotLerp(partial, pod.oldYaw, pod.yaw);
        float pitch = Mth.lerp(partial, pod.oldPitch, pod.pitch);
        if (close > 0) {
            yaw = Mth.rotLerp(smooth(part(close, 0, 14)), yaw, pod.facing());
            pitch *= 1F - part(close, 0, 14);
        }
        float scan = build > 0.8F && build < 1F && close == 0
                ? Mth.sin((build - 0.8F) / 0.2F * (float) (Math.PI * 2)) * 30F : 0F;
        float slump = die < 0 ? 0F : smooth(part(die, 0, DropPodBlockEntity.BOOM_AT));

        // Post
        draw.cube(DARK, -2.5F, 3, -2.5F, 5, Math.max(1, (height - 3) * 0.55F), 5, pose, buffers, light, overlay);
        draw.cube(STEEL, -1.5F, 3, -1.5F, 3, Math.max(1, height - 7), 3, pose, buffers, light, overlay);

        pose.pushPose();
        pose.translate(0, height / 16F, 0);
        pose.mulPose(Axis.YP.rotationDegrees(yaw + scan + slump * 40F));
        draw.cube(GUN, -4.5F, -5, -3, 9, 1.6F, 6, pose, buffers, light, overlay);
        for (int side = -1; side <= 1; side += 2) {
            draw.cube(GUN, side * 3.6F - 0.7F, -4, -1.5F, 1.4F, 5, 3, pose, buffers, light, overlay);
            draw.cube(TRIM, side * 4.3F - 0.4F, -0.9F, -0.9F, 0.8F, 1.8F, 1.8F, pose, buffers, light, overlay);
        }
        pose.mulPose(Axis.XP.rotationDegrees(-pitch + slump * 45F));
        pose.mulPose(Axis.ZP.rotationDegrees(slump * 18F));

        // Receiver and rear grips
        draw.cube(GUN, -2.6F, -2.4F, -7, 5.2F, 4.8F, 11, pose, buffers, light, overlay);
        float rack = build > 0.86F && build < 1F ? Mth.sin((build - 0.86F) / 0.14F * (float) Math.PI) * 2.4F : 0F;
        draw.cube(STEEL, 2.6F, 0.2F, -3 - rack, 1.2F, 1, 2.4F, pose, buffers, light, overlay);
        draw.cube(DARK, -2.2F, -2, -9, 1, 3.6F, 2, pose, buffers, light, overlay);
        draw.cube(DARK, 1.2F, -2, -9, 1, 3.6F, 2, pose, buffers, light, overlay);

        // One long barrel in a ringed cooling jacket
        float extend = smooth(part(build, 0.25F, 0.7F));
        float kick = pod.isFiring() && ((int) age) % 3 == 0 ? 0.9F : 0F;
        float reach = 3F + 14F * extend;
        draw.cube(DARK, -1.3F, -1.3F, 4 - kick, 2.6F, 2.6F, reach, pose, buffers, light, overlay);
        for (int i = 0; i < 4; i++) {
            float z = 4.6F + i * 2.6F * extend;
            draw.cube(STEEL, -1.9F, -1.9F, z - kick, 3.8F, 3.8F, 1, pose, buffers, light, overlay);
        }
        float muzzle = 4 + reach - kick;
        draw.cube(GUN, -1.8F, -1.8F, muzzle, 3.6F, 3.6F, 2.6F, pose, buffers, light, overlay);
        // Coils glow while the gun charges
        if (pod.isCharging() && !pod.isFiring()) {
            draw.cube(TRIM, -2.1F, -0.4F, 5, 4.2F, 0.8F, 9, pose, buffers, FULL_BRIGHT, overlay);
        }

        // Split shield plates swing out from the sides
        float shield = smooth(part(build, 0F, 0.4F));
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * 2.6F / 16F, 0, 3.4F / 16F);
            pose.mulPose(Axis.YP.rotationDegrees(side * (95F * (1F - shield) - 14F)));
            float x = side > 0 ? 0 : -6;
            draw.cube(HULL, x, -4, 0, 6, 9, 1, pose, buffers, light, overlay);
            draw.cube(TRIM, x, 3.6F, 1, 6, 1, 0.3F, pose, buffers, light, overlay);
            pose.popPose();
        }

        // Drum magazine drops onto the top
        if (build > 0.55F) {
            float drop = (1F - smooth(part(build, 0.55F, 0.8F))) * 7F;
            pose.pushPose();
            pose.translate(0, (4.6F + drop) / 16F, -2F / 16F);
            for (int turn = 0; turn < 2; turn++) {
                pose.pushPose();
                pose.mulPose(Axis.ZP.rotationDegrees(turn * 45F));
                draw.cube(GUN, -2.4F, -2.4F, -2, 4.8F, 4.8F, 4 - turn * 0.2F, pose, buffers, light, overlay);
                pose.popPose();
            }
            draw.cube(TRIM, -0.8F, -0.8F, 2, 1.6F, 1.6F, 0.5F, pose, buffers, light, overlay);
            pose.popPose();
        }
        // Sensor eye on a stalk
        if (build > 0.75F) {
            draw.cube(DARK, -4, 1.6F, -3, 1.4F, 2.2F, 2.4F, pose, buffers, light, overlay);
            draw.cube(LENS, -3.8F, 2.2F, -0.6F, 1, 1, 0.4F, pose, buffers, FULL_BRIGHT, overlay);
        }

        if (pod.isFiring() && ((int) age) % 3 != 2) {
            float z = muzzle + 2.6F;
            float size = 0.85F + Mth.sin(age * 13F) * 0.15F;
            pose.pushPose();
            pose.translate(0, 0, z / 16F);
            pose.scale(size, size, size);
            draw.cube(PLUME, -4, 0, 0, 8, 0, 12, pose, buffers, FULL_BRIGHT, overlay);
            pose.mulPose(Axis.ZP.rotationDegrees(90));
            draw.cube(PLUME, -4, 0, 0, 8, 0, 12, pose, buffers, FULL_BRIGHT, overlay);
            draw.cube(STAR, -5, -5, 0.5F, 10, 10, 0.02F, pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    private void renderShots(DropPodBlockEntity pod, float partial, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        pose.pushPose();
        pose.translate(0.5, DropPodBlockEntity.PIVOT_HEIGHT, 0.5);
        for (DropPodBlockEntity.Casing c : pod.casings) {
            Vec3 at = c.oldPos.lerp(c.pos, partial);
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(Axis.YP.rotationDegrees(c.velocity.hashCode() % 360));
            draw.cube(BRASS, -0.4F, -0.4F, -1, 0.8F, 0.8F, 2, pose, buffers, light, overlay);
            pose.popPose();
        }
        for (DropPodBlockEntity.Tracer t : pod.tracers) {
            double head = Mth.lerp(partial, t.oldTravelled, t.travelled);
            if (head >= t.length) continue;
            Vec3 d = t.direction;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
            float z = (float) head * 16F;
            draw.cube(TRACER, -0.25F, -0.25F, z, 0.5F, 0.5F, 5, pose, buffers, FULL_BRIGHT, overlay);
            VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
            draw.glowBox(glow, pose.last(), 0.55F, z - 0.5F, 6, 255, 190, 40, 140);
            draw.glowBox(glow, pose.last(), 1.1F, z - 1, 7, 255, 110, 10, 50);
            pose.popPose();
        }
        pose.popPose();
    }

    /** A small blocky blast with flying plates. */
    private void renderBlast(float age, PoseStack pose, MultiBufferSource buffers, int overlay) {
        RandomSource random = RandomSource.create(4217);
        pose.pushPose();
        pose.translate(0, 0.9, 0);
        if (age < 3F) draw.voxel(0, 0, 0, 22 - age * 5, 0xFFFFFFE8, FULL_BRIGHT, pose, buffers, overlay);
        for (int i = 0; i < 34; i++) {
            Vec3 d = TurretRenderer.randomDirection(random);
            double reach = 0.4 + random.nextDouble() * 1.2;
            float size = 3 + random.nextInt(4), life = 8 + random.nextInt(8);
            if (age >= life) continue;
            float t = age / life;
            double out = reach * (1 - (1 - t) * (1 - t));
            int color = t < 0.25F ? 0xFFFFFFD0 : t < 0.5F ? 0xFFFFD83C : t < 0.75F ? 0xFFFF8214 : 0xFF5A5050;
            draw.voxel(d.x * out, d.y * out, d.z * out, size * (1 - t * t), color, FULL_BRIGHT, pose, buffers, overlay);
        }
        for (int i = 0; i < 22; i++) {
            Vec3 d = TurretRenderer.randomDirection(random);
            double speed = 0.12 + random.nextDouble() * 0.18;
            double y = Math.max(-0.85, (Math.abs(d.y) * speed + 0.14) * age - 0.022 * age * age);
            draw.voxel(d.x * speed * age, y, d.z * speed * age, 2.4F * Math.min(1F, (26 - age) / 8F),
                    i % 3 == 0 ? 0xFFD6701E : 0xFF4E5248, 0xC000C0, pose, buffers, overlay);
        }
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(DropPodBlockEntity pod) {
        return new AABB(pod.getBlockPos()).inflate(20).expandTowards(0, 50, 0);
    }

    @Override
    public boolean shouldRenderOffScreen(DropPodBlockEntity pod) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }
}
