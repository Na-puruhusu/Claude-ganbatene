package com.example.examplemod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 街の平面図。土地をばらばらの比率で分け続けて、大きさの違う街区と建物を作る。
 * 途中で止まる道(T字路)ができるので、碁盤の目にならない。さらに斜めの大通りを1本通す。
 */
final class CityLayout {
    static final int ROAD = -1;
    static final int LINE = -2;
    static final int SIDEWALK = -3;
    static final int PARK = -4;
    static final int ZEBRA = -5;
    static final int PATH = -6;
    static final int PARKING = -7;
    private static final int WALK = 2;
    /** 建物の敷地の一番小さい辺。建物は周りを1ブロック以上あけて、9以上になる。 */
    private static final int MIN_LOT = 11;

    /** 建物の位置と大きさ(x〜depth)、敷地(yard)の範囲。 */
    record Lot(int x, int z, int width, int depth, int yardX, int yardZ, int yardWidth, int yardDepth) {
    }

    private final int originX;
    private final int originZ;
    private final int size;
    /** 区分。0以上は建物の番号(その建物の敷地)。 */
    private final int[] cells;
    private final List<Lot> lots = new ArrayList<>();
    private final List<CityBuilding> buildings = new ArrayList<>();
    private final long seed;
    private final int half;
    private final Random random;
    /** 道の上の物。升の番号ごとの、地面の上から順のブロック名。 */
    private final Map<Integer, String[]> props = new HashMap<>();
    /** 置く予定の物。大通りを引いた後で、場所が合うものだけ置く。 */
    private final List<Prop> pending = new ArrayList<>();
    private final boolean ruined;
    /** 斜めの大通りの向き(単位ベクトル)と、中心からのずれ。 */
    private final double normalX;
    private final double normalZ;
    private final double offset;

    CityLayout(long seed, int centerX, int centerZ, int half, boolean ruined) {
        this.ruined = ruined;
        this.seed = seed;
        this.half = half;
        this.originX = centerX - half;
        this.originZ = centerZ - half;
        this.size = half * 2 + 1;
        this.cells = new int[size * size];
        this.random = new Random(seed);
        double angle = Math.toRadians(20 + random.nextInt(50) + (random.nextBoolean() ? 90 : 0));
        this.normalX = Math.sin(angle);
        this.normalZ = -Math.cos(angle);
        this.offset = random.nextInt(half) - half / 2.0;
        Arrays.fill(cells, SIDEWALK);
        block(0, 0, size, size, 0);
        avenue(half);
        pending.forEach(this::place);
    }

    String[] prop(int x, int z) {
        int i = x - originX;
        int j = z - originZ;
        return i < 0 || j < 0 || i >= size || j >= size ? null : props.get(i * size + j);
    }

    CityBuilding building(int index) {
        return buildings.get(index);
    }

    /** 置ける場所。 */
    private enum On { ROAD, SIDEWALK, PARK }

    /**
     * 1つの物。cells の各要素は {i, j}。最初の anchors 個(支えになる所)がすべて置けるときだけ置く。
     * 残り(木の枝葉や電線)は、建物の敷地以外の空いた高さに重ねる。
     */
    private record Prop(On on, int anchors, List<int[]> cells, List<String[]> columns) {
    }

    private boolean fits(On on, int value) {
        return switch (on) {
            case ROAD -> value == ROAD || value == LINE || value == PARKING;
            case SIDEWALK -> value == SIDEWALK;
            case PARK -> value == PARK || value == PATH;
        };
    }

    private void place(Prop prop) {
        for (int[] c : prop.cells().subList(0, prop.anchors())) {
            if (c[0] < 0 || c[1] < 0 || c[0] >= size || c[1] >= size) return;
            if (!fits(prop.on(), cells[c[0] * size + c[1]])) return;
            // 電線の両端は電柱の升なので、場所の種類だけを見る
            if (prop.anchors() == 1 || prop.on() == On.ROAD) {
                if (props.containsKey(c[0] * size + c[1])) return;
            }
        }
        for (int k = 0; k < prop.cells().size(); k++) {
            int[] c = prop.cells().get(k);
            if (c[0] < 0 || c[1] < 0 || c[0] >= size || c[1] >= size) continue;
            int index = c[0] * size + c[1];
            if (k >= prop.anchors() && cells[index] >= 0) continue;
            String[] add = prop.columns().get(k);
            if (add.length == 0) continue;
            String[] old = props.get(index);
            if (old != null) {
                String[] merged = Arrays.copyOf(old, Math.max(old.length, add.length));
                for (int y = 0; y < add.length; y++) {
                    if (merged[y] == null) merged[y] = add[y];
                }
                add = merged;
            }
            props.put(index, add);
        }
    }

    /** 1本の道に、横断歩道と、信号・街灯・電柱・街路樹・ベンチ・車を並べる。x, z は道の帯(歩道を含む)の始まり。 */
    private void furnish(int x, int z, int road, int length, boolean alongX) {
        // a は道の幅の方向、b は道の進む方向
        int curbA = WALK - 1;
        int curbB = WALK + road;
        for (int a = WALK; a < WALK + road; a++) {
            for (int b = 1; b < 4 && length > 16; b++) {
                if (a % 2 == 0) {
                    int[] first = cellAt(x, z, a, b, alongX);
                    int[] last = cellAt(x, z, a, length - 1 - b, alongX);
                    set(first[0], first[1], ZEBRA);
                    set(last[0], last[1], ZEBRA);
                }
            }
        }
        for (int end = 0; end < 2; end++) {
            String[] light = new String[7];
            Arrays.fill(light, 0, 4, "polished_blackstone_wall");
            light[4] = ruined ? "black_concrete" : "lime_concrete";
            light[5] = ruined ? "gray_concrete" : "yellow_concrete";
            light[6] = ruined ? "black_concrete" : "red_concrete";
            if (ruined && random.nextInt(3) != 0) light = Arrays.copyOf(light, 1 + random.nextInt(3));
            single(On.SIDEWALK, x, z, curbB, end == 0 ? 4 : length - 5, alongX, light);
        }
        String wire = alongX ? "chain[axis=z]" : "chain[axis=x]";
        for (int b = 7; b < length - 2; b += 14) {
            boolean broken = ruined && random.nextInt(3) == 0;
            String[] pole = new String[broken ? 2 + random.nextInt(4) : 9];
            Arrays.fill(pole, "spruce_fence");
            if (!broken) pole[8] = "spruce_slab";
            single(On.SIDEWALK, x, z, curbA, b, alongX, pole);
            // 電線はきれいな街だけ
            if (!ruined && b + 14 < length - 2) {
                List<int[]> positions = new ArrayList<>();
                List<String[]> columns = new ArrayList<>();
                positions.add(cellAt(x, z, curbA, b, alongX));
                columns.add(new String[0]);
                positions.add(cellAt(x, z, curbA, b + 14, alongX));
                columns.add(new String[0]);
                for (int s = 1; s < 14; s++) {
                    String[] line = new String[8];
                    line[7] = wire;
                    positions.add(cellAt(x, z, curbA, b + s, alongX));
                    columns.add(line);
                }
                pending.add(new Prop(On.SIDEWALK, 2, positions, columns));
            }
        }
        for (int b = 11; b < length - 6; b += 14) {
            boolean broken = ruined && random.nextInt(3) != 0;
            String[] lamp = broken ? new String[2] : new String[5];
            Arrays.fill(lamp, "polished_blackstone_wall");
            if (!broken) lamp[4] = ruined ? "iron_trapdoor" : "lantern";
            single(On.SIDEWALK, x, z, curbB, b, alongX, lamp);
        }
        for (int b = 18; b < length - 6; b += 14) {
            if (random.nextInt(4) != 0) {
                int[] c = cellAt(x, z, curbB + 1, b, alongX);
                tree(On.SIDEWALK, c[0], c[1]);
            }
            if (random.nextInt(3) == 0) {
                String bench = "spruce_stairs[facing=" + (alongX ? "west" : "north") + "]";
                single(On.SIDEWALK, x, z, 0, b - 4, alongX, new String[]{bench});
                single(On.SIDEWALK, x, z, 0, b - 3, alongX, new String[]{bench});
            }
        }
        int laneRight = WALK + road - (road >= 7 ? 3 : 2);
        for (int b = 5 + random.nextInt(12); b + 10 < length; b += 9 + random.nextInt(ruined ? 14 : 22)) {
            boolean right = random.nextBoolean();
            car(x, z, right ? laneRight : WALK + (road >= 7 ? 1 : 0), b, alongX);
        }
    }

    private void tree(On on, int i, int j) {
        int trunk = 4 + random.nextInt(2);
        String leaf = "oak_leaves[persistent=true]";
        String[] stem = new String[trunk + 2];
        Arrays.fill(stem, 0, trunk, "oak_log");
        stem[trunk] = stem[trunk + 1] = leaf;
        List<int[]> positions = new ArrayList<>(List.of(new int[]{i, j}));
        List<String[]> columns = new ArrayList<>(List.<String[]>of(stem));
        for (int di = -2; di <= 2; di++) {
            for (int dj = -2; dj <= 2; dj++) {
                int distance = Math.abs(di) + Math.abs(dj);
                if (distance == 0 || distance > 3) continue;
                String[] leaves = new String[trunk + 2];
                // 下から、外周の欠けた段、広い段、十字の段、てっぺん
                if (distance < 3 && random.nextInt(4) != 0) leaves[trunk - 3] = leaf;
                leaves[trunk - 2] = leaf;
                if (distance <= 2 && (distance < 2 || Math.abs(di) == 1)) leaves[trunk - 1] = leaf;
                if (distance == 1) leaves[trunk] = leaf;
                positions.add(new int[]{i + di, j + dj});
                columns.add(leaves);
            }
        }
        pending.add(new Prop(on, 1, positions, columns));
    }

    private void park(int x, int z, int width, int depth) {
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < depth; j++) {
                boolean path = Math.abs(i - width / 2) <= 1 || Math.abs(j - depth / 2) <= 1;
                set(x + i, z + j, path ? PATH : PARK);
            }
        }
        // 広い公園には噴水
        if (width >= 15 && depth >= 15) {
            for (int i = -3; i <= 3; i++) {
                for (int j = -3; j <= 3; j++) {
                    boolean rim = Math.abs(i) == 3 || Math.abs(j) == 3;
                    String[] column = i == 0 && j == 0
                            ? new String[]{"stone_bricks", "stone_bricks", "stone_brick_wall"}
                            : new String[]{rim ? "stone_bricks" : ruined ? "moss_carpet" : "water"};
                    pending.add(new Prop(On.PARK, 1, List.of(new int[]{x + width / 2 + i, z + depth / 2 + j}),
                            List.<String[]>of(column)));
                }
            }
        }
        for (int i = 2; i < width - 2; i += 5) {
            for (int j = 2; j < depth - 2; j += 5) {
                if (random.nextInt(3) != 0) tree(On.PARK, x + i + random.nextInt(2), z + j + random.nextInt(2));
            }
        }
    }

    private void parkingLot(int x, int z, int width, int depth) {
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < depth; j++) set(x + i, z + j, PARKING);
        }
        // a は x、b は z の方向。区切り線と車を交互に置く
        for (int row = 1; row + 5 < depth; row += 8) {
            for (int a = 1; a + 2 < width; a += 3) {
                for (int b = 0; b < 5; b++) set(x + a - 1, z + row + b, ZEBRA);
                if (random.nextInt(ruined ? 3 : 2) != 0) car(x + a, z, 0, row, true);
            }
        }
    }

    private void single(On on, int x, int z, int a, int b, boolean alongX, String[] column) {
        if (b < 0) return;
        pending.add(new Prop(on, 1, List.of(cellAt(x, z, a, b, alongX)), List.<String[]>of(column)));
    }

    private static int[] cellAt(int x, int z, int a, int b, boolean alongX) {
        return alongX ? new int[]{x + a, z + b} : new int[]{x + b, z + a};
    }

    /** 長さ5、幅2の車。 */
    private void car(int x, int z, int a, int b, boolean alongX) {
        String[] colors = ruined
                ? new String[]{"brown_terracotta", "orange_terracotta", "light_gray_terracotta", "cyan_terracotta"}
                : new String[]{"white_concrete", "red_concrete", "blue_concrete", "light_gray_concrete", "yellow_concrete"};
        String body = colors[random.nextInt(colors.length)];
        boolean broken = ruined && random.nextBoolean();
        boolean mossy = ruined && random.nextInt(3) == 0;
        List<int[]> positions = new ArrayList<>();
        List<String[]> columns = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            for (int l = 0; l < 5; l++) {
                String low = l == 1 || l == 3 ? "black_concrete" : body;
                String high = l == 1 || l == 3 ? (broken ? null : "black_stained_glass") : l == 2 ? body
                        : mossy ? "moss_carpet" : null;
                String top = mossy && l == 2 ? "moss_carpet" : null;
                positions.add(cellAt(x, z, a + side, b + l, alongX));
                columns.add(new String[]{low, high, top});
            }
        }
        pending.add(new Prop(On.ROAD, positions.size(), positions, columns));
    }

    int cell(int x, int z) {
        int i = x - originX;
        int j = z - originZ;
        return i < 0 || j < 0 || i >= size || j >= size ? SIDEWALK : cells[i * size + j];
    }

    Lot lot(int index) {
        return lots.get(index);
    }

    /** 大きい土地は道路で2つに分け、小さくなったら建物を並べる。 */
    private void block(int x, int z, int width, int depth, int level) {
        int longer = Math.max(width, depth);
        int road = level < 2 ? 7 + random.nextInt(3) : 3 + random.nextInt(3);
        int gap = road + WALK * 2;
        int min = MIN_LOT + WALK * 2 + 4;
        if (longer >= min * 2 + gap && (longer > 90 || random.nextInt(10) < (longer > 55 ? 8 : 4))) {
            boolean alongX = width >= depth;
            int first = min + random.nextInt(longer - gap - min * 2 + 1);
            int center = road / 2;
            for (int a = 0; a < road; a++) {
                for (int b = 0; b < (alongX ? depth : width); b++) {
                    int px = alongX ? x + first + WALK + a : x + b;
                    int pz = alongX ? z + b : z + first + WALK + a;
                    set(px, pz, road >= 5 && a == center && b % 4 < 2 ? LINE : ROAD);
                }
            }
            furnish(alongX ? x + first : x, alongX ? z : z + first, road, alongX ? depth : width, alongX);
            int rest = longer - first - gap;
            if (alongX) {
                block(x, z, first, depth, level + 1);
                block(x + first + gap, z, rest, depth, level + 1);
            } else {
                block(x, z, width, first, level + 1);
                block(x, z + first + gap, width, rest, level + 1);
            }
        } else {
            buildings(x + WALK, z + WALK, width - WALK * 2, depth - WALK * 2);
        }
    }

    private void buildings(int x, int z, int width, int depth) {
        if (width < MIN_LOT || depth < MIN_LOT) return;
        int longer = Math.max(width, depth);
        boolean outer = ratio(x + width / 2, z + depth / 2) > 0.6;
        boolean crossed = onAvenue(x, z, width, depth);
        if (longer >= MIN_LOT * 2 && (longer > 30 || outer || crossed || random.nextBoolean())) {
            int first = MIN_LOT + random.nextInt(longer - MIN_LOT * 2 + 1);
            if (width >= depth) {
                buildings(x, z, first, depth);
                buildings(x + first, z, width - first, depth);
            } else {
                buildings(x, z, width, first);
                buildings(x, z + first, width, depth - first);
            }
            return;
        }
        double ratio = ratio(x + width / 2, z + depth / 2);
        int roll = random.nextInt(100);
        // 大通りにかかる敷地は、緑地にする
        if (roll < 9 || crossed) {
            park(x, z, width, depth);
            return;
        }
        if (roll < 13 && ratio > 0.35 && depth >= 13) {
            parkingLot(x, z, width, depth);
            return;
        }
        // 中心はオフィス街、その周りはマンション、端は住宅
        CityBuilding.Type type;
        int kind = random.nextInt(100);
        if (ratio < 0.35) {
            type = kind < 45 ? CityBuilding.Type.TOWER : kind < 85 ? CityBuilding.Type.OFFICE : CityBuilding.Type.SHOP;
        } else if (ratio < 0.65) {
            type = kind < 6 ? CityBuilding.Type.TOWER : kind < 35 ? CityBuilding.Type.OFFICE
                    : kind < 75 ? CityBuilding.Type.APARTMENT : CityBuilding.Type.SHOP;
        } else {
            type = kind < 60 ? CityBuilding.Type.HOUSE : kind < 80 ? CityBuilding.Type.SHOP
                    : CityBuilding.Type.APARTMENT;
        }
        // 敷地の中でも、壁の位置と大きさをずらす
        int spareX = width - MIN_LOT;
        int spareZ = depth - MIN_LOT;
        int left = 1 + random.nextInt(Math.min(3, spareX / 2) + 1);
        int right = 1 + random.nextInt(Math.min(3, spareX / 2) + 1);
        int front = 1 + random.nextInt(Math.min(3, spareZ / 2) + 1);
        int back = 1 + random.nextInt(Math.min(3, spareZ / 2) + 1);
        int w = width - left - right;
        int d = depth - front - back;
        if (type == CityBuilding.Type.HOUSE) {
            if (width > 21 || depth > 21) {
                type = CityBuilding.Type.APARTMENT;
            } else {
                w = Math.min(w, 13);
                d = Math.min(d, 11);
            }
        }
        if (type == CityBuilding.Type.TOWER && (w < 12 || d < 12)) type = CityBuilding.Type.OFFICE;
        int floors = switch (type) {
            case TOWER -> 12 + random.nextInt(9);
            case OFFICE -> 5 + random.nextInt(4) + (int) ((1 - Math.min(1, ratio)) * random.nextInt(6));
            case APARTMENT -> 4 + random.nextInt(5);
            case SHOP -> 2 + random.nextInt(3);
            case HOUSE -> 2;
        };
        int index = lots.size();
        Lot lot = new Lot(originX + x + left, originZ + z + front, w, d, originX + x, originZ + z, width, depth);
        lots.add(lot);
        buildings.add(new CityBuilding(type, CityHash.hash(seed, lot.x(), lot.z()), w, d, floors, ruined));
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < depth; j++) set(x + i, z + j, index);
        }
    }

    /** 中心からの距離。0が中心、1が街の端。 */
    private double ratio(int i, int j) {
        return Math.hypot(i - half, j - half) / half;
    }

    /** 敷地が大通りにかかるか。 */
    private boolean onAvenue(int x, int z, int width, int depth) {
        double low = Double.MAX_VALUE;
        double high = -Double.MAX_VALUE;
        for (int corner = 0; corner < 4; corner++) {
            double d = distance(x + (corner % 2) * (width - 1) - half, z + (corner / 2) * (depth - 1) - half);
            low = Math.min(low, d);
            high = Math.max(high, d);
        }
        return low < 6.5 && high > -6.5;
    }

    /** 斜めの大通り。 */
    private void avenue(int half) {
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                double d = distance(i - half, j - half);
                double across = Math.abs(d);
                int index = i * size + j;
                if (across < 4.5) {
                    double along = (i - half) * -normalZ + (j - half) * normalX;
                    cells[index] = across < 0.7 && Math.floorMod((int) Math.floor(along), 5) < 3 ? LINE : ROAD;
                } else if (across < 6.5) {
                    cells[index] = SIDEWALK;
                }
            }
        }
    }

    private double distance(int x, int z) {
        return x * normalX + z * normalZ - offset;
    }

    private void set(int i, int j, int value) {
        if (i >= 0 && j >= 0 && i < size && j < size) cells[i * size + j] = value;
    }
}
