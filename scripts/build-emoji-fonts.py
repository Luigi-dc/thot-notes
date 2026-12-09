#!/usr/bin/env python3
"""Build Thot's mobile editor fonts: a text font with Noto Emoji glyphs added.

JavaFX on Android has no font fallback: a character missing from the font in
use is drawn as "no glyph", even when Noto Emoji is loaded. The mobile editor
therefore uses fonts that contain both the letters and the emoji outlines:

  ThotText-Regular.ttf  = Inter Regular          + Noto Emoji
  ThotText-Bold.ttf     = Inter Bold             + Noto Emoji
  ThotMono-Regular.ttf  = JetBrains Mono Regular + Noto Emoji

JavaFX only tells bold (700+) from regular when it picks a font file, so
Medium and SemiBold variants would never be used. The PDF export uses the same
files, which is why they carry no GSUB table (see build()).

Only codepoints missing from the base font are taken from Noto Emoji, so the
letters, digits and metrics (line height) are exactly the base font's. Emoji
outlines are decomposed and scaled to the base font's units per em. All three
sources are SIL OFL 1.1; the result is a Modified Version and is published
under a different family name, as the license requires.

Emoji sequences (ZWJ families, skin tones, keycaps, subdivision flags) need
OpenType shaping, which JavaFX on Android does not have: a text run with a ZWJ
is not drawn at all. Each sequence of Noto Emoji's ligature table therefore
also gets a Private Use codepoint (plane 15) mapped to the sequence's glyph,
and the list is written to emoji-sequences.txt. The UI substitutes those
codepoints in the text it draws, never in the note (see EmojiGlyphs).

Requires fontTools:  python3 -m pip install fonttools
Usage:               python3 scripts/build-emoji-fonts.py
"""
import sys
from pathlib import Path

from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont, newTable
from fontTools.ttLib.tables._c_m_a_p import CmapSubtable

ROOT = Path(__file__).resolve().parent.parent
# Sources live with the UI fonts; the results go to thot-core, where both the
# UI (Android) and the PDF export load them.
FONTS = ROOT / "thot-ui/src/main/resources/app/thot/ui/fonts"
OUT = ROOT / "thot-core/src/main/resources/app/thot/core/fonts"
EMOJI = FONTS / "NotoEmoji-Regular.ttf"

# Invisible joiners and selectors: if a font lacks them JavaFX draws a box.
ZERO_WIDTH = (0x200D, 0xFE0E, 0xFE0F)

# Skin tone and hair components. Noto Emoji draws them as swatches, which would
# show next to an emoji wherever a sequence is not substituted. They keep their
# codepoint but draw nothing; a one-unit square instead of an empty outline,
# because JavaFX treats an empty glyph as missing.
BLANK_COMPONENTS = tuple(range(0x1F3FB, 0x1F400)) + tuple(range(0x1F9B0, 0x1F9B4))

# First Private Use codepoint for emoji sequences (Supplementary PUA-A).
SEQUENCE_BASE = 0xF0000
SEQUENCES = OUT / "emoji-sequences.txt"


def emoji_sequences(emoji):
    """The ligatures of Noto Emoji's GSUB as (codepoints, glyph name) pairs."""
    codepoints = {}
    for codepoint, name in sorted(emoji.getBestCmap().items()):
        codepoints.setdefault(name, codepoint)
    sequences, seen = [], set()
    for lookup in emoji["GSUB"].table.LookupList.Lookup:
        if lookup.LookupType != 4:
            continue
        for subtable in lookup.SubTable:
            for first, ligatures in sorted(subtable.ligatures.items()):
                for ligature in ligatures:
                    names = [first] + list(ligature.Component)
                    if any(name not in codepoints for name in names):
                        continue
                    sequence = tuple(codepoints[name] for name in names)
                    if sequence in seen:
                        continue
                    seen.add(sequence)
                    sequences.append((sequence, ligature.LigGlyph))
    return sequences


def build(base_file, family, ps_name, out_file, style="Regular", weight=400, emoji_scale=1.0):
    base = TTFont(FONTS / base_file)
    emoji = TTFont(EMOJI)
    scale = base["head"].unitsPerEm / emoji["head"].unitsPerEm * emoji_scale

    base_map = dict(base.getBestCmap())
    emoji_map = emoji.getBestCmap()
    emoji_glyphs = emoji.getGlyphSet()
    glyf = base["glyf"]
    hmtx = base["hmtx"]
    order = list(base.getGlyphOrder())

    copied = {}

    def copy_glyph(name):
        """Adds a Noto Emoji glyph to the base font, scaled; returns its name."""
        new_name = copied.get(name)
        if new_name is None:
            new_name = "emj." + name
            recording = DecomposingRecordingPen(emoji_glyphs)
            emoji_glyphs[name].draw(recording)
            pen = TTGlyphPen(None)
            recording.replay(TransformPen(pen, (scale, 0, 0, scale, 0, 0)))
            glyph = pen.glyph()
            glyph.recalcBounds(glyf)
            glyf.glyphs[new_name] = glyph
            advance = round(emoji["hmtx"][name][0] * scale)
            hmtx.metrics[new_name] = (advance, getattr(glyph, "xMin", 0))
            order.append(new_name)
            copied[name] = new_name
        return new_name

    for codepoint, name in sorted(emoji_map.items()):
        if codepoint not in base_map:
            base_map[codepoint] = copy_glyph(name)

    for codepoint in BLANK_COMPONENTS:
        name = base_map.get(codepoint)
        if name is not None and name.startswith("emj."):
            pen = TTGlyphPen(None)
            pen.moveTo((0, 0))
            pen.lineTo((1, 0))
            pen.lineTo((1, 1))
            pen.closePath()
            glyph = pen.glyph()
            glyph.recalcBounds(glyf)
            glyf.glyphs[name] = glyph
            hmtx.metrics[name] = (0, 0)

    sequences = emoji_sequences(emoji)
    for index, (sequence, name) in enumerate(sequences):
        base_map[SEQUENCE_BASE + index] = copy_glyph(name)

    for codepoint in ZERO_WIDTH:
        if codepoint not in base_map:
            name = "thot.zw%04X" % codepoint
            glyf.glyphs[name] = TTGlyphPen(None).glyph()
            hmtx.metrics[name] = (0, 0)
            order.append(name)
            base_map[codepoint] = name

    base.setGlyphOrder(order)
    glyf.glyphOrder = order

    cmap = newTable("cmap")
    cmap.tableVersion = 0
    cmap.tables = []
    bmp = {cp: g for cp, g in base_map.items() if cp <= 0xFFFF}
    for platform, encoding, fmt, mapping in (
            (0, 3, 4, bmp), (3, 1, 4, bmp), (0, 4, 12, base_map), (3, 10, 12, base_map)):
        table = CmapSubtable.newSubtable(fmt)
        table.platformID, table.platEncID, table.language = platform, encoding, 0
        table.cmap = dict(mapping)
        cmap.tables.append(table)
    base["cmap"] = cmap

    # Hinting programs refer to the base glyphs only; the copied emoji have no
    # instructions, which TrueType allows.
    name_table = base["name"]
    for record in list(name_table.names):
        if record.nameID in (1, 3, 4, 6, 16, 17, 21, 22):
            name_table.removeNames(nameID=record.nameID)
    # Name IDs 1/2 use the classic four-style model: weights other than
    # Regular/Bold get their own family name, with 16/17 for the full family.
    if style in ("Regular", "Bold"):
        legacy_family, legacy_style = family, style
    else:
        legacy_family, legacy_style = family + " " + style, "Regular"
    names = [(1, legacy_family), (2, legacy_style), (3, ps_name + ";Thot"),
             (4, family + " " + style), (6, ps_name)]
    if legacy_family != family:
        names += [(16, family), (17, style)]
    for name_id, value in names:
        name_table.setName(value, name_id, 3, 1, 0x409)
        name_table.setName(value, name_id, 1, 0, 0)
    description = ("Built by Thot from %s and Noto Emoji, both SIL OFL 1.1. "
                   "Modified Version: not the original font." % base_file)
    name_table.setName(description, 10, 3, 1, 0x409)

    base["OS/2"].usWeightClass = weight
    # No OpenType substitutions: PDFBox 3.0.x applies GSUB one UTF-16 unit at
    # a time and aborts on emoji (surrogate pairs) in the PDF export. JavaFX on
    # Android does not apply GSUB, so the editor and reader look the same.
    if "GSUB" in base:
        del base["GSUB"]
    base.save(OUT / out_file)
    print("%s: %d emoji glyphs added, %d codepoints" % (out_file, len(copied), len(base_map)))
    return sequences


def main():
    sequences = build("Inter-Regular.ttf", "Thot Text", "ThotText-Regular", "ThotText-Regular.ttf")
    build("Inter-Bold.ttf", "Thot Text", "ThotText-Bold", "ThotText-Bold.ttf", "Bold", 700)
    build("JetBrainsMono-Regular.ttf", "Thot Mono", "ThotMono-Regular", "ThotMono-Regular.ttf")
    lines = ["# Emoji sequence -> Private Use codepoint in the Thot fonts.",
             "# Generated by scripts/build-emoji-fonts.py; do not edit."]
    for index, (sequence, _) in enumerate(sequences):
        lines.append("%X %s" % (SEQUENCE_BASE + index, " ".join("%X" % cp for cp in sequence)))
    SEQUENCES.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("%s: %d sequences" % (SEQUENCES.name, len(sequences)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
