import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import storyboard  # noqa: E402


class StoryboardTest(unittest.TestCase):
    def test_total_duration(self):
        self.assertTrue(45 <= storyboard.total_duration() <= 60)

    def test_line_length(self):
        for line in storyboard.all_text():
            n = len("".join(line.split()))
            self.assertLessEqual(n, 12, f"line too long ({n}): {line!r}")

    def test_font_covers_all_text(self):
        cps = storyboard.font_codepoints()
        missing = {
            ch
            for line in storyboard.all_text()
            for ch in line
            if not ch.isspace() and ord(ch) not in cps
        }
        self.assertFalse(missing, f"glyphs missing from font: {sorted(missing)}")

    def test_clip_count(self):
        clips = [s for s in storyboard.TIMELINE if s.kind == "clip"]
        self.assertEqual(len(clips), 7)
        games = [s.clip.game for s in clips]
        self.assertEqual(len(set(games)), len(games))

    def test_text_boxes_in_safe_area(self):
        import render  # a broken render.py (e.g. missing dependency) must fail, not skip

        for seg in storyboard.TIMELINE:
            boxes = render.text_boxes(seg)
            self.assertGreaterEqual(len(boxes), len(seg.lines), seg.lines)
            for (x0, y0, x1, y1) in boxes:
                self.assertLess(x0, x1, seg.lines)
                self.assertLess(y0, y1, seg.lines)
                self.assertGreaterEqual(x0, 0, seg.lines)
                self.assertLessEqual(x1, storyboard.W, seg.lines)
                self.assertGreaterEqual(y0, storyboard.SAFE_TOP, seg.lines)
                self.assertLessEqual(y1, storyboard.SAFE_BOTTOM, seg.lines)


class RenderSafetyTest(unittest.TestCase):
    """A render that fails midway must not leave a shorter but playable promo.mp4 behind."""

    FRAMES = 12

    def setUp(self):
        import tempfile
        import wave

        self._tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self._tmp.name)
        self.wav = self.dir / "music.wav"
        with wave.open(str(self.wav), "wb") as w:          # 1 s of silence
            w.setnchannels(2)
            w.setsampwidth(2)
            w.setframerate(44100)
            w.writeframes(b"\0" * 4 * 44100)

    def tearDown(self):
        self._tmp.cleanup()

    def _render(self, path, fail_at=None):
        """render.render_video on a 12-frame timeline, frames from a stub that raises at fail_at."""
        import contextlib
        import io
        from unittest import mock

        from PIL import Image

        import render

        calls = []

        def stub(t, ctx):
            calls.append(t)
            if fail_at is not None and len(calls) > fail_at:
                raise ValueError("boom in frame source")
            return Image.new("RGB", (storyboard.W, storyboard.H), (200, 120, 60))

        with mock.patch.object(render, "global_frame", stub), \
                mock.patch.object(render, "total_duration", lambda: self.FRAMES / storyboard.FPS), \
                mock.patch.object(render, "write_music", lambda: self.wav), \
                contextlib.redirect_stderr(io.StringIO()):         # progress lines
            render.render_video(render.Ctx(), path)

    def test_music_regenerated_over_stale_file(self):
        """A music.wav left from an older timeline or music.py is never reused."""
        from unittest import mock

        import music
        import render

        stale = self.wav.read_bytes()
        calls = []

        def fake(path, seconds):
            calls.append(seconds)
            Path(path).write_bytes(b"fresh")

        with mock.patch.object(render, "OUT", self.dir), mock.patch.object(music, "render", fake):
            self.assertEqual(render.write_music(), self.wav)
        self.assertEqual(calls, [storyboard.total_duration()])
        self.assertNotEqual(self.wav.read_bytes(), stale)

    def _leftovers(self):
        return sorted(p.name for p in self.dir.iterdir() if p.name != "music.wav")

    def test_failure_keeps_previous_video(self):
        path = self.dir / "promo.mp4"
        path.write_bytes(b"previous good render")
        with self.assertRaisesRegex(ValueError, "boom in frame source"):
            self._render(path, fail_at=5)
        self.assertEqual(path.read_bytes(), b"previous good render")
        self.assertEqual(self._leftovers(), ["promo.mp4"])

    def test_failure_leaves_no_video(self):
        path = self.dir / "promo.mp4"
        with self.assertRaisesRegex(ValueError, "boom in frame source"):
            self._render(path, fail_at=5)
        self.assertEqual(self._leftovers(), [])

    def test_failed_cover_save_keeps_previous_cover(self):
        from PIL import Image

        import render

        path = self.dir / "cover.jpg"
        path.write_bytes(b"previous cover")
        with self.assertRaises(OSError):            # JPEG cannot hold RGBA: fails mid-save
            render.save_image(Image.new("RGBA", (8, 8)), path, quality=92)
        self.assertEqual(path.read_bytes(), b"previous cover")
        self.assertEqual(self._leftovers(), ["cover.jpg"])
        render.save_image(Image.new("RGB", (8, 8)), path, quality=92)
        with Image.open(path) as im:
            self.assertEqual((im.format, im.size), ("JPEG", (8, 8)))
        self.assertEqual(self._leftovers(), ["cover.jpg"])

    def test_success_replaces_video(self):
        import subprocess

        path = self.dir / "promo.mp4"
        path.write_bytes(b"previous good render")
        self._render(path)
        self.assertEqual(self._leftovers(), ["promo.mp4"])
        frames = subprocess.run(
            ["ffprobe", "-v", "error", "-select_streams", "v:0", "-count_frames",
             "-show_entries", "stream=nb_read_frames", "-of", "csv=p=0", str(path)],
            check=True, capture_output=True, text=True).stdout.strip()
        self.assertEqual(int(frames), self.FRAMES)


class RenderOutputTest(unittest.TestCase):
    """Checks the files `python promo/render.py` writes to promo/out/."""

    def test_final_probe(self):
        import json
        import subprocess

        path = storyboard.OUT / "promo.mp4"
        self.assertTrue(path.is_file(), f"missing {path} (run promo/render.py)")
        out = subprocess.run(
            ["ffprobe", "-v", "error", "-show_entries",
             "stream=codec_type,codec_name,pix_fmt,width,height,r_frame_rate:format=duration",
             "-of", "json", str(path)],
            check=True, capture_output=True, text=True,
        ).stdout
        info = json.loads(out)
        video = [s for s in info["streams"] if s["codec_type"] == "video"]
        audio = [s for s in info["streams"] if s["codec_type"] == "audio"]
        self.assertEqual(len(video), 1)
        v = video[0]
        self.assertEqual(v["codec_name"], "h264")
        self.assertEqual(v["pix_fmt"], "yuv420p")
        self.assertEqual((v["width"], v["height"]), (storyboard.W, storyboard.H))
        self.assertEqual(v["r_frame_rate"], f"{storyboard.FPS}/1")
        self.assertEqual([a["codec_name"] for a in audio], ["aac"])
        dur = float(info["format"]["duration"])
        self.assertLessEqual(abs(dur - storyboard.total_duration()), 0.2, dur)

    def test_covers(self):
        from PIL import Image

        for name, size in (("cover.jpg", (1920, 1080)), ("cover_bili.jpg", (1146, 717))):
            path = storyboard.OUT / name
            with self.subTest(name=name):
                self.assertTrue(path.is_file(), f"missing {path} (run promo/render.py)")
                with Image.open(path) as im:
                    self.assertEqual(im.format, "JPEG")
                    self.assertEqual(im.size, size)


class ClipTest(unittest.TestCase):
    def test_clips_probe(self):
        """Recorded clips (promo/record.py) are 1080p, long enough, and not frame-starved."""
        import json
        import subprocess
        from fractions import Fraction

        clips = [s.clip for s in storyboard.TIMELINE if s.kind == "clip"]
        for c in clips:
            path = storyboard.OUT / "clips" / f"{c.game}.mp4"
            with self.subTest(game=c.game):
                self.assertTrue(path.is_file(), f"missing {path}")
                out = subprocess.run(
                    ["ffprobe", "-v", "error", "-select_streams", "v:0", "-count_frames",
                     "-show_entries", "stream=width,height,nb_read_frames:format=duration",
                     "-of", "json", str(path)],
                    check=True, capture_output=True, text=True,
                ).stdout
                info = json.loads(out)
                st = info["streams"][0]
                dur = float(info["format"]["duration"])
                self.assertEqual((st["width"], st["height"]), (storyboard.W, storyboard.H))
                self.assertGreaterEqual(dur, c.trim + 3.5 + storyboard.XFADE)
                fps = Fraction(int(st["nb_read_frames"])) / Fraction(dur)
                self.assertGreaterEqual(fps, 24, f"average fps {float(fps):.1f}")
                # the CFR re-encode duplicates frames, so the real rate is the one record.py
                # measured on the raw (variable frame rate) take over the window the cut uses
                meta = path.with_suffix(".json")
                self.assertTrue(meta.is_file(), f"missing {meta}")
                src = json.loads(meta.read_text())["source_fps"]
                self.assertGreaterEqual(src, 24, f"source take ran at {src} fps")

    def test_source_fps_counts_real_frames(self):
        """record.source_fps sees through a low frame rate (what a starved screenrecord gives)."""
        import subprocess
        import tempfile
        import record

        with tempfile.TemporaryDirectory() as tmp:
            for rate in (10, 30):
                raw = Path(tmp) / f"r{rate}.mp4"
                subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i",
                                f"testsrc=size=320x180:rate={rate}:duration=4",
                                "-c:v", "libx264", "-pix_fmt", "yuv420p", str(raw)], check=True)
                with self.subTest(rate=rate):
                    self.assertAlmostEqual(record.source_fps(raw, 1.0, 3.0), rate, delta=1)
            self.assertLess(record.source_fps(Path(tmp) / "r10.mp4", 1.0, 3.0), record.MIN_FPS)


class MusicTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        import array
        import tempfile
        import wave

        import music  # noqa: PLC0415

        cls._tmp = tempfile.TemporaryDirectory()
        path = Path(cls._tmp.name) / "music.wav"
        music.render(path, storyboard.total_duration())
        with wave.open(str(path), "rb") as w:
            cls.channels = w.getnchannels()
            cls.width = w.getsampwidth()
            cls.rate = w.getframerate()
            cls.frames = w.getnframes()
            raw = w.readframes(w.getnframes())
        cls.samples = array.array("h")
        cls.samples.frombytes(raw)

    @classmethod
    def tearDownClass(cls):
        cls._tmp.cleanup()

    @staticmethod
    def _rms(xs):
        return (sum(x * x for x in xs) / len(xs)) ** 0.5

    @classmethod
    def _power(cls, start, length, freq):
        """Goertzel power of the left channel at freq, Hann-windowed."""
        import math

        i0 = int(start * cls.rate)
        n = int(length * cls.rate)
        w = 2 * math.pi * freq / cls.rate
        coef = 2 * math.cos(w)
        s1 = s2 = 0.0
        for k in range(n):
            x = cls.samples[(i0 + k) * 2] * (0.5 - 0.5 * math.cos(2 * math.pi * k / n))
            s1, s2 = x + coef * s1 - s2, s1
        return (s1 * s1 + s2 * s2 - coef * s1 * s2) / n

    def test_end_time_on_beat_grid_near_end_card(self):
        import music

        t = 0.0
        for seg in storyboard.TIMELINE:
            if seg.kind == "end":
                break
            t += seg.dur
        beat = 60.0 / 115
        self.assertAlmostEqual(music.end_card_start(), t)
        snapped = music.snapped_end_time()
        self.assertLessEqual(abs(snapped - t), beat / 2 + 1e-9)
        self.assertAlmostEqual(snapped / beat, round(snapped / beat), places=6)

    def test_tonic_chord_lands_on_end_card_beat(self):
        import music

        e = music.snapped_end_time()
        beat = 60.0 / 115
        # Last beat before: G chord (B3, D4), not C major (C4, E4).
        before = lambda f: self._power(e - beat, 0.3, f)
        after = lambda f: self._power(e + 0.15, 0.3, f)
        g_tones = before(246.94) + before(293.66)
        c_tones = before(261.63) + before(329.63)
        self.assertGreater(g_tones, 20 * c_tones, "G chord before end")
        # After: sustained C major, not Dm/F/A tones.
        tonic = sum(after(f) for f in (261.63, 329.63, 392.00))
        other = sum(after(f) for f in (293.66, 349.23, 440.00))
        self.assertGreater(tonic, 5 * other, "C major sustained after end")

    def test_music_length_matches_timeline(self):
        self.assertEqual((self.channels, self.width), (2, 2))
        dur = self.frames / self.rate
        self.assertLessEqual(abs(dur - storyboard.total_duration()), 0.05)

    def test_music_not_clipping(self):
        peak = max(max(self.samples), -min(self.samples))
        self.assertLessEqual(peak, 0.891 * 32767)
        self.assertGreater(peak, 0.3 * 32767)  # not silent

    def test_music_ends_quiet(self):
        n = int(0.2 * self.rate) * self.channels
        self.assertLess(self._rms(self.samples[-n:]), 0.1 * self._rms(self.samples))


if __name__ == "__main__":
    unittest.main()
