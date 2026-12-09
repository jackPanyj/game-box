# Promo video

Builds the 1920x1080 / 30fps promo video for the Android TV game collection.
Everything lives in `promo/`; outputs and intermediates go to `promo/out/` (git-ignored).

## Regenerate

1. Create the venv (once):
   `python3 -m venv promo/.venv && promo/.venv/bin/pip install pillow`
2. Record the gameplay clips (needs the emulator with `bundle/game-box.apk` installed;
   clips are launched with Intent extra `kid_art=true`): `promo/.venv/bin/python promo/record.py`
3. Render the final video: `promo/.venv/bin/python promo/render.py`
4. Run the checks: `promo/.venv/bin/python -m unittest promo/test_promo.py -v`

`record.py`, `music.py` and `render.py` are added by later tasks.

## Layout

- `storyboard.py`: timeline, captions, safe area, font coverage check (single source of truth)
- `test_promo.py`: validates duration, caption length, font coverage, clip list, safe area
