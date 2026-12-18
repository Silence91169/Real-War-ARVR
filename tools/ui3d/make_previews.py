"""make_previews.py — renders studio previews, contact sheets and transparent card thumbnails
for the forged GLBs using render_pbr.py (CPU, no GPU / Blender required).

Usage:
  python3 tools/ui3d/make_previews.py --glb-dir app/src/main/assets/models3d --preview-dir <dir> \
      [--thumbs-dir app/src/main/res/drawable-nodpi] [--only mk17|raptor|hornet|drone]
"""
import argparse
import os
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import render_pbr as R

SPECS = {
    'mk17': {
        'glb': 'mk17_pulse.glb', 'name': 'mk17_pulse', 'thumb_res': 'thumb_mk17.png', 'thumb_w': 620,
        'hero': dict(yaw=37.0, pitch=12.0, zoom=1.0, exposure=0.90),
        'thumb': dict(yaw=41.0, pitch=11.0, fov=22.0, zoom=1.02, exposure=0.95),
        'sheet': [
            ('3/4 right', dict(yaw=37.0, pitch=12.0, zoom=1.0, exposure=0.90)),
            ('3/4 left', dict(yaw=-46.0, pitch=12.0, zoom=1.0, exposure=0.90)),
            ('front 3/4 high', dict(yaw=64.0, pitch=26.0, zoom=1.0, exposure=0.90)),
            ('receiver close-up', dict(yaw=28.0, pitch=15.0, zoom=1.9, fov=22.0, target=(0.0, 0.025, 0.055), exposure=0.92)),
        ],
        'closeups': [
            ('mk17_closeup_receiver.png', dict(yaw=28.0, pitch=15.0, zoom=1.9, fov=22.0, target=(0.0, 0.025, 0.055), exposure=0.92)),
            ('mk17_closeup_stock.png', dict(yaw=30.0, pitch=13.0, zoom=2.0, fov=22.0, target=(0.0, 0.03, -0.24), exposure=0.92)),
        ],
    },
    'raptor': {
        'glb': 'raptor50.glb', 'name': 'raptor50', 'thumb_res': 'thumb_raptor.png', 'thumb_w': 680,
        'hero': dict(yaw=36.0, pitch=11.0, zoom=1.0, exposure=0.90),
        'thumb': dict(yaw=42.0, pitch=10.0, fov=21.0, zoom=1.03, exposure=0.95),
        'sheet': [
            ('3/4 right', dict(yaw=36.0, pitch=11.0, zoom=1.0, exposure=0.90)),
            ('3/4 left', dict(yaw=-48.0, pitch=10.0, zoom=1.0, exposure=0.90)),
            ('front 3/4 high', dict(yaw=62.0, pitch=22.0, zoom=1.0, exposure=0.90)),
            ('scope close-up', dict(yaw=40.0, pitch=14.0, zoom=2.15, fov=22.0, target=(0.0, 0.095, 0.025), exposure=0.92)),
        ],
        'closeups': [
            ('raptor_closeup_scope.png', dict(yaw=40.0, pitch=14.0, zoom=2.15, fov=22.0, target=(0.0, 0.095, 0.025), exposure=0.92)),
            ('raptor_closeup_muzzle.png', dict(yaw=44.0, pitch=13.0, zoom=2.0, fov=22.0, target=(0.0, -0.005, 0.42), exposure=0.92)),
        ],
    },
    'hornet': {
        'glb': 'hornet9.glb', 'name': 'hornet9', 'thumb_res': 'thumb_hornet.png', 'thumb_w': 620,
        'hero': dict(yaw=36.0, pitch=12.0, zoom=1.0, exposure=0.90),
        'thumb': dict(yaw=40.0, pitch=11.0, fov=22.0, zoom=1.02, exposure=0.95),
        'sheet': [
            ('3/4 right', dict(yaw=36.0, pitch=12.0, zoom=1.0, exposure=0.90)),
            ('3/4 left', dict(yaw=-48.0, pitch=12.0, zoom=1.0, exposure=0.90)),
            ('front 3/4 high', dict(yaw=62.0, pitch=24.0, zoom=1.0, exposure=0.90)),
            ('shroud / receiver close-up', dict(yaw=42.0, pitch=15.0, zoom=1.95, fov=22.0, target=(0.0, 0.005, 0.085), exposure=0.92)),
        ],
        'closeups': [
            ('hornet_closeup_shroud.png', dict(yaw=42.0, pitch=15.0, zoom=1.95, fov=22.0, target=(0.0, 0.005, 0.085), exposure=0.92)),
            ('hornet_closeup_stock.png', dict(yaw=28.0, pitch=13.0, zoom=2.0, fov=22.0, target=(0.0, 0.015, -0.15), exposure=0.92)),
        ],
    },
    'drone': {
        'glb': 'drone_quad.glb', 'name': 'drone_quad', 'thumb_res': 'thumb_drone.png', 'thumb_w': 620,
        'hero': dict(yaw=38.0, pitch=24.0, zoom=1.0, exposure=0.90),
        'thumb': dict(yaw=38.0, pitch=22.0, fov=22.0, zoom=1.03, exposure=0.95),
        'sheet': [
            ('3/4 front-right high', dict(yaw=38.0, pitch=24.0, zoom=1.0, exposure=0.90)),
            ('3/4 rear-left high', dict(yaw=-46.0, pitch=22.0, zoom=1.0, exposure=0.90)),
            ('front', dict(yaw=80.0, pitch=8.0, zoom=1.0, exposure=0.90)),
            ('sensor / rotor close-up', dict(yaw=34.0, pitch=20.0, zoom=1.9, fov=22.0, target=(0.045, 0.02, 0.065), exposure=0.92)),
        ],
        'closeups': [
            ('drone_closeup_eye.png', dict(yaw=30.0, pitch=14.0, zoom=1.9, fov=22.0, target=(0.01, 0.02, 0.06), exposure=0.92)),
            ('drone_closeup_rotor.png', dict(yaw=52.0, pitch=24.0, zoom=2.0, fov=22.0, target=(0.11, 0.03, 0.11), exposure=0.92)),
        ],
    },
}


def render_view(glb, w, h, spec, ss=2):
    kw = dict(spec)
    target = kw.pop('target', None)
    img, info = R.render(glb, w, h, ss=ss, bg='studio', target=target, **kw)
    out = R.composite_bg(img, 'studio')[..., :3]
    return Image.fromarray(out, 'RGB'), info


def contact_sheet(glb, views, panel_w=980, panel_h=540, ss=2):
    tiles = []
    for (label, spec) in views:
        im, _ = render_view(glb, panel_w, panel_h, spec, ss=ss)
        tiles.append(im)
    W = panel_w * 2 + 6
    H = panel_h * 2 + 6
    sheet = Image.new('RGB', (W, H), (8, 10, 13))
    sheet.paste(tiles[0], (0, 0))
    sheet.paste(tiles[1], (panel_w + 6, 0))
    sheet.paste(tiles[2], (0, panel_h + 6))
    sheet.paste(tiles[3], (panel_w + 6, panel_h + 6))
    return sheet


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--glb-dir', default=os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..',
                                                      'app', 'src', 'main', 'assets', 'models3d'))
    ap.add_argument('--preview-dir', required=True)
    ap.add_argument('--thumbs-dir', default=None)
    ap.add_argument('--only', default=None)
    ap.add_argument('--no-sheets', action='store_true')
    ap.add_argument('--no-thumbs', action='store_true')
    args = ap.parse_args()
    os.makedirs(args.preview_dir, exist_ok=True)
    for key, sp in SPECS.items():
        if args.only and args.only != key:
            continue
        glb = os.path.join(args.glb_dir, sp['glb'])
        name = sp['name']
        # hero
        im, info = render_view(glb, 1400, 720, sp['hero'], ss=2)
        im.save(os.path.join(args.preview_dir, f'{name}_preview.png'))
        print(f'{name}_preview.png', im.size, 'tris rasterized', info['triangles_rasterized'])
        # closeups
        for fname, spec in sp['closeups']:
            im, _ = render_view(glb, 1200, 640, spec, ss=2)
            im.save(os.path.join(args.preview_dir, fname))
            print(' ', fname, im.size)
        # sheet
        if not args.no_sheets:
            sh = contact_sheet(glb, sp['sheet'], panel_w=960, panel_h=520, ss=2)
            sh.save(os.path.join(args.preview_dir, f'{name}_sheet.png'))
            print(' ', f'{name}_sheet.png', sh.size)
        # transparent thumbnail
        if not args.no_thumbs:
            tk = dict(sp['thumb'])
            rgba = R.render_thumb_rgba(glb, 1240, int(1240 / 2.0), ss=2, **tk)
            # trim to content + glow, resize to card width
            a = (rgba[..., 3] * 255).astype(np.uint8)
            ys, xs = np.where(a > 3)
            pad = 14
            x0, x1 = max(0, xs.min() - pad), min(rgba.shape[1], xs.max() + 1 + pad)
            y0, y1 = max(0, ys.min() - pad), min(rgba.shape[0], ys.max() + 1 + pad)
            crop = Image.fromarray((np.clip(rgba[y0:y1, x0:x1], 0, 1) * 255 + 0.5).astype(np.uint8), 'RGBA')
            # crop to aspect ~ 620x330-ish after scaling: scale so width == thumb_w
            tw = sp['thumb_w']
            th = int(round(crop.height * tw / crop.width))
            thumb = crop.resize((tw, th), Image.LANCZOS)
            prev_path = os.path.join(args.preview_dir, f'{sp["thumb_res"]}')
            thumb.save(prev_path, optimize=True)
            print(' ', prev_path, thumb.size, os.path.getsize(prev_path) // 1024, 'KB')
            if args.thumbs_dir:
                res_path = os.path.join(args.thumbs_dir, sp['thumb_res'])
                if key != 'drone':
                    thumb.save(res_path, optimize=True)
                    print('   -> wrote', res_path, os.path.getsize(res_path) // 1024, 'KB')
    # thumbs sheet on dark stage background
    if not args.no_thumbs and not args.only:
        names = ['thumb_mk17.png', 'thumb_raptor.png', 'thumb_hornet.png', 'thumb_drone.png']
        ims = []
        for n in names:
            p = os.path.join(args.preview_dir, n)
            if os.path.exists(p):
                ims.append(Image.open(p).convert('RGBA'))
        if ims:
            W = 760
            H = 80 + sum(int(im.height * (W - 100) / im.width) + 26 for im in ims)
            bg = Image.new('RGBA', (W, H), (12, 14, 18, 255))
            # subtle radial-ish vertical gradient
            arr = np.asarray(bg).astype(np.float32)
            yy = np.linspace(0, 1, H)[:, None]
            arr[..., 0] += (1 - yy) * 10
            arr[..., 1] += (1 - yy) * 12
            arr[..., 2] += (1 - yy) * 16
            bg = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), 'RGBA')
            y = 60
            for im in ims:
                w2 = W - 100
                im2 = im.resize((w2, int(im.height * w2 / im.width)), Image.LANCZOS)
                bg.alpha_composite(im2, (50, y))
                y += im2.height + 26
            bg.convert('RGB').save(os.path.join(args.preview_dir, 'thumbs_sheet.png'))
            print('thumbs_sheet.png', bg.size)


if __name__ == '__main__':
    main()
