#!/usr/bin/env python3
"""Render Thot's logo from its SVGs in assets/ into the PNGs the packaging uses.

Sources (the stele of Thot, granite and sand):
  thot-logo.svg              the whole icon: the stele on a rounded tile
  thot-logo-foreground.svg   the carved bust alone, for Android's adaptive icon
  thot-logo-background.svg   the granite surface alone, for the same
  thot-logo-monochrome.svg   the bust's silhouette, for Android's themed icon
  thot-logo-small.svg        the bust alone on a flat tile, for icons under 64 px

Outputs:
  thot-logo.png              the whole icon, with transparent corners
  thot-logo-foreground.png   \
  thot-logo-background.png    } the adaptive icon's layers (108dp canvas)
  thot-logo-monochrome.png   /
  thot-logo-small.png        the small cut
  thot-logo-store.png        512x512 and without transparency, for Google Play
  thot-ui/.../thot-{32,64,128,256}.png  the window's own icon

The SVGs use filters (stone grain, carving), so they are rendered with ImageMagick
and librsvg; packaging only reads the PNGs, so this is needed only when the logo
changes.

  python3 scripts/build-logo.py
"""
import subprocess
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "assets"
WINDOW_ICONS = ROOT / "thot-ui/src/main/resources/app/thot/ui/icons"


def render(name, size=1024):
    """assets/<name>.svg -> assets/<name>.png, size x size, transparent where the SVG is."""
    svg = ASSETS / f"{name}.svg"
    png = ASSETS / f"{name}.png"
    subprocess.run(["magick", "-background", "none", f"rsvg:{svg}", "-resize", f"{size}x{size}", f"PNG32:{png}"],
                   check=True)
    return png


whole = render("thot-logo")
foreground = render("thot-logo-foreground")
background = render("thot-logo-background")
render("thot-logo-monochrome")
small = render("thot-logo-small")

# The window's own icon: desktops other than GNOME take the title bar's and the task bar's from it.
# 32 px takes the small cut: the whole stele is unreadable that small.
for size in (32, 64, 128, 256):
    Image.open(small if size == 32 else whole).resize((size, size), Image.LANCZOS).save(WINDOW_ICONS / f"thot-{size}.png", optimize=True)

# Google Play rounds the square itself: show what a launcher shows of the adaptive icon,
# the central 72dp of its 108dp layers.
store = Image.open(background).convert("RGBA")
store.alpha_composite(Image.open(foreground).convert("RGBA"))
side = store.width * 72 // 108
edge = (store.width - side) // 2
store = store.crop((edge, edge, edge + side, edge + side))
store.convert("RGB").resize((512, 512), Image.LANCZOS).save(ASSETS / "thot-logo-store.png", optimize=True)
print("rendered", whole.name, foreground.name, background.name, "thot-logo-monochrome.png", small.name, "thot-logo-store.png")
