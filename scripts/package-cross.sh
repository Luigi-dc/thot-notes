#!/usr/bin/env bash
# Builds Thot for Windows and macOS from Linux, with no Windows or Mac machine:
#   dist/Thot-<version>-Setup.exe               Windows x64 installer (per user)
#   dist/Thot-<version>-windows-x64.zip         Windows x64, portable
#   dist/Thot-<version>-mac-apple-silicon.zip   macOS arm64
#   dist/Thot-<version>-mac-intel.zip           macOS x86_64
#
# jpackage only makes packages for the system it runs on, so these are assembled by hand:
# jlink can build a runtime for another system from that system's JDK, and JavaFX and the
# JARs are the same on all of them apart from JavaFX's natives.
#
# None is signed with a paid certificate: Windows SmartScreen and macOS Gatekeeper warn on
# the first start. The Mac apps carry the ad-hoc signature Apple Silicon requires to run.
#
# Requires: JDK 21 (JAVA_HOME), maven, python3 with Pillow, curl, podman. The compilers run
# in a container (thot-cross), which this script creates; the downloads are cached in
# CROSS_CACHE. Pass "windows" or "mac" to build only one.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TARGETS="${1:-windows mac}"
CACHE="${CROSS_CACHE:-/var/tmp/thot-cross/cache}"
BUILD="$ROOT/build/cross"
OUT="$ROOT/dist"
CONTAINER=thot-cross
RCODESIGN_VERSION=0.29.0
JAVAFX_VERSION=21.0.2
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 21 installation}"
MVN="${MVN:-mvn}"
VERSION="$(cd "$ROOT" && "$MVN" -q help:evaluate -Dexpression=project.version -DforceStdout)"
DISPLAY_VERSION="${VERSION%-SNAPSHOT}"
mkdir -p "$CACHE" "$OUT"

tool() { podman exec -w /src "$CONTAINER" "$@"; }

ensure_container() {
  if ! podman container exists "$CONTAINER"; then
    podman run -d --name "$CONTAINER" --userns=keep-id:uid=0,gid=0 --security-opt label=disable \
      -v "$ROOT:/src" registry.fedoraproject.org/fedora-toolbox:44 sleep infinity >/dev/null
  fi
  podman start "$CONTAINER" >/dev/null
  tool sh -c 'command -v makensis x86_64-w64-mingw32-gcc zig >/dev/null' || \
    tool dnf -y -q install --setopt=install_weak_deps=False mingw64-gcc mingw64-binutils mingw32-nsis zig
}

# jdk OS ARCH: echoes the folder of that system's JDK, downloading it once.
jdk() {
  local os="$1" arch="$2"
  local folder="$CACHE/jdk-$os-$arch"
  if [ ! -d "$folder/jmods" ]; then
    echo "==> Downloading JDK 21 for $os $arch" >&2
    local meta file home
    meta="$(curl -fsSL "https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=$arch&image_type=jdk&os=$os&vendor=eclipse")"
    read -r url sum name < <(python3 -c 'import json,sys
b=json.loads(sys.argv[1])[0]["binary"]["package"]; print(b["link"],b["checksum"],b["name"])' "$meta")
    file="$CACHE/$name"
    [ -f "$file" ] || curl -fL --retry 3 -o "$file" "$url" >&2
    echo "$sum  $file" | sha256sum -c --quiet - >&2
    rm -rf "$folder" "$folder.tmp"; mkdir -p "$folder.tmp"
    case "$name" in
      *.zip) python3 -c 'import sys,zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])' "$file" "$folder.tmp" ;;
      *)     tar -xzf "$file" -C "$folder.tmp" ;;
    esac
    home="$(dirname "$(find "$folder.tmp" -type d -name jmods | head -1)")"
    mv "$home" "$folder"
    rm -rf "$folder.tmp"
  fi
  echo "$folder"
}

# link_runtime OS ARCH TARGET: a Java runtime for that system. With a plain JDK's jlink:
# GraalVM's writes an option into the runtime that turns on a compiler only GraalVM has,
# and such a runtime exits at once with "Cannot use JVMCI compiler".
link_runtime() {
  local mods host
  mods="$(jdk "$1" "$2")/jmods"
  host="$(jdk linux x64)"
  "$host/bin/jlink" --module-path "$mods" --output "$3" \
    --add-modules java.se,jdk.unsupported,jdk.crypto.ec,jdk.localedata \
    --include-locales=en,it --compress zip-6 --no-header-files --no-man-pages
}

# copy_javafx CLASSIFIER TARGET: JavaFX with the natives of that system.
copy_javafx() {
  mkdir -p "$2"
  local module jar
  for module in base controls graphics; do
    jar="$CACHE/javafx-$module-$JAVAFX_VERSION-$1.jar"
    [ -f "$jar" ] || curl -fsSL --retry 3 -o "$jar" \
      "https://repo1.maven.org/maven2/org/openjfx/javafx-$module/$JAVAFX_VERSION/javafx-$module-$JAVAFX_VERSION-$1.jar"
    cp "$jar" "$2/"
  done
}

# The application's JARs, the same everywhere; sqlite-jdbc holds the natives of all systems.
stage_jars() {
  echo "==> Building the application"
  (cd "$ROOT" && "$MVN" -q -DskipTests install)
  local classpath="$ROOT/build/cross-classpath.txt" jar
  mkdir -p "$ROOT/build"
  (cd "$ROOT" && "$MVN" -q dependency:build-classpath -pl thot-desktop \
    -Dmdep.outputFile="$classpath" -DincludeScope=runtime)
  rm -rf "$BUILD"
  mkdir -p "$BUILD/lib"
  for module in core platform ui desktop; do
    cp "$ROOT/thot-$module/target/thot-$module-$VERSION.jar" "$BUILD/lib/"
  done
  while IFS= read -r jar || [ -n "$jar" ]; do
    [ -f "$jar" ] || continue
    case "$(basename "$jar")" in
      javafx-*|thot-*) ;;
      *) cp "$jar" "$BUILD/lib/" ;;
    esac
  done < <(tr ':' '\n' < "$classpath")
  local nop="$HOME/.m2/repository/org/slf4j/slf4j-nop/1.7.36/slf4j-nop-1.7.36.jar"
  [ -f "$nop" ] || (cd "$ROOT" && "$MVN" -q dependency:get -Dartifact=org.slf4j:slf4j-nop:1.7.36)
  cp "$nop" "$BUILD/lib/"
}

# make_zip FOLDER_PARENT NAME OUTPUT: keeps the modes and symlinks a Mac needs.
make_zip() {
  python3 - "$1" "$2" "$3" <<'PY'
import os, stat, sys, zipfile
parent, name, output = sys.argv[1:]
with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for folder, dirs, files in os.walk(os.path.join(parent, name)):
        for entry in sorted(dirs + files):
            path = os.path.join(folder, entry)
            arc = os.path.relpath(path, parent)
            info = zipfile.ZipInfo(arc + ("/" if os.path.isdir(path) and not os.path.islink(path) else ""))
            info.date_time = (2026, 1, 1, 0, 0, 0)
            mode = os.lstat(path).st_mode
            info.external_attr = (mode & 0xFFFF) << 16
            info.compress_type = zipfile.ZIP_DEFLATED
            if os.path.islink(path):
                z.writestr(info, os.readlink(path))
            elif os.path.isdir(path):
                z.writestr(info, b"")
            else:
                with open(path, "rb") as f:
                    z.writestr(info, f.read())
PY
}

build_windows() {
  echo "==> Windows x64"
  local app="$BUILD/windows/Thot"
  mkdir -p "$app"
  link_runtime windows x64 "$app/runtime"
  copy_javafx win "$app/javafx"
  cp -r "$BUILD/lib" "$app/lib"
  python3 -c 'import io, struct, sys; from PIL import Image
whole = Image.open(sys.argv[1]).convert("RGBA")
small = Image.open(sys.argv[2]).convert("RGBA")
# Up to 48 px the small cut, 64 and up the whole stele. Pillow resizes every frame
# from one image, so the ICO is written by hand: each frame a PNG.
sizes = (16, 24, 32, 48, 64, 128, 256)
blobs = []
for s in sizes:
    buf = io.BytesIO()
    (small if s <= 48 else whole).resize((s, s), Image.LANCZOS).save(buf, "PNG")
    blobs.append(buf.getvalue())
offset = 6 + 16 * len(sizes)
ico = struct.pack("<HHH", 0, 1, len(sizes))
for s, blob in zip(sizes, blobs):
    ico += struct.pack("<BBBBHHII", s % 256, s % 256, 0, 0, 1, 32, len(blob), offset)
    offset += len(blob)
open(sys.argv[3], "wb").write(ico + b"".join(blobs))' \
    "$ROOT/assets/thot-logo.png" "$ROOT/assets/thot-logo-small.png" "$app/thot.ico"
  cat > "$BUILD/windows/thot.rc" <<RC
1 ICON "Thot/thot.ico"
1 VERSIONINFO
BEGIN
  BLOCK "StringFileInfo"
  BEGIN
    BLOCK "040904B0"
    BEGIN
      VALUE "ProductName", "Thot"
      VALUE "FileDescription", "Thot"
      VALUE "ProductVersion", "$DISPLAY_VERSION"
    END
  END
END
RC
  tool sh -c "cd build/cross/windows && x86_64-w64-mingw32-windres thot.rc -O coff -o thot.res && \
    x86_64-w64-mingw32-gcc -O2 -municode -mwindows -o Thot/Thot.exe /src/scripts/cross/thot-launcher-windows.c thot.res -lshlwapi -s"
  make_zip "$BUILD/windows" Thot "$OUT/Thot-$DISPLAY_VERSION-windows-x64.zip"
  tool makensis -V2 -DVERSION="$DISPLAY_VERSION" -DSOURCE=/src/build/cross/windows/Thot \
    -DOUTPUT="/src/dist/Thot-$DISPLAY_VERSION-Setup.exe" scripts/cross/thot-installer.nsi
}

ensure_rcodesign() {
  local name="apple-codesign-$RCODESIGN_VERSION-x86_64-unknown-linux-musl"
  RCODESIGN="$CACHE/$name/rcodesign"
  [ -x "$RCODESIGN" ] && return
  local base="https://github.com/indygreg/apple-platform-rs/releases/download/apple-codesign%2F$RCODESIGN_VERSION"
  curl -fL --retry 3 -o "$CACHE/$name.tar.gz" "$base/$name.tar.gz"
  local sum
  sum="$(curl -fsSL "$base/$name.tar.gz.sha256" | awk '{print $1}')"
  echo "$sum  $CACHE/$name.tar.gz" | sha256sum -c --quiet -
  tar -xzf "$CACHE/$name.tar.gz" -C "$CACHE"
}

# build_mac JDK_ARCH JAVAFX_CLASSIFIER ZIG_TARGET LABEL
build_mac() {
  echo "==> macOS $4"
  local holder="$BUILD/mac-$4/Thot" bundle
  bundle="$holder/Thot.app"
  mkdir -p "$bundle/Contents/MacOS" "$bundle/Contents/Resources" "$bundle/Contents/app"
  link_runtime mac "$1" "$bundle/Contents/runtime"
  copy_javafx "$2" "$bundle/Contents/app/javafx"
  cp -r "$BUILD/lib" "$bundle/Contents/app/lib"
  python3 -c 'import sys; from PIL import Image
Image.open(sys.argv[1]).save(sys.argv[2])' "$ROOT/assets/thot-logo.png" "$bundle/Contents/Resources/thot.icns"
  cat > "$bundle/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key><string>Thot</string>
  <key>CFBundleDisplayName</key><string>Thot</string>
  <key>CFBundleIdentifier</key><string>app.thot.notes</string>
  <key>CFBundleExecutable</key><string>Thot</string>
  <key>CFBundleIconFile</key><string>thot</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleShortVersionString</key><string>$DISPLAY_VERSION</string>
  <key>CFBundleVersion</key><string>$DISPLAY_VERSION</string>
  <key>LSMinimumSystemVersion</key><string>11.0</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>NSLocalNetworkUsageDescription</key><string>Thot finds your other devices on the local network to sync your notes.</string>
  <key>NSBluetoothAlwaysUsageDescription</key><string>Thot can sync with a nearby device over Bluetooth.</string>
</dict>
</plist>
PLIST
  tool zig cc -target "$3" -O2 -Wl,-headerpad_max_install_names -o "build/cross/mac-$4/Thot/Thot.app/Contents/MacOS/Thot" scripts/cross/thot-launcher-mac.c
  rm -f "$bundle/Contents/MacOS/"*.o
  ensure_rcodesign
  "$RCODESIGN" sign "$bundle" >/dev/null 2>"$BUILD/mac-$4/sign.log" || { cat "$BUILD/mac-$4/sign.log" >&2; exit 1; }
  cp "$ROOT/scripts/cross/LEGGIMI-Mac.txt" "$holder/"
  make_zip "$BUILD/mac-$4" Thot "$OUT/Thot-$DISPLAY_VERSION-mac-$4.zip"
}

ensure_container
stage_jars
for target in $TARGETS; do
  case "$target" in
    windows) build_windows ;;
    mac)
      build_mac aarch64 mac-aarch64 aarch64-macos apple-silicon
      build_mac x64 mac x86_64-macos intel
      ;;
    *) echo "Unknown target: $target" >&2; exit 1 ;;
  esac
done
echo
ls -lh "$OUT"/Thot-"$DISPLAY_VERSION"-{Setup.exe,windows-x64.zip,mac-*.zip} 2>/dev/null | awk '{print $5, $9}'
