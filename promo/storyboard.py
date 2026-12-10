"""Promo video storyboard: timeline, captions and font coverage helpers."""
from __future__ import annotations

import struct
from dataclasses import dataclass, field
from pathlib import Path

W = 1920
H = 1080
FPS = 30
SAFE_TOP = 162      # Bilibili: top 15% is covered by UI
SAFE_BOTTOM = 972   # bottom 10% is covered by the player controls
XFADE = 0.4         # cross-transition between segments, counted in the previous segment's dur

ROOT = Path(__file__).resolve().parent.parent
FONT = ROOT / "common" / "font" / "wenkai.ttf"
OUT = ROOT / "promo" / "out"


@dataclass
class Clip:
    game: str
    activity: str
    caption: str
    # (seconds after screenrecord starts, args for `adb shell input keyevent`: "22 23",
    # "--duration 900 21" to hold a key; a leading "gamepad" sends from a gamepad = 2P)
    keys: list[tuple[float, str]] = field(default_factory=list)
    # where in the recording the final cut starts (seconds)
    trim: float = 2.0


@dataclass
class Segment:
    kind: str  # "title" | "wall" | "clip" | "card" | "end"
    dur: float
    lines: list[str]
    clip: Clip | None = None


def _clip(game: str, activity: str, caption: str,
          keys: list[tuple[float, str]], trim: float) -> Segment:
    c = Clip(game, activity, caption, keys=keys, trim=trim)
    return Segment("clip", 3.5, [caption], c)


def _mash(start: float, end: float, n: int = 4, spacing: float = 0.12, rest: float = 1.1,
          offset: float = 0.6) -> list[tuple[float, str]]:
    """Two players pulling (1P remote OK, 2P gamepad A, 2P offset so one of them is always
    pulling): bursts of n single presses `spacing` apart, then `rest` seconds without one.

    tvcarrot's rule (Race.java): a carrot sticks at two random heights (red, ✋ 停一下); a
    press while stuck slides it back and restarts the wait, and it only frees after 0.5 s
    with no press (好啦！拔！). So every burst ends in a rest well over 0.5 s: the game caps
    its frame step, so under screenrecord its clock runs at about 0.8x real time, and adb
    adds up to 0.2 s of jitter (a 0.7 s rest still left carrots stuck for seconds). A press
    is one `input` call each: one call with several keys can take 0.6 s to deliver them and
    eat the whole rest, which kept the carrots stuck for good."""
    keys = []
    t = start
    while t < end:
        for k in range(n):
            keys += [(round(t + k * spacing, 2), "23"),
                     (round(t + offset + k * spacing, 2), "gamepad 96")]
        t += (n - 1) * spacing + rest
    return keys


TIMELINE: list[Segment] = [
    Segment("title", 4.0, ["给孩子的电视小游戏"]),
    Segment("wall", 6.0, ["74 个小游戏", "一个 App 全装下"]),
    # map -> 学一学 card -> picture morphs into the character, ▶ to the next one
    _clip("tvhanzi", ".HanziActivity", "看图认汉字",
          [(0.3, "23"), (2.0, "23"), (3.6, "22"), (5.2, "22")], trim=2.4),
    # carry the animal to the left home and drop; if wrong it hops back, then try the right
    _clip("tvanimal", ".AnimalActivity", "认识小动物",
          [(0.3, "23"), (1.2, "--duration 900 21"), (2.3, "23"),
           (3.2, "--duration 1100 22"), (4.5, "23")], trim=1.5),
    # hold OK from the red light on: the kid crosses once it turns green (3.4~4.8 s, random)
    _clip("tvsafe", ".SafeActivity", "安全小常识",
          [(0.3, "23"), (1.2, "--duration 9000 23")], trim=5.0),
    # needs the egg already hatched. Start card -> ◀◀◀◀▶ = ⚽ -> catch; two OKs 0.35 s apart
    # bracket the catch window (an early press only makes it hop). One key per press:
    # presses are not waited on, so a multi-key press could be overtaken by the next one.
    _clip("tvpet", ".PetActivity", "照顾小宠物",
          [(0.6, "23"), (1.2, "21"), (1.35, "21"), (1.5, "21"), (1.65, "21"), (1.8, "22"),
           (2.2, "23"), (2.6, "21"), (2.8, "23"), (5.0, "23"), (5.35, "23")], trim=3.5),
    # free play: do re mi ... do' and back down
    _clip("tvpiano", ".PianoActivity", "弹琴学音乐",
          [(0.6, "23"), (1.4, "23")]
          + [(round(1.75 + 0.35 * i, 2), "22 23") for i in range(7)]
          + [(round(4.3 + 0.35 * i, 2), "21 23") for i in range(4)], trim=1.6),
    # run right, hop onto the coin platform, jump the pit
    _clip("tvhop", ".HopActivity", "跑跳闯关",
          [(0.6, "23"), (1.4, "--duration 5500 22"), (2.2, "--duration 300 23"),
           (3.2, "--duration 300 23"), (4.6, "--duration 450 23")], trim=1.7),
    # 2P presses A on the start card -> two-player race (PLAY from ~3.6 s), then both pull
    # in bursts; the cut ends the race: both pulling, then a carrot pops out (moves by ~1 s
    # from take to take, see README)
    _clip("tvcarrot", ".CarrotActivity", "和爸妈一起玩",
          [(0.6, "gamepad 96")] + _mash(4.2, 20.0), trim=13.4),
    Segment("card", 4.0, ["遥控器就能玩", "手机也能当手柄"]),
    Segment("card", 4.0, ["宝宝模式", "玩久了提醒休息"]),
    Segment("card", 4.0, ["按年级推荐", "免费 没有广告"]),
    Segment("end", 8.0, ["小游戏 · 安卓电视", "下载地址和安装方法见简介"]),
]


def total_duration() -> float:
    return sum(s.dur for s in TIMELINE)


def all_text() -> list[str]:
    return [line for s in TIMELINE for line in s.lines]


def font_codepoints(path: Path | str = FONT) -> set[int]:
    """All code points in the TTF cmap (formats 4 and 12), parsed without fontTools."""
    data = Path(path).read_bytes()
    num_tables = struct.unpack(">H", data[4:6])[0]
    cmap_off = None
    for i in range(num_tables):
        tag, _, off, _ = struct.unpack(">4sIII", data[12 + 16 * i:28 + 16 * i])
        if tag == b"cmap":
            cmap_off = off
            break
    if cmap_off is None:
        raise ValueError("font has no cmap table")
    n_sub = struct.unpack(">H", data[cmap_off + 2:cmap_off + 4])[0]
    cps: set[int] = set()
    for i in range(n_sub):
        _, _, sub_rel = struct.unpack(">HHI", data[cmap_off + 4 + 8 * i:cmap_off + 12 + 8 * i])
        off = cmap_off + sub_rel
        fmt = struct.unpack(">H", data[off:off + 2])[0]
        if fmt == 4:
            seg_x2 = struct.unpack(">H", data[off + 6:off + 8])[0]
            n = seg_x2 // 2
            base = off + 14
            ends = struct.unpack(f">{n}H", data[base:base + seg_x2])
            starts = struct.unpack(f">{n}H", data[base + seg_x2 + 2:base + 2 * seg_x2 + 2])
            deltas = struct.unpack(f">{n}h", data[base + 2 * seg_x2 + 2:base + 3 * seg_x2 + 2])
            ro_base = base + 3 * seg_x2 + 2
            ranges = struct.unpack(f">{n}H", data[ro_base:ro_base + seg_x2])
            for s, e, d, r in zip(starts, ends, deltas, ranges):
                for cp in range(s, e + 1):
                    if cp == 0xFFFF:
                        continue
                    if r == 0:
                        gid = (cp + d) & 0xFFFF
                    else:
                        gpos = ro_base + 2 * (ends.index(e)) + r + 2 * (cp - s)
                        g = struct.unpack(">H", data[gpos:gpos + 2])[0]
                        gid = (g + d) & 0xFFFF if g else 0
                    if gid:
                        cps.add(cp)
        elif fmt == 12:
            n_groups = struct.unpack(">I", data[off + 12:off + 16])[0]
            for g in range(n_groups):
                s, e, gid = struct.unpack(">III", data[off + 16 + 12 * g:off + 28 + 12 * g])
                if gid:
                    cps.update(range(s, e + 1))
    return cps
