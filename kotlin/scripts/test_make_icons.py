"""Tests for make-icons.py. Run: python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'"""
import importlib.util
import tempfile
import unittest
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('make_icons', HERE / 'make-icons.py')
mi = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mi)
MASTER = HERE.parent / 'art' / 'splash-master.png'

LEGACY = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}
ADAPTIVE = {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}


def _open(path):
    """Load fully and close the file (bare Image.open leaks the handle until GC)."""
    with Image.open(path) as im:
        return im.copy()


class MakeIconsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.res = Path(cls.tmp.name)
        mi.main(MASTER, cls.res)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_canvas_is_553_and_centred_on_the_rider(self):
        master = _open(MASTER).convert('RGB')
        canvas = mi.build_canvas(master)
        self.assertEqual(canvas.size, (553, 553))
        # canvas centre = master (185, 315), pasted at integer offset (91, -38)
        self.assertEqual(canvas.getpixel((276, 276)), master.getpixel((185, 314)))

    def test_canvas_sides_are_filled_not_black(self):
        canvas = mi.build_canvas(_open(MASTER).convert('RGB'))
        # columns 0..90 lie left of the master; they must carry the blurred backdrop
        r, g, b = canvas.getpixel((10, 276))
        self.assertGreater(r + g + b, 60)

    def test_legacy_sizes(self):
        for density, px in LEGACY.items():
            for name in ('ic_launcher.png', 'ic_launcher_round.png'):
                im = _open(self.res / f'mipmap-{density}' / name)
                self.assertEqual(im.size, (px, px), f'{density}/{name}')

    def test_round_icon_has_transparent_corners(self):
        im = _open(self.res / 'mipmap-xxxhdpi' / 'ic_launcher_round.png').convert('RGBA')
        self.assertEqual(im.getpixel((0, 0))[3], 0)
        self.assertEqual(im.getpixel((96, 96))[3], 255)

    def test_adaptive_foreground_sizes_and_opaque(self):
        for density, px in ADAPTIVE.items():
            im = _open(self.res / f'mipmap-{density}' / 'ic_launcher_foreground.png')
            self.assertEqual(im.size, (px, px), density)
            self.assertEqual(im.mode, 'RGB', 'full-bleed foreground must be opaque')

    def test_splash_drawables(self):
        icon = _open(self.res / 'drawable-nodpi' / 'splash_icon.png')
        self.assertEqual(icon.size, (553, 553))
        full = _open(self.res / 'drawable-nodpi' / 'splash_full.png')
        self.assertEqual(full.size, (369, 646))


if __name__ == '__main__':
    unittest.main()
