"""build_models.py — builds the Real War weapon + drone GLBs procedurally (original geometry).

  mk17_pulse.glb   balanced pulse carbine  (rail, vented handguard, foregrip, skeleton stock, reflex optic)
  raptor50.glb     long precision rail rifle (big scope with lens/turrets, fluted barrel, brake, bipod, bone stock)
  hornet9.glb      compact autocarbine (perforated round shroud, ember side panels, PDW stock, stick mag)
  drone_quad.glb   original AR quadcopter (body, 4 arms, rotor_1..4, sensor eye, ember strips)

Usage:
  python3 tools/ui3d/build_models.py [--out DIR] [--only mk17|raptor|hornet|drone]
"""
import argparse
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import forge
from forge import srgb, slab_profile

# ----------------------------------------------------------------------------------------------
# material library + embedded procedural textures
# ----------------------------------------------------------------------------------------------

TEX = {}


def textures():
    if not TEX:
        TEX['detail_base'] = forge.make_detail_base(512)
        TEX['detail_mr'] = forge.make_detail_mr(512)
        TEX['metal_normal'] = forge.make_metal_normal(512)
        TEX['polymer_normal'] = forge.make_polymer_normal(256)
        TEX['rubber_normal'] = forge.make_rubber_normal(256)
        TEX['carbon_base'] = forge.make_carbon(256)
        TEX['carbon_normal'] = forge.make_carbon_normal(256)
    return TEX


def materials():
    M = {}

    def add(name, hexcol, metallic, rough, tex=True, normal=None, normal_scale=1.0, **kw):
        d = dict(baseColorFactor=srgb(hexcol), metallic=metallic, roughness=rough)
        if tex:
            d['baseColorTexture'] = 'detail_base'
            d['metalRoughTexture'] = 'detail_mr'
        if normal:
            d['normalTexture'] = normal
            d['normalScale'] = normal_scale
        d.update(kw)
        M[name] = d

    add('graphite', '#38414d', 0.14, 0.64, normal='polymer_normal', normal_scale=0.65)
    add('carbon', '#ffffff', 0.24, 0.38, tex=False, normal='carbon_normal', normal_scale=0.85,
        baseColorTexture='carbon_base', metalRoughTexture='detail_mr')
    add('anodized', '#4b5563', 0.90, 0.34, normal='metal_normal', normal_scale=0.55)
    add('anodized_dark', '#2d333d', 0.86, 0.38, normal='metal_normal', normal_scale=0.50)
    add('steel', '#d4d0c5', 1.00, 0.24, normal='metal_normal', normal_scale=0.45)
    add('steel_dark', '#646d79', 1.00, 0.28, normal='metal_normal', normal_scale=0.50)
    add('rubber', '#1b1d22', 0.00, 0.90, normal='rubber_normal', normal_scale=0.95)
    add('bone', '#d8d3c6', 0.12, 0.52, normal='polymer_normal', normal_scale=0.45)
    add('ember_anodized', '#ff6b19', 0.48, 0.36, normal='metal_normal', normal_scale=0.45)
    add('ember_deep', '#c24b0d', 0.58, 0.38, normal='metal_normal', normal_scale=0.45)
    add('ember_glow', '#ff7a2c', 0.00, 0.45, tex=False,
        emissiveFactor=[1.0, 0.30, 0.048], emissiveStrength=2.3)
    add('ember_glow_soft', '#ff7a2c', 0.00, 0.50, tex=False,
        emissiveFactor=[1.0, 0.30, 0.048], emissiveStrength=1.1)
    add('lens', '#0c1824', 0.00, 0.055, tex=False,
        emissiveFactor=[0.10, 0.045, 0.018], emissiveStrength=0.55)  # ember-coated optic glass
    add('lens_dark', '#0a1219', 0.00, 0.09, tex=False)
    add('lens_eye', '#0a1118', 0.00, 0.04, tex=False,
        emissiveFactor=[1.0, 0.30, 0.055], emissiveStrength=0.5)     # drone sensor eye
    add('blade', '#ffffff', 0.22, 0.40, tex=False, normal='carbon_normal', normal_scale=0.75,
        baseColorTexture='carbon_base', metalRoughTexture='detail_mr')
    return M


def materials_realistic():
    """Real-world tactical firearm finishes for the weapons (drone keeps the stylised set).

    Same material slot names as materials() so the geometry builders are unchanged; only the
    finish changes: black hard-anodised aluminium, matte black polymer, parkerised steel, worn
    bare steel at contact edges, flat-dark-earth (FDE) cerakote furniture instead of glowing
    orange trim, and no emissive "energy" strips. Optics get dark coated glass and a small red
    reflex dot only.
    """
    M = materials()

    def add(name, hexcol, metallic, rough, tex=True, **kw):
        d = dict(baseColorFactor=srgb(hexcol), metallic=metallic, roughness=rough)
        if tex:
            d['baseColorTexture'] = 'detail_base'
            d['metalRoughTexture'] = 'detail_mr'
        # Keep the surface normal maps (machining, polymer stipple, rubber grain) from materials().
        prev = M.get(name, {})
        if 'normalTexture' in prev:
            d['normalTexture'] = prev['normalTexture']
            d['normalScale'] = prev.get('normalScale', 1.0)
        d.update(kw)
        M[name] = d

    add('graphite', '#262729', 0.04, 0.66)                     # matte black polymer (receiver/furniture)
    add('anodized', '#2b2d31', 0.70, 0.44)                     # type-III black hard-anodised aluminium
    add('anodized_dark', '#1d1e21', 0.65, 0.48)                # recessed black anodising
    add('steel', '#6f6e6b', 1.00, 0.42)                        # worn bare steel (bolt, pins, edges)
    add('steel_dark', '#3a3b3e', 0.95, 0.46)                   # parkerised barrel steel
    add('rubber', '#141516', 0.00, 0.90)                       # grip / butt pad rubber
    add('bone', '#75664c', 0.06, 0.62)                         # FDE polymer panels
    add('carbon', '#3a3b3d', 0.10, 0.55)                       # matte composite (no carbon weave sheen)
    add('ember_anodized', '#7d6c50', 0.10, 0.60)               # FDE cerakote furniture accents
    add('ember_deep', '#6e604a', 0.12, 0.58)                   # darker FDE
    add('ember_glow', '#2f3034', 0.55, 0.46, tex=False)        # former glow strips -> dark machined inserts
    add('ember_glow_soft', '#2f3034', 0.55, 0.46, tex=False)
    add('lens', '#0b1416', 0.00, 0.05, tex=False,
        emissiveFactor=[0.02, 0.035, 0.03], emissiveStrength=0.4)    # green/blue anti-reflective coating
    return M


# Which builders use the realistic firearm finish (the AR drone stays stylised: it is an enemy robot).
REALISTIC_KEYS = {'mk17', 'raptor', 'hornet'}


# ----------------------------------------------------------------------------------------------
# shared gun greebles
# ----------------------------------------------------------------------------------------------

def rail(m, mat, z0, z1, y_base, up=True, width=0.0215, pitch=0.0100, tooth_len=0.0052, tooth_h=0.0060,
         base_h=0.0060, bevel=0.0014, group='body', base_mat=None):
    """Picatinny-style toothed rail along Z built as ONE extruded comb profile (~10x cheaper than loose teeth).
    Returns Y of the tooth tops."""
    s = 1.0 if up else -1.0
    L = z1 - z0
    n = int((L - 0.002) // pitch)
    if n < 1:
        n = 1
    start = (z0 + z1) / 2.0 - (n - 1) * pitch / 2.0
    slope = min(0.0016, tooth_len * 0.30)
    y0 = y_base - s * 0.0012       # sink slightly into host so there is never a gap
    yb = y_base + s * (base_h - 0.0012)
    yt = y_base + s * (base_h + tooth_h - 0.0008)
    # comb polygon in (z, y) CCW-agnostic (forge normalises)
    prof = [(z0, y0), (z1, y0), (z1, yb)]
    for i in range(n - 1, -1, -1):
        c = start + i * pitch
        prof.append((c + tooth_len / 2, yb))
        prof.append((c + tooth_len / 2 - slope, yt))
        prof.append((c - tooth_len / 2 + slope, yt))
        prof.append((c - tooth_len / 2, yb))
    prof.append((z0, yb))
    if base_mat and base_mat != mat:
        m.extrude(base_mat, [(z0, y0), (z1, y0), (z1, yb), (z0, yb)], width * 0.86, bevel=min(0.0012, base_h * 0.25), group=group)
    m.extrude(mat, prof, width, bevel=bevel, group=group)
    return yt


def brake(m, z0, z1, r_out, r_core, flange_z, flange_t=0.011, mat_flange='anodized', mat_core='steel_dark',
          mat_bore='anodized_dark', segs=24, group='body', chamfer=0.0022, face_at='front'):
    """Multi-baffle muzzle brake: dark core rod + flanges (ports = gaps) + ported front ring."""
    m.rod(mat_core, (0, 0, z0), (0, 0, z1 - 0.001), r_core, segs=segs, chamfer=0.0006, group=group)
    c = min(chamfer, flange_t * 0.32, r_out * 0.15)
    for zc in flange_z:
        a0, a1 = zc - flange_t / 2, zc + flange_t / 2
        prof = [(0, a0), (r_out - c, a0), (r_out, a0 + c), (r_out, a1 - c), (r_out - c, a1), (0, a1)]
        m.revolve(mat_flange, prof, segs=segs, group=group)
    # front face ring with bore
    r_bore = r_core * 0.82
    zf = z1
    prof = [(r_bore, zf - 0.014), (r_out - c, zf - 0.014), (r_out - c, zf - c), (r_out - c * 0.4, zf), (r_out, zf - c)]
    # simpler ring: outer sleeve from last flange to tip + annular face
    ring = [(r_bore, zf - 0.016), (r_out - 0.0005, zf - 0.016), (r_out, zf - 0.0155), (r_out, zf - c),
            (r_out - c, zf), (r_bore + c * 0.4, zf), (r_bore, zf - c * 0.4)]
    m.revolve(mat_flange, ring, segs=segs, group=group, smooth=50)
    # dark bore plug behind the hole
    m.revolve(mat_bore, [(0, zf - 0.020), (r_bore + 0.0008, zf - 0.020), (r_bore + 0.0008, zf - 0.012), (0, zf - 0.012)],
              segs=16, group=group)


def ring(m, mat, center, r_out, r_in, length, axis='z', segs=24, chamfer=0.0012, group='body', flutes=0):
    """Hollow collar / ring around `axis` centred at `center`."""
    c = min(chamfer, (r_out - r_in) * 0.35, length * 0.3)
    a0, a1 = -length / 2, length / 2
    prof = [(r_in, a0), (r_out - c, a0), (r_out, a0 + c), (r_out, a1 - c), (r_out - c, a1),
            (r_in, a1), (r_in, a1 - c), (r_in + c, a1 - c * 1.2), (r_in + c, a0 + c * 1.2), (r_in, a0 + c)]
    # simple rectangular-section ring with chamfered outer corners (inner bore straight)
    prof = [(r_in, a0), (r_out - c, a0), (r_out, a0 + c), (r_out, a1 - c), (r_out - c, a1),
            (r_in, a1)]
    m.revolve(mat, prof, center=center, axis=axis, segs=segs, flutes=flutes, flute_depth=0.08 if flutes else 0.0, group=group)


def capsule_ring(m, mat, center, r_out, r_in, length, axis='z', segs=24, group='body'):
    """Ring with fully closed chamfered cross-section (visible from every side)."""
    c = min(0.0012, (r_out - r_in) * 0.3, length * 0.3)
    a0, a1 = -length / 2, length / 2
    prof = [(r_in + c, a0), (r_out - c, a0), (r_out, a0 + c), (r_out, a1 - c), (r_out - c, a1),
            (r_in + c, a1), (r_in, a1 - c), (r_in, a0 + c)]
    m.revolve(mat, prof, center=center, axis=axis, segs=segs, group=group)


def bolt_x(m, mat, x0, x1, y, z, r, segs=12, group='body', left=False, right=False):
    """Bolt / pin head protruding from both sides of a receiver, or only one side."""
    hy = 0.006
    if left:
        m.rod(mat, (-x1, y, z), (-x0, y, z), r, segs=segs, chamfer=min(0.0009, r * 0.35), group=group)
    elif right:
        m.rod(mat, (x0, y, z), (x1, y, z), r, segs=segs, chamfer=min(0.0009, r * 0.35), group=group)
    else:
        m.rod(mat, (-x1, y, z), (x1, y, z), r, segs=segs, chamfer=min(0.0009, r * 0.35), group=group)


def bolts_both(m, mat, x_face, out, y, z, r=0.0034, segs=12, group='body', x_far=None):
    """Screw heads on both sides of a body whose side faces sit at +-x_face."""
    for s in (-1, 1):
        m.rod(mat, (s * (x_face - 0.001), y, z), (s * (x_face + out), y, z), r, segs=segs,
              chamfer=min(0.001, r * 0.3), group=group)


def grip(m, zf, zr, yt, yb, lean_f=-0.030, lean_r=-0.046, width=0.040, bevel=0.006, group='body',
         mat='graphite', mat_strap='rubber', mat_cap='anodized', cap=True, strap=True, top_mat=None):
    """Raked pistol grip from top edges (zf front, zr rear at y=yt) down to y=yb."""
    h = yt - yb
    midz_f = zf + lean_f * 0.42 + 0.0045          # slight front swell
    midz_r = zr + lean_r * 0.42 - 0.0030
    prof = [
        (zf, yt), (zf + 0.002, yt - h * 0.16), (midz_f + 0.0015, yt - h * 0.52), (zf + lean_f + 0.006, yh := yb + h * 0.22),
        (zf + lean_f - 0.001, yb + h * 0.07), (zf + lean_f - 0.006, yb), (zr + lean_r + 0.008, yb),
        (zr + lean_r + 0.001, yb + h * 0.075), (midz_r - 0.002, yt - h * 0.50), (zr + 0.002, yt - h * 0.16), (zr, yt),
    ]
    m.extrude(mat, prof, width, bevel=bevel, group=group)
    if strap:
        prof_s = [
            (zr + 0.003, yt - h * 0.10), (zr + 0.008, yt - h * 0.10), (midz_r + 0.002, yt - h * 0.50),
            (zr + lean_r + 0.009, yb + h * 0.105), (zr + lean_r + 0.001, yb + h * 0.085),
            (midz_r - 0.007, yt - h * 0.50), (zr - 0.003, yt - h * 0.14),
        ]
        m.extrude(mat_strap, prof_s, width + 0.0032, bevel=0.0032, group=group)
    if cap:
        # bottom plug
        y0 = yb + 0.001
        prof_c = [(zf + lean_f - 0.006, y0), (zf + lean_f - 0.004, yb + h * 0.055), (zr + lean_r + 0.004, yb + h * 0.055),
                  (zr + lean_r + 0.008, yb + 0.001)]
        m.extrude(mat_cap, prof_c, width + 0.003, bevel=0.0026, group=group)
    if top_mat:
        prof_t = [(zf + 0.004, yt + 0.001), (zf + 0.005, yt - 0.010), (zr - 0.003, yt - 0.010), (zr - 0.003, yt + 0.001)]
        m.extrude(top_mat, prof_t, width + 0.0036, bevel=0.0028, group=group)


def trigger_group(m, z_front, z_back, y_top, width=0.014, mat_guard='anodized', mat_trigger='steel', group='body',
                  depth=0.062):
    zf, zb, yt, d = z_front, z_back, y_top, depth
    prof = [
        (zf, yt + 0.002), (zf, yt - d * 0.46), (zf - 0.016, yt - d * 0.94), (zb + 0.014, yt - d * 1.0),
        (zb, yt - d * 0.80), (zb, yt + 0.002),
        (zb + 0.011, yt + 0.002), (zb + 0.011, yt - d * 0.66), (zb + 0.021, yt - d * 0.84),
        (zf - 0.022, yt - d * 0.79), (zf - 0.011, yt - d * 0.44), (zf - 0.011, yt + 0.002),
    ]
    m.extrude(mat_guard, prof, width, bevel=0.0022, group=group)
    # trigger blade
    tz = zb + (zf - zb) * 0.34
    blade = [
        (tz - 0.004, yt + 0.002), (tz + 0.006, yt + 0.002), (tz + 0.004, yt - 0.016),
        (tz - 0.004, yt - 0.033), (tz - 0.011, yt - 0.031), (tz - 0.004, yt - 0.015),
    ]
    m.extrude(mat_trigger, blade, 0.008, bevel=0.0016, group=group)


def reflex_optic(m, zc, y_base, width=0.036, height=0.028, length=0.036, mat_frame='anodized', mat_bridge=None,
                 mat_glass='lens', dot_mat='ember_glow', dot_r=0.0016, group='body', lens_x=0.010, riser_h=0.010,
                 trim_mat='ember_anodized'):
    """Compact reflex/holo sight: riser + slim hood frame + coated glass pane + glowing reticle dot."""
    y0 = y_base
    m.box('graphite', (0, y0 + riser_h / 2, zc), (width * 0.80, riser_h, length * 1.06), bevel=min(0.0026, riser_h * 0.3), group=group)
    # riser clamp bolt
    bolts_both(m, 'steel', width * 0.40, 0.0022, y0 + riser_h * 0.5, zc, r=0.0024)
    yf = y0 + riser_h
    cheek = 0.0044
    m.box(mat_frame, (-(width / 2 - cheek / 2), yf + height / 2, zc), (cheek, height, length), bevel=0.0015, group=group)
    m.box(mat_frame, (+(width / 2 - cheek / 2), yf + height / 2, zc), (cheek, height, length), bevel=0.0015, group=group)
    m.box(mat_bridge or mat_frame, (0, yf + height - 0.0026, zc), (width, 0.0052, length), bevel=0.0016, group=group)
    m.box(mat_frame, (0, yf + 0.0022, zc), (width, 0.0044, length), bevel=0.0012, group=group)
    # glass pane (sheared back at the top)
    gw, gh = width - 2 * cheek + 0.0018, height - 0.0095
    gy = yf + 0.0044 + gh / 2
    V, F = forge.raw_box(gw, gh, 0.0020, bevel=0.0004)
    V[:, 2] -= (V[:, 1] / gh) * 0.006
    gf = forge.finalize(V + np.array([0, gy, zc + 0.001]), F, smooth=40)
    m.add_final(mat_glass, *gf, group=group)
    if dot_mat:
        m.rod(dot_mat, (0, gy + 0.001, zc - 0.004), (0, gy + 0.001, zc + 0.005), dot_r, segs=10, chamfer=dot_r * 0.3, group=group)
        m.box(dot_mat, (0, gy - gh * 0.30, zc + 0.001), (0.0012, gh * 0.15, 0.0016), bevel=0.0003, group=group)
    if trim_mat:
        for s in (-1, 1):
            m.box(trim_mat, (s * (width / 2 - cheek / 2), yf + height * 0.44, zc + length / 2 + 0.0008),
                  (0.0028, height * 0.42, 0.0022), bevel=0.0006, group=group)


def sight_rear(m, z, y_rail_top, mat='graphite', base_mat='anodized', group='body', ring_mat='steel'):
    """Low folded rear back-up sight."""
    m.box(base_mat, (0, y_rail_top + 0.0028, z), (0.024, 0.0075, 0.026), bevel=0.0018, group=group)
    m.box('steel_dark', (-0.0135, y_rail_top + 0.002, z), (0.0035, 0.004, 0.018), bevel=0.001, group=group)  # clamp lever
    prof = [(z - 0.011, y_rail_top + 0.006), (z + 0.007, y_rail_top + 0.006), (z + 0.004, y_rail_top + 0.019),
            (z - 0.005, y_rail_top + 0.021), (z - 0.010, y_rail_top + 0.017)]
    m.extrude(mat, prof, 0.019, bevel=0.0022, group=group, x_center=0.0)
    # aperture ring
    m.revolve(ring_mat, [(0.0022, -0.0015), (0.0042, -0.0015), (0.0042, 0.0015), (0.0022, 0.0015)],
              center=(0, y_rail_top + 0.0165, z - 0.001), axis='z', segs=16, group=group)


def sight_front(m, z, y_rail_top, group='body'):
    """Protected post front sight with ember dot."""
    m.box('anodized', (0, y_rail_top + 0.0028, z), (0.024, 0.0075, 0.024), bevel=0.0018, group=group)
    cy = y_rail_top + 0.0185
    # protective hood (two ears + top arc ring)
    m.revolve('anodized', [(0.0062, -0.0022), (0.0090, -0.0022), (0.0090, 0.0022), (0.0074, 0.0030), (0.0062, 0.0026)],
              center=(0, cy, z), axis='z', segs=20, group=group)
    m.revolve('anodized_dark', [(0.0062, -0.0022), (0.0078, -0.0022), (0.0078, 0.0018), (0.0062, 0.0024)],
              center=(0, cy, z), axis='z', segs=20, group=group)
    # post
    m.rod('steel', (0, y_rail_top + 0.006, z), (0, cy - 0.0005, z), 0.0016, segs=10, chamfer=0.0004, group=group)
    # ember dot
    m.sphere('ember_glow', (0, cy, z), 0.0018, segs=10, rings=6, group=group)


# ----------------------------------------------------------------------------------------------
# MK-17 PULSE — balanced pulse carbine
# ----------------------------------------------------------------------------------------------

def build_mk17():
    m = forge.Model('mk17_pulse')
    m.group('body')
    m.group('magazine', pivot=(0.0, -0.046, 0.082))
    G = 'body'
    AX = 0.0  # bore axis Y

    # ---------------- upper & lower receiver ----------------
    lower = [(-0.118, 0.011), (0.172, 0.011), (0.172, -0.016), (0.152, -0.040), (0.122, -0.042),
             (0.120, -0.054), (0.048, -0.054), (0.040, -0.040), (-0.030, -0.040), (-0.034, -0.054),
             (-0.118, -0.054)]
    m.extrude('graphite', lower, 0.044, bevel=0.0045)
    upper = [(-0.121, 0.008), (0.176, 0.008), (0.176, 0.031), (0.160, 0.040), (-0.098, 0.040), (-0.121, 0.028)]
    m.extrude('graphite', upper, 0.044, bevel=0.0045)
    # receiver split seam gasket
    m.box('anodized_dark', (0, 0.0105, 0.026), (0.0446, 0.0030, 0.286), bevel=0.0010)

    # layered side plates on upper receiver front half (anodized)
    for s in (-1, 1):
        m.box('anodized', (s * 0.0222, 0.0245, -0.004), (0.0042, 0.020, 0.098), bevel=0.0022)
        # tiny steel hex bolts holding the plates
        for bz in (-0.044, 0.036):
            m.rod('steel', (s * 0.0225, 0.0245, bz), (s * 0.0252, 0.0245, bz), 0.0026, segs=6, chamfer=0.0006)

    # ejection port (right side, +X) with steel bolt visible
    m.box('anodized_dark', (0.0226, 0.0225, 0.060), (0.0042, 0.019, 0.070), bevel=0.0024)     # port bezel
    m.box('rubber', (0.0232, 0.0225, 0.062), (0.0036, 0.0125, 0.058), bevel=0.0016)           # dark port cavity
    m.box('steel', (0.0243, 0.0228, 0.068), (0.0030, 0.0085, 0.042), bevel=0.0016)            # bolt carrier
    for gz in (0.054, 0.062, 0.070, 0.078):                                                   # bolt serrations
        m.box('steel_dark', (0.0256, 0.0228, gz), (0.0012, 0.0068, 0.0022), bevel=0.0004)
    m.box('anodized', (0.0250, 0.0375, 0.026), (0.0045, 0.0045, 0.020), bevel=0.0014)         # brass deflector

    # charging handle (rear top, ambidextrous T)
    m.rod('steel', (-0.034, 0.0365, -0.099), (0.034, 0.0365, -0.099), 0.0052, segs=14)
    for s in (-1, 1):
        m.box('anodized', (s * 0.0315, 0.0375, -0.100), (0.011, 0.011, 0.016), bevel=0.003)
        m.box('ember_anodized', (s * 0.0372, 0.0375, -0.100), (0.003, 0.0075, 0.012), bevel=0.0012)

    # controls: selector (left), bolt catch (left), mag release (right)
    m.rod('steel_dark', (-0.020, -0.008, -0.048), (-0.0252, -0.008, -0.048), 0.0062, segs=16)
    m.box('ember_anodized', (-0.0262, -0.008, -0.033), (0.0042, 0.0055, 0.024), bevel=0.0016)
    m.box('anodized', (-0.0242, 0.004, 0.030), (0.0045, 0.020, 0.009), bevel=0.0018)          # bolt catch paddle
    m.rod('steel', (-0.020, 0.000, 0.030), (-0.0262, 0.000, 0.030), 0.0028, segs=10)
    m.rod('ember_anodized', (0.020, -0.028, 0.036), (0.0258, -0.028, 0.036), 0.0056, segs=16, flutes=12, flute_depth=0.08)

    # pins
    bolts_both(m, 'steel', 0.022, 0.0022, -0.016, -0.086, r=0.0034)
    bolts_both(m, 'steel', 0.022, 0.0022, -0.026, 0.024, r=0.0030)
    bolts_both(m, 'steel', 0.022, 0.0022, -0.014, 0.132, r=0.0030)

    # pulse charge indicator cells on left receiver plate
    for cz in (-0.038, -0.024, -0.010):
        m.box('ember_glow', (-0.0246, 0.0285, cz), (0.0016, 0.005, 0.0085), bevel=0.0006)
    m.box('anodized_dark', (-0.0240, 0.0285, -0.024), (0.0012, 0.0085, 0.042), bevel=0.0008)

    # ---------------- magwell ----------------
    m.box('anodized', (0, -0.045, 0.083), (0.0485, 0.030, 0.080), bevel=0.005)
    m.box('ember_anodized', (0, -0.0595, 0.083), (0.0510, 0.0052, 0.082), bevel=0.0020)
    # flared mag guides
    for s in (-1, 1):
        m.box('anodized', (s * 0.0235, -0.047, 0.083), (0.0035, 0.022, 0.020), bevel=0.0014)

    # ---------------- top rail (receiver + handguard continuous) ----------------
    y_rail = rail(m, 'anodized', -0.094, 0.356, 0.0400, up=True, width=0.0215, base_h=0.0060, tooth_h=0.0058)
    # rail index notch accent at rear
    m.box('ember_anodized', (0, 0.0412, -0.096), (0.018, 0.0042, 0.004), bevel=0.0012)

    # ---------------- handguard: vented rib cage around barrel ----------------
    # top spine + bottom spine
    m.box('graphite', (0, 0.031, 0.264), (0.046, 0.018, 0.186), bevel=0.0055)
    m.box('graphite', (0, -0.024, 0.262), (0.038, 0.0125, 0.180), bevel=0.0045)
    # inner dark sleeve (visible through vents)
    m.revolve('anodized_dark', [(0.0085, 0.156), (0.0170, 0.156), (0.0170, 0.360), (0.0085, 0.360)],
              segs=20, group=G)
    # barrel inside
    m.rod('steel_dark', (0, 0, 0.176), (0, 0, 0.408), 0.0102, segs=20, chamfer=0.0006)
    # ribs (5 chunky chamfered rings) leaving real vents between
    for rz in (0.190, 0.228, 0.266, 0.304, 0.342):
        m.box('graphite', (0, 0.001, rz), (0.048, 0.060, 0.020), bevel=0.0068)
    # slim anodized clamp collar at handguard root
    m.box('anodized', (0, 0.001, 0.178), (0.0505, 0.064, 0.009), bevel=0.0028)
    for s in (-1, 1):
        m.box('steel_dark', (s * 0.0255, 0.020, 0.178), (0.0022, 0.0075, 0.0055), bevel=0.0008)
        m.box('steel_dark', (s * 0.0255, -0.020, 0.178), (0.0022, 0.0075, 0.0055), bevel=0.0008)

    # glowing pulse-charge strips along both sides of the top spine
    for s in (-1, 1):
        m.box('anodized_dark', (s * 0.0228, 0.0305, 0.270), (0.0018, 0.0072, 0.130), bevel=0.0008)
        m.box('ember_glow', (s * 0.0234, 0.0305, 0.270), (0.0016, 0.0038, 0.122), bevel=0.0005)
        # ember anodized accent slashes on the front-most two ribs
        for rz in (0.266, 0.304):
            m.box('ember_anodized', (s * 0.0242, -0.010, rz), (0.0016, 0.007, 0.010), bevel=0.0005)

    # bottom accessory rail (short) at handguard front
    rail(m, 'anodized', 0.286, 0.352, -0.0302, up=False, width=0.0175, pitch=0.0100, tooth_len=0.0052, tooth_h=0.0052,
         base_h=0.0042, bevel=0.0012)

    # ---------------- gas block, exposed barrel, muzzle brake ----------------
    m.box('anodized', (0, 0.001, 0.368), (0.028, 0.036, 0.020), bevel=0.005)
    bolts_both(m, 'steel', 0.014, 0.0022, 0.001, 0.368, r=0.0032)
    m.rod('steel_dark', (0, 0, 0.400), (0, 0, 0.434), 0.0102, segs=20, chamfer=0.0006)
    capsule_ring(m, 'ember_anodized', (0, 0, 0.410), 0.0124, 0.0102, 0.0068, segs=24)
    brake(m, 0.430, 0.478, 0.0158, 0.0074, flange_z=[0.4375, 0.4520, 0.4655], flange_t=0.0115, mat_flange='anodized')

    # ---------------- foregrip (raked, ribbed) ----------------
    fg = [(0.243, -0.030), (0.276, -0.030), (0.272, -0.052), (0.262, -0.098), (0.252, -0.106), (0.238, -0.104),
          (0.236, -0.092), (0.250, -0.052)]
    m.extrude('graphite', fg, 0.032, bevel=0.0055)
    m.extrude('rubber', [(0.234, -0.100), (0.256, -0.102), (0.254, -0.116), (0.240, -0.116)], 0.034, bevel=0.004)
    m.extrude('anodized', [(0.240, -0.026), (0.279, -0.026), (0.279, -0.036), (0.240, -0.036)], 0.036, bevel=0.0035)
    # grip ribs on front strap of foregrip
    for i, (ry, rz) in enumerate([(-0.062, 0.2705), (-0.076, 0.2665), (-0.090, 0.2625)]):
        m.box('rubber', (0, ry, rz), (0.0335, 0.0045, 0.008), bevel=0.0016)

    # ---------------- stock ----------------
    # buffer tube + castle nut
    m.rod('anodized', (0, 0.021, -0.118), (0, 0.021, -0.246), 0.0155, segs=22, chamfer=0.0012)
    m.revolve('ember_anodized',
              [(0.0135, -0.130), (0.0182, -0.130), (0.0190, -0.128), (0.0190, -0.120), (0.0182, -0.118), (0.0135, -0.118)],
              segs=22, flutes=22, flute_depth=0.055, center=(0, 0.021, 0))
    m.revolve('anodized',
              [(0.0135, -0.136), (0.0186, -0.136), (0.0192, -0.134), (0.0192, -0.123), (0.0186, -0.121), (0.0135, -0.121)],
              segs=22, center=(0, 0.021, 0))
    # skeleton stock: cheek beam, butt column, diagonal strut, tube sleeve
    m.box('graphite', (0, 0.040, -0.322), (0.044, 0.026, 0.116), bevel=0.006)                 # cheek beam
    m.box('graphite', (0, 0.005, -0.374), (0.046, 0.102, 0.024), bevel=0.007)                 # butt column
    m.extrude('graphite', slab_profile((-0.368, -0.039), (-0.268, 0.012), 0.022), 0.040, bevel=0.006)  # diagonal strut
    m.box('graphite', (0, 0.026, -0.274), (0.050, 0.040, 0.038), bevel=0.007)                 # tube sleeve block
    m.box('anodized', (0, 0.018, -0.298), (0.047, 0.008, 0.020), bevel=0.0024)                # adjust lever bar
    m.box('steel', (0, 0.018, -0.285), (0.010, 0.010, 0.012), bevel=0.002)                    # lever pin
    # cheek riser pad (anodized w/ ember inlay stripe)
    m.box('anodized', (0, 0.0565, -0.327), (0.038, 0.010, 0.094), bevel=0.0042)
    m.box('ember_anodized', (0, 0.0608, -0.327), (0.014, 0.0022, 0.070), bevel=0.001)
    # butt pad (rubber with ribs) + anodized spacer plate
    m.box('anodized', (0, 0.003, -0.3875), (0.048, 0.108, 0.005), bevel=0.0022)
    m.box('rubber', (0, 0.003, -0.3985), (0.050, 0.112, 0.018), bevel=0.0065)
    for ry in (-0.029, -0.005, 0.019, 0.040):
        m.box('rubber', (0, ry, -0.4082), (0.042, 0.008, 0.0045), bevel=0.0018)
    # sling socket
    ring(m, 'steel_dark', (0.0, 0.020, -0.362), 0.008, 0.0042, 0.007, axis='x', segs=16)

    # ---------------- pistol grip + trigger ----------------
    grip(m, zf=-0.062, zr=-0.106, yt=-0.031, yb=-0.148, lean_f=-0.034, lean_r=-0.046, width=0.040, bevel=0.006,
         mat_cap='anodized')
    trigger_group(m, z_front=0.040, z_back=-0.040, y_top=-0.040, width=0.014, depth=0.064)

    # ---------------- reflex optic (pulse sight) ----------------
    reflex_optic(m, zc=0.020, y_base=y_rail, width=0.038, height=0.030, length=0.040, mat_frame='anodized',
                 mat_bridge='anodized', riser_h=0.011)
    # backup folded sights
    sight_rear(m, z=-0.072, y_rail_top=y_rail)
    sight_front(m, z=0.344, y_rail_top=y_rail)

    # ---------------- magazine (node `magazine`) ----------------
    MG = 'magazine'
    mag_prof = [(0.050, -0.044), (0.112, -0.044), (0.140, -0.160), (0.134, -0.178), (0.122, -0.184),
                (0.090, -0.180), (0.080, -0.166), (0.068, -0.068)]
    m.extrude('graphite', mag_prof, 0.028, bevel=0.0045, group=MG)
    # raised side ribs (graphite) on both faces
    rib_prof = [(0.080, -0.070), (0.092, -0.070), (0.113, -0.165), (0.103, -0.170)]
    m.extrude('anodized', rib_prof, 0.0312, bevel=0.0022, group=MG)
    rib_prof2 = [(0.102, -0.066), (0.112, -0.066), (0.133, -0.158), (0.124, -0.165)]
    m.extrude('anodized', rib_prof2, 0.0312, bevel=0.0022, group=MG)
    # ember baseplate
    base_prof = [(0.1335, -0.168), (0.1410, -0.162), (0.1360, -0.182), (0.1230, -0.1885), (0.0880, -0.1845),
                 (0.0785, -0.169), (0.0860, -0.170), (0.0910, -0.178), (0.1220, -0.181), (0.1310, -0.176)]
    m.extrude('ember_anodized', base_prof, 0.032, bevel=0.003, group=MG)
    # glowing witness strips along both sides
    for s in (-1, 1):
        m.rod('ember_glow', (s * 0.0158, -0.078, 0.084), (s * 0.0158, -0.160, 0.119), 0.0019, segs=8,
              chamfer=0.0004, group=MG)
    # small steel keeper lips at mag top
    for s in (-1, 1):
        m.box('steel', (s * 0.0144, -0.060, 0.084), (0.0022, 0.010, 0.028), bevel=0.0008, group=MG)

    return m



# ----------------------------------------------------------------------------------------------
# extra helpers for RAPTOR / HORNET / drone
# ----------------------------------------------------------------------------------------------

def raw_blade(length, chord0, chord1, thick0, thick1, twist0_deg=20.0, twist1_deg=4.0, sections=6, sweep=0.0):
    """Propeller blade along +X from x=0..length: 6-point lens cross-sections in (z, y), twisted about X."""
    rings = []
    for i in range(sections):
        t = i / (sections - 1.0)
        x = 0.004 + (length - 0.004) * t
        c = chord0 + (chord1 - chord0) * (t ** 0.85)
        th = thick0 + (thick1 - thick0) * t
        tw = math.radians(twist0_deg + (twist1_deg - twist0_deg) * t)
        zc = sweep * t * t
        pts = [(-0.5, 0.0), (-0.22, 0.5), (0.24, 0.42), (0.5, 0.0), (0.24, -0.42), (-0.22, -0.5)]
        ring = []
        for (u, v) in pts:
            z = u * c
            y = v * th
            # twist about X
            zr = z * math.cos(tw) - y * math.sin(tw)
            yr = z * math.sin(tw) + y * math.cos(tw)
            ring.append((x, yr, zr + zc))
        rings.append(ring)
    V = []
    for ring in rings:
        V += ring
    F = []
    m = 6
    for i in range(sections - 1):
        a = i * m
        b = (i + 1) * m
        for k in range(m):
            k2 = (k + 1) % m
            F += [(a + k, b + k, b + k2), (a + k, b + k2, a + k2)]
    # tip + root caps (fan from centroid)
    for (base, flip) in ((0, False), ((sections - 1) * m, True)):
        cx = sum(V[base + k][0] for k in range(m)) / m
        cy = sum(V[base + k][1] for k in range(m)) / m
        cz = sum(V[base + k][2] for k in range(m)) / m
        ci = len(V)
        V.append((cx, cy, cz))
        for k in range(m):
            k2 = (k + 1) % m
            F.append((ci, base + k, base + k2) if not flip else (ci, base + k2, base + k))
    return np.asarray(V, float), np.asarray(F, np.int64)


def rotate_pts(V, axis, deg, center=(0.0, 0.0, 0.0)):
    V = np.asarray(V, float) - np.asarray(center, float)
    a = math.radians(deg)
    ca, sa = math.cos(a), math.sin(a)
    if axis == 'y':
        R = np.array([[ca, 0, sa], [0, 1, 0], [-sa, 0, ca]])
    elif axis == 'x':
        R = np.array([[1, 0, 0], [0, ca, -sa], [0, sa, ca]])
    else:
        R = np.array([[ca, -sa, 0], [sa, ca, 0], [0, 0, 1]])
    return V @ R.T + np.asarray(center, float)


def add_blade(m, mat, length, chord0, chord1, thick0, thick1, origin, rot_y_deg=0.0, twist0=22.0, twist1=4.0,
              group='body', flip=False):
    V, F = raw_blade(length, chord0, chord1, thick0, thick1, twist0_deg=twist0, twist1_deg=twist1)
    if flip:
        V = V.copy()
        V[:, 2] *= -1.0
        F = F[:, [0, 2, 1]]
    V = rotate_pts(V, 'y', rot_y_deg, (0, 0, 0)) + np.asarray(origin, float)
    m.add_raw(mat, (V, F), group=group, smooth=60.0, uv_scale=4.0)


def scope_ring_mount(m, zc, y_axis, rail_top, group='scope', r_out=0.0232, r_in=0.0168, ring_w=0.022):
    """Scope ring around Z axis at (0, y_axis, zc) with clamp ears + base down to the rail."""
    c = min(0.0020, (r_out - r_in) * 0.35)
    prof = [(r_in, -ring_w / 2 + c), (r_in + c, -ring_w / 2), (r_out - c, -ring_w / 2), (r_out, -ring_w / 2 + c),
            (r_out, ring_w / 2 - c), (r_out - c, ring_w / 2), (r_in + c, ring_w / 2), (r_in, ring_w / 2 - c)]
    m.revolve('anodized', prof, center=(0.0, y_axis, zc), axis='z', segs=26, group=group)
    # top clamp ears + screws
    for s in (-1, 1):
        m.box('graphite', (s * 0.0128, y_axis + r_out + 0.0055, zc), (0.010, 0.017, ring_w + 0.002), bevel=0.0022, group=group)
        m.rod('steel', (s * 0.0128, y_axis + r_out + 0.001, zc), (s * 0.0128, y_axis + r_out + 0.0152, zc), 0.0033,
              segs=10, chamfer=0.0008, group=group)
    # base pillar from rail up to ring
    base_h = (y_axis - r_out) - rail_top
    m.box('graphite', (0.0, rail_top + base_h / 2, zc), (0.032, base_h, 0.026), bevel=0.0042, group=group)
    # side clamp nuts
    m.rod('steel_dark', (-0.0175, rail_top + 0.013, zc), (0.0175, rail_top + 0.013, zc), 0.0046, segs=12, chamfer=0.0009, group=group)
    for s in (-1, 1):
        m.rod('steel', (s * 0.0158, rail_top + 0.013, zc), (s * 0.0205, rail_top + 0.013, zc), 0.0060, segs=6,
              chamfer=0.0010, group=group)


# ----------------------------------------------------------------------------------------------
# RAPTOR-50 — long precision rail rifle (bone / graphite / carbon + big scope)
# ----------------------------------------------------------------------------------------------

def build_raptor():
    m = forge.Model('raptor50')
    m.group('body')
    m.group('scope', pivot=(0.0, 0.112, 0.030))
    m.group('magazine', pivot=(0.0, -0.040, 0.052))
    S = 'scope'
    MG = 'magazine'
    SY = 0.112  # scope optical axis

    # ---------------- carbon forend ----------------
    forend = [(0.105, 0.040), (0.432, 0.040), (0.441, 0.032), (0.441, -0.014), (0.422, -0.038),
              (0.132, -0.040), (0.105, -0.030)]
    m.extrude('carbon', forend, 0.054, bevel=0.006, uv_scale=6.0)
    # M-LOK style dark slot insets both sides
    for s in (-1, 1):
        for sz in (0.165, 0.220, 0.275, 0.330, 0.385):
            m.box('anodized_dark', (s * 0.0271, -0.002, sz), (0.0022, 0.0100, 0.038), bevel=0.0009)
            m.box('steel_dark', (s * 0.0278, -0.002, sz), (0.0012, 0.0040, 0.030), bevel=0.0004)  # inner rail tongue
        # bone accent plate near the muzzle end
        m.box('bone', (s * 0.0281, -0.002, 0.383), (0.0032, 0.040, 0.058), bevel=0.0022)
        m.rod('steel', (s * 0.0286, 0.012, 0.360), (s * 0.0312, 0.012, 0.360), 0.0026, segs=6, chamfer=0.0006)
        m.rod('steel', (s * 0.0286, -0.014, 0.406), (s * 0.0312, -0.014, 0.406), 0.0026, segs=6, chamfer=0.0006)
        # ember anodized stripe rear of forend
        m.box('ember_anodized', (s * 0.0274, 0.0295, 0.142), (0.0018, 0.0036, 0.048), bevel=0.0006)

    # bottom forend rail
    rail(m, 'anodized', 0.130, 0.252, -0.0398, up=False, width=0.0190, pitch=0.0110, tooth_len=0.0058, tooth_h=0.0056,
         base_h=0.0046, bevel=0.0012)

    # ---------------- receiver ----------------
    recv = [(-0.170, 0.018), (-0.153, 0.040), (0.090, 0.040), (0.126, 0.030), (0.126, -0.026), (0.100, -0.041),
            (0.058, -0.046), (-0.075, -0.046), (-0.112, -0.034), (-0.170, -0.030)]
    m.extrude('anodized', recv, 0.056, bevel=0.006)
    for s in (-1, 1):
        m.box('graphite', (s * 0.0283, 0.000, -0.036), (0.0026, 0.060, 0.204), bevel=0.0020)
        for (bz, by) in ((-0.122, 0.020), (-0.122, -0.022), (0.050, 0.020), (0.050, -0.022)):
            m.rod('steel', (s * 0.0288, by, bz), (s * 0.0312, by, bz), 0.0032, segs=6, chamfer=0.0008)
    # bolt raceway + steel bolt body on right side (+X)
    m.box('anodized_dark', (0.0292, 0.006, -0.010), (0.0020, 0.024, 0.118), bevel=0.0010)
    m.box('rubber', (0.0298, 0.006, -0.010), (0.0020, 0.014, 0.106), bevel=0.0008)
    m.rod('steel', (0.0300, 0.006, -0.060), (0.0300, 0.006, 0.040), 0.0104, segs=20, chamfer=0.0008)
    for gz in (-0.030, -0.020, -0.010, 0.000, 0.010, 0.020):
        m.box('steel_dark', (0.0408, 0.006, gz), (0.0026, 0.0150, 0.0042), bevel=0.0008)
    # bolt handle + ember knob
    m.rod('steel', (0.028, 0.008, -0.018), (0.062, 0.002, -0.040), 0.0064, segs=14)
    m.revolve('ember_anodized', [(0.0, -0.0125), (0.0070, -0.0115), (0.0112, -0.0075), (0.0125, 0.0),
                                 (0.0112, 0.0075), (0.0070, 0.0115), (0.0, 0.0125)],
              center=(0.066, 0.001, -0.043), axis='z', segs=16, flutes=0)
    # left side: bolt-release ring + glow bar
    capsule_ring(m, 'steel_dark', (-0.0300, 0.006, -0.086), 0.0112, 0.0066, 0.0042, axis='x', segs=18)
    m.box('anodized_dark', (-0.0296, -0.014, -0.086), (0.0022, 0.012, 0.008), bevel=0.0010)
    m.box('ember_glow', (-0.0308, 0.027, -0.100), (0.0014, 0.0032, 0.036), bevel=0.0005)
    m.box('ember_anodized', (0.0306, 0.027, 0.070), (0.0014, 0.0032, 0.028), bevel=0.0005)

    # ---------------- top rail ----------------
    y_rail = rail(m, 'anodized', -0.162, 0.426, 0.0400, up=True, width=0.0215, pitch=0.0105, tooth_len=0.0055,
                  tooth_h=0.0058, base_h=0.0060, bevel=0.0014)

    # ---------------- barrel, bands, brake ----------------
    m.rod('steel_dark', (0, 0, 0.430), (0, 0, 0.614), 0.0132, segs=24, chamfer=0.0008)
    for bz in (0.470, 0.534, 0.598):
        capsule_ring(m, 'anodized', (0, 0, bz), 0.0158, 0.0130, 0.0120, segs=24)
    capsule_ring(m, 'ember_anodized', (0, 0, 0.452), 0.0150, 0.0130, 0.0062, segs=24)
    brake(m, 0.610, 0.676, 0.0218, 0.0088, flange_z=[0.6185, 0.6425, 0.6660], flange_t=0.0135, mat_flange='anodized')
    capsule_ring(m, 'ember_anodized', (0, 0, 0.606), 0.0186, 0.0130, 0.0066, segs=24)

    # ---------------- folded bipod ----------------
    m.box('anodized', (0, -0.0465, 0.272), (0.048, 0.014, 0.030), bevel=0.0032)
    for s in (-1, 1):
        m.sphere('anodized_dark', (s * 0.0215, -0.051, 0.268), 0.0078, segs=14, rings=8)
        m.rod('anodized', (s * 0.0215, -0.051, 0.268), (s * 0.0215, -0.052, 0.142), 0.0058, segs=12)
        m.rod('rubber', (s * 0.0215, -0.052, 0.150), (s * 0.0215, -0.052, 0.124), 0.0074, segs=12, chamfer=0.0012)

    # ---------------- precision stock ----------------
    m.box('graphite', (0, 0.022, -0.262), (0.040, 0.028, 0.200), bevel=0.0050)                 # spine beam
    m.box('graphite', (0, 0.043, -0.490), (0.044, 0.022, 0.272), bevel=0.0060)                 # cheek beam
    m.box('graphite', (0, -0.012, -0.626), (0.046, 0.126, 0.024), bevel=0.0060)                # butt column
    m.extrude('graphite', slab_profile((-0.614, -0.064), (-0.374, 0.006), 0.016), 0.032, bevel=0.0042)  # diagonal strut
    m.extrude('graphite', slab_profile((-0.536, 0.034), (-0.536, -0.030), 0.014), 0.026, bevel=0.0038)  # truss post
    # bone cheek riser with steel bolts
    m.box('bone', (0, 0.0605, -0.482), (0.046, 0.021, 0.190), bevel=0.0060)
    for s in (-1, 1):
        for bz in (-0.558, -0.406):
            m.rod('steel', (s * 0.0226, 0.0605, bz), (s * 0.0252, 0.0605, bz), 0.0030, segs=6, chamfer=0.0007)
    m.box('ember_anodized', (0, 0.0714, -0.482), (0.018, 0.0022, 0.060), bevel=0.0010)
    # butt spacer + rubber pad
    m.box('ember_anodized', (0, -0.018, -0.6415), (0.040, 0.100, 0.006), bevel=0.0020)
    m.box('rubber', (0, -0.018, -0.6530), (0.050, 0.116, 0.018), bevel=0.0065)
    for ry in (-0.054, -0.030, -0.006, 0.018):
        m.box('rubber', (0, ry, -0.6626), (0.044, 0.0075, 0.0045), bevel=0.0018)
    # QD sling cup
    capsule_ring(m, 'steel_dark', (-0.0212, 0.010, -0.235), 0.0098, 0.0056, 0.0042, axis='x', segs=18)

    # ---------------- magwell, grip, trigger ----------------
    m.box('anodized', (0, -0.040, 0.052), (0.056, 0.034, 0.096), bevel=0.006)
    m.box('ember_anodized', (0, -0.0585, 0.052), (0.0588, 0.0052, 0.099), bevel=0.0020)
    grip(m, zf=-0.060, zr=-0.106, yt=-0.044, yb=-0.156, lean_f=-0.026, lean_r=-0.038, width=0.042, bevel=0.006,
         mat_cap='anodized')
    trigger_group(m, z_front=0.004, z_back=-0.062, y_top=-0.044, width=0.014, depth=0.058)

    # ---------------- scope (node `scope`) ----------------
    shell = [(0.0, 0.186), (0.0340, 0.186), (0.0340, 0.212), (0.0368, 0.214), (0.0380, 0.210), (0.0380, 0.170),
             (0.0366, 0.164), (0.0186, 0.124), (0.0168, 0.118), (0.0168, -0.056), (0.0192, -0.066), (0.0238, -0.074),
             (0.0240, -0.078), (0.0240, -0.140), (0.0222, -0.148), (0.0185, -0.150), (0.0185, -0.134), (0.0, -0.134)]
    m.revolve('anodized_dark', shell, center=(0, SY, 0), segs=32, group=S)
    # objective ember ring + lens
    capsule_ring(m, 'ember_anodized', (0, SY, 0.2045), 0.0400, 0.0376, 0.0075, segs=32, group=S)
    m.revolve('lens', [(0.0, 0.1925), (0.012, 0.1920), (0.024, 0.1905), (0.032, 0.1886), (0.0342, 0.1872),
                       (0.0342, 0.1840), (0.0, 0.1840)], center=(0, SY, 0), segs=32, group=S)
    # rear lens + knurled diopter ring
    m.revolve('lens_dark', [(0.0, -0.137), (0.0185, -0.137), (0.0185, -0.140), (0.010, -0.1415), (0.0, -0.1415)],
              center=(0, SY, 0), segs=24, group=S)
    capsule_ring(m, 'anodized_dark', (0, SY, -0.120), 0.0272, 0.0238, 0.022, segs=28, group=S)
    m.revolve('anodized_dark', [(0.0238, -0.133), (0.0274, -0.133), (0.0274, -0.109), (0.0238, -0.109)],
              center=(0, SY, 0), segs=24, flutes=24, flute_depth=0.05, group=S)
    # turret saddle
    m.box('anodized', (0, SY, 0.050), (0.044, 0.044, 0.048), bevel=0.0060, group=S)
    # elevation turret (top)
    m.rod('anodized_dark', (0, SY + 0.018, 0.050), (0, SY + 0.0455, 0.050), 0.0142, segs=24, flutes=20, flute_depth=0.055, group=S)
    capsule_ring(m, 'ember_anodized', (0, SY + 0.0425, 0.050), 0.0150, 0.0118, 0.0046, axis='y', segs=24, group=S)
    m.revolve('steel', [(0, SY + 0.0455), (0.0118, SY + 0.0455), (0.0102, SY + 0.0485), (0, SY + 0.0485)],
              center=(0, 0, 0.050), axis='y', segs=18, group=S)
    # windage turret (right, +X)
    m.rod('anodized_dark', (0.020, SY, 0.050), (0.050, SY, 0.050), 0.0138, segs=24, flutes=20, flute_depth=0.055, group=S)
    capsule_ring(m, 'ember_anodized', (0.0468, SY, 0.050), 0.0146, 0.0112, 0.0046, axis='x', segs=24, group=S)
    m.revolve('steel', [(0, SY - 0.0102), (0, 0.0472), (0.0102, 0.0472), (0.0115, 0.0488), (0.0102, 0.0504), (0, 0.0504)],
              center=(0, 0, 0), axis='x', segs=18, group=S)
    # parallax knob (left, -X)
    m.rod('anodized_dark', (-0.020, SY, 0.050), (-0.044, SY, 0.050), 0.0126, segs=24, flutes=18, flute_depth=0.055, group=S)
    m.revolve('steel', [(0, -0.0440), (0.0092, -0.0440), (0.0092, -0.0462), (0.0080, -0.0472), (0, -0.0472)],
              center=(0.0, SY, 0.050), axis='x', segs=18, group=S)
    # scope rings + mounts
    scope_ring_mount(m, zc=0.136, y_axis=SY, rail_top=y_rail, group=S)
    scope_ring_mount(m, zc=-0.026, y_axis=SY, rail_top=y_rail, group=S)

    # ---------------- magazine (node `magazine`) ----------------
    mag_prof = [(0.010, -0.038), (0.092, -0.038), (0.109, -0.148), (0.100, -0.160), (0.040, -0.160), (0.029, -0.148)]
    m.extrude('graphite', mag_prof, 0.038, bevel=0.0055, group=MG)
    for s in (-1, 1):
        m.box('anodized', (s * 0.0196, -0.098, 0.069), (0.0022, 0.062, 0.010), bevel=0.0010, group=MG)
        m.rod('ember_glow', (s * 0.0210, -0.060, 0.065), (s * 0.0210, -0.138, 0.082), 0.0019, segs=8,
              chamfer=0.0004, group=MG)
    # ember baseplate
    base_prof = [(0.0285, -0.150), (0.1095, -0.150), (0.104, -0.164), (0.041, -0.164), (0.0260, -0.156)]
    m.extrude('ember_anodized', base_prof, 0.0412, bevel=0.0032, group=MG)
    # top feed lips
    for s in (-1, 1):
        m.box('steel', (s * 0.0158, -0.050, 0.050), (0.0022, 0.012, 0.040), bevel=0.0008, group=MG)

    return m


# ----------------------------------------------------------------------------------------------
# HORNET-9 — compact autocarbine (steel / graphite / ember twin panels, vented round shroud)
# ----------------------------------------------------------------------------------------------

def build_hornet():
    m = forge.Model('hornet9')
    m.group('body')
    m.group('magazine', pivot=(0.0, -0.040, 0.044))
    MG = 'magazine'

    # ---------------- receiver ----------------
    recv = [(-0.106, 0.014), (-0.096, 0.040), (0.088, 0.040), (0.108, 0.028), (0.108, -0.030), (0.090, -0.044),
            (-0.070, -0.044), (-0.106, -0.026)]
    m.extrude('graphite', recv, 0.046, bevel=0.006)
    m.box('anodized_dark', (0, 0.003, 0.001), (0.0466, 0.0030, 0.212), bevel=0.0010)   # split seam
    # ember twin side panels (split by a graphite bar)
    for s in (-1, 1):
        m.box('ember_anodized', (s * 0.0232, 0.0195, -0.008), (0.0042, 0.0300, 0.140), bevel=0.0022)
        m.box('graphite', (s * 0.0236, 0.0195, -0.008), (0.0046, 0.0085, 0.116), bevel=0.0018)
        for bz in (-0.068, 0.052):
            m.rod('steel', (s * 0.0238, 0.0195, bz), (s * 0.0266, 0.0195, bz), 0.0028, segs=6, chamfer=0.0006)
        # small glow dash on the rear ember panel
        m.box('ember_glow', (s * 0.0256, 0.0325, -0.038), (0.0012, 0.0022, 0.030), bevel=0.0004)

    # ejection port (right, +X)
    m.box('anodized_dark', (0.0242, 0.0185, 0.058), (0.0036, 0.0165, 0.054), bevel=0.0022)
    m.box('rubber', (0.0249, 0.0185, 0.058), (0.0028, 0.0105, 0.044), bevel=0.0014)
    m.box('steel', (0.0258, 0.0185, 0.062), (0.0026, 0.0072, 0.030), bevel=0.0014)
    for gz in (0.054, 0.060, 0.066, 0.072):
        m.box('steel_dark', (0.0269, 0.0185, gz), (0.0012, 0.0058, 0.0020), bevel=0.0004)
    # side charging handle (right)
    m.box('anodized_dark', (0.0268, 0.0265, 0.030), (0.0038, 0.0092, 0.030), bevel=0.0018)
    m.rod('steel', (0.026, 0.0265, 0.012), (0.039, 0.0265, 0.012), 0.0036, segs=12)
    m.box('ember_anodized', (0.0422, 0.0265, 0.012), (0.0072, 0.0112, 0.012), bevel=0.0028)
    # pins / controls
    bolts_both(m, 'steel', 0.022, 0.0020, -0.020, -0.078, r=0.0032)
    bolts_both(m, 'steel', 0.022, 0.0020, -0.026, 0.020, r=0.0030)
    m.rod('steel_dark', (-0.021, -0.006, -0.052), (-0.0262, -0.006, -0.052), 0.0058, segs=16)
    m.box('ember_anodized', (-0.0272, -0.006, -0.040), (0.0040, 0.0052, 0.022), bevel=0.0015)
    m.rod('anodized_dark', (0.020, -0.030, 0.012), (0.0258, -0.030, 0.012), 0.0058, segs=16, flutes=12, flute_depth=0.07)

    # ---------------- top rail + shroud spine ----------------
    y_rail = rail(m, 'anodized', -0.090, 0.234, 0.0400, up=True, width=0.0215, pitch=0.0105, tooth_len=0.0055,
                  tooth_h=0.0056, base_h=0.0056, bevel=0.0013)
    m.box('graphite', (0, 0.0345, 0.170), (0.040, 0.014, 0.124), bevel=0.0040)              # spine under rail
    m.box('anodized', (0, 0.0275, 0.112), (0.050, 0.020, 0.012), bevel=0.0034)              # front trunnion collar
    bolts_both(m, 'steel', 0.025, 0.0020, 0.0275, 0.112, r=0.0030)

    # ---------------- round vented barrel shroud ----------------
    m.rod('steel_dark', (0, 0, 0.098), (0, 0, 0.292), 0.0102, segs=20, chamfer=0.0006)       # barrel
    for cz in (0.1455, 0.1795, 0.2140):                                                    # ember energy coils
        capsule_ring(m, 'ember_glow', (0, 0, cz), 0.0142, 0.0102, 0.0072, segs=22)
    for rz in (0.129, 0.163, 0.197, 0.226):                                                # shroud ribs (gaps = vents)
        capsule_ring(m, 'graphite', (0, 0, rz), 0.0262, 0.0212, 0.0210, segs=28)
    for s in (-1, 1):                                                                       # side tie rods
        m.rod('steel_dark', (s * 0.0284, 0.0, 0.108), (s * 0.0284, 0.0, 0.236), 0.0030, segs=10, chamfer=0.0005)
    m.box('graphite', (0, -0.0252, 0.170), (0.030, 0.0090, 0.126), bevel=0.0032)            # lower spine
    rail(m, 'anodized', 0.106, 0.156, -0.0292, up=False, width=0.0180, pitch=0.0105, tooth_len=0.0055, tooth_h=0.0050,
         base_h=0.0044, bevel=0.0012)
    capsule_ring(m, 'anodized', (0, 0, 0.242), 0.0218, 0.0108, 0.0085, segs=28)             # muzzle cap collar
    capsule_ring(m, 'ember_anodized', (0, 0, 0.262), 0.0154, 0.0102, 0.0062, segs=24)

    # ---------------- muzzle brake ----------------
    brake(m, 0.266, 0.318, 0.0172, 0.0076, flange_z=[0.2765, 0.2935, 0.3095], flange_t=0.0115, mat_flange='anodized')

    # ---------------- angled foregrip ----------------
    afg = [(0.160, -0.028), (0.214, -0.028), (0.218, -0.044), (0.198, -0.080), (0.182, -0.082), (0.166, -0.058),
           (0.158, -0.044)]
    m.extrude('graphite', afg, 0.032, bevel=0.0052)
    m.box('anodized', (0, -0.0275, 0.186), (0.034, 0.0080, 0.046), bevel=0.0024)
    for rz in (0.176, 0.190):
        m.box('rubber', (0, -0.066, rz), (0.0335, 0.030, 0.005), bevel=0.0016)
    # orient rubber ribs along the raked front strap via small slanted slabs
    m.extrude('rubber', slab_profile((0.212, -0.048), (0.197, -0.079), 0.0075), 0.0335, bevel=0.0020)

    # ---------------- PDW stock ----------------
    m.box('anodized', (0, 0.006, -0.114), (0.050, 0.056, 0.018), bevel=0.0050)              # hinge block
    for sy in (0.0365, -0.0265):
        m.rod('ember_anodized', (0, sy, -0.114), (0, sy + (0.007 if sy > 0 else -0.007), -0.114), 0.0042, segs=12,
              chamfer=0.0010)
    m.box('anodized', (0, 0.0355, -0.192), (0.030, 0.013, 0.150), bevel=0.0040)             # top strut
    m.extrude('anodized', slab_profile((-0.118, -0.028), (-0.262, -0.060), 0.011), 0.024, bevel=0.0032)  # lower strut
    m.box('graphite', (0, -0.010, -0.272), (0.036, 0.116, 0.010), bevel=0.0030)             # butt plate
    m.box('ember_anodized', (0, -0.010, -0.2660), (0.025, 0.078, 0.0042), bevel=0.0012)     # ember spacer
    m.box('rubber', (0, -0.010, -0.2835), (0.040, 0.118, 0.014), bevel=0.0050)              # rubber pad
    for ry in (-0.042, -0.010, 0.022):
        m.box('rubber', (0, ry, -0.2910), (0.034, 0.009, 0.0040), bevel=0.0016)
    m.box('rubber', (0, 0.0458, -0.196), (0.026, 0.010, 0.072), bevel=0.0032)               # cheek pad
    # sling loop on stock
    capsule_ring(m, 'steel_dark', (-0.016, 0.006, -0.236), 0.0088, 0.0052, 0.0036, axis='x', segs=16)

    # ---------------- magwell, grip, trigger ----------------
    m.box('anodized', (0, -0.041, 0.044), (0.050, 0.030, 0.074), bevel=0.005)
    m.box('ember_anodized', (0, -0.0575, 0.044), (0.0525, 0.0050, 0.077), bevel=0.0020)
    grip(m, zf=-0.036, zr=-0.080, yt=-0.036, yb=-0.138, lean_f=-0.028, lean_r=-0.040, width=0.040, bevel=0.006,
         mat_cap='anodized')
    trigger_group(m, z_front=0.005, z_back=-0.042, y_top=-0.038, width=0.013, depth=0.056)

    # ---------------- optic + irons ----------------
    reflex_optic(m, zc=0.000, y_base=y_rail, width=0.034, height=0.026, length=0.034, mat_frame='anodized',
                 riser_h=0.008)
    sight_rear(m, z=-0.064, y_rail_top=y_rail)
    sight_front(m, z=0.222, y_rail_top=y_rail)

    # ---------------- magazine (node `magazine`) ----------------
    mag_prof = [(0.014, -0.036), (0.074, -0.036), (0.091, -0.172), (0.081, -0.186), (0.036, -0.186), (0.026, -0.172)]
    m.extrude('graphite', mag_prof, 0.030, bevel=0.0050, group=MG)
    m.extrude('anodized', slab_profile((0.0715, -0.046), (0.0870, -0.170), 0.010), 0.0320, bevel=0.0022, group=MG)   # front spine
    m.extrude('anodized', slab_profile((0.0195, -0.046), (0.0330, -0.166), 0.008), 0.0320, bevel=0.0022, group=MG)   # rear spine
    for s in (-1, 1):
        m.rod('ember_glow', (s * 0.0162, -0.062, 0.047), (s * 0.0162, -0.158, 0.063), 0.0018, segs=8, chamfer=0.0004, group=MG)
    base_prof = [(0.028, -0.170), (0.093, -0.170), (0.088, -0.190), (0.034, -0.190)]
    m.extrude('ember_anodized', base_prof, 0.0340, bevel=0.0030, group=MG)
    for s in (-1, 1):
        m.box('steel', (s * 0.0128, -0.048, 0.044), (0.0022, 0.011, 0.036), bevel=0.0008, group=MG)

    return m


# ----------------------------------------------------------------------------------------------
# DRONE QUAD — original AR quadcopter (body, arms, rotor_1..4, sensor eye, ember strips)
# ----------------------------------------------------------------------------------------------

def build_drone():
    m = forge.Model('drone_quad')
    m.group('body')
    MX, MZ, MY = 0.125, 0.125, 0.028
    rotors = [('rotor_1', 1, 1), ('rotor_2', -1, 1), ('rotor_3', -1, -1), ('rotor_4', 1, -1)]
    for name, sx, sz in rotors:
        m.group(name, pivot=(sx * MX, MY + 0.004, sz * MZ), local=True)

    # ---------------- fuselage (sleek wedge hull + canopy) ----------------
    hull = [(-0.104, 0.012), (-0.088, -0.020), (-0.060, -0.030), (0.050, -0.030), (0.090, -0.016),
            (0.108, 0.006), (0.086, 0.032), (0.040, 0.044), (-0.048, 0.044), (-0.088, 0.034)]
    m.extrude('graphite', hull, 0.128, bevel=0.018)
    # shoulder armour plates either side of the canopy
    for s in (-1, 1):
        m.box('anodized', (s * 0.050, 0.034, 0.006), (0.024, 0.012, 0.112), bevel=0.0042)
        m.box('ember_anodized', (s * 0.050, 0.0412, 0.006), (0.012, 0.0030, 0.088), bevel=0.0012)
    # canopy hump + dorsal ember spine + vents
    canopy = [(-0.058, 0.040), (-0.034, 0.060), (0.026, 0.062), (0.064, 0.044), (0.070, 0.036), (-0.062, 0.036)]
    m.extrude('graphite', canopy, 0.072, bevel=0.010)
    m.box('ember_anodized', (0, 0.0638, -0.004), (0.026, 0.0046, 0.062), bevel=0.0016)
    m.box('anodized_dark', (0, 0.0582, -0.046), (0.056, 0.0070, 0.026), bevel=0.0022)
    for vz in (-0.054, -0.046, -0.038):
        m.box('rubber', (0, 0.0620, vz), (0.044, 0.0018, 0.0042), bevel=0.0006)
    # front visor brow above sensor
    m.box('anodized', (0, 0.032, 0.070), (0.092, 0.010, 0.026), bevel=0.0034)
    # rear battery pack + status bar + latch
    m.box('anodized', (0, 0.010, -0.098), (0.088, 0.038, 0.046), bevel=0.008)
    m.box('ember_glow', (0, 0.010, -0.1220), (0.052, 0.0080, 0.0042), bevel=0.0012)
    m.box('steel_dark', (0, 0.023, -0.098), (0.050, 0.0040, 0.028), bevel=0.0012)
    # ventral heat-sink plate
    m.box('anodized_dark', (0, -0.0315, -0.004), (0.074, 0.0070, 0.116), bevel=0.0028)
    for vz in (-0.042, -0.028, -0.014, 0.000, 0.014, 0.028):
        m.box('anodized', (0, -0.0358, vz), (0.056, 0.0040, 0.0052), bevel=0.0012)
    # whip antenna (rear-left)
    m.rod('steel_dark', (-0.044, 0.040, -0.072), (-0.050, 0.092, -0.084), 0.0024, r2=0.0014, segs=8, chamfer=0.0004)
    m.sphere('ember_anodized', (-0.0503, 0.094, -0.0846), 0.0034, segs=10, rings=6)
    m.box('anodized_dark', (-0.044, 0.042, -0.072), (0.012, 0.008, 0.016), bevel=0.0026)

    # ---------------- sensor eye (front, +Z) ----------------
    capsule_ring(m, 'anodized', (0, 0.004, 0.1035), 0.0315, 0.0208, 0.0165, segs=28)
    capsule_ring(m, 'ember_anodized', (0, 0.004, 0.1115), 0.0330, 0.0292, 0.0046, segs=28)
    capsule_ring(m, 'ember_glow', (0, 0.004, 0.1050), 0.0214, 0.0194, 0.0060, segs=28)
    m.revolve('lens_eye', [(0.0, 0.0090), (0.008, 0.0086), (0.015, 0.0068), (0.0190, 0.0034), (0.0202, -0.0030),
                           (0.0202, -0.0100), (0.0, -0.0100)], center=(0, 0.004, 0.1035), segs=28)
    for s in (-1, 1):
        capsule_ring(m, 'steel_dark', (s * 0.045, 0.010, 0.0965), 0.0062, 0.0034, 0.0080, segs=14)
        m.revolve('lens_dark', [(0.0, 0.0015), (0.0034, 0.0012), (0.0034, -0.002), (0.0, -0.002)],
                  center=(s * 0.045, 0.010, 0.0975), segs=12)

    # ---------------- arms + motor mounts (static) ----------------
    for name, sx, sz in rotors:
        p0 = np.array([sx * 0.048, 0.006, sz * 0.050])
        p1 = np.array([sx * (MX - 0.010), 0.018, sz * (MZ - 0.010)])
        m.rod('graphite', tuple(p0), tuple(p1), 0.0115, r2=0.0092, segs=14, chamfer=0.0020)
        m.sphere('anodized_dark', (sx * 0.048, 0.006, sz * 0.050), 0.0150, segs=14, rings=8, squash=0.92)
        m.rod('anodized', (sx * MX, 0.010, sz * MZ), (sx * MX, MY + 0.004, sz * MZ), 0.0225, segs=20, chamfer=0.0020)
        capsule_ring(m, 'steel_dark', (sx * MX, MY - 0.004, sz * MZ), 0.0235, 0.0200, 0.0045, segs=20)
        if sz > 0:  # ember arm tick on front arms
            m.box('ember_anodized', (sx * 0.088, 0.0228, sz * 0.089), (0.020, 0.0042, 0.0070), bevel=0.0014)

    # ---------------- landing skids ----------------
    for s in (-1, 1):
        m.box('rubber', (s * 0.044, -0.052, 0.000), (0.012, 0.009, 0.150), bevel=0.0038)
        m.box('rubber', (s * 0.044, -0.047, 0.066), (0.012, 0.012, 0.016), bevel=0.0035)
        m.box('rubber', (s * 0.044, -0.047, -0.066), (0.012, 0.012, 0.016), bevel=0.0035)
        for sz in (-0.050, 0.050):
            m.box('anodized_dark', (s * 0.040, -0.034, sz), (0.008, 0.028, 0.012), bevel=0.0026)

    # ---------------- rotor pods (child nodes, spin about local Y) ----------------
    for name, sx, sz in rotors:
        G = name
        # motor bell
        m.revolve('anodized_dark', [(0.0, 0.0), (0.0195, 0.0), (0.0215, 0.0020), (0.0215, 0.0210), (0.0195, 0.0235),
                                    (0.0, 0.0235)], center=(0, 0, 0), segs=22, group=G)
        capsule_ring(m, 'ember_anodized', (0, 0.0195, 0), 0.0226, 0.0190, 0.0045, axis='y', segs=22, group=G)
        # prop hub + cap
        m.rod('graphite', (0, 0.018, 0), (0, 0.0335, 0), 0.0115, segs=16, chamfer=0.0020, group=G)
        m.revolve('ember_anodized', [(0.0, 0.0330), (0.0085, 0.0330), (0.0070, 0.0390), (0.0, 0.0405)],
                  center=(0, 0, 0), axis='y', segs=14, group=G)
        # two-blade carbon prop (CW / CCW alternating like a real quad)
        dirn = 1.0 if (sx * sz) > 0 else -1.0
        add_blade(m, 'blade', 0.098, 0.028, 0.014, 0.0052, 0.0022, origin=(0, 0.0290, 0), rot_y_deg=0.0,
                  twist0=24.0 * dirn, twist1=5.0 * dirn, group=G, flip=(dirn < 0))
        add_blade(m, 'blade', 0.098, 0.028, 0.014, 0.0052, 0.0022, origin=(0, 0.0290, 0), rot_y_deg=180.0,
                  twist0=24.0 * dirn, twist1=5.0 * dirn, group=G, flip=(dirn < 0))
    return m


# ----------------------------------------------------------------------------------------------
# registry
# ----------------------------------------------------------------------------------------------

BUILDERS = {
    'mk17': ('mk17_pulse.glb', build_mk17),
    'raptor': ('raptor50.glb', build_raptor),
    'hornet': ('hornet9.glb', build_hornet),
    'drone': ('drone_quad.glb', build_drone),
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--out', default=os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..',
                                                   'app', 'src', 'main', 'assets', 'models3d'))
    ap.add_argument('--only', default=None)
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    ap_style = os.environ.get('RW_GUN_STYLE', 'realistic')
    mats_stylised = materials()
    mats_real = materials_realistic() if ap_style == 'realistic' else mats_stylised
    tex = textures()
    for key, (fname, fn) in BUILDERS.items():
        if args.only and args.only != key:
            continue
        m = fn()
        mn, mx = m.bounds()
        stats, tv, tt = m.stats()
        out = os.path.join(args.out, fname)
        mats = mats_real if key in REALISTIC_KEYS else mats_stylised
        size = m.export_glb(out, mats, tex)
        print(f'{fname}: {size} bytes, {size/1024:.0f} KB | verts={tv} tris={tt} | bbox min={mn.round(3)} max={mx.round(3)} '
              f'half={((mx-mn)/2).round(3)} | nodes={stats}')


if __name__ == '__main__':
    main()
