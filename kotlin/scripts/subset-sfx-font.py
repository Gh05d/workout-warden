#!/usr/bin/env python3
"""Re-subset the SFX font: Dela Gothic One (SIL OFL) cut to SFX_GLYPHS + printable ASCII.

Usage:  python3 kotlin/scripts/subset-sfx-font.py <DelaGothicOne-Regular.ttf>
Full font: https://github.com/google/fonts/raw/main/ofl/delagothicone/DelaGothicOne-Regular.ttf
Run it whenever a new SFX word brings new glyphs (SfxFontTest fails until then).
"""
import re
import subprocess
import sys
from pathlib import Path

from fontTools.ttLib import TTFont

APP = Path(__file__).resolve().parent.parent / 'app/src/main'
SCENES = APP / 'java/com/workoutwarden/celebration/Scenes.kt'
OUT = APP / 'res/font/dela_gothic_one_celebration.ttf'
# The bundled glyphs were cut from this release; a newer upstream font would silently
# redraw every existing SFX word, so a different version is refused.
VERSION = 'Version 1.005'

if len(sys.argv) != 2:
    sys.exit(__doc__)
full = sys.argv[1]
if Path(full).resolve() == OUT:
    sys.exit('pass the full font, not the bundled subset')
version = TTFont(full)['name'].getDebugName(5)
if version != VERSION:
    sys.exit(f'{full} is {version!r}, expected {VERSION!r} (the release the bundled subset was cut from)')
m = re.search(r'const val SFX_GLYPHS = "([^"]*)"', SCENES.read_text(encoding='utf-8'))
if not m:
    sys.exit(f'no `const val SFX_GLYPHS = "…"` in {SCENES}')
glyphs = m.group(1)
subprocess.run(
    [sys.executable, '-m', 'fontTools.subset', full, f'--text={glyphs}', '--unicodes=U+0020-007E', f'--output-file={OUT}'],
    check=True,
)
cmap = TTFont(OUT).getBestCmap()
missing = [c for c in glyphs if ord(c) not in cmap]
print(f'wrote {OUT}; glyphs {len(glyphs)}; missing {missing}')
sys.exit(1 if missing else 0)
