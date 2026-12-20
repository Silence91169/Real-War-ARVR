"""forge.py — small procedural PBR mesh + GLB authoring toolkit for Real War weapons/drones.

Only depends on numpy + Pillow. Everything produced is original geometry (or derived from
Kenney CC0 bases in build_models.py) with embedded PNG textures and plain glTF 2.0
pbrMetallicRoughness materials (optionally KHR_materials_emissive_strength).
No Draco / KTX2 / meshopt / external URIs.
"""
import io
import json
import math
import struct

import numpy as np
from PIL import Image

# ----------------------------------------------------------------------------------------------
# colour helpers
# ----------------------------------------------------------------------------------------------

def _lin(c):
    c = c / 255.0
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def srgb(hex_str, a=1.0):
    """'#RRGGBB' -> linear RGBA list."""
    h = hex_str.lstrip('#')
    return [_lin(int(h[0:2], 16)), _lin(int(h[2:4], 16)), _lin(int(h[4:6], 16)), float(a)]


def srgb3(hex_str):
    return srgb(hex_str)[:3]


def png_bytes(im, optimize=True):
    b = io.BytesIO()
    im.save(b, 'PNG', optimize=optimize)
    return b.getvalue()


# ----------------------------------------------------------------------------------------------
# 2D polygon helpers
# ----------------------------------------------------------------------------------------------

def poly_area(p):
    p = np.asarray(p, float)
    return 0.5 * float(np.sum(p[:, 0] * np.roll(p[:, 1], -1) - np.roll(p[:, 0], -1) * p[:, 1]))


def poly_ccw(p):
    p = np.asarray(p, float)
    return p if poly_area(p) > 0 else p[::-1].copy()


def offset_poly(p, d):
    """Inset a CCW polygon by d (miter offset along inward bisectors)."""
    p = np.asarray(p, float)
    prev = np.roll(p, 1, axis=0)
    nxt = np.roll(p, -1, axis=0)
    e1 = p - prev
    e2 = nxt - p
    n1 = np.stack([-e1[:, 1], e1[:, 0]], 1)
    l1 = np.linalg.norm(n1, axis=1, keepdims=True)
    n2 = np.stack([-e2[:, 1], e2[:, 0]], 1)
    l2 = np.linalg.norm(n2, axis=1, keepdims=True)
    n1 = n1 / np.maximum(l1, 1e-12)
    n2 = n2 / np.maximum(l2, 1e-12)
    nb = n1 + n2
    den = np.maximum(1.0 + np.sum(n1 * n2, 1), 0.25)
    return p + nb * (d / den[:, None])


def _point_in_tri(p, a, b, c):
    # p,a,b,c 2D. returns True if p inside or on boundary of CCW triangle abc
    v0 = c - a
    v1 = b - a
    v2 = p - a
    dot00 = v0 @ v0
    dot01 = v0 @ v1
    dot02 = v0 @ v2
    dot11 = v1 @ v1
    dot12 = v1 @ v2
    den = dot00 * dot11 - dot01 * dot01
    if abs(den) < 1e-18:
        return False
    u = (dot11 * dot02 - dot01 * dot12) / den
    v = (dot00 * dot12 - dot01 * dot02) / den
    return (u >= -1e-9) and (v >= -1e-9) and (u + v <= 1.0 + 1e-9)


def triangulate(poly):
    """Ear clipping for a simple CCW 2D polygon -> list of (i,j,k) triangles."""
    p = np.asarray(poly, float)
    n = len(p)
    if n < 3:
        return []
    idx = list(range(n))
    tris = []
    guard = 0
    while len(idx) > 3 and guard < 10000:
        guard += 1
        m = len(idx)
        clipped = False
        for k in range(m):
            ia, ib, ic = idx[(k - 1) % m], idx[k], idx[(k + 1) % m]
            a, b, c = p[ia], p[ib], p[ic]
            cross = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
            if cross <= 1e-12:
                continue
            ok = True
            for j in idx:
                if j in (ia, ib, ic):
                    continue
                if _point_in_tri(p[j], a, b, c):
                    ok = False
                    break
            if ok:
                tris.append((ia, ib, ic))
                idx.pop(k)
                clipped = True
                break
        if not clipped:
            # numeric fallback: drop the flattest vertex
            best, bk = None, 0
            for k in range(m):
                ia, ib, ic = idx[(k - 1) % m], idx[k], idx[(k + 1) % m]
                a, b, c = p[ia], p[ib], p[ic]
                cross = abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]))
                if best is None or cross < best:
                    best, bk = cross, k
            idx.pop(bk)
    if len(idx) == 3:
        tris.append((idx[0], idx[1], idx[2]))
    return tris


def slab_profile(p0, p1, thick, extend=0.0):
    """Rectangle (z,y) profile for a diagonal bar from p0 to p1 (2D), width `thick`."""
    a = np.asarray(p0, float)
    b = np.asarray(p1, float)
    d = b - a
    L = np.linalg.norm(d)
    d = d / L
    n = np.array([-d[1], d[0]])
    a = a - d * extend
    b = b + d * extend
    return [tuple(a - n * thick / 2), tuple(b - n * thick / 2), tuple(b + n * thick / 2), tuple(a + n * thick / 2)]


# ----------------------------------------------------------------------------------------------
# raw primitive builders -> (V ndarray (n,3), F ndarray (m,3))
# ----------------------------------------------------------------------------------------------

def _quads_to_tris(quads, tris):
    f = []
    for q in quads:
        f.append((q[0], q[1], q[2]))
        f.append((q[0], q[2], q[3]))
    f.extend(tris)
    return np.asarray(f, dtype=np.int64)


def raw_box(sx, sy, sz, bevel=0.0, center=(0.0, 0.0, 0.0)):
    """Chamfered box centred at `center` with extents (sx, sy, sz) and 45-degree bevels."""
    size = (float(sx), float(sy), float(sz))
    b = float(bevel)
    b = min(b, 0.45 * min(size))
    cx, cy, cz = center
    hx, hy, hz = size[0] / 2, size[1] / 2, size[2] / 2
    if b <= 1e-7:
        V = np.array([[sx_ * hx, sy_ * hy, sz_ * hz]
                      for sx_ in (-1, 1) for sy_ in (-1, 1) for sz_ in (-1, 1)], float)
        idx = lambda ix, iy, iz: ix * 4 + iy * 2 + iz
        quads = []
        for s in (0, 1):
            quads.append([idx(s, 0, 0), idx(s, 0, 1), idx(s, 1, 1), idx(s, 1, 0)])
            quads.append([idx(0, s, 0), idx(1, s, 0), idx(1, s, 1), idx(0, s, 1)])
            quads.append([idx(0, 0, s), idx(1, 0, s), idx(1, 1, s), idx(0, 1, s)])
        F = _quads_to_tris(quads, [])
        p0, p1, p2 = V[F[:, 0]], V[F[:, 1]], V[F[:, 2]]
        fn = np.cross(p1 - p0, p2 - p0)
        fc = (p0 + p1 + p2) / 3.0
        flip = np.einsum('ij,ij->i', fn, fc) < 0
        F[flip] = F[flip][:, [0, 2, 1]]
        return V + np.array([cx, cy, cz]), F
    hs = [hx - b, hy - b, hz - b]

    def vid(ix, iy, iz, a):
        return ix * 12 + iy * 6 + iz * 3 + a

    V = np.zeros((24, 3))
    for ix in (0, 1):
        for iy in (0, 1):
            for iz in (0, 1):
                s = (2 * ix - 1, 2 * iy - 1, 2 * iz - 1)
                for a in range(3):
                    p = [s[0] * (hx - b), s[1] * (hy - b), s[2] * (hz - b)]
                    p[a] = s[a] * (hx, hy, hz)[a]
                    V[vid(ix, iy, iz, a)] = p
    quads, tris = [], []
    # 6 main faces
    for a in range(3):
        b1, b2 = [x for x in range(3) if x != a]
        for s in (0, 1):
            q = []
            for i1, i2 in ((0, 0), (1, 0), (1, 1), (0, 1)):
                c = [s, 0, 0]
                c[b1] = i1
                c[b2] = i2
                c[a] = s
                q.append(vid(c[0], c[1], c[2], a))
            quads.append(q)
    # 12 edge bevels
    for a1, a2, a3 in ((0, 1, 2), (0, 2, 1), (1, 2, 0)):
        for s1 in (0, 1):
            for s2 in (0, 1):
                c0 = [0, 0, 0]
                c0[a1], c0[a2], c0[a3] = s1, s2, 0
                c1 = list(c0)
                c1[a3] = 1
                quads.append([vid(*c0, a1), vid(*c0, a2), vid(*c1, a2), vid(*c1, a1)])
    # 8 corner triangles
    for ix in (0, 1):
        for iy in (0, 1):
            for iz in (0, 1):
                tris.append((vid(ix, iy, iz, 0), vid(ix, iy, iz, 1), vid(ix, iy, iz, 2)))
    # orient every face outward relative to the box centre (convex -> always valid)
    tris_all = []
    for q in quads:
        tris_all += [(q[0], q[1], q[2]), (q[0], q[2], q[3])]
    tris_all += tris
    tris_all = np.asarray(tris_all, np.int64)
    p0, p1, p2 = V[tris_all[:, 0]], V[tris_all[:, 1]], V[tris_all[:, 2]]
    fn = np.cross(p1 - p0, p2 - p0)
    fc = (p0 + p1 + p2) / 3.0
    flip = np.einsum('ij,ij->i', fn, fc) < 0
    tris_all[flip] = tris_all[flip][:, [0, 2, 1]]
    return V + np.array([cx, cy, cz]), tris_all


def _orient_quads(V, F, outward_fn):
    """Flip triangles whose geometric normal opposes outward_fn(face_centroid, face_normal)."""
    F = np.asarray(F, np.int64)
    p0, p1, p2 = V[F[:, 0]], V[F[:, 1]], V[F[:, 2]]
    fn = np.cross(p1 - p0, p2 - p0)
    fc = (p0 + p1 + p2) / 3.0
    out = outward_fn(fc, fn)
    flip = np.einsum('ij,ij->i', fn, out) < 0
    F = F.copy()
    F[flip] = F[flip][:, [0, 2, 1]]
    return F


def raw_extrude(profile_zy, width, bevel=0.0, x_center=0.0):
    """Extrude a 2D (z, y) polygon across X in [-width/2, +width/2] with chamfered rims."""
    p = poly_ccw(profile_zy)
    hw = width / 2.0
    b = min(float(bevel), hw * 0.9)
    V = []

    def emit_poly(x, poly):
        base = len(V)
        for (u, v) in poly:
            V.append((x, v, u))
        return base

    n = len(p)
    ed = np.roll(p, -1, axis=0) - p
    en = np.stack([ed[:, 1], -ed[:, 0]], 1)
    en = en / np.maximum(np.linalg.norm(en, axis=1, keepdims=True), 1e-12)
    edge_out = np.stack([np.zeros(n), en[:, 1], en[:, 0]], 1)  # world (x, y, z)

    Varr = None

    def orient_group(Flist, out_list):
        nonlocal Varr
        Fg = np.asarray(Flist, np.int64)
        p0, p1, p2 = Varr[Fg[:, 0]], Varr[Fg[:, 1]], Varr[Fg[:, 2]]
        fn = np.cross(p1 - p0, p2 - p0)
        outv = np.asarray(out_list, float)
        flip = np.einsum('ij,ij->i', fn, outv) < 0
        Fg[flip] = Fg[flip][:, [0, 2, 1]]
        return list(map(tuple, Fg))

    if b > 1e-6:
        pin = offset_poly(p, b * 0.92)
        # chamfered extrusion: cap(inset) @ -hw  -> chamfer -> outer wall @ +- (hw-b) -> chamfer -> cap(inset) @ +hw
        r0 = emit_poly(x_center - hw, pin)
        r1 = emit_poly(x_center - hw + b, p)
        r2 = emit_poly(x_center + hw - b, p)
        r3 = emit_poly(x_center + hw, pin)
        Varr = np.asarray(V, float)
        tris_pin = triangulate(pin)
        walls = []
        for i in range(n):
            j = (i + 1) % n
            eo = edge_out[i]
            # chamfer on -x side (inset ring r0 -> outer ring r1)
            walls += orient_group([(r0 + i, r0 + j, r1 + j), (r0 + i, r1 + j, r1 + i)],
                                  [eo + np.array([-1, 0, 0])] * 2)
            # flat outer wall
            walls += orient_group([(r1 + i, r1 + j, r2 + j), (r1 + i, r2 + j, r2 + i)], [eo] * 2)
            # chamfer on +x side (outer ring r2 -> inset ring r3)
            walls += orient_group([(r2 + i, r2 + j, r3 + j), (r2 + i, r3 + j, r3 + i)],
                                  [eo + np.array([1, 0, 0])] * 2)
        capm = orient_group([(r0 + i, r0 + j, r0 + k) for (i, j, k) in tris_pin], [[-1, 0, 0]] * len(tris_pin))
        capp = orient_group([(r3 + i, r3 + j, r3 + k) for (i, j, k) in tris_pin], [[1, 0, 0]] * len(tris_pin))
        return Varr, np.asarray(walls + capm + capp, np.int64)
    else:
        r0 = emit_poly(x_center - hw, p)
        r1 = emit_poly(x_center + hw, p)
        Varr = np.asarray(V, float)
        tris_p = triangulate(p)
        walls = []
        for i in range(n):
            j = (i + 1) % n
            walls += orient_group([(r0 + i, r0 + j, r1 + j), (r0 + i, r1 + j, r1 + i)], [edge_out[i]] * 2)
        capm = orient_group([(r0 + i, r0 + j, r0 + k) for (i, j, k) in tris_p], [[-1, 0, 0]] * len(tris_p))
        capp = orient_group([(r1 + i, r1 + j, r1 + k) for (i, j, k) in tris_p], [[1, 0, 0]] * len(tris_p))
        return Varr, np.asarray(walls + capm + capp, np.int64)


def raw_revolve(profile_ra, segs=24, center=(0.0, 0.0, 0.0), axis='z', flutes=0, flute_depth=0.0, phase=0.0):
    """Revolve a closed (r, a) profile loop around `axis` ('x'|'y'|'z') at `center`.

    r == 0 points collapse onto the axis (welded later). `flutes` gives knurled/twisted grips.
    """
    prof = poly_ccw(np.asarray(profile_ra, float))
    n = len(prof)
    V = np.zeros((n * segs, 3))
    cx, cy, cz = center

    def radial_axial(r, a, th):
        cs, sn = math.cos(th), math.sin(th)
        if axis == 'z':
            return (cx + r * cs, cy + r * sn, cz + a)
        if axis == 'x':
            return (cx + a, cy + r * cs, cz + r * sn)
        return (cx + r * cs, cy + a, cz + r * sn)

    for j in range(segs):
        th = phase + 2 * math.pi * j / segs
        rm = 1.0 - (flute_depth if (flutes and (j % 2 == 1)) else 0.0)
        for k in range(n):
            r, a = prof[k]
            V[j * n + k] = radial_axial(r * rm, a, th)
    # outward normals per profile edge (CCW in (r,a)): (da, -dr)
    ed = np.roll(prof, -1, axis=0) - prof
    en = np.stack([ed[:, 1], -ed[:, 0]], 1)
    en = en / np.maximum(np.linalg.norm(en, axis=1, keepdims=True), 1e-12)
    F = []
    for j in range(segs):
        j2 = (j + 1) % segs
        thm = phase + 2 * math.pi * (j + 0.5) / segs
        cs, sn = math.cos(thm), math.sin(thm)
        if axis == 'z':
            er, ea = np.array([cs, sn, 0.0]), np.array([0.0, 0.0, 1.0])
        elif axis == 'x':
            er, ea = np.array([0.0, cs, sn]), np.array([1.0, 0.0, 0.0])
        else:
            er, ea = np.array([cs, 0.0, sn]), np.array([0.0, 1.0, 0.0])
        for k in range(n):
            k2 = (k + 1) % n
            r0, r1 = prof[k][0], prof[k2][0]
            if r0 < 1e-9 and r1 < 1e-9:
                continue
            a0 = j * n + k
            b0 = j * n + k2
            c0 = j2 * n + k2
            d0 = j2 * n + k
            outv = en[k, 0] * er + en[k, 1] * ea
            cands = []
            if r0 < 1e-9:
                cands.append((a0, b0, c0))
            elif r1 < 1e-9:
                cands.append((a0, b0, d0))
            else:
                cands += [(a0, b0, c0), (a0, c0, d0)]
            for tri in cands:
                p0, p1, p2 = V[tri[0]], V[tri[1]], V[tri[2]]
                fn = np.cross(p1 - p0, p2 - p0)
                if float(fn @ outv) < 0:
                    F.append((tri[0], tri[2], tri[1]))
                else:
                    F.append(tri)
    return V, np.asarray(F, np.int64)


def axis_frame(direction):
    """Orthonormal basis (u, v, w) with w along `direction`."""
    w = np.asarray(direction, float)
    w = w / np.linalg.norm(w)
    ref = np.array([0.0, 0.0, 1.0]) if abs(w[2]) < 0.9 else np.array([1.0, 0.0, 0.0])
    u = np.cross(ref, w)
    u = u / np.linalg.norm(u)
    v = np.cross(w, u)
    return u, v, w


def raw_rod(p0, p1, r, r2=None, segs=16, chamfer=0.0009, flutes=0, flute_depth=0.0, inner=0.0):
    """Cylinder/cone from p0 to p1. inner>0 makes a hollow tube (r_inner at both ends)."""
    p0 = np.asarray(p0, float)
    p1 = np.asarray(p1, float)
    d = p1 - p0
    L = float(np.linalg.norm(d))
    r2 = r if r2 is None else r2
    c = min(chamfer, 0.35 * min(r, r2), 0.35 * L)
    if inner > 0:
        ri = inner
        prof = [(ri, 0), (r - c, 0), (r, c), (r2, L - c), (r2 - c, L), (ri, L)]
    elif c > 1e-6:
        prof = [(0, 0), (r - c, 0), (r, c), (r2, L - c), (r2 - c, L), (0, L)]
    else:
        prof = [(0, 0), (r, 0), (r2, L), (0, L)]
    V, F = raw_revolve(prof, segs=segs, flutes=flutes, flute_depth=flute_depth)
    u, v, w = axis_frame(d)
    Vw = p0[None, :] + np.outer(V[:, 0], u) + np.outer(V[:, 1], v) + np.outer(V[:, 2], w)
    return Vw, F


def raw_sphere(center, r, segs=16, rings=8, squash=1.0):
    prof = []
    for i in range(rings + 1):
        t = math.pi * i / rings
        prof.append((max(0.0, r * math.sin(t)), -r * squash * math.cos(t)))
    prof[0] = (0.0, -r * squash)
    prof[-1] = (0.0, r * squash)
    V, F = raw_revolve(prof, segs=segs, center=center, axis='y')
    return V, F


# ----------------------------------------------------------------------------------------------
# finalize: winding fix, angle-based smooth normals, box-projected UVs, vertex dedup
# ----------------------------------------------------------------------------------------------

def finalize(V, F, smooth=50.0, uv_scale=4.0, uv_off=(0.0, 0.0), fix_winding=True):
    V = np.asarray(V, float)
    F = np.asarray(F, np.int64).reshape(-1, 3)
    if len(F) == 0:
        z = np.zeros((0, 3), np.float32)
        return z, z, np.zeros((0, 2), np.float32), np.zeros((0, 3), np.int64)
    # drop degenerate triangles
    e1 = V[F[:, 1]] - V[F[:, 0]]
    e2 = V[F[:, 2]] - V[F[:, 0]]
    cr = np.cross(e1, e2)
    area = 0.5 * np.linalg.norm(cr, axis=1)
    keep = area > 1e-13
    F = F[keep]
    cr = cr[keep]
    area = area[keep]
    if fix_winding:
        vol = float(np.sum(np.einsum('ij,ij->i', V[F[:, 0]], np.cross(V[F[:, 1]], V[F[:, 2]]))))
        if vol < 0:
            F = F[:, [0, 2, 1]]
            cr = -cr
    fn = cr / (2 * area[:, None])

    # weld positions
    ipos = np.round(V * 1e5).astype(np.int64)
    _, pos_inv = np.unique(ipos, axis=0, return_inverse=True)
    corner_f = np.repeat(np.arange(len(F)), 3)
    corner_c = F.reshape(-1)
    corner_p = pos_inv[corner_c]
    ncorners = len(corner_f)

    # angle-based smooth normals
    cos_th = math.cos(math.radians(smooth))
    P = pos_inv.max() + 1
    order = np.argsort(corner_p, kind='stable')
    sp = corner_p[order]
    sf = corner_f[order]
    # boundaries of groups
    starts = np.searchsorted(sp, np.arange(P))
    ends = np.searchsorted(sp, np.arange(P), side='right')
    smooth_n = np.zeros((ncorners, 3))
    # raw corner index lookup: inverse permutation
    inv_order = np.empty(ncorners, dtype=np.int64)
    inv_order[order] = np.arange(ncorners)
    for p in range(P):
        s, e = starts[p], ends[p]
        if s == e:
            continue
        fs = sf[s:e]
        # unique faces at this position
        ufs, first = np.unique(fs, return_index=True)
        if len(ufs) == 1:
            smooth_n[order[s:e]] = fn[ufs[0]]
            continue
        nn = fn[ufs]
        ar = area[ufs]
        dots = nn @ nn.T
        for a in range(len(ufs)):
            m = dots[a] >= cos_th
            acc = (nn[m] * ar[m, None]).sum(0)
            ln = np.linalg.norm(acc)
            if ln < 1e-12:
                acc = nn[a]
                ln = 1.0
            # assign to all corners of this face at this position
            idx = s + np.where(fs == ufs[a])[0]
            smooth_n[order[idx]] = acc / ln

    # box-projected UVs
    cpos = V[corner_c]
    cn = fn[corner_f]
    dom = np.argmax(np.abs(cn), axis=1)
    uv = np.zeros((ncorners, 2))
    mx = dom == 0
    my = dom == 1
    mz = dom == 2
    s = uv_scale
    uv[mx, 0] = cpos[mx, 2] * s + uv_off[0]
    uv[mx, 1] = cpos[mx, 1] * s + uv_off[1]
    uv[my, 0] = cpos[my, 2] * s + uv_off[0]
    uv[my, 1] = cpos[my, 0] * s + uv_off[1]
    uv[mz, 0] = cpos[mz, 0] * s + uv_off[0]
    uv[mz, 1] = cpos[mz, 1] * s + uv_off[1]

    # dedup by (pos, normal, uv)
    key = np.concatenate([
        corner_p[:, None].astype(np.int64),
        np.round(smooth_n * 500).astype(np.int64),
        np.round(uv * 2000).astype(np.int64),
    ], axis=1)
    _, first_idx, inv = np.unique(key, axis=0, return_index=True, return_inverse=True)
    out_V = V[corner_c[first_idx]]
    out_N = smooth_n[first_idx]
    out_N = out_N / np.maximum(np.linalg.norm(out_N, axis=1, keepdims=True), 1e-12)
    out_UV = uv[first_idx]
    out_F = inv.reshape(-1, 3)
    return out_V.astype(np.float32), out_N.astype(np.float32), out_UV.astype(np.float32), out_F.astype(np.int64)


# ----------------------------------------------------------------------------------------------
# procedural texture set (embedded PNGs)
# ----------------------------------------------------------------------------------------------

def _fbm(shape, rng, octaves=4, base=8):
    h, w = shape
    out = np.zeros(shape)
    amp = 1.0
    tot = 0.0
    for o in range(octaves):
        n = base * (2 ** o)
        g = rng.random((n, n))
        # tileable bilinear upsample
        xs = (np.arange(w) + 0.5) / w * n
        ys = (np.arange(h) + 0.5) / h * n
        x0 = np.floor(xs).astype(int) % n
        x1 = (x0 + 1) % n
        y0 = np.floor(ys).astype(int) % n
        y1 = (y0 + 1) % n
        fx = xs - np.floor(xs)
        fy = ys - np.floor(ys)
        fx = fx * fx * (3 - 2 * fx)
        fy = fy * fy * (3 - 2 * fy)
        gx = g[y0][:, x0] * (1 - fx) + g[y0][:, x1] * fx
        gy = g[y1][:, x0] * (1 - fx) + g[y1][:, x1] * fx
        out += amp * (gx * (1 - fy[:, None]) + gy * fy[:, None])
        tot += amp
        amp *= 0.5
    return out / tot


def _height_to_normal(h, strength=2.0):
    """Convert a tileable [0..1] heightfield into an OpenGL tangent-space normal map PIL Image."""
    dx = np.roll(h, -1, axis=1) - np.roll(h, 1, axis=1)
    dy = np.roll(h, -1, axis=0) - np.roll(h, 1, axis=0)
    nx = -dx * strength
    ny = dy * strength
    nz = np.ones_like(h)
    inv = 1.0 / np.sqrt(nx * nx + ny * ny + nz * nz + 1e-8)
    rgb = np.stack([nx * inv * 0.5 + 0.5, ny * inv * 0.5 + 0.5, nz * inv * 0.5 + 0.5], axis=-1)
    return Image.fromarray((np.clip(rgb, 0.0, 1.0) * 255 + 0.5).astype(np.uint8), 'RGB')


def make_detail_base(size=512, seed=7):
    """High-detail brushed gunmetal/polymer multiplier: anodized streaks, micro-scratches & patina."""
    rng = np.random.default_rng(seed)
    # multi-scale grain
    fine = _fbm((size, size), rng, octaves=4, base=24)
    med = _fbm((size, size), rng, octaves=3, base=6)
    # strong horizontal anisotropic brushed metal streaks
    row_noise = rng.normal(0.0, 1.0, (size, 1))
    streak = np.repeat(row_noise, size, axis=1)
    # smooth slightly along X so streaks look like real milled brush marks
    streak_sm = (np.roll(streak, -1, 1) + streak + np.roll(streak, 1, 1)) / 3.0
    streak_norm = np.clip(0.5 + 0.22 * streak_sm, 0.0, 1.0)
    g = 0.88 + 0.14 * (fine - 0.5) + 0.12 * (med - 0.5) + 0.10 * (streak_norm - 0.5)
    # subtle handling wear blotches & fine diagonal micro-scratches
    wear = np.clip((_fbm((size, size), rng, octaves=3, base=4) - 0.56) / 0.44, 0.0, 1.0) ** 1.6
    g = g - 0.14 * wear
    # crisp thin bright bare-metal scratch lines
    sc = np.zeros((size, size), dtype=float)
    for _ in range(42):
        y0 = int(rng.integers(0, size))
        x0 = int(rng.integers(0, size))
        ln = int(rng.integers(14, 72))
        dy = float(rng.uniform(-0.18, 0.18))
        amp = float(rng.uniform(0.05, 0.13))
        for k in range(ln):
            xx = (x0 + k) % size
            yy = int(y0 + k * dy) % size
            sc[yy, xx] = max(sc[yy, xx], amp)
    g = np.clip(g + sc, 0.62, 1.0)
    rgb = np.stack([g * 0.975, g * 0.988, g], axis=-1)
    return Image.fromarray((np.clip(rgb, 0, 1) * 255 + 0.5).astype(np.uint8), 'RGB')


def make_detail_mr(size=512, seed=11):
    """Realistic metallic-roughness variation: G = roughness (0.58..1.0), B = metallic (0.86..1.0)."""
    rng = np.random.default_rng(seed)
    n = _fbm((size, size), rng, octaves=4, base=16)
    blot = _fbm((size, size), rng, octaves=3, base=4)
    row_noise = np.repeat(rng.normal(0.0, 1.0, (size, 1)), size, axis=1)
    streak = np.clip(0.5 + 0.25 * row_noise, 0.0, 1.0)
    # worn/brushed zones gleam slightly smoother; recessed blotches stay flatter/matte
    rough = np.clip(0.84 + 0.30 * (n - 0.5) + 0.18 * (blot - 0.5) - 0.14 * (streak - 0.5), 0.58, 1.0)
    metal = np.clip(0.94 + 0.12 * (n - 0.5) - 0.06 * np.clip(blot - 0.55, 0.0, 1.0), 0.84, 1.0)
    occ = np.clip(0.92 + 0.10 * (n - 0.5), 0.80, 1.0)
    rgb = np.stack([occ, rough, metal], axis=-1)
    return Image.fromarray((np.clip(rgb, 0, 1) * 255 + 0.5).astype(np.uint8), 'RGB')


def make_metal_normal(size=512, seed=19):
    """Anisotropic brushed milled-steel normal map with faint micro-scratches."""
    rng = np.random.default_rng(seed)
    row_noise = np.repeat(rng.normal(0.0, 1.0, (size, 1)), size, axis=1)
    brush = (row_noise * 0.65 + np.roll(row_noise, 1, 0) * 0.2 + np.roll(row_noise, -1, 0) * 0.15)
    fine = _fbm((size, size), rng, octaves=3, base=32) - 0.5
    h = np.clip(0.5 + 0.16 * brush + 0.12 * fine, 0.0, 1.0)
    for _ in range(36):
        y0 = int(rng.integers(0, size))
        x0 = int(rng.integers(0, size))
        ln = int(rng.integers(18, 84))
        dy = float(rng.uniform(-0.15, 0.15))
        for k in range(ln):
            xx = (x0 + k) % size
            yy = int(y0 + k * dy) % size
            h[yy, xx] = max(0.0, h[yy, xx] - 0.28)
    return _height_to_normal(h, strength=1.6)


def make_polymer_normal(size=256, seed=23):
    """Fine bead-blasted matte tactical polymer micro-pebble normal map."""
    rng = np.random.default_rng(seed)
    pebble = rng.random((size, size))
    sm = (pebble + np.roll(pebble, 1, 0) + np.roll(pebble, 1, 1) + np.roll(pebble, -1, 0)) / 4.0
    macro = _fbm((size, size), rng, octaves=3, base=12) - 0.5
    h = np.clip(0.5 + 0.35 * (sm - 0.5) + 0.15 * macro, 0.0, 1.0)
    return _height_to_normal(h, strength=2.2)


def make_rubber_normal(size=256, cells=20):
    """Diamond-knurled / stippled grip rubber normal map."""
    yy, xx = np.mgrid[0:size, 0:size].astype(float)
    u = xx / size * cells
    v = yy / size * cells
    d1 = np.abs(((u + v) % 1.0) - 0.5) * 2.0
    d2 = np.abs(((u - v) % 1.0) - 0.5) * 2.0
    h = np.clip(1.0 - np.maximum(d1, d2) ** 1.4, 0.0, 1.0)
    return _height_to_normal(h, strength=3.4)


def make_carbon(size=256, cells=10):
    """Crisp tileable 2x2 twill carbon-fibre weave albedo."""
    yy, xx = np.mgrid[0:size, 0:size].astype(float)
    nt = cells * 2
    tow = size / nt
    ix = xx / tow
    iy = yy / tow
    cx = np.floor(ix).astype(int)
    cy = np.floor(iy).astype(int)
    fx = ix - np.floor(ix)
    fy = iy - np.floor(iy)
    warp = ((cx + cy) % 4) < 2
    along = np.where(warp, fx, fy)
    across = np.where(warp, fy, fx)
    profile = np.sin(np.clip(across, 0.0, 1.0) * math.pi) ** 0.55
    stri = 0.5 + 0.5 * np.sin(along * math.pi * 22.0)
    shade = (0.50 + 0.50 * profile) * (0.90 + 0.10 * stri)
    shade = shade * np.where(warp, 1.12, 0.86)
    edge = np.clip(1.0 - np.abs(across - 0.5) * 2.0, 0.0, 1.0) ** 4
    shade = shade * (0.92 + 0.16 * edge)
    base = 0.15 + 0.16 * shade
    col = np.stack([base * 0.90, base * 0.97, base * 1.08], axis=-1)
    rng = np.random.default_rng(5)
    col = col * (0.96 + 0.08 * rng.random((size, size, 1)))
    return Image.fromarray((np.clip(col, 0, 1) * 255 + 0.5).astype(np.uint8), 'RGB')


def make_carbon_normal(size=256, cells=10):
    """3D woven relief normal map matching make_carbon."""
    yy, xx = np.mgrid[0:size, 0:size].astype(float)
    nt = cells * 2
    tow = size / nt
    ix = xx / tow
    iy = yy / tow
    cx = np.floor(ix).astype(int)
    cy = np.floor(iy).astype(int)
    fx = ix - np.floor(ix)
    fy = iy - np.floor(iy)
    warp = ((cx + cy) % 4) < 2
    across = np.where(warp, fy, fx)
    h = np.sin(np.clip(across, 0.0, 1.0) * math.pi) ** 0.6 * np.where(warp, 1.0, 0.72)
    return _height_to_normal(h, strength=3.0)


# ----------------------------------------------------------------------------------------------
# Model: collects parts per node group, exports GLB
# ----------------------------------------------------------------------------------------------

class Model:
    def __init__(self, name):
        self.name = name
        self.parts = {}   # group -> list of (mat, V, N, UV, F)
        self.order = ['body']
        self.pivots = {}  # group -> (x,y,z)
        self.local_groups = set()  # groups authored already in node-local coords

    def group(self, name, pivot=(0.0, 0.0, 0.0), local=False):
        if name not in self.parts:
            self.parts[name] = []
            if name != 'body':
                self.order.append(name)
        self.pivots[name] = tuple(float(v) for v in pivot)
        if local:
            self.local_groups.add(name)

    def add_raw(self, mat, VF, group='body', smooth=50.0, uv_scale=4.0, uv_off=(0.0, 0.0), fix_winding=True):
        V, F = VF
        self.add_final(mat, *finalize(V, F, smooth=smooth, uv_scale=uv_scale, uv_off=uv_off, fix_winding=fix_winding), group=group)

    def add_final(self, mat, V, N, UV, F, group='body'):
        if group not in self.parts:
            self.parts[group] = []
            if group != 'body':
                self.order.append(group)
                self.pivots.setdefault(group, (0.0, 0.0, 0.0))
        self.parts[group].append((mat, V, N, UV, F))

    # ---- convenience primitives (world coords) ----
    def box(self, mat, center, size, bevel=0.003, group='body', smooth=50.0, uv_scale=4.0):
        self.add_raw(mat, raw_box(size[0], size[1], size[2], bevel=bevel, center=center),
                     group=group, smooth=smooth, uv_scale=uv_scale)

    def extrude(self, mat, profile_zy, width, bevel=0.003, x_center=0.0, group='body', smooth=50.0,
                uv_scale=4.0, uv_off=(0.0, 0.0)):
        self.add_raw(mat, raw_extrude(profile_zy, width, bevel=bevel, x_center=x_center),
                     group=group, smooth=smooth, uv_scale=uv_scale, uv_off=uv_off)

    def rod(self, mat, p0, p1, r, r2=None, segs=16, chamfer=0.0009, flutes=0, flute_depth=0.0, inner=0.0,
            group='body', smooth=50.0, uv_scale=4.0):
        self.add_raw(mat, raw_rod(p0, p1, r, r2=r2, segs=segs, chamfer=chamfer, flutes=flutes,
                                  flute_depth=flute_depth, inner=inner), group=group, smooth=smooth, uv_scale=uv_scale)

    def revolve(self, mat, profile_ra, center=(0.0, 0.0, 0.0), axis='z', segs=24, flutes=0, flute_depth=0.0,
                phase=0.0, group='body', smooth=50.0, uv_scale=4.0):
        V, F = raw_revolve(profile_ra, segs=segs, center=center, axis=axis, flutes=flutes, flute_depth=flute_depth, phase=phase)
        self.add_raw(mat, (V, F), group=group, smooth=smooth, uv_scale=uv_scale)

    def sphere(self, mat, center, r, segs=16, rings=8, squash=1.0, group='body', smooth=60.0):
        self.add_raw(mat, raw_sphere(center, r, segs=segs, rings=rings, squash=squash), group=group, smooth=smooth)

    # ---- stats ----
    def bounds(self):
        allV = []
        for g in self.parts:
            piv = np.array(self.pivots.get(g, (0.0, 0.0, 0.0)), float) if g in self.local_groups else np.zeros(3)
            for (_, V, _, _, _) in self.parts[g]:
                allV.append(V + piv[None, :])
        A = np.vstack(allV)
        return A.min(0), A.max(0)

    def stats(self):
        out = {}
        total_v = total_t = 0
        for g in self.order:
            v = sum(len(V) for (_, V, _, _, _) in self.parts[g])
            t = sum(len(F) for (_, _, _, _, F) in self.parts[g])
            out[g] = (v, t)
            total_v += v
            total_t += t
        return out, total_v, total_t

    # ---- export ----
    def export_glb(self, path, materials, textures):
        """materials: name -> spec dict; textures: name -> PIL.Image. Only used textures are embedded."""
        used_mats = []
        for g in self.order:
            for (mat, V, N, UV, F) in self.parts[g]:
                if mat not in used_mats:
                    used_mats.append(mat)

        # discover used textures in material order
        tex_order = []
        tex_index = {}

        def tex_idx(name):
            if name not in tex_index:
                tex_index[name] = len(tex_order)
                tex_order.append(name)
            return tex_index[name]

        gltf_mats = []
        for mi, mname in enumerate(used_mats):
            spec = dict(materials[mname])
            gm = {'name': mname, 'doubleSided': False}
            pbr = {}
            bcf = spec.get('baseColorFactor')
            if bcf is not None:
                pbr['baseColorFactor'] = [float(x) for x in bcf]
            if spec.get('baseColorTexture'):
                pbr['baseColorTexture'] = {'index': tex_idx(spec['baseColorTexture'])}
            pbr['metallicFactor'] = float(spec.get('metallic', 1.0))
            pbr['roughnessFactor'] = float(spec.get('roughness', 1.0))
            if spec.get('metalRoughTexture'):
                pbr['metallicRoughnessTexture'] = {'index': tex_idx(spec['metalRoughTexture'])}
            gm['pbrMetallicRoughness'] = pbr
            if spec.get('normalTexture'):
                gm['normalTexture'] = {
                    'index': tex_idx(spec['normalTexture']),
                    'scale': float(spec.get('normalScale', 1.0)),
                }
            em = spec.get('emissiveFactor')
            strength = float(spec.get('emissiveStrength', 1.0))
            if em is not None and any(x > 0 for x in em):
                gm['emissiveFactor'] = [float(x) for x in em]
                if spec.get('emissiveTexture'):
                    gm['emissiveTexture'] = {'index': tex_idx(spec['emissiveTexture'])}
                if abs(strength - 1.0) > 1e-6:
                    gm['extensions'] = {'KHR_materials_emissive_strength': {'emissiveStrength': strength}}
            gltf_mats.append(gm)

        binbuf = bytearray()
        bufferViews = []
        accessors = []

        def add_view(data, target=None):
            while len(binbuf) % 4:
                binbuf.append(0)
            off = len(binbuf)
            binbuf.extend(data)
            bv = {'buffer': 0, 'byteOffset': off, 'byteLength': len(data)}
            if target is not None:
                bv['target'] = target
            bufferViews.append(bv)
            return len(bufferViews) - 1

        def add_acc(arr, comp_type, typ, target, minmax=False):
            data = arr.tobytes()
            bv = add_view(data, target)
            a = {'bufferView': bv, 'componentType': comp_type, 'count': int(len(arr)), 'type': typ}
            if minmax:
                a['min'] = [float(x) for x in arr.min(0)]
                a['max'] = [float(x) for x in arr.max(0)]
            accessors.append(a)
            return len(accessors) - 1

        # meshes: body first then other groups in order
        meshes = []
        mesh_of_group = {}
        for g in self.order:
            if not self.parts.get(g):
                continue
            pivot = np.array(self.pivots.get(g, (0.0, 0.0, 0.0)), float)
            prims = []
            # group by material
            by_mat = {}
            for (mat, V, N, UV, F) in self.parts[g]:
                by_mat.setdefault(mat, []).append((V, N, UV, F))
            for mat, chunks in by_mat.items():
                Vs = np.vstack([c[0] for c in chunks]).astype(np.float32)
                Ns = np.vstack([c[1] for c in chunks]).astype(np.float32)
                UVs = np.vstack([c[2] for c in chunks]).astype(np.float32)
                Fs = []
                base = 0
                for c in chunks:
                    Fs.append(c[3] + base)
                    base += len(c[0])
                Fs = np.vstack(Fs).astype(np.int64)
                # local coords relative to node pivot (unless already authored node-local)
                if g in self.local_groups:
                    Vs_loc = Vs.astype(np.float32)
                else:
                    Vs_loc = (Vs - pivot[None, :]).astype(np.float32)
                nv = len(Vs_loc)
                if nv < 65535:
                    idx = Fs.astype(np.uint16).reshape(-1)
                    idx_acc = add_acc(idx, 5123, 'SCALAR', 34963)
                else:
                    idx = Fs.astype(np.uint32).reshape(-1)
                    idx_acc = add_acc(idx, 5125, 'SCALAR', 34963)
                pos_acc = add_acc(Vs_loc, 5126, 'VEC3', 34962, minmax=True)
                nrm_acc = add_acc(Ns, 5126, 'VEC3', 34962)
                uv_acc = add_acc(UVs, 5126, 'VEC2', 34962)
                prims.append({
                    'attributes': {'POSITION': pos_acc, 'NORMAL': nrm_acc, 'TEXCOORD_0': uv_acc},
                    'indices': idx_acc,
                    'material': used_mats.index(mat),
                    'mode': 4,
                })
            mesh_of_group[g] = len(meshes)
            meshes.append({'name': f'{self.name}_{g}' if g != 'body' else self.name, 'primitives': prims})

        # nodes
        body_mesh = mesh_of_group.get('body', 0)
        children = []
        nodes = [None]
        for g in self.order:
            if g == 'body' or g not in mesh_of_group:
                continue
            nodes.append({'name': g, 'mesh': mesh_of_group[g]})
            piv = self.pivots.get(g, (0.0, 0.0, 0.0))
            if any(abs(x) > 1e-9 for x in piv):
                nodes[-1]['translation'] = [float(x) for x in piv]
            children.append(len(nodes) - 1)
        nodes[0] = {'name': self.name, 'mesh': body_mesh}
        if children:
            nodes[0]['children'] = children

        # textures / images / samplers
        images = []
        gltf_textures = []
        for tname in tex_order:
            png = png_bytes(textures[tname])
            bv = add_view(png)
            images.append({'bufferView': bv, 'mimeType': 'image/png', 'name': tname})
            gltf_textures.append({'sampler': 0, 'source': len(images) - 1, 'name': tname})

        while len(binbuf) % 4:
            binbuf.append(0)
        j = {
            'asset': {'version': '2.0', 'generator': 'Real War forge.py (procedural; original)'},
            'scene': 0,
            'scenes': [{'name': self.name, 'nodes': [0]}],
            'nodes': nodes,
            'meshes': meshes,
            'materials': gltf_mats,
            'accessors': accessors,
            'bufferViews': bufferViews,
            'buffers': [{'byteLength': len(binbuf)}],
        }
        if gltf_textures:
            j['samplers'] = [{'magFilter': 9729, 'minFilter': 9987, 'wrapS': 10497, 'wrapT': 10497}]
            j['images'] = images
            j['textures'] = gltf_textures
        if any('extensions' in m for m in gltf_mats):
            j['extensionsUsed'] = ['KHR_materials_emissive_strength']
        jb = json.dumps(j, separators=(',', ':')).encode('utf-8')
        while len(jb) % 4:
            jb += b' '
        total = 12 + 8 + len(jb) + 8 + len(binbuf)
        with open(path, 'wb') as f:
            f.write(struct.pack('<4sII', b'glTF', 2, total))
            f.write(struct.pack('<II', len(jb), 0x4E4F534A))
            f.write(jb)
            f.write(struct.pack('<II', len(binbuf), 0x004E4942))
            f.write(bytes(binbuf))
        return total
