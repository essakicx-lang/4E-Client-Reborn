# Paints the Mei Mei texture atlas (512 x 768) used by MeiMeiModel.
# Regenerate with: python3 tools/meimei_texture.py src/main/resources/assets/lovemacros/textures/entity/meimei.png
#
# The fur is drawn hair by hair: thousands of short strokes in dark, light and base colours over a softly varying
# golden-brown, the "ticked" coat of an Abyssinian-type cat like Mei Mei. Face markings, eyes, ears and muzzle are
# painted from photos of her. The bottom rows hold the "shell" copies of the fur with an alpha mask of single hairs,
# which the model layers just above the skin so her outline looks soft.
import math
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 512, 768
atlas = Image.new("RGBA", (W, H), (0, 0, 0, 0))
rng = np.random.default_rng(20231218)

BASE = (166, 126, 82)
DARK = (78, 56, 36)
LIGHT = (214, 182, 132)
CREAM = (234, 214, 176)
WHITE = (244, 238, 226)
ORANGE = (214, 146, 84)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def soft_field(w, h, scale, seed, amount):
    """Low-frequency brightness variation, so large areas aren't flat."""
    r = np.random.default_rng(seed)
    small = r.random((max(2, h // scale), max(2, w // scale)))
    img = Image.fromarray((small * 255).astype(np.uint8)).resize((w, h), Image.BICUBIC)
    return 1 + (np.asarray(img, np.float32) / 255 - 0.5) * 2 * amount


def fur(w, h, seed, base=BASE, density=0.22, length=(3, 8), slant=0.25, dark=0.42, light=0.3, field=0.08):
    """Fur: a varying base colour covered in short hair strokes running down the texture (along v)."""
    r = np.random.default_rng(seed)
    f = soft_field(w, h, 24, seed + 1, field)
    arr = np.ones((h, w, 3), np.float32) * np.array(base, np.float32) * f[..., None]
    ss = 2  # draw strokes at 2x and scale down, for clean anti-aliased hairs
    layer = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8)).resize((w * ss, h * ss), Image.BILINEAR).convert("RGBA")
    d = ImageDraw.Draw(layer, "RGBA")
    n = int(w * h * density)
    xs, ys = r.random(n) * w, r.random(n) * h
    lens = r.uniform(*length, n)
    ang = r.normal(0, slant, n)
    kind = r.random(n)
    for i in range(n):
        x0, y0 = xs[i] * ss, ys[i] * ss
        x1, y1 = x0 + math.sin(ang[i]) * lens[i] * ss, y0 + math.cos(ang[i]) * lens[i] * ss
        if kind[i] < dark:
            c = mix(DARK, base, r.random() * 0.4) + (int(150 + 90 * r.random()),)
        elif kind[i] < dark + light:
            c = mix(LIGHT, CREAM, r.random() * 0.5) + (int(120 + 100 * r.random()),)
        else:
            c = mix(base, LIGHT, r.random() * 0.3) + (int(110 + 80 * r.random()),)
        d.line([(x0, y0), (x1, y1)], fill=c, width=ss)
    out = layer.resize((w, h), Image.LANCZOS)
    return np.asarray(out.convert("RGB"), np.float32)


def hair_overlay(arr, seed, density, length, slant):
    """Short strokes in the colours already underneath, a little lighter or darker, so painted edges look furry."""
    r = np.random.default_rng(seed)
    h, w = arr.shape[:2]
    ss = 2
    img = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8)).resize((w * ss, h * ss), Image.BILINEAR).convert("RGBA")
    d = ImageDraw.Draw(img, "RGBA")
    n = int(w * h * density)
    for i in range(n):
        x, y = r.random() * w, r.random() * h
        c = arr[int(y), int(x)] * r.uniform(0.72, 1.22)
        a, L = r.normal(0, slant), r.uniform(*length)
        d.line([(x * ss, y * ss), ((x + math.sin(a) * L) * ss, (y + math.cos(a) * L) * ss)],
               fill=tuple(int(min(255, v)) for v in c) + (150,), width=ss)
    return np.asarray(img.resize((w, h), Image.LANCZOS).convert("RGB"), np.float32)


def blend(arr, mask, color, k=1.0):
    m = np.clip(mask, 0, 1)[..., None] * k
    return arr * (1 - m) + np.array(color, np.float32) * m


def grid(w, h):
    return np.meshgrid((np.arange(w) + 0.5) / w, (np.arange(h) + 0.5) / h)


def ellipse(U, V, cu, cv, ru, rv, power=1.0):
    d = ((U - cu) / ru) ** 2 + ((V - cv) / rv) ** 2
    return np.clip(1 - d, 0, 1) ** power


def put(x, y, arr, alpha=None):
    a = np.clip(arr, 0, 255).astype(np.uint8)
    img = Image.fromarray(a, "RGB").convert("RGBA")
    if alpha is not None:
        img.putalpha(Image.fromarray(np.clip(alpha, 0, 255).astype(np.uint8), "L"))
    atlas.paste(img, (x, y))


def shell(arr, w, h, density, seed, dot=1):
    """The fur colours, kept only where a hair stands up: an alpha mask of single strands."""
    r = np.random.default_rng(seed)
    src = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8)).resize((w, h), Image.BILINEAR)
    a = (r.random((h, w)) < density).astype(np.float32)
    if dot > 1:
        a = np.asarray(Image.fromarray((a * 255).astype(np.uint8)).filter(ImageFilter.MaxFilter(dot)), np.float32) / 255
    rgb = np.asarray(src, np.float32) * 1.05  # hair tips catch a little more light
    return rgb * (a[..., None] > 0), a * 255  # nothing stored where there is no hair: a much smaller file


# ---------------------------------------------------------------- body (256 x 128) and plain fur (256 x 128)
# body: poles along Z, u = angle round the body from the spine (0) via the belly (0.5); v = front -> back
w, h = 256, 128
body = fur(w, h, 1)
U, V = grid(w, h)
belly = np.clip(1 - np.abs(U - 0.5) / 0.17, 0, 1) ** 1.4
spine = np.clip(1 - np.minimum(U, 1 - U) / 0.08, 0, 1)
body = blend(body, belly, mix(CREAM, ORANGE, 0.25), 0.7)
body = blend(body, spine, DARK, 0.35)
body = blend(body, np.clip(1 - V / 0.22, 0, 1) * belly, CREAM, 0.5)
body = hair_overlay(body, 21, 0.08, (3, 7), 0.25)
put(0, 0, body)
plain = fur(w, h, 2)
put(0, 128, plain)

# ---------------------------------------------------------------- head (256 x 256): poles along Y, u = 0.5 forward
w, h = 256, 256
head = fur(w, h, 3, density=0.2, length=(2, 5), slant=0.5)
U, V = grid(w, h)
eu, ev = 0.068, 0.446  # where the eyes sit (see MeiMeiModel.head)
for s in (-1, 1):
    head = blend(head, ellipse(U, V, 0.5 + s * eu, ev + 0.01, 0.075, 0.12, 0.7), ORANGE, 0.7)          # warm round the eyes
    head = blend(head, ellipse(U, V, 0.5 + s * (eu + 0.008), ev - 0.075, 0.06, 0.035, 0.8), CREAM, 0.85)  # pale brows
    head = blend(head, ellipse(U, V, 0.5 + s * (eu - 0.012), ev + 0.08, 0.04, 0.035, 0.8), CREAM, 0.8)   # pale under the eye
    head = blend(head, ellipse(U, V, 0.5 + s * 0.12, 0.6, 0.08, 0.09, 0.8), mix(CREAM, LIGHT, 0.4), 0.55)  # cheeks
    # dark line running back from the outer corner of the eye
    cu = 0.5 + s * (0.115 + (V - ev) * 0.6)
    head = blend(head, np.clip(1 - np.abs(U - cu) / 0.005, 0, 1) * np.clip(1 - np.abs(V - ev - 0.03) / 0.035, 0, 1), DARK, 0.55)
head = blend(head, ellipse(U, V, 0.5, 0.71, 0.085, 0.13, 0.8), WHITE, 0.95)    # white muzzle and chin
head = blend(head, ellipse(U, V, 0.5, 0.92, 0.18, 0.12, 0.8), CREAM, 0.75)     # pale throat
head = blend(head, ellipse(U, V, 0.5, 0.52, 0.03, 0.06, 0.8), LIGHT, 0.5)      # bridge of the nose
# the tabby "M" on the forehead: a few soft dark lines
for du, top, bot in ((-0.032, 0.16, 0.34), (0.032, 0.16, 0.34), (-0.012, 0.13, 0.31), (0.012, 0.13, 0.31), (0, 0.1, 0.24)):
    line = np.clip(1 - np.abs(U - 0.5 - du) / 0.008, 0, 1) * np.clip((V - top) / 0.04, 0, 1) * np.clip((bot - V) / 0.04, 0, 1)
    head = blend(head, line, DARK, 0.75)
# a few hairs on top so the markings sit in the fur instead of on it
head = hair_overlay(head, 4, 0.12, (2, 5), 0.5)
put(256, 0, head)

# ---------------------------------------------------------------- ears (128 x 128 each): v = base (0) -> tip (1)
w, h = 128, 128
U, V = grid(w, h)
ear_out = fur(w, h, 5, base=mix(BASE, DARK, 0.15), length=(2, 5))
ear_out = blend(ear_out, np.clip((V - 0.68) / 0.22, 0, 1), (54, 38, 26), 0.95)  # dark tips
ear_out = hair_overlay(ear_out, 23, 0.1, (2, 5), 0.3)
put(0, 256, ear_out)
ear_in = np.ones((h, w, 3), np.float32) * np.array((222, 186, 164), np.float32)
ear_in = blend(ear_in, np.clip((np.abs(U - 0.5) - 0.36) / 0.1, 0, 1), BASE, 1.0)       # furred rim
ear_in = blend(ear_in, np.clip((V - 0.7) / 0.25, 0, 1), (70, 50, 34), 0.8)              # dark tip
img = Image.fromarray(ear_in.astype(np.uint8)).resize((w * 2, h * 2)).convert("RGBA")
d = ImageDraw.Draw(img, "RGBA")
for i in range(260):  # long pale tufts growing up from the base
    x0 = (0.5 + rng.normal(0, 0.16)) * w * 2
    y0 = rng.uniform(0, 0.25) * h * 2
    L = rng.uniform(0.25, 0.6) * h * 2
    a = rng.normal(0, 0.18)
    d.line([(x0, y0), (x0 + math.sin(a) * L * 0.3, y0 + L)], fill=CREAM + (int(rng.uniform(90, 200)),), width=2)
put(128, 256, np.asarray(img.resize((w, h), Image.LANCZOS).convert("RGB"), np.float32))

# ---------------------------------------------------------------- eye (128 x 128): poles along Z, v = 0 is the pupil centre
w, h = 128, 128
U, V = grid(w, h)
eye = np.zeros((h, w, 3), np.float32) + np.array((10, 9, 9), np.float32)
iris_t = np.clip((V - 0.25) / 0.17, 0, 1)
iris = (iris_t > 0) & (iris_t < 1)
streak = 0.75 + 0.25 * np.sin(U * 2 * math.pi * 23) * np.sin(U * 2 * math.pi * 7 + 1)
iris_col = np.stack([mix((132, 112, 52), (70, 66, 34), t) for t in np.linspace(0, 1, 64)])
idx = np.clip((iris_t * 63).astype(int), 0, 63)
eye = np.where(iris[..., None], iris_col[idx] * streak[..., None], eye)
eye = blend(eye, np.clip(1 - np.abs(V - 0.425) / 0.03, 0, 1), (22, 18, 14), 0.9)   # dark limbal ring
eye = blend(eye, np.clip(1 - V / 0.25, 0, 1) * 0.35, (34, 44, 58), 1)              # glassy blue sheen in the pupil
# catch-lights: a big soft one up and to the side, a small one opposite
def spot(cu, cv, ru, rv):
    du = np.minimum(np.abs(U - cu), 1 - np.abs(U - cu))
    return np.clip(1 - (du / ru) ** 2 - ((V - cv) / rv) ** 2, 0, 1) ** 0.6
eye = blend(eye, spot(0.12, 0.17, 0.07, 0.05), (252, 252, 250), 1)
eye = blend(eye, spot(0.6, 0.2, 0.05, 0.025), (230, 232, 236), 0.8)
put(256, 256, eye)

# ---------------------------------------------------------------- muzzle (128 x 128): poles along Y, u = 0.5 forward
w, h = 128, 128
U, V = grid(w, h)
muz = fur(w, h, 6, base=(238, 230, 212), density=0.15, length=(2, 4), dark=0.0, light=0.4, field=0.03)
muz = blend(muz, np.clip((V - 0.55) / 0.4, 0, 1), (214, 200, 180), 0.5)  # a little shade underneath
img = Image.fromarray(np.clip(muz, 0, 255).astype(np.uint8)).convert("RGBA")
d = ImageDraw.Draw(img, "RGBA")
for row, (v, n) in enumerate(((0.42, 4), (0.5, 5), (0.58, 4))):  # whisker follicles
    for k in range(n):
        u = 0.5 + (k - (n - 1) / 2) * 0.035
        d.ellipse([u * w - 1.2, v * h - 1.2, u * w + 1.2, v * h + 1.2], fill=(120, 96, 78, 220))
put(384, 256, np.asarray(img.convert("RGB"), np.float32))

# ---------------------------------------------------------------- legs and tail (128 x 128): v = top -> bottom / base -> tip
w, h = 128, 128
U, V = grid(w, h)
leg = fur(w, h, 7, length=(2, 6))
leg = blend(leg, np.clip(1 - np.abs(U - 0.5) / 0.22, 0, 1) * 0.6, LIGHT, 0.6)  # paler at the front
leg = blend(leg, np.clip((V - 0.74) / 0.2, 0, 1), mix(CREAM, LIGHT, 0.3), 0.75)  # pale paws
put(0, 384, leg)
tail = fur(w, h, 8, length=(3, 9))
for k in (0.3, 0.45, 0.58):
    tail = blend(tail, np.clip(1 - np.abs(V - k) / 0.035, 0, 1), DARK, 0.35)
tail = blend(tail, np.clip((V - 0.72) / 0.2, 0, 1), (52, 36, 24), 0.95)  # dark tip
tail = hair_overlay(tail, 22, 0.1, (3, 8), 0.25)
put(128, 384, tail)

# ---------------------------------------------------------------- small swatches (32 x 32)
def swatch(x, y, arr):
    put(x, y, arr)

U, V = grid(32, 32)
nose = np.ones((32, 32, 3), np.float32) * np.array((168, 96, 80), np.float32)
nose = blend(nose, np.clip((V - 0.5) / 0.5, 0, 1), (112, 62, 52), 0.9)      # darker underneath
nose = blend(nose, np.clip(1 - V / 0.15, 0, 1), (196, 136, 110), 0.6)      # lighter top
swatch(256, 384, nose)
swatch(288, 384, np.ones((32, 32, 3), np.float32) * np.array(CREAM, np.float32))  # pale
swatch(320, 384, np.ones((32, 32, 3), np.float32) * np.array((250, 248, 244), np.float32))  # whiskers
swatch(352, 384, np.ones((32, 32, 3), np.float32) * np.array((238, 222, 190), np.float32))  # eye rim
swatch(384, 384, np.ones((32, 32, 3), np.float32) * np.array((30, 22, 16), np.float32))  # eye liner
swatch(480, 384, np.ones((32, 32, 3), np.float32) * np.array((52, 36, 24), np.float32))  # dark tip
# eyelid (64 x 64): fur, with the dark liner along its lower edge (v = 0)
U, V = grid(64, 64)
lid = fur(64, 64, 9, base=mix(BASE, ORANGE, 0.3), length=(1, 3), slant=1.0)
lid = blend(lid, np.clip(1 - V / 0.14, 0, 1), (28, 20, 14), 1)
put(416, 384, lid)

# ---------------------------------------------------------------- fur shells: same colours, alpha = single hairs
def face_clear(w, h):
    """0 where no loose hairs should stand over the face (round the eyes and down the nose), else 1."""
    U, V = grid(w, h)
    m = np.zeros((h, w), np.float32)
    for s in (-1, 1):
        m = np.maximum(m, ellipse(U, V, 0.5 + s * eu, ev + 0.01, 0.07, 0.11, 0.35))
    m = np.maximum(m, ellipse(U, V, 0.5, 0.56, 0.035, 0.09, 0.35))
    return 1 - np.clip(m * 1.6, 0, 1)


for (sx, sy, sw, sh), arr, (dx, dy, dw, dh) in (
        ((0, 0, 256, 128), body, (0, 512, 256, 128)),
        ((0, 128, 256, 128), plain, (256, 640, 128, 64)),
        ((256, 0, 256, 256), head, (256, 512, 128, 128)),
        ((0, 384, 128, 128), leg, (384, 640, 64, 64)),
        ((128, 384, 128, 128), tail, (384, 704, 64, 64))):
    rgb, a = shell(arr, dw, dh, 0.42, sx + sy)
    if arr is head:
        a = a * face_clear(dw, dh)
    put(dx, dy, rgb, a)
# second, sparser shell layers
for arr, (dx, dy, dw, dh), seed in ((body, (0, 640, 256, 128), 11), (head, (384, 512, 128, 128), 12),
                                     (plain, (256, 704, 128, 64), 13), (leg, (448, 640, 64, 64), 14),
                                     (tail, (448, 704, 64, 64), 15)):
    rgb, a = shell(arr, dw, dh, 0.2, seed)
    if arr is head:
        a = a * face_clear(dw, dh)
    put(dx, dy, rgb, a)

atlas.save(sys.argv[1])
