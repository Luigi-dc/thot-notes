#!/usr/bin/env python3
"""Build Thot Figures: Inter with tabular figures as its normal ones, for amounts.

JavaFX cannot turn on an OpenType feature such as tnum, and on Android it has no
shaper at all, so columns of amounts only line up with a font whose plain digits
are already of one width. Inter's own tabular glyphs become the defaults here, and
kerning goes away with GPOS. Inter is SIL OFL 1.1 and this is a Modified Version,
published under a different family name.

  pip install fonttools
  python3 scripts/build-figures-font.py
"""
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont

FONTS = Path(__file__).resolve().parent.parent / "thot-ui/src/main/resources/app/thot/ui/fonts"
FAMILY = "Thot Figures"
# Amounts hold digits, signs, separators and a currency's symbol or letters.
UNICODES = (list(range(0x20, 0x7F)) + list(range(0xA0, 0x100)) + [0x2009, 0x2012, 0x2013, 0x2014, 0x202F, 0x2212]
            + list(range(0x20A0, 0x20C1)))


def tabular_glyphs(font):
    gsub = font["GSUB"].table
    wanted = {i for record in gsub.FeatureList.FeatureRecord if record.FeatureTag == "tnum"
              for i in record.Feature.LookupListIndex}
    mapping = {}
    for index in wanted:
        for table in gsub.LookupList.Lookup[index].SubTable:
            table = getattr(table, "ExtSubTable", table)
            mapping.update(getattr(table, "mapping", {}))
    return mapping


def build(source, target, style):
    font = TTFont(FONTS / source)
    tabular = tabular_glyphs(font)
    for table in font["cmap"].tables:
        if table.isUnicode():
            for code, glyph in list(table.cmap.items()):
                if glyph in tabular:
                    table.cmap[code] = tabular[glyph]
    options = subset.Options()
    options.layout_features = []
    options.drop_tables += ["GSUB", "GPOS", "GDEF"]
    options.name_IDs = ["*"]
    subsetter = subset.Subsetter(options)
    subsetter.populate(unicodes=UNICODES)
    subsetter.subset(font)
    names = {1: FAMILY, 2: style, 3: f"{FAMILY} {style}", 4: f"{FAMILY} {style}",
             6: f"ThotFigures-{style}", 16: FAMILY, 17: style}
    for record in list(font["name"].names):
        if record.nameID in names:
            record.string = names[record.nameID]
    font.save(FONTS / target)
    cmap = font.getBestCmap()
    widths = {font["hmtx"][cmap[ord(d)]][0] for d in "0123456789"}
    assert len(widths) == 1, widths
    print(target, (FONTS / target).stat().st_size, "digit width", widths)


build("Inter-Regular.ttf", "ThotFigures-Regular.ttf", "Regular")
build("Inter-Bold.ttf", "ThotFigures-Bold.ttf", "Bold")
