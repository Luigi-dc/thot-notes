#!/usr/bin/env python3
"""Store listing pictures for Google Play from the raw phone screens.

  1. Draw the raw screens (made-up vault, headless):
       mvn -pl thot-ui test -Dtest=StoreScreenshotsTest -DargLine='<headless flags> -Dthot.mobile=true \
           -Dthot.screens=<raw dir> -Dthot.screens.lang=it'      (and again with lang=en)
  2. python3 scripts/store-assets.py <raw dir> <output dir>

Output, per language (it/en): phone/01..06 screenshots 1080x2160 (2:1, the store's limit) and
feature-graphic.png 1024x500, tablet/02..06 (10-inch, 2560x1760) when the tablet screens were drawn
(-Dthot.screens.size=tablet), foldable/01..08 when the folding sizes were drawn (sizes 900x900@2.4,\n1024x768@2.5, 400x640@2.7, 768x1024@2.5); shared: icon-512.png.  Needs Pillow.
"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
FONTS = ROOT / "thot-ui/src/main/resources/app/thot/ui/fonts"
BG_TOP, BG_BOTTOM = (74, 40, 30), (38, 20, 16)
CREAM = (243, 230, 204)

CAPTIONS = {
    "it": {
        "01-notes": "Tutte le tue note\nin un colpo d'occhio",
        "02-editor": "Scrivi senza\nvedere i simboli",
        "03-table": "Tabelle modificabili\ncella per cella",
        "04-blocks": "Immagini, note a piè\ndi pagina e proprietà",
        "05-finance": "Le tue finanze,\ncollegate alle note",
        "06-graph": "Il grafo che collega\ntutte le tue idee",
    },
    "en": {
        "01-notes": "All your notes\nat a glance",
        "02-editor": "Write without\nseeing symbols",
        "03-table": "Edit tables\ncell by cell",
        "04-blocks": "Images, footnotes\nand properties",
        "05-finance": "Your finances,\nlinked to your notes",
        "06-graph": "A graph that connects\nall your ideas",
    },
}
TAGLINE = {"it": "Pensa. Scrivi.\nCollega.", "en": "Think. Write.\nConnect."}


def font(name, size):
    return ImageFont.truetype(str(FONTS / name), size)


def gradient(size):
    w, h = size
    img = Image.new("RGB", size)
    px = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(1, h - 1)
        px.line([(0, y), (w, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip(BG_TOP, BG_BOTTOM)))
    return img


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, img.width - 1, img.height - 1], radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out


def frame(raw, caption, lang):
    canvas = gradient((1080, 2160))
    draw = ImageDraw.Draw(canvas)
    f = font("Inter-Bold.ttf", 76)
    y = 96
    for line in caption.split("\n"):
        w = draw.textlength(line, font=f)
        draw.text(((1080 - w) / 2, y), line, font=f, fill=CREAM)
        y += 96
    shot = Image.open(raw).convert("RGB").resize((900, 1800), Image.LANCZOS)
    shot = rounded(shot, 54)
    shadow = Image.new("RGBA", (shot.width + 80, shot.height + 80), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([40, 56, shot.width + 40, shot.height + 56], 54, fill=(0, 0, 0, 120))
    from PIL import ImageFilter
    shadow = shadow.filter(ImageFilter.GaussianBlur(22))
    canvas.paste(shadow, (50, 310), shadow)
    canvas.paste(shot, (90, 340), shot)
    return canvas


def tablet_frame(raw, caption):
    """A 10-inch landscape screen (2560x1600) under a one-line caption, on 2560x1760."""
    canvas = gradient((2560, 1760))
    draw = ImageDraw.Draw(canvas)
    f = font("Inter-Bold.ttf", 90)
    line = caption.replace("\n", " ")
    draw.text(((2560 - draw.textlength(line, font=f)) / 2, 78), line, font=f, fill=CREAM)
    shot = rounded(Image.open(raw).convert("RGB").resize((2200, 1375), Image.LANCZOS), 40)
    from PIL import ImageFilter
    shadow = Image.new("RGBA", (shot.width + 100, shot.height + 100), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([50, 66, shot.width + 50, shot.height + 66], 40, fill=(0, 0, 0, 120))
    shadow = shadow.filter(ImageFilter.GaussianBlur(26))
    canvas.paste(shadow, (130, 230), shadow)
    canvas.paste(shot, (180, 250), shot)
    return canvas


FOLDABLE = [  # the store wants the first three: unfolded 1:1, unfolded 4:3, outer screen 10:16; then any of its ratios
    ("01-unfolded-1x1", "f900x900", "01-notes"), ("02-unfolded-4x3", "f1024x768", "04-blocks"),
    ("03-folded-10x16", "f400x640", "02-editor"), ("04-4x3", "f1024x768", "05-finance"),
    ("05-10x16", "f400x640", "04-blocks"), ("06-1x1", "f900x900", "05-finance"),
    ("07-3x4", "f768x1024", "03-table"), ("08-16x10", "tablet", "02-editor"),
]


FOLD_DIMS = {"f900x900": (2160, 2160), "f1024x768": (2560, 1920), "f400x640": (1080, 1728),
             "f768x1024": (1920, 2560), "tablet": (2560, 1600)}


def fold_dims(raw):
    return FOLD_DIMS[raw.name.split("-")[0]]


def fold_frame(raw, caption):
    """Any shape: the canvas keeps the raw screen's ratio, the screen sits at 80% under a caption band."""
    shot = Image.open(raw).convert("RGB")
    # A screen can draw a few pixels wider than its window (the window shows only its own width).
    cw, ch = fold_dims(raw)
    shot = shot.crop((0, 0, cw, ch))
    canvas = gradient((cw, ch))
    draw = ImageDraw.Draw(canvas)
    two_lines = cw / ch < 1.3
    f = font("Inter-Bold.ttf", round(ch * (0.042 if two_lines else 0.048)))
    lines = caption.split("\n") if two_lines else [caption.replace("\n", " ")]
    y = ch * (0.035 if two_lines else 0.06)
    for line in lines:
        draw.text(((cw - draw.textlength(line, font=f)) / 2, y), line, font=f, fill=CREAM)
        y += f.size * 1.22
    w, h = round(cw * 0.8), round(ch * 0.8)
    shot = rounded(shot.resize((w, h), Image.LANCZOS), round(cw * 0.03))
    from PIL import ImageFilter
    shadow = Image.new("RGBA", (w + 120, h + 120), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([60, 80, w + 60, h + 80], round(cw * 0.03), fill=(0, 0, 0, 120))
    shadow = shadow.filter(ImageFilter.GaussianBlur(cw * 0.01))
    x, top = (cw - w) // 2, round(ch * 0.15)
    canvas.paste(shadow, (x - 60, top - 40), shadow)
    canvas.paste(shot, (x, top), shot)
    return canvas


def feature(raws, lang, icon):
    canvas = gradient((1024, 500))
    draw = ImageDraw.Draw(canvas)
    ring = Image.new("RGBA", (136, 136), (0, 0, 0, 0))
    ImageDraw.Draw(ring).rounded_rectangle([0, 0, 135, 135], 32, fill=CREAM)
    canvas.paste(ring, (62, 70), ring)
    logo = rounded(icon.resize((128, 128), Image.LANCZOS), 28)
    canvas.paste(logo, (66, 74), logo)
    draw.text((226, 78), "Thot", font=font("Inter-Bold.ttf", 92), fill=CREAM)
    y = 250
    for line in TAGLINE[lang].split("\n"):
        draw.text((66, y), line, font=font("Inter-SemiBold.ttf", 48), fill=CREAM)
        y += 62
    x = 560
    for i, raw in enumerate(raws):
        shot = Image.open(raw).convert("RGB").resize((220, 440), Image.LANCZOS)
        shot = rounded(shot, 26)
        canvas.paste(shot, (x + i * 240, 70 + i * 40), shot)
    return canvas


def main():
    raw_dir, out_dir = Path(sys.argv[1]), Path(sys.argv[2])
    icon = Image.open(ROOT / "assets/thot-logo-store.png").convert("RGBA")
    out_dir.mkdir(parents=True, exist_ok=True)
    icon.resize((512, 512), Image.LANCZOS).save(out_dir / "icon-512.png")
    for lang, captions in CAPTIONS.items():
        target = out_dir / lang
        (target / "phone").mkdir(parents=True, exist_ok=True)
        for name, caption in captions.items():
            frame(raw_dir / f"{lang}-{name}.png", caption, lang).save(target / "phone" / f"{name}.png", optimize=True)
        # The tablet's first screen is the note beside its list; the empty "pick a note" pane is left out.
        if (raw_dir / f"tablet-{lang}-02-editor.png").exists():
            (target / "tablet").mkdir(exist_ok=True)
            for name, caption in captions.items():
                raw = raw_dir / f"tablet-{lang}-{name}.png"
                if name != "01-notes" and raw.exists():
                    tablet_frame(raw, caption).save(target / "tablet" / f"{name}.png", optimize=True)
        if (raw_dir / f"f900x900-{lang}-01-notes.png").exists():
            (target / "foldable").mkdir(exist_ok=True)
            for out_name, size, screen in FOLDABLE:
                prefix = "tablet-" if size == "tablet" else size + "-"
                fold_frame(raw_dir / f"{prefix}{lang}-{screen}.png", captions[screen]).save(
                    target / "foldable" / f"{out_name}.png", optimize=True)
        feature([raw_dir / f"{lang}-02-editor.png", raw_dir / f"{lang}-01-notes.png"], lang, icon).save(
            target / "feature-graphic.png", optimize=True)
    print("done", out_dir)


main()
