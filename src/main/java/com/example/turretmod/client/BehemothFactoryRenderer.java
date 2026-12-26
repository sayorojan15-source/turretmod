package com.example.turretmod.client;

import com.example.turretmod.BehemothFactoryBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The works: olive for the standard path, black for the laser, gaining fittings as that path rises. */
public class BehemothFactoryRenderer implements BlockEntityRenderer<BehemothFactoryBlockEntity> {
    public BehemothFactoryRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BehemothFactoryBlockEntity factory, float partial, PoseStack pose, MultiBufferSource buffers,
                       int ignored, int overlay) {
        int light = LevelRenderer.getLightColor(factory.getLevel(), factory.getBlockPos().above(5));
        float time = factory.getLevel().getGameTime() % 24000 + partial;
        boolean laser = factory.laserSelected();
        int rank = factory.rank(laser);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-factory.front().toYRot()));
        BehemothRenderer.part(laser ? "factory_laser" : "factory_std", pose, buffers, light, overlay);
        if (laser) {
            // A locked path shows the bare shed; Mk I adds the fittings, Mk II the dish.
            BehemothRenderer.part("redstrip", pose, buffers, light, overlay);
            if (rank >= 1) {
                BehemothRenderer.part("teeth", pose, buffers, light, overlay);
                BehemothRenderer.part("braces", pose, buffers, light, overlay);
            }
            if (rank >= 2) BehemothRenderer.part("dish", pose, buffers, light, overlay);
        } else {
            if (rank >= 2) BehemothRenderer.part("teeth", pose, buffers, light, overlay);
            if (rank >= 3) BehemothRenderer.part("braces", pose, buffers, light, overlay);
            if (rank >= 5) BehemothRenderer.part("antenna", pose, buffers, light, overlay);
        }
        pose.translate(Mth.sin(time * 0.025F) * 20F / 16F, 0, 0);
        BehemothRenderer.part("carriage", pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(BehemothFactoryBlockEntity factory) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public AABB getRenderBoundingBox(BehemothFactoryBlockEntity factory) {
        Vec3 c = Vec3.atBottomCenterOf(factory.getBlockPos());
        return new AABB(c.x - 5, c.y, c.z - 5, c.x + 5, c.y + 8, c.z + 5);
    }
}
