package com.example.turretmod.client;

import com.example.turretmod.TurretMod;
import com.example.turretmod.WarAnim;
import com.example.turretmod.WarFx;
import com.example.turretmod.WarMachine;
import com.example.turretmod.WarMesh;
import com.example.turretmod.WarRig;
import com.example.turretmod.WarSpec;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws War Machine X from its rig, with its flame stream, muzzle flashes and rail beams. */
public class WarRenderer extends EntityRenderer<WarMachine> {
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/war_machine.png");
    public WarRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 2F;
    }

    @Override
    public ResourceLocation getTextureLocation(WarMachine machine) {
        return TEXTURE;
    }

    /** The pose this frame: between the last two the body worked out. */
    private static WarRig.Pose pose(WarMachine machine, float partial) {
        WarRig.Pose p = WarAnim.blend(machine.anim.old, machine.anim.now, partial, partial);
        if (machine.deathTime > 0) { // buckles at the knees and pitches forward
            float slump = Math.min(1F, (machine.deathTime + partial) / 18F);
            p.hip = Mth.lerp(slump * slump, p.hip, 20F);
            p.lean += 40F * slump;
            p.roll += 14F * slump;
        }
        // Never lets the hips rise further than a leg can reach.
        float reach = WarRig.THIGH + WarRig.SHIN - 0.4F;
        for (int i = 0; i < 2; i++) {
            float across = p.ankle[i][0] - p.sway - (i == 0 ? -WarRig.HIP_X : WarRig.HIP_X), along = p.ankle[i][2];
            float flat = across * across + along * along;
            p.hip = Math.min(p.hip, p.ankle[i][1] + Mth.sqrt(Math.max(0F, reach * reach - flat)));
        }
        p.hip = Math.max(20F, p.hip);
        return p;
    }

    private static void part(String name, float[] m, PoseStack.Pose last, VertexConsumer out, int light, int overlay) {
        for (WarMesh.Quad q : WarMesh.part(name)) {
            float nx = m[0] * q.nx() + m[1] * q.ny() + m[2] * q.nz();
            float ny = m[4] * q.nx() + m[5] * q.ny() + m[6] * q.nz();
            float nz = m[8] * q.nx() + m[9] * q.ny() + m[10] * q.nz();
            for (int i = 0; i < 4; i++) {
                float x = q.p()[i * 3], y = q.p()[i * 3 + 1], z = q.p()[i * 3 + 2];
                out.addVertex(last, (m[0] * x + m[1] * y + m[2] * z + m[3]) / 16F,
                                (m[4] * x + m[5] * y + m[6] * z + m[7]) / 16F,
                                (m[8] * x + m[9] * y + m[10] * z + m[11]) / 16F)
                        .setColor(255, 255, 255, 255).setUv(q.uv()[i * 2], q.uv()[i * 2 + 1]).setOverlay(overlay)
                        .setLight(q.glow() ? 0xF000F0 : light).setNormal(last, nx, ny, nz);
            }
        }
    }

    @Override
    public boolean shouldRender(WarMachine machine, Frustum frustum, double x, double y, double z) {
        // While the beacon burns the machine is high overhead; the beacon must still draw when only the ground is in view.
        return machine.age() < WarSpec.LANDED || super.shouldRender(machine, frustum, x, y, z);
    }

    @Override
    public void render(WarMachine machine, float entityYaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        int age = machine.age();
        if (age < WarSpec.LANDED) beacon(machine, age + partial, partial, pose, buffers, camera, light);
        if (age < WarSpec.COUNTDOWN) return; // not here yet
        float body = Mth.rotLerp(partial, machine.yBodyRotO, machine.yBodyRot);
        WarRig.Pose p = pose(machine, partial);
        int overlay = LivingEntityRenderer.getOverlayCoords(machine, 0F);

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body));
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        for (WarRig.Placed placed : WarRig.build(p)) part(placed.part(), placed.m(), pose.last(), out, light, overlay);

        int action = machine.action();
        float t = machine.actionAge(partial);
        if (machine.deathTime == 0) {
            if (age < WarSpec.LANDED) thrusters(machine, partial, pose, buffers);
            if (action == WarSpec.FLAME && machine.firing()) {
                flame(machine, p, body, partial, pose, buffers, camera);
            } else if (action == WarSpec.ROCKETS) {
                for (int i = 0; i < WarSpec.ROCKET_COUNT; i++) {
                    float since = t - (WarSpec.ROCKET_FIRST + i * WarSpec.ROCKET_GAP);
                    if (since < 0 || since >= 4) continue;
                    float[] m = WarRig.podMouth(p, i % 2, i / 2);
                    Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] + 3F, 26F - since * 3F, i * 67F, 0, 2, 240);
                    Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] - 22F, 20F, i * 31F, 1, 2, 220); // back blast
                }
            } else if (action == WarSpec.RAIL) {
                rails(machine, p, t, pose, buffers, camera);
            } else if (action == WarSpec.PUNCH) {
                float since = t - WarSpec.PUNCH_HIT;
                swipe(machine, t, pose, buffers);
                if (since >= 0 && since < 8) { // a burst at the knuckles and a ring of broken air
                    float[] m = WarRig.apply(WarRig.forearm(p, 0), 0, -33F, 0);
                    float left = 1F - since / 8F;
                    Effects.sprite(pose, buffers, camera, m[0], m[1], m[2], 60F * left + 10F, since * 30F, 0, 2, (int) (255 * left));
                    shockwave(pose, buffers, m[0] / 16F, m[1] / 16F, m[2] / 16F, 0.5F + since * 0.55F, left, true, 255, 235, 200);
                }
            } else if (action == WarSpec.STOMP) {
                float since = t - WarSpec.STOMP_HIT;
                WarFx.cracks(sink(buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), pose.last()), since,
                        WarSpec.STOMP_RADIUS, WarSpec.duration(action) - WarSpec.STOMP_HIT, 31);
                if (since >= 0 && since < 16) {
                    float left = 1F - since / 16F;
                    shockwave(pose, buffers, 0, 0.12F, 0, 1F + since * 0.55F, left, false, 255, 190, 90);
                    shockwave(pose, buffers, 0, 0.2F, 0, 0.5F + since * 0.4F, left, false, 255, 245, 220);
                }
            }
        }
        float landed = age + partial - WarSpec.LANDED;
        if (landed >= 0 && landed < 70) {
            WarFx.cracks(sink(buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), pose.last()), landed,
                    WarSpec.LANDING_RADIUS, 70F, 77);
        }
        if (landed >= 0 && landed < 20) {
            float left = 1F - landed / 20F;
            shockwave(pose, buffers, 0, 0.15F, 0, 1F + landed * 0.7F, left, false, 160, 215, 255);
            shockwave(pose, buffers, 0, 0.3F, 0, 0.5F + landed * 0.45F, left, false, 255, 255, 255);
        }
        pose.popPose();
        super.render(machine, entityYaw, partial, pose, buffers, light);
    }

    /** Passes the faces of a drawn effect on to the glowing layer. */
    private static WarFx.Sink sink(VertexConsumer out, PoseStack.Pose p) {
        return (q, rgb, a0, a1) -> {
            for (int i = 0; i < 4; i++) {
                vertex(out, p, q[i * 3], q[i * 3 + 1], q[i * 3 + 2], rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255,
                        i < 2 ? a0 : a1);
            }
        };
    }

    /** The call-down: the canister, the marks and pillar round it, and a hologram of what is coming. */
    private void beacon(WarMachine machine, float age, float partial, PoseStack pose, MultiBufferSource buffers,
                        Quaternionf camera, int light) {
        float drop = (float) (machine.ground() - Mth.lerp(partial, machine.yo, machine.getY()));
        pose.pushPose();
        pose.translate(0, drop, 0);
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        part("beacon", WarRig.identity(), pose.last(), solid, light, OverlayTexture.NO_OVERLAY);
        part("beaconhead", WarRig.turnY(age * (6F + age * 0.08F)), pose.last(), solid, 0xF000F0, OverlayTexture.NO_OVERLAY);

        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        WarFx.beacon(sink(out, pose.last()), age);
        glow(pose, buffers, camera, 0, 20F, 0, 22F + 12F * Mth.sin(age * 0.6F));

        if (age < WarSpec.COUNTDOWN) { // a ghost of the machine, turning above the canister
            float appear = Math.min(1F, age / 20F), flicker = 0.8F + 0.2F * Mth.sin(age * 2.7F);
            hologram(buffers, pose, age * 3.5F, 2F, 0.38F * (0.6F + 0.4F * appear), (int) (140 * appear * flicker),
                    age > WarSpec.COUNTDOWN - 25);
        }
        pose.popPose();
    }

    private void hologram(MultiBufferSource buffers, PoseStack pose, float turn, float height, float scale, int alpha,
                          boolean hot) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose last = pose.last();
        float c = Mth.cos(turn * Mth.DEG_TO_RAD) * scale / 16F, s = Mth.sin(turn * Mth.DEG_TO_RAD) * scale / 16F;
        int r = hot ? 255 : 70, g = hot ? 150 : 200, b = hot ? 60 : 255;
        for (WarRig.Placed placed : WarRig.build(new WarRig.Pose())) {
            float[] m = placed.m();
            for (WarMesh.Quad q : WarMesh.part(placed.part())) {
                for (int i = 0; i < 4; i++) {
                    float[] v = WarRig.apply(m, q.p()[i * 3], q.p()[i * 3 + 1], q.p()[i * 3 + 2]);
                    vertex(out, last, v[0] * c + v[2] * s, height + v[1] * scale / 16F, -v[0] * s + v[2] * c, r, g, b,
                            alpha);
                }
            }
        }
    }

    /** A flat expanding band, lying on the ground or standing to face forward. Sizes in blocks. */
    private static void shockwave(PoseStack pose, MultiBufferSource buffers, float x, float y, float z, float radius,
                                  float strength, boolean upright, int r, int g, int b) {
        if (strength <= 0.02F) return;
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose p = pose.last();
        int alpha = (int) (220 * Math.min(1F, strength)), sides = 24;
        float inner = radius * 0.82F;
        for (int i = 0; i < sides; i++) {
            float a = i * Mth.TWO_PI / sides, c = (i + 1) * Mth.TWO_PI / sides;
            float[][] q = {{Mth.cos(a) * radius, Mth.sin(a) * radius}, {Mth.cos(c) * radius, Mth.sin(c) * radius},
                    {Mth.cos(c) * inner, Mth.sin(c) * inner}, {Mth.cos(a) * inner, Mth.sin(a) * inner}};
            for (int k = 0; k < 4; k++) {
                vertex(out, p, x + q[k][0], upright ? y + q[k][1] : y, upright ? z : z + q[k][1], r, g, b,
                        k < 2 ? alpha : alpha / 4);
            }
        }
    }

    /** The slug in flight, along +z: used by the shell renderer. */
    static void slug(PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose p = pose.last();
        ray(out, p, -9F, 9F, 0.14F, 40, 120, 255, 80);
        ray(out, p, -3.6F, 3.6F, 0.34F, 40, 120, 255, 110);
        ray(out, p, -2.2F, 2.8F, 0.18F, 120, 210, 255, 220);
        ray(out, p, -0.9F, 1.6F, 0.09F, 255, 255, 255, 255);
    }

    /** Two crossed strips from z = from, running length blocks (the beacon pillar turns it upright). */
    private static void ray(VertexConsumer out, PoseStack.Pose p, float from, float length, float half,
                            int r, int g, int b, int a) {
        boolean up = length > 20F;
        float[][] quads = {{0, half, 0, 0, -half, 0, 0, -half, 1, 0, half, 1},
                {half, 0, 0, -half, 0, 0, -half, 0, 1, half, 0, 1}};
        for (int n = 0; n < 2; n++) {
            float[] q = quads[n];
            for (int i = 0; i < 4; i++) {
                float x = q[i * 3], y = q[i * 3 + 1], along = from + q[i * 3 + 2] * length;
                if (up) vertex(out, p, n == 0 ? 0 : x, along, n == 0 ? y : 0, r, g, b, a);
                else vertex(out, p, x, y, along, r, g, b, a);
            }
        }
    }

    private static void thrusters(WarMachine machine, float partial, PoseStack pose, MultiBufferSource buffers) {
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * 14F / 16F, 62F / 16F, -20F / 16F);
            pose.mulPose(Axis.XP.rotationDegrees(-90F)); // points up and behind, as it falls
            float length = 40F + Mth.sin((machine.tickCount + partial) * 2.3F) * 8F;
            Effects.tongue(pose, buffers, 0, 0, -length - 18F, length, 12F, machine.tickCount * 37F, 0);
            pose.popPose();
        }
    }

    /** Overlapping tongues from the nozzle out to full reach, widening as they go. */
    private static void flame(WarMachine machine, WarRig.Pose p, float body, float partial, PoseStack pose,
                              MultiBufferSource buffers, Quaternionf camera) {
        float[] from = WarRig.nozzle(p);
        Vector3f to = local(machine.aim(), body);
        float dx = to.x - from[0], dy = to.y - from[1], dz = to.z - from[2];
        float time = machine.tickCount + partial;
        float grow = Math.min(1F, (machine.actionAge(partial) - WarSpec.FLAME_FROM) / 6F);
        pose.pushPose();
        pose.translate(from[0] / 16F, from[1] / 16F, from[2] / 16F);
        pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(dx, dz) * Mth.RAD_TO_DEG)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG)));
        float reach = WarSpec.FLAME_RANGE * 16F * grow;
        for (int i = 0; i < 6; i++) {
            float start = reach * i * 0.14F, wide = 14F + i * 12F;
            Effects.tongue(pose, buffers, 0, 0, start, reach * 0.4F, wide, time * (31F + i * 13F), 0);
        }
        for (int i = 0; i < 30; i++) { // rolling puffs that travel down the stream
            float at = Mth.frac(i / 30F + time * 0.09F);
            float spread = at * 26F;
            Effects.sprite(pose, buffers, camera, (Effects.hash(i * 7) - 0.5F) * spread,
                    (Effects.hash(i * 13) - 0.5F) * spread, at * reach, 10F + at * 46F, i * 51F + time * 9F,
                    i & 1, 2, (int) (235 * (1F - at * 0.6F)));
        }
        Effects.sprite(pose, buffers, camera, 0, 0, 2F, 18F + Mth.sin(time * 3F) * 4F, time * 40F, 0, 2, 255);
        for (int i = 0; i < 3; i++) { // white-hot core
            Effects.tongue(pose, buffers, 0, 0, reach * i * 0.1F, reach * 0.22F, 7F + i * 5F, time * (71F + i * 17F), 0);
        }
        for (int i = 0; i < 16; i++) { // embers thrown clear of the stream
            float at = Mth.frac(i / 16F + time * 0.05F);
            Effects.sprite(pose, buffers, camera, (Effects.hash(i * 29) - 0.5F) * at * 70F,
                    (Effects.hash(i * 31) - 0.3F) * at * 60F, at * reach, 4F + (1F - at) * 3F, i * 97F + time * 20F,
                    0, 2, (int) (255 * (1F - at)));
        }
        pose.popPose();
    }

    /** Light building between the rails, then a flash and a gas ring from each muzzle for both volleys. */
    private static void rails(WarMachine machine, WarRig.Pose p, float t, PoseStack pose, MultiBufferSource buffers,
                              Quaternionf camera) {
        float time = machine.tickCount + t;
        float first = t - WarSpec.RAIL_FIRE, since = first >= WarSpec.RAIL_GAP ? first - WarSpec.RAIL_GAP : first;
        WarFx.Sink bolts = sink(buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), pose.last());
        for (int side = 0; side < 2; side++) {
            float[] m = WarRig.railMuzzle(p, side);
            if (first < 0 && t > 14) { // lightning running down the barrel and across to its twin
                float[] breech = WarRig.apply(WarRig.rail(p, side), 0, 2F, 18F);
                WarFx.bolt(bolts, blocks(breech), blocks(m), time, side * 50, 0.45F, 0.03F, WarFx.PALE, 230);
                if (side == 0) {
                    WarFx.bolt(bolts, blocks(m), blocks(WarRig.railMuzzle(p, 1)), time, 211, 0.6F, 0.025F, WarFx.BLUE, 200);
                }
            }
            if (first < 0 && t > 6) {
                float charge = (t - 6F) / (WarSpec.RAIL_FIRE - 6F);
                glow(pose, buffers, camera, m[0], m[1], m[2] + 2F, 4F + 22F * charge + Mth.sin(time * 2F) * 3F * charge);
            } else if (since >= 0 && since < 7) {
                float left = 1F - since / 7F;
                Effects.tongue(pose, buffers, m[0], m[1], m[2], 70F * left + 14F, 30F * left, time * 47F, 1);
                Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] + 4F, 46F * left, time * 29F, 0, 2, (int) (255 * left));
                glow(pose, buffers, camera, m[0], m[1], m[2] + 4F, 60F * left);
                shockwave(pose, buffers, m[0] / 16F, m[1] / 16F, (m[2] + 6F) / 16F, 0.3F + since * 0.3F, left, true, 170, 220, 255);
            }
        }
    }

    private static float[] blocks(float[] pixels) {
        return new float[]{pixels[0] / 16F, pixels[1] / 16F, pixels[2] / 16F};
    }

    /** A bright ribbon following the fist through the swing. */
    private static void swipe(WarMachine machine, float t, PoseStack pose, MultiBufferSource buffers) {
        if (t < WarSpec.PUNCH_HIT - 3 || t > WarSpec.PUNCH_HIT + 5) return;
        WarFx.Sink out = sink(buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), pose.last());
        float fade = 1F - Math.max(0F, t - WarSpec.PUNCH_HIT) / 5F;
        float[] knuckle = null, wrist = null;
        for (int i = 0; i <= 10; i++) {
            float at = Math.max(WarSpec.PUNCH_HIT - 5F, t - i * 0.6F);
            WarRig.Pose p = new WarRig.Pose();
            WarRig.act(p, WarSpec.PUNCH, at, machine.elevation());
            float[] k = blocks(WarRig.apply(WarRig.forearm(p, 0), 0, -35F, 0));
            float[] w = blocks(WarRig.apply(WarRig.forearm(p, 0), 0, -16F, 0));
            if (knuckle != null) {
                int alpha = (int) (200 * fade * (1F - i / 11F));
                out.quad(new float[]{knuckle[0], knuckle[1], knuckle[2], wrist[0], wrist[1], wrist[2],
                        w[0], w[1], w[2], k[0], k[1], k[2]}, WarFx.GOLD, alpha, alpha);
            }
            knuckle = k;
            wrist = w;
        }
    }

    /** The synced aim, turned into the model's own pixels. */
    private static Vector3f local(Vector3f aim, float body) {
        float cos = Mth.cos(body * Mth.DEG_TO_RAD), sin = Mth.sin(body * Mth.DEG_TO_RAD);
        return new Vector3f((aim.x * cos + aim.z * sin) * 16F, aim.y * 16F, (-aim.x * sin + aim.z * cos) * 16F);
    }

    /** A blue ball of light: three crossed squares of the white tile. */
    private static void glow(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float x, float y, float z,
                             float size) {
        if (size <= 1F) return;
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
        pose.mulPose(camera);
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        float h = size / 32F;
        square(out, pose.last(), h, 40, 120, 255, 90);
        pose.mulPose(Axis.ZP.rotationDegrees(45F));
        square(out, pose.last(), h * 0.7F, 90, 190, 255, 170);
        square(out, pose.last(), h * 0.3F, 235, 250, 255, 255);
        pose.popPose();
    }

    private static void square(VertexConsumer out, PoseStack.Pose p, float h, int r, int g, int b, int a) {
        float[][] corners = {{-h, h}, {-h, -h}, {h, -h}, {h, h}};
        for (float[] c : corners) vertex(out, p, c[0], c[1], 0, r, g, b, a);
    }

    /** Samples the middle of the plain white tile, so the vertex colour is the colour seen. */
    private static void vertex(VertexConsumer out, PoseStack.Pose p, float x, float y, float z, int r, int g, int b, int a) {
        out.addVertex(p, x, y, z).setColor(r, g, b, a).setUv(0.875F, 0.875F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0).setNormal(p, 0, 1, 0);
    }
}
