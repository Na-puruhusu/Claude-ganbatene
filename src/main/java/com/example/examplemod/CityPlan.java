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

/**
 * ビル街の配置と形。ワールドの種と地形の式だけで決まるので、
 * 本物のチャンク({@link CityFeature})と遠景({@link FarTerrain})が同じ街を作れる。
 */
final class CityPlan {
    /** 街を探すマス目の大きさ。1マスに多くて1つ。 */
    static final int CELL = 1280;
    /** 街の外側で、元の地形になじませる幅。 */
    static final int BLEND = 32;
    static final int FLOOR = 4;
    private static final int MAX_FLOORS = 20;
    /** 建物の一番高いところ(地面からの高さ)。 */
    static final int MAX_HEIGHT = MAX_FLOORS * FLOOR + 2;
    private static final String[] WALLS = {"white_concrete", "light_gray_concrete", "gray_concrete", "bricks",
            "smooth_stone", "white_terracotta", "cyan_terracotta", "smooth_sandstone"};
    private static final String[] GLASS = {"glass", "light_blue_stained_glass", "light_gray_stained_glass",
            "black_stained_glass"};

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
    static final class Column {
        private final City city;
        private final int x;
        private final int z;
        private final long seed;
        /** 建物がなければ floors は0。以下は建物の中の位置と大きさ。 */
        private int floors;
        private int u;
        private int v;
        private int width;
        private int depth;
        private long building;
        /** この列の区分。{@link CityLayout} を参照。 */
        private final int cell;
        /** 車や電柱など。地面の上から順のブロック名。なければ null。 */
        private final String[] prop;
        /** 崩れ方。0は崩れない、1は角が崩れる、2は上の階が斜めに崩れる。 */
        private int collapse;
        private int cornerU;
        private int cornerV;
        /** 建物の敷地の中か。外側の隣の列は、ツタを垂らすために建物の情報を持つ。 */
        private boolean foot;

        private Column(City city, CityLayout layout, long seed, int x, int z) {
            this.city = city;
            this.seed = seed;
            this.x = x;
            this.z = z;
            this.cell = layout.cell(x, z);
            this.prop = layout.prop(x, z);
            if (cell < 0) return;
            CityLayout.Lot lot = layout.lot(cell);
            building = hash(seed, lot.x(), lot.z());
            width = lot.width();
            depth = lot.depth();
            u = x - lot.x();
            v = z - lot.z();
            foot = u >= 0 && v >= 0 && u < width && v < depth;
            if (city.ruined) {
                int kind = pick(building, 20, 10);
                collapse = kind < 4 ? 1 : kind < 7 ? 2 : 0;
                // 階段のある角は崩さない
                int corner = pick(building, 24, 3);
                cornerU = corner == 2 ? 0 : width - 1;
                cornerV = corner == 0 ? 0 : depth - 1;
            }
            boolean besideU = (u == -1 || u == width) && v >= 0 && v < depth;
            boolean besideV = (v == -1 || v == depth) && u >= 0 && u < width;
            // 建物の外でも、崩れた建物の敷地にはがれきが積もる
            if (!foot && !besideU && !besideV && collapse == 0) return;
            // 中心ほど高い
            double center = 1 - Math.min(1, Math.hypot(lot.x() + width / 2 - city.x,
                    lot.z() + depth / 2 - city.z) / city.half);
            floors = Math.min(MAX_FLOORS, 3 + pick(building, 4, 4) + (int) (center * center * pick(building, 16, 18)));
        }

        /** 地面の一番上(y = base - 1)のブロック。 */
        String ground() {
            if (cell == CityLayout.ROAD || cell == CityLayout.LINE) {
                if (city.ruined && overgrown(0)) return pick(hash(seed, x, z), 20, 3) == 0 ? "grass_block" : "moss_block";
                return cell == CityLayout.LINE ? "yellow_concrete" : "gray_concrete";
            }
            if (cell == CityLayout.PARK) return city.ruined && overgrown(1) ? "moss_block" : "grass_block";
            if (foot && inside()) return "polished_andesite";
            if (city.ruined && overgrown(2)) return pick(hash(seed, x, z), 20, 2) == 0 ? "grass_block" : "moss_block";
            return "smooth_stone";
        }

        private boolean inside() {
            return foot && u > 0 && v > 0 && u < width - 1 && v < depth - 1;
        }

        /** 苔や草が広がる場所。まだらになるように、大きなかたまりと1ブロックのむらを重ねる。 */
        private boolean overgrown(int kind) {
            return pick(hash(seed ^ 11 + kind, Math.floorDiv(x, 5), Math.floorDiv(z, 5)), 0, 5) < 2
                    && pick(hash(seed ^ 13, x, z), 0, 4) != 0;
        }

        /** y >= base のブロック。何もなければ "air"。 */
        String at(int y) {
            int dy = y - city.base + 1;
            if (floors > 0) {
                String block = foot ? building(dy) : city.ruined && beside() ? vine(dy) : "air";
                if (!block.equals("air")) return block;
                if (rubble(dy)) return debris(dy);
            }
            if (prop != null) {
                return dy >= 1 && dy <= prop.length && prop[dy - 1] != null ? prop[dy - 1] : "air";
            }
            return dy == 1 && city.ruined ? litter() : "air";
        }

        private boolean beside() {
            return ((u == -1 || u == width) && v >= 0 && v < depth)
                    || ((v == -1 || v == depth) && u >= 0 && u < width);
        }

        /** 崩れた所の下のがれきの山。崩れた角(2なら崩れが一番深い辺)に近いほど高い。 */
        private boolean rubble(int dy) {
            if (collapse == 0 || dy < 1 || inside() && v <= 2 && u <= 7) return false;
            int distance = collapse == 1 ? Math.abs(u - cornerU) + Math.abs(v - cornerV) : Math.abs(u - cornerU) + 3;
            int height = Math.min(7, 2 + floors / 3) - distance / 2 + pick(hash(building ^ 21, u, v), 0, 2);
            return dy <= height;
        }

        private String debris(int dy) {
            return switch (pick(hash(building ^ dy * 77L, u, v), 0, 8)) {
                case 0, 1 -> "cobblestone";
                case 2 -> "mossy_cobblestone";
                case 3 -> "gravel";
                case 4 -> "moss_block";
                case 5 -> "andesite";
                default -> WALLS[pick(building, 36, WALLS.length)];
            };
        }

        /** 崩れた後に残る高さ。斜めの平面で切るので、宙に浮く部分ができにくい。 */
        private int cut(int roof) {
            if (collapse == 1) {
                int low = roof * (25 + pick(building, 28, 35)) / 100;
                return low + (Math.abs(u - cornerU) + Math.abs(v - cornerV)) * (1 + pick(building, 40, 2));
            }
            if (collapse == 2) {
                int low = roof * (50 + pick(building, 28, 25)) / 100;
                return low + Math.abs(u - cornerU) * 2 / 3;
            }
            return roof + 1;
        }

        /** 地面の上のもの。草木が中心で、石はまれ。 */
        private String litter() {
            // 建物の中の階段と出入口はふさがない
            if (inside() && (v <= 2 || v >= depth - 3)) return "air";
            long h = hash(seed ^ 5, x, z);
            String ground = ground();
            if (ground.equals("moss_block") || ground.equals("grass_block")) {
                return switch (pick(h, 0, 12)) {
                    case 0, 1, 2 -> "grass";
                    case 3 -> "fern";
                    case 4 -> "moss_carpet";
                    case 5 -> "oak_leaves";
                    default -> "air";
                };
            }
            if (pick(h, 0, 90) == 0) return "mossy_cobblestone";
            return inside() && pick(h, 8, 5) == 0 ? "moss_carpet" : "air";
        }

        /** 建物の外壁に沿って下から伸びるツタ。名前の後ろは、壁がある向き。 */
        private String vine(int dy) {
            int su = u;
            int sv = v;
            String side = su == -1 ? "east" : su == width ? "west" : sv == -1 ? "south" : "north";
            int along = su == -1 || su == width ? sv : su;
            long h = hash(building ^ side.hashCode(), along / 3, 0);
            if (pick(h, 0, 10) >= 7) return "air";
            int reach = 3 + pick(h, 8, floors * FLOOR) + pick(hash(building ^ side.hashCode(), along, 1), 0, 6);
            if (dy < 1 || dy > reach) return "air";
            u = Math.max(0, Math.min(width - 1, su));
            v = Math.max(0, Math.min(depth - 1, sv));
            boolean wall = !building(dy).equals("air");
            u = su;
            v = sv;
            return wall && pick(hash(building ^ along, su, dy), 0, 8) != 0 ? "vine_" + side : "air";
        }

        /** dy は地面のブロックを0とした高さ。4の倍数が床。 */
        private String building(int dy) {
            int roof = floors * FLOOR;
            if (dy > roof + 1) return "air";
            if (collapse != 0 && dy > Math.max(FLOOR, cut(roof))) return "air";
            // 廃墟の屋上は茂みと苔(崩れた建物には置かない)
            if (city.ruined && dy == roof + 1 && inside() && !(v <= 2 && u <= 6)) {
                return switch (pick(hash(building ^ 7, u, v), 0, 8)) {
                    case 0 -> "oak_leaves";
                    case 1, 2 -> "moss_carpet";
                    default -> "air";
                };
            }
            boolean edgeU = u == 0 || u == width - 1;
            boolean edgeV = v == 0 || v == depth - 1;
            String wall = WALLS[pick(building, 36, WALLS.length)];
            if (edgeU || edgeV) {
                if (dy == roof + 1) return wall;
                // 出入口(階段と反対の面)
                if (v == depth - 1 && Math.abs(u * 2 - (width - 1)) <= 1 && (dy == 1 || dy == 2)) return "air";
                int along = edgeU ? v : u;
                int level = dy % FLOOR;
                boolean pillar = (edgeU && edgeV) || along % 4 == 0 || along == (edgeU ? depth : width) - 1;
                if (!pillar && level >= 2) {
                    if (city.ruined && pick(hash(building ^ u * 31L, v, dy / FLOOR), 0, 3) != 0) return "air";
                    return GLASS[pick(building, 44, GLASS.length)];
                }
                if (city.ruined) {
                    // 下の階ほど苔が多い
                    int moss = pick(hash(building ^ u, v, dy), 0, 8 + dy / 4);
                    if (moss < 3) return "mossy_stone_bricks";
                    if (moss == 3) return "moss_block";
                    if (moss == 4) return "cracked_stone_bricks";
                }
                return wall;
            }
            if (dy > roof) return "air";
            // 折り返し階段。u=1..6、v=1..2 を使う
            if (u >= 2 && u <= 5 && (v == 1 || v == 2)) {
                int flight = (dy - 1) / FLOOR;
                int step = (dy - 1) % FLOOR + 1;
                boolean even = flight % 2 == 0;
                if (flight < floors && v == (even ? 1 : 2) && u == (even ? 1 + step : 6 - step)) {
                    return even ? "stairs_east" : "stairs_west";
                }
                // 上の階へ抜ける穴
                if (dy % FLOOR == 0) {
                    boolean evenBelow = (dy / FLOOR - 1) % 2 == 0;
                    if (v == (evenBelow ? 1 : 2) && (evenBelow ? u <= 4 : u >= 3)) return "air";
                }
            }
            if (dy % FLOOR != 0) return "air";
            return "smooth_stone";
        }
    }

    Column column(ServerLevel level, City city, int x, int z) {
        long seed = level.getSeed();
        CityLayout layout = layouts.computeIfAbsent(city,
                key -> new CityLayout(hash(seed, key.x, key.z), key.x, key.z, key.half, key.ruined));
        return new Column(city, layout, seed, x, z);
    }

    private static long hash(long seed, int x, int z) {
        long h = seed ^ (x * 341873128712L) ^ (z * 132897987541L);
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        return h ^ (h >>> 31);
    }

    private static int pick(long h, int shift, int bound) {
        return (int) Math.floorMod(h >>> shift, (long) bound);
    }

    /** なじませる帯の高さ。outside は街の外周からの距離。 */
    static int blend(City city, int natural, int outside) {
        double t = Math.max(0, Math.min(1, outside / (double) BLEND));
        t = t * t * (3 - 2 * t);
        return (int) Math.round(city.base + (natural - city.base) * t);
    }
}
