package com.example.turretmod.client;

import com.example.turretmod.BehemothMesh;
import com.example.turretmod.BehemothSpec;
import com.example.turretmod.BehemothTank;
import com.example.turretmod.TankMotion;
import com.example.turretmod.TurretMod;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws a Behemoth: track units on the ground, the hull sprung above them, the turret turning by itself. */
public class BehemothRenderer extends EntityRenderer<BehemothTank> {
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/behemoth.png");
    private static final int BEAM_TICKS = 14;
    private static final double FAR = 48 * 48; // beyond this the tracks are drawn as one still piece

    public BehemothRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 2.2F;
    }

    @Override
    public ResourceLocation getTextureLocation(BehemothTank tank) {
        return TEXTURE;
    }

    static void part(String name, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose last = pose.last();
        for (BehemothMesh.Quad q : BehemothMesh.part(name)) {
            for (int i = 0; i < 4; i++) {
                out.addVertex(last, q.p()[i * 3] / 16F, q.p()[i * 3 + 1] / 16F, q.p()[i * 3 + 2] / 16F)
                        .setColor(255, 255, 255, 255).setUv(q.uv()[i * 2], q.uv()[i * 2 + 1]).setOverlay(overlay)
                        .setLight(q.glow() ? 0xF000F0 : light).setNormal(last, q.nx(), q.ny(), q.nz());
            }
        }
    }

    private static void move(PoseStack pose, float x, float y, float z) {
        pose.translate(x / 16F, y / 16F, z / 16F);
    }

    private static float mix(float partial, float old, float now) {
        return Mth.lerp(partial, old, now);
    }

    @Override
    public boolean shouldRender(BehemothTank tank, Frustum frustum, double x, double y, double z) {
        return tank.shotAge < BEAM_TICKS && tank.laser() || super.shouldRender(tank, frustum, x, y, z);
    }

    private void tracks(BehemothTank tank, TankMotion.State o, TankMotion.State n, float partial, String s,
                        PoseStack pose, MultiBufferSource buffers, int light, int overlay, boolean near) {
        for (int u = 0; u < 4; u++) {
            boolean left = TankMotion.UNIT_X[u] > 0;
            float travel = left ? mix(partial, o.trackLeft, n.trackLeft) : mix(partial, o.trackRight, n.trackRight);
            float[] dent = new float[3];
            for (int w = 0; w < 3; w++) dent[w] = mix(partial, o.dent[u][w], n.dent[u][w]);
            pose.pushPose();
            move(pose, TankMotion.UNIT_X[u], mix(partial, o.lift[u], n.lift[u]), TankMotion.UNIT_Z[u]);
            move(pose, 0, TankMotion.RADIUS, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-mix(partial, o.tilt[u], n.tilt[u])));
            move(pose, 0, -TankMotion.RADIUS, 0);
            part("unit" + s + (left ? "_left" : "_right"), pose, buffers, light, overlay);
            if (u >= 2) part("podsign" + s + (left ? "_left" : "_right"), pose, buffers, light, overlay);
            if (!near) {
                part("track_far", pose, buffers, light, overlay);
                pose.popPose();
                continue;
            }
            float roll = (float) Math.toDegrees(travel / TankMotion.RADIUS);
            for (int w = 0; w < 3; w++) {
                pose.pushPose();
                move(pose, 0, TankMotion.RADIUS + dent[w], (w - 1) * TankMotion.WHEEL_SPACING);
                pose.mulPose(Axis.XP.rotationDegrees(roll));
                part("wheel" + s, pose, buffers, light, overlay);
                pose.popPose();
            }
            for (int k = 0; k < TankMotion.LINKS; k++) {
                float[] p = TankMotion.loop(travel + k * TankMotion.LOOP / TankMotion.LINKS);
                float bend = TankMotion.dentAt(dent, p[0]) * Math.max(0F, 1F - p[1] / (2F * TankMotion.RADIUS));
                pose.pushPose();
                move(pose, 0, p[1] + bend, p[0]);
                pose.mulPose(Axis.XP.rotationDegrees(p[2]));
                part("link", pose, buffers, light, overlay);
                pose.popPose();
            }
            pose.popPose();
        }
    }

    /** How far a barrel is thrown back, in pixels: instant, then eased home. */
    private static float kick(float age, float far, float time) {
        if (age < 0 || age >= time) return 0F;
        float t = age / time;
        return far * (t < 0.12F ? t / 0.12F : (1F - (t - 0.12F) / 0.88F) * (1F - (t - 0.12F) / 0.88F));
    }

    private void turret(BehemothTank tank, float partial, String s, PoseStack pose, MultiBufferSource buffers,
                        int light, int overlay, Quaternionf camera) {
        int rank = tank.rank();
        boolean laser = tank.laser();
        float age = tank.shotAge + partial;
        float charge = tank.charging() ? Math.min(1F, (tank.chargeAge + partial) / BehemothSpec.CHARGE_TICKS) : 0F;
        move(pose, 0, 0, -kick(age, laser ? 3.5F : 1.8F, laser ? 24F : 12F));
        if (laser) part("turret_laser", pose, buffers, light, overlay);
        else if (rank >= 4) part("turret4_std", pose, buffers, light, overlay);
        else {
            part("turret1", pose, buffers, light, overlay);
            if (rank >= 2) part("sensor2", pose, buffers, light, overlay);
            if (rank >= 3) part("armor3", pose, buffers, light, overlay);
        }
        float pitch = Mth.lerp(partial, tank.oldPitch, tank.pitch);
        int barrels = BehemothSpec.barrels(laser, rank);
        for (int b = 0; b < barrels; b++) {
            // The second barrel of a burst fires a moment after the first; each recoils on its own.
            float since = barrels == 1 ? age : b == tank.barrel ? age
                    : tank.barrel == 1 ? age + BehemothSpec.BURST_GAP : 1000F;
            pose.pushPose();
            move(pose, BehemothSpec.barrelX(laser, rank, b), BehemothSpec.BARREL_Y, 8F);
            pose.mulPose(Axis.XP.rotationDegrees(-pitch));
            move(pose, 0, 0, -8F - kick(since, laser ? 7F : 6F, laser ? 30F : 14F));
            if (!laser) {
                part(rank >= 4 ? "barrel2" : "barrel1", pose, buffers, light, overlay);
                if (since >= 0 && since < 4F) flash(pose, buffers, camera, BehemothSpec.muzzle(false, rank), 20F - since * 3F, 0);
            } else if (rank == 1) {
                part("laser1", pose, buffers, light, overlay);
            } else {
                // The rails spread as the charge builds and snap shut on firing.
                float spread = 2.2F * charge + kick(age, 2.5F, 20F);
                for (int side = -1; side <= 1; side += 2) {
                    pose.pushPose();
                    move(pose, side * (BehemothSpec.RAIL_X + spread), 0, 0);
                    part("rail", pose, buffers, light, overlay);
                    pose.popPose();
                }
            }
            if (laser && charge > 0F) {
                float z = BehemothSpec.muzzle(true, rank);
                float size = 6F + 22F * charge + Mth.sin((tank.tickCount + partial) * 2F) * 2F * charge;
                Effects.sprite(pose, buffers, camera, 0, 0, z, size, (tank.tickCount + partial) * 23F, 4, 2, 235);
                Effects.sprite(pose, buffers, camera, 0, 0, z, size * 0.45F, -(tank.tickCount + partial) * 41F, 0, 2, 255);
            }
            pose.popPose();
        }
        if (laser && rank >= 2) part("emitters", pose, buffers, light, overlay);
        if (!laser && rank >= 5) {
            float rocket = tank.rocketAge + partial;
            pose.pushPose();
            move(pose, 0, 0, -kick(rocket, 1.6F, 5F));
            part("pods", pose, buffers, light, overlay);
            if (rocket < 3F) {
                for (int side = -1; side <= 1; side += 2) {
                    Effects.sprite(pose, buffers, camera, side * 19F, 8F, 12F, 9F, rocket * 60F, 0, 2, 220);
                }
            }
            pose.popPose();
            part("mgpost", pose, buffers, light, overlay);
            pose.pushPose();
            move(pose, 0, 24F, -19F);
            float own = tank.mgFiring()
                    ? Mth.wrapDegrees(tank.mgYaw() - Mth.rotLerp(partial, tank.oldTurretYaw, tank.turretYaw)) : 0F;
            pose.mulPose(Axis.YP.rotationDegrees(-own));
            if (tank.mgFiring()) move(pose, 0, 0, -(tank.tickCount % 2) * 1.2F);
            part("mg", pose, buffers, light, overlay);
            if (tank.mgFiring()) flash(pose, buffers, camera, 15F, 8F + tank.tickCount % 2 * 3F, 4);
            pose.popPose();
        }
    }

    private static void flash(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float z, float size, int y) {
        float roll = (System.nanoTime() / 40_000_000L) % 7 * 51F;
        Effects.tongue(pose, buffers, 0, y, z, size * 1.8F, size * 0.6F, roll, 0);
        Effects.sprite(pose, buffers, camera, 0, y, z + 2F, size, roll, 0, 2, 255);
    }

    @Override
    public void render(BehemothTank tank, float entityYaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float body = Mth.rotLerp(partial, tank.yRotO, tank.getYRot());
        float aim = Mth.rotLerp(partial, tank.oldTurretYaw, tank.turretYaw);
        TankMotion.State o = tank.motion.old, n = tank.motion.now;
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        int overlay = LivingEntityRenderer.getOverlayCoords(tank, 0F);
        String s = tank.laser() ? "_laser" : "_std";
        boolean near = entityRenderDispatcher.distanceToSqr(tank) < FAR;

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body));
        // Recoil throws the whole vehicle, tracks and all.
        move(pose, mix(partial, o.backX, n.backX), 0, mix(partial, o.backZ, n.backZ));
        tracks(tank, o, n, partial, s, pose, buffers, light, overlay, near);

        // The hull rides above on its springs, and rocks about its own middle.
        float back = mix(partial, o.kickPitch, n.kickPitch), side = mix(partial, o.kickRoll, n.kickRoll);
        float idle = Mth.sin((tank.tickCount + partial) * 1.7F) * 0.12F; // engine tremor
        move(pose, 0, mix(partial, o.heave, n.heave) + idle + 14F, 0);
        pose.mulPose(Axis.XP.rotationDegrees(-(mix(partial, o.pitch, n.pitch) + back)));
        pose.mulPose(Axis.ZP.rotationDegrees(mix(partial, o.roll, n.roll) + side));
        move(pose, mix(partial, o.backX, n.backX) * 0.5F, -14F, mix(partial, o.backZ, n.backZ) * 0.5F);
        part("hull" + s, pose, buffers, light, overlay);
        if (!tank.laser() && tank.rank() >= 3) part("skirt3", pose, buffers, light, overlay);
        move(pose, 0, BehemothSpec.TURRET_Y, BehemothSpec.TURRET_Z);
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.wrapDegrees(aim - body)));
        turret(tank, partial, s, pose, buffers, light, overlay, camera);
        pose.popPose();

        if (tank.laser() && tank.shotAge + partial < BEAM_TICKS) beam(tank, partial, aim, body, pose, buffers, camera);
        super.render(tank, entityYaw, partial, pose, buffers, light);
    }

    /** The shot itself: a white core in a red sheath that thins away, with flares at both ends. */
    private void beam(BehemothTank tank, float partial, float aim, float body, PoseStack pose,
                      MultiBufferSource buffers, Quaternionf camera) {
        double[] m = BehemothSpec.turretPoint(0F, BehemothSpec.BARREL_Y, BehemothSpec.muzzle(true, tank.rank()), body, aim);
        Vector3f end = tank.beam();
        Vec3 from = new Vec3(m[0], m[1], m[2]), to = new Vec3(end.x, end.y, end.z);
        Vec3 way = to.subtract(from);
        double length = way.length();
        if (length < 0.5) return;
        float left = 1F - (tank.shotAge + partial) / BEAM_TICKS;
        pose.pushPose();
        pose.translate(from.x, from.y, from.z);
        pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(way.x, way.z) * Mth.RAD_TO_DEG)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG)));
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
        ray(out, pose.last(), (float) length, 0.55F * left, 255, 40, 30, (int) (150 * left));
        ray(out, pose.last(), (float) length, 0.26F * left, 255, 120, 90, (int) (220 * left));
        ray(out, pose.last(), (float) length, 0.1F * left, 255, 255, 255, 255);
        Effects.sprite(pose, buffers, camera, 0, 0, 0, 44F * left, tank.tickCount * 31F, 4, 2, (int) (255 * left));
        Effects.sprite(pose, buffers, camera, 0, 0, (float) length * 16F, 70F * left, tank.tickCount * -47F, 4, 2,
                (int) (255 * left));
        Effects.sprite(pose, buffers, camera, 0, 0, (float) length * 16F, 40F * left, tank.tickCount * 19F, 0, 2,
                (int) (255 * left));
        pose.popPose();
    }

    /** Two crossed strips along +z, sampling the plain white-hot tile and tinting it. */
    private static void ray(VertexConsumer out, PoseStack.Pose p, float length, float half, int r, int g, int b, int a) {
        float u0 = 0.80F, u1 = 0.90F, v0 = 0.80F, v1 = 0.90F; // inside the last tile
        float[][] quads = {{0, half, 0, 0, -half, 0, 0, -half, length, 0, half, length},
                {half, 0, 0, -half, 0, 0, -half, 0, length, half, 0, length}};
        for (float[] q : quads) {
            for (int i = 0; i < 4; i++) {
                out.addVertex(p, q[i * 3], q[i * 3 + 1], q[i * 3 + 2]).setColor(r, g, b, a)
                        .setUv(i < 2 ? u0 : u1, i == 0 || i == 3 ? v0 : v1).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(0xF000F0).setNormal(p, 0, 1, 0);
            }
        }
    }
}
