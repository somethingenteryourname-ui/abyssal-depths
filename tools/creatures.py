"""Every Abyssal Depths creature: shape, paint, glow and animation.

usage: python3 tools/creatures.py [name ...]     (no names = build all)
Writes Java models to client/model/gen, textures to textures/entity and
previews to /tmp/abyss_prev.
"""
import math, sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from modelkit import Model, build, hash2, vnoise, noise3, smooth, mix, shade, C

PI = math.pi


# ----------------------------------------------------------------- shared paint helpers

def face_dims(ctx):
    dx, dy, dz = ctx.cube["size"]
    f = ctx.face
    if f in ("top", "bottom"):
        return dx, dz
    if f in ("west", "east"):
        return dz, dy
    return dx, dy


def edge_k(ctx, k=0.86):
    """Darken the outermost texel ring of each face so shapes read clearly."""
    w, h = face_dims(ctx)
    if w < 1.5 or h < 1.5:
        return 1.0
    es = min(ctx.s, 1 - ctx.s) * w
    et = min(ctx.t, 1 - ctx.t) * h
    return k if min(es, et) < 1.0 else 1.0


def grain(ctx, amt=0.07, seed=0):
    return 1.0 + amt * (hash2(ctx.i, ctx.j, ctx.model.seed + seed) * 2 - 1)


def bevel(ctx):
    if ctx.face == "top":
        return 1.06
    if ctx.face == "bottom":
        return 0.8
    return 1.02 - 0.12 * ctx.t


def up(ctx):
    return -ctx.P[1]


def facing_front(ctx):
    return ctx.N[2] < -0.5


def side_x(ctx):
    return abs(ctx.N[0]) > 0.5


def eye_texel(ctx, iris, pupil=(8, 8, 10), rim=(20, 18, 22), catch=(240, 245, 255), front_axis="x"):
    """Eye painted on the outward face of a small eye cube."""
    outward = (abs(ctx.N[0]) > 0.5) if front_axis == "x" else (ctx.N[2] < -0.5)
    if not outward:
        return (*rim, 255)
    s, t = ctx.s, ctx.t
    d = math.hypot(s - 0.5, t - 0.5)
    if d > 0.48:
        return (*rim, 255)
    if d < 0.2:
        return (*pupil, 255)
    if s < 0.38 and t < 0.38:
        return (*catch, 255)
    return (*iris, 255)


def plane_alpha_fin(ctx, base, edge_col=None, fray=0.0, alpha=230, seed=3):
    """For zero-thickness fins: fade toward the free edge, optional ragged edge."""
    col = base
    if edge_col is not None:
        col = mix(base, edge_col, smooth(0.55, 1.0, max(ctx.s, ctx.t)))
    a = alpha
    if fray > 0 and hash2(ctx.i, ctx.j, seed) < fray * smooth(0.6, 1.0, max(ctx.s, ctx.t)):
        return None
    return (*shade(col, grain(ctx, 0.05)), a)


def glow_none(ctx):
    return None


# ================================================================ 1. lanternfish

def lanternfish():
    m = Model("lanternfish", "LanternfishModel", hitbox_h=0.3, seed=11)
    m.part("body", "root", (0, 0, -0.5))
    m.rounded("body", "trunk", (0, 0, 0.8), (2.2, 3.2, 4.6), "body", i=0.45)
    m.rounded("body", "head", (0, -0.1, -2.4), (2.0, 2.9, 2.0), "body", i=0.4)
    m.box("body", "eye_l", (-1.02, -0.55, -2.65), (0.25, 1.25, 1.25), "eye")
    m.box("body", "eye_r", (1.02, -0.55, -2.65), (0.25, 1.25, 1.25), "eye")
    m.box("body", "jaw", (0, 1.05, -3.2), (1.5, 0.6, 1.1), "body")
    m.cube("body", "dorsal", (0, -2.9, -0.6), (0, 1.4, 2.4), "fin")
    m.cube("body", "anal", (0, 1.6, 1.0), (0, 1.0, 2.0), "fin")
    m.cube("body", "pect_l", (-1.15, 0.6, -1.4), (0, 0.9, 1.5), "fin")
    m.cube("body", "pect_r", (1.15, 0.6, -1.4), (0, 0.9, 1.5), "fin")
    m.part("tail", "body", (0, 0, 3.1))
    m.box("tail", "peduncle", (0, 0, 0.8), (1.1, 1.8, 1.7), "body")
    m.cube("tail", "caudal", (0, -2.3, 1.5), (0, 4.6, 2.3), "caudal")
    m.animate("p_tail.yaw = MathHelper.sin(t * 1.4F) * (0.25F + 0.55F * swim);")
    m.animate("p_body.yaw = MathHelper.sin(t * 1.4F + 1.2F) * 0.1F * (0.4F + swim);")

    back, side, belly = C("101d36"), C("5d79a3"), C("b3c5dc")

    def paint(c):
        if c.mat == "eye":
            return eye_texel(c, C("1e3f6a"), catch=C("bfe9ff"))
        if c.mat in ("fin", "caudal"):
            if c.mat == "caudal":
                # forked tail: cut a V out of the trailing edge
                if c.t > 0.25 and c.t < 0.75 and c.s > 0.55 + 0.4 * (1 - abs(c.t - 0.5) * 4):
                    return None
            return (*shade(mix(C("3c5b86"), C("8fb0d8"), c.s), grain(c, 0.06)), 170)
        h = up(c)
        col = mix(belly, side, smooth(-1.4, 0.0, h))
        col = mix(col, back, smooth(0.2, 1.3, h))
        k = grain(c) * bevel(c) * edge_k(c, 0.9)
        # mirror-like scales: faint vertical streaks
        if side_x(c) and (c.i + c.j) % 3 == 0:
            k *= 1.08
        return (*shade(col, k), 255)

    def glow(c):
        if c.mat != "body":
            return None
        P = c.P
        # photophore rows along the belly and lower flanks
        if side_x(c) and P[1] > 0.55 and c.j % 2 == 0 and c.i % 2 == 0:
            return (130, 245, 255, 255)
        # cheek lamp under the eye
        if c.cube["name"].startswith("head") and side_x(c) and 0.2 < P[1] < 0.9 and P[2] < -2.0:
            return (160, 250, 255, 255)
        return None

    build(m, [("lanternfish", paint, glow)])


# ================================================================ 2. jellyfish

JELLY = {
    "jellyfish_pink": (C("ff8fcf"), C("ffd1ec"), (255, 120, 210)),
    "jellyfish_cyan": (C("7fe8ff"), C("d6fbff"), (90, 230, 255)),
    "jellyfish_amber": (C("ffc46b"), C("fff0c4"), (255, 190, 80)),
}


def jellyfish():
    m = Model("jellyfish", "JellyfishModel", hitbox_h=1.3, layer="translucent", seed=23)
    m.part("bell", "root", (0, -6.5, 0))
    m.box("bell", "cap", (0, -1.6, 0), (7, 2.6, 7), "bell")
    m.box("bell", "dome", (0, 0.4, 0), (10, 3.0, 10), "bell")
    m.box("bell", "rim", (0, 2.3, 0), (11.2, 1.0, 11.2), "rim")
    m.box("bell", "core", (0, 0.6, 0), (4.0, 2.6, 4.0), "core")
    for k in range(4):
        a = k * PI / 2 + PI / 4
        px, pz = math.cos(a) * 1.3, math.sin(a) * 1.3
        n = m.part(f"oral{k}", "bell", (px, 2.6, pz), (0, -a, 0))
        m.cube(n, f"oral{k}a", (-1.3, 0, 0), (2.6, 9.5, 0), "frill")
        m.cube(n, f"oral{k}b", (0, 0, -1.3), (0, 9.5, 2.6), "frill")
    for k in range(8):
        a = k * PI / 4
        px, pz = math.cos(a) * 4.9, math.sin(a) * 4.9
        n = m.part(f"tent{k}", "bell", (px, 2.6, pz))
        m.cube(n, f"tent{k}", (-0.25, 0, -0.25), (0.5, 7.5, 0.5), "tentacle")
        n2 = m.part(f"tent{k}b", n, (0, 7.5, 0))
        m.cube(n2, f"tent{k}b", (-0.2, 0, -0.2), (0.4, 7.5, 0.4), "tentacle")
    m.animate("float pulse = MathHelper.sin(t * 0.18F);")
    m.animate("p_bell.xScale = 1.0F + pulse * 0.09F; p_bell.zScale = 1.0F + pulse * 0.09F; p_bell.yScale = 1.0F - pulse * 0.07F;")
    for k in range(8):
        a = k * PI / 4
        # splay outward on the down-stroke
        m.animate(f"p_tent{k}.pitch = {math.sin(a):.3f}F * (0.12F + pulse * 0.1F) + MathHelper.sin(t * 0.11F + {k}F) * 0.12F;")
        m.animate(f"p_tent{k}.roll = {-math.cos(a):.3f}F * (0.12F + pulse * 0.1F) + MathHelper.cos(t * 0.09F + {k * 0.7:.2f}F) * 0.1F;")
        m.animate(f"p_tent{k}b.pitch = MathHelper.sin(t * 0.11F + {k}F + 1.1F) * 0.22F;")
    for k in range(4):
        m.animate(f"p_oral{k}.pitch = MathHelper.sin(t * 0.07F + {k * 1.6:.1f}F) * 0.09F;")

    outs = []
    for name, (base, light, glowc) in JELLY.items():
        def paint(c, base=base, light=light):
            if c.mat == "core":
                # four-leaf gonad pattern
                q = math.atan2(c.P[2], c.P[0])
                leaf = abs(math.cos(2 * q))
                return (*shade(mix(base, (255, 255, 255), 0.35 * leaf), grain(c, 0.05)), 205)
            if c.mat == "rim":
                return (*shade(light, grain(c, 0.05)), 175)
            if c.mat == "bell":
                r = math.hypot(c.P[0], c.P[2])
                col = mix(light, base, smooth(1.0, 5.0, r))
                a = 95 if c.face != "bottom" else 60
                # radial canals
                q = math.atan2(c.P[2], c.P[0])
                if abs(math.sin(q * 4)) < 0.12:
                    col = mix(col, (255, 255, 255), 0.45)
                    a += 40
                return (*shade(col, grain(c, 0.04)), a)
            if c.mat == "frill":
                if hash2(c.i, c.j, 41) > 0.82 and c.t > 0.5:
                    return None
                return (*shade(mix(light, base, c.t), grain(c, 0.06)), 150)
            if c.mat == "tentacle":
                return (*shade(mix(light, base, 0.4), grain(c, 0.08)), 170)
            return (255, 0, 255, 255)

        def glow(c, base=base, glowc=glowc):
            if c.mat == "rim" and (c.i + c.j) % 2 == 0:
                return (*glowc, 210)
            if c.mat == "core":
                return (*glowc, 150)
            if c.mat == "tentacle" and c.cube["name"].endswith("b") and c.t > 0.6:
                return (*glowc, 230)
            if c.mat == "bell":
                q = math.atan2(c.P[2], c.P[0])
                if abs(math.sin(q * 4)) < 0.08:
                    return (*glowc, 120)
            return None
        outs.append((name, paint, glow))
    build(m, outs)


# ================================================================ 3. anglerfish

def anglerfish():
    m = Model("anglerfish", "AnglerfishModel", hitbox_h=0.8, seed=31)
    m.part("body", "root", (0, 0, 0))
    m.rounded("body", "head", (0, -0.5, -1.2), (9, 8.6, 9), "skin", i=1.4)
    m.rounded("body", "rear", (0, 0.0, 4.6), (6.2, 6.4, 4.2), "skin", i=1.0)
    m.box("body", "eye_l", (-4.0, -2.8, -4.6), (0.4, 1.2, 1.2), "eye")
    m.box("body", "eye_r", (4.0, -2.8, -4.6), (0.4, 1.2, 1.2), "eye")
    m.box("body", "upper_mouth", (0, 1.6, -5.4), (8.6, 1.2, 1.2), "gum")
    for k in range(7):
        x = -3.6 + k * 1.2
        m.box("body", f"utooth{k}", (x, 2.7, -5.7), (0.45, 1.6 + (k % 2) * 0.8, 0.45), "tooth")
    m.cube("body", "dorsal", (0, -6.2, 2.0), (0, 2.2, 3.4), "fin")
    m.cube("body", "pect_l", (-4.6, 1.0, 0.6), (0, 3.2, 3.0), "fin")
    m.cube("body", "pect_r", (4.6, 1.0, 0.6), (0, 3.2, 3.0), "fin")
    m.part("jaw", "body", (0, 2.4, -3.2), (0.08, 0, 0))
    m.box("jaw", "jaw", (0, 1.1, -1.9), (9.4, 2.2, 5.2), "skin")
    m.box("jaw", "tongue", (0, 0.05, -1.4), (7.0, 0.2, 3.6), "gum")
    for k in range(8):
        x = -4.0 + k * 1.14
        m.box("jaw", f"ltooth{k}", (x, -0.9 - (k % 2) * 0.5, -4.2), (0.5, 2.0 + (k % 2), 0.5), "tooth")
    m.part("illicium", "body", (0, -4.8, -3.4), (-0.95, 0, 0))
    m.box("illicium", "stalk", (0, 0, -3.2), (0.55, 0.55, 6.4), "stalk")
    m.part("esca", "illicium", (0, 0, -6.6))
    m.box("esca", "lure", (0, 0, 0), (1.8, 1.8, 1.8), "lure")
    m.box("esca", "lure_tip", (0, -1.3, 0), (0.4, 0.9, 0.4), "lure")
    m.part("tail", "body", (0, 0.2, 6.6))
    m.box("tail", "peduncle", (0, 0, 1.0), (3.0, 3.6, 2.2), "skin")
    m.cube("tail", "caudal", (0, -3.2, 1.8), (0, 6.4, 4.0), "fin")
    m.animate("p_jaw.pitch += bite * 0.85F + MathHelper.sin(t * 0.07F) * 0.05F;")
    m.animate("p_illicium.pitch += MathHelper.sin(t * 0.09F) * 0.12F;")
    m.animate("p_illicium.yaw = MathHelper.sin(t * 0.05F) * 0.22F;")
    m.animate("p_esca.pitch = MathHelper.sin(t * 0.13F) * 0.3F;")
    m.animate("p_tail.yaw = MathHelper.sin(t * 0.6F) * (0.15F + 0.45F * swim);")

    dark, mottle, belly = C("2a211f"), C("4a3a33"), C("3d302b")

    def paint(c):
        if c.mat == "eye":
            return eye_texel(c, C("5a6b5a"), catch=C("c8d8c8"))
        if c.mat == "tooth":
            return (*shade(C("e8e2cf"), grain(c, 0.05) * (1.05 if c.face == "top" else 0.95)), 255)
        if c.mat == "gum":
            return (*shade(C("5b1f26"), grain(c, 0.1)), 255)
        if c.mat == "stalk":
            return (*shade(C("3b2d27"), grain(c, 0.1)), 255)
        if c.mat == "lure":
            return (*shade(C("d9f5b8"), grain(c, 0.08)), 255)
        if c.mat == "fin":
            a = 220 if hash2(c.i, c.j, 7) > 0.1 else 120
            return (*shade(mix(C("2a211f"), C("5b4a40"), c.s), grain(c, 0.08)), a)
        col = mix(belly, dark, smooth(-1.0, 2.0, up(c)))
        n = noise3(c.P, 0.7, 41)
        if n > 0.62:
            col = mix(col, mottle, 0.7)
        k = grain(c, 0.12) * bevel(c) * edge_k(c, 0.88)
        # warty skin
        if hash2(c.i, c.j, 77) > 0.94:
            k *= 1.25
        # inside of the jaw is gum-coloured
        if c.cube["name"] == "jaw" and c.face == "top":
            return (*shade(C("4b1820"), grain(c, 0.1)), 255)
        return (*shade(col, k), 255)

    def glow(c):
        if c.mat == "lure":
            return (220, 255, 170, 255) if (c.i + c.j) % 3 else (255, 255, 220, 255)
        if c.mat == "eye" and abs(c.N[0]) > 0.5 and math.hypot(c.s - 0.5, c.t - 0.5) < 0.2:
            return (120, 200, 120, 130)
        return None

    build(m, [("anglerfish", paint, glow)])


# ================================================================ 4. gulper eel

def gulper_eel():
    m = Model("gulper_eel", "GulperEelModel", hitbox_h=0.6, seed=37)
    m.part("head", "root", (0, 0, -9))
    m.rounded("head", "skull", (0, -0.6, 1.2), (3.2, 2.8, 3.2), "skin", i=0.5)
    m.box("head", "eye_l", (-1.65, -1.2, -0.2), (0.25, 0.7, 0.7), "eye")
    m.box("head", "eye_r", (1.65, -1.2, -0.2), (0.25, 0.7, 0.7), "eye")
    m.box("head", "upper_jaw", (0, -0.6, -3.2), (5.4, 0.8, 7.4), "skin")
    m.part("jaw", "head", (0, 0.2, 1.8), (0.1, 0, 0))
    m.box("jaw", "lower_jaw", (0, 0.7, -3.6), (6.4, 0.6, 8.2), "skin")
    m.cube("jaw", "pouch_l", (-3.2, -0.1, -7.6), (0, 3.6, 8.0), "pouch")
    m.cube("jaw", "pouch_r", (3.2, -0.1, -7.6), (0, 3.6, 8.0), "pouch")
    m.box("jaw", "pouch_floor", (0, 3.3, -3.6), (6.2, 0.2, 7.6), "pouch")
    sizes = [2.6, 2.2, 1.8, 1.4, 1.0]
    prev = "head"
    for k, s in enumerate(sizes):
        n = m.part(f"seg{k + 1}", prev, (0, 0, 3.0 if k == 0 else 5.0))
        m.box(n, f"seg{k + 1}", (0, 0, 2.5), (s, s * 1.05, 5.1), "skin")
        m.cube(n, f"fin{k + 1}", (0, -s * 0.5 - 0.9, 0.2), (0, 0.9, 4.8), "fin")
        prev = n
    m.part("tip", prev, (0, 0, 5.0))
    m.box("tip", "tip", (0, 0, 2.0), (0.6, 0.6, 4.0), "tip")
    m.cube("tip", "tip_fin", (0, -1.0, 2.5), (0, 2.0, 2.5), "tipfin")
    m.animate("float amp = 0.5F + swim;")
    for k in range(5):
        m.animate(f"p_seg{k + 1}.yaw = MathHelper.sin(t * 0.32F - {0.8 * (k + 1):.2f}F) * {0.12 + 0.03 * k:.2f}F * amp;")
    m.animate("p_tip.yaw = MathHelper.sin(t * 0.32F - 4.8F) * 0.3F * amp;")
    m.animate("p_head.yaw = MathHelper.sin(t * 0.32F) * 0.05F * amp;")
    m.animate("p_jaw.pitch += bite * 1.05F + MathHelper.sin(t * 0.05F) * 0.06F;")

    def paint(c):
        if c.mat == "eye":
            return eye_texel(c, C("2b2040"), catch=C("9aa0c0"))
        if c.mat == "pouch":
            return (*shade(mix(C("1a1220"), C("3a2433"), c.t), grain(c, 0.08)), 235)
        if c.mat in ("fin",):
            return (*shade(C("201825"), grain(c, 0.06)), 160)
        if c.mat in ("tip", "tipfin"):
            return (*shade(C("e03a7a"), grain(c, 0.08)), 255 if c.mat == "tip" else 200)
        col = mix(C("120e16"), C("2a1f33"), smooth(-0.5, 1.2, up(c)) * 0.6 + 0.2)
        if hash2(c.i, c.j, 9) > 0.9:
            col = mix(col, C("4b3a5c"), 0.6)
        return (*shade(col, grain(c, 0.1) * bevel(c)), 255)

    def glow(c):
        if c.mat in ("tip", "tipfin"):
            return (255, 80, 160, 255)
        return None

    build(m, [("gulper_eel", paint, glow)])


# ================================================================ 5. giant isopod

def giant_isopod():
    m = Model("giant_isopod", "GiantIsopodModel", hitbox_h=0.6, seed=43)
    m.part("body", "root", (0, 0, 0))
    for k in range(7):
        w = 12.0 - abs(k - 3) * 0.9
        m.box("body", f"plate{k}", (0, -0.4 - (0.2 if k % 2 else 0.0), -8.4 + k * 2.8), (w, 4.6, 3.1), "shell")
    m.box("body", "belly", (0, 1.7, -0.2), (9.0, 1.2, 18.0), "under")
    m.box("body", "head", (0, 0.4, -10.8), (8.0, 3.8, 2.8), "shell")
    m.box("body", "eye_l", (-3.7, -0.3, -11.3), (0.6, 1.3, 1.8), "eye")
    m.box("body", "eye_r", (3.7, -0.3, -11.3), (0.6, 1.3, 1.8), "eye")
    m.part("tailfan", "body", (0, 0.2, 10.0))
    m.box("tailfan", "telson", (0, 0, 1.4), (7.0, 1.6, 3.0), "shell")
    m.box("tailfan", "uropod_l", (-4.2, 0.4, 1.6), (2.2, 0.8, 3.6), "shell")
    m.box("tailfan", "uropod_r", (4.2, 0.4, 1.6), (2.2, 0.8, 3.6), "shell")
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"ant_{side}", "body", (sx * 2.4, 0.9, -12.2), (-0.15, sx * -0.55, 0))
        m.box(n, f"ant_{side}", (0, 0, -3.6), (0.45, 0.45, 7.2), "leg")
        n = m.part(f"ant2_{side}", "body", (sx * 1.2, 1.4, -12.2), (0.1, sx * -0.3, 0))
        m.box(n, f"ant2_{side}", (0, 0, -1.4), (0.3, 0.3, 2.8), "leg")
        for k in range(7):
            n = m.part(f"leg{side}{k}", "body", (sx * 4.3, 1.9, -7.6 + k * 2.5), (0, 0, sx * -0.55))
            m.box(n, f"leg{side}{k}", (0, 1.6, 0), (0.8, 3.2, 0.8), "leg")
    for k in range(7):
        m.animate(f"p_legl{k}.pitch = MathHelper.sin(walk * 0.9F + {k * 0.9:.2f}F) * 0.55F * walkAmt;")
        m.animate(f"p_legr{k}.pitch = MathHelper.sin(walk * 0.9F + {k * 0.9 + PI:.2f}F) * 0.55F * walkAmt;")
    m.animate("p_ant_l.yaw += MathHelper.sin(t * 0.1F) * 0.15F; p_ant_r.yaw -= MathHelper.sin(t * 0.1F + 1.0F) * 0.15F;")
    m.animate("p_ant_l.pitch += MathHelper.sin(t * 0.07F) * 0.1F; p_ant_r.pitch += MathHelper.sin(t * 0.08F + 2.0F) * 0.1F;")
    m.animate("p_tailfan.pitch = MathHelper.sin(t * 0.05F) * 0.05F;")

    shell, edge, dark = C("b6a7c3"), C("dbb4c4"), C("6e5f7c")

    def paint(c):
        if c.mat == "eye":
            k = 0.7 + 0.5 * ((c.i + c.j) % 2)
            return (*shade(C("2c2c3a"), k), 255)
        if c.mat == "leg":
            return (*shade(C("d8c2c9"), grain(c, 0.08) * bevel(c)), 255)
        if c.mat == "under":
            return (*shade(C("e0ccd0"), grain(c, 0.06)), 255)
        col = shell
        if c.face in ("north", "south"):
            col = mix(col, dark, 0.45)         # segment seams
        if side_x(c):
            col = mix(col, edge, 0.5)
        if c.face == "top" and (c.t < 0.18):
            col = mix(col, dark, 0.35)
        col = mix(col, C("cfc0dc"), noise3(c.P, 0.6, 5) * 0.4)
        return (*shade(col, grain(c, 0.07) * bevel(c) * edge_k(c, 0.9)), 255)

    build(m, [("giant_isopod", paint, None)])


# ================================================================ 6. dumbo octopus

def dumbo_octopus():
    m = Model("dumbo_octopus", "DumboOctopusModel", hitbox_h=0.8, seed=53)
    m.part("mantle", "root", (0, -1.0, 0))
    m.rounded("mantle", "mantle", (0, -2.2, 0.4), (7.0, 8.4, 7.4), "skin", i=1.4)
    m.box("mantle", "eye_l", (-3.55, 0.2, -1.6), (0.4, 1.8, 1.8), "eye")
    m.box("mantle", "eye_r", (3.55, 0.2, -1.6), (0.4, 1.8, 1.8), "eye")
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"ear_{side}", "mantle", (sx * 3.4, -4.8, 0.4))
        m.cube(n, f"ear_{side}", ((-4.2 if sx < 0 else 0.0), 0, -1.7), (4.2, 0, 3.4), "fin")
    m.part("skirt", "mantle", (0, 2.6, 0.2))
    m.rounded("skirt", "web", (0, 1.6, 0), (9.0, 3.2, 9.0), "web", i=0.8)
    for k in range(8):
        a = k * PI / 4 + PI / 8
        n = m.part(f"arm{k}", "skirt", (math.cos(a) * 3.6, 2.6, math.sin(a) * 3.6), (0.5, PI / 2 - a, 0))
        m.box(n, f"arm{k}", (0, 2.2, 0), (1.3, 4.4, 1.3), "arm")
    m.animate("float flap = MathHelper.sin(t * 0.22F) * (0.35F + 0.3F * swim);")
    m.animate("p_ear_l.roll = flap; p_ear_r.roll = -flap;")
    m.animate("float pulse = MathHelper.sin(t * 0.11F);")
    m.animate("p_skirt.xScale = 1.0F + pulse * 0.08F; p_skirt.zScale = 1.0F + pulse * 0.08F;")
    for k in range(8):
        m.animate(f"p_arm{k}.pitch += pulse * 0.18F + MathHelper.sin(t * 0.09F + {k}F) * 0.06F;")
    m.animate("p_mantle.pitch = MathHelper.sin(t * 0.05F) * 0.06F;")

    base, light = C("f09a83"), C("ffd2c2")

    def paint(c):
        if c.mat == "eye":
            return eye_texel(c, C("1b1012"), pupil=C("050304"), catch=C("ffffff"))
        if c.mat == "fin":
            return (*shade(mix(light, base, c.s), grain(c, 0.05)), 215)
        if c.mat == "arm":
            if c.N[1] > 0.5 or hash2(c.i, c.j, 3) > 0.85:
                return (*shade(C("ffe7dc"), grain(c, 0.05)), 255)
            return (*shade(mix(base, light, 0.3), grain(c, 0.08) * bevel(c)), 255)
        col = mix(base, light, smooth(0.0, -3.0, up(c)))
        if noise3(c.P, 0.9, 19) > 0.66:
            col = mix(col, (255, 240, 235), 0.6)       # pale freckles
        a = 255 if c.mat == "skin" else 235
        return (*shade(col, grain(c, 0.06) * bevel(c) * edge_k(c, 0.92)), a)

    build(m, [("dumbo_octopus", paint, None)])


# ================================================================ 7. vampire squid

def vampire_squid():
    m = Model("vampire_squid", "VampireSquidModel", hitbox_h=1.0, seed=59)
    m.part("mantle", "root", (0, -2.0, 0))
    m.rounded("mantle", "mantle", (0, -3.4, 0), (6.0, 9.0, 6.0), "skin", i=1.2)
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"fin_{side}", "mantle", (sx * 2.9, -6.4, 0))
        m.cube(n, f"fin_{side}", ((-3.2 if sx < 0 else 0.0), 0, -1.6), (3.2, 0, 3.2), "fin")
    m.part("head", "root", (0, 2.4, 0))
    m.rounded("head", "head", (0, 0.2, 0), (6.6, 3.4, 6.6), "skin", i=0.8)
    m.box("head", "eye_l", (-3.35, -0.2, -1.4), (0.3, 2.0, 2.0), "eye")
    m.box("head", "eye_r", (3.35, -0.2, -1.4), (0.3, 2.0, 2.0), "eye")
    for k in range(8):
        a = k * PI / 4
        n = m.part(f"arm{k}", "head", (math.cos(a) * 2.4, 1.8, math.sin(a) * 2.4), (0.35, PI / 2 - a, 0))
        m.box(n, f"arm{k}", (0, 3.4, 0), (1.2, 6.8, 1.2), "arm")
        m.cube(n, f"web{k}", (-1.6, 0.4, 0.62), (3.2, 5.8, 0), "web")
        n2 = m.part(f"arm{k}b", n, (0, 6.8, 0))
        m.box(n2, f"arm{k}b", (0, 1.4, 0), (0.8, 2.8, 0.8), "armtip")
    m.animate("float pulse = MathHelper.sin(t * 0.13F);")
    m.animate("p_fin_l.roll = MathHelper.sin(t * 0.2F) * 0.45F; p_fin_r.roll = -MathHelper.sin(t * 0.2F) * 0.45F;")
    for k in range(8):
        m.animate(f"p_arm{k}.pitch += pulse * 0.25F + special * 1.6F;")
        m.animate(f"p_arm{k}b.pitch = MathHelper.sin(t * 0.1F + {k}F) * 0.2F + special * 0.9F;")

    def paint(c):
        if c.mat == "eye":
            return eye_texel(c, C("1f63c9"), pupil=C("0a1430"), catch=C("d8f0ff"))
        if c.mat == "fin":
            return (*shade(C("6a1426"), grain(c, 0.06)), 215)
        if c.mat == "web":
            if c.t > 0.8 and hash2(c.i, c.j, 3) > 0.5:
                return None
            return (*shade(mix(C("2a0710"), C("5c0f20"), c.t), grain(c, 0.06)), 215)
        if c.mat in ("arm", "armtip"):
            col = C("3b0914") if c.mat == "arm" else C("120206")
            if c.N[1] > 0.5 or (abs(c.N[0]) < 0.5 and c.N[2] > 0.5):
                col = C("1a0306")
            return (*shade(col, grain(c, 0.08) * bevel(c)), 255)
        col = mix(C("2a0610"), C("6b1527"), smooth(-2.0, 2.0, -up(c)))
        if hash2(c.i, c.j, 13) > 0.92:
            col = mix(col, C("8a2b3d"), 0.5)
        return (*shade(col, grain(c, 0.08) * bevel(c) * edge_k(c, 0.9)), 255)

    def glow(c):
        if c.mat == "eye" and abs(c.N[0]) > 0.5 and math.hypot(c.s - 0.5, c.t - 0.5) < 0.48:
            return (110, 200, 255, 230)
        if c.mat == "armtip" and c.t > 0.5:
            return (90, 170, 255, 255)
        if c.mat == "skin" and c.cube["name"].startswith("mantle") and hash2(c.i, c.j, 29) > 0.95:
            return (90, 170, 255, 200)
        return None

    build(m, [("vampire_squid", paint, glow)])


# ================================================================ 8. manta ray

def manta_ray():
    m = Model("manta_ray", "MantaRayModel", hitbox_h=0.6, scale=1.6, seed=61)
    m.part("body", "root", (0, 0, 0))
    m.rounded("body", "disc", (0, 0, 0.5), (10.0, 2.6, 14.0), "body", i=0.6)
    m.box("body", "mouth", (0, 0.4, -6.7), (5.0, 1.4, 0.8), "mouth")
    m.box("body", "eye_l", (-4.9, -0.3, -4.0), (0.3, 0.9, 0.9), "eye")
    m.box("body", "eye_r", (4.9, -0.3, -4.0), (0.3, 0.9, 0.9), "eye")
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"horn_{side}", "body", (sx * 2.9, 0.4, -6.4), (0.35, 0, 0))
        m.box(n, f"horn_{side}", (0, 0, -1.8), (1.2, 0.8, 3.6), "body")
        n = m.part(f"wing_{side}", "body", (sx * 4.8, 0, 0.0))
        m.box(n, f"wing_{side}", (sx * 4.6, 0, 0.6), (9.2, 1.4, 11.0), "wing")
        n2 = m.part(f"wing2_{side}", n, (sx * 9.0, 0, 1.4))
        m.box(n2, f"wing2_{side}", (sx * 4.2, 0, 1.4), (8.4, 0.8, 6.6), "wing")
        m.box(n2, f"wingtip_{side}", (sx * 9.4, 0, 3.0), (2.2, 0.6, 2.6), "wing")
    m.part("tail", "body", (0, 0, 7.4))
    m.box("tail", "tail", (0, 0, 6.5), (0.6, 0.6, 13.0), "body")
    m.box("tail", "pelvic", (0, 0.4, 0.8), (4.0, 0.6, 2.4), "body")
    m.animate("float flap = MathHelper.sin(t * 0.09F) * (0.3F + 0.25F * swim);")
    m.animate("p_wing_l.roll = -flap; p_wing_r.roll = flap;")
    m.animate("float flap2 = MathHelper.sin(t * 0.09F - 0.8F) * (0.35F + 0.25F * swim);")
    m.animate("p_wing2_l.roll = -flap2; p_wing2_r.roll = flap2;")
    m.animate("p_tail.yaw = MathHelper.sin(t * 0.07F) * 0.12F; p_tail.pitch = MathHelper.sin(t * 0.09F - 1.6F) * 0.05F;")
    m.animate("p_body.pitch = MathHelper.sin(t * 0.09F + 1.6F) * 0.03F;")

    top, belly, patch = C("15181c"), C("e9eef1"), C("cfd6da")

    def paint(c):
        if c.mat == "eye":
            return (*C("0b0b0d"), 255)
        if c.mat == "mouth":
            return (*shade(C("2a2a30"), grain(c, 0.06)), 255)
        P = c.P
        if c.N[1] > 0.5:                                 # underside
            col = belly
            if noise3(P, 0.35, 7) > 0.7:
                col = mix(col, C("5b636a"), 0.8)          # belly spots
            return (*shade(col, grain(c, 0.04)), 255)
        col = top
        # white shoulder chevrons on the back, near the front of the wings
        if c.N[1] < -0.5 and -5.0 < P[2] < 1.5 and 4.0 < abs(P[0]) < 11.0:
            if abs((abs(P[0]) - 4.0) * 0.55 - (P[2] + 5.0)) < 2.6:
                col = patch
        if side_x(c) or c.face in ("north", "south"):
            col = mix(top, belly, 0.35)
        return (*shade(col, grain(c, 0.05) * edge_k(c, 0.92)), 255)

    build(m, [("manta_ray", paint, None)])


# ================================================================ 9 + 11. sharks (abyssal shark + megalodon)

def shark(name, java, hitbox_h, scale, L, seed, outs_spec):
    """L = rough length factor; same anatomy at two sizes."""
    m = Model(name, java, hitbox_h=hitbox_h, scale=scale, seed=seed)
    f = L
    m.part("body", "root", (0, 0, -2 * f))
    m.rounded("body", "torso", (0, 0, 0), (7 * f, 7.6 * f, 12 * f), "skin", i=1.6 * f)
    m.rounded("body", "head", (0, 0.4 * f, -8.4 * f), (5.8 * f, 5.8 * f, 6 * f), "skin", i=1.2 * f)
    m.box("body", "snout", (0, 0.2 * f, -12.2 * f), (4.0 * f, 3.8 * f, 2.4 * f), "skin")
    m.box("body", "snout_tip", (0, 0.5 * f, -14.0 * f), (2.4 * f, 2.4 * f, 1.4 * f), "skin")
    m.box("body", "eye_l", (-2.95 * f, -0.6 * f, -9.6 * f), (0.3 * f, 0.9 * f, 1.2 * f), "eye")
    m.box("body", "eye_r", (2.95 * f, -0.6 * f, -9.6 * f), (0.3 * f, 0.9 * f, 1.2 * f), "eye")
    m.box("body", "palate", (0, 3.0 * f, -8.6 * f), (4.6 * f, 0.4 * f, 5.0 * f), "mouth")
    for k in range(7):
        x = (-1.9 + k * 0.63) * f
        m.box("body", f"utooth{k}", (x, 3.5 * f, -11.0 * f), (0.35 * f, 1.0 * f, 0.35 * f), "tooth")
    for side, sx in (("l", -1), ("r", 1)):
        m.box("body", f"utooth_side_{side}", (sx * 2.25 * f, 3.5 * f, -8.6 * f), (0.3 * f, 0.9 * f, 4.4 * f), "tooth")
        n = m.part(f"pect_{side}", "body", (sx * 3.4 * f, 2.8 * f, -3.2 * f), (0.0, sx * 0.45, sx * -0.55))
        m.cube(n, f"pect_{side}", ((-6.2 * f) if sx < 0 else 0.0, 0, -1.0 * f), (6.2 * f, 0, 4.2 * f), "fin")
    n = m.part("dorsal", "body", (0, -3.6 * f, -1.0 * f), (-0.35, 0, 0))
    m.cube(n, "dorsal", (0, -5.2 * f, -1.0 * f), (0, 5.2 * f, 5.4 * f), "dorsalfin")
    m.part("jaw", "body", (0, 3.0 * f, -6.4 * f), (0.05, 0, 0))
    m.box("jaw", "jaw", (0, 0.8 * f, -3.0 * f), (5.0 * f, 1.6 * f, 5.6 * f), "skin")
    m.box("jaw", "tongue", (0, -0.05 * f, -2.6 * f), (4.2 * f, 0.2 * f, 4.2 * f), "mouth")
    for k in range(7):
        x = (-1.9 + k * 0.63) * f
        m.box("jaw", f"ltooth{k}", (x, -0.4 * f, -5.6 * f), (0.35 * f, 1.0 * f, 0.35 * f), "tooth")
    m.part("tail1", "body", (0, -0.2 * f, 6.0 * f))
    m.rounded("tail1", "tail1", (0, 0, 4.0 * f), (5.2 * f, 5.6 * f, 8.4 * f), "skin", i=1.0 * f)
    m.cube("tail1", "dorsal2", (0, -4.2 * f, 4.4 * f), (0, 1.6 * f, 2.4 * f), "dorsalfin")
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"pelvic_{side}", "tail1", (sx * 2.2 * f, 2.6 * f, 2.2 * f), (0, sx * 0.4, sx * -0.6))
        m.cube(n, f"pelvic_{side}", ((-2.6 * f) if sx < 0 else 0.0, 0, 0), (2.6 * f, 0, 2.4 * f), "fin")
    m.part("tail2", "tail1", (0, -0.3 * f, 8.0 * f))
    m.rounded("tail2", "tail2", (0, 0, 3.4 * f), (3.2 * f, 3.6 * f, 7.0 * f), "skin", i=0.6 * f)
    m.cube("tail2", "anal", (0, 1.8 * f, 1.6 * f), (0, 1.6 * f, 2.2 * f), "fin")
    m.part("caudal", "tail2", (0, -0.3 * f, 6.8 * f))
    n = m.part("lobe_up", "caudal", (0, 0, 0), (-0.62, 0, 0))
    m.cube(n, "lobe_up", (0, -9.6 * f, -0.6 * f), (0, 9.6 * f, 4.4 * f), "caudalfin")
    n = m.part("lobe_dn", "caudal", (0, 0, 0), (0.62, 0, 0))
    m.cube(n, "lobe_dn", (0, 0, -0.4 * f), (0, 6.6 * f, 3.4 * f), "caudalfin")
    m.box("caudal", "keel", (0, 0, 0.6 * f), (1.8 * f, 2.0 * f, 2.2 * f), "skin")
    m.animate("float amp = 0.55F + swim * 0.9F + special * 0.6F;")
    m.animate("float sp = 0.24F + swim * 0.12F + special * 0.2F;")
    m.animate("p_body.yaw = MathHelper.sin(t * sp + 0.9F) * 0.05F * amp;")
    m.animate("p_tail1.yaw = MathHelper.sin(t * sp) * 0.14F * amp;")
    m.animate("p_tail2.yaw = MathHelper.sin(t * sp - 0.8F) * 0.24F * amp;")
    m.animate("p_caudal.yaw = MathHelper.sin(t * sp - 1.6F) * 0.32F * amp;")
    m.animate("p_jaw.pitch += bite * 0.75F;")
    m.animate("p_pect_l.roll += MathHelper.sin(t * 0.05F) * 0.05F; p_pect_r.roll -= MathHelper.sin(t * 0.05F) * 0.05F;")

    outs = []
    for tex_name, top, belly, line, scars, eye_glow in outs_spec:
        def paint(c, top=top, belly=belly, line=line, scars=scars):
            if c.mat == "eye":
                return eye_texel(c, C("202426"), pupil=C("050505"), catch=C("c0c8cc"))
            if c.mat == "tooth":
                return (*shade(C("f1eee2"), grain(c, 0.05)), 255)
            if c.mat == "mouth":
                return (*shade(C("6b2a30"), grain(c, 0.1)), 255)
            if c.mat in ("fin", "dorsalfin", "caudalfin"):
                tip = smooth(0.6, 1.0, max(c.s, c.t))
                col = mix(top, mix(top, (10, 12, 14), 0.5), tip)
                if c.mat == "fin" and c.N[1] > 0.5:
                    col = mix(belly, top, 0.3)
                return (*shade(col, grain(c, 0.05)), 255)
            P = c.P
            h = -P[1] / f
            # crisp countershading line that rises toward the tail
            ln = line + 0.12 * (P[2] / f)
            col = mix(belly, top, smooth(ln - 0.5, ln + 0.5, h))
            if c.N[1] > 0.6:
                col = belly
            # gill slits
            if side_x(c) and -7.4 * f < P[2] < -5.4 * f and -1.0 * f < P[1] < 2.6 * f:
                if int((P[2] / f + 7.4) * 2.6) % 2 == 0:
                    col = mix(col, (25, 28, 32), 0.75)
            if scars and side_x(c):
                n = vnoise(P[2] * 0.35 / f + P[1] * 0.9 / f, P[0] * 0.1, 91)
                if 0.48 < n < 0.52:
                    col = mix(col, C("c9c3bd"), 0.8)
            k = grain(c, 0.06) * bevel(c) * edge_k(c, 0.93)
            return (*shade(col, k), 255)

        def glow(c, eye_glow=eye_glow):
            if eye_glow is None:
                return None
            if c.mat == "eye" and abs(c.N[0]) > 0.5 and math.hypot(c.s - 0.5, c.t - 0.5) < 0.45:
                return (*eye_glow, 255)
            return None
        outs.append((tex_name, paint, glow if eye_glow else None))
    build(m, outs)


def abyssal_shark():
    shark("abyssal_shark", "AbyssalSharkModel", hitbox_h=0.9, scale=1.0, L=1.0, seed=67, outs_spec=[
        ("abyssal_shark", C("2b3541"), C("a19fa8"), 0.2, True, (150, 255, 110)),
    ])


def megalodon():
    shark("megalodon", "MegalodonModel", hitbox_h=2.4, scale=2.6, L=1.85, seed=71, outs_spec=[
        ("megalodon", C("4b5866"), C("e1e5e8"), 0.0, True, None),
        ("megalodon_alpha", C("262c33"), C("b9bcbf"), 0.1, True, (255, 60, 40)),
    ])


# ================================================================ 10. hadal snailfish

def snailfish():
    m = Model("snailfish", "SnailfishModel", hitbox_h=0.35, layer="translucent", seed=73)
    m.part("body", "root", (0, 0, -1.0))
    m.rounded("body", "head", (0, 0, -1.4), (3.4, 3.2, 3.4), "skin", i=0.6)
    m.box("body", "eye_l", (-1.72, -0.6, -2.2), (0.2, 0.7, 0.7), "eye")
    m.box("body", "eye_r", (1.72, -0.6, -2.2), (0.2, 0.7, 0.7), "eye")
    m.part("mid", "body", (0, 0, 0.4))
    m.box("mid", "mid", (0, 0, 1.4), (2.4, 2.4, 2.8), "skin")
    m.cube("mid", "dfin", (0, -2.2, 0.0), (0, 1.0, 3.0), "fin")
    m.cube("mid", "afin", (0, 1.2, 0.0), (0, 1.0, 3.0), "fin")
    m.part("tail", "mid", (0, 0, 2.8))
    m.box("tail", "tail", (0, 0, 1.6), (1.4, 1.6, 3.2), "skin")
    m.cube("tail", "tfin", (0, -1.6, 0.0), (0, 3.2, 4.2), "fin")
    m.animate("p_mid.yaw = MathHelper.sin(t * 0.5F) * (0.12F + 0.3F * swim);")
    m.animate("p_tail.yaw = MathHelper.sin(t * 0.5F - 0.9F) * (0.2F + 0.45F * swim);")

    def paint(c):
        if c.mat == "eye":
            return (*C("101018"), 255)
        if c.mat == "fin":
            return (*shade(C("f5c6d6"), grain(c, 0.05)), 140)
        col = mix(C("f7d0dc"), C("e7a1b8"), smooth(-1.0, 1.0, up(c)))
        # see-through skin: darker organ shadow inside the head
        if math.hypot(c.P[0], c.P[1] - 0.4) < 1.0 and c.P[2] < -0.2:
            col = mix(col, C("c06080"), 0.4)
        return (*shade(col, grain(c, 0.05)), 190)

    build(m, [("snailfish", paint, None)])


# ================================================================ 12. kraken

def kraken():
    m = Model("kraken", "KrakenModel", hitbox_h=4.0, scale=2.3, seed=79)
    m.part("mantle", "root", (0, -5.0, 1.0), (0.25, 0, 0))
    m.rounded("mantle", "mantle", (0, -9.0, 0), (14.0, 18.0, 14.0), "skin", i=2.6)
    m.rounded("mantle", "mantle_tip", (0, -20.0, 0), (9.0, 6.0, 9.0), "skin", i=1.6)
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"fin_{side}", "mantle", (sx * 4.5, -20.0, 0))
        m.cube(n, f"fin_{side}", ((-8.0 if sx < 0 else 0.0), 0, -4.5), (8.0, 0, 9.0), "fin")
    m.part("head", "root", (0, 0, 0))
    m.rounded("head", "head", (0, 1.0, 0), (13.0, 7.0, 13.0), "skin", i=1.6)
    m.box("head", "eye_l", (-6.6, 0.6, -2.0), (0.6, 4.0, 4.0), "eye")
    m.box("head", "eye_r", (6.6, 0.6, -2.0), (0.6, 4.0, 4.0), "eye")
    m.box("head", "beak", (0, 5.0, 0), (3.0, 2.0, 3.0), "beak")
    widths = [2.8, 2.3, 1.8, 1.3]
    for k in range(8):
        a = k * PI / 4 + PI / 8
        n = m.part(f"arm{k}_0", "head", (math.cos(a) * 4.6, 4.4, math.sin(a) * 4.6), (0.42, PI / 2 - a, 0))
        prev = n
        for s, w in enumerate(widths):
            if s > 0:
                prev = m.part(f"arm{k}_{s}", prev, (0, 9.8, 0))
            m.box(prev, f"arm{k}_{s}", (0, 5.0, 0), (w, 10.0, w), "arm")
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"tent_{side}_0", "head", (sx * 2.4, 4.6, -3.0), (0.25, 0, sx * -0.1))
        prev = n
        for s, w in enumerate([1.9, 1.6, 1.3, 1.0]):
            if s > 0:
                prev = m.part(f"tent_{side}_{s}", prev, (0, 13.8, 0))
            m.box(prev, f"tent_{side}_{s}", (0, 7.0, 0), (w, 14.0, w), "arm")
        m.box(prev, f"club_{side}", (0, 15.5, 0), (3.2, 5.0, 1.6), "club")
    # motion: arms ripple, trail back when swimming, curl in to slam (special), tentacles lash (bite)
    for k in range(8):
        a = k * PI / 4 + PI / 8
        for s in range(4):
            amp = 0.10 + 0.06 * s
            m.animate(f"p_arm{k}_{s}.pitch += MathHelper.sin(t * 0.07F + {k * 0.8 + s * 0.7:.2f}F) * {amp:.2f}F * awake"
                      f" + swim * {0.18 if s == 0 else 0.06:.2f}F - special * {0.55 if s == 0 else 0.35:.2f}F + sleep * {0.25 if s == 0 else 0.1:.2f}F;")
    for side, sgn in (("l", -1), ("r", 1)):
        m.animate(f"p_tent_{side}_0.pitch += -bite * 1.5F + MathHelper.sin(t * 0.06F + {1.0 if sgn > 0 else 2.5}F) * 0.15F;")
        for s in range(1, 4):
            m.animate(f"p_tent_{side}_{s}.pitch += MathHelper.sin(t * 0.06F + {s * 0.9:.1f}F) * 0.12F * (1.0F - bite) - bite * 0.12F;")
    m.animate("float pulse = MathHelper.sin(t * 0.08F) * awake;")
    m.animate("p_mantle.xScale = 1.0F + pulse * 0.04F; p_mantle.zScale = 1.0F + pulse * 0.04F;")
    m.animate("p_mantle.pitch += swim * 0.35F;")
    m.animate("p_fin_l.roll = MathHelper.sin(t * 0.1F) * 0.25F * awake; p_fin_r.roll = -MathHelper.sin(t * 0.1F) * 0.25F * awake;")

    def make(top, low, spot, sucker, eye_col, glow_eye, glow_spot):
        def paint(c):
            if c.mat == "eye":
                return eye_texel(c, eye_col, pupil=C("080404"), catch=C("fff4d0"))
            if c.mat == "beak":
                return (*shade(C("2a2420"), grain(c, 0.1)), 255)
            if c.mat == "fin":
                return (*shade(mix(top, low, c.s), grain(c, 0.06)), 235)
            P = c.P
            if c.mat in ("arm", "club"):
                # suckers on the inner side of each arm
                r = math.hypot(P[0], P[2])
                inward = (c.N[0] * P[0] + c.N[2] * P[2]) < -0.2 * r if r > 0.1 else False
                if inward or c.mat == "club" and c.N[2] < -0.5:
                    if (c.i % 2 == 0) and (c.j % 2 == 0):
                        return (*shade(sucker, grain(c, 0.05)), 255)
                    return (*shade(mix(sucker, low, 0.5), grain(c, 0.06)), 255)
                col = mix(top, low, smooth(0, 40, P[1]))
                if noise3(P, 0.25, 17) > 0.64:
                    col = mix(col, spot, 0.7)
                return (*shade(col, grain(c, 0.08) * bevel(c)), 255)
            col = mix(low, top, smooth(-2, -14, P[1]))
            if noise3(P, 0.3, 23) > 0.6:
                col = mix(col, spot, 0.65)
            return (*shade(col, grain(c, 0.08) * bevel(c) * edge_k(c, 0.92)), 255)

        def glow(c):
            if c.mat == "eye" and abs(c.N[0]) > 0.5 and math.hypot(c.s - 0.5, c.t - 0.5) < 0.42:
                return (*glow_eye, 255)
            if glow_spot is not None and c.mat in ("skin", "arm") and noise3(c.P, 0.3, 23) > 0.68:
                return (*glow_spot, 200)
            return None
        return paint, glow

    p1, g1 = make(C("7a1426"), C("4a1030"), C("a52b3c"), C("e8c8c0"), C("e8b13a"), (255, 210, 90), None)
    p2, g2 = make(C("2a0d3a"), C("120618"), C("43205a"), C("b9a0c8"), C("38d8ff"), (120, 240, 255), (80, 220, 255))
    build(m, [("kraken", p1, g1), ("kraken_matriarch", p2, g2)])


# ================================================================ 13. leviathan (head, segment, tail)

def leviathan_parts():
    pals = {
        "leviathan": dict(top=C("0d2a2e"), belly=C("3d6b66"), spine=C("08181b"), glow=(70, 245, 255), eye=C("38f0ff")),
        "elder_leviathan": dict(top=C("140b1f"), belly=C("3e2d4a"), spine=C("08040c"), glow=(255, 200, 80), eye=C("ffcf4a")),
    }

    def scale_paint(pal):
        def paint(c):
            if c.mat == "eye":
                return eye_texel(c, pal["eye"], pupil=C("041013"), catch=C("e0ffff"))
            if c.mat == "tooth":
                return (*shade(C("e9e4d4"), grain(c, 0.05)), 255)
            if c.mat == "mouth":
                return (*shade(C("3a1018"), grain(c, 0.1)), 255)
            if c.mat == "horn":
                return (*shade(mix(C("d7cdb8"), C("6d6252"), c.t if c.face not in ("north", "south") else 0.5), grain(c, 0.07)), 255)
            if c.mat in ("fin", "spine", "fluke"):
                col = pal["spine"] if c.mat == "spine" else mix(pal["top"], pal["belly"], 0.25)
                if c.mat == "fin" and hash2(c.i, c.j, 4) > 0.9 and max(c.s, c.t) > 0.8:
                    return None
                return (*shade(col, grain(c, 0.06)), 245)
            P = c.P
            col = mix(pal["belly"], pal["top"], smooth(-1.0, 3.0, -P[1]))
            if c.N[1] > 0.6:
                col = pal["belly"]
            # overlapping scales
            if (c.i // 2 + (c.j // 2) % 2) % 2 == 0:
                col = shade(col, 1.08)
            k = grain(c, 0.07) * bevel(c) * edge_k(c, 0.9)
            return (*shade(col, k), 255)
        return paint

    def stripe_glow(pal, head=False):
        def glow(c):
            if c.mat == "eye" and abs(c.N[0]) > 0.5 and math.hypot(c.s - 0.5, c.t - 0.5) < 0.45:
                return (*pal["glow"], 255)
            if c.mat in ("skin",) and side_x(c):
                # a glowing line along each flank + dotted lights
                if abs(c.P[1] - 1.0) < 0.7:
                    return (*pal["glow"], 230)
                if abs(c.P[1] + 1.6) < 0.5 and (c.i % 3 == 0):
                    return (*pal["glow"], 200)
            if c.mat == "fin" and max(c.s, c.t) > 0.85:
                return (*pal["glow"], 180)
            return None
        return glow

    # ---- head
    m = Model("leviathan", "LeviathanHeadModel", hitbox_h=3.0, scale=2.2, seed=83)
    m.part("head", "root", (0, 0, 0))
    m.rounded("head", "skull", (0, -0.6, -1.0), (11.0, 9.0, 15.0), "skin", i=1.8)
    m.rounded("head", "snout", (0, 0.6, -11.5), (8.6, 5.6, 8.0), "skin", i=1.2)
    m.box("head", "brow_l", (-4.2, -4.4, -6.6), (3.0, 1.6, 7.0), "skin")
    m.box("head", "brow_r", (4.2, -4.4, -6.6), (3.0, 1.6, 7.0), "skin")
    m.box("head", "eye_l", (-5.6, -2.0, -6.6), (0.6, 2.0, 3.0), "eye")
    m.box("head", "eye_r", (5.6, -2.0, -6.6), (0.6, 2.0, 3.0), "eye")
    m.box("head", "palate", (0, 3.6, -9.0), (7.4, 0.4, 9.0), "mouth")
    for k in range(6):
        for side, sx in (("l", -1), ("r", 1)):
            m.box("head", f"ut_{side}{k}", (sx * 3.6, 4.4, -14.2 + k * 1.6), (0.5, 1.8, 0.5), "tooth")
    m.box("head", "neck", (0, 0, 8.0), (10.0, 8.6, 4.0), "skin")
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"horn_{side}", "head", (sx * 3.8, -4.4, 0.0), (-0.55, sx * -0.25, 0))
        m.box(n, f"horn_{side}", (0, 0, 5.0), (2.2, 2.2, 10.0), "horn")
        n2 = m.part(f"horn2_{side}", n, (0, 0, 10.0), (0.35, 0, 0))
        m.box(n2, f"horn2_{side}", (0, 0, 2.5), (1.4, 1.4, 5.0), "horn")
        n = m.part(f"frill_{side}", "head", (sx * 5.4, 0.0, 3.0), (0, sx * 0.35, 0))
        m.cube(n, f"frill_{side}", (0, -5.0, 0), (0, 10.0, 8.0), "fin")
    m.cube("head", "crest", (0, -9.5, -3.0), (0, 5.0, 12.0), "spine")
    m.part("jaw", "head", (0, 3.6, -3.0), (0.06, 0, 0))
    m.box("jaw", "jaw", (0, 1.4, -6.0), (8.6, 2.8, 13.0), "skin")
    m.box("jaw", "tongue", (0, 0.0, -5.0), (6.8, 0.2, 10.0), "mouth")
    for k in range(6):
        for side, sx in (("l", -1), ("r", 1)):
            m.box("jaw", f"lt_{side}{k}", (sx * 3.6, -0.9, -11.6 + k * 1.6), (0.5, 1.8, 0.5), "tooth")
    m.animate("p_jaw.pitch += bite * 0.75F + special * 0.55F + MathHelper.sin(t * 0.04F) * 0.03F * awake;")
    m.animate("p_frill_l.yaw -= special * 0.6F + MathHelper.sin(t * 0.1F) * 0.08F; p_frill_r.yaw += special * 0.6F + MathHelper.sin(t * 0.1F) * 0.08F;")
    m.animate("p_head.pitch = -special * 0.25F + sleep * 0.15F;")
    outs = []
    for pname, pal in pals.items():
        outs.append((pname, scale_paint(pal), stripe_glow(pal, True)))
    build(m, outs)

    # ---- body segment (drawn many times along the body path)
    m = Model("leviathan_segment", "LeviathanSegmentModel", hitbox_h=3.0, scale=2.2, seed=89)
    m.part("seg", "root", (0, 0, 0))
    m.rounded("seg", "body", (0, 0, 0), (10.4, 9.4, 16.4), "skin", i=1.8)
    m.cube("seg", "spines", (0, -10.0, -7.0), (0, 5.4, 14.0), "spine")
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"fin_{side}", "seg", (sx * 5.0, 2.0, -3.0), (0, sx * 0.5, sx * -0.4))
        m.cube(n, f"fin_{side}", ((-6.0 if sx < 0 else 0.0), 0, 0), (6.0, 0, 6.0), "fin")
    m.animate("p_fin_l.roll += MathHelper.sin(t * 0.15F) * 0.2F * awake; p_fin_r.roll -= MathHelper.sin(t * 0.15F) * 0.2F * awake;")
    outs = []
    for pname, pal in pals.items():
        outs.append((pname + "_segment", scale_paint(pal), stripe_glow(pal)))
    build(m, outs)

    # ---- tail
    m = Model("leviathan_tail", "LeviathanTailModel", hitbox_h=3.0, scale=2.2, seed=97)
    m.part("tail", "root", (0, 0, 0))
    m.rounded("tail", "body", (0, 0, 0), (7.4, 6.6, 14.0), "skin", i=1.2)
    m.cube("tail", "spines", (0, -7.6, -6.0), (0, 4.2, 12.0), "spine")
    m.part("fluke", "tail", (0, 0, 7.0))
    m.box("fluke", "fluke_core", (0, 0, 3.0), (4.0, 3.0, 6.0), "skin")
    m.cube("fluke", "fluke", (-9.0, 0, 1.0), (18.0, 0, 11.0), "fluke")
    m.cube("fluke", "fluke_v", (0, -6.0, 2.0), (0, 12.0, 9.0), "fin")
    m.animate("p_fluke.yaw = MathHelper.sin(t * 0.2F) * 0.3F * awake;")
    outs = []
    for pname, pal in pals.items():
        outs.append((pname + "_tail", scale_paint(pal), stripe_glow(pal)))
    build(m, outs)


# ================================================================ 17. drowned warlord

def drowned_warlord():
    m = Model("drowned_warlord", "DrownedWarlordModel", hitbox_h=5.4, scale=2.6, seed=101)
    # creature centre is mid-torso; feet at +16.6, head top at about -16
    m.part("body", "root", (0, -2.0, 0))
    m.rounded("body", "torso", (0, -3.0, 0), (10.0, 12.0, 6.0), "flesh", i=1.0)
    m.box("body", "chest_plate", (0, -5.0, -3.2), (9.0, 7.0, 0.8), "armor")
    m.box("body", "back_plate", (0, -5.0, 3.2), (9.0, 7.0, 0.8), "armor")
    m.box("body", "belt", (0, 2.4, 0), (10.6, 1.6, 6.6), "gold")
    m.box("body", "skirt", (0, 4.4, 0), (10.2, 3.4, 6.4), "cloth")
    m.part("cape", "body", (0, -8.6, 3.4), (0.12, 0, 0))
    m.cube("cape", "cape", (-5.0, 0, 0), (10.0, 19.0, 0), "cape")
    m.part("head", "body", (0, -9.0, 0))
    m.box("head", "skull", (0, -4.0, 0), (8.0, 8.0, 8.0), "flesh")
    m.box("head", "crown", (0, -8.6, 0), (8.8, 1.8, 8.8), "gold")
    for k in range(5):
        x = -3.6 + k * 1.8
        m.box("head", f"spike_f{k}", (x, -10.4, -4.1), (0.8, 1.8 + (1.2 if k == 2 else 0.0), 0.6), "gold")
        m.box("head", f"spike_b{k}", (x, -10.2, 4.1), (0.8, 1.4, 0.6), "gold")
    m.box("head", "gem", (0, -9.0, -4.5), (1.4, 1.4, 0.4), "gem")
    m.cube("head", "beard", (-3.6, 0.0, -4.2), (7.2, 5.0, 0), "kelp")
    m.cube("head", "beard_l", (-4.2, -1.0, -4.0), (0, 6.0, 4.0), "kelp")
    m.cube("head", "beard_r", (4.2, -1.0, -4.0), (0, 6.0, 4.0), "kelp")
    for side, sx in (("l", -1), ("r", 1)):
        n = m.part(f"arm_{side}", "body", (sx * 6.6, -7.6, 0))
        m.box(n, f"pauldron_{side}", (sx * 0.6, -0.6, 0), (5.4, 3.4, 5.6), "armor")
        m.box(n, f"upper_{side}", (sx * 0.4, 3.0, 0), (3.8, 7.0, 3.8), "flesh")
        n2 = m.part(f"fore_{side}", n, (sx * 0.4, 6.4, 0))
        m.box(n2, f"fore_{side}", (0, 3.4, 0), (3.6, 7.0, 3.6), "flesh")
        m.box(n2, f"bracer_{side}", (0, 4.6, 0), (4.0, 2.4, 4.0), "armor")
        n = m.part(f"leg_{side}", "body", (sx * 2.6, 6.0, 0))
        m.box(n, f"thigh_{side}", (0, 3.6, 0), (4.4, 7.4, 4.4), "flesh")
        n2 = m.part(f"shin_{side}", n, (0, 7.2, 0))
        m.box(n2, f"shin_{side}", (0, 3.6, 0), (4.0, 7.4, 4.0), "flesh")
        m.box(n2, f"greave_{side}", (0, 3.0, -1.8), (4.4, 5.0, 0.8), "armor")
    m.part("trident", "fore_r", (0, 7.2, -0.4), (-PI / 2, 0, 0))
    m.box("trident", "shaft", (0, 0, 0), (1.0, 1.0, 30.0), "shaft")
    m.box("trident", "head_bar", (0, 0, -15.6), (6.0, 1.0, 1.0), "prong")
    for k, x in enumerate((-2.6, 0.0, 2.6)):
        m.box("trident", f"prong{k}", (x, 0, -18.4 + (-1.0 if k == 1 else 0.0)), (0.9, 0.9, 5.0 + (2.0 if k == 1 else 0.0)), "prong")
    m.animate("float sw = MathHelper.cos(walk * 0.6662F) * 0.6F * walkAmt;")
    m.animate("p_leg_l.pitch = sw; p_leg_r.pitch = -sw;")
    m.animate("p_shin_l.pitch = Math.max(0.0F, -sw) * 0.8F; p_shin_r.pitch = Math.max(0.0F, sw) * 0.8F;")
    m.animate("p_arm_l.pitch = -sw * 0.7F + MathHelper.sin(t * 0.06F) * 0.05F;")
    m.animate("p_arm_r.pitch = -0.35F + sw * 0.4F - bite * 2.2F - special * 2.8F;")
    m.animate("p_fore_r.pitch = -0.4F + bite * 0.9F;")
    m.animate("p_fore_l.pitch = -0.2F;")
    m.animate("p_head.yaw = headYaw * awake; p_head.pitch = headPitch * awake + sleep * 0.55F;")
    m.animate("p_cape.pitch += 0.1F + swim * 0.5F + MathHelper.sin(t * 0.07F) * 0.08F;")
    m.animate("p_body.pitch = sleep * 0.15F + special * -0.15F;")
    m.animate("p_arm_l.pitch += sleep * 0.3F; p_arm_r.pitch += sleep * 0.35F;")

    flesh, dark = C("4f8a7d"), C("2f5f55")

    def paint(c):
        P = c.P
        if c.mat == "flesh":
            col = flesh
            if noise3(P, 0.5, 3) > 0.6:
                col = mix(col, dark, 0.7)
            if c.cube["name"] == "skull" and c.face == "north":
                s, t = c.s, c.t
                # face: deep brows, glowing eye sockets, gaping mouth
                if 0.3 < t < 0.48 and (0.12 < s < 0.4 or 0.6 < s < 0.88):
                    return (*C("0d1f1c"), 255)
                if 0.62 < t < 0.78 and 0.3 < s < 0.7:
                    return (*C("1a0f10"), 255)
                if 0.22 < t < 0.3:
                    col = mix(col, dark, 0.6)
            return (*shade(col, grain(c, 0.09) * bevel(c) * edge_k(c, 0.9)), 255)
        if c.mat == "armor":
            col = mix(C("2e7d72"), C("5fbfae"), noise3(P, 0.4, 9))
            if edge_k(c, 0.5) < 1.0:
                col = C("c99a35")                     # gold trim
            return (*shade(col, grain(c, 0.08) * bevel(c)), 255)
        if c.mat == "gold":
            return (*shade(C("e0b13a"), grain(c, 0.08) * bevel(c) * (1.15 if c.face == "top" else 1.0)), 255)
        if c.mat == "gem":
            return (*C("3ff0e0"), 255)
        if c.mat == "cloth":
            if c.face == "bottom" or (c.t > 0.75 and hash2(c.i, c.j, 5) > 0.5):
                return None if c.face != "top" else (*C("1a2330"), 255)
            return (*shade(C("1f2b3c"), grain(c, 0.1)), 255)
        if c.mat == "cape":
            if c.t > 0.7 and hash2(c.i // 1, c.j, 8) > 1.25 - c.t:
                return None
            return (*shade(mix(C("1d2a3d"), C("0f1520"), c.t), grain(c, 0.1)), 255)
        if c.mat == "kelp":
            if hash2(c.i, 0, 12) > 0.6 and c.t > 0.4:
                return None
            return (*shade(C("3c6b2b"), grain(c, 0.12)), 255)
        if c.mat == "shaft":
            return (*shade(C("5a4632"), grain(c, 0.1) * bevel(c)), 255)
        if c.mat == "prong":
            return (*shade(C("8fe0d2"), grain(c, 0.06) * bevel(c)), 255)
        return (255, 0, 255, 255)

    def glow(c):
        if c.cube["name"] == "skull" and c.face == "north" and 0.32 < c.t < 0.46 and (0.16 < c.s < 0.36 or 0.64 < c.s < 0.84):
            return (90, 255, 230, 255)
        if c.mat == "gem":
            return (120, 255, 240, 255)
        if c.mat == "prong" and c.face in ("top", "west", "east"):
            return (90, 220, 210, 140)
        return None

    build(m, [("drowned_warlord", paint, glow)])


ALL = {
    "lanternfish": lanternfish, "jellyfish": jellyfish, "anglerfish": anglerfish, "gulper_eel": gulper_eel,
    "giant_isopod": giant_isopod, "dumbo_octopus": dumbo_octopus, "vampire_squid": vampire_squid,
    "manta_ray": manta_ray, "abyssal_shark": abyssal_shark, "snailfish": snailfish, "megalodon": megalodon,
    "kraken": kraken, "leviathan": leviathan_parts, "drowned_warlord": drowned_warlord,
}

if __name__ == "__main__":
    names = sys.argv[1:] or list(ALL)
    for n in names:
        ALL[n]()
