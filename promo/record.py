"""Screen-record the promo gameplay clips from the bundle APK on the emulator.

    python promo/record.py [--install] [game ...]

Without game names every clip in storyboard.TIMELINE is recorded. Output:
promo/out/clips/<game>.mp4 (1920x1080, constant 30 fps) and <game>.png, a still
taken from the middle of the window that the final cut uses.

The device is $ANDROID_SERIAL (default emulator-5554). The system image draws a 48 px
navigation bar under the app, so the display must be at least 48 px taller than 16:9:
record.py refuses anything shorter. promo/README.md has the AVD recipe (1920x1128,
density 320): the game then gets exactly 1920x1080 and only that top 16:9 is kept.

Each take's real frame rate is measured on the raw screenrecord file (variable frame
rate) over the window the cut uses; a take below MIN_FPS is recorded again, and the
value is written to promo/out/clips/<game>.json for test_promo.py.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import storyboard  # noqa: E402
from storyboard import ROOT, OUT, Clip  # noqa: E402

SERIAL = os.environ.get("ANDROID_SERIAL", "emulator-5554")
PKG = "com.jack.tvgames"
APK = ROOT / "bundle" / "game-box.apk"
CLIPS = OUT / "clips"
SEG = 3.5  # clip segment length in the timeline
# The emulator's on-device H.264 encoder manages ~15 fps at 1920x1080 but ~28 fps at
# 1280x720, so capture at 720p and upscale (lanczos) to 1080p: smooth motion matters
# more in a promo than the slight softness of the upscale.
CAPTURE_W = 1280
INPUT_SOURCES = {"gamepad", "dpad", "keyboard", "joystick"}
# screenrecord loses the last ~1 s to encoder latency: record this much past the window
TAIL = 2.0
NAV_BAR = 48  # px the system bar takes below the app at density 320
MIN_FPS = 24  # real frames per second the source take must reach in the cut's window
ATTEMPTS = 3


def sdk() -> Path:
    for var in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(var):
            return Path(os.environ[var])
    return Path.home() / "Library" / "Android" / "sdk"


def adb_bin() -> str:
    p = sdk() / "platform-tools" / "adb"
    return str(p) if p.exists() else (shutil.which("adb") or "adb")


ADB = [adb_bin(), "-s", SERIAL]


def adb(*args: str, check: bool = True) -> str:
    return subprocess.run(ADB + list(args), check=check, capture_output=True, text=True).stdout


def shell(cmd: str, check: bool = True) -> str:
    return adb("shell", cmd, check=check)


def display_size() -> tuple[int, int]:
    out = shell("wm size")
    m = re.findall(r"(\d+)x(\d+)", out)[-1]  # "Override size" (last line) wins
    return int(m[0]), int(m[1])


def check_display() -> tuple[int, int]:
    """The display must hold a full 16:9 game area above the navigation bar, otherwise
    the bar (or a squashed game) ends up in every clip."""
    w, h = display_size()
    need = w * 9 // 16 + NAV_BAR
    if h < need:
        sys.exit(f"{SERIAL}: display is {w}x{h}, need at least {w}x{need} so the 16:9 game "
                 f"area sits above the {NAV_BAR} px navigation bar. Start the AVD from "
                 f"promo/README.md and set ANDROID_SERIAL to it.")
    return w, h


def clips() -> list[Clip]:
    return [s.clip for s in storyboard.TIMELINE if s.kind == "clip"]


# ---------------------------------------------------------------- install

def apk_version(apk: Path) -> int:
    bt = sorted((sdk() / "build-tools").iterdir())[-1]
    out = subprocess.run([str(bt / "aapt2"), "dump", "badging", str(apk)],
                         check=True, capture_output=True, text=True).stdout
    return int(re.search(r"versionCode='(\d+)'", out).group(1))


def installed_version() -> int:
    m = re.search(r"versionCode=(\d+)", shell(f"dumpsys package {PKG}", check=False))
    return int(m.group(1)) if m else -1


def install() -> None:
    subprocess.run(["sh", "build-bundle.sh"], cwd=ROOT, check=True, stdout=subprocess.DEVNULL)
    new, old = apk_version(APK), installed_version()
    if new > old:
        print(f"installing {APK.name} {old} -> {new}")
        adb("install", "-r", str(APK))
    else:
        print(f"installed version {old} is up to date (apk {new})")


# ---------------------------------------------------------------- record

def focused() -> str:
    """The window that has input focus, e.g. 'com.jack.tvgames/com.jack.tvhop.HopActivity'."""
    out = shell("dumpsys window | grep mCurrentFocus", check=False)
    m = re.search(r"u0 (\S+?)\}", out)
    return m.group(1) if m else out.strip()


def dismiss_system_dialogs() -> None:
    """Close one-time system windows (e.g. 'built for an older version of Android')
    that sit on top of the game, so they never end up in a recording."""
    for _ in range(5):
        win = focused()
        if win.startswith(PKG + "/"):
            return
        print(f"  dismissing: {win}")
        shell("input keyevent 4", check=False)  # BACK closes the compat / ANR style dialogs
        time.sleep(0.8)
    raise RuntimeError(f"a system window keeps the focus: {win}")


def launch(c: Clip) -> None:
    shell(f"am force-stop {PKG}")
    shell(f"am start -W -n {PKG}/com.jack.{c.game}{c.activity} --ez kid_art true")
    time.sleep(1.0)
    dismiss_system_dialogs()


def keyevent_cmd(codes: str) -> str:
    """'22 23' -> remote presses; 'gamepad 96 96' -> sent from a gamepad (2P in two-player games)."""
    src, _, rest = codes.partition(" ")
    if src in INPUT_SOURCES:
        return f"input {src} keyevent {rest}"
    return f"input keyevent {codes}"


def source_fps(raw: Path, start: float, end: float) -> float:
    """Frames actually encoded per second in [start, end) seconds of a raw take.
    screenrecord only emits a frame when it gets one, so this is the real rate even
    though the container says nothing useful about it."""
    out = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0",
                          "-show_entries", "packet=pts_time", "-of", "csv=p=0", str(raw)],
                         check=True, capture_output=True, text=True).stdout
    ts = sorted(float(x) for x in out.split() if x.replace(".", "", 1).isdigit())
    n = sum(1 for t in ts if start <= t - ts[0] < end)
    return n / (end - start)


def take(c: Clip, raw: Path) -> None:
    """Launch the game, screen-record it while sending the keys, pull the file to raw."""
    remote = f"/sdcard/promo_{c.game}.mp4"
    limit = int(c.trim + SEG + storyboard.XFADE + TAIL + 0.999)
    print(f"{c.game}: recording {limit}s, keys {c.keys}")
    w, h = display_size()
    cap_h = round(h * CAPTURE_W / w / 2) * 2
    launch(c)
    rec = subprocess.Popen(ADB + ["shell", f"screenrecord --size {CAPTURE_W}x{cap_h} --bit-rate 12000000 "
                                           f"--time-limit {limit} {remote}"])
    t0 = time.monotonic()
    presses = []
    for at, codes in sorted(c.keys):
        time.sleep(max(0.0, t0 + at - time.monotonic()))
        # not waited on: "--duration 800 22" holds a key without delaying the next press
        presses.append(subprocess.Popen(ADB + ["shell", keyevent_cmd(codes)]))
    for p in presses:
        p.wait()
    rec.wait()
    # the emulator may be shared: refuse a take that another app or dialog interrupted
    win = focused()
    shell(f"am force-stop {PKG}", check=False)
    if win != f"{PKG}/com.jack.{c.game}{c.activity}":
        shell(f"rm -f {remote}", check=False)
        raise RuntimeError(f"{c.game}: focus moved to {win} during the take; record it again")
    time.sleep(0.5)  # let screenrecord finalize the file
    adb("pull", remote, str(raw))
    shell(f"rm -f {remote}")


def record(c: Clip) -> Path:
    CLIPS.mkdir(parents=True, exist_ok=True)
    window = (c.trim, c.trim + SEG + storyboard.XFADE)
    keep_h = CAPTURE_W * 9 // 16  # the game's 16:9 area at the top; the nav bar is below it
    with tempfile.TemporaryDirectory() as tmp:
        raw = Path(tmp) / "raw.mp4"
        for attempt in range(1, ATTEMPTS + 1):
            take(c, raw)
            fps = source_fps(raw, *window)
            print(f"  source {fps:.1f} fps in {window[0]:.1f}-{window[1]:.1f}s (take {attempt})")
            if fps >= MIN_FPS:
                break
        else:
            raise RuntimeError(f"{c.game}: {ATTEMPTS} takes all below {MIN_FPS} fps; "
                               f"is the emulator busy (other emulators, builds)?")
        out = CLIPS / f"{c.game}.mp4"
        # screenrecord is variable frame rate (static screens drop frames): re-encode to CFR 30
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(raw),
                        "-vf", f"fps={storyboard.FPS},crop={CAPTURE_W}:{keep_h}:0:0,"
                               f"scale={storyboard.W}:{storyboard.H}:flags=lanczos",
                        "-c:v", "libx264", "-preset", "veryfast", "-crf", "14",
                        "-pix_fmt", "yuv420p", "-an", str(out)], check=True)
    out.with_suffix(".json").write_text(json.dumps(
        {"source_fps": round(fps, 1), "window": [round(window[0], 2), round(window[1], 2)]}) + "\n")
    still(c, out)
    return out


def still(c: Clip, mp4: Path) -> Path:
    png = mp4.with_suffix(".png")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", f"{c.trim + SEG / 2:.2f}", "-i", str(mp4),
                    "-frames:v", "1", str(png)], check=True)
    return png


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--install", action="store_true", help="build the bundle and install it if newer")
    ap.add_argument("games", nargs="*", help="games to record (default: all clips)")
    a = ap.parse_args(argv)
    by_game = {c.game: c for c in clips()}
    unknown = [g for g in a.games if g not in by_game]
    if unknown:
        ap.error(f"not in the storyboard: {', '.join(unknown)}")
    check_display()
    if a.install:
        install()
    for g in a.games or list(by_game):
        print(f"  -> {record(by_game[g])}")


if __name__ == "__main__":
    main()
