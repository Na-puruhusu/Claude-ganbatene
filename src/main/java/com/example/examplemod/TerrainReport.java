package com.example.examplemod;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/** 自動検査用。環境変数 TERRAIN_REPORT があるときだけ、標高を測ってサーバーを止める。 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class TerrainReport {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SIZE = 128;
    private static final int STEP = 128;

    /** 低地の数か所を実際に生成して、層ブロックが敷かれたかを数える。 */
    private static void reportLayers(ServerLevel level, int[] sortedHeights) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState random = level.getChunkSource().randomState();
        int areas = 0;
        for (int i = 0; i < SIZE * SIZE && areas < 3; i += 911) {
            int x = (i % SIZE - SIZE / 2) * STEP;
            int z = (i / SIZE - SIZE / 2) * STEP;
            if (generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random) >= 100) continue;
            areas++;
            int layered = 0;
            int columns = 0;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int cx = 0; cx < 4; cx++) {
                for (int cz = 0; cz < 4; cz++) {
                    LevelChunk chunk = level.getChunk((x >> 4) + cx, (z >> 4) + cz);
                    for (int dx = 0; dx < 16; dx++) {
                        for (int dz = 0; dz < 16; dz++) {
                            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, dx, dz);
                            pos.set(chunk.getPos().getMinBlockX() + dx, top, chunk.getPos().getMinBlockZ() + dz);
                            columns++;
                            if (chunk.getBlockState(pos).getBlock() instanceof LayerBlock) layered++;
                        }
                    }
                }
            }
            LOGGER.info("TERRAIN_REPORT layers at x={} z={}: {} of {} columns", x, z, layered, columns);
        }
    }

    private static final Set<ChunkPos> LOADED = ConcurrentHashMap.newKeySet();
    private static int ticks;
    private static boolean finished;

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (System.getenv("TERRAIN_REPORT") == null) return;
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            LOADED.add(event.getChunk().getPos());
        }
    }

    /** 起動してから1分ほど動かして、水の流れなどで読み込みが広がらないかを見る。 */
    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (System.getenv("TERRAIN_REPORT") == null || event.phase != TickEvent.Phase.END) return;
        ticks++;
        MinecraftServer server = event.getServer();
        if (ticks == 1200) {
            reportChunks(server.overworld());
            // /pregen の検査: スポーンから離れた場所を半径8で生成させる
            server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withPosition(new Vec3(4000, 100, 4000)), "pregen start 12");
        } else if (ticks == 1600 && Pregen.isRunning()) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "pregen speed 12");
        } else if (ticks > 1200 && !Pregen.isRunning() && !finished) {
            finished = true;
            reportFarTerrain(server.overworld());
            reportRivers(server.overworld());
            // 時間のかかる検査は、地形を変えたときだけ
            if (System.getenv("TERRAIN_FULL") != null) {
                reportWater(server.overworld());
                run(server);
            } else {
                server.halt(false);
            }
        }
    }

    /** スポーンから何チャンク離れた所まで読み込まれたか。通常はスポーン周辺の半径12前後。 */
    private static void reportChunks(ServerLevel level) {
        ChunkPos spawn = new ChunkPos(level.getSharedSpawnPos());
        int far = 0;
        int max = 0;
        for (ChunkPos chunk : LOADED) {
            int distance = spawn.getChessboardDistance(chunk);
            max = Math.max(max, distance);
            if (distance > 13) far++;
        }
        LOGGER.info("TERRAIN_REPORT chunks loaded={} farther_than_13={} max_distance={} now_loaded={}",
                LOADED.size(), far, max, level.getChunkSource().getLoadedChunksCount());
    }

    /** 遠景の簡易生成を検査する: 本物の地形との高さのずれと、速さ。 */
    private static void reportFarTerrain(ServerLevel level) {
        FarTerrain far = FarTerrain.registered;
        if (far == null) {
            LOGGER.error("TERRAIN_REPORT far: not registered");
            return;
        }
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState random = level.getChunkSource().randomState();
        double sum = 0;
        double signed = 0;
        int within4 = 0;
        int count = 400;
        for (int i = 0; i < count; i++) {
            int x = (i % 20 - 10) * 730 + 13;
            int z = (i / 20 - 10) * 730 + 7;
            double error = far.surfaceHeight(x, z)
                    - generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
            sum += Math.abs(error);
            signed += error;
            if (Math.abs(error) <= 4) within4++;
        }
        LOGGER.info("TERRAIN_REPORT far height: mean_abs={} mean={} within4={}%",
                sum / count, signed / count, 100 * within4 / count);
        // 傾斜の分布: 緩い(1ブロックあたり0.2以下)場所と急な(1以上=45度)場所の割合
        int gentle = 0;
        int steep = 0;
        double highest = 0;
        int samples = 0;
        for (int x = -8000; x < 8000; x += 80) {
            for (int z = -8000; z < 8000; z += 80) {
                double h = far.surfaceHeight(x, z);
                double slope = Math.hypot(far.surfaceHeight(x + 4, z) - h, far.surfaceHeight(x, z + 4) - h) / 4;
                if (slope <= 0.2) gentle++;
                if (slope >= 1.0) steep++;
                highest = Math.max(highest, h);
                samples++;
            }
        }
        LOGGER.info("TERRAIN_REPORT far slope: gentle={}% steep={}% highest={}",
                100.0 * gentle / samples, 100.0 * steep / samples, highest);
        try {
            // DH 内部の入れ物を使って、実際の生成処理を通す
            Class<?> pos = Class.forName("com.seibel.distanthorizons.core.pos.DhSectionPos");
            Class<?> source = Class.forName(
                    "com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2");
            var encode = pos.getMethod("encode", byte.class, int.class, int.class);
            var create = source.getMethod("createEmpty", long.class);
            var validate = source.getMethod("setRunApiSetterValidation", boolean.class);
            int sections = 64;
            long start = System.nanoTime();
            for (int i = 0; i < sections; i++) {
                int sx = 40 + i % 8;
                int sz = 40 + i / 8;
                Object data = create.invoke(null, (long) encode.invoke(null, (byte) 6, sx, sz));
                validate.invoke(data, true);
                far.generateLod(sx * 4, sz * 4, sx, sz, (byte) 0, (IDhApiFullDataSource) data,
                        null, new DirectExecutor(), d -> { }).join();
            }
            LOGGER.info("TERRAIN_REPORT far speed: {} chunks in {} ms (1 thread)",
                    sections * 16, (System.nanoTime() - start) / 1_000_000);
        } catch (Throwable e) {
            LOGGER.error("TERRAIN_REPORT far failed", e);
        }
    }

    /** 山や丘を実際に生成して、海面より上にある水源を数える。泉を除けば、ほぼ0が正しい。 */
    /** 川のバイオームで、本物の川底と水面の高さを遠景の見積もりと比べる。 */
    private static void reportRivers(ServerLevel level) {
        FarTerrain far = FarTerrain.registered;
        if (far == null) return;
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState random = level.getChunkSource().randomState();
        int found = 0;
        int wet = 0;
        int covered = 0;
        int falseWater = 0;
        int[] floors = new int[600];
        int[] estimates = new int[600];
        // 低い川だけを、広い範囲にばらけた地点から集める(高い川はもともと水がない)
        java.util.Random picker = new java.util.Random(1);
        for (int i = 0; i < 2_000_000 && found < 600; i++) {
            int x = picker.nextInt(60_000) - 30_000;
            int z = picker.nextInt(60_000) - 30_000;
            int estimate = (int) Math.round(far.surfaceHeight(x, z));
            if (estimate > 76) continue;
            if (!FarTerrain.isRiver(generator.getBiomeSource().getNoiseBiome(x >> 2, 16, z >> 2, random.sampler()))) {
                continue;
            }
            int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
            int surface = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random);
            boolean water = surface > floor;
            boolean farWater = estimate <= 63 + FarTerrain.RIVER_MARGIN;
            if (water) wet++;
            if (water && farWater) covered++;
            if (!water && farWater) falseWater++;
            floors[found] = floor;
            estimates[found] = estimate;
            found++;
        }
        if (found == 0) return;
        Arrays.sort(floors, 0, found);
        Arrays.sort(estimates, 0, found);
        LOGGER.info("TERRAIN_REPORT river points={} real_water={} far_covers={} far_false={}", found, wet, covered,
                falseWater);
        LOGGER.info("TERRAIN_REPORT river floor p10={} p50={} p90={} estimate p10={} p50={} p90={}",
                floors[found / 10], floors[found / 2], floors[found * 9 / 10],
                estimates[found / 10], estimates[found / 2], estimates[found * 9 / 10]);
    }

    private static void reportWater(ServerLevel level) {
        FarTerrain far = FarTerrain.registered;
        if (far == null) return;
        int areas = 0;
        long total = 0;
        int highest = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 4000 && areas < 24; i++) {
            int x = (i % 63 - 31) * 517;
            int z = (i / 63 - 31) * 517;
            if (far.surfaceHeight(x, z) < 130) continue;
            areas++;
            for (int cx = 0; cx < 3; cx++) {
                for (int cz = 0; cz < 3; cz++) {
                    LevelChunk chunk = level.getChunk((x >> 4) + cx, (z >> 4) + cz);
                    for (int dx = 0; dx < 16; dx++) {
                        for (int dz = 0; dz < 16; dz++) {
                            for (int y = 64; y < level.getMaxBuildHeight(); y++) {
                                pos.set(chunk.getPos().getMinBlockX() + dx, y, chunk.getPos().getMinBlockZ() + dz);
                                if (chunk.getFluidState(pos).isSource()) {
                                    total++;
                                    highest = Math.max(highest, y);
                                }
                            }
                        }
                    }
                }
            }
        }
        LOGGER.info("TERRAIN_REPORT water above sea: sources={} highest={} areas={}", total, highest, areas);
    }

    private static final class DirectExecutor extends AbstractExecutorService {
        @Override
        public void execute(Runnable command) {
            command.run();
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }
    }

    private static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState random = level.getChunkSource().randomState();

        int[] heights = new int[SIZE * SIZE];
        Map<String, Integer> biomes = new TreeMap<>();
        StringBuilder map = new StringBuilder();
        for (int iz = 0; iz < SIZE; iz++) {
            for (int ix = 0; ix < SIZE; ix++) {
                int x = (ix - SIZE / 2) * STEP;
                int z = (iz - SIZE / 2) * STEP;
                int y = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                heights[iz * SIZE + ix] = y;
                String biome = generator.getBiomeSource()
                        .getNoiseBiome(x >> 2, y >> 2, z >> 2, random.sampler())
                        .unwrapKey().map(k -> k.location().getPath()).orElse("?");
                biomes.merge(biome, 1, Integer::sum);
                if (ix % 2 == 0 && iz % 2 == 0) {
                    map.append(y < 63 ? '~' : y < 100 ? '.' : y < 160 ? '+' : y < 260 ? '#' : 'A');
                }
            }
            if (iz % 2 == 0) map.append('\n');
        }
        int water = 0, flat = 0, hill = 0, mountain = 0;
        for (int y : heights) {
            if (y < 63) water++;
            else if (y < 100) flat++;
            else if (y < 160) hill++;
            else mountain++;
        }
        Arrays.sort(heights);
        int n = heights.length;
        LOGGER.info("TERRAIN_REPORT height min={} p10={} p50={} p90={} p99={} max={}",
                heights[0], heights[n / 10], heights[n / 2], heights[n * 9 / 10], heights[n * 99 / 100], heights[n - 1]);
        LOGGER.info("TERRAIN_REPORT water={}% flat={}% hill={}% mountain={}%",
                100 * water / n, 100 * flat / n, 100 * hill / n, 100 * mountain / n);
        LOGGER.info("TERRAIN_REPORT biomes={}", biomes);
        LOGGER.info("TERRAIN_REPORT map\n{}", map);
        reportLayers(level, heights);
        server.halt(false);
    }
}
