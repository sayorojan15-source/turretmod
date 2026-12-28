package com.example.turretmod.client;

import com.example.turretmod.AlphaAnim;
import com.example.turretmod.AlphaFx;
import com.example.turretmod.AlphaMesh;
import com.example.turretmod.AlphaPredator;
import com.example.turretmod.AlphaRig;
import com.example.turretmod.AlphaSpec;
import com.example.turretmod.TurretMod;
import com.example.turretmod.WarRig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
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

/** Draws Alpha Predator from its rig, and the sprites AlphaFx places around it. */
public class AlphaRenderer extends EntityRenderer<AlphaPredator> {
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/alpha_predator.png");
    private static final ResourceLocation FX =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/alpha_fx.png");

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
        if (age < AlphaSpec.APPEAR + 30) torn(alpha, age, pose, buffers, light);
        if (age < AlphaSpec.APPEAR) {
            draw(AlphaFx.warp(age), pose, buffers, camera, 0F, light);
            if (age >= AlphaSpec.APPEAR - 14) smear(alpha, age, partial, pose, buffers);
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
        if (since < 14) { // arrives too long and rings like a struck spring before it holds its shape
            float wobble = (float) Math.exp(-since / 4F) * Mth.cos(since * 1.35F);
            pose.scale(1F - 0.22F * wobble, 1F - 0.22F * wobble, 1F + 0.7F * wobble);
        }
        int overlay = dying ? OverlayTexture.NO_OVERLAY : LivingEntityRenderer.getOverlayCoords(alpha, 0F);
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        for (AlphaRig.Placed placed : parts) part(placed.part(), placed.m(), pose.last(), out, light, overlay);
        pose.popPose();

        if (action == AlphaSpec.NUKE && t >= 6 && t < AlphaSpec.NUKE_THROW) { // hefted by its middle
            float[] hand = blocks(AlphaRig.leftHand(p, 20F));
            float size = 1.45F * WarRig.ramp(t, 6, 14);
            pose.pushPose();
            pose.translate(hand[0], hand[1], hand[2]);
            pose.mulPose(Axis.YP.rotationDegrees(65F)); // across the body, nose up, so its length shows
            pose.mulPose(Axis.XP.rotationDegrees(-35F));
            pose.scale(size, size, size);
            part("nuke", WarRig.identity(), pose.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        float[] aim = blocks(local(alpha.aim(), body));
        float dead = dying ? alpha.deathTime + partial : -1F;
        AlphaFx.Frame frame = AlphaFx.frame(action, t, alpha.tickCount + partial, p, aim, since, dead);
        draw(frame, pose, buffers, camera, body, light);
        pose.popPose();
        super.render(alpha, entityYaw, partial, pose, buffers, light);
    }

    @Override
    public boolean shouldRender(AlphaPredator alpha, Frustum frustum, double x, double y, double z) {
        // The warp reaches far past its body.
        return alpha.age() < AlphaSpec.APPEAR + 30 || super.shouldRender(alpha, frustum, x, y, z);
    }

    /** It comes in drawn out into one long streak from behind, which snaps up short into the machine. */
    private void smear(AlphaPredator alpha, float age, float partial, PoseStack pose, MultiBufferSource buffers) {
        float k = WarRig.ramp(age, AlphaSpec.APPEAR - 14, AlphaSpec.APPEAR), away = (1F - k) * (1F - k);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, alpha.yBodyRotO, alpha.yBodyRot)));
        pose.translate(0F, away * 6F, -away * 70F);
        pose.scale(0.15F + 0.85F * k, 0.15F + 0.85F * k, 1F + 16F * (1F - k));
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        AlphaRig.Pose p = AlphaAnim.blend(alpha.anim.old, alpha.anim.now, partial);
        for (AlphaRig.Placed placed : AlphaRig.build(p, false)) {
            part(placed.part(), placed.m(), pose.last(), out, 0xF000F0, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
    }

    /**
     * Pieces of the ground coming loose: they float up, drift round the spot and shake, and are flung off when it
     * arrives. Only drawn; the world itself is left alone.
     */
    private void torn(AlphaPredator alpha, float age, PoseStack pose, MultiBufferSource buffers, int light) {
        float k = Math.min(1F, age / AlphaSpec.APPEAR), since = age - AlphaSpec.APPEAR;
        var blocks = Minecraft.getInstance().getBlockRenderer();
        for (int i = 0; i < 28; i++) {
            float a = i * 2.39996F, r = 2.5F + (i % 7) * 1.25F;
            float lift = WarRig.ramp(k, 0.08F + (i % 9) * 0.07F, 0.45F + (i % 9) * 0.06F);
            if (lift <= 0F) continue;
            BlockState state = alpha.level().getBlockState(BlockPos.containing(
                    alpha.getX() + Mth.cos(a) * r, alpha.getY() - 0.5, alpha.getZ() + Mth.sin(a) * r));
            if (state.isAir() || state.getRenderShape() != RenderShape.MODEL) continue;
            float spin = a + Math.max(0F, age - 120F) * 0.006F * k;
            float height = lift * (1F + (i % 5) * 1.1F + Mth.sin(age * 0.05F + i) * 0.4F), out = r;
            float jitter = Math.max(0F, k - 0.7F) * 0.5F;
            float size = 0.35F + (i % 4) * 0.13F;
            if (since >= 0F) { // blown clear, then falling
                out += since * 0.55F;
                height += since * 0.25F - since * since * 0.022F;
                size *= Math.max(0F, 1F - since / 30F);
            }
            pose.pushPose();
            pose.translate(Mth.cos(spin) * out + Mth.sin(age * 2.9F + i) * jitter, Math.max(0F, height),
                    Mth.sin(spin) * out + Mth.cos(age * 3.3F + i * 2) * jitter);
            pose.mulPose(Axis.YP.rotationDegrees(age * (1F + i % 3) * lift + i * 40F));
            pose.mulPose(Axis.XP.rotationDegrees(lift * (i * 23F + Mth.sin(age * 0.03F + i) * 30F)));
            pose.scale(size, size, size);
            pose.translate(-0.5F, -0.5F, -0.5F);
            blocks.renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    /** Draws the sprites and beams: lit ones first, then those that give their own light. */
    static void draw(AlphaFx.Frame frame, PoseStack pose, MultiBufferSource buffers, Quaternionf camera,
                             float body, int light) {
        for (int pass = 0; pass < 2; pass++) {
            boolean bright = pass == 1;
            VertexConsumer out = buffers.getBuffer(bright ? RenderType.entityTranslucentEmissive(FX)
                    : RenderType.entityTranslucent(FX));
            for (AlphaFx.Sprite s : frame.sprites()) {
                if (s.bright() != bright) continue;
                pose.pushPose();
                pose.translate(s.x(), s.y(), s.z());
                if (s.flat()) {
                    pose.mulPose(Axis.YP.rotationDegrees(s.roll()));
                    pose.mulPose(Axis.XP.rotationDegrees(-90F));
                } else {
                    // The stack is turned with the body, so that turn is taken off before facing the camera.
                    pose.mulPose(Axis.YP.rotationDegrees(body));
                    pose.mulPose(camera);
                    pose.mulPose(Axis.ZP.rotationDegrees(s.roll()));
                }
                quad(out, pose.last(), s.cell(), s.w() / 2F, s.h() / 2F, (int) (s.alpha() * 255), bright ? 0xF000F0 : light);
                pose.popPose();
            }
            if (bright) for (AlphaFx.Beam b : frame.beams()) beam(out, pose.last(), b);
        }
    }

    private static void quad(VertexConsumer out, PoseStack.Pose p, int cell, float w, float h, int a, int light) {
        float u = (cell % 8) / 8F, v = (cell / 8) / 8F, e = 0.25F / 256F;
        vertex(out, p, -w, h, 0, u + e, v + e, a, light);
        vertex(out, p, -w, -h, 0, u + e, v + 0.125F - e, a, light);
        vertex(out, p, w, -h, 0, u + 0.125F - e, v + 0.125F - e, a, light);
        vertex(out, p, w, h, 0, u + 0.125F - e, v + e, a, light);
    }

    /** Two crossed strips with the beam drawing repeated along them. */
    private static void beam(VertexConsumer out, PoseStack.Pose p, AlphaFx.Beam beam) {
        float[] from = beam.from(), to = beam.to();
        float dx = to[0] - from[0], dy = to[1] - from[1], dz = to[2] - from[2];
        float flat = Math.max(1e-4F, Mth.sqrt(dx * dx + dz * dz)), length = Math.max(1e-4F, Mth.sqrt(flat * flat + dy * dy));
        float half = beam.width() / 2F;
        float[][] sides = {{-dz / flat * half, 0, dx / flat * half},
                {-dx * dy / (flat * length) * half, flat / length * half, -dz * dy / (flat * length) * half}};
        int pieces = Math.max(1, Mth.ceil(length));
        float u = (beam.cell() % 8) / 8F, v = (beam.cell() / 8) / 8F;
        for (float[] s : sides) {
            for (int i = 0; i < pieces; i++) {
                float a = i / (float) pieces, c = (i + 1) / (float) pieces;
                vertex(out, p, from[0] + dx * a + s[0], from[1] + dy * a + s[1], from[2] + dz * a + s[2], u, v, 255, 0xF000F0);
                vertex(out, p, from[0] + dx * a - s[0], from[1] + dy * a - s[1], from[2] + dz * a - s[2], u, v + 0.125F, 255, 0xF000F0);
                vertex(out, p, from[0] + dx * c - s[0], from[1] + dy * c - s[1], from[2] + dz * c - s[2], u + 0.125F, v + 0.125F, 255, 0xF000F0);
                vertex(out, p, from[0] + dx * c + s[0], from[1] + dy * c + s[1], from[2] + dz * c + s[2], u + 0.125F, v, 255, 0xF000F0);
            }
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

    private static void vertex(VertexConsumer out, PoseStack.Pose p, float x, float y, float z, float u, float v,
                               int a, int light) {
        out.addVertex(p, x, y, z).setColor(255, 255, 255, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, 0, 1, 0);
    }
}
