package com.example.turretmod.client;

import com.example.turretmod.StriderFactoryBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The hangar, its two cranes, and the strider waiting in the bay. */
public class StriderFactoryRenderer implements BlockEntityRenderer<StriderFactoryBlockEntity> {
    public StriderFactoryRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(StriderFactoryBlockEntity factory, float partial, PoseStack pose, MultiBufferSource buffers,
                       int ignored, int overlay) {
        int light = LevelRenderer.getLightColor(factory.getLevel(), factory.getBlockPos().above(3));
        float time = factory.getLevel().getGameTime() % 24000 + partial;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-factory.front().toYRot()));
        StriderRenderer.part("factory", pose, buffers, light, overlay);
        for (int side = -1; side <= 1; side += 2) {
            boolean working = !factory.out();
            pose.pushPose();
            pose.translate(side * 14 / 16F, 86 / 16F, (6F + (working ? Mth.sin(time * 0.03F + side) * 4F : -16F)) / 16F);
            pose.scale(1F, 0.55F + (working ? Mth.sin(time * 0.07F + side * 2F) * 0.03F : -0.15F), 1F);
            StriderRenderer.part("arm", pose, buffers, light, overlay);
            pose.popPose();
        }
        if (!factory.out()) {
            StriderRenderer.Pose docked = new StriderRenderer.Pose();
            docked.time = time;
            docked.sight = Mth.sin(time * 0.02F) * 40F;
            pose.translate(0, 1 / 16F, 0);
            StriderRenderer.model(factory.rank(), docked, pose, buffers, light, overlay, null);
        }
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(StriderFactoryBlockEntity factory) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public AABB getRenderBoundingBox(StriderFactoryBlockEntity factory) {
        Vec3 c = Vec3.atBottomCenterOf(factory.getBlockPos());
        return new AABB(c.x - 4, c.y, c.z - 4, c.x + 4, c.y + 7, c.z + 4);
    }
}
