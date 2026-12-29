package com.example.examplemod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * なだらかな地形の草の層にも、Better Foliage が草ブロックに生やすのと同じ草を表示する。
 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GrassTufts {
    private static final int VARIANTS = 4;
    private static final ModelProperty<Integer> TUFT = new ModelProperty<>();

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        for (int i = 0; i < VARIANTS; i++) {
            event.register(variant(i));
        }
    }

    private static ResourceLocation variant(int index) {
        return new ResourceLocation(ExampleMod.MODID, "block/tuft_" + index);
    }

    @SubscribeEvent
    public static void wrap(ModelEvent.ModifyBakingResult event) {
        Map<ResourceLocation, BakedModel> models = event.getModels();
        for (ResourceLocation id : new ArrayList<>(models.keySet())) {
            if (id instanceof ModelResourceLocation model && model.getNamespace().equals(ExampleMod.MODID)
                    && model.getPath().equals("grass_layer") && model.getVariant().startsWith("layers=")) {
                // 草のモデルはブロックの上面(16)の高さなので、層の高さまで下げる
                int layers = Integer.parseInt(model.getVariant().substring("layers=".length()));
                models.put(id, new Tufted(models.get(id), layers * 2 - 16));
            }
        }
    }

    private static final class Tufted extends BakedModelWrapper<BakedModel> {
        private final int lift;

        private Tufted(BakedModel original, int lift) {
            super(original);
            this.lift = lift;
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            ModelData base = super.getModelData(level, pos, state, data);
            // 草ブロックと同じく、半分ほどの場所に生やす
            long seed = Mth.getSeed(pos.getX(), pos.getY(), pos.getZ());
            boolean tuft = level.getBlockState(pos.above()).isAir() && (seed >>> 16 & 1) == 0;
            return tuft ? base.derive().with(TUFT, (int) (seed >>> 20 & VARIANTS - 1)).build() : base;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                                        ModelData data, @Nullable RenderType renderType) {
            List<BakedQuad> quads = super.getQuads(state, side, random, data, renderType);
            Integer index = data.get(TUFT);
            if (side != null || index == null) return quads;
            BakedModel grass = Minecraft.getInstance().getModelManager().getModel(variant(index));
            List<BakedQuad> result = new ArrayList<>(quads);
            for (BakedQuad quad : grass.getQuads(null, null, random, ModelData.EMPTY, null)) {
                int[] vertices = quad.getVertices().clone();
                int stride = vertices.length / 4;
                for (int v = 0; v < 4; v++) {
                    float y = Float.intBitsToFloat(vertices[v * stride + 1]) + lift / 16.0F;
                    vertices[v * stride + 1] = Float.floatToRawIntBits(y);
                }
                result.add(new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), quad.getSprite(),
                        quad.isShade(), quad.hasAmbientOcclusion()));
            }
            return result;
        }
    }

    private GrassTufts() {
    }
}
