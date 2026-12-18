"""render_pbr.py — CPU z-buffer PBR-ish software renderer for the forged GLBs (preview + thumbnails).

Pure numpy + Pillow: perspective camera, backface culling, perspective-correct attributes,
GGX direct lights + analytic studio IBL (matches the Ember Carbon softbox HDRI mood),
emissive + bloom + ACES tone mapping, transparent or studio background, supersampling.

CLI:
  python3 render_pbr.py <model.glb> <out.png> [--yaw 35] [--pitch 14] [--fov 26]
      [--size 1200x640] [--ss 2] [--bg studio|dark|none] [--zoom 1.0] [--exposure 1.05]
"""
import io
import json
import math
import struct
import sys

import numpy as np
from PIL import Image, ImageFilter


# ----------------------------------------------------------------------------------------------
# GLB loader (self-contained; independent of the exporter)
# ----------------------------------------------------------------------------------------------

def _srgb_to_linear(c):
    c = np.asarray(c, np.float32)
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def load_glb(path):
    raw = open(path, 'rb').read()
    magic, ver, total = struct.unpack_from('<4sII', raw, 0)
    off = 12
    chunks = []
    while off < total:
        clen, ctype = struct.unpack_from('<II', raw, off)
        off += 8
        chunks.append((ctype, raw[off:off + clen]))
        off += clen
    j = json.loads(chunks[0][1])
    binc = chunks[1][1]

    def acc(idx):
        a = j['accessors'][idx]
        bv = j['bufferViews'][a['bufferView']]
        o = bv.get('byteOffset', 0) + a.get('byteOffset', 0)
        ncomp = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4, 'MAT4': 16}[a['type']]
        dt = {5120: 'i1', 5121: 'u1', 5122: '<i2', 5123: '<u2', 5125: '<u4', 5126: '<f4'}[a['componentType']]
        stride = bv.get('byteStride')
        if stride and stride != np.dtype(dt).itemsize * ncomp:
            arr = np.ndarray((a['count'], ncomp), dtype=dt, buffer=binc, offset=o, strides=(stride, np.dtype(dt).itemsize))
        else:
            arr = np.frombuffer(binc, dtype=dt, count=a['count'] * ncomp, offset=o).reshape(a['count'], ncomp)
        return arr.astype(np.float64) if a['componentType'] == 5126 else arr

    tex_cache = {}

    def get_tex(tidx, srgb=True):
        key = (tidx, srgb)
        if key in tex_cache:
            return tex_cache[key]
        t = j['textures'][tidx]
        img = j['images'][t['source']]
        bv = j['bufferViews'][img['bufferView']]
        data = binc[bv.get('byteOffset', 0):bv.get('byteOffset', 0) + bv['byteLength']]
        im = Image.open(io.BytesIO(data)).convert('RGB')
        arr = np.asarray(im).astype(np.float32) / 255.0
        if srgb:
            arr = _srgb_to_linear(arr)
        tex_cache[key] = arr
        return arr

    mats = []
    for m in j.get('materials', []):
        pbr = m.get('pbrMetallicRoughness', {})
        em = m.get('emissiveFactor', [0, 0, 0])
        strength = 1.0
        if 'extensions' in m and 'KHR_materials_emissive_strength' in m['extensions']:
            strength = m['extensions']['KHR_materials_emissive_strength']['emissiveStrength']
        mats.append({
            'name': m.get('name', ''),
            'baseColorFactor': np.array(pbr.get('baseColorFactor', [1, 1, 1, 1])[:3], np.float32),
            'metallic': float(pbr.get('metallicFactor', 1.0)),
            'roughness': float(pbr.get('roughnessFactor', 1.0)),
            'baseColorTex': get_tex(pbr['baseColorTexture']['index'], True) if 'baseColorTexture' in pbr else None,
            'mrTex': get_tex(pbr['metallicRoughnessTexture']['index'], False) if 'metallicRoughnessTexture' in pbr else None,
            'emissive': np.array(em, np.float32) * strength,
            'emissiveTex': get_tex(m['emissiveTexture']['index'], True) if 'emissiveTexture' in m else None,
        })

    prims = []

    def node_matrix(n):
        if 'matrix' in n:
            return np.array(n['matrix'], float).reshape(4, 4).T
        M = np.eye(4)
        if 'rotation' in n:
            x, y, z, w = n['rotation']
            M[:3, :3] = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                                  [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                                  [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
        if 'scale' in n:
            M[:3, :3] = M[:3, :3] @ np.diag(n['scale'])
        if 'translation' in n:
            M[:3, 3] = n['translation']
        return M

    def walk(ni, parent, node_name):
        n = j['nodes'][ni]
        M = parent @ node_matrix(n)
        nm = n.get('name', node_name)
        if 'mesh' in n:
            mesh = j['meshes'][n['mesh']]
            for pr in mesh['primitives']:
                pos = acc(pr['attributes']['POSITION']).astype(np.float64)
                nrm = acc(pr['attributes']['NORMAL']).astype(np.float64) if 'NORMAL' in pr['attributes'] else np.zeros_like(pos)
                uv = acc(pr['attributes']['TEXCOORD_0']).astype(np.float64) if 'TEXCOORD_0' in pr['attributes'] else np.zeros((len(pos), 2))
                idx = acc(pr['indices']).astype(np.int64).reshape(-1, 3) if 'indices' in pr else np.arange(len(pos)).reshape(-1, 3)
                P = pos @ M[:3, :3].T + M[:3, 3]
                Nmat = np.linalg.inv(M[:3, :3]).T
                Nn = nrm @ Nmat.T
                Nn = Nn / np.maximum(np.linalg.norm(Nn, axis=1, keepdims=True), 1e-12)
                prims.append({'pos': P, 'nrm': Nn, 'uv': uv, 'idx': idx, 'mat': pr.get('material', 0), 'node': nm})
        for c in n.get('children', []):
            walk(c, M, nm)

    for s in j['scenes']:
        for ni in s['nodes']:
            walk(ni, np.eye(4), '')
    allp = np.vstack([p['pos'] for p in prims])
    return {'prims': prims, 'mats': mats, 'mn': allp.min(0), 'mx': allp.max(0), 'json': j}


# ----------------------------------------------------------------------------------------------
# studio env + lights (view frame: x right, y up, z toward viewer) — Ember Carbon mood
# ----------------------------------------------------------------------------------------------

SOFTBOXES = [
    (np.array([0.0, 1.0, 0.28]), 0.42, np.array([1.00, 0.95, 0.88]), 0.72),    # overhead strip
    (np.array([-0.52, 0.46, 0.72]), 0.30, np.array([1.00, 0.94, 0.86]), 1.25),  # warm key front-left
    (np.array([0.76, 0.20, -0.62]), 0.34, np.array([1.00, 0.42, 0.12]), 1.55),  # ember rim back-right
    (np.array([0.86, 0.02, 0.50]), 0.24, np.array([1.00, 0.60, 0.34]), 0.36),   # warm strip right
    (np.array([-0.72, -0.22, 0.66]), 0.50, np.array([0.55, 0.68, 0.90]), 0.24), # cool fill low-left
    (np.array([-0.45, 0.08, -0.89]), 0.30, np.array([1.00, 0.38, 0.14]), 0.42), # ember kicker back-left
    (np.array([0.10, -0.95, 0.25]), 0.60, np.array([0.40, 0.30, 0.24]), 0.16),  # floor bounce
]
SOFTBOXES = [(d / np.linalg.norm(d), s, c, i) for d, s, c, i in SOFTBOXES]

DIR_LIGHTS = [
    (np.array([-0.45, 0.55, 0.70]), np.array([1.00, 0.96, 0.90]), 1.75),
    (np.array([0.70, 0.05, 0.55]), np.array([0.65, 0.78, 1.00]), 0.50),
    (np.array([0.30, 0.30, -0.90]), np.array([1.00, 0.55, 0.25]), 1.35),
    (np.array([0.0, 0.95, 0.20]), np.array([0.90, 0.95, 1.00]), 0.65),
]
DIR_LIGHTS = [(d / np.linalg.norm(d), c, i) for d, c, i in DIR_LIGHTS]


def eval_env(Rv, rough):
    Rv = np.asarray(Rv, np.float64)
    rough = np.asarray(rough, np.float64)
    up = np.clip(Rv[:, 1] * 0.5 + 0.5, 0, 1)
    col = (0.020 + 0.070 * up)[:, None] * np.array([1.0, 0.94, 0.88])[None, :]
    col = col + (0.030 * np.clip(-Rv[:, 1], 0, 1))[:, None] * np.array([1.0, 0.72, 0.5])[None, :]
    for (d, sig, c, inten) in SOFTBOXES:
        cosang = np.clip(Rv @ d, -1.0, 1.0)
        ang = np.arccos(cosang)
        se = np.sqrt(sig * sig + (rough * 1.55) ** 2)
        g = np.exp(-(ang / se) ** 2)
        e = (sig / se) ** 1.4
        col = col + (g * e * inten)[:, None] * c[None, :]
    return col


# ----------------------------------------------------------------------------------------------
# rasterizer + shading
# ----------------------------------------------------------------------------------------------

def _sample(tex, u, v):
    H, W = tex.shape[:2]
    x = (u % 1.0) * W - 0.5
    y = (v % 1.0) * H - 0.5
    x0 = np.floor(x).astype(np.int64)
    y0 = np.floor(y).astype(np.int64)
    fx = (x - x0).astype(np.float32)[:, None]
    fy = (y - y0).astype(np.float32)[:, None]
    x0 %= W
    x1 = (x0 + 1) % W
    y0 %= H
    y1 = (y0 + 1) % H
    a = tex[y0, x0] * (1 - fx) + tex[y0, x1] * fx
    b = tex[y1, x0] * (1 - fx) + tex[y1, x1] * fx
    return a * (1 - fy) + b * fy


def _box_blur(a, r, passes=3):
    out = a.astype(np.float64)
    for _ in range(passes):
        for axis in (0, 1):
            if r <= 0:
                continue
            pad = [(0, 0)] * out.ndim
            pad[axis] = (r + 1, r)
            p = np.pad(out, pad, mode='constant')
            cs = np.concatenate([np.zeros_like(np.take(p, [0], axis=axis)), np.cumsum(p, axis=axis, dtype=np.float64)], axis=axis)
            n = out.shape[axis]
            if axis == 0:
                out = (cs[2 * r + 1:2 * r + 1 + n] - cs[:n]) / (2 * r + 1)
            else:
                out = (cs[:, 2 * r + 1:2 * r + 1 + n] - cs[:, :n]) / (2 * r + 1)
    return out


def render(glb, width=1100, height=560, yaw=38.0, pitch=15.0, fov=24.0, ss=2, bg='studio',
           zoom=1.0, exposure=1.05, target=None, bloom=True, backface_cull=True, margin=1.10, probe=None):
    """Render one view. yaw=0 is profile from +X (right side), yaw=+90 looks at the muzzle (+Z).
    Returns (float RGBA (H,W,4) sRGB 0..1, info dict)."""
    model = load_glb(glb)
    mn, mx = model['mn'], model['mx']
    ctr = (mn + mx) / 2 if target is None else np.asarray(target, float)
    rad = float(np.linalg.norm((mx - mn) / 2))
    W, H = int(width * ss), int(height * ss)
    aspect = width / float(height)
    yaw_r, pitch_r = math.radians(yaw), math.radians(pitch)
    d_cam = np.array([math.cos(pitch_r) * math.cos(yaw_r), math.sin(pitch_r), math.cos(pitch_r) * math.sin(yaw_r)])
    half_v = math.radians(fov) / 2
    half_h = math.atan(math.tan(half_v) * aspect)
    # exact vertex-based fit: camera sits along d_cam from `ctr` so all vertices fill `margin` of the frame
    F = -d_cam / np.linalg.norm(d_cam)
    Rc = np.cross(F, np.array([0.0, 1.0, 0.0]))
    Rc /= np.linalg.norm(Rc)
    Uc = np.cross(Rc, F)
    fpx = (H / 2.0) / math.tan(half_v)
    allp = np.vstack([p['pos'] for p in model['prims']])
    relc = allp - ctr
    ax = np.abs(relc @ Rc)
    ay = np.abs(relc @ Uc)
    az = relc @ F
    fill = 0.90 * margin
    Dx = float((ax / (math.tan(half_h) * fill) - az).max())
    Dy = float((ay / (math.tan(half_v) * fill) - az).max())
    dist = max(Dx, Dy) / zoom
    cam = ctr + d_cam * dist

    zbuf = np.full((H, W), np.inf, np.float32)
    nbuf = np.zeros((H, W, 3), np.float32)
    ubuf = np.zeros((H, W, 2), np.float32)
    mbuf = np.full((H, W), -1, np.int32)

    ntri = 0
    nculled = 0
    for pr in model['prims']:
        rel = pr['pos'] - cam
        xc = rel @ Rc
        yc = rel @ Uc
        zc = rel @ F
        nc = np.stack([pr['nrm'] @ Rc, pr['nrm'] @ Uc, pr['nrm'] @ F], 1)
        idx_all = pr['idx']
        zv = zc[idx_all]
        valid = (zv > 0.05).all(axis=1)
        p0 = np.stack([xc[idx_all[:, 0]], yc[idx_all[:, 0]], zc[idx_all[:, 0]]], 1)
        p1 = np.stack([xc[idx_all[:, 1]], yc[idx_all[:, 1]], zc[idx_all[:, 1]]], 1)
        p2 = np.stack([xc[idx_all[:, 2]], yc[idx_all[:, 2]], zc[idx_all[:, 2]]], 1)
        gn = np.cross(p1 - p0, p2 - p0)
        facing = gn[:, 2] < 0  # outwards toward camera
        keep = valid & facing if backface_cull else valid
        nculled += int((valid & ~facing).sum())
        sx = W / 2.0 + (xc / zc) * fpx
        sy = H / 2.0 - (yc / zc) * fpx
        uv, mat = pr['uv'], pr['mat']
        for t in np.nonzero(keep)[0]:
            i0, i1, i2 = idx_all[t]
            x0, y0, x1, y1, x2, y2 = sx[i0], sy[i0], sx[i1], sy[i1], sx[i2], sy[i2]
            area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0)
            if abs(area) < 1e-9:
                continue
            bx0 = max(int(math.floor(min(x0, x1, x2))), 0)
            bx1 = min(int(math.ceil(max(x0, x1, x2))), W - 1)
            by0 = max(int(math.floor(min(y0, y1, y2))), 0)
            by1 = min(int(math.ceil(max(y0, y1, y2))), H - 1)
            if bx0 > bx1 or by0 > by1:
                continue
            px = np.arange(bx0, bx1 + 1) + 0.5
            py = np.arange(by0, by1 + 1) + 0.5
            X, Y = np.meshgrid(px, py)
            inv_area = 1.0 / area
            w0 = ((x1 - X) * (y2 - Y) - (y1 - Y) * (x2 - X)) * inv_area
            w1 = ((x2 - X) * (y0 - Y) - (y2 - Y) * (x0 - X)) * inv_area
            w2 = 1.0 - w0 - w1
            inside = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4)
            if not inside.any():
                continue
            ww0, ww1, ww2 = w0 / zc[i0], w1 / zc[i1], w2 / zc[i2]
            invz = ww0 + ww1 + ww2
            depth = 1.0 / invz
            zsub = zbuf[by0:by1 + 1, bx0:bx1 + 1]
            m = inside & (depth < zsub)
            if not m.any():
                continue
            zsub[m] = depth[m]
            ys, xs = np.nonzero(m)
            ys += by0
            xs += bx0
            iw = invz[m]
            a0 = ww0[m] / iw
            a1 = ww1[m] / iw
            a2 = ww2[m] / iw
            mbuf[ys, xs] = mat | (0x10000 if not facing[t] else 0)
            nbuf[ys, xs] = a0[:, None] * nc[i0] + a1[:, None] * nc[i1] + a2[:, None] * nc[i2]
            ubuf[ys, xs] = a0[:, None] * uv[i0] + a1[:, None] * uv[i1] + a2[:, None] * uv[i2]
            ntri += 1

    cov = mbuf >= 0
    ys, xs = np.nonzero(cov)
    out = np.zeros((H, W, 4), np.float32)
    info = {'triangles_rasterized': ntri, 'culled': nculled, 'radius': rad, 'pixels': int(len(ys))}
    if len(ys) == 0:
        return out.reshape(height, ss, width, ss, 4).mean(axis=(1, 3)), info

    zc_p = zbuf[ys, xs].astype(np.float64)
    xc_p = (xs + 0.5 - W / 2.0) / fpx * zc_p
    yc_p = -(ys + 0.5 - H / 2.0) / fpx * zc_p
    Vv = np.stack([-xc_p, -yc_p, -zc_p], 1)      # toward camera (view frame)
    Pw = cam[None, :] + xc_p[:, None] * Rc[None, :] + yc_p[:, None] * Uc[None, :] + zc_p[:, None] * F[None, :]
    Vw = cam[None, :] - Pw
    Vw /= np.linalg.norm(Vw, axis=1, keepdims=True)

    nv = nbuf[ys, xs].astype(np.float64)
    nv /= np.maximum(np.linalg.norm(nv, axis=1, keepdims=True), 1e-12)
    two_sided = (mbuf[ys, xs] & 0x10000) != 0
    flip = two_sided & (np.einsum('ij,ij->i', nv, Vv) < 0)
    nv[flip] = -nv[flip]
    NdotV = np.clip(np.einsum('ij,ij->i', nv, Vv), 1e-4, 1.0)

    mid = (mbuf[ys, xs] & 0xFFFF).astype(np.int64)
    uv = ubuf[ys, xs].astype(np.float32)
    npix = len(mid)
    base = np.zeros((npix, 3), np.float32)
    metal = np.zeros(npix, np.float32)
    rough = np.zeros(npix, np.float32)
    emis = np.zeros((npix, 3), np.float32)
    for mi, m in enumerate(model['mats']):
        sel = np.nonzero(mid == mi)[0]
        if len(sel) == 0:
            continue
        u, v = uv[sel, 0], uv[sel, 1]
        bc = np.tile(m['baseColorFactor'][None, :], (len(sel), 1)).astype(np.float32)
        if m['baseColorTex'] is not None:
            bc = bc * _sample(m['baseColorTex'], u, v)
        if m['mrTex'] is not None:
            mr = _sample(m['mrTex'], u, v)
            mt = m['metallic'] * mr[:, 2]
            rg = m['roughness'] * mr[:, 1]
        else:
            mt = np.full(len(sel), m['metallic'], np.float32)
            rg = np.full(len(sel), m['roughness'], np.float32)
        base[sel] = bc
        metal[sel] = mt
        rough[sel] = rg
        e = m['emissive']
        if np.any(e > 0):
            ev = np.tile(e[None, :], (len(sel), 1)).astype(np.float32)
            if m['emissiveTex'] is not None:
                ev = ev * _sample(m['emissiveTex'], u, v)
            emis[sel] = ev
    rough = np.clip(rough, 0.035, 1.0)
    metal = np.clip(metal, 0.0, 1.0)

    col = np.zeros((npix, 3), np.float64)
    F0 = 0.04 * (1 - metal[:, None]) + base * metal[:, None]
    diff_col = base * (1 - metal[:, None])
    col_direct = np.zeros((npix, 3), np.float64)

    # direct lights (Cook-Torrance GGX)
    for (L, lc, li) in DIR_LIGHTS:
        NdotL = np.clip(nv @ L, 0.0, 1.0)
        Hv = L[None, :] + Vv
        Hv /= np.linalg.norm(Hv, axis=1, keepdims=True)
        NdotH = np.clip(np.einsum('ij,ij->i', nv, Hv), 0.0, 1.0)
        VdotH = np.clip(np.einsum('ij,ij->i', Hv, Vv), 0.0, 1.0)
        a = rough * rough
        a2 = a * a
        denom = NdotH * NdotH * (a2 - 1.0) + 1.0
        D = a2 / (math.pi * denom * denom + 1e-9)
        k = (rough + 1.0) ** 2 / 8.0
        G = (NdotV / (NdotV * (1 - k) + k)) * (NdotL / (NdotL * (1 - k) + k))
        Fh = F0 + (1 - F0) * ((1 - VdotH) ** 5)[:, None]
        spec = (D * G / (4 * np.maximum(NdotL * NdotV, 1e-4)))[:, None] * Fh
        kd = (1 - Fh) * diff_col
        col_direct += (kd + spec) * (lc * li)[None, :] * NdotL[:, None]
    col += col_direct

    # environment specular (split-sum approximation)
    Rv = 2.0 * np.einsum('ij,ij->i', nv, Vv)[:, None] * nv - Vv
    env_s = eval_env(Rv, rough)
    r2 = rough * rough
    c0 = np.array([-1.0, -0.0275, -0.572, 0.022])
    c1 = np.array([1.0, 0.0425, 1.04, -0.04])
    rrr = r2[:, None] * c0[None, :] + c1[None, :]
    a004 = np.minimum(rrr[:, 0:1] * rrr[:, 0:1], np.exp2(-9.28 * NdotV)[:, None]) * rrr[:, 0:1] + rrr[:, 1:2]
    AB = np.concatenate([-1.04 * a004 + rrr[:, 2:3], 1.04 * a004 + rrr[:, 3:4]], axis=1)
    col_envspec = env_s * (F0 * AB[:, 0:1] + AB[:, 1:2]) * 0.42
    col += col_envspec

    # environment diffuse
    env_d = eval_env(nv, np.ones(npix))
    col_envdiff = diff_col * env_d * 0.50
    col += col_envdiff

    # emissive
    col += emis.astype(np.float64)
    info['dbg'] = {'base': base.mean(0).round(4).tolist(), 'col_before_ao': col.mean(0).round(4).tolist(),
                   'emis': emis.mean(0).round(4).tolist(), 'direct': col_direct.mean(0).round(4).tolist(),
                   'spec': col_envspec.mean(0).round(4).tolist(), 'envdiff': col_envdiff.mean(0).round(4).tolist(),
                   'maxcol': col.max(0).round(3).tolist(), 'NdotV_mean': float(NdotV.mean())}

    # screen-space cavity AO from view depth (cheap, adds contact definition)
    # sample 8 neighbours at 3 radii in view-space z; darker when neighbours are closer
    zmap = zbuf
    occ = np.zeros(len(ys), np.float64)
    rad_ss = max(2, int(2.5 * ss))
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, 1), (1, -1), (-1, -1)):
        xs2 = np.clip(xs + dx * rad_ss, 0, W - 1)
        ys2 = np.clip(ys + dy * rad_ss, 0, H - 1)
        dz = zc_p - zmap[ys2, xs2].astype(np.float64)
        # neighbour closer (dz > 0) within a modest depth range -> occlusion
        occ += np.clip(dz / (0.035 * rad_ss), 0.0, 1.0) * (dz > 0)
    ao = np.clip(1.0 - 0.085 * occ, 0.55, 1.0)
    col *= ao[:, None]

    if probe is not None:
        px, py = int(probe[0] * ss), int(probe[1] * ss)
        k = np.argmin((ys - py) ** 2 + (xs - px) ** 2)
        info['probe'] = {'pix': (int(xs[k]), int(ys[k])), 'mat': model['mats'][int(mid[k])]['name'],
                         'base': base[k].round(3).tolist(), 'metal': float(metal[k]), 'rough': float(rough[k]),
                         'n': nv[k].round(3).tolist(), 'V': Vv[k].round(3).tolist(),
                         'col': col[k].round(3).tolist(), 'direct': col_direct[k].round(3).tolist(),
                         'spec': col_envspec[k].round(3).tolist(), 'envdiff': col_envdiff[k].round(3).tolist(),
                         'emis': emis[k].round(3).tolist(), 'ao': float(ao[k])}
    # HDR frame -> bloom -> exposure + ACES
    hdr = np.zeros((H, W, 3), np.float64)
    hdr[ys, xs] = np.maximum(col, 0.0)
    if bloom:
        hot = np.clip(hdr - 1.0, 0.0, 40.0)
        if hot.max() > 0.02:
            # downsample by 4 (block sum)
            hh, ww = H // 4 * 4, W // 4 * 4
            small = hot[:hh, :ww].reshape(hh // 4, 4, ww // 4, 4, 3).mean(axis=(1, 3))
            r = max(2, int(round(3.2 * ss / 2)))
            bl = _box_blur(small, r, passes=3)
            bh, bw = bl.shape[:2]
            yf = np.clip((np.arange(H) + 0.5) / (H / bh) - 0.5, 0, bh - 1.001)
            xf = np.clip((np.arange(W) + 0.5) / (W / bw) - 0.5, 0, bw - 1.001)
            y0 = yf.astype(int); x0 = xf.astype(int)
            fy = (yf - y0)[:, None, None]
            fx = (xf - x0)[None, :, None]
            up = (bl[y0][:, x0] * (1 - fx) + bl[y0][:, x0 + 1] * fx) * (1 - fy) + \
                 (bl[y0 + 1][:, x0] * (1 - fx) + bl[y0 + 1][:, x0 + 1] * fx) * fy
            hdr = hdr + up * 0.62

    x = hdr[ys, xs] * exposure
    tm = (x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14)
    tm = np.clip(tm, 0.0, 1.0)
    srgb = np.where(tm <= 0.0031308, tm * 12.92, 1.055 * np.power(tm, 1 / 2.4) - 0.055)
    out[ys, xs, :3] = srgb
    out[ys, xs, 3] = 1.0
    out = out.reshape(height, ss, width, ss, 4).mean(axis=(1, 3))
    return out, info


def composite_bg(img, mode='studio'):
    """img: float RGBA (H,W,4) straight alpha in sRGB 0..1 -> uint8 array (RGB or RGBA)."""
    H, W = img.shape[:2]
    if mode == 'none':
        return (np.clip(img, 0, 1) * 255 + 0.5).astype(np.uint8)
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    u = xx / W - 0.5
    v = yy / H - 0.44
    if mode == 'studio':
        r = np.sqrt((u * 1.15) ** 2 + (v * 1.55) ** 2)
        top = np.array([0.120, 0.140, 0.172])
        bot = np.array([0.050, 0.058, 0.074])
        grad = np.clip((yy / H), 0, 1)[..., None]
        bgc = top * (1 - grad) + bot * grad
        spot = np.exp(-(r / 0.42) ** 2)[..., None]
        bgc = bgc * (0.52 + 0.68 * spot)
        glow = np.exp(-(((u - 0.28) / 0.42) ** 2 + ((v - 0.30) / 0.26) ** 2))[..., None]
        bgc = bgc + glow * np.array([0.22, 0.080, 0.022]) * 0.5
    elif mode == 'dark':
        r = np.sqrt(u ** 2 + v ** 2)
        bgc = np.array([0.030, 0.035, 0.045]) * (0.5 + 0.7 * np.exp(-(r / 0.5) ** 2))[..., None]
    else:
        bgc = np.zeros((H, W, 3))
    a = img[..., 3:4]
    rgb = img[..., :3] * a + bgc * (1 - a)
    out = np.ones((H, W, 4), np.float32)
    out[..., :3] = np.clip(rgb, 0, 1)
    return (out * 255 + 0.5).astype(np.uint8)


def render_thumb_rgba(glb, width=1100, height=560, yaw=38.0, pitch=13.0, fov=23.0, ss=2, zoom=1.0, target=None,
                      exposure=1.12):
    """Transparent RGBA render with a soft dark-ember drop glow underlay (matches the old thumbnail look)."""
    img, _ = render(glb, width, height, yaw=yaw, pitch=pitch, fov=fov, ss=ss, bg='none', zoom=zoom,
                    exposure=exposure, target=target)
    a = img[..., 3]
    a8 = Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8), 'L')
    H, W = a.shape
    blur = np.asarray(a8.filter(ImageFilter.GaussianBlur(radius=max(8, W * 0.017)))).astype(np.float32) / 255.0
    blur2 = np.asarray(a8.filter(ImageFilter.GaussianBlur(radius=max(4, W * 0.007)))).astype(np.float32) / 255.0
    glow = np.zeros((H, W, 4), np.float32)
    glow[..., 0] = 0.34
    glow[..., 1] = 0.16
    glow[..., 2] = 0.075
    glow[..., 3] = np.clip(blur * 0.42 + blur2 * 0.16, 0, 1) * 0.82
    sa = img[..., 3:4]
    ga = glow[..., 3:4]
    oa = sa + ga * (1 - sa)
    rgb = (img[..., :3] * sa + glow[..., :3] * ga * (1 - sa)) / np.maximum(oa, 1e-6)
    out = np.zeros_like(img)
    out[..., :3] = rgb
    out[..., 3:4] = oa
    return out


def save_trim(rgba, path, maxw, pad=8, alpha_thresh=8):
    a = (rgba[..., 3] * 255).astype(np.uint8)
    ys, xs = np.where(a > alpha_thresh)
    H, W = a.shape
    x0, x1 = max(0, xs.min() - pad), min(W, xs.max() + 1 + pad)
    y0, y1 = max(0, ys.min() - pad), min(H, ys.max() + 1 + pad)
    im = Image.fromarray((np.clip(rgba, 0, 1) * 255 + 0.5).astype(np.uint8), 'RGBA').crop((x0, y0, x1, y1))
    if im.width > maxw:
        im = im.resize((maxw, int(round(im.height * maxw / im.width))), Image.LANCZOS)
    im.save(path, optimize=True)
    return im.size


if __name__ == '__main__':
    import argparse
    ap = argparse.ArgumentParser()
    ap.add_argument('glb')
    ap.add_argument('out')
    ap.add_argument('--yaw', type=float, default=38.0)
    ap.add_argument('--pitch', type=float, default=15.0)
    ap.add_argument('--fov', type=float, default=24.0)
    ap.add_argument('--size', default='1100x560')
    ap.add_argument('--ss', type=int, default=2)
    ap.add_argument('--bg', default='studio')
    ap.add_argument('--zoom', type=float, default=1.0)
    ap.add_argument('--exposure', type=float, default=1.05)
    args = ap.parse_args()
    w, h = [int(x) for x in args.size.lower().split('x')]
    img, info = render(args.glb, w, h, yaw=args.yaw, pitch=args.pitch, fov=args.fov, ss=args.ss, bg=args.bg,
                       zoom=args.zoom, exposure=args.exposure)
    out = composite_bg(img, args.bg)
    if args.bg != 'none':
        out = out[..., :3]
        Image.fromarray(out, 'RGB').save(args.out)
    else:
        Image.fromarray(out, 'RGBA').save(args.out)
    print('wrote', args.out, out.shape, info)
