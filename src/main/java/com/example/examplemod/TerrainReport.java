package com.example.examplemod;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/** 自動検査用。環境変数 TERRAIN_REPORT があるときだけ、標高を測ってサーバーを止める。 */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class TerrainReport {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SIZE = 128;
    private static final int STEP = 128;

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        if (System.getenv("TERRAIN_REPORT") == null) return;
        MinecraftServer server = event.getServer();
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
                    map.append(y < 63 ? '~' : y < 100 ? '.' : y < 180 ? '+' : y < 320 ? '#' : 'A');
                }
            }
            if (iz % 2 == 0) map.append('\n');
        }
        int water = 0, flat = 0, hill = 0, mountain = 0;
        for (int y : heights) {
            if (y < 63) water++;
            else if (y < 100) flat++;
            else if (y < 200) hill++;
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
        server.halt(false);
    }
}
