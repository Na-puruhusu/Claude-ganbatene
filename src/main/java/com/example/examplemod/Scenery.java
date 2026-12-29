package com.example.examplemod;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 地表をならした後に、草むら、低木、岩を置く。走りやすさのため、どれもまばらにする。
 * 隣のチャンクの高さの読み取りに影響しないよう、固い物はチャンクの内側にだけ置く。
 */
final class Scenery {
    static void place(WorldGenLevel level, RandomSource random, int startX, int startZ,
                      int[][] heights, int radius) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // 岩: 斜面のふもとに多く、平地ではまれ
        int cx = 5 + random.nextInt(6);
        int cz = 5 + random.nextInt(6);
        int i = cx + radius;
        int j = cz + radius;
        double slope = Math.hypot(heights[i + 2][j] - heights[i - 2][j], heights[i][j + 2] - heights[i][j - 2]);
        if (random.nextFloat() < (slope > 1.5 && slope <= 6 ? 0.2F : 0.03F)) {
            boulder(level, random, pos, startX + cx, heights[i][j], startZ + cz);
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                plant(level, random, pos, startX + x, heights[x + radius][z + radius], startZ + z,
                        x >= 3 && x <= 12 && z >= 3 && z <= 12);
            }
        }
    }

    private static boolean soil(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.COARSE_DIRT)
                || state.is(ModContent.GRASS_LAYER.get()) && state.getValue(LayerBlock.LAYERS) == 8;
    }

    private static void boulder(WorldGenLevel level, RandomSource random, BlockPos.MutableBlockPos pos,
                                int x, int y, int z) {
        BlockState ground = level.getBlockState(pos.set(x, y - 1, z));
        if (!soil(ground) || !level.getFluidState(pos.set(x, y, z)).isEmpty()) return;
        // ほとんどは小さく、まれに大きい
        double size = 0.9 + random.nextDouble() * random.nextDouble() * 1.6;
        double sx = size * (0.8 + random.nextDouble() * 0.4);
        double sz = size * (0.8 + random.nextDouble() * 0.4);
        double sy = size * 0.75;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    double d = dx * dx / (sx * sx) + dy * dy / (sy * sy) + dz * dz / (sz * sz);
                    if (d > 0.8 + random.nextDouble() * 0.4) continue;
                    Block block = switch (random.nextInt(8)) {
                        case 0 -> Blocks.MOSSY_COBBLESTONE;
                        case 1 -> Blocks.COBBLESTONE;
                        case 2, 3 -> Blocks.ANDESITE;
                        default -> Blocks.STONE;
                    };
                    level.setBlock(pos.set(x + dx, y + dy, z + dz), block.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void plant(WorldGenLevel level, RandomSource random, BlockPos.MutableBlockPos pos,
                              int x, int y, int z, boolean inner) {
        // 群れになるように、場所ごとの濃さをなめらかに変える
        double density = SurfaceMix.noise(level.getSeed() + 191, x, z, 23);
        if (density < 0.05) return;
        if (!soil(level.getBlockState(pos.set(x, y - 1, z)))) return;
        if (!level.getBlockState(pos.set(x, y, z)).isAir()) return;
        float roll = random.nextFloat();
        if (inner && density > 0.45 && roll < 0.05F) {
            BlockState leaves = (random.nextInt(4) == 0 ? Blocks.AZALEA_LEAVES : Blocks.OAK_LEAVES)
                    .defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            level.setBlock(pos, leaves, Block.UPDATE_CLIENTS);
        } else if (roll < density * 0.45) {
            int kind = random.nextInt(12);
            if (kind == 0 && level.getBlockState(pos.set(x, y + 1, z)).isAir()) {
                DoublePlantBlock.placeAt(level, Blocks.TALL_GRASS.defaultBlockState(), pos.set(x, y, z),
                        Block.UPDATE_CLIENTS);
            } else {
                level.setBlock(pos.set(x, y, z),
                        (kind <= 2 ? Blocks.FERN : Blocks.GRASS).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    private Scenery() {
    }
}
