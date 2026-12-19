"""Checks the mod's data JSON against Minecraft 1.21.11's value limits, so a bad
number shows up here instead of as "Failed to load registries" in game.

    python3 tools/validate_data.py
"""
import glob
import json
import os
import sys

ROOT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "data")
problems = []


def bad(path, msg):
    problems.append(f"{os.path.relpath(path, ROOT)}: {msg}")


def int_range(path, what, v, lo, hi):
    """v may be an int or an int provider."""
    if isinstance(v, int):
        if not lo <= v <= hi:
            bad(path, f"{what}={v} outside [{lo},{hi}]")
    elif isinstance(v, dict):
        t = v.get("type", "")
        if t in ("minecraft:uniform", "minecraft:biased_to_bottom", "minecraft:clamped"):
            a, b = v.get("min_inclusive"), v.get("max_inclusive")
            if a is not None and b is not None:
                if a > b:
                    bad(path, f"{what} min {a} > max {b}")
                if a < lo or b > hi:
                    bad(path, f"{what}={a}..{b} outside [{lo},{hi}]")
        elif t == "minecraft:constant":
            int_range(path, what, v.get("value"), lo, hi)
        elif t == "minecraft:weighted_list":
            for e in v.get("distribution", []):
                int_range(path, what, e.get("data"), lo, hi)


def float_range(path, what, v, lo, hi):
    if isinstance(v, (int, float)) and not lo <= v <= hi:
        bad(path, f"{what}={v} outside [{lo},{hi}]")


PLACEMENT = {
    "minecraft:count": lambda p, m: int_range(p, "count", m["count"], 0, 256),
    "minecraft:count_on_every_layer": lambda p, m: int_range(p, "count_on_every_layer", m["count"], 0, 256),
    "minecraft:rarity_filter": lambda p, m: int_range(p, "rarity chance", m["chance"], 1, 1 << 30),
    "minecraft:random_offset": lambda p, m: (int_range(p, "xz_spread", m["xz_spread"], -16, 16),
                                             int_range(p, "y_spread", m["y_spread"], -16, 16)),
    "minecraft:environment_scan": lambda p, m: int_range(p, "max_steps", m["max_steps"], 1, 32),
}


def check_placed(path, d):
    if not isinstance(d, dict):
        return      # a reference to another feature by id
    for m in d.get("placement", []):
        fn = PLACEMENT.get(m.get("type"))
        if fn:
            fn(path, m)
        if m.get("type") == "minecraft:height_range":
            hp = m["height"]
            for k in ("min_inclusive", "max_inclusive"):
                if isinstance(hp, dict) and k in hp:
                    anchor = hp[k]
                    if "absolute" in anchor and not -2032 <= anchor["absolute"] <= 2031:
                        bad(path, f"height anchor {anchor}")
    feat = d.get("feature")
    if isinstance(feat, dict):
        check_configured(path, feat)


def check_configured(path, d):
    if not isinstance(d, dict):
        return
    t, c = d.get("type"), d.get("config", {})
    if t == "minecraft:fossil":
        int_range(path, "max_empty_corners_allowed", c.get("max_empty_corners_allowed"), 0, 7)
        if len(c.get("fossil_structures", [])) != len(c.get("overlay_structures", [])):
            bad(path, "fossil_structures and overlay_structures need the same length")
    elif t in ("minecraft:random_patch", "minecraft:flower", "minecraft:no_bonemeal_flower"):
        int_range(path, "tries", c.get("tries"), 1, 1 << 30)
        int_range(path, "xz_spread", c.get("xz_spread"), 0, 16)
        int_range(path, "y_spread", c.get("y_spread"), 0, 16)
        if isinstance(c.get("feature"), dict):
            check_placed(path, c["feature"])
    elif t in ("minecraft:ore", "minecraft:scattered_ore"):
        int_range(path, "ore size", c.get("size"), 0, 64)
        float_range(path, "discard_chance_on_air_exposure", c.get("discard_chance_on_air_exposure"), 0, 1)
    elif t == "minecraft:disk":
        int_range(path, "disk radius", c.get("radius"), 0, 8)
        int_range(path, "disk half_height", c.get("half_height"), 0, 4)
    elif t == "minecraft:sea_pickle":
        int_range(path, "sea_pickle count", c.get("count"), 0, 256)
    elif t == "minecraft:multiface_growth":
        int_range(path, "search_range", c.get("search_range"), 1, 64)
        float_range(path, "chance_of_spreading", c.get("chance_of_spreading"), 0, 1)
    elif t in ("minecraft:vegetation_patch", "minecraft:waterlogged_vegetation_patch"):
        int_range(path, "vertical_range", c.get("vertical_range"), 1, 256)
        int_range(path, "depth", c.get("depth"), 1, 128)
        int_range(path, "xz_radius", c.get("xz_radius"), 1, 16)
        for k in ("extra_bottom_block_chance", "vegetation_chance", "extra_edge_column_chance"):
            float_range(path, k, c.get(k), 0, 1)
        if isinstance(c.get("vegetation_feature"), dict):
            check_placed(path, c["vegetation_feature"])
    elif t == "minecraft:block_column":
        for layer in c.get("layers", []):
            int_range(path, "column height", layer.get("height"), 0, 4096)
    elif t in ("minecraft:random_selector", "minecraft:simple_random_selector"):
        for f in c.get("features", []):
            if isinstance(f, dict):
                check_placed(path, f.get("feature") if "chance" in f else f)
        if isinstance(c.get("default"), dict):
            check_placed(path, c["default"])
    elif t == "minecraft:geode":
        layers = c.get("layers", {})
        for k in ("outer_wall_distance", "distribution_points"):
            int_range(path, k, c.get(k), 1, 20)
        int_range(path, "point_offset", c.get("point_offset"), 0, 10)
        int_range(path, "invalid_blocks_threshold", c.get("invalid_blocks_threshold"), 0, 1 << 30)
        float_range(path, "noise_multiplier", c.get("noise_multiplier"), 0, 1)
        if not layers:
            bad(path, "geode without layers")


def check_jigsaw(path, d):
    if d.get("type") != "minecraft:jigsaw":
        return
    int_range(path, "jigsaw size", d.get("size"), 0, 20)
    int_range(path, "max_distance_from_center", d.get("max_distance_from_center"), 1, 128)
    if "start_pool" not in d:
        bad(path, "no start_pool")


def check_structure_set(path, d):
    p = d.get("placement", {})
    if p.get("type") == "minecraft:random_spread":
        sp, se = p.get("spacing"), p.get("separation")
        int_range(path, "spacing", sp, 0, 4096)
        int_range(path, "separation", se, 0, 4096)
        if isinstance(sp, int) and isinstance(se, int) and se >= sp:
            bad(path, f"separation {se} must be smaller than spacing {sp}")
    for s in d.get("structures", []):
        int_range(path, "structure weight", s.get("weight", 1), 1, 1 << 30)


def check_pool(path, d):
    for e in d.get("elements", []):
        int_range(path, "pool element weight", e.get("weight"), 1, 150)


def main():
    files = glob.glob(os.path.join(ROOT, "**", "*.json"), recursive=True)
    for path in files:
        try:
            d = json.load(open(path))
        except Exception as e:
            bad(path, f"invalid JSON: {e}")
            continue
        rel = os.path.relpath(path, ROOT).replace(os.sep, "/")
        if "/worldgen/placed_feature/" in rel:
            check_placed(path, d)
        elif "/worldgen/configured_feature/" in rel:
            check_configured(path, d)
        elif "/worldgen/structure/" in rel:
            check_jigsaw(path, d)
        elif "/worldgen/structure_set/" in rel:
            check_structure_set(path, d)
        elif "/worldgen/template_pool/" in rel:
            check_pool(path, d)
    print(f"checked {len(files)} data files")
    for p in problems:
        print("PROBLEM", p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
