"""Render the promo video frame by frame with Pillow and encode it with ffmpeg.

    promo/.venv/bin/python promo/render.py                 # promo.mp4 + cover.jpg + cover_bili.jpg
    promo/.venv/bin/python promo/render.py --preview 12.3  # one frame -> out/preview-12.30.png

Timing: segment i starts at the sum of the earlier durations. From segment 1 on, each segment
is already on screen XFADE seconds before its start, cross-fading over the end of the previous
one (storyboard: the cross-transition is counted in the previous segment's dur). A segment's
local time t therefore runs from 0 to lead + dur, lead = XFADE (0 for the first segment); a clip
uses the recording's [trim, trim + lead + dur].
"""
from __future__ import annotations

import argparse
import contextlib
import math
import os
import random
import subprocess
import sys
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))

from storyboard import (  # noqa: E402
    FONT, FPS, H, OUT, ROOT, TIMELINE, W, XFADE, Segment, total_duration,
)

# ---------------------------------------------------------------- easing


def clamp01(x: float) -> float:
    return 0.0 if x < 0 else 1.0 if x > 1 else x


def ease_out_cubic(x: float) -> float:
    x = clamp01(x)
    return 1 - (1 - x) ** 3


def ease_out_back(x: float, s: float = 1.70158) -> float:
    x = clamp01(x)
    return 1 + (s + 1) * (x - 1) ** 3 + s * (x - 1) ** 2


def ease_in_out_cubic(x: float) -> float:
    x = clamp01(x)
    return 4 * x ** 3 if x < 0.5 else 1 - (-2 * x + 2) ** 3 / 2


def prog(t: float, start: float, dur: float) -> float:
    return clamp01((t - start) / dur)


# ---------------------------------------------------------------- look

INK = (74, 42, 24)              # outline / dark text
WARM = ((255, 222, 160), (255, 158, 118))   # title, clips, end: top -> bottom
CARD_WARM = [((255, 228, 170), (255, 170, 120)),
             ((255, 214, 196), (246, 150, 150)),
             ((255, 236, 170), (250, 178, 100))]
PILL = [(242, 107, 58), (46, 155, 218), (59, 170, 92), (232, 93, 154),
        (155, 93, 229), (224, 122, 0), (232, 80, 79)]
# Category pill: white body, colored rim and text, so it never stacks the same hue under a
# game's colored HUD capsule. Its top sits ~35 px below the HUD row (which ends near y 186 on
# screen once the clip is framed), not touching it.
PILL_TOP = 222

CLIP_RECT = ((W - 1536) // 2, (H - 864) // 2, (W + 1536) // 2, (H + 864) // 2)
CLIP_CROP = "crop=1888:1062:16:9"   # drop the green focus hairline, keep exactly 16:9
CHR_SCALE = 1.5                     # px per character design unit

# cheering (_1) poses without the happy-tear marks some of them have
TITLE_CHRS = ["c36625a41", "tfcee3217", "c5e8e23e1", "t38ad9696", "c79ac8baf", "c064f8c8b"]
END_CHRS = ["t512a1e82", "c2d79d3c1", "t5e857f0d"]
# per card: poster game, character pose (_1 cheering, _4 sleepy), poster on the left?
CARDS = [("tvpiano", "tce1ee96f_1", True),
         ("tvpet", "c2953f08f_4", False),
         ("tvhanzi", "tb9a6f4d2_1", True)]

WALL_W, WALL_H, WALL_GAP = 384, 216, 24
WALL_ROWS = 4
WALL_PER_ROW = 8
WALL_SCROLL = 420                       # px each row travels
WALL_BASE = [-100, -468, -300, -620]    # x of slot 0 per row at the start
WALL_TARGET = (1, 2)                    # (row, slot) the camera pushes into; ends at x center
WALL_TARGET_GAME = "tvabc"
WALL_ZOOM = 2.3
WALL_ZOOM_Y = 470                       # where the target poster's center ends on screen
WALL_SKIP = {"tv2048", "tvbomb", "tvlight", "tvreversi", "tvsudoku", "tvxiangqi"}


# ---------------------------------------------------------------- text layout


@dataclass(frozen=True)
class Text:
    text: str
    size: int
    cx: int           # center of the ink box at rest
    cy: int
    style: str        # "outline" (white + dark stroke) | "plate" | "pill"
    stroke: int = 0
    pad: tuple[int, int] = (0, 0)   # backing padding (x, y) for plate / pill

    @property
    def ink(self) -> tuple[int, int]:
        return text_size(self.text, self.size, self.stroke)

    @property
    def box(self) -> tuple[int, int, int, int]:
        """Outer box at rest: ink plus backing padding."""
        w, h = self.ink
        x0 = self.cx - w // 2 - self.pad[0]
        y0 = self.cy - h // 2 - self.pad[1]
        return (x0, y0, x0 + w + 2 * self.pad[0], y0 + h + 2 * self.pad[1])


@lru_cache(maxsize=None)
def font(size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(str(FONT), size)


@lru_cache(maxsize=None)
def text_size(text: str, size: int, stroke: int) -> tuple[int, int]:
    l, t, r, b = font(size).getbbox(text, stroke_width=stroke)
    return (r - l, b - t)


def _seg_number(seg: Segment) -> int:
    """0-based index of seg among the segments of its kind."""
    same = [s for s in TIMELINE if s.kind == seg.kind]
    for i, s in enumerate(same):
        if s is seg:
            return i
    return 0


def card_layout(seg: Segment) -> tuple[bool, int]:
    """(poster on the left?, text column center x)."""
    left = CARDS[_seg_number(seg) % len(CARDS)][2]
    return left, (1400 if left else 520)


def layout(seg: Segment) -> list[Text]:
    """Every text element of a segment at rest: the one layout the renderer draws and the
    safe-area test checks."""
    k, L = seg.kind, seg.lines
    if k == "title":
        return [Text(L[0], 96, W // 2, 380, "outline", 6)]
    if k == "wall":
        return [Text(L[0], 72, W // 2, 790, "plate", pad=(44, 26)),
                Text(L[1], 60, W // 2, 878, "plate", pad=(44, 26))]
    if k == "clip":
        w, h = text_size(L[0], 64, 0)
        px, py = 40, 20
        return [Text(L[0], 64, 120 + px + w // 2, PILL_TOP + py + h // 2, "pill", pad=(px, py))]
    if k == "card":
        _, cx = card_layout(seg)
        return [Text(L[0], 80, cx, 450, "outline", 6),
                Text(L[1], 64, cx, 570, "outline", 5)]
    if k == "end":
        return [Text(L[0], 96, W // 2, 330, "outline", 6),
                Text(L[1], 64, W // 2, 470, "outline", 5)]
    raise ValueError(f"unknown segment kind {k!r}")


def text_boxes(seg: Segment) -> list[tuple[int, int, int, int]]:
    """Outer boxes of every text element in seg (backings included), as drawn at rest."""
    items = layout(seg)
    boxes = [t.box for t in items]
    if seg.kind == "wall":                        # the two lines share one plate
        boxes.append(_union(boxes))
    return boxes


def _union(boxes):
    return (min(b[0] for b in boxes), min(b[1] for b in boxes),
            max(b[2] for b in boxes), max(b[3] for b in boxes))


# ---------------------------------------------------------------- drawing helpers


def gradient(size: tuple[int, int], top, bottom) -> Image.Image:
    w, h = size
    mask = Image.linear_gradient("L").resize((w, h))
    return Image.composite(Image.new("RGB", size, bottom), Image.new("RGB", size, top), mask)


def warm_background(top, bottom, seed: int) -> Image.Image:
    """Warm vertical gradient, a soft light in the middle and a few blurred bokeh circles."""
    bg = gradient((W, H), top, bottom)
    glow = Image.radial_gradient("L").resize((W, int(H * 1.6)))
    glow = glow.crop((0, int(H * 0.3), W, int(H * 1.3)))
    glow = ImageChops.invert(glow).point(lambda v: int(v * 0.45))
    bg = Image.composite(Image.new("RGB", (W, H), (255, 246, 228)), bg, glow)
    rnd = random.Random(seed)
    dots = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(dots)
    for _ in range(14):
        r = rnd.randint(40, 170)
        x, y = rnd.randint(0, W), rnd.randint(0, H)
        d.ellipse((x - r, y - r, x + r, y + r), fill=rnd.randint(40, 90))
    dots = dots.filter(ImageFilter.GaussianBlur(18))
    return Image.composite(Image.new("RGB", (W, H), (255, 255, 255)), bg, dots)


@lru_cache(maxsize=64)
def round_mask(size: tuple[int, int], radius: int) -> Image.Image:
    # drawn at 4x and reduced, so the corners are anti-aliased
    w, h = size
    big = Image.new("L", (w * 4, h * 4), 0)
    ImageDraw.Draw(big).rounded_rectangle((0, 0, w * 4 - 1, h * 4 - 1), radius * 4, fill=255)
    return big.resize(size, Image.LANCZOS)


def shadow(size: tuple[int, int], radius: int, blur: int, opacity: int) -> Image.Image:
    """RGBA soft shadow of a rounded rect, padded by 2*blur on every side."""
    w, h = size
    pad = 2 * blur
    a = Image.new("L", (w + 2 * pad, h + 2 * pad), 0)
    ImageDraw.Draw(a).rounded_rectangle((pad, pad, pad + w, pad + h), radius,
                                        fill=opacity)
    a = a.filter(ImageFilter.GaussianBlur(blur))
    out = Image.new("RGBA", a.size, (60, 30, 10, 0))
    out.putalpha(a)
    return out


def with_alpha(im: Image.Image, alpha: float) -> Image.Image:
    if alpha >= 1:
        return im
    a = im.getchannel("A").point(lambda v: int(v * alpha))
    out = im.copy()
    out.putalpha(a)
    return out


def paste(dst: Image.Image, im: Image.Image, xy, alpha: float = 1.0):
    """Alpha-composite an RGBA sprite onto dst at xy, faded by alpha."""
    if alpha <= 0:
        return
    if alpha < 1:
        im = with_alpha(im, alpha)
    dst.paste(im, (round(xy[0]), round(xy[1])), im)


def paste_scaled(dst: Image.Image, im: Image.Image, cx: float, cy: float, scale: float,
                 alpha: float = 1.0):
    """Paste im centered at (cx, cy), scaled (from a sprite drawn larger, so it stays crisp)."""
    if scale <= 0.01 or alpha <= 0:
        return
    w, h = max(1, round(im.width * scale)), max(1, round(im.height * scale))
    s = im if (w, h) == im.size else im.resize((w, h), Image.LANCZOS)
    paste(dst, s, (cx - w / 2, cy - h / 2), alpha)


# ---------------------------------------------------------------- render context


class Ctx:
    """Assets loaded and pre-scaled once, plus streaming decoders for the clips."""

    def __init__(self):
        self.idx = {}
        for ln in (ROOT / "common" / "chr" / "index.txt").read_text().splitlines():
            p = ln.split()
            if len(p) >= 5:
                self.idx[p[0]] = tuple(float(v) for v in p[1:5])
        self.banners = {p.parts[-4]: p for p in sorted(ROOT.glob("tv*/res/drawable-nodpi/banner.jpg"))}
        self._cache = {}
        self.readers = {}
        self.preview = False

    def memo(self, key, make):
        if key not in self._cache:
            self._cache[key] = make()
        return self._cache[key]

    # text sprites: RGBA, ink box exactly centered; drawn at `over`x so scaling down stays crisp
    def text(self, t: Text, over: float = 1.0) -> Image.Image:
        def make():
            size, stroke = round(t.size * over), round(t.stroke * over)
            f = font(size)
            l, top, r, b = f.getbbox(t.text, stroke_width=stroke)
            im = Image.new("RGBA", (r - l, b - top), (255, 255, 255, 0))
            ImageDraw.Draw(im).text((-l, -top), t.text, font=f, fill=(255, 255, 255),
                                    stroke_width=stroke, stroke_fill=INK)
            return im
        return self.memo(("text", t, over), make)

    def banner(self, game: str, size: tuple[int, int], radius: int) -> Image.Image:
        def make():
            im = Image.open(self.banners[game]).convert("RGB").resize(size, Image.LANCZOS)
            im = im.convert("RGBA")
            im.putalpha(round_mask(size, radius))
            return im
        key = ("banner", game, size, radius)
        if size == (WALL_W, WALL_H) or size == (800, 450):
            return self.memo(key, make)
        return self._small_lru(key, make)   # wall zoom: the size changes every frame

    def _small_lru(self, key, make, keep: int = 24):
        lru = self._cache.setdefault("_lru", {})
        if key in lru:
            lru[key] = lru.pop(key)
            return lru[key]
        lru[key] = make()
        while len(lru) > keep:
            lru.pop(next(iter(lru)))
        return lru[key]

    def chr(self, name: str, scale: float = CHR_SCALE, pad: int = 0):
        """(sprite, dx, dy): paste at (foot_x + dx, foot_y + dy)."""
        def make():
            l, t, r, b = self.idx[name]
            im = Image.open(ROOT / "common" / "chr" / f"{name}.webp").convert("RGBA")
            im = im.resize((round((r - l) * scale), round((b - t) * scale)), Image.LANCZOS)
            if pad:
                big = Image.new("RGBA", (im.width + 2 * pad, im.height + 2 * pad), (0, 0, 0, 0))
                big.paste(im, (pad, pad))
                im = big
            return im, round(l * scale) - pad, round(t * scale) - pad
        return self.memo(("chr", name, scale, pad), make)

    def background(self, key: str) -> Image.Image:
        return self.memo(("bg", key), lambda: _make_background(self, key))

    def clip_frame(self, seg: Segment, t: float) -> Image.Image:
        if self.preview:
            return decode_one(seg, t)
        r = self.readers.get(id(seg))
        if r is None:
            r = self.readers[id(seg)] = ClipReader(seg)
        return r.get(round(t * FPS))

    def close(self):
        for r in self.readers.values():
            r.close()
        self.readers.clear()


def _make_background(ctx: Ctx, key: str) -> Image.Image:
    if key in ("title", "end"):
        return warm_background(*WARM, seed=1 if key == "title" else 5)
    if key == "wall":
        return gradient((W, H), (255, 236, 205), (255, 205, 160))
    if key == "clip":
        bg = warm_background(*WARM, seed=3)
        x0, y0, x1, y1 = CLIP_RECT
        rim = 8
        sh = shadow((x1 - x0 + 2 * rim, y1 - y0 + 2 * rim), 32, 22, 120)
        bg.paste(sh, (x0 - rim - 44, y0 - rim - 44 + 14), sh)
        plate = Image.new("RGBA", (x1 - x0 + 2 * rim, y1 - y0 + 2 * rim), (255, 255, 255, 255))
        plate.putalpha(round_mask(plate.size, 24 + rim))
        bg.paste(plate, (x0 - rim, y0 - rim), plate)
        return bg
    if key.startswith("card"):
        i = int(key[4:])
        return warm_background(*CARD_WARM[i % len(CARD_WARM)], seed=10 + i)
    raise ValueError(key)


class ClipReader:
    """Streams a clip segment's frames (already cropped and scaled) from an ffmpeg pipe."""

    def __init__(self, seg: Segment):
        lead, _ = lead_and_start(seg)
        dur = lead + seg.dur
        path = OUT / "clips" / f"{seg.clip.game}.mp4"
        cw, ch = CLIP_RECT[2] - CLIP_RECT[0], CLIP_RECT[3] - CLIP_RECT[1]
        self.size = (cw, ch)
        self.game = seg.clip.game
        self.proc = subprocess.Popen(
            ["ffmpeg", "-v", "error", "-ss", f"{seg.clip.trim:.3f}", "-t", f"{dur:.3f}",
             "-i", str(path), "-vf", f"format=rgb24,{CLIP_CROP},scale={cw}:{ch}:flags=lanczos",
             "-f", "rawvideo", "-pix_fmt", "rgb24", "-r", str(FPS), "-"],
            stdout=subprocess.PIPE)
        self.n = -1
        self.last = None

    def get(self, k: int) -> Image.Image:
        nbytes = self.size[0] * self.size[1] * 3
        while self.n < k:
            buf = self.proc.stdout.read(nbytes)
            if len(buf) < nbytes:
                # rounding can leave the stream one frame short: hold the last one; any
                # more would be a frozen clip, so fail instead
                if k > self.n + 1:
                    raise RuntimeError(f"{self.game}: clip ended at frame {self.n}, need {k}")
                break
            self.last = Image.frombytes("RGB", self.size, buf)
            self.n += 1
        if self.last is None:
            raise RuntimeError("no frames decoded from clip")
        return self.last

    def close(self):
        self.proc.stdout.close()
        self.proc.kill()
        self.proc.wait()


def decode_one(seg: Segment, t: float) -> Image.Image:
    cw, ch = CLIP_RECT[2] - CLIP_RECT[0], CLIP_RECT[3] - CLIP_RECT[1]
    path = OUT / "clips" / f"{seg.clip.game}.mp4"
    buf = subprocess.run(
        ["ffmpeg", "-v", "error", "-ss", f"{seg.clip.trim + t:.3f}", "-i", str(path),
         "-frames:v", "1", "-vf", f"format=rgb24,{CLIP_CROP},scale={cw}:{ch}:flags=lanczos",
         "-f", "rawvideo", "-pix_fmt", "rgb24", "-"],
        check=True, capture_output=True).stdout
    return Image.frombytes("RGB", (cw, ch), buf[:cw * ch * 3])


# ---------------------------------------------------------------- timeline


def schedule() -> list[tuple[Segment, float, float]]:
    """(segment, lead, start): start is where the segment's own dur begins."""
    out, t = [], 0.0
    for i, s in enumerate(TIMELINE):
        out.append((s, XFADE if i else 0.0, t))
        t += s.dur
    return out


def lead_and_start(seg: Segment) -> tuple[float, float]:
    for s, lead, start in schedule():
        if s is seg:
            return lead, start
    raise ValueError("segment not in TIMELINE")


def local_span(seg: Segment) -> float:
    lead, _ = lead_and_start(seg)
    return lead + seg.dur


def is_last(seg: Segment) -> bool:
    return seg is TIMELINE[-1]


def global_frame(T: float, ctx: Ctx) -> Image.Image:
    """The video frame at global time T: one segment, or two cross-fading."""
    sched = schedule()
    for i, (s, lead, start) in enumerate(sched):
        end = start + s.dur
        if T < end or i == len(sched) - 1:
            im = frame(s, T - (start - lead), ctx)
            if i + 1 < len(sched) and T >= end - XFADE:
                nxt, nlead, nstart = sched[i + 1]
                b = frame(nxt, T - (nstart - nlead), ctx)
                im = Image.blend(im, b, ease_in_out_cubic((T - (end - XFADE)) / XFADE))
            return im
    raise AssertionError


# ---------------------------------------------------------------- segment frames


def frame(seg: Segment, t: float, ctx: Ctx, captions: bool = True) -> Image.Image:
    """The segment's own picture at local time t (0 = when it starts fading in)."""
    return {"title": _title, "wall": _wall, "clip": _clip, "card": _card,
            "end": _end}[seg.kind](seg, t, ctx, captions)


def _draw_chr(im, ctx, name, foot_x, foot_y, scale=CHR_SCALE):
    sprite, dx, dy = ctx.chr(name, scale)
    paste(im, sprite, (foot_x + dx, foot_y + dy))


def _pop_y(t, start, dur=0.65, drop=560):
    """y offset of something popping up from below with easeOutBack."""
    return drop * (1 - ease_out_back(prog(t, start, dur)))


def _bob(t, start, phase, amp=7.0, period=1.7):
    """Gentle idle bob that fades in after an entrance, so there is no jump."""
    k = ease_in_out_cubic(prog(t, start, 0.6))
    return -amp * k * (0.5 - 0.5 * math.cos(2 * math.pi * (t - start) / period + phase))


def caption_out(seg: Segment, t: float, dur: float = 0.35) -> float:
    """Captions leave (1 -> 0, easeInOutCubic) just before the cross-fade to the next segment,
    so two segments' captions never overlap. The last segment keeps its captions."""
    if is_last(seg):
        return 0.0
    return ease_in_out_cubic(prog(t, local_span(seg) - XFADE - 0.15, dur))


def _rise_text(im, ctx, item: Text, t, start, out=0.0, dur=0.6, rise=70):
    """Text that rises into place with easeOutBack and fades in; `out` (0..1) lifts it a little
    and fades it away again."""
    if t < start or out >= 1:
        return
    p = prog(t, start, dur)
    sprite = ctx.text(item)
    y = item.cy + rise * (1 - ease_out_back(p)) - 30 * out
    paste(im, sprite, (item.cx - sprite.width / 2, y - sprite.height / 2),
          ease_out_cubic(p * 1.6) * (1 - out))


def _title(seg, t, ctx, captions=True):
    im = ctx.background("title").copy()
    n = len(TITLE_CHRS)
    xs = [W / 2 + (i - (n - 1) / 2) * 285 for i in range(n)]
    for i, name in enumerate(TITLE_CHRS):
        start = 0.15 + 0.13 * i
        if t < start:
            continue
        y = 1010 + _pop_y(t, start) + _bob(t, start + 0.65, i * 1.1)
        _draw_chr(im, ctx, name + "_1", xs[i], y, 1.65)
    if captions:
        item = layout(seg)[0]
        p = prog(t, 0.35, 0.7)
        if p > 0:
            over = 1.2
            paste_scaled(im, ctx.text(item, over), item.cx, item.cy,
                         ease_out_back(p) / over, ease_out_cubic(p * 2) * (1 - caption_out(seg, t)))
    return im


def wall_slots(ctx: Ctx) -> list[list[str]]:
    def make():
        games = [g for g in sorted(ctx.banners) if g not in WALL_SKIP and g != WALL_TARGET_GAME]
        random.Random(7).shuffle(games)
        rows = [games[r * WALL_PER_ROW:(r + 1) * WALL_PER_ROW] for r in range(WALL_ROWS)]
        rows[WALL_TARGET[0]][WALL_TARGET[1]] = WALL_TARGET_GAME
        return rows
    return ctx.memo("wall_slots", make)


def wall_times(seg: Segment) -> tuple[float, float]:
    """(push start, push end) in local time: the push ends as the fade-out begins."""
    end = local_span(seg) - (0 if is_last(seg) else XFADE)
    return end - 1.5, end


def _wall(seg, t, ctx, captions=True):
    im = ctx.background("wall").copy()
    push0, push1 = wall_times(seg)
    u = ease_in_out_cubic(prog(t, 0.0, push0))
    z = ease_in_out_cubic(prog(t, push0, push1 - push0))
    pitch = WALL_W + WALL_GAP
    top0 = (H - (WALL_ROWS * (WALL_H + WALL_GAP) - WALL_GAP)) // 2
    tr, ts = WALL_TARGET
    target = (WALL_BASE[tr] + ts * pitch + WALL_W / 2 + WALL_SCROLL * (1 if tr % 2 else -1),
              top0 + tr * (WALL_H + WALL_GAP) + WALL_H / 2)
    S = WALL_ZOOM ** z
    cx = W / 2 + (target[0] - W / 2) * z
    cy = H / 2 + (target[1] - H / 2) * z
    ax, ay = W / 2, H / 2 + (WALL_ZOOM_Y - H / 2) * z
    pw, ph = round(WALL_W * S), round(WALL_H * S)
    radius = round(14 * S)
    for r, row in enumerate(wall_slots(ctx)):
        direction = 1 if r % 2 else -1          # 1st and 3rd rows go left, 2nd and 4th right
        wy = top0 + r * (WALL_H + WALL_GAP)
        for j, game in enumerate(row):
            wx = WALL_BASE[r] + j * pitch + direction * WALL_SCROLL * u
            x = (wx - cx) * S + ax
            y = (wy - cy) * S + ay
            if x > W or y > H or x + pw < 0 or y + ph < 0:
                continue
            paste(im, ctx.banner(game, (pw, ph), radius), (x, y))
    if captions:
        _wall_caption(im, ctx, seg, t)
    return im


def _wall_caption(im, ctx, seg, t):
    items = layout(seg)
    p = prog(t, 0.6, 0.6)
    if p <= 0:
        return
    out = caption_out(seg, t)
    rise = 40 * (1 - ease_out_cubic(p)) - 30 * out
    alpha = ease_out_cubic(p) * (1 - out)
    x0, y0, x1, y1 = _union([it.box for it in items])
    plate = ctx.memo(("plate", seg.lines[0]), lambda: _plate((x1 - x0, y1 - y0)))
    paste(im, plate, (x0, y0 + rise), alpha)
    for it in items:
        sprite = ctx.text(it)
        paste(im, sprite, (it.cx - sprite.width / 2, it.cy - sprite.height / 2 + rise), alpha)


def _plate(size) -> Image.Image:
    im = Image.new("RGBA", size, (52, 30, 16, 0))
    im.putalpha(round_mask(size, 34).point(lambda v: v * 200 // 255))
    return im


def _clip(seg, t, ctx, captions=True):
    im = ctx.background("clip").copy()
    x0, y0, x1, y1 = CLIP_RECT
    fr = ctx.clip_frame(seg, t)
    im.paste(fr, (x0, y0), round_mask(fr.size, 24))
    if captions:
        it = layout(seg)[0]
        pill = ctx.memo(("pill", it), lambda: _pill(ctx, it, PILL[_seg_number(seg) % len(PILL)]))
        sprite, off = pill
        bx0, by0, bx1, _ = it.box
        p = ease_out_cubic(prog(t, 0.3, 0.55))       # slide in from the left
        out = caption_out(seg, t)                   # and back out before the cross-fade
        hidden = -(bx1 - bx0) - 40                  # fully off-screen on the left
        x = hidden + (bx0 - hidden) * p * (1 - out)
        paste(im, sprite, (x - off, by0 - off), min(1.0, p * 3))
    return im


def _pill(ctx, it: Text, color):
    """Category pill sprite: colored rim, white body, text in a deeper shade of the color,
    soft shadow. Returns (sprite, offset of the box's top-left inside the sprite)."""
    x0, y0, x1, y1 = it.box
    w, h = x1 - x0, y1 - y0
    off = 30
    im = Image.new("RGBA", (w + 2 * off, h + 2 * off), (0, 0, 0, 0))
    sh = shadow((w, h), h // 2, 10, 110)
    im.alpha_composite(sh, (off - 20, off - 20 + 6))
    rim = 6
    ring = Image.new("RGBA", (w + 2 * rim, h + 2 * rim), color + (255,))
    ring.putalpha(round_mask(ring.size, (h + 2 * rim) // 2))
    im.alpha_composite(ring, (off - rim, off - rim))
    body = Image.new("RGBA", (w, h), (255, 253, 248, 255))
    body.putalpha(round_mask((w, h), h // 2))
    im.alpha_composite(body, (off, off))
    deep = tuple(round(c * 0.8) for c in color)      # on the white body: contrast 4.3:1 or more
    f = font(it.size)
    l, t, _, _ = f.getbbox(it.text)
    ImageDraw.Draw(im).text((off + it.pad[0] - l, off + it.pad[1] - t), it.text, font=f, fill=deep)
    return im, off


def _card(seg, t, ctx, captions=True):
    n = _seg_number(seg)
    game, chr_name, left = CARDS[n % len(CARDS)]
    im = ctx.background(f"card{n}").copy()
    pw, ph = 800, 450
    pcx = 560 if left else W - 560
    pcy = 500
    poster = ctx.memo(("cardposter", game), lambda: _framed_poster(ctx, game, (pw, ph)))
    p = prog(t, 0.1, 0.65)
    if p > 0:
        paste_scaled(im, poster, pcx, pcy + 14, 0.82 + 0.18 * ease_out_back(p),
                     ease_out_cubic(p * 2))
    # character stands at the poster's lower outer corner, overlapping it a little
    foot_x = pcx + (pw / 2 + 10 if left else -pw / 2 - 10)
    start = 0.35
    if t >= start:
        y = 930 + _pop_y(t, start, drop=520) + _bob(t, start + 0.65, n)
        _draw_chr(im, ctx, chr_name, foot_x, y)
    if captions:
        l1, l2 = layout(seg)
        out = caption_out(seg, t)
        _rise_text(im, ctx, l1, t, 0.5, out)
        _rise_text(im, ctx, l2, t, 0.72, out)
    return im


def _framed_poster(ctx, game, size):
    """Poster with a white rim and soft shadow, centered in its sprite."""
    w, h = size
    rim, blur = 10, 20
    pad = 2 * blur
    im = Image.new("RGBA", (w + 2 * rim + 2 * pad, h + 2 * rim + 2 * pad), (0, 0, 0, 0))
    sh = shadow((w + 2 * rim, h + 2 * rim), 30, blur, 120)
    im.alpha_composite(sh, (0, 12))
    ring = Image.new("RGBA", (w + 2 * rim, h + 2 * rim), (255, 255, 255, 255))
    ring.putalpha(round_mask(ring.size, 24 + rim))
    im.alpha_composite(ring, (pad, pad))
    im.alpha_composite(ctx.banner(game, size, 24), (pad + rim, pad + rim))
    return im


def _end(seg, t, ctx, captions=True):
    im = ctx.background("end").copy()
    xs = [470, W / 2, W - 470]
    for i, name in enumerate(END_CHRS):
        start = 0.35 + 0.15 * i
        if t < start:
            continue
        sprite, dx, dy = ctx.chr(name + "_1", 1.75, pad=80)
        settle = ease_in_out_cubic(prog(t, start + 0.6, 0.5))
        ph = 2 * math.pi * (t - start) / 1.3 + i * 1.9
        angle = 7 * settle * math.sin(ph)                              # sway
        bounce = -10 * settle * (0.5 - 0.5 * math.cos(2 * ph))         # two hops per sway
        y = 1040 + _pop_y(t, start) + bounce
        rot = sprite.rotate(angle, resample=Image.BICUBIC, center=(-dx, -dy)) if angle else sprite
        paste(im, rot, (xs[i] + dx, y + dy))
    if captions:
        l1, l2 = layout(seg)
        p = prog(t, 0.3, 0.7)
        if p > 0:
            over = 1.2
            paste_scaled(im, ctx.text(l1, over), l1.cx, l1.cy, ease_out_back(p) / over,
                         ease_out_cubic(p * 2))
        _rise_text(im, ctx, l2, t, 0.7)
    return im


# ---------------------------------------------------------------- outputs


def cover(ctx: Ctx) -> Image.Image:
    """The wall at the end of its push, without its captions, with the big title on top."""
    wall = next(s for s in TIMELINE if s.kind == "wall")
    title = next(s for s in TIMELINE if s.kind == "title")
    im = frame(wall, wall_times(wall)[1], ctx, captions=False)
    it = Text(title.lines[0], 150, W // 2, 850, "outline", 10)
    band_h = 330     # dark gradient under the title: transparent at its top, 200/255 at the bottom
    band = Image.new("RGBA", (W, band_h), (52, 30, 16, 0))
    band.putalpha(Image.linear_gradient("L").resize((W, band_h)).point(lambda v: v * 200 // 255))
    paste(im, band, (0, H - band_h))
    sprite = ctx.text(it)
    sh = Image.new("RGBA", (sprite.width + 60, sprite.height + 60), (40, 20, 10, 0))
    a = Image.new("L", sh.size, 0)
    a.paste(sprite.getchannel("A"), (30, 30))
    sh.putalpha(a.filter(ImageFilter.GaussianBlur(12)).point(lambda v: v * 160 // 255))
    paste(im, sh, (it.cx - sh.width / 2, it.cy - sh.height / 2 + 8))
    paste(im, sprite, (it.cx - sprite.width / 2, it.cy - sprite.height / 2))
    return im


def bili_cover(im: Image.Image, size=(1146, 717)) -> Image.Image:
    """Center crop to the Bilibili cover ratio, then scale to its recommended size."""
    tw, th = size
    if im.width * th > im.height * tw:
        cw, ch = round(im.height * tw / th), im.height
    else:
        cw, ch = im.width, round(im.width * th / tw)
    x, y = (im.width - cw) // 2, (im.height - ch) // 2
    return im.crop((x, y, x + cw, y + ch)).resize(size, Image.LANCZOS)


def write_music() -> Path:
    """Synthesize out/music.wav for the current timeline. Done on every render (about 3 s):
    a kept file would silently miss edits to music.py or to segment durations, and with
    -shortest a longer stale track would cut the video off mid-chord."""
    import music
    path = OUT / "music.wav"
    music.render(path, total_duration())
    return path


def _tmp_path(path: Path) -> Path:
    return path.with_name(f"{path.stem}.tmp{path.suffix}")


def save_image(im: Image.Image, path: Path, **kw) -> None:
    """Write via a temp file, so a failure never leaves a half-written image at path."""
    tmp = _tmp_path(path)
    try:
        im.save(tmp, **kw)
    except BaseException:
        tmp.unlink(missing_ok=True)
        raise
    os.replace(tmp, path)


def render_video(ctx: Ctx, path: Path) -> None:
    """Encode the whole timeline with the music to path.

    ffmpeg writes a temp file that replaces path only once every frame went in and ffmpeg
    exited cleanly. If anything fails midway the encoder is killed and the temp file removed:
    otherwise ffmpeg would take the closed pipe as a normal end and finish a shorter, playable
    file over the previous good one."""
    music_path = write_music()
    n = round(total_duration() * FPS)
    tmp = _tmp_path(path)
    enc = subprocess.Popen(
        ["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24",
         "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-i", str(music_path),
         "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "18", "-preset", "medium",
         "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart", str(tmp)],
        stdin=subprocess.PIPE)
    try:
        for k in range(n):
            enc.stdin.write(global_frame(k / FPS, ctx).tobytes())
            if k % 150 == 0:
                print(f"frame {k}/{n}", file=sys.stderr, flush=True)
        enc.stdin.close()
        code = enc.wait()
    except BaseException:
        enc.kill()
        enc.wait()
        with contextlib.suppress(OSError):      # e.g. BrokenPipeError: keep the real error
            enc.stdin.close()
        tmp.unlink(missing_ok=True)
        raise
    finally:
        ctx.close()
    if code != 0:
        tmp.unlink(missing_ok=True)
        raise SystemExit(f"ffmpeg failed ({code})")
    os.replace(tmp, path)


def main(argv=None) -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--preview", type=float, metavar="SECONDS",
                    help="only write the frame at this time to out/preview-<s>.png")
    ap.add_argument("-o", "--output", type=Path, help="output path for --preview")
    args = ap.parse_args(argv)
    OUT.mkdir(parents=True, exist_ok=True)
    ctx = Ctx()
    if args.preview is not None:
        ctx.preview = True
        out = args.output or OUT / f"preview-{args.preview:05.2f}.png"
        global_frame(args.preview, ctx).save(out)
        print(out)
        return
    im = cover(ctx)
    save_image(im, OUT / "cover.jpg", quality=92)
    save_image(bili_cover(im), OUT / "cover_bili.jpg", quality=92)
    render_video(ctx, OUT / "promo.mp4")
    print(OUT / "promo.mp4")


if __name__ == "__main__":
    main()
