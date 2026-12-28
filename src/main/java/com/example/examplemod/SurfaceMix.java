package com.example.examplemod;

/** 地表の色を混ぜる。近景(SmoothSurfaceFeature)と遠景(FarTerrain)で同じ結果になるように共有する。 */
final class SurfaceMix {
    static String pick(String base, long seed, int x, int y, int z) {
        double large = noise(seed, x, z, 37);
        double small = noise(seed + 71, x, z, 11);
        double v = large * 0.7 + small * 0.3;
        switch (base) {
            case "grass_block" -> {
                if (v > 0.45) return "coarse_dirt";
                if (v < -0.55) return "stone";
            }
            case "stone" -> {
                // 高さで層状に色が変わる。境目は場所によって上下する
                int band = Math.floorMod(Math.floorDiv(y + (int) (large * 14), 9), 4);
                if (v > 0.45) return "gravel";
                if (band == 0) return "andesite";
                if (band == 2 && small > 0) return "tuff";
            }
            case "snow_block" -> {
                // まだら雪: ところどころ岩がのぞく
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
