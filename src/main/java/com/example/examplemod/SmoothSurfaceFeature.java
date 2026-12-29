package com.example.examplemod;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * 地表の段差を層ブロックでならす。周囲7x7の地面の高さの平均に、各列の表面を合わせる。
 * 高さは地形生成時点のもの (OCEAN_FLOOR_WG) を使うので、木や隣のチャンクの加工に影響されにくい。
 */
public class SmoothSurfaceFeature extends Feature<NoneFeatureConfiguration> {
    private static final int RADIUS = 3;
    /** これより急な段差がある場所は崖とみなして触らない。 */
    private static final int MAX_STEP = 3;

    public SmoothSurfaceFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        int startX = context.origin().getX() & ~15;
        int startZ = context.origin().getZ() & ~15;

        int size = 16 + RADIUS * 2;
        int[][] heights = new int[size][size];
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                heights[x][z] = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,
                        startX + x - RADIUS, startZ + z - RADIUS);
            }
        }

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean changed = false;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                boolean steep = rocky(level, pos, startX + x, startZ + z, heights, x + RADIUS, z + RADIUS);
                double slope = slope(heights, x + RADIUS, z + RADIUS);
                mix(level, pos, startX + x, startZ + z, heights[x + RADIUS][z + RADIUS], slope);
                if (steep) {
                    strata(level, pos, startX + x, startZ + z, heights[x + RADIUS][z + RADIUS]);
                    changed = true;
                    continue;
                }
                changed |= smooth(level, pos, startX + x, startZ + z, heights, x + RADIUS, z + RADIUS);
            }
        }
        Scenery.place(level, context.random(), startX, startZ, heights, RADIUS);
        return changed;
    }

    /** 4ブロックあたりの段差。斜め向きの斜面も拾えるように、2方向を合成する。 */
    private static double slope(int[][] heights, int i, int j) {
        return Math.hypot(heights[i + 2][j] - heights[i - 2][j], heights[i][j + 2] - heights[i][j - 2]);
    }

    /** 崖の側面に見える部分にも地層を入れる。 */
    private void strata(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int z, int height) {
        for (int depth = 2; depth <= 6; depth++) {
            if (!level.getBlockState(pos.set(x, height - depth, z)).is(Blocks.STONE)) continue;
            // 側面には草や砂利を置かない (slope と gully に大きい値を渡す)
            Block block = rock(SurfaceMix.pick("stone", level.getSeed(), x, height - depth + 1, z, 100, 1));
            if (block != Blocks.STONE) {
                level.setBlock(pos.set(x, height - depth, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static Block rock(String name) {
        return switch (name) {
            case "andesite" -> Blocks.ANDESITE;
            case "diorite" -> Blocks.DIORITE;
            case "tuff" -> Blocks.TUFF;
            default -> Blocks.STONE;
        };
    }

    /** 急斜面(4ブロックで7段以上)は、草や土を岩肌にする。遠景の色の決め方と合わせている。 */
    private boolean rocky(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int z,
                          int[][] heights, int i, int j) {
        if (slope(heights, i, j) <= 5.5) return false;
        int height = heights[i][j];
        for (int depth = 1; depth <= 6; depth++) {
            BlockState state = level.getBlockState(pos.set(x, height - depth, z));
            if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
                    || state.is(Blocks.PODZOL)) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        // 支えを失った草花を消す
        BlockState above = level.getBlockState(pos.set(x, height, z));
        if (isRemovablePlant(above)) {
            if (above.getBlock() instanceof DoublePlantBlock) {
                level.setBlock(pos.set(x, height + 1, z), Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            level.setBlock(pos.set(x, height, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        return true;
    }

    /** 地表の1ブロックを、遠景と同じ決め方で混ぜる。 */
    private void mix(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int z, int height, double slope) {
        BlockState ground = level.getBlockState(pos.set(x, height - 1, z));
        String base = ground.is(Blocks.GRASS_BLOCK) ? "grass_block" : ground.is(Blocks.STONE) ? "stone"
                : ground.is(Blocks.SNOW_BLOCK) ? "snow_block" : null;
        if (base == null) return;
        double gully = SurfaceMix.gully(level.getLevel().getChunkSource().randomState(), x, z);
        String picked = SurfaceMix.pick(base, level.getSeed(), x, height, z, slope, gully);
        if (picked.equals(base)) return;
        Block block = switch (picked) {
            case "coarse_dirt" -> Blocks.COARSE_DIRT;
            case "gravel" -> level.getBlockState(pos.set(x, height - 2, z)).isAir() ? null : Blocks.GRAVEL;
            case "grass_block" -> level.getBlockState(pos.set(x, height, z)).isAir() ? Blocks.GRASS_BLOCK : null;
            default -> rock(picked);
        };
        if (block == null) return;
        // 草を岩に変えるのは、上に何も生えていない場所だけ
        if (block != Blocks.COARSE_DIRT && base.equals("grass_block")
                && !level.getBlockState(pos.set(x, height, z)).isAir()) return;
        level.setBlock(pos.set(x, height - 1, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private boolean smooth(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int z,
                           int[][] heights, int i, int j) {
        int height = heights[i][j];
        int sum = 0;
        boolean uneven = false;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                int other = heights[i + dx][j + dz];
                if (Math.abs(other - height) > MAX_STEP) return false;
                sum += other;
                uneven |= other != height;
            }
        }
        int width = RADIUS * 2 + 1;
        int eighths = Math.round((sum / (float) (width * width) - height) * 8);
        // 平らな場所は触らない。斜面の中の段差0の列は、側面を草にするため厚さ8の層に置き換える
        if (!uneven) return false;

        BlockState ground = level.getBlockState(pos.set(x, height - 1, z));
        Block layer = layerFor(ground);
        if (layer == null) return false;

        BlockState above = level.getBlockState(pos.set(x, height, z));
        if (above.is(Blocks.SNOW)) {
            // 雪原は、上に乗っている雪を厚くしてならす
            if (eighths <= 0) return false;
            int snow = Math.min(7, above.getValue(SnowLayerBlock.LAYERS) + eighths);
            level.setBlock(pos, above.setValue(SnowLayerBlock.LAYERS, snow), Block.UPDATE_CLIENTS);
            return true;
        }
        // 花と草は消してならす。木や作物などがある列はそのまま
        boolean plant = isRemovablePlant(above);
        if (!above.isAir() && !plant) return false;
        if (nextToFluid(level, pos, x, height, z)) return false;

        if (plant && above.getBlock() instanceof DoublePlantBlock) {
            // 背の高い植物は上半分を先に消す
            level.setBlock(pos.set(x, height + 1, z), Blocks.AIR.defaultBlockState(),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        if (eighths > 0) {
            level.setBlock(pos.set(x, height, z),
                    layer.defaultBlockState().setValue(LayerBlock.LAYERS, Math.min(7, eighths)), Block.UPDATE_CLIENTS);
        } else {
            if (plant) level.setBlock(pos.set(x, height, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(pos.set(x, height - 1, z),
                    layer.defaultBlockState().setValue(LayerBlock.LAYERS, Math.max(1, Math.min(8, 8 + eighths))), Block.UPDATE_CLIENTS);
        }
        return true;
    }

    private static boolean isRemovablePlant(BlockState state) {
        return state.is(BlockTags.FLOWERS) || state.is(Blocks.GRASS) || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN) || state.is(Blocks.DEAD_BUSH);
    }

    private boolean nextToFluid(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!level.getFluidState(pos.set(x + dx, y - 1, z + dz)).isEmpty()) return true;
            }
        }
        return false;
    }

    private static Block layerFor(BlockState ground) {
        if (ground.is(Blocks.GRASS_BLOCK)) return ModContent.GRASS_LAYER.get();
        if (ground.is(Blocks.DIRT) || ground.is(Blocks.COARSE_DIRT) || ground.is(Blocks.PODZOL)) {
            return ModContent.DIRT_LAYER.get();
        }
        if (ground.is(Blocks.SAND)) return ModContent.SAND_LAYER.get();
        if (ground.is(Blocks.RED_SAND)) return ModContent.RED_SAND_LAYER.get();
        return null;
    }
}
