package com.example.turretmod.client;

import com.example.turretmod.AlphaAnim;
import com.example.turretmod.AlphaMesh;
import com.example.turretmod.AlphaPredator;
import com.example.turretmod.AlphaRig;
import com.example.turretmod.AlphaSpec;
import com.example.turretmod.TurretMod;
import com.example.turretmod.WarFx;
import com.example.turretmod.WarRig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/** Draws Alpha Predator from its rig, with the warp, beams, flames, shockwaves and jets. */
public class AlphaRenderer extends EntityRenderer<AlphaPredator> {
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/alpha_predator.png");

    public AlphaRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 2.6F;
    }

    @Override
    public ResourceLocation getTextureLocation(AlphaPredator alpha) {
        return TEXTURE;
    }

    static void part(String name, float[] m, PoseStack.Pose last, VertexConsumer out, int light, int overlay) {
        for (AlphaMesh.Quad q : AlphaMesh.part(name)) {
            float nx = m[0] * q.nx() + m[1] * q.ny() + m[2] * q.nz();
            float ny = m[4] * q.nx() + m[5] * q.ny() + m[6] * q.nz();
            float nz = m[8] * q.nx() + m[9] * q.ny() + m[10] * q.nz();
            float length = Math.max(1e-4F, Mth.sqrt(nx * nx + ny * ny + nz * nz)); // the model is scaled up
            for (int i = 0; i < 4; i++) {
                float x = q.p()[i * 3], y = q.p()[i * 3 + 1], z = q.p()[i * 3 + 2];
                out.addVertex(last, (m[0] * x + m[1] * y + m[2] * z + m[3]) / 16F,
                                (m[4] * x + m[5] * y + m[6] * z + m[7]) / 16F,
                                (m[8] * x + m[9] * y + m[10] * z + m[11]) / 16F)
                        .setColor(255, 255, 255, 255).setUv(q.uv()[i * 2], q.uv()[i * 2 + 1]).setOverlay(overlay)
                        .setLight(q.glow() ? 0xF000F0 : light).setNormal(last, nx / length, ny / length, nz / length);
            }
        }
    }

    @Override
    public void render(AlphaPredator alpha, float entityYaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        float age = alpha.age() + partial;
        if (age < AlphaSpec.APPEAR) {
            warp(age, pose, buffers, camera);
            return;
        }
        float body = Mth.rotLerp(partial, alpha.yBodyRotO, alpha.yBodyRot);
        AlphaRig.Pose p = AlphaAnim.blend(alpha.anim.old, alpha.anim.now, partial);
        boolean dying = alpha.deathTime > 0;
        int action = dying ? AlphaSpec.NONE : alpha.action();
        float t = alpha.actionAge(partial), since = age - AlphaSpec.APPEAR;

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body));
        boolean coreGone = alpha.crushed() && (action != AlphaSpec.CRUSH || t >= AlphaSpec.CRUSH_BOOM);
        List<AlphaRig.Placed> parts = AlphaRig.build(p, coreGone);
        if (dying) {
            parts = AlphaRig.scatter(parts, WarRig.ramp(alpha.deathTime + partial, AlphaRig.COLLAPSE, AlphaRig.COLLAPSE + 13));
        }
        pose.pushPose();
        if (since < 8) { // drawn out thin as it tears through, then snaps to shape
            float k = WarRig.ramp(since, 0, 8);
            pose.scale(0.2F + 0.8F * k, 2.4F - 1.4F * k, 0.2F + 0.8F * k);
        }
        int overlay = dying ? OverlayTexture.NO_OVERLAY : LivingEntityRenderer.getOverlayCoords(alpha, 0F);
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        for (AlphaRig.Placed placed : parts) part(placed.part(), placed.m(), pose.last(), out, light, overlay);
        pose.popPose();

        if (since < 30) {
            float left = 1F - since / 30F;
            shockwave(pose, buffers, 0, 0.15F, 0, 1F + since * 0.6F, left, false, 255, 60, 40);
            shockwave(pose, buffers, 0, 3.5F, 0, 1F + since * 0.35F, left, true, 255, 200, 160);
            column(pose, buffers, 1.6F * left, 14F, 255, 90, 60, (int) (150 * left));
        }
        if (!dying) effects(alpha, p, action, t, partial, body, pose, buffers, camera);
        pose.popPose();
        super.render(alpha, entityYaw, partial, pose, buffers, light);
    }

    private void effects(AlphaPredator alpha, AlphaRig.Pose p, int action, float t, float partial, float body,
                         PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        float time = alpha.tickCount + partial;
        PoseStack.Pose last = pose.last();
        // the eyes always burn, brighter before and during the beams
        float flare = action == AlphaSpec.BEAM || action == AlphaSpec.SWEEP ? WarRig.ramp(t, 0, 8) : 0F;
        for (int side = 0; side < 2; side++) {
            float[] eye = AlphaRig.eye(p, side);
            glow(pose, buffers, camera, blocks(eye), 0.16F + 0.5F * flare + 0.03F * Mth.sin(time * 0.4F), 255, 40, 30);
        }
        if (action == AlphaSpec.BEAM && t >= AlphaSpec.BEAM_FROM && t < AlphaSpec.BEAM_FROM + AlphaSpec.BEAM_PULSES * AlphaSpec.BEAM_EVERY) {
            float[] to = blocks(local(alpha.aim(), body));
            float wide = 1F + 0.18F * Mth.sin(time * 3F);
            for (int side = 0; side < 2; side++) beam(pose, buffers, blocks(AlphaRig.eye(p, side)), to, 0.2F * wide);
            glow(pose, buffers, camera, to, 1.4F * wide, 255, 120, 30);
        } else if (action == AlphaSpec.SWEEP && t >= AlphaSpec.SWEEP_FROM && t <= AlphaSpec.SWEEP_TO) {
            float a = AlphaSpec.sweepAngle(t) * Mth.DEG_TO_RAD;
            float reach = 22F - 8F * WarRig.ramp(t, AlphaSpec.SWEEP_FROM, AlphaSpec.SWEEP_TO);
            float[] to = {Mth.sin(a) * reach, 0.15F, Mth.cos(a) * reach};
            for (int side = 0; side < 2; side++) beam(pose, buffers, blocks(AlphaRig.eye(p, side)), to, 0.14F);
            glow(pose, buffers, camera, to, 1.2F, 255, 110, 30);
            // the burning line it has already drawn
            WarFx.arc(sink(buffers, last), 0.08F, reach - 1.2F, reach + 0.4F, Mth.HALF_PI - AlphaSpec.SWEEP_ARC * Mth.DEG_TO_RAD,
                    Mth.HALF_PI - a, 20, WarFx.ORANGE, 150);
        } else if (action == AlphaSpec.ROCKETS) {
            for (int i = 0; i < AlphaSpec.ROCKET_COUNT; i++) {
                float since = t - (AlphaSpec.ROCKET_FIRST + i * AlphaSpec.ROCKET_GAP);
                if (since < 0 || since >= 4) continue;
                float[] m = AlphaRig.tube(p, i);
                Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] + 4F, 34F - since * 6F, i * 67F, 0, 2, 240);
                Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] - 76F, 26F, i * 31F, 1, 2, 220); // back blast
            }
        } else if (action == AlphaSpec.SLAM) {
            float since = t - AlphaSpec.SLAM_BOOM;
            float[] m = blocks(AlphaRig.muzzle(p));
            if (t >= AlphaSpec.SLAM_PLANT && since < 0) { // building under the muzzle
                float k = (t - AlphaSpec.SLAM_PLANT) / (float) (AlphaSpec.SLAM_BOOM - AlphaSpec.SLAM_PLANT);
                glow(pose, buffers, camera, new float[]{m[0], 0.4F, m[2]}, 0.4F + 2.2F * k, 255, 130, 30);
            }
            if (since >= 0) {
                AlphaRig.Pose planted = new AlphaRig.Pose();
                AlphaRig.act(planted, AlphaSpec.SLAM, AlphaSpec.SLAM_PLANT + 4);
                float[] at = blocks(AlphaRig.muzzle(planted));
                pose.pushPose();
                pose.translate(at[0], 0, at[2]);
                WarFx.cracks(sink(buffers, pose.last()), since, AlphaSpec.SLAM_RADIUS, 60F, 53);
                if (since < 20) {
                    float left = 1F - since / 20F;
                    shockwave(pose, buffers, 0, 0.15F, 0, 1F + since * 0.6F, left, false, 255, 130, 40);
                    shockwave(pose, buffers, 0, 0.4F, 0, 0.5F + since * 0.45F, left, false, 255, 240, 200);
                    column(pose, buffers, 1F + since * 0.18F, 7F * left + 1F, 255, 150, 50, (int) (170 * left));
                    glow(pose, buffers, camera, new float[]{0, 1.5F, 0}, 6F * left, 255, 150, 40);
                }
                pose.popPose();
            }
        } else if (action == AlphaSpec.CHEST) {
            float since = t - AlphaSpec.CHEST_BOOM;
            if (since >= 0 && since < 22) {
                float left = 1F - since / 22F;
                float out = AlphaSpec.CHEST_RADIUS * (float) Math.sqrt(since / 22F);
                shockwave(pose, buffers, 0, 0.3F, 0, 1.5F + out, left, false, 255, 230, 210);
                shockwave(pose, buffers, 0, 1.6F, 0, 1F + out * 0.85F, left, false, 255, 110, 70);
                shockwave(pose, buffers, 0, 3.6F, 2.2F, 0.5F + since * 0.35F, left, true, 255, 255, 255);
            }
        } else if (action == AlphaSpec.FLAME && t >= AlphaSpec.FLAME_FROM && t < AlphaSpec.FLAME_TO) {
            flame(p, t, time, pose, buffers, camera);
        } else if (action == AlphaSpec.THRUST && t >= 14 && t <= AlphaSpec.THRUST_LAND + 3) {
            float power = t < AlphaSpec.THRUST_LIFT ? (t - 14F) / 7F : 1F;
            for (AlphaRig.Placed placed : AlphaRig.build(p, true)) {
                if (!placed.part().equals("foot")) continue;
                float[] jet = WarRig.apply(placed.m(), 0, -9F, -18F);
                pose.pushPose();
                pose.translate(jet[0] / 16F, jet[1] / 16F, jet[2] / 16F);
                pose.mulPose(Axis.XP.rotationDegrees(70F)); // down and a little back
                float length = (44F + Mth.sin(time * 2.3F) * 9F) * power;
                Effects.tongue(pose, buffers, 0, 0, 0, length, 16F * power, time * 37F, 0);
                Effects.tongue(pose, buffers, 0, 0, 0, length * 0.55F, 8F * power, time * 71F, 0);
                pose.popPose();
                glow(pose, buffers, camera, blocks(jet), 0.9F * power, 255, 190, 90);
            }
        } else if (action == AlphaSpec.CRUSH) {
            crush(p, t, time, pose, buffers, camera);
        } else if (action == AlphaSpec.NUKE && t >= 6 && t < AlphaSpec.NUKE_THROW) {
            float[] hand = blocks(AlphaRig.leftHand(p, 17F));
            pose.pushPose();
            pose.translate(hand[0], hand[1], hand[2]);
            pose.mulPose(Axis.XP.rotationDegrees(-25F));
            float size = 1.6F * WarRig.ramp(t, 6, 14);
            pose.scale(size, size, size);
            part("nuke", WarRig.identity(), pose.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
            glow(pose, buffers, camera, hand, 1F + 0.3F * Mth.sin(time), 255, 30, 20);
        }
    }

    /** Light gathering in the crushed core, then the burst out of its fist and the glow of its return. */
    private static void crush(AlphaRig.Pose p, float t, float time, PoseStack pose, MultiBufferSource buffers,
                              Quaternionf camera) {
        float[] hand = blocks(AlphaRig.leftHand(p, 14F));
        float since = t - AlphaSpec.CRUSH_BOOM;
        WarFx.Sink bolts = sink(buffers, pose.last());
        if (t >= 118 && since < 0) {
            float k = (t - 118F) / (AlphaSpec.CRUSH_BOOM - 118F);
            glow(pose, buffers, camera, hand, 0.5F + 1.8F * k + 0.2F * Mth.sin(time * 4F), 255, 80, 30);
            for (int i = 0; i < 3 + (int) (k * 5); i++) {
                float a = Effects.hash((int) (time * 0.7F) * 7 + i) * Mth.TWO_PI, up = Effects.hash((int) time + i * 13) - 0.4F;
                float[] end = {hand[0] + Mth.cos(a) * 2.2F * k, hand[1] + up * 3F * k, hand[2] + Mth.sin(a) * 2.2F * k};
                WarFx.bolt(bolts, hand, end, time, i * 37, 0.35F, 0.04F, WarFx.ORANGE, 230);
            }
        }
        if (since >= 0 && since < 24) {
            float left = 1F - since / 24F;
            glow(pose, buffers, camera, hand, 8F * left, 255, 140, 40);
            for (int i = 0; i < 14; i++) {
                float a = i * 2.4F, up = Effects.hash(i * 11) - 0.3F, out = 0.3F + since * 0.28F;
                Effects.sprite(pose, buffers, camera, (hand[0] + Mth.cos(a) * out) * 16F, (hand[1] + up * out) * 16F,
                        (hand[2] + Mth.sin(a) * out) * 16F, 46F * left, i * 40F + time * 6F, i & 1, 2, (int) (255 * left));
            }
            shockwave(pose, buffers, 0, 0.2F, 0, 1F + since * 0.5F, left, false, 255, 90, 40);
            shockwave(pose, buffers, hand[0], hand[1], hand[2], 0.5F + since * 0.45F, left, true, 255, 230, 190);
        }
        if (since >= 24) column(pose, buffers, 2.4F + 0.2F * Mth.sin(time), 9F, 255, 30, 20, (int) (60 * (1F - (since - 24) / 75F)));
    }

    /** Overlapping tongues of fire from the spinning hand, following the sweep. */
    private static void flame(AlphaRig.Pose p, float t, float time, PoseStack pose, MultiBufferSource buffers,
                              Quaternionf camera) {
        float[] from = AlphaRig.leftHand(p, 22F);
        float grow = Math.min(1F, (t - AlphaSpec.FLAME_FROM) / 4F);
        pose.pushPose();
        pose.translate(from[0] / 16F, from[1] / 16F, from[2] / 16F);
        pose.mulPose(Axis.YP.rotationDegrees(AlphaSpec.flameAngle(t)));
        pose.mulPose(Axis.XP.rotationDegrees(14F));
        float reach = AlphaSpec.FLAME_RANGE * 13F * grow;
        for (int i = 0; i < 6; i++) {
            Effects.tongue(pose, buffers, 0, 0, reach * i * 0.14F, reach * 0.4F, 16F + i * 13F, time * (31F + i * 13F), 0);
        }
        for (int i = 0; i < 32; i++) {
            float at = Mth.frac(i / 32F + time * 0.09F), spread = at * 30F;
            Effects.sprite(pose, buffers, camera, (Effects.hash(i * 7) - 0.5F) * spread, (Effects.hash(i * 13) - 0.5F) * spread,
                    at * reach, 12F + at * 48F, i * 51F + time * 9F, i & 1, 2, (int) (235 * (1F - at * 0.6F)));
        }
        Effects.sprite(pose, buffers, camera, 0, 0, 2F, 22F, time * 40F, 0, 2, 255);
        pose.popPose();
    }

    /** The space folding before it arrives: rings closing in, a tear standing upright, bolts across it. */
    private static void warp(float age, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        float k = age / AlphaSpec.APPEAR, grow = k * k;
        for (int i = 0; i < 4; i++) { // rings pulled inwards, faster and faster
            float at = 1F - Mth.frac(age * (0.012F + 0.02F * k) + i * 0.25F);
            shockwave(pose, buffers, 0, 0.15F + i * 0.02F, 0, 1F + at * 10F, (1F - at) * (0.3F + k), false, 190, 90, 255);
        }
        for (int i = 0; i < 3; i++) { // tilted hoops wrenching round the spot
            pose.pushPose();
            pose.translate(0, 3.5F, 0);
            pose.mulPose(Axis.YP.rotationDegrees(age * (3F + i) + i * 60F));
            pose.mulPose(Axis.XP.rotationDegrees(25F + i * 35F + Mth.sin(age * 0.11F + i) * 20F));
            shockwave(pose, buffers, 0, 0, 0, (4.5F - i * 0.7F) * (0.4F + 0.6F * k) * (1F + 0.12F * Mth.sin(age * 0.9F + i)),
                    0.25F + 0.7F * k, i != 1, 140 + i * 40, 120, 255);
            pose.popPose();
        }
        column(pose, buffers, 0.15F + 1.1F * grow * (1F + 0.2F * Mth.sin(age * 1.3F)), 2F + 8F * grow, 220, 190, 255,
                (int) (200 * grow));
        float[] heart = {0, 3.5F, 0};
        glow(pose, buffers, camera, heart, 0.3F + 4F * grow, 150, 90, 255);
        WarFx.Sink bolts = sink(buffers, pose.last());
        for (int i = 0; i < 2 + (int) (k * 8); i++) {
            int step = (int) (age * 0.6F);
            float a = Effects.hash(step * 31 + i) * Mth.TWO_PI, y = Effects.hash(step * 17 + i * 5) * 8F;
            float r = 2F + 4F * Effects.hash(step + i * 23);
            WarFx.bolt(bolts, heart, new float[]{Mth.cos(a) * r, y, Mth.sin(a) * r}, age, i * 53, 0.7F, 0.05F, WarFx.PALE,
                    (int) (90 + 160 * k));
        }
    }

    private static float[] blocks(float[] pixels) {
        return new float[]{pixels[0] / 16F, pixels[1] / 16F, pixels[2] / 16F};
    }

    /** The synced aim, turned into the model's own pixels. */
    private static float[] local(Vector3f aim, float body) {
        float cos = Mth.cos(body * Mth.DEG_TO_RAD), sin = Mth.sin(body * Mth.DEG_TO_RAD);
        return new float[]{(aim.x * cos + aim.z * sin) * 16F, aim.y * 16F, (-aim.x * sin + aim.z * cos) * 16F};
    }

    /** A red beam: a soft outer sheath, an orange body and a white core. Positions in blocks. */
    private static void beam(PoseStack pose, MultiBufferSource buffers, float[] from, float[] to, float half) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose p = pose.last();
        float dx = to[0] - from[0], dy = to[1] - from[1], dz = to[2] - from[2];
        float flat = Math.max(1e-4F, Mth.sqrt(dx * dx + dz * dz)), length = Math.max(1e-4F, Mth.sqrt(flat * flat + dy * dy));
        float ax = -dz / flat, az = dx / flat;                                       // sideways
        float bx = -dx * dy / (flat * length), by = flat / length, bz = -dz * dy / (flat * length); // and up
        float[][] layers = {{1F, 255, 20, 10, 110}, {0.55F, 255, 110, 30, 220}, {0.22F, 255, 245, 220, 255}};
        for (float[] l : layers) {
            float w = half * l[0];
            int r = (int) l[1], g = (int) l[2], b = (int) l[3], a = (int) l[4];
            float[][] sides = {{ax * w, 0, az * w}, {bx * w, by * w, bz * w}};
            for (float[] s : sides) {
                vertex(out, p, from[0] + s[0], from[1] + s[1], from[2] + s[2], r, g, b, a);
                vertex(out, p, from[0] - s[0], from[1] - s[1], from[2] - s[2], r, g, b, a);
                vertex(out, p, to[0] - s[0], to[1] - s[1], to[2] - s[2], r, g, b, a);
                vertex(out, p, to[0] + s[0], to[1] + s[1], to[2] + s[2], r, g, b, a);
            }
        }
    }

    /** An upright tube of light, fading towards the top. */
    private static void column(PoseStack pose, MultiBufferSource buffers, float radius, float height, int r, int g, int b,
                               int alpha) {
        if (alpha <= 2 || radius <= 0.02F) return;
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose p = pose.last();
        for (int i = 0; i < 16; i++) {
            float a = i * Mth.TWO_PI / 16, c = (i + 1) * Mth.TWO_PI / 16;
            vertex(out, p, Mth.cos(a) * radius, 0, Mth.sin(a) * radius, r, g, b, alpha);
            vertex(out, p, Mth.cos(c) * radius, 0, Mth.sin(c) * radius, r, g, b, alpha);
            vertex(out, p, Mth.cos(c) * radius, height, Mth.sin(c) * radius, r, g, b, 0);
            vertex(out, p, Mth.cos(a) * radius, height, Mth.sin(a) * radius, r, g, b, 0);
        }
    }

    /** A flat expanding band, lying on the ground or standing to face forward. Sizes in blocks. */
    private static void shockwave(PoseStack pose, MultiBufferSource buffers, float x, float y, float z, float radius,
                                  float strength, boolean upright, int r, int g, int b) {
        if (strength <= 0.02F) return;
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose p = pose.last();
        int alpha = (int) (220 * Math.min(1F, strength)), sides = 32;
        float inner = radius * 0.82F;
        for (int i = 0; i < sides; i++) {
            float a = i * Mth.TWO_PI / sides, c = (i + 1) * Mth.TWO_PI / sides;
            float[][] q = {{Mth.cos(a) * radius, Mth.sin(a) * radius}, {Mth.cos(c) * radius, Mth.sin(c) * radius},
                    {Mth.cos(c) * inner, Mth.sin(c) * inner}, {Mth.cos(a) * inner, Mth.sin(a) * inner}};
            for (int n = 0; n < 4; n++) {
                vertex(out, p, x + q[n][0], upright ? y + q[n][1] : y, upright ? z : z + q[n][1], r, g, b,
                        n < 2 ? alpha : alpha / 4);
            }
        }
    }

    /** A ball of light that faces the camera: two squares and a hot middle. Position and size in blocks. */
    private static void glow(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float[] at, float size,
                             int r, int g, int b) {
        if (size <= 0.05F) return;
        pose.pushPose();
        pose.translate(at[0], at[1], at[2]);
        // The stack is turned with the body, so that turn is taken off before facing the camera.
        Quaternionf turned = pose.last().pose().getNormalizedRotation(new Quaternionf());
        pose.mulPose(turned.conjugate().mul(camera));
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        float h = size / 2F;
        square(out, pose.last(), h, r, g, b, 70);
        pose.mulPose(Axis.ZP.rotationDegrees(45F));
        square(out, pose.last(), h * 0.65F, r, g, b, 150);
        square(out, pose.last(), h * 0.25F, 255, 240, 225, 255);
        pose.popPose();
    }

    private static void square(VertexConsumer out, PoseStack.Pose p, float h, int r, int g, int b, int a) {
        float[][] corners = {{-h, h}, {-h, -h}, {h, -h}, {h, h}};
        for (float[] c : corners) vertex(out, p, c[0], c[1], 0, r, g, b, a);
    }

    private static WarFx.Sink sink(MultiBufferSource buffers, PoseStack.Pose p) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        return (q, rgb, a0, a1) -> {
            for (int i = 0; i < 4; i++) {
                vertex(out, p, q[i * 3], q[i * 3 + 1], q[i * 3 + 2], rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255,
                        i < 2 ? a0 : a1);
            }
        };
    }

    /** Samples the middle of the plain white tile, so the vertex colour is the colour seen. */
    private static void vertex(VertexConsumer out, PoseStack.Pose p, float x, float y, float z, int r, int g, int b, int a) {
        out.addVertex(p, x, y, z).setColor(r, g, b, a).setUv(0.875F, 0.875F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0).setNormal(p, 0, 1, 0);
    }
}
