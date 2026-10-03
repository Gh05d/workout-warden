"""Run: python3 -m unittest discover -s scripts -p 'test_*.py'"""
import importlib.util
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('bump_version', HERE / 'bump-version.py')
bv = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bv)

GRADLE = '''        versionCode = 50
        versionName = "3.0.0"
        minSdk = 24
'''


class BumpVersionTest(unittest.TestCase):
    def test_patch_minor_major_and_version_code(self):
        for part, name in (('patch', '3.0.1'), ('minor', '3.1.0'), ('major', '4.0.0')):
            text, got = bv.bump(GRADLE, part)
            self.assertEqual(name, got)
            self.assertIn(f'versionName = "{name}"', text)
            self.assertIn('versionCode = 51', text)
            self.assertIn('minSdk = 24', text)

    def test_refuses_unknown_part_and_non_semver_names(self):
        with self.assertRaises(ValueError):
            bv.bump(GRADLE, 'dev')
        with self.assertRaises(ValueError):
            bv.bump(GRADLE.replace('"3.0.0"', '"3.0.0-dev.10"'), 'patch')

    def test_the_real_build_file_parses(self):
        _, name = bv.bump(bv.GRADLE.read_text(encoding='utf-8'), 'patch')
        self.assertRegex(name, r'^\d+\.\d+\.\d+$')


if __name__ == '__main__':
    unittest.main()
