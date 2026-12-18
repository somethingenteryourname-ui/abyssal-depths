"""Tiny model kit: one Python spec per creature -> Java model + textures + preview.

Coordinates are Minecraft model units (1/16 block): x = right, y = DOWN,
z = back (the creature faces -z). A spec builds parts (pivots + rotations)
and cubes; painters colour every texel from its 3D position and normal, so
the patterns wrap correctly around the shapes.

Adapted from the Better Dogs generator.
"""
import math, os
import numpy as np
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
TEX_DIR = os.path.join(ROOT, "src/main/resources/assets/abyssaldepths/textures/entity")
JAVA_DIR = os.path.join(ROOT, "src/main/java/dev/abyssaldepths/client/model/gen")
PREVIEW_DIR = "/tmp/abyss_prev"


# ----------------------------------------------------------------- noise helpers

def hash2(ix, iy, seed):
    n = (np.asarray(ix, dtype=np.int64) * 374761393 + np.asarray(iy, dtype=np.int64) * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = (n ^ (n >> 13)) * 1274126177 & 0xFFFFFFFF
    n = n ^ (n >> 16)
    return float((n & 0xFFFF) / 65535.0)


def vnoise(x, y, seed):
    x0 = math.floor(x); y0 = math.floor(y)
    fx = x - x0; fy = y - y0
    fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy)
    a = hash2(x0, y0, seed); b = hash2(x0 + 1, y0, seed)
    c = hash2(x0, y0 + 1, seed); d = hash2(x0 + 1, y0 + 1, seed)
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy


def noise3(p, scale, seed):
    x, y, z = p
    return (vnoise(x * scale + z * 0.37 * scale, y * scale, seed) * 0.5
            + vnoise(z * scale + 11.3, y * scale * 0.9 + x * 0.21 * scale, seed + 7) * 0.5)


def smooth(e0, e1, x):
    if e1 == e0:
        return 1.0 if x >= e1 else 0.0
    t = min(1.0, max(0.0, (x - e0) / (e1 - e0)))
    return t * t * (3 - 2 * t)


def mix(a, b, t):
    t = min(1.0, max(0.0, t))
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(len(a)))


def shade(col, k):
    return tuple(max(0, min(255, int(round(c * k)))) for c in col[:3])


def C(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


# ----------------------------------------------------------------- math

def rot_matrix(pitch, yaw, roll):
    cx, sx = math.cos(pitch), math.sin(pitch)
    cy, sy = math.cos(yaw), math.sin(yaw)
    cz, sz = math.cos(roll), math.sin(roll)
    rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return rz @ ry @ rx


class Ctx:
    """What a painter gets for one texel."""
    __slots__ = ("mat", "face", "s", "t", "P", "L", "N", "i", "j", "cube", "part", "model")


class Model:
    def __init__(self, name, java_name, hitbox_h, scale=1.0, layer="cutout", seed=1):
        self.name = name
        self.java_name = java_name
        self.hitbox_h = hitbox_h
        self.scale = scale
        self.layer = layer          # cutout | translucent
        self.seed = seed
        self.parts = {}
        self.order = []
        self.cubes = []
        self.anim = []
        self.painter = None
        self.glow = None
        self.variants = {}          # name -> painter kwargs
        self.atlas = None
        # the creature's centre (0,0,0) sits at the middle of its hit box
        cy = 24.0 - (hitbox_h / 2.0) * 16.0 / scale
        self.part("root", None, (0.0, cy, 0.0))

    # ---- building
    def part(self, name, parent, pivot, rot=(0.0, 0.0, 0.0)):
        assert name not in self.parts, name
        self.parts[name] = dict(parent=parent, pivot=tuple(float(v) for v in pivot), rot=tuple(float(r) for r in rot))
        self.order.append(name)
        return name

    def cube(self, p, name, origin, size, mat, dil=0.0, mirror=False):
        assert p in self.parts, p
        self.cubes.append(dict(part=p, name=name, origin=tuple(float(v) for v in origin),
                               size=tuple(float(v) for v in size), mat=mat, dil=float(dil), mirror=mirror))

    def box(self, p, name, center, size, mat, dil=0.0):
        """Cube given by its centre (part-local)."""
        cx, cy, cz = center
        dx, dy, dz = size
        self.cube(p, name, (cx - dx / 2, cy - dy / 2, cz - dz / 2), size, mat, dil)

    def rounded(self, p, name, center, size, mat, i=None):
        """Two crossing boxes -> chamfered (rounder) section."""
        dx, dy, dz = size
        if i is None:
            i = max(0.3, min(dx, dy) * 0.18)
        self.box(p, name, center, (dx, max(0.1, dy - 2 * i), dz), mat)
        self.box(p, name + "_b", center, (max(0.1, dx - 2 * i), dy, max(0.1, dz - 2 * i * 0.6)), mat)

    def animate(self, line):
        self.anim.append(line)

    # ---- transforms
    def world(self, pose=None):
        pose = pose or {}
        mats = {}
        for name in self.order:
            p = self.parts[name]
            m = np.eye(4)
            m[:3, 3] = p["pivot"]
            rot = pose.get(name, p["rot"])
            m[:3, :3] = rot_matrix(*rot)
            if p["parent"] is None:
                # creature space: centre at origin
                m[:3, 3] = (0.0, 0.0, 0.0)
                mats[name] = m
            else:
                mats[name] = mats[p["parent"]] @ m
        return mats

    # ---- uv
    @staticmethod
    def uv_box(c):
        dx, dy, dz = c["size"]
        return math.ceil(2 * (dx + dz)) + 1, math.ceil(dz + dy) + 1

    def pack(self):
        for W, H in ((32, 32), (64, 32), (64, 64), (128, 64), (128, 128), (256, 128), (256, 256), (512, 256), (512, 512)):
            cubes = sorted(self.cubes, key=lambda c: (-self.uv_box(c)[1], -self.uv_box(c)[0]))
            x = y = shelf = 0
            ok = True
            for c in cubes:
                w, h = self.uv_box(c)
                if w > W:
                    ok = False
                    break
                if x + w > W:
                    x, y, shelf = 0, y + shelf, 0
                c["uv"] = (x, y)
                x += w
                shelf = max(shelf, h)
            if ok and y + shelf <= H:
                self.atlas = (W, H)
                return
        raise AssertionError(f"{self.name}: atlas overflow")

    @staticmethod
    def faces(c):
        x, y, z = c["origin"]
        dx, dy, dz = c["size"]
        d = c["dil"]
        u, v = c["uv"]
        f, g, h = x + dx + d, y + dy + d, z + dz + d
        x, y, z = x - d, y - d, z - d
        V1 = (x, y, z); V2 = (f, y, z); V3 = (f, g, z); V4 = (x, g, z)
        V5 = (x, y, h); V6 = (f, y, h); V7 = (f, g, h); V8 = (x, g, h)
        j = u; k = u + dz; l = u + dz + dx; m = u + dz + dx + dx; n = u + dz + dx + dz; o = n + dx
        p = v; q = v + dz; r = v + dz + dy
        yield "top", (V6, V5, V1, V2), (k, p, l, q), (0, -1, 0)
        yield "bottom", (V3, V4, V8, V7), (l, q, m, p), (0, 1, 0)
        yield "west", (V1, V5, V8, V4), (j, q, k, r), (-1, 0, 0)
        yield "north", (V2, V1, V4, V3), (k, q, l, r), (0, 0, -1)
        yield "east", (V7, V6, V2, V3), (l, q, n, r), (1, 0, 0)
        yield "south", (V8, V7, V6, V5), (n, q, o, r), (0, 0, 1)

    @staticmethod
    def face_point(verts, s, t):
        a = np.array(verts[1]); b = np.array(verts[0]); cc = np.array(verts[2])
        return a + s * (b - a) + t * (cc - a)

    # ---- painting
    def paint(self, painter, transparent_ok=True):
        W, H = self.atlas
        img = np.zeros((H, W, 4), dtype=np.uint8)
        mats = self.world()
        ctx = Ctx()
        ctx.model = self
        for c in self.cubes:
            M = mats[c["part"]]
            R = M[:3, :3]
            for fdir, verts, (u1, v1, u2, v2), nloc in self.faces(c):
                umin, umax = sorted((u1, u2)); vmin, vmax = sorted((v1, v2))
                if umax - umin < 1e-6 or vmax - vmin < 1e-6:
                    continue
                N = R @ np.array(nloc, dtype=float)
                for jj in range(int(math.floor(vmin)), int(math.ceil(vmax))):
                    for ii in range(int(math.floor(umin)), int(math.ceil(umax))):
                        cu = min(max(ii + 0.5, umin + 0.01), umax - 0.01)
                        cv = min(max(jj + 0.5, vmin + 0.01), vmax - 0.01)
                        s = (cu - u1) / (u2 - u1); t = (cv - v1) / (v2 - v1)
                        L = self.face_point(verts, s, t)
                        P = (M @ np.append(L, 1.0))[:3]
                        ctx.mat = c["mat"]; ctx.face = fdir; ctx.s = s; ctx.t = t
                        ctx.P = P; ctx.L = L; ctx.N = N; ctx.i = ii; ctx.j = jj
                        ctx.cube = c; ctx.part = c["part"]
                        rgba = painter(ctx)
                        if rgba is not None and 0 <= jj < H and 0 <= ii < W:
                            if len(rgba) == 3:
                                rgba = (*rgba, 255)
                            img[jj, ii] = [int(max(0, min(255, round(v)))) for v in rgba]
        return Image.fromarray(img, "RGBA")

    # ---- preview (orthographic, z-buffered)
    def preview(self, tex, glow=None, yaw=35, pitch=-20, size=360, pose=None, bg=(18, 40, 70)):
        mats = self.world(pose)
        pts_all = []
        for c in self.cubes:
            M = mats[c["part"]]
            for _, verts, _, _ in self.faces(c):
                for v in verts:
                    pts_all.append((M @ np.append(np.array(v), 1.0))[:3])
        pts_all = np.array(pts_all)
        ext = np.abs(pts_all).max() * 1.15 + 1e-6
        scale = size / (2 * ext)
        img = np.zeros((size, size, 3), dtype=np.float64); img[:] = bg
        zb = np.full((size, size), 1e9)
        cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
        cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
        ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
        rx = np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]])
        V = rx @ ry
        light = np.array([0.3, -0.85, -0.45]); light /= np.linalg.norm(light)
        T = np.asarray(tex.convert("RGBA"), dtype=np.float64)
        G = np.asarray(glow.convert("RGBA"), dtype=np.float64) if glow is not None else None
        H, W = T.shape[:2]
        for c in self.cubes:
            M = mats[c["part"]]
            for fdir, verts, (u1, v1, u2, v2), nloc in self.faces(c):
                if abs(u2 - u1) < 1e-6 or abs(v2 - v1) < 1e-6:
                    continue
                P = [(M @ np.append(np.array(v), 1.0))[:3] for v in verts]
                Q = [V @ np.array([-p[0], p[1], p[2]]) for p in P]
                N = V @ (np.array([-1, 1, 1]) * (M[:3, :3] @ np.array(nloc, float)))
                a, b, cc = Q[1], Q[0], Q[2]
                e1, e2 = b - a, cc - a
                pts = np.array([q[:2] for q in Q]) * scale + np.array([size / 2, size / 2])
                x0, y0 = np.floor(pts.min(0)).astype(int); x1, y1 = np.ceil(pts.max(0)).astype(int)
                x0 = max(x0, 0); y0 = max(y0, 0); x1 = min(x1, size - 1); y1 = min(y1, size - 1)
                if x1 < x0 or y1 < y0:
                    continue
                A = np.array([[e1[0], e2[0]], [e1[1], e2[1]]]) * scale
                if abs(np.linalg.det(A)) < 1e-9:
                    continue
                Ai = np.linalg.inv(A)
                xs, ys = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
                o = a[:2] * scale + np.array([size / 2, size / 2])
                d = np.stack([xs - o[0], ys - o[1]], -1)
                st = d @ Ai.T
                s, t = st[..., 0], st[..., 1]
                inside = (s >= 0) & (s <= 1) & (t >= 0) & (t <= 1)
                if not inside.any():
                    continue
                z = a[2] + s * e1[2] + t * e2[2]
                u = u1 + s * (u2 - u1); v = v1 + t * (v2 - v1)
                ui = np.clip(np.floor(u).astype(int), 0, W - 1); vi = np.clip(np.floor(v).astype(int), 0, H - 1)
                col = T[vi, ui]
                ok = inside & (col[..., 3] > 25)
                yy, xx = np.nonzero(ok)
                Y = yy + y0; X = xx + x0
                zz = z[yy, xx]
                closer = zz < zb[Y, X]
                Y, X, zz = Y[closer], X[closer], zz[closer]
                sel_y, sel_x = yy[closer], xx[closer]
                cc_ = col[sel_y, sel_x, :3]
                alpha = col[sel_y, sel_x, 3:4] / 255.0
                lam = 0.5 + 0.5 * max(0.0, float(-np.dot(N / np.linalg.norm(N), light)))
                shaded = cc_ * lam
                if G is not None:
                    gcol = G[vi[sel_y, sel_x], ui[sel_y, sel_x]]
                    shaded = shaded + gcol[:, :3] * (gcol[:, 3:4] / 255.0)
                img[Y, X] = img[Y, X] * (1 - alpha) + shaded * alpha
                zb[Y, X] = zz
        return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))

    # ---- java
    @staticmethod
    def jf(v):
        s = f"{v:.4f}".rstrip("0").rstrip(".")
        if s in ("-0", ""):
            s = "0"
        return s + "F"

    def emit_java(self, package="dev.abyssaldepths.client.model.gen"):
        jf = self.jf
        W, H = self.atlas
        cls = self.java_name
        L = []
        L.append(f"package {package};")
        L.append("")
        L.append("import dev.abyssaldepths.client.model.AbyssModel;")
        L.append("import dev.abyssaldepths.client.render.AbyssRenderState;")
        L.append("import net.minecraft.client.model.*;")
        L.append("import net.minecraft.client.render.RenderLayers;")
        L.append("import net.minecraft.util.math.MathHelper;")
        L.append("")
        L.append(f"/** GENERATED by tools/creatures.py ({self.name}) - do not edit by hand. */")
        L.append(f"public final class {cls} extends AbyssModel {{")
        L.append("    private static final float PI = (float) Math.PI;")
        for n in self.order:
            L.append(f"    final ModelPart p_{n};")
        L.append("")
        layer = "RenderLayers::entityTranslucent" if self.layer == "translucent" else "RenderLayers::entityCutoutNoCull"
        L.append(f"    public {cls}(ModelPart modelRoot) {{")
        L.append(f"        super(modelRoot, {layer});")
        for n in self.order:
            path = []
            k = n
            while k is not None:
                path.append(k)
                k = self.parts[k]["parent"]
            expr = "modelRoot" + "".join(f".getChild(\"{q}\")" for q in reversed(path))
            L.append(f"        this.p_{n} = {expr};")
        L.append("    }")
        L.append("")
        L.append("    public static TexturedModelData getTexturedModelData() {")
        L.append("        ModelData data = new ModelData();")
        L.append("        ModelPartData modelRoot = data.getRoot();")
        for n in self.order:
            p = self.parts[n]
            parent = "modelRoot" if p["parent"] is None else f"d_{p['parent']}"
            b = "ModelPartBuilder.create()"
            for c in self.cubes:
                if c["part"] != n:
                    continue
                (x, y, z), (dx, dy, dz) = c["origin"], c["size"]
                u, v = c["uv"]
                if c["mirror"]:
                    b += ".mirrored()"
                b += f".uv({u}, {v}).cuboid({jf(x)}, {jf(y)}, {jf(z)}, {jf(dx)}, {jf(dy)}, {jf(dz)}"
                b += f", new Dilation({jf(c['dil'])}))" if c["dil"] else ")"
                if c["mirror"]:
                    b += ".mirrored(false)"
            px, py, pz = p["pivot"]
            pi, ya, ro = p["rot"]
            if pi or ya or ro:
                tr = f"ModelTransform.of({jf(px)}, {jf(py)}, {jf(pz)}, {jf(pi)}, {jf(ya)}, {jf(ro)})"
            else:
                tr = f"ModelTransform.origin({jf(px)}, {jf(py)}, {jf(pz)})"
            L.append(f"        ModelPartData d_{n} = {parent}.addChild(\"{n}\", {b}, {tr});")
        L.append(f"        return TexturedModelData.of(data, {W}, {H});")
        L.append("    }")
        L.append("")
        L.append("    @Override")
        L.append("    protected void animate(AbyssRenderState s) {")
        L.append("        float t = s.age;")
        L.append("        float swim = s.swim;")
        L.append("        float bite = MathHelper.sin(s.bite * PI);")
        L.append("        float special = s.special;")
        L.append("        float sleep = s.dormant;")
        L.append("        float awake = 1.0F - sleep;")
        L.append("        float headYaw = s.relativeHeadYaw * MathHelper.RADIANS_PER_DEGREE;")
        L.append("        float headPitch = s.pitch * MathHelper.RADIANS_PER_DEGREE;")
        L.append("        float walk = s.limbSwingAnimationProgress;")
        L.append("        float walkAmt = Math.min(1.0F, s.limbSwingAmplitude);")
        for line in self.anim:
            L.append("        " + line)
        L.append("    }")
        L.append("}")
        os.makedirs(JAVA_DIR, exist_ok=True)
        with open(os.path.join(JAVA_DIR, cls + ".java"), "w") as f:
            f.write("\n".join(L) + "\n")


def build(model, outputs):
    """outputs: list of (texture file name, painter, glow painter or None)."""
    model.pack()
    model.emit_java()
    os.makedirs(TEX_DIR, exist_ok=True)
    os.makedirs(PREVIEW_DIR, exist_ok=True)
    previews = []
    for fname, painter, glow in outputs:
        tex = model.paint(painter)
        tex.save(os.path.join(TEX_DIR, fname + ".png"))
        g = None
        if glow is not None:
            g = model.paint(glow)
            g.save(os.path.join(TEX_DIR, fname + "_glow.png"))
        previews.append((fname, tex, g))
    # preview sheet of the first variant from four angles
    fname, tex, g = previews[0]
    views = [model.preview(tex, g, yaw=a, pitch=p) for a, p in ((35, 25), (90, 0), (-150, -25), (0, 88))]
    sheet = Image.new("RGB", (sum(v.width for v in views), views[0].height))
    x = 0
    for v in views:
        sheet.paste(v, (x, 0)); x += v.width
    sheet.save(os.path.join(PREVIEW_DIR, model.name + ".png"))
    for fname, tex, g in previews[1:]:
        model.preview(tex, g).save(os.path.join(PREVIEW_DIR, fname + "_variant.png"))
    print(f"built {model.name}: atlas {model.atlas}, {len(model.cubes)} cubes, {len(model.order)} parts")
