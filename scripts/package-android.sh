#!/usr/bin/env bash
# Build the Thot Android APK with GluonFX (GraalVM native image).
#
# Thot's Android build is cross-compiled by the GluonFX plugin: it runs
# GraalVM's native-image for the aarch64-android target and then assembles the
# APK with the Gradle wrapper that the plugin bundles (no system Gradle needed).
#
# Requirements on the build machine:
#   - Gluon's GraalVM for JDK 17 (22.1.x) -- it bundles native-image AND the
#     LLVM backend required for the Android cross-compilation. The project is
#     compiled to Java 17 bytecode (maven.compiler.release=17) so it runs on
#     this GraalVM. Download from github.com/gluonhq/graal/releases
#     (asset: graalvm-svm-java17-linux-gluon-22.1.0.1-Final.tar.gz).
#   - Maven 3.8.x (the GluonFX 1.0.22 plugin rejects Maven 3.10 and newer)
#   - Android SDK (ANDROID_SDK or ANDROID_HOME) with platform 36 and
#     build-tools 36.0.0, plus NDK (ANDROID_NDK). Example:
#       sdkmanager 'platforms;android-36' 'build-tools;36.0.0'
#     GluonFX can download the NDK if missing.
#   - python3 with Pillow, to render the launcher icons from
#     assets/thot-logo.png (the same requirement as the AppImage/Flatpak
#     scripts).
#
# Usage:
#   ./scripts/package-android.sh                  # debug APK
#   ./scripts/package-android.sh --release        # release APK (see signing)
#   ./scripts/package-android.sh --release --bundle # release APK + AAB
#
# Release signing: place a keystore at thot-mobile/keystore.jks (or
# thot-mobile/*.keystore) and a thot-mobile/keystore.properties file with the
# storeFile, storePassword, keyAlias and keyPassword fields. See
# thot-mobile/keystore.properties.example. Without a keystore the release
# build fails instead of silently producing a debug-signed artifact.
#
# Output:
#   dist/Thot-<version>-<variant>.apk
#   dist/Thot-<version>-<variant>.aab   (with --bundle)

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="$(cd "$ROOT" && sed -n 's:.*<version>\(.*\)</version>.*:\1:p' pom.xml | head -1)"
[[ "$VERSION" == *SNAPSHOT ]] && DISPLAY_VERSION="${VERSION%-SNAPSHOT}" || DISPLAY_VERSION="$VERSION"
OUT="$ROOT/dist"
MVN="${MVN:-mvn}"

VARIANT="debug"
BUNDLE=0
for arg in "$@"; do
  case "$arg" in
    --release) VARIANT="release" ;;
    --debug)   VARIANT="debug" ;;
    --bundle)  BUNDLE=1 ;;
    --help|-h) sed -n '2,35p' "$0"; exit 0 ;;
    *) echo "Unknown option: $arg" >&2; exit 2 ;;
  esac
done

# GraalVM: the GluonFX plugin errors if both JAVA_HOME and GRAALVM_HOME are
# unset, and it needs the native-image tool plus the LLVM backend.
if [ -n "${GRAALVM_HOME:-}" ]; then
  export JAVA_HOME="$GRAALVM_HOME"
fi
: "${JAVA_HOME:?Set GRAALVM_HOME to the Gluon GraalVM 17 (22.1.x); see the header for the download URL}"
export GRAALVM_HOME="${GRAALVM_HOME:-$JAVA_HOME}"

# The Android target cross-compiles through the LLVM backend, which GluonFX
# expects at $GRAALVM_HOME/lib/llvm (bundled in Gluon's GraalVM builds).
if [ ! -e "$GRAALVM_HOME/lib/llvm/bin/llvm-config" ]; then
  echo "ERROR: LLVM backend not found at \$GRAALVM_HOME/lib/llvm." >&2
  echo "The Android target requires it (LLVM compiler backend for AArch64)." >&2
  echo "You are pointing GRAALVM_HOME at a GraalVM without LLVM (e.g. GraalVM" >&2
  echo "CE/Oracle for JDK 21). Use Gluon's GraalVM 22.1.x for JDK 17 instead:" >&2
  echo "  export GRAALVM_HOME=\$HOME/graalvm-svm-java17-linux-gluon-22.1.0.1-Final" >&2
  exit 1
fi

command -v "$MVN" >/dev/null || { echo "Maven not found (set MVN=/path/to/mvn)" >&2; exit 1; }
command -v python3 >/dev/null || { echo "python3 is required to render the Android icons" >&2; exit 1; }
python3 -c 'import PIL' 2>/dev/null || {
  echo "Pillow is required to render the Android icons (python3 -m pip install Pillow)" >&2
  exit 1
}

# Android SDK/NDK. GluonFX auto-downloads them when unset, but that needs
# network and sdkmanager; point at an existing SDK/NDK to skip the download.
if [ -z "${ANDROID_SDK:-}" ] && [ -n "${ANDROID_HOME:-}" ]; then
  export ANDROID_SDK="$ANDROID_HOME"
fi
if [ -z "${ANDROID_NDK:-}" ] && [ -n "${ANDROID_NDK_HOME:-}" ]; then
  export ANDROID_NDK="$ANDROID_NDK_HOME"
fi
if [ -z "${ANDROID_NDK:-}" ] && [ -n "${ANDROID_HOME:-}" ]; then
  NDK_DIR="$(ls -d "$ANDROID_HOME"/ndk/* 2>/dev/null | head -1 || true)"
  [ -n "$NDK_DIR" ] && export ANDROID_NDK="$NDK_DIR"
fi

[ -n "${ANDROID_SDK:-}" ] || echo "note: ANDROID_SDK/ANDROID_HOME not set; GluonFX will download the SDK" >&2
[ -n "${ANDROID_NDK:-}" ] || echo "note: ANDROID_NDK not set; GluonFX will download the NDK" >&2

if [ "$VARIANT" = "release" ]; then
  KS="$(ls "$ROOT"/thot-mobile/*.keystore "$ROOT"/thot-mobile/*.jks 2>/dev/null | head -1 || true)"
  if [ -z "$KS" ]; then
    echo "WARNING: no keystore found in thot-mobile/ (*.keystore or *.jks)." >&2
    echo "GluonFX will fall back to DEBUG signing for this release build." >&2
    echo "See thot-mobile/keystore.properties.example to configure signing." >&2
  fi
fi

echo "==> Rendering Android launcher icons from assets/thot-logo.png"
python3 "$ROOT/scripts/render-android-icons.py"

echo "==> Installing project modules to the local repo (release 17)"
# The GluonFX plugin resolves thot-ui/thot-core/thot-platform from ~/.m2, so we
# must (re)install them at the current --release 17 before the native build,
# otherwise a stale JDK-21 jar in ~/.m2 would fail with UnsupportedClassVersion.
(cd "$ROOT" && "$MVN" -q -DskipTests install)

echo "==> Patching Substrate's Android dummy.c with desktop-only JNI stubs"
# Native Image keeps AWT/ImageIO/PDFBox symbols because the UI module shares
# its classpath with the desktop reports.  The APK cannot start unless those
# linker references resolve (see the script header for the full story).
"$ROOT/scripts/patch-substrate-android-stubs.sh"

echo "==> Building Android $VARIANT APK (GluonFX native image)"
(cd "$ROOT" && "$MVN" -pl thot-mobile -Pandroid gluonfx:build gluonfx:package)

echo "==> Patching the generated Android project with Thot's native folder picker"
GP="$ROOT/thot-mobile/target/gluonfx/aarch64-android/gvm/android_project"
# Play's application id must be exactly thot.notes. GluonFX normally copies
# the source manifest, but keep the generated project pinned as well.
sed -i 's/app\.thot\.notes/thot.notes/g' "$GP/app/src/main/AndroidManifest.xml"
sed -i 's/app\.thot\.notes/thot.notes/g' "$GP/app/build.gradle"
sed -i "s/android:versionCode='[0-9]*'/android:versionCode='9'/" "$GP/app/src/main/AndroidManifest.xml"
sed -i "s/android:versionName='[^']*'/android:versionName='2.5.0'/" "$GP/app/src/main/AndroidManifest.xml"
grep -q "package='thot.notes'" "$GP/app/src/main/AndroidManifest.xml" || {
  echo "ERROR: generated Android package is not thot.notes" >&2
  exit 1
}
grep -q "android:versionCode='9'" "$GP/app/src/main/AndroidManifest.xml" || {
  echo "ERROR: generated Android versionCode is not 9" >&2
  exit 1
}
mkdir -p "$GP/app/src/main/java/com/thot/android"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/FolderPickerResult.java" \
   "$GP/app/src/main/java/com/thot/android/FolderPickerResult.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotBiometrics.java" \
   "$GP/app/src/main/java/com/thot/android/ThotBiometrics.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotBiometricsApi29.java" \
   "$GP/app/src/main/java/com/thot/android/ThotBiometricsApi29.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotSelectionMenu.java" \
   "$GP/app/src/main/java/com/thot/android/ThotSelectionMenu.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotFileBridge.java" \
   "$GP/app/src/main/java/com/thot/android/ThotFileBridge.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotImeMirror.java" \
   "$GP/app/src/main/java/com/thot/android/ThotImeMirror.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotBack.java" \
   "$GP/app/src/main/java/com/thot/android/ThotBack.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotSyncService.java" \
   "$GP/app/src/main/java/com/thot/android/ThotSyncService.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotFilePicker.java" \
   "$GP/app/src/main/java/com/thot/android/ThotFilePicker.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotRadio.java" \
   "$GP/app/src/main/java/com/thot/android/ThotRadio.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotShare.java" \
   "$GP/app/src/main/java/com/thot/android/ThotShare.java"
cp "$ROOT/thot-mobile/src/android/java/com/thot/android/ThotSaf.java" \
   "$GP/app/src/main/java/com/thot/android/ThotSaf.java"
# The home widgets, and the one core class they share with the app (Java 8 source).
for widget in ThotWidgetStore ThotNoteWidget ThotNoteWidgetService ThotWidgetAction ThotActionsWidget; do
  cp "$ROOT/thot-mobile/src/android/java/com/thot/android/$widget.java" \
     "$GP/app/src/main/java/com/thot/android/$widget.java"
done
mkdir -p "$GP/app/src/main/java/app/thot/core/widget"
cp "$ROOT/thot-core/src/main/java/app/thot/core/widget/WidgetNote.java" \
   "$GP/app/src/main/java/app/thot/core/widget/WidgetNote.java"
python3 - "$GP" <<'PY'
from pathlib import Path
import sys
gp = Path(sys.argv[1])
main = gp / "app/src/main/java/com/gluonhq/helloandroid/MainActivity.java"
s = main.read_text()
if "folderPickerThreadStarted" not in s:
    s = s.replace(
        "    private static MainActivity   instance;\n",
        "    private static MainActivity   instance;\n"
        "    private static volatile boolean folderPickerThreadStarted;\n"
        "\n"
        "    public static boolean thotHasAllFilesAccess() {\n"
        "        return false; // all-files access is no longer requested\n"
        "    }\n"
        "\n"
        "    public static void thotOpenAllFilesAccessSettings() {\n"
        "        // intentionally empty: Thot no longer asks for all-files access\n"
        "    }\n",
        1)
    s = s.replace(
        "        instance = this;\n",
        "        instance = this;\n"
        "        if (!folderPickerThreadStarted) {\n"
        "            folderPickerThreadStarted = true;\n"
        "            new Thread(() -> {\n"
        "                while (true) {\n"
        "                    try {\n"
        "                        java.io.File request = new java.io.File(getFilesDir(), \"thot_folder_picker_request\");\n"
        "                        if (request.exists()) {\n"
        "                            String initial = new String(java.nio.file.Files.readAllBytes(request.toPath()), \"UTF-8\").trim();\n"
        "                            request.delete();\n"
        "                            runOnUiThread(() -> {\n"
        "                                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);\n"
        "                                picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION\n"
        "                                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);\n"
        "                                if (!initial.isEmpty() && android.os.Build.VERSION.SDK_INT >= 26) {\n"
        "                                    picker.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, android.net.Uri.parse(initial));\n"
        "                                }\n"
        "                                startActivityForResult(picker, 9001);\n"
        "                            });\n"
        "                        }\n"
        "                        Thread.sleep(250);\n"
        "                    } catch (InterruptedException ignored) {\n"
        "                        break;\n"
        "                    } catch (Exception ignored) {}\n"
        "                }\n"
        "            }, \"ThotFolderPicker\").start();\n"
        "        }\n",
        1)
    # Android may close Thot while its picker is open and start it again to hand over the
    # result: then onActivityResult comes before surfaceCreated has loaded libsubstrate, and
    # the native call ends the app. The choice is saved first (AndroidAttachments.claimOrphan
    # and the folder picker's poll read it once Thot runs), the native call only when it can.
    s = s.replace(
        "        nativeDispatchActivityResult(requestCode, resultCode, intent);\n",
        "        if (requestCode == 9001) {\n"
        "            com.thot.android.FolderPickerResult.save(this, resultCode, intent);\n"
        "        }\n"
        "        if (com.thot.android.ThotFilePicker.isRequest(requestCode)) {\n"
        "            com.thot.android.ThotFilePicker.save(this, resultCode, intent);\n"
        "        }\n"
        "        try {\n"
        "            nativeDispatchActivityResult(requestCode, resultCode, intent);\n"
        "        } catch (UnsatisfiedLinkError notLoadedYet) {\n"
        "            Log.w(TAG, \"activity result before the native code was loaded: kept for Thot\");\n"
        "        }\n",
        1)
if "setOnApplyWindowInsetsListener" not in s:
    s = s.replace(
        "        setContentView(mViewGroup);\n",
        "        setContentView(mViewGroup);\n"
        "        // Android 15+ (targetSdk 35/36) draws edge-to-edge: apply the\n"
        "        // system-bar insets as padding so the JavaFX content stays\n"
        "        // below the status bar and above the navigation bar.\n"
        "        mViewGroup.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {\n"
        "            @Override\n"
        "            public android.view.WindowInsets onApplyWindowInsets(android.view.View v, android.view.WindowInsets insets) {\n"
        "                int top = 0, bottom = 0, left = 0, right = 0;\n"
        "                if (android.os.Build.VERSION.SDK_INT >= 30) {\n"
        "                    android.graphics.Insets sys = insets.getInsets(android.view.WindowInsets.Type.systemBars());\n"
        "                    android.graphics.Insets ime = insets.getInsets(android.view.WindowInsets.Type.ime());\n"
        "                    top = sys.top; bottom = sys.bottom; left = sys.left; right = sys.right;\n"
        "                    // Never shrink the SurfaceView for the keyboard: a resize\n"
        "                    // reallocates the surface and JavaFX shows a stale frame\n"
        "                    // (visible flicker). JavaFX pads its own layout instead.\n"
        "                    thotWriteImeInset(Math.max(0, ime.bottom - sys.bottom) / getResources().getDisplayMetrics().density);\n"
        "                } else {\n"
        "                    top = insets.getSystemWindowInsetTop();\n"
        "                    bottom = insets.getSystemWindowInsetBottom();\n"
        "                    left = insets.getSystemWindowInsetLeft();\n"
        "                    right = insets.getSystemWindowInsetRight();\n"
        "                }\n"
        "                v.setPadding(left, top, right, bottom);\n"
        "                return insets;\n"
        "            }\n"
        "        });\n"
        "        mViewGroup.requestApplyInsets();\n",
        1)
s = s.replace("SOFT_INPUT_ADJUST_NOTHING", "SOFT_INPUT_ADJUST_RESIZE")
if "thotResetInput" not in s:
    s = s.replace(
        "    private static InputMethodManager imm;\n",
        "    private static InputMethodManager imm;\n"
        "    private static BaseInputConnection thotInputConnection;\n",
        1)
    s = s.replace(
        "            return new BaseInputConnection(this, true) {\n",
        "            return thotInputConnection = new BaseInputConnection(this, true) {\n",
        1)
    s = s.replace(
        "    private static void hideIME() {\n",
        "    public static void thotResetInput() {\n"
        "        android.util.Log.d(\"GraalActivity\", \"thotResetInput\");\n"
        "        final MainActivity activity = instance;\n"
        "        if (activity == null) return;\n"
        "        // On the thread the keyboard's own calls arrive on, not to clear the text under them.\n"
        "        activity.runOnUiThread(() -> {\n"
        "            try {\n"
        "                if (thotInputConnection != null) {\n"
        "                    Editable editable = thotInputConnection.getEditable();\n"
        "                    if (editable != null) editable.clear();\n"
        "                }\n"
        "            } catch (Exception ignored) {}\n"
        "            try {\n"
        "                if (imm != null && mView != null) imm.restartInput(mView);\n"
        "            } catch (Exception ignored) {}\n"
        "        });\n"
        "    }\n"
        "\n"
        "    private static void hideIME() {\n",
        1)
if "thotOpenAllFilesAccessSettings" not in s:
    s = s.replace(
        "    private static MainActivity   instance;\n",
        "    private static MainActivity   instance;\n"
        "\n"
        "    public static boolean thotHasAllFilesAccess() {\n"
        "        return false; // all-files access is no longer requested\n"
        "    }\n"
        "\n"
        "    public static void thotOpenAllFilesAccessSettings() {\n"
        "        // intentionally empty: Thot no longer asks for all-files access\n"
        "    }\n",
        1)
if "writeThotAllFilesAccessStatus" not in s:
    s = s.replace(
        "    private static MainActivity   instance;\n",
        "    private static MainActivity   instance;\n"
        "\n"
        "    private void writeThotAllFilesAccessStatus() {\n"
        "        try (java.io.FileWriter writer = new java.io.FileWriter(\n"
        "                new java.io.File(getFilesDir(), \"thot_all_files_access.txt\"), false)) {\n"
        "            writer.write(thotHasAllFilesAccess() ? \"true\" : \"false\");\n"
        "        } catch (Exception ignored) {}\n"
        "    }\n",
        1)
    s = s.replace(
        "        instance = this;\n",
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n",
        1)
    s = s.replace(
        "        super.onResume();\n",
        "        super.onResume();\n"
        "        writeThotAllFilesAccessStatus();\n",
        1)
if "private void thotWriteImeInset" not in s:
    s = s.replace(
        "    private static MainActivity   instance;\n",
        "    private static MainActivity   instance;\n"
        "    private float thotLastImeInset = -1f;\n"
        "\n"
        "    private void thotWriteImeInset(float inset) {\n"
        "        if (Math.abs(inset - thotLastImeInset) < 0.5f) return;\n"
        "        thotLastImeInset = inset;\n"
        "        try {\n"
        "            java.io.File dir = getFilesDir();\n"
        "            java.io.File temporary = new java.io.File(dir, \"thot_ime_inset.txt.tmp\");\n"
        "            try (java.io.FileWriter writer = new java.io.FileWriter(temporary, false)) {\n"
        "                writer.write(Float.toString(inset));\n"
        "            }\n"
        "            temporary.renameTo(new java.io.File(dir, \"thot_ime_inset.txt\"));\n"
        "        } catch (Exception ignored) {}\n"
        "    }\n",
        1)
if "thotApplySystemBars" not in s:
    s = s.replace(
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n",
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        thotApplySystemBars();\n",
        1)
    s = s.replace(
        "        super.onResume();\n"
        "        writeThotAllFilesAccessStatus();\n",
        "        super.onResume();\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        thotApplySystemBars();\n",
        1)
    s = s.replace(
        "    private void writeThotAllFilesAccessStatus() {\n",
        "    private void thotApplySystemBars() {\n"
        "        // The window is edge-to-edge (targetSdk 36). Keep the area\n"
        "        // behind the system bars always black (Thot's own background)\n"
        "        // with light bar icons, in day and night mode alike.\n"
        "        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0A0A0A));\n"
        "        if (android.os.Build.VERSION.SDK_INT >= 23) {\n"
        "            android.view.View decor = getWindow().getDecorView();\n"
        "            int flags = decor.getSystemUiVisibility();\n"
        "            decor.setSystemUiVisibility(flags & ~android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);\n"
        "        }\n"
        "        if (android.os.Build.VERSION.SDK_INT >= 26) {\n"
        "            android.view.View decor = getWindow().getDecorView();\n"
        "            int flags = decor.getSystemUiVisibility();\n"
        "            decor.setSystemUiVisibility(flags & ~android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);\n"
        "        }\n"
        "    }\n"
        "\n"
        "    private void writeThotAllFilesAccessStatus() {\n",
        1)
if "thot_all_files_access_request" not in s:
    s = s.replace(
        "                    try {\n"
        "                        java.io.File request = new java.io.File(getFilesDir(), \"thot_folder_picker_request\");\n",
        "                    try {\n"
        "                        java.io.File accessRequest = new java.io.File(getFilesDir(), \"thot_all_files_access_request\");\n"
        "                        if (accessRequest.exists()) {\n"
        "                            accessRequest.delete();\n"
        "                            runOnUiThread(() -> thotOpenAllFilesAccessSettings());\n"
        "                        }\n"
        "                        java.io.File request = new java.io.File(getFilesDir(), \"thot_folder_picker_request\");\n",
        1)
if "ThotBiometrics.startWatcher" not in s:
    s = s.replace(
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n",
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        if (android.os.Build.VERSION.SDK_INT >= 28) {\n"
        "            try { com.thot.android.ThotBiometrics.startWatcher(this); } catch (Throwable ignored) {}\n"
        "        }\n",
        1)
if "ThotSelectionMenu.startWatcher" not in s:
    s = s.replace(
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n",
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        try { com.thot.android.ThotSelectionMenu.startWatcher(this); } catch (Throwable ignored) {}\n"
        "        try { com.thot.android.ThotFileBridge.startWatcher(this); } catch (Throwable ignored) {}\n"
        "        try { com.thot.android.ThotBack.startWatcher(this); } catch (Throwable ignored) {}\n"
        "        try { com.thot.android.ThotFilePicker.startWatcher(this); } catch (Throwable ignored) {}\n"
        "        try { com.thot.android.ThotRadio.startWatcher(this); } catch (Throwable ignored) {}\n",
        1)
if "ThotShare.handle" not in s:
    # "Share with Thot": the intent that started Thot, and those that reach it
    # while it runs (the activity is singleTask).
    s = s.replace(
        "        try { com.thot.android.ThotRadio.startWatcher(this); } catch (Throwable ignored) {}\n",
        "        try { com.thot.android.ThotRadio.startWatcher(this); } catch (Throwable ignored) {}\n"
        "        try { com.thot.android.ThotShare.handle(this, getIntent()); } catch (Throwable ignored) {}\n",
        1)
    s = s.replace(
        "    @Override\n"
        "    protected void onResume() {\n",
        "    @Override\n"
        "    protected void onNewIntent(Intent intent) {\n"
        "        super.onNewIntent(intent);\n"
        "        setIntent(intent);\n"
        "        try { com.thot.android.ThotShare.handle(this, intent); } catch (Throwable ignored) {}\n"
        "    }\n"
        "\n"
        "    @Override\n"
        "    protected void onResume() {\n",
        1)
    if "ThotShare.handle(this, getIntent())" not in s or "onNewIntent(Intent intent)" not in s:
        raise SystemExit("ERROR: could not patch MainActivity for sharing")
if "ThotBiometrics.writeStatus" not in s:
    s = s.replace(
        "        super.onResume();\n"
        "        writeThotAllFilesAccessStatus();\n",
        "        super.onResume();\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        if (android.os.Build.VERSION.SDK_INT >= 28) {\n"
        "            try { com.thot.android.ThotBiometrics.writeStatus(this); } catch (Throwable ignored) {}\n"
        "        }\n",
        1)
s = s.replace(
    "    private static InputConnection thotInputConnection;\n",
    "    private static BaseInputConnection thotInputConnection;\n",
    1)
s = s.replace(
    "    private static void hideIME() {\n",
    "    public static void thotShowIME() {\n"
    "        android.util.Log.d(\"GraalActivity\", \"thotShowIME\");\n"
    "        final MainActivity activity = instance;\n"
    "        if (activity == null) return;\n"
    "        activity.runOnUiThread(() -> {\n"
    "            try {\n"
    "                if (mView != null) mView.requestFocus();\n"
    "                if (imm != null && mView != null) {\n"
    "                    imm.restartInput(mView);\n"
    "                    boolean shown = imm.showSoftInput(mView, InputMethodManager.SHOW_IMPLICIT);\n"
    "                    android.util.Log.d(\"GraalActivity\", \"showSoftInput=\" + shown);\n"
    "                }\n"
    "            } catch (Exception ignored) {}\n"
    "        });\n"
    "    }\n"
    "\n"
    "    public static void thotHideIME() {\n"
    "        android.util.Log.d(\"GraalActivity\", \"thotHideIME\");\n"
    "        final MainActivity activity = instance;\n"
    "        if (activity == null) return;\n"
    "        activity.runOnUiThread(() -> {\n"
    "            try {\n"
    "                if (imm != null && mView != null) imm.hideSoftInputFromWindow(mView.getWindowToken(), 0);\n"
    "            } catch (Exception ignored) {}\n"
    "        });\n"
    "    }\n"
    "\n"
    "    private static void hideIME() {\n",
    1)
if "thotWriteNightMode" not in s:
    # Thot's "System" theme cannot ask Android directly from GraalVM. Write
    # the phone's day/night mode to a file that ThemeManager reads. uiMode is
    # in the manifest's configChanges, so a day/night switch arrives here
    # instead of recreating the activity (onDestroy kills the process).
    s = s.replace(
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n",
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        thotWriteNightMode();\n",
        1)
    s = s.replace(
        "        super.onResume();\n"
        "        writeThotAllFilesAccessStatus();\n",
        "        super.onResume();\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        thotWriteNightMode();\n",
        1)
    s = s.replace(
        "    private void writeThotAllFilesAccessStatus() {\n",
        "    @Override\n"
        "    public void onConfigurationChanged(android.content.res.Configuration newConfig) {\n"
        "        super.onConfigurationChanged(newConfig);\n"
        "        thotWriteNightMode();\n"
        "    }\n"
        "\n"
        "    private void thotWriteNightMode() {\n"
        "        int mode = getResources().getConfiguration().uiMode\n"
        "                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;\n"
        "        String value = mode == android.content.res.Configuration.UI_MODE_NIGHT_NO ? \"light\" : \"dark\";\n"
        "        try {\n"
        "            java.io.File dir = getFilesDir();\n"
        "            java.io.File temporary = new java.io.File(dir, \"thot_night_mode.txt.tmp\");\n"
        "            try (java.io.FileWriter writer = new java.io.FileWriter(temporary, false)) {\n"
        "                writer.write(value);\n"
        "            }\n"
        "            temporary.renameTo(new java.io.File(dir, \"thot_night_mode.txt\"));\n"
        "        } catch (Exception ignored) {}\n"
        "    }\n"
        "\n"
        "    private void writeThotAllFilesAccessStatus() {\n",
        1)
if "thotWriteAppVisible" not in s:
    # 1) With the surface destroyed in the background, a blinking caret keeps
    #    JavaFX repainting into a dead EGL surface until the GPU faults and
    #    Android kills the process; reopening is then a slow cold start. Tell
    #    JavaFX when Thot is hidden so the editor can drop focus (no caret
    #    animation) and take it back when visible again.
    # 2) Gluon Attach's Util copies the JavaFX clipboard back to Android on
    #    every pause, so Android shows "Copied" each time Thot is left. Thot
    #    copies to Android explicitly when the user copies; during the pause
    #    Util's ClipboardManager is set to null (Util skips the push), and it
    #    is restored before "resume" so pasting from other apps keeps working.
    s = s.replace(
        "        super.onPause();\n"
        "        notifyLifecycleEvent(\"pause\");\n",
        "        super.onPause();\n"
        "        thotWriteAppVisible(false);\n"
        "        com.thot.android.ThotSyncService.appHidden(this);\n"
        "        thotSuspendClipboardPush(true);\n"
        "        notifyLifecycleEvent(\"pause\");\n",
        1)
    s = s.replace(
        "        notifyLifecycleEvent(\"resume\");\n"
        "        Log.v(TAG, \"onResume done\");\n",
        "        thotSuspendClipboardPush(false);\n"
        "        thotWriteAppVisible(true);\n"
        "        notifyLifecycleEvent(\"resume\");\n"
        "        Log.v(TAG, \"onResume done\");\n",
        1)
    s = s.replace(
        "    private void writeThotAllFilesAccessStatus() {\n",
        "    private static Object thotSavedClipboard;\n"
        "\n"
        "    private void thotSuspendClipboardPush(boolean suspend) {\n"
        "        try {\n"
        "            java.lang.reflect.Field field = Class.forName(\"com.gluonhq.helloandroid.Util\").getDeclaredField(\"clipboard\");\n"
        "            field.setAccessible(true);\n"
        "            if (suspend) {\n"
        "                Object current = field.get(null);\n"
        "                if (current != null) thotSavedClipboard = current;\n"
        "                field.set(null, null);\n"
        "            } else if (field.get(null) == null && thotSavedClipboard != null) {\n"
        "                field.set(null, thotSavedClipboard);\n"
        "            }\n"
        "        } catch (Throwable ignored) {}\n"
        "    }\n"
        "\n"
        "    private void thotWriteAppVisible(boolean visible) {\n"
        "        try {\n"
        "            java.io.File dir = getFilesDir();\n"
        "            java.io.File temporary = new java.io.File(dir, \"thot_app_visible.txt.tmp\");\n"
        "            try (java.io.FileWriter writer = new java.io.FileWriter(temporary, false)) {\n"
        "                writer.write(visible ? \"visible\" : \"hidden\");\n"
        "            }\n"
        "            temporary.renameTo(new java.io.File(dir, \"thot_app_visible.txt\"));\n"
        "        } catch (Exception ignored) {}\n"
        "    }\n"
        "\n"
        "    private void writeThotAllFilesAccessStatus() {\n",
        1)
if "thotWritePowerSave" not in s:
    # Battery saver: the mobile pill's frosted glass turns plain while it is on.
    # JavaFX cannot ask Android from GraalVM, so write "on"/"off" to a file
    # (read by AndroidPowerSave) on resume and whenever the saver changes.
    # onDestroy kills the process, so the receiver needs no unregistering.
    s = s.replace(
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        thotWriteNightMode();\n",
        "        instance = this;\n"
        "        writeThotAllFilesAccessStatus();\n"
        "        thotWriteNightMode();\n"
        "        thotWritePowerSave();\n"
        "        registerReceiver(new android.content.BroadcastReceiver() {\n"
        "            @Override\n"
        "            public void onReceive(android.content.Context context, android.content.Intent intent) {\n"
        "                thotWritePowerSave();\n"
        "            }\n"
        "        }, new android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED));\n",
        1)
    s = s.replace(
        "        thotWriteAppVisible(true);\n",
        "        thotWriteAppVisible(true);\n"
        "        thotWritePowerSave();\n",
        1)
    s = s.replace(
        "    private void thotWriteAppVisible(boolean visible) {\n",
        "    private void thotWritePowerSave() {\n"
        "        try {\n"
        "            android.os.PowerManager power = (android.os.PowerManager) getSystemService(android.content.Context.POWER_SERVICE);\n"
        "            boolean on = power != null && power.isPowerSaveMode();\n"
        "            java.io.File dir = getFilesDir();\n"
        "            java.io.File temporary = new java.io.File(dir, \"thot_power_save.txt.tmp\");\n"
        "            try (java.io.FileWriter writer = new java.io.FileWriter(temporary, false)) {\n"
        "                writer.write(on ? \"on\" : \"off\");\n"
        "            }\n"
        "            temporary.renameTo(new java.io.File(dir, \"thot_power_save.txt\"));\n"
        "        } catch (Exception ignored) {}\n"
        "    }\n"
        "\n"
        "    private void thotWriteAppVisible(boolean visible) {\n",
        1)
if "thotSecretInput" not in s:
    # A PIN field asks for a numeric keyboard that shows and learns nothing.
    s = s.replace(
        "            outAttrs.inputType = InputType.TYPE_CLASS_TEXT;\n",
        "            outAttrs.inputType = thotSecretInput\n"
        "                    ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD\n"
        "                    : InputType.TYPE_CLASS_TEXT;\n",
        1)
    s = s.replace(
        "            outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI;\n",
        "            outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI\n"
        "                    | (thotSecretInput ? EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING : 0);\n",
        1)
    s = s.replace(
        "    private static MainActivity   instance;\n",
        "    private static MainActivity   instance;\n"
        "    public static volatile boolean thotSecretInput;\n",
        1)
if "thotNeutralPad" not in s:
    # Gluon's InputConnection Editable only holds the text typed since the
    # keyboard connected, with the caret always at its end. Samsung's space-bar
    # cursor control then refuses to move where it sees no text: no DPAD_RIGHT
    # at all, and no DPAD_LEFT until something has been typed. Report neutral
    # text on the empty side; the DPAD keys reach the JavaFX TextArea, which
    # owns the real text, so the note itself is unchanged.
    #
    # Newlines, not spaces: Samsung deletes a space before punctuation, and
    # Gluon turns that into backspaces on real characters of the note.
    s = s.replace(
        "            return thotInputConnection = new BaseInputConnection(this, true) {\n",
        "            return thotInputConnection = new BaseInputConnection(this, true) {\n"
        "\n"
        "                private CharSequence thotNeutralPad(int length) {\n"
        "                    int count = Math.min(Math.max(0, length), 64);\n"
        "                    StringBuilder pad = new StringBuilder(count);\n"
        "                    for (int i = 0; i < count; i++) pad.append('\\n');\n"
        "                    return pad;\n"
        "                }\n"
        "\n"
        "                @Override\n"
        "                public CharSequence getTextBeforeCursor(int length, int flags) {\n"
        "                    CharSequence real = super.getTextBeforeCursor(length, flags);\n"
        "                    if (real != null && real.length() > 0) return real;\n"
        "                    return thotNeutralPad(length);\n"
        "                }\n"
        "\n"
        "                @Override\n"
        "                public CharSequence getTextAfterCursor(int length, int flags) {\n"
        "                    CharSequence real = super.getTextAfterCursor(length, flags);\n"
        "                    if (real != null && real.length() > 0) return real;\n"
        "                    return thotNeutralPad(length);\n"
        "                }\n"
        "\n"
        "                @Override\n"
        "                public android.view.inputmethod.SurroundingText getSurroundingText(int beforeLength, int afterLength, int flags) {\n"
        "                    CharSequence before = getTextBeforeCursor(beforeLength, 0);\n"
        "                    CharSequence after = getTextAfterCursor(afterLength, 0);\n"
        "                    CharSequence selected = getSelectedText(0);\n"
        "                    if (before == null) before = \"\";\n"
        "                    if (after == null) after = \"\";\n"
        "                    if (selected == null) selected = \"\";\n"
        "                    String text = before.toString() + selected + after;\n"
        "                    return new android.view.inputmethod.SurroundingText(text,\n"
        "                            before.length(), before.length() + selected.length(), -1);\n"
        "                }\n"
        "\n"
        "                // Backspace and Enter arrive as keys, which leave the Editable as it was:\n"
        "                // the keyboard would read deleted letters as the word being typed.\n"
        "                @Override\n"
        "                public boolean sendKeyEvent(KeyEvent event) {\n"
        "                    Editable content = getEditable();\n"
        "                    if (content != null && event.getAction() == KeyEvent.ACTION_DOWN) {\n"
        "                        int end = Selection.getSelectionEnd(content);\n"
        "                        if (event.getKeyCode() == KeyEvent.KEYCODE_DEL && end > 0) {\n"
        "                            content.delete(end - Character.charCount(Character.codePointBefore(content, end)), end);\n"
        "                        } else if (event.getKeyCode() == KeyEvent.KEYCODE_ENTER) {\n"
        "                            content.clear();\n"
        "                        }\n"
        "                    }\n"
        "                    return super.sendKeyEvent(event);\n"
        "                }\n",
        1)
# Gluon starts its long-press timer on touch down and stops it only on touch
# up. The system's back gesture ends a touch with a cancel, so the timer fired
# and opened a menu at the screen edge; a moving finger is no long press either.
if "thotLongPressCancel" not in s:
    old = (
        "                if (action == MotionEvent.ACTION_UP) {\n"
        "                    handler.removeCallbacks(longPress);\n"
        "                }\n")
    if old not in s:
        raise SystemExit("ERROR: long-press code not found in MainActivity")
    s = s.replace(old,
        "                // thotLongPressCancel\n"
        "                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL\n"
        "                        || (action == MotionEvent.ACTION_MOVE\n"
        "                            && Math.hypot(touchXs[0] - longPress.x, touchYs[0] - longPress.y) * density\n"
        "                                > ViewConfiguration.get(getContext()).getScaledTouchSlop())) {\n"
        "                    handler.removeCallbacks(longPress);\n"
        "                }\n",
        1)
# The note editor's keyboard sees the note's real text (ThotImeMirror, JavaFX side
# KeyboardMirror/KeyboardLink): while the editor has the focus the connection's
# Editable is a window of the note, every edit of the keyboard's goes to JavaFX as
# one exact command, and Backspace, Enter and the arrows as key commands. Fields
# keep Gluon's way. A suggestion tapped, the space bar's moves and a Backspace drag
# then work as in other apps.
if "thotImeMirror" not in s:
    def must(old, new, count=1):
        global s
        if s.count(old) != count:
            raise SystemExit("ERROR: input connection code not found in MainActivity: " + old[:80])
        s = s.replace(old, new)
    must(
        "                public boolean setComposingText(CharSequence text, int newCursorPosition) {\n"
        "                    // remove old text\n",
        "                public boolean setComposingText(CharSequence text, int newCursorPosition) {\n"
        "                    // thotImeMirror\n"
        "                    if (com.thot.android.ThotImeMirror.applying) return super.setComposingText(text, newCursorPosition);\n"
        "                    if (com.thot.android.ThotImeMirror.sending()) {\n"
        "                        com.thot.android.ThotImeMirror.State before = com.thot.android.ThotImeMirror.before(getEditable());\n"
        "                        boolean done = super.setComposingText(text, newCursorPosition);\n"
        "                        thotSend(com.thot.android.ThotImeMirror.after(getEditable(), before, \"setComposingText '\" + text + \"' \" + newCursorPosition));\n"
        "                        return done;\n"
        "                    }\n"
        "                    // remove old text\n")
    must(
        "                public boolean commitText(CharSequence text, int newCursorPosition) {\n"
        "                    // remove old text\n",
        "                public boolean commitText(CharSequence text, int newCursorPosition) {\n"
        "                    if (com.thot.android.ThotImeMirror.applying) return super.commitText(text, newCursorPosition);\n"
        "                    if (com.thot.android.ThotImeMirror.sending()) {\n"
        "                        if (text != null && \"\\n\".contentEquals(text)) {\n"
        "                            // A new line is the editor's Enter: a list goes on, a quote too.\n"
        "                            finishComposingText();\n"
        "                            thotSend(com.thot.android.ThotImeMirror.key(getEditable(), ENTER_DOWN_EVENT));\n"
        "                            return true;\n"
        "                        }\n"
        "                        com.thot.android.ThotImeMirror.State before = com.thot.android.ThotImeMirror.before(getEditable());\n"
        "                        boolean done = super.commitText(text, newCursorPosition);\n"
        "                        thotSend(com.thot.android.ThotImeMirror.after(getEditable(), before, \"commitText '\" + text + \"' \" + newCursorPosition));\n"
        "                        return done;\n"
        "                    }\n"
        "                    // remove old text\n")
    must(
        "                public boolean deleteSurroundingText(int beforeLength, int afterLength) {\n",
        "                public boolean deleteSurroundingText(int beforeLength, int afterLength) {\n"
        "                    if (com.thot.android.ThotImeMirror.sending()) {\n"
        "                        com.thot.android.ThotImeMirror.State before = com.thot.android.ThotImeMirror.before(getEditable());\n"
        "                        boolean done = super.deleteSurroundingText(beforeLength, afterLength);\n"
        "                        thotSend(com.thot.android.ThotImeMirror.after(getEditable(), before, \"deleteSurroundingText \" + beforeLength + \" \" + afterLength));\n"
        "                        return done;\n"
        "                    }\n")
    # The keyboard sees the real text: no neutral padding while the editor has it.
    must(
        "                    if (real != null && real.length() > 0) return real;\n",
        "                    if (com.thot.android.ThotImeMirror.active || (real != null && real.length() > 0)) return real;\n",
        2)
    must(
        "                public boolean sendKeyEvent(KeyEvent event) {\n"
        "                    Editable content = getEditable();\n",
        "                public boolean sendKeyEvent(KeyEvent event) {\n"
        "                    if (com.thot.android.ThotImeMirror.sending()) {\n"
        "                        String command = com.thot.android.ThotImeMirror.key(getEditable(), event);\n"
        "                        if (command != null) {\n"
        "                            thotSend(command);\n"
        "                            return true;\n"
        "                        }\n"
        "                    }\n"
        "                    Editable content = getEditable();\n")
    must(
        "                private void resetText(int length) {\n",
        "                @Override\n"
        "                public boolean setComposingRegion(int start, int end) {\n"
        "                    if (!com.thot.android.ThotImeMirror.sending()) return super.setComposingRegion(start, end);\n"
        "                    com.thot.android.ThotImeMirror.State before = com.thot.android.ThotImeMirror.before(getEditable());\n"
        "                    boolean done = super.setComposingRegion(start, end);\n"
        "                    thotSend(com.thot.android.ThotImeMirror.after(getEditable(), before, \"setComposingRegion \" + start + \" \" + end));\n"
        "                    return done;\n"
        "                }\n"
        "\n"
        "                @Override\n"
        "                public boolean finishComposingText() {\n"
        "                    if (!com.thot.android.ThotImeMirror.sending()) return super.finishComposingText();\n"
        "                    com.thot.android.ThotImeMirror.State before = com.thot.android.ThotImeMirror.before(getEditable());\n"
        "                    boolean done = super.finishComposingText();\n"
        "                    thotSend(com.thot.android.ThotImeMirror.after(getEditable(), before, \"finishComposingText\"));\n"
        "                    return done;\n"
        "                }\n"
        "\n"
        "                @Override\n"
        "                public boolean setSelection(int start, int end) {\n"
        "                    if (!com.thot.android.ThotImeMirror.sending()) return super.setSelection(start, end);\n"
        "                    com.thot.android.ThotImeMirror.State before = com.thot.android.ThotImeMirror.before(getEditable());\n"
        "                    boolean done = super.setSelection(start, end);\n"
        "                    thotSend(com.thot.android.ThotImeMirror.after(getEditable(), before, \"setSelection \" + start + \" \" + end));\n"
        "                    return done;\n"
        "                }\n"
        "\n"
        "                @Override\n"
        "                public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {\n"
        "                    if (!com.thot.android.ThotImeMirror.sending()) return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength);\n"
        "                    com.thot.android.ThotImeMirror.State before = com.thot.android.ThotImeMirror.before(getEditable());\n"
        "                    boolean done = super.deleteSurroundingTextInCodePoints(beforeLength, afterLength);\n"
        "                    thotSend(com.thot.android.ThotImeMirror.after(getEditable(), before, \"deleteSurroundingTextInCodePoints \" + beforeLength + \" \" + afterLength));\n"
        "                    return done;\n"
        "                }\n"
        "\n"
        "                @Override\n"
        "                public boolean replaceText(int start, int end, CharSequence text, int newCursorPosition,\n"
        "                        android.view.inputmethod.TextAttribute textAttribute) {\n"
        "                    if (!com.thot.android.ThotImeMirror.sending()) return super.replaceText(start, end, text, newCursorPosition, textAttribute);\n"
        "                    com.thot.android.ThotImeMirror.State before = com.thot.android.ThotImeMirror.before(getEditable());\n"
        "                    boolean done = super.replaceText(start, end, text, newCursorPosition, textAttribute);\n"
        "                    thotSend(com.thot.android.ThotImeMirror.after(getEditable(), before, \"replaceText \" + start + \" \" + end + \" '\" + text + \"'\"));\n"
        "                    return done;\n"
        "                }\n"
        "\n"
        "                /** A command to JavaFX on the key channel, then the keyboard told where the caret is now. */\n"
        "                private void thotSend(String command) {\n"
        "                    if (command != null && !command.isEmpty()) {\n"
        "                        processAndroidKeyEvent(new KeyEvent(SystemClock.uptimeMillis(), command, -1, 0));\n"
        "                    }\n"
        "                    thotImeReport(false);\n"
        "                }\n"
        "\n"
        "                private void resetText(int length) {\n")
    # A new connection (the keyboard started again) keeps the window, and the
    # keyboard starts with the note's caret; the note editor writes sentences.
    must(
        "            return thotInputConnection = new BaseInputConnection(this, true) {\n",
        "            final Editable thotOld = thotInputConnection != null ? thotInputConnection.getEditable() : null;\n"
        "            if (com.thot.android.ThotImeMirror.active && !thotSecretInput) {\n"
        "                outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE\n"
        "                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT;\n"
        "                outAttrs.imeOptions |= EditorInfo.IME_FLAG_NO_ENTER_ACTION;\n"
        "            }\n"
        "            thotInputConnection = new BaseInputConnection(this, true) {\n")
    must(
        "            };\n"
        "        }\n"
        "\n"
        "        @Override\n"
        "        public boolean dispatchKeyEvent(final KeyEvent event) {\n",
        "            };\n"
        "            com.thot.android.ThotImeMirror.carryOver(thotOld, thotInputConnection);\n"
        "            Editable thotNow = thotInputConnection.getEditable();\n"
        "            if (com.thot.android.ThotImeMirror.active && thotNow != null) {\n"
        "                outAttrs.initialSelStart = Selection.getSelectionStart(thotNow);\n"
        "                outAttrs.initialSelEnd = Selection.getSelectionEnd(thotNow);\n"
        "            }\n"
        "            return thotInputConnection;\n"
        "        }\n"
        "\n"
        "        @Override\n"
        "        public boolean dispatchKeyEvent(final KeyEvent event) {\n")
    must(
        "    public static void thotResetInput() {\n",
        "    public static BaseInputConnection thotConnection() {\n"
        "        return thotInputConnection;\n"
        "    }\n"
        "\n"
        "    /** Tells the keyboard the note editor's window changed: all of it, or the caret only. */\n"
        "    public static void thotImeReport(boolean restart) {\n"
        "        try {\n"
        "            if (imm == null || mView == null) return;\n"
        "            if (restart) {\n"
        "                imm.restartInput(mView);\n"
        "                return;\n"
        "            }\n"
        "            Editable content = thotInputConnection != null ? thotInputConnection.getEditable() : null;\n"
        "            if (content == null) return;\n"
        "            int compStart = BaseInputConnection.getComposingSpanStart(content);\n"
        "            int compEnd = BaseInputConnection.getComposingSpanEnd(content);\n"
        "            imm.updateSelection(mView, Selection.getSelectionStart(content), Selection.getSelectionEnd(content),\n"
        "                    Math.min(compStart, compEnd), Math.max(compStart, compEnd));\n"
        "        } catch (Exception ignored) {}\n"
        "    }\n"
        "\n"
        "    public static void thotResetInput() {\n")
# Thot's native code without a window, for ThotSyncService's process. The native
# entry point only needs some MainActivity object to hold on to.
s = s.replace(
    "    private static MainActivity   instance;\n",
    "    private static MainActivity   instance;\n"
    "    public static void thotStartHeadless(android.content.Context context) {\n"
    "        System.loadLibrary(\"substrate\");\n"
    "        final MainActivity host = new MainActivity();\n"
    "        final String home = context.getApplicationInfo().dataDir;\n"
    "        final String[] args = {\"-Duser.home=\" + home, \"-Dandroid.tmpdir=\" + home, \"-Djava.io.tmpdir=\" + home,\n"
    "                \"-Duser.timezone=\" + TimeZone.getDefault().getID(), \"-Dthot.headless=true\"};\n"
    "        new Thread() { @Override public void run() { host.startGraalApp(args); } }.start();\n"
    "    }\n",
    1)
main.write_text(s)
print("patched MainActivity")
PY

# Play's automatic protection requires minSdkVersion 24 and targetSdkVersion
# 36 (with a matching compileSdk).
sed -i 's/minSdkVersion 21/minSdkVersion 24/' "$GP/app/build.gradle"
sed -i 's/compileSdkVersion 33/compileSdkVersion 36/' "$GP/app/build.gradle"
sed -i 's/targetSdkVersion 33/targetSdkVersion 36/' "$GP/app/build.gradle"
if ! grep -q 'buildToolsVersion' "$GP/app/build.gradle"; then
  sed -i '/compileSdkVersion 36/a\    buildToolsVersion "36.0.0"' "$GP/app/build.gradle"
fi
grep -q 'minSdkVersion 24' "$GP/app/build.gradle" \
  && grep -q 'compileSdkVersion 36' "$GP/app/build.gradle" \
  && grep -q 'targetSdkVersion 36' "$GP/app/build.gradle" || {
  echo "ERROR: could not set minSdk 24 / compileSdk 36 / targetSdk 36 in $GP/app/build.gradle" >&2
  exit 1
}

NDK="${ANDROID_NDK:-$HOME/android-sdk/ndk/25.2.9519653}"
CC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android21-clang"
mkdir -p "$GP/app/src/main/jniLibs/arm64-v8a"
"$CC" -shared -fPIC -Wl,-z,max-page-size=16384 \
    -o "$GP/app/src/main/jniLibs/arm64-v8a/libthotpicker.so" \
    "$ROOT/thot-mobile/src/android/jni/folder-picker.c" \
    "$ROOT/thot-mobile/src/android/jni/saf-bridge.c" -llog -ldl
# Gluon's libfreetype.so (NDK r20) has a RELRO end Play flags on 16 KB devices:
# use ours, rebuilt by scripts/build-freetype-android.sh.
cp "$ROOT/thot-mobile/src/android/lib/arm64-v8a/libfreetype.so" "$GP/app/src/main/jniLibs/arm64-v8a/libfreetype.so"

# libsubstrate.so leaves Native Image with its symbol tables (~5 MB the app never
# reads). Strip them; keep the unstripped library next to the APK for native crashes.
SUBSTRATE="$GP/app/src/main/jniLibs/arm64-v8a/libsubstrate.so"
STRIP="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"
mkdir -p "$OUT"
cp "$SUBSTRATE" "$OUT/Thot-$DISPLAY_VERSION-$VARIANT-libsubstrate.debug.so"
"$STRIP" --strip-unneeded "$SUBSTRATE"

if [ "$VARIANT" = "release" ]; then
  KS_FILE="$ROOT/thot-mobile/keystore.jks"
  KS_PROPS="$ROOT/thot-mobile/keystore.properties"
  if [ -f "$KS_FILE" ] && [ -f "$KS_PROPS" ]; then
    cp "$KS_FILE" "$GP/app/keystore.jks"
    cp "$KS_PROPS" "$GP/app/keystore.properties"
    sed -i 's/^storeFile=.*/storeFile=keystore.jks/' "$GP/app/keystore.properties"
    chmod 600 "$GP/app/keystore.jks" "$GP/app/keystore.properties"
  else
    echo "ERROR: release build requires thot-mobile/keystore.jks and keystore.properties" >&2
    exit 1
  fi
fi

echo "==> Rebuilding patched Android project"
cd "$GP"
export ANDROID_HOME="${ANDROID_SDK:-$HOME/android-sdk}"
export JAVA_HOME="${GRAALVM_HOME:-$JAVA_HOME}"
export PATH="$JAVA_HOME/bin:$PATH"
AAPT2="$ANDROID_HOME/build-tools/36.0.0/aapt2"
if [ ! -x "$AAPT2" ]; then
  echo "ERROR: build-tools 36.0.0 not found at $AAPT2" >&2
  echo "Install it with: sdkmanager 'platforms;android-36' 'build-tools;36.0.0'" >&2
  exit 1
fi
AAPT2_OVERRIDE="-Pandroid.aapt2FromMavenOverride=$AAPT2"
# Gradle's output goes to the project's build folder (gitignored), which a reboot keeps.
LOGS="$ROOT/build/android-logs"
mkdir -p "$LOGS"
case "$VARIANT" in
  release) TASK="assembleRelease" ;;
  *) TASK="assembleDebug" ;;
esac
./gradlew clean "$TASK" "$AAPT2_OVERRIDE" >"$LOGS/android-gradle.log" 2>&1
GRADLE_STATUS=$?
if [ $GRADLE_STATUS -ne 0 ]; then
  echo "Gradle rebuild failed; see $LOGS/android-gradle.log" >&2
  tail -30 "$LOGS/android-gradle.log" >&2
  exit $GRADLE_STATUS
fi

echo "==> Collecting APK"
APK="$(find "$GP/app/build/outputs" -path "*/$VARIANT/*.apk" -print 2>/dev/null | sort | tail -1)"
[ -n "$APK" ] || APK="$(find "$GP/app/build/outputs" -name '*.apk' -print 2>/dev/null | sort | tail -1)"
if [ -z "$APK" ]; then
  echo "No APK found under $GP/app/build/outputs" >&2
  exit 1
fi

mkdir -p "$OUT"
DEST="$OUT/Thot-$DISPLAY_VERSION-$VARIANT.apk"
cp "$APK" "$DEST"

# Android 15/16 (16 KB page size): align uncompressed native libraries in the
# APK and re-sign, otherwise the system reports the app as incompatible.
ZIPALIGN="$ANDROID_HOME/build-tools/36.0.0/zipalign"
APKSIGNER="$ANDROID_HOME/build-tools/36.0.0/apksigner"
if [ -x "$ZIPALIGN" ]; then
  "$ZIPALIGN" -f -P 16 4 "$DEST" "$DEST.aligned" && mv "$DEST.aligned" "$DEST"
fi
if [ "$VARIANT" = "debug" ]; then
  if [ -f "$HOME/.android/debug.keystore" ]; then
    "$APKSIGNER" sign --ks "$HOME/.android/debug.keystore"       --ks-pass pass:android --key-pass pass:android "$DEST" >/dev/null 2>&1 || true
  fi
else
  if [ -f "$ROOT/thot-mobile/keystore.jks" ]; then
    # The passwords come from keystore.properties (not in git) through the
    # environment, so they never appear on a command line.
    KS_STORE_PASS="$(sed -n 's/^storePassword=//p' "$ROOT/thot-mobile/keystore.properties")" \
    KS_KEY_PASS="$(sed -n 's/^keyPassword=//p' "$ROOT/thot-mobile/keystore.properties")" \
    "$APKSIGNER" sign --ks "$ROOT/thot-mobile/keystore.jks" --ks-pass env:KS_STORE_PASS \
      --key-pass env:KS_KEY_PASS --ks-key-alias "$(sed -n 's/^keyAlias=//p' "$ROOT/thot-mobile/keystore.properties")" "$DEST"
  fi
fi

echo
echo "Built: $DEST"

if [ "$BUNDLE" -eq 1 ]; then
  echo "==> Building Android $VARIANT app bundle"
  case "$VARIANT" in
    release) BUNDLE_TASK="bundleRelease" ;;
    *) BUNDLE_TASK="bundleDebug" ;;
  esac
  ./gradlew "$BUNDLE_TASK" "$AAPT2_OVERRIDE" >"$LOGS/android-bundle.log" 2>&1
  BUNDLE_STATUS=$?
  if [ $BUNDLE_STATUS -ne 0 ]; then
    echo "App bundle build failed; see $LOGS/android-bundle.log" >&2
    tail -30 "$LOGS/android-bundle.log" >&2
    exit $BUNDLE_STATUS
  fi
  AAB="$(find "$GP/app/build/outputs/bundle" -path "*/$VARIANT/*.aab" -print 2>/dev/null | sort | tail -1)"
  if [ -z "$AAB" ]; then
    echo "No AAB found under $GP/app/build/outputs/bundle" >&2
    exit 1
  fi
  AAB_DEST="$OUT/Thot-$DISPLAY_VERSION-$VARIANT.aab"
  cp "$AAB" "$AAB_DEST"
  # Google Play (16 KB memory pages): AGP 7.3 leaves the native-library
  # alignment out of BundleConfig.pb, so Play would build 4 KB-aligned APKs.
  # Set it to 16 KB; this drops the signature, signed again just below.
  python3 -I "$ROOT/scripts/fix-aab-16k.py" "$AAB_DEST"
  if [ "$VARIANT" = "release" ]; then
    # Same keystore as the APK; passwords through the environment.
    KS_STORE_PASS="$(sed -n 's/^storePassword=//p' "$ROOT/thot-mobile/keystore.properties")" \
    KS_KEY_PASS="$(sed -n 's/^keyPassword=//p' "$ROOT/thot-mobile/keystore.properties")" \
    jarsigner -keystore "$ROOT/thot-mobile/keystore.jks" \
      -storepass:env KS_STORE_PASS -keypass:env KS_KEY_PASS \
      -sigalg SHA256withRSA -digestalg SHA-256 \
      "$AAB_DEST" "$(sed -n 's/^keyAlias=//p' "$ROOT/thot-mobile/keystore.properties")" >/dev/null
    jarsigner -verify "$AAB_DEST" >/dev/null || {
      echo "ERROR: could not sign $AAB_DEST again" >&2
      exit 1
    }
  fi
  if [ "$VARIANT" = "debug" ]; then
    # Gradle's debug bundle can be unsigned; sign it with the debug key so
    # bundletool and manual checks accept it.
    if ! jarsigner -verify "$AAB_DEST" >/dev/null 2>&1; then
      jarsigner -keystore "$HOME/.android/debug.keystore" \
        -storepass android -keypass android \
        -sigalg SHA256withRSA -digestalg SHA-256 \
        "$AAB_DEST" androiddebugkey >/dev/null 2>&1
    fi
  fi
  echo "Built: $AAB_DEST"
fi
