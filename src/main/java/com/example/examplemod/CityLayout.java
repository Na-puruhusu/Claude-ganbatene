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
    private static final int WALK = 2;
    /** 建物の敷地の一番小さい辺。建物は周りを1ブロック以上あけて、9以上になる。 */
    private static final int MIN_LOT = 11;

    /** 建物の位置と大きさ。 */
    record Lot(int x, int z, int width, int depth) {
    }

    private final int originX;
    private final int originZ;
    private final int size;
    /** 区分。0以上は建物の番号(その建物の敷地)。 */
    private final int[] cells;
    private final List<Lot> lots = new ArrayList<>();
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

    /** 1つの物。cells の各要素は {i, j}。onRoad なら車道、そうでなければ歩道に置く。 */
    private record Prop(boolean onRoad, List<int[]> cells, List<String[]> columns) {
    }

    private void place(Prop prop) {
        for (int[] c : prop.cells()) {
            if (c[0] < 0 || c[1] < 0 || c[0] >= size || c[1] >= size) return;
            int value = cells[c[0] * size + c[1]];
            if (prop.onRoad() ? value != ROAD && value != LINE : value != SIDEWALK) return;
            if (props.containsKey(c[0] * size + c[1])) return;
        }
        for (int k = 0; k < prop.cells().size(); k++) {
            int[] c = prop.cells().get(k);
            props.put(c[0] * size + c[1], prop.columns().get(k));
        }
    }

    /** 1本の道に、車・電柱・信号を並べる。x, z は道の帯(歩道を含む)の始まり。 */
    private void furnish(int x, int z, int road, int length, boolean alongX) {
        // a は道の幅の方向、b は道の進む方向
        int curbA = WALK - 1;
        int curbB = WALK + road;
        int laneRight = WALK + road - (road >= 7 ? 3 : 2);
        for (int b = 3 + random.nextInt(12); b + 5 < length; b += 9 + random.nextInt(ruined ? 14 : 22)) {
            boolean right = random.nextBoolean();
            car(x, z, right ? laneRight : WALK + (road >= 7 ? 1 : 0), b, alongX);
        }
        String wire = alongX ? "chain_z" : "chain_x";
        for (int b = 6; b < length - 2; b += 14) {
            boolean broken = ruined && random.nextInt(3) == 0;
            String[] pole = new String[broken ? 2 + random.nextInt(4) : 9];
            Arrays.fill(pole, "spruce_fence");
            if (!broken) pole[8] = "spruce_slab";
            single(x, z, curbA, b, alongX, pole);
            // 電線はきれいな街だけ
            if (!ruined && b + 14 < length - 2) {
                for (int s = 1; s < 14; s++) {
                    String[] line = new String[8];
                    line[7] = wire;
                    single(x, z, curbA, b + s, alongX, line);
                }
            }
        }
        for (int end = 0; end < 2; end++) {
            String[] light = new String[7];
            Arrays.fill(light, 0, 4, "polished_blackstone_wall");
            light[4] = ruined ? "black_concrete" : "lime_concrete";
            light[5] = ruined ? "gray_concrete" : "yellow_concrete";
            light[6] = ruined ? "black_concrete" : "red_concrete";
            single(x, z, curbB, end == 0 ? 1 : length - 2, alongX, light);
        }
    }

    private void single(int x, int z, int a, int b, boolean alongX, String[] column) {
        pending.add(new Prop(false, List.of(cellAt(x, z, a, b, alongX)), List.<String[]>of(column)));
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
        pending.add(new Prop(true, positions, columns));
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
        if (longer >= MIN_LOT * 2 && (longer > 30 || random.nextBoolean())) {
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
        if (random.nextInt(11) == 0) {
            for (int i = 0; i < width; i++) {
                for (int j = 0; j < depth; j++) set(x + i, z + j, PARK);
            }
            return;
        }
        // 敷地の中でも、壁の位置と大きさをずらす
        int spareX = width - MIN_LOT;
        int spareZ = depth - MIN_LOT;
        int left = 1 + random.nextInt(Math.min(3, spareX / 2) + 1);
        int right = 1 + random.nextInt(Math.min(3, spareX / 2) + 1);
        int front = 1 + random.nextInt(Math.min(3, spareZ / 2) + 1);
        int back = 1 + random.nextInt(Math.min(3, spareZ / 2) + 1);
        int index = lots.size();
        lots.add(new Lot(originX + x + left, originZ + z + front, width - left - right, depth - front - back));
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < depth; j++) set(x + i, z + j, index);
        }
    }

    /** 斜めの大通り。かかる建物は建てない。 */
    private void avenue(int half) {
        boolean[] blocked = new boolean[lots.size()];
        for (int k = 0; k < lots.size(); k++) {
            Lot lot = lots.get(k);
            double low = Double.MAX_VALUE;
            double high = -Double.MAX_VALUE;
            for (int corner = 0; corner < 4; corner++) {
                double d = distance(lot.x() - originX + (corner % 2) * (lot.width() - 1) - half,
                        lot.z() - originZ + (corner / 2) * (lot.depth() - 1) - half);
                low = Math.min(low, d);
                high = Math.max(high, d);
            }
            blocked[k] = low < 7.5 && high > -7.5;
        }
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                double d = distance(i - half, j - half);
                double across = Math.abs(d);
                int index = i * size + j;
                if (across < 4.5) {
                    double along = (i - half) * -normalZ + (j - half) * normalX;
                    cells[index] = across < 0.7 && Math.floorMod((int) Math.floor(along), 5) < 3 ? LINE : ROAD;
                } else if (across < 6.5 || cells[index] >= 0 && blocked[cells[index]]) {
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
