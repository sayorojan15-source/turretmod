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
        if (machine.deathTime > 0) {
            float t = Math.min(machine.deathTime + partial, WarSpec.DEATH_BOOM);
            WarRig.Pose dead = new WarRig.Pose();
            WarRig.die(dead, t);
            float over = WarRig.ramp(t, 0, 3); // whatever it was doing is knocked out of it
            p = WarAnim.blend(p, dead, over, over);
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

    static void part(String name, float[] m, PoseStack.Pose last, VertexConsumer out, int light, int overlay) {
        part(name, m, last, out, light, overlay, 255);
    }

    /** cool below 255 drains the green and blue out, so the part looks red hot. */
    private static void part(String name, float[] m, PoseStack.Pose last, VertexConsumer out, int light, int overlay,
                             int cool) {
        part(name, m, last, out, light, overlay, 255, cool);
    }

    private static void part(String name, float[] m, PoseStack.Pose last, VertexConsumer out, int light, int overlay,
                             int red, int cool) {
        for (WarMesh.Quad q : WarMesh.part(name)) {
            float nx = m[0] * q.nx() + m[1] * q.ny() + m[2] * q.nz();
            float ny = m[4] * q.nx() + m[5] * q.ny() + m[6] * q.nz();
            float nz = m[8] * q.nx() + m[9] * q.ny() + m[10] * q.nz();
            for (int i = 0; i < 4; i++) {
                float x = q.p()[i * 3], y = q.p()[i * 3 + 1], z = q.p()[i * 3 + 2];
                out.addVertex(last, (m[0] * x + m[1] * y + m[2] * z + m[3]) / 16F,
                                (m[4] * x + m[5] * y + m[6] * z + m[7]) / 16F,
                                (m[8] * x + m[9] * y + m[10] * z + m[11]) / 16F)
                        .setColor(red, cool, cool, 255).setUv(q.uv()[i * 2], q.uv()[i * 2 + 1]).setOverlay(overlay)
                        .setLight(q.glow() ? 0xF000F0 : light).setNormal(last, nx, ny, nz);
            }
        }
    }

    @Override
    public boolean shouldRender(WarMachine machine, Frustum frustum, double x, double y, double z) {
        // While the beacon burns the machine is high overhead; the beacon must still draw when only the ground is in view.
        return machine.age() < WarSpec.LANDED || machine.deathTime >= WarSpec.DEATH_BOOM || super.shouldRender(machine, frustum, x, y, z);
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

        if (machine.deathTime > 0) {
            dying(machine, p, body, partial, pose, buffers, camera, light);
            super.render(machine, entityYaw, partial, pose, buffers, light);
            return;
        }

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body - p.turn));
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        int action = machine.action();
        float t = machine.actionAge(partial);
        int cool = 255;
        if (action == WarSpec.PLASMA && machine.deathTime == 0) { // glows red as it overloads
            float hot = WarRig.ramp(t, 8, 30) * (1F - WarRig.ramp(t, WarSpec.duration(action) - 16, WarSpec.duration(action)));
            cool = (int) (255 - hot * (85F + 25F * Mth.sin(t * 0.5F)));
        }
        for (WarRig.Placed placed : WarRig.build(p)) {
            part(placed.part(), placed.m(), pose.last(), out, light, overlay, cool);
        }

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
            } else if (action == WarSpec.SHIELD) {
                pose.pushPose(); // the effects stay put while the machine turns round in front of them
                pose.mulPose(Axis.YP.rotationDegrees(p.turn));
                shield(t, pose, buffers, camera);
                pose.popPose();
            } else if (action == WarSpec.PLASMA) {
                plasma(machine, p, body, t, pose, buffers, camera);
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
                if (since >= 0 && since < 16) {
                    float left = 1F - since / 16F;
                    shockwave(pose, buffers, 0, 0.12F, 0, 1F + since * 0.55F, left, false, 255, 190, 90);
                    shockwave(pose, buffers, 0, 0.2F, 0, 0.5F + since * 0.4F, left, false, 255, 245, 220);
                }
            }
        }
        float landed = age + partial - WarSpec.LANDED;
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

    /** The call-down: the canister and the pillar over it. */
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
        glow(pose, buffers, camera, 0, 20F, 0, 14F + 4F * Mth.sin(age * 0.3F));
        pose.popPose();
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
        for (int i = 0; i < 48; i++) { // rolling puffs that travel down the stream
            float at = Mth.frac(i / 48F + time * 0.09F);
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

    /** A flash and a gas ring from each muzzle, for both shots. */
    private static void rails(WarMachine machine, WarRig.Pose p, float t, PoseStack pose, MultiBufferSource buffers,
                              Quaternionf camera) {
        float time = machine.tickCount + t;
        float first = t - WarSpec.RAIL_FIRE, since = first >= WarSpec.RAIL_GAP ? first - WarSpec.RAIL_GAP : first;
        if (since < 0 || since >= 7) return;
        float left = 1F - since / 7F;
        for (int side = 0; side < 2; side++) {
            float[] m = WarRig.railMuzzle(p, side);
            Effects.tongue(pose, buffers, m[0], m[1], m[2], 70F * left + 14F, 30F * left, time * 47F, 1);
            Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] + 4F, 46F * left, time * 29F, 0, 2, (int) (255 * left));
            glow(pose, buffers, camera, m[0], m[1], m[2] + 4F, 60F * left);
            shockwave(pose, buffers, m[0] / 16F, m[1] / 16F, (m[2] + 6F) / 16F, 0.3F + since * 0.3F, left, true, 170, 220, 255);
        }
    }

    /** Charring and burning, then blown to pieces. */
    private static void dying(WarMachine machine, WarRig.Pose p, float body, float partial, PoseStack pose,
                              MultiBufferSource buffers, Quaternionf camera, int light) {
        float t = machine.deathTime + partial, since = t - WarSpec.DEATH_BOOM;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body));
        if (since < 24) {
            float charred = WarRig.ramp(t, 6, 14);
            int red = (int) (255 - 85 * charred), rest = (int) (255 - 135 * charred);
            VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            int n = 0;
            for (WarRig.Placed placed : WarRig.build(p)) {
                float[] m = placed.m();
                if (since > 0) { // every part flies off its own way and falls
                    m = m.clone();
                    float round = Effects.hash(n * 17 + 3) * Mth.TWO_PI, out2 = 2F + Effects.hash(n * 29) * 5F;
                    m[3] += Mth.cos(round) * out2 * since;
                    m[7] = Math.max(4F, m[7] + (3F + Effects.hash(n * 41) * 8F) * since - 0.55F * since * since);
                    m[11] += Mth.sin(round) * out2 * since;
                }
                part(placed.part(), m, pose.last(), out, light, OverlayTexture.NO_OVERLAY, red, rest);
                n++;
            }
        }
        if (since < 0) {
            burst(pose, buffers, camera, 0, 70F, 20F, t, 110F);
            float[] shoulder = WarRig.apply(WarRig.rail(p, 0), 0, 0, 0);
            burst(pose, buffers, camera, shoulder[0] - 8F, shoulder[1], shoulder[2] + 8F, t - WarSpec.DEATH_SHOULDER, 62F);
            float[] arm = WarRig.apply(WarRig.forearm(p, 1), 0, -10F, 0);
            burst(pose, buffers, camera, arm[0], arm[1], arm[2], t - WarSpec.DEATH_ARM, 66F);
            burst(pose, buffers, camera, arm[0] + 6F, arm[1] + 24F, arm[2], t - WarSpec.DEATH_LAST, 80F);
            burning(p, 1, t - WarSpec.FIRE_LEFT, t, pose, buffers, camera);
            burning(p, 0, t - WarSpec.FIRE_RIGHT, t, pose, buffers, camera);
        } else {
            blast(since, pose, buffers, camera);
        }
        pose.popPose();
    }

    /** A quick fireball: a hot flash, then rolling flames that swell and thin out. */
    private static void burst(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float x, float y, float z,
                              float since, float size) {
        if (since < 0 || since >= 12) return;
        float left = 1F - since / 12F;
        for (int i = 0; i < 9; i++) {
            float round = Effects.hash(i * 5 + 1) * Mth.TWO_PI, far = size * 0.04F * since * Effects.hash(i * 9 + 2);
            Effects.sprite(pose, buffers, camera, x + Mth.cos(round) * far, y + Mth.sin(round) * far + since,
                    z + Effects.hash(i * 3) * 8F, size * (0.3F + 0.4F * Effects.hash(i * 7)) * (0.7F + since / 12F),
                    i * 40F + since * 6F, Math.min(7, (int) (since * 0.6F) + i % 3), 0, (int) (255 * left));
        }
        Effects.sprite(pose, buffers, camera, x, y, z + 6F, size * 1.5F, 0, 4, 2, (int) (230 * left * left));
    }

    /** The fire that takes hold on a rail gun's mount. */
    private static void burning(WarRig.Pose p, int side, float since, float t, PoseStack pose,
                                MultiBufferSource buffers, Quaternionf camera) {
        if (since < 0) return;
        float grown = WarRig.ramp(since, 0, 24);
        float[] m = WarRig.apply(WarRig.rail(p, side), 0, 0, 14F);
        for (int i = 0; i < 9; i++) {
            float up = Mth.frac(t / 11F + i / 9F), sway = (Effects.hash(i * 13 + side) - 0.5F) * 12F;
            Effects.sprite(pose, buffers, camera, m[0] + sway * (1F - up), m[1] + up * 30F * grown, m[2] + 5F,
                    (26F - 18F * up) * grown + 3F, i * 47F + t * 5F, (int) (up * 6F), 0, (int) (255 * (1F - up * 0.7F)));
        }
        float beat = 1F + 0.12F * Mth.sin(t * 1.9F + side);
        Effects.sprite(pose, buffers, camera, m[0], m[1] + 4F, m[2] + 8F, 46F * grown * beat, 0, 4, 2, (int) (210 * grown));
    }

    /** The end: a white-out, a ball of fire several times its size, rings along the ground and flying sparks. */
    private static void blast(float since, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        if (since < 10) {
            float left = 1F - since / 10F;
            Effects.sprite(pose, buffers, camera, 0, 56F, 0, 220F + since * 45F, 0, 4, 2, (int) (255 * left));
            Effects.sprite(pose, buffers, camera, 0, 56F, 4F, 150F + since * 30F, since * 12F, 0, 2, (int) (255 * left));
            for (int i = 0; i < 60; i++) {
                float round = Effects.hash(i * 7) * Mth.TWO_PI, rise = Effects.hash(i * 11) * 2F - 0.5F;
                float far = 20F + since * (8F + Effects.hash(i * 13) * 14F);
                streak(pose, buffers, Mth.cos(round) * far, 62F + rise * far * 0.8F, Mth.sin(round) * far, 1.35F,
                        (int) (255 * left));
            }
        }
        if (since < 30) {
            float left = 1F - since / 30F, spread = 1F - (float) Math.exp(-since / 7F);
            for (int i = 0; i < 46; i++) {
                float round = Effects.hash(i * 19 + 4) * Mth.TWO_PI, rise = Effects.hash(i * 23 + 1);
                float far = (20F + 90F * Effects.hash(i * 31)) * spread;
                Effects.sprite(pose, buffers, camera, Mth.cos(round) * far,
                        24F + rise * 130F * spread + since * 0.8F, Mth.sin(round) * far,
                        (34F + 42F * Effects.hash(i * 37)) * (0.5F + spread), i * 33F + since * 4F,
                        Math.min(7, (int) (since / 4F) + i % 2), 0, (int) (255 * left));
            }
            shockwave(pose, buffers, 0, 0.15F, 0, 1F + since * 0.75F, left, false, 255, 190, 90);
            shockwave(pose, buffers, 0, 0.35F, 0, 0.6F + since * 0.5F, left, false, 255, 250, 225);
            if (since < 14) {
                shockwave(pose, buffers, 0, 3.5F, 0, 1F + since * 0.6F, 1F - since / 14F, true, 255, 235, 200);
            }
        }
    }

    /** The thumps' flashes, the great blue rings behind it, and the burst when it drops into the squat. */
    private static void shield(float t, PoseStack pose, MultiBufferSource buffers, Quaternionf camera) {
        for (int i = 0; i < WarSpec.THUMPS.length; i++) {
            float since = t - WarSpec.THUMPS[i];
            if (since < 0) continue;
            if (since < 6) { // the flash where the fists meet
                float left = 1F - since / 6F;
                Effects.sprite(pose, buffers, camera, 0, 64F, 24F, 40F + since * 9F, 0, 5, 2, (int) (255 * left));
                Effects.sprite(pose, buffers, camera, 0, 64F, 25F, 56F * left + 8F, since * 25F + i * 40F, 2, 2,
                        (int) (255 * left));
            }
            if (since < 18) { // a ring thrown off each thump, one after another
                float left = 1F - since / 18F;
                halo(pose, buffers, camera, 0, 62F, -14F, 26F + since * 5.5F, 16F, (int) (215 * left));
                halo(pose, buffers, camera, 0, 62F, -15F, 14F + since * 3.5F, 9F, (int) (170 * left));
            }
        }
        float ringing = WarRig.ramp(t, 14, 20) * (1F - WarRig.ramp(t, 36, 46));
        if (ringing > 0) {
            for (int i = 0; i < 3; i++) {
                float at = Mth.frac(t / 15F + i / 3F);
                halo(pose, buffers, camera, 0, 60F, -18F, 34F + at * 62F, 13F, (int) (180 * ringing * (1F - at)));
            }
            shockwave(pose, buffers, 0, 0.14F, 0, 2.2F + Mth.frac(t / 10F) * 2.2F, ringing * (1F - Mth.frac(t / 10F)), false,
                    150, 225, 255);
        }
        float burst = t - (WarSpec.SLAM - 4);
        if (burst < 0) return;
        if (burst < 12) {
            float left = 1F - burst / 12F;
            Effects.sprite(pose, buffers, camera, 0, 62F, 6F, 130F + burst * 8F, 0, 5, 2, (int) (255 * left));
            for (int i = 0; i < 44; i++) { // white streaks flying out of it
                float round = Effects.hash(i * 7) * Mth.TWO_PI, rise = Effects.hash(i * 11) * 2F - 0.6F;
                float far = 14F + burst * (4F + Effects.hash(i * 13) * 6F);
                streak(pose, buffers, Mth.cos(round) * far, 62F + rise * far * 0.7F, Mth.sin(round) * far * 0.6F,
                        1F + 0.28F * left, (int) (255 * left));
            }
        }
        // the glow left hanging behind it, dying away through the dance
        float after = 1F - WarRig.ramp(t, WarSpec.SLAM + 4, WarSpec.TWERK_TO);
        if (after > 0) Effects.sprite(pose, buffers, camera, 0, 62F, -24F, 150F, 0, 5, 2, (int) (210 * after));
    }

    /** A short bright dash, lying along the line out from the chest. */
    private static void streak(PoseStack pose, MultiBufferSource buffers, float x, float y, float z, float stretch,
                               int alpha) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose p = pose.last();
        float[] a = blocks(new float[]{x, y, z});
        float[] b = blocks(new float[]{x * stretch, 62F + (y - 62F) * stretch, z * stretch});
        for (float[] side : new float[][]{{0.035F, 0}, {0, 0.035F}}) {
            vertex(out, p, a[0] - side[0], a[1] - side[1], a[2], 235, 250, 255, alpha);
            vertex(out, p, a[0] + side[0], a[1] + side[1], a[2], 235, 250, 255, alpha);
            vertex(out, p, b[0] + side[0], b[1] + side[1], b[2], 150, 215, 255, 0);
            vertex(out, p, b[0] - side[0], b[1] - side[1], b[2], 150, 215, 255, 0);
        }
    }

    /** A soft ring facing the viewer: clear at both edges, brightest in the middle of its band. Sizes in pixels. */
    private static void halo(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float x, float y, float z,
                             float radius, float width, int alpha) {
        if (alpha <= 4) return;
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
        Quaternionf face = pose.last().pose().getUnnormalizedRotation(new Quaternionf()).normalize().conjugate();
        pose.mulPose(face.mul(camera));
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose p = pose.last();
        float[] r = {(radius - width / 2) / 16F, radius / 16F, (radius + width / 2) / 16F};
        int sides = 32;
        for (int band = 0; band < 2; band++) {
            for (int i = 0; i < sides; i++) {
                float a = i * Mth.TWO_PI / sides, b = (i + 1) * Mth.TWO_PI / sides;
                int in = band == 0 ? 0 : alpha, outer = band == 0 ? alpha : 0;
                vertex(out, p, Mth.cos(a) * r[band], Mth.sin(a) * r[band], 0, 130, 210, 255, in);
                vertex(out, p, Mth.cos(b) * r[band], Mth.sin(b) * r[band], 0, 130, 210, 255, in);
                vertex(out, p, Mth.cos(b) * r[band + 1], Mth.sin(b) * r[band + 1], 0, 130, 210, 255, outer);
                vertex(out, p, Mth.cos(a) * r[band + 1], Mth.sin(a) * r[band + 1], 0, 130, 210, 255, outer);
            }
        }
        pose.popPose();
    }

    /** Gathering light at both muzzles, then two thick beams to the mark with a wide flare across the guns. */
    private static void plasma(WarMachine machine, WarRig.Pose p, float body, float t, PoseStack pose,
                               MultiBufferSource buffers, Quaternionf camera) {
        float fired = t - WarSpec.PLASMA_FIRE;
        float charge = WarRig.ramp(t, 18, WarSpec.PLASMA_FIRE);
        float on = fired < 0 ? 0 : Math.min(1F, fired / 3F) * (1F - WarRig.ramp(fired, WarSpec.PLASMA_TICKS, WarSpec.PLASMA_TICKS + 6));
        if (charge <= 0 || fired >= WarSpec.PLASMA_TICKS + 6) return;
        float glowing = fired < 0 ? charge : on;
        float time = machine.tickCount + t;
        Vector3f to = local(machine.aim(), body);
        for (int side = 0; side < 2; side++) {
            float[] m = WarRig.railMuzzle(p, side);
            Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] + 3F, (14F + Mth.sin(time * 2.7F) * 4F) * glowing + 4F,
                    time * 33F, 2 + side, 2, (int) (255 * glowing));
            Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] + 3F, 46F * glowing, 0, 5, 2, (int) (200 * glowing));
            if (on <= 0) continue;
            float dx = to.x - m[0], dy = to.y - m[1], dz = to.z - m[2];
            float length = Mth.sqrt(dx * dx + dy * dy + dz * dz) / 16F;
            pose.pushPose();
            pose.translate(m[0] / 16F, m[1] / 16F, m[2] / 16F);
            pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(dx, dz) * Mth.RAD_TO_DEG)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG)));
            float wide = on * (1F + 0.12F * Mth.sin(time * 5F + side * 2F));
            for (int turn = 0; turn < 2; turn++) { // two sets crossed, so it reads as round
                pose.mulPose(Axis.ZP.rotationDegrees(45F));
                VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
                for (float from = 0; from < length; from += 16F) {
                    float piece = Math.min(16F, length - from);
                    ray(out, pose.last(), from, piece, 0.42F * wide, 40, 110, 255, 70);
                    ray(out, pose.last(), from, piece, 0.24F * wide, 90, 180, 255, 170);
                    ray(out, pose.last(), from, piece, 0.10F * wide, 240, 252, 255, 255);
                }
            }
            for (int i = 0; i < 6; i++) { // knots of light running down it
                float at = Mth.frac(i / 6F + time * 0.11F) * length * 16F;
                Effects.sprite(pose, buffers, camera, 0, 0, at, 16F * wide, time * 20F + i * 60F, 5, 2, 200);
            }
            pose.popPose();
        }
        if (on > 0) {
            float[] a = WarRig.railMuzzle(p, 0), b = WarRig.railMuzzle(p, 1);
            flare(pose, buffers, camera, (a[0] + b[0]) / 2F, (a[1] + b[1]) / 2F, (a[2] + b[2]) / 2F + 4F,
                    (64F + Mth.sin(time * 4F) * 6F) * on, (int) (235 * on));
            Effects.sprite(pose, buffers, camera, to.x, to.y, to.z, 40F * on + Mth.sin(time * 3F) * 6F, time * 47F, 2, 2, 255);
            Effects.sprite(pose, buffers, camera, to.x, to.y, to.z, 70F * on, 0, 5, 2, 210);
        }
    }

    /** The long thin level streak of a lens flare. half is its half length in pixels. */
    private static void flare(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float x, float y, float z,
                              float half, int alpha) {
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
        Quaternionf face = pose.last().pose().getUnnormalizedRotation(new Quaternionf()).normalize().conjugate();
        pose.mulPose(face.mul(camera));
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        PoseStack.Pose p = pose.last();
        float w = half / 16F;
        for (float h : new float[]{0.28F, 0.09F}) {
            int r = h > 0.2F ? 90 : 235, g = h > 0.2F ? 170 : 250;
            for (int end = -1; end <= 1; end += 2) {
                vertex(out, p, 0, h, 0, r, g, 255, alpha);
                vertex(out, p, 0, -h, 0, r, g, 255, alpha);
                vertex(out, p, end * w, -h * 0.1F, 0, r, g, 255, 0);
                vertex(out, p, end * w, h * 0.1F, 0, r, g, 255, 0);
            }
        }
        pose.popPose();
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
    static void glow(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float x, float y, float z,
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
    static void vertex(VertexConsumer out, PoseStack.Pose p, float x, float y, float z, int r, int g, int b, int a) {
        out.addVertex(p, x, y, z).setColor(r, g, b, a).setUv(0.875F, 0.875F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0).setNormal(p, 0, 1, 0);
    }
}
