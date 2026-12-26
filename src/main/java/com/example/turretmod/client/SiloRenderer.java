package com.example.turretmod.client;

import com.example.turretmod.Ballistics;
import com.example.turretmod.SiloBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The silo: blast doors slide apart, the ram throws the boulder up out of the shaft, the doors close. */
public class SiloRenderer implements BlockEntityRenderer<SiloBlockEntity> {
    public SiloRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(SiloBlockEntity silo, float partial, PoseStack pose, MultiBufferSource buffers,
                       int ignored, int overlay) {
        int light = LevelRenderer.getLightColor(silo.getLevel(), silo.getBlockPos().above());
        float age = silo.fireAge + partial;
        float open = Ballistics.ramp(age, 0, 8) * (1 - Ballistics.ramp(age, 30, 42));
        float rise = Ballistics.ramp(age, 5, Ballistics.SILO_WINDUP);
        float kick = Ballistics.ramp(age, Ballistics.SILO_WINDUP - 2, Ballistics.SILO_WINDUP + 1)
                * (1 - Ballistics.ramp(age, Ballistics.SILO_WINDUP + 4, 28));

        pose.pushPose();
        pose.translate(1, 0, 1); // the middle of the four blocks
        ArtilleryRenderer.draw("silo_base", pose, buffers, light, overlay);

        for (int side = 0; side < 2; side++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(side * 180F));
            pose.translate(9.4F * open / 16F, 0, 0);
            ArtilleryRenderer.draw("silo_door", pose, buffers, light, overlay);
            pose.popPose();
        }

        float ram = Mth.lerp(rise, 0F, 6F) + kick * 5F; // pixels above its rest position
        pose.pushPose();
        pose.translate(0, ram / 16F, 0);
        ArtilleryRenderer.draw("silo_ram", pose, buffers, light, overlay);
        pose.popPose();

        if (age < Ballistics.SILO_WINDUP) { // afterwards the boulder is an entity in flight
            pose.pushPose();
            pose.translate(0, Mth.lerp(rise, 3.5F, 17F) / 16F, 0);
            pose.mulPose(Axis.YP.rotationDegrees(age * 4F));
            ArtilleryRenderer.draw("boulder", pose, buffers, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(SiloBlockEntity silo) {
        Vec3 c = silo.centre();
        return new AABB(c.x - 2, c.y, c.z - 2, c.x + 2, c.y + 3, c.z + 2);
    }
}
