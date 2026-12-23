package com.example.turretmod.client;

import com.example.turretmod.TurretBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

public class TurretRenderer implements BlockEntityRenderer<TurretBlockEntity> {
    private final BlockRenderDispatcher blocks;

    public TurretRenderer(BlockEntityRendererProvider.Context context) {
        blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(TurretBlockEntity turret, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        pose.pushPose();
        pose.translate(0.5, 0.95, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(partial, turret.oldYaw, turret.yaw)));
        pose.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial, turret.oldPitch, turret.pitch)));

        // Gun body and ammo box (the gun points along +Z)
        cube(Blocks.GRAY_CONCRETE, -3, -3, -5, 6, 6, 8, pose, buffers, light, overlay);
        cube(Blocks.GREEN_TERRACOTTA, 3, -4, -4, 4, 5, 5, pose, buffers, light, overlay);

        // Six spinning barrels and two clamp rings
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, turret.oldSpin, turret.spin)));
        for (int i = 0; i < 6; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees(i * 60F));
            cube(Blocks.NETHERITE_BLOCK, -0.6F, 1.2F, 3, 1.2F, 1.2F, 11, pose, buffers, light, overlay);
            cube(Blocks.IRON_BLOCK, -1.5F, 0.8F, 7, 3, 2, 1, pose, buffers, light, overlay);
            cube(Blocks.IRON_BLOCK, -1.5F, 0.8F, 12, 3, 2, 1, pose, buffers, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    /** Draws a box textured like a vanilla block. Units are pixels (1/16 block). */
    private void cube(Block block, float x, float y, float z, float w, float h, float d, PoseStack pose,
                      MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
        pose.scale(w / 16F, h / 16F, d / 16F);
        blocks.renderSingleBlock(block.defaultBlockState(), pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(TurretBlockEntity turret) {
        return new AABB(turret.getBlockPos()).inflate(1.0);
    }
}
