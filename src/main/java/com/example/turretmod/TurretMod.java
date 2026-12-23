package com.example.turretmod;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(TurretMod.MODID)
public class TurretMod {
    public static final String MODID = "turretmod";

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);

    public static final DeferredBlock<TurretBlock> TURRET = BLOCKS.registerBlock("minigun_turret", TurretBlock::new,
            BlockBehaviour.Properties.of().strength(3.5F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion());

    public static final DeferredItem<?> TURRET_ITEM = ITEMS.registerSimpleBlockItem(TURRET);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TurretBlockEntity>> TURRET_BE =
            BLOCK_ENTITIES.register("minigun_turret",
                    () -> BlockEntityType.Builder.of(TurretBlockEntity::new, TURRET.get()).build(null));

    public TurretMod(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(this::addToTab);
    }

    private void addToTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(TURRET_ITEM.get());
        }
    }
}
