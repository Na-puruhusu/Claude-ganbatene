package com.example.examplemod;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;

public final class ModContent {
    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, ExampleMod.MODID);

    private static final DeferredRegister<Codec<? extends DensityFunction>> DENSITY_TYPES =
            DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, ExampleMod.MODID);

    static {
        DENSITY_TYPES.register("carve", () -> CarveFunction.CODEC.codec());
    }

    private static final List<RegistryObject<Item>> LAYER_ITEMS = new ArrayList<>();

    public static final RegistryObject<Block> GRASS_LAYER = layer("grass_layer", Blocks.GRASS_BLOCK);
    public static final RegistryObject<Block> DIRT_LAYER = layer("dirt_layer", Blocks.DIRT);
    public static final RegistryObject<Block> SAND_LAYER = layer("sand_layer", Blocks.SAND);
    public static final RegistryObject<Block> RED_SAND_LAYER = layer("red_sand_layer", Blocks.RED_SAND);

    public static final RegistryObject<Feature<NoneFeatureConfiguration>> SMOOTH_SURFACE =
            FEATURES.register("smooth_surface", () -> new SmoothSurfaceFeature(NoneFeatureConfiguration.CODEC));

    public static final RegistryObject<Feature<NoneFeatureConfiguration>> CITY =
            FEATURES.register("city", () -> new CityFeature(NoneFeatureConfiguration.CODEC));

    private static RegistryObject<Block> layer(String name, Block base) {
        // 砂も落下しないよう、素の Block を土台にする
        RegistryObject<Block> block = BLOCKS.register(name, () -> new LayerBlock(
                BlockBehaviour.Properties.of()
                        .mapColor(base.defaultMapColor())
                        .strength(0.5F)
                        .sound(base.defaultBlockState().getSoundType())));
        LAYER_ITEMS.add(ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties())));
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        FEATURES.register(bus);
        DENSITY_TYPES.register(bus);
        bus.addListener(ModContent::addToTabs);
    }

    private static void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.NATURAL_BLOCKS) {
            LAYER_ITEMS.forEach(item -> event.accept(item.get()));
        }
    }

    private ModContent() {
    }
}
