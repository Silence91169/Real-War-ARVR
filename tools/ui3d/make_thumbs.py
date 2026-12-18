"""Software-render transparent PNG thumbnails from the processed GLBs (no GPU needed).
Usage: python3 tools/ui3d/make_thumbs.py <workdir containing processed/ and kenney_blaster/>
Outputs thumb_mk17.png, thumb_raptor.png, thumb_hornet.png, art_target.png into <workdir>/out_art/.
"""
import os, sys
from PIL import Image
import numpy as np
from softrender import render_glb

def save_trim(im, path, maxw, pad=8):
    a = np.asarray(im); ys, xs = np.where(a[..., 3] > 8)
    x0, x1, y0, y1 = max(0, xs.min() - pad), min(im.width, xs.max() + pad), max(0, ys.min() - pad), min(im.height, ys.max() + pad)
    c = im.crop((x0, y0, x1, y1))
    if c.width > maxw:
        c = c.resize((maxw, int(c.height * maxw / c.width)), Image.LANCZOS)
    c.save(path); print(path, c.size)

if __name__ == '__main__':
    wd = sys.argv[1] if len(sys.argv) > 1 else '.'
    out = os.path.join(wd, 'out_art'); os.makedirs(out, exist_ok=True)
    os.chdir(wd)
    save_trim(render_glb('processed/mk17_pulse.glb', out_size=(900, 440), yaw_deg=60, pitch_deg=-12, glow=True), f'{out}/thumb_mk17.png', 620)
    save_trim(render_glb('processed/raptor50.glb', out_size=(1100, 360), yaw_deg=62, pitch_deg=-9, glow=True), f'{out}/thumb_raptor.png', 680)
    save_trim(render_glb('processed/hornet9.glb', out_size=(900, 440), yaw_deg=60, pitch_deg=-12, glow=True), f'{out}/thumb_hornet.png', 620)
    save_trim(render_glb('kenney_blaster/Models/GLB format/target-detail.glb', out_size=(620, 560), yaw_deg=76, pitch_deg=-6, glow=True), f'{out}/art_target.png', 520)
