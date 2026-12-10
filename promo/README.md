# Promo video

Builds the 1920x1080 / 30fps promo video for the Android TV game collection.
Everything lives in `promo/`; outputs and intermediates go to `promo/out/` (git-ignored).

## Regenerate

1. Create the venv (once):
   `python3 -m venv promo/.venv && promo/.venv/bin/pip install pillow`
2. Record the gameplay clips on the promo AVD (see below; clips are launched with Intent
   extra `kid_art=true`):
   `ANDROID_SERIAL=emulator-5556 promo/.venv/bin/python promo/record.py --install`
   (`--install` builds `bundle/game-box.apk` and installs it if newer; name games to
   record only those, e.g. `record.py tvpet`)
3. Render the final video: `promo/.venv/bin/python promo/render.py`
   (writes `out/promo.mp4`, `out/cover.jpg` 1920x1080 and `out/cover_bili.jpg` 1146x717;
   `--preview 12.3` writes only the frame at 12.3 s to `out/preview-12.30.png`).
   Every full render first runs `music.py` again (about 3 s) and writes `out/music.wav`
   for the current timeline, so edits to `music.py` or to segment durations always reach
   the video. `promo/.venv/bin/python promo/music.py` writes the same file on its own,
   for listening to the soundtrack without rendering.
4. Run the checks: `promo/.venv/bin/python -m unittest promo/test_promo.py -v`

## Promo AVD

The system image draws a 48 px navigation bar under the app. On a plain 1920x1080 TV
AVD the bar would sit inside every clip, so the clips come from an AVD whose screen is
48 px taller: the game gets exactly 1920x1080 at the top and `record.py` keeps only that
16:9 area. `record.py` refuses a display shorter than 16:9 + 48 px.

```sh
SDK=~/Library/Android/sdk
$SDK/cmdline-tools/latest/bin/sdkmanager "system-images;android-36;google_apis;arm64-v8a"
$SDK/cmdline-tools/latest/bin/avdmanager create avd -n tvgames_promo \
    -k "system-images;android-36;google_apis;arm64-v8a" -d tv_1080p
# then in ~/.android/avd/tvgames_promo.avd/config.ini set:
#   hw.lcd.width=1920
#   hw.lcd.height=1128
#   hw.lcd.density=320
#   hw.dPad=yes
#   hw.keyboard=yes
#   hw.initialOrientation=landscape
$SDK/emulator/emulator -avd tvgames_promo -port 5556 -no-window -no-audio -no-snapshot -no-boot-anim &
$SDK/platform-tools/adb -s emulator-5556 wait-for-device
$SDK/platform-tools/adb -s emulator-5556 shell wm size   # Physical size: 1920x1128
$SDK/platform-tools/adb -s emulator-5556 root   # the games' activities are not exported: am start needs a root adbd
```

Use a port no other emulator is on (another AVD may already be emulator-5554).

Some games keep state between launches, which the clip keys rely on:
- tvpet needs its egg hatched. Play it once by hand on a fresh AVD.
- tvcarrot remembers SOLO/DUO. The keys press gamepad A on the title, which enters DUO from either state.
- tvcarrot's carrots stick at random heights and only free after 0.5 s (game time) with no
  press; the game's clock also runs slower than real time while screenrecord loads the
  emulator. `storyboard._mash` therefore sends short bursts of single presses with 1.1 s
  rests. Where the stuck points land is random, so the moment a carrot pops out moves by
  about a second from take to take: check the take (a contact sheet of the window) and
  record again if the pop is not inside the cut.

Each take's real frame rate (screenrecord is variable frame rate) is measured over the
window the cut uses. A take below 24 fps is recorded again, up to 3 takes. The value is kept in
`out/clips/<game>.json` and checked by `test_clips_probe`. Low rates mean the host is busy,
for example with several emulators or a build running.

## Layout

- `storyboard.py`: timeline, captions, safe area, font coverage check (single source of truth)
- `record.py`: records `out/clips/<game>.mp4` + `.png` still + `.json` (measured source fps)
- `render.py`: draws every frame with Pillow (posters, hand-painted characters, clips) and
  pipes them with `out/music.wav` into ffmpeg; also writes the two covers
- `test_promo.py`: validates duration, caption length, font coverage, clip list, safe area, clips,
  the final video's format and the covers
