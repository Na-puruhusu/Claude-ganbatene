package com.example.examplemod;

import com.mojang.logging.LogUtils;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Better Foliage が葉に足す板の飾りを外し、普通の葉のモデルに戻す。
 * Better Foliage はバニラの葉のモデル(minecraft:block/*_leaves)そのものを上書きしているので、
 * 自分用の名前で普通の葉のモデルを用意して、焼き上がったモデルを差し替える。
 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PlainLeaves {
    private static final List<String> LEAVES = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak",
            "mangrove", "cherry", "azalea", "flowering_azalea");

    private static ResourceLocation plainModel(String leaf) {
        return new ResourceLocation(ExampleMod.MODID, "block/plain_" + leaf + "_leaves");
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        for (String leaf : LEAVES) {
            event.register(plainModel(leaf));
        }
    }

    @SubscribeEvent
    public static void replace(ModelEvent.ModifyBakingResult event) {
        Map<ResourceLocation, BakedModel> models = event.getModels();
        int replaced = 0;
        for (ResourceLocation id : new ArrayList<>(models.keySet())) {
            if (!(id instanceof ModelResourceLocation model) || !model.getNamespace().equals("minecraft")
                    || model.getVariant().equals("inventory") || !model.getPath().endsWith("_leaves")) {
                continue;
            }
            String leaf = model.getPath().substring(0, model.getPath().length() - "_leaves".length());
            BakedModel plain = LEAVES.contains(leaf) ? models.get(plainModel(leaf)) : null;
            if (plain != null) {
                models.put(id, plain);
                replaced++;
            }
        }
        // 普通の葉は6面だけ。板が残っていれば、この数が増える
        BakedModel oak = models.get(plainModel("oak"));
        int quads = 0;
        for (Direction side : Direction.values()) {
            quads += oak.getQuads(null, side, RandomSource.create(0)).size();
        }
        quads += oak.getQuads(null, null, RandomSource.create(0)).size();
        LogUtils.getLogger().info("葉のモデルを差し替え: {} (面の数 {})", replaced, quads);
    }

    private PlainLeaves() {
    }
}
