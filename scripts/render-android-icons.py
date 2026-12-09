#!/usr/bin/env python3
"""Render Thot's Android launcher icons from the PNGs of scripts/build-logo.py.

Legacy launchers get the whole rounded icon resized to each density. Adaptive
icons (API 26+) get its two layers, so the launcher's own mask cuts only the
background: the drawing stays inside the safe zone with any mask shape.

Usage:
    python3 scripts/render-android-icons.py [--check]

--check only verifies that the generated resources are present. Requires
Pillow (the packaging scripts already use it).
"""

from __future__ import annotations

import argparse
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "assets"
RES = ROOT / "thot-mobile" / "src" / "android" / "res"

# Legacy launcher icon sizes in pixels.
LEGACY_SIZES = {
    "ldpi": 36,
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

# Adaptive icons use a 108dp canvas, of which only the central 66dp circle is
# safe from every mask: the foreground layer keeps its drawing inside it.
# The monochrome layer (Android 13+) is the drawing's silhouette for themed icons.
ADAPTIVE_SIZES = {
    "mdpi": 108,
    "hdpi": 162,
    "xhdpi": 216,
    "xxhdpi": 324,
    "xxxhdpi": 432,
}


def render() -> None:
    whole = Image.open(ASSETS / "thot-logo.png").convert("RGBA")
    foreground = Image.open(ASSETS / "thot-logo-foreground.png").convert("RGBA")
    small = Image.open(ASSETS / "thot-logo-small.png").convert("RGBA")
    background = Image.open(ASSETS / "thot-logo-background.png").convert("RGB")
    monochrome = Image.open(ASSETS / "thot-logo-monochrome.png").convert("RGBA")

    for density, size in LEGACY_SIZES.items():
        out = RES / f"mipmap-{density}" / "ic_launcher.png"
        out.parent.mkdir(parents=True, exist_ok=True)
        # ldpi and mdpi (36 and 48 px) take the small cut, which stays readable.
        (small if density in ("ldpi", "mdpi") else whole).resize((size, size), Image.LANCZOS).save(out, optimize=True)

    for density, size in ADAPTIVE_SIZES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        foreground.resize((size, size), Image.LANCZOS).save(folder / "ic_launcher_foreground.png", optimize=True)
        background.resize((size, size), Image.LANCZOS).save(folder / "ic_launcher_background.png", optimize=True)
        monochrome.resize((size, size), Image.LANCZOS).save(folder / "ic_launcher_monochrome.png", optimize=True)

    anydpi = RES / "mipmap-anydpi-v26"
    anydpi.mkdir(parents=True, exist_ok=True)
    (anydpi / "ic_launcher.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@mipmap/ic_launcher_background"/>\n'
        '    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>\n'
        '    <monochrome android:drawable="@mipmap/ic_launcher_monochrome"/>\n'
        '</adaptive-icon>\n',
        encoding="utf-8",
    )


def check() -> None:
    missing = []
    for density, size in LEGACY_SIZES.items():
        p = RES / f"mipmap-{density}" / "ic_launcher.png"
        if not p.is_file():
            missing.append(str(p.relative_to(ROOT)))
    for density, size in ADAPTIVE_SIZES.items():
        for name in ("ic_launcher_foreground.png", "ic_launcher_background.png", "ic_launcher_monochrome.png"):
            p = RES / f"mipmap-{density}" / name
            if not p.is_file():
                missing.append(str(p.relative_to(ROOT)))
    p = RES / "mipmap-anydpi-v26/ic_launcher.xml"
    if not p.is_file():
        missing.append(str(p.relative_to(ROOT)))
    if missing:
        raise SystemExit("missing Android icon resources:\n  " + "\n  ".join(missing))
    print("Android icon resources are present")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true",
                        help="only verify that the generated resources exist")
    args = parser.parse_args()
    if args.check:
        check()
    else:
        render()
