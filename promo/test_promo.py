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
        try:
            import render
        except ImportError:
            self.skipTest("promo/render.py not implemented yet")
        for seg in storyboard.TIMELINE:
            for (x0, y0, x1, y1) in render.text_boxes(seg):
                self.assertGreaterEqual(y0, storyboard.SAFE_TOP, seg.lines)
                self.assertLessEqual(y1, storyboard.SAFE_BOTTOM, seg.lines)


if __name__ == "__main__":
    unittest.main()
