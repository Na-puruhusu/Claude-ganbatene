#!/usr/bin/env python3
"""地形の JSON を生成する。下の「調整値」を変えて再実行する。
使い方: python3 tools/gen_terrain.py <バニラ1.20.1の noise_settings/overworld.json>
初回以降は生成済みの war_terrain.json を引数にしてもよい。"""
import json, os, sys

MOD = "examplemod"
RES = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/data")
MIN_Y, HEIGHT = -64, 512

# ---- 調整値 ----
def off(y):              # 地表の高さ(y) -> offset 値
    return round((y - 128) / 128, 4)
PLAIN_Y, RIVER_BED_Y = 72, 54
FOOT_VALLEY_Y, FOOT_RIDGE_Y = 78, 125
MT_VALLEY_Y, MT_SHOULDER_Y, MT_RIDGE_Y = 105, 190, 310
REGION_PLAIN, REGION_FOOT, REGION_MT = 0.02, 0.18, 0.42   # この値で平野/丘陵/山地が分かれる

def write(path, obj):
    p = os.path.join(RES, path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")

def noise2d(name):
    return {"type": "minecraft:flat_cache", "argument": {"type": "minecraft:cache_2d", "argument": {
        "type": "minecraft:shifted_noise", "noise": f"{MOD}:{name}",
        "shift_x": "minecraft:shift_x", "shift_y": 0.0, "shift_z": "minecraft:shift_z",
        "xz_scale": 1.0, "y_scale": 0.0}}}

REGION, RIDGE, RIVER = (f"{MOD}:terrain/{n}" for n in ("region", "ridge", "river"))

def spline(coord, points):
    return {"coordinate": coord, "points": [{"location": l, "value": v, "derivative": 0.0} for l, v in points]}

def df_spline(s):
    return {"type": "minecraft:flat_cache", "argument": {"type": "minecraft:cache_2d",
            "argument": {"type": "minecraft:spline", "spline": s}}}

def main(base_path):
    base = json.load(open(base_path))

    for name, octave in (("region", -11), ("ridge", -9), ("river", -10)):
        write(f"{MOD}/worldgen/noise/{name}.json", {"firstOctave": octave, "amplitudes": [1.0, 0.5, 0.25]
              if name != "region" else [1.0, 0.4]})
        write(f"{MOD}/worldgen/density_function/terrain/{name}.json", noise2d(name))

    plain = spline(RIVER, [(-0.11, off(PLAIN_Y)), (-0.045, off(PLAIN_Y - 3)), (0.0, off(RIVER_BED_Y)),
                           (0.045, off(PLAIN_Y - 3)), (0.11, off(PLAIN_Y))])
    foot = spline(RIDGE, [(-0.4, off(FOOT_VALLEY_Y)), (0.0, off(FOOT_RIDGE_Y)), (0.4, off(FOOT_VALLEY_Y))])
    mountain = spline(RIDGE, [(-0.55, off(MT_VALLEY_Y)), (-0.22, off(MT_SHOULDER_Y)), (0.0, off(MT_RIDGE_Y)),
                              (0.22, off(MT_SHOULDER_Y)), (0.55, off(MT_VALLEY_Y))])
    offset = spline(REGION, [(REGION_PLAIN, plain), (REGION_FOOT, foot), (REGION_MT, mountain)])
    factor = spline(REGION, [(REGION_PLAIN, 8.0), (REGION_FOOT, 5.5), (REGION_MT, 4.5)])
    crest = spline(RIDGE, [(-0.25, 0.0), (0.0, 0.55), (0.25, 0.0)])
    jagged = spline(REGION, [(REGION_FOOT, 0.0), (REGION_MT, crest)])
    d = f"{MOD}/worldgen/density_function/terrain/"
    write(d + "offset.json", df_spline(offset))
    write(d + "factor.json", df_spline(factor))
    write(d + "jaggedness.json", df_spline(jagged))

    top = MIN_Y + HEIGHT
    write(d + "depth.json", {"type": "minecraft:add", "argument1": {
        "type": "minecraft:y_clamped_gradient", "from_y": MIN_Y, "to_y": top,
        "from_value": 1.5, "to_value": 1.5 - HEIGHT / 128}, "argument2": f"{MOD}:terrain/offset"})
    write(d + "sloped_cheese.json", {"type": "minecraft:add", "argument1": {
        "type": "minecraft:mul", "argument1": 4.0, "argument2": {"type": "minecraft:quarter_negative", "argument": {
            "type": "minecraft:mul", "argument1": {"type": "minecraft:add", "argument1": f"{MOD}:terrain/depth",
                "argument2": {"type": "minecraft:mul", "argument1": f"{MOD}:terrain/jaggedness",
                    "argument2": {"type": "minecraft:half_negative", "argument": {
                        "type": "minecraft:noise", "noise": "minecraft:jagged", "xz_scale": 1500.0, "y_scale": 0.0}}}},
            "argument2": f"{MOD}:terrain/factor"}}},
        "argument2": "minecraft:overworld/base_3d_noise"})

    # バニラの設定を土台に、参照先と天井の高さを差し替える
    swap = {f"minecraft:overworld/{n}": f"{MOD}:terrain/{n}" for n in ("sloped_cheese", "depth", "factor")}
    def patch(o):
        if isinstance(o, str):
            return swap.get(o, o)
        if isinstance(o, list):
            return [patch(v) for v in o]
        if isinstance(o, dict):
            o = {k: patch(v) for k, v in o.items()}
            if o.get("type") == "minecraft:y_clamped_gradient" and o.get("from_y") == 240 and o.get("to_y") == 256:
                o["from_y"], o["to_y"] = top - 24, top - 8
            return o
        return o
    s = patch(base)
    s["noise"].update(min_y=MIN_Y, height=HEIGHT)
    s["spawn_target"] = [{"temperature": [-1, 1], "humidity": [-1, 1], "continentalness": [-2, 0],
                          "erosion": [-2, 2], "weirdness": [0.2, 2], "depth": 0, "offset": 0}]
    r = s["noise_router"]
    r["continents"], r["erosion"], r["ridges"], r["depth"] = REGION, RIDGE, RIVER, 0.0
    write(f"{MOD}/worldgen/noise_settings/war_terrain.json", s)

    ALL = [-2.0, 2.0]
    def biome(name, region, temp=ALL, hum=ALL, ridge=ALL, river=ALL):
        return {"biome": f"minecraft:{name}", "parameters": {"continentalness": region, "temperature": temp,
                "humidity": hum, "erosion": ridge, "weirdness": river, "depth": 0.0, "offset": 0.0}}
    low, mid, high = [-2.0, 0.09], [0.09, 0.28], [0.28, 2.0]
    biomes = [biome("river", low, river=[-0.04, 0.04])]
    for rv in ([-2.0, -0.04], [0.04, 2.0]):
        biomes += [biome("plains", low, hum=[-2.0, 0.15], river=rv), biome("forest", low, hum=[0.15, 2.0], river=rv)]
    biomes += [biome("meadow", mid, hum=[-2.0, 0.0]), biome("taiga", mid, hum=[0.0, 2.0])]
    biomes += [biome("jagged_peaks", high, ridge=[-0.12, 0.12])]
    for rg in ([-2.0, -0.12], [0.12, 2.0]):
        biomes += [biome("stony_peaks", high, temp=[0.2, 2.0], ridge=rg),
                   biome("grove", high, temp=[-2.0, 0.2], ridge=rg)]

    write(f"{MOD}/dimension_type/war_terrain.json", {
        "ambient_light": 0.0, "bed_works": True, "coordinate_scale": 1.0, "effects": "minecraft:overworld",
        "has_ceiling": False, "has_raids": True, "has_skylight": True, "height": HEIGHT, "logical_height": HEIGHT,
        "min_y": MIN_Y, "infiniburn": "#minecraft:infiniburn_overworld",
        "monster_spawn_block_light_limit": 0,
        "monster_spawn_light_level": {"type": "minecraft:uniform", "value": {"min_inclusive": 0, "max_inclusive": 7}},
        "natural": True, "piglin_safe": False, "respawn_anchor_works": False, "ultrawarm": False})

    def dim(t, biome_source, settings):
        return {"type": t, "generator": {"type": "minecraft:noise", "biome_source": biome_source, "settings": settings}}
    write(f"{MOD}/worldgen/world_preset/war_terrain.json", {"dimensions": {
        "minecraft:overworld": dim(f"{MOD}:war_terrain", {"type": "minecraft:multi_noise", "biomes": biomes},
                                   f"{MOD}:war_terrain"),
        "minecraft:the_nether": dim("minecraft:the_nether",
            {"type": "minecraft:multi_noise", "preset": "minecraft:nether"}, "minecraft:nether"),
        "minecraft:the_end": dim("minecraft:the_end", {"type": "minecraft:the_end"}, "minecraft:end")}})
    write("minecraft/tags/worldgen/world_preset/normal.json", {"replace": False, "values": [f"{MOD}:war_terrain"]})

main(sys.argv[1])
