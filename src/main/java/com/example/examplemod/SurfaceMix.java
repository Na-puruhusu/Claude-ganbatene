package com.example.examplemod;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** 地表の色を混ぜる。近景(SmoothSurfaceFeature)と遠景(FarTerrain)で同じ結果になるように共有する。 */
final class SurfaceMix {
    /** 沢の位置を決めるノイズ。地形を刻むときと同じもの。 */
    private static final ResourceKey<NormalNoise.NoiseParameters> GULLY =
            ResourceKey.create(Registries.NOISE, new ResourceLocation(ExampleMod.MODID, "gully"));

    static double gully(RandomState random, int x, int z) {
        return random.getOrCreateNoise(GULLY).getValue(x, 0, z);
    }

    /**
     * slope は4ブロック進んだときの段差。gully は0に近いほど沢の底。
     * y は地面の一番上の固体ブロックの1つ上。
     */
    static String pick(String base, long seed, int x, int y, int z, double slope, double gully) {
        double large = noise(seed, x, z, 37);
        double small = noise(seed + 71, x, z, 11);
        switch (base) {
            case "grass_block" -> {
                // 土は、斜面の沢沿いに細く出すだけ。平地には出さない
                if (slope > 2.5 && Math.abs(gully) < 0.035 && small > -0.2) return "coarse_dirt";
            }
            case "stone" -> {
                // 横縞の地層。境目は場所によって上下する
                int layer = Math.floorMod(y + (int) Math.round(large * 10 + small * 2), 32);
                // 緩めの岩場には、段に沿って草の筋を残す
                if (slope <= 9 && layer % 16 < 2 && small > 0) return "grass_block";
                if (Math.abs(gully) < 0.03) return "gravel";
                if (layer >= 9 && layer < 13) return "tuff";
                if (layer >= 21 && layer < 25) return "diorite";
                if (layer >= 25) return "andesite";
            }
            case "snow_block" -> {
                // まだら雪: ところどころ岩がのぞく
                double v = large * 0.7 + small * 0.3;
                if (v < -0.3) return "stone";
                if (v < -0.22) return "andesite";
            }
            default -> {
            }
        }
        return base;
    }

    /** -1〜1 のなめらかな乱数。 */
    private static double noise(long seed, int x, int z, int size) {
        int cx = Math.floorDiv(x, size);
        int cz = Math.floorDiv(z, size);
        double fx = fade(Math.floorMod(x, size) / (double) size);
        double fz = fade(Math.floorMod(z, size) / (double) size);
        double near = value(seed, cx, cz) * (1 - fx) + value(seed, cx + 1, cz) * fx;
        double far = value(seed, cx, cz + 1) * (1 - fx) + value(seed, cx + 1, cz + 1) * fx;
        return near * (1 - fz) + far * fz;
    }

    private static double fade(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double value(long seed, int x, int z) {
        long h = seed ^ (x * 341873128712L) ^ (z * 132897987541L);
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-52 - 1.0;
    }

    private SurfaceMix() {
    }
}
