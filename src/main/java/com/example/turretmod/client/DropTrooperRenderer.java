package com.example.turretmod.client;

import com.example.turretmod.DropTrooper;
import com.example.turretmod.TrooperMesh;
import com.example.turretmod.TurretMod;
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

/**
 * Poses the drop trooper's armoured model the way the barracks units are posed: it faces +z, the gun
 * is placed first and both arms reach for it. Units are model pixels.
 */
public class DropTrooperRenderer extends EntityRenderer<DropTrooper> {
    private static final float UPPER = TrooperMesh.UPPER, LOWER = TrooperMesh.LOWER, SCALE = 1F;
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/drop_trooper.png");

    private PoseStack pose;
    private MultiBufferSource buffers;
    private int light, overlay;

    public DropTrooperRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.6F;
    }

    @Override
    public ResourceLocation getTextureLocation(DropTrooper trooper) {
        return TEXTURE;
    }

    private void part(String name) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose last = pose.last();
        for (TrooperMesh.Quad q : TrooperMesh.part(name)) {
            for (int i = 0; i < 4; i++) {
                out.addVertex(last, q.p()[i * 3] / 16F, q.p()[i * 3 + 1] / 16F, q.p()[i * 3 + 2] / 16F)
                        .setColor(255, 255, 255, 255).setUv(q.uv()[i * 2], q.uv()[i * 2 + 1]).setOverlay(overlay)
                        .setLight(q.glow() ? 0xF000F0 : light).setNormal(last, q.nx(), q.ny(), q.nz());
            }
        }
    }

    private void joint(float x, float y, float z) {
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
    }

    private void turnX(float degrees) { pose.mulPose(Axis.XP.rotationDegrees(degrees)); }
    private void turnY(float degrees) { pose.mulPose(Axis.YP.rotationDegrees(degrees)); }
    private void turnZ(float degrees) { pose.mulPose(Axis.ZP.rotationDegrees(degrees)); }

    /** Rotates {x, y, z} about z, then x, then y, the order the pose stack applies them. */
    private static float[] turn(float x, float y, float z, float roll, float pitch, float yaw) {
        float c = Mth.cos(roll * Mth.DEG_TO_RAD), s = Mth.sin(roll * Mth.DEG_TO_RAD);
        float x1 = x * c - y * s, y1 = x * s + y * c;
        c = Mth.cos(pitch * Mth.DEG_TO_RAD);
        s = Mth.sin(pitch * Mth.DEG_TO_RAD);
        float y2 = y1 * c - z * s, z2 = y1 * s + z * c;
        c = Mth.cos(yaw * Mth.DEG_TO_RAD);
        s = Mth.sin(yaw * Mth.DEG_TO_RAD);
        return new float[]{x1 * c + z2 * s, y2, -x1 * s + z2 * c};
    }

    /** Two bone reach from a shoulder to a hand position. */
    private void arm(float[] shoulder, float[] hand, int side) {
        float dx = hand[0] - shoulder[0], dy = hand[1] - shoulder[1], dz = hand[2] - shoulder[2];
        float length = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = dx / length, ny = dy / length, nz = dz / length;
        length = Mth.clamp(length, Math.abs(UPPER - LOWER) + 0.3F, UPPER + LOWER - 0.02F);
        float cos = Mth.clamp((UPPER * UPPER + length * length - LOWER * LOWER) / (2F * UPPER * length), -1F, 1F);
        float sin = Mth.sqrt(1F - cos * cos);
        float px = side * 0.75F, py = -0.7F, pz = -0.45F, dot = px * nx + py * ny + pz * nz; // elbows out and down
        px -= nx * dot;
        py -= ny * dot;
        pz -= nz * dot;
        float p = Mth.sqrt(px * px + py * py + pz * pz);
        float ex = shoulder[0] + nx * UPPER * cos + px / p * UPPER * sin;
        float ey = shoulder[1] + ny * UPPER * cos + py / p * UPPER * sin;
        float ez = shoulder[2] + nz * UPPER * cos + pz / p * UPPER * sin;
        String suffix = side > 0 ? "_l" : "_r";
        bone(shoulder[0], shoulder[1], shoulder[2], ex, ey, ez, "uparm" + suffix);
        bone(ex, ey, ez, shoulder[0] + nx * length, shoulder[1] + ny * length, shoulder[2] + nz * length,
                "forearm" + suffix);
    }

    private void bone(float ax, float ay, float az, float bx, float by, float bz, String name) {
        float yx = ax - bx, yy = ay - by, yz = az - bz;
        float l = Mth.sqrt(yx * yx + yy * yy + yz * yz);
        yx /= l; yy /= l; yz /= l;
        float xx = 1 - yx * yx, xy = -yx * yy, xz = -yx * yz;
        float n = Mth.sqrt(xx * xx + xy * xy + xz * xz);
        xx /= n; xy /= n; xz /= n;
        float zx = xy * yz - xz * yy, zy = xz * yx - xx * yz, zz = xx * yy - xy * yx;
        joint(ax, ay, az);
        pose.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(xx, xy, xz, yx, yy, yz, zx, zy, zz)));
        part(name);
        pose.popPose();
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0F, 1F);
        return t * t * (3F - 2F * t);
    }

    @Override
    public void render(DropTrooper trooper, float entityYaw, float partial, PoseStack stack, MultiBufferSource source,
                       int packedLight) {
        pose = stack;
        buffers = source;
        light = packedLight;
        overlay = LivingEntityRenderer.getOverlayCoords(trooper, 0F);

        float body = Mth.rotLerp(partial, trooper.yBodyRotO, trooper.yBodyRot);
        float headYaw = Mth.clamp(Mth.wrapDegrees(Mth.rotLerp(partial, trooper.yHeadRotO, trooper.yHeadRot) - body), -55F, 55F);
        float headPitch = Mth.clamp(Mth.lerp(partial, trooper.xRotO, trooper.getXRot()), -45F, 45F);
        float rise = smooth(Mth.lerp(partial, trooper.oldRise, trooper.rise)); // 0 crouched, 1 upright
        float aim = smooth(Mth.lerp(partial, trooper.oldAim, trooper.aim)) * rise;
        float time = trooper.tickCount + partial + trooper.getId() % 17 * 7;
        float stride = Math.min(1F, trooper.walkAnimation.speed(partial) * 1.8F);
        float phase = trooper.walkAnimation.position(partial) * 0.6662F;
        float shot = trooper.shotAge + partial;
        float kick = trooper.shotAge > 40 ? 0F : shot < 1F ? shot : (float) Math.exp(-(shot - 1F) / 3F);
        float breath = Mth.sin(time * 0.08F);

        // Legs, then the hips drop so that the lower foot stays on the ground.
        float crouch = 8F + (1F - rise) * 42F;
        float[] thigh = new float[2], shin = new float[2];
        float lowest = 0F;
        for (int i = 0; i < 2; i++) {
            float cycle = phase + i * Mth.PI;
            float brace = aim * (1F - stride) * 13F;
            thigh[i] = crouch * 0.8F + Mth.sin(cycle) * 34F * stride + (i == 1 ? brace : -brace);
            shin[i] = crouch * 1.6F + Math.max(0F, Mth.cos(cycle)) * 46F * stride + (i == 1 ? brace * 0.8F : brace * 0.2F);
            lowest = Math.max(lowest, TrooperMesh.THIGH * Mth.cos(thigh[i] * Mth.DEG_TO_RAD)
                    + TrooperMesh.SHIN * Mth.cos((thigh[i] - shin[i]) * Mth.DEG_TO_RAD));
        }
        float hip = lowest + 0.3F + Math.abs(Mth.sin(phase)) * 0.8F * stride;
        float lean = Mth.lerp(stride, 5F, 12F) + breath * 0.8F + (1F - rise) * 24F - kick * 8F;
        float twist = Mth.lerp(aim, -12F, -24F) + Mth.sin(phase) * 4F * stride * (1F - aim);
        float roll = Mth.cos(phase) * 2.5F * stride;

        pose.pushPose();
        turnY(-body);
        if (trooper.deathTime > 0) turnX(-90F * Math.min(1F, Mth.sqrt((trooper.deathTime + partial - 1F) / 20F * 1.6F)));
        pose.scale(SCALE, SCALE, SCALE);
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            joint(side * 3F, hip, 0);
            turnZ(side * 3.5F);
            turnY(side * 4F);
            turnX(-thigh[i]);
            part("thigh");
            joint(0, -TrooperMesh.THIGH, 0);
            turnX(shin[i]);
            part("shin");
            pose.popPose();
            pose.popPose();
        }

        joint(0, hip, 0);
        pose.pushPose();
        turnY(twist);
        turnZ(roll);
        turnX(lean);
        part("torso");
        joint(0, TrooperMesh.NECK + breath * 0.15F, 0.2F);
        turnY(headYaw - twist + (1F - aim) * Mth.sin(time * 0.023F) * 14F);
        turnX(headPitch - lean * 0.85F);
        part("head");
        pose.popPose();
        pose.popPose();

        // The gun: across the body when idle, levelled at the hip when fighting.
        float bounce = Mth.sin(phase * 2F) * 0.4F * stride + breath * 0.18F;
        float gx = Mth.lerp(aim, -4.6F, -4F), gy = Mth.lerp(aim, 2.6F, 5F) + bounce;
        float gz = Mth.lerp(aim, 6.6F, 7.6F) - kick * 2.2F;
        float pitch = Mth.lerp(aim, 8F, headPitch - kick * 10F), yaw = Mth.lerp(aim, 46F, 4F);
        float[] right = turn(0, -1.4F, 0, 0, pitch, yaw), left = turn(1.6F, -1.6F, 4.6F, 0, pitch, yaw);
        for (int i = 0; i < 2; i++) {
            float[] hand = i == 0 ? right : left;
            hand[0] += gx;
            hand[1] += gy;
            hand[2] += gz;
        }
        arm(turn(-TrooperMesh.SHOULDER_X, TrooperMesh.SHOULDER_Y + breath * 0.2F, 0, roll, lean, twist), right, -1);
        arm(turn(TrooperMesh.SHOULDER_X, TrooperMesh.SHOULDER_Y + breath * 0.2F, 0, roll, lean, twist), left, 1);

        joint(gx, gy, gz);
        turnY(yaw);
        turnX(pitch);
        part("gun");
        if (shot < 3F && trooper.shotAge < 40) { // blue muzzle flash
            float fade = 1F - shot / 3.4F;
            int seed = trooper.recoilSeed();
            Quaternionf camera = entityRenderDispatcher.cameraOrientation();
            float spin = Effects.hash(seed) * 360F;
            Effects.tongue(pose, buffers, 0, TrooperMesh.MUZZLE_Y, TrooperMesh.MUZZLE_Z, 17F * fade, 8F * fade, spin, 1);
            Effects.sprite(pose, buffers, camera, 0, TrooperMesh.MUZZLE_Y, TrooperMesh.MUZZLE_Z + 1.5F, 22F * fade, 0, 5, 2, 220);
            Effects.sprite(pose, buffers, camera, 0, TrooperMesh.MUZZLE_Y, TrooperMesh.MUZZLE_Z + 1F, 12F * fade, spin, 2 + (seed & 1), 2, 255);
        }
        pose.popPose();
        pose.popPose(); // hips
        pose.popPose();

        if (trooper.getHealth() < trooper.getMaxHealth() && trooper.isAlive()) healthBar(trooper);
        super.render(trooper, entityYaw, partial, stack, source, packedLight);
    }

    private void healthBar(DropTrooper trooper) {
        float health = Mth.clamp(trooper.getHealth() / trooper.getMaxHealth(), 0F, 1F);
        joint(0, 41F, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        UnitModels.draw("bar_back", pose, buffers, 0xF000F0, overlay);
        pose.translate(-6F / 16F, 0, 0.02F);
        pose.scale(health, 1F, 1F);
        UnitModels.draw(health > 0.35F ? "bar_good" : "bar_low", pose, buffers, 0xF000F0, overlay);
        pose.popPose();
    }
}
