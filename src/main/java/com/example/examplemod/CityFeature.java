package com.example.examplemod;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** チャンクごとに、{@link CityPlan} のとおりに街を作る。自分のチャンクの中だけを書き換える。 */
public class CityFeature extends Feature<NoneFeatureConfiguration> {
    public CityFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel world = context.level();
        ServerLevel level = world.getLevel();
        if (CityPlan.generatorOf(level) == null) return false;
        CityPlan plan = CityPlan.of(level.getChunkSource().randomState());
        int startX = context.origin().getX() & ~15;
        int startZ = context.origin().getZ() & ~15;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean changed = false;
        for (int x = startX; x < startX + 16; x++) {
            for (int z = startZ; z < startZ + 16; z++) {
                CityPlan.City city = plan.cityAt(level, x, z);
                if (city == null) continue;
                int natural = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                int top = Math.max(natural, world.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
                int outside = city.outside(x, z);
                if (outside > 0) {
                    slope(world, pos, x, z, natural, top, CityPlan.blend(city, natural, outside));
                } else {
                    build(world, pos, plan.column(level, city, x, z), city, x, z, natural, top);
                }
                changed = true;
            }
        }
        return changed;
    }

    /** 街の外周の帯。地面の高さを少しずつ元の地形に近づける。 */
    private void slope(WorldGenLevel world, BlockPos.MutableBlockPos pos, int x, int z,
                       int natural, int top, int height) {
        if (height == natural) return;
        for (int y = Math.max(top, height) - 1; y >= height; y--) {
            set(world, pos.set(x, y, z), Blocks.AIR.defaultBlockState());
        }
        for (int y = Math.min(natural, height) - 2; y < height - 1; y++) {
            set(world, pos.set(x, y, z), Blocks.DIRT.defaultBlockState());
        }
        set(world, pos.set(x, height - 1, z), Blocks.GRASS_BLOCK.defaultBlockState());
    }

    private void build(WorldGenLevel world, BlockPos.MutableBlockPos pos, CityPlan.Column column,
                       CityPlan.City city, int x, int z, int natural, int top) {
        int base = city.base();
        // 下は地面まで石で埋める(浅い洞窟の天井が抜けないよう、少し深くまで)
        for (int y = Math.min(natural, base) - 4; y < base - 1; y++) {
            set(world, pos.set(x, y, z), Blocks.STONE.defaultBlockState());
        }
        set(world, pos.set(x, base - 1, z), state(column.ground()));
        int end = Math.min(world.getMaxBuildHeight() - 1, Math.max(top, base + CityPlan.MAX_HEIGHT));
        for (int y = base; y <= end; y++) {
            BlockState state = state(column.at(y));
            pos.set(x, y, z);
            if (!state.isAir() || !world.getBlockState(pos).isAir()) set(world, pos, state);
        }
    }

    private static BlockState state(String name) {
        if (name.startsWith("stairs_")) {
            Direction facing = name.endsWith("east") ? Direction.EAST : Direction.WEST;
            return Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, facing);
        }
        if (name.startsWith("vine_")) {
            Direction face = Direction.byName(name.substring(5));
            return Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(face), true);
        }
        if (name.startsWith("chain_")) {
            return Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS,
                    name.endsWith("x") ? Direction.Axis.X : Direction.Axis.Z);
        }
        if (name.equals("oak_leaves")) {
            return Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        }
        Block block = BuiltInRegistries.BLOCK.get(new ResourceLocation("minecraft", name));
        return block.defaultBlockState();
    }

    private void set(WorldGenLevel world, BlockPos pos, BlockState state) {
        world.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }
}
