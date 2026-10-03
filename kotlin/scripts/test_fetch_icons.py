"""Run: python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'"""
import importlib.util
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('fetch_icons', HERE / 'fetch-icons.py')
fi = importlib.util.module_from_spec(spec)
spec.loader.exec_module(fi)


class SvgToVectorTest(unittest.TestCase):
    def test_paths_become_path_data_and_invisible_shapes_are_dropped(self):
        svg = ('<svg xmlns="http://www.w3.org/2000/svg" height="24" viewBox="0 0 24 24" width="24">'
               '<path d="M0 0h24v24H0z" fill="none"/><rect fill="none" height="24" width="24"/>'
               '<path d="M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"/></svg>')
        xml = fi.svg_to_vector(svg)
        self.assertIn('android:viewportWidth="24"', xml)
        self.assertIn('android:pathData="M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"', xml)
        self.assertNotIn('M0 0h24v24H0z', xml)
        self.assertEqual(1, xml.count('<path '))

    def test_circles_are_converted_to_arcs(self):
        svg = '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="3"/></svg>'
        xml = fi.svg_to_vector(svg)
        self.assertIn('android:pathData="M9,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0"', xml)

    def test_visible_rects_become_closed_paths(self):
        svg = '<svg viewBox="0 0 24 24"><rect height="10" width="3" x="5" y="9"/></svg>'
        xml = fi.svg_to_vector(svg)
        self.assertIn('android:pathData="M5,9h3v10h-3z"', xml)

    def test_unknown_visible_elements_fail_loudly(self):
        with self.assertRaises(ValueError):
            fi.svg_to_vector('<svg viewBox="0 0 24 24"><polygon points="0,0 1,1"/></svg>')

    def test_every_icon_has_a_category(self):
        self.assertEqual(22, len(fi.ICONS))
        self.assertTrue(all(cat for cat in fi.ICONS.values()))


if __name__ == '__main__':
    unittest.main()
