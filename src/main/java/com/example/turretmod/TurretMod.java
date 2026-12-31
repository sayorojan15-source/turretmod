package com.example.turretmod;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;
import java.util.stream.IntStream;

@Mod(TurretMod.MODID)
public class TurretMod {
    public static final String MODID = "turretmod";

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MODID);

    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    // Drop pod: has no item, it only arrives by beacon.
    public static final DeferredBlock<DropPodBlock> DROP_POD = BLOCKS.registerBlock("drop_pod", DropPodBlock::new,
            BlockBehaviour.Properties.of().strength(3.5F, 1200F).noLootTable().sound(SoundType.METAL)
                    .noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DropPodBlockEntity>> DROP_POD_BE =
            BLOCK_ENTITIES.register("drop_pod",
                    () -> BlockEntityType.Builder.of(DropPodBlockEntity::new, DROP_POD.get()).build(null));
    public static final DeferredItem<BeaconBallItem> BEACON_BALL = ITEMS.registerItem("beacon_ball", BeaconBallItem::new);
    public static final DeferredHolder<EntityType<?>, EntityType<BeaconBall>> BEACON_BALL_ENTITY =
            ENTITIES.register("beacon_ball", () -> EntityType.Builder.<BeaconBall>of(BeaconBall::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(6).updateInterval(2).build("beacon_ball"));

    public static final DeferredHolder<SoundEvent, SoundEvent> POD_IMPACT = sound("pod_impact");
    public static final DeferredHolder<SoundEvent, SoundEvent> POD_RISE = sound("pod_rise");
    public static final DeferredHolder<SoundEvent, SoundEvent> POD_BUILD = sound("pod_build");
    public static final DeferredHolder<SoundEvent, SoundEvent> POD_CHARGE = sound("pod_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> POD_FIRE = sound("pod_fire");
    public static final DeferredHolder<SoundEvent, SoundEvent> POD_STOP = sound("pod_stop");

    // Barracks and soldiers
    public static final DeferredBlock<BarracksBlock> BARRACKS = BLOCKS.registerBlock("barracks", BarracksBlock::new,
            BlockBehaviour.Properties.of().strength(4F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<?> BARRACKS_ITEM = ITEMS.registerSimpleBlockItem(BARRACKS);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BarracksBlockEntity>> BARRACKS_BE =
            BLOCK_ENTITIES.register("barracks",
                    () -> BlockEntityType.Builder.of(BarracksBlockEntity::new, BARRACKS.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<BarracksMenu>> BARRACKS_MENU =
            MENUS.register("barracks",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new BarracksMenu(id, inv, buf.readBlockPos())));
    public static final DeferredItem<PatrolMarkerItem> PATROL_MARKER =
            ITEMS.registerItem("patrol_marker", PatrolMarkerItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredHolder<EntityType<?>, EntityType<Soldier>> SOLDIER =
            ENTITIES.register("soldier", () -> EntityType.Builder.<Soldier>of(Soldier::new, MobCategory.MISC)
                    .sized(0.6F, 1.85F).clientTrackingRange(8).build("soldier"));
    public static final DeferredHolder<EntityType<?>, EntityType<Shot>> SHOT_ENTITY =
            ENTITIES.register("shot", () -> EntityType.Builder.<Shot>of(Shot::new, MobCategory.MISC)
                    .sized(0.2F, 0.2F).clientTrackingRange(6).updateInterval(20).noSave().noSummon().build("shot"));

    public static final DeferredHolder<SoundEvent, SoundEvent> PISTOL_SHOT = sound("pistol_shot");
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFLE_SHOT = sound("rifle_shot");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUN_RELOAD = sound("gun_reload");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLASMA_SHOT = sound("plasma_shot");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLAME = sound("flame");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHIELD_BASH = sound("shield_bash");
    public static final DeferredHolder<SoundEvent, SoundEvent> RIFLE_TAIL = sound("rifle_tail");
    public static final DeferredHolder<SoundEvent, SoundEvent> RIOTER_SHOT = sound("rioter_shot");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_SHOT = sound("rocket_shot");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_TAIL = sound("rocket_tail");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLAME_START = sound("flame_start");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLAME_STOP = sound("flame_stop");
    /** The relocation voice lines, one event each so the game never repeats one back to back. */
    public static final List<DeferredHolder<SoundEvent, SoundEvent>> RELOCATION_LINES =
            IntStream.rangeClosed(1, 9).mapToObj(i -> sound("relocation" + i)).toList();

    public static final DeferredHolder<SoundEvent, SoundEvent> JET_LOOP = sound("jet_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> JET_RIFLE_SHOT = sound("jet_rifle_shot");

    // What monsters see and hit where a howitzer or silo stands
    public static final DeferredHolder<EntityType<?>, EntityType<TurretHull>> SILO_HULL =
            ENTITIES.register("silo_hull", () -> EntityType.Builder.<TurretHull>of(TurretHull::new, MobCategory.MISC)
                    .sized(2.2F, 1.8F).eyeHeight(1.6F).clientTrackingRange(8).noSave().noSummon().build("silo_hull"));
    public static final DeferredHolder<EntityType<?>, EntityType<TurretHull>> ARTILLERY_HULL =
            ENTITIES.register("artillery_hull", () -> EntityType.Builder.<TurretHull>of(TurretHull::new, MobCategory.MISC)
                    .sized(3.2F, 2.7F).eyeHeight(5.0F).clientTrackingRange(8).noSave().noSummon().build("artillery_hull"));
    public static final DeferredHolder<MenuType<?>, MenuType<SiloMenu>> SILO_MENU =
            MENUS.register("boulder_silo",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new SiloMenu(id, inv, buf.readBlockPos())));

    // Erad MK3 drop pod (separate from the turret drop pod above)
    public static final DeferredItem<EradBeaconItem> ERAD_BEACON = ITEMS.registerItem("erad_beacon", EradBeaconItem::new,
            new net.minecraft.world.item.Item.Properties().stacksTo(16));
    public static final DeferredHolder<EntityType<?>, EntityType<EradFlare>> ERAD_FLARE =
            ENTITIES.register("erad_flare", () -> EntityType.Builder.<EradFlare>of(EradFlare::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(6).updateInterval(2).build("erad_flare"));
    public static final DeferredHolder<EntityType<?>, EntityType<EradPod>> ERAD_POD =
            ENTITIES.register("erad_pod", () -> EntityType.Builder.<EradPod>of(EradPod::new, MobCategory.MISC)
                    .sized(3F, 4F).clientTrackingRange(12).updateInterval(200).fireImmune().build("erad_pod"));
    public static final DeferredHolder<EntityType<?>, EntityType<DropTrooper>> DROP_TROOPER =
            ENTITIES.register("drop_trooper", () -> EntityType.Builder.<DropTrooper>of(DropTrooper::new, MobCategory.MISC)
                    .sized(0.7F, 1.95F).clientTrackingRange(8).build("drop_trooper"));
    public static final DeferredHolder<SoundEvent, SoundEvent> ERAD_IMPACT = sound("erad_impact");
    public static final DeferredHolder<SoundEvent, SoundEvent> ERAD_HATCH = sound("erad_hatch");
    public static final DeferredHolder<SoundEvent, SoundEvent> ERAD_DEPLOY = sound("erad_deploy");
    public static final DeferredHolder<SoundEvent, SoundEvent> ERAD_PLASMA = sound("erad_plasma");
    public static final DeferredHolder<SoundEvent, SoundEvent> ERAD_HIT = sound("erad_hit");

    // War Strider
    public static final DeferredBlock<StriderFactoryBlock> WAR_FACTORY = BLOCKS.registerBlock("war_factory",
            StriderFactoryBlock::new, BlockBehaviour.Properties.of().strength(4F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<?> WAR_FACTORY_ITEM = ITEMS.registerSimpleBlockItem(WAR_FACTORY);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StriderFactoryBlockEntity>> WAR_FACTORY_BE =
            BLOCK_ENTITIES.register("war_factory",
                    () -> BlockEntityType.Builder.of(StriderFactoryBlockEntity::new, WAR_FACTORY.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<StriderFactoryMenu>> WAR_FACTORY_MENU =
            MENUS.register("war_factory",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new StriderFactoryMenu(id, inv, buf.readBlockPos())));
    public static final DeferredHolder<EntityType<?>, EntityType<WarStrider>> WAR_STRIDER =
            ENTITIES.register("war_strider", () -> EntityType.Builder.<WarStrider>of(WarStrider::new, MobCategory.MISC)
                    .sized(2.3F, 4.3F).eyeHeight(3.4F).clientTrackingRange(8).build("war_strider"));
    public static final DeferredHolder<SoundEvent, SoundEvent> STRIDER_STEP = sound("strider_step");
    public static final DeferredHolder<SoundEvent, SoundEvent> STRIDER_SERVO = sound("strider_servo");
    public static final DeferredHolder<SoundEvent, SoundEvent> STRIDER_MG = sound("strider_mg");
    public static final DeferredHolder<SoundEvent, SoundEvent> STRIDER_MINIGUN = sound("strider_minigun");
    public static final DeferredHolder<SoundEvent, SoundEvent> STRIDER_GRENADE = sound("strider_grenade");
    public static final DeferredHolder<SoundEvent, SoundEvent> STRIDER_DEPLOY = sound("strider_deploy");

    // Behemoth tanks
    public static final DeferredBlock<BehemothFactoryBlock> BEHEMOTH_FACTORY = BLOCKS.registerBlock("behemoth_factory",
            BehemothFactoryBlock::new, BlockBehaviour.Properties.of().strength(4F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<?> BEHEMOTH_FACTORY_ITEM = ITEMS.registerSimpleBlockItem(BEHEMOTH_FACTORY);
    public static final DeferredBlock<BehemothPartBlock> BEHEMOTH_PART = BLOCKS.registerBlock("behemoth_part",
            BehemothPartBlock::new, BlockBehaviour.Properties.of().strength(4F, 1200F).noLootTable()
                    .sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BehemothFactoryBlockEntity>> BEHEMOTH_BE =
            BLOCK_ENTITIES.register("behemoth_factory",
                    () -> BlockEntityType.Builder.of(BehemothFactoryBlockEntity::new, BEHEMOTH_FACTORY.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<BehemothFactoryMenu>> BEHEMOTH_MENU =
            MENUS.register("behemoth_factory",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new BehemothFactoryMenu(id, inv, buf.readBlockPos())));
    public static final DeferredHolder<EntityType<?>, EntityType<BehemothTank>> BEHEMOTH =
            ENTITIES.register("behemoth", () -> EntityType.Builder.<BehemothTank>of(BehemothTank::new, MobCategory.MISC)
                    .sized(3.2F, 2.6F).eyeHeight(2.3F).clientTrackingRange(10).updateInterval(2).build("behemoth"));
    public static final DeferredHolder<SoundEvent, SoundEvent> BEHEMOTH_CANNON = sound("behemoth_cannon");
    public static final DeferredHolder<SoundEvent, SoundEvent> BEHEMOTH_CHARGE = sound("behemoth_laser_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> BEHEMOTH_LASER = sound("behemoth_laser_fire");
    public static final DeferredHolder<SoundEvent, SoundEvent> BEHEMOTH_ENGINE = sound("behemoth_engine");

    // War Machine X
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MODID);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> WAR_SMOKE =
            PARTICLES.register("war_smoke", () -> new SimpleParticleType(true));
    public static final DeferredItem<WarBeaconItem> WAR_BEACON_ITEM = ITEMS.registerItem("war_beacon", WarBeaconItem::new,
            new net.minecraft.world.item.Item.Properties().stacksTo(16));
    public static final DeferredHolder<EntityType<?>, EntityType<WarFlare>> WAR_FLARE =
            ENTITIES.register("war_flare", () -> EntityType.Builder.<WarFlare>of(WarFlare::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(6).updateInterval(2).build("war_flare"));
    public static final DeferredHolder<EntityType<?>, EntityType<WarMachine>> WAR_MACHINE =
            ENTITIES.register("war_machine", () -> EntityType.Builder.<WarMachine>of(WarMachine::new, MobCategory.MISC)
                    .sized(2.8F, 5.6F).eyeHeight(4.5F).clientTrackingRange(12).updateInterval(2).fireImmune().build("war_machine"));
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_BEACON = sound("war_beacon");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_FALL = sound("war_fall");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_LAND = sound("war_land");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_STEP = sound("war_step");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_PUNCH = sound("war_punch");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_SHIELD = sound("war_shield_twerk");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_DEATH = sound("war_death");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_FLAME_START = sound("war_flame_start");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_FLAME_LOOP = sound("war_flame_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_FLAME_END = sound("war_flame_end");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_PLASMA_CHARGE = sound("war_plasma_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_PLASMA_FIRE = sound("war_plasma_fire");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_RAIL_CHARGE = sound("war_rail_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_RAIL_FIRE = sound("war_rail_fire");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_RAIL_FIRST = sound("war_rail_first");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_INTRO = sound("war_intro");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_MUSIC = sound("war_music");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_VO_COORDS = sound("war_vo_coords");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_VO_ONLINE = sound("war_vo_online");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_VO_PUNCH = sound("war_vo_punch");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_VO_STOMP = sound("war_vo_stomp");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_VO_BURN = sound("war_vo_burn");
    public static final DeferredHolder<SoundEvent, SoundEvent> WAR_VO_HIT = sound("war_vo_hit");

    // Alpha Predator
    public static final DeferredItem<SosAlphaItem> SOS_ALPHA = ITEMS.registerItem("sos_alpha", SosAlphaItem::new,
            new net.minecraft.world.item.Item.Properties().stacksTo(1).fireResistant()
                    .rarity(net.minecraft.world.item.Rarity.EPIC));
    public static final DeferredHolder<EntityType<?>, EntityType<AlphaPredator>> ALPHA_PREDATOR =
            ENTITIES.register("alpha_predator", () -> EntityType.Builder.<AlphaPredator>of(AlphaPredator::new, MobCategory.MISC)
                    .sized(AlphaSpec.WIDTH, AlphaSpec.HEIGHT).eyeHeight(6.0F).clientTrackingRange(12).updateInterval(2)
                    .fireImmune().build("alpha_predator"));
    public static final DeferredHolder<EntityType<?>, EntityType<AlphaMissile>> ALPHA_MISSILE =
            ENTITIES.register("alpha_missile", () -> EntityType.Builder.<AlphaMissile>of(AlphaMissile::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F).clientTrackingRange(12).updateInterval(20).noSave().build("alpha_missile"));
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_WARP = sound("alpha_warp");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_SPAWN = sound("alpha_spawn");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_MUSIC = sound("alpha_music");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_STEP = sound("alpha_step");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_ROCKET = sound("alpha_rocket");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_BEAM = sound("alpha_beam");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_SWEEP = sound("alpha_sweep");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_SLAM = sound("alpha_slam");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_CHEST = sound("alpha_chest");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_FLAME = sound("alpha_flame");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_THRUSTERS = sound("alpha_thrusters");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_LAND = sound("alpha_land");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_CORE = sound("alpha_core");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_NUKE_THROW = sound("alpha_nuke_throw");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_NUKE_BOOM = sound("alpha_nuke_boom");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALPHA_DEATH = sound("alpha_death");

    // Boulder silo
    public static final DeferredBlock<SiloBlock> SILO = BLOCKS.registerBlock("boulder_silo", SiloBlock::new,
            BlockBehaviour.Properties.of().strength(4F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<?> SILO_ITEM = ITEMS.registerSimpleBlockItem(SILO);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SiloBlockEntity>> SILO_BE =
            BLOCK_ENTITIES.register("boulder_silo",
                    () -> BlockEntityType.Builder.of(SiloBlockEntity::new, SILO.get()).build(null));
    public static final DeferredHolder<SoundEvent, SoundEvent> SILO_HATCH = sound("silo_hatch");
    public static final DeferredHolder<SoundEvent, SoundEvent> SILO_LAUNCH = sound("silo_launch");
    public static final DeferredHolder<SoundEvent, SoundEvent> SILO_IMPACT = sound("silo_impact");

    // Artillery
    public static final DeferredHolder<SoundEvent, SoundEvent> ARTILLERY_UI_OPEN = sound("artillery_ui_open");
    public static final DeferredBlock<ArtilleryBlock> ARTILLERY = BLOCKS.registerBlock("artillery", ArtilleryBlock::new,
            BlockBehaviour.Properties.of().strength(4F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<?> ARTILLERY_ITEM = ITEMS.registerSimpleBlockItem(ARTILLERY);
    public static final DeferredItem<Item> ARTILLERY_SHELL =
            ITEMS.registerSimpleItem("artillery_shell", new Item.Properties().stacksTo(16));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArtilleryBlockEntity>> ARTILLERY_BE =
            BLOCK_ENTITIES.register("artillery",
                    () -> BlockEntityType.Builder.of(ArtilleryBlockEntity::new, ARTILLERY.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<ArtilleryMenu>> ARTILLERY_MENU =
            MENUS.register("artillery",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new ArtilleryMenu(id, inv, buf.readBlockPos())));
    public static final DeferredHolder<EntityType<?>, EntityType<ArtilleryShell>> ARTILLERY_SHELL_ENTITY =
            ENTITIES.register("artillery_shell", () -> EntityType.Builder.<ArtilleryShell>of(ArtilleryShell::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F).clientTrackingRange(12).updateInterval(40).noSave().noSummon().build("artillery_shell"));
    public static final DeferredHolder<SoundEvent, SoundEvent> ARTILLERY_FIRE = sound("artillery_fire");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARTILLERY_IMPACT = sound("artillery_impact");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARTILLERY_WHISTLE = sound("artillery_whistle");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARTILLERY_BREECH = sound("artillery_breech");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARTILLERY_RAM = sound("artillery_ram");

    // High blast resistance so creepers don't instantly delete the turret block.
    public static final DeferredBlock<TurretBlock> TURRET = BLOCKS.registerBlock("minigun_turret", TurretBlock::new,
            BlockBehaviour.Properties.of().strength(3.5F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion());

    public static final DeferredItem<?> TURRET_ITEM = ITEMS.registerSimpleBlockItem(TURRET);
    public static final DeferredBlock<TurretBlock> ROCKET_TURRET = BLOCKS.registerBlock("rocket_turret", TurretBlock::new,
            BlockBehaviour.Properties.of().strength(3.5F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion());
    public static final DeferredItem<?> ROCKET_TURRET_ITEM = ITEMS.registerSimpleBlockItem(ROCKET_TURRET);
    public static final DeferredItem<Item> ROCKET = ITEMS.registerSimpleItem("rocket");
    public static final DeferredBlock<TurretBlock> TESLA_TURRET = BLOCKS.registerBlock("tesla_turret", TurretBlock::new,
            BlockBehaviour.Properties.of().strength(3.5F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion());
    public static final DeferredItem<?> TESLA_TURRET_ITEM = ITEMS.registerSimpleBlockItem(TESLA_TURRET);
    public static final DeferredBlock<TurretBlock> HEAVY_TURRET = BLOCKS.registerBlock("heavy_turret", TurretBlock::new,
            BlockBehaviour.Properties.of().strength(4F, 1200F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion());
    public static final DeferredItem<?> HEAVY_TURRET_ITEM = ITEMS.registerSimpleBlockItem(HEAVY_TURRET);
    public static final DeferredBlock<TurretPartBlock> TURRET_PART = BLOCKS.registerBlock("turret_part",
            TurretPartBlock::new, BlockBehaviour.Properties.of().strength(4F, 1200F).noLootTable()
                    .sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<Item> AMMO = ITEMS.registerSimpleItem("minigun_ammo");
    public static final DeferredItem<Item> RANGE_UPGRADE = ITEMS.registerSimpleItem("range_upgrade");
    public static final DeferredItem<Item> DAMAGE_UPGRADE = ITEMS.registerSimpleItem("damage_upgrade");
    public static final DeferredItem<Item> ARMOR_UPGRADE = ITEMS.registerSimpleItem("armor_upgrade");

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TurretBlockEntity>> TURRET_BE =
            BLOCK_ENTITIES.register("minigun_turret",
                    () -> BlockEntityType.Builder.of(TurretBlockEntity::new, TURRET.get(), ROCKET_TURRET.get(), TESLA_TURRET.get(), HEAVY_TURRET.get()).build(null));

    public static final DeferredHolder<MenuType<?>, MenuType<TurretMenu>> TURRET_MENU =
            MENUS.register("minigun_turret",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new TurretMenu(id, inv, buf.readBlockPos())));

    public static final DeferredHolder<SoundEvent, SoundEvent> SPIN_UP = sound("spin_up");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPIN_DOWN = sound("spin_down");
    public static final DeferredHolder<SoundEvent, SoundEvent> FIRE_LOOP = sound("fire_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_OPEN = sound("ui_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_CLOSE = sound("ui_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_ARM = sound("ui_arm");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_SAFE = sound("ui_safe");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_LOAD = sound("ui_load");
    public static final DeferredHolder<SoundEvent, SoundEvent> UI_UPGRADE = sound("ui_upgrade");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_LAUNCH = sound("rocket_launch");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_LOCK = sound("rocket_lock");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_EXPLODE = sound("rocket_explode");
    public static final DeferredHolder<SoundEvent, SoundEvent> DEPLOY_MINIGUN = sound("deploy_minigun");
    public static final DeferredHolder<SoundEvent, SoundEvent> DEPLOY_ROCKET = sound("deploy_rocket");
    public static final DeferredHolder<SoundEvent, SoundEvent> DEPLOY_TESLA = sound("deploy_tesla");
    public static final DeferredHolder<SoundEvent, SoundEvent> TESLA_ZAP = sound("tesla_zap");
    public static final DeferredHolder<SoundEvent, SoundEvent> TESLA_CHARGE = sound("tesla_charge");

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(MODID, name)));
    }

    public TurretMod(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        SOUNDS.register(modBus);
        ENTITIES.register(modBus);
        PARTICLES.register(modBus);
        modBus.addListener(this::addToTab);
        modBus.addListener(this::capabilities);
        modBus.addListener(this::attributes);
        modBus.addListener(this::payloads);
    }

    private void payloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(PatrolPayload.TYPE, PatrolPayload.CODEC, PatrolPayload::handle);
        registrar.playToServer(BehemothRoutePayload.TYPE, BehemothRoutePayload.CODEC, BehemothRoutePayload::handle);
        registrar.playToClient(ArtilleryFxPayload.TYPE, ArtilleryFxPayload.CODEC, ArtilleryFxPayload::handle);
    }

    private void addToTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(TURRET_ITEM.get());
            event.accept(AMMO.get());
            event.accept(ROCKET_TURRET_ITEM.get());
            event.accept(ROCKET.get());
            event.accept(TESLA_TURRET_ITEM.get());
            event.accept(HEAVY_TURRET_ITEM.get());
            event.accept(BEACON_BALL.get());
            event.accept(ARTILLERY_ITEM.get());
            event.accept(ARTILLERY_SHELL.get());
            event.accept(SILO_ITEM.get());
            event.accept(WAR_FACTORY_ITEM.get());
            event.accept(BEHEMOTH_FACTORY_ITEM.get());
            event.accept(ERAD_BEACON.get());
            event.accept(WAR_BEACON_ITEM.get());
            event.accept(SOS_ALPHA.get());
            event.accept(BARRACKS_ITEM.get());
            event.accept(PATROL_MARKER.get());
            event.accept(RANGE_UPGRADE.get());
            event.accept(DAMAGE_UPGRADE.get());
            event.accept(ARMOR_UPGRADE.get());
        }
    }

    private void attributes(EntityAttributeCreationEvent event) {
        event.put(SOLDIER.get(), Soldier.createAttributes().build());
        event.put(SILO_HULL.get(), TurretHull.createAttributes().build());
        event.put(ARTILLERY_HULL.get(), TurretHull.createAttributes().build());
        event.put(DROP_TROOPER.get(), DropTrooper.createAttributes().build());
        event.put(WAR_STRIDER.get(), WarStrider.createAttributes().build());
        event.put(BEHEMOTH.get(), BehemothTank.createAttributes().build());
        event.put(WAR_MACHINE.get(), WarMachine.createAttributes().build());
        event.put(ALPHA_PREDATOR.get(), AlphaPredator.createAttributes().build());
    }

    // Lets hoppers feed ammo into the turret.
    private void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TURRET_BE.get(), (turret, side) -> turret.ammo);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SILO_BE.get(), (silo, side) -> silo.items);
        // Shells can be hoppered into the howitzer through any of its platform blocks.
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ARTILLERY_BE.get(), (gun, side) -> gun.items);
        event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, entity, side) ->
                level.getBlockEntity(TurretPartBlock.core(pos, state)) instanceof ArtilleryBlockEntity gun ? gun.items : null,
                TURRET_PART.get());
    }
}
