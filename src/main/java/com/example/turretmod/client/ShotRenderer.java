package com.example.turretmod.client;

import com.example.turretmod.Shot;
import com.example.turretmod.TurretMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class ShotRenderer extends EntityRenderer<Shot> {
    private static final ResourceLocation TRACER = texture("tracer");
    private static final ResourceLocation PLASMA = texture("plasma");
    private static final ResourceLocation ARMOR = texture("armor");
    private static final ResourceLocation WARHEAD = texture("warhead");
    private static final int FULL_BRIGHT = 0xF000F0;
    private final TurretRenderer draw = new TurretRenderer(null);

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(TurretMod.MODID, "textures/entity/" + name + ".png");
    }

    public ShotRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(Shot shot) {
        return TRACER;
    }

    @Override
    public void render(Shot shot, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 d = shot.getDeltaMovement();
        int overlay = OverlayTexture.NO_OVERLAY;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG)));
        if (shot.kind() == Shot.ROCKET) {
            draw.cube(ARMOR, -1, -1, -4, 2, 2, 7, pose, buffers, light, overlay);
            draw.cube(WARHEAD, -0.8F, -0.8F, 3, 1.6F, 1.6F, 2, pose, buffers, light, overlay);
            draw.cube(TRACER, -0.6F, -0.6F, -5, 1.2F, 1.2F, 1, pose, buffers, FULL_BRIGHT, overlay);
        } else if (shot.kind() == Shot.PLASMA) {
            draw.cube(PLASMA, -1, -1, -4, 2, 2, 8, pose, buffers, FULL_BRIGHT, overlay);
            VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
            draw.glowBox(glow, pose.last(), 1.8F, -6, 12, 90, 220, 255, 150);
            draw.glowBox(glow, pose.last(), 3.2F, -10, 17, 30, 120, 255, 70);
        } else {
            draw.cube(TRACER, -0.25F, -0.25F, -3, 0.5F, 0.5F, 6, pose, buffers, FULL_BRIGHT, overlay);
            VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
            draw.glowBox(glow, pose.last(), 0.55F, -4, 7, 255, 190, 40, 140);
        }
        pose.popPose();
        super.render(shot, yaw, partial, pose, buffers, light);
    }
}
