"""Builds the Abyssal Depths structures as structure .nbt files + worldgen JSON.

usage: python3 tools/structures.py      (writes into src/main/resources/data/abyssaldepths)

Every structure is generated from code (seeded, so the output is stable):
  * Sunken Citadel      ocean floor (shelf / slope)  boss: Drowned Warlord
  * Bone Reef           deep ocean floor             boss: Megalodon Alpha
  * Kraken's Grotto     deep ocean floor             boss: Kraken Matriarch
  * Leviathan's Sanctum deep ocean floor             boss: Elder Leviathan
  * Abyssal Ruins (x3)  any ocean floor              loot only
Each boss sleeps (Dormant) until a player swims close.
"""
import json, math, os, random
import nbtlib
from nbtlib import Compound, List, Int, Double, Float, Byte, String
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
DATA = os.path.join(ROOT, "src/main/resources/data/abyssaldepths")
PREVIEW = "/tmp/abyss_prev"
MOD = "abyssaldepths"
DATA_VERSION = 4189

WATERLOGGABLE = ("stairs", "slab", "wall", "fence", "chest", "lantern", "sea_pickle", "glow_lichen", "chain", "iron_bars",
                 "coral", "pane", "trapdoor", "ladder", "lightning_rod", "candle", "pointed_dripstone", "scaffolding", "conduit")


def parse(state):
    """'minecraft:x[a=b,c=d]' -> (name, props). Waterloggable blocks are always waterlogged."""
    if "[" in state:
        name, rest = state.split("[", 1)
        props = dict(kv.split("=") for kv in rest.rstrip("]").split(",") if kv)
    else:
        name, props = state, {}
    if not name.startswith("minecraft:") and ":" not in name:
        name = "minecraft:" + name
    short = name.split(":")[1]
    if any(w in short for w in WATERLOGGABLE) and not short.endswith("_block") and short != "sea_lantern":
        props.setdefault("waterlogged", "true")
    return name, tuple(sorted(props.items()))


class Build:
    def __init__(self, name, sx, sy, sz, seed):
        self.name = name
        self.size = (sx, sy, sz)
        self.blocks = {}
        self.nbt = {}
        self.entities = []
        self.rng = random.Random(seed)

    # ---------------------------------------------------------------- basics
    def inside(self, x, y, z):
        sx, sy, sz = self.size
        return 0 <= x < sx and 0 <= y < sy and 0 <= z < sz

    def set(self, x, y, z, state, replace=True):
        x, y, z = int(round(x)), int(round(y)), int(round(z))
        if not self.inside(x, y, z):
            return
        if not replace and (x, y, z) in self.blocks and self.blocks[(x, y, z)][0] != "minecraft:water":
            return
        if state is None:
            self.blocks.pop((x, y, z), None)
            return
        self.blocks[(x, y, z)] = parse(state) if isinstance(state, str) else state

    def get(self, x, y, z):
        b = self.blocks.get((x, y, z))
        return b[0] if b else None

    def pick(self, mix):
        """mix: str or list of (state, weight)."""
        if mix is None or isinstance(mix, str):
            return mix
        tot = sum(w for _, w in mix)
        r = self.rng.random() * tot
        for s, w in mix:
            r -= w
            if r < 0:
                return s
        return mix[-1][0]

    def fill(self, x0, y0, z0, x1, y1, z1, mix, replace=True, decay=0.0):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    if decay and self.rng.random() < decay:
                        continue
                    self.set(x, y, z, self.pick(mix), replace)

    def water_fill(self, cond):
        """Water everywhere inside the bounding box where cond(x,y,z) and nothing else is placed (clears terrain)."""
        sx, sy, sz = self.size
        for x in range(sx):
            for y in range(sy):
                for z in range(sz):
                    if (x, y, z) not in self.blocks and cond(x, y, z):
                        self.blocks[(x, y, z)] = ("minecraft:water", (("level", "0"),))

    def chest(self, x, y, z, facing, loot):
        self.set(x, y, z, f"minecraft:chest[facing={facing},type=single]")
        self.nbt[(x, y, z)] = Compound({"id": String("minecraft:chest"), "LootTable": String(f"{MOD}:chests/{loot}")})

    def boss(self, x, y, z, entity_id, yaw=0.0):
        self.entities.append((x, y, z, Compound({
            "id": String(f"{MOD}:{entity_id}"),
            "Dormant": Byte(1),
            "PersistenceRequired": Byte(1),
            "Rotation": List[Float]([Float(yaw), Float(0.0)]),
        })))

    # ---------------------------------------------------------------- shapes
    def disk(self, cx, cz, y, r, mix, ragged=0.0, replace=True):
        for x in range(int(cx - r - 1), int(cx + r + 2)):
            for z in range(int(cz - r - 1), int(cz + r + 2)):
                d = math.hypot(x - cx, z - cz)
                rr = r + (self.rng.random() - 0.5) * 2 * ragged
                if d <= rr:
                    self.set(x, y, z, self.pick(mix), replace)

    def ring(self, cx, cz, y0, y1, r_in, r_out, mix, decay=0.0):
        for x in range(int(cx - r_out - 1), int(cx + r_out + 2)):
            for z in range(int(cz - r_out - 1), int(cz + r_out + 2)):
                d = math.hypot(x - cx, z - cz)
                if r_in <= d <= r_out:
                    for y in range(y0, y1 + 1):
                        if decay and self.rng.random() < decay:
                            continue
                        self.set(x, y, z, self.pick(mix))

    def dome(self, cx, cy, cz, r, mix, thick=1.0, broken=0.0, ybottom=0):
        for x in range(int(cx - r - 1), int(cx + r + 2)):
            for z in range(int(cz - r - 1), int(cz + r + 2)):
                for y in range(int(cy), int(cy + r + 2)):
                    d = math.sqrt((x - cx) ** 2 + (y - cy) ** 2 + (z - cz) ** 2)
                    if r - thick <= d <= r:
                        if broken and self.rng.random() < broken * (0.4 + (y - cy) / max(1, r)):
                            continue
                        self.set(x, y, z, self.pick(mix))

    def spire(self, cx, cz, y0, h, r0, mix, tip=None, lean=(0.0, 0.0)):
        for i in range(h):
            t = i / max(1, h - 1)
            r = r0 * (1 - t) ** 0.85 + 0.35
            ox, oz = cx + lean[0] * i, cz + lean[1] * i
            for x in range(int(ox - r - 1), int(ox + r + 2)):
                for z in range(int(oz - r - 1), int(oz + r + 2)):
                    if math.hypot(x - ox, z - oz) <= r:
                        self.set(x, y0 + i, z, self.pick(mix))
        if tip:
            self.set(cx + lean[0] * h, y0 + h, cz + lean[1] * h, tip)

    def pillar(self, x, z, y0, y1, mix, cap=None, base=None, r=0):
        for y in range(y0, y1 + 1):
            for dx in range(-r, r + 1):
                for dz in range(-r, r + 1):
                    self.set(x + dx, y, z + dz, self.pick(mix))
        if base:
            for dx in range(-r - 1, r + 2):
                for dz in range(-r - 1, r + 2):
                    self.set(x + dx, y0, z + dz, base)
        if cap:
            for dx in range(-r - 1, r + 2):
                for dz in range(-r - 1, r + 2):
                    self.set(x + dx, y1 + 1, z + dz, cap)

    def scatter(self, n, area, mix, on_top=True):
        """Put blocks on top of the highest solid block at random spots."""
        x0, z0, x1, z1 = area
        for _ in range(n):
            x = self.rng.randint(x0, x1)
            z = self.rng.randint(z0, z1)
            y = self.top(x, z)
            if y is not None:
                self.set(x, y + 1, z, self.pick(mix), replace=False)

    def top(self, x, z):
        for y in range(self.size[1] - 1, -1, -1):
            b = self.get(x, y, z)
            if b is not None and b != "minecraft:water" and "sea_pickle" not in b and "lichen" not in b:
                return y
        return None

    # ---------------------------------------------------------------- output
    def save(self):
        palette = []
        index = {}
        blocks = []
        # stable order: non-water first, water last (so blocks sit in water properly)
        items = sorted(self.blocks.items(), key=lambda kv: (kv[1][0] == "minecraft:water", kv[0][1], kv[0][0], kv[0][2]))
        for (x, y, z), st in items:
            if st not in index:
                index[st] = len(palette)
                name, props = st
                c = Compound({"Name": String(name)})
                if props:
                    c["Properties"] = Compound({k: String(v) for k, v in props})
                palette.append(c)
            entry = Compound({"pos": List[Int]([Int(x), Int(y), Int(z)]), "state": Int(index[st])})
            if (x, y, z) in self.nbt:
                entry["nbt"] = self.nbt[(x, y, z)]
            blocks.append(entry)
        ents = []
        for x, y, z, nbt in self.entities:
            ents.append(Compound({
                "pos": List[Double]([Double(x + 0.5), Double(y), Double(z + 0.5)]),
                "blockPos": List[Int]([Int(x), Int(y), Int(z)]),
                "nbt": nbt,
            }))
        root = Compound({
            "DataVersion": Int(DATA_VERSION),
            "size": List[Int]([Int(v) for v in self.size]),
            "palette": List[Compound](palette),
            "blocks": List[Compound](blocks),
            "entities": List[Compound](ents),
        })
        path = os.path.join(DATA, "structure", self.name + ".nbt")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        nbtlib.File(root).save(path, gzipped=True)
        solid = sum(1 for b in self.blocks.values() if b[0] != "minecraft:water")
        print(f"{self.name}: size {self.size}, {solid} blocks + {len(self.blocks) - solid} water, palette {len(palette)}, "
              f"{len(self.nbt)} chests, {len(self.entities)} bosses, {os.path.getsize(path) // 1024} KB")
        self.preview()

    def preview(self, scale=6):
        sx, sy, sz = self.size
        W = int((sx + sz) * scale * 0.9) + 40
        H = int((sx + sz) * scale * 0.45 + sy * scale) + 40
        img = Image.new("RGB", (W, H), (16, 30, 52))
        d = ImageDraw.Draw(img)
        ox = sz * scale * 0.9 + 20
        oy = 20 + sy * scale
        cubes = [(p, b) for p, b in self.blocks.items() if b[0] != "minecraft:water"]
        cubes.sort(key=lambda kv: (kv[0][0] + kv[0][2], kv[0][1]))

        def iso(x, y, z):
            return (ox + (x - z) * scale * 0.9, oy + (x + z) * scale * 0.45 - y * scale)

        for (x, y, z), b in cubes:
            col = color(b[0])
            top = [iso(x, y + 1, z), iso(x + 1, y + 1, z), iso(x + 1, y + 1, z + 1), iso(x, y + 1, z + 1)]
            left = [iso(x, y + 1, z + 1), iso(x + 1, y + 1, z + 1), iso(x + 1, y, z + 1), iso(x, y, z + 1)]
            right = [iso(x + 1, y + 1, z), iso(x + 1, y + 1, z + 1), iso(x + 1, y, z + 1), iso(x + 1, y, z)]
            d.polygon(top, fill=tuple(min(255, int(c * 1.1)) for c in col))
            d.polygon(left, fill=tuple(int(c * 0.75) for c in col))
            d.polygon(right, fill=tuple(int(c * 0.9) for c in col))
        for x, y, z, nbt in self.entities:
            px, py = iso(x, y + 2, z)
            d.ellipse([px - 8, py - 8, px + 8, py + 8], outline=(255, 60, 60), width=3)
        os.makedirs(PREVIEW, exist_ok=True)
        img.save(os.path.join(PREVIEW, "struct_" + self.name + ".png"))


COLORS = {
    "prismarine": (99, 156, 151), "prismarine_bricks": (99, 171, 158), "dark_prismarine": (51, 91, 75),
    "sea_lantern": (220, 235, 230), "gold_block": (246, 208, 62), "mossy_stone_bricks": (115, 121, 105),
    "cracked_stone_bricks": (118, 117, 118), "stone_bricks": (122, 121, 122), "bone_block": (229, 225, 207),
    "basalt": (80, 81, 86), "blackstone": (42, 36, 41), "polished_blackstone_bricks": (48, 42, 50), "magma_block": (142, 63, 31),
    "shroomlight": (240, 146, 70), "crying_obsidian": (48, 10, 100), "obsidian": (20, 18, 30), "deepslate_bricks": (70, 70, 71),
    "deepslate_tiles": (54, 54, 55), "polished_deepslate": (72, 72, 73), "chiseled_deepslate": (54, 54, 54),
    "gravel": (131, 127, 126), "sand": (219, 207, 163), "tuff": (108, 109, 102), "dead_brain_coral_block": (124, 117, 114),
    "dead_tube_coral_block": (130, 123, 119), "dead_fire_coral_block": (131, 123, 119), "chest": (160, 110, 40),
    "dark_oak_planks": (66, 43, 20), "stripped_dark_oak_log": (96, 76, 49), "smooth_basalt": (72, 72, 78),
    "polished_blackstone": (53, 48, 56), "chiseled_polished_blackstone": (53, 48, 56), "soul_lantern": (90, 210, 220),
    "lantern": (230, 180, 80), "sea_pickle": (110, 150, 50), "glow_lichen": (112, 131, 119), "quartz_pillar": (235, 230, 222),
    "cobbled_deepslate": (77, 77, 80), "polished_basalt": (88, 88, 90), "deepslate_brick_wall": (70, 70, 71),
}


def color(name):
    short = name.split(":")[1]
    if short in COLORS:
        return COLORS[short]
    for k, v in COLORS.items():
        if short.startswith(k) or k in short:
            return v
    return (200, 0, 200)


# =================================================================== sunken citadel

WALL = [("prismarine_bricks", 50), ("prismarine", 20), ("dark_prismarine", 10), ("mossy_stone_bricks", 12), ("cracked_stone_bricks", 8)]
FLOOR = [("prismarine_bricks", 6), ("dark_prismarine", 3), ("mossy_stone_bricks", 1)]


def sunken_citadel():
    b = Build("sunken_citadel", 50, 36, 50, seed=101)
    S = 50
    # foundation slab
    b.fill(0, 0, 0, S - 1, 1, S - 1, [("dark_prismarine", 3), ("prismarine_bricks", 5), ("mossy_stone_bricks", 1)])
    b.fill(1, 2, 1, S - 2, 2, S - 2, FLOOR)
    # outer wall, crenellated and broken in places
    for x in range(3, S - 3):
        for z in range(3, S - 3):
            edge = min(x - 3, z - 3, S - 4 - x, S - 4 - z)
            if edge <= 1:
                h = 12
                gap = b.rng.random() < 0.07
                for y in range(3, 3 + h):
                    if gap and y > 6:
                        break
                    b.set(x, y, z, b.pick(WALL))
                if not gap and edge == 0 and (x + z) % 2 == 0:
                    b.set(x, 3 + h, z, "prismarine_brick_slab[type=bottom]")
    # south gate
    for x in range(21, 29):
        for y in range(3, 11):
            for z in range(S - 5, S - 2):
                b.set(x, y, z, None)
    b.fill(20, 11, S - 5, 29, 12, S - 3, "dark_prismarine")
    # corner towers
    towers = [(6, 6), (S - 7, 6), (6, S - 7), (S - 7, S - 7)]
    for i, (tx, tz) in enumerate(towers):
        b.ring(tx, tz, 3, 21, 3.2, 5.2, WALL, decay=0.02)
        b.disk(tx, tz, 3, 3.4, FLOOR)
        b.disk(tx, tz, 11, 3.6, FLOOR)
        b.dome(tx, 22, tz, 5.4, [("dark_prismarine", 2), ("prismarine_bricks", 1)], thick=1.2, broken=0.25)
        b.set(tx, 4, tz + 2, "sea_lantern")
        b.set(tx, 12, tz - 2, "sea_lantern")
        b.chest(tx, 12, tz, "north" if i < 2 else "south", "sunken_citadel")
        # tower door toward the courtyard
        dx = 1 if tx < S / 2 else -1
        dz = 1 if tz < S / 2 else -1
        for k in range(3, 6):
            for y in range(3, 7):
                b.set(tx + dx * k, y, tz + dz * k, None)
    # keep with the throne hall
    kx0, kz0, kx1, kz1 = 13, 12, 36, 37
    for x in range(kx0, kx1 + 1):
        for z in range(kz0, kz1 + 1):
            if x in (kx0, kx1) or z in (kz0, kz1):
                for y in range(3, 20):
                    if b.rng.random() < 0.03 and y > 12:
                        continue
                    b.set(x, y, z, b.pick(WALL))
            else:
                b.set(x, 3, z, "dark_prismarine" if (x + z) % 2 else "prismarine_bricks")
    # windows and pillars
    for k in range(kz0 + 3, kz1 - 2, 4):
        for y in (9, 10, 11):
            b.set(kx0, y, k, None)
            b.set(kx1, y, k, None)
        b.pillar(kx0 + 3, k, 4, 18, "dark_prismarine", cap="prismarine_bricks")
        b.pillar(kx1 - 3, k, 4, 18, "dark_prismarine", cap="prismarine_bricks")
        b.set(kx0 + 1, 8, k, "sea_lantern")
        b.set(kx1 - 1, 8, k, "sea_lantern")
    # keep door (south)
    for x in range(22, 28):
        for y in range(4, 11):
            b.set(x, y, kz1, None)
    # roof: a cracked dome
    b.dome((kx0 + kx1) / 2, 19, (kz0 + kz1) / 2, 12.5, [("prismarine_bricks", 3), ("dark_prismarine", 2)], thick=1.3, broken=0.3)
    # throne at the north end
    cx = (kx0 + kx1) // 2
    b.fill(cx - 4, 4, kz0 + 1, cx + 4, 4, kz0 + 6, "dark_prismarine")
    b.fill(cx - 3, 5, kz0 + 1, cx + 3, 5, kz0 + 4, "prismarine_bricks")
    for x in range(cx - 4, cx + 5):
        b.set(x, 5, kz0 + 6, "prismarine_brick_stairs[facing=north,half=bottom,shape=straight]")
    b.fill(cx - 2, 6, kz0 + 1, cx + 2, 6, kz0 + 2, "gold_block")
    b.fill(cx - 2, 7, kz0 + 1, cx + 2, 12, kz0 + 1, "gold_block")
    b.set(cx - 3, 6, kz0 + 2, "sea_lantern")
    b.set(cx + 3, 6, kz0 + 2, "sea_lantern")
    for y in (13, 14):
        b.set(cx, y, kz0 + 1, "gold_block")
    b.chest(cx - 6, 4, kz0 + 2, "south", "sunken_citadel")
    b.chest(cx + 6, 4, kz0 + 2, "south", "sunken_citadel")
    # rubble and life in the courtyard
    b.scatter(70, (4, 4, S - 5, S - 5), [("prismarine_bricks", 3), ("mossy_stone_bricks", 2), ("sea_pickle[pickles=3]", 2),
                                         ("dark_prismarine", 1)])
    b.water_fill(lambda x, y, z: y >= 2)
    # the Warlord sleeps on his throne, facing the door (south)
    b.boss(cx, 6, kz0 + 4, "drowned_warlord", yaw=0.0)
    return b


# =================================================================== bone reef

def bone_reef():
    b = Build("bone_reef", 66, 28, 44, seed=202)
    SX, SZ = 66, 44
    cz = SZ // 2
    sea_bed = [("gravel", 5), ("sand", 2), ("tuff", 1), ("dead_brain_coral_block", 1)]
    for x in range(SX):
        for z in range(SZ):
            d = ((x - SX / 2) / (SX / 2)) ** 2 + ((z - cz) / (SZ / 2)) ** 2
            if d < 1.0 + (b.rng.random() - 0.5) * 0.2:
                b.set(x, 0, z, b.pick(sea_bed))
                b.set(x, 1, z, b.pick(sea_bed))
    # spine: vertebrae along x
    spine_y = lambda x: 9 + 3.5 * math.sin((x - 8) / 54 * math.pi)
    for x in range(6, 60):
        y = spine_y(x)
        r = 1.6 if x % 3 else 2.2
        for dy in range(-2, 3):
            for dz in range(-2, 3):
                if math.hypot(dy, dz) <= r:
                    b.set(x, y + dy, cz + dz, "bone_block[axis=x]")
        if x % 3 == 0:
            b.set(x, y + 3, cz, "bone_block[axis=y]")
            b.set(x, y + 4, cz, "bone_block[axis=y]")
    # ribs: arches down to the sea bed
    for x in range(14, 46, 3):
        y0 = spine_y(x)
        span = 9.5 + 3.0 * math.sin((x - 14) / 32 * math.pi)
        for side in (-1, 1):
            for k in range(30):
                a = k / 29 * math.pi / 2
                y = 2 + (y0 - 2) * math.cos(a) * 1.05
                z = cz + side * span * math.sin(a) * 1.0
                if b.rng.random() < 0.04 and k > 10:
                    break    # a few broken ribs
                b.set(x, y, z, "bone_block[axis=y]")
                b.set(x, y + 1, z, "bone_block[axis=y]")
    # skull
    for x in range(1, 11):
        for y in range(2, 13):
            for z in range(cz - 6, cz + 7):
                e = ((x - 6) / 5.5) ** 2 + ((y - 7) / 5.0) ** 2 + ((z - cz) / 6.0) ** 2
                if 0.6 < e <= 1.0:
                    b.set(x, y, z, "bone_block")
    for z in (cz - 3, cz + 3):
        for y in (8, 9):
            b.set(1, y, z, None)
            b.set(2, y, z, "sea_lantern")
    for z in range(cz - 4, cz + 5):        # jaw line with teeth
        b.set(0, 3, z, "bone_block")
        if z % 2 == 0:
            b.set(0, 4, z, "bone_block")
    # wreck debris and treasure inside the ribcage
    for k in range(40):
        x = b.rng.randint(15, 45)
        z = b.rng.randint(cz - 7, cz + 7)
        b.set(x, 2, z, b.pick([("dark_oak_planks", 4), ("stripped_dark_oak_log[axis=x]", 2), ("gold_block", 1)]), replace=False)
    b.chest(20, 2, cz - 4, "east", "bone_reef")
    b.chest(36, 2, cz + 4, "west", "bone_reef")
    b.chest(28, 2, cz - 6, "south", "bone_reef")
    # life: sea pickles for light, dead coral
    b.scatter(60, (2, 2, SX - 3, SZ - 3), [("sea_pickle[pickles=4]", 4), ("dead_tube_coral_block", 2), ("bone_block", 2), ("dead_fire_coral_block", 1)])
    b.water_fill(lambda x, y, z: y >= 2 and ((x - SX / 2) / (SX / 2)) ** 2 + ((z - cz) / (SZ / 2)) ** 2 < 1.05)
    b.boss(30, 3, cz, "megalodon_alpha", yaw=90.0)
    return b


# =================================================================== kraken's grotto

def krakens_grotto():
    b = Build("krakens_grotto", 58, 34, 58, seed=303)
    C = 29
    floor = [("blackstone", 4), ("basalt[axis=y]", 3), ("magma_block", 1), ("tuff", 2), ("smooth_basalt", 2)]
    b.disk(C, C, 0, 27, floor, ragged=1.5)
    b.disk(C, C, 1, 25, floor, ragged=1.5)
    # crater rim of vent spires
    for k in range(13):
        a = k / 13 * math.pi * 2 + b.rng.random() * 0.2
        r = 23 + b.rng.random() * 2
        x, z = C + math.cos(a) * r, C + math.sin(a) * r
        h = b.rng.randint(13, 27)
        lean = (-math.cos(a) * 0.08, -math.sin(a) * 0.08)
        b.spire(x, z, 1, h, 2.8 + b.rng.random() * 1.4, [("basalt[axis=y]", 4), ("blackstone", 3), ("smooth_basalt", 1)],
                tip=b.rng.choice(["shroomlight", "magma_block", "sea_lantern"]), lean=lean)
        b.set(x, 1, z, "magma_block")
    # temple platform
    b.disk(C, C, 2, 9.5, [("polished_blackstone_bricks", 4), ("cracked_polished_blackstone_bricks", 1), ("polished_blackstone", 1)])
    b.disk(C, C, 3, 6.5, [("polished_deepslate", 3), ("deepslate_tiles", 2)])
    for k in range(8):
        a = k / 8 * math.pi * 2
        x, z = round(C + math.cos(a) * 8), round(C + math.sin(a) * 8)
        h = 14 if k % 2 == 0 else b.rng.randint(6, 11)
        b.pillar(x, z, 3, 3 + h, "polished_deepslate", cap="chiseled_polished_blackstone" if h >= 14 else None)
        b.set(x, 4 + h, z, "soul_lantern[hanging=false]") if h >= 14 else None
    # broken arches between the tall pillars
    for k in range(0, 8, 2):
        a0 = k / 8 * math.pi * 2
        a1 = (k + 2) / 8 * math.pi * 2
        if b.rng.random() < 0.3:
            continue
        for s in range(13):
            t = s / 12
            a = a0 + (a1 - a0) * t
            y = 17 + 2.5 * math.sin(t * math.pi)
            b.set(C + math.cos(a) * 8, y, C + math.sin(a) * 8, "polished_blackstone_bricks")
    # altar
    b.fill(C - 2, 4, C - 2, C + 2, 4, C + 2, "crying_obsidian")
    b.fill(C - 1, 5, C - 1, C + 1, 5, C + 1, "obsidian")
    b.set(C, 6, C, "shroomlight")
    for dx, dz, f in ((-4, 0, "east"), (4, 0, "west"), (0, 4, "north")):
        b.chest(C + dx, 4, C + dz, f, "krakens_grotto")
    b.scatter(50, (3, 3, 54, 54), [("magma_block", 2), ("sea_pickle[pickles=3]", 3), ("basalt[axis=y]", 2)])
    b.water_fill(lambda x, y, z: y >= 2 and math.hypot(x - C, z - C) < 28)
    # the Matriarch hangs above the altar
    b.boss(C, 9, C, "kraken_matriarch", yaw=180.0)
    return b


# =================================================================== leviathan's sanctum

def leviathans_sanctum():
    b = Build("leviathans_sanctum", 66, 44, 66, seed=404)
    C = 33
    stone = [("deepslate_bricks", 5), ("deepslate_tiles", 3), ("cracked_deepslate_bricks", 1), ("polished_deepslate", 1)]
    trim = "polished_blackstone_bricks"
    b.fill(0, 0, 0, 65, 1, 65, [("cobbled_deepslate", 2), ("deepslate_tiles", 1), ("tuff", 1)])
    tiers = [(29, 0), (24, 6), (19, 12), (13, 18)]
    for half, y0 in tiers:
        for x in range(C - half, C + half + 1):
            for z in range(C - half, C + half + 1):
                edge = max(abs(x - C), abs(z - C)) == half
                for y in range(y0 + 2, y0 + 8):
                    if b.rng.random() < 0.01:
                        continue
                    b.set(x, y, z, trim if (edge and y == y0 + 7) else b.pick(stone))
                if edge and (x + z) % 4 == 0:
                    b.set(x, y0 + 5, z, "sea_lantern")
    # grand stair on the south side
    for i in range(24):
        y = 2 + i
        z = C + 30 - i
        for x in range(C - 4, C + 5):
            b.set(x, y, z, "deepslate_brick_stairs[facing=north,half=bottom,shape=straight]")
            for yy in range(2, y):
                b.set(x, yy, z, b.pick(stone), replace=False)
        if i % 4 == 0:
            b.set(C - 5, y + 1, z, "soul_lantern[hanging=false]")
            b.set(C + 5, y + 1, z, "soul_lantern[hanging=false]")
    # inner treasure chamber in the second tier
    b.fill(C - 6, 9, C - 6, C + 6, 13, C + 6, None)
    b.fill(C - 6, 8, C - 6, C + 6, 8, C + 6, "polished_deepslate")
    for x in range(C - 2, C + 3):
        for y in range(9, 13):
            b.set(x, y, C + 7, None)          # door toward the stair
    b.fill(C - 1, 9, C - 1, C + 1, 10, C + 1, "crying_obsidian")
    b.set(C, 11, C, "sea_lantern")
    for dx, dz, f in ((-5, -5, "south"), (5, -5, "south"), (-5, 5, "north"), (5, 5, "north")):
        b.chest(C + dx, 9, C + dz, f, "leviathans_sanctum")
    # top sanctum: obelisks and a ring of crying obsidian
    top = 26
    b.ring(C, C, top, top, 6, 8, [("crying_obsidian", 2), ("obsidian", 3)])
    for dx, dz in ((-10, -10), (10, -10), (-10, 10), (10, 10)):
        b.pillar(C + dx, C + dz, top, top + 12, "polished_deepslate", cap="chiseled_deepslate", r=1)
        b.set(C + dx, top + 14, C + dz, "soul_lantern[hanging=false]")
    b.set(C, top, C, "sea_lantern")
    # broken colonnade around the base
    for k in range(16):
        a = k / 16 * math.pi * 2
        x, z = round(C + math.cos(a) * 31.5), round(C + math.sin(a) * 31.5)
        if b.rng.random() < 0.25:
            continue
        h = b.rng.randint(5, 13)
        b.pillar(x, z, 2, 2 + h, [("deepslate_bricks", 3), ("cracked_deepslate_bricks", 1)])
    b.scatter(60, (1, 1, 64, 64), [("sea_pickle[pickles=4]", 3), ("cobbled_deepslate", 2), ("glow_lichen[down=true]", 2)])
    b.water_fill(lambda x, y, z: y >= 2)
    # the Elder Leviathan rests above the sanctum
    b.boss(C, top + 3, C, "elder_leviathan", yaw=0.0)
    return b


# =================================================================== small ruins

def abyssal_ruin(i):
    b = Build(f"abyssal_ruin_{i}", 20, 16, 20, seed=500 + i)
    rng = b.rng
    stone = [("deepslate_bricks", 4), ("cracked_deepslate_bricks", 2), ("deepslate_tiles", 2), ("cobbled_deepslate", 2), ("tuff", 1)]
    b.disk(10, 10, 0, 8.5, [("cobbled_deepslate", 2), ("gravel", 2), ("tuff", 1)], ragged=1.2)
    if i == 0:      # arch gate
        for x in (5, 14):
            b.pillar(x, 10, 1, 9, stone, r=1)
        for x in range(4, 16):
            b.set(x, 10 + (1 if 7 <= x <= 12 else 0), 10, b.pick(stone))
        b.chest(10, 1, 12, "north", "abyssal_ruins")
    elif i == 1:    # ring of broken pillars
        for k in range(7):
            a = k / 7 * math.pi * 2
            b.pillar(round(10 + math.cos(a) * 6), round(10 + math.sin(a) * 6), 1, rng.randint(3, 10), stone)
        b.fill(8, 1, 8, 12, 1, 12, "deepslate_tiles")
        b.chest(10, 2, 10, "south", "abyssal_ruins")
        b.set(10, 2, 9, "sea_lantern")
    else:           # sunken shrine
        b.fill(5, 1, 5, 15, 1, 15, "polished_deepslate")
        for x, z in ((5, 5), (15, 5), (5, 15), (15, 15)):
            b.pillar(x, z, 2, rng.randint(5, 9), stone)
        b.fill(6, 7, 6, 14, 7, 14, stone, decay=0.45)
        b.chest(10, 2, 10, "south", "abyssal_ruins")
        b.set(10, 2, 13, "soul_lantern[hanging=false]")
    b.scatter(18, (2, 2, 17, 17), [("sea_pickle[pickles=2]", 3), ("glow_lichen[down=true]", 2), ("cobbled_deepslate", 2)])
    b.water_fill(lambda x, y, z: y >= 1 and math.hypot(x - 10, z - 10) < 9.5)
    return b


# =================================================================== worldgen json

def write(rel, obj):
    p = os.path.join(DATA, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


EMPTY_SPAWNS = {k: {"bounding_box": "piece", "spawns": []} for k in ()}


def structure_json(name, pools, biome_tag, start_y, spacing, separation, salt, adaptation="beard_box", spawns=None):
    write(f"worldgen/structure/{name}.json", {
        "type": "minecraft:jigsaw",
        "biomes": f"#{MOD}:has_structure/{biome_tag}",
        "step": "surface_structures",
        "spawn_overrides": spawns or {},
        "terrain_adaptation": adaptation,
        "start_pool": f"{MOD}:{name}/start",
        "size": 1,
        "start_height": {"absolute": start_y},
        "project_start_to_heightmap": "OCEAN_FLOOR_WG",
        "max_distance_from_center": 80,
        "use_expansion_hack": False,
        "liquid_settings": "apply_waterlogging",
    })
    write(f"worldgen/template_pool/{name}/start.json", {
        "fallback": "minecraft:empty",
        "elements": [{"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": f"{MOD}:{p}",
                                               "projection": "rigid", "processors": "minecraft:empty"}} for p in pools],
    })
    write(f"worldgen/structure_set/{name}.json", {
        "structures": [{"structure": f"{MOD}:{name}", "weight": 1}],
        "placement": {"type": "minecraft:random_spread", "spacing": spacing, "separation": separation, "salt": salt},
    })


SHALLOW_OCEANS = ["minecraft:ocean", "minecraft:cold_ocean", "minecraft:lukewarm_ocean", "minecraft:warm_ocean", "minecraft:frozen_ocean"]
DEEP_OCEANS = ["minecraft:deep_ocean", "minecraft:deep_cold_ocean", "minecraft:deep_lukewarm_ocean", "minecraft:deep_frozen_ocean"]


def main():
    for build in (sunken_citadel(), bone_reef(), krakens_grotto(), leviathans_sanctum(), abyssal_ruin(0), abyssal_ruin(1), abyssal_ruin(2)):
        build.save()

    drowned = {"monster": {"bounding_box": "piece", "spawns": [{"type": "minecraft:drowned", "weight": 1, "minCount": 1, "maxCount": 3}]}}
    structure_json("sunken_citadel", ["sunken_citadel"], "sunken_citadel", -2, 42, 16, 61177301, spawns=drowned)
    structure_json("bone_reef", ["bone_reef"], "bone_reef", -1, 48, 18, 61177302)
    structure_json("krakens_grotto", ["krakens_grotto"], "krakens_grotto", -1, 54, 20, 61177303)
    structure_json("leviathans_sanctum", ["leviathans_sanctum"], "leviathans_sanctum", -2, 64, 24, 61177304)
    structure_json("abyssal_ruins", ["abyssal_ruin_0", "abyssal_ruin_1", "abyssal_ruin_2"], "abyssal_ruins", -1, 18, 6, 61177305, adaptation="beard_thin")

    tags = {
        "sunken_citadel": SHALLOW_OCEANS,
        "bone_reef": DEEP_OCEANS,
        "krakens_grotto": DEEP_OCEANS,
        "leviathans_sanctum": DEEP_OCEANS,
        "abyssal_ruins": SHALLOW_OCEANS + DEEP_OCEANS,
    }
    for k, v in tags.items():
        write(f"tags/worldgen/biome/has_structure/{k}.json", {"replace": False, "values": v})


if __name__ == "__main__":
    main()
