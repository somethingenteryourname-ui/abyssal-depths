"""Builds the deep-world data pack files from the vanilla 1.21.11 worldgen data.

usage: python3 tools/gen_worldgen.py <path to vanilla data/minecraft>

The vanilla files come from the 1.21.11 data (for example misode/mcmeta, tag
1.21.11-data-json). Every change is made by walking the vanilla JSON and
replacing exact nodes, and each replacement is counted so a vanilla change
can't slip through silently.

What changes:
  * world bottom -64 -> -512 (height 384 -> 832)
  * the depth gradient, bottom slide and surface search follow the new bottom
  * oceans: shallow shelf -> steep continental slope -> abyssal plain around
    y -255 -> trenches down to about y -445 along "valley" lines
  * bigger cheese caves, thicker tunnels, noodle caves all the way down and
    giant abyssal caverns between about y -100 and -490
  * ores, geodes, dungeons and fossils stay exactly where vanilla puts them;
    the new deep zone gets its own ore, geode and dungeon bands
  * cave decorations (dripstone, lichen, lush caves...) keep their density
  * kelp, seagrass, sea pickles and coral only grow in the sunlit top 50 blocks
  * the deep sea floor gets glowing lichen, sea pickle lights, hydrothermal
    vents and whale-fall skeletons
"""
import copy, json, math, os, sys

OLD_MIN, NEW_MIN, TOP = -64, -512, 320
NEW_HEIGHT = TOP - NEW_MIN
BLOCKS_PER_DEPTH_UNIT = 128.0          # vanilla gradient: 3 units over 384 blocks

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
RES = os.path.join(ROOT, "src/main/resources")
MC_OUT = os.path.join(RES, "data/minecraft")
AD_OUT = os.path.join(RES, "data/abyssaldepths")
MOD = "abyssaldepths"

VANILLA = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "../refs/vanilla/data/minecraft")


def load(rel):
    with open(os.path.join(VANILLA, rel)) as f:
        return json.load(f)


def save(base, rel, obj):
    p = os.path.join(base, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def walk(o, fn):
    """Post-order rewrite: fn(node) returns a replacement or None."""
    if isinstance(o, dict):
        for k in list(o.keys()):
            o[k] = walk(o[k], fn)
        r = fn(o)
        return o if r is None else r
    if isinstance(o, list):
        return [walk(x, fn) for x in o]
    return o


class Counter:
    def __init__(self):
        self.n = {}

    def hit(self, k):
        self.n[k] = self.n.get(k, 0) + 1

    def need(self, k, at_least=1):
        got = self.n.get(k, 0)
        assert got >= at_least, f"expected {k} >= {at_least}, got {got}"


# --------------------------------------------------------------- height fixes

def deepen_nodes(obj, c, y_ranges=False):
    """Moves every bottom-tied height in a density function to the new bottom.

    y_ranges also moves "y >= -60" range choices (only wanted for noodle caves;
    the ore vein ranges stay because vanilla code limits veins to -60..50)."""
    def fn(n):
        t = n.get("type")
        if t == "minecraft:y_clamped_gradient":
            fy, ty, fv, tv = n["from_y"], n["to_y"], n["from_value"], n["to_value"]
            if fy == OLD_MIN and ty == TOP and fv == 1.5 and tv == -1.5:
                n["from_y"] = NEW_MIN
                n["from_value"] = 1.5 + (OLD_MIN - NEW_MIN) / BLOCKS_PER_DEPTH_UNIT
                c.hit("depth_gradient")
            elif fy == OLD_MIN and ty == OLD_MIN + 24 and fv == 0.0 and tv == 1.0:
                n["from_y"] = NEW_MIN
                n["to_y"] = NEW_MIN + 24
                c.hit("bottom_slide")
            elif fy == OLD_MIN and ty == TOP:
                # any other full-height gradient: extend it linearly (same slope)
                slope = (tv - fv) / (ty - fy)
                n["from_y"] = NEW_MIN
                n["from_value"] = fv - slope * (OLD_MIN - NEW_MIN)
                c.hit("linear_gradient")
        elif y_ranges and t == "minecraft:range_choice" and n.get("input") == "minecraft:y":
            if n["min_inclusive"] == OLD_MIN + 4:
                n["min_inclusive"] = float(NEW_MIN + 4)
                c.hit("y_range")
        elif t == "minecraft:find_top_surface":
            if n["lower_bound"] == OLD_MIN:
                n["lower_bound"] = NEW_MIN
                c.hit("surface_lower")
            ub = n["upper_bound"]
            if isinstance(ub, dict) and ub.get("type") == "minecraft:clamp" and ub["min"] == OLD_MIN + 24:
                ub["min"] = float(NEW_MIN + 24)
                c.hit("surface_upper")
        return None
    return walk(obj, fn)


# --------------------------------------------------------------- ocean profile

def s_of(y):
    """Offset spline value that puts the sea floor at block height y."""
    return round((y - 63.5) / BLOCKS_PER_DEPTH_UNIT, 4)


def trench_spline():
    """Abyssal plain with trenches along the ridge 'valley' lines."""
    pts = [(-1.00, -445), (-0.85, -400), (-0.70, -320), (-0.55, -266), (-0.45, -255), (0.40, -250), (0.70, -228), (1.00, -238)]
    out = []
    for i, (loc, y) in enumerate(pts):
        if 0 < i < len(pts) - 1:
            d = (s_of(pts[i + 1][1]) - s_of(pts[i - 1][1])) / (pts[i + 1][0] - pts[i - 1][0])
        else:
            d = 0.0
        if loc in (-1.00, 0.40):
            d = 0.0
        out.append({"location": loc, "value": s_of(y), "derivative": round(d, 4)})
    return {"coordinate": "minecraft:overworld/ridges_folded", "points": out}


def ocean_points(trenches):
    """Continentalness -> sea floor, replacing everything below the coast.

    Each entry: (continentalness, floor y or "T" for the trench spline, slope).
    A slope of None means "use the average slope of the neighbours".
    """
    prof = [
        (-1.100, "island", 0.0),  # mushroom islands keep vanilla 0.044
        (-1.065, -40, None),      # volcanic island flank
        (-1.000, "T", 0.0),       # abyss (with trenches)
        (-0.620, "T", 0.0),
        (-0.500, -200, None),     # continental rise
        (-0.420, -110, None),     # lower continental slope
        (-0.340, -20, None),      # upper slope
        (-0.270, 28, None),       # shelf break
        (-0.200, 42, None),       # shelf
        (-0.180, 47, 0.0),        # joins the vanilla coast at -0.16
    ]
    vals = []
    for _, y, _ in prof:
        vals.append(0.044 if y == "island" else s_of(-252) if y == "T" else s_of(y))
    pts = []
    for i, (loc, y, d) in enumerate(prof):
        if d is None:
            d = (vals[i + 1] - vals[i - 1]) / (prof[i + 1][0] - prof[i - 1][0])
        value = copy.deepcopy(trenches) if y == "T" else vals[i]
        pts.append({"location": loc, "value": value, "derivative": round(d, 4)})
    return pts


def deepen_oceans(offset_fn, c, tag):
    trenches = trench_spline()

    def fn(n):
        if n.get("coordinate") in ("minecraft:overworld/continents", "minecraft:overworld_large_biomes/continents") and "points" in n:
            pts = n["points"]
            locs = [p["location"] for p in pts]
            if locs[:5] == [-1.1, -1.02, -0.51, -0.44, -0.18]:
                ridges = "minecraft:overworld/ridges_folded"
                tr = copy.deepcopy(trenches)
                tr["coordinate"] = ridges
                new = ocean_points(tr)
                n["points"] = new + pts[5:]
                c.hit("ocean_" + tag)
        return None
    return walk(offset_fn, fn)


# --------------------------------------------------------------- caves

ABYSS_NOISE = {
    "firstOctave": -9,
    "amplitudes": [1.0, 0.85, 0.5, 0.0, 0.3]
}


def abyss_term():
    """Giant caverns: noise below -bias opens up. Bias closes them near the
    surface zone (above about y -100) and near the bedrock floor."""
    bias = {
        "type": "minecraft:max",
        "argument1": {"type": "minecraft:y_clamped_gradient", "from_y": -210, "to_y": -96, "from_value": 0.22, "to_value": 1.6},
        "argument2": {"type": "minecraft:y_clamped_gradient", "from_y": NEW_MIN + 22, "to_y": -420, "from_value": 1.6, "to_value": 0.22},
    }
    return {
        "type": "minecraft:add",
        "argument1": bias,
        "argument2": {"type": "minecraft:noise", "noise": f"{MOD}:abyss_caverns", "xz_scale": 0.85, "y_scale": 0.55},
    }


def bigger_caves(final_density, c):
    def fn(n):
        t = n.get("type")
        if t == "minecraft:noise" and n.get("noise") == "minecraft:cave_layer":
            n["y_scale"] = 5.0
            c.hit("cave_layer")
        if t == "minecraft:mul" and n.get("argument1") == 4.0 and isinstance(n.get("argument2"), dict) \
                and n["argument2"].get("type") == "minecraft:square":
            n["argument1"] = 3.0
            c.hit("cave_layer_mul")
        if t == "minecraft:noise" and n.get("noise") == "minecraft:cave_cheese":
            n["xz_scale"] = 0.55
            n["y_scale"] = 0.4
            c.hit("cave_cheese")
        if t == "minecraft:add" and n.get("argument1") == 0.27 and isinstance(n.get("argument2"), dict) \
                and n["argument2"].get("noise") == "minecraft:cave_cheese":
            n["argument1"] = 0.17
            c.hit("cheese_open")
        # underground branch: min(min(cheese, entrances), spaghetti2d) -> add the abyss caverns
        if t == "minecraft:min" and n.get("argument2") == "minecraft:overworld/caves/entrances" \
                and isinstance(n.get("argument1"), dict) and n["argument1"].get("type") == "minecraft:add":
            c.hit("abyss_insert")
            return {"type": "minecraft:min", "argument1": n, "argument2": abyss_term()}
        return None
    return walk(final_density, fn)


def thicker_tunnels(entrances, c):
    def fn(n):
        if n.get("type") == "minecraft:add" and n.get("argument1") == -0.0765:
            n["argument1"] = -0.104
            n["argument2"]["argument1"] = -0.018
            c.hit("spaghetti3d")
        return None
    return walk(entrances, fn)


def thicker_noodles(noodle, c):
    def fn(n):
        if n.get("type") == "minecraft:add" and isinstance(n.get("argument1"), float) \
                and abs(n["argument1"] + 0.075) < 1e-9:
            n["argument1"] = -0.092
            n["argument2"]["argument1"] = -0.03
            c.hit("noodle_thick")
        return None
    return walk(noodle, fn)


# --------------------------------------------------------------- features

ORE_KEEP_VANILLA = [
    "amethyst_geode", "fossil_lower", "monster_room_deep", "ore_diamond", "ore_diamond_buried",
    "ore_diamond_large", "ore_infested", "ore_iron_small", "ore_lapis_buried", "ore_redstone",
    "ore_redstone_lower", "ore_tuff",
]
DECOR_KEEP_DENSITY = [
    "cave_vines", "classic_vines_cave_feature", "dripstone_cluster", "glow_lichen", "large_dripstone",
    "lush_caves_ceiling_vegetation", "lush_caves_clay", "lush_caves_vegetation", "ore_clay",
    "pointed_dripstone", "rooted_azalea_tree", "spore_blossom", "underwater_magma", "spring_water",
]
SHALLOW_ONLY = [
    "kelp_cold", "kelp_warm", "seagrass_cold", "seagrass_deep", "seagrass_deep_cold", "seagrass_deep_warm",
    "seagrass_normal", "seagrass_warm", "sea_pickle", "warm_ocean_vegetation",
]
SUNLIT_DEPTH = 50
DENSITY_RATIO = (256 - NEW_MIN) / (256 - OLD_MIN)   # 768 / 320


def anchors_absolute(obj, c):
    def fn(n):
        if set(n.keys()) == {"above_bottom"}:
            c.hit("anchor")
            return {"absolute": OLD_MIN + n["above_bottom"]}
        return None
    return walk(obj, fn)


COUNT_LIMIT = 256   # the count placement takes at most 256 per step


def scale_count(pl, c):
    for i, m in enumerate(pl["placement"]):
        if m["type"] == "minecraft:count":
            v = m["count"]
            if isinstance(v, int):
                n = int(round(v * DENSITY_RATIO))
                k = -(-n // COUNT_LIMIT)
                m["count"] = -(-n // k) if k > 1 else n
            elif isinstance(v, dict) and v.get("type") == "minecraft:uniform":
                lo = int(round(v["min_inclusive"] * DENSITY_RATIO))
                hi = int(round(v["max_inclusive"] * DENSITY_RATIO))
                k = -(-hi // COUNT_LIMIT)
                v["min_inclusive"] = lo // k if k > 1 else lo
                v["max_inclusive"] = -(-hi // k) if k > 1 else hi
            else:
                raise AssertionError("count provider " + json.dumps(v))
            if k > 1:
                # same total: k copies of every position, each running the smaller count
                pl["placement"].insert(i, {"type": "minecraft:count", "count": k})
                c.hit("count_split")
            c.hit("count")
            return
        if m["type"] == "minecraft:rarity_filter":
            m["chance"] = max(1, int(round(m["chance"] / DENSITY_RATIO)))
            c.hit("count")
            return
    raise AssertionError("no count in " + json.dumps(pl)[:200])


def shallow_only(pl, c):
    out = []
    for m in pl["placement"]:
        out.append(m)
        if m["type"] == "minecraft:heightmap":
            out.append({"type": "minecraft:surface_water_depth_filter", "max_water_depth": SUNLIT_DEPTH})
            c.hit("shallow")
    pl["placement"] = out


def deep_ore(feature, count, lo=NEW_MIN + 12, hi=OLD_MIN - 4, rarity=None, shape="uniform"):
    placement = []
    if rarity:
        placement.append({"type": "minecraft:rarity_filter", "chance": rarity})
    else:
        placement.append({"type": "minecraft:count", "count": count})
    placement.append({"type": "minecraft:in_square"})
    if shape == "trapezoid":
        h = {"type": "minecraft:trapezoid", "min_inclusive": {"absolute": lo}, "max_inclusive": {"absolute": hi}}
    else:
        h = {"type": "minecraft:uniform", "min_inclusive": {"absolute": lo}, "max_inclusive": {"absolute": hi}}
    placement.append({"type": "minecraft:height_range", "height": h})
    placement.append({"type": "minecraft:biome"})
    return {"feature": feature, "placement": placement}


def abyss_floor(feature, count=None, rarity=None, min_depth=60):
    placement = []
    if rarity:
        placement.append({"type": "minecraft:rarity_filter", "chance": rarity})
    if count:
        placement.append({"type": "minecraft:count", "count": count})
    placement += [
        {"type": "minecraft:in_square"},
        {"type": "minecraft:heightmap", "heightmap": "OCEAN_FLOOR_WG"},
        {"type": "minecraft:surface_relative_threshold_filter", "heightmap": "WORLD_SURFACE_WG", "max_inclusive": -min_depth},
        {"type": "minecraft:biome"},
    ]
    return {"feature": feature, "placement": placement}


FLOOR_BLOCKS = ["minecraft:gravel", "minecraft:sand", "minecraft:clay", "minecraft:stone", "minecraft:deepslate",
                "minecraft:tuff", "minecraft:andesite", "minecraft:diorite", "minecraft:granite", "minecraft:basalt",
                "minecraft:blackstone", "minecraft:magma_block", "minecraft:bone_block", "minecraft:mud",
                "minecraft:dirt", "minecraft:sandstone", "minecraft:smooth_basalt", "minecraft:calcite"]


def configured_features():
    cf = {}
    cf["abyss_glow_lichen"] = {
        "type": "minecraft:multiface_growth",
        "config": {"block": "minecraft:glow_lichen", "can_be_placed_on": FLOOR_BLOCKS,
                   "can_place_on_ceiling": True, "can_place_on_floor": True, "can_place_on_wall": True,
                   "chance_of_spreading": 0.85, "search_range": 12}}
    cf["abyss_sea_pickles"] = {"type": "minecraft:sea_pickle", "config": {"count": 14}}
    # hydrothermal vent: a basalt / blackstone chimney with a magma mouth (down-current!)
    cf["abyss_vent"] = {
        "type": "minecraft:block_column",
        "config": {
            "direction": "up",
            "allowed_placement": {"type": "minecraft:matching_fluids", "fluids": "minecraft:water"},
            "prioritize_tip": True,
            "layers": [
                {"height": {"type": "minecraft:uniform", "min_inclusive": 1, "max_inclusive": 3},
                 "provider": {"type": "minecraft:weighted_state_provider", "entries": [
                     {"weight": 3, "data": {"Name": "minecraft:basalt", "Properties": {"axis": "y"}}},
                     {"weight": 2, "data": {"Name": "minecraft:blackstone"}},
                     {"weight": 1, "data": {"Name": "minecraft:smooth_basalt"}}]}},
                {"height": {"type": "minecraft:uniform", "min_inclusive": 1, "max_inclusive": 4},
                 "provider": {"type": "minecraft:weighted_state_provider", "entries": [
                     {"weight": 3, "data": {"Name": "minecraft:blackstone"}},
                     {"weight": 1, "data": {"Name": "minecraft:basalt", "Properties": {"axis": "y"}}}]}},
                {"height": 1, "provider": {"type": "minecraft:simple_state_provider", "state": {"Name": "minecraft:magma_block"}}},
            ]}}
    cf["abyss_vent_field"] = {
        "type": "minecraft:random_patch",
        "config": {"tries": 18, "xz_spread": 7, "y_spread": 2,
                   "feature": {"feature": f"{MOD}:abyss_vent", "placement": [
                       {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:all_of", "predicates": [
                           {"type": "minecraft:matching_fluids", "fluids": "minecraft:water"},
                           {"type": "minecraft:solid", "offset": [0, -1, 0]}]}}]}}}
    cf["abyss_whale_fall"] = {
        "type": "minecraft:fossil",
        "config": {"fossil_structures": ["minecraft:fossil/spine_1", "minecraft:fossil/spine_2", "minecraft:fossil/spine_3",
                                         "minecraft:fossil/spine_4", "minecraft:fossil/skull_1", "minecraft:fossil/skull_2",
                                         "minecraft:fossil/skull_3", "minecraft:fossil/skull_4"],
                   "overlay_structures": ["minecraft:fossil/spine_1_coal", "minecraft:fossil/spine_2_coal", "minecraft:fossil/spine_3_coal",
                                          "minecraft:fossil/spine_4_coal", "minecraft:fossil/skull_1_coal", "minecraft:fossil/skull_2_coal",
                                          "minecraft:fossil/skull_3_coal", "minecraft:fossil/skull_4_coal"],
                   "fossil_processors": "minecraft:fossil_rot", "overlay_processors": "minecraft:fossil_coal",
                   "max_empty_corners_allowed": 7}}
    cf["abyss_floor_tuff"] = {
        "type": "minecraft:disk",
        "config": {"state_provider": {"fallback": {"type": "minecraft:simple_state_provider", "state": {"Name": "minecraft:tuff"}}, "rules": []},
                   "target": {"type": "minecraft:matching_blocks", "blocks": ["minecraft:gravel", "minecraft:sand", "minecraft:clay", "minecraft:deepslate", "minecraft:stone"]},
                   "radius": {"type": "minecraft:uniform", "min_inclusive": 2, "max_inclusive": 5}, "half_height": 1}}
    cf["deep_ore_tuff"] = {
        "type": "minecraft:ore",
        "config": {"size": 48, "discard_chance_on_air_exposure": 0.0, "targets": [
            {"target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:deepslate_ore_replaceables"},
             "state": {"Name": "minecraft:tuff"}}]}}
    cf["deep_ore_smooth_basalt"] = {
        "type": "minecraft:ore",
        "config": {"size": 40, "discard_chance_on_air_exposure": 0.0, "targets": [
            {"target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:deepslate_ore_replaceables"},
             "state": {"Name": "minecraft:smooth_basalt"}}]}}
    return cf


def placed_features():
    pf = {}
    # ---- deep zone ores (-500 .. -68), a little richer than the vanilla zone
    pf["deep_ore_diamond"] = deep_ore("minecraft:ore_diamond_small", 9)
    pf["deep_ore_diamond_buried"] = deep_ore("minecraft:ore_diamond_buried", 5)
    pf["deep_ore_diamond_large"] = deep_ore("minecraft:ore_diamond_large", None, rarity=5)
    pf["deep_ore_gold"] = deep_ore("minecraft:ore_gold_buried", 7)
    pf["deep_ore_redstone"] = deep_ore("minecraft:ore_redstone", 10)
    pf["deep_ore_lapis"] = deep_ore("minecraft:ore_lapis_buried", 4)
    pf["deep_ore_iron"] = deep_ore("minecraft:ore_iron", 8)
    pf["deep_ore_tuff"] = deep_ore(f"{MOD}:deep_ore_tuff", 5)
    pf["deep_ore_smooth_basalt"] = deep_ore(f"{MOD}:deep_ore_smooth_basalt", 3)
    pf["deep_geode"] = deep_ore("minecraft:amethyst_geode", None, rarity=14, lo=NEW_MIN + 20, hi=OLD_MIN - 10)
    pf["deep_monster_room"] = deep_ore("minecraft:monster_room", 6, lo=NEW_MIN + 8, hi=OLD_MIN - 4)
    # ---- abyssal sea floor
    pf["abyss_glow_lichen"] = abyss_floor(f"{MOD}:abyss_glow_lichen", count=10)
    pf["abyss_sea_pickles"] = abyss_floor(f"{MOD}:abyss_sea_pickles", rarity=3)
    pf["abyss_vent_field"] = abyss_floor(f"{MOD}:abyss_vent_field", rarity=9, min_depth=120)
    pf["abyss_whale_fall"] = abyss_floor(f"{MOD}:abyss_whale_fall", rarity=36, min_depth=90)
    pf["abyss_floor_tuff"] = abyss_floor(f"{MOD}:abyss_floor_tuff", count=2, min_depth=90)
    return pf


# --------------------------------------------------------------- main

def main():
    c = Counter()

    # dimension type
    dim = load("dimension_type/overworld.json")
    assert dim["min_y"] == OLD_MIN and dim["height"] == 384
    dim["min_y"] = NEW_MIN
    dim["height"] = NEW_HEIGHT
    dim["logical_height"] = NEW_HEIGHT
    save(MC_OUT, "dimension_type/overworld.json", dim)

    wg = "worldgen/density_function/"
    # depth gradients + oceans for all three overworld styles
    for folder in ("overworld", "overworld_large_biomes", "overworld_amplified"):
        d = deepen_nodes(load(wg + folder + "/depth.json"), c)
        save(MC_OUT, wg + folder + "/depth.json", d)
        o = deepen_oceans(load(wg + folder + "/offset.json"), c, folder)
        save(MC_OUT, wg + folder + "/offset.json", o)
    c.need("depth_gradient", 3)
    c.need("ocean_overworld")
    c.need("ocean_overworld_large_biomes")
    c.need("ocean_overworld_amplified")

    noodle = thicker_noodles(deepen_nodes(load(wg + "overworld/caves/noodle.json"), c, y_ranges=True), c)
    save(MC_OUT, wg + "overworld/caves/noodle.json", noodle)
    c.need("y_range", 4)
    c.need("noodle_thick")
    sp2 = deepen_nodes(load(wg + "overworld/caves/spaghetti_2d.json"), c)
    save(MC_OUT, wg + "overworld/caves/spaghetti_2d.json", sp2)
    c.need("linear_gradient")
    ent = thicker_tunnels(load(wg + "overworld/caves/entrances.json"), c)
    save(MC_OUT, wg + "overworld/caves/entrances.json", ent)
    c.need("spaghetti3d")

    for name in ("overworld", "large_biomes", "amplified"):
        ns = load(f"worldgen/noise_settings/{name}.json")
        assert ns["noise"]["min_y"] == OLD_MIN
        ns["noise"]["min_y"] = NEW_MIN
        ns["noise"]["height"] = NEW_HEIGHT
        before = dict(c.n)
        ns["noise_router"] = deepen_nodes(ns["noise_router"], c)
        ns["noise_router"]["final_density"] = bigger_caves(ns["noise_router"]["final_density"], c)
        for k in ("bottom_slide", "surface_lower", "surface_upper", "depth_gradient", "abyss_insert", "cave_cheese", "cheese_open"):
            assert c.n.get(k, 0) > before.get(k, 0), f"{name}: no {k}"
        save(MC_OUT, f"worldgen/noise_settings/{name}.json", ns)

    save(AD_OUT, "worldgen/noise/abyss_caverns.json", ABYSS_NOISE)

    # ---- vanilla placed features
    pfdir = "worldgen/placed_feature/"
    for n in ORE_KEEP_VANILLA:
        save(MC_OUT, pfdir + n + ".json", anchors_absolute(load(pfdir + n + ".json"), c))
    for n in DECOR_KEEP_DENSITY:
        pl = load(pfdir + n + ".json")
        scale_count(pl, c)
        save(MC_OUT, pfdir + n + ".json", pl)
    for n in SHALLOW_ONLY:
        pl = load(pfdir + n + ".json")
        shallow_only(pl, c)
        save(MC_OUT, pfdir + n + ".json", pl)
    c.need("shallow", len(SHALLOW_ONLY))

    for k, v in configured_features().items():
        save(AD_OUT, f"worldgen/configured_feature/{k}.json", v)
    for k, v in placed_features().items():
        save(AD_OUT, f"worldgen/placed_feature/{k}.json", v)

    print("replacements:", json.dumps(c.n, sort_keys=True))
    print("ocean profile:", [(p["location"], p["value"] if not isinstance(p["value"], dict) else "trench") for p in ocean_points(trench_spline())])


if __name__ == "__main__":
    main()
