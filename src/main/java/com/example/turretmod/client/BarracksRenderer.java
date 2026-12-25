package com.example.turretmod.client;

import com.example.turretmod.BarracksBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** The barracks grows from a field tent into an armoured command post. The door is on the +z side. */
public class BarracksRenderer implements BlockEntityRenderer<BarracksBlockEntity> {
    private static final int FULL_BRIGHT = 0xF000F0;

    public BarracksRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BarracksBlockEntity barracks, float partial, PoseStack pose, MultiBufferSource buffers,
                       int ignored, int overlay) {
        // The centre block is buried inside the model, so take the light from above the roof.
        int light = LevelRenderer.getLightColor(barracks.getLevel(), barracks.getBlockPos().above(2));
        int rank = Mth.clamp(barracks.rank(), 1, BarracksBlockEntity.MAX_LEVEL);
        float time = barracks.getLevel().getGameTime() % 24000 + partial;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-barracks.front().toYRot()));
        UnitModels.draw("b" + rank, pose, buffers, light, overlay);

        float open = 0F;
        if (barracks.door > 0) {
            float left = Mth.lerp(partial, barracks.oldDoor, barracks.door);
            open = Mth.clamp(Math.min((BarracksBlockEntity.DOOR_TICKS - left) / 6F, left / 8F), 0F, 1F);
        }
        // The door slides (or the tent flap rolls) up out of the way.
        pose.pushPose();
        pose.translate(0, (2F + 15F * open) / 16F, 14.6F / 16F);
        pose.scale(1F, 1F - open * 0.92F, 1F);
        UnitModels.draw(rank == 1 ? "b_tentdoor" : "b_door", pose, buffers, light, overlay);
        pose.popPose();

        // Flag: five strips rippling away from the pole
        float[][] poles = {{18, 38, -20}, {-17, 45, -15}, {-17, 49, -15}, {-20, 49, 10}};
        float[] mast = poles[rank - 1];
        float way = rank == 1 ? -1F : 1F;
        for (int i = 0; i < 5; i++) {
            float wave = Mth.sin(time * 0.18F - i * 0.9F) * i * 0.35F;
            float x = way > 0 ? mast[0] + 0.5F + i * 2.6F : mast[0] - 3.1F - i * 2.6F;
            at("b_flag", pose, buffers, light, overlay, x, mast[1], mast[2] + wave);
        }
        // One stripe over the door for each level
        for (int i = 0; i < rank; i++) {
            at("b_plate", pose, buffers, light, overlay, -rank * 2F + i * 4F + 2F, rank == 1 ? 16F : 19F,
                    rank == 1 ? 15.6F : 17F);
        }
        if (rank == 3) {
            turning("b_dish", pose, buffers, light, overlay, -6, 27, -10, Mth.sin(time * 0.02F) * 60F);
            if ((int) time / 10 % 2 == 0) at("b_beacon", pose, buffers, FULL_BRIGHT, overlay, 14, 33, -10);
        }
        if (rank == 4) {
            turning("b_dish", pose, buffers, light, overlay, -10, 52.4F, -15, time * 2F);
            turning("b_lamp", pose, buffers, light, overlay, 14, 27, 12, Mth.sin(time * 0.03F) * 55F);
            if ((int) time / 10 % 2 == 0) {
                at("b_beacon", pose, buffers, FULL_BRIGHT, overlay, -18, 54.4F, -2);
                at("b_beacon", pose, buffers, FULL_BRIGHT, overlay, -2, 54.4F, -2);
            }
            // power core for the rail troopers
            float pulse = 0.8F + Mth.sin(time * 0.2F) * 0.08F;
            pose.pushPose();
            pose.translate(9F / 16F, 33F / 16F, -8F / 16F);
            pose.mulPose(Axis.YP.rotationDegrees(time * 3F));
            pose.scale(pulse, pulse, pulse);
            UnitModels.draw("b_core", pose, buffers, FULL_BRIGHT, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    private void at(String part, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                    float x, float y, float z) {
        turning(part, pose, buffers, light, overlay, x, y, z, 0F);
    }

    private void turning(String part, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                         float x, float y, float z, float yaw) {
        pose.pushPose();
        pose.translate(x / 16F, y / 16F, z / 16F);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        UnitModels.draw(part, pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(BarracksBlockEntity barracks) {
        return new AABB(barracks.getBlockPos()).inflate(2, 0, 2).expandTowards(0, 4, 0);
    }
}
