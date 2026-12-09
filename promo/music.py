"""Original synthesized promo soundtrack: 115 BPM, C major, 8-bar loop.

Pure standard library. Melody (square+triangle), bass (sine), soft chord
plucks, kick (pitch-dropping sine) and shaker (differenced noise).
The loop is phased so a C major chord lands on the beat nearest the end
card and is held into a 1.5 s fade-out.
"""
from __future__ import annotations

import math
import random
import struct
import sys
import wave
from pathlib import Path

import storyboard

BPM = 115
BEAT = 60.0 / BPM
LOOP_BEATS = 32
FADE_OUT = 1.5
PEAK = 0.85  # about -1.4 dBFS

# Chords per bar: (bass midi, chord tones midi). Not the usual I-V-vi-IV.
BARS = [
    (36, (60, 64, 67)),   # C
    (40, (59, 64, 67)),   # Em
    (38, (62, 65, 69)),   # Dm
    (43, (59, 62, 67)),   # G
    (41, (60, 65, 69)),   # F
    (40, (60, 64, 67)),   # C/E
    (38, (62, 65, 69)),   # Dm
    (43, (59, 62, 67)),   # G
]

# Melody per bar: (midi, beats); durations sum to 4.
MELODY = [
    [(76, 1), (79, .5), (76, .5), (74, 1), (72, 1)],
    [(71, 1), (76, .5), (79, .5), (76, 2)],
    [(77, 1), (81, .5), (77, .5), (76, 1), (74, 1)],
    [(71, .5), (74, .5), (79, 1), (77, 1), (74, 1)],
    [(81, 1), (84, .5), (81, .5), (79, 1), (77, 1)],
    [(79, 1), (76, .5), (79, .5), (84, 2)],
    [(74, 1), (77, .5), (81, .5), (79, 1), (77, 1)],
    [(76, .5), (74, .5), (71, 1), (74, 2)],
]


def hz(midi: float) -> float:
    return 440.0 * 2 ** ((midi - 69) / 12)


def end_card_start() -> float:
    t = 0.0
    for seg in storyboard.TIMELINE:
        if seg.kind == "end":
            return t
        t += seg.dur
    raise ValueError("timeline has no end segment")


def snapped_end_time() -> float:
    """End-card start snapped to the nearest beat of the 115 BPM grid."""
    return round(end_card_start() / BEAT) * BEAT


class Mix:
    def __init__(self, seconds: float, sr: int):
        self.sr = sr
        self.n = round(seconds * sr)
        self.L = [0.0] * self.n
        self.R = [0.0] * self.n

    def note(self, t0, dur, freq, amp, wave_fn, attack=0.01, decay=3.0,
             release=0.08, pan=0.0, end=None):
        """Add a note; `end` (seconds) hard-limits the note's release start."""
        sr = self.sr
        if end is not None:
            dur = min(dur, end - t0)
            if dur <= 0:
                return
        start = int(t0 * sr)
        total = int((dur + release) * sr)
        gl = amp * math.cos((pan + 1) * math.pi / 4)
        gr = amp * math.sin((pan + 1) * math.pi / 4)
        L, R, n = self.L, self.R, self.n
        step = freq / sr
        for i in range(total):
            k = start + i
            if k >= n:
                break
            t = i / sr
            env = min(t / attack, 1.0) * math.exp(-decay * t)
            if t > dur:
                env *= max(0.0, 1.0 - (t - dur) / release)
            v = wave_fn((i * step) % 1.0) * env
            L[k] += v * gl
            R[k] += v * gr

    def kick(self, t0, amp=0.55):
        sr = self.sr
        start = int(t0 * sr)
        phase = 0.0
        for i in range(int(0.22 * sr)):
            k = start + i
            if k >= self.n:
                break
            t = i / sr
            f = 45 + 95 * math.exp(-t * 28)
            phase += f / sr
            v = math.sin(2 * math.pi * phase) * math.exp(-t * 16) * amp
            self.L[k] += v
            self.R[k] += v

    def shaker(self, t0, rng, amp=0.07, pan=0.3):
        sr = self.sr
        start = int(t0 * sr)
        prev = 0.0
        gl = amp * math.cos((pan + 1) * math.pi / 4)
        gr = amp * math.sin((pan + 1) * math.pi / 4)
        for i in range(int(0.07 * sr)):
            k = start + i
            if k >= self.n:
                break
            x = rng.uniform(-1, 1)
            v = (x - prev) * math.exp(-i / sr * 55)  # first difference = high-pass
            prev = x
            self.L[k] += v * gl
            self.R[k] += v * gr


def tri(p):
    return 4 * abs(p - 0.5) - 1


def lead(p):
    return 0.35 * (1.0 if p < 0.5 else -1.0) + 0.65 * tri(p)


def sine(p):
    return math.sin(2 * math.pi * p)


def render(path: Path, seconds: float, sr: int = 44100) -> None:
    rng = random.Random(7)
    mix = Mix(seconds, sr)
    end_beat = round(min(end_card_start(), seconds) / BEAT)
    end_t = end_beat * BEAT                       # snap to the nearest beat
    # Shift the loop so its downbeat (C chord) lands on end_beat.
    phase = (-end_beat) % LOOP_BEATS
    drums_from = 16                               # first 16 beats: no drums

    nbeats = end_beat
    for b in range(nbeats):
        t = b * BEAT
        lb = (b + phase) % LOOP_BEATS
        bar, bib = divmod(lb, 4)
        bass, chord = BARS[bar]
        # bass on beats 1 and 3 (root, then root an octave up in the 3rd beat)
        if bib == 0:
            mix.note(t, 1.7 * BEAT, hz(bass), 0.30, sine, 0.01, 1.2, 0.1, end=end_t)
        elif bib == 2:
            mix.note(t, 1.7 * BEAT, hz(bass + (7 if bar in (1, 3, 7) else 12)),
                     0.22, sine, 0.01, 1.5, 0.1, end=end_t)
        # off-beat chord plucks on beats 2 and 4
        if bib in (1, 3):
            for j, m in enumerate(chord):
                mix.note(t, 0.45 * BEAT, hz(m), 0.045, tri, 0.005, 6.0, 0.05,
                         pan=-0.5 + 0.5 * j, end=end_t)
        # drums
        if b >= drums_from:
            if bib in (0, 2):
                mix.kick(t)
            mix.shaker(t, rng, 0.05, 0.3)
            mix.shaker(t + BEAT / 2, rng, 0.09, -0.3)
        elif b >= 8:
            mix.shaker(t + BEAT / 2, rng, 0.05, -0.3)

    # Melody notes, walked bar by bar over the same absolute beat grid.
    first_bar_start = -(phase % 4)
    n_bars = (end_beat - first_bar_start + 3) // 4
    for i in range(n_bars):
        bar_start = first_bar_start + 4 * i
        bar_idx = ((bar_start + phase) // 4) % 8
        off = 0.0
        for midi, beats in MELODY[bar_idx]:
            ab = bar_start + off
            off += beats
            if ab < 0 or ab >= end_beat:
                continue
            mix.note(ab * BEAT, beats * BEAT * 0.92, hz(midi), 0.15, lead,
                     0.012, 2.2, 0.09, pan=0.15, end=end_t)

    # Tail: sustained tonic chord on the end-card beat, then fade.
    for m, a, p in ((36, 0.30, 0.0), (48, 0.10, 0.0), (60, 0.09, -0.4),
                    (64, 0.09, 0.0), (67, 0.09, 0.4), (72, 0.05, 0.2)):
        mix.note(end_t, seconds - end_t, hz(m), a, sine if m < 50 else tri,
                 0.02, 0.15, 0.05, pan=p)
    mix.note(end_t, 2.0, hz(84), 0.07, lead, 0.01, 1.8, 0.2, pan=0.2)
    mix.kick(end_t, 0.45)

    # Fade-out, normalise, write.
    n = mix.n
    fade_n = int(FADE_OUT * sr)
    for i in range(fade_n):
        g = (fade_n - 1 - i) / fade_n
        mix.L[n - fade_n + i] *= g
        mix.R[n - fade_n + i] *= g
    peak = max(max(map(abs, mix.L)), max(map(abs, mix.R)), 1e-9)
    scale = PEAK * 32767 / peak
    frames = bytearray()
    pack = struct.Struct("<hh").pack
    for l, r in zip(mix.L, mix.R):
        frames += pack(int(l * scale), int(r * scale))
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as w:
        w.setnchannels(2)
        w.setsampwidth(2)
        w.setframerate(sr)
        w.writeframes(bytes(frames))


if __name__ == "__main__":
    out = storyboard.OUT / "music.wav"
    render(out, storyboard.total_duration())
    print(out, file=sys.stderr)
