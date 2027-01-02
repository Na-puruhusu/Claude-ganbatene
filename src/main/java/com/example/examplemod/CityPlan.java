package com.example.examplemod;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import static com.example.examplemod.CityHash.hash;
import static com.example.examplemod.CityHash.pick;

/**
 * ビル街の配置と形。ワールドの種と地形の式だけで決まるので、
 * 本物のチャンク({@link CityFeature})と遠景({@link FarTerrain})が同じ街を作れる。
 */
final class CityPlan {
    /** 街を探すマス目の大きさ。1マスに多くて1つ。 */
    static final int CELL = 1280;
    /** 街の外側で、元の地形になじませる幅。 */
    static final int BLEND = 32;
    /** 建物の一番高いところ(地面からの高さ)。屋上の物を含む。 */
    static final int MAX_HEIGHT = CityBuilding.MAX_FLOORS * CityBuilding.FLOOR + 12;

    /** base は道路の上に立つ高さ。地面の一番上のブロックは base - 1。 */
    record City(int x, int z, int half, int base, boolean ruined) {
        /** 街の外周から外へ何ブロックか。中なら0以下。 */
        int outside(int px, int pz) {
            return Math.max(Math.abs(px - x), Math.abs(pz - z)) - half;
        }
    }

    private static final Map<RandomState, CityPlan> PLANS = new WeakHashMap<>();

    private final Map<Long, Optional<City>> cells = new ConcurrentHashMap<>();
    private final Map<City, CityLayout> layouts = new ConcurrentHashMap<>();

    static synchronized CityPlan of(RandomState random) {
        return PLANS.computeIfAbsent(random, key -> new CityPlan());
    }

    /** この地形の地上世界なら生成器を返す。それ以外は null。 */
    static NoiseBasedChunkGenerator generatorOf(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD
                && level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator
                && generator.stable(NoiseGeneratorSettings.OVERWORLD) ? generator : null;
    }

    /** この列に関係する街(なじませる帯を含む)。なければ null。 */
    City cityAt(ServerLevel level, int x, int z) {
        City city = cell(level, Math.floorDiv(x, CELL), Math.floorDiv(z, CELL));
        return city != null && city.outside(x, z) <= BLEND ? city : null;
    }

    City cell(ServerLevel level, int cx, int cz) {
        long key = (long) cx << 32 | cz & 0xffffffffL;
        Optional<City> found = cells.get(key);
        if (found == null) {
            found = Optional.ofNullable(find(level, cx, cz));
            cells.putIfAbsent(key, found);
        }
        return found.orElse(null);
    }

    /** マス目の中で、何か所か試して平らな土地を探す。街全体はマス目からはみ出さない。 */
    private City find(ServerLevel level, int cx, int cz) {
        NoiseBasedChunkGenerator generator = generatorOf(level);
        if (generator == null) return null;
        RandomState random = level.getChunkSource().randomState();
        for (int attempt = 0; attempt < 12; attempt++) {
            long h = hash(level.getSeed() ^ 0x43495459L, cx * 31 + attempt, cz);
            int half = 160 + pick(h, 0, 81);
            int range = CELL - 2 * (half + BLEND);
            int x = cx * CELL + half + BLEND + pick(h, 12, range);
            int z = cz * CELL + half + BLEND + pick(h, 32, range);
            int[] heights = new int[81];
            boolean ok = true;
            for (int i = 0; i < 81 && ok; i++) {
                int px = x + (i % 9 - 4) * half / 4;
                int pz = z + (i / 9 - 4) * half / 4;
                int height = (int) Math.round(FarTerrain.surfaceHeight(level, random, px, pz));
                heights[i] = height;
                Holder<Biome> biome = generator.getBiomeSource()
                        .getNoiseBiome(px >> 2, height >> 2, pz >> 2, random.sampler());
                String name = FarTerrain.path(biome);
                ok = height > 65 && !name.contains("ocean") && !name.contains("river") && !name.contains("swamp");
            }
            if (!ok) continue;
            Arrays.sort(heights);
            // 端の数点の出っ張りは許して、全体がなだらかな場所を選ぶ
            if (heights[76] - heights[4] > 20) continue;
            return new City(x, z, half, heights[40], (h >>> 52 & 1) == 0);
        }
        return null;
    }

    /** 1列分の情報。{@link #at} で高さごとのブロックを調べる。 */
    record Column(CityColumn column, int base) {
        /** 地面の一番上(y = base - 1)のブロック。 */
        String ground() {
            return column.ground();
        }

        /** y >= base のブロック。何もなければ "air"。 */
        String at(int y) {
            return column.at(y - base + 1);
        }
    }

    Column column(ServerLevel level, City city, int x, int z) {
        long seed = level.getSeed();
        CityLayout layout = layouts.computeIfAbsent(city,
                key -> new CityLayout(hash(seed, key.x, key.z), key.x, key.z, key.half, key.ruined));
        return new Column(new CityColumn(layout, seed, city.ruined, x, z), city.base);
    }

    /** なじませる帯の高さ。outside は街の外周からの距離。 */
    static int blend(City city, int natural, int outside) {
        double t = Math.max(0, Math.min(1, outside / (double) BLEND));
        t = t * t * (3 - 2 * t);
        return (int) Math.round(city.base + (natural - city.base) * t);
    }
}
