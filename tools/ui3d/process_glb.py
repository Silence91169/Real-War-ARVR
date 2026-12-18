import struct, json, io, os, sys, colorsys
import numpy as np
from PIL import Image

SRC_DIR = 'kenney_blaster/Models/GLB format'
PALETTE_PATH = os.path.join(SRC_DIR, 'Textures/colormap.png')
W = H = 512

def build_palette(warm, cool, emis_rgb, emis_strength, metal, rough, out_dir, name, body_scale=1.0):
    """warm/cool: (hue_deg, sat, val_scale) for each source bucket."""
    src = Image.open(PALETTE_PATH).convert('RGBA')
    a = np.asarray(src).astype(np.float64) / 255.0
    out = np.zeros((H, W, 4), dtype=np.float64)
    mask = Image.new('L', (W, H), 0)
    m = np.zeros((H, W), dtype=np.float64)
    for y in range(H):
        for x in range(W):
            r, g, b, al = a[y, x]
            if al == 0: continue
            h, s, v = colorsys.rgb_to_hsv(r, g, b)
            hd = h * 360.0
            if v < 0.02:  # pure black stays black
                out[y, x] = (0, 0, 0, 1); continue
            if y < 128:
                out[y, x] = (0.0, 0.0, 0.0, 1); continue
            if y < 256 or (y < 384 and s > 0.18):
                # coloured accent cell -> "gradient gunmetal" skin: the top of the colour ramp is
                # the bright accent trim, fading down the ramp into dark gunmetal steel.
                if s < 0.12:
                    hh, ss, vv = 220.0, 0.04, 0.44 * body_scale
                    m[y, x] = 0.0
                else:
                    warm_bucket = (hd < 80.0 or hd > 335.0)
                    tgt = warm if warm_bucket else cool
                    t = max(0.0, min(1.0, (y - 256) / 127.0)) if y >= 256 else 0.0
                    acc = max(0.0, min(1.0, 1.0 - t / 0.62))
                    acc = acc * acc * (3.0 - 2.0 * acc)
                    ar, ag, ab = colorsys.hsv_to_rgb(tgt[0] / 360.0, min(0.95, max(tgt[1], s * 0.9 + 0.06)), min(1.0, v * tgt[2] * (0.50 + 0.48 * acc)))
                    sr, sg, sb = colorsys.hsv_to_rgb(220.0 / 360.0, 0.07, (0.13 + 0.14 * (1.0 - t)) * body_scale)
                    rr = acc * ar + (1.0 - acc) * sr
                    gg = acc * ag + (1.0 - acc) * sg
                    bb = acc * ab + (1.0 - acc) * sb
                    out[y, x] = (rr, gg, bb, 1.0)
                    m[y, x] = acc * acc
                    continue
            elif x < 384:
                # grey / steel body cells -> neutral dark graphite
                hh, ss = 220.0 / 360.0, 0.07
                tv = (v - 0.18) / 0.82
                vv = (0.090 + 0.30 * max(0.0, min(1.0, tv))) * body_scale
                if s < 0.06 and v > 0.9:
                    vv = 0.46 * body_scale; ss = 0.05
            else:
                # brown cells -> dark warm graphite trim
                hh, ss = 30.0 / 360.0, 0.10
                vv = (0.10 + 0.16 * v) * body_scale
            rr, gg, bb = colorsys.hsv_to_rgb(hh, ss, vv)
            out[y, x] = (rr, gg, bb, 1.0)
    base_img = Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8), 'RGBA')
    # emissive mask: white where accent, black else; slight blur for soft glow bleed
    mimg = Image.fromarray((np.clip(m, 0, 1) * 255).astype(np.uint8), 'L').convert('RGB')
    base_png = png_bytes(base_img)
    emis_png = png_bytes(mimg)
    out_path = os.path.join(out_dir, name)
    process_glb(os.path.join(SRC_DIR, {
        'mk17_pulse.glb': 'blaster-g.glb',
        'raptor50.glb': 'blaster-e.glb',
        'hornet9.glb': 'blaster-p.glb',
    }[name]), out_path, base_png, emis_png, emis_rgb, emis_strength, metal, rough)

def png_bytes(im):
    b = io.BytesIO(); im.save(b, 'PNG', optimize=True); return b.getvalue()

def process_glb(src, dst, base_png, emis_png, emis_rgb, emis_strength, metal, rough):
    raw = open(src, 'rb').read()
    magic, ver, length = struct.unpack_from('<4sII', raw, 0)
    off = 12; chunks = []
    while off < length:
        clen, ctype = struct.unpack_from('<II', raw, off); off += 8
        chunks.append([ctype, bytearray(raw[off:off+clen])]); off += clen
    j = json.loads(bytes(chunks[0][1])); binc = chunks[1][1]
    while len(binc) % 4: binc.append(0)

    def append_view(data, target=None):
        nonlocal binc
        while len(binc) % 4: binc.append(0)
        offv = len(binc); binc += data
        bv = {'buffer': 0, 'byteOffset': offv, 'byteLength': len(data)}
        if target: bv['target'] = target
        j['bufferViews'].append(bv); return len(j['bufferViews']) - 1

    bv_base = append_view(base_png)
    bv_emis = append_view(emis_png)
    j.setdefault('images', [])
    j['images'] = [
        {'bufferView': bv_base, 'mimeType': 'image/png', 'name': 'colormap'},
        {'bufferView': bv_emis, 'mimeType': 'image/png', 'name': 'emissive_mask'},
    ]
    j['samplers'] = [{'magFilter': 9729, 'minFilter': 9987, 'wrapS': 10497, 'wrapT': 10497}]
    j['textures'] = [{'sampler': 0, 'source': 0, 'name': 'colormap'}, {'sampler': 0, 'source': 1, 'name': 'emissive'}]
    for mat in j.get('materials', []):
        pbr = mat.setdefault('pbrMetallicRoughness', {})
        bt = pbr.get('baseColorTexture')
        if bt is not None:
            bt['index'] = 0
        pbr['metallicFactor'] = metal
        pbr['roughnessFactor'] = rough
        mat['emissiveTexture'] = {'index': 1}
        mat['emissiveFactor'] = [float(emis_rgb[0]), float(emis_rgb[1]), float(emis_rgb[2])]
        mat.setdefault('extensions', {})['KHR_materials_emissive_strength'] = {'emissiveStrength': float(emis_strength)}
        mat['doubleSided'] = False
    ext = j.setdefault('extensionsUsed', [])
    if 'KHR_materials_emissive_strength' not in ext: ext.append('KHR_materials_emissive_strength')
    j['buffers'][0]['byteLength'] = len(binc)
    jb = json.dumps(j, separators=(',', ':')).encode('utf-8')
    while len(jb) % 4: jb += b' '
    total = 12 + 8 + len(jb) + 8 + len(binc)
    with open(dst, 'wb') as f:
        f.write(struct.pack('<4sII', b'glTF', 2, total))
        f.write(struct.pack('<II', len(jb), 0x4E4F534A)); f.write(jb)
        f.write(struct.pack('<II', len(binc), 0x004E4942)); f.write(bytes(binc))
    print('wrote', dst, total, 'bytes')

os.makedirs('processed', exist_ok=True)
build_palette(warm=(22, 0.86, 0.94), cool=(28, 0.80, 0.90), emis_rgb=(1.00, 0.42, 0.10), emis_strength=0.30, metal=0.55, rough=0.46, out_dir='processed', name='mk17_pulse.glb', body_scale=1.00)
build_palette(warm=(22, 0.86, 0.96), cool=(26, 0.82, 0.92), emis_rgb=(1.00, 0.42, 0.10), emis_strength=0.30, metal=0.55, rough=0.46, out_dir='processed', name='raptor50.glb', body_scale=1.05)
build_palette(warm=(24, 0.82, 0.90), cool=(30, 0.76, 0.86), emis_rgb=(1.00, 0.42, 0.10), emis_strength=0.30, metal=0.55, rough=0.46, out_dir='processed', name='hornet9.glb', body_scale=0.97)
