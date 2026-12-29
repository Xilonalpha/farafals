from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
from tempfile import TemporaryDirectory
import struct
import unittest

spec = spec_from_file_location("viewport", Path(__file__).parents[1] / "ui_visual/verify-capture-viewport.py")
viewport = module_from_spec(spec)
spec.loader.exec_module(viewport)


class VisualViewportTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.stage = Path(directory.name)

    def geometry(self, *rows):
        (self.stage / "capture-geometry.tsv").write_text("\n".join(rows) + "\n")

    def png(self, name, w, h):
        # A synthetic IHDR fixture, not a purported device screenshot.
        (self.stage / f"{name}.png").write_bytes(
            b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR" + struct.pack(">II", w, h))

    def test_exact_landscape_and_language_switch(self):
        self.png("home", 800, 360)
        self.png("home-it", 800, 360)
        self.geometry("home\t800\t360\tlandscape\t2.0\ten-US\tro",
                      "home-it\t800\t360\tlandscape\t2.0\ten-US\tit")
        self.assertEqual(viewport.verify(self.stage, 360, 800, "landscape", 2.0), 2)

    def test_wrong_width_cannot_pass_even_if_orientation_font_and_png_agree(self):
        self.png("home", 800, 393)
        self.geometry("home\t800\t393\tlandscape\t2.0\ten-US\tro")
        with self.assertRaisesRegex(ValueError, "expected"):
            viewport.verify(self.stage, 360, 800, "landscape", 2.0)

    def test_receipt_must_match_png_and_cover_all_images(self):
        self.png("home", 360, 800)
        self.geometry("home\t320\t800\tportrait\t1.5\ten-US\ten")
        with self.assertRaisesRegex(ValueError, "PNG header"):
            viewport.verify(self.stage, 320, 800, "portrait", 1.5)
        (self.stage / "home.png").unlink()
        with self.assertRaisesRegex(ValueError, "missing PNG"):
            viewport.verify(self.stage, 320, 800, "portrait", 1.5)
        self.png("home", 320, 800)
        self.png("orphan", 320, 800)
        with self.assertRaisesRegex(ValueError, "missing receipt"):
            viewport.verify(self.stage, 320, 800, "portrait", 1.5)

    def test_nonfinite_font_and_conflicting_repeated_identity(self):
        self.png("home", 320, 800)
        self.geometry("home\t320\t800\tportrait\tnan\ten-US\ten")
        with self.assertRaisesRegex(ValueError, "expected"):
            viewport.verify(self.stage, 320, 800, "portrait", 2.0)
        self.geometry("home\t320\t800\tportrait\t2.0\ten-US\ten",
                      "home\t320\t800\tportrait\t2.0\ten-US\tit")
        with self.assertRaisesRegex(ValueError, "inconsistent"):
            viewport.verify(self.stage, 320, 800, "portrait", 2.0)
