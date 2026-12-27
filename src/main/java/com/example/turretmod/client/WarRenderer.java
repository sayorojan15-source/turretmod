package com.example.turretmod.client;

import com.example.turretmod.TurretMod;
import com.example.turretmod.WarGait;
import com.example.turretmod.WarMachine;
import com.example.turretmod.WarMesh;
import com.example.turretmod.WarRig;
import com.example.turretmod.WarSpec;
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

/** Draws War Machine X from its rig, with its flame stream, muzzle flashes and rail beams. */
public class WarRenderer extends EntityRenderer<WarMachine> {
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/war_machine.png");
    private static final int BEAM_TICKS = 14;

    public WarRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 2F;
    }

    @Override
    public ResourceLocation getTextureLocation(WarMachine machine) {
        return TEXTURE;
    }

    /** The pose this frame: the gait underneath, then the arrival or the ability on top. */
    private static WarRig.Pose pose(WarMachine machine, float partial, float body) {
        WarRig.Pose p = new WarRig.Pose();
        float time = machine.tickCount + partial;
        float since = machine.age() + partial - WarSpec.LANDED;
        boolean dying = machine.deathTime > 0;

        if (since >= 0) { // feet where the gait has planted them
            double x = Mth.lerp(partial, machine.xo, machine.getX());
            double y = Mth.lerp(partial, machine.yo, machine.getY());
            double z = Mth.lerp(partial, machine.zo, machine.getZ());
            float cos = Mth.cos(body * Mth.DEG_TO_RAD), sin = Mth.sin(body * Mth.DEG_TO_RAD);
            float low = 0F;
            int swinging = -1;
            for (int i = 0; i < 2; i++) {
                WarGait.Foot f = machine.gait.feet[i];
                float dx = (float) (Mth.lerp(partial, f.oldX, f.x) - x), dz = (float) (Mth.lerp(partial, f.oldZ, f.z) - z);
                p.ankle[i][0] = (dx * cos + dz * sin) * 16F;
                p.ankle[i][2] = (-dx * sin + dz * cos) * 16F;
                p.ankle[i][1] = (float) (Mth.lerp(partial, f.oldY, f.y) - y) * 16F + WarRig.ANKLE;
                p.footYaw[i] = Mth.wrapDegrees(Mth.rotLerp(partial, f.oldYaw, f.yaw) - body);
                if (f.stepping()) swinging = i;
                else low = Math.min(low, p.ankle[i][1] - WarRig.ANKLE);
            }
            p.hip += Mth.clamp(low, -14F, 0F);
            if (swinging >= 0) WarRig.walk(p, swinging, machine.gait.feet[swinging].phase(partial));
        }
        p.hip += Mth.sin(time * 0.07F) * 0.5F; // breathing
        p.lean += Mth.sin(time * 0.045F) * 0.8F;

        float head = Mth.rotLerp(partial, machine.yHeadRotO, machine.yHeadRot);
        if (machine.action() == WarSpec.NONE) p.twist += Mth.clamp(Mth.wrapDegrees(head - body), -50F, 50F);
        if (since < WarSpec.SETTLE) WarRig.arrive(p, since);
        else WarRig.act(p, machine.action(), machine.actionAge(partial), machine.elevation());

        if (dying) { // buckles at the knees and pitches forward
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
    public void render(WarMachine machine, float entityYaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (machine.age() < WarSpec.COUNTDOWN) return; // not here yet
        float body = Mth.rotLerp(partial, machine.yBodyRotO, machine.yBodyRot);
        WarRig.Pose p = pose(machine, partial, body);
        int overlay = LivingEntityRenderer.getOverlayCoords(machine, 0F);
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body));
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        for (WarRig.Placed placed : WarRig.build(p)) part(placed.part(), placed.m(), pose.last(), out, light, overlay);

        int action = machine.action();
        float t = machine.actionAge(partial);
        if (machine.deathTime == 0) {
            if (machine.age() < WarSpec.LANDED) thrusters(machine, partial, pose, buffers);
            if (action == WarSpec.FLAME && t >= WarSpec.FLAME_FROM && t < WarSpec.duration(action) - 8) {
                flame(machine, p, body, partial, pose, buffers, camera);
            } else if (action == WarSpec.ROCKETS) {
                for (int i = 0; i < WarSpec.ROCKET_COUNT; i++) {
                    float since = t - (WarSpec.ROCKET_FIRST + i * WarSpec.ROCKET_GAP);
                    if (since < 0 || since >= 3) continue;
                    float[] m = WarRig.podMouth(p, i % 2, i / 2);
                    Effects.sprite(pose, buffers, camera, m[0], m[1], m[2] + 3F, 16F, i * 67F, 0, 2, 230);
                }
            } else if (action == WarSpec.RAIL) {
                rails(machine, p, body, t, pose, buffers, camera);
            }
        }
        pose.popPose();
        super.render(machine, entityYaw, partial, pose, buffers, light);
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
        for (int i = 0; i < 4; i++) {
            float start = reach * i * 0.21F, wide = 10F + i * 11F;
            Effects.tongue(pose, buffers, 0, 0, start, reach * 0.4F, wide, time * (31F + i * 13F), 0);
        }
        for (int i = 0; i < 14; i++) { // rolling puffs that travel down the stream
            float at = Mth.frac(i / 14F + time * 0.09F);
            float spread = at * 16F;
            Effects.sprite(pose, buffers, camera, (Effects.hash(i * 7) - 0.5F) * spread,
                    (Effects.hash(i * 13) - 0.5F) * spread, at * reach, 7F + at * 34F, i * 51F + time * 9F,
                    i & 1, 2, (int) (235 * (1F - at * 0.6F)));
        }
        Effects.sprite(pose, buffers, camera, 0, 0, 2F, 14F, time * 40F, 0, 2, 255);
        pose.popPose();
    }

    private static void rails(WarMachine machine, WarRig.Pose p, float body, float t, PoseStack pose,
                              MultiBufferSource buffers, Quaternionf camera) {
        float time = machine.tickCount + t;
        float since = t - WarSpec.RAIL_FIRE;
        for (int side = 0; side < 2; side++) {
            float[] m = WarRig.railMuzzle(p, side);
            if (since < 0 && t > 6) { // blue light gathering between the rails
                float charge = (t - 6F) / (WarSpec.RAIL_FIRE - 6F);
                float size = 5F + 20F * charge + Mth.sin(time * 2F) * 2F * charge;
                glow(pose, buffers, camera, m[0], m[1], m[2], size);
            } else if (since >= 0 && since < BEAM_TICKS) {
                float left = 1F - since / BEAM_TICKS;
                Vector3f to = local(machine.aim(), body);
                beam(pose, buffers, m, new float[]{to.x, to.y, to.z}, left);
                glow(pose, buffers, camera, m[0], m[1], m[2], 46F * left);
                glow(pose, buffers, camera, to.x, to.y, to.z, 56F * left);
            }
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

    /** A white core in a blue sheath, as two crossed strips. */
    private static void beam(PoseStack pose, MultiBufferSource buffers, float[] from, float[] to, float left) {
        float dx = to[0] - from[0], dy = to[1] - from[1], dz = to[2] - from[2];
        float length = Mth.sqrt(dx * dx + dy * dy + dz * dz) / 16F;
        if (length < 0.3F) return;
        pose.pushPose();
        pose.translate(from[0] / 16F, from[1] / 16F, from[2] / 16F);
        pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(dx, dz) * Mth.RAD_TO_DEG)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG)));
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        ray(out, pose.last(), length, 0.5F * left, 30, 90, 255, (int) (140 * left));
        ray(out, pose.last(), length, 0.24F * left, 80, 180, 255, (int) (230 * left));
        ray(out, pose.last(), length, 0.09F * left, 240, 252, 255, 255);
        pose.popPose();
    }

    private static void ray(VertexConsumer out, PoseStack.Pose p, float length, float half, int r, int g, int b, int a) {
        float[][] quads = {{0, half, 0, 0, -half, 0, 0, -half, length, 0, half, length},
                {half, 0, 0, -half, 0, 0, -half, 0, length, half, 0, length}};
        for (float[] q : quads) {
            for (int i = 0; i < 4; i++) vertex(out, p, q[i * 3], q[i * 3 + 1], q[i * 3 + 2], r, g, b, a);
        }
    }

    /** Samples the middle of the plain white tile, so the vertex colour is the colour seen. */
    private static void vertex(VertexConsumer out, PoseStack.Pose p, float x, float y, float z, int r, int g, int b, int a) {
        out.addVertex(p, x, y, z).setColor(r, g, b, a).setUv(0.875F, 0.875F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0).setNormal(p, 0, 1, 0);
    }
}
