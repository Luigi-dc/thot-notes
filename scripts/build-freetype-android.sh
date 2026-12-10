#!/usr/bin/env bash
# Rebuilds libfreetype.so for arm64 Android with 16 KB pages.
#
# GluonFX ships a libfreetype.so built with NDK r20: its LOAD segments are
# 64 KB aligned but its RELRO end is not, and Play flags it ("may crash on
# 16 KB devices"). Same FreeType version (2.10.0), same exports, linked with
# max- and common-page-size 16384 (what NDK r28 does by default).
# The result is committed at thot-mobile/src/android/lib/arm64-v8a/ and
# package-android.sh puts it in place of Gluon's copy.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NDK="${ANDROID_NDK:-$HOME/android-sdk/ndk/25.2.9519653}"
CC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android21-clang"
URL="https://download.savannah.gnu.org/releases/freetype/freetype-2.10.0.tar.gz"
SHA256="955e17244e9b38adb0c98df66abb50467312e6bb70eac07e49ce6bd1a20e809a"
OUT="$ROOT/thot-mobile/src/android/lib/arm64-v8a/libfreetype.so"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
curl -sSLf -o "$WORK/ft.tar.gz" "$URL"
echo "$SHA256  $WORK/ft.tar.gz" | sha256sum -c -
tar xzf "$WORK/ft.tar.gz" -C "$WORK"
cd "$WORK/freetype-2.10.0"

# No external libraries: the lib needs only libc and libdl, like Gluon's.
sed -i 's|^#define FT_CONFIG_OPTION_USE_BZIP2|/* no bzip2 */|' include/freetype/config/ftoption.h

mkdir -p "$(dirname "$OUT")"
"$CC" -shared -fPIC -O2 -s -DFT2_BUILD_LIBRARY -Iinclude \
    -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 \
    -Wl,-soname,libfreetype.so -o "$OUT" \
    src/base/{ftsystem,ftinit,ftdebug,ftbase,ftbbox,ftglyph,ftbdf,ftbitmap,ftcid,ftfstype,ftgasp,ftgxval,ftmm,ftotval,ftpatent,ftpfr,ftstroke,ftsynth,fttype1,ftwinfnt}.c \
    src/bdf/bdf.c src/cff/cff.c src/cid/type1cid.c src/pcf/pcf.c src/pfr/pfr.c \
    src/sfnt/sfnt.c src/truetype/truetype.c src/type1/type1.c src/type42/type42.c \
    src/winfonts/winfnt.c src/raster/raster.c src/smooth/smooth.c src/autofit/autofit.c \
    src/cache/ftcache.c src/gzip/ftgzip.c src/lzw/ftlzw.c src/bzip2/ftbzip2.c \
    src/gxvalid/gxvalid.c src/otvalid/otvalid.c src/psaux/psaux.c \
    src/pshinter/pshinter.c src/psnames/psnames.c -ldl 2> "$WORK/cc.log" \
  || { cat "$WORK/cc.log" >&2; exit 1; }

readelf -lW "$OUT" | awk '/GNU_RELRO/ { end = strtonum($3) + strtonum($6)
    if (end % 16384) { print "ERROR: RELRO end not 16 KB aligned" > "/dev/stderr"; exit 1 } }'
echo "Built $OUT"
