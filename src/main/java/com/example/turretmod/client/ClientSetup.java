package com.example.turretmod.client;

import com.example.turretmod.DropPodBlockEntity;
import com.example.turretmod.Soldier;
import com.example.turretmod.TurretBlockEntity;
import com.example.turretmod.TurretMod;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = TurretMod.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientSetup {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        TurretBlockEntity.clientSounds = TurretSounds::tick;
        Soldier.clientShot = UnitSounds::shot;
        Soldier.clientSpray = UnitSounds::spray;
        event.registerBlockEntityRenderer(TurretMod.TURRET_BE.get(), TurretRenderer::new);
        DropPodBlockEntity.clientSounds = DropPodSounds::tick;
        DropPodBlockEntity.clientImpact = ScreenShake::impact;
        event.registerBlockEntityRenderer(TurretMod.DROP_POD_BE.get(), DropPodRenderer::new);
        event.registerEntityRenderer(TurretMod.BEACON_BALL_ENTITY.get(), ThrownItemRenderer::new);
        event.registerBlockEntityRenderer(TurretMod.BARRACKS_BE.get(), BarracksRenderer::new);
        event.registerEntityRenderer(TurretMod.SOLDIER.get(), SoldierRenderer::new);
        event.registerEntityRenderer(TurretMod.SHOT_ENTITY.get(), ShotRenderer::new);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(TurretMod.TURRET_MENU.get(), TurretScreen::new);
        event.register(TurretMod.BARRACKS_MENU.get(), BarracksScreen::new);
    }
}
