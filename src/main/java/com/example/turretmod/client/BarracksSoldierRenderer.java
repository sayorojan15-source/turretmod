package com.example.turretmod.client;

import com.example.turretmod.BarracksSoldier;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public class BarracksSoldierRenderer extends HumanoidMobRenderer<BarracksSoldier, HumanoidModel<BarracksSoldier>> {
    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/illager/pillager.png");

    public BarracksSoldierRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.45F);
    }

    @Override public ResourceLocation getTextureLocation(BarracksSoldier entity) { return TEXTURE; }
}
