#!/usr/bin/env python3
"""Generates every launcher-icon and splash bitmap from art/splash-master.png.

Icon = the WIDE crop approved on 2026-10-03 (spec: Icon and splash). Adaptive
launchers show only the central 72 of the 108 dp canvas, so the canvas is built
around the circle that should stay visible: centre (185, 315) in master pixels,
diameter 369 (the full image width, wings included). Where the canvas is wider
than the master, a blurred cover-fit of the master fills in, so square/squircle
masks never show a hard edge.

Usage: python3 scripts/make-icons.py   (writes into app/src/main/res)
"""
from pathlib import Path

from PIL import Image, ImageFilter

VIS_CX, VIS_CY, VIS_D = 185, 315, 369
CANVAS = int(VIS_D * 108 / 72)  # 553
ADAPTIVE = {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}

ROOT = Path(__file__).resolve().parent.parent


def build_canvas(master: Image.Image) -> Image.Image:
    w, h = master.size
    scale = max(CANVAS / w, CANVAS / h)
    backdrop = master.resize((round(w * scale), round(h * scale)), Image.LANCZOS)
    backdrop = backdrop.filter(ImageFilter.GaussianBlur(18))
    canvas = Image.new('RGB', (CANVAS, CANVAS))
    canvas.paste(backdrop, ((CANVAS - backdrop.width) // 2,
                            int(CANVAS / 2 - VIS_CY * backdrop.height / h)))
    canvas.paste(master, (int(CANVAS / 2 - VIS_CX), int(CANVAS / 2 - VIS_CY)))
    return canvas


def main(master_path: Path, res_dir: Path) -> None:
    master = Image.open(master_path).convert('RGB')
    canvas = build_canvas(master)
    # Adaptive foreground only: minSdk 36, so no pre-Android-8 ic_launcher/_round bitmaps.
    for density, px in ADAPTIVE.items():
        d = res_dir / f'mipmap-{density}'
        d.mkdir(parents=True, exist_ok=True)
        canvas.resize((px, px), Image.LANCZOS).save(d / 'ic_launcher_foreground.png')
    nodpi = res_dir / 'drawable-nodpi'
    nodpi.mkdir(parents=True, exist_ok=True)
    # System splash masks its icon to the central 2/3 circle — same ratio as
    # the launcher, so the splash icon is exactly the launcher icon.
    canvas.save(nodpi / 'splash_icon.png')
    master.save(nodpi / 'splash_full.png')


if __name__ == '__main__':
    main(ROOT / 'art' / 'splash-master.png', ROOT / 'app' / 'src' / 'main' / 'res')
