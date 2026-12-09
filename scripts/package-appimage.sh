#!/usr/bin/env bash
# Build a self-contained Linux x86_64 AppImage for Thot.
#
# Requirements on the build machine:
#   - JDK 21 (JAVA_HOME) with jlink, included in the JDK
#   - Maven 3.9+
#   - python3 with Pillow (only to render the icon set)
#   - appimagetool (downloaded automatically into .tools/ if missing)
#   - network access on the first run (Maven + appimagetool)
#
# Output:
#   dist/Thot-<version>-x86_64.AppImage
#   dist/SHA256SUMS.txt
#
# The AppImage bundles a jlinked Java 21 runtime, every runtime JAR and the
# JavaFX linux natives, so the target machine needs no Java installed.

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="$(cd "$ROOT" && sed -n 's:.*<version>\(.*\)</version>.*:\1:p' pom.xml | head -1)"
[[ "$VERSION" == *SNAPSHOT ]] && DISPLAY_VERSION="${VERSION%-SNAPSHOT}" || DISPLAY_VERSION="$VERSION"
ARCH="x86_64"
BUILD="$ROOT/build/appimage"
APPDIR="$BUILD/Thot.AppDir"
TOOLS="$ROOT/.tools"
OUT="$ROOT/dist"

: "${JAVA_HOME:?Set JAVA_HOME to a JDK 21 installation}"
MVN="${MVN:-mvn}"

command -v "$MVN" >/dev/null || { echo "Maven not found (set MVN=/path/to/mvn)" >&2; exit 1; }
command -v python3 >/dev/null || { echo "python3 is required for the icon set" >&2; exit 1; }

echo "==> Building Thot $VERSION"
(cd "$ROOT" && "$MVN" -q -DskipTests install)

echo "==> Resolving runtime classpath"
CP_FILE="$BUILD/classpath.txt"
mkdir -p "$BUILD"
(cd "$ROOT" && "$MVN" -q dependency:build-classpath -pl thot-desktop \
  -Dmdep.outputFile="$CP_FILE" -DincludeScope=runtime)

echo "==> Linking Java 21 runtime (jlink)"
rm -rf "$BUILD/jre" "$APPDIR"
"$JAVA_HOME/bin/jlink" --output "$BUILD/jre" \
  --add-modules java.se,jdk.unsupported,jdk.crypto.ec,jdk.localedata \
  --include-locales=en,it --compress zip-6 --no-header-files --no-man-pages

mkdir -p "$APPDIR/usr/bin" "$APPDIR/usr/lib/thot/lib" "$APPDIR/usr/lib/thot/javafx" \
         "$APPDIR/usr/share/applications" "$APPDIR/usr/share/doc/thot"

echo "==> Copying application and dependency JARs"
cp "$ROOT/thot-core/target/thot-core-$VERSION.jar"           "$APPDIR/usr/lib/thot/lib/"
cp "$ROOT/thot-platform/target/thot-platform-$VERSION.jar"   "$APPDIR/usr/lib/thot/lib/"
cp "$ROOT/thot-ui/target/thot-ui-$VERSION.jar"               "$APPDIR/usr/lib/thot/lib/"
cp "$ROOT/thot-desktop/target/thot-desktop-$VERSION.jar"     "$APPDIR/usr/lib/thot/lib/"

# Note: `|| [ -n "$jar" ]` is required so the last entry is processed even
# when the classpath file has no trailing newline (a classic `while read` gotcha).
while IFS= read -r jar || [ -n "$jar" ]; do
  [ -f "$jar" ] || continue
  base="$(basename "$jar")"
  case "$base" in
    javafx-*-linux.jar) cp "$jar" "$APPDIR/usr/lib/thot/javafx/" ;;
    javafx-*.jar)       ;; # empty non-platform artifacts
    thot-*.jar)         ;; # already copied from target/
    *)                  cp "$jar" "$APPDIR/usr/lib/thot/lib/" ;;
  esac
done < <(tr ':' '\n' < "$CP_FILE")

# sqlite-jdbc logs through SLF4J; ship a no-op binder to keep stderr clean.
SLF4J_NOP="$HOME/.m2/repository/org/slf4j/slf4j-nop/1.7.36/slf4j-nop-1.7.36.jar"
if [ ! -f "$SLF4J_NOP" ]; then
  (cd "$ROOT" && "$MVN" -q dependency:get -Dartifact=org.slf4j:slf4j-nop:1.7.36)
fi
cp "$SLF4J_NOP" "$APPDIR/usr/lib/thot/lib/"

cp -a "$BUILD/jre" "$APPDIR/usr/lib/thot/runtime"

echo "==> Rendering app icon (from logo)"
python3 - "$APPDIR" "$ROOT/assets/thot-logo.png" "$ROOT/assets/thot-logo-small.png" << 'PY'
import sys, os
from PIL import Image

appdir, logo_path, small_path = sys.argv[1], sys.argv[2], sys.argv[3]
src = Image.open(logo_path).convert('RGBA')
small = Image.open(small_path).convert('RGBA')
# The logo is already rounded, with transparent corners.
def logo_icon(size):
    # Up to 48 px the whole stele is unreadable: use the small cut.
    return (small if size <= 48 else src).resize((size, size), Image.LANCZOS)

for s in (16, 32, 48, 64, 128, 256, 512):
    d = f"{appdir}/usr/share/icons/hicolor/{s}x{s}/apps"
    os.makedirs(d, exist_ok=True)
    logo_icon(s).save(f"{d}/thot.png")
logo_icon(256).save(f"{appdir}/thot.png")
PY

echo "==> Writing launcher and desktop entry"
cat > "$APPDIR/usr/bin/thot" << 'EOF'
#!/bin/bash
SELF="$(readlink -f "${BASH_SOURCE[0]}")"
APPDIR="${APPDIR:-$(cd "$(dirname "$SELF")/../.." && pwd)}"
JAVA="$APPDIR/usr/lib/thot/runtime/bin/java"
if [ ! -x "$JAVA" ]; then JAVA="$(command -v java || true)"; fi
if [ -z "$JAVA" ]; then
  echo "Thot: Java 21 runtime not found." >&2
  exit 1
fi
exec "$JAVA" \
  --module-path "$APPDIR/usr/lib/thot/javafx" \
  --add-modules javafx.controls \
  -cp "$APPDIR/usr/lib/thot/lib/*" \
  -Dprism.lcdtext=false \
  -Dfile.encoding=UTF-8 \
  ${THOT_JAVA_OPTS:-} \
  app.thot.desktop.DesktopLauncher "$@"
EOF
chmod +x "$APPDIR/usr/bin/thot"

cat > "$APPDIR/AppRun" << 'EOF'
#!/bin/bash
HERE="${APPDIR:-$(dirname "$(readlink -f "$0")")}"
export APPDIR="$HERE"
exec "$HERE/usr/bin/thot" "$@"
EOF
chmod +x "$APPDIR/AppRun"

cat > "$APPDIR/thot.desktop" << 'EOF'
[Desktop Entry]
Type=Application
Name=Thot
GenericName=Markdown Knowledge Base
Comment=Local-first Markdown notes, tasks and wikilinks
Exec=thot %U
Icon=thot
Terminal=false
Categories=Office;Utility;
Keywords=markdown;notes;wiki;tasks;knowledge;
StartupWMClass=app.thot.desktop.DesktopLauncher
EOF
cp "$APPDIR/thot.desktop" "$APPDIR/usr/share/applications/thot.desktop"

cat > "$APPDIR/usr/share/doc/thot/README.txt" << 'EOF'
Thot — local-first Markdown knowledge base

Data lives in $XDG_CONFIG_HOME/thot (default ~/.config/thot).
Extra JVM flags: THOT_JAVA_OPTS="-Dthot.data.dir=/path" ./Thot-*.AppImage
EOF

echo "==> Fetching appimagetool"
APPIMAGETOOL="$TOOLS/appimagetool"
if [ ! -x "$APPIMAGETOOL" ]; then
  mkdir -p "$TOOLS"
  curl -fsSL "https://github.com/AppImage/appimagetool/releases/latest/download/appimagetool-$ARCH.AppImage" \
    -o "$APPIMAGETOOL"
  chmod +x "$APPIMAGETOOL"
fi

echo "==> Packaging AppImage"
mkdir -p "$OUT"
rm -f "$OUT/Thot-$DISPLAY_VERSION-$ARCH.AppImage"
ARCH="$ARCH" "$APPIMAGETOOL" "$APPDIR" "$OUT/Thot-$DISPLAY_VERSION-$ARCH.AppImage"

echo "==> Guide and checksums"
cp "$ROOT/docs/ESEGUIBILI.txt" "$OUT/LEGGIMI-ESEGUIBILI.txt"
(cd "$OUT" && sha256sum "Thot-$DISPLAY_VERSION-$ARCH.AppImage" \
  "LEGGIMI-ESEGUIBILI.txt" > SHA256SUMS.txt)

echo
echo "Built: $OUT/Thot-$DISPLAY_VERSION-$ARCH.AppImage"
cat "$OUT/SHA256SUMS.txt"
