package com.example.examplemod;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiDistantGeneratorMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGeneratorReturnType;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.interfaces.override.worldGenerator.IDhApiWorldGenerator;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.methods.events.DhApiEventRegister;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiLevelLoadEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Distant Horizons の遠景を、チャンクを作らずに地形の式から直接作る。
 * 高さは4ブロックごとに計算して補間し、地表の色はバイオームと傾斜から決める。森には簡単な形の木を置く。
 * 近づいて本物のチャンクができると、DH 側でそちらに置き換わる。
 */
public final class FarTerrain implements IDhApiWorldGenerator {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 川の補正。検査で速さを比べるときだけ切る。 */
    static volatile boolean rivers = true;
    /** 生成した遠景の区画数(自動検査で確認する)。 */
    static final AtomicInteger GENERATED = new AtomicInteger();
    /** 依頼を受けた数。生成した数との差で、止まっていないか分かる。 */
    static final AtomicInteger REQUESTED = new AtomicInteger();
    /** そのうち、粗い刻みで作った数。 */
    static final AtomicInteger GENERATED_COARSE = new AtomicInteger();
    /** データ1枚の一辺の列数。 */
    private static final int WIDTH = 64;
    /** 高さを計算する間隔(ブロック)。粗い区画では広げる。 */
    private static final int NEAR_STEP = 4;
    private static final int FAR_STEP = 8;
    /** 受け付ける一番粗い刻み。2 は4ブロック刻み。 */
    private static final byte LARGEST_DETAIL = 2;
    /** 隣の区画にある木の枝も描けるよう、外側にも余分に計算する。 */
    private static final int MARGIN = 2;
    private static final int SEA_LEVEL = 63;
    /** 木を置くマス目の大きさ(ブロック)。 */
    private static final int TREE_CELL = 6;

    /** 検査用に、最後に登録したもの。 */
    static volatile FarTerrain registered;

    private final ServerLevel level;
    private final IDhApiLevelWrapper wrapper;
    private final RandomState random;
    private final NoiseBasedChunkGenerator generator;
    private final Map<String, IDhApiBlockStateWrapper> blocks = new ConcurrentHashMap<>();
    private final Map<String, IDhApiBiomeWrapper> biomes = new ConcurrentHashMap<>();

    private FarTerrain(ServerLevel level, IDhApiLevelWrapper wrapper, NoiseBasedChunkGenerator generator) {
        this.level = level;
        this.wrapper = wrapper;
        this.generator = generator;
        this.random = level.getChunkSource().randomState();
    }

    static void init() {
        DhApiEventRegister.on(DhApiLevelLoadEvent.class, new DhApiLevelLoadEvent() {
            @Override
            public void onLevelLoad(DhApiEventParam<EventParam> input) {
                IDhApiLevelWrapper wrapper = input.value.levelWrapper;
                // この式は、同梱の地形を使う通常の地上世界にだけ当てはまる
                if (wrapper.getWrappedMcObject() instanceof ServerLevel level
                        && level.dimension() == Level.OVERWORLD
                        && level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator
                        && generator.stable(NoiseGeneratorSettings.OVERWORLD)) {
                    FarTerrain terrain = new FarTerrain(level, wrapper, generator);
                    var result = DhApi.worldGenOverrides.registerWorldGeneratorOverride(wrapper, terrain);
                    LOGGER.info("遠景の簡易生成を登録: success={} {}", result.success, result.message);
                    if (result.success) registered = terrain;
                }
            }
        });
    }

    /** 地表の高さ(一番上の固体ブロックの1つ上)を、地形の式から求める。 */
    double surfaceHeight(int x, int z) {
        // depth は「高さによる直線の減少 + 地点ごとの値」。定数は noise_settings の final_density に合わせる
        double depthAtZero = random.router().depth().compute(new DensityFunction.SinglePointContext(x, 0, z));
        double offset = depthAtZero - (1.5 - 64 * 3.0 / 832);
        double y = 0;
        double threshold = -0.0503;
        for (int i = 0; i < 3; i++) {
            y = -64 + (1.5 + offset - threshold) * 832 / 3.0;
            // y=240 より上は、密度が少しずつ弱められる
            double slide = Math.max(0.2, Math.min(1.0, (704 - y) / 464.0));
            threshold = 0.0278125 / slide - 0.078125;
        }
        return Math.max(level.getMinBuildHeight() + 1, Math.min(level.getMaxBuildHeight() - 16, y));
    }

    private Holder<Biome> biomeAt(int x, int y, int z) {
        return generator.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, random.sampler());
    }

    private static String path(Holder<Biome> biome) {
        return biome.unwrapKey().map(key -> key.location().getPath()).orElse("plains");
    }

    private static boolean isRiver(Holder<Biome> biome) {
        return path(biome).endsWith("river");
    }

    /** 川の近くで細かく計算し直した1点。 */
    private record Point(double height, Holder<Biome> biome) {
    }

    private static String surfaceBlock(Holder<Biome> biome, String name, int x, int y, int z, int slope) {
        if (slope > 5) return "stone";
        if (name.contains("badlands")) return "red_sand";
        if (name.equals("desert") || name.contains("beach")) return "sand";
        if (name.startsWith("stony") || name.contains("gravelly")) return "stone";
        if (biome.value().coldEnoughToSnow(new BlockPos(x, y, z))) return "snow_block";
        if (y <= SEA_LEVEL + 1) return "sand";
        return "grass_block";
    }

    /** 木の種類と、マス目1つに生える確率。 */
    private record TreeType(String log, String leaves, double chance, boolean conifer) {
    }

    private static TreeType treeType(String biome) {
        return switch (biome) {
            case "forest", "flower_forest" -> new TreeType("oak_log", "oak_leaves", 0.7, false);
            case "dark_forest" -> new TreeType("dark_oak_log", "dark_oak_leaves", 0.95, false);
            case "birch_forest", "old_growth_birch_forest" -> new TreeType("birch_log", "birch_leaves", 0.7, false);
            case "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga" ->
                    new TreeType("spruce_log", "spruce_leaves", 0.75, true);
            case "snowy_taiga", "grove" -> new TreeType("spruce_log", "spruce_leaves", 0.5, true);
            case "jungle", "bamboo_jungle" -> new TreeType("jungle_log", "jungle_leaves", 0.9, false);
            case "sparse_jungle" -> new TreeType("jungle_log", "jungle_leaves", 0.2, false);
            case "windswept_forest" -> new TreeType("spruce_log", "spruce_leaves", 0.35, true);
            case "swamp" -> new TreeType("oak_log", "oak_leaves", 0.2, false);
            case "mangrove_swamp" -> new TreeType("mangrove_log", "mangrove_leaves", 0.6, false);
            case "cherry_grove" -> new TreeType("cherry_log", "cherry_leaves", 0.4, false);
            case "savanna", "savanna_plateau" -> new TreeType("acacia_log", "acacia_leaves", 0.08, false);
            case "wooded_badlands" -> new TreeType("oak_log", "oak_leaves", 0.2, false);
            case "plains", "meadow" -> new TreeType("oak_log", "oak_leaves", 0.008, false);
            default -> null;
        };
    }

    /** ある列にかかる木。bottom から top までが葉(幹の列は地面から幹)。 */
    private record Tree(TreeType type, int bottom, int top, boolean trunk) {
    }

    private static long hash(long seed, int x, int z) {
        long h = seed ^ (x * 341873128712L) ^ (z * 132897987541L);
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        return h ^ (h >>> 31);
    }

    /** 区画ごとに計算した高さとバイオーム。 */
    private final class Samples {
        final int originX;
        final int originZ;
        final int step;
        final int grid;
        final double[][] heights;
        final Holder<Biome>[][] biomes;
        /** 粗い区画の川の近くだけで使う、4ブロックおきの値。 */
        private final Map<Long, Point> fine = new HashMap<>();

        @SuppressWarnings("unchecked")
        Samples(int originX, int originZ, int detail) {
            this.step = detail == 0 ? NEAR_STEP : FAR_STEP;
            this.grid = (WIDTH << detail) / step + 1 + MARGIN * 2;
            this.heights = new double[grid][grid];
            this.biomes = new Holder[grid][grid];
            this.originX = originX;
            this.originZ = originZ;
            for (int i = 0; i < grid; i++) {
                for (int j = 0; j < grid; j++) {
                    int x = originX + (i - MARGIN) * step;
                    int z = originZ + (j - MARGIN) * step;
                    heights[i][j] = surfaceHeight(x, z);
                    biomes[i][j] = biomeAt(x, (int) heights[i][j], z);
                }
            }
        }

        private int index(int local) {
            return Math.max(0, Math.min(grid - 2, Math.floorDiv(local, step) + MARGIN));
        }

        private Point point(int x, int z) {
            return fine.computeIfAbsent(((long) x << 32) ^ (z & 0xFFFFFFFFL), key -> {
                double y = surfaceHeight(x, z);
                return new Point(y, biomeAt(x, (int) y, z));
            });
        }

        /** 粗い区画で、周りの4点のどれかが川。 */
        private boolean nearRiver(int x, int z) {
            if (!rivers || step == NEAR_STEP) return false;
            int i = index(x - originX);
            int j = index(z - originZ);
            return isRiver(biomes[i][j]) || isRiver(biomes[i + 1][j])
                    || isRiver(biomes[i][j + 1]) || isRiver(biomes[i + 1][j + 1]);
        }

        int height(int x, int z) {
            int value = nearRiver(x, z) ? fineHeight(x, z) : coarseHeight(x, z);
            // 川は海面とほぼ同じ高さになりやすく、丸めで陸になると途切れるので水にする
            if (rivers && value <= SEA_LEVEL + 1 && isRiver(biome(x, z))) return SEA_LEVEL - 1;
            return value;
        }

        private int fineHeight(int x, int z) {
            int x0 = Math.floorDiv(x, NEAR_STEP) * NEAR_STEP;
            int z0 = Math.floorDiv(z, NEAR_STEP) * NEAR_STEP;
            double fx = (x - x0) / (double) NEAR_STEP;
            double fz = (z - z0) / (double) NEAR_STEP;
            double near = point(x0, z0).height() * (1 - fx)
                    + (fx == 0 ? 0 : point(x0 + NEAR_STEP, z0).height() * fx);
            if (fz == 0) return (int) Math.round(near);
            double far = point(x0, z0 + NEAR_STEP).height() * (1 - fx)
                    + (fx == 0 ? 0 : point(x0 + NEAR_STEP, z0 + NEAR_STEP).height() * fx);
            return (int) Math.round(near * (1 - fz) + far * fz);
        }

        private int coarseHeight(int x, int z) {
            int i = index(x - originX);
            int j = index(z - originZ);
            double fx = (x - originX - (i - MARGIN) * step) / (double) step;
            double fz = (z - originZ - (j - MARGIN) * step) / (double) step;
            double near = heights[i][j] * (1 - fx) + heights[i + 1][j] * fx;
            double far = heights[i][j + 1] * (1 - fx) + heights[i + 1][j + 1] * fx;
            return (int) Math.round(near * (1 - fz) + far * fz);
        }

        int slope(int x, int z) {
            int i = index(x - originX);
            int j = index(z - originZ);
            // 傾斜の判定は4ブロックあたりの高低差なので、間隔に合わせて直す
            return (int) Math.ceil(Math.hypot(heights[i + 1][j] - heights[i][j],
                    heights[i][j + 1] - heights[i][j]) * NEAR_STEP / step);
        }

        Holder<Biome> biome(int x, int z) {
            if (nearRiver(x, z)) {
                return point(Math.floorDiv(x + NEAR_STEP / 2, NEAR_STEP) * NEAR_STEP,
                        Math.floorDiv(z + NEAR_STEP / 2, NEAR_STEP) * NEAR_STEP).biome();
            }
            return biomes[index(x - originX + step / 2)][index(z - originZ + step / 2)];
        }

        Tree tree(int x, int z) {
            int cellX = Math.floorDiv(x, TREE_CELL);
            int cellZ = Math.floorDiv(z, TREE_CELL);
            Tree best = null;
            for (int cx = cellX - 1; cx <= cellX + 1; cx++) {
                for (int cz = cellZ - 1; cz <= cellZ + 1; cz++) {
                    long h = hash(level.getSeed(), cx, cz);
                    int treeX = cx * TREE_CELL + (int) Math.floorMod(h >>> 8, (long) TREE_CELL);
                    int treeZ = cz * TREE_CELL + (int) Math.floorMod(h >>> 16, (long) TREE_CELL);
                    int dx = Math.abs(x - treeX);
                    int dz = Math.abs(z - treeZ);
                    if (dx > 2 || dz > 2 || (dx == 2 && dz == 2)) continue;
                    TreeType type = treeType(path(biome(treeX, treeZ)));
                    if (type == null || (h >>> 24 & 1023) / 1024.0 >= type.chance) continue;
                    int ground = height(treeX, treeZ);
                    if (ground <= SEA_LEVEL || slope(treeX, treeZ) > 6) continue;
                    int size = (int) (h >>> 40 & 1) + Math.max(dx, dz) * 0;
                    int distance = Math.max(dx, dz);
                    Tree tree;
                    if (type.conifer) {
                        // 円すい形: 中心ほど高く、外側ほど低い
                        tree = new Tree(type, ground + 2 + distance, ground + 9 + size - distance * 2, distance == 0);
                    } else {
                        tree = new Tree(type, ground + 3 + (distance == 2 ? 1 : 0),
                                ground + 7 + size - (distance == 2 ? 1 : 0), distance == 0);
                    }
                    if (best == null || tree.top > best.top) best = tree;
                }
            }
            return best;
        }
    }

    private IDhApiBlockStateWrapper block(String name) {
        return blocks.computeIfAbsent(name, key -> {
            try {
                return key.equals("air") ? DhApi.Delayed.wrapperFactory.getAirBlockStateWrapper()
                        : DhApi.Delayed.wrapperFactory.getDefaultBlockStateWrapper("minecraft:" + key, wrapper);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private IDhApiBiomeWrapper biomeWrapper(Holder<Biome> biome) {
        String name = biome.unwrapKey().map(key -> key.location().toString()).orElse("minecraft:plains");
        return biomes.computeIfAbsent(name, key -> {
            try {
                return DhApi.Delayed.wrapperFactory.getBiomeWrapper(key, wrapper);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** 上から順に積むための入れ物。高さは DH の決まりで、世界の底を0とする。 */
    private final class Column {
        final List<DhApiTerrainDataPoint> points = new ArrayList<>(6);
        final IDhApiBiomeWrapper biome;
        int top = level.getMaxBuildHeight();

        Column(IDhApiBiomeWrapper biome) {
            this.biome = biome;
        }

        void down(int bottom, String name, int skyLight) {
            if (bottom >= top) return;
            int min = level.getMinBuildHeight();
            points.add(DhApiTerrainDataPoint.create((byte) 0, 0, skyLight, bottom - min, top - min,
                    block(name), biome));
            top = bottom;
        }
    }

    /** 検査用: 区画を1つ作り、水面がある列の数を返す。 */
    int measure(int originX, int originZ, int detail) {
        IDhApiBlockStateWrapper water = block("water");
        int[] count = {0};
        IDhApiFullDataSource sink = (IDhApiFullDataSource) Proxy.newProxyInstance(
                IDhApiFullDataSource.class.getClassLoader(), new Class<?>[]{IDhApiFullDataSource.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("setApiDataPointColumn")) {
                        for (Object point : (List<?>) args[3]) {
                            if (((DhApiTerrainDataPoint) point).blockStateWrapper == water) {
                                count[0]++;
                                break;
                            }
                        }
                        return args[3];
                    }
                    return null;
                });
        fill(sink, originX, originZ, detail);
        return count[0];
    }

    private void fill(IDhApiFullDataSource data, int originX, int originZ, int detail) {
        Samples samples = new Samples(originX, originZ, detail);
        for (int relX = 0; relX < WIDTH; relX++) {
            for (int relZ = 0; relZ < WIDTH; relZ++) {
                int x = originX + (relX << detail);
                int z = originZ + (relZ << detail);
                int height = samples.height(x, z);
                Holder<Biome> biome = samples.biome(x, z);
                int slope = samples.slope(x, z);
                String base = surfaceBlock(biome, path(biome), x, height, z, slope);
                String surface = SurfaceMix.pick(base, level.getSeed(), x, height, z, slope,
                        SurfaceMix.gully(random, x, z));
                Column column = new Column(biomeWrapper(biome));
                Tree tree = samples.tree(x, z);
                if (tree != null && tree.top > height && detail > 0) {
                    // 粗い区画では幹や枝下の隙間が太く見えるので、地面まで葉にする
                    column.down(tree.top, "air", 15);
                    column.down(height, tree.type.leaves, 15);
                } else if (tree != null && tree.top > height) {
                    column.down(tree.top, "air", 15);
                    column.down(Math.max(height, tree.bottom), tree.type.leaves, 15);
                    column.down(height, tree.trunk ? tree.type.log : "air", 10);
                } else if (height < SEA_LEVEL) {
                    column.down(SEA_LEVEL, "air", 15);
                    column.down(height, "water", 15);
                } else {
                    column.down(height, "air", 15);
                }
                column.down(height - 1, surface, 15);
                if (base.equals("stone") && height >= SEA_LEVEL) {
                    strata(column, x, height - 1, z, 15);
                }
                column.down(level.getMinBuildHeight(), "stone", 0);
                data.setApiDataPointColumn(relX, relZ, EDhApiWorldGenerationStep.SURFACE, column.points);
            }
        }
    }

    /** 岩場の側面に見える部分の地層。同じ岩が続く区間はまとめる。 */
    private void strata(Column column, int x, int top, int z, int skyLight) {
        String current = null;
        for (int y = top - 1; y >= top - 12; y--) {
            String name = SurfaceMix.pick("stone", level.getSeed(), x, y + 1, z, 100, 1);
            if (current != null && !current.equals(name)) column.down(y + 1, current, skyLight);
            current = name;
        }
        column.down(top - 12, current, skyLight);
    }

    @Override
    public CompletableFuture<Void> generateLod(int chunkPosMinX, int chunkPosMinZ, int lodPosX, int lodPosZ,
            byte detailLevel, IDhApiFullDataSource data, EDhApiDistantGeneratorMode mode,
            ExecutorService pool, Consumer<IDhApiFullDataSource> consumer) {
        if (REQUESTED.incrementAndGet() <= 5) {
            LOGGER.info("遠景の依頼: detail={} mode={}", detailLevel, mode);
        }
        return CompletableFuture.runAsync(() -> {
            try {
                fill(data, chunkPosMinX << 4, chunkPosMinZ << 4, detailLevel);
            } catch (RuntimeException | Error e) {
                LOGGER.error("遠景の生成に失敗: detail={}", detailLevel, e);
                throw e;
            }
            consumer.accept(data);
            GENERATED.incrementAndGet();
            if (detailLevel > 0) GENERATED_COARSE.incrementAndGet();
        }, pool);
    }

    /** 遠い区画は、DH が後で粗くまとめるより、最初から粗く作るほうが速い。 */
    @Override
    public byte getLargestDataDetailLevel() {
        return LARGEST_DETAIL;
    }

    @Override
    public EDhApiWorldGeneratorReturnType getReturnType() {
        return EDhApiWorldGeneratorReturnType.API_DATA_SOURCES;
    }

    @Override
    public void preGeneratorTaskStart() {
    }

    @Override
    public void close() {
    }
}
