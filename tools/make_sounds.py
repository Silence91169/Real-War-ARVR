#!/usr/bin/env python3
"""Synthesizes the Real War sound pack as 44.1 kHz mono 16-bit WAV files (no third-party audio)."""
import math
import os
import random
import struct
import wave

SR = 44100
OUT = "app/src/main/res/raw"
os.makedirs(OUT, exist_ok=True)
random.seed(7)


def write(name, samples):
    path = os.path.join(OUT, name + ".wav")
    with wave.open(path, "w") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1.0, min(1.0, s)) * 32767)) for s in samples))
    print("wrote", path, f"{len(samples)/SR:.2f}s")


def env(t, attack, decay):
    return min(1.0, t / attack) * math.exp(-t / decay)


def laser(dur=0.22, f0=1500, f1=160, decay=0.07):
    n = int(SR * dur)
    out = []
    phase = 0.0
    for i in range(n):
        t = i / SR
        f = f1 + (f0 - f1) * math.exp(-t / 0.045)
        phase += 2 * math.pi * f / SR
        s = math.sin(phase) + 0.35 * math.sin(phase * 0.5) + 0.15 * math.sin(phase * 2.0)
        out.append(s * env(t, 0.002, decay) * 0.6)
    return out


def hit_confirm():
    n = int(SR * 0.16)
    out = []
    for i in range(n):
        t = i / SR
        s = 0.6 * math.sin(2 * math.pi * 1320 * t) * math.exp(-t / 0.035)
        s += 0.4 * math.sin(2 * math.pi * 1980 * t) * math.exp(-max(0, t - 0.03) / 0.045) * (1 if t > 0.03 else 0)
        out.append(s * 0.7)
    return out


def hit_blocked():
    n = int(SR * 0.12)
    out = []
    for i in range(n):
        t = i / SR
        s = math.sin(2 * math.pi * 190 * t) * math.exp(-t / 0.045) + 0.25 * math.sin(2 * math.pi * 95 * t) * math.exp(-t / 0.06)
        out.append(s * 0.55)
    return out


def elimination():
    notes = [523.25, 659.25, 783.99, 1046.5]
    out = []
    for k, f in enumerate(notes):
        n = int(SR * 0.11)
        for i in range(n):
            t = i / SR
            s = math.sin(2 * math.pi * f * t) + 0.3 * math.sin(2 * math.pi * f * 2 * t)
            out.append(s * 0.33 * env(t, 0.004, 0.06))
    return out


def damage():
    n = int(SR * 0.28)
    out = []
    for i in range(n):
        t = i / SR
        noise = (random.random() * 2 - 1) * math.exp(-t / 0.05)
        tone = math.sin(2 * math.pi * (110 - 40 * t / 0.28) * t)
        out.append(0.45 * tone * env(t, 0.004, 0.12) + 0.35 * noise)
    return out


def respawn():
    n = int(SR * 0.38)
    out = []
    for i in range(n):
        t = i / SR
        f = 300 + 800 * (t / 0.38) ** 1.5
        s = math.sin(2 * math.pi * f * t) + 0.25 * math.sin(2 * math.pi * f * 1.5 * t)
        out.append(s * 0.35 * math.sin(math.pi * t / 0.38) ** 0.7)
    return out


def ui_tap():
    n = int(SR * 0.055)
    return [(math.sin(2 * math.pi * 880 * i / SR) + 0.4 * math.sin(2 * math.pi * 1760 * i / SR)) * 0.28 * env(i / SR, 0.002, 0.012) for i in range(n)]


def match_start():
    out = []
    for f, dur in [(392, 0.14), (523.25, 0.14), (659.25, 0.16), (783.99, 0.28)]:
        n = int(SR * dur)
        for i in range(n):
            t = i / SR
            out.append((0.65 * math.sin(2 * math.pi * f * t) + 0.2 * math.sin(2 * math.pi * 2 * f * t)) * 0.34 * env(t, 0.006, dur * 0.7))
    return out


def match_end():
    out = []
    for f, dur in [(783.99, 0.18), (659.25, 0.18), (523.25, 0.18), (392.0, 0.45)]:
        n = int(SR * dur)
        for i in range(n):
            t = i / SR
            out.append((0.6 * math.sin(2 * math.pi * f * t) + 0.3 * math.sin(2 * math.pi * f * 0.5 * t)) * 0.36 * env(t, 0.008, dur * 0.8))
    return out


def cooling_alert():
    n = int(SR * 0.42)
    out = []
    for i in range(n):
        t = i / SR
        gate = 1.0 if (t % 0.21) < 0.11 else 0.0
        s = (math.sin(2 * math.pi * 740 * t) if (t % 0.42) < 0.21 else math.sin(2 * math.pi * 587 * t)) * gate
        out.append(s * 0.26 * env(t, 0.01, 0.6))
    return out


# retired by the combat overhaul (replaced by recorded CC0 cues): write("laser_shot", laser())
# retired by the combat overhaul (replaced by recorded CC0 cues): write("hit_confirm", hit_confirm())
# retired by the combat overhaul (replaced by recorded CC0 cues): write("hit_blocked", hit_blocked())
# retired by the combat overhaul (replaced by recorded CC0 cues): write("elimination", elimination())
# retired by the combat overhaul (replaced by recorded CC0 cues): write("damage", damage())
write("respawn", respawn())
write("ui_tap", ui_tap())
write("match_start", match_start())
write("match_end", match_end())
write("cooling_alert", cooling_alert())
