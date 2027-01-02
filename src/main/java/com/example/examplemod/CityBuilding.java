package com.example.examplemod;

import static com.example.examplemod.CityHash.hash;
import static com.example.examplemod.CityHash.pick;

/**
 * 建物1棟の形。u, v は建物の角からの位置(外側の隣も指定できる)、dy は地面のブロックを0とした高さ。
 * ブロックは "oak_stairs[facing=east]" のような文字列で返す。何もなければ "air"。
 * v が大きい側が正面(出入口)、階段は u, v の小さい角にある。
 */
final class CityBuilding {
    enum Type { TOWER, OFFICE, APARTMENT, SHOP, HOUSE }

    private enum Style { CURTAIN, GRID, STRIP, FINS, PUNCHED }

    static final int FLOOR = 4;
    static final int MAX_FLOORS = 20;

    /** 壁、帯や柱、窓。 */
    private static final String[][] OFFICE = {
            {"white_concrete", "smooth_quartz", "light_blue_stained_glass"},
            {"gray_concrete", "light_gray_concrete", "black_stained_glass"},
            {"smooth_stone", "stone_bricks", "gray_stained_glass"},
            {"quartz_block", "white_concrete", "blue_stained_glass"},
            {"cyan_terracotta", "white_concrete", "light_gray_stained_glass"},
            {"smooth_sandstone", "cut_sandstone", "brown_stained_glass"},
            {"black_concrete", "gray_concrete", "cyan_stained_glass"}};
    private static final String[][] HOMES = {
            {"bricks", "smooth_quartz", "glass"},
            {"white_terracotta", "stone_bricks", "light_gray_stained_glass"},
            {"light_gray_concrete", "white_concrete", "glass"},
            {"smooth_sandstone", "smooth_quartz", "glass"},
            {"terracotta", "white_concrete", "light_blue_stained_glass"},
            {"white_concrete", "gray_concrete", "glass"}};
    private static final String[] HOUSE_WALLS = {"white_concrete", "white_terracotta", "birch_planks",
            "yellow_terracotta", "light_gray_terracotta", "smooth_sandstone"};
    private static final String[][] ROOFS = {{"brick_stairs", "bricks"}, {"dark_oak_stairs", "dark_oak_planks"},
            {"deepslate_tile_stairs", "deepslate_tiles"}, {"spruce_stairs", "spruce_planks"},
            {"nether_brick_stairs", "nether_bricks"}};
    private static final String[] SIGNS = {"red", "blue", "green", "orange", "yellow", "cyan"};

    final Type type;
    private final long seed;
    private final int width;
    private final int depth;
    private final int floors;
    private final int roof;
    private final boolean ruined;
    private final Style style;
    private final String wall;
    private final String trim;
    private final String glass;
    private final String sign;
    private final String[] roofing;
    /** 高層ビルは lower より上が細くなる。 */
    private final int lower;
    private final int upperWidth;
    private final int upperDepth;
    /** L字型の切り欠き(u が大きく v が小さい角)。 */
    private final int notchU;
    private final int notchV;
    /** 崩れ方。0は崩れない、1は角が崩れる、2は上の階が斜めに崩れる。 */
    private final int collapse;
    private final int cornerU;
    private final int cornerV;

    CityBuilding(Type type, long seed, int width, int depth, int floors, boolean ruined) {
        this.type = type;
        this.seed = seed;
        this.width = width;
        this.depth = depth;
        this.floors = floors;
        this.roof = floors * FLOOR;
        this.ruined = ruined;
        String[][] palettes = type == Type.APARTMENT || type == Type.SHOP ? HOMES : OFFICE;
        String[] palette = palettes[pick(seed, 36, palettes.length)];
        this.wall = type == Type.HOUSE ? HOUSE_WALLS[pick(seed, 36, HOUSE_WALLS.length)] : palette[0];
        this.trim = type == Type.HOUSE ? "stripped_oak_log" : palette[1];
        this.glass = type == Type.HOUSE ? "glass" : palette[2];
        this.sign = SIGNS[pick(seed, 44, SIGNS.length)];
        this.roofing = ROOFS[pick(seed, 48, ROOFS.length)];
        this.style = switch (type) {
            case TOWER -> pick(seed, 8, 2) == 0 ? Style.CURTAIN : Style.FINS;
            case OFFICE -> new Style[]{Style.CURTAIN, Style.GRID, Style.STRIP, Style.FINS}[pick(seed, 8, 4)];
            default -> Style.PUNCHED;
        };
        boolean setback = type == Type.TOWER && floors >= 10;
        this.lower = setback ? FLOOR * (floors * (4 + pick(seed, 12, 3)) / 10) : roof;
        this.upperWidth = setback ? Math.max(9, width - 2 - pick(seed, 16, 5)) : width;
        this.upperDepth = setback ? Math.max(9, depth - 2 - pick(seed, 20, 5)) : depth;
        boolean notch = (type == Type.APARTMENT || type == Type.OFFICE) && width >= 14 && depth >= 14
                && pick(seed, 24, 3) == 0;
        this.notchU = notch ? Math.min(width - 9, 4 + pick(seed, 28, 4)) : 0;
        this.notchV = notch ? 4 + pick(seed, 32, depth - 9) : 0;
        int kind = pick(seed, 52, 10);
        this.collapse = !ruined ? 0 : kind < 4 ? 1 : kind < 7 ? 2 : 0;
        int corner = pick(seed, 56, 3);
        this.cornerU = corner == 2 ? 0 : width - 1;
        this.cornerV = corner == 0 ? 0 : depth - 1;
    }

    /** その高さで、建物の中(壁を含む)か。 */
    private boolean inside(int u, int v, int dy) {
        int w = dy > lower ? upperWidth : width;
        int d = dy > lower ? upperDepth : depth;
        return u >= 0 && v >= 0 && u < w && v < d && !(u >= w - notchU && v < notchV);
    }

    boolean footprint(int u, int v) {
        return inside(u, v, 1);
    }

    /** 階段とその周り。ふさがない。 */
    boolean stairArea(int u, int v) {
        return u >= 1 && u <= 6 && v >= 1 && v <= 2;
    }

    private boolean edge(int u, int v, int dy) {
        return !inside(u - 1, v, dy) || !inside(u + 1, v, dy) || !inside(u, v - 1, dy) || !inside(u, v + 1, dy);
    }

    /** 崩れた後に残る高さ。斜めの平面で切るので、宙に浮く部分ができにくい。 */
    private int cut(int u, int v) {
        int cu = Math.max(0, Math.min(width - 1, u));
        int cv = Math.max(0, Math.min(depth - 1, v));
        if (collapse == 1) {
            int low = roof * (25 + pick(seed, 5, 35)) / 100;
            return low + (Math.abs(cu - cornerU) + Math.abs(cv - cornerV)) * (1 + pick(seed, 11, 2));
        }
        int low = roof * (50 + pick(seed, 5, 25)) / 100;
        return low + Math.abs(cu - cornerU) * 2 / 3;
    }

    String at(int u, int v, int dy) {
        if (dy < 1) return "air";
        if (collapse != 0 && dy > Math.max(FLOOR, cut(u, v))) return "air";
        // 崩れた住宅は屋根を丸ごとなくす(一部だけ残ると宙に浮く)
        if (collapse != 0 && type == Type.HOUSE && dy > roof) return "air";
        // 細くなる所のテラスの手すり
        if (lower < roof && dy == lower + 1 && inside(u, v, lower) && !inside(u, v, dy) && edge(u, v, lower)) {
            return wall;
        }
        if (inside(u, v, Math.min(dy, roof))) {
            if (dy > roof) return type == Type.HOUSE ? gable(u, v, dy) : rooftop(u, v, dy);
            if (edge(u, v, dy)) return facade(u, v, dy);
            return interior(u, v, dy);
        }
        String outer = exterior(u, v, dy);
        if (outer.equals("air") && ruined) return vine(u, v, dy);
        return outer;
    }

    private String interior(int u, int v, int dy) {
        // 折り返し階段
        if (u >= 2 && u <= 5 && (v == 1 || v == 2)) {
            int flight = (dy - 1) / FLOOR;
            int step = (dy - 1) % FLOOR + 1;
            boolean even = flight % 2 == 0;
            if (flight < floors && v == (even ? 1 : 2) && u == (even ? 1 + step : 6 - step)) {
                return "stone_brick_stairs[facing=" + (even ? "east" : "west") + "]";
            }
            // 上の階へ抜ける穴
            if (dy % FLOOR == 0) {
                boolean evenBelow = (dy / FLOOR - 1) % 2 == 0;
                if (v == (evenBelow ? 1 : 2) && (evenBelow ? u <= 4 : u >= 3)) return "air";
            }
        }
        if (dy % FLOOR != 0) return "air";
        // 高層ビルの屋上のヘリポート
        if (dy == roof && type == Type.TOWER && !ruined && upperWidth >= 11 && upperDepth >= 11) {
            int du = u - upperWidth / 2;
            int dv = v - upperDepth / 2;
            if (Math.abs(du) == 2 && Math.abs(dv) <= 3 || dv == 0 && Math.abs(du) < 2) return "yellow_concrete";
        }
        return type == Type.HOUSE ? "spruce_planks" : "smooth_stone";
    }

    private String facade(int u, int v, int dy) {
        boolean sideU = !inside(u - 1, v, dy) || !inside(u + 1, v, dy);
        boolean sideV = !inside(u, v - 1, dy) || !inside(u, v + 1, dy);
        boolean corner = sideU && sideV;
        int along = sideU ? v : u;
        int level = dy % FLOOR;
        // 出入口
        if (v == depth - 1 && Math.abs(u * 2 - (width - 1)) <= 1 && dy <= 2) return "air";
        // 1階は大きなガラスの店や玄関
        if (dy <= FLOOR && type != Type.HOUSE && (type != Type.APARTMENT || pick(seed, 60, 2) == 0)) {
            if (corner || along % 5 == 0) return material(trim, u, v, dy);
            if (level == 0) return material(type == Type.SHOP ? sign + "_concrete" : trim, u, v, dy);
            return pane("glass", u, v, dy);
        }
        boolean window = switch (style) {
            case CURTAIN -> !corner && level != 0 && along % 5 != 0;
            case GRID -> !corner && level >= 2 && along % 4 != 0;
            case STRIP -> !corner && level >= 2;
            case FINS -> !corner && level != 0 && along % 3 != 0;
            case PUNCHED -> !corner && level >= 2 && along % 3 != 0;
        };
        if (window) return pane(glass, u, v, dy);
        return material(level == 0 && type != Type.HOUSE ? trim : corner && type == Type.HOUSE ? trim : wall, u, v, dy);
    }

    private String pane(String block, int u, int v, int dy) {
        if (ruined && pick(hash(seed ^ u * 31L, v, dy / FLOOR), 0, 3) != 0) return "air";
        return block;
    }

    private String material(String block, int u, int v, int dy) {
        if (ruined) {
            // 下の階ほど苔が多い
            int moss = pick(hash(seed ^ u, v, dy), 0, 8 + dy / 4);
            if (moss < 3) return "mossy_stone_bricks";
            if (moss == 3) return "moss_block";
            if (moss == 4) return "cracked_stone_bricks";
        }
        return block;
    }

    private String gable(int u, int v, int dy) {
        int slope = Math.min(5, Math.min(v, depth - 1 - v));
        int top = roof + 1 + slope;
        // 煙突
        if (u == width - 3 && v == 3 && dy <= roof + 7 && !ruined) return "bricks";
        if (dy < top) {
            if (u != 0 && u != width - 1) return "air";
            return dy == roof + 2 && Math.abs(v * 2 - (depth - 1)) <= 1 ? pane("glass", u, v, dy) : material(wall, u, v, dy);
        }
        if (dy > top) return "air";
        if (slope == 5 || v * 2 == depth - 1) return roofing[1];
        return roofing[0] + "[facing=" + (v * 2 < depth - 1 ? "south" : "north") + "]";
    }

    /** 平らな屋上。手すり、階段室、室外機、給水タンク、アンテナ。 */
    private String rooftop(int u, int v, int dy) {
        int above = dy - roof;
        int w = upperWidth;
        int d = upperDepth;
        // 階段を上がった先の小屋
        if (collapse == 0 && u <= 7 && v <= 3 && above <= 4) {
            if (above == 4) return material("smooth_stone", u, v, dy);
            int door = floors % 2 == 1 ? 6 : 1;
            if (v == 3 && u == door && above <= 2) return "air";
            return u == 0 || u == 7 || v == 0 || v == 3 ? material(wall, u, v, dy) : "air";
        }
        if (edge(u, v, roof)) return above == 1 ? material(type == Type.SHOP ? trim : wall, u, v, dy) : "air";
        if (ruined) {
            if (above != 1 || stairArea(u, v)) return "air";
            return switch (pick(hash(seed ^ 7, u, v), 0, 8)) {
                case 0 -> "oak_leaves[persistent=true]";
                case 1, 2 -> "moss_carpet";
                default -> "air";
            };
        }
        if (type == Type.TOWER) {
            // 細いアンテナ
            return u == w - 3 && v == d - 3 && above <= 9 && w < 11 ? above == 9 ? "lightning_rod" : "iron_bars" : "air";
        }
        int tankU = w - 4;
        int tankV = d - 4;
        if (pick(seed, 18, 2) == 0 && tankV >= 6 && Math.abs(u - tankU) <= 1 && Math.abs(v - tankV) <= 1) {
            if (above <= 2) return u != tankU && v != tankV ? "spruce_fence" : "air";
            if (above <= 4) return "spruce_planks";
            return above == 5 ? "spruce_slab" : "air";
        }
        if (v >= 5 && v < d - 2 && u >= 2 && u < w - 2 && pick(hash(seed ^ 9, u / 4, v / 3), 0, 3) == 0
                && u % 4 != 0 && u % 4 != 3 && v % 3 == 1) {
            return above == 1 ? "light_gray_concrete" : above == 2 ? "iron_trapdoor" : "air";
        }
        return "air";
    }

    /** 壁の外側の飾り。建物の隣の1ブロックだけ。 */
    private String exterior(int u, int v, int dy) {
        boolean front = inside(u, v - 1, dy);
        boolean back = inside(u, v + 1, dy);
        boolean side = inside(u - 1, v, dy) || inside(u + 1, v, dy);
        if (!front && !back && !side) return "air";
        int level = dy % FLOOR;
        int along = side ? v : u;
        if (type == Type.HOUSE) {
            // 軒
            if (dy == roof && (front || back)) return roofing[0] + "[facing=" + (back ? "south" : "north") + "]";
            return "air";
        }
        // 店のひさし
        if (type == Type.SHOP && dy == FLOOR && front) {
            return ruined && pick(hash(seed, u, v), 0, 2) == 0 ? "air" : (u % 2 == 0 ? sign : "white") + "_wool";
        }
        // 玄関のひさし
        if (dy == 3 && front && Math.abs(u * 2 - (width - 1)) <= 3) return "smooth_stone_slab[type=top]";
        if (type == Type.APARTMENT && (front || back) && dy > FLOOR && dy < roof) {
            if (u % 5 == 0 || ruined && pick(hash(seed ^ 15, u / 5, dy / FLOOR), 0, 3) == 0) return "air";
            if (level == 0) return "smooth_stone_slab[type=top]";
            return level == 1 ? "iron_bars[east=true,west=true]" : "air";
        }
        if (type == Type.APARTMENT) return "air";
        // 縦の柱
        int spacing = style == Style.FINS ? 3 : style == Style.GRID ? 4 : 0;
        if (spacing != 0 && along % spacing == 0 && dy <= roof + 1) return material(trim, u, v, dy);
        // 1階の上の帯
        return dy == FLOOR && !ruined ? "smooth_stone_slab[type=top]" : "air";
    }

    /** 外壁に沿って下から伸びるツタ。 */
    private String vine(int u, int v, int dy) {
        String face;
        int wu = u;
        int wv = v;
        if (inside(u + 1, v, dy)) {
            face = "east";
            wu++;
        } else if (inside(u - 1, v, dy)) {
            face = "west";
            wu--;
        } else if (inside(u, v + 1, dy)) {
            face = "south";
            wv++;
        } else if (inside(u, v - 1, dy)) {
            face = "north";
            wv--;
        } else {
            return "air";
        }
        int along = face.equals("east") || face.equals("west") ? v : u;
        long h = hash(seed ^ face.hashCode(), along / 3, 0);
        if (pick(h, 0, 10) >= 7) return "air";
        int reach = 3 + pick(h, 8, roof) + pick(hash(seed ^ face.hashCode(), along, 1), 0, 6);
        if (dy > reach || dy > roof || facade(wu, wv, dy).equals("air")) return "air";
        return pick(hash(seed ^ along, u, dy), 0, 8) != 0 ? "vine[" + face + "=true]" : "air";
    }

    /** 崩れた所の下のがれきの山。なければ "air"。 */
    String rubble(int u, int v, int dy) {
        if (collapse == 0 || dy < 1 || stairArea(u, v)) return "air";
        int distance = collapse == 1 ? Math.abs(u - cornerU) + Math.abs(v - cornerV) : Math.abs(u - cornerU) + 3;
        if (dy > Math.min(7, 2 + floors / 3) - distance / 2 + pick(hash(seed ^ 21, u, v), 0, 2)) return "air";
        return switch (pick(hash(seed ^ dy * 77L, u, v), 0, 8)) {
            case 0, 1 -> "cobblestone";
            case 2 -> "mossy_cobblestone";
            case 3 -> "gravel";
            case 4 -> "moss_block";
            case 5 -> "andesite";
            default -> wall;
        };
    }
}
