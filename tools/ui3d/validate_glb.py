"""validate_glb.py — strict offline validator for the forged Real War GLBs.

Checks: GLB container (magic/version/length/chunk alignment), glTF 2.0 JSON structure, bufferView /
accessor bounds & alignment, POSITION min/max truth, finite data, unit normals, outward winding,
index ranges, material model (pbrMetallicRoughness only + optional KHR_materials_emissive_strength),
embedded PNG/JPEG images decodable, no external URIs, and NO forbidden extensions
(Draco / KTX2 / BasisU / meshopt / texture_transform / webp).

Usage: python3 tools/ui3d/validate_glb.py <file.glb> [more.glb ...] [--json out.json]
"""
import hashlib
import io
import json
import os
import struct
import sys

import numpy as np
from PIL import Image

ALLOWED_EXT = {'KHR_materials_emissive_strength'}
FORBIDDEN_SUBSTR = ['draco', 'basisu', 'ktx', 'meshopt', 'mesh_quantization', 'webp', 'texture_transform',
                    'KHR_lights', 'MSFT_', 'EXT_mesh_gpu_instancing']
COMP = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
NCOMP = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4, 'MAT2': 4, 'MAT3': 9, 'MAT4': 16}


def validate(path):
    errs, warns = [], []
    rep = {'file': os.path.basename(path), 'path': path}
    raw = open(path, 'rb').read()
    rep['bytes'] = len(raw)
    rep['sha256'] = hashlib.sha256(raw).hexdigest()
    if len(raw) < 20:
        return {'file': rep['file'], 'ok': False, 'errors': ['file too small']}
    magic, ver, total = struct.unpack_from('<4sII', raw, 0)
    if magic != b'glTF':
        errs.append('bad magic')
    if ver != 2:
        errs.append(f'container version {ver} != 2')
    if total != len(raw):
        errs.append(f'header length {total} != file size {len(raw)}')
    off = 12
    chunks = []
    while off + 8 <= len(raw):
        clen, ctype = struct.unpack_from('<II', raw, off)
        off += 8
        if off + clen > len(raw):
            errs.append('chunk overruns file')
            break
        chunks.append((ctype, raw[off:off + clen]))
        off += clen
        if off % 4:
            errs.append('chunk not 4-byte aligned')
            off += (4 - off % 4) % 4
    if len(chunks) < 2 or chunks[0][0] != 0x4E4F534A or chunks[1][0] != 0x004E4942:
        errs.append('missing JSON/BIN chunk')
        return {'file': rep['file'], 'ok': False, 'errors': errs}
    j = json.loads(chunks[0][1].decode('utf-8'))
    binc = chunks[1][1]
    if len(chunks) > 2:
        warns.append(f'{len(chunks) - 2} extra chunk(s)')

    # asset
    if j.get('asset', {}).get('version') != '2.0':
        errs.append('asset.version != 2.0')
    rep['generator'] = j.get('asset', {}).get('generator', '')

    # extensions
    ext_used = j.get('extensionsUsed', [])
    ext_req = j.get('extensionsRequired', [])
    bad = [e for e in ext_used + ext_req if e not in ALLOWED_EXT]
    if bad:
        errs.append(f'disallowed extensions: {bad}')
    raw_json_lower = bytes(chunks[0][1]).decode('utf-8').lower()
    for kw in ['draco', 'basisu', 'ktx2', 'meshopt', 'texture_transform', 'khr_texture_basisu', 'uri']:
        pass
    for key in ('extensionsRequired',):
        for e in j.get(key, []):
            if 'emissive_strength' in e:
                errs.append('KHR_materials_emissive_strength must not be required')
    rep['extensionsUsed'] = ext_used

    # buffers / bufferViews
    for bi, b in enumerate(j.get('buffers', [])):
        if 'uri' in b:
            errs.append(f'buffer {bi} has external uri')
        if b.get('byteLength', 0) > len(binc):
            errs.append(f'buffer {bi} byteLength exceeds BIN chunk')
    bvs = j.get('bufferViews', [])
    for i, bv in enumerate(bvs):
        o = bv.get('byteOffset', 0)
        l = bv.get('byteLength', 0)
        if o % 4:
            errs.append(f'bufferView {i} offset {o} not 4-byte aligned')
        if o + l > len(binc):
            errs.append(f'bufferView {i} overruns buffer')
        st = bv.get('byteStride')
        if st is not None and (st % 4 or st < 4):
            errs.append(f'bufferView {i} bad byteStride {st}')

    def acc_data(ai):
        a = j['accessors'][ai]
        bv = bvs[a['bufferView']]
        dt = np.dtype(COMP[a['componentType']]).newbyteorder('<')
        nc = NCOMP[a['type']]
        o = bv.get('byteOffset', 0) + a.get('byteOffset', 0)
        if o % dt.itemsize:
            errs.append(f'accessor {ai} offset misaligned')
        count = a['count']
        stride = bv.get('byteStride')
        need = dt.itemsize * nc
        if stride and stride != need:
            arr = np.ndarray((count, nc), dtype=dt, buffer=binc, offset=o, strides=(stride, dt.itemsize))
        else:
            arr = np.frombuffer(binc, dtype=dt, count=count * nc, offset=o).reshape(count, nc)
        return arr, a, bv

    # accessors
    for ai, a in enumerate(j.get('accessors', [])):
        if a['componentType'] not in COMP or a['type'] not in NCOMP:
            errs.append(f'accessor {ai} bad type'); continue
        bv = bvs[a['bufferView']]
        dt = np.dtype(COMP[a['componentType']])
        elem = dt.itemsize * NCOMP[a['type']]
        stride = bv.get('byteStride') or elem
        o = a.get('byteOffset', 0)
        if 'byteOffset' in a and (bv.get('byteOffset', 0) + o) % dt.itemsize:
            errs.append(f'accessor {ai} misaligned offset')
        if a['count'] < 1:
            errs.append(f'accessor {ai} empty')
        if o + stride * (a['count'] - 1) + elem > bv['byteLength']:
            errs.append(f'accessor {ai} overruns its bufferView')
        if 'min' in a or 'max' in a:
            arr, _, _ = acc_data(ai)
            if not np.allclose(arr.min(0), a['min'], atol=1e-6) or not np.allclose(arr.max(0), a['max'], atol=1e-6):
                errs.append(f'accessor {ai} declared min/max mismatch')
    for i, bv in enumerate(bvs):
        if 'target' in bv and bv['target'] not in (34962, 34963):
            errs.append(f'bufferView {i} bad target')

    # images / textures / samplers
    images = j.get('images', [])
    for ii, im in enumerate(images):
        if 'uri' in im:
            errs.append(f'image {ii} uses external uri')
            continue
        if 'bufferView' not in im:
            errs.append(f'image {ii} missing bufferView')
            continue
        if im.get('mimeType') not in ('image/png', 'image/jpeg'):
            errs.append(f'image {ii} mimeType {im.get("mimeType")} not png/jpeg')
        bv = bvs[im['bufferView']]
        data = binc[bv.get('byteOffset', 0):bv.get('byteOffset', 0) + bv['byteLength']]
        try:
            pil = Image.open(io.BytesIO(data)); pil.load()
            rep.setdefault('images', []).append({'name': im.get('name'), 'mime': im.get('mimeType'), 'size': pil.size,
                                                 'mode': pil.mode, 'bytes': len(data)})
        except Exception as ex:
            errs.append(f'image {ii} undecodable: {ex}')
    for ti, t in enumerate(j.get('textures', [])):
        if 'source' not in t or not (0 <= t['source'] < len(images)):
            errs.append(f'texture {ti} bad source')
        if 'sampler' in t and not (0 <= t['sampler'] < len(j.get('samplers', []))):
            errs.append(f'texture {ti} bad sampler')
    for si, s in enumerate(j.get('samplers', [])):
        for k in ('magFilter', 'minFilter'):
            if k in s and s[k] not in (9728, 9729, 9984, 9985, 9986, 9987):
                errs.append(f'sampler {si} bad {k}')

    # materials
    mats = j.get('materials', [])
    rep['materials'] = []
    for mi, m in enumerate(mats):
        pbr = m.get('pbrMetallicRoughness')
        if pbr is None and not any(k in m for k in ('extensions',)):
            errs.append(f'material {mi} missing pbrMetallicRoughness')
        if pbr is not None:
            for tk in ('baseColorTexture', 'metallicRoughnessTexture'):
                if tk in pbr and not (0 <= pbr[tk]['index'] < len(j.get('textures', []))):
                    errs.append(f'material {mi} bad {tk}')
            for fk, lo, hi in (('metallicFactor', 0, 1), ('roughnessFactor', 0, 1)):
                if fk in pbr and not (lo <= pbr[fk] <= hi):
                    errs.append(f'material {mi} {fk} out of range')
            bcf = pbr.get('baseColorFactor', [1, 1, 1, 1])
            if any(not (0 <= x <= 1) for x in bcf):
                errs.append(f'material {mi} baseColorFactor out of range')
            if 'baseColorFactor' in pbr and len(pbr['baseColorFactor']) != 4:
                errs.append(f'material {mi} baseColorFactor len != 4')
        if 'emissiveTexture' in m and not (0 <= m['emissiveTexture']['index'] < len(j.get('textures', []))):
            errs.append(f'material {mi} bad emissiveTexture')
        ef = m.get('emissiveFactor', [0, 0, 0])
        if any(not (0 <= x <= 1) for x in ef):
            errs.append(f'material {mi} emissiveFactor out of range')
        extra_ext = [e for e in m.get('extensions', {}) if e not in ALLOWED_EXT]
        if extra_ext:
            errs.append(f'material {mi} unexpected extensions {extra_ext}')
        rep['materials'].append({
            'name': m.get('name'),
            'baseColorFactor': [round(x, 4) for x in pbr.get('baseColorFactor', [1, 1, 1, 1])] if pbr else None,
            'metallic': pbr.get('metallicFactor', 1.0) if pbr else None,
            'roughness': pbr.get('roughnessFactor', 1.0) if pbr else None,
            'baseColorTexture': 'baseColorTexture' in (pbr or {}),
            'metallicRoughnessTexture': 'metallicRoughnessTexture' in (pbr or {}),
            'emissiveFactor': ef,
            'emissiveStrength': m.get('extensions', {}).get('KHR_materials_emissive_strength', {}).get('emissiveStrength'),
            'doubleSided': m.get('doubleSided', False),
        })

    # nodes / scene
    nodes = j.get('nodes', [])
    meshes = j.get('meshes', [])
    if j.get('scene', 0) >= len(j.get('scenes', [])):
        errs.append('bad scene index')

    def nmat(n):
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

    rep['nodes'] = []
    all_world = []
    tot_tris = tot_verts = 0

    def walk(ni, parent, depth=0):
        nonlocal tot_tris, tot_verts
        n = nodes[ni]
        M = parent @ nmat(n)
        nm = n.get('name', f'node{ni}')
        entry = {'name': nm, 'translation': [round(x, 4) for x in n.get('translation', [0, 0, 0])]}
        if 'mesh' in n:
            mesh = meshes[n['mesh']]
            node_world = []
            nv = nt = 0
            for pi, pr in enumerate(mesh['primitives']):
                attrs = pr['attributes']
                if 'POSITION' not in attrs or 'NORMAL' not in attrs:
                    errs.append(f'node {nm} prim {pi} missing POSITION/NORMAL'); continue
                pos, pa, _ = acc_data(attrs['POSITION'])
                pos = pos.astype(np.float64)
                if pa['componentType'] != 5126 or pa['type'] != 'VEC3':
                    errs.append(f'{nm} prim {pi} POSITION not float VEC3')
                if not np.isfinite(pos).all():
                    errs.append(f'{nm} prim {pi} non-finite positions')
                if 'min' not in pa or 'max' not in pa:
                    errs.append(f'{nm} prim {pi} POSITION accessor lacks min/max')
                nrm, na, _ = acc_data(attrs['NORMAL'])
                nrm = nrm.astype(np.float64)
                nl = np.linalg.norm(nrm, axis=1)
                if abs(nl - 1.0).max() > 2e-2:
                    errs.append(f'{nm} prim {pi} non-unit normals (max dev {abs(nl - 1).max():.3f})')
                if 'TEXCOORD_0' in attrs:
                    uv, _, _ = acc_data(attrs['TEXCOORD_0'])
                    if not np.isfinite(uv).all():
                        errs.append(f'{nm} prim {pi} non-finite uv')
                idx, ia, _ = acc_data(pr['indices'])
                idx = idx.reshape(-1)
                if len(idx) % 3:
                    errs.append(f'{nm} prim {pi} index count not divisible by 3')
                if idx.max() >= len(pos) or idx.min() < 0:
                    errs.append(f'{nm} prim {pi} index out of range')
                if pr.get('mode', 4) != 4:
                    errs.append(f'{nm} prim {pi} non-triangle mode')
                mi = pr.get('material')
                if mi is None or not (0 <= mi < len(mats)):
                    errs.append(f'{nm} prim {pi} bad material')
                F = idx.reshape(-1, 3).astype(np.int64)
                # winding & volume in local coords
                p0, p1, p2 = pos[F[:, 0]], pos[F[:, 1]], pos[F[:, 2]]
                cr = np.cross(p1 - p0, p2 - p0)
                area = 0.5 * np.linalg.norm(cr, axis=1)
                vol = float(np.sum(np.einsum('ij,ij->i', p0, np.cross(p1, p2)))) / 6.0
                fn = cr / np.maximum(2 * area[:, None], 1e-20)
                # normals agreement
                vn = nrm[F].mean(1)
                vn /= np.maximum(np.linalg.norm(vn, axis=1, keepdims=True), 1e-12)
                agree = np.einsum('ij,ij->i', fn, vn)
                frac_ok = float((agree > 0).mean())
                if vol <= 0:
                    errs.append(f'{nm} prim {pi} ({mats[mi].get("name")}) negative signed volume {vol:.3e} (inverted winding)')
                if frac_ok < 0.97:
                    warns.append(f'{nm} prim {pi} ({mats[mi].get("name")}) normal/winding agreement {frac_ok:.2f}')
                if (area < 1e-13).any():
                    warns.append(f'{nm} prim {pi} {int((area < 1e-13).sum())} degenerate tris')
                Pw = pos @ M[:3, :3].T + M[:3, 3]
                node_world.append(Pw)
                all_world.append(Pw)
                nv += len(pos); nt += len(F)
            tot_verts += nv; tot_tris += nt
            entry.update({'mesh': mesh.get('name'), 'verts': nv, 'tris': nt, 'primitives': len(mesh['primitives']),
                          'materials': [mats[pr['material']].get('name') for pr in mesh['primitives'] if 'material' in pr]})
            if node_world:
                A = np.vstack(node_world)
                entry['worldMin'] = [round(float(x), 4) for x in A.min(0)]
                entry['worldMax'] = [round(float(x), 4) for x in A.max(0)]
        rep['nodes'].append(entry)
        ch = n.get('children', [])
        for c in ch:
            if depth > 16:
                errs.append('node hierarchy too deep / cycle'); break
            walk(c, M, depth + 1)

    for s in j.get('scenes', []):
        for ni in s.get('nodes', []):
            walk(ni, np.eye(4))
    if not all_world:
        errs.append('no geometry')
    else:
        A = np.vstack(all_world)
        mn, mx = A.min(0), A.max(0)
        rep['bbox'] = {'min': [round(float(x), 4) for x in mn], 'max': [round(float(x), 4) for x in mx],
                       'half': [round(float(x), 4) for x in (mx - mn) / 2], 'size': [round(float(x), 4) for x in (mx - mn)]}
    # mesh names
    rep['meshes'] = [m.get('name') for m in meshes]
    rep['verts'] = tot_verts
    rep['tris'] = tot_tris
    rep['materialsCount'] = len(mats)
    rep['texturesCount'] = len(j.get('textures', []))
    rep['ok'] = len(errs) == 0
    rep['errors'] = errs
    rep['warnings'] = warns
    return rep


if __name__ == '__main__':
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    out_json = None
    if '--json' in sys.argv:
        out_json = sys.argv[sys.argv.index('--json') + 1]
        args = [a for a in args if a != out_json]
    reps = []
    bad = 0
    for p in args:
        r = validate(p)
        reps.append(r)
        status = 'OK ' if r['ok'] else 'FAIL'
        print(f"[{status}] {r['file']}: {r['bytes']/1024:.0f} KB, verts={r.get('verts')}, tris={r.get('tris')}, "
              f"mats={r.get('materialsCount')}, imgs={len(r.get('images', []))}, ext={r.get('extensionsUsed')}")
        if 'bbox' in r:
            print(f"        bbox min={r['bbox']['min']} max={r['bbox']['max']} half={r['bbox']['half']} sha256={r['sha256'][:16]}…")
        print(f"        nodes={[(n['name'], n.get('tris'), n.get('translation')) for n in r.get('nodes', [])]}")
        for e in r.get('errors', []):
            print('        ERROR:', e); bad += 1
        for w in r.get('warnings', []):
            print('        warn :', w)
    if out_json:
        json.dump(reps, open(out_json, 'w'), indent=1)
    sys.exit(1 if bad else 0)
