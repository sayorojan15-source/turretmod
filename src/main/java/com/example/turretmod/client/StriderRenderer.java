package com.example.turretmod.client;

import com.example.turretmod.StriderGait;
import com.example.turretmod.StriderMesh;
import com.example.turretmod.StriderSpec;
import com.example.turretmod.TurretMod;
import com.example.turretmod.WarStrider;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

import java.util.List;

/** Draws the War Strider: legs solved down to where each foot stands, torso turned to the target. */
public class StriderRenderer extends EntityRenderer<WarStrider> {
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/strider.png");

    /** Everything that changes from frame to frame. Positions are model pixels in the body's frame. */
    static final class Pose {
        float hip = StriderSpec.HIP_Y;
        final float[][] ankle = {{-11.5F, StriderSpec.ANKLE, -5F}, {11.5F, StriderSpec.ANKLE, 5F}};
        final float[] footYaw = new float[2];
        float twist, pitch, sight, spin, time, slump;
        float lobKick;
        boolean firing;
    }

    public StriderRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 1.6F;
    }

    @Override
    public ResourceLocation getTextureLocation(WarStrider strider) {
        return TEXTURE;
    }

    static void part(String name, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose last = pose.last();
        for (StriderMesh.Quad q : StriderMesh.part(name)) {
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

    /** Puts the origin at a, with -y pointing to b and +z kept forward. */
    private static void bone(PoseStack pose, float ax, float ay, float az, float bx, float by, float bz) {
        float yx = ax - bx, yy = ay - by, yz = az - bz;
        float l = Mth.sqrt(yx * yx + yy * yy + yz * yz);
        yx /= l; yy /= l; yz /= l;
        float xx = 1 - yx * yx, xy = -yx * yy, xz = -yx * yz;
        float n = Mth.sqrt(xx * xx + xy * xy + xz * xz);
        xx /= n; xy /= n; xz /= n;
        float zx = xy * yz - xz * yy, zy = xz * yx - xx * yz, zz = xx * yy - xy * yx;
        move(pose, ax, ay, az);
        pose.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(xx, xy, xz, yx, yy, yz, zx, zy, zz)));
    }

    static void model(int rank, Pose s, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                      Quaternionf camera) {
        double[] knee = new double[2];
        for (int i = 0; i < 2; i++) {
            float side = i == 0 ? -1F : 1F;
            float hx = side * StriderSpec.HIP_X, ax = s.ankle[i][0], ay = s.ankle[i][1], az = s.ankle[i][2];
            StriderGait.knee(0, s.hip, az, ay, knee);
            float kx = (hx + ax) / 2F, ky = (float) knee[1], kz = (float) knee[0];
            pose.pushPose();
            bone(pose, hx, s.hip, 0, kx, ky, kz);
            if (rank >= 4) part("kneeguard4", pose, buffers, light, overlay);
            pose.scale(side, 1F, 1F); // the thigh's outer face differs
            part("thigh", pose, buffers, light, overlay);
            pose.popPose();
            pose.pushPose();
            bone(pose, kx, ky, kz, ax, ay, az);
            part("shin", pose, buffers, light, overlay);
            if (rank >= 5) part("shinguard5", pose, buffers, light, overlay);
            pose.popPose();
            pose.pushPose();
            move(pose, ax, ay, az);
            pose.mulPose(Axis.YP.rotationDegrees(-s.footYaw[i]));
            part("foot", pose, buffers, light, overlay);
            pose.popPose();
        }

        pose.pushPose();
        move(pose, 0, s.hip - StriderSpec.HIP_Y, 0);
        part("pelvis", pose, buffers, light, overlay);
        pose.mulPose(Axis.YP.rotationDegrees(-s.twist));
        if (s.slump > 0) { // collapsing
            move(pose, 0, 43, 0);
            pose.mulPose(Axis.XP.rotationDegrees(s.slump * 28F));
            pose.mulPose(Axis.ZP.rotationDegrees(s.slump * 17F));
            move(pose, 0, -43, 0);
        }
        part("hull", pose, buffers, light, overlay);
        for (int l = 2; l <= rank; l++) part("armor" + l, pose, buffers, light, overlay);
        pose.pushPose();
        move(pose, 7, 63, -2);
        pose.mulPose(Axis.YP.rotationDegrees(s.sight));
        part("sight", pose, buffers, light, overlay);
        pose.popPose();
        weapons(rank, s, pose, buffers, light, overlay, camera);
        pose.popPose();
    }

    private static void weapons(int rank, Pose s, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                                Quaternionf camera) {
        List<StriderSpec.Weapon> weapons = StriderSpec.weapons(rank);
        for (int side = -1; side <= 1; side += 2) {
            int guns = 0;
            for (StriderSpec.Weapon w : weapons) if (w.type() != StriderSpec.GRENADE && Math.signum(w.x()) == side) guns++;
            if (guns == 0) continue;
            pose.pushPose();
            pose.scale(-side, 1F, 1F); // pylons are modelled for the right side
            part("pylon", pose, buffers, light, overlay);
            if (guns == 2) part(rank >= 5 ? "pylon_stack" : "pylon_double", pose, buffers, light, overlay);
            pose.popPose();
        }
        int index = 0;
        for (StriderSpec.Weapon w : weapons) {
            index++;
            pose.pushPose();
            if (w.type() == StriderSpec.GRENADE) part("mk19_mount", pose, buffers, light, overlay);
            move(pose, w.x(), w.y(), w.z());
            pose.mulPose(Axis.XP.rotationDegrees(s.pitch));
            if (w.type() == StriderSpec.MG) {
                float cycle = Mth.frac((s.time + index * 2F) / 4F); // the two guns take turns
                if (s.firing) move(pose, 0, 0, -1.8F * (1F - cycle));
                part("mg", pose, buffers, light, overlay);
                if (s.firing && cycle < 0.4F && camera != null) flash(pose, buffers, camera, 0.3F, w.muzzle(), 7F, index);
            } else if (w.type() == StriderSpec.MINIGUN) {
                if (s.firing) move(pose, Mth.sin(s.time * 9F + index) * 0.2F, 0, -0.7F - Mth.sin(s.time * 7F) * 0.4F);
                part("minigun", pose, buffers, light, overlay);
                pose.mulPose(Axis.ZP.rotationDegrees(s.spin));
                part("barrels", pose, buffers, light, overlay);
                if (s.firing && camera != null) flash(pose, buffers, camera, 0F, w.muzzle(), 9F + (int) s.time % 2 * 3F, index);
            } else {
                move(pose, 0, 0, -3F * s.lobKick);
                part("mk19", pose, buffers, light, overlay);
                if (s.lobKick > 0.4F && camera != null) flash(pose, buffers, camera, 0.4F, w.muzzle(), 8F, index);
            }
            pose.popPose();
        }
    }

    private static void flash(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float y, float z,
                              float size, int seed) {
        float roll = seed * 67F + (System.nanoTime() / 40_000_000L) % 7 * 51F;
        Effects.tongue(pose, buffers, 0, y, z, size * 1.6F, size * 0.6F, roll, 0);
        Effects.sprite(pose, buffers, camera, 0, y, z + 1F, size, roll, seed & 1, 2, 255);
    }

    @Override
    public void render(WarStrider strider, float entityYaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float body = Mth.rotLerp(partial, strider.yBodyRotO, strider.yBodyRot);
        float head = Mth.rotLerp(partial, strider.yHeadRotO, strider.yHeadRot);
        double x = Mth.lerp(partial, strider.xo, strider.getX());
        double y = Mth.lerp(partial, strider.yo, strider.getY());
        double z = Mth.lerp(partial, strider.zo, strider.getZ());

        Pose s = new Pose();
        s.time = strider.tickCount + partial;
        s.firing = strider.firing() && strider.isAlive();
        float idle = s.firing ? 0F : Mth.sin(s.time * 0.02F) * 4F; // the torso never sits quite still
        s.twist = Mth.clamp(Mth.wrapDegrees(head - body), -75F, 75F) + idle;
        s.pitch = Mth.clamp(Mth.lerp(partial, strider.xRotO, strider.getXRot()), -30F, 30F)
                + (s.firing ? 0F : Mth.sin(s.time * 0.045F) * 1.2F);
        s.sight = s.firing ? 0F : Mth.sin(s.time * 0.028F) * 70F;
        s.spin = Mth.lerp(partial, strider.oldSpinAngle, strider.spinAngle);
        s.lobKick = Math.max(0F, 1F - (strider.lobAge + partial) / 7F);

        float cos = Mth.cos(body * Mth.DEG_TO_RAD), sin = Mth.sin(body * Mth.DEG_TO_RAD);
        float low = 0F;
        for (int i = 0; i < 2; i++) {
            StriderGait.Foot f = strider.gait.feet[i];
            float dx = (float) (Mth.lerp(partial, f.oldX, f.x) - x), dz = (float) (Mth.lerp(partial, f.oldZ, f.z) - z);
            s.ankle[i][0] = (dx * cos + dz * sin) * 16F;
            s.ankle[i][2] = (-dx * sin + dz * cos) * 16F;
            s.ankle[i][1] = (float) (Mth.lerp(partial, f.oldY, f.y) - y) * 16F + StriderSpec.ANKLE;
            s.footYaw[i] = Mth.wrapDegrees(Mth.rotLerp(partial, f.oldYaw, f.yaw) - body);
            if (!f.stepping()) low = Math.min(low, s.ankle[i][1] - StriderSpec.ANKLE);
        }
        // Hips follow the lower foot down, and never rise so high that a leg cannot reach.
        float hip = StriderSpec.HIP_Y + Mth.clamp(low, -14F, 0F) + Mth.sin(s.time * 0.07F) * 0.35F;
        float reach = StriderSpec.THIGH + StriderSpec.SHIN - 0.4F;
        for (int i = 0; i < 2; i++) {
            float side = i == 0 ? -StriderSpec.HIP_X : StriderSpec.HIP_X;
            float across = s.ankle[i][0] - side, along = s.ankle[i][2];
            float flat = across * across + along * along;
            hip = Math.min(hip, s.ankle[i][1] + Mth.sqrt(Math.max(0F, reach * reach - flat)));
        }
        if (strider.deathTime > 0) {
            s.slump = Math.min(1F, (strider.deathTime + partial) / 18F);
            hip = Mth.lerp(s.slump * s.slump, hip, 18F);
        }
        s.hip = Math.max(16F, hip);

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body));
        model(strider.rank(), s, pose, buffers, light, LivingEntityRenderer.getOverlayCoords(strider, 0F),
                entityRenderDispatcher.cameraOrientation());
        pose.popPose();
        super.render(strider, entityYaw, partial, pose, buffers, light);
    }
}
