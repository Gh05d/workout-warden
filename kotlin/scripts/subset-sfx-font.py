#!/usr/bin/env python3
"""Re-subset the SFX font: Dela Gothic One (SIL OFL) cut to SFX_GLYPHS + printable ASCII.

Usage (repo root):  python3 kotlin/scripts/subset-sfx-font.py <DelaGothicOne-Regular.ttf>
Full font: https://github.com/google/fonts/raw/main/ofl/delagothicone/DelaGothicOne-Regular.ttf
Run it whenever a new SFX word brings new glyphs (SfxFontTest fails until then).
"""
import re
import subprocess
import sys

from fontTools.ttLib import TTFont

SCENES = 'kotlin/app/src/main/java/com/workoutwarden/celebration/Scenes.kt'
OUT = 'kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf'

full = sys.argv[1]
glyphs = re.search(r'const val SFX_GLYPHS = "([^"]*)"', open(SCENES, encoding='utf-8').read()).group(1)
subprocess.run(
    [sys.executable, '-m', 'fontTools.subset', full, f'--text={glyphs}', '--unicodes=U+0020-007E', f'--output-file={OUT}'],
    check=True,
)
cmap = TTFont(OUT).getBestCmap()
missing = [c for c in glyphs if ord(c) not in cmap]
print(f'wrote {OUT}; glyphs {len(glyphs)}; missing {missing}')
sys.exit(1 if missing else 0)
