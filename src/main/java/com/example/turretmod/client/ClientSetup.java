package com.example.turretmod.client;

import com.example.turretmod.ArtilleryBlockEntity;
import com.example.turretmod.ArtilleryFxPayload;
import com.example.turretmod.ArtilleryShell;
import com.example.turretmod.BehemothTank;
import com.example.turretmod.DropPodBlockEntity;
import com.example.turretmod.SiloBlockEntity;
import com.example.turretmod.Soldier;
import com.example.turretmod.TurretBlockEntity;
import com.example.turretmod.EradPod;
import com.example.turretmod.TurretMod;
import com.example.turretmod.WarStrider;
import com.example.turretmod.WarMachine;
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
        ArtilleryBlockEntity.clientEffects = ArtilleryFx::gun;
        ArtilleryShell.clientTick = ArtilleryFx::shell;
        ArtilleryFxPayload.client = ArtilleryFx::handle;
        event.registerBlockEntityRenderer(TurretMod.ARTILLERY_BE.get(), ArtilleryRenderer::new);
        event.registerEntityRenderer(TurretMod.ARTILLERY_SHELL_ENTITY.get(), ArtilleryShellRenderer::new);
        Soldier.clientSpray = UnitSounds::spray;
        Soldier.clientJet = UnitSounds::jet;
        WarStrider.clientTick = StriderClient::tick;
        EradPod.clientTick = EradClient::tick;
        event.registerEntityRenderer(TurretMod.SILO_HULL.get(), TurretHullRenderer::new);
        event.registerEntityRenderer(TurretMod.ARTILLERY_HULL.get(), TurretHullRenderer::new);
        event.registerEntityRenderer(TurretMod.ERAD_POD.get(), EradPodRenderer::new);
        event.registerEntityRenderer(TurretMod.DROP_TROOPER.get(), DropTrooperRenderer::new);
        event.registerEntityRenderer(TurretMod.ERAD_FLARE.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(TurretMod.WAR_STRIDER.get(), StriderRenderer::new);
        event.registerBlockEntityRenderer(TurretMod.WAR_FACTORY_BE.get(), StriderFactoryRenderer::new);
        BehemothTank.clientTick = BehemothClient::tick;
        event.registerEntityRenderer(TurretMod.BEHEMOTH.get(), BehemothRenderer::new);
        event.registerBlockEntityRenderer(TurretMod.BEHEMOTH_BE.get(), BehemothFactoryRenderer::new);
        WarMachine.clientTick = WarClient::tick;
        event.registerEntityRenderer(TurretMod.WAR_MACHINE.get(), WarRenderer::new);
        event.registerEntityRenderer(TurretMod.WAR_FLARE.get(), WarFlareRenderer::new);
        com.example.turretmod.WarFlare.clientImpact = WarClient::flareLanded;
        com.example.turretmod.AlphaPredator.clientTick = AlphaClient::tick;
        com.example.turretmod.AlphaMissile.clientTick = AlphaClient::missile;
        event.registerEntityRenderer(TurretMod.ALPHA_PREDATOR.get(), AlphaRenderer::new);
        event.registerEntityRenderer(TurretMod.ALPHA_MISSILE.get(), AlphaMissileRenderer::new);
        SiloBlockEntity.clientEffects = ArtilleryFx::silo;
        event.registerBlockEntityRenderer(TurretMod.SILO_BE.get(), SiloRenderer::new);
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
    public static void registerParticles(net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(TurretMod.WAR_SMOKE.get(), WarSmoke::provider);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(TurretMod.TURRET_MENU.get(), TurretScreen::new);
        event.register(TurretMod.BARRACKS_MENU.get(), BarracksScreen::new);
        event.register(TurretMod.ARTILLERY_MENU.get(), ArtilleryScreen::new);
        event.register(TurretMod.SILO_MENU.get(), SiloScreen::new);
        event.register(TurretMod.WAR_FACTORY_MENU.get(), StriderFactoryScreen::new);
        event.register(TurretMod.BEHEMOTH_MENU.get(), BehemothFactoryScreen::new);
    }
}
