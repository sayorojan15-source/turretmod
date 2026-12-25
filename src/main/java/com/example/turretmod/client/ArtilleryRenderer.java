package com.example.turretmod.client;

import com.example.turretmod.ArtilleryBlockEntity;
import com.example.turretmod.ArtilleryMesh;
import com.example.turretmod.Ballistics;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class ArtilleryRenderer implements BlockEntityRenderer<ArtilleryBlockEntity> {
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/artillery.png");
    private static final int FULL_BRIGHT = 0xF000F0;

    public ArtilleryRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** Draws one part of the howitzer mesh. */
    public static void draw(String name, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose last = pose.last();
        for (ArtilleryMesh.Quad q : ArtilleryMesh.part(name)) {
            for (int i = 0; i < 4; i++) {
                out.addVertex(last, q.p()[i * 3] / 16F, q.p()[i * 3 + 1] / 16F, q.p()[i * 3 + 2] / 16F)
                        .setColor(255, 255, 255, 255).setUv(q.uv()[i * 2], q.uv()[i * 2 + 1]).setOverlay(overlay)
                        .setLight(q.glow() ? FULL_BRIGHT : light).setNormal(last, q.nx(), q.ny(), q.nz());
            }
        }
    }

    @Override
    public void render(ArtilleryBlockEntity gun, float partial, PoseStack pose, MultiBufferSource buffers,
                       int ignored, int overlay) {
        // The centre block is buried inside the model, so take the light from above the platform.
        int light = LevelRenderer.getLightColor(gun.getLevel(), gun.getBlockPos().above(2));
        float yaw = Mth.rotLerp(partial, gun.oldViewYaw, gun.viewYaw);
        float aim = Mth.lerp(partial, gun.oldViewPitch, gun.viewPitch);
        float age = gun.fireAge + partial;
        float reload = gun.reload() > 0 ? Ballistics.RELOAD_TICKS - gun.reload() + partial : -1F;
        float pitch = reload < 0 ? aim : Ballistics.reloadPitch(aim, reload);
        float recoil = Ballistics.recoil(age);

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        draw("base", pose, buffers, light, overlay);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(0, -recoil / 160F, 0); // the whole carriage dips with the shot
        draw("turntable", pose, buffers, light, overlay);
        draw("mount", pose, buffers, light, overlay);
        for (float[] s : ArtilleryMesh.struts(pitch)) {
            link(s[5] == 0 ? "strut_low" : "strut_high", pose, buffers, light, overlay, s[0], s[1], s[2], s[3], s[4]);
        }

        pose.pushPose();
        pose.translate(0, ArtilleryMesh.PIVOT_Y / 16F, ArtilleryMesh.PIVOT_Z / 16F);
        pose.mulPose(Axis.XP.rotationDegrees(-pitch));
        draw("cradle", pose, buffers, light, overlay);
        pose.translate(0, 0, -recoil / 16F);
        draw("barrel", pose, buffers, light, overlay);
        float open = Ballistics.ramp(reload, Ballistics.BREECH_OPEN - 6, Ballistics.BREECH_OPEN)
                - Ballistics.ramp(reload, Ballistics.BREECH_CLOSE - 6, Ballistics.BREECH_CLOSE);
        pose.pushPose();
        pose.translate(0, -6.5F * open / 16F, 0);
        draw("breechblock", pose, buffers, light, overlay);
        pose.popPose();
        if (age < 6F) flash(gun, age, pose, buffers);
        pose.popPose();

        if (reload >= 0) loading(reload, pitch, pose, buffers, light, overlay);
        pose.popPose();
    }

    /** A rod from one point to another in the y,z plane. */
    private static void link(String part, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                             float x, float y0, float z0, float y1, float z1) {
        float dy = y1 - y0, dz = z1 - z0;
        pose.pushPose();
        pose.translate(x / 16F, y0 / 16F, z0 / 16F);
        pose.mulPose(Axis.XP.rotationDegrees((float) (Mth.atan2(dz, dy) * Mth.RAD_TO_DEG)));
        pose.scale(1F, (float) Math.sqrt(dy * dy + dz * dz), 1F);
        draw(part, pose, buffers, light, overlay);
        pose.popPose();
    }

    /** The empty case drops out, then the next shell rides up on its tray and is rammed home. */
    private void loading(float age, float pitch, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float[] breech = ArtilleryMesh.onBarrel(pitch, -17F, 0F); // height, forward
        float falling = (age - Ballistics.BREECH_OPEN) / 16F;
        if (falling > 0 && falling < 1) {
            float[] mouth = ArtilleryMesh.onBarrel(pitch, -12F, 0F);
            pose.pushPose();
            pose.translate(0, (mouth[0] - (mouth[0] - 22F) * falling * falling) / 16F, (mouth[1] - 9F * falling) / 16F);
            pose.mulPose(Axis.XP.rotationDegrees(-pitch - falling * 260F));
            draw("casing", pose, buffers, light, overlay);
            pose.popPose();
        }
        if (age < Ballistics.SHELL_UP || age > Ballistics.BREECH_CLOSE - 8) return;
        float up = Ballistics.ramp(age, Ballistics.SHELL_UP, Ballistics.RAM);
        float in = Ballistics.ramp(age, Ballistics.RAM, Ballistics.BREECH_CLOSE - 8);
        float y = Mth.lerp(up, 23F, breech[0]), z = Mth.lerp(up, -21F, breech[1]);
        float tilt = Mth.lerp(up, 0F, pitch);
        link("strut_high", pose, buffers, light, overlay, 0F, 24F, -11F, y - 3F, z); // the loader arm
        pose.pushPose();
        pose.translate(0, y / 16F, z / 16F);
        pose.mulPose(Axis.XP.rotationDegrees(-tilt));
        draw("tray", pose, buffers, light, overlay);
        pose.translate(0, 0, 15F * in / 16F); // rammed into the breech
        draw("shell", pose, buffers, light, overlay);
        pose.popPose();
    }

    private void flash(ArtilleryBlockEntity gun, float age, PoseStack pose, MultiBufferSource buffers) {
        var camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        float fade = 1F - age / 6F;
        int alpha = (int) (255 * fade);
        float mouth = ArtilleryMesh.MUZZLE + 2F;
        int seed = (int) (gun.getLevel().getGameTime() - gun.fireAge);
        for (int i = 0; i < 4; i++) { // a long tongue of fire and side jets from the brake
            Effects.tongue(pose, buffers, 0, 0, mouth, 44F * (0.5F + fade * 0.5F), 20F * fade + 4F, i * 45F, 0);
        }
        Effects.sprite(pose, buffers, camera, 0, 0, mouth + 4F, 48F * (0.6F + age / 8F), Effects.hash(seed) * 360F, 0, 0, alpha);
        Effects.sprite(pose, buffers, camera, 7F, 0, mouth - 7F, 24F * fade, Effects.hash(seed + 1) * 360F, 1, 0, alpha);
        Effects.sprite(pose, buffers, camera, -7F, 0, mouth - 7F, 24F * fade, Effects.hash(seed + 2) * 360F, 1, 0, alpha);
    }

    @Override
    public boolean shouldRenderOffScreen(ArtilleryBlockEntity gun) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }

    @Override
    public AABB getRenderBoundingBox(ArtilleryBlockEntity gun) {
        Vec3 centre = Vec3.atBottomCenterOf(gun.getBlockPos());
        return new AABB(centre.x - 6, centre.y, centre.z - 6, centre.x + 6, centre.y + 8, centre.z + 6);
    }
}
