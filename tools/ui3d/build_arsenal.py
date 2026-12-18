"""build_arsenal.py — the 12 additional Real War weapons (original procedural PBR models).

Real-world weapon *types* (pistols, revolver, SMGs, assault/battle rifles, bullpup, shotguns, DMR,
LMG) with realistic proportions and tactical finishes, built from the same forge kernel and
greeble helpers as build_models.py. Every model is original: no real-brand geometry, names or
markings. Coordinates match the other weapons: metres, +Y up, +Z toward the muzzle, origin near
the receiver so the viewmodel/turntable framing behaves the same.

    python3 tools/ui3d/build_arsenal.py                    # all -> app/src/main/assets/models3d/
    python3 tools/ui3d/build_arsenal.py --only vx9 --out /tmp/x
    python3 tools/ui3d/build_arsenal.py --thumbs app/src/main/res/drawable-nodpi
"""
import argparse
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import forge  # noqa: E402
import build_models as B  # noqa: E402

MAT = None


# ----------------------------------------------------------------------------------------------
# shared parts
# ----------------------------------------------------------------------------------------------

def receiver(m, z0, z1, y_top, y_bot, width, mat='anodized', chamfer=0.010, bevel=0.004, group='body'):
    c = chamfer
    prof = [(z0, y_bot + c), (z0 + c * 0.6, y_top), (z1 - c * 0.4, y_top), (z1, y_top - c * 0.6),
            (z1, y_bot + c * 0.4), (z1 - c, y_bot), (z0 + c, y_bot)]
    m.extrude(mat, prof, width, bevel=bevel, group=group)


def long_rod(m, mat, p0, p1, r, segs=20, chamfer=0.0006, piece=1.0, group="body"):
    """Long straight rod split into short pieces (keeps the preview renderer's per-triangle depth honest;
    Filament is unaffected). Pieces share radius so the seams are invisible."""
    p0 = np.asarray(p0, float); p1 = np.asarray(p1, float)
    L = float(np.linalg.norm(p1 - p0))
    n = max(1, int(math.ceil(L / piece)))
    for i in range(n):
        a = p0 + (p1 - p0) * (i / n)
        b = p0 + (p1 - p0) * ((i + 1) / n)
        m.rod(mat, tuple(a), tuple(b), r, segs=segs, chamfer=chamfer if i in (0, n - 1) else 0.0, group=group)


def barrel(m, z0, z1, r, mat='steel_dark', segs=20):
    long_rod(m, mat, (0, 0, z0), (0, 0, z1), r, segs=segs)


def muzzle_device(m, z, r, kind='brake'):
    if kind == 'brake':
        B.brake(m, z, z + 0.055, r * 1.55, r * 0.95, [z + 0.012, z + 0.027, z + 0.042], flange_t=0.008)
    elif kind == 'flash':
        m.rod('anodized_dark', (0, 0, z), (0, 0, z + 0.045), r * 1.35, segs=20, chamfer=0.0012, flutes=6, flute_depth=0.18)
    elif kind == 'suppressor':
        m.rod('anodized', (0, 0, z), (0, 0, z + 0.150), r * 2.6, segs=28, chamfer=0.004)
        for zz in (z + 0.010, z + 0.140):
            B.ring(m, 'steel_dark', (0, 0, zz), r * 2.7, r * 2.4, 0.008)
    elif kind == 'crown':
        B.ring(m, 'steel', (0, 0, z), r * 1.05, r * 0.55, 0.004)


def handguard_mlok(m, z0, z1, y_top, y_bot, width, mat='anodized', slots=True):
    receiver(m, z0, z1, y_top, y_bot, width, mat=mat, chamfer=0.008, bevel=0.0045)
    if slots:
        n = max(2, int((z1 - z0 - 0.04) / 0.045))
        for i in range(n):
            zc = z0 + 0.03 + i * (z1 - z0 - 0.06) / max(1, n - 1)
            for s in (-1, 1):
                m.box('anodized_dark', (s * (width / 2 + 0.0002), (y_top + y_bot) / 2 - 0.004, zc),
                      (0.0024, 0.0085, 0.028), bevel=0.0010)
            m.box('anodized_dark', (0, y_bot - 0.0002, zc), (width * 0.45, 0.0024, 0.026), bevel=0.0009)


def stock_collapsible(m, z_front, y_center=0.012, length=0.24, mat='graphite'):
    zt = z_front - length * 0.55
    long_rod(m, 'anodized', (0, y_center, z_front), (0, y_center, zt), 0.0145, segs=20)   # buffer tube
    B.ring(m, 'steel_dark', (0, y_center, z_front - 0.006), 0.0175, 0.0140, 0.008)                   # castle nut
    zb = z_front - length
    prof = [(zt + 0.035, y_center + 0.022), (zb + 0.012, y_center + 0.030), (zb, y_center + 0.020),
            (zb, y_center - 0.082), (zb + 0.016, y_center - 0.090), (zt + 0.010, y_center - 0.030),
            (zt + 0.040, y_center - 0.020)]
    m.extrude(mat, prof, 0.040, bevel=0.0055)
    m.box('rubber', (0, y_center - 0.031, zb - 0.004), (0.042, 0.118, 0.010), bevel=0.0035)       # butt pad
    m.box('steel_dark', (0, y_center - 0.012, zt + 0.006), (0.010, 0.014, 0.024), bevel=0.002)     # adjust lever


def stock_fixed(m, z_front, y_top, length=0.27, drop=0.10, mat='graphite', cheek=True):
    zb = z_front - length
    prof = [(z_front, y_top), (zb + 0.010, y_top + 0.004), (zb, y_top - 0.004), (zb, y_top - drop - 0.030),
            (zb + 0.012, y_top - drop - 0.036), (z_front - 0.020, y_top - 0.050), (z_front, y_top - 0.050)]
    m.extrude(mat, prof, 0.040, bevel=0.0065)
    m.box('rubber', (0, y_top - (drop + 0.030) / 2 - 0.001, zb - 0.004), (0.043, drop + 0.036, 0.010), bevel=0.0035)
    if cheek:
        m.box('ember_anodized', (0, y_top + 0.008, zb + length * 0.45), (0.034, 0.012, length * 0.45), bevel=0.004)


def stock_folding(m, z_front, y_center=0.0, length=0.20):
    zb = z_front - length
    for y in (y_center + 0.012, y_center - 0.028):
        long_rod(m, 'steel_dark', (0.0, y, z_front), (0.0, y, zb + 0.008), 0.0050, segs=12)
    m.box('rubber', (0, y_center - 0.012, zb), (0.036, 0.074, 0.012), bevel=0.004)
    m.box('anodized', (0, y_center - 0.008, z_front - 0.006), (0.030, 0.050, 0.016), bevel=0.003)


def mag_curved(m, z_top, y_top, length=0.17, width=0.024, depth=0.056, curve=0.05, group='magazine', mat='graphite'):
    m.group(group, pivot=(0.0, y_top, z_top))
    pts_f, pts_r = [], []
    n = 6
    for i in range(n + 1):
        t = i / n
        y = y_top - length * t
        zoff = curve * t * t
        pts_f.append((z_top + depth / 2 + zoff, y))
        pts_r.append((z_top - depth / 2 + zoff * 0.85, y))
    prof = pts_f + list(reversed(pts_r))
    m.extrude(mat, prof, width, bevel=0.0035, group=group)
    zb = z_top + curve
    m.box('anodized_dark', (0, y_top - length - 0.004, zb), (width + 0.004, 0.010, depth + 0.010), bevel=0.003, group=group)


def mag_straight(m, z_top, y_top, length=0.12, width=0.022, depth=0.034, rake=0.0, group='magazine', mat='graphite'):
    m.group(group, pivot=(0.0, y_top, z_top))
    prof = [(z_top - depth / 2, y_top), (z_top + depth / 2, y_top), (z_top + depth / 2 + rake, y_top - length),
            (z_top - depth / 2 + rake, y_top - length)]
    m.extrude(mat, prof, width, bevel=0.003, group=group)
    m.box('anodized_dark', (0, y_top - length - 0.004, z_top + rake), (width + 0.004, 0.009, depth + 0.008), bevel=0.0025, group=group)


def mag_box(m, z_c, y_top, size=(0.080, 0.090, 0.100), group='body'):
    w, h, d = size
    prof = [(z_c - d / 2, y_top), (z_c + d / 2, y_top), (z_c + d / 2, y_top - h + 0.010), (z_c + d / 2 - 0.010, y_top - h),
            (z_c - d / 2 + 0.010, y_top - h), (z_c - d / 2, y_top - h + 0.010)]
    m.extrude('graphite', prof, w, bevel=0.005, x_center=-0.02, group=group)
    m.box('ember_anodized', (-0.02, y_top - h / 2, z_c), (w + 0.003, h * 0.25, d * 0.7), bevel=0.003, group=group)
    m.box('steel_dark', (0.0, y_top - 0.010, z_c + d / 2 - 0.004), (0.020, 0.014, 0.010), bevel=0.002, group=group)


def scope(m, zc, y_axis, rail_top, length=0.30, r_tube=0.0127, r_obj=0.024, r_eye=0.019, group='scope'):
    m.group(group, pivot=(0.0, y_axis, zc))
    L = length
    prof = [(0.0, zc - L / 2), (r_eye, zc - L / 2), (r_eye, zc - L / 2 + 0.050), (r_tube, zc - L / 2 + 0.085),
            (r_tube, zc + L / 2 - 0.095), (r_obj, zc + L / 2 - 0.040), (r_obj, zc + L / 2), (0.0, zc + L / 2)]
    prof = [(r, a - zc) for r, a in prof]
    m.revolve('anodized', prof, center=(0, y_axis, zc), axis='z', segs=32, group=group)
    m.revolve('lens', [(0.0, 0.0), (r_obj - 0.002, 0.0), (r_obj - 0.002, 0.002), (0.0, 0.004)],
              center=(0, y_axis, zc + L / 2 - 0.004), axis='z', segs=28, group=group)
    m.revolve('lens_dark', [(0.0, -0.002), (r_eye - 0.002, -0.002), (r_eye - 0.002, 0.0), (0.0, 0.0)],
              center=(0, y_axis, zc - L / 2 + 0.004), axis='z', segs=24, group=group)
    # turrets
    m.rod('anodized_dark', (0, y_axis, zc + 0.01), (0, y_axis + r_tube + 0.020, zc + 0.01), 0.011, segs=20,
          flutes=14, flute_depth=0.10, group=group)
    m.rod('anodized_dark', (0, y_axis, zc + 0.01), (r_tube + 0.020, y_axis, zc + 0.01), 0.011, segs=20,
          flutes=14, flute_depth=0.10, group=group)
    for dz in (-L * 0.22, L * 0.18):
        B.scope_ring_mount(m, zc + dz, y_axis, rail_top, group=group)


def prism_optic(m, zc, rail_top):
    """Compact fixed-power prism sight (original shape)."""
    m.box('anodized', (0, rail_top + 0.009, zc), (0.030, 0.018, 0.060), bevel=0.003)
    m.box('anodized', (0, rail_top + 0.034, zc), (0.040, 0.034, 0.090), bevel=0.008)
    m.rod('anodized', (0, rail_top + 0.036, zc + 0.045), (0, rail_top + 0.036, zc + 0.070), 0.018, segs=24, chamfer=0.002)
    m.revolve('lens', [(0.0, 0.0), (0.016, 0.0), (0.016, 0.002), (0.0, 0.003)], center=(0, rail_top + 0.036, zc + 0.069),
              axis='z', segs=24)
    m.revolve('lens_dark', [(0.0, -0.002), (0.012, -0.002), (0.012, 0.0), (0.0, 0.0)], center=(0, rail_top + 0.036, zc - 0.046),
              axis='z', segs=20)
    m.box('ember_anodized', (0.021, rail_top + 0.036, zc - 0.010), (0.004, 0.012, 0.020), bevel=0.0012)


def bipod(m, z, y, folded=True):
    m.box('anodized_dark', (0, y - 0.006, z), (0.030, 0.014, 0.030), bevel=0.003)
    for s in (-1, 1):
        if folded:
            long_rod(m, 'steel_dark', (s * 0.010, y - 0.012, z), (s * 0.012, y - 0.018, z + 0.18), 0.0055, segs=12)
            m.box('rubber', (s * 0.012, y - 0.018, z + 0.185), (0.012, 0.012, 0.018), bevel=0.003)
        else:
            m.rod('steel_dark', (s * 0.010, y - 0.012, z), (s * 0.060, y - 0.20, z + 0.02), 0.0055, segs=12)


def iron_pistol_sights(m, z_front, z_rear, y_top):
    m.box('steel_dark', (0, y_top + 0.004, z_front), (0.004, 0.008, 0.008), bevel=0.0012)
    m.sphere('ember_glow', (0, y_top + 0.0075, z_front - 0.0035), 0.0013, segs=8, rings=5)
    for s in (-1, 1):
        m.box('steel_dark', (s * 0.0045, y_top + 0.004, z_rear), (0.0045, 0.008, 0.010), bevel=0.0012)


# ----------------------------------------------------------------------------------------------
# pistols
# ----------------------------------------------------------------------------------------------

def pistol(name, slide_len=0.185, slide_h=0.032, width=0.028, frame_mat='graphite', slide_mat='anodized',
           grip_h=0.110, mag_ext=0.0, comp=False, light=False):
    m = forge.Model(name)
    m.group('body')
    z1 = slide_len * 0.62
    z0 = z1 - slide_len
    ys = 0.020
    # slide with serrations and ejection port
    receiver(m, z0, z1, ys + slide_h / 2, ys - slide_h / 2, width, mat=slide_mat, chamfer=0.006, bevel=0.003)
    for i in range(7):
        zz = z0 + 0.010 + i * 0.0045
        for s in (-1, 1):
            m.box('anodized_dark', (s * (width / 2 + 0.0002), ys, zz), (0.0014, slide_h * 0.75, 0.0018), bevel=0.0004)
    m.box('steel', (0.0, ys + slide_h / 2 - 0.004, z0 + slide_len * 0.48), (width * 0.55, 0.006, 0.040), bevel=0.0015)
    barrel(m, z1 - 0.010, z1 + 0.004, 0.0065, mat='steel')
    m.box('anodized_dark', (0, ys, z1 + 0.0010), (0.008, 0.008, 0.002), bevel=0.0006)
    if comp:
        m.box(slide_mat, (0, ys, z1 + 0.018), (width, slide_h * 0.9, 0.030), bevel=0.004)
        for s in (-1, 1):
            m.box('anodized_dark', (s * 0.004, ys + slide_h * 0.45, z1 + 0.018), (0.004, 0.003, 0.018), bevel=0.0008)
    iron_pistol_sights(m, z1 - 0.012, z0 + 0.010, ys + slide_h / 2)
    # frame + dust cover + accessory rail
    yf = ys - slide_h / 2
    receiver(m, z0 + 0.012, z1 - 0.002, yf + 0.002, yf - 0.020, width - 0.002, mat=frame_mat, chamfer=0.006, bevel=0.003)
    if light:
        m.box('anodized', (0, yf - 0.034, z1 - 0.030), (0.026, 0.026, 0.060), bevel=0.005)
        m.revolve('lens', [(0.0, 0.0), (0.010, 0.0), (0.010, 0.002), (0.0, 0.003)], center=(0, yf - 0.034, z1 + 0.001),
                  axis='z', segs=20)
    # grip (raked) + trigger guard
    zg_f, zg_r = z0 + 0.065, z0 + 0.018
    B.grip(m, zg_f, zg_r, yf - 0.004, yf - grip_h, lean_f=-0.022, lean_r=-0.028, width=width + 0.004, bevel=0.0055,
           mat=frame_mat, mat_strap='rubber', mat_cap='anodized_dark')
    B.trigger_group(m, zg_f + 0.045, zg_f + 0.002, yf - 0.002, width=0.010, mat_guard=frame_mat, depth=0.032)
    # magazine baseplate visible under grip
    m.group('magazine', pivot=(0, yf - grip_h, zg_r))
    m.box('anodized_dark', (0, yf - grip_h - 0.004 - mag_ext / 2, (zg_f + zg_r) / 2 - 0.024),
          (width + 0.004, 0.008 + mag_ext, 0.044), bevel=0.0025, group='magazine')
    # slide stop, takedown
    m.box('steel_dark', (-(width / 2 + 0.0015), yf + 0.004, z0 + 0.075), (0.003, 0.005, 0.022), bevel=0.0008)
    B.bolts_both(m, 'steel', width / 2, 0.0012, yf - 0.006, z0 + 0.105, r=0.0022)
    return m


def build_vx9():
    return pistol('vx9_sidearm', slide_len=0.180, slide_h=0.030, width=0.027, light=False)


def build_bravo45():
    return pistol('bravo45', slide_len=0.205, slide_h=0.033, width=0.030, slide_mat='steel_dark', frame_mat='anodized',
                  grip_h=0.118, comp=False, light=True)


def build_kodiak():
    """Heavy double-action revolver."""
    m = forge.Model('kodiak50')
    m.group('body')
    y = 0.016
    # frame
    prof = [(-0.060, y + 0.022), (0.040, y + 0.022), (0.048, y + 0.010), (0.048, y - 0.028), (0.020, y - 0.036),
            (-0.030, y - 0.036), (-0.062, y - 0.010)]
    m.extrude('steel_dark', prof, 0.032, bevel=0.004)
    # cylinder (fluted) + crane
    m.rod('steel', (0, y - 0.004, -0.030), (0, y - 0.004, 0.030), 0.024, segs=36, chamfer=0.003, flutes=6, flute_depth=0.10)
    for k in range(6):
        a = k * math.pi / 3
        m.rod('anodized_dark', (math.cos(a) * 0.014, y - 0.004 + math.sin(a) * 0.014, 0.0302),
              (math.cos(a) * 0.014, y - 0.004 + math.sin(a) * 0.014, 0.0315), 0.0050, segs=12, chamfer=0.0005)
    # heavy barrel with full lug + rib
    m.box('steel_dark', (0, y - 0.004, 0.130), (0.018, 0.022, 0.150), bevel=0.004)             # under-lug
    long_rod(m, 'steel_dark', (0, y + 0.010, 0.045), (0, y + 0.010, 0.205), 0.0095, segs=24)
    m.box('anodized_dark', (0, y + 0.0205, 0.125), (0.008, 0.004, 0.160), bevel=0.0012)         # vent rib
    m.revolve('anodized_dark', [(0.0, -0.002), (0.0050, -0.002), (0.0050, 0.0), (0.0, 0.0)], center=(0, y + 0.010, 0.2055),
              axis='z', segs=16)
    m.box('ember_anodized', (0, y + 0.026, 0.195), (0.004, 0.010, 0.012), bevel=0.001)          # front blade
    m.box('steel_dark', (0, y + 0.026, -0.052), (0.014, 0.006, 0.014), bevel=0.0012)            # rear sight
    # hammer + trigger guard + grip
    m.extrude('steel', [(-0.062, y + 0.010), (-0.056, y + 0.034), (-0.068, y + 0.040), (-0.074, y + 0.030)], 0.010, bevel=0.002)
    B.trigger_group(m, 0.010, -0.030, y - 0.034, width=0.012, mat_guard='steel_dark', depth=0.036)
    B.grip(m, -0.040, -0.072, y - 0.020, y - 0.130, lean_f=-0.030, lean_r=-0.030, width=0.038, bevel=0.008,
           mat='rubber', mat_strap='rubber', mat_cap='steel_dark', strap=False)
    m.group('magazine', pivot=(0, y - 0.004, 0.0))
    m.box('steel_dark', (0.022, y - 0.004, 0.0), (0.004, 0.010, 0.020), bevel=0.0015, group='magazine')  # cylinder latch
    return m


# ----------------------------------------------------------------------------------------------
# long guns
# ----------------------------------------------------------------------------------------------

def rifle_base(name, recv=(-0.10, 0.10), hg=(0.10, 0.33), barrel_end=0.42, r_barrel=0.0090, muzzle='brake',
               width=0.040, stock='collapsible', mag='curved', mag_len=0.17, optic='reflex', rail_len=None,
               recv_mat='anodized', hg_mat='anodized', grip=True, bipod_z=None, mag_z=0.050):
    m = forge.Model(name)
    m.group('body')
    z0, z1 = recv
    # upper + lower receiver
    receiver(m, z0, z1, 0.034, 0.000, width, mat=recv_mat, chamfer=0.008)
    receiver(m, z0 + 0.020, z1 - 0.010, 0.002, -0.034, width - 0.004, mat=recv_mat, chamfer=0.010)
    m.box('anodized_dark', (width / 2 + 0.0004, 0.018, (z0 + z1) / 2 + 0.010), (0.0024, 0.016, 0.060), bevel=0.0010)  # ejection port
    m.box('steel', (width / 2 + 0.0012, 0.018, (z0 + z1) / 2 + 0.010), (0.0016, 0.010, 0.040), bevel=0.0008)
    B.bolts_both(m, 'steel', (width - 0.004) / 2, 0.0015, -0.018, z0 + 0.035, r=0.0026)
    B.bolts_both(m, 'steel', (width - 0.004) / 2, 0.0015, -0.018, z1 - 0.040, r=0.0026)
    m.box('steel_dark', (-(width / 2 + 0.002), 0.026, z0 + 0.030), (0.004, 0.010, 0.022), bevel=0.0015)     # charging
    # handguard
    if hg[1] > hg[0]:
        handguard_mlok(m, hg[0], hg[1], 0.034, -0.022, width + 0.004, mat=hg_mat)
    barrel(m, hg[1] - 0.01 if hg[1] > hg[0] else z1 - 0.01, barrel_end, r_barrel)
    muzzle_device(m, barrel_end, r_barrel, kind=muzzle)
    # top rail
    rl = rail_len or (z0 + 0.005, hg[1] - 0.005 if hg[1] > hg[0] else z1 - 0.005)
    y_rail = B.rail(m, 'anodized', rl[0], rl[1], 0.034, up=True)
    # grip + trigger
    if grip:
        B.grip(m, z0 + 0.075, z0 + 0.035, -0.030, -0.120, width=0.034, bevel=0.0055, mat='graphite')
        B.trigger_group(m, z0 + 0.135, z0 + 0.082, -0.032, width=0.014, depth=0.050)
    # magazine
    if mag == 'curved':
        mag_curved(m, mag_z, -0.030, length=mag_len)
    elif mag == 'straight':
        mag_straight(m, mag_z, -0.030, length=mag_len, depth=0.040, rake=0.010)
    elif mag == 'box':
        mag_box(m, mag_z, -0.030)
    # stock
    if stock == 'collapsible':
        stock_collapsible(m, z0, y_center=0.012)
    elif stock == 'fixed':
        stock_fixed(m, z0, 0.030)
    elif stock == 'folding':
        stock_folding(m, z0, y_center=0.010)
    # optic
    if optic == 'reflex':
        B.reflex_optic(m, z0 + 0.10, y_rail, dot_mat='ember_glow', trim_mat=None)
    elif optic == 'prism':
        prism_optic(m, z0 + 0.09, y_rail)
    elif optic == 'scope':
        scope(m, z0 + 0.12, y_rail + 0.034, y_rail)
    elif optic == 'irons':
        B.sight_rear(m, z0 + 0.020, y_rail)
        B.sight_front(m, rl[1] - 0.012, y_rail)
    if bipod_z is not None:
        bipod(m, bipod_z, -0.022)
    return m


def build_vespa():
    """Compact 9 mm SMG with folding stock."""
    return rifle_base('vespa_smg', recv=(-0.090, 0.080), hg=(0.080, 0.150), barrel_end=0.185, r_barrel=0.0075,
                      muzzle='flash', width=0.036, stock='folding', mag='straight', mag_len=0.130, optic='reflex',
                      mag_z=0.040)


def build_warden():
    """Integrally suppressed 10 mm SMG."""
    return rifle_base('warden10', recv=(-0.095, 0.085), hg=(0.085, 0.160), barrel_end=0.165, r_barrel=0.0075,
                      muzzle='suppressor', width=0.038, stock='collapsible', mag='straight', mag_len=0.140,
                      optic='irons', mag_z=0.042)


def build_ar556():
    return rifle_base('ar556_ranger', recv=(-0.105, 0.105), hg=(0.105, 0.345), barrel_end=0.420, muzzle='brake',
                      stock='collapsible', mag='curved', optic='prism')


def build_talon():
    """7.62 battle rifle: longer, heavier, straight 20-rd box."""
    return rifle_base('talon762', recv=(-0.115, 0.125), hg=(0.125, 0.385), barrel_end=0.500, r_barrel=0.0105,
                      muzzle='brake', width=0.044, stock='fixed', mag='straight', mag_len=0.120, optic='reflex',
                      hg_mat='ember_anodized', mag_z=0.060)


def build_kestrel():
    """Bullpup assault rifle: magazine behind the grip, long receiver, integrated optic rail."""
    m = forge.Model('kestrel_bullpup')
    m.group('body')
    # long shell receiver acting as stock
    prof = [(-0.320, 0.030), (-0.300, 0.042), (0.190, 0.042), (0.215, 0.020), (0.215, -0.030), (0.150, -0.040),
            (-0.040, -0.040), (-0.300, -0.090), (-0.325, -0.080)]
    m.extrude('graphite', prof, 0.046, bevel=0.007)
    m.box('rubber', (0, -0.022, -0.327), (0.046, 0.110, 0.010), bevel=0.004)
    m.box('ember_anodized', (0, 0.0, -0.10), (0.0475, 0.030, 0.200), bevel=0.004)          # side panels (FDE)
    m.box('anodized_dark', (0.024, 0.018, -0.170), (0.003, 0.014, 0.060), bevel=0.001)     # ejection port (rear)
    barrel(m, 0.200, 0.430, 0.0090)
    muzzle_device(m, 0.430, 0.0090, 'flash')
    y_rail = B.rail(m, 'anodized', -0.200, 0.180, 0.042, up=True)
    B.reflex_optic(m, -0.020, y_rail, dot_mat='ember_glow', trim_mat=None)
    B.grip(m, 0.090, 0.050, -0.036, -0.125, width=0.034, mat='graphite')
    B.trigger_group(m, 0.150, 0.095, -0.038, width=0.014, depth=0.050)
    mag_curved(m, -0.100, -0.040, length=0.150, curve=0.040)
    m.box('anodized_dark', (0, -0.045, 0.150), (0.040, 0.012, 0.090), bevel=0.003)          # front grip area
    return m


def build_hammer12():
    """Pump-action 12-gauge with tube magazine."""
    m = forge.Model('hammer12_pump')
    m.group('body')
    receiver(m, -0.100, 0.090, 0.034, -0.026, 0.040, mat='anodized', chamfer=0.010)
    m.box('anodized_dark', (0.0205, 0.010, 0.010), (0.002, 0.020, 0.070), bevel=0.001)        # ejection port
    barrel(m, 0.080, 0.560, 0.0110, mat='steel_dark')
    long_rod(m, 'steel_dark', (0, -0.028, 0.080), (0, -0.028, 0.500), 0.0110, segs=20)   # tube mag
    m.revolve('anodized_dark', [(0.0, 0.0), (0.012, 0.0), (0.012, 0.010), (0.0, 0.010)], center=(0, -0.028, 0.498),
              axis='z', segs=20)
    B.ring(m, 'steel_dark', (0, -0.012, 0.480), 0.030, 0.026, 0.010)                            # barrel clamp
    # pump forend (ribbed)
    m.revolve('graphite', [(0.0, -0.070), (0.021, -0.070), (0.024, -0.066), (0.024, 0.066), (0.021, 0.070), (0.0, 0.070)],
              center=(0, -0.030, 0.230), axis='z', segs=28)                                   # pump forend
    for zz in (0.180, 0.200, 0.220, 0.240, 0.260, 0.280):
        B.ring(m, 'rubber', (0, -0.030, zz), 0.0255, 0.0230, 0.006)
    m.sphere('ember_glow', (0, 0.0135, 0.545), 0.0022, segs=8, rings=5)                         # bead sight
    stock_fixed(m, -0.100, 0.030, length=0.300, drop=0.110)
    B.grip(m, -0.040, -0.075, -0.024, -0.110, width=0.034, mat='graphite')
    B.trigger_group(m, 0.020, -0.030, -0.026, width=0.014, depth=0.045)
    B.rail(m, 'anodized', -0.080, 0.070, 0.034, up=True)
    m.box('ember_anodized', (0.0215, -0.005, -0.040), (0.002, 0.012, 0.040), bevel=0.0008)      # shell side saddle
    for i in range(4):
        m.rod('ember_deep', (0.023, -0.005 + 0.000, -0.055 + i * 0.010), (0.034, -0.005, -0.055 + i * 0.010), 0.0042, segs=12)
    return m


def build_breacher():
    """Semi-auto box-fed 12-gauge."""
    m = rifle_base('breacher_auto12', recv=(-0.115, 0.115), hg=(0.115, 0.300), barrel_end=0.470, r_barrel=0.0115,
                   muzzle='crown', width=0.046, stock='collapsible', mag='straight', mag_len=0.110, optic='reflex',
                   mag_z=0.050)
    return m


def build_sentinel():
    """Semi-auto designated marksman rifle with mid-power scope and bipod."""
    return rifle_base('sentinel_dmr', recv=(-0.110, 0.120), hg=(0.120, 0.420), barrel_end=0.560, r_barrel=0.0095,
                      muzzle='brake', width=0.042, stock='fixed', mag='straight', mag_len=0.100, optic='scope',
                      bipod_z=0.360, hg_mat='ember_anodized', mag_z=0.055)


def build_anvil():
    """Belt/box-fed light machine gun."""
    m = rifle_base('anvil_lmg', recv=(-0.130, 0.150), hg=(0.150, 0.400), barrel_end=0.560, r_barrel=0.0115,
                   muzzle='flash', width=0.050, stock='fixed', mag='box', optic='prism', bipod_z=0.420, mag_z=0.040)
    # carry handle + feed cover hinge
    m.rod('graphite', (0, 0.070, 0.090), (0, 0.070, 0.190), 0.008, segs=14, chamfer=0.002)
    for z in (0.090, 0.190):
        m.rod('anodized_dark', (0, 0.050, z), (0, 0.070, z), 0.006, segs=12)
    m.box('anodized_dark', (0, 0.040, 0.050), (0.052, 0.010, 0.160), bevel=0.002)
    return m


BUILDERS = {
    'vx9': ('vx9_sidearm.glb', build_vx9),
    'bravo45': ('bravo45.glb', build_bravo45),
    'kodiak': ('kodiak50.glb', build_kodiak),
    'vespa': ('vespa_smg.glb', build_vespa),
    'warden': ('warden10.glb', build_warden),
    'ar556': ('ar556_ranger.glb', build_ar556),
    'talon': ('talon762.glb', build_talon),
    'kestrel': ('kestrel_bullpup.glb', build_kestrel),
    'hammer12': ('hammer12_pump.glb', build_hammer12),
    'breacher': ('breacher_auto12.glb', build_breacher),
    'sentinel': ('sentinel_dmr.glb', build_sentinel),
    'anvil': ('anvil_lmg.glb', build_anvil),
}


def make_thumb(glb, out_path, width=620):
    from PIL import Image
    import render_pbr as R
    rgba = R.render_thumb_rgba(glb, 1240, 620, ss=2, yaw=40.0, pitch=11.0, fov=22.0, zoom=1.02, exposure=0.95)
    a = (rgba[..., 3] * 255).astype(np.uint8)
    ys, xs = np.where(a > 3)
    pad = 14
    x0, x1 = max(0, xs.min() - pad), min(rgba.shape[1], xs.max() + 1 + pad)
    y0, y1 = max(0, ys.min() - pad), min(rgba.shape[0], ys.max() + 1 + pad)
    crop = Image.fromarray((np.clip(rgba[y0:y1, x0:x1], 0, 1) * 255 + 0.5).astype(np.uint8), 'RGBA')
    th = int(round(crop.height * width / crop.width))
    crop.resize((width, th), Image.LANCZOS).save(out_path, optimize=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--out', default=os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..',
                                                   'app', 'src', 'main', 'assets', 'models3d'))
    ap.add_argument('--only', default=None)
    ap.add_argument('--thumbs', default=None, help='directory for thumb_<key>.png card images')
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    mats = B.materials_realistic()
    tex = B.textures()
    for key, (fname, fn) in BUILDERS.items():
        if args.only and args.only != key:
            continue
        m = fn()
        mn, mx = m.bounds()
        _, tv, tt = m.stats()
        out = os.path.join(args.out, fname)
        size = m.export_glb(out, mats, tex)
        print(f'{fname}: {size // 1024} KB | verts={tv} tris={tt} | half={((mx - mn) / 2).round(3)}')
        if args.thumbs:
            make_thumb(out, os.path.join(args.thumbs, f'thumb_{key}.png'))


if __name__ == '__main__':
    main()
