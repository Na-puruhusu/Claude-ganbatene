package com.example.examplemod;

/** 街の形を決める乱数。同じ引数には同じ値を返す。 */
final class CityHash {
    static long hash(long seed, int x, int z) {
        long h = seed ^ (x * 341873128712L) ^ (z * 132897987541L);
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        return h ^ (h >>> 31);
    }

    static int pick(long h, int shift, int bound) {
        return (int) Math.floorMod(h >>> shift, (long) bound);
    }

    private CityHash() {
    }
}
