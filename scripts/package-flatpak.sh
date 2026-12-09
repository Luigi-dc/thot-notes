#!/usr/bin/env bash
# Build a Flatpak for Thot from a host-prebuilt jlink runtime + JARs.
#
# The Java side (runtime, JARs, JavaFX linux natives) is built on the host with
# the regular Maven/JDK toolchain -- the same way the AppImage is assembled --
# and then staged under build/flatpak/payload/ next to the manifest. The
# Flatpak manifest uses a single "type: dir" source (path: payload) that copies
# that tree into /app; it does NOT download a JDK inside the sandbox.
#
# Requirements on the build machine:
#   - JDK 21 (JAVA_HOME) with jlink
#   - Maven 3.9+
#   - python3 with Pillow (to render the icon set)
#   - flatpak-builder + org.freedesktop.Sdk//26.08 (only for the final build step)
#   - network access on the first run (Maven)
#
# Usage:
#   ./scripts/package-flatpak.sh               # stage + validate + build bundle
#   ./scripts/package-flatpak.sh --stage-only  # only stage + validate
#   ./scripts/package-flatpak.sh --smoke       # also launch the staged payload
#
# Output:
#   build/flatpak/               manifest + staged payload/ source tree
#   dist/Thot-<version>.flatpak  (when flatpak-builder + SDK are available)

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="$(cd "$ROOT" && sed -n 's:.*<version>\(.*\)</version>.*:\1:p' pom.xml | head -1)"
[[ "$VERSION" == *SNAPSHOT ]] && DISPLAY_VERSION="${VERSION%-SNAPSHOT}" || DISPLAY_VERSION="$VERSION"
ARCH="x86_64"
BUILD="$ROOT/build/flatpak"
PAYLOAD="$BUILD/payload"
OUT="$ROOT/dist"
RUNTIME_VERSION="26.08"

: "${JAVA_HOME:?Set JAVA_HOME to a JDK 21 installation}"
MVN="${MVN:-mvn}"

STAGE_ONLY=0
SMOKE=0
for arg in "$@"; do
  case "$arg" in
    --stage-only) STAGE_ONLY=1 ;;
    --smoke) SMOKE=1 ;;
    --help|-h) sed -n '2,32p' "$0"; exit 0 ;;
    *) echo "Unknown option: $arg" >&2; exit 2 ;;
  esac
done

command -v "$MVN" >/dev/null || { echo "Maven not found (set MVN=/path/to/mvn)" >&2; exit 1; }
command -v python3 >/dev/null || { echo "python3 is required for the icon set" >&2; exit 1; }

echo "==> Building Thot $VERSION"
(cd "$ROOT" && "$MVN" -q -DskipTests install)

echo "==> Resolving runtime classpath"
CP_FILE="$ROOT/build/flatpak-classpath.txt"
mkdir -p "$ROOT/build"
(cd "$ROOT" && "$MVN" -q dependency:build-classpath -pl thot-desktop \
  -Dmdep.outputFile="$CP_FILE" -DincludeScope=runtime)

echo "==> Linking Java 21 runtime (jlink)"
# Unmount any rofiles-fuse mounts left by a previous interrupted flatpak-builder
# run, otherwise rm -rf below fails with "device or resource busy".
if [ -d "$BUILD/.flatpak-builder/rofiles" ]; then
  for m in "$BUILD"/.flatpak-builder/rofiles/*; do
    [ -e "$m" ] || continue
    fusermount3 -u "$m" 2>/dev/null || fusermount -u "$m" 2>/dev/null || true
  done
fi
rm -rf "$BUILD"
mkdir -p "$PAYLOAD/lib" "$PAYLOAD/javafx" "$PAYLOAD/icons"
"$JAVA_HOME/bin/jlink" --output "$PAYLOAD/runtime" \
  --add-modules java.se,jdk.unsupported,jdk.crypto.ec,jdk.localedata \
  --include-locales=en,it --compress zip-6 --no-header-files --no-man-pages

echo "==> Copying application and dependency JARs"
cp "$ROOT/thot-core/target/thot-core-$VERSION.jar"           "$PAYLOAD/lib/"
cp "$ROOT/thot-platform/target/thot-platform-$VERSION.jar"   "$PAYLOAD/lib/"
cp "$ROOT/thot-ui/target/thot-ui-$VERSION.jar"               "$PAYLOAD/lib/"
cp "$ROOT/thot-desktop/target/thot-desktop-$VERSION.jar"     "$PAYLOAD/lib/"

# Note: `|| [ -n "$jar" ]` is required so the last entry is processed even
# when the classpath file has no trailing newline (a classic `while read` gotcha).
while IFS= read -r jar || [ -n "$jar" ]; do
  [ -f "$jar" ] || continue
  base="$(basename "$jar")"
  case "$base" in
    javafx-*-linux.jar) cp "$jar" "$PAYLOAD/javafx/" ;;
    javafx-*.jar)       ;; # empty non-platform artifacts
    thot-*.jar)         ;; # already copied from target/
    *)                  cp "$jar" "$PAYLOAD/lib/" ;;
  esac
done < <(tr ':' '\n' < "$CP_FILE")

# sqlite-jdbc logs through SLF4J; ship a no-op binder to keep stderr clean.
SLF4J_NOP="$HOME/.m2/repository/org/slf4j/slf4j-nop/1.7.36/slf4j-nop-1.7.36.jar"
if [ ! -f "$SLF4J_NOP" ]; then
  (cd "$ROOT" && "$MVN" -q dependency:get -Dartifact=org.slf4j:slf4j-nop:1.7.36)
fi
cp "$SLF4J_NOP" "$PAYLOAD/lib/"

echo "==> Rendering app icon from logo (app.thot.notes)"
python3 - "$PAYLOAD/icons" "$ROOT/assets/thot-logo.png" << 'PY'
import sys, os
from PIL import Image

out, logo_path = sys.argv[1], sys.argv[2]
src = Image.open(logo_path).convert('RGBA')
# The logo is already rounded, with transparent corners.
def logo_icon(size):
    return src.resize((size, size), Image.LANCZOS)

for s in (64, 128, 256, 512):
    d = f"{out}/{s}x{s}"
    os.makedirs(d, exist_ok=True)
    logo_icon(s).save(f"{d}/app.thot.notes.png")
PY

echo "==> Writing Flatpak launcher (thot.sh)"
cat > "$PAYLOAD/thot.sh" << 'EOF'
#!/bin/bash
# Thot Flatpak launcher. The jlink runtime and JARs live in /app/lib/thot.
# THOT_HOME overrides the root so the same payload can run from the staging dir.
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="${THOT_HOME:-$(cd "$HERE/../lib/thot" && pwd)}"
JAVA="$ROOT/runtime/bin/java"
if [ ! -x "$JAVA" ]; then JAVA="$(command -v java || true)"; fi
if [ -z "$JAVA" ]; then
  echo "Thot: Java 21 runtime not found." >&2
  exit 1
fi
exec "$JAVA" \
  --module-path "$ROOT/javafx" \
  --add-modules javafx.controls \
  -cp "$ROOT/lib/*" \
  -Dprism.lcdtext=false \
  -Dfile.encoding=UTF-8 \
  ${THOT_JAVA_OPTS:-} \
  app.thot.desktop.DesktopLauncher "$@"
EOF
chmod +x "$PAYLOAD/thot.sh"

echo "==> Copying Flatpak metadata"
cp "$ROOT/flatpak/app.thot.notes.yml"          "$BUILD/app.thot.notes.yml"
cp "$ROOT/flatpak/app.thot.notes.desktop"      "$PAYLOAD/app.thot.notes.desktop"
cp "$ROOT/flatpak/app.thot.notes.metainfo.xml" "$PAYLOAD/app.thot.notes.metainfo.xml"

echo "==> Validating manifest, desktop entry and metainfo"
if python3 -c "import yaml" >/dev/null 2>&1; then
  python3 -c "import yaml; yaml.safe_load(open('$BUILD/app.thot.notes.yml')); print('  manifest YAML: OK')"
else
  echo "  (PyYAML not installed; skipped YAML syntax check)"
fi
if command -v desktop-file-validate >/dev/null 2>&1; then
  desktop-file-validate "$PAYLOAD/app.thot.notes.desktop" \
    && echo "  desktop entry: OK" || echo "  desktop entry: see warnings above"
fi
if command -v appstreamcli >/dev/null 2>&1; then
  appstreamcli validate --no-net "$PAYLOAD/app.thot.notes.metainfo.xml" \
    && echo "  metainfo: OK" || echo "  metainfo: see warnings above"
fi

if [ "$SMOKE" = "1" ]; then
  echo "==> Smoke test: launch the staged payload for a few seconds"
  LOG="$BUILD/smoke-stderr.log"
  : > "$LOG"
  THOT_JAVA_OPTS="-Dthot.data.dir=$BUILD/smoke-data" \
    THOT_HOME="$PAYLOAD" timeout 15 "$PAYLOAD/thot.sh" 2>>"$LOG" || true
  if [ -s "$LOG" ]; then
    echo "  staged app wrote to stderr:" >&2
    cat "$LOG" >&2
  else
    echo "  staged app launched with empty stderr."
  fi
fi

if [ "$STAGE_ONLY" = "1" ]; then
  echo
  echo "Staged only (--stage-only). Staged tree ready in: $BUILD"
  echo "To finish the build (needs flatpak-builder + org.freedesktop.Sdk//$RUNTIME_VERSION):"
  echo "  flatpak install --user flathub org.freedesktop.Platform//$RUNTIME_VERSION org.freedesktop.Sdk//$RUNTIME_VERSION"
  echo "  cd $BUILD && flatpak-builder --force-clean --user build-dir app.thot.notes.yml"
  exit 0
fi

if ! command -v flatpak-builder >/dev/null 2>&1; then
  echo
  echo "flatpak-builder not found. Staged tree is in: $BUILD"
  echo "Install flatpak-builder, e.g.:"
  echo "  Fedora:            sudo dnf install flatpak-builder"
  echo "  Fedora Silverblue: sudo rpm-ostree install flatpak-builder   # poi riavvia"
  echo "  Debian/Ubuntu:     sudo apt install flatpak-builder"
  echo "Then run:"
  echo "  cd $BUILD && flatpak-builder --force-clean --user build-dir app.thot.notes.yml"
  exit 0
fi

if ! flatpak info "org.freedesktop.Sdk//$RUNTIME_VERSION" >/dev/null 2>&1; then
  echo
  echo "org.freedesktop.Sdk//$RUNTIME_VERSION is not installed. Install it, then re-run:"
  echo "  flatpak install --user flathub org.freedesktop.Platform//$RUNTIME_VERSION org.freedesktop.Sdk//$RUNTIME_VERSION"
  echo "Staged tree is in: $BUILD"
  exit 0
fi

echo "==> Building Flatpak with flatpak-builder"
# FLATPAK_BUILDER_OPTS is an optional space-separated list of extra flags.
# Split it into words so that, when unset, it produces no argument at all
# (a quoted empty expansion would shift the positional DIRECTORY/MANIFEST).
read -r -a BUILDER_OPTS <<< "${FLATPAK_BUILDER_OPTS:-}"
# --disable-rofiles-fuse avoids a FUSE permission failure during cleanup on
# systems where fusermount3 is restricted; rofiles-fuse is only a cache
# optimization (hardlink checkouts), not required for the build.
( cd "$BUILD" && flatpak-builder --force-clean --user --disable-rofiles-fuse "${BUILDER_OPTS[@]}" build-dir app.thot.notes.yml )

echo "==> Bundling"
mkdir -p "$OUT"
flatpak build-export "$BUILD/repo" "$BUILD/build-dir"
# The runtime comes from Flathub: without this a system that does not have it configured
# refuses the bundle, whatever its desktop.
flatpak build-bundle --runtime-repo=https://dl.flathub.org/repo/flathub.flatpakrepo \
  "$BUILD/repo" "$OUT/Thot-$DISPLAY_VERSION.flatpak" app.thot.notes
echo
echo "Built: $OUT/Thot-$DISPLAY_VERSION.flatpak"
