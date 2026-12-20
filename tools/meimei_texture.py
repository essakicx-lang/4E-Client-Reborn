# Regenerate with: python3 tools/meimei_texture.py src/main/resources/assets/lovemacros/textures/entity/meimei.png
# Paints the Mei Mei atlas (256x256): ticked golden-brown fur, face markings, ears, eyes, nose, muzzle.
import sys, math, random
import numpy as np
from PIL import Image, ImageFilter, ImageDraw
rng = np.random.default_rng(7)
S = 256
img = np.zeros((S, S, 4), np.float32)

BASE = np.array([162, 124, 80]); DARK = np.array([86, 64, 42]); LIGHT = np.array([204, 172, 124])
CREAM = np.array([232, 208, 168]); WHITE = np.array([244, 238, 226])

def fur(w, h, belly_axis=None, dorsal_axis=None, tint=1.0, seed=0, streaks=0.45):
    r = np.random.default_rng(seed)
    # ticking: short vertical streaks of dark and light on the base colour
    n = r.random((h, w))
    n = np.array(Image.fromarray((n * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(0.7)), np.float32) / 255
    streak = np.array(Image.fromarray((r.random((h // 3 + 1, w)) * 255).astype(np.uint8)).resize((w, h), Image.BILINEAR), np.float32) / 255
    t = (1 - streaks) * n + streaks * streak
    col = BASE[None, None, :] * np.ones((h, w, 1))
    dark = np.clip((0.45 - t) * 3.0, 0, 1)[..., None]
    light = np.clip((t - 0.58) * 3.0, 0, 1)[..., None]
    col = col * (1 - dark) + DARK * dark
    col = col * (1 - light) + LIGHT * light
    return col * tint

def put(x, y, arr):
    h, w = arr.shape[:2]
    img[y:y + h, x:x + w, :3] = arr
    img[y:y + h, x:x + w, 3] = 255

# --- body (128x64), poles along Z: u = angle round the body from the spine (u=0) to the belly (u=0.5); v = front->back
w, h = 128, 64
b = fur(w, h, seed=1)
u = (np.arange(w) + 0.5) / w
belly = np.clip(1 - np.abs(u - 0.5) / 0.16, 0, 1) ** 1.5
spine = np.clip(1 - np.minimum(u, 1 - u) / 0.07, 0, 1)
b = b * (1 - belly[None, :, None] * 0.75) + CREAM * belly[None, :, None] * 0.75
b = b * (1 - spine[None, :, None] * 0.35) + DARK * spine[None, :, None] * 0.35
v = (np.arange(h) + 0.5) / h
chest = np.clip(1 - v / 0.25, 0, 1)[:, None] * belly[None, :] # paler chest at the front
b = b * (1 - chest[..., None] * 0.4) + CREAM * chest[..., None] * 0.4
put(0, 0, b)

# --- head (128x128), poles along Y: u = 0.5 is the front of the face, v = top -> bottom
w, h = 128, 128
hd = fur(w, h, seed=2, streaks=0.0)
U, V = np.meshgrid((np.arange(w) + 0.5) / w, (np.arange(h) + 0.5) / h)
def blob(cu, cv, ru, rv, colr, k):
    global hd
    d = ((U - cu) / ru) ** 2 + ((V - cv) / rv) ** 2
    a = np.clip(1 - d, 0, 1) ** 0.8 * k
    hd = hd * (1 - a[..., None]) + np.array(colr) * a[..., None]
# warm orange around the eyes, cream brows and cheeks, white chin, pale throat
for s in (-1, 1):
    blob(0.5 + s * 0.075, 0.44, 0.07, 0.10, [222, 150, 80], 0.75)
    blob(0.5 + s * 0.07, 0.36, 0.05, 0.035, CREAM, 0.7)
    blob(0.5 + s * 0.11, 0.58, 0.07, 0.08, CREAM, 0.6)
blob(0.5, 0.70, 0.11, 0.14, WHITE, 0.95)
blob(0.5, 0.90, 0.16, 0.12, CREAM, 0.7)
# the tabby "M" on the forehead and dark lines from the eye corners
for du, w0 in ((-0.035, 0.006), (0.035, 0.006), (-0.012, 0.005), (0.012, 0.005)):
    a = np.clip(1 - np.abs(U - 0.5 - du) / w0, 0, 1) * np.clip((V - 0.12) / 0.05, 0, 1) * np.clip((0.33 - V) / 0.05, 0, 1)
    hd = hd * (1 - a[..., None] * 0.45) + DARK * a[..., None] * 0.45
for s in (-1, 1):
    cu = 0.5 + s * (0.125 + (V - 0.47) * 0.5)
    a = np.clip(1 - np.abs(U - cu) / 0.006, 0, 1) * np.clip(1 - np.abs(V - 0.5) / 0.05, 0, 1)
    hd = hd * (1 - a[..., None] * 0.6) + DARK * a[..., None] * 0.6
put(128, 0, hd)

# --- ear outer (64x64) and inner (64x64): v = base (0) -> tip (1)
w, h = 64, 64
eo = fur(w, h, seed=3, tint=0.92)
V2 = ((np.arange(h) + 0.5) / h)[:, None, None]
tip = np.clip((V2 - 0.72) / 0.2, 0, 1)
eo = eo * (1 - tip) + np.array([60, 40, 26]) * tip
put(0, 64, eo)
ei = np.ones((h, w, 3)) * np.array([196, 160, 132])
U2 = ((np.arange(w) + 0.5) / w)[None, :, None]
hair = np.clip(1 - np.abs(U2 - 0.5) / 0.45, 0, 1) * np.clip(1 - V2 / 0.7, 0, 1)
ei = ei * (1 - hair * 0.6) + CREAM * hair * 0.6
edge = np.clip((np.abs(U2 - 0.5) - 0.38) / 0.1, 0, 1)
ei = ei * (1 - edge) + BASE * edge
put(64, 64, ei)

# --- eye (64x64), poles along Z: v = 0 at the front (pupil centre); u = angle from the top
w, h = 64, 64
U3, V3 = np.meshgrid((np.arange(w) + 0.5) / w, (np.arange(h) + 0.5) / h)
eye = np.zeros((h, w, 3)) + np.array([16, 12, 10])
ring = np.clip(1 - np.abs(V3 - 0.31) / 0.08, 0, 1)
eye = eye * (1 - ring[..., None] * 0.85) + np.array([92, 84, 52]) * ring[..., None] * 0.85
glow = np.clip(1 - V3 / 0.3, 0, 1) * 0.25 # glossy, slightly bluish centre like the photos
eye = eye * (1 - glow[..., None]) + np.array([40, 52, 64]) * glow[..., None]
put(128, 128, eye)
# the catch-light: a white spot up and to one side of the pupil
d = ((np.minimum(np.abs(U3 - 0.1), 1 - np.abs(U3 - 0.1)) / 0.09) ** 2 + ((V3 - 0.16) / 0.06) ** 2)
a = np.clip(1 - d, 0, 1) ** 0.5
img[128:192, 128:192, :3] = img[128:192, 128:192, :3] * (1 - a[..., None]) + 250 * a[..., None]

# --- nose (32x32) brick brown, muzzle (64x64) white with whisker dots, belly/paws pale (32x32)
put(192, 128, np.ones((32, 32, 3)) * np.array([122, 72, 58]))
mz = np.ones((64, 64, 3)) * np.array([236, 226, 206])
for (x, y) in [(18, 26), (24, 22), (30, 27), (22, 32), (40, 26), (34, 22), (44, 31)]:
    mz[y - 1:y + 1, x - 1:x + 1] = np.array([150, 120, 100])
put(192, 160, mz[:64, :64] if False else mz[:32*2, :])  # noqa
put(224, 128, np.ones((32, 32, 3)) * CREAM)

# --- leg (64x64): fur getting paler towards the paw at the bottom; tail (64x64): darker tip
w, h = 64, 64
lg = fur(w, h, seed=5)
V4 = ((np.arange(h) + 0.5) / h)[:, None, None]
paw = np.clip((V4 - 0.72) / 0.2, 0, 1)
lg = lg * (1 - paw * 0.7) + CREAM * paw * 0.7
put(0, 128, lg)
tl = fur(w, h, seed=6)
tipd = np.clip((V4 - 0.7) / 0.25, 0, 1)
tl = tl * (1 - tipd * 0.85) + np.array([58, 38, 24]) * tipd * 0.85
for k in (0.35, 0.5, 0.62):  # faint rings
    r = np.clip(1 - np.abs(V4 - k) / 0.03, 0, 1) * 0.35
    tl = tl * (1 - r) + DARK * r
put(64, 128, tl)

out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), 'RGBA')
out.save(sys.argv[1])
