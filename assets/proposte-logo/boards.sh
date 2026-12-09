#!/bin/bash
# Build moodboard.png and proposta.png from out/*.png. Run from v6/.
set -e
cd "$(dirname "$0")/out"
SERIF=Noto-Serif; SANS=Liberation-Sans; BG='#0d0c0b'; INK='#e9e1d0'; MUTED='#9a9284'

# ---------- mood board ----------
col() { # name title stone stone2 figure accent words
  local n=$1 t=$2 s1=$3 s2=$4 f=$5 a=$6 w=$7
  magick $n-desktop.png -resize 380x380 /tmp/_ico.png 2>/dev/null || true
  magick -size 420x760 xc:"$BG" \
    \( $n-desktop.png -resize 380x380 \) -geometry +20+20 -composite \
    -font $SERIF -pointsize 30 -fill "$INK" -annotate +22+450 "$t" \
    -font $SANS -pointsize 17 -fill "$MUTED" -annotate +22+482 "$w" \
    -fill "$s1" -draw "roundrectangle 22,520 112,610 10,10" \
    -fill "$s2" -draw "roundrectangle 122,520 212,610 10,10" \
    -fill "$f"  -draw "roundrectangle 222,520 312,610 10,10" \
    -fill "$a"  -draw "roundrectangle 322,520 398,610 10,10" \
    -font $SANS -pointsize 14 -fill "$MUTED" \
    -annotate +22+632 "$s1" -annotate +122+632 "$s2" -annotate +222+632 "$f" -annotate +322+632 "$a" \
    -annotate +22+652 "pietra" -annotate +122+652 "ombra" -annotate +222+652 "incisione" -annotate +322+652 "accento" \
    col-$n.png
}
col lapislazzuli "Lapislazzuli e oro" "#2a3a5c" "#121a2b" "#d4ad5c" "#3a5f9e" "notte, regalità, il cielo di Thot"
col basalto      "Basalto e oro"      "#3a3631" "#1c1a17" "#c9a253" "#7a6a4f" "tomba, archivio, inchiostro"
col faience      "Ardesia e faience"  "#2b3433" "#141a1a" "#4fb3a3" "#2f7f75" "amuleti, Nilo, freschezza"
col granito      "Granito e sabbia"   "#4a2c26" "#1f1210" "#e3cfa6" "#9c4a36" "Assuan, papiro, calore"

magick -size 1720x120 xc:"$BG" -font $SERIF -pointsize 46 -fill "$INK" -annotate +40+72 "Thot — mood board" \
  -font $SANS -pointsize 19 -fill "$MUTED" -annotate +40+104 "Pietra scura, incisione a rilievo incavato, un solo metallo o smalto. Quattro materiali egizi, stesso segno." \
  head.png
magick col-lapislazzuli.png col-basalto.png col-faience.png col-granito.png -background "$BG" +smush 0 row.png
magick -size 1720x70 xc:"$BG" -font $SANS -pointsize 18 -fill '#d4ad5c' \
  -annotate +40+40 "Consigliata: Lapislazzuli e oro — il blu è la pietra più preziosa dell'Egitto, distingue l'icona tra le app di note (bianche, gialle, viola)." foot.png
magick head.png row.png foot.png -background "$BG" -append -bordercolor "$BG" -border 20 ../moodboard.png

# ---------- proposal: desktop + android (recommended palette) ----------
P=${1:-lapislazzuli}
# desktop sizes on a dark and a light dock
sizes() { local bg=$1 o=$2; local args=(); local x=30
  for s in 256 128 64 48 32 16; do args+=( \( $P-desktop.png -resize ${s}x${s} \) -geometry +$x+$((150-s/2)) -composite ); x=$((x+s+40)); done
  magick -size 900x300 xc:"$bg" "${args[@]}" $o; }
sizes '#1e1e22' dk.png; sizes '#e8e6e1' lt.png
magick -size 900x60 xc:"$BG" -font $SERIF -pointsize 30 -fill "$INK" -annotate +30+42 "Desktop — stele su tile" t1.png
magick t1.png dk.png lt.png -background "$BG" -append desk.png

# android masks on a wallpaper
mask() { local shape=$1 o=$2; magick -size 512x512 xc:black -fill white -draw "$shape" m.png
  magick \( $P-android.png -gravity center -crop 341x341+0+0 +repage -resize 512x512 \) m.png -alpha off -compose CopyOpacity -composite -resize 170x170 $o; }
mask "circle 256,256 256,0" a1.png
mask "roundrectangle 0,0 511,511 150,150" a2.png
mask "roundrectangle 0,0 511,511 60,60" a3.png
magick -size 512x512 xc:black -fill white -draw "circle 256,256 256,0" -draw "rectangle 256,256 511,511" m.png
magick \( $P-android.png -gravity center -crop 341x341+0+0 +repage -resize 512x512 \) m.png -alpha off -compose CopyOpacity -composite -resize 170x170 a4.png
# themed monochrome (Android 13+): tinted glyph on a tonal disc
magick -size 512x512 xc:none -fill '#d9e2f2' -draw "circle 256,256 256,0" \( android-monochrome.png -gravity center -crop 341x341+0+0 +repage -resize 512x512 -fill '#22314d' -colorize 100 \) -composite -resize 170x170 a5.png
magick -size 900x340 gradient:'#24304a'-'#0b0f18' \
  a1.png -geometry +40+60 -composite a2.png -geometry +250+60 -composite a3.png -geometry +460+60 -composite \
  a4.png -geometry +670+60 -composite \
  -font $SANS -pointsize 16 -fill '#c9d1e0' -annotate +100+262 "cerchio" -annotate +300+262 "squircle" \
  -annotate +505+262 "quadrato" -annotate +725+262 "goccia" wall.png
magick -size 900x260 gradient:'#24304a'-'#0b0f18' a5.png -geometry +40+40 -composite \
  \( $P-android-foreground.png -resize 170x170 -background '#3c4a66' -alpha remove \) -geometry +260+40 -composite \
  \( $P-android-background.png -resize 170x170 \) -geometry +460+40 -composite \
  -font $SANS -pointsize 16 -fill '#c9d1e0' -annotate +60+240 "icona a tema" -annotate +270+240 "livello primo piano" -annotate +480+240 "livello sfondo" wall2.png
magick -size 900x60 xc:"$BG" -font $SERIF -pointsize 30 -fill "$INK" -annotate +30+42 "Android — icona adattiva" t2.png
magick t2.png wall.png wall2.png -background "$BG" -append andr.png
magick \( $P-desktop.png -resize 620x620 -background "$BG" -gravity center -extent 660x1260 \) \
  \( desk.png andr.png -background "$BG" -append \) -background "$BG" +append -bordercolor "$BG" -border 20 ../proposta-$P.png
rm -f m.png t1.png t2.png dk.png lt.png a?.png wall*.png desk.png andr.png head.png row.png foot.png col-*.png
