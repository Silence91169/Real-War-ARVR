#!/usr/bin/env python3
"""
Builds RealWar's combat audio pack (app/src/main/res/raw/*.ogg) from licensed source recordings.

Sources (all verified CC0 public domain, see AUDIO_CREDITS.md):
  --ffsl  The Free Firearm Sound Library "Prepared SFX Library" (Ben Jaszczak, Brian Nelson,
          Kevin Heras, Matthew Nanney), https://opengameart.org/content/the-free-firearm-sound-library
  --oga   OpenGameArt CC0 packs (reloads, shotgun reloads, clicks, impacts; URLs in AUDIO_CREDITS.md)
  --fs    Freesound CC0 sounds, saved as fs_<id>.mp3 (HQ previews; ids in AUDIO_CREDITS.md)

Processing per asset: decode -> mono 48 kHz -> cut one event (onset detected) -> optional gentle
high/low-pass -> 1 ms fade in / shaped fade out -> loudness match (RMS of the first 120 ms, peak
ceiling -1 dBFS, no clipping) -> Ogg Vorbis q5. No pitch shifting is used to disguise recordings.

Usage:
  python3 -I tools/audio/build_combat_audio.py --ffsl <dir> --oga <dir> --fs <dir> \
      --out app/src/main/res/raw --manifest docs/audio_manifest.json
"""
import argparse
import json
import os
import subprocess

import numpy as np

SR = 48000


def load(path):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-ac', '1', '-ar', str(SR), '-f', 'f32le', '-'],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, dtype=np.float32).astype(np.float64)


def envelope(x, win=240):
    n = len(x) // win
    return np.sqrt(np.mean(x[:n * win].reshape(n, win) ** 2, axis=1) + 1e-12)


def shot_starts(x, rel_db=-24.0, min_gap_s=1.2, win=240):
    """Onsets of isolated events (clusters closer than min_gap_s are one event + reflections)."""
    e = envelope(x, win)
    thr = e.max() * 10 ** (rel_db / 20)
    starts, last = [], -1e9
    for i in range(1, len(e)):
        if e[i] >= thr > e[i - 1]:
            t = i * win
            if (t - last) / SR >= min_gap_s:
                starts.append(t)
            last = t
    return starts


def biquad(x, kind, fc, q=0.707):
    w0 = 2 * np.pi * fc / SR
    c, s = np.cos(w0), np.sin(w0)
    a = s / (2 * q)
    if kind == 'lp':
        b = [(1 - c) / 2, 1 - c, (1 - c) / 2]
    else:
        b = [(1 + c) / 2, -(1 + c), (1 + c) / 2]
    A = [1 + a, -2 * c, 1 - a]
    b = [v / A[0] for v in b]; A = [v / A[0] for v in A]
    y = np.zeros_like(x); x1 = x2 = y1 = y2 = 0.0
    for n in range(len(x)):
        v = b[0] * x[n] + b[1] * x1 + b[2] * x2 - A[1] * y1 - A[2] * y2
        x2, x1, y2, y1 = x1, x[n], y1, v
        y[n] = v
    return y


def finish(seg, target_db, fade_out_frac=0.45, lp=None, hp=None, fade_in_ms=1.0):
    seg = seg.copy()
    if hp:
        seg = biquad(seg, 'hp', hp)
    if lp:
        seg = biquad(seg, 'lp', lp)
    n = len(seg)
    fi = max(1, int(SR * fade_in_ms / 1000))
    seg[:fi] *= np.linspace(0, 1, fi)
    fo = max(1, int(n * fade_out_frac))
    seg[n - fo:] *= np.linspace(1, 0, fo) ** 2
    head = seg[:min(n, int(0.12 * SR))]
    rms = np.sqrt(np.mean(head ** 2) + 1e-12)
    gain = 10 ** (target_db / 20) / rms
    peak = np.abs(seg).max() * gain
    ceiling = 10 ** (-1.0 / 20)
    if peak > ceiling:
        gain *= ceiling / peak
    return seg * gain


def write_ogg(seg, path):
    data = np.clip(seg, -1, 1).astype(np.float32).tobytes()
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'f32le', '-ar', str(SR), '-ac', '1', '-i', '-',
                    '-c:a', 'libvorbis', '-q:a', '5', path], input=data, check=True)


class Builder:
    def __init__(self, a):
        self.a = a
        self.manifest = []
        self.cache = {}

    def src(self, kind, rel):
        base = {'ffsl': self.a.ffsl, 'oga': self.a.oga, 'fs': self.a.fs}[kind]
        p = os.path.join(base, rel)
        if p not in self.cache:
            self.cache[p] = load(p)
        return p, self.cache[p]

    def emit(self, name, seg, source, note, kind, rel):
        out = os.path.join(self.a.out, name + '.ogg')
        write_ogg(seg, out)
        self.manifest.append({'asset': name + '.ogg', 'source_pack': kind, 'source_file': rel,
                              'duration_s': round(len(seg) / SR, 3), 'processing': note})

    def shots(self, prefix, sources, count, length_s, target_db, lp=None, hp=None, fade=0.45):
        """One fire variant per isolated shot, cycling through the listed recordings."""
        picks = []
        for kind, rel in sources:
            p, x = self.src(kind, rel)
            for s in shot_starts(x):
                picks.append((kind, rel, x, s))
        # interleave sources so variants come from different recordings / mic positions
        by_src = {}
        for pk in picks:
            by_src.setdefault(pk[1], []).append(pk)
        order, i = [], 0
        while len(order) < len(picks):
            for k in by_src:
                if i < len(by_src[k]):
                    order.append(by_src[k][i])
            i += 1
        assert len(order) >= count, f'{prefix}: only {len(order)} shots'
        for n, (kind, rel, x, s) in enumerate(order[:count], 1):
            a = max(0, s - int(0.005 * SR))
            seg = finish(x[a:a + int(length_s * SR)], target_db, fade, lp, hp)
            self.emit(f'{prefix}_{n}', seg, rel, f'shot #{n} @{a / SR:.2f}s, {length_s}s, mono 48k, rms {target_db} dB'
                      + (f', lowpass {lp} Hz' if lp else '') + (f', highpass {hp} Hz' if hp else ''), kind, rel)
        # Environmental tail: the room/reflection part of the first shot (played on trigger release).
        kind, rel, x, s = order[0]
        a = s + int(0.10 * SR)
        tail = x[a:a + int(1.4 * SR)]
        if len(tail) > SR // 4:
            seg = finish(tail, target_db - 9, 0.75, lp, hp, fade_in_ms=25)
            self.emit(f'{prefix}_tail', seg, rel, 'reflection tail 0.10-1.50 s after shot', kind, rel)

    def cut(self, name, kind, rel, t0, t1, target_db, lp=None, hp=None, fade=0.35, mix=None):
        p, x = self.src(kind, rel)
        seg = x[int(t0 * SR):int(t1 * SR)]
        note = f'cut {t0:.2f}-{t1:.2f}s'
        if mix:
            mk, mrel, m0, m1, mg = mix
            _, y = self.src(mk, mrel)
            y = y[int(m0 * SR):int(m1 * SR)] * mg
            if len(y) < len(seg):
                y = np.pad(y, (0, len(seg) - len(y)))
            seg = seg + y[:len(seg)]
            note += f' + {mrel} {m0:.2f}-{m1:.2f}s x{mg}'
        seg = finish(seg, target_db, fade, lp, hp)
        self.emit(name, seg, rel, note + (f', lowpass {lp}' if lp else '') + (f', highpass {hp}' if hp else ''), kind, rel)


FF = 'ffsl'
OG = 'oga'
FS = 'fs'


def build(b):
    # ---------------- weapon fire (each weapon uses its own recorded firearm, never pitch-shifted) ----
    W = [
        # prefix, [(pack, file)], length s, rms target dB, lowpass, highpass
        ('wf_vx9', [(FF, 'Walther PPQ/X_39P.wav'), (FF, 'Walther PPQ/X_31P.wav')], 0.85, -12, None, 60),
        ('wf_bravo45', [(FF, '1911/A_42P.wav'), (FF, '1911/A_34P.wav')], 0.95, -11, None, 50),
        ('wf_kodiak', [(FF, 'Smith & Wesson 642/V_27P.wav'), (FF, 'Smith & Wesson 642/V_22P.wav')], 1.25, -10, None, 40),
        ('wf_vespa', [(FF, 'Carl Gustav M45/G_31P.wav'), (FF, 'Carl Gustav M45/G_20P.wav')], 0.45, -12, None, 60),
        # WARDEN-10 is integrally suppressed in game: small-calibre recording + low-pass, quieter.
        ('wf_warden', [(FF, 'Ruger Mark III/R_35P.wav'), (FF, 'Ruger Mark III/R_30P.wav')], 0.40, -17, 2600, 80),
        ('wf_hornet', [(FF, 'PPSh/P_30P.wav')], 0.50, -12, None, 60),
        ('wf_mk17', [(FF, 'SKS/U_14P.wav'), (FF, 'SKS/U_19P.wav')], 0.90, -11, None, 45),
        ('wf_ar556', [(FF, 'AR-15/D_32P.wav'), (FF, 'AR-15/D_24P.wav')], 0.55, -11, None, 50),
        ('wf_kestrel', [(FF, 'AK-47/C_28P.wav'), (FF, 'AK-47/C_31P.wav')], 0.55, -11, None, 50),
        ('wf_talon', [(FF, '1917/B_24P.wav'), (FF, '1917/B_16P.wav')], 0.75, -10, None, 40),
        ('wf_anvil', [(FF, 'Mosin Nagant/M_21P.wav'), (FF, 'Mosin Nagant/M_26P.wav')], 0.55, -10, None, 40),
        ('wf_sentinel', [(FF, 'Savage 10 .300 Blackout/T_27P.wav'), (FF, 'Savage 10 .300 Blackout/T_17P.wav')], 1.30, -10, None, 40),
        ('wf_raptor', [(FF, 'Tikka/W_29P.wav'), (FF, 'Tikka/W_24P.wav')], 1.70, -9, None, 35),
        ('wf_hammer12', [(FF, 'Nova/O_21P.wav'), (FF, 'Nova/O_17P.wav')], 1.25, -9, None, 35),
        ('wf_breacher', [(FF, 'CD/H_21P.wav'), (FF, 'CD/H_16P.wav'), (FF, 'Model 12/K_22P.wav')], 0.90, -10, None, 40),
    ]
    for prefix, srcs, length, db, lp, hp in W:
        b.shots(prefix, srcs, 3, length, db, lp=lp, hp=hp)

    # ---------------- reload stages ----------------
    R = 'fs_432141.mp3'   # MaximBomba rifle reload
    P = 'fs_432139.mp3'   # MaximBomba pistol reload
    M = 'fs_363167.mp3'   # SamsterBirdies mag reload
    b.cut('rl_rifle_out', FS, R, 0.00, 0.58, -16)
    b.cut('rl_rifle_in', FS, R, 0.63, 1.26, -14)
    b.cut('rl_rifle_chamber', FS, R, 1.29, 2.20, -14)
    b.cut('rl_pistol_out', FS, P, 0.00, 0.56, -16)
    b.cut('rl_pistol_in', FS, P, 0.58, 1.05, -14)
    b.cut('rl_pistol_chamber', FS, P, 1.07, 1.90, -14)
    b.cut('rl_smg_out', OG, 'gunreload1.wav', 0.10, 1.20, -16)
    b.cut('rl_smg_in', OG, 'gunreload1.wav', 1.24, 1.58, -14, fade=0.5)
    b.cut('rl_smg_chamber', OG, 'reload.wav', 1.02, 1.59, -14)
    b.cut('rl_heavy_out', FS, M, 0.30, 1.40, -15)
    b.cut('rl_heavy_in', OG, 'assaultriflereload1_0.wav', 0.20, 0.98, -13)
    b.cut('rl_heavy_chamber', FS, 'fs_855599.mp3', 0.00, 0.86, -13)
    b.cut('rl_rev_out', FS, 'fs_205126.mp3', 0.40, 1.50, -17)
    b.cut('rl_rev_in', OG, 'clipload1.wav', 0.06, 0.26, -14, fade=0.4)
    b.cut('rl_rev_chamber', OG, 'clipload2.wav', 0.04, 0.21, -14, fade=0.4)
    SG = 'shotgunsounds/ShotgunSounds/4 Shell Reload.mp3'
    b.cut('rl_shell_1', OG, SG, 0.02, 0.95, -15)
    b.cut('rl_shell_2', OG, SG, 1.10, 2.05, -15)
    b.cut('rl_shell_3', OG, SG, 2.16, 3.10, -15)
    b.cut('mech_pump_1', OG, 'shotgunsounds/ShotgunSounds/Rack.mp3', 0.55, 1.13, -12)
    b.cut('mech_pump_2', FS, 'fs_351226.mp3', 0.25, 1.05, -12)
    b.cut('rl_start_cloth', OG, 'equipmentclicks.wav', 1.02, 1.40, -20, fade=0.6)

    # ---------------- handling ----------------
    b.cut('dry_click_1', OG, 'equipment_clicks3.wav', 0.19, 0.33, -16, hp=300, fade=0.5)
    b.cut('dry_click_2', OG, 'equipment_clicks3.wav', 0.87, 1.01, -16, hp=300, fade=0.5)
    b.cut('dry_click_3', OG, 'equipment_clicks3.wav', 1.46, 1.58, -16, hp=300, fade=0.5)
    b.cut('equip_pistol', FS, 'fs_155174.mp3', 0.08, 0.41, -14)
    b.cut('equip_rifle', OG, 'gun_reload_-_starninjas/gun_reload.1.ogg', 0.16, 0.95, -15)
    b.cut('equip_heavy', FS, 'fs_855599.mp3', 0.40, 0.86, -14)
    b.cut('equip_shotgun', OG, 'shotguncock_0.wav', 0.02, 0.47, -13)

    # ---------------- casings ----------------
    b.cut('shell_brass_1', FS, 'fs_205126.mp3', 2.86, 3.40, -24)
    b.cut('shell_brass_2', FS, 'fs_205126.mp3', 5.14, 5.70, -24)
    b.cut('shell_brass_3', FS, 'fs_318964.mp3', 2.60, 3.10, -24)
    b.cut('shell_shotgun_1', FS, 'fs_147261.mp3', 1.05, 1.65, -24)
    b.cut('shell_shotgun_2', FS, 'fs_147261.mp3', 2.68, 3.28, -24)

    # ---------------- material impacts ----------------
    BF = 'sfx_breaking_and_falling/'
    QI = 'qubodupImpact/qubodupImpact/'
    b.cut('imp_metal_1', OG, BF + 'bfh1_metal_hit_01.ogg', 0, 0.24, -14)
    b.cut('imp_metal_2', OG, BF + 'bfh1_metal_hit_04.ogg', 0, 0.40, -14)
    b.cut('imp_metal_3', OG, QI + 'qubodupImpactMetal.flac', 0, 0.50, -14)
    b.cut('imp_concrete_1', FS, 'fs_321478.mp3', 0.44, 0.84, -14)
    b.cut('imp_concrete_2', OG, BF + 'bfh1_rock_hit_01.ogg', 0, 0.11, -14, fade=0.3)
    b.cut('imp_concrete_3', OG, QI + 'qubodupImpactStone.flac', 0, 0.50, -14)
    b.cut('imp_wood_1', OG, BF + 'bfh1_wood_hit_01.ogg', 0, 0.25, -14)
    b.cut('imp_wood_2', OG, BF + 'bfh1_wood_hit_02.ogg', 0, 0.28, -14)
    b.cut('imp_wood_3', OG, QI + 'qubodupImpactWood.flac', 0, 0.45, -14)
    b.cut('imp_glass_1', OG, BF + 'bfh1_glass_hit_01.ogg', 0, 0.30, -15)
    b.cut('imp_glass_2', OG, BF + 'bfh1_glass_hit_02.ogg', 0, 0.33, -15)
    b.cut('imp_glass_3', FS, 'fs_406261.mp3', 0.05, 0.70, -15)
    b.cut('imp_dirt_1', FS, 'fs_567701.mp3', 1.54, 1.85, -16, lp=4000)
    b.cut('imp_dirt_2', FS, 'fs_567701.mp3', 4.09, 4.40, -16, lp=4000)
    b.cut('imp_dirt_3', OG, BF + 'bfh1_rock_falling_04.ogg', 0, 0.32, -16, lp=3500)
    b.cut('imp_armor_1', OG, 'thud2.wav', 0, 0.58, -13, lp=5000)
    b.cut('imp_armor_2', OG, 'thud3.wav', 0, 0.42, -13, lp=5000)
    b.cut('imp_armor_3', OG, BF + 'bfh1_metal_hit_02.ogg', 0, 0.55, -13, lp=3800)
    # Drone body: metal hit mixed with a short electrical spark.
    b.cut('imp_drone_1', OG, BF + 'bfh1_metal_hit_05.ogg', 0, 0.36, -13, mix=(FS, 'fs_94132.mp3', 0.10, 0.36, 0.6))
    b.cut('imp_drone_2', OG, BF + 'bfh1_metal_hit_06.ogg', 0, 0.37, -13, mix=(FS, 'fs_160421.mp3', 0.0, 0.30, 0.35))
    b.cut('imp_drone_3', OG, BF + 'bfh1_metal_hit_03.ogg', 0, 0.46, -13, mix=(FS, 'fs_160421.mp3', 0.40, 0.70, 0.35))
    b.cut('imp_shield_1', FS, 'fs_138489.mp3', 0, 0.11, -15, fade=0.5)
    b.cut('imp_shield_2', FS, 'fs_350602.mp3', 0.02, 0.29, -15)
    b.cut('imp_shield_3', FS, 'fs_478809.mp3', 1.00, 1.60, -15)
    b.cut('imp_generic_1', OG, BF + 'bfh1_hit_04.ogg', 0, 0.40, -15)
    b.cut('imp_generic_2', OG, BF + 'bfh1_hit_10.ogg', 0, 0.30, -15)
    b.cut('imp_generic_3', OG, BF + 'bfh1_hit_11.ogg', 0, 0.30, -15)
    b.cut('imp_unknown_1', OG, BF + 'bfh1_hit_05.ogg', 0, 0.27, -20, lp=6000)
    b.cut('imp_unknown_2', OG, BF + 'bfh1_hit_09.ogg', 0, 0.26, -20, lp=6000)
    b.cut('imp_unknown_3', OG, BF + 'bfh1_misc_04.ogg', 0, 0.25, -20, lp=6000)

    # ---------------- game feedback (recorded replacements for the old synthesized beeps) ----------
    b.cut('fb_hit_tick', OG, 'clink2.wav', 0, 0.12, -22, hp=1500, fade=0.6)
    b.cut('fb_kill_thud', OG, 'thud3.wav', 0, 0.42, -14, lp=2500, mix=(OG, 'clink3.wav', 0, 0.20, 0.35))
    b.cut('fb_blocked', OG, 'bong1.wav', 0, 0.30, -20, lp=2200, fade=0.6)
    b.cut('fb_damage', OG, 'thud2.wav', 0, 0.45, -14, lp=1400)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--ffsl', required=True)
    ap.add_argument('--oga', required=True)
    ap.add_argument('--fs', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--manifest', required=True)
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    b = Builder(a)
    build(b)
    with open(a.manifest, 'w') as f:
        json.dump(b.manifest, f, indent=1)
    print(f'{len(b.manifest)} assets written')


if __name__ == '__main__':
    main()
