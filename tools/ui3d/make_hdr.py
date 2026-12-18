"""UI v3 — Ember Carbon studio HDRI (procedural, original).
Neutral dark-graphite dome + warm white key + ember softboxes (no cyan/green/magenta),
so graphite weapons pick up warm ember/white specular highlights instead of cool tints.
Usage: python3 make_hdr.py studio_v3.hdr   then:
  cmgen --deploy=out_v3 --format=ktx --size=256 --ibl-samples=512 studio_v3.hdr
  -> out_v3/out_v3_ibl.ktx => app/src/main/assets/env/studio_ibl.ktx
"""
import numpy as np, sys
W, H = 1024, 512
u = (np.arange(W) + 0.5) / W
v = (np.arange(H) + 0.5) / H
U, V = np.meshgrid(u, v)
lon = U * 2 * np.pi - np.pi
lat = (0.5 - V) * np.pi
img = np.zeros((H, W, 3), dtype=np.float64)
t = np.clip((lat + np.pi / 2) / np.pi, 0, 1)
horizon = np.exp(-((lat - 0.02) / 0.28) ** 2)
base = np.zeros((H, W, 3))
base[..., 0] = 0.012 + 0.022 * t + 0.050 * horizon
base[..., 1] = 0.010 + 0.019 * t + 0.042 * horizon
base[..., 2] = 0.009 + 0.016 * t + 0.036 * horizon
img += base

def softbox(lon0_deg, lon1_deg, lat0_deg, lat1_deg, color, inten, feather=2.5):
    lon0, lon1 = np.radians(lon0_deg), np.radians(lon1_deg)
    la0, la1 = np.radians(lat0_deg), np.radians(lat1_deg)
    fw = np.radians(feather)
    def edge(x, a, b, f):
        return np.clip((x - a) / f, 0, 1) * np.clip((b - x) / f, 0, 1)
    m = edge(lon, lon0, lon1, fw) * edge(lat, la0, la1, fw)
    m = m * m * (3 - 2 * m)
    for c in range(3):
        img[..., c] += color[c] * inten * m

def hotspot(lon_deg, lat_deg, radius_deg, color, inten):
    lo, la = np.radians(lon_deg), np.radians(lat_deg)
    r = np.radians(radius_deg)
    d = np.arccos(np.clip(np.sin(lat) * np.sin(la) + np.cos(lat) * np.cos(la) * np.cos(lon - lo), -1, 1))
    m = np.exp(-(d / r) ** 2 * 2.2)
    for c in range(3):
        img[..., c] += color[c] * inten * m

# overhead warm-white strip
softbox(70, 290, 48, 72, (1.0, 0.93, 0.86), 10.0, 6)
# warm key softbox front-left
softbox(-55, -5, 8, 40, (1.0, 0.90, 0.80), 24.0, 4)
# ember rim back-right
softbox(150, 215, 12, 46, (1.0, 0.44, 0.13), 22.0, 5)
# warm soft strip right
softbox(285, 320, -6, 34, (0.95, 0.60, 0.40), 8.0, 4)
# low warm fill left-front
softbox(-110, -70, -40, -8, (0.90, 0.50, 0.28), 4.0, 5)
# thin ember kicker
softbox(120, 150, -4, 22, (1.0, 0.34, 0.14), 7.5, 3)
# sparkle hotspots
hotspot(-28, 32, 2.2, (1, 0.98, 0.94), 85)
hotspot(178, 38, 2.6, (1, 0.70, 0.42), 60)
hotspot(300, 22, 1.8, (1, 0.82, 0.66), 50)
hotspot(40, 62, 3.0, (1, 0.95, 0.88), 55)
hotspot(-95, -20, 2.2, (1, 0.62, 0.36), 30)
# warm floor bounce
floor = np.clip((-lat - 0.6) / 0.9, 0, 1)
img[..., 0] += floor * 0.032
img[..., 1] += floor * 0.016
img[..., 2] += floor * 0.008

def to_rgbe(im):
    rgb = np.maximum(im, 1e-32)
    m = np.max(rgb, axis=-1)
    e = np.clip(np.floor(np.log2(m)).astype(np.int32) + 1, -128, 127)
    scale = np.ldexp(1.0, -e) * 256.0
    out = np.zeros((H, W, 4), dtype=np.uint8)
    out[..., :3] = np.clip(rgb * scale[..., None], 0, 255).astype(np.uint8)
    out[..., 3] = (e + 128).astype(np.uint8)
    return out

rgbe = to_rgbe(img)
out = sys.argv[1] if len(sys.argv) > 1 else 'studio_v3.hdr'
with open(out, 'wb') as f:
    f.write(b"#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n")
    f.write(f"-Y {H} +X {W}\n".encode())
    f.write(rgbe.tobytes())
print('wrote', out, 'max', round(float(img.max()), 2), 'mean', [round(float(x), 3) for x in img.mean(axis=(0, 1))])
