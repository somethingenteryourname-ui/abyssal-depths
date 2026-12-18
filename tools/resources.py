"""Generates lang, loot tables, recipes, item models and item/egg/armor textures.

usage: python3 tools/resources.py
"""
import json, math, os
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
RES = os.path.join(ROOT, "src/main/resources")
ASSETS = os.path.join(RES, "assets/abyssaldepths")
DATA = os.path.join(RES, "data/abyssaldepths")
MOD = "abyssaldepths"


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write("\n")


# ------------------------------------------------------------------ creatures

CREATURES = [
    # id, name, egg base, egg spots
    ("lanternfish", "Lanternfish", "1b2a4a", "7ff3ff"),
    ("jellyfish", "Jellyfish", "ff8fcf", "fff0fa"),
    ("anglerfish", "Anglerfish", "2a211f", "d9f5b8"),
    ("gulper_eel", "Gulper Eel", "141018", "e03a7a"),
    ("giant_isopod", "Giant Isopod", "b6a7c3", "6e5f7c"),
    ("dumbo_octopus", "Dumbo Octopus", "f09a83", "ffe7dc"),
    ("vampire_squid", "Vampire Squid", "5a0f1f", "6fb8ff"),
    ("manta_ray", "Manta Ray", "15181c", "e9eef1"),
    ("abyssal_shark", "Abyssal Shark", "2b3541", "9dff7a"),
    ("snailfish", "Hadal Snailfish", "f7d0dc", "c06080"),
    ("megalodon", "Megalodon", "4b5866", "e1e5e8"),
    ("kraken", "Kraken", "7a1426", "e8b13a"),
    ("leviathan", "Leviathan", "0d2a2e", "45f5ff"),
    ("drowned_warlord", "Drowned Warlord", "4f8a7d", "e0b13a"),
    ("megalodon_alpha", "Megalodon Alpha", "262c33", "ff3c28"),
    ("kraken_matriarch", "Kraken Matriarch", "2a0d3a", "38d8ff"),
    ("elder_leviathan", "Elder Leviathan", "140b1f", "ffcc55"),
]
BOSSES = {"drowned_warlord", "megalodon_alpha", "kraken_matriarch", "elder_leviathan"}

ITEMS = {
    "abyssal_heart": ("Abyssal Heart", ["Taken from a boss of the deep", "Crafts a stack of Abyssal Pearls"]),
    "megalodon_tooth": ("Megalodon Tooth", None),
    "kraken_ink": ("Kraken Ink", None),
    "leviathan_scale": ("Leviathan Scale", None),
    "abyssal_pearl": ("Abyssal Pearl", ["Eat before a deep dive", "10 min: Water Breathing, Night Vision, Dolphin's Grace (2 min)"]),
    "megalodon_tooth_sword": ("Megalodon Tooth Sword", ["Serrated with megalodon teeth"]),
    "warlord_crown": ("Crown of the Drowned Warlord", ["Grants Conduit Power while under water", "Breathe, see and mine in the deep"]),
}


def lang():
    L = {
        "itemGroup.abyssaldepths": "Abyssal Depths",
        "boss.abyssaldepths.awakens": "%s awakens!",
        "boss.abyssaldepths.defeated": "%s has been defeated!",
    }
    for cid, name, _, _ in CREATURES:
        L[f"entity.{MOD}.{cid}"] = name
        L[f"item.{MOD}.{cid}_spawn_egg"] = f"{name} Spawn Egg"
    for iid, (name, lore) in ITEMS.items():
        L[f"item.{MOD}.{iid}"] = name
        if lore:
            for i, line in enumerate(lore, 1):
                L[f"item.{MOD}.{iid}.lore{i}"] = line
    write(os.path.join(ASSETS, "lang/en_us.json"), L)


# ------------------------------------------------------------------ loot

def count(lo, hi):
    return {"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": float(lo), "max": float(hi)}, "add": False}


def looting(hi=1.0):
    return {"function": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting", "count": {"type": "minecraft:uniform", "min": 0.0, "max": hi}}


def item(name, lo=1, hi=1, weight=None, funcs=None, chance=None, loot_bonus=True):
    e = {"type": "minecraft:item", "name": name if ":" in name else f"{MOD}:{name}"}
    f = []
    if (lo, hi) != (1, 1):
        f.append(count(lo, hi))
    if loot_bonus:
        f.append(looting())
    if funcs:
        f += funcs
    if f:
        e["functions"] = f
    if weight is not None:
        e["weight"] = weight
    if chance is not None:
        e["conditions"] = [{"condition": "minecraft:random_chance", "chance": chance}]
    return e


def pool(entries, rolls=1.0):
    return {"rolls": rolls, "bonus_rolls": 0.0, "entries": entries}


def ench_book(options):
    return {"type": "minecraft:item", "name": "minecraft:book", "functions": [{"function": "minecraft:enchant_randomly", "options": options}]}


def ench_item(name, options, weight=None):
    e = {"type": "minecraft:item", "name": name, "functions": [{"function": "minecraft:enchant_randomly", "options": options}]}
    if weight is not None:
        e["weight"] = weight
    return e


def entity_loot():
    T = {
        "lanternfish": [pool([item("minecraft:cod")]), pool([item("minecraft:glow_ink_sac", chance=0.25)])],
        "jellyfish": [pool([item("minecraft:slime_ball", 0, 2)])],
        "anglerfish": [pool([item("minecraft:cod", 1, 2)]), pool([item("minecraft:glow_ink_sac", chance=0.6)]), pool([item("minecraft:bone", 0, 1)])],
        "gulper_eel": [pool([item("minecraft:salmon")]), pool([item("minecraft:bone", 0, 2)])],
        "giant_isopod": [pool([item("minecraft:bone_meal", 1, 3)]), pool([item("minecraft:turtle_scute", chance=0.12)])],
        "dumbo_octopus": [pool([item("minecraft:ink_sac", 1, 2)])],
        "vampire_squid": [pool([item("minecraft:glow_ink_sac", 1, 2)])],
        "manta_ray": [pool([item("minecraft:prismarine_crystals", 1, 3)]), pool([item("minecraft:leather", 0, 2)])],
        "abyssal_shark": [pool([item("minecraft:cod", 1, 2)]), pool([item("minecraft:prismarine_shard", 0, 2)]), pool([item("minecraft:bone", 0, 2)])],
        "snailfish": [pool([item("minecraft:cod")])],
        "megalodon": [pool([item("megalodon_tooth", 1, 2)]), pool([item("minecraft:bone", 3, 6)]), pool([item("minecraft:cod", 4, 8)]),
                      pool([item("minecraft:prismarine_shard", 2, 4)])],
        "kraken": [pool([item("kraken_ink", 1, 2)]), pool([item("minecraft:ink_sac", 6, 12)]), pool([item("minecraft:glow_ink_sac", 2, 6)])],
        "leviathan": [pool([item("leviathan_scale", 1, 3)]), pool([item("minecraft:bone", 6, 10)]), pool([item("minecraft:prismarine_crystals", 4, 8)]),
                      pool([item("minecraft:heart_of_the_sea", chance=0.12, loot_bonus=False)])],
        "drowned_warlord": [pool([item("warlord_crown", loot_bonus=False)]), pool([item("abyssal_heart", loot_bonus=False)]),
                            pool([ench_item("minecraft:trident", ["minecraft:loyalty", "minecraft:impaling", "minecraft:riptide", "minecraft:channeling"])]),
                            pool([item("minecraft:gold_ingot", 8, 16)]), pool([item("minecraft:emerald", 4, 10)]),
                            pool([item("minecraft:diamond", 2, 5)]), pool([item("minecraft:nautilus_shell", 2, 4)])],
        "megalodon_alpha": [pool([item("abyssal_heart", loot_bonus=False)]), pool([item("megalodon_tooth", 3, 6)]),
                            pool([item("minecraft:diamond", 3, 6)]), pool([item("minecraft:gold_block", 1, 3)]),
                            pool([item("minecraft:heart_of_the_sea", loot_bonus=False)])],
        "kraken_matriarch": [pool([item("abyssal_heart", loot_bonus=False)]), pool([item("kraken_ink", 3, 6)]),
                             pool([item("minecraft:diamond", 4, 8)]), pool([item("minecraft:glow_ink_sac", 8, 16)]),
                             pool([item("minecraft:netherite_scrap", 1, 2)]),
                             pool([ench_book(["minecraft:mending", "minecraft:depth_strider", "minecraft:respiration", "minecraft:aqua_affinity"])])],
        "elder_leviathan": [pool([item("abyssal_heart", 2, 2, loot_bonus=False)]), pool([item("leviathan_scale", 6, 10)]),
                            pool([item("minecraft:netherite_ingot", loot_bonus=False)]), pool([item("minecraft:diamond", 6, 12)]),
                            pool([item("minecraft:totem_of_undying", loot_bonus=False)]),
                            pool([item("minecraft:enchanted_golden_apple", loot_bonus=False)])],
    }
    for k, pools in T.items():
        write(os.path.join(DATA, f"loot_table/entities/{k}.json"), {"type": "minecraft:entity", "pools": pools,
                                                                     "random_sequence": f"{MOD}:entities/{k}"})


def chest_loot():
    water_books = ["minecraft:respiration", "minecraft:depth_strider", "minecraft:aqua_affinity", "minecraft:impaling",
                   "minecraft:loyalty", "minecraft:riptide", "minecraft:frost_walker", "minecraft:protection"]

    def chest(name, main, rolls, rare=None, rare_rolls=1.0):
        pools = [pool(main, {"type": "minecraft:uniform", "min": float(rolls[0]), "max": float(rolls[1])})]
        if rare:
            pools.append(pool(rare, rare_rolls))
        write(os.path.join(DATA, f"loot_table/chests/{name}.json"), {"type": "minecraft:chest", "pools": pools,
                                                                      "random_sequence": f"{MOD}:chests/{name}"})

    nb = dict(loot_bonus=False)
    chest("sunken_citadel", [
        item("minecraft:gold_ingot", 2, 7, 20, **nb), item("minecraft:emerald", 2, 6, 14, **nb), item("minecraft:iron_ingot", 2, 6, 14, **nb),
        item("minecraft:prismarine_crystals", 2, 6, 12, **nb), item("minecraft:prismarine_shard", 2, 8, 12, **nb),
        item("minecraft:nautilus_shell", 1, 2, 6, **nb), item("minecraft:diamond", 1, 2, 5, **nb), item("minecraft:golden_apple", 1, 1, 5, **nb),
        item("abyssal_pearl", 1, 3, 8, **nb), {**ench_book(water_books), "weight": 8},
    ], (5, 9), rare=[item("minecraft:trident", weight=2, **nb), item("minecraft:heart_of_the_sea", weight=1, **nb),
                     {"type": "minecraft:empty", "weight": 6}])
    chest("bone_reef", [
        item("minecraft:bone", 3, 9, 18, **nb), item("minecraft:gold_ingot", 2, 8, 16, **nb), item("minecraft:iron_ingot", 2, 6, 12, **nb),
        item("minecraft:emerald", 1, 5, 10, **nb), item("minecraft:diamond", 1, 3, 7, **nb), item("minecraft:nautilus_shell", 1, 3, 8, **nb),
        item("abyssal_pearl", 1, 3, 8, **nb), item("megalodon_tooth", 1, 1, 3, **nb), {**ench_book(water_books), "weight": 6},
    ], (5, 9), rare=[item("minecraft:heart_of_the_sea", weight=2, **nb), item("minecraft:golden_apple", weight=3, **nb),
                     {"type": "minecraft:empty", "weight": 5}])
    chest("krakens_grotto", [
        item("minecraft:diamond", 1, 4, 10, **nb), item("minecraft:emerald", 2, 6, 10, **nb), item("minecraft:glow_ink_sac", 2, 8, 14, **nb),
        item("minecraft:ink_sac", 3, 10, 12, **nb), item("minecraft:gold_ingot", 3, 9, 14, **nb), item("kraken_ink", 1, 2, 4, **nb),
        item("abyssal_pearl", 2, 4, 10, **nb), item("minecraft:obsidian", 2, 6, 8, **nb),
        {**ench_book(water_books + ["minecraft:mending", "minecraft:unbreaking"]), "weight": 8},
    ], (6, 10), rare=[item("minecraft:netherite_scrap", weight=2, **nb), item("minecraft:enchanted_golden_apple", weight=1, **nb),
                      {"type": "minecraft:empty", "weight": 5}])
    chest("leviathans_sanctum", [
        item("minecraft:diamond", 2, 6, 14, **nb), item("minecraft:emerald", 3, 9, 12, **nb), item("minecraft:gold_block", 1, 2, 8, **nb),
        item("minecraft:netherite_scrap", 1, 2, 5, **nb), item("leviathan_scale", 1, 2, 5, **nb), item("abyssal_pearl", 2, 5, 10, **nb),
        item("minecraft:heart_of_the_sea", 1, 1, 4, **nb), {**ench_book(water_books + ["minecraft:mending", "minecraft:unbreaking", "minecraft:sharpness"]), "weight": 10},
    ], (6, 10), rare=[item("minecraft:enchanted_golden_apple", weight=2, **nb), item("minecraft:totem_of_undying", weight=2, **nb),
                      item("minecraft:netherite_ingot", weight=1, **nb), {"type": "minecraft:empty", "weight": 4}])
    chest("abyssal_ruins", [
        item("minecraft:iron_ingot", 1, 4, 16, **nb), item("minecraft:gold_ingot", 1, 4, 12, **nb), item("minecraft:coal", 2, 8, 12, **nb),
        item("minecraft:lapis_lazuli", 2, 8, 10, **nb), item("minecraft:emerald", 1, 3, 8, **nb), item("minecraft:nautilus_shell", 1, 1, 4, **nb),
        item("minecraft:glow_ink_sac", 1, 4, 8, **nb), item("abyssal_pearl", 1, 2, 4, **nb), item("minecraft:diamond", 1, 1, 2, **nb),
        {**ench_book(water_books), "weight": 4},
    ], (3, 7))


# ------------------------------------------------------------------ recipes

def recipes():
    R = os.path.join(DATA, "recipe")
    for src, n in (("kraken_ink", 2), ("leviathan_scale", 3), ("megalodon_tooth", 2), ("abyssal_heart", 8)):
        write(os.path.join(R, f"abyssal_pearl_from_{src}.json"), {
            "type": "minecraft:crafting_shapeless", "category": "misc",
            "ingredients": [f"{MOD}:{src}", "minecraft:nautilus_shell", "minecraft:glow_ink_sac", "minecraft:prismarine_crystals"],
            "result": {"id": f"{MOD}:abyssal_pearl", "count": n}})
    write(os.path.join(R, "megalodon_tooth_sword.json"), {
        "type": "minecraft:crafting_shaped", "category": "equipment",
        "pattern": [" T ", " T ", " S "],
        "key": {"T": f"{MOD}:megalodon_tooth", "S": "minecraft:stick"},
        "result": {"id": f"{MOD}:megalodon_tooth_sword", "count": 1}})


# ------------------------------------------------------------------ item models

def item_models():
    names = [c[0] + "_spawn_egg" for c in CREATURES] + list(ITEMS)
    for n in names:
        parent = "minecraft:item/handheld" if n.endswith("sword") else "minecraft:item/generated"
        write(os.path.join(ASSETS, f"models/item/{n}.json"), {"parent": parent, "textures": {"layer0": f"{MOD}:item/{n}"}})
        write(os.path.join(ASSETS, f"items/{n}.json"), {"model": {"type": "minecraft:model", "model": f"{MOD}:item/{n}"}})
    write(os.path.join(ASSETS, "equipment/warlord_crown.json"), {"layers": {"humanoid": [{"texture": f"{MOD}:warlord_crown"}]}})


# ------------------------------------------------------------------ pixel art

def hexc(h, a=255):
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def shade(c, k):
    return tuple(max(0, min(255, int(c[i] * k))) for i in range(3)) + (c[3],)


def sprite(rows, palette):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != "." and ch in palette:
                img.putpixel((x, y), palette[ch])
    return img


EGG = [
    "................",
    "......####......",
    ".....#aaaa#.....",
    "....#aaaaaa#....",
    "....#aaaaaa#....",
    "...#aaaaaaaa#...",
    "...#aaaaaaaa#...",
    "..#aaaaaaaaaa#..",
    "..#aaaaaaaaaa#..",
    "..#aaaaaaaaaa#..",
    "..#aaaaaaaaaa#..",
    "..#aaaaaaaaaa#..",
    "...#aaaaaaaa#...",
    "....#aaaaaa#....",
    ".....######.....",
    "................",
]


def egg(base, spots, seed):
    import random
    rng = random.Random(seed)
    b = hexc(base)
    s = hexc(spots)
    img = sprite(EGG, {"#": shade(b, 0.45), "a": b})
    px = img.load()
    for y in range(16):
        for x in range(16):
            if px[x, y][3] and px[x, y][:3] == b[:3]:
                # light from the top left, darker bottom right
                k = 1.18 - 0.05 * (x - 5) * 0.6 - 0.04 * (y - 4)
                px[x, y] = shade(b, max(0.7, min(1.25, k)))
    for _ in range(7):
        x, y = rng.randint(4, 11), rng.randint(3, 12)
        if px[x, y][3] and px[x, y][:3] != shade(b, 0.45)[:3]:
            px[x, y] = s
            if rng.random() < 0.5 and px[x + 1, y][3] and px[x + 1, y][:3] != shade(b, 0.45)[:3]:
                px[x + 1, y] = shade(s, 0.85)
    px[5, 4] = shade(b, 1.5)
    px[6, 3] = shade(b, 1.45)
    return img


ART = {
    "abyssal_heart": ([
        "................",
        "................",
        "...###....###...",
        "..#ccc#..#ccc#..",
        ".#cwwcc##cccbc#.",
        ".#cwccccccccbb#.",
        ".#ccccccccccbb#.",
        ".#cccccccccbbb#.",
        "..#cccccccbbb#..",
        "...#ccccccbb#...",
        "....#cccccb#....",
        ".....#cccb#.....",
        "......#cb#......",
        ".......##.......",
        "................",
        "................"], {"#": hexc("06242b"), "c": hexc("2fd6d0"), "b": hexc("15807e"), "w": hexc("d8fffb")}),
    "megalodon_tooth": ([
        "................",
        ".......#........",
        "......#w#.......",
        "......#wc#......",
        ".....#wwc#......",
        ".....#wccc#.....",
        "....#wwccc#.....",
        "....#wcccc#.....",
        "...#wwcccss#....",
        "...#wccccss#....",
        "..#wwccccsss#...",
        "..#dddddddddd#..",
        "..#ddrrrrrrdd#..",
        "...##########...",
        "................",
        "................"], {"#": hexc("3a3428"), "w": hexc("fffdf2"), "c": hexc("e9e1c8"), "s": hexc("c9bd9b"), "d": hexc("8a7d64"), "r": hexc("6b2a2a")}),
    "kraken_ink": ([
        "................",
        "......####......",
        "......#kk#......",
        ".......##.......",
        "......#gg#......",
        ".....#gppg#.....",
        "....#gppppg#....",
        "....#pppppp#....",
        "...#ppwppppp#...",
        "...#pwppppqp#...",
        "...#pppppqqp#...",
        "...#ppppqqqp#...",
        "....#ppqqqp#....",
        ".....######.....",
        "................",
        "................"], {"#": hexc("1a0b22"), "k": hexc("8a6a4a"), "g": hexc("a9c7d6"), "p": hexc("4a1866"), "q": hexc("2a0a40"), "w": hexc("b07bd6")}),
    "leviathan_scale": ([
        "................",
        "........#.......",
        ".......#t#......",
        "......#ttt#.....",
        ".....#tttbt#....",
        "....#tttbgbt#...",
        "...#tttbgggbt#..",
        "..#tttbggggbtt#.",
        "..#ttbgggggbtt#.",
        "...#tbggggbtt#..",
        "....#bgggbtt#...",
        ".....#bgbtt#....",
        "......#btt#.....",
        ".......##.......",
        "................",
        "................"], {"#": hexc("041517"), "t": hexc("1d4f55"), "b": hexc("2c7a7d"), "g": hexc("45f5ff")}),
    "abyssal_pearl": ([
        "................",
        "................",
        "................",
        ".....######.....",
        "....#wwccbb#....",
        "...#wwcccbbb#...",
        "...#wccccbbb#...",
        "...#cccccbbd#...",
        "...#ccccbbbd#...",
        "...#cccbbbdd#...",
        "....#cbbbdd#....",
        ".....######.....",
        "................",
        "................",
        "................",
        "................"], {"#": hexc("1b3c4a"), "w": hexc("ffffff"), "c": hexc("d2f6ff"), "b": hexc("8fd8ec"), "d": hexc("4fa3c0")}),
    "megalodon_tooth_sword": ([
        "............##..",
        "...........#ww#.",
        "..........#wwc#.",
        ".........#wwcs#.",
        "........#wwcs#..",
        ".......#wwcs#...",
        "......#wwcs#....",
        ".....#wwcs#.....",
        "..##.#wcs#......",
        "..#gg#cs#.......",
        "...#ggs#........",
        "...#hgg#........",
        "..#hh#gg#.......",
        ".#hh#..##.......",
        ".#h#............",
        "..#............."], {"#": hexc("2a2418"), "w": hexc("fffdf2"), "c": hexc("e5dcc2"), "s": hexc("b8ab88"), "g": hexc("2c7a7d"), "h": hexc("3b2a1d")}),
    "warlord_crown": ([
        "................",
        "................",
        "................",
        "..#....#....#...",
        ".#y#..#y#..#y#..",
        ".#yy#.#y#.#yy#..",
        ".#yyy#yyy#yyy#..",
        ".#yyyyyyyyyyy#..",
        ".#yggyyrryyggy#.",
        ".#yggyyrryyggy#.",
        ".#ddddddddddddd#",
        "..#############.",
        "................",
        "................",
        "................",
        "................"], {"#": hexc("4a3510"), "y": hexc("f2c94a"), "d": hexc("b8892a"), "g": hexc("3ff0e0"), "r": hexc("1fa3c9")}),
}


def textures():
    out = os.path.join(ASSETS, "textures/item")
    os.makedirs(out, exist_ok=True)
    for i, (cid, _, base, spots) in enumerate(CREATURES):
        egg(base, spots, i).save(os.path.join(out, f"{cid}_spawn_egg.png"))
    for n, (rows, pal) in ART.items():
        sprite(rows, pal).save(os.path.join(out, f"{n}.png"))
    crown_armor()
    icon()


def crown_armor():
    """64x32 humanoid armor texture: only the head region (helmet) is painted."""
    img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    px = img.load()
    gold, dark, gem, gem2 = hexc("e9b83a"), hexc("8a6214"), hexc("3ff0e0"), hexc("1fa3c9")
    # head box UV at (0,0), size 8x8x8: sides row band y 8..15 across x 0..31
    for x in range(0, 32):
        for y in (8, 9, 10):
            px[x, y] = gold if y < 10 else dark
        if x % 4 == 1:
            px[x, 9] = gem if (x // 4) % 2 else gem2
    # spikes rising from the band on the outer (hat) layer: hat box at (32,0)
    for x in range(32, 64):
        side_x = (x - 32) % 8
        if side_x in (1, 4, 6):
            for y in range(8, 11):
                px[x, y] = gold
        px[x, 11] = gold
        px[x, 12] = dark
    for x in range(40, 48):                 # rim on the top face of the hat layer
        px[x, 0] = gold
        px[x, 7] = gold
    for y in range(0, 8):
        px[40, y] = gold
        px[47, y] = gold
    path = os.path.join(ASSETS, "textures/entity/equipment/humanoid/warlord_crown.png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


def icon():
    S = 128
    img = Image.new("RGBA", (S, S))
    d = ImageDraw.Draw(img)
    for y in range(S):
        t = y / S
        c = (int(10 + 20 * (1 - t)), int(40 + 70 * (1 - t) ** 2), int(70 + 90 * (1 - t) ** 1.5), 255)
        d.line([(0, y), (S, y)], fill=c)
    # light rays from the surface
    for k in range(5):
        x = 18 + k * 24
        d.polygon([(x, 0), (x + 10, 0), (x + 30, 128), (x + 18, 128)], fill=(120, 200, 230, 28))
    # kraken silhouette rising from the dark
    body = (16, 8, 22, 255)
    d.ellipse([44, 30, 84, 92], fill=body)
    for k in range(8):
        a = math.pi * (0.1 + 0.8 * k / 7)
        x0, y0 = 64 + math.cos(a) * 14, 86
        pts = []
        for s in range(14):
            t = s / 13
            x = x0 + math.cos(a) * 40 * t + math.sin(t * 6 + k) * 4
            y = y0 + math.sin(a) * 30 * t + t * 18
            pts.append((x, y))
        d.line(pts, fill=body, width=6 - k % 2)
    d.ellipse([52, 58, 60, 66], fill=(255, 210, 90, 255))
    d.ellipse([68, 58, 76, 66], fill=(255, 210, 90, 255))
    # glowing plankton
    import random
    rng = random.Random(4)
    for _ in range(40):
        x, y = rng.randint(4, 124), rng.randint(40, 124)
        d.point((x, y), fill=(120, 245, 255, 255))
    img.save(os.path.join(ASSETS, "icon.png"))


def main():
    lang()
    entity_loot()
    chest_loot()
    recipes()
    item_models()
    textures()
    print("resources written")


if __name__ == "__main__":
    main()
