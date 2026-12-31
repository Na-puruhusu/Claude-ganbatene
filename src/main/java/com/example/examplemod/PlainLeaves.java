package com.example.examplemod;

import com.mojang.logging.LogUtils;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Better Foliage が葉に足す板の飾りを外し、バニラの葉のモデルに戻す。
 * リソースの上書きは読み込み順で負けるので、焼き上がったモデルを差し替える。
 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PlainLeaves {
    private static final List<String> LEAVES = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak",
            "mangrove", "cherry", "azalea", "flowering_azalea");

    private static ResourceLocation vanilla(String leaf) {
        return new ResourceLocation("minecraft", "block/" + leaf + "_leaves");
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        for (String leaf : LEAVES) {
            event.register(vanilla(leaf));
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
            BakedModel plain = LEAVES.contains(leaf) ? models.get(vanilla(leaf)) : null;
            if (plain != null) {
                models.put(id, plain);
                replaced++;
            }
        }
        LogUtils.getLogger().info("葉のモデルを差し替え: {}", replaced);
    }

    private PlainLeaves() {
    }
}
