package com.example.examplemod;

import static com.example.examplemod.CityHash.hash;
import static com.example.examplemod.CityHash.pick;

/** 街の1列分の情報。dy は地面のブロックを0とした高さ。 */
final class CityColumn {
    private final CityLayout layout;
    private final long seed;
    private final int x;
    private final int z;
    private final boolean ruined;
    private final int cell;
    private final String[] prop;
    private final CityLayout.Lot lot;
    private final int u;
    private final int v;

    CityColumn(CityLayout layout, long seed, boolean ruined, int x, int z) {
        this.layout = layout;
        this.seed = seed;
        this.ruined = ruined;
        this.x = x;
        this.z = z;
        this.cell = layout.cell(x, z);
        this.prop = layout.prop(x, z);
        this.lot = cell >= 0 ? layout.lot(cell) : null;
        this.u = lot == null ? 0 : x - lot.x();
        this.v = lot == null ? 0 : z - lot.z();
    }

    /** 地面の一番上のブロック。 */
    String ground() {
        switch (cell) {
            case CityLayout.ROAD, CityLayout.PARKING -> {
                return mossy(0, "gray_concrete");
            }
            case CityLayout.LINE -> {
                return mossy(0, "yellow_concrete");
            }
            case CityLayout.ZEBRA -> {
                return mossy(0, "white_concrete");
            }
            case CityLayout.PARK -> {
                return ruined && overgrown(1) ? "moss_block" : "grass_block";
            }
            case CityLayout.PATH -> {
                return mossy(2, "stone_bricks");
            }
            case CityLayout.SIDEWALK -> {
                return mossy(2, "smooth_stone");
            }
            default -> {
            }
        }
        CityBuilding building = layout.building(cell);
        if (building.footprint(u, v)) {
            return building.type == CityBuilding.Type.HOUSE ? "spruce_planks" : "polished_andesite";
        }
        return switch (building.type) {
            case HOUSE -> "grass_block";
            case APARTMENT -> mossy(2, pick(hash(seed, lot.x(), lot.z()), 7, 2) == 0 ? "bricks" : "grass_block");
            case SHOP -> mossy(2, "stone_bricks");
            default -> mossy(2, (Math.floorDiv(x, 2) + Math.floorDiv(z, 2)) % 2 == 0
                    ? "polished_andesite" : "polished_diorite");
        };
    }

    private String mossy(int kind, String block) {
        if (!ruined || !overgrown(kind)) return block;
        return pick(hash(seed, x, z), 20, 3) == 0 ? "grass_block" : "moss_block";
    }

    /** 苔や草が広がる場所。まだらになるように、大きなかたまりと1ブロックのむらを重ねる。 */
    private boolean overgrown(int kind) {
        return pick(hash(seed ^ 11 + kind, Math.floorDiv(x, 5), Math.floorDiv(z, 5)), 0, 5) < 2
                && pick(hash(seed ^ 13, x, z), 0, 4) != 0;
    }

    /** 地面より上(dy >= 1)のブロック。 */
    String at(int dy) {
        if (lot != null) {
            CityBuilding building = layout.building(cell);
            String block = building.at(u, v, dy);
            if (!block.equals("air")) return block;
            block = building.rubble(u, v, dy);
            if (!block.equals("air")) return block;
            if (dy == 1 && building.type == CityBuilding.Type.HOUSE && hedge(building)) {
                return "oak_leaves[persistent=true]";
            }
        }
        if (prop != null && dy >= 1 && dy <= prop.length && prop[dy - 1] != null) return prop[dy - 1];
        return dy == 1 ? litter() : "air";
    }

    /** 住宅の敷地の周りの生け垣。正面の中ほどは開ける。 */
    private boolean hedge(CityBuilding building) {
        boolean border = x == lot.yardX() || z == lot.yardZ()
                || x == lot.yardX() + lot.yardWidth() - 1 || z == lot.yardZ() + lot.yardDepth() - 1;
        boolean gate = z > lot.z() && Math.abs(u * 2 - (lot.width() - 1)) <= 3;
        // 壁のすぐ外は通れるようにする
        boolean touching = u >= -1 && v >= -1 && u <= lot.width() && v <= lot.depth();
        return border && !gate && !touching && !building.footprint(u, v);
    }

    /** 地面の上の草花。廃墟では草木が中心で、石はまれ。 */
    private String litter() {
        CityBuilding building = lot == null ? null : layout.building(cell);
        boolean indoor = building != null && building.footprint(u, v);
        // 建物の中の階段と出入口はふさがない
        if (indoor && (!ruined || v <= 2 || v >= lot.depth() - 3)) return "air";
        long h = hash(seed ^ 5, x, z);
        String ground = ground();
        if (ground.equals("grass_block") || ground.equals("moss_block")) {
            if (!ruined) {
                return switch (pick(h, 0, 24)) {
                    case 0, 1 -> "grass";
                    case 2 -> "dandelion";
                    case 3 -> "poppy";
                    case 4 -> "azure_bluet";
                    default -> "air";
                };
            }
            return switch (pick(h, 0, 12)) {
                case 0, 1, 2 -> "grass";
                case 3 -> "fern";
                case 4 -> "moss_carpet";
                case 5 -> "oak_leaves[persistent=true]";
                default -> "air";
            };
        }
        if (!ruined) return "air";
        if (pick(h, 0, 90) == 0) return "mossy_cobblestone";
        return indoor && pick(h, 8, 5) == 0 ? "moss_carpet" : "air";
    }
}
