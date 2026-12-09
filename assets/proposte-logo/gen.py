"""Thot S3 (busto) in several palettes: desktop stele icon, Android adaptive layers, monochrome.

python3 -I gen.py <outdir>
"""
import sys, pathlib

out = pathlib.Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)

BUST = """
<ellipse cx="126" cy="98" rx="27" ry="26"/>
<path d="M144,84 C182,84 212,112 220,162 C202,128 178,112 148,110 Z"/>
<path d="M104,90 C92,116 90,150 94,180 L130,182 L132,116 C122,118 110,108 104,90 Z"/>
<path d="M128,116 L148,114 L154,180 L128,182 Z"/>
<path d="M52,200 C80,182 176,182 206,200 L210,248 H48 Z"/>
<path d="M96,36 A30,30 0 0 0 156,36 A30,24 0 0 1 96,36 Z"/>
<circle cx="126" cy="31" r="13"/>
"""
CUTS = """
<circle cx="134" cy="92" r="4.5"/>
<path d="M96,136 H131 M95,152 H131 M95,168 H131" fill="none" stroke-width="3"/>
<path d="M131,118 L134,182" fill="none" stroke-width="3"/>
<path d="M60,212 C90,198 168,198 198,212 M56,226 C90,212 168,212 202,226" fill="none" stroke-width="3"/>
"""
LONG = BUST.replace("L210,248 H48 Z", "L214,360 H44 Z")  # shoulders run off the Android tile
assert LONG != BUST
STELE = "M46,246 L48,92 C48,46 86,20 128,20 C170,20 208,46 210,92 L212,246 Z"

# name: (title, stone top, stone bottom, background inner, background outer, figure, rim highlight, accent for board)
PALETTES = {
    "lapislazzuli": ("Lapislazzuli e oro", "#2a3a5c", "#121a2b", "#1a2236", "#06080d", "#d4ad5c", "#f6dc9a", "#3a5f9e"),
    "basalto":      ("Basalto e oro",      "#3a3631", "#1c1a17", "#26221d", "#0b0a09", "#c9a253", "#f3d58e", "#7a6a4f"),
    "faience":      ("Ardesia e faience",  "#2b3433", "#141a1a", "#1b2322", "#070a0a", "#4fb3a3", "#a6eadf", "#2f7f75"),
    "granito":      ("Granito rosso e sabbia", "#4a2c26", "#1f1210", "#2a1915", "#0c0605", "#e3cfa6", "#fff1d2", "#9c4a36"),
}


def defs(p):
    _, sa, sb, bi, bo, fig, rim, _ = p
    return f"""<defs>
  <linearGradient id="stone" x1="0" y1="0" x2="0.3" y2="1">
    <stop offset="0" stop-color="{sa}"/><stop offset="1" stop-color="{sb}"/></linearGradient>
  <radialGradient id="bg" cx="0.5" cy="0.35" r="0.8">
    <stop offset="0" stop-color="{bi}"/><stop offset="1" stop-color="{bo}"/></radialGradient>
  <filter id="grain" x="-5%" y="-5%" width="110%" height="110%">
    <feTurbulence type="fractalNoise" baseFrequency="0.035" numOctaves="2" seed="7" result="warp"/>
    <feDisplacementMap in="SourceGraphic" in2="warp" scale="5" xChannelSelector="R" yChannelSelector="G" result="shape"/>
    <feTurbulence type="fractalNoise" baseFrequency="0.85" numOctaves="4" seed="3" result="noise"/>
    <feDiffuseLighting in="noise" surfaceScale="2.8" lighting-color="#ffffff" result="light">
      <feDistantLight azimuth="225" elevation="58"/></feDiffuseLighting>
    <feComposite in="shape" in2="light" operator="arithmetic" k1="1.45" result="lit"/>
    <feComposite in="lit" in2="shape" operator="in"/>
  </filter>
  <filter id="flatgrain" x="0" y="0" width="100%" height="100%">
    <feTurbulence type="fractalNoise" baseFrequency="0.85" numOctaves="4" seed="3" result="noise"/>
    <feDiffuseLighting in="noise" surfaceScale="2.8" lighting-color="#ffffff" result="light">
      <feDistantLight azimuth="225" elevation="58"/></feDiffuseLighting>
    <feComposite in="SourceGraphic" in2="light" operator="arithmetic" k1="1.45" result="lit"/>
    <feComposite in="lit" in2="SourceGraphic" operator="in"/>
  </filter>
  <filter id="carve" x="-5%" y="-5%" width="110%" height="110%">
    <feTurbulence type="fractalNoise" baseFrequency="0.05" numOctaves="2" seed="11" result="warp"/>
    <feDisplacementMap in="SourceGraphic" in2="warp" scale="1.6" xChannelSelector="R" yChannelSelector="G" result="shape"/>
    <feOffset in="shape" dx="2.2" dy="2.2" result="o1"/>
    <feComposite in="shape" in2="o1" operator="out" result="rimTL"/>
    <feFlood flood-color="#000" flood-opacity="0.85"/><feComposite in2="rimTL" operator="in" result="shadow"/>
    <feOffset in="shape" dx="-1.4" dy="-1.4" result="o2"/>
    <feComposite in="shape" in2="o2" operator="out" result="rimBR"/>
    <feFlood flood-color="{rim}" flood-opacity="0.9"/><feComposite in2="rimBR" operator="in" result="hi"/>
    <feTurbulence type="fractalNoise" baseFrequency="0.9" numOctaves="3" seed="5" result="noise"/>
    <feDiffuseLighting in="noise" surfaceScale="1.2" lighting-color="#ffffff" result="light">
      <feDistantLight azimuth="225" elevation="62"/></feDiffuseLighting>
    <feComposite in="shape" in2="light" operator="arithmetic" k1="1.2" result="lit"/>
    <feComposite in="lit" in2="shape" operator="in" result="body"/>
    <feMerge><feMergeNode in="body"/><feMergeNode in="shadow"/><feMergeNode in="hi"/></feMerge>
  </filter>
  <filter id="drop" x="-20%" y="-20%" width="140%" height="140%">
    <feGaussianBlur in="SourceAlpha" stdDeviation="6"/><feOffset dy="6"/>
    <feComponentTransfer><feFuncA type="linear" slope="0.7"/></feComponentTransfer>
    <feMerge><feMergeNode/><feMergeNode in="SourceGraphic"/></feMerge></filter>
</defs>"""


def bust(p, transform, shape=BUST):
    fig, cut = p[5], p[1]
    return (f'<g transform="{transform}" filter="url(#carve)"><g fill="{fig}">{shape}</g>'
            f'<g fill="{cut}" stroke="{cut}">{CUTS}</g></g>')


def svg(*parts):
    return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256">' + "".join(parts) + "</svg>"


def desktop(p):
    # rounded tile, stele standing on it
    return svg(defs(p), '<rect x="8" y="8" width="240" height="240" rx="54" fill="url(#bg)"/>',
               f'<g filter="url(#drop)" transform="translate(24 20) scale(.82)"><path d="{STELE}" fill="url(#stone)" filter="url(#grain)"/></g>',
               bust(p, "translate(44 41) scale(.66)"))


def android_bg(p):
    return svg(defs(p), '<rect width="256" height="256" fill="url(#stone)" filter="url(#flatgrain)"/>')


def android_fg(p):
    # safe zone = centred circle of 66/108 -> diameter 156 px; head and crown inside it, shoulders run off the bottom
    return svg(defs(p), bust(p, "translate(45 52) scale(.62)", LONG))


def android_full(p):
    return svg(defs(p), '<rect width="256" height="256" fill="url(#stone)" filter="url(#flatgrain)"/>',
               bust(p, "translate(45 52) scale(.62)", LONG))


def mono():
    return svg('<defs><mask id="m"><rect width="256" height="256" fill="#fff"/>'
               f'<g transform="translate(45 52) scale(.62)" fill="#000" stroke="#000">{CUTS}</g></mask></defs>',
               f'<g mask="url(#m)"><g transform="translate(45 52) scale(.62)" fill="#fff">{LONG}</g></g>')


for name, p in PALETTES.items():
    (out / f"{name}-desktop.svg").write_text(desktop(p))
    (out / f"{name}-android-background.svg").write_text(android_bg(p))
    (out / f"{name}-android-foreground.svg").write_text(android_fg(p))
    (out / f"{name}-android.svg").write_text(android_full(p))
(out / "android-monochrome.svg").write_text(mono())
for name, p in PALETTES.items():
    print(name, "|", p[0], "|", " ".join(p[1:6]), p[7])
