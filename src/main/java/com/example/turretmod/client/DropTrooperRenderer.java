package com.example.turretmod.client;

import com.example.turretmod.DropTrooper;
import com.example.turretmod.TrooperAnim;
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
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/** Draws the drop trooper in the pose TrooperAnim works out for it. Units are model pixels. */
public class DropTrooperRenderer extends EntityRenderer<DropTrooper> {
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

    /** Moves to a part's joint and turns the way it is turned. */
    private void place(float[] r, float[] p) {
        joint(p[0], p[1], p[2]);
        pose.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(r[0], r[3], r[6], r[1], r[4], r[7], r[2], r[5], r[8])));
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
        boolean dying = trooper.deathTime > 0;
        overlay = LivingEntityRenderer.getOverlayCoords(trooper, 0F);
        if (trooper.deathTime > 6) overlay = OverlayTexture.NO_OVERLAY; // the body lies there in its own colours

        float body = Mth.rotLerp(partial, trooper.yBodyRotO, trooper.yBodyRot);
        TrooperAnim.In in = new TrooperAnim.In();
        in.rise = smooth(Mth.lerp(partial, trooper.oldRise, trooper.rise));
        in.aim = smooth(Mth.lerp(partial, trooper.oldAim, trooper.aim));
        in.headYaw = Mth.clamp(Mth.wrapDegrees(Mth.rotLerp(partial, trooper.yHeadRotO, trooper.yHeadRot) - body), -55F, 55F);
        in.headPitch = Mth.clamp(Mth.lerp(partial, trooper.xRotO, trooper.getXRot()), -45F, 45F);
        in.time = trooper.tickCount + partial + trooper.getId() % 17 * 7;
        in.stride = dying ? 0F : Math.min(1F, trooper.walkAnimation.speed(partial) * 1.8F);
        in.phase = trooper.walkAnimation.position(partial) * 0.6662F;
        in.shot = trooper.shotAge + partial;
        in.death = dying ? trooper.deathTime + partial - 1F : 0F;
        TrooperAnim.Frame frame = TrooperAnim.pose(in);

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body));
        for (TrooperAnim.Bone bone : frame.bones()) {
            place(bone.r(), bone.p());
            part(bone.part());
            pose.popPose();
        }
        if (!dying && in.shot < 3F && trooper.shotAge < 40) { // blue muzzle flash and the streak of the bolt leaving
            place(frame.gunR(), frame.gunP());
            float fade = 1F - in.shot / 3.4F;
            int seed = trooper.recoilSeed();
            Quaternionf camera = entityRenderDispatcher.cameraOrientation();
            float spin = Effects.hash(seed) * 360F;
            Effects.tongue(pose, buffers, 0, TrooperMesh.MUZZLE_Y, TrooperMesh.MUZZLE_Z, 30F * fade, 6F * fade, spin, 1);
            Effects.sprite(pose, buffers, camera, 0, TrooperMesh.MUZZLE_Y, TrooperMesh.MUZZLE_Z + 1.5F, 22F * fade, 0, 5, 2, 220);
            Effects.sprite(pose, buffers, camera, 0, TrooperMesh.MUZZLE_Y, TrooperMesh.MUZZLE_Z + 1F, 12F * fade, spin, 2 + (seed & 1), 2, 255);
            pose.popPose();
        }
        pose.popPose();

        if (trooper.getHealth() < trooper.getMaxHealth() && trooper.isAlive()) healthBar(trooper);
        super.render(trooper, entityYaw, partial, stack, source, packedLight);
    }

    private void healthBar(DropTrooper trooper) {
        float health = Mth.clamp(trooper.getHealth() / trooper.getMaxHealth(), 0F, 1F);
        joint(0, 38F, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        UnitModels.draw("bar_back", pose, buffers, 0xF000F0, overlay);
        pose.translate(-6F / 16F, 0, 0.02F);
        pose.scale(health, 1F, 1F);
        UnitModels.draw(health > 0.35F ? "bar_good" : "bar_low", pose, buffers, 0xF000F0, overlay);
        pose.popPose();
    }
}
