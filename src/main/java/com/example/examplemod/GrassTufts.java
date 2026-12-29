package com.example.examplemod;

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
import net.minecraft.world.level.block.Blocks;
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
import java.util.concurrent.ConcurrentHashMap;

/**
 * 草ブロックと草の層の上に、短い草の株を表示する(見た目だけ)。
 * 現実の草地のように、濃い所と地面が見える所ができるよう、場所ごとに密度と株の並びを選ぶ。
 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GrassTufts {
    private static final int LEVELS = 3;
    private static final int VARIANTS = 6;
    private static final ModelProperty<Integer> TUFT = new ModelProperty<>();

    private static ResourceLocation tuft(int index) {
        return new ResourceLocation(ExampleMod.MODID,
                "block/tuft_" + (index / VARIANTS + 1) + "_" + (index % VARIANTS));
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        for (int i = 0; i < LEVELS * VARIANTS; i++) event.register(tuft(i));
    }

    @SubscribeEvent
    public static void wrap(ModelEvent.ModifyBakingResult event) {
        Map<ResourceLocation, BakedModel> models = event.getModels();
        BakedModel[] tufts = new BakedModel[LEVELS * VARIANTS];
        for (int i = 0; i < tufts.length; i++) tufts[i] = models.get(tuft(i));
        for (ResourceLocation id : new ArrayList<>(models.keySet())) {
            if (!(id instanceof ModelResourceLocation model)) continue;
            int lift;
            if (model.getNamespace().equals("minecraft") && model.getPath().equals("grass_block")
                    && model.getVariant().equals("snowy=false")) {
                lift = 0;
            } else if (model.getNamespace().equals(ExampleMod.MODID) && model.getPath().equals("grass_layer")
                    && model.getVariant().startsWith("layers=")) {
                // 株のモデルはブロックの上面(16)の高さなので、層の高さまで下げる
                lift = Integer.parseInt(model.getVariant().substring("layers=".length())) * 2 - 16;
            } else {
                continue;
            }
            models.put(id, new Tufted(models.get(id), tufts, lift));
        }
    }

    private static final class Tufted extends BakedModelWrapper<BakedModel> {
        private final BakedModel[] tufts;
        private final int lift;
        private final Map<Integer, List<BakedQuad>> cache = new ConcurrentHashMap<>();

        private Tufted(BakedModel original, BakedModel[] tufts, int lift) {
            super(original);
            this.tufts = tufts;
            this.lift = lift;
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            ModelData base = super.getModelData(level, pos, state, data);
            BlockState above = level.getBlockState(pos.above());
            if (!above.isAir() && !above.is(Blocks.GRASS)) return base;
            long hash = Mth.getSeed(pos.getX(), pos.getY() + 31, pos.getZ());
            // 大小2つのむらと、ブロックごとのばらつきを重ねる
            double density = SurfaceMix.noise(5L, pos.getX(), pos.getZ(), 9) * 0.65
                    + SurfaceMix.noise(6L, pos.getX(), pos.getZ(), 4) * 0.35
                    + ((hash >>> 8 & 255) / 255.0 - 0.5) * 0.5;
            if (density < -0.32) return base;
            int level3 = density < 0 ? 0 : density < 0.32 ? 1 : 2;
            int variant = (int) Math.floorMod(hash >>> 20, (long) VARIANTS);
            return base.derive().with(TUFT, level3 * VARIANTS + variant).build();
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                                        ModelData data, @Nullable RenderType renderType) {
            List<BakedQuad> quads = super.getQuads(state, side, random, data, renderType);
            Integer index = data.get(TUFT);
            if (side != null || index == null) return quads;
            List<BakedQuad> result = new ArrayList<>(quads);
            result.addAll(cache.computeIfAbsent(index, i -> lifted(tufts[i], random)));
            return result;
        }

        private List<BakedQuad> lifted(BakedModel model, RandomSource random) {
            List<BakedQuad> result = new ArrayList<>();
            for (BakedQuad quad : model.getQuads(null, null, random, ModelData.EMPTY, null)) {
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
