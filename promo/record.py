"""Screen-record the promo gameplay clips from the bundle APK on the emulator.

    python promo/record.py [--install] [game ...]

Without game names every clip in storyboard.TIMELINE is recorded. Output:
promo/out/clips/<game>.mp4 (1920x1080, constant 30 fps) and <game>.png, a still
taken from the middle of the window that the final cut uses.

The device is $ANDROID_SERIAL (default emulator-5554). The phone system image draws a
48 px navigation bar under the app, so a plain 1920x1080 AVD shows it in every clip.
Use an AVD whose screen is 1920x1128 (hw.lcd.height=1128, density 320): the game then
gets exactly 1920x1080, the bar falls below it, and only the top 16:9 is kept.
"""
from __future__ import annotations

import argparse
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


def record(c: Clip) -> Path:
    CLIPS.mkdir(parents=True, exist_ok=True)
    remote = f"/sdcard/promo_{c.game}.mp4"
    limit = int(c.trim + SEG + storyboard.XFADE + TAIL + 0.999)
    print(f"{c.game}: recording {limit}s, keys {c.keys}")
    w, h = display_size()
    cap_h = round(h * CAPTURE_W / w / 2) * 2
    keep_h = CAPTURE_W * 9 // 16  # the game's 16:9 area at the top; the nav bar is below it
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
    with tempfile.TemporaryDirectory() as tmp:
        raw = Path(tmp) / "raw.mp4"
        adb("pull", remote, str(raw))
        shell(f"rm -f {remote}")
        out = CLIPS / f"{c.game}.mp4"
        # screenrecord is variable frame rate (static screens drop frames): re-encode to CFR 30
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(raw),
                        "-vf", f"fps={storyboard.FPS},crop={CAPTURE_W}:{keep_h}:0:0,"
                               f"scale={storyboard.W}:{storyboard.H}:flags=lanczos",
                        "-c:v", "libx264", "-preset", "veryfast", "-crf", "14",
                        "-pix_fmt", "yuv420p", "-an", str(out)], check=True)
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
    if a.install:
        install()
    for g in a.games or list(by_game):
        print(f"  -> {record(by_game[g])}")


if __name__ == "__main__":
    main()
